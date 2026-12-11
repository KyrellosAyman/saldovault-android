package com.saldovault.core

/** A user-confirmed bank template, restricted to its sender and mapped account. */
data class SmsTemplate(val sender:String,val signature:String,val accountId:String,val currency:Currency,val kind:EntryKind,val categoryId:String) {
    fun trusted(candidate:CaptureCandidate,actualSender:String):CaptureCandidate? {
        if(actualSender!=sender||shape(candidate.text)!=signature||candidate.accountId!=accountId||candidate.amount?.currency!=currency||candidate.kind!=kind)return null
        val fixed=candidate.copy(categoryId=categoryId,issues=candidate.issues-"category_unknown")
        return fixed.takeIf { it.canAutoPost(true,true,false) }
    }
    companion object {
        // Preserve polarity before punctuation normalization; a -250 debit is not a +250 credit.
        fun shape(text:String)=CategoryResolver.normalize(Digits.normalize(text).replace("+"," polarityplus ").replace(Regex("[-−](?=\\s*\\d)")," polarityminus ").replace(Regex("\\d[\\d,.]*")," number "))
    }
}
