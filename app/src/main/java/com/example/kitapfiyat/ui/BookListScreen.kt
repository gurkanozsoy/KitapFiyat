package com.example.kitapfiyat.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.kitapfiyat.data.BookInfo
import com.example.kitapfiyat.data.BookSortOrder
import com.example.kitapfiyat.data.BookStatus
import com.example.kitapfiyat.data.LibraryStats
import com.example.kitapfiyat.data.UrlSecurity
import com.example.kitapfiyat.data.computeLibraryStats
import java.util.Locale

private const val PAGE_SIZE = 20

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookListScreen(
    uiState: KitapFiyatUiState,
    trLocale: Locale,
    onSelectTab: (BookStatus) -> Unit,
    onOpenTags: () -> Unit,
    onExportExcel: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onFillMissingMetadata: () -> Unit,
    onCancelMissingMetadata: () -> Unit,
    onToggleStats: () -> Unit,
    onOpenScanner: () -> Unit,
    onDismissStatusMessage: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onTriggerOnlineSearch: (String) -> Unit,
    onSaveOnlineResult: (BookStatus) -> Unit,
    onClearOnlineSearch: () -> Unit,
    onLinkClick: (String) -> Unit,
    onSortOrderChange: (BookSortOrder) -> Unit,
    onTagFilterSelect: (String?) -> Unit,
    onPageChange: (Int) -> Unit,
    onSelectBook: (String) -> Unit,
    onMoveBookStatus: (String, BookStatus) -> Unit,
    onDeleteBook: (String) -> Unit
) {
    var isMoreMenuOpen by remember { mutableStateOf(false) }
    val inLibraryCount = remember(uiState.books) {
        uiState.books.count { it.status == BookStatus.IN_LIBRARY }
    }
    val toBuyCount = remember(uiState.books) {
        uiState.books.count { it.status == BookStatus.TO_BUY }
    }
    val tabBooks = remember(uiState.books, uiState.selectedTab) {
        uiState.books.filter { it.status == uiState.selectedTab }
    }
    val stats = remember(tabBooks) { computeLibraryStats(tabBooks) }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(text = "KitapFiyat") },
                actions = {
                    TextButton(onClick = onOpenTags) {
                        Text(text = "Etiketler")
                    }
                    TextButton(
                        onClick = onExportExcel,
                        enabled = tabBooks.isNotEmpty()
                    ) {
                        Text(text = "Excel")
                    }
                    Box {
                        TextButton(onClick = { isMoreMenuOpen = true }) {
                            Text(text = "Diğer")
                        }
                        DropdownMenu(
                            expanded = isMoreMenuOpen,
                            onDismissRequest = { isMoreMenuOpen = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(text = "JSON Yedek Al") },
                                enabled = uiState.books.isNotEmpty(),
                                onClick = {
                                    isMoreMenuOpen = false
                                    onExportBackup()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(text = "Yedekten Yükle") },
                                onClick = {
                                    isMoreMenuOpen = false
                                    onImportBackup()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(text = "Eksik Bilgileri Tamamla") },
                                enabled = uiState.books.isNotEmpty() && !uiState.isFillingMissingMetadata,
                                onClick = {
                                    isMoreMenuOpen = false
                                    onFillMissingMetadata()
                                }
                            )
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onOpenScanner) {
                Text(
                    text = "+",
                    style = MaterialTheme.typography.headlineMedium
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            PrimaryTabRow(selectedTabIndex = uiState.selectedTab.ordinal) {
                Tab(
                    selected = uiState.selectedTab == BookStatus.IN_LIBRARY,
                    onClick = { onSelectTab(BookStatus.IN_LIBRARY) },
                    text = { Text(text = "Kütüphanede ($inLibraryCount)") }
                )
                Tab(
                    selected = uiState.selectedTab == BookStatus.TO_BUY,
                    onClick = { onSelectTab(BookStatus.TO_BUY) },
                    text = { Text(text = "Satın Al ($toBuyCount)") }
                )
            }

            if (uiState.isLoading) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp))
                        val queueText = if (uiState.pendingQueue.isNotEmpty()) {
                            " (+${uiState.pendingQueue.size} sırada)"
                        } else {
                            ""
                        }
                        Text(
                            text = "Kitap ve fiyatlar aranıyor (${uiState.activeLookupIsbn.orEmpty()})$queueText...",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            if (uiState.isFillingMissingMetadata || stats.missingMetadataCount > 0) {
                MissingMetadataBanner(
                    isFilling = uiState.isFillingMissingMetadata,
                    progressText = uiState.missingMetadataProgress,
                    missingCount = stats.missingMetadataCount,
                    onStartFill = onFillMissingMetadata,
                    onCancelFill = onCancelMissingMetadata
                )
            }

            uiState.statusMessage?.let { message ->
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onDismissStatusMessage) {
                            Text(text = "Kapat")
                        }
                    }
                }
            }

            OutlinedTextField(
                value = uiState.searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text(text = "Kitap, yazar, yayınevi, tür veya ISBN ara...") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = { onTriggerOnlineSearch(uiState.searchQuery) }
                ),
                trailingIcon = if (uiState.searchQuery.isNotEmpty()) {
                    {
                        TextButton(onClick = { onSearchQueryChange("") }) {
                            Text(text = "Temizle")
                        }
                    }
                } else {
                    null
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            )

            val normalizedQuery = uiState.searchQuery.trim().lowercase(trLocale)
            val filteredBooks = remember(tabBooks, normalizedQuery, uiState.selectedTagFilter) {
                tabBooks.filter { book ->
                    val matchesTag = uiState.selectedTagFilter == null ||
                        book.tags.any { it.equals(uiState.selectedTagFilter, ignoreCase = true) }
                    val matchesSearch = normalizedQuery.isEmpty() ||
                        book.title.lowercase(trLocale).contains(normalizedQuery) ||
                        book.authors.any { it.lowercase(trLocale).contains(normalizedQuery) } ||
                        (book.publisher?.lowercase(trLocale)?.contains(normalizedQuery) == true) ||
                        book.isbn.contains(normalizedQuery) ||
                        book.tags.any { it.lowercase(trLocale).contains(normalizedQuery) }
                    matchesTag && matchesSearch
                }
            }

            val otherTab = if (uiState.selectedTab == BookStatus.IN_LIBRARY) {
                BookStatus.TO_BUY
            } else {
                BookStatus.IN_LIBRARY
            }
            val otherTabMatch = remember(uiState.books, otherTab, normalizedQuery) {
                if (normalizedQuery.length < 2) {
                    null
                } else {
                    uiState.books.firstOrNull { book ->
                        book.status == otherTab && (
                            book.title.lowercase(trLocale).contains(normalizedQuery) ||
                                book.authors.any { it.lowercase(trLocale).contains(normalizedQuery) } ||
                                book.isbn.contains(normalizedQuery)
                            )
                    }
                }
            }

            if (normalizedQuery.length >= 2 && filteredBooks.isEmpty()) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (otherTabMatch != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "\"${otherTabMatch.title}\" ${otherTab.label} sekmesinde mevcut.",
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { onSelectTab(otherTab) }) {
                                    Text(text = "Geç")
                                }
                            }
                        }
                    }

                    OnlineSearchWhiteCard(
                        query = uiState.searchQuery.trim(),
                        isSearching = uiState.isOnlineSearching,
                        resultBook = uiState.onlineSearchResult,
                        errorMessage = uiState.onlineSearchError,
                        trLocale = trLocale,
                        onSearchClick = { onTriggerOnlineSearch(uiState.searchQuery) },
                        onSaveToBuy = { onSaveOnlineResult(BookStatus.TO_BUY) },
                        onSaveToLibrary = { onSaveOnlineResult(BookStatus.IN_LIBRARY) },
                        onClear = onClearOnlineSearch,
                        onLinkClick = onLinkClick
                    )
                }
            } else if (tabBooks.isEmpty() && !uiState.isLoading) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (uiState.selectedTab == BookStatus.IN_LIBRARY) {
                            "Kütüphanenizde henüz kitap yok.\n+ tuşuyla barkod okutabilir veya yukarıdan kitap adı arayabilirsiniz."
                        } else {
                            "Satın alınacak kitap listeniz boş.\nYukarıdaki arama kutusuna kitap adı yazıp fiyatıyla birlikte ekleyebilirsiniz."
                        },
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            } else {
                val sortedBooks = remember(filteredBooks, uiState.sortOrder) {
                    when (uiState.sortOrder) {
                        BookSortOrder.RECENT -> filteredBooks
                        BookSortOrder.PRICE_ASC -> filteredBooks.sortedBy { book ->
                            book.offers.minOfOrNull { it.price } ?: Double.MAX_VALUE
                        }
                        BookSortOrder.PRICE_DESC -> filteredBooks.sortedByDescending { book ->
                            book.offers.minOfOrNull { it.price } ?: -1.0
                        }
                    }
                }

                val totalPages = ((sortedBooks.size + PAGE_SIZE - 1) / PAGE_SIZE).coerceAtLeast(1)
                val safePage = uiState.currentPage.coerceIn(1, totalPages)
                val startIndex = (safePage - 1) * PAGE_SIZE
                val endIndex = (startIndex + PAGE_SIZE).coerceAtMost(sortedBooks.size)
                val pagedBooks = if (startIndex < endIndex) {
                    sortedBooks.subList(startIndex, endIndex)
                } else {
                    emptyList()
                }

                LibraryStatsCard(
                    stats = stats,
                    tabLabel = uiState.selectedTab.label,
                    expanded = uiState.isStatsExpanded,
                    trLocale = trLocale,
                    onToggle = onToggleStats
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BookSortOrder.entries.forEach { option ->
                        FilterChip(
                            selected = uiState.sortOrder == option,
                            onClick = { onSortOrderChange(option) },
                            label = { Text(text = option.label) }
                        )
                    }
                }

                if (uiState.availableTags.isNotEmpty()) {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item {
                            FilterChip(
                                selected = uiState.selectedTagFilter == null,
                                onClick = { onTagFilterSelect(null) },
                                label = { Text(text = "Tüm Türler") }
                            )
                        }
                        items(uiState.availableTags, key = { it.lowercase(trLocale) }) { tag ->
                            FilterChip(
                                selected = uiState.selectedTagFilter?.equals(tag, ignoreCase = true) == true,
                                onClick = { onTagFilterSelect(tag) },
                                label = { Text(text = tag) }
                            )
                        }
                    }
                }

                if (pagedBooks.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Seçili filtreyle eşleşen kitap bulunamadı.",
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 8.dp,
                            bottom = 84.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(pagedBooks, key = { it.isbn }) { book ->
                            BookSummaryCard(
                                book = book,
                                isFetchingPrices = book.isbn in uiState.pricingInProgressIsbns,
                                trLocale = trLocale,
                                onClick = { onSelectBook(book.isbn) },
                                onQuickMoveToLibrary = if (book.status == BookStatus.TO_BUY) {
                                    { onMoveBookStatus(book.isbn, BookStatus.IN_LIBRARY) }
                                } else {
                                    null
                                },
                                onDeleteClick = { onDeleteBook(book.isbn) }
                            )
                        }
                    }
                }

                if (sortedBooks.size > PAGE_SIZE) {
                    HorizontalDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = { onPageChange((safePage - 1).coerceAtLeast(1)) },
                            enabled = safePage > 1
                        ) {
                            Text(text = "Önceki")
                        }
                        Text(
                            text = "Sayfa $safePage / $totalPages (${sortedBooks.size} kitap)",
                            style = MaterialTheme.typography.labelMedium
                        )
                        TextButton(
                            onClick = { onPageChange((safePage + 1).coerceAtMost(totalPages)) },
                            enabled = safePage < totalPages
                        ) {
                            Text(text = "Sonraki")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OnlineSearchWhiteCard(
    query: String,
    isSearching: Boolean,
    resultBook: BookInfo?,
    errorMessage: String?,
    trLocale: Locale,
    onSearchClick: () -> Unit,
    onSaveToBuy: () -> Unit,
    onSaveToLibrary: () -> Unit,
    onClear: () -> Unit,
    onLinkClick: (String) -> Unit
) {
    val inkPrimary = Color(0xFF1C1B1F)
    val inkSecondary = Color(0xFF49454F)
    val priceColor = Color(0xFF0F5132)
    val accentBlue = Color(0xFF0B57D0)

    Surface(
        color = Color.White,
        contentColor = inkPrimary,
        tonalElevation = 2.dp,
        shadowElevation = 4.dp,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when {
                resultBook != null -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isSearching) "İnternet Sonucu • Fiyatlar aranıyor..." else "İnternet Sonucu",
                            style = MaterialTheme.typography.labelMedium,
                            color = accentBlue,
                            fontWeight = FontWeight.SemiBold
                        )
                        TextButton(onClick = onClear) {
                            Text(text = "Kapat", color = inkSecondary)
                        }
                    }

                    Text(
                        text = resultBook.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = inkPrimary,
                        fontWeight = FontWeight.SemiBold
                    )

                    if (resultBook.authors.isNotEmpty()) {
                        Text(
                            text = resultBook.authors.joinToString(", "),
                            style = MaterialTheme.typography.bodyMedium,
                            color = inkPrimary
                        )
                    }

                    if (!resultBook.publisher.isNullOrBlank()) {
                        Text(
                            text = resultBook.publisher,
                            style = MaterialTheme.typography.bodySmall,
                            color = inkSecondary
                        )
                    }

                    if (resultBook.tags.isNotEmpty()) {
                        Text(
                            text = resultBook.tags.joinToString(" • "),
                            style = MaterialTheme.typography.labelSmall,
                            color = accentBlue
                        )
                    }

                    HorizontalDivider(color = Color(0xFFE5E7EB))

                    val cheapest = resultBook.offers.minByOrNull { it.price }
                    if (cheapest != null) {
                        Text(
                            text = "En düşük fiyat: ${String.format(trLocale, "%.2f TL", cheapest.price)}",
                            style = MaterialTheme.typography.titleSmall,
                            color = priceColor,
                            fontWeight = FontWeight.Bold
                        )
                        resultBook.offers.take(4).forEach { offer ->
                            val hasLink = UrlSecurity.isValidHttpsUrl(offer.url)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(if (hasLink) Modifier.clickable { onLinkClick(offer.url) } else Modifier)
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${offer.store} (${offer.condition})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (hasLink) accentBlue else inkPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = String.format(trLocale, "%.2f TL", offer.price),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = inkPrimary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    } else {
                        Text(
                            text = if (isSearching) "Mağazalardan fiyatlar getiriliyor..." else "Aktif fiyat bulunamadı.",
                            style = MaterialTheme.typography.bodySmall,
                            color = inkSecondary
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onSaveToBuy,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accentBlue,
                                contentColor = Color.White
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(text = "Satın Al'a Ekle", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onSaveToLibrary,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(text = "Kütüphaneye Ekle", color = inkPrimary, maxLines = 1)
                        }
                    }
                }

                isSearching -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), color = accentBlue)
                        Text(
                            text = "\"$query\" internette aranıyor ve fiyatlar getiriliyor...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = inkPrimary
                        )
                    }
                }

                errorMessage != null -> {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFB3261E)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onSearchClick,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accentBlue,
                                contentColor = Color.White
                            )
                        ) {
                            Text(text = "Tekrar Dene")
                        }
                        TextButton(onClick = onClear) {
                            Text(text = "Kapat", color = inkSecondary)
                        }
                    }
                }

                else -> {
                    Text(
                        text = "\"$query\" bu listede bulunamadı.",
                        style = MaterialTheme.typography.titleSmall,
                        color = inkPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Barkodu okutulmamış bu kitabı internetten bilgileri ve fiyatlarıyla arayabilirsiniz.",
                        style = MaterialTheme.typography.bodySmall,
                        color = inkSecondary
                    )
                    Button(
                        onClick = onSearchClick,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accentBlue,
                            contentColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(text = "İnternette Ara (Fiyatıyla Getir)")
                    }
                }
            }
        }
    }
}

@Composable
private fun MissingMetadataBanner(
    isFilling: Boolean,
    progressText: String?,
    missingCount: Int,
    onStartFill: () -> Unit,
    onCancelFill: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.tertiaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            if (isFilling) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp))
                    Text(
                        text = progressText ?: "Eksik bilgiler tamamlanıyor...",
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                TextButton(onClick = onCancelFill) {
                    Text(text = "İptal")
                }
            } else {
                Text(
                    text = "$missingCount kitabın yazar veya yayınevi eksik.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onStartFill) {
                    Text(text = "Tamamla")
                }
            }
        }
    }
}

@Composable
private fun LibraryStatsCard(
    stats: LibraryStats,
    tabLabel: String,
    expanded: Boolean,
    trLocale: Locale,
    onToggle: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clickable(onClick = onToggle)
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "$tabLabel Özeti (${stats.totalBooks} kitap)",
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    text = if (expanded) "Gizle" else "Göster",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (expanded) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Tahmini en düşük toplam değer: ${String.format(trLocale, "%.2f TL", stats.estimatedTotalMinPrice)} (${stats.pricedBooksCount} fiyatlı)",
                    style = MaterialTheme.typography.bodySmall
                )
                stats.topPublisher?.let { (pub, count) ->
                    Text(
                        text = "En çok yayınevi: $pub ($count)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                stats.topAuthor?.let { (author, count) ->
                    Text(
                        text = "En çok yazar: $author ($count)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun BookSummaryCard(
    book: BookInfo,
    isFetchingPrices: Boolean,
    trLocale: Locale,
    onClick: () -> Unit,
    onQuickMoveToLibrary: (() -> Unit)?,
    onDeleteClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onQuickMoveToLibrary != null) {
                        TextButton(onClick = onQuickMoveToLibrary) {
                            Text(text = "Alındı")
                        }
                    }
                    TextButton(onClick = onDeleteClick) {
                        Text(
                            text = "Sil",
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            if (book.authors.isNotEmpty()) {
                Text(
                    text = book.authors.joinToString(", "),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (!book.publisher.isNullOrBlank()) {
                Text(
                    text = book.publisher,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (book.tags.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = book.tags.joinToString(" • "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            val cheapest = book.offers.minByOrNull { it.price }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = when {
                        cheapest != null -> "En düşük: ${String.format(trLocale, "%.2f TL", cheapest.price)}"
                        isFetchingPrices -> "Fiyatlar aranıyor..."
                        else -> "Aktif fiyat bulunamadı"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = when {
                        cheapest != null -> MaterialTheme.colorScheme.primary
                        isFetchingPrices -> MaterialTheme.colorScheme.secondary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
                Text(
                    text = when {
                        book.offers.isNotEmpty() && isFetchingPrices -> "${book.offers.size} fiyat • Güncelleniyor..."
                        book.offers.isNotEmpty() -> "${book.offers.size} fiyat • Detay"
                        else -> "Detay"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
