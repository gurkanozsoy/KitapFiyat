package com.example.kitapfiyat

import com.example.kitapfiyat.data.UrlSecurity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlSecurityTest {
    @Test
    fun sanitizeHttpsUrl_upgradesHttpAndRejectsDangerousSchemes() {
        assertEquals("https://www.kitapyurdu.com/kitap/1", UrlSecurity.sanitizeHttpsUrl("https://www.kitapyurdu.com/kitap/1"))
        assertEquals("https://www.kitapyurdu.com/kitap/1", UrlSecurity.sanitizeHttpsUrl("http://www.kitapyurdu.com/kitap/1"))

        assertTrue(UrlSecurity.isValidHttpsUrl("https://www.dr.com.tr/kitap"))
        assertFalse(UrlSecurity.isValidHttpsUrl("javascript:alert(1)"))
        assertFalse(UrlSecurity.isValidHttpsUrl("file:///etc/passwd"))
        assertFalse(UrlSecurity.isValidHttpsUrl("intent://scan/#Intent;end"))
        assertFalse(UrlSecurity.isValidHttpsUrl("https:///no-host"))
        assertNull(UrlSecurity.sanitizeHttpsUrl(""))
        assertNull(UrlSecurity.sanitizeHttpsUrl(null))
    }
}
