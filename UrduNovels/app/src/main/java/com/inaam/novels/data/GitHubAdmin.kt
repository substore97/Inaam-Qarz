package com.inaam.novels.data

import android.util.Base64
import android.util.Base64OutputStream
import com.inaam.novels.AppConfig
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
import java.util.concurrent.TimeUnit

/** One entry of catalog/books.json, with paths exactly as stored in the file. */
data class AdminBook(
    val id: String,
    val title: String,
    val author: String,
    val pdf: String,
    val cover: String,
    val isNew: Boolean,
    val description: String = "",
) {
    fun toJson() = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("author", author)
        if (cover.isNotEmpty()) put("cover", cover)
        put("pdf", pdf)
        if (description.isNotEmpty()) put("description", description)
        if (isNew) put("new", true)
    }

    companion object {
        fun parseList(text: String?): List<AdminBook> {
            if (text.isNullOrBlank()) return emptyList()
            val t = text.trim()
            val arr = if (t.startsWith("[")) JSONArray(t) else JSONObject(t).optJSONArray("books") ?: JSONArray()
            return (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val pdf = o.optString("pdf").trim()
                if (pdf.isEmpty()) return@mapNotNull null
                AdminBook(
                    id = o.optString("id").trim().ifEmpty { pdf },
                    title = o.optString("title").trim(),
                    author = o.optString("author").trim(),
                    pdf = pdf,
                    cover = o.optString("cover").trim(),
                    isNew = o.optBoolean("new", false),
                    description = o.optString("description").trim(),
                )
            }
        }

        fun toText(books: List<AdminBook>): String =
            JSONObject().put("books", JSONArray().apply { books.forEach { put(it.toJson()) } }).toString(2)
    }
}

/**
 * Writes books straight into the GitHub repository that the app reads from.
 * The admin's access token is typed in the admin panel – it is NOT inside the app,
 * so nobody can take it out of the APK.
 */
class GitHubAdmin(baseClient: OkHttpClient, private val token: String) {

    class ApiException(val code: Int, message: String) : IOException(message)

    private val client = baseClient.newBuilder()
        .writeTimeout(0, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.MINUTES)
        .build()

    private val repoUrl = "https://api.github.com/repos/${AppConfig.GITHUB_OWNER}/${AppConfig.GITHUB_REPO}"
    private val json: MediaType = "application/json".toMediaType()

    private fun request(url: String) = Request.Builder()
        .url(url)
        .header("Authorization", "Bearer $token")
        .header("Accept", "application/vnd.github+json")
        .header("X-GitHub-Api-Version", "2022-11-28")
        .header("User-Agent", "UrduNovelsApp")

    private fun contentsUrl(path: String, withRef: Boolean): String {
        val b = "$repoUrl/contents/${AppConfig.CATALOG_DIR}/$path".toHttpUrl().newBuilder()
        if (withRef) b.addQueryParameter("ref", AppConfig.GITHUB_BRANCH)
        return b.build().toString()
    }

    private fun fail(code: Int, body: String?): Nothing {
        val msg = runCatching { JSONObject(body ?: "").optString("message") }.getOrNull().orEmpty()
        throw ApiException(code, msg.ifEmpty { "HTTP $code" })
    }

    /** Returns the GitHub login name that owns this token. */
    fun whoAmI(): String = client.newCall(request("https://api.github.com/user").build()).execute().use { r ->
        val body = r.body?.string()
        if (!r.isSuccessful) fail(r.code, body)
        JSONObject(body!!).getString("login")
    }

    /** Throws if the token cannot see the repository. */
    fun checkRepo() = client.newCall(request(repoUrl).build()).execute().use { r ->
        if (!r.isSuccessful) fail(r.code, r.body?.string())
    }

    /** sha of a file (needed to replace or delete it), or null if it doesn't exist. */
    fun sha(path: String): String? = meta(path)?.optString("sha")?.takeIf { it.isNotEmpty() }

    private fun meta(path: String): JSONObject? =
        client.newCall(request(contentsUrl(path, true)).build()).execute().use { r ->
            val body = r.body?.string()
            if (r.code == 404) return null
            if (!r.isSuccessful) fail(r.code, body)
            runCatching { JSONObject(body!!) }.getOrNull()
        }

    /** Text of a small file + its sha, or (null, null) if it doesn't exist yet. */
    fun readText(path: String): Pair<String?, String?> {
        val m = meta(path) ?: return null to null
        val text = String(Base64.decode(m.optString("content"), Base64.DEFAULT), Charsets.UTF_8)
        return text to m.optString("sha")
    }

    fun putBytes(path: String, bytes: ByteArray, sha: String?, message: String) {
        val body = JSONObject().apply {
            put("message", message)
            put("branch", AppConfig.GITHUB_BRANCH)
            put("content", Base64.encodeToString(bytes, Base64.NO_WRAP))
            if (sha != null) put("sha", sha)
        }.toString().toRequestBody(json)
        send(request(contentsUrl(path, false)).put(body).build())
    }

    /** Uploads a big file without loading it into memory. */
    fun putFile(path: String, file: File, message: String, onProgress: (Float) -> Unit) {
        val prefix = ("{\"message\":" + JSONObject.quote(message) +
            ",\"branch\":" + JSONObject.quote(AppConfig.GITHUB_BRANCH) + ",\"content\":\"").toByteArray()
        val suffix = "\"}".toByteArray()
        val size = file.length()
        val encoded = 4 * ((size + 2) / 3)
        val body = object : RequestBody() {
            override fun contentType() = json
            override fun contentLength() = prefix.size + encoded + suffix.size
            override fun writeTo(sink: BufferedSink) {
                sink.write(prefix)
                val out = Base64OutputStream(sink.outputStream(), Base64.NO_WRAP or Base64.NO_CLOSE)
                file.inputStream().use { input ->
                    val buf = ByteArray(48 * 1024) // multiple of 3
                    var done = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        onProgress((done.toFloat() / size.coerceAtLeast(1)).coerceIn(0f, 1f))
                    }
                }
                out.close() // writes base64 padding, keeps the sink open
                sink.write(suffix)
            }
        }
        send(request(contentsUrl(path, false)).put(body).build())
    }

    fun delete(path: String, message: String) {
        val s = sha(path) ?: return
        val body = JSONObject().apply {
            put("message", message)
            put("branch", AppConfig.GITHUB_BRANCH)
            put("sha", s)
        }.toString().toRequestBody(json)
        send(request(contentsUrl(path, false)).delete(body).build())
    }

    private fun send(req: Request) = client.newCall(req).execute().use { r ->
        if (!r.isSuccessful) fail(r.code, r.body?.string())
    }
}
