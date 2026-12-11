package com.lagradost.cloudstream3.ui.settings.extensions

import com.lagradost.cloudstream3.mvvm.safe
import com.lagradost.cloudstream4.viewmodels.DigestPair
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.DigestException
import java.security.MessageDigest

/** Streaming and digest helpers used only for CloudStream content-source plugins. */
object PluginDownloadUtils {
    @Throws
    suspend fun transfer(
        writeStream: OutputStream,
        readStream: InputStream,
        length: Long?,
        downloadProgress: (Long, Long?) -> Unit,
        digest: DigestPair?,
    ) = withContext(Dispatchers.IO) {
        val messageDigest = digest?.algorithm?.let { algorithm ->
            safe { MessageDigest.getInstance(algorithm) }
        }
        val coroutineContext = currentCoroutineContext()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var transferred = 0L

        while (true) {
            val read = readStream.read(buffer, 0, buffer.size)
            if (read < 0) break
            writeStream.write(buffer, 0, read)
            safe { messageDigest?.update(buffer, 0, read) }
            transferred += read
            downloadProgress(transferred, length)
            coroutineContext.ensureActive()
        }
        writeStream.flush()

        val actual = safe { messageDigest?.digest() }
        if (actual != null && !actual.contentEquals(digest?.digest)) {
            throw DigestException("Mismatched plugin digest")
        }
    }

    suspend fun isFileDigest(file: File, digest: DigestPair?): Boolean {
        if (digest == null) return false
        return try {
            file.inputStream().use { input ->
                val actual = calculateDigest(digest.algorithm, input)
                actual != null && digest.digest.contentEquals(actual)
            }
        } catch (_: Throwable) {
            false
        }
    }

    private suspend fun calculateDigest(algorithm: String?, input: InputStream): ByteArray? =
        withContext(Dispatchers.IO) {
            if (algorithm == null) return@withContext null
            val messageDigest = safe { MessageDigest.getInstance(algorithm) }
                ?: return@withContext null
            val coroutineContext = currentCoroutineContext()
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)

            while (true) {
                val read = input.read(buffer, 0, buffer.size)
                if (read < 0) break
                try {
                    messageDigest.update(buffer, 0, read)
                } catch (_: Throwable) {
                    return@withContext null
                }
                coroutineContext.ensureActive()
            }
            safe { messageDigest.digest() }
        }
}
