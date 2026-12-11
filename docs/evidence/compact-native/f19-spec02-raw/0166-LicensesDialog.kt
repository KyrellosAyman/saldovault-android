package com.saldovault.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable internal fun LicensesButton() {
    var open by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick={open=true}){Text(tr("Licenses & acknowledgements","التراخيص والشكر"))}
    if(open) {
        val context=LocalContext.current
        val notices by produceState<List<Pair<String,String>>?>(null) { value=withContext(Dispatchers.IO) {
            context.assets.list("licenses").orEmpty().sorted().map { name->name to context.assets.open("licenses/$name").bufferedReader().use { it.readText() } }
        } }
        AlertDialog(onDismissRequest={open=false},title={Text(tr("Licenses & acknowledgements","التراخيص والشكر"),modifier=Modifier.semantics { heading() })},text={Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(tr("SaldoVault uses the components acknowledged below. Large speech models are downloaded separately with their license and source disclosed.","يستخدم SaldoVault المكونات المذكورة أدناه. تُنزّل نماذج التعرف الكبيرة بشكل منفصل مع بيان مصدرها وترخيصها."))
            notices?.forEach { (name,text)->Text(name,style=MaterialTheme.typography.titleSmall,modifier=Modifier.semantics { heading() });Text(text,style=MaterialTheme.typography.bodySmall) }?:LinearProgressIndicator(Modifier.fillMaxWidth())
        }},confirmButton={TextButton(onClick={open=false}){Text(tr("Close","إغلاق"))}})
    }
}
