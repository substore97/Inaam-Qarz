package com.inaam.novels.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.inaam.novels.data.Book
import kotlin.math.abs

private val palettes = listOf(
    Color(0xFF0E5A4C) to Color(0xFF1F8A70),
    Color(0xFF5B2A86) to Color(0xFF9354C6),
    Color(0xFF8C2F39) to Color(0xFFC75146),
    Color(0xFF1D3557) to Color(0xFF457B9D),
    Color(0xFF7A4E2D) to Color(0xFFB9814F),
    Color(0xFF2D4739) to Color(0xFF5E8C61),
    Color(0xFF3D2C8D) to Color(0xFF916BBF),
)

/** Shows the cover image; if there is none, draws a nice coloured cover with the title. */
@Composable
fun BookCover(book: Book, modifier: Modifier = Modifier, titleSize: TextUnit = 15.sp) {
    var failed by remember(book.coverUrl) { mutableStateOf(book.coverUrl == null) }
    Box(modifier) {
        GeneratedCover(book, titleSize)
        if (!failed) {
            AsyncImage(
                model = book.coverUrl,
                contentDescription = book.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                onError = { failed = true },
            )
        }
    }
}

@Composable
private fun GeneratedCover(book: Book, titleSize: TextUnit) {
    val (a, b) = palettes[abs(book.id.hashCode()) % palettes.size]
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.linearGradient(listOf(a, b))),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .padding(6.dp)
                .background(Color.White.copy(alpha = 0.06f)),
        )
        Column(
            Modifier.align(Alignment.Center).padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                Icons.AutoMirrored.Filled.MenuBook, null,
                tint = Color(0xFFF3D27A),
                modifier = Modifier.size(28.dp),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                book.title,
                color = Color.White,
                fontSize = titleSize,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                lineHeight = titleSize * 1.35f,
            )
        }
    }
}
