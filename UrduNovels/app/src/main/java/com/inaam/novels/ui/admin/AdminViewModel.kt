package com.inaam.novels.ui.admin

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.inaam.novels.AppConfig
import com.inaam.novels.R
import com.inaam.novels.app
import com.inaam.novels.data.AdminApi
import com.inaam.novels.data.Book
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

/**
 * Owner-only panel. The username + password are typed every time the panel is opened,
 * are checked by the server, and are never saved on the phone or inside the app.
 */
class AdminViewModel(application: Application) : AndroidViewModel(application) {

    data class Ui(
        val loggedIn: Boolean = false,
        val loading: Boolean = false,
        /** True while an upload / save / delete is running. null progress = spinner. */
        val busy: Boolean = false,
        val progress: Float? = null,
        val error: String? = null,
        val notice: String? = null,
    )

    /** A PDF chosen from the phone, copied to a temp file, with its first page as preview. */
    class PickedPdf(val file: File, val preview: Bitmap, val suggestedTitle: String)

    private val appRef = application.app
    private var api: AdminApi? = null

    private val _ui = MutableStateFlow(Ui())
    val ui: StateFlow<Ui> = _ui.asStateFlow()

    private fun str(id: Int, vararg args: Any) = getApplication<Application>().getString(id, *args)

    private fun describe(t: Throwable): String = when {
        t is AdminApi.ApiException && t.error == "locked" -> str(R.string.admin_err_locked, t.minutes.coerceAtLeast(1))
        t is AdminApi.ApiException && t.code == 401 -> str(R.string.admin_err_login)
        t is AdminApi.ApiException && t.error == "not_configured" -> str(R.string.admin_err_server)
        t is AdminApi.ApiException -> str(R.string.admin_err_generic, "${t.code} ${t.error}")
        t is IOException -> str(R.string.admin_err_network)
        else -> str(R.string.admin_err_generic, t.javaClass.simpleName)
    }

    /** Wrong password in the middle of work (e.g. it was changed on the server) → back to login. */
    private fun fail(t: Throwable) {
        if (t is AdminApi.ApiException && (t.code == 401 || t.code == 429)) {
            api = null
            _ui.value = Ui(error = describe(t))
        } else {
            _ui.update { it.copy(loading = false, busy = false, progress = null, error = describe(t)) }
        }
    }

    fun clearMessages() = _ui.update { it.copy(error = null, notice = null) }

    fun login(username: String, password: String) {
        if (username.isBlank() || password.isEmpty()) {
            _ui.update { it.copy(error = str(R.string.admin_err_login)) }
            return
        }
        _ui.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val client = AdminApi(appRef.httpClient, username, password)
                withContext(Dispatchers.IO) { client.login() }
                api = client
                _ui.value = Ui(loggedIn = true)
                runCatching { appRef.catalog.refresh() }
            } catch (t: Throwable) {
                fail(t)
            }
        }
    }

    fun logout() {
        api = null
        _ui.value = Ui()
    }

    fun reload() {
        viewModelScope.launch { runCatching { appRef.catalog.refresh() } }
    }

    /** Copies the chosen PDF into the app and draws its first page. */
    suspend fun pick(uri: Uri): PickedPdf? = withContext(Dispatchers.IO) {
        val ctx = getApplication<Application>()
        try {
            val file = File(ctx.cacheDir, "admin_upload.pdf")
            ctx.contentResolver.openInputStream(uri)!!.use { input ->
                file.outputStream().use { input.copyTo(it, 256 * 1024) }
            }
            if (file.length() > AppConfig.MAX_UPLOAD_BYTES) {
                file.delete()
                _ui.update { it.copy(error = str(R.string.admin_err_too_big)) }
                return@withContext null
            }
            val name = runCatching {
                ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
            }.getOrNull().orEmpty()
            PickedPdf(
                file = file,
                preview = firstPage(file),
                suggestedTitle = name.substringBeforeLast('.').replace('_', ' ').replace('-', ' ').trim(),
            )
        } catch (t: Throwable) {
            _ui.update { it.copy(error = str(R.string.admin_err_bad_pdf)) }
            null
        }
    }

    private fun firstPage(file: File): Bitmap {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                renderer.openPage(0).use { page ->
                    val width = 480
                    val height = (width.toFloat() * page.height / page.width.coerceAtLeast(1)).toInt().coerceIn(200, 1200)
                    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    return bmp
                }
            }
        }
    }

    /**
     * Adds a new book ([existing] == null, [picked] required) or changes an existing one.
     * When a new PDF is picked, its first page becomes the cover automatically.
     */
    fun save(
        existing: Book?,
        title: String,
        author: String,
        isNew: Boolean,
        picked: PickedPdf?,
        onDone: () -> Unit,
    ) {
        val client = api ?: return
        if (title.isBlank()) { _ui.update { it.copy(error = str(R.string.admin_err_title)) }; return }
        if (existing == null && picked == null) { _ui.update { it.copy(error = str(R.string.admin_err_pdf)) }; return }
        _ui.update { it.copy(busy = true, progress = if (picked != null) 0f else null, error = null, notice = null) }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val stamp = System.currentTimeMillis()
                    val id = existing?.id ?: "b$stamp"
                    val safe = id.filter { it.isLetterOrDigit() && it.code < 128 }.take(40).ifEmpty { "b" }
                    var pdf: String? = null
                    var cover: String? = null
                    if (picked != null) {
                        // A new file name every time, so phones never show an old copy.
                        pdf = "pdfs/$safe-$stamp.pdf"
                        cover = "covers/$safe-$stamp.jpg"
                        client.uploadPdf(pdf, picked.file) { p -> _ui.update { it.copy(progress = p) } }
                        _ui.update { it.copy(progress = null) }
                        val jpg = ByteArrayOutputStream().also {
                            picked.preview.compress(Bitmap.CompressFormat.JPEG, 85, it)
                        }.toByteArray()
                        client.uploadSmall(cover, jpg, "image/jpeg")
                    }
                    client.saveBook(id, title.trim(), author.trim(), isNew, pdf, cover)
                    picked?.file?.delete()
                }
                runCatching { appRef.catalog.refresh() }
                _ui.update { it.copy(busy = false, progress = null, notice = str(R.string.admin_saved)) }
                onDone()
            } catch (t: Throwable) {
                fail(t)
            }
        }
    }

    fun delete(book: Book) {
        val client = api ?: return
        _ui.update { it.copy(busy = true, progress = null, error = null, notice = null) }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { client.deleteBook(book.id) }
                appRef.progress.remove(book.id)
                appRef.pdfCache.delete(book)
                runCatching { appRef.catalog.refresh() }
                _ui.update { it.copy(busy = false, notice = str(R.string.admin_saved)) }
            } catch (t: Throwable) {
                fail(t)
            }
        }
    }
}
