package com.saldovault.core

import java.math.BigDecimal

data class WordNumber(val value:BigDecimal,val start:Int,val end:Int,val ambiguous:Boolean=false)

/** English and Egyptian/standard Arabic number phrases, retaining source offsets. */
object NumberWords {
    private val small=buildMap<String,Int> {
        fun add(n:Int,vararg names:String){names.forEach { put(CategoryResolver.normalize(it),n) }}
        add(0,"zero","صفر");add(1,"one","واحد","واحدة","احد");add(2,"two","اثنين","اثنان","اتنين","اثنا");add(3,"three","ثلاثة","تلاتة","تلاته","ثلاث","تلات");add(4,"four","اربعة","اربعه","اربع");add(5,"five","خمسة","خمسه","خمس");add(6,"six","ستة","سته","ست");add(7,"seven","سبعة","سبعه","سبع");add(8,"eight","ثمانية","تمانية","تمانيه","تمنية","ثمان","تمان");add(9,"nine","تسعة","تسعه","تسع");add(10,"ten","عشرة","عشره","عشر")
        add(11,"eleven","حداشر","احدعشر");add(12,"twelve","اتناشر");add(13,"thirteen","تلاتاشر");add(14,"fourteen","اربعتاشر");add(15,"fifteen","خمستاشر");add(16,"sixteen","ستاشر");add(17,"seventeen","سبعتاشر");add(18,"eighteen","تمنتاشر");add(19,"nineteen","تسعتاشر")
        add(20,"twenty","عشرين","عشرون");add(30,"thirty","تلاتين","ثلاثين","ثلاثون");add(40,"forty","اربعين","اربعون");add(50,"fifty","خمسين","خمسون");add(60,"sixty","ستين","ستون");add(70,"seventy","سبعين","سبعون");add(80,"eighty","تمانين","ثمانين","ثمانون");add(90,"ninety","تسعين","تسعون")
        add(200,"ميتين","متين","مائتين","مئتين","مئتان");add(300,"تلتمية","تلتميه","ثلاثمائة");add(400,"ربعمية","اربعمية","اربعمائة");add(500,"خمسمية","خمسمائة");add(600,"ستمية","ستمائة");add(700,"سبعمية","سبعمائة");add(800,"تمنمية","ثمانمائة");add(900,"تسعمية","تسعمائة")
    }
    private val scales=mapOf("hundred" to 100L,"مية" to 100L,"ميه" to 100L,"مائة" to 100L,"مئة" to 100L,"thousand" to 1000L,"thousands" to 1000L,"الف" to 1000L,"الاف" to 1000L,"الفين" to 2000L,"million" to 1000000L,"مليون" to 1000000L,"مليونين" to 2000000L,"ملايين" to 1000000L,"billion" to 1000000000L,"مليار" to 1000000000L)
    private fun key(raw:String):String {
        val n=CategoryResolver.normalize(raw)
        if(n.startsWith("و")&&(n.drop(1) in small||n.drop(1) in scales||n.drop(1) in listOf("نص","نصف")))return n.drop(1)
        return n
    }
    private fun numeric(k:String)=k in small||k in scales||k in listOf("half","نص","نصف")
    fun find(text:String):List<WordNumber> {
        val words=Regex("[\\p{L}]+").findAll(text).toList();val out=mutableListOf<WordNumber>();var i=0
        while(i<words.size) {
            if(!numeric(key(words[i].value))){i++;continue}
            val start=words[i].range.first;var end=words[i].range.last+1;var group=BigDecimal.ZERO;var total=BigDecimal.ZERO;var ambiguous=false;var sawScale=false;var decimal=false;var decimalDigits="";var j=i
            while(j<words.size) {
                val word=words[j];val k=key(word.value)
                if(j>i&&!text.substring(end,word.range.first).matches(Regex("[\\s-]*")))break
                if(k in listOf("and","و","point","فاصلة","فاصله")) {
                    if(j+1>=words.size||!numeric(key(words[j+1].value)))break
                    if(k in listOf("point","فاصلة","فاصله"))decimal=true
                    end=word.range.last+1;j++;continue
                }
                if(!numeric(k))break
                val n=small[k]
                if(decimal) { if(n==null||n !in 0..9)break;decimalDigits+=n.toString() }
                else if(n!=null)group+=BigDecimal(n)
                else if(k in listOf("half","نص","نصف")){if(sawScale)ambiguous=true;group+=BigDecimal("0.5")}
                else {
                    val scale=scales.getValue(k);sawScale=true
                    if(scale==100L)group=(if(group.signum()==0)BigDecimal.ONE else group)*BigDecimal(scale)
                    else { total+=(if(group.signum()==0)BigDecimal.ONE else group)*BigDecimal(scale);group=BigDecimal.ZERO }
                }
                end=word.range.last+1;j++
            }
            val value=total+group+(if(decimalDigits.isEmpty())BigDecimal.ZERO else BigDecimal("0.$decimalDigits"))
            out+=WordNumber(value,start,end,ambiguous);i=maxOf(i+1,j)
        }
        return out
    }
}
