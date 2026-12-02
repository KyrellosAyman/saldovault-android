package com.saldovault.app.speech

import android.content.Context
import android.net.Uri
import com.saldovault.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

internal object SawtPack {
    private const val modelBytes = 2_552_059_904L
    private const val modelDigest = "2cbe8b4431e5c70640c14b97894a577c3cdb94a051f3ce97763143e2bd84aa67"
    private val installation = Mutex()

    val supported: Boolean get() = BuildConfig.SAWT_RUNTIME_ENABLED

    private fun target(context: Context) = File(context.noBackupFilesDir, "speech-model/sawt-encoder-q8.gguf")

    fun installed(context: Context): File? {
        if (!supported) return null
        return target(context).takeIf { it.isFile && it.length() == modelBytes }
    }

    suspend fun install(context: Context, uri: Uri, onProgress: suspend (Int) -> Unit) =
        withContext(Dispatchers.IO) {
            check(supported)
            installation.withLock {
                val target = target(context)
                val directory = requireNotNull(target.parentFile)
                check(directory.isDirectory || directory.mkdirs())
                check(directory.usableSpace >= modelBytes)
                val upload = File.createTempFile("sawt-", ".partial", directory)
                try {
                    val digest = MessageDigest.getInstance("SHA-256")
                    var copied = 0L
                    var notified = -1
                    requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                        FileOutputStream(upload).use { output ->
                            val block = ByteArray(256 * 1024)
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = input.read(block)
                                if (read == -1) break
                                if (read == 0) continue
                                copied += read
                                require(copied <= modelBytes)
                                output.write(block, 0, read)
                                digest.update(block, 0, read)
                                val percent = (copied * 100 / modelBytes).toInt().coerceAtMost(99)
                                if (percent != notified) {
                                    notified = percent
                                    withContext(Dispatchers.Main.immediate) { onProgress(percent) }
                                }
                            }
                            output.fd.sync()
                        }
                    }
                    require(copied == modelBytes)
                    val actual = digest.digest().joinToString("") { "%02x".format(it) }
                    require(actual == modelDigest)
                    currentCoroutineContext().ensureActive()
                    Files.move(
                        upload.toPath(), target.toPath(),
                        StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING
                    )
                    Unit
                } finally {
                    upload.delete()
                }
            }
        }
}
