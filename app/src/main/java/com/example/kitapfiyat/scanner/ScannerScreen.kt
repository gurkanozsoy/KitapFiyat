package com.example.kitapfiyat.scanner

import android.Manifest
import android.content.pm.PackageManager
import android.util.Log
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.kitapfiyat.data.IsbnValidator
import java.util.concurrent.Executors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScannerScreen(
    isBatchMode: Boolean,
    onToggleBatchMode: () -> Unit,
    batchScannedCount: Int,
    lastScannedIsbn: String?,
    onIsbnDetected: (String) -> Unit,
    onManualIsbnSubmit: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        )
    }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var isManualDialogOpen by remember { mutableStateOf(false) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var hasFlashUnit by remember { mutableStateOf(false) }
    var isTorchEnabled by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    if (isManualDialogOpen) {
        ManualIsbnDialog(
            onSubmit = { isbn ->
                isManualDialogOpen = false
                onManualIsbnSubmit(isbn)
            },
            onDismiss = { isManualDialogOpen = false }
        )
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (hasCameraPermission) {
            CameraPreview(
                onIsbnDetected = onIsbnDetected,
                onCameraReady = { camera ->
                    boundCamera = camera
                    val flashAvailable = camera.cameraInfo.hasFlashUnit()
                    hasFlashUnit = flashAvailable
                    if (!flashAvailable) {
                        isTorchEnabled = false
                    }
                },
                onError = { error ->
                    Log.e("ScannerScreen", "Kamera hatası", error)
                    cameraError = "Kamera başlatılamadı. Kamera iznini ve cihazınızı kontrol edin."
                }
            )

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(12.dp)
            ) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    if (hasFlashUnit) {
                        FilterChip(
                            selected = isTorchEnabled,
                            onClick = {
                                val next = !isTorchEnabled
                                isTorchEnabled = next
                                boundCamera?.cameraControl?.enableTorch(next)
                            },
                            label = { Text(text = if (isTorchEnabled) "Flaş Açık" else "Flaş") }
                        )
                    }
                    FilterChip(
                        selected = isBatchMode,
                        onClick = onToggleBatchMode,
                        label = { Text(text = "Seri Tarama") }
                    )
                    TextButton(onClick = { isManualDialogOpen = true }) {
                        Text(text = "Elle ISBN")
                    }
                    TextButton(onClick = onClose) {
                        Text(text = if (isBatchMode && batchScannedCount > 0) "Bitir" else "Kapat")
                    }
                }
            }

            cameraError?.let { message ->
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Text(
                        text = message,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            if (isBatchMode) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Seri tarama aktif • $batchScannedCount kitap kuyruğa alındı",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            lastScannedIsbn?.let { isbn ->
                                Text(
                                    text = "Son okunan: $isbn",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                        TextButton(onClick = onClose) {
                            Text(text = "Bitir")
                        }
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Kitap barkodlarını okutmak için kamera izni gerekiyor.",
                    style = MaterialTheme.typography.bodyLarge
                )
                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }
                ) {
                    Text(text = "Kamera İzni Ver")
                }
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(onClick = { isManualDialogOpen = true }) {
                    Text(text = "Elle ISBN Gir")
                }
                Spacer(modifier = Modifier.height(8.dp))
                TextButton(onClick = onClose) {
                    Text(text = "Kapat")
                }
            }
        }
    }
}

@Composable
private fun ManualIsbnDialog(
    onSubmit: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var rawInput by remember { mutableStateOf("") }
    val normalized = IsbnValidator.normalize(rawInput)
    val isValid = IsbnValidator.isValidIsbn13(normalized)
    val showChecksumError = normalized.length == 13 && !isValid

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Elle ISBN-13 Gir") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Kitabın arkasındaki 13 haneli ISBN numarasını (978 veya 979 ile başlayan) yazın.",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = rawInput,
                    onValueChange = { input ->
                        val filtered = input.filter { it.isDigit() || it == '-' || it == ' ' }
                        if (IsbnValidator.normalize(filtered).length <= 13) {
                            rawInput = filtered
                        }
                    },
                    label = { Text(text = "ISBN-13") },
                    placeholder = { Text(text = "9789750719387") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = showChecksumError,
                    supportingText = {
                        when {
                            showChecksumError -> Text(text = "Geçersiz ISBN-13 kontrol basamağı.")
                            normalized.isNotEmpty() -> Text(text = "${normalized.length} / 13 rakam")
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(normalized) },
                enabled = isValid
            ) {
                Text(text = "Sorgula")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "İptal")
            }
        }
    )
}

@Composable
private fun CameraPreview(
    onIsbnDetected: (String) -> Unit,
    onCameraReady: (Camera) -> Unit,
    onError: (Exception) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnIsbnDetected by rememberUpdatedState(onIsbnDetected)
    val currentOnCameraReady by rememberUpdatedState(onCameraReady)
    val currentOnError by rememberUpdatedState(onError)

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    DisposableEffect(lifecycleOwner) {
        val cameraExecutor = Executors.newSingleThreadExecutor()
        val analyzer = IsbnBarcodeAnalyzer(
            onIsbnDetected = { isbn -> currentOnIsbnDetected(isbn) },
            onError = { error -> currentOnError(error) }
        )

        // Düşük donanımlı cihazlarda 4K/12MP kare yerine 720p analiz edilerek RAM ve işlemci korunur.
        val resolutionSelector = ResolutionSelector.Builder()
            .setResolutionStrategy(
                ResolutionStrategy(
                    Size(1280, 720),
                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                )
            )
            .build()

        val imageAnalysis = ImageAnalysis.Builder()
            .setResolutionSelector(resolutionSelector)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
            .also { analysis ->
                analysis.setAnalyzer(cameraExecutor, analyzer)
            }

        val preview = Preview.Builder()
            .build()
            .also { it.surfaceProvider = previewView.surfaceProvider }

        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        var cameraProvider: ProcessCameraProvider? = null
        var activeCamera: Camera? = null
        var isDisposed = false

        cameraProviderFuture.addListener(
            {
                if (isDisposed) return@addListener
                try {
                    val provider = cameraProviderFuture.get()
                    cameraProvider = provider
                    provider.unbindAll()
                    val camera = provider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        imageAnalysis
                    )
                    activeCamera = camera
                    currentOnCameraReady(camera)
                } catch (e: Exception) {
                    currentOnError(e)
                }
            },
            ContextCompat.getMainExecutor(context)
        )

        onDispose {
            isDisposed = true
            activeCamera?.cameraControl?.enableTorch(false)
            imageAnalysis.clearAnalyzer()
            cameraProvider?.unbindAll()
            analyzer.close()
            cameraExecutor.shutdown()
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = Modifier.fillMaxSize()
    )
}
