package com.example.kitapfiyat.data

import android.content.Context
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object XlsxExporter {
    private val columns = listOf("A", "B", "C")
    private val defaultHeaders = listOf("Kitap Adı", "Yayınevi", "Yazar")
    private val formulaTriggerChars = charArrayOf('=', '+', '-', '@', '\t', '\r')

    fun exportBooksToXlsx(
        context: Context,
        uri: Uri,
        books: List<BookInfo>,
        headers: List<String> = defaultHeaders
    ): Boolean {
        return try {
            val bytes = exportBooksToXlsxBytes(books, headers)
            context.contentResolver.openOutputStream(uri)?.use { outputStream ->
                outputStream.write(bytes)
                outputStream.flush()
            } != null
        } catch (_: IOException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    fun exportBooksToXlsxBytes(
        books: List<BookInfo>,
        headers: List<String> = defaultHeaders
    ): ByteArray {
        val safeHeaders = if (headers.size == 3) headers else defaultHeaders
        val buffer = ByteArrayOutputStream()
        ZipOutputStream(buffer).use { zip ->
            writeZipEntry(zip, "[Content_Types].xml", buildContentTypesXml())
            writeZipEntry(zip, "_rels/.rels", buildRootRelsXml())
            writeZipEntry(zip, "xl/workbook.xml", buildWorkbookXml())
            writeZipEntry(zip, "xl/_rels/workbook.xml.rels", buildWorkbookRelsXml())
            writeZipEntry(zip, "xl/worksheets/sheet1.xml", buildWorksheetXml(books, safeHeaders))
        }
        return buffer.toByteArray()
    }

    fun sanitizeSpreadsheetCell(raw: String): String {
        val stripped = buildString(raw.length) {
            for (ch in raw) {
                val code = ch.code
                when {
                    ch == '\r' || ch == '\n' -> append(' ')
                    code < 0x20 && ch != '\t' -> Unit
                    code == 0xFFFE || code == 0xFFFF -> Unit
                    else -> append(ch)
                }
            }
        }
        val startsWithFormulaTrigger = stripped.isNotEmpty() && stripped[0] in formulaTriggerChars
        val cleaned = stripped.trim()
        if (cleaned.isEmpty()) return ""
        return if (startsWithFormulaTrigger || cleaned[0] in formulaTriggerChars) {
            "'$cleaned"
        } else {
            cleaned
        }
    }

    private fun escapeXml(text: String): String {
        return buildString(text.length) {
            for (ch in text) {
                when (ch) {
                    '&' -> append("&amp;")
                    '<' -> append("&lt;")
                    '>' -> append("&gt;")
                    '"' -> append("&quot;")
                    '\'' -> append("&apos;")
                    else -> append(ch)
                }
            }
        }
    }

    private fun writeZipEntry(zip: ZipOutputStream, entryName: String, content: String) {
        zip.putNextEntry(ZipEntry(entryName))
        zip.write(content.toByteArray(StandardCharsets.UTF_8))
        zip.closeEntry()
    }

    private fun buildContentTypesXml(): String = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
            <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
            <Default Extension="xml" ContentType="application/xml"/>
            <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
            <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
        </Types>
    """.trimIndent()

    private fun buildRootRelsXml(): String = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
            <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
        </Relationships>
    """.trimIndent()

    private fun buildWorkbookXml(): String = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
            <sheets>
                <sheet name="Kitaplarim" sheetId="1" r:id="rId1"/>
            </sheets>
        </workbook>
    """.trimIndent()

    private fun buildWorkbookRelsXml(): String = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
            <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
        </Relationships>
    """.trimIndent()

    private fun buildWorksheetXml(books: List<BookInfo>, headers: List<String>): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
        append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">")
        append("<sheetData>")
        appendRow(1, headers.map { sanitizeSpreadsheetCell(it) })
        books.forEachIndexed { index, book ->
            appendRow(
                index + 2,
                listOf(
                    sanitizeSpreadsheetCell(book.title),
                    sanitizeSpreadsheetCell(book.publisher.orEmpty()),
                    sanitizeSpreadsheetCell(book.authors.joinToString(", "))
                )
            )
        }
        append("</sheetData>")
        append("</worksheet>")
    }

    private fun StringBuilder.appendRow(rowNumber: Int, values: List<String>) {
        append("<row r=\"").append(rowNumber).append("\">")
        values.forEachIndexed { colIndex, value ->
            val cellRef = "${columns[colIndex]}$rowNumber"
            append("<c r=\"").append(cellRef).append("\" t=\"inlineStr\"><is><t xml:space=\"preserve\">")
            append(escapeXml(value))
            append("</t></is></c>")
        }
        append("</row>")
    }
}
