package com.saldovault.app.speech

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.saldovault.app.BuildConfig
import com.saldovault.core.speech.SawtModelBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID

internal enum class SawtPhase { IDLE, WAITING, DOWNLOADING, VERIFYING, PREPARING, READY, NO_SPACE, DOWNLOAD_FAILED, INTEGRITY, FAILED }

internal data class SawtStatus(val phase: SawtPhase, val percent: Int = 0) {
    val busy get() = phase in setOf(SawtPhase.WAITING, SawtPhase.DOWNLOADING, SawtPhase.VERIFYING, SawtPhase.PREPARING)
}

internal object SawtPack {
    internal const val modelBytes = 2_552_059_904L
    internal const val modelDigest = "2cbe8b4431e5c70640c14b97894a577c3cdb94a051f3ce97763143e2bd84aa67"
    internal const val sourceBytes = 4_131_863_008L
    internal const val sourceDigest = "ada47dab05441fc5edd2f663cc5799cf7335be44589a906a763cde3afdd04cc3"
    private const val sourceUrl = "https://huggingface.co/bnsaid/sawt-asr-ar-en-2b-v1/resolve/3ad86468bf0efa9e1c910a084c47e53cab3b3cc3/model.safetensors"
    private const val sourceFile = "sawt-3ad86468.safetensors"
    internal const val spaceReserve = 64L * 1024 * 1024
    private const val downloadKey = "download"
    private const val workKey = "work"
    private val setup = Mutex()

    val supported: Boolean get() = BuildConfig.SAWT_RUNTIME_ENABLED

    internal fun target(context: Context) = File(context.noBackupFilesDir, "speech-model/sawt-encoder-q8.gguf")
    internal fun source(context: Context) = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)?.let { File(it, sourceFile) }
    internal fun manager(context: Context): DownloadManager = requireNotNull(context.getSystemService(DownloadManager::class.java))
    private fun settings(context: Context) = context.getSharedPreferences("sawt-setup-v1", Context.MODE_PRIVATE)

    fun installed(context: Context): File? =
        target(context).takeIf { supported && it.isFile && it.length() == modelBytes }

    suspend fun status(context: Context): SawtStatus = withContext(Dispatchers.IO) {
        setup.withLock { observe(context) }
    }

    suspend fun start(context: Context): SawtStatus = withContext(Dispatchers.IO) {
        setup.withLock {
            check(supported)
            val current = observe(context)
            if (current.busy || current.phase == SawtPhase.READY) return@withLock current
            val settings = settings(context)
            val previous = settings.getLong(downloadKey, -1)
            if (download(context, previous)?.status == DownloadManager.STATUS_SUCCESSFUL) {
                settings.edit().remove(workKey).commit()
                return@withLock enqueuePreparation(context, previous)
            }
            val source = source(context) ?: return@withLock SawtStatus(SawtPhase.NO_SPACE)
            val target = target(context)
            val directory = requireNotNull(target.parentFile)
            if (!directory.isDirectory && !directory.mkdirs()) return@withLock SawtStatus(SawtPhase.NO_SPACE)
            if (previous >= 0) manager(context).remove(previous)
            // This name is reserved for the system download and is never the active model.
            if (source.exists() && !source.delete()) return@withLock SawtStatus(SawtPhase.FAILED)
            val needed = sourceBytes + modelBytes + spaceReserve
            if (minOf(requireNotNull(source.parentFile).usableSpace, directory.usableSpace) < needed) {
                return@withLock SawtStatus(SawtPhase.NO_SPACE)
            }
            val request = DownloadManager.Request(Uri.parse(sourceUrl))
                .setTitle("SaldoVault · Sawt")
                .setMimeType("application/octet-stream")
                .setAllowedOverMetered(false)
                .setAllowedOverRoaming(false)
                .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, sourceFile)
            val id = manager(context).enqueue(request)
            if (!settings.edit().putLong(downloadKey, id).remove(workKey).commit()) {
                manager(context).remove(id)
                return@withLock SawtStatus(SawtPhase.FAILED)
            }
            SawtStatus(SawtPhase.WAITING)
        }
    }

    suspend fun cancelDownload(context: Context): SawtStatus = withContext(Dispatchers.IO) {
        setup.withLock {
            val status = observe(context)
            if (status.phase !in setOf(SawtPhase.WAITING, SawtPhase.DOWNLOADING)) return@withLock status
            val settings = settings(context)
            manager(context).remove(settings.getLong(downloadKey, -1))
            settings.edit().clear().commit()
            SawtStatus(SawtPhase.IDLE)
        }
    }

    private fun observe(context: Context): SawtStatus {
        if (!supported) return SawtStatus(SawtPhase.IDLE)
        if (installed(context) != null) return SawtStatus(SawtPhase.READY)
        val settings = settings(context)
        val previous = settings.getString(workKey, null)?.let {
            WorkManager.getInstance(context).getWorkInfoById(UUID.fromString(it)).get()
        }
        when (previous?.state) {
            WorkInfo.State.RUNNING, WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> {
                val progress = previous.progress
                val phase = progress.getString("phase")?.let(SawtPhase::valueOf) ?: SawtPhase.VERIFYING
                return SawtStatus(phase, progress.getInt("percent", 0))
            }
            WorkInfo.State.FAILED -> return SawtStatus(
                previous.outputData.getString("failure")?.let(SawtPhase::valueOf) ?: SawtPhase.FAILED
            )
            else -> Unit
        }
        val id = settings.getLong(downloadKey, -1)
        val download = download(context, id)
        return when (download?.status) {
            DownloadManager.STATUS_SUCCESSFUL -> enqueuePreparation(context, id)
            DownloadManager.STATUS_PENDING, DownloadManager.STATUS_PAUSED -> SawtStatus(SawtPhase.WAITING, download.percent)
            DownloadManager.STATUS_RUNNING -> SawtStatus(SawtPhase.DOWNLOADING, download.percent)
            DownloadManager.STATUS_FAILED -> SawtStatus(SawtPhase.DOWNLOAD_FAILED)
            else -> SawtStatus(SawtPhase.IDLE)
        }
    }

    private fun enqueuePreparation(context: Context, downloadId: Long): SawtStatus {
        val work = OneTimeWorkRequestBuilder<SawtSetupWorker>()
            .setInputData(workDataOf("downloadId" to downloadId)).build()
        if (!settings(context).edit().putString(workKey, work.id.toString()).commit()) {
            return SawtStatus(SawtPhase.FAILED)
        }
        WorkManager.getInstance(context)
            .enqueueUniqueWork("sawt-prepare-$downloadId", ExistingWorkPolicy.KEEP, work).result.get()
        return SawtStatus(SawtPhase.VERIFYING)
    }

    private data class SavedDownload(val status: Int, val percent: Int)

    private fun download(context: Context, id: Long): SavedDownload? {
        if (id < 0) return null
        return manager(context).query(DownloadManager.Query().setFilterById(id))?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            val status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val done = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            SavedDownload(status, ((done.coerceIn(0, sourceBytes) * 100) / sourceBytes).toInt())
        }
    }
}

class SawtSetupWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val context = applicationContext
        val source = SawtPack.source(context) ?: return@withContext failure(SawtPhase.NO_SPACE)
        val target = SawtPack.target(context)
        val directory = requireNotNull(target.parentFile)
        if (!directory.isDirectory && !directory.mkdirs()) return@withContext failure(SawtPhase.NO_SPACE)
        if (SawtPack.installed(context) != null) return@withContext Result.success()
        val working = File(directory, "sawt-upgrade.partial")
        val downloadId = inputData.getLong("downloadId", -1)
        val job = currentCoroutineContext()[Job]
        try {
            // A process shutdown may leave a previous incomplete conversion.
            if (working.exists() && !working.delete()) return@withContext failure(SawtPhase.FAILED)
            if (directory.usableSpace < SawtPack.modelBytes + SawtPack.spaceReserve) {
                return@withContext failure(SawtPhase.NO_SPACE)
            }
            if (source.length() != SawtPack.sourceBytes || sourceHash(source) != SawtPack.sourceDigest) {
                SawtPack.manager(context).remove(downloadId)
                return@withContext failure(SawtPhase.INTEGRITY)
            }
            var lastProgress = -1
            val builtDigest = context.assets.open("sawt/sawt-recipe.txt").use { recipe ->
                SawtModelBuilder.build(source, recipe, working, { position ->
                    val progress = ((position * 100) / SawtPack.modelBytes).toInt().coerceIn(0, 100)
                    if (progress != lastProgress) {
                        lastProgress = progress
                        setProgressAsync(workDataOf("phase" to SawtPhase.PREPARING.name, "percent" to progress))
                    }
                }, { job?.ensureActive() })
            }
            if (working.length() != SawtPack.modelBytes || builtDigest.hex() != SawtPack.modelDigest) {
                return@withContext failure(SawtPhase.INTEGRITY)
            }
            job?.ensureActive()
            Files.move(working.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            SawtPack.manager(context).remove(downloadId)
            Result.success()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            failure(SawtPhase.FAILED)
        } finally {
            working.delete()
        }
    }

    private suspend fun sourceHash(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        var consumed = 0L
        var lastProgress = -1
        file.inputStream().use { input ->
            val block = ByteArray(256 * 1024)
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = input.read(block)
                if (read == -1) break
                digest.update(block, 0, read)
                consumed += read
                val percent = ((consumed * 100) / SawtPack.sourceBytes).toInt().coerceIn(0, 100)
                if (percent != lastProgress) {
                    lastProgress = percent
                    setProgress(workDataOf("phase" to SawtPhase.VERIFYING.name, "percent" to percent))
                }
            }
        }
        return digest.digest().hex()
    }

    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
    private fun failure(phase: SawtPhase) = Result.failure(workDataOf("failure" to phase.name))
}
