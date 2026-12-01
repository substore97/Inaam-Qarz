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
import com.inaam.novels.data.AdminBook
import com.inaam.novels.data.AdminVault
import com.inaam.novels.data.GitHubAdmin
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

class AdminViewModel(application: Application) : AndroidViewModel(application) {

    data class Ui(
        val loggedIn: Boolean = false,
        /** Password was right but this phone has no access key yet (one-time setup). */
        val needsKey: Boolean = false,
        val books: List<AdminBook> = emptyList(),
        val loading: Boolean = false,
        /** Non-null while an upload / save / delete is running. null progress = spinner. */
        val busy: Boolean = false,
        val progress: Float? = null,
        val error: String? = null,
        val notice: String? = null,
    )

    /** A PDF chosen from the phone, copied to a temp file, with its first page as preview. */
    class PickedPdf(val file: File, val preview: Bitmap, val suggestedTitle: String)

    private val appRef = application.app
    private val vault = AdminVault(application)
    private var api: GitHubAdmin? = null

    private val _ui = MutableStateFlow(Ui())
    val ui: StateFlow<Ui> = _ui.asStateFlow()

    private val booksFile = "books.json"

    private fun str(id: Int, vararg args: Any) = getApplication<Application>().getString(id, *args)

    private fun describe(t: Throwable): String = when {
        t is GitHubAdmin.ApiException && t.code == 401 -> str(R.string.admin_err_key)
        t is GitHubAdmin.ApiException && (t.code == 403 || t.code == 404) -> str(R.string.admin_err_permission)
        t is GitHubAdmin.ApiException -> str(R.string.admin_err_generic, "${t.code} ${t.message}")
        t is IOException -> str(R.string.admin_err_network)
        else -> str(R.string.admin_err_generic, t.javaClass.simpleName)
    }

    fun clearMessages() = _ui.update { it.copy(error = null, notice = null) }

    /** Step 1: the owner's fixed username + password (checked against a hash). */
    fun login(username: String, password: String) {
        vault.lockedMinutes().let { m ->
            if (m > 0) { _ui.update { it.copy(error = str(R.string.admin_err_locked, m)) }; return }
        }
        _ui.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            val ok = withContext(Dispatchers.Default) { vault.checkLogin(username, password) }
            if (!ok) {
                val m = vault.lockedMinutes()
                _ui.update {
                    it.copy(
                        loading = false,
                        error = if (m > 0) str(R.string.admin_err_locked, m) else str(R.string.admin_err_login),
                    )
                }
                return@launch
            }
            val token = withContext(Dispatchers.Default) { vault.loadToken() }
            if (token == null) {
                _ui.value = Ui(needsKey = true)
            } else {
                api = GitHubAdmin(appRef.httpClient, token)
                _ui.value = Ui(loggedIn = true)
                reload()
            }
        }
    }

    /** Step 2 (only once per phone): the access key that lets this phone change the books. */
    fun submitKey(key: String) {
        val token = key.trim()
        if (token.isEmpty()) { _ui.update { it.copy(error = str(R.string.admin_err_key)) }; return }
        _ui.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val client = GitHubAdmin(appRef.httpClient, token)
                val books = withContext(Dispatchers.IO) {
                    client.whoAmI()
                    client.checkRepo()
                    val list = AdminBook.parseList(client.readText(booksFile).first)
                    vault.saveToken(token)
                    list
                }
                api = client
                _ui.value = Ui(loggedIn = true, books = books)
            } catch (t: Throwable) {
                _ui.update { it.copy(loading = false, error = describe(t)) }
            }
        }
    }

    /** Locks the panel again. The key stays (encrypted) so next time only the password is needed. */
    fun logout() {
        api = null
        _ui.value = Ui()
    }

    /** Removes the access key from this phone completely. */
    fun forgetKey() {
        vault.clearToken()
        logout()
    }

    fun reload() {
        val client = api ?: return
        _ui.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val books = withContext(Dispatchers.IO) { AdminBook.parseList(client.readText(booksFile).first) }
                _ui.update { it.copy(loading = false, books = books) }
            } catch (t: Throwable) {
                if (t is GitHubAdmin.ApiException && t.code == 401) {
                    // Key expired or was cancelled → ask for a new one.
                    vault.clearToken()
                    api = null
                    _ui.value = Ui(needsKey = true, error = describe(t))
                } else {
                    _ui.update { it.copy(loading = false, error = describe(t)) }
                }
            }
        }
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
        existing: AdminBook?,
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
                val (books, text) = withContext(Dispatchers.IO) {
                    val stamp = System.currentTimeMillis()
                    val id = existing?.id ?: "b$stamp"
                    val safe = id.filter { it.isLetterOrDigit() && it.code < 128 }.take(40).ifEmpty { "b" }
                    var pdf = existing?.pdf.orEmpty()
                    var cover = existing?.cover.orEmpty()
                    if (picked != null) {
                        pdf = "pdfs/$safe-$stamp.pdf"
                        cover = "covers/$safe-$stamp.jpg"
                        client.putFile(pdf, picked.file, "Upload ${title.trim()}") { p ->
                            _ui.update { it.copy(progress = p) }
                        }
                        _ui.update { it.copy(progress = null) }
                        val jpg = ByteArrayOutputStream().also {
                            picked.preview.compress(Bitmap.CompressFormat.JPEG, 85, it)
                        }.toByteArray()
                        client.putBytes(cover, jpg, null, "Cover for ${title.trim()}")
                    }
                    val book = AdminBook(
                        id = id, title = title.trim(), author = author.trim(),
                        pdf = pdf, cover = cover, isNew = isNew,
                        description = existing?.description.orEmpty(),
                    )
                    // Always edit the newest copy of the list.
                    val (oldText, sha) = client.readText(booksFile)
                    val current = AdminBook.parseList(oldText)
                    val updated = if (current.any { it.id == id }) current.map { if (it.id == id) book else it }
                    else listOf(book) + current
                    val newText = AdminBook.toText(updated)
                    client.putBytes(booksFile, newText.toByteArray(), sha, "Update book list")
                    // Old files of a replaced PDF are no longer needed.
                    if (picked != null && existing != null) {
                        removeFiles(client, existing)
                        picked.file.delete()
                    }
                    updated to newText
                }
                appRef.catalog.applyAdminEdit(text)
                _ui.update { it.copy(busy = false, progress = null, books = books, notice = str(R.string.admin_saved)) }
                onDone()
            } catch (t: Throwable) {
                _ui.update { it.copy(busy = false, progress = null, error = describe(t)) }
            }
        }
    }

    fun delete(book: AdminBook) {
        val client = api ?: return
        _ui.update { it.copy(busy = true, progress = null, error = null, notice = null) }
        viewModelScope.launch {
            try {
                val (books, text) = withContext(Dispatchers.IO) {
                    val (oldText, sha) = client.readText(booksFile)
                    val updated = AdminBook.parseList(oldText).filterNot { it.id == book.id }
                    val newText = AdminBook.toText(updated)
                    client.putBytes(booksFile, newText.toByteArray(), sha, "Remove ${book.title}")
                    removeFiles(client, book)
                    updated to newText
                }
                appRef.catalog.applyAdminEdit(text)
                appRef.progress.remove(book.id)
                _ui.update { it.copy(busy = false, books = books, notice = str(R.string.admin_saved)) }
            } catch (t: Throwable) {
                _ui.update { it.copy(busy = false, error = describe(t)) }
            }
        }
    }

    /** Best effort – the book is already gone from the list even if this fails. */
    private fun removeFiles(client: GitHubAdmin, book: AdminBook) {
        for (path in listOf(book.pdf, book.cover)) {
            if (path.isEmpty() || path.startsWith("http")) continue
            runCatching { client.delete(path, "Remove file of ${book.title}") }
        }
    }
}
