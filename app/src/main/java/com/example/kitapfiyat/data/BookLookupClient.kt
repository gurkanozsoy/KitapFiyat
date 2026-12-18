package com.example.kitapfiyat.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import javax.net.ssl.HttpsURLConnection

private const val API_TIMEOUT_MS = 9_000
private const val MAX_API_BYTES = 512 * 1024
private const val CLIENT_TAG = "KitapScraper"

object BookLookupClient {
    private val trLocale = Locale.forLanguageTag("tr-TR")

    suspend fun fetchByIsbn(
        context: Context,
        rawIsbn: String,
        onPartialUpdate: (suspend (BookInfo) -> Unit)? = null
    ): BookLookupResult {
        val isbn = IsbnValidator.normalize(rawIsbn)
        if (!IsbnValidator.isValidIsbn13(isbn)) {
            return BookLookupResult.Error("Geçersiz ISBN-13 formatı.")
        }

        val appContext = context.applicationContext

        return try {
            coroutineScope {
                val googleTask = async(Dispatchers.IO) { fetchGoogleBooksMetadata(isbn) }
                val openLibraryTask = async(Dispatchers.IO) { fetchOpenLibraryMetadata(isbn) }

                val meta = mergeApiMetadata(googleTask.await(), openLibraryTask.await())

                val baseTitle = cleanBookTitle(meta?.title, isbn)
                val baseAuthors = meta?.authors.orEmpty()
                val basePublisher = meta?.publisher
                val baseTags = meta?.tags.orEmpty()
                val needMetadata = baseAuthors.isEmpty() || basePublisher.isNullOrBlank()

                if (baseTitle != null) {
                    onPartialUpdate?.invoke(
                        BookInfo(
                            isbn = isbn,
                            title = baseTitle,
                            authors = baseAuthors,
                            publisher = basePublisher,
                            thumbnailUrl = meta?.thumbnailUrl,
                            offers = emptyList(),
                            recommendations = emptyList(),
                            tags = baseTags
                        )
                    )
                }

                val searchQuery = if (baseTitle != null) {
                    if (baseAuthors.isNotEmpty()) "$baseTitle ${baseAuthors.first()}".trim()
                    else baseTitle
                } else {
                    isbn
                }

                val authorRecsTask = async(Dispatchers.IO) {
                    val author = baseAuthors.firstOrNull() ?: return@async emptyList()
                    fetchOpenLibraryRecommendations("author", author, "Yazar", baseTitle, limit = 4)
                }
                val publisherRecsTask = async(Dispatchers.IO) {
                    val pub = basePublisher ?: return@async emptyList()
                    fetchOpenLibraryRecommendations("publisher", pub, "Yayınevi", baseTitle, limit = 4)
                }

                val stateMutex = Mutex()
                var liveTitle = baseTitle
                var liveAuthors = baseAuthors
                var livePublisher = basePublisher
                var liveThumbnail = meta?.thumbnailUrl
                var liveTags = baseTags
                val liveOffers = mutableListOf<PriceOffer>()

                val storeTasks = HiddenWebScraper.stores.map { storeConfig ->
                    async {
                        val primaryQuery = if (storeConfig.preferIsbn) isbn else searchQuery
                        val firstAttempt = HiddenWebScraper.fetchStore(
                            appContext = appContext,
                            config = storeConfig,
                            query = primaryQuery,
                            expectedTitle = baseTitle,
                            requireMetadata = needMetadata
                        )
                        // ISBN araması boş dönerse ve kitap adı biliniyorsa başlık + yazar ile bir kez daha dener.
                        val storeResult = if (storeConfig.preferIsbn && firstAttempt?.offers.isNullOrEmpty() && searchQuery != isbn) {
                            HiddenWebScraper.fetchStore(
                                appContext = appContext,
                                config = storeConfig,
                                query = searchQuery,
                                expectedTitle = baseTitle,
                                requireMetadata = needMetadata
                            ) ?: firstAttempt
                        } else {
                            firstAttempt
                        }

                        if (storeResult != null && (storeResult.offers.isNotEmpty() || storeResult.title != null || storeResult.authors.isNotEmpty() || !storeResult.publisher.isNullOrBlank() || storeResult.tags.isNotEmpty())) {
                            val partialSnapshot: BookInfo? = stateMutex.withLock {
                                if (liveTitle == null) {
                                    liveTitle = cleanBookTitle(storeResult.title, isbn)
                                }
                                if (liveAuthors.isEmpty() && storeResult.authors.isNotEmpty()) {
                                    liveAuthors = storeResult.authors
                                }
                                if (livePublisher.isNullOrBlank() && !storeResult.publisher.isNullOrBlank()) {
                                    livePublisher = storeResult.publisher
                                }
                                if (liveThumbnail.isNullOrBlank() && !storeResult.thumbnailUrl.isNullOrBlank()) {
                                    liveThumbnail = storeResult.thumbnailUrl
                                }
                                if (storeResult.tags.isNotEmpty()) {
                                    liveTags = CategoryMapper.extractMainCategories(storeResult.tags + liveTags)
                                }
                                if (storeResult.offers.isNotEmpty()) {
                                    liveOffers.addAll(storeResult.offers)
                                }
                                val currentTitle = liveTitle
                                if (currentTitle != null && (storeResult.offers.isNotEmpty() || baseTitle == null || storeResult.tags.isNotEmpty())) {
                                    BookInfo(
                                        isbn = isbn,
                                        title = currentTitle,
                                        authors = liveAuthors,
                                        publisher = livePublisher,
                                        thumbnailUrl = liveThumbnail,
                                        offers = liveOffers.sortedBy { it.price },
                                        recommendations = emptyList(),
                                        tags = liveTags
                                    )
                                } else {
                                    null
                                }
                            }
                            if (partialSnapshot != null) {
                                onPartialUpdate?.invoke(partialSnapshot)
                            }
                        }
                        storeResult
                    }
                }

                val storeResults = storeTasks.awaitAll().filterNotNull()

                val finalTitle = baseTitle
                    ?: storeResults.firstNotNullOfOrNull { cleanBookTitle(it.title, isbn) }
                    ?: return@coroutineScope BookLookupResult.NotFound

                val finalAuthors = baseAuthors.ifEmpty {
                    storeResults.firstOrNull { it.authors.isNotEmpty() }?.authors.orEmpty()
                }
                val finalPublisher = basePublisher
                    ?: storeResults.firstNotNullOfOrNull { it.publisher?.takeIf { p -> p.isNotBlank() } }
                val finalThumbnail = meta?.thumbnailUrl
                    ?: storeResults.firstNotNullOfOrNull { it.thumbnailUrl }

                val authorRecs = authorRecsTask.await().ifEmpty {
                    val resolvedAuthor = finalAuthors.firstOrNull()
                    if (baseAuthors.isEmpty() && resolvedAuthor != null) {
                        withContext(Dispatchers.IO) {
                            fetchOpenLibraryRecommendations("author", resolvedAuthor, "Yazar", finalTitle, limit = 4)
                        }
                    } else {
                        emptyList()
                    }
                }
                val publisherRecs = publisherRecsTask.await().ifEmpty {
                    if (basePublisher == null && finalPublisher != null) {
                        withContext(Dispatchers.IO) {
                            fetchOpenLibraryRecommendations("publisher", finalPublisher, "Yayınevi", finalTitle, limit = 4)
                        }
                    } else {
                        emptyList()
                    }
                }

                val allOffers = storeResults
                    .flatMap { it.offers }
                    .sortedBy { it.price }

                val seenTitles = mutableSetOf(finalTitle.lowercase(trLocale))
                val recommendations = buildList {
                    (authorRecs + publisherRecs).forEach { rec ->
                        val key = rec.title.trim().lowercase(trLocale)
                        if (seenTitles.add(key)) {
                            add(rec)
                        }
                    }
                }

                val finalTags = CategoryMapper.extractMainCategories(
                    storeResults.flatMap { it.tags } + baseTags
                )

                BookLookupResult.Success(
                    BookInfo(
                        isbn = isbn,
                        title = finalTitle,
                        authors = finalAuthors,
                        publisher = finalPublisher,
                        thumbnailUrl = finalThumbnail,
                        offers = allOffers,
                        recommendations = recommendations,
                        tags = finalTags
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (exc: Exception) {
            Log.w(CLIENT_TAG, "Kitap sorgu hatası: ${exc.javaClass.simpleName}")
            BookLookupResult.Error("İnternet bağlantısı veya veri okuma sırasında hata oluştu.")
        }
    }

    suspend fun fetchByTitle(
        context: Context,
        rawQuery: String,
        onPartialUpdate: (suspend (BookInfo) -> Unit)? = null
    ): BookLookupResult {
        val trimmed = rawQuery.trim()
        if (trimmed.length < 2) {
            return BookLookupResult.Error("En az 2 karakter girin.")
        }
        if (IsbnValidator.isValidIsbn13(trimmed)) {
            return fetchByIsbn(context, trimmed, onPartialUpdate)
        }

        val appContext = context.applicationContext
        return try {
            coroutineScope {
                val googleTask = async(Dispatchers.IO) { fetchGoogleBooksByQuery(trimmed) }
                val openLibraryTask = async(Dispatchers.IO) { fetchOpenLibraryByQuery(trimmed) }

                val (googleMeta, googleIsbn) = googleTask.await()
                val (openMeta, openIsbn) = openLibraryTask.await()
                val meta = mergeApiMetadata(googleMeta, openMeta)

                val resolvedIsbn = googleIsbn ?: openIsbn
                val storageId = resolvedIsbn ?: "SEARCH-${trimmed.lowercase(trLocale).hashCode().toUInt().toString(16)}"

                val baseTitle = meta?.title?.trim()?.ifEmpty { null }
                val baseAuthors = meta?.authors.orEmpty()
                val basePublisher = meta?.publisher
                val baseTags = meta?.tags.orEmpty()
                val needMetadata = baseAuthors.isEmpty() || basePublisher.isNullOrBlank()

                if (baseTitle != null) {
                    onPartialUpdate?.invoke(
                        BookInfo(
                            isbn = storageId,
                            title = baseTitle,
                            authors = baseAuthors,
                            publisher = basePublisher,
                            thumbnailUrl = meta?.thumbnailUrl,
                            offers = emptyList(),
                            recommendations = emptyList(),
                            tags = baseTags
                        )
                    )
                }

                val searchQuery = if (baseTitle != null) {
                    if (baseAuthors.isNotEmpty()) "$baseTitle ${baseAuthors.first()}".trim()
                    else baseTitle
                } else {
                    trimmed
                }

                val authorRecsTask = async(Dispatchers.IO) {
                    val author = baseAuthors.firstOrNull() ?: return@async emptyList()
                    fetchOpenLibraryRecommendations("author", author, "Yazar", baseTitle ?: trimmed, limit = 4)
                }
                val publisherRecsTask = async(Dispatchers.IO) {
                    val pub = basePublisher ?: return@async emptyList()
                    fetchOpenLibraryRecommendations("publisher", pub, "Yayınevi", baseTitle ?: trimmed, limit = 4)
                }

                val stateMutex = Mutex()
                var liveTitle = baseTitle
                var liveAuthors = baseAuthors
                var livePublisher = basePublisher
                var liveThumbnail = meta?.thumbnailUrl
                var liveTags = baseTags
                val liveOffers = mutableListOf<PriceOffer>()

                val storeTasks = HiddenWebScraper.stores.map { storeConfig ->
                    async {
                        val primaryQuery = if (storeConfig.preferIsbn && resolvedIsbn != null) {
                            resolvedIsbn
                        } else {
                            searchQuery
                        }
                        val firstAttempt = HiddenWebScraper.fetchStore(
                            appContext = appContext,
                            config = storeConfig,
                            query = primaryQuery,
                            expectedTitle = baseTitle ?: trimmed,
                            requireMetadata = needMetadata
                        )
                        val storeResult = if (storeConfig.preferIsbn && resolvedIsbn != null && firstAttempt?.offers.isNullOrEmpty()) {
                            HiddenWebScraper.fetchStore(
                                appContext = appContext,
                                config = storeConfig,
                                query = searchQuery,
                                expectedTitle = baseTitle ?: trimmed,
                                requireMetadata = needMetadata
                            ) ?: firstAttempt
                        } else {
                            firstAttempt
                        }

                        if (storeResult != null && (storeResult.offers.isNotEmpty() || storeResult.title != null || storeResult.authors.isNotEmpty() || !storeResult.publisher.isNullOrBlank() || storeResult.tags.isNotEmpty())) {
                            val partialSnapshot: BookInfo? = stateMutex.withLock {
                                if (liveTitle == null) {
                                    liveTitle = cleanBookTitle(storeResult.title, storageId)
                                }
                                if (liveAuthors.isEmpty() && storeResult.authors.isNotEmpty()) {
                                    liveAuthors = storeResult.authors
                                }
                                if (livePublisher.isNullOrBlank() && !storeResult.publisher.isNullOrBlank()) {
                                    livePublisher = storeResult.publisher
                                }
                                if (liveThumbnail.isNullOrBlank() && !storeResult.thumbnailUrl.isNullOrBlank()) {
                                    liveThumbnail = storeResult.thumbnailUrl
                                }
                                if (storeResult.tags.isNotEmpty()) {
                                    liveTags = CategoryMapper.extractMainCategories(storeResult.tags + liveTags)
                                }
                                if (storeResult.offers.isNotEmpty()) {
                                    liveOffers.addAll(storeResult.offers)
                                }
                                val currentTitle = liveTitle
                                if (currentTitle != null && (storeResult.offers.isNotEmpty() || baseTitle == null || storeResult.tags.isNotEmpty())) {
                                    BookInfo(
                                        isbn = storageId,
                                        title = currentTitle,
                                        authors = liveAuthors,
                                        publisher = livePublisher,
                                        thumbnailUrl = liveThumbnail,
                                        offers = liveOffers.sortedBy { it.price },
                                        recommendations = emptyList(),
                                        tags = liveTags
                                    )
                                } else {
                                    null
                                }
                            }
                            if (partialSnapshot != null) {
                                onPartialUpdate?.invoke(partialSnapshot)
                            }
                        }
                        storeResult
                    }
                }

                val storeResults = storeTasks.awaitAll().filterNotNull()

                val finalTitle = baseTitle
                    ?: storeResults.firstNotNullOfOrNull { cleanBookTitle(it.title, storageId) }
                    ?: return@coroutineScope BookLookupResult.NotFound

                val finalAuthors = baseAuthors.ifEmpty {
                    storeResults.firstOrNull { it.authors.isNotEmpty() }?.authors.orEmpty()
                }
                val finalPublisher = basePublisher
                    ?: storeResults.firstNotNullOfOrNull { it.publisher?.takeIf { p -> p.isNotBlank() } }
                val finalThumbnail = meta?.thumbnailUrl
                    ?: storeResults.firstNotNullOfOrNull { it.thumbnailUrl }

                val authorRecs = authorRecsTask.await().ifEmpty {
                    val resolvedAuthor = finalAuthors.firstOrNull()
                    if (baseAuthors.isEmpty() && resolvedAuthor != null) {
                        withContext(Dispatchers.IO) {
                            fetchOpenLibraryRecommendations("author", resolvedAuthor, "Yazar", finalTitle, limit = 4)
                        }
                    } else {
                        emptyList()
                    }
                }
                val publisherRecs = publisherRecsTask.await().ifEmpty {
                    if (basePublisher == null && finalPublisher != null) {
                        withContext(Dispatchers.IO) {
                            fetchOpenLibraryRecommendations("publisher", finalPublisher, "Yayınevi", finalTitle, limit = 4)
                        }
                    } else {
                        emptyList()
                    }
                }

                val allOffers = storeResults
                    .flatMap { it.offers }
                    .sortedBy { it.price }

                val seenTitles = mutableSetOf(finalTitle.lowercase(trLocale))
                val recommendations = buildList {
                    (authorRecs + publisherRecs).forEach { rec ->
                        val key = rec.title.trim().lowercase(trLocale)
                        if (seenTitles.add(key)) {
                            add(rec)
                        }
                    }
                }

                val finalTags = CategoryMapper.extractMainCategories(
                    storeResults.flatMap { it.tags } + baseTags
                )

                BookLookupResult.Success(
                    BookInfo(
                        isbn = storageId,
                        title = finalTitle,
                        authors = finalAuthors,
                        publisher = finalPublisher,
                        thumbnailUrl = finalThumbnail,
                        offers = allOffers,
                        recommendations = recommendations,
                        tags = finalTags
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (exc: Exception) {
            Log.w(CLIENT_TAG, "Başlıkla arama hatası: ${exc.javaClass.simpleName}")
            BookLookupResult.Error("İnternet bağlantısı veya veri okuma sırasında hata oluştu.")
        }
    }

    suspend fun fetchMissingMetadata(context: Context, existing: BookInfo): BookInfo? {
        val isbn = IsbnValidator.normalize(existing.isbn)
        if (!IsbnValidator.isValidIsbn13(isbn)) return null

        val appContext = context.applicationContext
        return try {
            coroutineScope {
                val googleTask = async(Dispatchers.IO) { fetchGoogleBooksMetadata(isbn) }
                val openLibraryTask = async(Dispatchers.IO) { fetchOpenLibraryMetadata(isbn) }
                val apiMeta = mergeApiMetadata(googleTask.await(), openLibraryTask.await())

                var authors = existing.authors.ifEmpty { apiMeta?.authors.orEmpty() }
                var publisher = existing.publisher?.takeIf { it.isNotBlank() }
                    ?: apiMeta?.publisher?.takeIf { it.isNotBlank() }
                var thumbnail = existing.thumbnailUrl?.takeIf { it.isNotBlank() }
                    ?: apiMeta?.thumbnailUrl
                val mergedTags = (existing.tags + apiMeta?.tags.orEmpty())
                    .distinctBy { it.lowercase(trLocale) }

                val collectedStoreTags = mutableListOf<String>()
                if (authors.isEmpty() || publisher.isNullOrBlank()) {
                    val query = if (existing.title.isNotBlank()) existing.title else isbn
                    for (storeConfig in HiddenWebScraper.metadataRichStores) {
                        val storeRes = HiddenWebScraper.fetchStore(
                            appContext = appContext,
                            config = storeConfig,
                            query = if (storeConfig.preferIsbn) isbn else query,
                            expectedTitle = existing.title,
                            requireMetadata = true
                        ) ?: continue

                        if (authors.isEmpty() && storeRes.authors.isNotEmpty()) {
                            authors = storeRes.authors
                        }
                        if (publisher.isNullOrBlank() && !storeRes.publisher.isNullOrBlank()) {
                            publisher = storeRes.publisher
                        }
                        if (thumbnail.isNullOrBlank() && !storeRes.thumbnailUrl.isNullOrBlank()) {
                            thumbnail = storeRes.thumbnailUrl
                        }
                        collectedStoreTags.addAll(storeRes.tags)
                        if (authors.isNotEmpty() && !publisher.isNullOrBlank()) break
                    }
                }

                val enrichedCategories = CategoryMapper.extractMainCategories(
                    collectedStoreTags + apiMeta?.tags.orEmpty()
                )
                val finalMergedTags = (existing.tags + enrichedCategories)
                    .distinctBy { it.lowercase(trLocale) }

                val updated = existing.copy(
                    authors = authors,
                    publisher = publisher,
                    thumbnailUrl = thumbnail,
                    tags = finalMergedTags
                )

                if (updated != existing) updated else null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private fun mergeApiMetadata(
        primary: ScrapedStoreResult?,
        secondary: ScrapedStoreResult?
    ): ScrapedStoreResult? {
        if (primary == null) return secondary
        if (secondary == null) return primary
        return ScrapedStoreResult(
            title = primary.title ?: secondary.title,
            authors = primary.authors.ifEmpty { secondary.authors },
            publisher = primary.publisher ?: secondary.publisher,
            thumbnailUrl = primary.thumbnailUrl ?: secondary.thumbnailUrl,
            tags = CategoryMapper.extractMainCategories(primary.tags + secondary.tags)
        )
    }

    private fun cleanBookTitle(title: String?, isbn: String): String? {
        if (title.isNullOrBlank()) return null
        val cleaned = title.split("|").first().split(" - ").first().trim()
        if (cleaned.isEmpty() || cleaned == isbn) return null
        if (cleaned.length >= 10 && cleaned.all { it.isDigit() }) return null
        if (cleaned.lowercase(trLocale).contains("arama")) return null
        return cleaned
    }

    private fun fetchGoogleBooksByQuery(query: String): Pair<ScrapedStoreResult?, String?> {
        val url = "https://www.googleapis.com/books/v1/volumes?q=${HiddenWebScraper.encodeQuery(query)}&maxResults=3"
        val body = httpGetHttps(url) ?: return null to null
        return try {
            val root = JSONObject(body)
            val items = root.optJSONArray("items") ?: return null to null
            for (idx in 0 until items.length()) {
                val volumeInfo = items.optJSONObject(idx)?.optJSONObject("volumeInfo") ?: continue
                val title = volumeInfo.optString("title").trim().ifEmpty { null } ?: continue

                val authorsArray = volumeInfo.optJSONArray("authors")
                val authors = buildList {
                    if (authorsArray != null) {
                        for (i in 0 until authorsArray.length()) {
                            val name = authorsArray.optString(i).trim()
                            if (name.isNotEmpty()) add(name)
                        }
                    }
                }.distinct()

                val publisher = volumeInfo.optString("publisher").trim().ifEmpty { null }
                val imageLinks = volumeInfo.optJSONObject("imageLinks")
                val rawCover = imageLinks?.optString("thumbnail")?.trim()?.ifEmpty { null }
                    ?: imageLinks?.optString("smallThumbnail")?.trim()?.ifEmpty { null }
                val thumbnailUrl = UrlSecurity.sanitizeHttpsUrl(rawCover)

                val categoriesArray = volumeInfo.optJSONArray("categories")
                val rawCategories = buildList {
                    if (categoriesArray != null) {
                        for (i in 0 until categoriesArray.length()) {
                            val name = categoriesArray.optString(i).trim()
                            if (name.isNotEmpty()) add(name)
                        }
                    }
                }
                val autoTags = CategoryMapper.extractMainCategories(rawCategories)

                var foundIsbn13: String? = null
                val ids = volumeInfo.optJSONArray("industryIdentifiers")
                if (ids != null) {
                    for (j in 0 until ids.length()) {
                        val idObj = ids.optJSONObject(j) ?: continue
                        val candidate = idObj.optString("identifier")
                        if (IsbnValidator.isValidIsbn13(candidate)) {
                            foundIsbn13 = IsbnValidator.normalize(candidate)
                            break
                        }
                    }
                }

                return ScrapedStoreResult(
                    title = title,
                    authors = authors,
                    publisher = publisher,
                    thumbnailUrl = thumbnailUrl,
                    tags = autoTags
                ) to foundIsbn13
            }
            null to null
        } catch (_: JSONException) {
            null to null
        }
    }

    private fun fetchOpenLibraryByQuery(query: String): Pair<ScrapedStoreResult?, String?> {
        val url = "https://openlibrary.org/search.json?q=${HiddenWebScraper.encodeQuery(query)}&limit=3&fields=title,author_name,publisher,isbn,cover_i,subject"
        val body = httpGetHttps(url) ?: return null to null
        return try {
            val docs = JSONObject(body).optJSONArray("docs") ?: return null to null
            for (idx in 0 until docs.length()) {
                val doc = docs.optJSONObject(idx) ?: continue
                val title = doc.optString("title").trim().ifEmpty { null } ?: continue

                val authorsArray = doc.optJSONArray("author_name")
                val authors = buildList {
                    if (authorsArray != null) {
                        for (i in 0 until authorsArray.length()) {
                            val name = authorsArray.optString(i).trim()
                            if (name.isNotEmpty()) add(name)
                        }
                    }
                }.distinct()

                val publisher = doc.optJSONArray("publisher")?.optString(0)?.trim()?.ifEmpty { null }
                val coverId = doc.optLong("cover_i", -1L)
                val thumbnailUrl = if (coverId > 0L) {
                    "https://covers.openlibrary.org/b/id/$coverId-M.jpg"
                } else {
                    null
                }

                val subjectsArray = doc.optJSONArray("subject")
                val rawSubjects = buildList {
                    if (subjectsArray != null) {
                        for (i in 0 until subjectsArray.length()) {
                            val name = subjectsArray.optString(i).trim()
                            if (name.isNotEmpty()) add(name)
                            if (size >= 8) break
                        }
                    }
                }
                val autoTags = CategoryMapper.extractMainCategories(rawSubjects)

                var foundIsbn13: String? = null
                val isbns = doc.optJSONArray("isbn")
                if (isbns != null) {
                    for (j in 0 until isbns.length()) {
                        val candidate = isbns.optString(j)
                        if (IsbnValidator.isValidIsbn13(candidate)) {
                            foundIsbn13 = IsbnValidator.normalize(candidate)
                            break
                        }
                    }
                }

                return ScrapedStoreResult(
                    title = title,
                    authors = authors,
                    publisher = publisher,
                    thumbnailUrl = thumbnailUrl,
                    tags = autoTags
                ) to foundIsbn13
            }
            null to null
        } catch (_: JSONException) {
            null to null
        }
    }

    private fun fetchGoogleBooksMetadata(isbn: String): ScrapedStoreResult? {
        val url = "https://www.googleapis.com/books/v1/volumes?q=isbn:$isbn"
        val body = httpGetHttps(url) ?: return null
        return try {
            val root = JSONObject(body)
            val items = root.optJSONArray("items") ?: return null
            if (items.length() == 0) return null
            val volumeInfo = items.optJSONObject(0)?.optJSONObject("volumeInfo") ?: return null

            val title = volumeInfo.optString("title").trim().ifEmpty { null } ?: return null
            val authorsArray = volumeInfo.optJSONArray("authors")
            val authors = buildList {
                if (authorsArray != null) {
                    for (i in 0 until authorsArray.length()) {
                        val name = authorsArray.optString(i).trim()
                        if (name.isNotEmpty()) add(name)
                    }
                }
            }.distinct()

            val publisher = volumeInfo.optString("publisher").trim().ifEmpty { null }

            val imageLinks = volumeInfo.optJSONObject("imageLinks")
            val rawCover = imageLinks?.optString("thumbnail")?.trim()?.ifEmpty { null }
                ?: imageLinks?.optString("smallThumbnail")?.trim()?.ifEmpty { null }
            val thumbnailUrl = UrlSecurity.sanitizeHttpsUrl(rawCover)

            val categoriesArray = volumeInfo.optJSONArray("categories")
            val rawCategories = buildList {
                if (categoriesArray != null) {
                    for (i in 0 until categoriesArray.length()) {
                        val name = categoriesArray.optString(i).trim()
                        if (name.isNotEmpty()) add(name)
                    }
                }
            }
            val autoTags = CategoryMapper.extractMainCategories(rawCategories)

            ScrapedStoreResult(
                title = title,
                authors = authors,
                publisher = publisher,
                thumbnailUrl = thumbnailUrl,
                tags = autoTags
            )
        } catch (_: JSONException) {
            null
        }
    }

    private fun fetchOpenLibraryMetadata(isbn: String): ScrapedStoreResult? {
        val url = "https://openlibrary.org/api/books?bibkeys=ISBN:$isbn&format=json&jscmd=data"
        val body = httpGetHttps(url) ?: return null
        return try {
            val root = JSONObject(body)
            val entry = root.optJSONObject("ISBN:$isbn") ?: return null
            val title = entry.optString("title").trim().ifEmpty { null } ?: return null

            val authorsArray = entry.optJSONArray("authors")
            val authors = buildList {
                if (authorsArray != null) {
                    for (i in 0 until authorsArray.length()) {
                        val name = authorsArray.optJSONObject(i)?.optString("name")?.trim().orEmpty()
                        if (name.isNotEmpty()) add(name)
                    }
                }
            }.distinct()

            val publisher = entry.optJSONArray("publishers")
                ?.optJSONObject(0)
                ?.optString("name")
                ?.trim()
                ?.ifEmpty { null }

            val cover = entry.optJSONObject("cover")
            val rawCover = cover?.optString("medium")?.trim()?.ifEmpty { null }
                ?: cover?.optString("small")?.trim()?.ifEmpty { null }
            val thumbnailUrl = UrlSecurity.sanitizeHttpsUrl(rawCover)

            val subjectsArray = entry.optJSONArray("subjects")
            val rawSubjects = buildList {
                if (subjectsArray != null) {
                    for (i in 0 until subjectsArray.length()) {
                        val name = subjectsArray.optJSONObject(i)?.optString("name")?.trim().orEmpty()
                        if (name.isNotEmpty()) add(name)
                        if (size >= 8) break
                    }
                }
            }
            val autoTags = CategoryMapper.extractMainCategories(rawSubjects)

            ScrapedStoreResult(
                title = title,
                authors = authors,
                publisher = publisher,
                thumbnailUrl = thumbnailUrl,
                tags = autoTags
            )
        } catch (_: JSONException) {
            null
        }
    }

    private fun fetchOpenLibraryRecommendations(
        paramName: String,
        queryValue: String,
        reason: String,
        excludeTitle: String?,
        limit: Int
    ): List<RecommendedBook> {
        val cleanedQuery = queryValue.trim()
        if (cleanedQuery.isEmpty()) return emptyList()

        val encoded = HiddenWebScraper.encodeQuery(cleanedQuery)
        val url = "https://openlibrary.org/search.json?$paramName=$encoded&limit=${limit + 4}&fields=title,author_name"
        val body = httpGetHttps(url) ?: return emptyList()

        return try {
            val docs = JSONObject(body).optJSONArray("docs") ?: return emptyList()
            val excluded = excludeTitle?.trim()?.lowercase(trLocale).orEmpty()
            val seen = mutableSetOf<String>()
            buildList {
                for (i in 0 until docs.length()) {
                    val doc = docs.optJSONObject(i) ?: continue
                    val recTitle = doc.optString("title").trim()
                    if (recTitle.isEmpty()) continue
                    val norm = recTitle.lowercase(trLocale)
                    if (norm == excluded || !seen.add(norm)) continue

                    val recAuthor = doc.optJSONArray("author_name")
                        ?.optString(0)
                        ?.trim()
                        ?.ifEmpty { null }

                    val searchTerm = if (recAuthor != null) "$recTitle $recAuthor" else recTitle
                    add(
                        RecommendedBook(
                            title = recTitle,
                            author = recAuthor,
                            reason = reason,
                            url = "https://www.kitapyurdu.com/index.php?route=product/search&filter_name=${HiddenWebScraper.encodeQuery(searchTerm)}"
                        )
                    )
                    if (size >= limit) break
                }
            }
        } catch (_: JSONException) {
            emptyList()
        }
    }

    private fun httpGetHttps(rawUrl: String): String? {
        val safeUrl = UrlSecurity.sanitizeHttpsUrl(rawUrl) ?: return null
        val connection = (URL(safeUrl).openConnection() as? HttpsURLConnection) ?: return null
        return try {
            connection.requestMethod = "GET"
            connection.connectTimeout = API_TIMEOUT_MS
            connection.readTimeout = API_TIMEOUT_MS
            connection.instanceFollowRedirects = true
            connection.setRequestProperty("User-Agent", "KitapFiyatApp/1.0 (Android)")

            if (connection.responseCode != HttpURLConnection.HTTP_OK) return null

            connection.inputStream.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(4_096)
                var totalBytes = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    totalBytes += read
                    if (totalBytes > MAX_API_BYTES) return null
                    output.write(buffer, 0, read)
                }
                output.toString(Charsets.UTF_8.name())
            }
        } catch (_: IOException) {
            null
        } finally {
            connection.disconnect()
        }
    }
}
