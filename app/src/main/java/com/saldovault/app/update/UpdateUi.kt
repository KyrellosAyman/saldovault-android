package com.saldovault.app.update

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.work.WorkInfo
import com.saldovault.app.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
private fun updatePreferences(context: Context): SharedPreferences {
    val preferences = remember(context.applicationContext) { GithubUpdates.prefs(context.applicationContext) }
    var revision by remember { mutableIntStateOf(0) }
    DisposableEffect(preferences) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> revision++ }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    @Suppress("UNUSED_VARIABLE") val current = revision
    return preferences
}
private fun size(bytes: Long) = String.format(Locale.ROOT, "%.1f MB", bytes / 1_000_000.0)

@Composable
internal fun UpdateBanner(activity: MainActivity, open: () -> Unit) {
    val prefs = updatePreferences(activity)
    val plan = prefs.getString("plan", null)?.let { runCatching { UpdatePlan.parse(it) }.getOrNull() }
        ?.takeIf { it.version > BuildConfig.VERSION_CODE } ?: return
    SurfaceCard(Modifier.testTag("update-home-banner")) {
        Text(tr("App update available", "تحديث التطبيق متاح"), style = MaterialTheme.typography.titleSmall)
        Caption(plan.versionName + " · " + if (plan.ownerTest) tr("Test release", "نسخة تجريبية") else tr("New release", "إصدار جديد"))
        TextButton(onClick = open) { Text(tr("View update", "عرض التحديث")) }
    }
}

@Composable
internal fun UpdateSettings(activity: MainActivity) {
    val prefs = updatePreferences(activity)
    val workers = remember(activity.applicationContext) { GithubUpdates.work(activity.applicationContext) }
    val checks by remember(workers) { workers.getWorkInfosForUniqueWorkFlow(GithubUpdates.CHECK) }.collectAsState(initial = emptyList())
    val periodic by remember(workers) { workers.getWorkInfosForUniqueWorkFlow(GithubUpdates.PERIODIC) }.collectAsState(initial = emptyList())
    val downloads by remember(workers) { workers.getWorkInfosForUniqueWorkFlow(GithubUpdates.DOWNLOAD) }.collectAsState(initial = emptyList())
    val activeDownload = downloads.firstOrNull { !it.state.isFinished }
    val checking = checks.any { !it.state.isFinished } || periodic.any { it.state == WorkInfo.State.RUNNING }
    val plan = GithubUpdates.plan(activity)
    val ready = plan != null && GithubUpdates.ready(activity, plan)
    val scope = rememberCoroutineScope()
    var installing by remember { mutableStateOf(false) }
    var installMessage by remember { mutableStateOf<String?>(null) }
    val ar = LocalArabic.current
    SectionLabel(tr("App updates", "تحديثات التطبيق"))
    SurfaceCard(Modifier.testTag("github-update-settings")) {
        SettingToggle(tr("Automatically check for updates", "التحقق تلقائياً من التحديثات"),
            tr("Checks GitHub on opening (at most once per minute) and periodically in the background.", "يتحقق من GitHub عند فتح التطبيق (مرة في الدقيقة كحد أقصى) ودورياً في الخلفية."),
            prefs.getBoolean("enabled", true)) { GithubUpdates.enable(activity, it) }
        HorizontalDivider()
        SettingToggle(tr("Auto-download on unmetered networks", "التنزيل التلقائي عبر الشبكات غير المحدودة"),
            tr("Verified standard releases only; test releases always need your approval.", "للإصدارات المعتمدة فقط؛ تتطلب النسخ التجريبية موافقتك."),
            prefs.getBoolean("wifi", false)) { GithubUpdates.setWifiDownload(activity, it) }
        Caption(tr("Installed: ", "الإصدار المثبت: ") + BuildConfig.VERSION_NAME)
        val lastCheck=prefs.getLong("checked",0L)
        if(lastCheck>0)Caption(tr("Last checked: ","آخر تحقق: ")+java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT,java.text.DateFormat.SHORT).format(java.util.Date(lastCheck)))
        if(GithubUpdates.notificationsBlocked(activity)) {
            Caption(tr("Update notifications are disabled by Android. The Home update banner still works.","إشعارات التحديث معطلة في أندرويد. يظل تنبيه الصفحة الرئيسية متاحاً."))
            TextButton(onClick={GithubUpdates.openNotificationSettings(activity)}){Text(tr("Notification settings","إعدادات الإشعارات"))}
        }
        if (plan != null) {
            Text(tr("Available: ", "متاح: ") + plan.versionName, style = MaterialTheme.typography.titleSmall)
            if (plan.ownerTest) Caption(tr("Owner-test prerelease. Back up your wallet before installing.",
                "نسخة تجريبية للاختبار. احفظ نسخة احتياطية مشفرة قبل التثبيت."))
            val patch = plan.patch
            if (patch != null) {
                val saving = (100 - patch.file.bytes * 100 / plan.full.bytes).coerceIn(0, 99)
                Caption(tr("Delta", "تحديث جزئي") + ": " + size(patch.file.bytes) +
                    " · " + saving + "% " + tr("smaller", "أقل"))
                Caption(tr("Full APK fallback: ", "التنزيل الكامل البديل: ") + size(plan.full.bytes))
            } else Caption(tr("Full APK download: ", "تنزيل APK كامل: ") + size(plan.full.bytes))
        }
        when {
            activeDownload != null -> {
                val phase = activeDownload.progress.getString("phase")
                val pct = activeDownload.progress.getInt("percent", 0).coerceIn(0, 100)
                val description = when (phase) {
                    "delta" -> tr("Downloading changes", "تنزيل التغييرات")
                    "rebuild" -> tr("Reconstructing signed APK", "إعادة بناء APK الموقع")
                    "full" -> tr("Downloading full APK", "تنزيل APK الكامل")
                    else -> tr("Waiting for network or preparing download", "انتظار الشبكة أو تحضير التنزيل")
                }
                Text(if (phase == null) description else "$description · $pct%")
                if (phase == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                else LinearProgressIndicator(progress = { pct / 100f }, modifier = Modifier.fillMaxWidth())
                TextButton(onClick = { workers.cancelUniqueWork(GithubUpdates.DOWNLOAD) }) { Text(tr("Cancel download", "إلغاء التنزيل")) }
            }
            ready && plan != null -> {
                Button(modifier = Modifier.fillMaxWidth().testTag("update-install"), enabled = !installing && !LocalBusy.current,
                    onClick = {
                        installing = true; installMessage = null
                        scope.launch {
                            try {
                                if (!GithubUpdates.install(activity, plan))
                                    installMessage = if (ar) "اسمح بالتثبيت ثم اضغط تثبيت مجدداً، أو انتظر انتهاء التسجيل الصوتي." else "Allow installation and tap Install again, or wait for active voice processing to finish."
                            } catch (e: CancellationException) { throw e }
                            catch (_: Exception) {
                                GithubUpdates.readyFile(activity, plan).delete()
                                installMessage = if (ar) "تعذر التحقق من التحديث؛ نزّله مجدداً." else "Update verification failed. Download it again."
                            } finally { installing = false }
                        }
                    }) { Text(tr("Install verified update", "تثبيت التحديث الموثق")) }
                Caption(tr("Android will ask you to confirm. Do not uninstall SaldoVault.", "سيطلب Android التأكيد. لا تحذف SaldoVault."))
            }
            plan != null -> Button(onClick = { installMessage = null; GithubUpdates.download(activity, plan) },
                modifier = Modifier.fillMaxWidth().testTag("update-download")) { Text(tr("Download update", "تنزيل التحديث")) }
            checking -> { LinearProgressIndicator(Modifier.fillMaxWidth()); Caption(tr("Checking for updates…", "التحقق من التحديثات…")) }
            prefs.getBoolean("checkError", false) -> Caption(tr("Could not reach GitHub. Try checking again.", "تعذر الوصول إلى GitHub. حاول مجدداً."))
            prefs.getLong("checked", 0) > 0 -> Caption(tr("No newer compatible release found.", "لا يوجد إصدار أحدث متوافق."))
            else -> Caption(tr("Check for the latest compatible release.", "تحقق من أحدث إصدار متوافق."))
        }
        if (prefs.getBoolean("downloadError", false) && activeDownload == null && !ready)
            Caption(tr("Download failed. Check network and free space, then retry.", "فشل التنزيل. تحقق من الشبكة والمساحة ثم أعد المحاولة."))
        installMessage?.let { Caption(it) }
        OutlinedButton(onClick = { GithubUpdates.check(activity) }, enabled = !checking,
            modifier = Modifier.fillMaxWidth().testTag("update-check")) { Text(tr("Check now", "تحقق الآن")) }
        Caption(tr("Updates only replace the app package; your wallet, settings and backups stay on the device.",
            "تستبدل التحديثات حزمة التطبيق فقط؛ تبقى محفظتك وإعداداتك ونسخك الاحتياطية على الجهاز."))
    }
}
