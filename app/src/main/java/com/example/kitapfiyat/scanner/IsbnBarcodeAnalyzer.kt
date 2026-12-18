package com.example.kitapfiyat.scanner

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.example.kitapfiyat.data.IsbnValidator
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.io.Closeable
import java.util.concurrent.atomic.AtomicBoolean

class IsbnBarcodeAnalyzer(
    private val cooldownMs: Long = 2_000L,
    private val onIsbnDetected: (String) -> Unit,
    private val onError: (Exception) -> Unit
) : ImageAnalysis.Analyzer, Closeable {

    private val scanner = BarcodeScanning.getClient(
        BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_EAN_13)
            .build()
    )

    private val isProcessing = AtomicBoolean(false)
    private var lastIsbn: String? = null
    private var lastScanElapsedMs: Long = 0L

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(imageProxy: ImageProxy) {
        val mediaImage = imageProxy.image
        if (mediaImage == null || !isProcessing.compareAndSet(false, true)) {
            imageProxy.close()
            return
        }

        val inputImage = InputImage.fromMediaImage(
            mediaImage,
            imageProxy.imageInfo.rotationDegrees
        )

        scanner.process(inputImage)
            .addOnSuccessListener { barcodes ->
                val validIsbn = barcodes
                    .asSequence()
                    .mapNotNull { it.rawValue }
                    .firstOrNull { isValidIsbn13(it) }

                if (validIsbn != null && shouldEmit(validIsbn)) {
                    onIsbnDetected(validIsbn)
                }
            }
            .addOnFailureListener { exception ->
                onError(exception)
            }
            .addOnCompleteListener {
                isProcessing.set(false)
                // Kapatılmazsa CameraX yeni kare göndermez ve kamera donar.
                imageProxy.close()
            }
    }

    private fun shouldEmit(isbn: String): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (isbn == lastIsbn && (now - lastScanElapsedMs) < cooldownMs) {
            return false
        }
        lastIsbn = isbn
        lastScanElapsedMs = now
        return true
    }

    override fun close() {
        scanner.close()
    }

    companion object {
        fun isValidIsbn13(code: String): Boolean {
            return IsbnValidator.isValidIsbn13(code)
        }
    }
}