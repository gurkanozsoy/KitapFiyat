package com.example.kitapfiyat

import com.example.kitapfiyat.data.CategoryMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoryMapperTest {
    @Test
    fun extractMainCategories_extractsTurkishStoreBreadcrumbMainCategory() {
        val result = CategoryMapper.extractMainCategories(
            listOf("Anasayfa > Kitap > Tarih > Osmanlı Tarihi")
        )
        assertEquals(listOf("Tarih"), result)
    }

    @Test
    fun extractMainCategories_mapsEnglishApiCategoriesAndEnforcesMaxTwo() {
        val result = CategoryMapper.extractMainCategories(
            listOf(
                "History / Europe / General",
                "Biography & Autobiography",
                "Political Science"
            )
        )
        assertEquals(listOf("Tarih", "Biyografi"), result)
    }

    @Test
    fun extractMainCategories_deduplicatesWithTurkishLocaleAndFiltersNoise() {
        val result = CategoryMapper.extractMainCategories(
            listOf(
                "TARİH",
                "Tarih",
                "History",
                "Anasayfa > Tüm Kitaplar > Kitap"
            )
        )
        assertEquals(listOf("Tarih"), result)

        val onlyNoise = CategoryMapper.extractMainCategories(
            listOf("Anasayfa > Tüm Kitaplar > Kitap")
        )
        assertTrue(onlyNoise.isEmpty())
    }
}
