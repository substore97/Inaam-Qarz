package com.inaam.novels.data

import android.content.Context
import com.inaam.novels.AppConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * Books are streamed from the internet into the app's PRIVATE cache folder.
 * Users can't see, share or export this file – there is no download option.
 * Keeping it lets the same book open instantly next time.
 */
class PdfCache(context: Context, private val client: OkHttpClient) {

    sealed interface Event {
        /** fraction is null when the server didn't send a size. */
        data class Progress(val fraction: Float?) : Event
        data class Done(val file: File) : Event
    }

    private val dir = File(context.cacheDir, "books").apply { mkdirs() }

    private fun fileFor(book: Book): File = File(dir, sha1(book.pdfUrl) + ".bin")

    fun cached(book: Book): File? = fileFor(book).takeIf { it.exists() && it.length() > 0 }?.also {
        it.setLastModified(System.currentTimeMillis())
    }

    fun delete(book: Book) {
        fileFor(book).delete()
    }

    fun download(book: Book): Flow<Event> = flow {
        cached(book)?.let { emit(Event.Done(it)); return@flow }
        val target = fileFor(book)
        val part = File(dir, target.name + ".part")
        val call = client.newCall(Request.Builder().url(book.pdfUrl).build())
        try {
            call.execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                val body = resp.body ?: throw IOException("Empty response")
                val total = body.contentLength()
                emit(Event.Progress(if (total > 0) 0f else null))
                var read = 0L
                var lastEmit = 0L
                body.byteStream().use { input ->
                    part.outputStream().buffered(64 * 1024).use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            read += n
                            if (total > 0 && read - lastEmit > total / 100) {
                                lastEmit = read
                                emit(Event.Progress((read.toFloat() / total).coerceIn(0f, 1f)))
                            }
                        }
                    }
                }
                if (total > 0 && read != total) throw IOException("Incomplete download")
            }
            if (!part.renameTo(target)) throw IOException("Could not save file")
            trim(keep = target)
            emit(Event.Done(target))
        } catch (t: Throwable) {
            call.cancel()
            part.delete()
            throw t
        }
    }.flowOn(Dispatchers.IO)

    /** Removes least-recently used books when the cache gets too big. */
    private fun trim(keep: File) {
        val files = dir.listFiles()?.filter { it.isFile && it.name.endsWith(".bin") } ?: return
        var total = files.sumOf { it.length() }
        if (total <= AppConfig.MAX_CACHE_BYTES) return
        for (f in files.sortedBy { it.lastModified() }) {
            if (total <= AppConfig.MAX_CACHE_BYTES) break
            if (f == keep) continue
            total -= f.length()
            f.delete()
        }
    }

    private fun sha1(s: String): String =
        MessageDigest.getInstance("SHA-1").digest(s.toByteArray())
            .joinToString("") { "%02x".format(it) }
}
