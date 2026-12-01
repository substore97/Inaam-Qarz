package com.inaam.novels.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/** Remembers where the reader stopped in every book. */
class ProgressStore(context: Context) {
    private val prefs = context.getSharedPreferences("reading_progress", Context.MODE_PRIVATE)
    private val _all = MutableStateFlow(load())
    val all: StateFlow<Map<String, ReadingProgress>> = _all.asStateFlow()

    fun get(bookId: String): ReadingProgress? = _all.value[bookId]

    fun save(book: Book, page: Int, pageCount: Int) {
        val p = ReadingProgress(book.id, page, pageCount, System.currentTimeMillis(), book)
        val old = _all.value[book.id]
        if (old != null && old.page == page && old.pageCount == pageCount &&
            p.lastReadAt - old.lastReadAt < 30_000 && old.book == book
        ) return
        _all.value = _all.value + (book.id to p)
        prefs.edit().putString(key(book.id), toJson(p).toString()).apply()
    }

    fun remove(bookId: String) {
        _all.value = _all.value - bookId
        prefs.edit().remove(key(bookId)).apply()
    }

    private fun key(id: String) = "p_$id"

    private fun load(): Map<String, ReadingProgress> {
        val map = HashMap<String, ReadingProgress>()
        for ((k, v) in prefs.all) {
            if (!k.startsWith("p_") || v !is String) continue
            runCatching { fromJson(JSONObject(v)) }.getOrNull()?.let { map[it.bookId] = it }
        }
        return map
    }

    private fun toJson(p: ReadingProgress) = JSONObject().apply {
        put("id", p.bookId)
        put("page", p.page)
        put("count", p.pageCount)
        put("at", p.lastReadAt)
        put("title", p.book.title)
        put("author", p.book.author)
        put("pdf", p.book.pdfUrl)
        put("cover", p.book.coverUrl ?: "")
        put("desc", p.book.description)
    }

    private fun fromJson(o: JSONObject): ReadingProgress {
        val book = Book(
            id = o.getString("id"),
            title = o.optString("title"),
            author = o.optString("author"),
            pdfUrl = o.getString("pdf"),
            coverUrl = o.optString("cover").takeIf { it.isNotEmpty() },
            description = o.optString("desc"),
        )
        return ReadingProgress(book.id, o.optInt("page"), o.optInt("count"), o.optLong("at"), book)
    }
}
