package com.inaam.novels.data

data class Book(
    val id: String,
    val title: String,
    val author: String,
    val pdfUrl: String,
    val coverUrl: String?,
    val description: String = "",
    val isNew: Boolean = false,
) {
    fun matches(query: String): Boolean {
        if (query.isBlank()) return true
        val q = query.trim()
        return title.contains(q, ignoreCase = true) ||
            author.contains(q, ignoreCase = true) ||
            description.contains(q, ignoreCase = true)
    }
}

data class ReadingProgress(
    val bookId: String,
    val page: Int,          // 0-based
    val pageCount: Int,
    val lastReadAt: Long,
    // A snapshot of the book so the Recent tab works even when offline.
    val book: Book,
) {
    val percent: Int
        get() = if (pageCount <= 0) 0 else (((page + 1) * 100f) / pageCount).toInt().coerceIn(0, 100)
}
