package com.saldovault.app

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.saldovault.app.data.*
import com.saldovault.app.speech.*
import com.saldovault.core.VoiceTranscriptionProgress
import com.saldovault.core.VoiceText
import com.saldovault.core.FinancialParser
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import org.json.JSONObject
import java.time.*

@Composable private fun voiceLanguageLabel(language: VoiceLanguage): String = when (language) {
    VoiceLanguage.AUTOMATIC -> tr("Egyptian Arabic + English", "مصري وإنجليزي")
    VoiceLanguage.ARABIC -> tr("Arabic", "العربية")
    VoiceLanguage.ENGLISH -> tr("English", "الإنجليزية")
}

@Composable internal fun VoiceSessions(s:VaultState,model:VaultModel,activity:MainActivity,ready:Boolean,onReview:(String)->Unit={}) {
    val ar by rememberUpdatedState(LocalArabic.current)
    val scope=rememberCoroutineScope();var player by remember { mutableStateOf<Job?>(null) };var playing by remember { mutableStateOf<String?>(null) }
    var visible by rememberSaveable { mutableIntStateOf(10) };var removal by rememberSaveable { mutableStateOf<String?>(null) }
    var discard by rememberSaveable { mutableStateOf<String?>(null) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var retention by rememberSaveable { mutableStateOf(s.setting("audioRetentionDays","0")) }
    DisposableEffect(Unit){onDispose{player?.cancel()}}
    val liveActive by remember {
        DiaryService.liveNote.map { it != null }.distinctUntilChanged()
    }.collectAsState(initial = true) // Hide history until capture state is observed.
    // Avoid recomposing the whole note history on waveform updates, and keep the
    // recording experience distraction-free. Saved history returns after capture.
    if (liveActive) return
    val allRows = remember(s.documents) {
        s.docs("voice").sortedByDescending { JSONObject(it.payload).optLong("startedAt",it.updatedAt) }
    }
    val (archived, rows) = remember(allRows) { allRows.partition { JSONObject(it.payload).optBoolean("transcriptCleared") } }
    val pending = remember(s.documents) { s.docs("candidate").map { JSONObject(it.payload) }
        .filterNot { it.optBoolean("provisional") }.groupingBy { it.optString("evidence") }.eachCount() }
    val recording=rows.any { JSONObject(it.payload).optString("status") in setOf("recording","processing") }
    SectionLabel(tr("Saved voice notes","المقاطع الصوتية المحفوظة"))
    if (rows.isEmpty()) EmptyPanel(R.drawable.ic_voice_entry,tr("Your saved recordings appear here.", "ستظهر تسجيلاتك المحفوظة هنا."))
    rows.take(visible).forEach { row->key(row.id) {
        val j=JSONObject(row.payload);val transcript=VoiceText.clean(j.optString("transcript"))
        val evidence=remember(row.id,row.payload) { j.optional("draftEvidence") ?: ("source:"+FinancialParser.fingerprint("voice:"+row.id)) }
        val count=pending[evidence] ?: 0
        var expanded by rememberSaveable { mutableStateOf(false) }
        val audioFlow=remember(row.id) { model.repo.dao.observeAudioExists("chunk:${row.id}:%") }
        val hasAudio by audioFlow.collectAsState(initial=false)
        val status=j.optString("status")
        val preview=status=="interrupted"&&j.optBoolean("reviewAudio")
        SurfaceCard {
            if(preview) {
                Text(tr("Review voice note","معاينة المقطع الصوتي"),style=MaterialTheme.typography.titleMedium,
                    modifier=Modifier.testTag("voice-note-preview").semantics { heading() })
                Text(voiceNoteTime(j.optInt("durationSamples")),style=MaterialTheme.typography.bodyMedium.copy(textDirection=TextDirection.Ltr))
            } else Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                Text(displayDateTime(Instant.ofEpochMilli(j.optLong("startedAt",row.updatedAt)),s.homeZone(),ar),
                    style=MaterialTheme.typography.titleSmall,modifier=Modifier.weight(1f))
                Text(voiceNoteTime(j.optInt("durationSamples")),style=MaterialTheme.typography.labelLarge.copy(textDirection=TextDirection.Ltr),
                    color=MaterialTheme.colorScheme.primary)
            }
            if(!preview && count==0)Caption(when(status){"recording"->tr("Recording","جارٍ التسجيل");"processing"->VoiceTranscriptionProgress.percent(j.optInt("processedSamples"),j.optInt("durationSamples")).let { percent->tr("Transcribing · $percent%","جارٍ التفريغ · $percent%") };"ready"->tr("No pending entries","لا توجد معاملات معلّقة");"interrupted"->tr("Interrupted · saved audio retained","متوقف · الصوت المحفوظ متاح");"restored"->tr("Restored","تمت الاستعادة");else->tr("Partial transcript · check original audio","نص جزئي · راجع الصوت الأصلي")})
            if(!preview) {
                val body=voiceTranscriptPreview(transcript,status in setOf("recording","processing"),ar)
                if(expanded)PagedEvidence(body,row.id) else Text(body.take(280),maxLines=2,
                    overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.bodyMedium)
                if(count>0)Button(onClick={onReview(evidence)},colors=readableButtonColors(),
                    modifier=Modifier.fillMaxWidth().testTag("voice-review-drafts")) {
                    Text(tr("Review transactions · $count","مراجعة المعاملات · $count"))
                }
            }
            if(j.optString("speechQuality") != "" && j.optString("speechQuality") == "compact")
                Caption(tr("Compact offline recognition was used. Check names and amounts before confirming.",
                    "استُخدم نموذج صوت خفيف. راجع الأسماء والمبالغ قبل التأكيد."))
            if(j.optBoolean("manualEdit",false))Caption(tr("Edited transcript · original and audit preserved","نص مُعدل · الأصل والتاريخ محفوظان"))
            FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            if(!preview && transcript.isNotBlank())TextButton(onClick={expanded=!expanded}) {
                Text(if(expanded)tr("Collapse","طي النص") else tr("Full text","النص الكامل"))
            }
            if(status in setOf("ready","restored","partial"))TextButton(onClick={editing=row.id}){Text(tr("Edit transcript","تعديل النص"))}
            listOf(j.optString("error"),j.optString("processingError")).filter { it.isNotBlank() }.distinct().forEach { Caption(voiceFailureMessage(it,ar)) }
            if(hasAudio&&!recording) {
                if(playing==row.id)OutlinedButton(onClick={player?.cancel()}){Text(tr("Stop playback","إيقاف التشغيل"))}
                else OutlinedButton(onClick={
                    val previous=player
                    playing=row.id
                    player=scope.launch {
                        try {
                            previous?.cancelAndJoin()
                            DiaryAudio.play(activity,model.repo,row.id)
                        }catch(e:CancellationException){throw e}catch(e:Exception){model.report(voiceFailureMessage(e.message?:"Playback failed",ar))}
                        finally{if(player===coroutineContext[Job])playing=null}
                    }
                }){Text(if(preview)tr("Play voice note","تشغيل المقطع")else tr("Play original audio","تشغيل الصوت الأصلي"))}
                if(status!="interrupted"&&expanded)TextButton(onClick={removal=row.id}){Text(tr("Remove original audio","إزالة الصوت الأصلي"))}
            }
            }
            if(status=="interrupted"&&hasAudio) {
                var selectedLanguage by rememberSaveable { mutableStateOf(j.optString(VoiceLanguage.extra)) }
                var languageMenu by remember { mutableStateOf(false) }
                val resume = { scope.launch {
                    player?.cancelAndJoin()
                    try { activity.startForegroundService(Intent(activity,DiaryService::class.java).setAction("resume")
                        .putExtra("session",row.id).putExtra("arabic",ar).putExtra(VoiceLanguage.extra,selectedLanguage)) }
                    catch(e:Exception){model.report(voiceFailureMessage(e.message?:"Saved audio could not resume",ar))}
                }; Unit }
                if(preview) {
                    Box {
                        OutlinedButton(onClick = { languageMenu = true }, enabled = !recording && !LocalBusy.current,
                            modifier = Modifier.testTag("voice-language")) {
                            val label = voiceLanguageLabel(VoiceLanguage.fromId(selectedLanguage))
                            Text(tr("Spoken language · $label", "لغة المقطع · $label"))
                        }
                        DropdownMenu(expanded = languageMenu, onDismissRequest = { languageMenu = false }) {
                            for (option in VoiceLanguage.entries) {
                                DropdownMenuItem(text = { Text(voiceLanguageLabel(option)) }, onClick = {
                                    selectedLanguage = option.id
                                    languageMenu = false
                                }, modifier = Modifier.testTag("voice-language-${option.id}"))
                            }
                        }
                    }
                    Caption(tr("Choose Egyptian Arabic + English for mixed speech.", "اختر مصري وإنجليزي للمقاطع المختلطة."))
                    Button(colors=readableButtonColors(),onClick=resume,enabled=ready&&!recording&&!LocalBusy.current,
                        modifier=Modifier.testTag("voice-note-transcribe")) { Text(tr("Transcribe voice note","تفريغ المقطع الصوتي")) }
                    TextButton(enabled=!recording&&!LocalBusy.current,onClick={discard=row.id}) { Text(tr("Discard voice note","حذف المقطع الصوتي")) }
                } else OutlinedButton(colors=readableOutlinedButtonColors(),onClick=resume,enabled=ready&&!recording) {
                    Text(tr("Resume saved audio","استكمال الصوت المحفوظ"))
                }
            }
        }
    } }
    if(rows.size>visible)OutlinedButton(onClick={visible+=10}){Text(tr("Show 10 more diaries","عرض ١٠ يوميات أخرى"))}
    if(archived.any { !JSONObject(it.payload).has("audioRemovedAt") }) HelpDetails(tr("Reviewed recordings","التسجيلات التي تمت مراجعتها")) {
        archived.forEach { row -> key(row.id) {
            val exists by remember(row.id) { model.repo.dao.observeAudioExists("chunk:${row.id}:%") }.collectAsState(initial=false)
            if(exists) {
                val note=JSONObject(row.payload)
                SurfaceCard {
                    Text(displayDateTime(Instant.ofEpochMilli(note.optLong("startedAt",row.updatedAt)),s.homeZone(),ar))
                    FlowRow {
                        TextButton(enabled=!recording,onClick={
                            val previous=player
                            if(playing==row.id)previous?.cancel() else {
                                playing=row.id
                                player=scope.launch {
                                    try { previous?.cancelAndJoin(); DiaryAudio.play(activity,model.repo,row.id) }
                                    catch(e:CancellationException){throw e}
                                    catch(e:Exception){model.report(voiceFailureMessage(e.message?:"Playback failed",ar))}
                                    finally { if(player===coroutineContext[Job])playing=null }
                                }
                            }
                        }){Text(if(playing==row.id)tr("Stop playback","إيقاف التشغيل")else tr("Play original audio","تشغيل الصوت الأصلي"))}
                        TextButton(enabled=!recording,onClick={removal=row.id}){Text(tr("Remove original audio","إزالة الصوت الأصلي"))}
                    }
                }
            }
        } }
    }
    HelpDetails(tr("Audio storage","تخزين الصوت")) {
    Field(tr("Keep original audio · days · 0 means forever","الاحتفاظ بالصوت الأصلي · أيام · صفر دائماً"),retention,{retention=it},numeric=true)
    OutlinedButton(onClick={model.execute { val days=retention.toInt();require(days in 0..3650);model.repo.setting("audioRetentionDays",days.toString());DiaryAudio.prune(activity,model.repo,days) }}){Text(tr("Save audio retention","حفظ مدة الاحتفاظ بالصوت"))}
    Caption(tr("Reviewed transcripts clear automatically. This setting controls original recordings. Interrupted audio stays available.","يُحذف النص بعد مراجعة كل المعاملات. تتحكم هذه المدة في التسجيلات الأصلية فقط. تظل التسجيلات المتوقفة متاحة."))
    }
    OfflineVoiceModel(activity, enabled = ready && !recording && !LocalBusy.current)
    discard?.let { id -> VaultDialog(onDismissRequest={discard=null},title={DialogHeading(tr("Discard this recording?","حذف هذا المقطع؟"))},
        text={Text(tr("This removes the untranscribed recording.","سيُحذف المقطع قبل تفريغه."))},
        confirmButton={Button(onClick={discard=null;player?.cancel();model.execute { DiaryAudio.discardVoiceNote(activity,model.repo,id) }}) { Text(tr("Discard","حذف")) }},
        dismissButton={TextButton(onClick={discard=null}) { Text(tr("Keep recording","الاحتفاظ بالمقطع")) }}) }
    editing?.let { id->DiaryTranscriptEditor(s,model,id){editing=null} }
    removal?.let { id->AlertDialog(onDismissRequest={removal=null},title={Text(tr("Remove original audio?","إزالة الصوت الأصلي؟"),modifier=Modifier.semantics { heading() })},text={Text(tr("Your financial records will stay. Keep an encrypted audio backup first if you need the recording later.","ستبقى المعاملات المالية. احتفظ بنسخة صوتية مشفرة أولاً إذا احتجت التسجيل لاحقاً."))},confirmButton={Button(onClick={removal=null;player?.cancel();model.execute { DiaryAudio.remove(activity,model.repo,id) }}){Text(tr("Remove audio","إزالة الصوت"))}},dismissButton={TextButton(onClick={removal=null}){Text(tr("Cancel","إلغاء"))}}) }
}
