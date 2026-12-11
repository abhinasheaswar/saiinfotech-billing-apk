package com.example.myapplication.ui.screens.product

import android.Manifest
import android.media.AudioManager
import android.media.ToneGenerator
import android.util.Log
import android.view.ViewGroup
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.myapplication.ui.theme.SaiOrange
import com.example.myapplication.ui.theme.SaiOrangeContainer
import com.example.myapplication.ui.theme.SaiPrimaryBlue
import com.example.myapplication.ui.theme.StockLowRed
import com.example.myapplication.ui.theme.StockNormalGreen
import com.example.myapplication.ui.viewmodel.BarcodeCartResult
import com.example.myapplication.ui.viewmodel.InvoiceViewModel
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.OptIn

private enum class ScannerActionMode {
    ADD_TO_CART,
    FIND_PRODUCT
}

@OptIn(ExperimentalPermissionsApi::class, ExperimentalMaterial3Api::class)
@ExperimentalGetImage
@Composable
fun BarcodeScannerScreen(
    onBarcodeScanned: (String) -> Unit,
    onNavigateBack: () -> Unit,
    invoiceViewModel: InvoiceViewModel? = null,
    enableCartMode: Boolean = false,
    onOpenCart: () -> Unit = {},
    onProceedToBill: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val cameraPermissionState = rememberPermissionState(permission = Manifest.permission.CAMERA)
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var manualBarcode by remember { mutableStateOf("") }
    var actionMode by remember(enableCartMode) {
        mutableStateOf(if (enableCartMode) ScannerActionMode.ADD_TO_CART else ScannerActionMode.FIND_PRODUCT)
    }
    var lastScanResult by remember { mutableStateOf<BarcodeCartResult?>(null) }

    val cartItems = invoiceViewModel?.cartItems?.collectAsState()?.value.orEmpty()
    val draftHeader = invoiceViewModel?.draftHeader?.collectAsState()?.value
    val isGstBill = draftHeader?.isGstBill ?: true

    val totalUnits = remember(cartItems) { cartItems.sumOf { it.quantity } }
    val cartTotal = remember(cartItems, isGstBill) {
        cartItems.sumOf { if (isGstBill) it.lineTotal() else it.taxableAmount }
    }

    // Auto-clear feedback banner after a few seconds
    LaunchedEffect(lastScanResult) {
        if (lastScanResult != null) {
            delay(3_200L)
            lastScanResult = null
        }
    }

    fun playScanBeep(success: Boolean) {
        runCatching {
            val tone = ToneGenerator(AudioManager.STREAM_MUSIC, 70)
            tone.startTone(
                if (success) ToneGenerator.TONE_PROP_BEEP else ToneGenerator.TONE_PROP_NACK,
                140
            )
            scope.launch {
                delay(250L)
                runCatching { tone.release() }
            }
        }
    }

    fun handleDetectedCode(rawCode: String) {
        val clean = rawCode.trim()
        if (clean.isBlank()) return

        if (enableCartMode && actionMode == ScannerActionMode.ADD_TO_CART && invoiceViewModel != null) {
            scope.launch {
                val result = invoiceViewModel.addProductByBarcodeToCart(clean)
                lastScanResult = result
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                playScanBeep(result is BarcodeCartResult.Added)
            }
        } else {
            onBarcodeScanned(clean)
        }
    }

    val isContinuousCartScan = enableCartMode && actionMode == ScannerActionMode.ADD_TO_CART && invoiceViewModel != null

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = if (isContinuousCartScan) "Scan to Billing Cart" else "Scan Barcode",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 19.sp
                        )
                        if (enableCartMode) {
                            Text(
                                text = if (isContinuousCartScan) {
                                    "Scan multiple items continuously into bill cart"
                                } else {
                                    "Scan barcode to search product in inventory"
                                },
                                color = SaiOrangeContainer,
                                fontSize = 11.sp
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White
                        )
                    }
                },
                actions = {
                    if (enableCartMode && invoiceViewModel != null) {
                        TextButton(onClick = onOpenCart) {
                            Icon(
                                imageVector = Icons.Default.ShoppingCart,
                                contentDescription = "Open Cart",
                                tint = SaiOrange,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Cart (${cartItems.size})",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = SaiPrimaryBlue
                )
            )
        },
        bottomBar = {
            if (enableCartMode && invoiceViewModel != null && cartItems.isNotEmpty()) {
                Surface(
                    shadowElevation = 10.dp,
                    color = Color.White
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${cartItems.size} item(s) • Qty ${formatScannerQty(totalUnits)}",
                                fontSize = 12.sp,
                                color = Color.DarkGray,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "₹${String.format(Locale.US, "%.2f", cartTotal)}",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = SaiPrimaryBlue
                            )
                        }
                        OutlinedButton(
                            onClick = onOpenCart,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ShoppingCart,
                                contentDescription = null,
                                tint = SaiPrimaryBlue,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Cart", color = SaiPrimaryBlue, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                        Button(
                            onClick = onProceedToBill,
                            colors = ButtonDefaults.buttonColors(containerColor = SaiOrange),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Text("Bill Now", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        },
        modifier = modifier
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (enableCartMode && invoiceViewModel != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SaiPrimaryBlue)
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = actionMode == ScannerActionMode.ADD_TO_CART,
                        onClick = { actionMode = ScannerActionMode.ADD_TO_CART },
                        leadingIcon = {
                            Icon(Icons.Default.ShoppingCart, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text("Add to Bill Cart") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SaiOrange,
                            selectedLabelColor = Color.White,
                            selectedLeadingIconColor = Color.White,
                            containerColor = Color.White.copy(alpha = 0.14f),
                            labelColor = Color.White,
                            iconColor = Color.White
                        )
                    )
                    FilterChip(
                        selected = actionMode == ScannerActionMode.FIND_PRODUCT,
                        onClick = { actionMode = ScannerActionMode.FIND_PRODUCT },
                        leadingIcon = {
                            Icon(Icons.Default.Inventory2, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text("Find in Inventory") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SaiOrange,
                            selectedLabelColor = Color.White,
                            selectedLeadingIconColor = Color.White,
                            containerColor = Color.White.copy(alpha = 0.14f),
                            labelColor = Color.White,
                            iconColor = Color.White
                        )
                    )
                }
            }

            if (cameraPermissionState.status.isGranted) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    CameraXScannerView(
                        continuousMode = isContinuousCartScan,
                        onBarcodeDetected = { scannedCode ->
                            handleDetectedCode(scannedCode)
                        }
                    )

                    // Target scanning reticle frame
                    Box(
                        modifier = Modifier
                            .size(250.dp)
                            .align(Alignment.Center)
                            .border(3.dp, SaiOrange, RoundedCornerShape(16.dp))
                    )

                    // Live scan feedback pill (Added to cart / Not found)
                    lastScanResult?.let { feedback ->
                        val isAdded = feedback is BarcodeCartResult.Added
                        val bgColor = if (isAdded) StockNormalGreen else StockLowRed
                        Surface(
                            color = bgColor,
                            shape = RoundedCornerShape(12.dp),
                            shadowElevation = 6.dp,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                                .fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = if (isAdded) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                                when (feedback) {
                                    is BarcodeCartResult.Added -> {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Added: ${feedback.product.name}",
                                                color = Color.White,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "Qty in cart: ${formatScannerQty(feedback.newQuantity)} • ₹${String.format(Locale.US, "%.2f", feedback.product.sellingPrice)}",
                                                color = Color.White.copy(alpha = 0.92f),
                                                fontSize = 11.sp
                                            )
                                        }
                                    }
                                    is BarcodeCartResult.NotFound -> {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Product not found for '${feedback.scannedCode}'",
                                                color = Color.White,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "Assign this barcode to a product in Inventory",
                                                color = Color.White.copy(alpha = 0.9f),
                                                fontSize = 11.sp
                                            )
                                        }
                                        TextButton(
                                            onClick = { onBarcodeScanned(feedback.scannedCode) }
                                        ) {
                                            Text("Search", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Text(
                        text = if (isContinuousCartScan) {
                            "Point at barcode to add to billing cart"
                        } else {
                            "Align barcode inside the frame"
                        },
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 18.dp)
                            .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
            } else {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Default.CameraAlt,
                            contentDescription = null,
                            tint = SaiOrange,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Camera Permission Required",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = SaiPrimaryBlue
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Grant camera permission to enable real-time barcode scanning.",
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(
                            onClick = { cameraPermissionState.launchPermissionRequest() },
                            colors = ButtonDefaults.buttonColors(containerColor = SaiOrange)
                        ) {
                            Text("Grant Permission", color = Color.White)
                        }
                    }
                }
            }

            // Manual Barcode Entry Fallback Section
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(
                    modifier = Modifier.padding(12.dp)
                ) {
                    Text(
                        text = if (isContinuousCartScan) {
                            "Or enter barcode manually to add to cart:"
                        } else {
                            "Or enter barcode manually:"
                        },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = SaiPrimaryBlue
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = manualBarcode,
                            onValueChange = { manualBarcode = it },
                            placeholder = { Text("e.g. SI000001 or 8901234567890", fontSize = 13.sp) },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = SaiPrimaryBlue,
                                unfocusedBorderColor = Color.Gray
                            )
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = {
                                val entered = manualBarcode.trim()
                                if (entered.isNotBlank()) {
                                    handleDetectedCode(entered)
                                    if (isContinuousCartScan) {
                                        manualBarcode = ""
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isContinuousCartScan) SaiOrange else SaiPrimaryBlue
                            ),
                            enabled = manualBarcode.isNotBlank()
                        ) {
                            Icon(
                                imageVector = if (isContinuousCartScan) Icons.Default.ShoppingCart else Icons.Default.QrCodeScanner,
                                contentDescription = "Submit",
                                tint = Color.White
                            )
                        }
                    }
                }
            }
        }
    }
}

@ExperimentalGetImage
@Composable
private fun CameraXScannerView(
    continuousMode: Boolean,
    onBarcodeDetected: (String) -> Unit
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
    val latestContinuous by rememberUpdatedState(continuousMode)
    val latestOnBarcodeDetected by rememberUpdatedState(onBarcodeDetected)

    val singleScanConsumed = remember { AtomicBoolean(false) }
    val lastCodeRef = remember { mutableStateOf("") }
    val lastCodeTimeMs = remember { AtomicLong(0L) }

    LaunchedEffect(continuousMode) {
        singleScanConsumed.set(false)
    }

    DisposableEffect(Unit) {
        onDispose {
            cameraExecutor.shutdown()
        }
    }

    AndroidView(
        factory = { ctx ->
            val previewView = PreviewView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }

            val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
            cameraProviderFuture.addListener({
                val cameraProvider = cameraProviderFuture.get()

                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }

                val barcodeOptions = BarcodeScannerOptions.Builder()
                    .setBarcodeFormats(Barcode.FORMAT_ALL_FORMATS)
                    .build()
                val barcodeScanner = BarcodeScanning.getClient(barcodeOptions)

                val imageAnalysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()

                imageAnalysis.setAnalyzer(cameraExecutor) { imageProxy ->
                    val mediaImage = imageProxy.image
                    val isContinuous = latestContinuous
                    if (mediaImage != null && (isContinuous || !singleScanConsumed.get())) {
                        val inputImage = InputImage.fromMediaImage(
                            mediaImage,
                            imageProxy.imageInfo.rotationDegrees
                        )
                        barcodeScanner.process(inputImage)
                            .addOnSuccessListener { barcodes ->
                                for (barcode in barcodes) {
                                    val rawValue = (barcode.rawValue ?: barcode.displayValue)?.trim()
                                    if (!rawValue.isNullOrBlank()) {
                                        val now = System.currentTimeMillis()
                                        if (latestContinuous) {
                                            val sameCode = rawValue.equals(lastCodeRef.value, ignoreCase = true)
                                            val cooldownMs = if (sameCode) 1_700L else 650L
                                            if (now - lastCodeTimeMs.get() >= cooldownMs) {
                                                lastCodeRef.value = rawValue
                                                lastCodeTimeMs.set(now)
                                                latestOnBarcodeDetected(rawValue)
                                            }
                                        } else if (singleScanConsumed.compareAndSet(false, true)) {
                                            latestOnBarcodeDetected(rawValue)
                                        }
                                        break
                                    }
                                }
                            }
                            .addOnFailureListener { e ->
                                Log.e("BarcodeScanner", "Barcode analysis failed", e)
                            }
                            .addOnCompleteListener {
                                imageProxy.close()
                            }
                    } else {
                        imageProxy.close()
                    }
                }

                try {
                    cameraProvider.unbindAll()
                    cameraProvider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        imageAnalysis
                    )
                } catch (exc: Exception) {
                    Log.e("BarcodeScanner", "Use case binding failed", exc)
                }
            }, ContextCompat.getMainExecutor(ctx))

            previewView
        },
        modifier = Modifier.fillMaxSize()
    )
}

private fun formatScannerQty(qty: Double): String {
    return if (qty % 1.0 == 0.0) qty.toInt().toString() else String.format(Locale.US, "%.1f", qty)
}
