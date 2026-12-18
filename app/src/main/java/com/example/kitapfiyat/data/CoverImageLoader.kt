package com.example.kitapfiyat.data

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CancellationException
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import javax.net.ssl.HttpsURLConnection

private const val COVER_TIMEOUT_MS = 8_000
private const val MAX_COVER_BYTES = 2 * 1024 * 1024
private const val MAX_CACHED_COVERS = 40

object CoverImageLoader {
    private val cache = LruCache<String, ImageBitmap>(MAX_CACHED_COVERS)

    fun loadCoverBitmap(
        rawUrl: String,
        targetWidthPx: Int = 320,
        targetHeightPx: Int = 480
    ): ImageBitmap? {
        val safeUrl = UrlSecurity.sanitizeHttpsUrl(rawUrl) ?: return null
        cache.get(safeUrl)?.let { return it }

        val connection = (URL(safeUrl).openConnection() as? HttpsURLConnection) ?: return null
        return try {
            connection.requestMethod = "GET"
            connection.connectTimeout = COVER_TIMEOUT_MS
            connection.readTimeout = COVER_TIMEOUT_MS
            connection.instanceFollowRedirects = true
            connection.setRequestProperty("User-Agent", "KitapFiyatApp/1.0 (Android)")

            if (connection.responseCode != HttpURLConnection.HTTP_OK) return null
            val contentType = (connection.contentType ?: "").lowercase(Locale.ROOT)
            if (!contentType.startsWith("image/")) return null

            val bytes = connection.inputStream.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(4_096)
                var totalBytes = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    totalBytes += read
                    if (totalBytes > MAX_COVER_BYTES) return null
                    output.write(buffer, 0, read)
                }
                output.toByteArray()
            }

            val decoded = decodeSampledBitmap(bytes, targetWidthPx, targetHeightPx)?.asImageBitmap()
            if (decoded != null) {
                cache.put(safeUrl, decoded)
            }
            decoded
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            null
        } finally {
            connection.disconnect()
        }
    }

    private fun decodeSampledBitmap(
        bytes: ByteArray,
        reqWidth: Int,
        reqHeight: Int
    ): android.graphics.Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(bounds, reqWidth, reqHeight)
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOptions)
    }

    private fun calculateInSampleSize(
        options: BitmapFactory.Options,
        reqWidth: Int,
        reqHeight: Int
    ): Int {
        val height = options.outHeight
        val width = options.outWidth
        var inSampleSize = 1
        if (height > reqHeight || width > reqWidth) {
            val halfHeight = height / 2
            val halfWidth = width / 2
            while (halfHeight / inSampleSize >= reqHeight && halfWidth / inSampleSize >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return inSampleSize
    }
}
