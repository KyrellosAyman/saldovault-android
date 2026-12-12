package com.saldovault.core

import java.math.BigDecimal

data class WordNumber(val value:BigDecimal,val start:Int,val end:Int,val ambiguous:Boolean=false)

/** English and Egyptian/standard Arabic number phrases, retaining source offsets. */
object NumberWords {
    private enum class SmallShape { NONE, UNIT, TENS, HUNDREDS, COMPLETE }
    private fun smallShape(value:Int)=when {
        value in 1..9 -> SmallShape.UNIT
        value in 20..90&&value%10==0 -> SmallShape.TENS
        value in 200..900&&value%100==0 -> SmallShape.HUNDREDS
        else -> SmallShape.COMPLETE
    }
    private val small=buildMap<String,Int> {
        fun add(n:Int,vararg names:String){names.forEach { put(CategoryResolver.normalize(it),n) }}
        add(0,"zero","صفر");add(1,"one","واحد","واحدة","احد","إحدى");add(2,"two","اثنين","اثنان","اتنين","اثنا","اثنتا","اثنتي","اثنتان","اثنتين");add(3,"three","ثلاثة","تلاتة","تلاته","ثلاث","تلات");add(4,"four","اربعة","اربعه","اربع");add(5,"five","خمسة","خمسه","خمس");add(6,"six","ستة","سته","ست");add(7,"seven","سبعة","سبعه","سبع");add(8,"eight","ثمانية","تمانية","تمانيه","تمنية","ثمان","تمان");add(9,"nine","تسعة","تسعه","تسع");add(10,"ten","عشرة","عشره","عشر")
        add(11,"eleven","حداشر","احدعشر");add(12,"twelve","اتناشر");add(13,"thirteen","تلاتاشر");add(14,"fourteen","اربعتاشر");add(15,"fifteen","خمستاشر");add(16,"sixteen","ستاشر");add(17,"seventeen","سبعتاشر");add(18,"eighteen","تمنتاشر");add(19,"nineteen","تسعتاشر")
        add(20,"twenty","عشرين","عشرون");add(30,"thirty","تلاتين","ثلاثين","ثلاثون");add(40,"forty","اربعين","اربعون");add(50,"fifty","خمسين","خمسون");add(60,"sixty","ستين","ستون");add(70,"seventy","سبعين","سبعون");add(80,"eighty","تمانين","ثمانين","ثمانون");add(90,"ninety","تسعين","تسعون")
        add(200,"ميتين","متين","مائتين","مئتين","مئتان","مائتان","مئتا","مائتا");add(300,"تلتمية","تلتميه","تلاتمية","تلاتميه","ثلاثمائة","ثلاثمئة");add(400,"ربعمية","اربعمية","اربعمائة","أربعمئة");add(500,"خمسمية","خمسميه","خمسمائة","خمسمئة");add(600,"ستمية","ستمائة","ستمئة");add(700,"سبعمية","سبعمائة","سبعمئة");add(800,"تمنمية","ثمانمائة","ثمانمئة");add(900,"تسعمية","تسعمائة","تسعمئة")
    }
    private val scales=mapOf("hundred" to 100L,"مية" to 100L,"ميه" to 100L,"مائة" to 100L,"مئة" to 100L,"thousand" to 1000L,"thousands" to 1000L,"الف" to 1000L,"الاف" to 1000L,"الفين" to 2000L,"million" to 1000000L,"مليون" to 1000000L,"مليونين" to 2000000L,"ملايين" to 1000000L,"billion" to 1000000000L,"مليار" to 1000000000L)
    private val fractions=mapOf("half" to BigDecimal("0.5"),"نص" to BigDecimal("0.5"),"نصف" to BigDecimal("0.5"),"quarter" to BigDecimal("0.25"),"ربع" to BigDecimal("0.25"))
    private fun key(raw:String,diary:Boolean):String {
        val normalized=CategoryResolver.normalize(raw)
        val n=if(diary) normalized.replace(Regex("ميه$"),"مية")
             .replace(Regex("^(و|ب)?(?:تمنمية|تمانمية|تمنمايه)$"),"$1تمنمية")
            .replace(Regex("^(و|ب)?(?:تلاتمائة|تلتمائة|تلتومية|تلاتومية)$"),"$1تلتمية")
            .replace(Regex("^(و|ب)?(?:ميتين|ماتين|مائتين|ميتان)$"),"$1ميتين") else normalized
        if(n.startsWith("و")&&(n.drop(1) in small||n.drop(1) in scales||n.drop(1) in fractions))return n.drop(1)
        // Egyptian price prefix, as in بعشرين and بمائتين. Only strip
        // it from an attested number, never from arbitrary Arabic words.
        if(diary && n.startsWith("ب") && (n.drop(1) in small || n.drop(1) in scales)) return n.drop(1)
        return n
    }
    private fun numeric(k:String)=k in small||k in scales||k in fractions
    fun find(text:String,diary:Boolean=false):List<WordNumber> {
        fun key(raw:String)=key(raw,diary)
        val words=Regex("\\p{L}[\\p{L}\\p{M}\\u0640]*").findAll(text).toList();val out=mutableListOf<WordNumber>();var i=0
        while(i<words.size) {
            if(!numeric(key(words[i].value))){i++;continue}
            val start=words[i].range.first;var end=words[i].range.last+1;var group=BigDecimal.ZERO;var total=BigDecimal.ZERO;var ambiguous=false;var sawScale=false;var decimal=false;var decimalDigits="";var j=i
            var shape=SmallShape.NONE;var joined=false;var previousArabic=false
            while(j<words.size) {
                val word=words[j];val k=key(word.value)
                if(j>i&&!text.substring(end,word.range.first).matches(Regex("[\\s-]*")))break
                if(k in listOf("and","و","point","فاصلة","فاصله")) {
                    // English "and a half/quarter" is one fraction, not a new amount.
                    val article=k=="and"&&j+2<words.size&&key(words[j+1].value)=="a"&&key(words[j+2].value) in fractions&&
                        text.substring(word.range.last+1,words[j+1].range.first).matches(Regex("[\\s-]*"))
                    if(article) { joined=true;end=words[j+1].range.last+1;j+=2;continue }
                    if(j+1>=words.size||!numeric(key(words[j+1].value)))break
                    if(k in listOf("point","فاصلة","فاصله"))decimal=true else joined=true
                    end=word.range.last+1;j++;continue
                }
                if(!numeric(k))break
                val n=small[k]
                if(decimal) { if(n==null||n !in 0..9)break;decimalDigits+=n.toString() }
                else if(n!=null) {
                    val raw=CategoryResolver.normalize(word.value)
                    val arabic=raw.any { it in '\u0600'..'\u06FF' }
                    val connector=joined||raw.startsWith("و")&&raw !in small&&raw !in scales
                    // Keep clear English tens + units and Arabic units + joined tens.
                    // Do not quietly turn serial/unclear words such as "one two" into 3.
                    val valid=when(shape) {
                        SmallShape.NONE -> true
                        SmallShape.HUNDREDS -> n in 0..99
                        SmallShape.TENS -> n in 1..9
                        SmallShape.UNIT -> n in 20..90&&n%10==0&&connector||n==10&&arabic&&previousArabic
                        SmallShape.COMPLETE -> false
                    }
                    if(!valid)ambiguous=true
                    shape=if(shape==SmallShape.TENS&&n in 1..9||shape==SmallShape.UNIT&&valid)SmallShape.COMPLETE else smallShape(n)
                    previousArabic=arabic;joined=false;group+=BigDecimal(n)
                }
                else if(k in fractions) {
                    val raw=CategoryResolver.normalize(word.value)
                    val connector=joined||raw.startsWith("و")&&raw !in fractions
                    if(sawScale||shape!=SmallShape.NONE&&!connector)ambiguous=true
                    group+=fractions.getValue(k);shape=SmallShape.COMPLETE;joined=false
                }
                else {
                    val scale=scales.getValue(k);sawScale=true
                    if(scale==100L) {
                        if(group>=BigDecimal(100))ambiguous=true
                        group=(if(group.signum()==0)BigDecimal.ONE else group)*BigDecimal(scale)
                        shape=SmallShape.HUNDREDS
                    }else { total+=(if(group.signum()==0)BigDecimal.ONE else group)*BigDecimal(scale);group=BigDecimal.ZERO;shape=SmallShape.NONE }
                    joined=false;previousArabic=false
                }
                end=word.range.last+1;j++
            }
            val value=total+group+(if(decimalDigits.isEmpty())BigDecimal.ZERO else BigDecimal("0.$decimalDigits"))
            out+=WordNumber(value,start,end,ambiguous);i=maxOf(i+1,j)
        }
        return out
    }
}
