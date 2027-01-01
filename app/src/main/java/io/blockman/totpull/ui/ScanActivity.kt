package io.blockman.totpull.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.journeyapps.barcodescanner.BarcodeCallback
import com.journeyapps.barcodescanner.BarcodeResult
import com.journeyapps.barcodescanner.BarcodeView
import com.journeyapps.barcodescanner.DefaultDecoderFactory
import io.blockman.totpull.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Text

/**
 * In-app QR scanner. The camera feed and decoding still come from the
 * zxing-android-embedded library (BarcodeView — camera session + decode loop),
 * but the shell UI is our own Compose screen instead of the library's
 * default CaptureActivity, so the look matches the rest of the app.
 */
class ScanActivity : AppCompatActivity() {
    override fun attachBaseContext(base: android.content.Context) {
        super.attachBaseContext(io.blockman.totpull.LocaleHelper.wrap(base))
    }

    companion object {
        const val EXTRA_TEXT = "extra_text"
    }

    private var delivered = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (AppLockGate.redirectIfLocked(this)) {
            return
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        SystemBars.applyTransparent(window, lightBars = false)
        installBackDispatcherOwners()
        setContent {
            QrScanScreen(
                onResult = { text ->
                    if (!delivered) {
                        delivered = true
                        AppLockGate.suppressNextBackgroundLock()
                        setResult(RESULT_OK, Intent().putExtra(EXTRA_TEXT, text))
                        finish()
                    }
                },
                onClose = {
                    AppLockGate.suppressNextBackgroundLock()
                    finish()
                }
            )
        }
        installBackDispatcherOwners()
        applySecureScreenFromPrefs()
        PredictiveBackWindow.refreshProgressDispatch(window)
    }

    override fun onResume() {
        super.onResume()
        if (AppLockGate.redirectIfLocked(this)) {
            return
        }
        applySecureScreenFromPrefs()
    }

    override fun onStop() {
        if (AppLockManager.shouldRecordBackgroundOnStop(isChangingConfigurations)) {
            AppLockGate.recordBackground()
        }
        super.onStop()
    }

    override fun finish() {
        AppLockGate.suppressNextBackgroundLock()
        super.finish()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        installBackDispatcherOwners()
        PredictiveBackWindow.refreshProgressDispatch(window)
    }
}

/**
 * Decodes a QR code from a picked gallery image. Huge photos are downsampled before
 * decoding; if the straight binarization finds nothing the image is retried inverted,
 * which covers dark-mode screenshots with light codes.
 */
private fun decodeQrFromUri(context: Context, uri: Uri): String? {
    return try {
        val resolver = context.contentResolver

        val boundsProbe = resolver.openInputStream(uri) ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        boundsProbe.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        if (bounds.outWidth <= 0) return null

        val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (maxSide / (sample * 2) >= 1600) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val decodeStream = resolver.openInputStream(uri) ?: return null
        val bmp = decodeStream.use {
            BitmapFactory.decodeStream(it, null, opts)
        } ?: return null

        val pixels = IntArray(bmp.width * bmp.height)
        bmp.getPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        bmp.recycle()
        val source = RGBLuminanceSource(bmp.width, bmp.height, pixels)
        val hints = mapOf(DecodeHintType.TRY_HARDER to true)

        try {
            QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source)), hints).text
        } catch (first: Exception) {
            try {
                QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source.invert())), hints).text
            } catch (second: Exception) {
                null
            }
        }
    } catch (t: Throwable) {
        null
    }
}

private fun viewfinderRect(size: Size, densityPx: Float): Rect {
    val side = minOf(size.width, size.height) * 0.72f
    val cx = size.width / 2f
    val cy = size.height * 0.42f
    return Rect(cx - side / 2f, cy - side / 2f, cx + side / 2f, cy + side / 2f)
}

/**
 * Aggressive one-shot decode for the freeze-frame button: tries both binarizers, both
 * polarities and quarter rotations. The continuous loop runs the cheap path only, so this
 * catches frames it missed (low-contrast screen codes, slightly rotated captures).
 */
private fun deepDecode(bmp: android.graphics.Bitmap): String? {
    return try {
        val pixels = IntArray(bmp.width * bmp.height)
        bmp.getPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        var source: com.google.zxing.LuminanceSource =
            RGBLuminanceSource(bmp.width, bmp.height, pixels)
        val hints = mapOf(DecodeHintType.TRY_HARDER to true)

        repeat(4) {
            for (base in listOf(source, source.invert())) {
                for (binarizer in listOf(
                    HybridBinarizer(base),
                    com.google.zxing.common.GlobalHistogramBinarizer(base)
                )) {
                    try {
                        QRCodeReader().decode(BinaryBitmap(binarizer), hints)
                            .text?.let { return it }
                    } catch (e: Exception) {
                    }
                }
            }
            source = source.rotateCounterClockwise()
        }
        null
    } catch (t: Throwable) {
        null
    }
}

@Composable
private fun QrScanScreen(onResult: (String) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED
        )
    }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { ok -> granted = ok }

    // Gallery fallback when camera permission is denied.
    val deniedPickImage = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = withContext(Dispatchers.IO) { decodeQrFromUri(context, uri) }
            if (text != null) {
                onResult(text)
            } else {
                Toast.makeText(
                    context,
                    context.getString(R.string.scan_gallery_no_qr),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    // Re-check camera permission when returning from system Settings.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                    PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        if (!granted) {
            AppLockGate.suppressNextBackgroundLock()
            launcher.launch(Manifest.permission.CAMERA)
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (granted) {
            ScannerContent(onResult = onResult, onClose = onClose)
        } else {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(start = 12.dp, top = 8.dp)
                    .size(44.dp)
                    .flElasticPress()
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.14f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onClose() },
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_close),
                    contentDescription = stringResource(R.string.close),
                    colorFilter = ColorFilter.tint(Color.White),
                    modifier = Modifier.size(22.dp)
                )
            }

            Column(
                Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    stringResource(R.string.scan_camera_permission),
                    color = Color.White,
                    fontSize = 16.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = {
                        AppLockGate.suppressNextBackgroundLock()
                        launcher.launch(Manifest.permission.CAMERA)
                    },
                    modifier = Modifier.fillMaxWidth(0.75f)
                ) {
                    Text(stringResource(R.string.scan_grant_camera))
                }
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = {
                        AppLockGate.suppressNextBackgroundLock()
                        deniedPickImage.launch("image/*")
                    },
                    modifier = Modifier.fillMaxWidth(0.75f)
                ) {
                    Text(stringResource(R.string.scan_gallery))
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    stringResource(R.string.scan_open_settings),
                    color = Color(0xFF8FB6FF),
                    fontSize = 14.sp,
                    modifier = Modifier
                        .flElasticPress()
                        .clip(RoundedCornerShape(100.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            val intent = Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null)
                            )
                            AppLockGate.suppressNextBackgroundLock()
                            context.startActivity(intent)
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }
        }
    }
}

@Composable
private fun ScannerContent(onResult: (String) -> Unit, onClose: () -> Unit) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prompt = stringResource(R.string.scan_prompt)
    val scanner = remember { mutableStateOf<BarcodeView?>(null) }
    val hasFlash = remember(context) {
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH)
    }
    var torchOn by remember { mutableStateOf(false) }

    // Pinch-to-zoom state: a normalized 0..1 fraction of the camera's zoom range, applied
    // through changeCameraParameters because zxing-embedded 4.3.0 has no zoom API of its own.
    var zoomFraction by remember { mutableStateOf(0f) }
    val maxRatio = 6f

    fun applyZoom(fraction: Float) {
        zoomFraction = fraction.coerceIn(0f, 1f)
        scanner.value?.changeCameraParameters { params ->
            if (params.isZoomSupported) {
                params.setZoom((params.maxZoom * zoomFraction).toInt())
            }
            params
        }
    }

    fun toggleTorch() {
        val next = !torchOn
        torchOn = next
        scanner.value?.setTorch(next)
    }

    // Multi-page migration buffer: pages collected in this session, keyed by the payload's
    // zero-based batch_index. Collecting every page (or tapping 直接导入) hands the joined
    // URIs through the normal import pipeline instead of jumping into the manager early.
    var bufferBatchId by remember { mutableStateOf<Long?>(null) }
    var bufferSize by remember { mutableStateOf(0) }
    var bufferedPages by remember { mutableStateOf<Map<Int, String>>(emptyMap()) }
    var bufferedCounts by remember { mutableStateOf<Map<Int, Int>>(emptyMap()) }
    val batchBackProgress = remember { Animatable(0f) }

    // Only intercept back when multi-page migration buffer is non-empty; when empty,
    // keep disabled so Android's native cross-activity Predictive Back plays unblocked.
    PredictiveBackHandler(enabled = bufferedPages.isNotEmpty()) { progressFlow ->
        try {
            progressFlow.collect { event ->
                batchBackProgress.snapTo(event.progress.coerceIn(0f, 1f))
            }
            bufferedPages = emptyMap()
            bufferedCounts = emptyMap()
            bufferBatchId = null
            bufferSize = 0
            batchBackProgress.snapTo(0f)
        } catch (_: CancellationException) {
            batchBackProgress.animateTo(
                0f,
                spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            )
        }
    }

    fun handleScanText(text: String) {
        if (text.contains("otpauth-migration://")) {
            val batch = io.blockman.totpull.format.MigrationImporter.parseBatch(text)
            if (batch.size > 1 && batch.entries.isNotEmpty()) {
                if (bufferBatchId != null && bufferBatchId != batch.id) {
                    bufferedPages = emptyMap()
                    bufferedCounts = emptyMap()
                }
                val isNew = !bufferedPages.containsKey(batch.index)
                bufferBatchId = batch.id
                bufferSize = batch.size
                bufferedPages = bufferedPages + (batch.index to text)
                bufferedCounts = bufferedCounts + (batch.index to batch.entries.size)
                if (isNew) {
                    Toast.makeText(
                        context,
                        context.getString(
                            R.string.scan_collected_page,
                            batch.index + 1,
                            batch.size,
                            batch.entries.size
                        ),
                        Toast.LENGTH_SHORT
                    ).show()
                }
                if (bufferedPages.size >= batch.size) {
                    onResult(bufferedPages.toSortedMap().values.joinToString("\n"))
                }
                return
            }
        }
        onResult(text)
    }

    // Gallery import offloaded to Dispatchers.IO so huge photos never block the main thread.
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = withContext(Dispatchers.IO) { decodeQrFromUri(context, uri) }
            if (text != null) {
                handleScanText(text)
            } else {
                Toast.makeText(
                    context,
                    context.getString(R.string.scan_gallery_no_qr),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    // System camera capture: hand off to the full-featured camera app, then decode off main thread.
    var captureFile by remember { mutableStateOf<java.io.File?>(null) }
    val systemCapture = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { ok ->
        val file = captureFile
        if (ok && file != null) {
            val uri = androidx.core.content.FileProvider.getUriForFile(
                context,
                context.packageName + ".fileprovider",
                file
            )
            scope.launch {
                val text = withContext(Dispatchers.IO) { decodeQrFromUri(context, uri) }
                if (text != null) {
                    handleScanText(text)
                } else {
                    Toast.makeText(
                        context,
                        context.getString(R.string.scan_gallery_no_qr),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }
    fun launchSystemCapture() {
        AppLockGate.suppressNextBackgroundLock()
        try {
            val dir = java.io.File(context.cacheDir, "captured").apply { mkdirs() }
            val file = java.io.File(dir, "capture_" + System.currentTimeMillis() + ".jpg")
            val uri = androidx.core.content.FileProvider.getUriForFile(
                context,
                context.packageName + ".fileprovider",
                file
            )
            captureFile = file
            systemCapture.launch(uri)
        } catch (t: Throwable) {
            Toast.makeText(
                context,
                context.getString(R.string.scan_capture_failed),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    // Freeze frame: grab the current preview frame through the camera instance and give it
    // the deep decode (every binarizer and rotation) that the continuous loop skips.
    fun freezeAndDecode() {
        val instance = scanner.value?.cameraInstance ?: return
        instance.requestPreview(object :
            com.journeyapps.barcodescanner.camera.PreviewCallback {
            override fun onPreview(data: com.journeyapps.barcodescanner.SourceData) {
                val text = try {
                    deepDecode(data.getBitmap())
                } catch (t: Throwable) {
                    null
                }
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    if (text != null) {
                        handleScanText(text)
                    } else {
                        Toast.makeText(
                            context,
                            context.getString(R.string.scan_gallery_no_qr),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }

            override fun onPreviewError(e: Exception) {
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    Toast.makeText(
                        context,
                        context.getString(R.string.scan_capture_failed),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        })
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> scanner.value?.resume()
                Lifecycle.Event.ON_PAUSE -> {
                    if (torchOn) {
                        torchOn = false
                        scanner.value?.setTorch(false)
                    }
                    scanner.value?.pause()
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            if (torchOn) {
                scanner.value?.setTorch(false)
            }
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    Box(Modifier.fillMaxSize()) {
        AndroidView(
            factory = { ctx ->
                BarcodeView(ctx).apply {
                    val hints = mapOf(com.google.zxing.DecodeHintType.TRY_HARDER to true)
                    setDecoderFactory(
                        DefaultDecoderFactory(
                            listOf(BarcodeFormat.QR_CODE),
                            hints,
                            null,
                            0
                        )
                    )
                    decodeContinuous(object : BarcodeCallback {
                        override fun barcodeResult(result: BarcodeResult) {
                            val text = result.text?.takeIf { it.isNotEmpty() } ?: return
                            android.os.Handler(android.os.Looper.getMainLooper()).post {
                                handleScanText(text)
                            }
                        }

                        override fun possibleResultPoints(resultPoints: List<com.google.zxing.ResultPoint>) {}
                    })
                    resume()
                    scanner.value = this
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTransformGestures { _, _, zoom, _ ->
                        if (zoom != 1f) {
                            val ratio = 1f + zoomFraction * (maxRatio - 1f)
                            applyZoom(((ratio * zoom) - 1f) / (maxRatio - 1f))
                        }
                    }
                }
        )

        // Dimmed scrim with a transparent square cut-out for the viewfinder.
        Canvas(Modifier.fillMaxSize()) {
            val box = viewfinderRect(size, 1f)
            val scrim = Path().apply {
                fillType = PathFillType.EvenOdd
                addRect(Rect(Offset.Zero, size))
                addRect(box)
            }
            drawPath(scrim, Color.Black.copy(alpha = 0.55f))

            val lineWidth = 5.dp.toPx()
            val corner = box.width * 0.12f
            val accent = Color(0xFF3C7DFF)
            drawLine(accent, Offset(box.left, box.top + corner), Offset(box.left, box.top), lineWidth, StrokeCap.Round)
            drawLine(accent, Offset(box.left, box.top), Offset(box.left + corner, box.top), lineWidth, StrokeCap.Round)
            drawLine(accent, Offset(box.right - corner, box.top), Offset(box.right, box.top), lineWidth, StrokeCap.Round)
            drawLine(accent, Offset(box.right, box.top), Offset(box.right, box.top + corner), lineWidth, StrokeCap.Round)
            drawLine(accent, Offset(box.left, box.bottom - corner), Offset(box.left, box.bottom), lineWidth, StrokeCap.Round)
            drawLine(accent, Offset(box.left, box.bottom), Offset(box.left + corner, box.bottom), lineWidth, StrokeCap.Round)
            drawLine(accent, Offset(box.right - corner, box.bottom), Offset(box.right, box.bottom), lineWidth, StrokeCap.Round)
            drawLine(accent, Offset(box.right, box.bottom), Offset(box.right, box.bottom - corner), lineWidth, StrokeCap.Round)
        }

        // Scan line sweeping inside the viewfinder.
        val transition = rememberInfiniteTransition(label = "scan")
        val sweep by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1600, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "sweep"
        )
        Canvas(Modifier.fillMaxSize()) {
            val box = viewfinderRect(size, 1f)
            val y = box.top + (box.bottom - box.top) * sweep
            drawLine(
                Color.White.copy(alpha = 0.85f),
                Offset(box.left + box.width * 0.06f, y),
                Offset(box.right - box.width * 0.06f, y),
                strokeWidth = 2.5.dp.toPx()
            )
        }

        // Top bar using statusBarsPadding(): close button + torch + capture + gallery.
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(start = 12.dp, top = 8.dp)
                .size(44.dp)
                .flElasticPress()
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.35f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onClose() },
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_close),
                contentDescription = stringResource(R.string.close),
                colorFilter = ColorFilter.tint(Color.White),
                modifier = Modifier.size(22.dp)
            )
        }

        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(end = 12.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (hasFlash) {
                val torchLabel = stringResource(R.string.scan_torch)
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .flElasticPress()
                        .clip(CircleShape)
                        .background(
                            if (torchOn) Color(0xFF3C7DFF) else Color.Black.copy(alpha = 0.35f)
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { toggleTorch() }
                        .semantics { contentDescription = torchLabel },
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_flashlight),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(Color.White),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Text(
                stringResource(R.string.scan_capture),
                color = Color.White.copy(alpha = 0.92f),
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .flElasticPress()
                    .clip(RoundedCornerShape(100.dp))
                    .background(Color.Black.copy(alpha = 0.35f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { launchSystemCapture() }
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            )
            Text(
                stringResource(R.string.scan_gallery),
                color = Color.White.copy(alpha = 0.92f),
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .flElasticPress()
                    .clip(RoundedCornerShape(100.dp))
                    .background(Color.Black.copy(alpha = 0.35f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        AppLockGate.suppressNextBackgroundLock()
                        pickImage.launch("image/*")
                    }
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }

        // Zoom ratio indicator, visible only after the user has actually pinched.
        if (zoomFraction > 0f) {
            Text(
                "×%.1f".format(1f + zoomFraction * (maxRatio - 1f)),
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 14.sp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 18.dp)
            )
        }

        // Multi-page collection progress, bottom-left; jump out early via 直接导入 bottom-right.
        if (bufferSize > 0 && bufferedPages.isNotEmpty()) {
            val bp = batchBackProgress.value
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .navigationBarsPadding()
                    .padding(start = 16.dp, bottom = 150.dp)
                    .graphicsLayer {
                        val s = 1f - 0.06f * bp
                        scaleX = s
                        scaleY = s
                        alpha = 1f - 0.55f * bp
                    }
            ) {
                for (page in 1..bufferSize) {
                    val got = bufferedPages.containsKey(page - 1)
                    val count = bufferedCounts[page - 1]
                    Text(
                        if (got) stringResource(R.string.scan_page_done, page, count ?: 0)
                        else stringResource(R.string.scan_page_pending, page),
                        color = if (got) Color(0xFF66D17A) else Color.White.copy(alpha = 0.55f),
                        fontSize = 13.sp,
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                }
                Text(
                    stringResource(
                        R.string.scan_batch_status,
                        bufferedCounts.values.sum(),
                        bufferedPages.size,
                        bufferSize
                    ),
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            Text(
                stringResource(R.string.scan_import_direct),
                color = Color(0xFF8FB6FF),
                fontSize = 14.sp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 16.dp, bottom = 150.dp)
                    .graphicsLayer {
                        val s = 1f - 0.06f * bp
                        scaleX = s
                        scaleY = s
                        alpha = 1f - 0.55f * bp
                    }
                    .flElasticPress()
                    .background(
                        Color.Black.copy(alpha = 0.4f),
                        RoundedCornerShape(18.dp)
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        if (bufferedPages.isNotEmpty()) {
                            onResult(bufferedPages.toSortedMap().values.joinToString("\n"))
                        }
                    }
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }

        // Freeze-frame shutter: FlClash upward elastic swell (1.0f -> 1.12f spring)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 84.dp)
                .size(76.dp)
                .flElasticPress(maxGrowth = 0.12f)
        ) {
            Box(
                Modifier
                    .size(76.dp)
                    .background(Color.Gray.copy(alpha = 0.4f), CircleShape)
            )
            Box(
                Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(Color.White, CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        freezeAndDecode()
                    }
            )
        }

        // Prompt near the bottom.
        Text(
            prompt,
            color = Color.White.copy(alpha = 0.9f),
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .fillMaxWidth()
                .padding(bottom = 52.dp)
        )
    }
}
