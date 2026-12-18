package com.example.kitapfiyat.data

import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.Locale

data class BackupData(
    val books: List<BookInfo>,
    val tags: List<String>
)

sealed interface BackupImportResult {
    data class Success(val data: BackupData) : BackupImportResult
    data class Error(val message: String) : BackupImportResult
}

object BookStorage {
    private const val PREFS_NAME = "kitap_fiyat_prefs"
    private const val KEY_BOOKS = "saved_books_json"
    private const val KEY_TAGS = "custom_tags_json"
    private const val BACKUP_VERSION = 1
    private const val MAX_BACKUP_BYTES = 5 * 1024 * 1024

    private val trLocale = Locale.forLanguageTag("tr-TR")

    private val defaultTags = listOf(
        "Roman",
        "Tarih",
        "Bilim",
        "Felsefe",
        "Yazılım",
        "Ekonomi",
        "Biyografi",
        "Şiir"
    )

    fun loadBooks(context: Context): List<BookInfo> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_BOOKS, null) ?: return emptyList()

        return try {
            parseBooksArray(JSONArray(raw))
        } catch (_: JSONException) {
            emptyList()
        }
    }

    fun saveBooks(context: Context, books: List<BookInfo>) {
        val array = serializeBooksArray(books)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit { putString(KEY_BOOKS, array.toString()) }
    }

    fun mergeBookMetadata(existing: BookInfo, incoming: BookInfo): BookInfo {
        val mergedTitle = incoming.title.trim().ifEmpty { existing.title }
        val mergedAuthors = incoming.authors.map { it.trim() }.filter { it.isNotEmpty() }
            .ifEmpty { existing.authors }
        val mergedPublisher = incoming.publisher?.trim()?.ifEmpty { null }
            ?: existing.publisher?.trim()?.ifEmpty { null }
        val mergedThumbnail = incoming.thumbnailUrl?.trim()?.ifEmpty { null }
            ?: existing.thumbnailUrl?.trim()?.ifEmpty { null }
        val mergedOffers = incoming.offers.ifEmpty { existing.offers }
        val mergedRecs = incoming.recommendations.ifEmpty { existing.recommendations }
        val mergedTags = (existing.tags + incoming.tags)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase(trLocale) }

        return existing.copy(
            title = mergedTitle,
            authors = mergedAuthors,
            publisher = mergedPublisher,
            thumbnailUrl = mergedThumbnail,
            offers = mergedOffers,
            recommendations = mergedRecs,
            tags = mergedTags,
            status = existing.status
        )
    }

    fun upsertBook(current: List<BookInfo>, newBook: BookInfo): List<BookInfo> {
        val existing = current.firstOrNull { it.isbn == newBook.isbn }
        val finalBook = if (existing != null) {
            mergeBookMetadata(existing, newBook)
        } else {
            newBook.copy(
                tags = newBook.tags
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .distinctBy { it.lowercase(trLocale) }
            )
        }
        return listOf(finalBook) + current.filterNot { it.isbn == newBook.isbn }
    }

    fun removeBook(current: List<BookInfo>, isbn: String): List<BookInfo> {
        return current.filterNot { it.isbn == isbn }
    }

    fun updateBookStatus(
        current: List<BookInfo>,
        isbn: String,
        status: BookStatus
    ): List<BookInfo> {
        return current.map { book ->
            if (book.isbn == isbn) book.copy(status = status) else book
        }
    }

    fun loadTags(context: Context): List<String> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_TAGS, null) ?: return defaultTags
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val tag = array.optString(i).trim()
                    if (tag.isNotEmpty()) add(tag)
                }
            }.distinctBy { it.lowercase(trLocale) }
        } catch (_: JSONException) {
            defaultTags
        }
    }

    fun saveTags(context: Context, tags: List<String>) {
        val array = JSONArray()
        tags.map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase(trLocale) }
            .forEach { array.put(it) }
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit { putString(KEY_TAGS, array.toString()) }
    }

    fun exportBooksToXlsx(
        context: Context,
        uri: Uri,
        books: List<BookInfo>,
        headers: List<String> = listOf("Kitap Adı", "Yayınevi", "Yazar")
    ): Boolean {
        return XlsxExporter.exportBooksToXlsx(context, uri, books, headers)
    }

    fun serializeBackupJson(books: List<BookInfo>, tags: List<String>): String {
        val tagsArray = JSONArray()
        tags.map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase(trLocale) }
            .forEach { tagsArray.put(it) }

        return JSONObject().apply {
            put("version", BACKUP_VERSION)
            put("exportedAt", System.currentTimeMillis())
            put("books", serializeBooksArray(books))
            put("tags", tagsArray)
        }.toString(2)
    }

    fun parseBackupJson(rawJson: String): BackupImportResult {
        if (rawJson.isBlank()) {
            return BackupImportResult.Error("Yedek dosyası boş.")
        }
        return try {
            val root = JSONObject(rawJson)
            val booksArray = root.optJSONArray("books")
                ?: return BackupImportResult.Error("Geçersiz yedek formatı: kitap listesi bulunamadı.")
            val parsedBooks = parseBooksArray(booksArray)
            val tagsArray = root.optJSONArray("tags")
            val parsedTags = buildList {
                if (tagsArray != null) {
                    for (i in 0 until tagsArray.length()) {
                        val tag = tagsArray.optString(i).trim()
                        if (tag.isNotEmpty()) add(tag)
                    }
                }
            }.distinctBy { it.lowercase(trLocale) }

            BackupImportResult.Success(BackupData(books = parsedBooks, tags = parsedTags))
        } catch (_: JSONException) {
            BackupImportResult.Error("Yedek dosyası okunamadı (geçersiz JSON).")
        }
    }

    fun exportBackupJson(
        context: Context,
        uri: Uri,
        books: List<BookInfo>,
        tags: List<String>
    ): Boolean {
        return try {
            val json = serializeBackupJson(books, tags)
            context.contentResolver.openOutputStream(uri)?.use { output ->
                output.write(json.toByteArray(StandardCharsets.UTF_8))
                output.flush()
            } != null
        } catch (_: IOException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    fun importBackupJson(context: Context, uri: Uri): BackupImportResult {
        return try {
            val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(4_096)
                var totalBytes = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    totalBytes += read
                    if (totalBytes > MAX_BACKUP_BYTES) {
                        return BackupImportResult.Error("Yedek dosyası 5 MB sınırını aşıyor.")
                    }
                    output.write(buffer, 0, read)
                }
                output.toByteArray()
            } ?: return BackupImportResult.Error("Yedek dosyası açılamadı.")

            parseBackupJson(String(bytes, StandardCharsets.UTF_8))
        } catch (_: IOException) {
            BackupImportResult.Error("Yedek dosyası okunurken hata oluştu.")
        } catch (_: SecurityException) {
            BackupImportResult.Error("Yedek dosyasına erişim izni yok.")
        }
    }

    fun mergeImportedBooks(existing: List<BookInfo>, imported: List<BookInfo>): List<BookInfo> {
        var result = existing
        imported.asReversed().forEach { book ->
            result = upsertBook(result, book)
        }
        return result
    }

    private fun parseBooksArray(array: JSONArray): List<BookInfo> {
        return buildList {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val rawIsbn = obj.optString("isbn").trim()
                val isbn = if (IsbnValidator.isValidIsbn13(rawIsbn)) {
                    IsbnValidator.normalize(rawIsbn)
                } else {
                    rawIsbn
                }
                val title = obj.optString("title").trim()
                if (isbn.isEmpty() || title.isEmpty()) continue

                val authorsArray = obj.optJSONArray("authors")
                val authors = buildList {
                    if (authorsArray != null) {
                        for (j in 0 until authorsArray.length()) {
                            val name = authorsArray.optString(j).trim()
                            if (name.isNotEmpty()) add(name)
                        }
                    }
                }.distinct()

                val offersArray = obj.optJSONArray("offers")
                val offers = buildList {
                    if (offersArray != null) {
                        for (j in 0 until offersArray.length()) {
                            val offerObj = offersArray.optJSONObject(j) ?: continue
                            val store = offerObj.optString("store").trim()
                            val price = offerObj.optDouble("price", -1.0)
                            if (store.isEmpty() || price <= 0.0 || !price.isFinite()) continue

                            add(
                                PriceOffer(
                                    store = store,
                                    condition = offerObj.optString("condition").trim()
                                        .ifEmpty { "Belirtilmedi" },
                                    price = price,
                                    currency = offerObj.optString("currency").trim()
                                        .ifEmpty { "TRY" },
                                    url = UrlSecurity.sanitizeHttpsUrl(offerObj.optString("url"))
                                        .orEmpty()
                                )
                            )
                        }
                    }
                }

                val recsArray = obj.optJSONArray("recommendations")
                val recommendations = buildList {
                    if (recsArray != null) {
                        for (j in 0 until recsArray.length()) {
                            val recObj = recsArray.optJSONObject(j) ?: continue
                            val recTitle = recObj.optString("title").trim()
                            if (recTitle.isEmpty()) continue

                            add(
                                RecommendedBook(
                                    title = recTitle,
                                    author = recObj.optString("author").trim().ifEmpty { null },
                                    reason = recObj.optString("reason").trim()
                                        .ifEmpty { "Öneri" },
                                    url = UrlSecurity.sanitizeHttpsUrl(recObj.optString("url"))
                                        .orEmpty()
                                )
                            )
                        }
                    }
                }

                val tagsArray = obj.optJSONArray("tags")
                val tags = buildList {
                    if (tagsArray != null) {
                        for (j in 0 until tagsArray.length()) {
                            val tag = tagsArray.optString(j).trim()
                            if (tag.isNotEmpty()) add(tag)
                        }
                    }
                }.distinctBy { it.lowercase(trLocale) }

                val status = when (obj.optString("status").trim()) {
                    BookStatus.TO_BUY.name -> BookStatus.TO_BUY
                    else -> BookStatus.IN_LIBRARY
                }

                add(
                    BookInfo(
                        isbn = isbn,
                        title = title,
                        authors = authors,
                        publisher = obj.optString("publisher").trim().ifEmpty { null },
                        thumbnailUrl = UrlSecurity.sanitizeHttpsUrl(obj.optString("thumbnailUrl")),
                        offers = offers,
                        recommendations = recommendations,
                        tags = tags,
                        status = status
                    )
                )
            }
        }
    }

    private fun serializeBooksArray(books: List<BookInfo>): JSONArray {
        val array = JSONArray()
        books.forEach { book ->
            val authorsArray = JSONArray()
            book.authors.forEach { authorsArray.put(it) }

            val offersArray = JSONArray()
            book.offers.forEach { offer ->
                offersArray.put(
                    JSONObject().apply {
                        put("store", offer.store)
                        put("condition", offer.condition)
                        put("price", offer.price)
                        put("currency", offer.currency)
                        put("url", offer.url)
                    }
                )
            }

            val recsArray = JSONArray()
            book.recommendations.forEach { rec ->
                recsArray.put(
                    JSONObject().apply {
                        put("title", rec.title)
                        put("author", rec.author ?: "")
                        put("reason", rec.reason)
                        put("url", rec.url)
                    }
                )
            }

            val tagsArray = JSONArray()
            book.tags.forEach { tagsArray.put(it) }

            array.put(
                JSONObject().apply {
                    put("isbn", book.isbn)
                    put("title", book.title)
                    put("authors", authorsArray)
                    put("publisher", book.publisher ?: "")
                    put("thumbnailUrl", book.thumbnailUrl ?: "")
                    put("offers", offersArray)
                    put("recommendations", recsArray)
                    put("tags", tagsArray)
                    put("status", book.status.name)
                }
            )
        }
        return array
    }
}
