package com.example.kitapfiyat

import com.example.kitapfiyat.data.BookInfo
import com.example.kitapfiyat.data.BookStatus
import com.example.kitapfiyat.data.BookStorage
import com.example.kitapfiyat.data.PriceOffer
import com.example.kitapfiyat.data.computeLibraryStats
import org.junit.Assert.assertEquals
import org.junit.Test

class BookMetadataMergeTest {
    @Test
    fun mergeBookMetadata_preservesExistingAuthorAndPublisherWhenIncomingEmpty() {
        val existing = BookInfo(
            isbn = "9789750719387",
            title = "Kürk Mantolu Madonna",
            authors = listOf("Sabahattin Ali"),
            publisher = "Yapı Kredi Yayınları",
            thumbnailUrl = "https://example.com/cover.jpg",
            offers = listOf(PriceOffer("Kitapyurdu", "Sıfır", 85.0, "TRY", "https://www.kitapyurdu.com/x")),
            tags = listOf("İnceleme")
        )
        val incoming = BookInfo(
            isbn = "9789750719387",
            title = "Kürk Mantolu Madonna",
            authors = emptyList(),
            publisher = null,
            thumbnailUrl = null,
            offers = listOf(PriceOffer("BKM Kitap", "Sıfır", 79.0, "TRY", "https://www.bkmkitap.com/x")),
            tags = listOf("inceleme", "Roman")
        )

        val merged = BookStorage.mergeBookMetadata(existing, incoming)
        assertEquals(listOf("Sabahattin Ali"), merged.authors)
        assertEquals("Yapı Kredi Yayınları", merged.publisher)
        assertEquals("https://example.com/cover.jpg", merged.thumbnailUrl)
        assertEquals(79.0, merged.offers.first().price, 0.001)
        assertEquals(listOf("İnceleme", "Roman"), merged.tags)
    }

    @Test
    fun computeLibraryStats_calculatesTotalsAndTops() {
        val books = listOf(
            BookInfo(
                isbn = "9789750719387",
                title = "Kitap 1",
                authors = listOf("Yazar A"),
                publisher = "Yayınevi X",
                thumbnailUrl = null,
                offers = listOf(
                    PriceOffer("S1", "Sıfır", 100.0, "TRY", "https://www.kitapyurdu.com/1"),
                    PriceOffer("S2", "Sıfır", 80.0, "TRY", "https://www.bkmkitap.com/1")
                )
            ),
            BookInfo(
                isbn = "9789750719388",
                title = "Kitap 2",
                authors = listOf("Yazar A"),
                publisher = "Yayınevi X",
                thumbnailUrl = null,
                offers = listOf(PriceOffer("S1", "Sıfır", 50.0, "TRY", "https://www.kitapyurdu.com/2"))
            ),
            BookInfo(
                isbn = "9789750719389",
                title = "Kitap 3",
                authors = emptyList(),
                publisher = null,
                thumbnailUrl = null,
                offers = emptyList()
            )
        )

        val stats = computeLibraryStats(books)
        assertEquals(3, stats.totalBooks)
        assertEquals(2, stats.pricedBooksCount)
        assertEquals(130.0, stats.estimatedTotalMinPrice, 0.001)
        assertEquals("Yayınevi X" to 2, stats.topPublisher)
        assertEquals("Yazar A" to 2, stats.topAuthor)
        assertEquals(1, stats.missingMetadataCount)
    }

    @Test
    fun bookStatus_updateAndUpsertPreserveToBuyAndSearchIds() {
        val searchBook = BookInfo(
            isbn = "SEARCH-1a2b3c",
            title = "Satın Alınacak Kitap",
            authors = listOf("Örnek Yazar"),
            publisher = "Örnek Yayınevi",
            thumbnailUrl = null,
            offers = emptyList(),
            status = BookStatus.TO_BUY
        )
        val merged = BookStorage.mergeBookMetadata(searchBook, searchBook.copy(status = BookStatus.IN_LIBRARY))
        assertEquals(BookStatus.TO_BUY, merged.status)

        val upserted = BookStorage.upsertBook(listOf(searchBook), searchBook.copy(title = "Güncel Ad"))
        assertEquals("SEARCH-1a2b3c", upserted.first().isbn)
        assertEquals(BookStatus.TO_BUY, upserted.first().status)

        val moved = BookStorage.updateBookStatus(upserted, "SEARCH-1a2b3c", BookStatus.IN_LIBRARY)
        assertEquals(BookStatus.IN_LIBRARY, moved.first().status)
    }
}
