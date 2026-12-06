package com.saldovault.core

/** A spoken or written diary entry is a reviewable draft, even when every field is resolved. */
data class DiaryDraft(
    val payment: CaptureCandidate,
    val accountSuggestion: String? = null,
    val categorySuggestion: String? = null,
    val destinationAccount: String? = null,
    val destinationSuggestion: String? = null,
    val received: Money? = null,
    val spokenCurrency: String? = null
)

/**
 * Local, evidence-based enrichment of the shared financial parser. Bank SMS continues
 * to use the established parser and its approved-template rules.
 */
object DiaryCapture {
    private val currencyWords = Regex(
        "(?iu)(?<![\\p{L}\\p{N}])(?:SAR|AED|GBP|KWD|QAR|BHD|OMR|CAD|AUD|JPY|CHF|INR|ريال(?:ات)?|درهم|دراهم|دينار|دنانير|استرليني|إسترليني)(?![\\p{L}\\p{N}])"
    )
    private val intentBlockers = setOf(
        "negation_or_future_intent", "not_a_confirmed_payment", "deposit_direction_review",
        "card_credit_requires_refund_or_transfer", "possible_self_correction",
        "number_phrase_needs_review"
    )
    private val expense = Regex(
        "(?:^| )(?:bought|spent|paid|ordered|purchased|payed|اشتريت|صرفت|دفعت|جبت|طلبت|اتغديت|فطرت|تعشيت)(?= |$)"
    )
    private val income = Regex("(?:^| )(?:earned|got paid|received|قبضت|استلمت|دخل لي|دخللي)(?= |$)")
    private val refund = Regex("(?:^| )(?:refunded|refund|got back|استرديت|رجع لي|رجعلي|استرداد)(?= |$)")
    private val uncertainIntent = Regex(
        "(?:^| )(?:not|never|didn t|didnt|haven t|will|would|might|could|should|plan to|want to|tomorrow|لم|لن|مش|ما|لسه|بكرة|بكره|هاشتري|هشتري|هطلب|حشتري|هدفع)(?= |$)"
    )
    private val transfer = Regex("(?:^| )(?:transferred|transfer|moved|حولت|تحويل|نقلت)(?= |$)")
    private val purposeCue = Regex("(?iu)(?:^|\\s)(?:for|on|towards|عشان|علشان|مقابل|ثمن|حق|على|لشراء)\\s+")
    private val accountCue = Regex("(?iu)(?:^|\\s)(?:from my account|from my|from|using|with|via|من حسابي|من حساب|من|باستخدام|بحساب|بكارت|ببطاقة)\\s+")
    private val destinationCue = Regex("(?iu)(?:^|\\s)(?:into my account|into|to my account|to my|to|الى حسابي|إلى حسابي|الى|إلى|لحساب|في حساب|على حساب)\\s+")
    private val stop = Regex("(?iu)(?:[,،;؛.!?]|\\s+(?:for|on|from|using|with|via|into|to|in cash|today|yesterday|tomorrow|then|and|at|عشان|علشان|مقابل|من|الى|إلى|النهارده|النهاردة|اليوم|امبارح|أمس|ثم|و)(?=\\s|$|[,،.]))")
    private val purposeStop=Regex("(?iu)(?:[,،;؛.!?]|\\s+(?:from|using|with|via|into|to|in cash|cash|today|yesterday|tomorrow|at|من|الى|إلى|كاش|نقدي|النهارده|النهاردة|اليوم|امبارح|أمس)(?=\\s|$|[,،.]))")
    private val purchaseObject = Regex("(?iu)(?:^|\\s)(?:bought|ordered|purchased|اشتريت|جبت|طلبت)\\s+")
    private val generic = setOf("money", "payment", "something", "it", "this", "فلوس", "حاجة", "حاجه", "المبلغ", "الفلوس")
    private val genericAccount = setOf("bank", "account", "card", "wallet", "cash", "debit card", "credit card", "حساب", "بنك", "كارت", "بطاقة", "محفظة", "كاش", "نقدي", "الكاش")
    private val accountMarkers = Regex("(?iu)(?:^|\\s)(?:bank|account|card|wallet|cash|بنك|حساب|حسابي|بطاقة|كارت|محفظة|محفظتي|كاش)(?=\\s|$)")
    private val familiarCategories = mapOf(
        "food" to listOf("breakfast","coffees","sandwich","sandwiches","pizza","snack","فطار","افطار","شاي","اكل","سندوتش"),
        "groceries" to listOf("vegetables","fruit","milk","eggs","خضار","فاكهة","لبن","بيض","مشتريات البيت"),
        "transport" to listOf("parking","fuel","petrol","gas","metro","bus","ركنة","جراج","بنزين","مترو","ميكروباص"),
        "health" to listOf("medicine","dentist","dental","medication","دواء","ادوية","علاج","اسنان"),
        "utilities" to listOf("electricity bill","internet bill","كهربا","فاتورة المياه","فاتورة النت"),
        "subscriptions" to listOf("membership","monthly subscription","عضوية"),
        "housing" to listOf("house rent","ايجار الشقة","إيجار الشقة")
    )

    private val groceryWords = listOf(
        "meat", "beef", "chicken", "fish", "minced meat", "vegetables", "fruit", "milk",
        "eggs", "bread", "rice", "groceries", "supermarket", "لحمة", "لحمه", "لحم",
        "فراخ", "دجاج", "سمك", "خضار", "فاكهة", "فاكهه", "لبن", "بيض", "عيش",
        "رز", "بقالة", "بقاله", "سوبر ماركت", "مشتريات البيت"
    )
    private val foodNames = listOf("food", "food & dining", "food and dining", "طعام", "الطعام والمطاعم", "اكل", "أكل", "مأكولات")
    private val groceryNames = listOf("groceries", "grocery", "supermarket", "بقالة", "بقاله", "مشتريات البيت", "تموين")
    private val homeNames = listOf("home", "home food", "البيت", "بيت", "اكل البيت", "أكل البيت", "منزل")

    // A bare, measured grocery item is useful as a category hint in a diary,
    // but its quantity is not a monetary amount and it does not prove a payment.
    private val groceryQuantity = Regex("^(?:(?:[0-9]+|one|two|three|half|ربع|نص|نصف) )?(?:kg|kgs|kilo|kilos|kilogram|kilograms|كيلو|كيلوجرام|كيلوغرام)(?: of)? (.+)$")

    private fun isBareGroceryQuantity(text: String): Boolean {
        val item = groceryQuantity.matchEntire(CategoryResolver.normalize(text))?.groupValues?.get(1) ?: return false
        return groceryWords.any { CategoryResolver.normalize(it) == item }
    }

    private fun groceryMatch(text: String, categories: List<Category>): CategoryMatch? {
        if (listOf("restaurant", "dinner", "lunch", "breakfast", "مطعم", "غداء", "عشاء", "فطار").any {
            CategoryResolver.containsPhrase(text, it)
        }) return null
        val evidence = groceryWords.firstOrNull { CategoryResolver.containsPhrase(text, it) } ?: return null
        val active = categories.filter { it.archivedAt == null }
        fun named(category: Category, names: List<String>): Boolean =
            (listOf(category.english, category.arabic) + category.aliases).any { label ->
                names.any { CategoryResolver.normalize(label) == CategoryResolver.normalize(it) }
            }
        val foods = active.filter { it.id == "food" || named(it, foodNames) }
        val foodIds = foods.map { it.id }.toSet()
        val groceries = active.filter { it.id == "groceries" || named(it, groceryNames) }
        // A dedicated grocery category outranks a generic food category. Home is meaningful
        // for grocery purchases only when it belongs to the food hierarchy.
        val underFood = groceries.filter { it.parentId in foodIds }
        val homes = active.filter { it.parentId in foodIds && named(it, homeNames) }
        val matches = underFood.ifEmpty { homes }.ifEmpty { groceries }.ifEmpty { foods }
        val ids = matches.map { it.id }
        return CategoryMatch(ids.singleOrNull(), ids, evidence)
    }

    private fun categoryMatch(text:String,categories:List<Category>,learned:Map<String,String>):CategoryMatch {
        val exact=CategoryResolver.resolve(text,categories,learned)
        if (learned.containsKey(CategoryResolver.normalize(text))) return exact
        val grocery = groceryMatch(text, categories)
        if (grocery != null) {
            val active = categories.filter { it.archivedAt == null }
            val explicit = active.filter { category ->
                listOf(category.english, category.arabic).any { CategoryResolver.normalize(it) == CategoryResolver.normalize(text) }
            }
            if (explicit.size == 1) return exact
            // Preserve an explicit, unrelated category or an ambiguous custom match.
            if (exact.alternatives.isEmpty() || exact.alternatives.all { id ->
                id in grocery.alternatives || active.any { it.id == id &&
                    (it.id == "food" || foodNames.any { name ->
                        listOf(it.english, it.arabic).any { label -> CategoryResolver.normalize(label) == CategoryResolver.normalize(name) }
                    })
                }
            }) return grocery
        }
        if(exact.categoryId!=null||exact.alternatives.isNotEmpty())return exact
        return CategoryResolver.resolve(text,categories.map { c->c.copy(aliases=(c.aliases+familiarCategories[c.id].orEmpty()).distinct()) },learned)
    }

    private fun readableName(value: String, limit: Int): String? {
        val name = value.trim().trim(',', '،', '.', ':', ';', '؛', '-', ' ').replace(Regex("\\s+"), " ")
        return name.takeIf {
            it.length in 2..limit && it.any(Char::isLetter) &&
                it.count(Char::isDigit) <= 4 && CategoryResolver.normalize(it) !in generic &&
                !Regex("(?iu)\\b(?:pin|cvv|cvc|password|passcode)\\b|الرقم السري|كلمة المرور").containsMatchIn(it)
        }
    }

    private data class Mention(val name: String, val ownerMarked: Boolean, val start: Int, val end:Int)

    private fun mentions(text: String, cue: Regex): List<Mention> = cue.findAll(text).mapNotNull { match ->
        val tail = text.substring(match.range.last + 1)
        val phrase = tail.substring(0, stop.find(tail)?.range?.first ?: tail.length)
        val words = phrase.trim().replace(Regex("(?iu)^(?:my|the|account|حسابي|حساب)\\s+"), "")
        val label = readableName(words, 80) ?: return@mapNotNull null
        Mention(label, match.value.contains("my", ignoreCase = true) || match.value.contains("حساب") ||
            accountMarkers.containsMatchIn(CategoryResolver.normalize(label)), match.range.first,match.range.last+1+phrase.length)
    }.toList()

    private fun matchName(mention: String, accounts: List<Account>, instruments: List<Instrument>): List<Account> {
        val name = CategoryResolver.normalize(mention)
        return accounts.filter { account ->
            val aliases = listOf(account.name) + instruments.filter { it.accountId == account.id }.flatMap { it.aliases }
            aliases.any { CategoryResolver.normalize(it) == name }
        }
    }

    private fun purpose(text: String, amountStart: Int?, amountEnd: Int?): String? {
        fun valid(words: String): String? = readableName(words, 60)?.takeIf { name ->
            NumberWords.find(name).isEmpty() && name.none(Char::isDigit) &&
                !accountMarkers.containsMatchIn(CategoryResolver.normalize(name)) &&
                !expense.containsMatchIn(CategoryResolver.normalize(name)) &&
                !income.containsMatchIn(CategoryResolver.normalize(name))
        }
        for (cue in purposeCue.findAll(text)) {
            val start=cue.range.last+1
            val beforeAmount=amountStart?.takeIf { it>start }
            val tail = text.substring(start,beforeAmount?:text.length)
            val words = tail.substring(0, purposeStop.find(tail)?.range?.first ?: tail.length)
                .replace(Regex("(?iu)\\s+(?:for|ب|بـ|بمبلغ)\\s*$"),"")
            valid(words)?.let { return it }
        }
        if (amountStart != null) purchaseObject.find(text)?.let { verb ->
            if (verb.range.last < amountStart) {
                val words = text.substring(verb.range.last + 1, amountStart)
                    .replace(Regex("(?iu)\\s+(?:for|ب|بـ|بمبلغ|at)\\s*$"), "")
                valid(words)?.let { return it }
            }
        }
        if (amountEnd != null && amountEnd < text.length) {
            val tail = text.substring(amountEnd)
            // Keep only the item before payment-account, date or conjunction words.
            val words = tail.substring(0, purposeStop.find(tail)?.range?.first ?: tail.length)
            valid(words)?.let { return it }
        }
        return null
    }

    /**
     * Explicitly written currencies are binding evidence for a draft. Incompatible
     * selected accounts cannot reinterpret the same numeric amount in a new currency.
     */
    fun draftMoney(raw: String, selectedCurrency: Currency?, accountCurrency: Currency?): Money? =
        if (selectedCurrency == null || selectedCurrency != accountCurrency) null
        else runCatching { Money.parse(raw, selectedCurrency) }.getOrNull()?.takeIf { it.minor > 0 }

    fun parse(
        text: String, accounts: List<Account>, instruments: List<Instrument>, categories: List<Category>,
        learned: Map<String, String> = emptyMap()
    ): List<DiaryDraft> {
        if (isBareGroceryQuantity(text)) {
            val category = categoryMatch(text, categories, learned)
            val issues = buildSet {
                add("amount_or_currency_unknown")
                add("account_ambiguous")
                add("intent_ambiguous")
                if (category.categoryId == null) add("category_unknown")
            }
            return listOf(DiaryDraft(
                CaptureCandidate(FinancialParser.fingerprint(text), text.trim(), null, null, null,
                    null, category.categoryId, issues, 0, text.length),
                categorySuggestion = "Food".takeIf { category.alternatives.isEmpty() && category.categoryId == null }
            ))
        }
        val active = accounts.filter(Ledger::isFundingAccount)
        val normalized = Digits.normalize(text)
        val parsed = FinancialParser.parse(text, accounts, instruments, categories, learned, diaryHints = true)
        val raw = parsed.ifEmpty {
            val n = CategoryResolver.normalize(text)
            if (expense.containsMatchIn(n) || income.containsMatchIn(n) || refund.containsMatchIn(n) || transfer.containsMatchIn(n))
                listOf(CaptureCandidate(FinancialParser.fingerprint(text), text.trim(), null, null, null, null, null,
                    setOf("amount_or_currency_unknown","account_ambiguous","category_unknown"), 0, text.length))
            else emptyList()
        }
        val resolved=raw.map { candidate ->
            val clause = candidate.text
            val n = CategoryResolver.normalize(clause)
            val blocked = candidate.issues.any { it in intentBlockers } || uncertainIntent.containsMatchIn(n)
            val ownTransfer = transfer.containsMatchIn(n)
            val incoming = income.containsMatchIn(n)
            val outgoing = expense.containsMatchIn(n) && !Regex("(?:^| )got paid(?= |$)").containsMatchIn(n)
            val returned = refund.containsMatchIn(n)
            val clauseStart = normalized.lastIndexOf(clause, candidate.evidenceStart)
            val amountStart = (candidate.evidenceStart-clauseStart).takeIf {
                clauseStart>=0 && it in 0..clause.length && (candidate.amount!=null||candidate.rawAmount!=null)
            }
            val amountEnd = (candidate.evidenceEnd-clauseStart).takeIf { amountStart!=null&&it in amountStart..clause.length }
            val explicitPurpose = purpose(clause, amountStart, amountEnd)
            val purposeMatch = explicitPurpose?.let { categoryMatch(it, categories, learned) }
            val from = mentions(clause, accountCue)
            val to = mentions(clause, destinationCue)
            val sourceMentions = if (!ownTransfer && incoming && !returned) to
                else if(!ownTransfer&&returned&&to.isNotEmpty())to else from
            val amountCurrency = candidate.currencyHint
            val unsupported = currencyWords.find(clause)?.value
            val uncertainMethod = candidate.issues.any { it in setOf("method_conflict", "instrument_mapping_invalid", "unknown_card_suffix") }
            // An explicit name that is unknown or belongs to a different currency does not
            // fall through to an unrelated account simply because its payment method matches.
            val named = sourceMentions.firstOrNull { mention ->
                val cardReference=Regex("(?iu)(?:ending|ends|آخر|تنتهي|منتهية)\\s+\\d{4}").containsMatchIn(mention.name)
                !cardReference&&(matchName(mention.name, accounts, instruments).isNotEmpty() || mention.ownerMarked ||
                    (amountEnd != null && mention.start >= amountEnd && candidate.method == null &&
                        (outgoing || ownTransfer) && !incoming && !returned &&
                        (ownTransfer || !purchaseObject.containsMatchIn(clause))))
            }
            val namedMatches = named?.let { matchName(it.name, accounts, instruments) }.orEmpty()
            // Payment-account labels may contain category words such as "Food card".
            val categoryText=StringBuilder(clause)
            (listOfNotNull(named)+to.filter { matchName(it.name,accounts,instruments).isNotEmpty() })
                .sortedByDescending { it.start }.forEach { mention ->
                    for(index in mention.start until mention.end.coerceAtMost(clause.length))categoryText.setCharAt(index,' ')
                }
            val category = if (learned.containsKey(n)) candidate.categoryId
                else if (purposeMatch != null) purposeMatch.categoryId else categoryMatch(categoryText.toString(),categories,learned).categoryId
            val compatible = active.filter { (amountCurrency == null || it.currency == amountCurrency) }
            val mapped = if (named != null) namedMatches.filter { it in compatible }.singleOrNull() else null
            val target = if (ownTransfer) to.flatMap { matchName(it.name, active, instruments) }.distinctBy { it.id }.singleOrNull() else null
            val ownedDirection = ownTransfer && named != null && to.isNotEmpty() && (target != null || to.any { it.ownerMarked }) &&
                (namedMatches.isNotEmpty() || named.ownerMarked)
            val inferred = if (unsupported != null || uncertainMethod && !ownedDirection) null
                else if (named != null && (namedMatches.isNotEmpty() || CategoryResolver.normalize(named.name) !in genericAccount)) mapped
                else compatible.firstOrNull { it.id == candidate.accountId }
            val numericText = candidate.amount?.decimal()?.toPlainString() ?: candidate.rawAmount
            val resolvedCurrency = amountCurrency ?: inferred?.currency
            val amount = if (unsupported != null || resolvedCurrency == null || numericText == null) null
                else runCatching { Money.parse(numericText,resolvedCurrency) }.getOrNull()
            val kind = when {
                blocked -> null
                ownedDirection -> EntryKind.TRANSFER
                ownTransfer -> null
                returned -> EntryKind.REFUND
                incoming && !outgoing -> EntryKind.INCOME
                outgoing && !incoming -> EntryKind.EXPENSE
                else -> candidate.kind
            }
            val selectedCategory = if (kind == EntryKind.INCOME) "income" else if (kind == EntryKind.TRANSFER) null else category
            val issues = candidate.issues.toMutableSet().apply {
                if (inferred != null) remove("account_ambiguous") else add("account_ambiguous")
                if (amount != null && amount.minor > 0) { remove("amount_or_currency_unknown"); remove("currency_not_stated") }
                if (unsupported != null) add("unsupported_spoken_currency")
                if (kind != null && !blocked) remove("intent_ambiguous")
                if (selectedCategory != null || kind == EntryKind.TRANSFER) remove("category_unknown")
                else if (kind in setOf(EntryKind.EXPENSE, EntryKind.REFUND)) add("category_unknown")
                if (blocked) add("intent_requires_review")
            }
            val hint = named?.name?.takeIf { inferred == null && !uncertainMethod && unsupported == null }
                ?: candidate.method?.takeIf { method->inferred == null && !uncertainMethod && unsupported == null &&
                    compatible.none { account->instruments.any { it.supports(account)&&it.method==method } } }?.let {
                    when (it) { PaymentMethod.CASH -> "Cash"; PaymentMethod.DEBIT -> "Bank"; PaymentMethod.CREDIT -> "Credit card" }
                }
            val categoryHint = if (selectedCategory == null && kind in setOf(EntryKind.EXPENSE, EntryKind.REFUND) &&
                purposeMatch?.alternatives.isNullOrEmpty() && !blocked) {
                val grocery = groceryMatch(explicitPurpose ?: categoryText.toString(), categories)
                if (grocery != null && grocery.alternatives.isEmpty()) "Food"
                else if (grocery == null) explicitPurpose else null
            } else null
            DiaryDraft(candidate.copy(amount = amount, kind = kind, accountId = inferred?.id,
                categoryId = selectedCategory, issues = issues, rawAmount=numericText?.takeIf { amount==null }),
                accountSuggestion = hint, categorySuggestion = categoryHint,
                destinationAccount = target?.id?.takeIf { ownedDirection && it != inferred?.id },
                destinationSuggestion = to.firstOrNull { it.ownerMarked }?.name?.takeIf { ownedDirection && target == null },
                spokenCurrency = unsupported)
        }
        return combineExplicitTransferReceipts(normalized,resolved,active)
    }

    private fun combineExplicitTransferReceipts(text:String,drafts:List<DiaryDraft>,accounts:List<Account>):List<DiaryDraft> {
        val result=mutableListOf<DiaryDraft>()
        var index=0
        while(index<drafts.size) {
            val source=drafts[index];val next=drafts.getOrNull(index+1)
            val sent=source.payment.amount
            val received=next?.payment?.amount
            val destination=accounts.firstOrNull { it.id==source.destinationAccount }
            val origin=accounts.firstOrNull { it.id==source.payment.accountId }
            val sameClause=next!=null&&next.payment.text==source.payment.text
            // The receipt must be connected to the same explicit own-account transfer.
            val joinedReceipt=next?.let {
                val words=CategoryResolver.normalize(it.payment.text)
                Regex("^(?:and |then |و |و)?(?:i )?(?:received|got|استلمت|وصلني)(?= |$)").containsMatchIn(words) &&
                    (words.startsWith("and ")||words.startsWith("then ")||words.startsWith("و")||
                        CategoryResolver.normalize(source.payment.text).let { n->n.endsWith(" and")||n.endsWith(" و")||n.endsWith(" ثم") })
            }==true
            val clearReceipt=next!=null&&sent!=null&&received!=null&&origin!=null&&destination!=null&&
                source.payment.kind==EntryKind.TRANSFER&&origin.currency!=destination.currency&&sent.currency==origin.currency&&
                received.currency==destination.currency&&next.spokenCurrency==null&&
                !Regex("(?:^| )(?:salary|income|refund|bonus|راتب|مرتب|مكافاة|استرداد)(?= |$)").containsMatchIn(CategoryResolver.normalize(next.payment.text))&&
                (next.payment.accountId==null||next.payment.accountId==destination.id)&&
                next.payment.issues.none { it in intentBlockers }&&
                (joinedReceipt||sameClause&&income.containsMatchIn(CategoryResolver.normalize(next.payment.text)))
            if(clearReceipt) {
                val receipt=requireNotNull(next)
                val start=text.lastIndexOf(source.payment.text,source.payment.evidenceStart)
                val nextStart=text.lastIndexOf(receipt.payment.text,receipt.payment.evidenceStart)
                val end=nextStart+receipt.payment.text.length
                val clause=if(start>=0&&nextStart>=start&&end<=text.length)text.substring(start,end)else source.payment.text+" "+receipt.payment.text
                result+=source.copy(payment=source.payment.copy(text=clause,evidenceEnd=receipt.payment.evidenceEnd,
                    issues=source.payment.issues+receipt.payment.issues),received=received)
                index+=2
            } else {
                result+=source
                index++
            }
        }
        return result
    }
}
