package com.saldovault.core

import java.text.Normalizer
import java.util.Locale

object EntryTags {
    fun key(value:String)=Normalizer.normalize(value.trim().removePrefix("#"),Normalizer.Form.NFKC).lowercase(Locale.ROOT)
    fun select(entries:List<JournalEntry>,tags:(String)->List<String>,tag:String):List<JournalEntry> {
        if(tag.isBlank())return entries
        val wanted=key(tag);val selected=entries.filter { e->tags(e.id).any { key(it)==wanted } }.map { it.id }.toSet()
        return entries.filter { it.id in selected||it.reversesId in selected }
    }
    fun validate(values:List<String>):List<String> {
        require(values.size<=20) { "Use up to 20 tags per transaction" }
        return values.map { it.trim().removePrefix("#").trim() }.onEach { tag->require(tag.isNotBlank()&&tag.length<=40&&tag.none(Char::isISOControl)) { "Tags need 1–40 visible characters" } }.distinctBy(::key)
    }
}
