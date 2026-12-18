package com.example.kitapfiyat

import com.example.kitapfiyat.data.BookInfo
import com.example.kitapfiyat.data.XlsxExporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipInputStream

class XlsxExporterTest {
    @Test
    fun exportBooksToXlsxBytes_containsRequiredEntriesAndMetadata() {
        val books = listOf(
            BookInfo(
                isbn = "9789750719387",
                title = "Kürk Mantolu Madonna",
                authors = listOf("Sabahattin Ali"),
                publisher = "Yapı Kredi Yayınları",
                thumbnailUrl = null,
                offers = emptyList()
            )
        )

        val bytes = XlsxExporter.exportBooksToXlsxBytes(books)
        val entries = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entries[entry.name] = String(zip.readBytes(), StandardCharsets.UTF_8)
            }
        }

        assertTrue(entries.containsKey("[Content_Types].xml"))
        assertTrue(entries.containsKey("_rels/.rels"))
        assertTrue(entries.containsKey("xl/workbook.xml"))
        assertTrue(entries.containsKey("xl/_rels/workbook.xml.rels"))
        assertTrue(entries.containsKey("xl/worksheets/sheet1.xml"))

        val sheetXml = entries.getValue("xl/worksheets/sheet1.xml")
        assertTrue(sheetXml.contains("Kitap Adı"))
        assertTrue(sheetXml.contains("Yayınevi"))
        assertTrue(sheetXml.contains("Yazar"))
        assertTrue(sheetXml.contains("Kürk Mantolu Madonna"))
        assertTrue(sheetXml.contains("Yapı Kredi Yayınları"))
        assertTrue(sheetXml.contains("Sabahattin Ali"))
    }

    @Test
    fun sanitizeSpreadsheetCell_neutralizesFormulaInjectionAndControlChars() {
        assertEquals("'=CMD()", XlsxExporter.sanitizeSpreadsheetCell("=CMD()"))
        assertEquals("'+1+1", XlsxExporter.sanitizeSpreadsheetCell("+1+1"))
        assertEquals("'-2", XlsxExporter.sanitizeSpreadsheetCell("-2"))
        assertEquals("'@SUM(A1)", XlsxExporter.sanitizeSpreadsheetCell("@SUM(A1)"))
        assertEquals("'=1", XlsxExporter.sanitizeSpreadsheetCell("\t=1"))

        val withIllegalControl = XlsxExporter.sanitizeSpreadsheetCell("Kitap\u0000\u000BAdı & <Test>")
        assertFalse(withIllegalControl.contains('\u0000'))
        assertFalse(withIllegalControl.contains('\u000B'))
        assertEquals("KitapAdı & <Test>", withIllegalControl)

        val xmlBytes = XlsxExporter.exportBooksToXlsxBytes(
            listOf(
                BookInfo(
                    isbn = "9789750719387",
                    title = "A & B <C>",
                    authors = listOf("=Yazar"),
                    publisher = "Yayın\u0000Evi",
                    thumbnailUrl = null,
                    offers = emptyList()
                )
            )
        )
        var sheetXml = ""
        ZipInputStream(ByteArrayInputStream(xmlBytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.name == "xl/worksheets/sheet1.xml") {
                    sheetXml = String(zip.readBytes(), StandardCharsets.UTF_8)
                    break
                }
            }
        }
        assertTrue(sheetXml.contains("A &amp; B &lt;C&gt;"))
        assertTrue(sheetXml.contains("&apos;=Yazar"))
        assertTrue(sheetXml.contains("YayınEvi"))
    }
}
