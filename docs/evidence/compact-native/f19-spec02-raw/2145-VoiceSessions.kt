package com.saldovault.app

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.saldovault.app.data.*
import com.saldovault.app.speech.*
import kotlinx.coroutines.*
import org.json.JSONObject
import java.time.*

@Composable internal fun VoiceSessions(s:VaultState,model:VaultModel,activity:MainActivity,ready:Boolean) {
    val ar by rememberUpdatedState(LocalArabic.current)
    val scope=rememberCoroutineScope();var player by remember { mutableStateOf<Job?>(null) };var playing by remember { mutableStateOf<String?>(null) }
    var visible by rememberSaveable { mutableIntStateOf(10) };var removal by rememberSaveable { mutableStateOf<String?>(null) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var retention by rememberSaveable { mutableStateOf(s.setting("audioRetentionDays","0")) }
    DisposableEffect(Unit){onDispose{player?.cancel()}}
    HelpDetails(tr("Audio storage","تخزين الصوت")) {
    Field(tr("Keep original audio · days · 0 means forever","الاحتفاظ بالصوت الأصلي · أيام · صفر دائماً"),retention,{retention=it},numeric=true)
    OutlinedButton(onClick={model.execute { val days=retention.toInt();require(days in 0..3650);model.repo.setting("audioRetentionDays",days.toString());DiaryAudio.prune(activity,model.repo,days) }}){Text(tr("Save audio retention","حفظ مدة الاحتفاظ بالصوت"))}
    Caption(tr("Retention removes only finished original audio. Transcripts and financial records remain. Interrupted audio stays available for recovery.","تزيل مدة الاحتفاظ الصوت المكتمل فقط. تبقى النصوص والمعاملات المالية. يبقى الصوت المتوقف متاحاً للاستكمال."))
    }
    val recording=s.docs("voice").any { JSONObject(it.payload).optString("status") in setOf("recording","processing") }
    val rows=s.docs("voice").sortedByDescending { JSONObject(it.payload).optLong("startedAt",it.updatedAt) }
    rows.take(visible).forEach { row->key(row.id) {
        val j=JSONObject(row.payload);val transcript=j.optString("transcript")
        val audioFlow=remember(row.id) { model.repo.dao.observeAudioExists("chunk:${row.id}:%") }
        val hasAudio by audioFlow.collectAsState(initial=false)
        SurfaceCard {
            val status=j.optString("status")
            Text(Instant.ofEpochMilli(j.optLong("startedAt",row.updatedAt)).atZone(s.homeZone()).toLocalDate().toString())
            Caption(when(status){"recording"->tr("Recording","جارٍ التسجيل");"processing"->tr("Processing on this phone","تتم المعالجة على الهاتف");"ready"->tr("Ready for review","جاهز للمراجعة");"interrupted"->tr("Interrupted · saved audio retained","متوقف · الصوت المحفوظ متاح");"restored"->tr("Restored","تمت الاستعادة");else->tr("Partial transcript · check original audio","نص جزئي · راجع الصوت الأصلي")})
            PagedEvidence(voiceTranscriptPreview(transcript,status in setOf("recording","processing"),ar),row.id)
            if(j.optBoolean("manualEdit",false))Caption(tr("Edited transcript · original and audit preserved","نص مُعدل · الأصل والتاريخ محفوظان"))
            if(status in setOf("ready","restored","partial"))OutlinedButton(onClick={editing=row.id}){Text(tr("Edit transcript","تعديل النص"))}
            listOf(j.optString("error"),j.optString("processingError")).filter { it.isNotBlank() }.distinct().forEach { Caption(voiceFailureMessage(it,ar)) }
            if(hasAudio&&!recording) {
                if(playing==row.id)OutlinedButton(onClick={player?.cancel()}){Text(tr("Stop playback","إيقاف التشغيل"))}
                else OutlinedButton(onClick={player?.cancel();playing=row.id;player=scope.launch {
                    try { DiaryAudio.play(activity,model.repo,row.id) }catch(e:CancellationException){throw e}catch(e:Exception){model.report(voiceFailureMessage(e.message?:"Playback failed",ar))}finally{playing=null}
                }}){Text(tr("Play original audio","تشغيل الصوت الأصلي"))}
                if(status!="interrupted")TextButton(onClick={removal=row.id}){Text(tr("Remove original audio","إزالة الصوت الأصلي"))}
            }
            if(status=="interrupted"&&hasAudio)OutlinedButton(colors=readableOutlinedButtonColors(),onClick={scope.launch { player?.cancelAndJoin();try { activity.startForegroundService(Intent(activity,DiaryService::class.java).setAction("resume").putExtra("session",row.id).putExtra("arabic",ar)) }catch(e:Exception){model.report(voiceFailureMessage(e.message?:"Saved audio could not resume",ar))} }},enabled=ready&&!recording){Text(tr("Resume saved audio","استكمال الصوت المحفوظ"))}
        }
    } }
    if(rows.size>visible)OutlinedButton(onClick={visible+=10}){Text(tr("Show 10 more diaries","عرض ١٠ يوميات أخرى"))}
    editing?.let { id->DiaryTranscriptEditor(s,model,id){editing=null} }
    removal?.let { id->AlertDialog(onDismissRequest={removal=null},title={Text(tr("Remove original audio?","إزالة الصوت الأصلي؟"),modifier=Modifier.semantics { heading() })},text={Text(tr("The transcript and financial records will stay. Keep an encrypted audio backup first if you need the recording later.","سيبقى النص والمعاملات المالية. احتفظ بنسخة صوتية مشفرة أولاً إذا احتجت التسجيل لاحقاً."))},confirmButton={Button(onClick={removal=null;player?.cancel();model.execute { DiaryAudio.remove(activity,model.repo,id) }}){Text(tr("Remove audio","إزالة الصوت"))}},dismissButton={TextButton(onClick={removal=null}){Text(tr("Cancel","إلغاء"))}}) }
}
