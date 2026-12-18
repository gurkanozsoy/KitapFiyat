package com.example.kitapfiyat

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.example.kitapfiyat.data.AppLanguageManager
import com.example.kitapfiyat.data.UrlSecurity
import com.example.kitapfiyat.scanner.ScannerScreen
import com.example.kitapfiyat.ui.BookDetailScreen
import com.example.kitapfiyat.ui.BookListScreen
import com.example.kitapfiyat.ui.KitapFiyatViewModel
import com.example.kitapfiyat.ui.TagManagerDialog
import com.example.kitapfiyat.ui.theme.KitapFiyatTheme

class MainActivity : ComponentActivity() {
    private val viewModel: KitapFiyatViewModel by viewModels()

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguageManager.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            KitapFiyatTheme {
                KitapFiyatApp(
                    viewModel = viewModel,
                    currentLanguageCode = AppLanguageManager.getSavedLanguage(this),
                    onLanguageSelected = { code ->
                        AppLanguageManager.setLanguage(this, code)
                        recreate()
                    }
                )
            }
        }
    }
}

@Composable
private fun KitapFiyatApp(
    viewModel: KitapFiyatViewModel,
    currentLanguageCode: String,
    onLanguageSelected: (String) -> Unit
) {
    val context = LocalContext.current
    val activeLocale = remember(currentLanguageCode) { AppLanguageManager.getActiveLocale(context) }
    val uiState by viewModel.uiState.collectAsState()

    val exportExcelLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        )
    ) { uri ->
        if (uri != null) {
            viewModel.exportExcel(uri)
        }
    }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            viewModel.exportBackup(uri)
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importBackup(uri)
        }
    }

    if (uiState.isScannerOpen) {
        BackHandler { viewModel.closeScanner() }
        Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                ScannerScreen(
                    isBatchMode = uiState.isBatchScanMode,
                    onToggleBatchMode = viewModel::toggleBatchScanMode,
                    batchScannedCount = uiState.batchScannedCount,
                    lastScannedIsbn = uiState.lastBatchScannedIsbn,
                    onIsbnDetected = { isbn ->
                        viewModel.enqueueIsbn(isbn, closeScannerIfSingle = true)
                    },
                    onManualIsbnSubmit = { isbn ->
                        viewModel.enqueueIsbn(isbn, closeScannerIfSingle = true)
                    },
                    onClose = viewModel::closeScanner,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        return
    }

    val selectedBook = uiState.books.firstOrNull { it.isbn == uiState.selectedBookIsbn }
    if (selectedBook != null) {
        val closeDetail = { viewModel.selectBook(null) }
        BackHandler(onBack = closeDetail)
        BookDetailScreen(
            book = selectedBook,
            availableTags = uiState.availableTags,
            trLocale = activeLocale,
            isRefreshing = uiState.isRefreshingDetail,
            statusMessage = uiState.detailMessage,
            onBack = closeDetail,
            onRefreshClick = { viewModel.refreshBook(selectedBook.isbn) },
            onMoveStatus = { target -> viewModel.moveBookToStatus(selectedBook.isbn, target) },
            onEditMetadata = { newTitle, newAuthors, newPublisher ->
                viewModel.updateBookMetadata(
                    isbn = selectedBook.isbn,
                    title = newTitle,
                    authorsRaw = newAuthors,
                    publisherRaw = newPublisher
                )
            },
            onDismissMessage = viewModel::dismissDetailMessage,
            onToggleTag = { tag -> viewModel.toggleBookTag(selectedBook.isbn, tag) },
            onLinkClick = { url -> UrlSecurity.openExternalHttpsUrl(context, url) },
            onDeleteClick = { viewModel.deleteBook(selectedBook.isbn) }
        )
        return
    }

    if (uiState.isTagManagerOpen) {
        TagManagerDialog(
            tags = uiState.availableTags,
            onAddTag = viewModel::addGlobalTag,
            onRenameTag = viewModel::renameGlobalTag,
            onDeleteTag = viewModel::deleteGlobalTag,
            onDismiss = { viewModel.setTagManagerOpen(false) }
        )
    }

    BookListScreen(
        uiState = uiState,
        trLocale = activeLocale,
        currentLanguageCode = currentLanguageCode,
        onLanguageSelected = onLanguageSelected,
        onSelectTab = viewModel::selectTab,
        onOpenTags = { viewModel.setTagManagerOpen(true) },
        onExportExcel = { exportExcelLauncher.launch("kitaplarim.xlsx") },
        onExportBackup = { exportBackupLauncher.launch("kitapfiyat_yedek.json") },
        onImportBackup = { importBackupLauncher.launch(arrayOf("application/json")) },
        onFillMissingMetadata = viewModel::fillMissingMetadataForAll,
        onCancelMissingMetadata = viewModel::cancelMissingMetadataFill,
        onToggleStats = viewModel::toggleStatsExpanded,
        onOpenScanner = viewModel::openScanner,
        onDismissStatusMessage = viewModel::dismissStatusMessage,
        onSearchQueryChange = viewModel::updateSearchQuery,
        onTriggerOnlineSearch = viewModel::searchOnlineByQuery,
        onSaveOnlineResult = viewModel::saveOnlineSearchResult,
        onClearOnlineSearch = viewModel::clearOnlineSearch,
        onLinkClick = { url -> UrlSecurity.openExternalHttpsUrl(context, url) },
        onSortOrderChange = viewModel::updateSortOrder,
        onTagFilterSelect = viewModel::selectTagFilter,
        onPageChange = viewModel::setCurrentPage,
        onSelectBook = { isbn -> viewModel.selectBook(isbn) },
        onMoveBookStatus = viewModel::moveBookToStatus,
        onDeleteBook = viewModel::deleteBook
    )
}
