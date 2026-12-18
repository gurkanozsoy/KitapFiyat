package com.example.kitapfiyat.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.kitapfiyat.R
import com.example.kitapfiyat.data.AppLanguageManager
import com.example.kitapfiyat.data.BackupImportResult
import com.example.kitapfiyat.data.BookInfo
import com.example.kitapfiyat.data.BookLookupClient
import com.example.kitapfiyat.data.BookLookupResult
import com.example.kitapfiyat.data.BookSortOrder
import com.example.kitapfiyat.data.BookStatus
import com.example.kitapfiyat.data.BookStorage
import com.example.kitapfiyat.data.IsbnValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

data class KitapFiyatUiState(
    val books: List<BookInfo> = emptyList(),
    val selectedTab: BookStatus = BookStatus.IN_LIBRARY,
    val availableTags: List<String> = emptyList(),
    val selectedTagFilter: String? = null,
    val searchQuery: String = "",
    val sortOrder: BookSortOrder = BookSortOrder.RECENT,
    val currentPage: Int = 1,
    val selectedBookIsbn: String? = null,
    val onlineSearchQuery: String? = null,
    val isOnlineSearching: Boolean = false,
    val onlineSearchResult: BookInfo? = null,
    val onlineSearchError: String? = null,
    val isScannerOpen: Boolean = false,
    val isBatchScanMode: Boolean = false,
    val batchScannedCount: Int = 0,
    val lastBatchScannedIsbn: String? = null,
    val pendingQueue: List<String> = emptyList(),
    val activeLookupIsbn: String? = null,
    val pricingInProgressIsbns: Set<String> = emptySet(),
    val isLoading: Boolean = false,
    val statusMessage: String? = null,
    val isRefreshingDetail: Boolean = false,
    val detailMessage: String? = null,
    val isTagManagerOpen: Boolean = false,
    val isFillingMissingMetadata: Boolean = false,
    val missingMetadataProgress: String? = null,
    val isStatsExpanded: Boolean = true
)

class KitapFiyatViewModel(application: Application) : AndroidViewModel(application) {
    private val trLocale = Locale.forLanguageTag("tr-TR")
    private val _uiState = MutableStateFlow(KitapFiyatUiState())
    val uiState: StateFlow<KitapFiyatUiState> = _uiState.asStateFlow()

    private var queueJob: Job? = null
    private var fillMissingJob: Job? = null
    private var onlineSearchJob: Job? = null

    private fun localizedContext(): Context = AppLanguageManager.wrapContext(getApplication())

    private fun str(@StringRes resId: Int, vararg args: Any): String =
        localizedContext().getString(resId, *args)

    private fun tabLabel(status: BookStatus): String = when (status) {
        BookStatus.IN_LIBRARY -> str(R.string.tab_label_in_library)
        BookStatus.TO_BUY -> str(R.string.tab_label_to_buy)
    }

    init {
        loadInitialData()
    }

    private fun loadInitialData() {
        viewModelScope.launch {
            val appContext = getApplication<Application>()
            val (loadedBooks, loadedTags) = withContext(Dispatchers.IO) {
                BookStorage.loadBooks(appContext) to BookStorage.loadTags(appContext)
            }
            val mergedTags = (loadedTags + loadedBooks.flatMap { it.tags })
                .distinctBy { it.lowercase(trLocale) }
            _uiState.update {
                it.copy(books = loadedBooks, availableTags = mergedTags)
            }
        }
    }

    fun openScanner() {
        _uiState.update {
            it.copy(
                isScannerOpen = true,
                statusMessage = null,
                batchScannedCount = 0,
                lastBatchScannedIsbn = null
            )
        }
    }

    fun closeScanner() {
        _uiState.update {
            it.copy(
                isScannerOpen = false,
                batchScannedCount = 0,
                lastBatchScannedIsbn = null
            )
        }
    }

    fun toggleBatchScanMode() {
        _uiState.update { it.copy(isBatchScanMode = !it.isBatchScanMode) }
    }

    fun enqueueIsbn(rawIsbn: String, closeScannerIfSingle: Boolean) {
        val isbn = IsbnValidator.normalize(rawIsbn)
        if (!IsbnValidator.isValidIsbn13(isbn)) {
            _uiState.update {
                it.copy(statusMessage = str(R.string.msg_invalid_isbn, rawIsbn))
            }
            return
        }

        var shouldStartQueue = false
        _uiState.update { state ->
            val alreadyQueued = state.activeLookupIsbn == isbn || state.pendingQueue.contains(isbn)
            val updatedQueue = if (alreadyQueued) state.pendingQueue else state.pendingQueue + isbn
            val isBatch = state.isBatchScanMode
            shouldStartQueue = state.activeLookupIsbn == null && updatedQueue.isNotEmpty()

            state.copy(
                pendingQueue = updatedQueue,
                isScannerOpen = if (closeScannerIfSingle && !isBatch) false else state.isScannerOpen,
                batchScannedCount = if (isBatch && !alreadyQueued) state.batchScannedCount + 1 else state.batchScannedCount,
                lastBatchScannedIsbn = if (isBatch) isbn else state.lastBatchScannedIsbn,
                statusMessage = null
            )
        }

        if (shouldStartQueue || queueJob?.isActive != true) {
            processIsbnQueue()
        }
    }

    private fun processIsbnQueue() {
        if (queueJob?.isActive == true) return
        queueJob = viewModelScope.launch {
            val appContext = getApplication<Application>()
            while (true) {
                var nextIsbn: String? = null
                _uiState.update { state ->
                    if (state.pendingQueue.isEmpty()) {
                        state.copy(activeLookupIsbn = null, isLoading = false)
                    } else {
                        val first = state.pendingQueue.first()
                        nextIsbn = first
                        state.copy(
                            pendingQueue = state.pendingQueue.drop(1),
                            activeLookupIsbn = first,
                            isLoading = true
                        )
                    }
                }

                val isbn = nextIsbn ?: break
                _uiState.update {
                    it.copy(pricingInProgressIsbns = it.pricingInProgressIsbns + isbn)
                }
                try {
                    val result = BookLookupClient.fetchByIsbn(
                        context = appContext,
                        rawIsbn = isbn,
                        onPartialUpdate = { partialBook ->
                            val currentState = _uiState.value
                            val updatedBooks = BookStorage.upsertBook(currentState.books, partialBook)
                            val updatedTags = (currentState.availableTags + partialBook.tags)
                                .distinctBy { it.lowercase(trLocale) }
                            _uiState.update {
                                it.copy(books = updatedBooks, availableTags = updatedTags)
                            }
                            withContext(Dispatchers.IO) {
                                BookStorage.saveBooks(appContext, updatedBooks)
                                BookStorage.saveTags(appContext, updatedTags)
                            }
                        }
                    )
                    when (result) {
                        is BookLookupResult.Success -> {
                            val currentState = _uiState.value
                            val updatedBooks = BookStorage.upsertBook(currentState.books, result.book)
                            val updatedTags = (currentState.availableTags + result.book.tags)
                                .distinctBy { it.lowercase(trLocale) }

                            _uiState.update {
                                it.copy(books = updatedBooks, availableTags = updatedTags)
                            }
                            withContext(Dispatchers.IO) {
                                BookStorage.saveBooks(appContext, updatedBooks)
                                BookStorage.saveTags(appContext, updatedTags)
                            }
                        }

                        is BookLookupResult.NotFound -> {
                            _uiState.update {
                                it.copy(statusMessage = str(R.string.msg_isbn_not_found, isbn))
                            }
                        }

                        is BookLookupResult.Error -> {
                            _uiState.update {
                                it.copy(statusMessage = result.message)
                            }
                        }
                    }
                } finally {
                    _uiState.update {
                        it.copy(pricingInProgressIsbns = it.pricingInProgressIsbns - isbn)
                    }
                }
            }
            _uiState.update { it.copy(activeLookupIsbn = null, isLoading = false) }
        }
    }

    fun selectBook(isbn: String?) {
        _uiState.update { it.copy(selectedBookIsbn = isbn, detailMessage = null) }
    }

    fun dismissStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun dismissDetailMessage() {
        _uiState.update { it.copy(detailMessage = null) }
    }

    fun selectTab(tab: BookStatus) {
        _uiState.update { it.copy(selectedTab = tab, currentPage = 1) }
    }

    fun updateSearchQuery(query: String) {
        val trimmed = query.trim()
        val prevOnline = _uiState.value.onlineSearchQuery
        val shouldResetOnline = trimmed.isEmpty() || (prevOnline != null && !prevOnline.equals(trimmed, ignoreCase = true))
        if (shouldResetOnline) {
            onlineSearchJob?.cancel()
            onlineSearchJob = null
        }
        _uiState.update {
            if (shouldResetOnline) {
                it.copy(
                    searchQuery = query,
                    currentPage = 1,
                    onlineSearchQuery = null,
                    isOnlineSearching = false,
                    onlineSearchResult = null,
                    onlineSearchError = null
                )
            } else {
                it.copy(searchQuery = query, currentPage = 1)
            }
        }
    }

    fun searchOnlineByQuery(rawQuery: String) {
        val trimmed = rawQuery.trim()
        if (trimmed.length < 2) {
            _uiState.update {
                it.copy(onlineSearchError = str(R.string.msg_search_min_chars))
            }
            return
        }

        onlineSearchJob?.cancel()
        onlineSearchJob = viewModelScope.launch {
            val appContext = getApplication<Application>()
            _uiState.update {
                it.copy(
                    onlineSearchQuery = trimmed,
                    isOnlineSearching = true,
                    onlineSearchResult = null,
                    onlineSearchError = null
                )
            }

            val result = BookLookupClient.fetchByTitle(
                context = appContext,
                rawQuery = trimmed,
                onPartialUpdate = { partialBook ->
                    _uiState.update { state ->
                        if (state.onlineSearchQuery == trimmed) {
                            state.copy(onlineSearchResult = partialBook)
                        } else {
                            state
                        }
                    }
                }
            )

            when (result) {
                is BookLookupResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isOnlineSearching = false,
                            onlineSearchResult = result.book,
                            onlineSearchError = null
                        )
                    }
                }

                is BookLookupResult.NotFound -> {
                    _uiState.update {
                        it.copy(
                            isOnlineSearching = false,
                            onlineSearchError = str(R.string.msg_online_not_found, trimmed)
                        )
                    }
                }

                is BookLookupResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isOnlineSearching = false,
                            onlineSearchError = result.message
                        )
                    }
                }
            }
        }
    }

    fun clearOnlineSearch() {
        onlineSearchJob?.cancel()
        onlineSearchJob = null
        _uiState.update {
            it.copy(
                onlineSearchQuery = null,
                isOnlineSearching = false,
                onlineSearchResult = null,
                onlineSearchError = null
            )
        }
    }

    fun saveOnlineSearchResult(targetStatus: BookStatus) {
        val candidate = _uiState.value.onlineSearchResult ?: return
        onlineSearchJob?.cancel()
        onlineSearchJob = null

        val bookToSave = candidate.copy(status = targetStatus)
        val currentState = _uiState.value
        val upserted = BookStorage.upsertBook(currentState.books, bookToSave).map { book ->
            if (book.isbn == bookToSave.isbn) book.copy(status = targetStatus) else book
        }
        val mergedTags = (currentState.availableTags + bookToSave.tags)
            .distinctBy { it.lowercase(trLocale) }

        _uiState.update {
            it.copy(
                books = upserted,
                availableTags = mergedTags,
                selectedTab = targetStatus,
                searchQuery = "",
                currentPage = 1,
                onlineSearchQuery = null,
                isOnlineSearching = false,
                onlineSearchResult = null,
                onlineSearchError = null,
                statusMessage = str(R.string.msg_added_to_list, bookToSave.title, tabLabel(targetStatus))
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            val appContext = getApplication<Application>()
            BookStorage.saveBooks(appContext, upserted)
            BookStorage.saveTags(appContext, mergedTags)
        }
    }

    fun moveBookToStatus(isbn: String, targetStatus: BookStatus) {
        val currentBooks = _uiState.value.books
        val targetBook = currentBooks.firstOrNull { it.isbn == isbn } ?: return
        val updated = BookStorage.updateBookStatus(currentBooks, isbn, targetStatus)
        _uiState.update {
            it.copy(
                books = updated,
                selectedTab = targetStatus,
                detailMessage = str(R.string.msg_moved_to_list, targetBook.title, tabLabel(targetStatus)),
                statusMessage = str(R.string.msg_moved_to_list, targetBook.title, tabLabel(targetStatus))
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            BookStorage.saveBooks(getApplication(), updated)
        }
    }

    fun updateSortOrder(sortOrder: BookSortOrder) {
        _uiState.update { it.copy(sortOrder = sortOrder, currentPage = 1) }
    }

    fun selectTagFilter(tag: String?) {
        _uiState.update { state ->
            val next = if (tag != null && state.selectedTagFilter?.equals(tag, ignoreCase = true) == true) {
                null
            } else {
                tag
            }
            state.copy(selectedTagFilter = next, currentPage = 1)
        }
    }

    fun setCurrentPage(page: Int) {
        _uiState.update { it.copy(currentPage = page) }
    }

    fun toggleStatsExpanded() {
        _uiState.update { it.copy(isStatsExpanded = !it.isStatsExpanded) }
    }

    fun setTagManagerOpen(open: Boolean) {
        _uiState.update { it.copy(isTagManagerOpen = open) }
    }

    fun deleteBook(isbn: String) {
        val current = _uiState.value
        val updated = BookStorage.removeBook(current.books, isbn)
        _uiState.update {
            it.copy(
                books = updated,
                selectedBookIsbn = if (it.selectedBookIsbn == isbn) null else it.selectedBookIsbn
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            BookStorage.saveBooks(getApplication(), updated)
        }
    }

    fun updateBookMetadata(isbn: String, title: String, authorsRaw: String, publisherRaw: String) {
        val cleanedTitle = title.trim()
        if (cleanedTitle.isEmpty()) return

        val parsedAuthors = authorsRaw
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        val cleanedPublisher = publisherRaw.trim().ifEmpty { null }

        val updatedBooks = _uiState.value.books.map { book ->
            if (book.isbn == isbn) {
                book.copy(
                    title = cleanedTitle,
                    authors = parsedAuthors,
                    publisher = cleanedPublisher
                )
            } else {
                book
            }
        }
        _uiState.update {
            it.copy(books = updatedBooks, detailMessage = str(R.string.msg_book_updated))
        }
        viewModelScope.launch(Dispatchers.IO) {
            BookStorage.saveBooks(getApplication(), updatedBooks)
        }
    }

    fun refreshBook(isbn: String) {
        if (_uiState.value.isRefreshingDetail) return
        _uiState.update { it.copy(isRefreshingDetail = true, detailMessage = null) }

        viewModelScope.launch {
            val appContext = getApplication<Application>()
            val existingBook = _uiState.value.books.firstOrNull { it.isbn == isbn }
            val result = if (IsbnValidator.isValidIsbn13(isbn)) {
                BookLookupClient.fetchByIsbn(appContext, isbn)
            } else {
                val query = listOfNotNull(
                    existingBook?.title,
                    existingBook?.authors?.firstOrNull()
                ).joinToString(" ").ifBlank { isbn }
                BookLookupClient.fetchByTitle(appContext, query)
            }
            when (result) {
                is BookLookupResult.Success -> {
                    val updated = _uiState.value.books.map { existing ->
                        if (existing.isbn == isbn || existing.isbn == result.book.isbn) {
                            BookStorage.mergeBookMetadata(existing, result.book)
                        } else {
                            existing
                        }
                    }
                    _uiState.update {
                        it.copy(
                            books = updated,
                            isRefreshingDetail = false,
                            detailMessage = str(R.string.msg_refresh_success)
                        )
                    }
                    withContext(Dispatchers.IO) {
                        BookStorage.saveBooks(appContext, updated)
                    }
                }

                is BookLookupResult.NotFound -> {
                    _uiState.update {
                        it.copy(
                            isRefreshingDetail = false,
                            detailMessage = str(R.string.msg_refresh_not_found)
                        )
                    }
                }

                is BookLookupResult.Error -> {
                    _uiState.update {
                        it.copy(isRefreshingDetail = false, detailMessage = result.message)
                    }
                }
            }
        }
    }

    fun fillMissingMetadataForAll() {
        if (fillMissingJob?.isActive == true) return
        val targets = _uiState.value.books.filter {
            it.publisher.isNullOrBlank() || it.authors.isEmpty()
        }
        if (targets.isEmpty()) {
            _uiState.update {
                it.copy(statusMessage = str(R.string.msg_all_metadata_complete))
            }
            return
        }

        fillMissingJob = viewModelScope.launch {
            val appContext = getApplication<Application>()
            var updatedCount = 0
            _uiState.update {
                it.copy(
                    isFillingMissingMetadata = true,
                    missingMetadataProgress = str(R.string.missing_meta_checking, 0, targets.size)
                )
            }

            try {
                targets.forEachIndexed { index, target ->
                    _uiState.update {
                        it.copy(
                            missingMetadataProgress = str(
                                R.string.missing_meta_item_progress,
                                index + 1,
                                targets.size,
                                target.title.take(28)
                            )
                        )
                    }
                    val enriched = BookLookupClient.fetchMissingMetadata(appContext, target)
                    if (enriched != null) {
                        updatedCount += 1
                        val currentBooks = _uiState.value.books.map { book ->
                            if (book.isbn == enriched.isbn) {
                                BookStorage.mergeBookMetadata(book, enriched)
                            } else {
                                book
                            }
                        }
                        val mergedTags = (_uiState.value.availableTags + enriched.tags)
                            .distinctBy { it.lowercase(trLocale) }
                        _uiState.update {
                            it.copy(books = currentBooks, availableTags = mergedTags)
                        }
                        withContext(Dispatchers.IO) {
                            BookStorage.saveBooks(appContext, currentBooks)
                            BookStorage.saveTags(appContext, mergedTags)
                        }
                    }
                }

                _uiState.update {
                    it.copy(
                        isFillingMissingMetadata = false,
                        missingMetadataProgress = null,
                        statusMessage = if (updatedCount > 0) {
                            str(R.string.msg_missing_filled_count, updatedCount)
                        } else {
                            str(R.string.msg_missing_none_found)
                        }
                    )
                }
            } finally {
                _uiState.update {
                    it.copy(isFillingMissingMetadata = false, missingMetadataProgress = null)
                }
            }
        }
    }

    fun cancelMissingMetadataFill() {
        fillMissingJob?.cancel()
        fillMissingJob = null
        _uiState.update {
            it.copy(
                isFillingMissingMetadata = false,
                missingMetadataProgress = null,
                statusMessage = str(R.string.msg_missing_cancelled)
            )
        }
    }

    fun addGlobalTag(rawTag: String) {
        val cleaned = rawTag.trim()
        val currentTags = _uiState.value.availableTags
        if (cleaned.isNotEmpty() && currentTags.none { it.lowercase(trLocale) == cleaned.lowercase(trLocale) }) {
            val updated = currentTags + cleaned
            _uiState.update { it.copy(availableTags = updated) }
            viewModelScope.launch(Dispatchers.IO) {
                BookStorage.saveTags(getApplication(), updated)
            }
        }
    }

    fun renameGlobalTag(oldTag: String, rawNewTag: String) {
        val newTag = rawNewTag.trim()
        val oldNorm = oldTag.lowercase(trLocale)
        if (newTag.isEmpty() || oldNorm == newTag.lowercase(trLocale)) return

        val state = _uiState.value
        val updatedTags = state.availableTags
            .map { if (it.lowercase(trLocale) == oldNorm) newTag else it }
            .distinctBy { it.lowercase(trLocale) }
        val updatedBooks = state.books.map { book ->
            if (book.tags.any { it.lowercase(trLocale) == oldNorm }) {
                val replaced = book.tags
                    .map { if (it.lowercase(trLocale) == oldNorm) newTag else it }
                    .distinctBy { it.lowercase(trLocale) }
                book.copy(tags = replaced)
            } else {
                book
            }
        }
        val nextFilter = if (state.selectedTagFilter?.lowercase(trLocale) == oldNorm) {
            newTag
        } else {
            state.selectedTagFilter
        }
        _uiState.update {
            it.copy(
                availableTags = updatedTags,
                books = updatedBooks,
                selectedTagFilter = nextFilter
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            val appContext = getApplication<Application>()
            BookStorage.saveTags(appContext, updatedTags)
            BookStorage.saveBooks(appContext, updatedBooks)
        }
    }

    fun deleteGlobalTag(tagToDelete: String) {
        val delNorm = tagToDelete.lowercase(trLocale)
        val state = _uiState.value
        val updatedTags = state.availableTags.filterNot { it.lowercase(trLocale) == delNorm }
        val updatedBooks = state.books.map { book ->
            book.copy(tags = book.tags.filterNot { it.lowercase(trLocale) == delNorm })
        }
        val nextFilter = if (state.selectedTagFilter?.lowercase(trLocale) == delNorm) {
            null
        } else {
            state.selectedTagFilter
        }
        _uiState.update {
            it.copy(
                availableTags = updatedTags,
                books = updatedBooks,
                selectedTagFilter = nextFilter
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            val appContext = getApplication<Application>()
            BookStorage.saveTags(appContext, updatedTags)
            BookStorage.saveBooks(appContext, updatedBooks)
        }
    }

    fun toggleBookTag(isbn: String, tag: String) {
        val cleaned = tag.trim()
        if (cleaned.isEmpty()) return

        val cleanedNorm = cleaned.lowercase(trLocale)
        val state = _uiState.value
        val updatedTags = if (state.availableTags.none { it.lowercase(trLocale) == cleanedNorm }) {
            state.availableTags + cleaned
        } else {
            state.availableTags
        }
        val updatedBooks = state.books.map { book ->
            if (book.isbn != isbn) {
                book
            } else {
                val hasTag = book.tags.any { it.lowercase(trLocale) == cleanedNorm }
                val newBookTags = if (hasTag) {
                    book.tags.filterNot { it.lowercase(trLocale) == cleanedNorm }
                } else {
                    book.tags + cleaned
                }
                book.copy(tags = newBookTags)
            }
        }
        _uiState.update { it.copy(availableTags = updatedTags, books = updatedBooks) }
        viewModelScope.launch(Dispatchers.IO) {
            val appContext = getApplication<Application>()
            BookStorage.saveTags(appContext, updatedTags)
            BookStorage.saveBooks(appContext, updatedBooks)
        }
    }

    fun exportExcel(uri: Uri) {
        val activeTab = _uiState.value.selectedTab
        val booksSnapshot = _uiState.value.books.filter { it.status == activeTab }
        val headers = listOf(
            str(R.string.excel_col_title),
            str(R.string.excel_col_publisher),
            str(R.string.excel_col_author)
        )
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                BookStorage.exportBooksToXlsx(getApplication(), uri, booksSnapshot, headers)
            }
            _uiState.update {
                it.copy(
                    statusMessage = if (ok) {
                        str(R.string.msg_excel_saved, booksSnapshot.size, tabLabel(activeTab))
                    } else {
                        str(R.string.msg_excel_error)
                    }
                )
            }
        }
    }

    fun exportBackup(uri: Uri) {
        val snapshot = _uiState.value
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                BookStorage.exportBackupJson(getApplication(), uri, snapshot.books, snapshot.availableTags)
            }
            _uiState.update {
                it.copy(
                    statusMessage = if (ok) {
                        str(R.string.msg_backup_saved, snapshot.books.size)
                    } else {
                        str(R.string.msg_backup_error)
                    }
                )
            }
        }
    }

    fun importBackup(uri: Uri) {
        viewModelScope.launch {
            val appContext = getApplication<Application>()
            when (val result = withContext(Dispatchers.IO) { BookStorage.importBackupJson(appContext, uri) }) {
                is BackupImportResult.Success -> {
                    val state = _uiState.value
                    val mergedBooks = BookStorage.mergeImportedBooks(state.books, result.data.books)
                    val mergedTags = (state.availableTags + result.data.tags + mergedBooks.flatMap { it.tags })
                        .distinctBy { it.lowercase(trLocale) }

                    _uiState.update {
                        it.copy(
                            books = mergedBooks,
                            availableTags = mergedTags,
                            statusMessage = str(
                                R.string.msg_backup_imported,
                                result.data.books.size,
                                mergedBooks.size
                            )
                        )
                    }
                    withContext(Dispatchers.IO) {
                        BookStorage.saveBooks(appContext, mergedBooks)
                        BookStorage.saveTags(appContext, mergedTags)
                    }
                }

                is BackupImportResult.Error -> {
                    _uiState.update { it.copy(statusMessage = result.message) }
                }
            }
        }
    }
}
