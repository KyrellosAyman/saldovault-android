package com.saldovault.app

import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.saldovault.app.speech.SawtPack
import com.saldovault.app.speech.SawtPhase
import com.saldovault.app.speech.SawtStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@Composable
internal fun OfflineVoiceModel(activity: MainActivity, enabled: Boolean) {
    if (!SawtPack.supported) return
    val context = activity.applicationContext
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf(SawtStatus(SawtPhase.IDLE)) }
    var acting by remember { mutableStateOf(false) }
    var actionError by remember { mutableStateOf<SawtPhase?>(null) }

    LaunchedEffect(context) {
        while (isActive) {
            if (!acting) {
                state = try {
                    SawtPack.status(context)
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    SawtStatus(SawtPhase.FAILED)
                }
            }
            delay(if (state.busy) 800L else 2_000L)
        }
    }

    fun perform(cancel: Boolean) {
        if (acting) return
        acting = true
        actionError = null
        scope.launch {
            try {
                state = if (cancel) SawtPack.cancelDownload(context) else SawtPack.start(context)
                if (!state.busy && state.phase != SawtPhase.READY && state.phase != SawtPhase.IDLE) {
                    actionError = state.phase
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                actionError = SawtPhase.FAILED
            } finally {
                acting = false
            }
        }
    }

    HelpDetails(tr("Offline speech model", "نموذج تفريغ الصوت دون إنترنت")) {
        val phase = if (state.phase == SawtPhase.IDLE) actionError ?: state.phase else state.phase
        val percent = state.percent
        Caption(when (phase) {
            SawtPhase.IDLE -> tr("One-time 4.13 GB download over Wi-Fi. Keep 7 GB free during setup.",
                "يُنزَّل النموذج مرة واحدة عبر الواي فاي بحجم ٤٫١٣ جيجابايت. اترك ٧ جيجابايت متاحة أثناء التثبيت.")
            SawtPhase.WAITING -> tr("Download queued · $percent%", "التنزيل قيد الانتظار · $percent٪")
            SawtPhase.DOWNLOADING -> tr("Downloading · $percent%", "جارٍ التنزيل · $percent٪")
            SawtPhase.VERIFYING -> tr("Verifying download · $percent%", "جارٍ التحقق من التنزيل · $percent٪")
            SawtPhase.PREPARING -> tr("Preparing offline speech · $percent%", "جارٍ تجهيز تفريغ الصوت دون إنترنت · $percent٪")
            SawtPhase.READY -> tr("Offline transcription is ready for Arabic and English.",
                "تفريغ الصوت دون إنترنت جاهز بالعربية والإنجليزية.")
            SawtPhase.NO_SPACE -> tr("Free up 7 GB of storage and try again.", "أفرغ ٧ جيجابايت من مساحة التخزين وحاول مجددًا.")
            SawtPhase.DOWNLOAD_FAILED -> tr("Download interrupted. Check Wi-Fi and try again.",
                "توقّف التنزيل. تحقق من اتصال الواي فاي وحاول مجددًا.")
            SawtPhase.INTEGRITY -> tr("Model verification failed. Try again.", "تعذّر التحقق من النموذج. حاول مجددًا.")
            SawtPhase.FAILED -> tr("Setup stopped. Try again to continue.", "توقّف التثبيت. حاول مجددًا للمتابعة.")
        })
        if (phase == SawtPhase.WAITING || phase == SawtPhase.DOWNLOADING) {
            TextButton(onClick = { perform(cancel = true) }, enabled = !acting) {
                Text(tr("Cancel download", "إلغاء التنزيل"))
            }
        } else if (phase != SawtPhase.READY && !state.busy) {
            OutlinedButton(
                onClick = { perform(cancel = false) }, enabled = enabled && !acting,
                modifier = Modifier.testTag("sawt-model-install")
            ) {
                Text(if (phase == SawtPhase.IDLE) tr("Install offline speech", "تثبيت نموذج الصوت")
                    else tr("Try again", "حاول مجددًا"))
            }
        }
    }
}
