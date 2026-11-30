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
    val accountId: String?,val categoryId: String?,val issues: Set<String>,val evidenceStart: Int,val evidenceEnd: Int
) {
    fun canAutoPost(trustedSource: Boolean,verifiedParser: Boolean,duplicate: Boolean): Boolean =
        trustedSource && verifiedParser && !duplicate && issues.isEmpty() && amount!=null && amount.minor>0 && kind!=null && accountId!=null && categoryId!=null
}
object FinancialParser {
    // A past purchase can be an expense draft, but denials, plans and counterfactuals
    // must stay reviewable. Arabic speech often joins a verb directly to digits.
    private val purchaseReviewPattern=Regex("\\b(?:not|never|didn t|didnt|haven t|havent|hasn t|hasnt|hadn t|hadnt)(?: [\\p{L}]+){0,3} (?:pay|paid|spend|spent|buy|bought|purchase|purchased)\\b|\\b(?:will|would|may|might|could|should)(?: have)? (?:pay|paid|spend|spent|buy|bought|purchase|purchased)\\b|\\b(?:going to|plan to|planning to|want to|need to) (?:buy|purchase)\\b|(?:^| )(?:ما اشتريتش|ماشتريتش|مشتريتش|ما اشتريت|مااشتريت|ما صرفتش|ماصرفتش|مصرفتش|ما دفعتش|مادفعتش|مدفعتش|هشتري|هاشتري|حشتري|حاشتري|هصرف|هاصرف|حاصرف|حصرف|هدفع|هادفع|حدفع|حادفع)(?= |\\p{N}|$)|(?:^| )مش(?: [\\p{L}]+){0,4} (?:اشتريت|صرفت|دفعت)(?= |\\p{N}|$)")
    private enum class AmountUnit { NONE, MAJOR, MINOR }
    private data class AmountToken(val value:String,val code:Currency?,val start:Int,val end:Int,val uncertain:Boolean=false,val unit:AmountUnit=AmountUnit.NONE)
    private val amountPattern=Regex("(?i)(?:(?<![\\p{L}\\p{N}])(EGP|EUR|USD|pounds?|euros?|dollars?|piastres?|cents?|جنيهات|جنيه|قروش|قرش|يورو|دولار|€|\\$)(?!\\p{L})\\s*)?(\\d{1,3}(?:,\\d{3})+(?:\\.\\d{1,2})?|\\d+(?:\\.\\d{1,2})?)(?:\\s*(EGP|EUR|USD|pounds?|euros?|dollars?|piastres?|cents?|جنيهات|جنيه|قروش|قرش|يورو|دولار|€|\\$)(?!\\p{L}))?")
    fun fingerprint(text: String): String = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    private fun currency(code: String): Currency? = when(code.lowercase(Locale.ROOT)) { "egp","pound","pounds","جنيه","جنيهات","قرش","قروش","piastre","piastres" -> Currency.EGP;"eur","euro","euros","يورو","€" -> Currency.EUR;"usd","dollar","dollars","دولار","$" -> Currency.USD;else->null }
    private fun amountUnit(unit:String):AmountUnit = when(unit.lowercase(Locale.ROOT)) {
        "قرش","قروش","piastre","piastres","cent","cents" -> AmountUnit.MINOR
        else -> if(currency(unit)!=null)AmountUnit.MAJOR else AmountUnit.NONE
    }
    private fun amountValue(value:String,unit:AmountUnit)=if(unit==AmountUnit.MINOR)value.toBigDecimal().movePointLeft(2).toPlainString()else value
    /** Combine only explicit whole major units + sub-unit fraction, with a connector.
     * Other pairs remain separate candidates requiring review, never guessed sums. */
    private fun compoundAmounts(text:String,tokens:List<AmountToken>):List<AmountToken> {
        val result=mutableListOf<AmountToken>();var index=0
        while(index<tokens.size) {
            val major=tokens[index];val minor=tokens.getOrNull(index+1)
            if(minor!=null&&major.end<=minor.start&&major.unit==AmountUnit.MAJOR&&minor.unit==AmountUnit.MINOR&&
                major.code!=null&&(minor.code==null||minor.code==major.code)&&!major.uncertain&&!minor.uncertain) {
                val gap=text.substring(major.end,minor.start)
                val first=CategoryResolver.normalize(text.substring(minor.start,minor.end)).substringBefore(' ')
                val connected=Regex("(?i)\\s*(?:and|و)\\s*").matches(gap)||
                    gap.isBlank()&&first.startsWith("و")&&first !in setOf("واحد","واحدة")
                val whole=major.value.toBigDecimal();val fraction=minor.value.toBigDecimal()
                if(connected&&whole.stripTrailingZeros().scale()<=0&&fraction.signum()>=0&&
                    fraction<java.math.BigDecimal.ONE&&fraction.stripTrailingZeros().scale()<=2) {
                    result+=major.copy(value=(whole+fraction).toPlainString(),end=minor.end)
                    index+=2;continue
                }
            }
            result+=major;index++
        }
        return result
    }
    fun parse(text: String,accounts: List<Account>,instruments: List<Instrument>,categories: List<Category>,learned: Map<String,String> = emptyMap()): List<CaptureCandidate> {
        val validInstruments=instruments.filter { i->accounts.any(i::supports) }
        val normalized=Digits.normalize(text)
        val parts=Regex("(?i)(?<=;)|(?<=؛)|(?<=\\n)|(?=\\b(?:I paid|I spent|I received)\\b)|(?=(?:ودفعت|واستلمت))").split(normalized).filter { it.isNotBlank() }
        var offset=0
        return parts.flatMap { part ->
            val start=normalized.indexOf(part,offset).coerceAtLeast(offset);offset=start+part.length
            val n=CategoryResolver.normalize(part)
            // Account names such as "Salary bank" are not income evidence when explicitly
            // named after from/with/using/من. Mask only that bounded context, not free text.
            val accountNames=(accounts.map { it.name }+validInstruments.flatMap { it.aliases })
                .map(CategoryResolver::normalize).filter { it.length in 2..80 }.distinct().sortedByDescending { it.length }
            val intentText=accountNames.fold(n) { value,name ->
                Regex("(?:^| )((?:from|with|using|من) )${Regex.escape(name)}(?= |$)")
                    .replace(value) { match -> " "+match.groupValues[1] }
            }
            val notSettled=Regex("(?i)\\b(?:declined|rejected|failed|pending|preauthori[sz](?:ation|ed)|authori[sz]ation|unsuccessful|cancelled|canceled)\\b|مرفوض|رفض|فشل|قيد الانتظار|معلق|حجز مؤقت|الغاء|إلغاء").containsMatchIn(intentText)
            val refund=Regex("(?i)\\b(?:refund(?:ed)?|cashback|reimbursement|reimbursed)\\b|استرداد|مسترد|مرتجع|كاش باك").containsMatchIn(intentText)
            val negated=Regex("(?i)\\b(?:not paid|not spent|did(?: not|n t|nt) (?:pay|spend)|have not (?:paid|spent)|haven t (?:paid|spent)|do not log|don t (?:log|add)|tomorrow|will (?:pay|spend))\\b|(?:^| )(?:ما دفعتش|لم ادفع|لن ادفع|ما دفعت|ما صرفتش|ما صرفت|مدفعتش|مصرفتش|مش دفعت|لسه مدفعتش|هدفع|هصرف|بكره|بكرة|سوف|مش مسجل)(?: |$)").containsMatchIn(intentText)||purchaseReviewPattern.containsMatchIn(intentText)
            val income=Regex("(?i)\\b(?:received|credited|salary|income)\\b|استلمت|تم ايداع|تم إيداع|راتب|مرتب").containsMatchIn(intentText)
            val outgoing=Regex("(?i)\\b(?:paid|spent|bought|purchased|purchase|withdrawal|debited)\\b|دفعت|شراء|خصم|سداد|(?:^| )(?:و)?(?:اشتريت|صرفت)(?= |\\p{N}|$)").containsMatchIn(intentText)
            val ownTransfer=Regex("(?i)own account|between my accounts|transfer|withdrawal|تحويل|سحب").containsMatchIn(intentText)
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
            val digits=amountPattern.findAll(part).filter { !excluded(it.range.first,it.groupValues[2].replace(",","")) }.map { m->
                val prefix=m.groupValues[1];val suffixUnit=m.groupValues[3];val explicit=prefix.ifBlank { suffixUnit }
                val unit=amountUnit(explicit)
                val conflict=prefix.isNotBlank()&&suffixUnit.isNotBlank()&&
                    (amountUnit(prefix)!=amountUnit(suffixUnit)||currency(prefix)!=currency(suffixUnit))
                AmountToken(amountValue(m.groupValues[2].replace(",",""),unit),currency(explicit),m.range.first,m.range.last+1,conflict,unit)
            }.toList()
            val spoken=NumberWords.find(part).filter { !excluded(it.start,it.value.toPlainString()) }.map { number->
                val after=part.substring(number.end);val before=part.substring(0,number.start)
                val suffixMatch=Regex("(?i)^\\s*(EGP|EUR|USD|pounds?|euros?|dollars?|piastres?|cents?|جنيهات|جنيه|قروش|قرش|يورو|دولار|€)(?!\\p{L})").find(after)
                val prefixMatch=Regex("(?i)(?<![\\p{L}\\p{N}])(EGP|EUR|USD|€)\\s*$").find(before)
                val suffixUnit=suffixMatch?.groupValues?.get(1).orEmpty();val prefix=prefixMatch?.groupValues?.get(1).orEmpty()
                val explicit=suffixUnit.ifBlank { prefix };val unit=amountUnit(explicit)
                val conflict=prefix.isNotBlank()&&suffixUnit.isNotBlank()&&
                    (amountUnit(prefix)!=amountUnit(suffixUnit)||currency(prefix)!=currency(suffixUnit))
                AmountToken(amountValue(number.value.toPlainString(),unit),currency(explicit),prefixMatch?.range?.first?:number.start,
                    number.end+(suffixMatch?.value?.length?:0),number.ambiguous||conflict,unit)
            }
            val all=compoundAmounts(part,(digits+spoken).sortedBy { it.start })
            all.map { m ->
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
                    if(amount==null||amount.minor<=0)add("amount_or_currency_unknown")
                    if(account==null)add("account_ambiguous")
                    if(category==null&&(!income||refund))add("category_unknown")
                    if(!refund&&income==outgoing)add("intent_ambiguous")
                    if(invalidMapping)add("instrument_mapping_invalid")
                    if(methods.size>1||matching.map { it.method }.distinct().size>1||matching.map { it.accountId }.distinct().size>1||method!=null&&methods.isNotEmpty()&&method !in methods)add("method_conflict")
                    if(suffix!=null&&matching.none { Digits.normalize(it.suffix.orEmpty())==suffix })add("unknown_card_suffix")
                }
                CaptureCandidate(fingerprint("$start:${m.start}:$part"),part.trim(),amount,
                    if(notSettled||ownTransfer||cardCredit)null else if(refund)EntryKind.REFUND else if(income&&!outgoing)EntryKind.INCOME else if(outgoing&&!income)EntryKind.EXPENSE else null,
                    method,account?.id,if(income&&!refund&&!cardCredit)"income" else category,issues,start+m.start,start+m.end)
            }
        }
    }
}
