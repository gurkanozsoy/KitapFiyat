package com.example.kitapfiyat

import com.example.kitapfiyat.data.IsbnValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IsbnValidatorTest {
    @Test
    fun isValidIsbn13_validatesPrefixesChecksumsAndHyphens() {
        assertTrue(IsbnValidator.isValidIsbn13("9789750719387"))
        assertTrue(IsbnValidator.isValidIsbn13("978-975-07-1938-7"))
        assertTrue(IsbnValidator.isValidIsbn13("9791090636071"))

        assertFalse(IsbnValidator.isValidIsbn13("9789750719388")) // wrong checksum
        assertFalse(IsbnValidator.isValidIsbn13("9779750719387")) // invalid prefix
        assertFalse(IsbnValidator.isValidIsbn13("978975071938"))  // 12 digits
        assertFalse(IsbnValidator.isValidIsbn13(""))
    }

    @Test
    fun normalize_stripsNonDigits() {
        assertEquals("9789750719387", IsbnValidator.normalize("978-975 071938-7"))
    }
}
