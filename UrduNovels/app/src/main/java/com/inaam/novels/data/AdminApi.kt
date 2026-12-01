package com.inaam.novels.data

import android.util.Base64
import com.inaam.novels.AppConfig
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit

/**
 * Talks to the owner-only part of the server (Cloudflare Worker).
 * The username + password are checked BY THE SERVER on every request – they are not
 * stored anywhere in the app, so nothing useful can be taken out of the APK.
 */
class AdminApi(baseClient: OkHttpClient, username: String, password: String) {

    /** [error] is the server's short code: bad_login, locked, not_configured ... */
    class ApiException(val code: Int, val error: String, val minutes: Int = 0) : IOException("$code $error")

    private val client = baseClient.newBuilder()
        .writeTimeout(5, TimeUnit.MINUTES)
        .readTimeout(5, TimeUnit.MINUTES)
        .build()

    private val auth = "Basic " + Base64.encodeToString(
        (username.trim() + ":" + password).toByteArray(), Base64.NO_WRAP,
    )
    private val jsonType: MediaType = "application/json".toMediaType()

    private fun url(path: String, vararg query: Pair<String, String>): HttpUrl =
        (AppConfig.SERVER_URL + path).toHttpUrl().newBuilder().apply {
            query.forEach { addQueryParameter(it.first, it.second) }
        }.build()

    private fun call(builder: Request.Builder): JSONObject =
        client.newCall(builder.header("Authorization", auth).build()).execute().use { r ->
            val obj = runCatching { JSONObject(r.body?.string().orEmpty()) }.getOrDefault(JSONObject())
            if (!r.isSuccessful) {
                throw ApiException(r.code, obj.optString("error").ifEmpty { "http" }, obj.optInt("minutes"))
            }
            obj
        }

    private val empty = ByteArray(0).toRequestBody(null)

    fun login() {
        call(Request.Builder().url(url("/admin/login")).post(empty))
    }

    fun uploadSmall(key: String, bytes: ByteArray, contentType: String) {
        call(Request.Builder().url(url("/admin/upload", "key" to key)).put(bytes.toRequestBody(contentType.toMediaType())))
    }

    /** Uploads a PDF of any size in pieces; a piece that fails is simply sent again. */
    fun uploadPdf(key: String, file: File, onProgress: (Float) -> Unit) {
        val size = file.length()
        val partSize = AppConfig.UPLOAD_PART_BYTES.toLong()
        val uploadId = call(Request.Builder().url(url("/admin/mpu/create", "key" to key)).post(empty))
            .getString("uploadId")
        try {
            val parts = JSONArray()
            var offset = 0L
            var number = 1
            while (offset < size) {
                val length = minOf(partSize, size - offset)
                val start = offset
                var attempt = 0
                while (true) {
                    try {
                        val res = call(
                            Request.Builder()
                                .url(url("/admin/mpu/part", "key" to key, "uploadId" to uploadId, "part" to "$number"))
                                .put(FilePart(file, start, length) { sent -> onProgress((start + sent).toFloat() / size) }),
                        )
                        parts.put(JSONObject().put("partNumber", res.getInt("partNumber")).put("etag", res.getString("etag")))
                        break
                    } catch (e: ApiException) {
                        if (e.code in 400..499 || ++attempt >= 3) throw e
                    } catch (e: IOException) {
                        if (++attempt >= 3) throw e
                        Thread.sleep(1500L * attempt)
                    }
                }
                offset += length
                number++
            }
            call(
                Request.Builder().url(url("/admin/mpu/complete", "key" to key, "uploadId" to uploadId))
                    .post(JSONObject().put("parts", parts).toString().toRequestBody(jsonType)),
            )
            onProgress(1f)
        } catch (t: Throwable) {
            runCatching {
                call(Request.Builder().url(url("/admin/mpu/abort", "key" to key, "uploadId" to uploadId)).post(empty))
            }
            throw t
        }
    }

    /** Adds a book or changes the one with the same id. pdf / cover are only sent when replaced. */
    fun saveBook(id: String, title: String, author: String, isNew: Boolean, pdf: String?, cover: String?) {
        val body = JSONObject().apply {
            put("id", id)
            put("title", title)
            put("author", author)
            put("new", isNew)
            if (pdf != null) put("pdf", pdf)
            if (cover != null) put("cover", cover)
        }
        call(Request.Builder().url(url("/admin/book")).post(body.toString().toRequestBody(jsonType)))
    }

    fun deleteBook(id: String) {
        call(Request.Builder().url(url("/admin/book", "id" to id)).delete())
    }

    /** One slice of a file as a request body, read straight from disk. */
    private class FilePart(
        private val file: File,
        private val offset: Long,
        private val length: Long,
        private val onSent: (Long) -> Unit,
    ) : RequestBody() {
        override fun contentType() = "application/octet-stream".toMediaType()
        override fun contentLength() = length
        override fun writeTo(sink: BufferedSink) {
            RandomAccessFile(file, "r").use { raf ->
                raf.seek(offset)
                val buf = ByteArray(64 * 1024)
                var left = length
                while (left > 0) {
                    val n = raf.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                    if (n < 0) throw IOException("File ended early")
                    sink.write(buf, 0, n)
                    left -= n
                    onSent(length - left)
                }
            }
        }
    }
}
