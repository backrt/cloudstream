package com.lagradost.cloudstream3.gentv

import android.content.Context
import android.graphics.Bitmap
import androidx.core.graphics.drawable.toBitmap
import coil3.SingletonImageLoader
import coil3.asDrawable
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import com.lagradost.cloudstream3.USER_AGENT
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

data class GentvCoverSource(
    val episodeId: Int,
    val posterUrl: String,
    val headers: Map<String, String>?,
) {
    val revision: String = posterUrl.hashCode().toUInt().toString(16)
}

/** A small app-owned JPEG cache exposed to GenTV through [GentvCoverProvider]. */
object GentvCoverCache {
    private const val DIRECTORY = "gentv_covers"
    private const val MAX_IMAGE_BYTES = 2L * 1024L * 1024L
    private const val MAX_EDGE = 600
    private val preparing = AtomicBoolean(false)

    fun contentUri(context: Context, source: GentvCoverSource): String =
        "content://${context.packageName}.gentv.images/cover/${source.episodeId}/${source.revision}"

    fun cachedFile(context: Context, episodeId: Int, revision: String): File =
        File(File(context.cacheDir, DIRECTORY), "$episodeId-$revision.jpg")

    fun isReady(context: Context, source: GentvCoverSource): Boolean =
        cachedFile(context, source.episodeId, source.revision)
            .let { it.isFile && it.length() in 1..MAX_IMAGE_BYTES }

    fun prefetch(context: Context, sources: List<GentvCoverSource>, complete: () -> Unit) {
        if (sources.isEmpty() || !preparing.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        Thread({
            try {
                sources.take(GentvHomeContentSnapshot.MAX_GRID_ITEMS).forEach { source ->
                    if (!isReady(appContext, source)) cache(appContext, source)
                }
                prune(appContext, sources)
            } finally {
                preparing.set(false)
                complete()
            }
        }, "gentv-cover-prefetch").start()
    }

    private fun cache(context: Context, source: GentvCoverSource) {
        val result = runBlocking {
            SingletonImageLoader.get(context).execute(
                ImageRequest.Builder(context)
                    .data(source.posterUrl)
                    .size(MAX_EDGE, MAX_EDGE)
                    .httpHeaders(NetworkHeaders.Builder().apply {
                        this["User-Agent"] = USER_AGENT
                        source.headers?.forEach { (key, value) -> this[key] = value }
                    }.build())
                    .build(),
            )
        } as? SuccessResult ?: return

        val bitmap = result.image.asDrawable(context.resources).toBitmap()
        val directory = File(context.cacheDir, DIRECTORY).apply { mkdirs() }
        val target = cachedFile(context, source.episodeId, source.revision)
        val temporary = File(directory, ".${target.name}.tmp")
        try {
            temporary.outputStream().buffered().use { output ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 88, output)
            }
            if (temporary.length() in 1..MAX_IMAGE_BYTES) {
                if (!temporary.renameTo(target)) {
                    temporary.copyTo(target, overwrite = true)
                    temporary.delete()
                }
            } else {
                temporary.delete()
            }
        } catch (_: Exception) {
            temporary.delete()
        }
    }

    private fun prune(context: Context, current: List<GentvCoverSource>) {
        val keep = current.map { "${it.episodeId}-${it.revision}.jpg" }.toSet()
        File(context.cacheDir, DIRECTORY).listFiles()?.forEach { file ->
            if (file.isFile && !file.name.startsWith('.') && file.name !in keep) file.delete()
        }
    }
}
