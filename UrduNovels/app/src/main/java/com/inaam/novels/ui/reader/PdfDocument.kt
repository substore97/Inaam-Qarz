package com.inaam.novels.ui.reader

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File

/**
 * Thin, thread-safe wrapper around Android's built-in PdfRenderer
 * (no extra native libraries → small app that works on every phone).
 */
class PdfDocument private constructor(
    private val pfd: ParcelFileDescriptor,
    private val renderer: PdfRenderer,
) : Closeable {

    val pageCount: Int = renderer.pageCount

    /** width / height of the first page – used as placeholder size for all pages. */
    var defaultAspect: Float = 0.7f
        private set

    private val aspects = HashMap<Int, Float>()
    private val mutex = Mutex()
    @Volatile private var closed = false

    private val maxCacheBytes =
        (Runtime.getRuntime().maxMemory() / 5).coerceAtMost(120L * 1024 * 1024).toInt()

    private val bitmaps = object : LruCache<Long, Bitmap>(maxCacheBytes) {
        override fun sizeOf(key: Long, value: Bitmap) = value.byteCount
    }

    fun aspectOf(index: Int): Float = synchronized(aspects) { aspects[index] } ?: defaultAspect

    fun cachedBitmap(index: Int, width: Int): Bitmap? = bitmaps.get(key(index, width))

    private fun key(index: Int, width: Int) = (index.toLong() shl 32) or width.toLong()

    suspend fun render(index: Int, width: Int): Bitmap? = mutex.withLock {
        bitmaps.get(key(index, width))?.let { return@withLock it }
        withContext(renderDispatcher) {
            if (closed || index !in 0 until pageCount) return@withContext null
            renderer.openPage(index).use { page ->
                val aspect = page.width.toFloat() / page.height.coerceAtLeast(1)
                synchronized(aspects) { aspects[index] = aspect }
                val height = (width / aspect).toInt().coerceIn(1, 8000)
                val bmp = try {
                    Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                } catch (oom: OutOfMemoryError) {
                    bitmaps.evictAll()
                    val w = width / 2
                    Bitmap.createBitmap(w, (w / aspect).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                }
                bmp.eraseColor(Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmaps.put(key(index, width), bmp)
                bmp
            }
        }
    }

    override fun close() {
        // Close on the render thread so we never close while a page is being drawn.
        Thread {
            synchronized(this) {
                if (closed) return@Thread
                closed = true
            }
            kotlinx.coroutines.runBlocking {
                mutex.withLock {
                    runCatching { renderer.close() }
                    runCatching { pfd.close() }
                    bitmaps.evictAll()
                }
            }
        }.start()
    }

    companion object {
        @OptIn(ExperimentalCoroutinesApi::class)
        private val renderDispatcher = Dispatchers.IO.limitedParallelism(1)

        /** Throws if the file isn't a valid / readable PDF. */
        suspend fun open(file: File): PdfDocument = withContext(renderDispatcher) {
            val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = try {
                PdfRenderer(pfd)
            } catch (t: Throwable) {
                pfd.close(); throw t
            }
            if (renderer.pageCount <= 0) {
                renderer.close(); pfd.close()
                error("Empty PDF")
            }
            PdfDocument(pfd, renderer).also { doc ->
                renderer.openPage(0).use { p ->
                    doc.defaultAspect = p.width.toFloat() / p.height.coerceAtLeast(1)
                }
            }
        }
    }
}
