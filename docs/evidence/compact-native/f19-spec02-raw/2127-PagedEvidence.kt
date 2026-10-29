package com.saldovault.app

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable

/** Bound text layout work while retaining every character of long diary evidence. */
@Composable internal fun PagedEvidence(text:String,id:String) {
    var page by rememberSaveable(id) { mutableIntStateOf(0) }
    val count=maxOf(1,(text.length+1999)/2000)
    if(page>=count)page=count-1
    Text(text.substring(page*2000,minOf(text.length,(page+1)*2000)))
    if(count>1)Row {
        TextButton(colors=readableTextButtonColors(),enabled=page>0,onClick={page--}){Text(tr("Previous","السابق"))}
        Text("${page+1} / $count")
        TextButton(colors=readableTextButtonColors(),enabled=page<count-1,onClick={page++}){Text(tr("Next","التالي"))}
    }
}
