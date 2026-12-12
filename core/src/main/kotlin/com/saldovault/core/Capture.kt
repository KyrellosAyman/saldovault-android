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
    val rawAmount: String? = null,
    val currencyHint: Currency? = null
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
    private const val arabicMarks = "[\u064B-\u065F\u0670\u0640]"
    private val arabicCurrencyMarks = Regex(arabicMarks)
    private val spokenCurrency = "EGP|EUR|USD|US dollars?|pounds?|euros?|dollars?|piastres?|cents?|€|" +
        listOf("جنيهات", "جنيها", "جنيه", "جنية", "قروش", "قرشا", "قرش", "يورو", "دولارات", "دولارا", "دولار")
            .joinToString("|") { name -> name.map { Regex.escape(it.toString()) }.joinToString("$arabicMarks*") + "$arabicMarks*" }
    private fun currencyKey(unit: String) = arabicCurrencyMarks.replace(unit, "").lowercase(Locale.ROOT)
    private val amountPattern=Regex("(?i)(?:(?<![\\p{L}\\p{N}])($spokenCurrency|\\$)(?![\\p{L}\\p{M}])\\s*)?(\\d{1,3}(?:,\\d{3})+(?:\\.\\d{1,2})?|\\d+(?:\\.\\d{1,2})?)(?:\\s*($spokenCurrency|\\$)(?![\\p{L}\\p{M}]))?")
    // Match the entire numeric token in a diary, including malformed precision, instead of
    // treating its trailing digits as a second payment.
    private val diaryAmountPattern=Regex("(?i)(?:(?<![\\p{L}\\p{N}])($spokenCurrency|\\$)(?![\\p{L}\\p{M}])\\s*)?([+\\-−]?\\d+(?:[,.]\\d+)*)(?:\\s*($spokenCurrency|\\$)(?![\\p{L}\\p{M}]))?")
    private val validDiaryNumber=Regex("\\+?(?:\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.\\d{1,2})?")
    private val quantityAfter=Regex("(?iu)^\\s*(?:items?|pieces?|cups?|coffees|tickets?|meals?|books|bottles?|kilograms?|kg|km|kilometers?|kilometres?|litres?|liters?|hours?|minutes?|days?|weeks?|months?|years?|قطع|كوبايات|تذاكر|وجبات|زجاجات|كيلو|ساعات|دقايق|دقائق|ايام|أيام|شهور)(?=\\s|$|[,،.])")
    private val diaryTime=Regex("(?<!\\d)\\d{1,2}:\\d{2}(?::\\d{2})?(?!\\d)")
    private val diaryScale=Regex("(?iu)^\\s*(thousand(?:s)?|million(?:s)?|ألف|الف|آلاف|الاف|مليون|ملايين)(?![\\p{L}\\p{M}])")
    private val diaryFraction=Regex("(?iu)^\\s*(?:(?:and\\s+(?:a\\s+)?)|(?:و\\s*))(half|quarter|نص|نصف|ربع)(?![\\p{L}\\p{M}])")
    fun fingerprint(text: String): String = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    private fun currency(code: String): Currency? = when(currencyKey(code)) { "egp","pound","pounds","جنيه","جنية","جنيهات","جنيها","قرش","قرشا","قروش","piastre","piastres" -> Currency.EGP;"eur","euro","euros","يورو","€" -> Currency.EUR;"usd","us dollar","us dollars","dollar","dollars","دولار","دولارا","دولارات","$" -> Currency.USD;else->null }
    private fun amountUnit(unit:String):AmountUnit = when(currencyKey(unit)) {
        "قرش","قرشا","قروش","piastre","piastres","cent","cents" -> AmountUnit.MINOR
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
    fun parse(text: String,accounts: List<Account>,instruments: List<Instrument>,categories: List<Category>,learned: Map<String,String> = emptyMap(),splitClauses: Boolean = true,diaryHints:Boolean=false): List<CaptureCandidate> {
        val validInstruments=instruments.filter { i->accounts.any(i::supports) }
        val normalized=Digits.normalize(text)
        val boundaries=if(diaryHints)
            Regex("(?i)(?<=;)|(?<=؛)|(?<=\\n)|(?<=\\.)\\s+(?=[\\p{L}])|(?=\\b(?:and|then)\\s+(?:day before yesterday|yesterday|today|tomorrow)\\s+I (?:paid|spent|received|bought|ordered|earned)\\b)|(?=\\b(?:I paid|I spent|I received|I bought|I ordered|I earned)\\b)|(?=(?:ودفعت|واستلمت|واشتريت|وصرفت|وجبت|وقبضت))")
        else Regex("(?i)(?<=;)|(?<=؛)|(?<=\\n)|(?=\\b(?:I paid|I spent|I received)\\b)|(?=(?:ودفعت|واستلمت))")
        val fragments=boundaries.split(normalized).filter { it.isNotBlank() }
        val diaryStart=Regex("(?i)^(?:I paid|I spent|I received|I bought|I ordered|I earned)\\b|^(?:ودفعت|واستلمت|واشتريت|وصرفت|وجبت|وقبضت)")
        val contextualFragments=if(!diaryHints||!splitClauses)fragments else buildList<String> {
            for(fragment in fragments) {
                val previous=lastOrNull()
                val date=previous?.let { CaptureDates.resolve(it,java.time.Instant.EPOCH) }
                // A leading date is contextual evidence for the following payment, not its own clause.
                // Keep the split only after an actual payment or an explicit sentence boundary.
                if(previous!=null&&date!=null&&(date.date!=null||date.issues.isNotEmpty())&&
                    diaryStart.containsMatchIn(fragment.trimStart())&&!diaryStart.containsMatchIn(previous.trimStart())&&
                    previous.trimEnd().lastOrNull() !in listOf('.', ';', '؛', '!', '?')&&
                    amountTokens(previous,cardSuffix(previous),true).isEmpty())
                    set(lastIndex,previous+fragment)
                else add(fragment)
            }
        }
        val parts=contextualFragments.flatMap {
            val clauses=if(splitClauses)clauseSplit(it,diaryHints)else listOf(Triple(it,false,false))
            val joinedByConjunction=clauses.size>1&&clauseWord.containsMatchIn(it)
            clauses.map { clause->clause to joinedByConjunction }
        }
        var offset=0
        var carryOutgoing=false
        val raw=parts.flatMap { (clause,joinedByConjunction) ->
            val (part,attachmentReview,soft)=clause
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
            val income=(diaryHints && Regex("""(?:^| )و?قبضت(?= |$)""").containsMatchIn(intentText) && !Regex("""(?:^| )(?:مش|ما|لو)(?= |$)""").containsMatchIn(intentText)) || Regex("(?i)\\b(?:received|credited|salary|income)\\b|استلمت|تم ايداع|تم إيداع|راتب|مرتب").containsMatchIn(intentText)
            val outgoing=Regex("(?i)\\b(?:paid|spent|bought|purchased|purchase|withdrawal|debited)\\b|دفعت|شراء|خصم|سداد|(?:^| )(?:و)?(?:اشتريت|صرفت)(?= |\\p{N}|$)").containsMatchIn(intentText)
            val colloquialPurchase=diaryHints && Regex("""(?:^| )(?:و)?(?:جبت|اشتريتلي|طلبت|اتغديت|اتعشيت|فطرت)(?= |$)""").containsMatchIn(intentText) &&
                !Regex("""(?:^| )(?:مش|ما|لسه|ممكن|لو|بكره|بكرة)(?= |$)""").containsMatchIn(intentText)
            val ownTransfer=Regex("(?i)own account|between my accounts|transfer|withdrawal|تحويل|حولت|سحب").containsMatchIn(intentText)
            val deposit=(diaryHints && Regex("""(?:^| )(?:ديبوزيت|ديبوسيت)(?= |$)""").containsMatchIn(intentText)) || Regex("(?i)\\bdeposit(?:s|ed|ing)?\\b|(?<!تم )ايداع|اودعت|ودعت").containsMatchIn(intentText)
            // An elliptical later clause ("I paid 500 for gas, 300 for groceries") may inherit ONLY an explicit outgoing verb
            // from the previous clause of the same sentence, and only when it has no other intent cue. It stays flagged.
            val inherited=soft&&carryOutgoing&&!outgoing&&!income&&!refund&&!deposit&&!ownTransfer&&!notSettled&&!negated
            val outgoingEff=outgoing||inherited||colloquialPurchase
            carryOutgoing=outgoingEff&&!income&&!deposit&&!ownTransfer&&!negated&&!notSettled&&!refund
            val methods=buildSet {
                if(diaryHints && Regex("""(?:^| )(?:كريدت كارد|كريديت كارد)(?= |$)""").containsMatchIn(n))add(PaymentMethod.CREDIT)
                if(diaryHints && Regex("""(?:^| )(?:ديبت كارد|ديبيت كارد)(?= |$)""").containsMatchIn(n))add(PaymentMethod.DEBIT)
                if(Regex("(?i)\\bcash\\b|كاش|نقدي").containsMatchIn(n))add(PaymentMethod.CASH)
                if(Regex("(?i)\\bdebit(?: card)?\\b|خصم مباشر").containsMatchIn(n))add(PaymentMethod.DEBIT)
                if(Regex("(?i)\\bcredit card\\b|بطاقة ائتمان|بالائتمان").containsMatchIn(n))add(PaymentMethod.CREDIT) }
            val suffix=cardSuffix(part)
            val matching=instruments.filter { i -> suffix!=null&&Digits.normalize(i.suffix.orEmpty())==suffix || i.aliases.any { a -> CategoryResolver.containsPhrase(part,a) } }
            val invalidMapping=matching.any { it !in validInstruments }
            val explicitAccount=matching.map { it.accountId }.distinct().singleOrNull()
            val method=matching.map { it.method }.distinct().singleOrNull() ?: methods.singleOrNull()
            val possible=accounts.filter { !invalidMapping&&Ledger.isFundingAccount(it) }.filter { a ->
                if(explicitAccount!=null) a.id==explicitAccount else when(method) { PaymentMethod.CREDIT -> a.type==AccountType.LIABILITY;PaymentMethod.DEBIT -> a.type==AccountType.ASSET&&validInstruments.any { it.accountId==a.id&&it.method==method };PaymentMethod.CASH -> validInstruments.any { it.accountId==a.id&&it.method==method };else -> false }
            }
            val category=CategoryResolver.resolve(part,categories,learned).categoryId
            val all=amountTokens(part,suffix,diaryHints)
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
                val amount=if(diaryHints&&m.uncertain)null else cur?.let { runCatching { Money.parse(m.value,it) }.getOrNull() }
                val issues=buildSet {
                    if(negated)add("negation_or_future_intent")
                    if(notSettled)add("not_a_confirmed_payment")
                    if(cardCredit)add("card_credit_requires_refund_or_transfer")
                    if(m.uncertain)add("number_phrase_needs_review")
                    if(all.size!=1||joinedByConjunction)add("multiple_amounts_require_review")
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
                    method,account?.id,if(income&&!refund&&!cardCredit)"income" else category,issues,start+m.start,start+m.end,
                    if(amount==null&&cur==null&&(!diaryHints||!m.uncertain))m.value.takeIf { v->runCatching { java.math.BigDecimal(v).signum()>0 }.getOrDefault(false) } else null,
                    m.code)
            }
        }
        // Identical amount+category+currency more than once in ONE recording: keep every candidate, flag all of them.
        val keyed=raw.mapIndexedNotNull { i,c -> c.amount?.let { i to Triple(it.minor,it.currency,c.categoryId) } }
        val repeated=keyed.groupBy({ it.second },{ it.first }).values.filter { it.size>1 }.flatten().toSet()
        return raw.mapIndexed { i,c -> if(i in repeated&&"repeated_amount_in_recording" !in c.issues)c.copy(issues=c.issues+"repeated_amount_in_recording") else c }
    }
    private val cardSuffixPattern=Regex("(?i)(?:ending|ends|آخر|تنتهي|منتهية|\\*{2,})\\s*(\\d{4})")
    private fun cardSuffix(part:String)=cardSuffixPattern.find(part)?.groupValues?.get(1)
    private fun amountTokens(part:String,suffix:String?,diaryHints:Boolean=false):List<AmountToken> {
    val dates=CaptureDates.datePattern.findAll(part).map { it.range }.toList()
    val times=if(diaryHints)diaryTime.findAll(part).map { it.range }.toList()else emptyList()
    val cards=if(diaryHints)cardSuffixPattern.findAll(part).mapNotNull { it.groups[1]?.range }.toList()else emptyList()
    fun excluded(start:Int,value:String):Boolean {
        val before=part.substring(maxOf(0,start-25),start).lowercase(Locale.ROOT)
        return dates.any { start in it }||times.any { start in it }||
            (if(diaryHints)cards.any { start in it }else suffix!=null&&value==suffix)||
            Regex("(?i)(balance|available|رصيد|المتاح|ending|ref(?:erence)?|transaction id|auth code|مرجع|رقم العملية)\\s*[:=#]?\\s*$").containsMatchIn(before)
    }
    val digits=(if(diaryHints)diaryAmountPattern else amountPattern).findAll(part).filter { !excluded(it.range.first,it.groupValues[2].replace(",","")) }.mapNotNull { m->
        val literal=m.groupValues[2]
        var end=m.range.last+1
        val prefix=m.groupValues[1];var suffixUnit=m.groupValues[3]
        var value=literal.replace(",","").removePrefix("+")
        val malformed=diaryHints&&!validDiaryNumber.matches(literal)
        if(diaryHints&&!malformed&&suffixUnit.isBlank()) {
            val scale=diaryScale.find(part.substring(end))
            if(scale!=null) {
                val multiplier=if(CategoryResolver.normalize(scale.groupValues[1]) in setOf("million","millions","مليون","ملايين"))1000000 else 1000
                value=value.toBigDecimal().multiply(java.math.BigDecimal(multiplier)).toPlainString()
                end+=scale.value.length
                val unitMatch=Regex("(?i)^\\s*($spokenCurrency)(?![\\p{L}\\p{M}])").find(part.substring(end))
                if(unitMatch!=null){suffixUnit=unitMatch.groupValues[1];end+=unitMatch.value.length}
            }
        }
        if(diaryHints&&!malformed) {
            val fraction=diaryFraction.find(part.substring(end))
            val explicitUnit=prefix.ifBlank { suffixUnit }
            if(fraction!=null&&(explicitUnit.isBlank()||amountUnit(explicitUnit)==AmountUnit.MAJOR)&&value.toBigDecimal().stripTrailingZeros().scale()<=0) {
                val quarter=CategoryResolver.normalize(fraction.groupValues[1]) in setOf("quarter","ربع")
                value=value.toBigDecimal().add(java.math.BigDecimal(if(quarter)"0.25"else"0.5")).toPlainString()
                end+=fraction.value.length
                if(suffixUnit.isBlank()) {
                    val unitMatch=Regex("(?i)^\\s*($spokenCurrency)(?![\\p{L}\\p{M}])").find(part.substring(end))
                    if(unitMatch!=null){suffixUnit=unitMatch.groupValues[1];end+=unitMatch.value.length}
                }
            }
        }
        val explicit=prefix.ifBlank { suffixUnit }
        if(diaryHints&&explicit.isBlank()&&quantityAfter.containsMatchIn(part.substring(end)))return@mapNotNull null
        val unit=amountUnit(explicit)
        val conflict=prefix.isNotBlank()&&suffixUnit.isNotBlank()&&
            (amountUnit(prefix)!=amountUnit(suffixUnit)||currency(prefix)!=currency(suffixUnit))
        AmountToken(if(malformed)"0" else amountValue(value,unit),currency(explicit),m.range.first,end,conflict||malformed,unit)
    }.toList()
    val spoken=NumberWords.find(part,diaryHints).filter { !excluded(it.start,it.value.toPlainString())&&(!diaryHints||digits.none { d->it.start<d.end&&it.end>d.start }) }.mapNotNull { number->
        val after=part.substring(number.end);val before=part.substring(0,number.start)
        val suffixMatch=Regex("(?i)^\\s*($spokenCurrency)(?![\\p{L}\\p{M}])").find(after)
        val prefixMatch=Regex("(?i)(?<![\\p{L}\\p{N}])(EGP|EUR|USD|€|\\$)\\s*$").find(before)
        val suffixUnit=suffixMatch?.groupValues?.get(1).orEmpty();val prefix=prefixMatch?.groupValues?.get(1).orEmpty()
        val explicit=suffixUnit.ifBlank { prefix };val unit=amountUnit(explicit)
        if(diaryHints&&explicit.isBlank()&&quantityAfter.containsMatchIn(after))return@mapNotNull null
        val conflict=prefix.isNotBlank()&&suffixUnit.isNotBlank()&&
            (amountUnit(prefix)!=amountUnit(suffixUnit)||currency(prefix)!=currency(suffixUnit))
        AmountToken(amountValue(number.value.toPlainString(),unit),currency(explicit),prefixMatch?.range?.first?:number.start,
            number.end+(suffixMatch?.value?.length?:0),number.ambiguous||conflict,unit)
    }
    return compoundAmounts(part,(digits+spoken).sortedBy { it.start })
    }
    private val correctionCue=Regex("(?i)\\b(?:actually|i mean|sorry|no wait|wait no|scratch that|correction|make that|rather|no no|no)\\b|قصدي|اقصد|لا لا|تصحيح|بل|(?:^| )لا(?: |$)")
    private val clauseWord=Regex("(?i)(?<=\\s)(?:and|then|plus|also|ثم|و)(?=\\s)|(?<=\\s)و(?=\\d)|(?<=\\s)و(?=[إا]يداع|[أا]ودعت|حولت)")
    /**
     * Split one part into per-amount clauses at commas, "and/then/plus/also", ثم and a standalone و, never inside a number
     * (1,000 or "one hundred and fifty"). A clause without an amount joins the previous clause and is flagged for review.
     * If the cut would not leave at least two amount-bearing clauses the part is returned whole (the old behavior).
     */
    private fun clauseSplit(part:String,diaryHints:Boolean=false):List<Triple<String,Boolean,Boolean>> {
        val amounts=amountTokens(part,cardSuffix(part),diaryHints)
        if(amounts.size<2)return listOf(Triple(part,false,false))
        fun insideNumber(pos:Int)=amounts.any { pos>it.start&&pos<it.end }
        val cuts=sortedSetOf<Int>()
        for(i in part.indices) if(part[i] in ",،") { if(!(i>0&&part[i-1].isDigit()&&i+1<part.length&&part[i+1].isDigit())&&!insideNumber(i+1))cuts+=i+1 }
        if(diaryHints) {
            val transition = Regex("""(?iu)(?<=\s)(?:و?بعدين|و?بعد\s+كده|و?بعدها|و?سحبت|و?حولت|و?أودعت|و?اتغديت|و?اتعشيت|و?فطرت|و?خرجت(?=\s+و?(?:اكلت|أكلت|كلت|اتغديت|اتعشيت))|و?طلبت|و?اشتريت|و?دفعت|و?قبضت|و?صرفت|و?جبت|و?استلمت)(?=\s|\d)""")
            for(m in transition.findAll(part)) if(!insideNumber(m.range.first) &&
                amounts.any { it.end <= m.range.first } && amounts.any { it.start > m.range.last } &&
                !Regex("""(?:بعدين|بعدها|بعد كده|مش|ما|لا|قصدي)\s*$""").containsMatchIn(part.substring(0,m.range.first)))
                cuts+=m.range.first
        }
        for(m in clauseWord.findAll(part)) if(!insideNumber(m.range.first))cuts+=m.range.first
        if(cuts.isEmpty())return listOf(Triple(part,false,false))
        val bounds=listOf(0)+cuts.filter { it>0&&it<part.length }+listOf(part.length)
        val raw=bounds.zipWithNext().map { (a,b)->part.substring(a,b) }.filter { it.isNotBlank() }
        val merged=ArrayList<Pair<String,Boolean>>()
        var pendingLead:String?=null
        for(seg in raw) {
            val hasAmount=amountTokens(seg,cardSuffix(seg),diaryHints).isNotEmpty()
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
