package com.inaam.novels.data

import android.content.Context
import com.inaam.novels.AppConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Loads the list of books from the server.
 * The last good copy is saved on the phone so the app starts instantly (and still shows
 * the list when offline). The server only sends the list again when it has changed,
 * so even a list of thousands of books costs almost no data.
 */
class CatalogRepository(
    private val context: Context,
    private val client: OkHttpClient,
) {
    data class State(
        val books: List<Book> = emptyList(),
        val isRefreshing: Boolean = false,
        val error: Boolean = false,
        val loadedFromNetwork: Boolean = false,
    )

    private val cacheFile = File(context.filesDir, "catalog.json")
    private val prefs = context.getSharedPreferences("catalog", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(State(isRefreshing = true))
    val state: StateFlow<State> = _state.asStateFlow()
    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // A big list is read off the main thread so the app never freezes on start.
    private val localLoad: Job = scope.launch {
        val books = runCatching { if (cacheFile.exists()) parse(cacheFile.readText()) else null }.getOrNull()
        if (books != null) _state.update { if (it.loadedFromNetwork) it else it.copy(books = books) }
        else prefs.edit().remove("etag").apply()
    }

    fun findBook(id: String): Book? = _state.value.books.firstOrNull { it.id == id }

    suspend fun refresh() = mutex.withLock {
        localLoad.join()
        _state.update { it.copy(isRefreshing = true, error = false) }
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val etag = prefs.getString("etag", null)
                val request = Request.Builder().url(AppConfig.CATALOG_URL).apply {
                    if (etag != null) header("If-None-Match", etag)
                }.build()
                client.newCall(request).execute().use { resp ->
                    if (resp.code == 304) return@use null // nothing changed
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    val text = resp.body!!.string()
                    val books = parse(text)
                    // Only replace the saved copy if the new one is valid.
                    cacheFile.writeText(text)
                    prefs.edit().putString("etag", resp.header("ETag")).apply()
                    books
                }
            }
        }
        _state.value = result.fold(
            onSuccess = { State(books = it ?: _state.value.books, loadedFromNetwork = true) },
            onFailure = { _state.value.copy(isRefreshing = false, error = true) },
        )
    }

    private fun parse(text: String): List<Book> {
        val trimmed = text.trim()
        val array: JSONArray = if (trimmed.startsWith("[")) JSONArray(trimmed)
        else JSONObject(trimmed).getJSONArray("books")
        val out = ArrayList<Book>(array.length())
        val seen = HashSet<String>()
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            val pdf = o.optString("pdf").trim()
            if (pdf.isEmpty()) continue
            val pdfUrl = fileUrl(pdf)
            val id = o.optString("id").trim().ifEmpty { pdfUrl }
            if (!seen.add(id)) continue
            out += Book(
                id = id,
                title = o.optString("title").trim().ifEmpty { "Book ${i + 1}" },
                author = o.optString("author").trim(),
                pdfUrl = pdfUrl,
                coverUrl = o.optString("cover").trim().takeIf { it.isNotEmpty() }?.let { fileUrl(it) },
                description = o.optString("description").trim(),
                isNew = o.optBoolean("new", false),
            )
        }
        return out
    }

    /** The list stores short names like "pdfs/abc.pdf"; full links are also accepted. */
    private fun fileUrl(path: String): String =
        if (path.startsWith("http://") || path.startsWith("https://")) path else AppConfig.FILES_URL + path
}
