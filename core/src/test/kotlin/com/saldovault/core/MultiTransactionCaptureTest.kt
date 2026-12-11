package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test

/** One recording, several transactions. Hypothetical inputs only. Nothing here posts anything: candidates are reviewed. */
class MultiTransactionCaptureTest {
    private val categories=listOf(
        Category("fuel","Fuel","وقود","car","#8DB7F2",listOf("gas","petrol","بنزين")),
        Category("groceries","Groceries","بقالة","food","#D9B76A",listOf("groceries","سوبرماركت")),
        Category("food","Food","الطعام","food","#D9B76A",listOf("dinner","coffee")))
    private val bank=Account("bank","Bank",Currency.EGP,AccountType.ASSET)
    private val cash=Account("cash","Cash",Currency.EGP,AccountType.ASSET)
    private val instruments=listOf(Instrument("bank",PaymentMethod.DEBIT,"4821",listOf("bank account")))
    private fun parse(text:String,accounts:List<Account> = listOf(bank))=FinancialParser.parse(text,accounts,instruments,categories)
    private fun minors(c:List<CaptureCandidate>)=c.map { it.amount?.minor }

    @Test fun userExampleGivesThreeIndependentCandidatesAndNeverInventsDepositDirection() {
        val c=parse("gas 500 EGP, groceries 300 EGP, deposit 1000 EGP from bank account")
        assertEquals(listOf(50000L,30000L,100000L),minors(c))
        assertEquals(listOf("fuel","groceries",null),c.map { it.categoryId })
        assertEquals("deposit has no invented debit or credit",null,c[2].kind)
        assertTrue("deposit_direction_review" in c[2].issues)
        assertTrue("no verb: type left to the user",c[0].kind==null&&c[1].kind==null)
        assertTrue(c.none { it.canAutoPost(true,true,false) })
        assertEquals(3,c.map { it.fingerprint }.toSet().size)
        // each candidate keeps only its own clause and its own evidence range
        assertTrue(c[0].text.contains("gas")&&!c[0].text.contains("groceries"))
        assertTrue(c[1].text.contains("groceries")&&!c[1].text.contains("deposit"))
    }
    @Test fun explicitVerbIsInheritedOnlyByPlainLaterClausesAndIsFlagged() {
        val c=parse("I paid 500 for gas, 300 for groceries and deposited 1000 from bank account")
        assertEquals(listOf(EntryKind.EXPENSE,EntryKind.EXPENSE,null),c.map { it.kind })
        assertTrue("intent_inherited_from_previous_clause" in c[1].issues)
        assertFalse("intent_inherited_from_previous_clause" in c[0].issues)
        assertNull("a deposit must never become an expense through an earlier verb",c[2].kind)
        assertFalse("intent_inherited_from_previous_clause" in c[2].issues)
    }
    @Test fun incomeOrRefundClauseDoesNotInheritExpense() {
        val c=parse("I paid 500 for gas, received 300 refund for groceries")
        assertEquals(EntryKind.EXPENSE,c[0].kind);assertEquals(EntryKind.REFUND,c[1].kind)
    }
    @Test fun spokenNumbersAndThousandsAreNeverCutInsideANumber() {
        val c=parse("I spent one hundred and fifty EGP on gas and two hundred EGP on groceries")
        assertEquals(listOf(15000L,20000L),minors(c))
        val d=parse("paid 1,000 EGP for gas, 2,500 EGP for groceries")
        assertEquals(listOf(100000L,250000L),minors(d))
    }
    @Test fun wordsContainingAndOrArabicWawAreNotSplitPoints() {
        val c=parse("I paid 500 Andy candy gas")
        assertEquals(1,c.size)
        val a=parse("دفعت 500 وقود")
        assertEquals(1,a.size);assertEquals("fuel",a[0].categoryId)
    }
    @Test fun arabicMultiTransactionWithDeposit() {
        val c=parse("دفعت 500 جنيه بنزين و 300 جنيه سوبرماركت وإيداع 1000 جنيه من الحساب البنكي")
        assertEquals(listOf(50000L,30000L,100000L),minors(c))
        assertEquals(listOf("fuel","groceries"),c.take(2).map { it.categoryId })
        assertEquals(null,c[2].kind);assertTrue("deposit_direction_review" in c[2].issues)
    }
    @Test fun selfCorrectionKeepsBothAmountsFlaggedNeverDropsOrMerges() {
        val c=parse("gas 500 EGP no sorry 400 EGP, groceries 300 EGP")
        assertEquals(listOf(50000L,40000L,30000L),minors(c))
        assertTrue(c[0].issues.containsAll(setOf("possible_self_correction","multiple_amounts_require_review")))
        assertTrue("possible_self_correction" in c[1].issues)
        assertFalse("possible_self_correction" in c[2].issues)
    }
    @Test fun repeatedAmountIsFlaggedNeverCollapsed() {
        val c=parse("gas 500 EGP 500 EGP groceries 300 EGP")
        assertEquals(listOf(50000L,50000L,30000L),minors(c))
        assertTrue("repeated_amount_in_recording" in c[0].issues&&"repeated_amount_in_recording" in c[1].issues)
        val d=parse("I paid 500 EGP for gas, 500 EGP for gas")
        assertEquals(2,d.size);assertTrue(d.all { "repeated_amount_in_recording" in it.issues })
    }
    @Test fun depositWordNeverBecomesIncomeOrExpense() {
        for(t in listOf("deposit 1000 from bank account","I paid 1000 deposit","deposited 1000 into bank account","إيداع 1000 من الحساب")) {
            val c=parse(t);assertEquals(t,1,c.size);assertNull(t,c[0].kind);assertTrue(t,"deposit_direction_review" in c[0].issues)
        }
        // bank notification wording keeps its existing income meaning
        assertEquals(EntryKind.INCOME,parse("تم ايداع 1000 جنيه راتب").single().kind)
    }
    @Test fun nothingIsSilentlyDroppedAcrossClauses() {
        val text="gas 500 EGP, groceries 300 EGP, dinner 250 EGP, coffee 40 EGP"
        val c=parse(text)
        assertEquals(listOf(50000L,30000L,25000L,4000L),minors(c))
        assertTrue(c.all { "multiple_amounts_require_review" !in it.issues })
    }
    @Test fun ambiguousClauseAttachmentIsFlaggedNotGuessed() {
        val c=parse("500 EGP, for gas, 300 EGP groceries")
        assertEquals(listOf(50000L,30000L),minors(c))
        assertTrue("a trailing words-only clause joins the previous amount and is flagged","clause_attachment_review" in c[0].issues)
    }
    @Test fun twoAccountsKeepAccountAndCurrencyAmbiguousPerClause() {
        val c=parse("gas 500, groceries 300",listOf(bank,cash))
        assertTrue(c.all { "account_ambiguous" in it.issues })
    }
    @Test fun singleAmountSentenceBehaviorUnchanged() {
        val c=parse("I paid 250 EGP dinner credit card; I paid 70 EGP taxi debit")
        assertEquals(2,c.size)
        assertTrue(parse("Paid EGP 25 coffee").single().issues.none { it.startsWith("clause_") })
    }
}

class RawAmountCaptureTest {
    private val categories=listOf(Category("fuel","Fuel","وقود","car","#8DB7F2",listOf("gas")))
    private val bank=Account("bank","Bank",Currency.EGP,AccountType.ASSET)
    private val usd=Account("usd","Dollar",Currency.USD,AccountType.ASSET)
    private fun parse(t:String)=FinancialParser.parse(t,listOf(bank,usd),emptyList(),categories)
    @Test fun numberWithoutCurrencyKeepsRawNumberButNeverGuessesCurrencyOrAmount() {
        val c=parse("gas 500, gas 12.50").also { assertEquals(2,it.size) }
        assertEquals(listOf("500","12.50"),c.map { it.rawAmount })
        assertTrue(c.all { it.amount==null&&"currency_not_stated" in it.issues&&"amount_or_currency_unknown" in it.issues })
    }
    @Test fun statedCurrencyUsesAmountAndNoRawNumber() {
        val c=parse("gas 500 EGP").single()
        assertEquals(50000L,c.amount?.minor);assertNull(c.rawAmount);assertFalse("currency_not_stated" in c.issues)
    }
    @Test fun spokenNumberWithoutCurrencyIsPreservedExactly() {
        val c=parse("gas two hundred and fifty")
        assertEquals(listOf("250"),c.map { it.rawAmount })
    }
}

class CaptureHardeningTest {
    private val categories=listOf(Category("fuel","Fuel","وقود","car","#8DB7F2",listOf("gas")),Category("food","Food","الطعام","food","#D9B76A",listOf("dinner","coffee")))
    private val bank=Account("bank","Bank",Currency.EGP,AccountType.ASSET)
    private val instruments=listOf(Instrument("bank",PaymentMethod.DEBIT,"4821",listOf("bank account")))
    private fun parse(t:String,split:Boolean=true)=FinancialParser.parse(t,listOf(bank),instruments,categories,emptyMap(),split)

    // F1: attached-waw cut before حولت must come with the transfer vocabulary
    @Test fun arabicTransferVerbIsRecognizedWhereTheClauseIsCut() {
        val c=parse("دفعت 500 جنيه بنزين وحولت 300 جنيه")
        assertEquals(2,c.size)
        assertNull(c[1].kind);assertTrue("transfer_requires_source_and_destination" in c[1].issues)
        assertNotNull(c[0].kind)
    }
    // F2: the bank-income wording must stay income whatever whitespace the transcript has
    @Test fun bankDepositNoticeStaysIncomeWithAnyWhitespaceOrHamza() {
        for(t in listOf("تم ايداع 1000 جنيه راتب","تم  ايداع 1000 جنيه راتب","تم   ايداع 1000 جنيه راتب","تم\u00A0ايداع 1000 جنيه راتب","تم\tايداع 1000 جنيه راتب","تم إيداع 1000 جنيه راتب","تم ـ ايداع 1000 جنيه راتب")) {
            val c=parse(t).single()
            assertEquals(t,EntryKind.INCOME,c.kind);assertFalse(t,"deposit_direction_review" in c.issues)
        }
        assertNull("not preceded by تم: review",parse("ايداع 1000 جنيه").single().kind)
    }
    // F3: notification text with a balance after a comma never makes a spurious candidate; SMS keeps old whole-message behavior
    @Test fun balanceAfterCommaIsNotACandidateAndSmsPathIsUnsplit() {
        for(split in listOf(true,false)) {
            val c=parse("I paid EGP 250 dinner debit ending 4821, available balance EGP 1,000",split)
            assertEquals("split=$split",listOf(25000L),c.map { it.amount?.minor })
        }
        val sms=parse("I paid EGP 250 dinner debit ending 4821, balance EGP 1,000",false).single()
        assertTrue("SMS path: candidate text is the whole message part so approved templates still match",sms.text.contains("balance"))
        val voice=parse("I paid EGP 250 dinner debit ending 4821, balance EGP 1,000",true)
        assertEquals(1,voice.size)
    }
    @Test fun smsTemplateStillTrustsTheUnsplitMessage() {
        val text="I paid EGP 250 dinner debit ending 4821, balance EGP 1,000"
        val c=parse(text,false).single()
        val t=SmsTemplate("BANK",SmsTemplate.shape(c.text),"bank",Currency.EGP,EntryKind.EXPENSE,"food")
        assertNotNull(t.trusted(c,"BANK"))
    }
    // F4: fidelity guard
    @Test fun tamperedClauseSetFallsBackToTheWholeText() {
        val part="gas 500 EGP, groceries 300 EGP"
        val good=FinancialParser.clauseSplitForTest(part)
        assertEquals(2,good.size);assertEquals(part.filterNot(Char::isWhitespace),good.joinToString("") { it.first }.filterNot(Char::isWhitespace))
        val lossy=FinancialParser.guardedClauses(part,listOf("gas 500 EGP," to false,"groceries" to false))
        assertEquals(listOf(Triple(part,false,false)),lossy)
        assertEquals(listOf(Triple(part,false,false)),FinancialParser.guardedClauses(part,listOf(part to false)))
    }
    @Test fun clauseSplitNeverLosesTextOrAnAmountOnGeneratedInput() {
        val rnd=java.util.Random(20261124)
        val words=listOf("gas","groceries","وقود","coffee","for","on","and","then","و","ثم","paid","دفعت","no","sorry","actually","deposit","from","bank account")
        val seps=listOf(" ",", ","، ","; "," and "," و "," then ")
        repeat(400) {
            val n=1+rnd.nextInt(5);val nums=ArrayList<String>();val sb=StringBuilder()
            repeat(n) { i ->
                if(i>0)sb.append(seps[rnd.nextInt(seps.size)])
                repeat(rnd.nextInt(3)) { sb.append(words[rnd.nextInt(words.size)]).append(' ') }
                val num=(100+rnd.nextInt(900)).toString()+" EGP";nums+=num;sb.append(num)
            }
            val text=sb.toString()
            val whole=FinancialParser.parse(text,listOf(bank),instruments,categories,emptyMap(),false)
            val split=FinancialParser.parse(text,listOf(bank),instruments,categories)
            assertEquals("amount count must be identical with and without splitting: $text",whole.size,split.size)
            assertEquals("same amounts in same order: $text",whole.map { it.amount?.minor ?: -1L }.sorted(),split.map { it.amount?.minor ?: -1L }.sorted())
            assertEquals(nums.size,split.size)
            assertTrue("every candidate text is non-empty: $text",split.all { it.text.isNotBlank() })
            val joined=split.map { it.text }.distinct().joinToString(" ").filterNot(Char::isWhitespace)
            assertTrue("every amount is inside some candidate text: $text",nums.all { it.filterNot(Char::isWhitespace).let { x->joined.contains(x) } })
        }
    }
    @Test fun newlineInsideBankWordingIsSafeReviewNeverIncome() {
        val c=parse("تم\nايداع 1000 جنيه راتب")
        assertTrue(c.none { it.kind==EntryKind.INCOME })
        assertTrue(c.any { it.amount!=null })
    }
}
