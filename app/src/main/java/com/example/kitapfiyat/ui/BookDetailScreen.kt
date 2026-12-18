package com.example.kitapfiyat.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.kitapfiyat.data.BookInfo
import com.example.kitapfiyat.data.BookStatus
import com.example.kitapfiyat.data.CoverImageLoader
import com.example.kitapfiyat.data.IsbnValidator
import com.example.kitapfiyat.data.UrlSecurity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookDetailScreen(
    book: BookInfo,
    availableTags: List<String>,
    trLocale: Locale,
    isRefreshing: Boolean,
    statusMessage: String?,
    onBack: () -> Unit,
    onRefreshClick: () -> Unit,
    onMoveStatus: (BookStatus) -> Unit,
    onEditMetadata: (title: String, authorsRaw: String, publisherRaw: String) -> Unit,
    onDismissMessage: () -> Unit,
    onToggleTag: (String) -> Unit,
    onLinkClick: (String) -> Unit,
    onDeleteClick: () -> Unit
) {
    var customTagInput by remember { mutableStateOf("") }
    var isEditDialogOpen by remember { mutableStateOf(false) }

    if (isEditDialogOpen) {
        EditBookMetadataDialog(
            book = book,
            onSave = { newTitle, newAuthors, newPublisher ->
                isEditDialogOpen = false
                onEditMetadata(newTitle, newAuthors, newPublisher)
            },
            onDismiss = { isEditDialogOpen = false }
        )
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = book.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    TextButton(onClick = onBack) {
                        Text(text = "Geri")
                    }
                },
                actions = {
                    TextButton(onClick = { isEditDialogOpen = true }) {
                        Text(text = "Düzenle")
                    }
                    TextButton(onClick = onDeleteClick) {
                        Text(
                            text = "Sil",
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                BookCoverImage(
                    url = book.thumbnailUrl,
                    contentDescription = book.title,
                    modifier = Modifier
                        .width(104.dp)
                        .height(152.dp)
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.titleLarge
                    )
                    if (book.authors.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = book.authors.joinToString(", "),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    } else {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Yazar bilgisi eksik (Düzenle ile eklenebilir)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!book.publisher.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = book.publisher,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Yayınevi bilgisi eksik",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (IsbnValidator.isValidIsbn13(book.isbn)) {
                            "ISBN: ${book.isbn}"
                        } else {
                            "ISBN: Belirtilmedi"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    val targetStatus = if (book.status == BookStatus.TO_BUY) {
                        BookStatus.IN_LIBRARY
                    } else {
                        BookStatus.TO_BUY
                    }
                    OutlinedButton(onClick = { onMoveStatus(targetStatus) }) {
                        Text(
                            text = if (book.status == BookStatus.TO_BUY) {
                                "Kütüphaneye Taşı"
                            } else {
                                "Satın Al Listesine Taşı"
                            }
                        )
                    }
                }
            }

            HorizontalDivider()

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Tür / Etiketler",
                    style = MaterialTheme.typography.titleMedium
                )
                val allSelectableTags = (availableTags + book.tags)
                    .distinctBy { it.lowercase(trLocale) }
                if (allSelectableTags.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(allSelectableTags, key = { it.lowercase(trLocale) }) { tag ->
                            val selected = book.tags.any { it.equals(tag, ignoreCase = true) }
                            FilterChip(
                                selected = selected,
                                onClick = { onToggleTag(tag) },
                                label = { Text(text = tag) }
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = customTagInput,
                        onValueChange = { customTagInput = it },
                        placeholder = { Text(text = "Bu kitaba yeni etiket ekle...") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            onToggleTag(customTagInput)
                            customTagInput = ""
                        },
                        enabled = customTagInput.trim().isNotEmpty()
                    ) {
                        Text(text = "Ekle")
                    }
                }
            }

            HorizontalDivider()

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Fiyatlar (${book.offers.size})",
                        style = MaterialTheme.typography.titleMedium
                    )
                    TextButton(
                        onClick = onRefreshClick,
                        enabled = !isRefreshing
                    ) {
                        if (isRefreshing) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = "Yenileniyor...")
                        } else {
                            Text(text = "Fiyatları Yenile")
                        }
                    }
                }
                statusMessage?.let { message ->
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = message,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = onDismissMessage) {
                                Text(text = "Kapat")
                            }
                        }
                    }
                }
                if (book.offers.isEmpty()) {
                    Text(
                        text = "Aktif fiyat bulunamadı.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    book.offers.forEach { offer ->
                        val hasValidLink = UrlSecurity.isValidHttpsUrl(offer.url)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (hasValidLink) {
                                        Modifier.clickable { onLinkClick(offer.url) }
                                    } else {
                                        Modifier
                                    }
                                )
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${offer.store} (${offer.condition})",
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (hasValidLink) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = String.format(trLocale, "%.2f TL", offer.price),
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.padding(start = 12.dp)
                            )
                        }
                    }
                }
            }

            if (book.recommendations.isNotEmpty()) {
                HorizontalDivider()

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Yazar ve Yayınevinden Diğer Kitaplar",
                        style = MaterialTheme.typography.titleMedium
                    )
                    book.recommendations.forEach { rec ->
                        val hasValidLink = UrlSecurity.isValidHttpsUrl(rec.url)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (hasValidLink) {
                                        Modifier.clickable { onLinkClick(rec.url) }
                                    } else {
                                        Modifier
                                    }
                                )
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = rec.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (hasValidLink) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                                rec.author?.let { author ->
                                    Text(
                                        text = author,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Text(
                                text = rec.reason,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(start = 12.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditBookMetadataDialog(
    book: BookInfo,
    onSave: (title: String, authorsRaw: String, publisherRaw: String) -> Unit,
    onDismiss: () -> Unit
) {
    var titleInput by remember(book.isbn) { mutableStateOf(book.title) }
    var authorsInput by remember(book.isbn) { mutableStateOf(book.authors.joinToString(", ")) }
    var publisherInput by remember(book.isbn) { mutableStateOf(book.publisher.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Kitap Bilgilerini Düzenle") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = titleInput,
                    onValueChange = { titleInput = it },
                    label = { Text(text = "Kitap Adı") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = authorsInput,
                    onValueChange = { authorsInput = it },
                    label = { Text(text = "Yazar(lar)") },
                    placeholder = { Text(text = "Birden fazla ise virgülle ayırın") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = publisherInput,
                    onValueChange = { publisherInput = it },
                    label = { Text(text = "Yayınevi") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(titleInput, authorsInput, publisherInput) },
                enabled = titleInput.trim().isNotEmpty()
            ) {
                Text(text = "Kaydet")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "İptal")
            }
        }
    )
}

@Composable
private fun BookCoverImage(
    url: String?,
    contentDescription: String,
    modifier: Modifier = Modifier
) {
    var bitmap by remember(url) { mutableStateOf<ImageBitmap?>(null) }
    var isLoading by remember(url) { mutableStateOf(!url.isNullOrBlank()) }

    LaunchedEffect(url) {
        if (url.isNullOrBlank()) {
            bitmap = null
            isLoading = false
            return@LaunchedEffect
        }
        isLoading = true
        bitmap = withContext(Dispatchers.IO) {
            CoverImageLoader.loadCoverBitmap(url)
        }
        isLoading = false
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            val loaded = bitmap
            when {
                loaded != null -> {
                    Image(
                        bitmap = loaded,
                        contentDescription = contentDescription,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                isLoading -> {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp))
                }

                else -> {
                    Text(
                        text = "Kapak yok",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
