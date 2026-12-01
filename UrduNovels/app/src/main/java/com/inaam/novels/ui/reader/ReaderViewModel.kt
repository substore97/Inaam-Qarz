package com.inaam.novels.ui.reader

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.inaam.novels.app
import com.inaam.novels.data.Book
import com.inaam.novels.data.PdfCache
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class ReaderViewModel(application: Application, private val bookId: String) : AndroidViewModel(application) {

    sealed interface UiState {
        data class Loading(val progress: Float?) : UiState
        data class Ready(val doc: PdfDocument, val startPage: Int) : UiState
        data class Error(val notFound: Boolean = false) : UiState
    }

    private val appRef = application.app
    val book: Book? = appRef.catalog.findBook(bookId) ?: appRef.progress.get(bookId)?.book

    private val _state = MutableStateFlow<UiState>(UiState.Loading(null))
    val state: StateFlow<UiState> = _state.asStateFlow()

    /** Elapsed reading time since last ad, survives rotation. */
    var readingMsSinceAd: Long = 0L
    var openAdHandled = false

    private var loadJob: Job? = null
    private var doc: PdfDocument? = null

    init {
        load()
    }

    fun load() {
        val b = book ?: run { _state.value = UiState.Error(notFound = true); return }
        loadJob?.cancel()
        _state.value = UiState.Loading(null)
        loadJob = viewModelScope.launch {
            try {
                var file: java.io.File? = null
                appRef.pdfCache.download(b).collect { ev ->
                    when (ev) {
                        is PdfCache.Event.Progress -> _state.value = UiState.Loading(ev.fraction)
                        is PdfCache.Event.Done -> file = ev.file
                    }
                }
                val opened = try {
                    PdfDocument.open(file!!)
                } catch (t: Throwable) {
                    // Corrupted / changed file → drop it, download fresh once.
                    appRef.pdfCache.delete(b)
                    var fresh: java.io.File? = null
                    appRef.pdfCache.download(b).collect { ev ->
                        when (ev) {
                            is PdfCache.Event.Progress -> _state.value = UiState.Loading(ev.fraction)
                            is PdfCache.Event.Done -> fresh = ev.file
                        }
                    }
                    PdfDocument.open(fresh!!)
                }
                doc = opened
                val saved = appRef.progress.get(b.id)?.page ?: 0
                _state.value = UiState.Ready(opened, saved.coerceIn(0, opened.pageCount - 1))
                appRef.progress.save(b, saved.coerceIn(0, opened.pageCount - 1), opened.pageCount)
            } catch (c: kotlinx.coroutines.CancellationException) {
                throw c
            } catch (t: Throwable) {
                _state.value = UiState.Error()
            }
        }
    }

    fun savePage(page: Int) {
        val b = book ?: return
        val d = doc ?: return
        appRef.progress.save(b, page, d.pageCount)
    }

    override fun onCleared() {
        doc?.close()
        doc = null
    }
}
