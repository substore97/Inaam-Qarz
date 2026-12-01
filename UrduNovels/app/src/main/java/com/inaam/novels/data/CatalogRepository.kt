package com.inaam.novels.data

import android.content.Context
import com.inaam.novels.AppConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Loads the list of books from an online JSON file.
 * The last good copy is saved on the phone so the app starts instantly
 * (and still shows the list when offline).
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
    private val _state = MutableStateFlow(State(books = loadLocal()))
    val state: StateFlow<State> = _state.asStateFlow()
    private val mutex = Mutex()

    fun findBook(id: String): Book? = _state.value.books.firstOrNull { it.id == id }

    private fun loadLocal(): List<Book> {
        runCatching {
            if (cacheFile.exists()) return parse(cacheFile.readText())
        }
        return runCatching {
            context.assets.open("books.json").bufferedReader().use { parse(it.readText()) }
        }.getOrDefault(emptyList())
    }

    private val prefs = context.getSharedPreferences("catalog", Context.MODE_PRIVATE)

    /** Called by the admin panel right after it changed books.json. */
    fun applyAdminEdit(text: String) {
        runCatching { cacheFile.writeText(text) }
        prefs.edit().putLong("admin_edit_at", System.currentTimeMillis()).apply()
        _state.value = State(books = parse(text), loadedFromNetwork = true)
    }

    suspend fun refresh() = mutex.withLock {
        _state.value = _state.value.copy(isRefreshing = true, error = false)
        // GitHub serves the old list for a few minutes after an edit. Keep the admin's
        // fresh copy during that time instead of replacing it with the stale one.
        if (System.currentTimeMillis() - prefs.getLong("admin_edit_at", 0L) in 0 until 6 * 60_000L) {
            kotlinx.coroutines.delay(400)
            _state.value = _state.value.copy(isRefreshing = false, loadedFromNetwork = true)
            return@withLock
        }
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder()
                    .url(AppConfig.CATALOG_URL)
                    .cacheControl(CacheControl.FORCE_NETWORK)
                    .build()
                client.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    val text = resp.body!!.string()
                    val books = parse(text)
                    // Only replace the saved copy if the new one is valid.
                    cacheFile.writeText(text)
                    books
                }
            }
        }
        _state.value = result.fold(
            onSuccess = { State(books = it, loadedFromNetwork = true) },
            onFailure = { _state.value.copy(isRefreshing = false, error = true) },
        )
    }

    private fun parse(text: String): List<Book> {
        val trimmed = text.trim()
        val array: JSONArray = if (trimmed.startsWith("[")) JSONArray(trimmed)
        else JSONObject(trimmed).getJSONArray("books")
        val base = AppConfig.CATALOG_URL.toHttpUrlOrNull()
        val out = ArrayList<Book>(array.length())
        val seen = HashSet<String>()
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            val pdf = o.optString("pdf").trim()
            if (pdf.isEmpty()) continue
            val pdfUrl = resolve(base, pdf) ?: continue
            val id = o.optString("id").trim().ifEmpty { pdfUrl }
            if (!seen.add(id)) continue
            out += Book(
                id = id,
                title = o.optString("title").trim().ifEmpty { "Book ${i + 1}" },
                author = o.optString("author").trim(),
                pdfUrl = pdfUrl,
                coverUrl = o.optString("cover").trim().takeIf { it.isNotEmpty() }?.let { resolve(base, it) },
                description = o.optString("description").trim(),
                isNew = o.optBoolean("new", false),
            )
        }
        return out
    }

    /** Allows short paths like "pdfs/novel.pdf" relative to books.json. */
    private fun resolve(base: okhttp3.HttpUrl?, path: String): String? {
        if (path.startsWith("http://") || path.startsWith("https://")) return path
        return base?.resolve(path)?.toString()
    }
}
