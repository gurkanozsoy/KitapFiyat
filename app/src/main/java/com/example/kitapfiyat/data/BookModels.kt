package com.example.kitapfiyat.data

data class PriceOffer(
    val store: String,
    val condition: String,
    val price: Double,
    val currency: String,
    val url: String
)

data class RecommendedBook(
    val title: String,
    val author: String?,
    val reason: String,
    val url: String
)

enum class BookStatus(val label: String) {
    IN_LIBRARY("Kütüphanede"),
    TO_BUY("Satın Al")
}

data class BookInfo(
    val isbn: String,
    val title: String,
    val authors: List<String>,
    val publisher: String?,
    val thumbnailUrl: String?,
    val offers: List<PriceOffer>,
    val recommendations: List<RecommendedBook> = emptyList(),
    val tags: List<String> = emptyList(),
    val status: BookStatus = BookStatus.IN_LIBRARY
)

sealed interface BookLookupResult {
    data class Success(val book: BookInfo) : BookLookupResult
    data object NotFound : BookLookupResult
    data class Error(val message: String) : BookLookupResult
}

enum class BookSortOrder(val label: String) {
    RECENT("Son eklenen"),
    PRICE_ASC("En ucuz"),
    PRICE_DESC("En pahalı")
}

data class LibraryStats(
    val totalBooks: Int,
    val pricedBooksCount: Int,
    val estimatedTotalMinPrice: Double,
    val topPublisher: Pair<String, Int>?,
    val topAuthor: Pair<String, Int>?,
    val missingMetadataCount: Int
)

fun computeLibraryStats(books: List<BookInfo>): LibraryStats {
    if (books.isEmpty()) {
        return LibraryStats(
            totalBooks = 0,
            pricedBooksCount = 0,
            estimatedTotalMinPrice = 0.0,
            topPublisher = null,
            topAuthor = null,
            missingMetadataCount = 0
        )
    }

    var pricedCount = 0
    var totalMinPrice = 0.0
    var missingMeta = 0
    val publisherCounts = mutableMapOf<String, Int>()
    val authorCounts = mutableMapOf<String, Int>()

    books.forEach { book ->
        val minPrice = book.offers.minOfOrNull { it.price }
        if (minPrice != null) {
            pricedCount += 1
            totalMinPrice += minPrice
        }
        val pub = book.publisher?.trim().orEmpty()
        if (pub.isEmpty() || book.authors.isEmpty()) {
            missingMeta += 1
        }
        if (pub.isNotEmpty()) {
            publisherCounts[pub] = (publisherCounts[pub] ?: 0) + 1
        }
        book.authors.forEach { rawAuthor ->
            val author = rawAuthor.trim()
            if (author.isNotEmpty()) {
                authorCounts[author] = (authorCounts[author] ?: 0) + 1
            }
        }
    }

    val topPublisher = publisherCounts.maxByOrNull { it.value }?.toPair()
    val topAuthor = authorCounts.maxByOrNull { it.value }?.toPair()

    return LibraryStats(
        totalBooks = books.size,
        pricedBooksCount = pricedCount,
        estimatedTotalMinPrice = totalMinPrice,
        topPublisher = topPublisher,
        topAuthor = topAuthor,
        missingMetadataCount = missingMeta
    )
}
