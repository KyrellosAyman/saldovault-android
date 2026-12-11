package com.saldovault.core

/** Adjacent audio windows overlap. Drop only an exact normalized boundary match. */
object TranscriptJoiner {
    fun append(previous:String,next:String):String {
        if(previous.isBlank())return next.trim()
        if(next.isBlank())return previous
        val left=previous.trim().split(Regex("\\s+"));val right=next.trim().split(Regex("\\s+"))
        for(count in minOf(24,left.size,right.size) downTo 2) {
            val a=left.takeLast(count).joinToString(" ");val b=right.take(count).joinToString(" ")
            if(CategoryResolver.normalize(a)==CategoryResolver.normalize(b))return (previous.trim()+" "+right.drop(count).joinToString(" ")).trim()
        }
        return previous.trim()+" "+next.trim()
    }
}
