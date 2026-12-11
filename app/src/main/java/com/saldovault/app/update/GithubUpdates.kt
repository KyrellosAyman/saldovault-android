package com.saldovault.app.update

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
import androidx.work.*
import com.saldovault.app.*
import com.saldovault.app.speech.DiaryService
import com.saldovault.core.ApkDelta
import com.saldovault.core.UpdateCheckPolicy
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.ZipFile

internal object GithubUpdates {
    const val CHECK = "github-update-check"
    const val PERIODIC = "github-update-periodic"
    const val DOWNLOAD = "github-update-download"
    const val PREFS = "github_updates_v1"
    private const val CHANNEL = "app_updates"
    private val connected = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
    internal val checkMutex = kotlinx.coroutines.sync.Mutex()
    internal val downloadMutex = kotlinx.coroutines.sync.Mutex()
    private val unmetered = Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build()
    fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun work(context: Context) = WorkManager.getInstance(context)
    fun directory(context: Context) = File(context.filesDir, "updates").apply { mkdirs() }
    fun plan(context: Context) = prefs(context).getString("plan", null)?.let { runCatching { UpdatePlan.parse(it) }.getOrNull() }
        ?.takeIf { it.version > BuildConfig.VERSION_CODE }
    fun readyFile(context: Context, plan: UpdatePlan) =
        File(directory(context), "verified-${plan.version}-${plan.full.sha}.apk")
    fun ready(context: Context, plan: UpdatePlan): Boolean =
        readyFile(context, plan).let { it.isFile && it.length() == plan.full.bytes }
    fun schedule(context: Context) {
        directory(context).listFiles()?.filter { it.name.matches(Regex("verified-[0-9]+-[0-9a-f]{64}\\.apk")) &&
            (it.name.split('-')[1].toIntOrNull() ?: Int.MAX_VALUE) <= BuildConfig.VERSION_CODE }?.forEach(File::delete)
        if (!prefs(context).getBoolean("enabled", true)) return
        work(context).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<UpdateCheckWorker>(12, TimeUnit.HOURS).setConstraints(connected)
                .setInitialDelay(12, TimeUnit.HOURS).build())
        // Do not let a check before a release was published hide that release for six hours.
        if (UpdateCheckPolicy.due(System.currentTimeMillis(),prefs(context).getLong("checked",0L)))
            check(context)
    }
    fun enable(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean("enabled", value).apply()
        if (value) { schedule(context); check(context) }
        else {
            work(context).cancelUniqueWork(PERIODIC)
            work(context).cancelUniqueWork(CHECK)
        }
    }
    fun check(context: Context) {
        work(context).enqueueUniqueWork(CHECK, ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<UpdateCheckWorker>().setConstraints(connected)
                .setInputData(workDataOf("manual" to true)).build())
    }
    fun download(context: Context, plan: UpdatePlan, wifiOnly: Boolean = false) {
        prefs(context).edit().putBoolean("wifiPending", wifiOnly).remove("downloadError").apply()
        work(context).enqueueUniqueWork(DOWNLOAD, ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<UpdateDownloadWorker>().setConstraints(if (wifiOnly) unmetered else connected)
                .setInputData(workDataOf("plan" to plan.json(), "wifiOnly" to wifiOnly)).build())
    }
    fun setWifiDownload(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean("wifi", enabled).apply()
        if (enabled) plan(context)?.takeUnless { it.ownerTest || ready(context, it) }?.let { download(context, it, true) }
        else if (prefs(context).getBoolean("wifiPending", false)) work(context).cancelUniqueWork(DOWNLOAD)
    }
    fun notify(context: Context, plan: UpdatePlan, ready: Boolean, arabic: Boolean):Boolean {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        if (!manager.areNotificationsEnabled()) return false
        manager.createNotificationChannel(NotificationChannel(CHANNEL, if (arabic) "تحديثات التطبيق" else "App updates", NotificationManager.IMPORTANCE_DEFAULT))
        if(manager.getNotificationChannel(CHANNEL)?.importance==NotificationManager.IMPORTANCE_NONE)return false
        val pending = PendingIntent.getActivity(context, 1001, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val title = if (ready) { if (arabic) "التحديث جاهز للتثبيت" else "Update ready to install" }
            else { if (arabic) "تحديث SaldoVault متاح" else "SaldoVault update available" }
        val text = if (arabic) "${plan.versionName} · افتح التطبيق ثم الإعدادات" else "${plan.versionName} · Open SaldoVault settings"
        manager.notify("github-update", 1001, NotificationCompat.Builder(context, CHANNEL).setSmallIcon(com.saldovault.app.R.drawable.ic_vault)
            .setContentTitle(title).setContentText(text).setContentIntent(pending).setAutoCancel(true)
            .setOnlyAlertOnce(true).build())
        prefs(context).edit().putString("notifiedSha",plan.full.sha).putLong("notifiedAt",System.currentTimeMillis()).apply()
        return true
    }
    fun notificationActive(context:Context):Boolean =
        context.getSystemService(NotificationManager::class.java).activeNotifications.any { it.tag=="github-update"&&it.id==1001 }
    fun notificationsBlocked(context:Context):Boolean {
        val manager=context.getSystemService(NotificationManager::class.java)
        return !manager.areNotificationsEnabled()||manager.getNotificationChannel(CHANNEL)?.importance==NotificationManager.IMPORTANCE_NONE
    }
    fun openNotificationSettings(context:Context) {
        context.startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,context.packageName))
    }

    /** No credentials, telemetry, financial records or arbitrary URL input. */
    private fun <T> read(url: String, limit: Long, block: (InputStream) -> T): T {
        var current = URL(url)
        repeat(6) {
            require(current.protocol == "https" && current.userInfo == null && current.port in listOf(-1, 443) &&
                current.host.lowercase() in setOf("api.github.com", "github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com"))
            val c = current.openConnection() as HttpURLConnection
            try {
                c.instanceFollowRedirects = false
                c.connectTimeout = 15000; c.readTimeout = 30000
                c.setRequestProperty("User-Agent", "SaldoVault-Android-Updater")
                c.setRequestProperty("Accept-Encoding", "identity")
                val status = c.responseCode
                if (status in setOf(301, 302, 303, 307, 308)) {
                    current = URL(current, requireNotNull(c.getHeaderField("Location")))
                } else {
                    require(status == 200) { "GitHub download unavailable" }
                    require(c.contentLengthLong <= limit) { "Response too large" }
                    return c.inputStream.buffered().use(block)
                }
            } finally { c.disconnect() }
        }
        error("Too many redirects")
    }
    private fun small(url: String, limit: Int): String = read(url, limit.toLong()) { input ->
        val out = java.io.ByteArrayOutputStream()
        val bytes = ByteArray(8192)
        while (true) {
            val count = input.read(bytes); if (count < 0) break
            require(out.size().toLong() + count <= limit)
            out.write(bytes, 0, count)
        }
        out.toString("UTF-8")
    }
    fun installedAbi(context: Context): String? {
        if (!context.applicationInfo.splitSourceDirs.isNullOrEmpty()) return null
        return ZipFile(context.applicationInfo.sourceDir).use { zip ->
            Build.SUPPORTED_ABIS.firstOrNull { it in setOf("arm64-v8a", "x86_64") &&
                zip.getEntry("lib/$it/libvaultwhisper.so") != null }
        }
    }
    fun discover(context: Context, cancelled: () -> Unit): UpdatePlan? {
        val abi = installedAbi(context) ?: return null
        val releases = JSONArray(small("https://api.github.com/repos/$UPDATE_REPOSITORY/releases?per_page=30", 4_000_000))
        val candidates = (0 until releases.length()).map { releases.getJSONObject(it) }.filter { release ->
            val tag = release.getString("tag_name")
            !release.getBoolean("draft") && tag.startsWith("v") && versionPattern.matches(tag.drop(1)) &&
                tag != "v" + BuildConfig.VERSION_NAME
        }.filter { release ->
            val assets = release.getJSONArray("assets")
            (0 until assets.length()).any { assets.getJSONObject(it).getString("name") == UPDATE_MANIFEST }
        }
        if (candidates.isEmpty()) return null
        val base = File(context.applicationInfo.sourceDir)
        val sha = ApkDelta.sha256(base, cancelled)
        var newest: UpdatePlan? = null
        var successfullyRead=0
        var lastFailure:Exception?=null
        for (release in candidates) {
            cancelled()
            val assets = release.getJSONArray("assets")
            val sizes = (0 until assets.length()).map { assets.getJSONObject(it) }.filter { it.getString("state") == "uploaded" }
                .associate { it.getString("name") to it.getLong("size") }
            if (UPDATE_MANIFEST !in sizes) continue
            val tag = release.getString("tag_name")
            try {
                val manifest = JSONObject(small("https://github.com/$UPDATE_REPOSITORY/releases/download/$tag/$UPDATE_MANIFEST", 262144))
                UpdatePlan.fromManifest(manifest, tag, abi, BuildConfig.VERSION_CODE, sha, base.length(),
                    release.getBoolean("prerelease"), sizes)?.let { if (it.version > (newest?.version ?: 0)) newest = it }
                successfullyRead++
            }catch(e:CancellationException){throw e}catch(e:Exception){lastFailure=e}
        }
        if(newest==null&&successfullyRead==0&&lastFailure!=null)throw lastFailure
        return newest
    }

    fun fetch(plan: UpdatePlan, asset: UpdateAsset, path: File, progress: (Int) -> Unit, cancelled: () -> Unit) {
        require(!path.exists())
        try {
            read(plan.url(asset.name), asset.bytes) { input ->
                path.outputStream().buffered().use { output ->
                    var count = 0L
                    var previous = -1
                    val buffer = ByteArray(131072)
                    while (true) {
                        cancelled()
                        val n = input.read(buffer)
                        if (n < 0) break
                        count += n
                        require(count <= asset.bytes)
                        output.write(buffer, 0, n)
                        val pct = (count * 100 / asset.bytes).toInt()
                        if (pct != previous) { progress(pct); previous = pct }
                    }
                    require(count == asset.bytes)
                }
            }
            require(ApkDelta.sha256(path, cancelled) == asset.sha) { "Downloaded file checksum mismatch" }
        } catch (e: Throwable) { path.delete(); throw e }
    }

    @Suppress("DEPRECATION")
    fun validateApk(context: Context, plan: UpdatePlan, apk: File, cancelled: () -> Unit) {
        require(plan.version > BuildConfig.VERSION_CODE && apk.length() == plan.full.bytes &&
            ApkDelta.sha256(apk, cancelled) == plan.full.sha)
        val pm = context.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val installed = pm.getPackageInfo(context.packageName, flags)
        val archived = requireNotNull(pm.getPackageArchiveInfo(apk.path, flags)) { "APK could not be verified" }
        fun certs(info: android.content.pm.PackageInfo): Set<String> =
            requireNotNull(info.signingInfo).apkContentsSigners.map {
                MessageDigest.getInstance("SHA-256").digest(it.toByteArray()).joinToString("") { b -> "%02x".format(b) }
            }.toSet()
        require(archived.packageName == context.packageName && archived.longVersionCode == plan.version.toLong() &&
            archived.versionName == plan.versionName && certs(archived) == setOf(RELEASE_CERT_V2) &&
            certs(installed) == setOf(RELEASE_CERT_V2)) { "Wrong app, version or signing certificate" }
    }

    fun prepare(context: Context, plan: UpdatePlan, progress: (String, Int) -> Unit, cancelled: () -> Unit): File {
        require(plan.version > BuildConfig.VERSION_CODE && plan.abi == installedAbi(context))
        val directory = directory(context)
        val result = readyFile(context, plan)
        if (result.exists()) {
            try { validateApk(context, plan, result, cancelled); return result }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { result.delete() }
        }
        val temporary = File(directory, "pending.apk")
        val patchPath = File(directory, "pending.svd.gz")
        temporary.delete(); patchPath.delete()
        try {
            val base = File(context.applicationInfo.sourceDir)
            val patch = plan.patch
            var reconstructed = false
            if (patch != null && base.length() == patch.baseBytes &&
                ApkDelta.sha256(base, cancelled) == patch.baseSha &&
                directory.usableSpace > plan.full.bytes + patch.file.bytes + 16L * 1024 * 1024) {
                try {
                    fetch(plan, patch.file, patchPath, { progress("delta", it) }, cancelled)
                    var previous = -1
                    ApkDelta.reconstruct(base, patchPath, temporary, plan.full.bytes, { n ->
                        val pct = (n * 100 / plan.full.bytes).toInt()
                        if (pct != previous) { progress("rebuild", pct); previous = pct }
                    }, cancelled)
                    validateApk(context, plan, temporary, cancelled)
                    reconstructed = true
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { temporary.delete() }
                finally { patchPath.delete() }
            }
            if (!reconstructed) {
                require(directory.usableSpace > plan.full.bytes + 16L * 1024 * 1024) { "Insufficient space" }
                fetch(plan, plan.full, temporary, { progress("full", it) }, cancelled)
                validateApk(context, plan, temporary, cancelled)
            }
            cancelled()
            check(temporary.renameTo(result)) { "Could not finalize update" }
            return result
        } finally { temporary.delete(); patchPath.delete() }
    }

    suspend fun install(activity: MainActivity, plan: UpdatePlan): Boolean {
        if (DiaryService.activeSessionId != null) return false
        val file = readyFile(activity, plan)
        withContext(Dispatchers.IO) {
            val job = currentCoroutineContext()
            validateApk(activity, plan, file) { job.ensureActive() }
        }
        if (DiaryService.activeSessionId != null) return false
        if (!activity.packageManager.canRequestPackageInstalls()) {
            activity.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                android.net.Uri.parse("package:${activity.packageName}")))
            return false
        }
        val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.updates", file)
        @Suppress("DEPRECATION")
        val intent = Intent(Intent.ACTION_INSTALL_PACKAGE).setData(uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        activity.startActivity(intent)
        return true
    }
}

class UpdateCheckWorker(context: Context, parameters: WorkerParameters): CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val ctx = applicationContext
        val prefs = GithubUpdates.prefs(ctx)
        if (!inputData.getBoolean("manual", false) && !prefs.getBoolean("enabled", true)) return@withContext Result.success()
        try {
            val job = currentCoroutineContext()
            val plan = GithubUpdates.checkMutex.withLock { GithubUpdates.discover(ctx) { job.ensureActive() } }
            prefs.edit().putString("plan", plan?.json()).putLong("checked", System.currentTimeMillis())
                .remove("checkError").apply()
            if (plan != null) {
                val ar = runCatching { (ctx as VaultApp).repository.metadata(listOf("setting")).setting("language", "en") == "ar" }.getOrDefault(false)
                // If permission was missing on the first detection, retry notification once allowed.
                val changed=prefs.getString("notifiedSha",null)!=plan.full.sha
                if(UpdateCheckPolicy.remind(System.currentTimeMillis(),prefs.getLong("notifiedAt",0L),changed,GithubUpdates.notificationActive(ctx)))
                    GithubUpdates.notify(ctx,plan,GithubUpdates.ready(ctx,plan),ar)
                // Test/prerelease builds require an explicit download decision.
                if (prefs.getBoolean("enabled", true) && prefs.getBoolean("wifi", false) && !plan.ownerTest && !GithubUpdates.ready(ctx, plan))
                    GithubUpdates.download(ctx, plan, true)
            }
            Result.success()
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) {
            // Keep the last known compatible plan rather than falsely reporting no new version.
            prefs.edit().putBoolean("checkError",true).apply()
            if(runAttemptCount<2)Result.retry()else Result.failure()
        }
    }
}

class UpdateDownloadWorker(context: Context, parameters: WorkerParameters): CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val ctx = applicationContext
        val prefs = GithubUpdates.prefs(ctx)
        try {
            val plan = UpdatePlan.parse(requireNotNull(inputData.getString("plan")))
            val job = currentCoroutineContext()
            prefs.edit().putBoolean("wifiPending", inputData.getBoolean("wifiOnly", false)).apply()
            GithubUpdates.downloadMutex.withLock {
                GithubUpdates.prepare(ctx, plan, { phase, pct ->
                    setProgressAsync(workDataOf("phase" to phase, "percent" to pct))
                }) { job.ensureActive() }
            }
            prefs.edit().remove("downloadError").apply()
            val ar = runCatching { (ctx as VaultApp).repository.metadata(listOf("setting")).setting("language", "en") == "ar" }.getOrDefault(false)
            GithubUpdates.notify(ctx, plan, true, ar)
            Result.success()
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { prefs.edit().putBoolean("downloadError", true).apply(); Result.failure() }
        finally { prefs.edit().remove("wifiPending").apply() }
    }
}
