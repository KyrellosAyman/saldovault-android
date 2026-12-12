package com.saldovault.app

import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import com.saldovault.app.speech.VoiceLanguage
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.saldovault.app.data.VaultState
import com.saldovault.app.speech.DiaryService
import com.saldovault.core.VoiceNoteLimit
import com.saldovault.core.VoiceDecodePolicy
import com.saldovault.core.VoiceTranscriptionProgress
import org.json.JSONObject
import java.util.Locale

internal fun voiceNoteTime(samples: Int): String {
    val seconds = samples.coerceIn(0, VoiceNoteLimit.maxSamples) / VoiceNoteLimit.sampleRate
    return String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60)
}

@Composable
internal fun VoiceNoteRecorder(state: VaultState, model: VaultModel, activity: MainActivity) {
    var language by rememberSaveable { mutableStateOf(VoiceLanguage.AUTOMATIC.id) }
    val live by DiaryService.liveNote.collectAsState()
    val arabic = LocalArabic.current
    val notes = remember(state.documents) { state.docs("voice").map { JSONObject(it.payload) } }
    val status = notes.map { it.optString("status") }
    val processingNote = notes.firstOrNull { it.optString("status") == "processing" }
    val processing = processingNote != null
    val levels = remember { mutableStateListOf<Float>() }
    val sample = live
    val hidden = LocalAmountsHidden.current
    LaunchedEffect(sample?.samples?.div(1024)) {
        if (sample == null) levels.clear()
        else if (!sample.starting) {
            if (levels.size == 24) levels.removeAt(0)
            levels.add(sample.level)
        }
    }
    fun stop() {
        runCatching { activity.startService(Intent(activity, DiaryService::class.java).setAction(if(sample==null && processing)"pause"else"stop").putExtra("arabic", arabic)) }
            .onFailure { model.report("Could not stop the current voice note. Try again.", "تعذر إيقاف التسجيل الحالي. حاول مجدداً.") }
    }
    SurfaceCard {
        if (sample != null) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(when {
                        sample.stopping -> tr("Saving recording…", "جارٍ حفظ التسجيل…")
                        sample.starting -> tr("Starting microphone…", "جارٍ فتح الميكروفون…")
                        else -> tr("Recording voice note", "جارٍ تسجيل مقطع صوتي")
                    }, style = MaterialTheme.typography.titleMedium)
                    Text(tr("Audio stays on this phone", "يبقى الصوت على هذا الهاتف"),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("${voiceNoteTime(sample.samples)} / 02:00",
                    style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Ltr),
                    modifier = Modifier.testTag("voice-note-timer"))
            }
            LinearProgressIndicator(progress = { VoiceDecodePolicy.progress(sample.samples) },
                color=MaterialTheme.colorScheme.error,
                modifier = Modifier.fillMaxWidth().height(4.dp))
            val activeColor = MaterialTheme.colorScheme.error
            val emptyColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
            Canvas(Modifier.fillMaxWidth().height(38.dp).clearAndSetSemantics { }) {
                val step = size.width / 24
                val leading = 24 - levels.size
                for (index in 0 until 24) {
                    val level = if (index < leading) 0f else (levels[index - leading] * 6f).coerceIn(0f, 1f)
                    val height = (0.12f + level * 0.80f) * size.height / 2
                    val x = step * (index + 0.5f)
                    drawLine(if (index < leading) emptyColor else activeColor, Offset(x, center.y - height), Offset(x, center.y + height),
                        strokeWidth = minOf(3.dp.toPx(), step * 0.55f), cap = StrokeCap.Round)
                }
            }
            Button(onClick = ::stop, enabled = !sample.stopping, colors = ButtonDefaults.buttonColors(containerColor=MaterialTheme.colorScheme.error,contentColor=MaterialTheme.colorScheme.onError),
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("voice-note-stop")) {
                Text(if (sample.stopping) tr("Saving…", "جارٍ الحفظ…") else tr("Stop recording", "إيقاف التسجيل"))
            }
            Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(tr("Live transcription", "التفريغ المباشر"), style = MaterialTheme.typography.labelLarge)
                    val coverage=VoiceTranscriptionProgress.percent(sample.processedSamples,sample.samples,sample.samples>0 && sample.processedSamples>=sample.samples)
                    Text(tr("Transcribed: ${voiceNoteTime(sample.processedSamples)} / ${voiceNoteTime(sample.samples)} · $coverage%",
                        "تم تفريغ: ${voiceNoteTime(sample.processedSamples)} / ${voiceNoteTime(sample.samples)} · $coverage%"),
                        style=MaterialTheme.typography.labelSmall, modifier=Modifier.testTag("voice-note-live-progress"))
                    Text(
                        if (hidden) tr("Preview hidden by amount privacy.", "المعاينة مخفية لحماية خصوصية المبالغ.")
                        else (if (sample.transcript.length > 320) "…" + sample.transcript.takeLast(320) else sample.transcript).ifBlank {
                            if (sample.previewAvailable && sample.phase == "retrying") tr("Retrying local speech engine…", "جارٍ إعادة محاولة التفريغ…")
                            else if (sample.previewAvailable) tr("Listening and transcribing…", "جارٍ الاستماع والتفريغ…")
                            else tr("Live decoding paused. Audio is saved; retrying after stop.", "توقف التفريغ المباشر. الصوت محفوظ؛ ستتم إعادة المحاولة بعد الإيقاف.")
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 6, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("voice-note-live-transcript")
                    )
                    if (!sample.previewAvailable && sample.transcript.isNotBlank())
                        Text(tr("Live decoding paused. Audio is saved; retrying after stop.", "توقف التفريغ المباشر. الصوت محفوظ؛ ستتم إعادة المحاولة بعد الإيقاف."),
                            style = MaterialTheme.typography.bodySmall)
                    if (!hidden && sample.previewAvailable)
                        Text(tr("Processing continues automatically after recording.", "يستمر التفريغ تلقائياً بعد التسجيل."),
                            style = MaterialTheme.typography.labelSmall)
                }
            }
        } else if (processing) {
            val note=requireNotNull(processingNote)
            Text(when(note.optString("processingPhase", "waiting")) {
                "retrying" -> tr("Retrying local speech engine…", "جارٍ إعادة محاولة التفريغ…")
                "finalizing" -> tr("Saving transcript and suggestions…", "جارٍ حفظ النص والاقتراحات…")
                "decoding" -> tr("Transcribing on this phone…", "جارٍ تفريغ المقطع على هذا الهاتف…")
                else -> tr("Preparing offline speech model…", "جارٍ تجهيز نموذج الصوت المحلي…")
            }, style = MaterialTheme.typography.titleMedium)
            val done=note.optInt("processedSamples")
            val total=note.optInt("durationSamples")
            val percent=VoiceTranscriptionProgress.percent(done,total)
            Text("$percent%", style=MaterialTheme.typography.headlineSmall,
                modifier=Modifier.testTag("voice-note-transcription-percent"))
            if (percent == 0) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            else LinearProgressIndicator(progress={percent/100f}, modifier = Modifier.fillMaxWidth())
            Caption(tr("Saved on this phone. You can leave while transcription finishes.", "تم حفظ التسجيل على هاتفك. يمكنك المغادرة أثناء التفريغ."))
            OutlinedButton(onClick = ::stop, colors = readableOutlinedButtonColors(),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(tr("Pause processing", "إيقاف التفريغ مؤقتاً")) }
        } else {
            PanelHeading(R.drawable.ic_voice_entry,tr("New voice note", "مقطع صوتي جديد"))
            Choice(tr("Spoken language","لغة التسجيل"),language,listOf(
                "auto" to tr("Egyptian Arabic + English","مصري وإنجليزي"),
                "ar" to tr("Arabic","العربية"),"en" to tr("English","الإنجليزية")
            )) { language=it }
            Button(onClick = { activity.startVoiceNote(language) { error -> model.report(voiceFailureMessage(error, arabic)) } },
                enabled = "recording" !in status && !LocalBusy.current, colors = readableButtonColors(),
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("voice-note-start")) {
                Icon(painterResource(R.drawable.ic_voice_entry),null,Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(tr("Start recording", "بدء التسجيل")) }
            Caption(tr("2 minutes max · Saved securely · Offline", "دقيقتان كحد أقصى · حفظ آمن · دون إنترنت"))
        }
    }
}

