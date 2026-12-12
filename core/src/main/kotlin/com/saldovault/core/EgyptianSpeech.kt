package com.saldovault.core

/** Rank actual hypotheses from the same audio. Never splice a price into another sentence. */
object EgyptianSpeech {
    private val words = Regex("[a-z]+|[ء-ي]+")
    private val latin = Regex("[a-z]")
    private val arabic = Regex("[ء-ي]")
    private val finance = setOf("دفعت","اشتريت","جبت","قبضت","صرفت","حولت","سحبت","بعت","جنيه","جنية","جنيهات",
        "دولار","يورو","كاش","فلوس","البنك","بنك","فيزا","حساب","حسابي","فكة","باقي","paid","cash","pounds",
        "deposit","withdrawal","card","transfer","bank","credit","debit","instapay","egp","usd","eur","cib")
    private val aliases = mapOf(
        "انستا باي" to "InstaPay", "انستاباي" to "InstaPay", "انستا پاي" to "InstaPay",
        "فودافون كاش" to "Vodafone Cash", "سي اي بي" to "CIB", "اي تي ام" to "ATM",
        "كريدت كارد" to "credit card", "كريديت كارد" to "credit card", "ديبت كارد" to "debit card",
        "ابل باي" to "Apple Pay", "جوجل باي" to "Google Pay", "ديبوزيت" to "deposit",
        "ديبوسيت" to "deposit", "كاش باك" to "cashback", "كاشباك" to "cashback",
        "سوبر ماركت" to "supermarket", "سوبرماركت" to "supermarket", "دليفري" to "delivery",
        "ديليفري" to "delivery", "اونلاين" to "online", "اون لاين" to "online", "اوبر" to "Uber",
        "كريم باي" to "Careem Pay", "باي بال" to "PayPal", "نتفليكس" to "Netflix",
        "سبوتيفاي" to "Spotify", "اوردر" to "order", "اوردَر" to "order", "ابديت" to "update",
        "ميتنج" to "meeting", "ميتنجز" to "meetings", "تاسك" to "task", "سوفتوير" to "software"
    )
    private val aliasPattern = Regex("""(?<![\p{L}\p{N}])((?:و?بال|و?ال|وال|ب|و|لل)?)(""" +
        aliases.keys.sortedByDescending { it.length }.joinToString("|") { key ->
            key.map { when (it) { 'ا' -> "[اأإآ]"; ' ' -> """\s+"""; else -> it.toString() } }.joinToString("")
        } + """)(?![\p{L}\p{N}])""")

    // Recognizer output only. Leave the user's manual edits, original audio and all numbers intact.
    fun bilingual(text:String):String = aliasPattern.replace(text) { m ->
        val term = aliases[CategoryResolver.normalize(m.groupValues[2])] ?: return@replace m.value
        val prefix = m.groupValues[1]
        if (prefix.isEmpty()) term else "$prefix $term"
    }

    private fun score(text:String):Int {
        val tokens = words.findAll(CategoryResolver.normalize(text)).map { it.value }.toList()
        val distinct = tokens.toSet()
        return distinct.sumOf { (EgyptianVocabulary.weights[it] ?: 0) + if(it in finance) 6 else 0 } -
            (tokens.size - distinct.size - 1).coerceAtLeast(0) * 2
    }

    fun select(primary:String, alternative:String):String {
        val a=VoiceText.clean(primary)
        val b=VoiceText.clean(alternative)
        if (a.isBlank()) return b
        if (b.isBlank() || a==b) return a
        if (VoiceText.mixed(a) && !VoiceText.mixed(b)) return a
        if (VoiceText.mixed(b) && !VoiceText.mixed(a) && arabic.containsMatchIn(a)) return b
        if (latin.containsMatchIn(a.lowercase()) && !arabic.containsMatchIn(a)) return a
        return if (score(b) > score(a) + 2) b else a
    }
}
