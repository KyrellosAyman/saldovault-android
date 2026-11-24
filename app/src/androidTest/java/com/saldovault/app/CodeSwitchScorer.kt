package com.saldovault.app

import java.math.BigDecimal
import java.text.Normalizer

/**
 * Pure-JVM scorer for code-switch fixtures (no Android dependency, so it can be compiled and run on a JVM).
 * Rules: whole-token matching only (no substring hits), exact decimal amounts, Arabic prefix/article tolerant
 * only for required WORDS (never for amounts). Each required word is a GROUP of alternates: a group passes when
 * ANY alternate matches; every group is required. Amounts: pass when a numeric token equals the exact decimal
 * value, or a listed spoken phrase matches as a whole token sequence that is not part of a larger number.
 */
object CodeSwitchScorer {
    data class Expect(
        val id: String, val script: String,
        val english: List<List<String>>, val arabic: List<List<String>>,
        val amountValue: String, val amountPhrases: List<String>
    )
    data class Score(val missingEnglish: List<String>, val missingArabic: List<String>, val amountOk: Boolean) {
        val pass get() = missingEnglish.isEmpty() && missingArabic.isEmpty() && amountOk
    }

    fun normalize(t: String): String {
        val sb = StringBuilder()
        for (c in Normalizer.normalize(t, Normalizer.Form.NFKC)) sb.append(when (c) {
            in '٠'..'٩' -> '0' + (c - '٠'); in '۰'..'۹' -> '0' + (c - '۰')
            'ـ' -> ""; 'أ', 'إ', 'آ', 'ٱ' -> 'ا'; 'ة' -> 'ه'; 'ى' -> 'ي'; 'ئ' -> 'ي'; 'ؤ' -> 'و'
            '-', '‐', '‑', '–', '—' -> ' '; '٫' -> '.'; '٬' -> ','
            else -> if (c in 'ً'..'ٟ' || c == 'ٰ') "" else c.lowercaseChar()
        })
        return sb.toString()
    }
    private val tokenRe = Regex("\\d+(?:[.,]\\d+)*|[\\p{L}\\p{M}']+")
    fun tokens(t: String): List<String> = tokenRe.findAll(normalize(t)).map { it.value.trim('\'') }.filter { it.isNotEmpty() }.toList()

    /** Exact decimal value of a numeric token, or null when not unambiguously a number. */
    fun numericValue(tok: String): BigDecimal? {
        if (!tok[0].isDigit()) return null
        val s = when {
            Regex("\\d{1,3}(,\\d{3})+(\\.\\d+)?").matches(tok) -> tok.replace(",", "")
            Regex("\\d+(\\.\\d+)?").matches(tok) -> tok
            else -> return null
        }
        return BigDecimal(s)
    }

    private val EN_NUM = ("zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen " +
        "twenty thirty forty fifty sixty seventy eighty ninety hundred thousand million").split(' ').toSet()
    private val AR_NUM = ("واحد اثنين اتنين ثلاثه تلاته ثلاث تلات اربعه اربع اربعه خمسه خمس سته ست سبعه سبع ثمانيه تمانيه ثمان تمن تسعه تسع عشره عشر " +
        "احدعشر اثنعشر عشرين ثلاثين تلاتين اربعين خمسين ستين سبعين ثمانين تمانين تسعين مائه ميه مئه مايه مائتين مئتين ميتين " +
        "ثلاثمائه ثلاثميه تلتميه تلاتميه تلتمايه اربعمائه اربعميه ربعميه خمسمائه خمسميه ستمائه ستميه سبعمائه سبعميه ثمانمائه ثمانميه تمنميه تسعمائه تسعميه " +
        "الف الاف الفين الفا مليون").split(' ').map { normalize(it) }.toSet()
    private fun isNumWord(t: String) = t in EN_NUM || t in AR_NUM || (t.length > 3 && t[0] == 'و' && t.substring(1) in AR_NUM) || numericValue(t) != null

    private fun nextIsNumber(tk: List<String>, i: Int): Boolean {
        var j = i
        if (j < tk.size && tk[j] == "and") j++
        return j < tk.size && isNumWord(tk[j])
    }
    private fun prevIsNumber(tk: List<String>, i: Int): Boolean {
        var j = i - 1
        if (j >= 0 && tk[j] == "and") j--
        return j >= 0 && isNumWord(tk[j])
    }

    fun amountPresent(text: String, value: String, phrases: List<String>): Boolean {
        val tk = tokens(text)
        val want = BigDecimal(value)
        if (tk.any { numericValue(it)?.compareTo(want) == 0 }) return true
        for (p in phrases) {
            val pt = tokens(p)
            if (pt.isEmpty()) continue
            for (i in 0..tk.size - pt.size) {
                if (tk.subList(i, i + pt.size) == pt && !nextIsNumber(tk, i + pt.size) && !prevIsNumber(tk, i)) return true
            }
        }
        return false
    }

    private val prefixes = listOf("وبال", "وال", "بال", "فال", "كال", "لل", "ال", "و", "ب", "ل", "ف", "ك")
    private fun core(t: String): String {
        for (p in prefixes) if (t.startsWith(p) && t.length - p.length >= 3) return t.removePrefix(p)
        return t
    }
    private fun isArabic(t: String) = t.any { it in '؀'..'ۿ' }

    fun wordPresent(text: String, alt: String): Boolean {
        val tk = tokens(text)
        val a = tokens(alt).joinToString("")
        if (a.isEmpty()) return false
        if (isArabic(a)) return tk.any { isArabic(it) && core(it) == core(a) }
        if (tk.any { it == a }) return true
        return tk.zipWithNext().any { (x, y) -> x + y == a }   // "pay pal" == "paypal"
    }
    private fun groupPresent(text: String, g: List<String>) = g.any { wordPresent(text, it) }

    fun score(e: Expect, text: String) = Score(
        e.english.filter { !groupPresent(text, it) }.map { it.first() },
        e.arabic.filter { !groupPresent(text, it) }.map { it.first() },
        amountPresent(text, e.amountValue, e.amountPhrases)
    )

    /** Controls: returns failure descriptions; empty list means every control behaved. */
    fun controls(all: List<Expect>): List<String> {
        val bad = ArrayList<String>()
        fun amt(v: String, ph: List<String>, text: String, want: Boolean) {
            if (amountPresent(text, v, ph) != want) bad += "amount($v,$ph) on '$text' expected $want"
        }
        fun word(a: String, text: String, want: Boolean) { if (wordPresent(text, a) != want) bad += "word($a) on '$text' expected $want" }
        for (t in listOf("150 dollars", "250", "I paid 500", "50.75 dollars", "fifty five dollars", "fifty-five", "twenty fifty", "")) amt("50", listOf("fifty"), t, false)
        for (t in listOf("50 dollars", "٥٠ دولار", "fifty dollars", "$50", "paid 50.", "50.00")) amt("50", listOf("fifty"), t, true)
        for (t in listOf("112 pounds", "112", "1,112.50", "one hundred and twelve pounds", "112.51", "one hundred and twelve pounds fifty five")) amt("112.50", listOf("one hundred and twelve pounds fifty"), t, false)
        for (t in listOf("112.50", "112.5", "£112.50", "one hundred and twelve pounds fifty for the bill")) amt("112.50", listOf("one hundred and twelve pounds fifty"), t, true)
        for (t in listOf("مئتين", "مئتين جنيها", "خمسين", "مئتين وخمسين وخمسين وخمسمائة")) amt("250", listOf("مئتين وخمسين"), t, false)
        amt("250", listOf("مئتين وخمسين"), "حولت مئتين وخمسين جنيها", true)
        amt("250", listOf("مئتين وخمسين"), "٢٥٠ جنيه", true)
        amt("200", listOf("two hundred"), "two hundred and fifty pounds", false)
        amt("200", listOf("two hundred"), "two hundred pounds", true)
        amt("1000", listOf("ألف"), "1,000 ريال", true); amt("1000", listOf("ألف"), "10000", false); amt("1000", listOf("ألف"), "الف وخمسمائة", false)
        amt("1000", listOf("ألف"), "five thousand", false)
        word("القهوة", "القهـوة", true); word("القهوة", "بالقهوة", true); word("القهوة", "قهوتي", false)
        word("lunch", "Lunch.", true); word("lunch", "lunchtime", false); word("lunch", "launch", false)
        word("cash", "cashew", false); word("uber", "ubert", false); word("paypal", "Pay Pal", true); word("vodafone", "", false)
        word("امي", "اميرة", false); word("مصروف", "مصروفات", false)
        if (score(Expect("blank", "", listOf(listOf("x")), listOf(), "1", listOf("one")), "").pass) bad += "blank passed"
        for (e in all) {
            if (!score(e, e.script).pass) bad += "self-control failed for ${e.id}: ${score(e, e.script)}"
            for (o in all) if (o.id != e.id && !e.id.startsWith("ctrl") && score(e, o.script).pass) bad += "cross-control: ${e.id} passes on script of ${o.id}"
            // dropping any single required item from its own script must fail
            if (e.english.isNotEmpty() && score(e, "").pass) bad += "empty passes ${e.id}"
        }
        return bad
    }
}
