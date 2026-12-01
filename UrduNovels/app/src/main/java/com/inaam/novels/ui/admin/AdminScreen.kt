package com.inaam.novels.ui.admin

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.inaam.novels.AppConfig
import com.inaam.novels.R
import com.inaam.novels.data.AdminBook
import com.inaam.novels.data.Book
import com.inaam.novels.ui.components.BookCover
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import kotlin.math.roundToInt

/** What the editor is showing: a brand-new book or an existing one. */
private class EditTarget(val book: AdminBook?)

private fun AdminBook.asBook(): Book {
    val base = AppConfig.CATALOG_URL.toHttpUrlOrNull()
    fun full(p: String) = if (p.startsWith("http")) p else base?.resolve(p)?.toString()
    return Book(id, title, author, full(pdf).orEmpty(), cover.takeIf { it.isNotEmpty() }?.let(::full))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminScreen(onBack: () -> Unit) {
    val vm: AdminViewModel = viewModel()
    val ui by vm.ui.collectAsState()
    var editing by remember { mutableStateOf<EditTarget?>(null) }
    var deleting by remember { mutableStateOf<AdminBook?>(null) }

    BackHandler(enabled = editing != null && !ui.busy) { editing = null; vm.clearMessages() }
    BackHandler(enabled = ui.busy) { /* wait until the upload finishes */ }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when {
                            editing == null -> stringResource(R.string.admin_title)
                            editing?.book == null -> stringResource(R.string.admin_add_book)
                            else -> stringResource(R.string.admin_edit_book)
                        },
                    )
                },
                navigationIcon = {
                    IconButton(
                        enabled = !ui.busy,
                        onClick = { if (editing != null) { editing = null; vm.clearMessages() } else onBack() },
                    ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                },
                actions = {
                    if (ui.loggedIn && editing == null) {
                        IconButton(onClick = vm::reload, enabled = !ui.busy) {
                            Icon(Icons.Filled.Refresh, stringResource(R.string.refresh))
                        }
                        IconButton(onClick = vm::logout, enabled = !ui.busy) {
                            Icon(Icons.AutoMirrored.Filled.Logout, stringResource(R.string.admin_logout))
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            if (ui.loggedIn && editing == null && !ui.busy) {
                ExtendedFloatingActionButton(
                    onClick = { vm.clearMessages(); editing = EditTarget(null) },
                    icon = { Icon(Icons.Filled.Add, null) },
                    text = { Text(stringResource(R.string.admin_add_book)) },
                )
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).imePadding()) {
            val target = editing
            when {
                ui.needsKey -> KeyForm(ui, vm::submitKey)
                !ui.loggedIn -> LoginForm(ui, vm::login)
                target != null -> Editor(
                    vm = vm,
                    ui = ui,
                    existing = target.book,
                    onSaved = { editing = null },
                )
                else -> BookList(
                    ui = ui,
                    onEdit = { vm.clearMessages(); editing = EditTarget(it) },
                    onDelete = { deleting = it },
                )
            }
        }
    }

    deleting?.let { book ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.admin_delete)) },
            text = { Text(stringResource(R.string.admin_delete_confirm, book.title)) },
            confirmButton = {
                TextButton(onClick = { deleting = null; vm.delete(book) }) {
                    Text(stringResource(R.string.admin_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun Messages(ui: AdminViewModel.Ui) {
    ui.error?.let {
        Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(12.dp)) {
            Text(
                it,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.fillMaxWidth().padding(12.dp),
            )
        }
    }
    ui.notice?.let {
        Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(12.dp)) {
            Text(
                it,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.fillMaxWidth().padding(12.dp),
            )
        }
    }
}

@Composable
private fun LoginForm(ui: AdminViewModel.Ui, onLogin: (String, String) -> Unit) {
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            stringResource(R.string.admin_login_help),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = user,
            onValueChange = { user = it },
            label = { Text(stringResource(R.string.admin_username)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = pass,
            onValueChange = { pass = it },
            label = { Text(stringResource(R.string.admin_password)) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth(),
        )
        Messages(ui)
        Button(
            onClick = { onLogin(user, pass) },
            enabled = !ui.loading,
            modifier = Modifier.fillMaxWidth().height(50.dp),
        ) {
            if (ui.loading) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            else Text(stringResource(R.string.admin_login))
        }
    }
}

@Composable
private fun KeyForm(ui: AdminViewModel.Ui, onSave: (String) -> Unit) {
    var key by remember { mutableStateOf("") }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(stringResource(R.string.admin_key_title), style = MaterialTheme.typography.titleLarge)
        Text(
            stringResource(R.string.admin_key_help),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = key,
            onValueChange = { key = it },
            label = { Text(stringResource(R.string.admin_key_label)) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth(),
        )
        Messages(ui)
        Button(
            onClick = { onSave(key) },
            enabled = !ui.loading,
            modifier = Modifier.fillMaxWidth().height(50.dp),
        ) {
            if (ui.loading) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            else Text(stringResource(R.string.admin_key_save))
        }
    }
}

@Composable
private fun BookList(ui: AdminViewModel.Ui, onEdit: (AdminBook) -> Unit, onDelete: (AdminBook) -> Unit) {
    LazyColumn(
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (ui.loading || ui.busy) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                Messages(ui)
            }
        }
        if (ui.books.isEmpty() && !ui.loading) {
            item {
                Text(
                    stringResource(R.string.admin_no_books),
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(top = 60.dp, start = 24.dp, end = 24.dp),
                )
            }
        }
        items(ui.books, key = { it.id }) { book ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 2.dp,
            ) {
                Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    BookCover(
                        book.asBook(),
                        Modifier.width(52.dp).aspectRatio(0.68f).clip(RoundedCornerShape(6.dp)),
                        titleSize = 8.sp,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            book.title,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (book.author.isNotEmpty()) {
                            Text(
                                book.author,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    IconButton(onClick = { onEdit(book) }, enabled = !ui.busy) {
                        Icon(Icons.Filled.Edit, stringResource(R.string.admin_edit))
                    }
                    IconButton(onClick = { onDelete(book) }, enabled = !ui.busy) {
                        Icon(
                            Icons.Filled.Delete,
                            stringResource(R.string.admin_delete),
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Editor(
    vm: AdminViewModel,
    ui: AdminViewModel.Ui,
    existing: AdminBook?,
    onSaved: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf(existing?.title.orEmpty()) }
    var author by remember { mutableStateOf(existing?.author.orEmpty()) }
    var isNew by remember { mutableStateOf(existing?.isNew ?: true) }
    var picked by remember { mutableStateOf<AdminViewModel.PickedPdf?>(null) }
    var reading by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            reading = true
            vm.clearMessages()
            scope.launch {
                val result = vm.pick(uri)
                reading = false
                if (result != null) {
                    picked = result
                    if (title.isBlank()) title = result.suggestedTitle
                }
            }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Cover preview = first page of the PDF
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .width(120.dp)
                    .aspectRatio(0.68f)
                    .clip(RoundedCornerShape(10.dp))
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                val p = picked
                when {
                    reading -> CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
                    p != null -> Image(
                        bitmap = remember(p) { p.preview.asImageBitmap() },
                        contentDescription = stringResource(R.string.admin_cover_preview),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    existing != null -> BookCover(existing.asBook(), Modifier.fillMaxSize(), titleSize = 11.sp)
                    else -> Icon(
                        Icons.Filled.PictureAsPdf, null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(40.dp),
                    )
                }
            }
            Spacer(Modifier.width(16.dp))
            Column {
                Text(
                    stringResource(R.string.admin_cover_preview),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = { picker.launch("application/pdf") }, enabled = !ui.busy && !reading) {
                    Icon(Icons.Filled.PictureAsPdf, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(
                            if (existing != null || picked != null) R.string.admin_change_pdf
                            else R.string.admin_choose_pdf,
                        ),
                    )
                }
                picked?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "%.1f MB".format(it.file.length() / 1048576f),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text(stringResource(R.string.admin_book_title)) },
            singleLine = true,
            enabled = !ui.busy,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = author,
            onValueChange = { author = it },
            label = { Text(stringResource(R.string.admin_author)) },
            singleLine = true,
            enabled = !ui.busy,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.admin_mark_new), modifier = Modifier.weight(1f))
            Switch(checked = isNew, onCheckedChange = { isNew = it }, enabled = !ui.busy)
        }

        Messages(ui)

        if (ui.busy) {
            val p = ui.progress
            if (p != null) {
                LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)))
                Text(stringResource(R.string.admin_uploading, (p * 100).roundToInt()))
            } else {
                LinearProgressIndicator(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)))
                Text(stringResource(R.string.admin_working))
            }
        }

        Button(
            onClick = { vm.save(existing, title, author, isNew, picked, onSaved) },
            enabled = !ui.busy && !reading,
            modifier = Modifier.fillMaxWidth().height(50.dp),
        ) { Text(stringResource(R.string.admin_save)) }
    }
}
