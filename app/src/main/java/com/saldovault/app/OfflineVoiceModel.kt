package com.saldovault.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.saldovault.app.speech.SawtPack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
internal fun OfflineVoiceModel(activity: MainActivity, enabled: Boolean) {
    if (!SawtPack.supported) return
    val scope = rememberCoroutineScope()
    var modelInstalled by remember { mutableStateOf(SawtPack.installed(activity) != null) }
    var progress by remember { mutableStateOf<Int?>(null) }
    var failed by remember { mutableStateOf(false) }
    var importJob by remember { mutableStateOf<Job?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && importJob == null) {
            failed = false
            progress = 0
            importJob = scope.launch {
                try {
                    SawtPack.install(activity.applicationContext, uri) { progress = it }
                    modelInstalled = true
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    failed = true
                } finally {
                    progress = null
                    importJob = null
                }
            }
        }
    }
    HelpDetails(tr("Offline speech model", "نموذج تفريغ الصوت دون إنترنت")) {
        if (modelInstalled) {
            Caption(tr("Sawt is installed for Arabic and English.", "نموذج صوت مثبّت للعربية والإنجليزية."))
        } else {
            Caption(tr("Select the 2.55 GB Sawt model file from Drive or this device.",
                "اختر ملف نموذج صوت بحجم ٢٫٥٥ جيجابايت من درايف أو من الجهاز."))
        }
        progress?.let { percent ->
            Caption(tr("Installing · $percent%", "جارٍ التثبيت · $percent٪"))
            TextButton(onClick = { importJob?.cancel() }) { Text(tr("Cancel", "إلغاء")) }
        }
        if (failed) {
            Caption(tr("Installation failed. Check the model file and available storage.",
                "تعذّر التثبيت. تحقق من ملف النموذج والمساحة المتاحة."))
        }
        OutlinedButton(
            onClick = { picker.launch(arrayOf("*/*")) },
            enabled = enabled && importJob == null,
            modifier = Modifier.testTag("sawt-model-import")
        ) {
            Text(tr("Select model file", "اختيار ملف النموذج"))
        }
    }
}
