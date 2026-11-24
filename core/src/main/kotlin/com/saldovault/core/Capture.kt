package com.saldovault.core

import java.security.MessageDigest
import java.text.Normalizer
import java.util.Locale

data class Category(val id: String, val english: String, val arabic: String, val icon: String, val accent: String, val aliases: List<String>, val parentId:String?=null, val notes:String="",val archivedAt:Long?=null,val revision:Int=1)
data class CategoryMatch(val categoryId: String?, val alternatives: List<String>, val evidence: String?)
object CategoryResolver {
    fun normalize(s: String): String = Normalizer.normalize(Digits.normalize(s),Normalizer.Form.NFKC).lowercase(Locale.ROOT)
        .replace(Regex("[\\u064B-\\u065F\\u0670\\u0640]"),"").replace(Regex("[أإآ]"),"ا").replace(Regex("[^\\p{L}\\p{N}]+")," ").trim()
    /** Strip only attached Arabic articles/prepositions for matching; never alter amount parsing. */
    private fun searchForm(s:String)=normalize(s).split(' ').joinToString(" ") { token->
        val prefix=listOf("وبال","وفال","وكال","ولل","وال","بال","فال","كال","لل","ال").firstOrNull { token.startsWith(it)&&token.length-it.length>=3 }
        if(prefix!=null)token.removePrefix(prefix)else token
    }
    fun containsPhrase(text:String,phrase:String):Boolean {
        val part=searchForm(phrase)
        return part.isNotBlank()&&Regex("(?:^| )${Regex.escape(part)}(?: |$)").containsMatchIn(searchForm(text))
    }
    fun resolve(text: String,categories: List<Category>,learned: Map<String,String> = emptyMap()): CategoryMatch {
        val n=normalize(text)
        learned[n]?.let { id ->
            return if(categories.any { it.id==id&&it.archivedAt==null })CategoryMatch(id,listOf(id),n)
            else CategoryMatch(null,emptyList(),n)
        }
        val search=searchForm(text)
        // Seeded merchant aliases are fallbacks; competing explicit meanings need review.
        val merchants=setOf("carrefour","كارفور","uber","اوبر","netflix")
        val active=categories.filter { it.archivedAt==null }
        fun matches(generic:Boolean)=active.mapNotNull { c ->
            val phrases=c.aliases.filter { (searchForm(it) in merchants)==generic }+if(generic)emptyList()else listOf(c.english,c.arabic)
            phrases.map(::searchForm).filter { it.isNotBlank() }
                .filter { Regex("(?:^| )${Regex.escape(it)}(?: |$)").containsMatchIn(search) }.maxByOrNull { it.length }?.let { c.id to it }
        }.sortedByDescending { it.second.length }
        val found=matches(false).ifEmpty { matches(true) }
        val alternatives=found.map { it.first }.distinct()
        return CategoryMatch(alternatives.singleOrNull(),alternatives,found.firstOrNull()?.second)
    }
}
enum class PaymentMethod { CASH, DEBIT, CREDIT }
data class Instrument(val accountId: String,val method: PaymentMethod,val suffix: String? = null,val aliases: List<String> = emptyList()) {
    fun supports(account:Account)=account.id==accountId&&account.type==if(method==PaymentMethod.CREDIT)AccountType.LIABILITY else AccountType.ASSET
    fun validate(account:Account) {
        require(supports(account)) { "Use cash or debit with an asset account, and credit with a liability." }
        require(suffix.isNullOrBlank()||Digits.normalize(suffix).matches(Regex("\\d{4}"))) { "Use only the last four card digits." }
        require(aliases.size<=100&&aliases.all { alias->
            val normalized=CategoryResolver.normalize(alias)
            alias.isNotBlank()&&alias.length<=80&&alias.any(Char::isLetter)&&normalized.count(Char::isDigit)<=4&&
                !Regex("(?i)\\b(?:cvv|cvc|pin|password|passcode)\\b|كلمة (?:المرور|السر)|الرقم السري").containsMatchIn(normalized)
        }) { "Use short nicknames, without card numbers, PINs or passwords." }
    }
}
data class CaptureCandidate(
    val fingerprint: String,val text: String,val amount: Money?,val kind: EntryKind?,val method: PaymentMethod?,
    val accountId: String?,val categoryId: String?,val issues: Set<String>,val evidenceStart: Int,val evidenceEnd: Int,
    /** The number as heard when no currency could be grounded (amount stays null). Never a guess at currency. */
    val rawAmount: String? = null
) {
    fun canAutoPost(trustedSource: Boolean,verifiedParser: Boolean,duplicate: Boolean): Boolean =
        trustedSource && verifiedParser && !duplicate && issues.isEmpty() && amount!=null && amount.minor>0 && kind!=null && accountId!=null && categoryId!=null
}
object FinancialParser {
    private data class AmountToken(val value:String,val code:Currency?,val start:Int,val end:Int,val uncertain:Boolean=false)
    private val amountPattern=Regex("(?i)(?:(EGP|EUR|USD|pounds?|euros?|dollars?|جنيهات|جنيه|يورو|دولار|€|\\$)\\s*)?(\\d{1,3}(?:,\\d{3})+(?:\\.\\d{1,2})?|\\d+(?:\\.\\d{1,2})?)(?:\\s*(EGP|EUR|USD|pounds?|euros?|dollars?|جنيهات|جنيه|يورو|دولار|€|\\$))?")
    fun fingerprint(text: String): String = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    private fun currency(code: String): Currency? = when(code.lowercase(Locale.ROOT)) { "egp","pound","pounds","جنيه","جنيهات" -> Currency.EGP;"eur","euro","euros","يورو","€" -> Currency.EUR;"usd","dollar","dollars","دولار","$" -> Currency.USD;else->null }
    fun parse(text: String,accounts: List<Account>,instruments: List<Instrument>,categories: List<Category>,learned: Map<String,String> = emptyMap(),splitClauses: Boolean = true): List<CaptureCandidate> {
        val validInstruments=instruments.filter { i->accounts.any(i::supports) }
        val normalized=Digits.normalize(text)
        val parts=Regex("(?i)(?<=;)|(?<=؛)|(?<=\\n)|(?=\\b(?:I paid|I spent|I received)\\b)|(?=(?:ودفعت|واستلمت))").split(normalized).filter { it.isNotBlank() }.flatMap { if(splitClauses)clauseSplit(it)else listOf(Triple(it,false,false)) }
        var offset=0
        var carryOutgoing=false
        val raw=parts.flatMap { (part,attachmentReview,soft) ->
            val start=normalized.indexOf(part,offset).coerceAtLeast(offset);offset=start+part.length
            val n=CategoryResolver.normalize(part)
            val notSettled=Regex("(?i)\\b(?:declined|rejected|failed|pending|preauthori[sz](?:ation|ed)|authori[sz]ation|unsuccessful|cancelled|canceled)\\b|مرفوض|رفض|فشل|قيد الانتظار|معلق|حجز مؤقت|الغاء|إلغاء").containsMatchIn(n)
            val refund=Regex("(?i)\\b(?:refund(?:ed)?|cashback|reimbursement|reimbursed)\\b|استرداد|مسترد|مرتجع|كاش باك").containsMatchIn(n)
            val negated=Regex("(?i)\\b(?:not paid|didn t pay|do not log|tomorrow|will pay|maybe)\\b|ما دفعتش|لم ادفع|بكره|بكرة|سوف|مش مسجل").containsMatchIn(n)
            val income=Regex("(?i)\\b(?:received|credited|salary|income)\\b|استلمت|تم ايداع|تم إيداع|راتب|مرتب").containsMatchIn(n)
            val outgoing=Regex("(?i)\\b(?:paid|spent|purchase|withdrawal|debited)\\b|دفعت|شراء|خصم|سداد").containsMatchIn(n)
            val ownTransfer=Regex("(?i)own account|between my accounts|transfer|withdrawal|تحويل|حولت|سحب").containsMatchIn(n)
            val deposit=Regex("(?i)\\bdeposit(?:s|ed|ing)?\\b|(?<!تم )ايداع|اودعت|ودعت").containsMatchIn(n)
            // An elliptical later clause ("I paid 500 for gas, 300 for groceries") may inherit ONLY an explicit outgoing verb
            // from the previous clause of the same sentence, and only when it has no other intent cue. It stays flagged.
            val inherited=soft&&carryOutgoing&&!outgoing&&!income&&!refund&&!deposit&&!ownTransfer&&!notSettled&&!negated
            val outgoingEff=outgoing||inherited
            carryOutgoing=outgoingEff&&!income&&!deposit&&!ownTransfer
            val methods=buildSet { if(Regex("(?i)\\bcash\\b|كاش|نقدي").containsMatchIn(n))add(PaymentMethod.CASH)
                if(Regex("(?i)\\bdebit(?: card)?\\b|خصم مباشر").containsMatchIn(n))add(PaymentMethod.DEBIT)
                if(Regex("(?i)\\bcredit card\\b|بطاقة ائتمان|بالائتمان").containsMatchIn(n))add(PaymentMethod.CREDIT) }
            val suffix=Regex("(?i)(?:ending|ends|آخر|تنتهي|منتهية|\\*{2,})\\s*(\\d{4})").find(part)?.groupValues?.get(1)
            val matching=instruments.filter { i -> suffix!=null&&Digits.normalize(i.suffix.orEmpty())==suffix || i.aliases.any { a -> CategoryResolver.containsPhrase(part,a) } }
            val invalidMapping=matching.any { it !in validInstruments }
            val explicitAccount=matching.map { it.accountId }.distinct().singleOrNull()
            val method=matching.map { it.method }.distinct().singleOrNull() ?: methods.singleOrNull()
            val possible=accounts.filter { !invalidMapping&&it.type in Ledger.userTypes && !it.archived }.filter { a ->
                if(explicitAccount!=null) a.id==explicitAccount else when(method) { PaymentMethod.CREDIT -> a.type==AccountType.LIABILITY;PaymentMethod.DEBIT -> a.type==AccountType.ASSET&&validInstruments.any { it.accountId==a.id&&it.method==method };PaymentMethod.CASH -> validInstruments.any { it.accountId==a.id&&it.method==method };else -> false }
            }
            val category=CategoryResolver.resolve(part,categories,learned).categoryId
            val dates=CaptureDates.datePattern.findAll(part).map { it.range }.toList()
            fun excluded(start:Int,value:String):Boolean {
                val before=part.substring(maxOf(0,start-25),start).lowercase(Locale.ROOT)
                return dates.any { start in it }||suffix!=null&&value==suffix||Regex("(?i)(balance|available|رصيد|المتاح|ending|ref(?:erence)?|transaction id|auth code|مرجع|رقم العملية)\\s*[:=#]?\\s*$").containsMatchIn(before)
            }
            val digits=amountPattern.findAll(part).filter { !excluded(it.range.first,it.groupValues[2].replace(",","")) }.map { m->AmountToken(m.groupValues[2].replace(",",""),currency(m.groupValues[1].ifBlank { m.groupValues[3] }),m.range.first,m.range.last+1) }.toList()
            val spoken=NumberWords.find(part).filter { !excluded(it.start,it.value.toPlainString()) }.map { number->
                val after=part.substring(number.end);val before=part.substring(0,number.start)
                val unit=Regex("(?i)^\\s*(EGP|EUR|USD|pounds?|euros?|dollars?|جنيهات|جنيه|يورو|دولار|€|قرش|قروش|cents?)").find(after)?.groupValues?.get(1)
                val prefix=Regex("(?i)(EGP|EUR|USD|€)\\s*$").find(before)?.groupValues?.get(1)
                val cents=unit in listOf("قرش","قروش","cent","cents")
                AmountToken((if(cents)number.value.movePointLeft(2)else number.value).toPlainString(),if(unit in listOf("قرش","قروش"))Currency.EGP else currency(unit?:prefix?:""),number.start,number.end,number.ambiguous)
            }
            val all=(digits+spoken).sortedBy { it.start }
            val correctionIndexes=HashSet<Int>();val repeatIndexes=HashSet<Int>()
            for(i in 0 until all.size-1) {
                val gap=part.substring(minOf(all[i].end,all[i+1].start),all[i+1].start)
                val g=CategoryResolver.normalize(gap)
                val sameValue=all[i].value==all[i+1].value
                if(sameValue&&g.replace(Regex("\\band\\b|و"),"").isBlank())repeatIndexes+=listOf(i,i+1)
                else if(correctionCue.containsMatchIn(g)){correctionIndexes+=listOf(i,i+1)}
            }
            all.mapIndexed { index,m ->
                val code=m.code
                val candidateAccounts=possible.filter { code==null||it.currency==code }
                val account=candidateAccounts.singleOrNull()
                val cardCredit=income&&!refund&&account?.type==AccountType.LIABILITY
                val cur=code?:account?.currency
                val amount=cur?.let { runCatching { Money.parse(m.value,it) }.getOrNull() }
                val issues=buildSet {
                    if(negated)add("negation_or_future_intent")
                    if(notSettled)add("not_a_confirmed_payment")
                    if(cardCredit)add("card_credit_requires_refund_or_transfer")
                    if(m.uncertain)add("number_phrase_needs_review")
                    if(all.size!=1)add("multiple_amounts_require_review")
                    if(ownTransfer)add("transfer_requires_source_and_destination")
                    if(deposit)add("deposit_direction_review")
                    if(attachmentReview)add("clause_attachment_review")
                    if(index in correctionIndexes)add("possible_self_correction")
                    if(index in repeatIndexes)add("repeated_amount_in_recording")
                    if(amount==null||amount.minor<=0)add("amount_or_currency_unknown")
                    if(amount==null&&cur==null&&runCatching { java.math.BigDecimal(m.value).signum()>0 }.getOrDefault(false))add("currency_not_stated")
                    if(account==null)add("account_ambiguous")
                    if(category==null&&(!income||refund))add("category_unknown")
                    if(!refund&&income==outgoingEff)add("intent_ambiguous")
                    if(inherited)add("intent_inherited_from_previous_clause")
                    if(invalidMapping)add("instrument_mapping_invalid")
                    if(methods.size>1||matching.map { it.method }.distinct().size>1||matching.map { it.accountId }.distinct().size>1||method!=null&&methods.isNotEmpty()&&method !in methods)add("method_conflict")
                    if(suffix!=null&&matching.none { Digits.normalize(it.suffix.orEmpty())==suffix })add("unknown_card_suffix")
                }
                CaptureCandidate(fingerprint("$start:${m.start}:$part"),part.trim(),amount,
                    if(notSettled||ownTransfer||cardCredit||deposit)null else if(refund)EntryKind.REFUND else if(income&&!outgoingEff)EntryKind.INCOME else if(outgoingEff&&!income)EntryKind.EXPENSE else null,
                    method,account?.id,if(income&&!refund&&!cardCredit)"income" else category,issues,start+m.start,start+m.end,if(amount==null&&cur==null)m.value.takeIf { v->runCatching { java.math.BigDecimal(v).signum()>0 }.getOrDefault(false) } else null)
            }
        }
        // Identical amount+category+currency more than once in ONE recording: keep every candidate, flag all of them.
        val keyed=raw.mapIndexedNotNull { i,c -> c.amount?.let { i to Triple(it.minor,it.currency,c.categoryId) } }
        val repeated=keyed.groupBy({ it.second },{ it.first }).values.filter { it.size>1 }.flatten().toSet()
        return raw.mapIndexed { i,c -> if(i in repeated&&"repeated_amount_in_recording" !in c.issues)c.copy(issues=c.issues+"repeated_amount_in_recording") else c }
    }
    private val correctionCue=Regex("(?i)\\b(?:actually|i mean|sorry|no wait|wait no|scratch that|correction|make that|rather|no no|no)\\b|قصدي|اقصد|لا لا|تصحيح|بل|(?:^| )لا(?: |$)")
    private val clauseWord=Regex("(?i)(?<=\\s)(?:and|then|plus|also|ثم|و)(?=\\s)|(?<=\\s)و(?=\\d)|(?<=\\s)و(?=[إا]يداع|[أا]ودعت|حولت)")
    /**
     * Split one part into per-amount clauses at commas, "and/then/plus/also", ثم and a standalone و, never inside a number
     * (1,000 or "one hundred and fifty"). A clause without an amount joins the previous clause and is flagged for review.
     * If the cut would not leave at least two amount-bearing clauses the part is returned whole (the old behavior).
     */
    private fun clauseSplit(part:String):List<Triple<String,Boolean,Boolean>> {
        val amounts=(amountPattern.findAll(part).map { it.range.first to it.range.last+1 }+NumberWords.find(part).map { it.start to it.end }).sortedBy { it.first }.toList()
        if(amounts.size<2)return listOf(Triple(part,false,false))
        fun insideNumber(pos:Int)=amounts.any { pos>it.first&&pos<it.second }
        val cuts=sortedSetOf<Int>()
        for(i in part.indices) if(part[i] in ",،") { if(!(i>0&&part[i-1].isDigit()&&i+1<part.length&&part[i+1].isDigit())&&!insideNumber(i+1))cuts+=i+1 }
        for(m in clauseWord.findAll(part)) if(!insideNumber(m.range.first))cuts+=m.range.first
        if(cuts.isEmpty())return listOf(Triple(part,false,false))
        val bounds=listOf(0)+cuts.filter { it>0&&it<part.length }+listOf(part.length)
        val raw=bounds.zipWithNext().map { (a,b)->part.substring(a,b) }.filter { it.isNotBlank() }
        val merged=ArrayList<Pair<String,Boolean>>()
        var pendingLead:String?=null
        for(seg in raw) {
            val hasAmount=Regex("\\d").containsMatchIn(seg)||NumberWords.find(seg).isNotEmpty()
            if(hasAmount) {merged+=((pendingLead.orEmpty()+seg) to (pendingLead!=null));pendingLead=null}
            else if(merged.isNotEmpty())merged[merged.lastIndex]=merged.last().let { (t,f)->(t+seg) to (f||seg.any(Char::isLetter)) }
            else pendingLead=(pendingLead.orEmpty())+seg
        }
        if(pendingLead!=null&&merged.isNotEmpty())merged[0]=(pendingLead+merged[0].first) to true
        return guardedClauses(part,merged)
    }
    /** Fidelity guard: the clauses must reassemble to exactly the original text (ignoring whitespace) or the whole part is kept. */
    fun guardedClauses(part:String,merged:List<Pair<String,Boolean>>):List<Triple<String,Boolean,Boolean>> =
        if(merged.size>=2&&merged.joinToString("") { it.first }.filterNot(Char::isWhitespace)==part.filterNot(Char::isWhitespace))merged.mapIndexed { i,(t,f)->Triple(t,f,i>0) } else listOf(Triple(part,false,false))
    fun clauseSplitForTest(part:String)=clauseSplit(part)
}
