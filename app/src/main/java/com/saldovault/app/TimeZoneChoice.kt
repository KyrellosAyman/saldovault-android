package com.saldovault.app

import android.icu.text.TimeZoneNames
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import java.time.ZoneId
import java.util.Locale

internal fun timeZoneLabel(zone:ZoneId,arabic:Boolean):String =
    if(zone.id=="UTC")if(arabic)"التوقيت العالمي (UTC)"else"UTC"
    else TimeZoneNames.getInstance(Locale.forLanguageTag(if(arabic)"ar"else"en")).getExemplarLocationName(android.icu.util.TimeZone.getCanonicalID(zone.id)?:zone.id)?:zone.id.replace('_',' ')

@Composable internal fun TimeZoneChoice(value:ZoneId,onChange:(String)->Unit) {
    val ar=LocalArabic.current
    val options=remember(ar,value.id) {
        fun label(id:String)=timeZoneLabel(ZoneId.of(id),ar)
        val cities=android.icu.util.TimeZone.getAvailableIDs(android.icu.util.TimeZone.SystemTimeZoneType.CANONICAL_LOCATION,null,null).map { it to label(it) }.sortedBy { it.second }
        (listOf(value.id,ZoneId.systemDefault().id,"UTC","Africa/Cairo").distinct().map { it to label(it) }+cities).distinctBy { it.first }
    }
    var open by remember { mutableStateOf(false) };var query by remember { mutableStateOf("") }
    val title=tr("Home time zone","المنطقة الزمنية الأساسية")
    MenuRow(title,value=options.first { it.first==value.id }.second){query="";open=true}
    if(open)AlertDialog(modifier=Modifier.safeDrawingPadding(),onDismissRequest={open=false},title={Text(title,modifier=Modifier.semantics { heading() })},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Field(tr("Find a city","ابحث عن مدينة"),query,{query=it})
        val shown=options.filter { it.second.contains(query,ignoreCase=true)||it.first.contains(query,ignoreCase=true) }
        if(shown.isEmpty())Text(tr("No matching cities","لا توجد مدن مطابقة"))
        LazyColumn(Modifier.heightIn(max=360.dp).selectableGroup()) { items(shown,key={it.first}) { (id,label)->
            Row(Modifier.fillMaxWidth().heightIn(min=48.dp).selectable(selected=id==value.id,role=Role.RadioButton,onClick={onChange(id);open=false}),verticalAlignment=Alignment.CenterVertically) {
                RadioButton(selected=id==value.id,onClick=null);Text(label,modifier=Modifier.weight(1f),color=MaterialTheme.colorScheme.onSurface)
            }
        } }
    }},confirmButton={TextButton(onClick={open=false}){Text(tr("Close","إغلاق"))}})
}
