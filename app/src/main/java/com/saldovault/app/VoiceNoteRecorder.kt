package com.saldovault.app

import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.saldovault.app.data.VaultState
import com.saldovault.app.speech.DiaryService
import com.saldovault.core.VoiceNoteLimit
import org.json.JSONObject
import java.util.Locale

internal fun voiceNoteTime(samples: Int): String {
    val seconds = samples.coerceIn(0, VoiceNoteLimit.maxSamples) / VoiceNoteLimit.sampleRate
    return String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60)
}

@Composable
internal fun VoiceNoteRecorder(state: VaultState, model: VaultModel, activity: MainActivity) {
    val live by DiaryService.liveNote.collectAsState()
    val arabic = LocalArabic.current
    val status = remember(state.documents) { state.docs("voice").map { JSONObject(it.payload).optString("status") } }
    val processing = "processing" in status
    val levels = remember { mutableStateListOf<Float>() }
    val sample = live
    LaunchedEffect(sample?.samples?.div(1024)) {
        if (sample == null) levels.clear()
        else if (!sample.starting) {
            if (levels.size == 24) levels.removeAt(0)
            levels.add(sample.level)
        }
    }
    fun stop() {
        runCatching { activity.startService(Intent(activity, DiaryService::class.java).setAction("stop").putExtra("arabic", arabic)) }
            .onFailure { model.report("Could not stop the current voice note. Try again.", "تعذر إيقاف التسجيل الحالي. حاول مجدداً.") }
    }
    SurfaceCard {
        if (sample != null) {
            Text(if (sample.starting) tr("Starting microphone…", "جارٍ فتح الميكروفون…") else tr("Recording voice note", "جارٍ تسجيل مقطع صوتي"),
                style = MaterialTheme.typography.titleMedium)
            Text("${voiceNoteTime(sample.samples)} / 02:00",
                style = MaterialTheme.typography.headlineSmall.copy(textDirection = TextDirection.Ltr),
                modifier = Modifier.testTag("voice-note-timer"))
            val activeColor = MaterialTheme.colorScheme.primary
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
            Text(tr("Live transcript", "التفريغ المباشر"), style = MaterialTheme.typography.labelLarge)
            Text(
                sample.transcript.ifBlank {
                    if (sample.previewAvailable) tr("Listening… words appear as audio is processed.", "جارٍ الاستماع… ستظهر الكلمات أثناء معالجة الصوت.")
                    else tr("Live preview unavailable. Saved audio can still be transcribed.", "التفريغ المباشر غير متاح. يمكنك تفريغ الصوت المحفوظ.")
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("voice-note-live-transcript")
            )
            Button(onClick = ::stop, colors = readableButtonColors(), modifier = Modifier.fillMaxWidth().testTag("voice-note-stop")) {
                Text(tr("Stop recording", "إيقاف التسجيل"))
            }
        } else if (processing) {
            Text(tr("Transcribing on this phone…", "جارٍ تفريغ المقطع على هذا الهاتف…"))
            OutlinedButton(onClick = ::stop, colors = readableOutlinedButtonColors()) { Text(tr("Pause processing", "إيقاف التفريغ مؤقتاً")) }
        } else {
            Button(onClick = { activity.startVoiceNote { error -> model.report(voiceFailureMessage(error, arabic)) } },
                enabled = "recording" !in status && !LocalBusy.current, colors = readableButtonColors(),
                modifier = Modifier.fillMaxWidth().testTag("voice-note-start")) { Text(tr("Start recording", "بدء التسجيل")) }
            Caption(tr("Up to 2 minutes · Live offline transcription", "حتى دقيقتين · تفريغ مباشر دون إنترنت"))
        }
    }
}
