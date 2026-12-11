package com.saldovault.app

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import com.saldovault.app.data.*
import com.saldovault.app.integration.*
import org.json.JSONObject
import java.util.UUID

@Composable internal fun DiaryTranscriptEditor(s:VaultState,model:VaultModel,id:String,close:()->Unit) {
    val voice=s.docs("voice").firstOrNull { it.id==id }?:return
    val initial=JSONObject(voice.payload).optString("transcript")
    val text=model.diaryEdits[id]?:initial
    val defaultReason=tr("Corrected transcription","تصحيح النص")
    var reason by rememberSaveable(id) { mutableStateOf(defaultReason) }
    val key=rememberSaveable(id){UUID.randomUUID().toString()}
    Editor(tr("Edit transcript","تعديل النص"),close,{model.execute(onSuccess={model.diaryEdits.remove(id);close()}) {
        CaptureService(model.repo).editDiary(model.repo,id,text,reason,key)
    }}) {
        Field(tr("Arabic + English transcript","النص العربي والإنجليزي"),text,{model.diaryEdits[id]=it},lines=8)
        Field(tr("Reason","السبب"),reason,{reason=it})
        Caption(tr("The original and revision are preserved. If any diary entries are already logged, this edit does not re-post or silently change them; correct those entries from Transaction details. Pending drafts retain their original evidence.","يُحفظ الأصل والتعديل. إذا كانت معاملات اليومية مسجلة، فلن يُعيد التعديل تسجيلها أو يُغير مبالغها تلقائياً؛ صححها من تفاصيل المعاملة. تحتفظ المسودات المعلقة بدليلها الأصلي."))
    }
}
