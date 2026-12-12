package com.sarotech.portcam

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

enum class CameraMode(val title: String) {
    PORTRAIT("PORTRAIT"),
    DSLR_PRO("DSLR PRO"),
    PHOTO("PHOTO")
}

@Composable
fun CameraPortraitScreen(
    cameraEngine: ProDslrCameraEngine,
    hybridEngine: IphoneVivoHybridEngine
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }

    // Camera Mode & Engine States
    var activeMode by remember { mutableStateOf(CameraMode.PORTRAIT) }
    var blurStrength by remember { mutableFloatStateOf(0.74f) }
    var detailSharpness by remember { mutableFloatStateOf(0.72f) }
    var zoomRatio by remember { mutableFloatStateOf(1.0f) }
    var selectedColorPreset by remember { mutableStateOf(ColorSciencePreset.IPHONE_NATURAL) }

    // DSLR Pro Controls
    var showGrid by remember { mutableStateOf(true) }
    var flashOn by remember { mutableStateOf(false) }
    var exposureEv by remember { mutableIntStateOf(0) }
    var manualExposureEnabled by remember { mutableStateOf(false) }
    var manualIso by remember { mutableIntStateOf(200) }
    var manualShutterIndex by remember { mutableIntStateOf(2) } // 1/125s default

    val shutterOptions = remember {
        listOf(
            "1/1000s" to 1_000_000L,
            "1/250s" to 4_000_000L,
            "1/125s" to 8_000_000L,
            "1/60s" to 16_666_666L,
            "1/15s" to 66_666_666L,
            "0.5s" to 500_000_000L
        )
    }

    // Tap-to-Focus Ring & Capture Thumbnail States
    var focusPoint by remember { mutableStateOf<Offset?>(null) }
    var isCapturing by remember { mutableStateOf(false) }
    var lastThumbBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var lastSavedUri by remember { mutableStateOf<Uri?>(null) }

    val simulatedFStop = remember(blurStrength, activeMode) {
        if (activeMode != CameraMode.PORTRAIT) 2.8f
        else {
            val raw = 16.0f - (blurStrength * 15.0f)
            ((raw.coerceIn(1.0f, 16.0f)) * 10f).roundToInt() / 10f
        }
    }

    LaunchedEffect(blurStrength, activeMode) {
        cameraEngine.isPortraitMode = (activeMode == CameraMode.PORTRAIT && blurStrength > 0.05f)
        cameraEngine.apertureFStop = simulatedFStop
    }

    LaunchedEffect(focusPoint) {
        if (focusPoint != null) {
            delay(1500)
            focusPoint = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // 1. Live DSLR Viewfinder
        AndroidView(
            factory = { ctx ->
                PreviewView(ctx).apply {
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                    previewViewRef = this
                    cameraEngine.startCamera(this) {}
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        focusPoint = offset
                        previewViewRef?.let { pv ->
                            cameraEngine.tapToFocus(pv, offset.x, offset.y)
                        }
                    }
                }
        )

        // 2. Rule of Thirds DSLR Grid Overlay
        if (showGrid) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokeColor = Color.White.copy(alpha = 0.22f)
                val thirdW = size.width / 3f
                val thirdH = size.height / 3f
                drawLine(strokeColor, Offset(thirdW, 0f), Offset(thirdW, size.height), 1.5f)
                drawLine(strokeColor, Offset(thirdW * 2f, 0f), Offset(thirdW * 2f, size.height), 1.5f)
                drawLine(strokeColor, Offset(0f, thirdH), Offset(size.width, thirdH), 1.5f)
                drawLine(strokeColor, Offset(0f, thirdH * 2f), Offset(size.width, thirdH * 2f), 1.5f)
            }
        }

        // 3. Tap-to-Focus Gold Reticle
        focusPoint?.let { pt ->
            Box(
                modifier = Modifier
                    .offset(x = (pt.x / 2.75f).dp - 28.dp, y = (pt.y / 2.75f).dp - 28.dp)
                    .size(56.dp)
                    .border(2.dp, Color(0xFFFFD54F), CircleShape)
            )
        }

        // 4. Top DSLR Bar: Flash, Grid, Brand Pill, EV Quick Adjust
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent)
                    )
                )
                .padding(top = 34.dp, start = 16.dp, end = 16.dp, bottom = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Flash Toggle
                FilterChip(
                    selected = flashOn,
                    onClick = { flashOn = cameraEngine.toggleFlashTorch() },
                    label = { Text(if (flashOn) "FLASH ON" else "FLASH", fontSize = 11.sp) }
                )

                // Center PORTCAM HUD Pill
                Surface(
                    color = Color(0xFF181B20).copy(alpha = 0.88f),
                    shape = RoundedCornerShape(20.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFFFD54F).copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "PORTCAM",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                        Text(
                            text = "f/$simulatedFStop",
                            color = Color(0xFFFFD54F),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp
                        )
                        Text(
                            text = "${zoomRatio.roundToInt()}x",
                            color = Color(0xFF81D4FA),
                            fontSize = 12.sp
                        )
                    }
                }

                // Grid Toggle
                FilterChip(
                    selected = showGrid,
                    onClick = { showGrid = !showGrid },
                    label = { Text("GRID", fontSize = 11.sp) }
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Color Science Preset Selector Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ColorSciencePreset.entries.forEach { preset ->
                    val isSelected = selectedColorPreset == preset
                    FilterChip(
                        selected = isSelected,
                        onClick = { selectedColorPreset = preset },
                        label = {
                            Text(
                                text = preset.label,
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    )
                }
            }
        }

        // 5. Bottom Graphical DSLR Control Deck
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.90f), Color.Black)
                    )
                )
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 1x / 2x / 3x Optical-Feel Zoom Bar
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(1.0f, 2.0f, 3.0f).forEach { preset ->
                    val selected = abs(zoomRatio - preset) < 0.05f
                    Surface(
                        color = if (selected) Color(0xFFFFD54F) else Color(0xFF22262E),
                        shape = CircleShape,
                        modifier = Modifier
                            .size(40.dp)
                            .clickable {
                                zoomRatio = ZoomDetailEnhancer.applySafeZoom(cameraEngine.camera, preset)
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "${preset.toInt()}x",
                                color = if (selected) Color.Black else Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            // Mode-Specific Interactive Controls
            AnimatedVisibility(visible = activeMode == CameraMode.PORTRAIT) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Vivo Bokeh Blur",
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 12.sp
                        )
                        Text(
                            text = "${(blurStrength * 100).roundToInt()}%  •  Detail ${(detailSharpness * 100).roundToInt()}%",
                            color = Color(0xFFFFD54F),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Slider(
                        value = blurStrength,
                        onValueChange = { blurStrength = it },
                        valueRange = 0f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = Color(0xFFFFD54F),
                            activeTrackColor = Color(0xFFFFD54F),
                            inactiveTrackColor = Color.White.copy(alpha = 0.25f)
                        )
                    )
                }
            }

            AnimatedVisibility(visible = activeMode == CameraMode.DSLR_PRO) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF171A21), RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Manual ISO / Shutter", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Switch(
                            checked = manualExposureEnabled,
                            onCheckedChange = { enabled ->
                                manualExposureEnabled = enabled
                                cameraEngine.applyManualDslrControls(
                                    autoMode = !enabled,
                                    iso = manualIso,
                                    shutterSpeedNs = shutterOptions[manualShutterIndex].second
                                )
                            }
                        )
                    }

                    if (manualExposureEnabled) {
                        Text("ISO: $manualIso", color = Color(0xFFFFD54F), fontSize = 11.sp)
                        Slider(
                            value = manualIso.toFloat(),
                            onValueChange = {
                                manualIso = (it.toInt() / 50) * 50
                                cameraEngine.applyManualDslrControls(
                                    autoMode = false,
                                    iso = manualIso,
                                    shutterSpeedNs = shutterOptions[manualShutterIndex].second
                                )
                            },
                            valueRange = 100f..3200f
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            shutterOptions.forEachIndexed { idx, pair ->
                                FilterChip(
                                    selected = manualShutterIndex == idx,
                                    onClick = {
                                        manualShutterIndex = idx
                                        cameraEngine.applyManualDslrControls(
                                            autoMode = false,
                                            iso = manualIso,
                                            shutterSpeedNs = pair.second
                                        )
                                    },
                                    label = { Text(pair.first, fontSize = 11.sp) }
                                )
                            }
                        }
                    } else {
                        Text("Exposure EV: $exposureEv", color = Color(0xFF81D4FA), fontSize = 11.sp)
                        Slider(
                            value = exposureEv.toFloat(),
                            onValueChange = {
                                exposureEv = it.roundToInt()
                                cameraEngine.setExposureCompensation(exposureEv)
                            },
                            valueRange = -4f..4f
                        )
                    }

                    Text("Zoom Sharpness: ${(detailSharpness * 100).roundToInt()}%", color = Color.White.copy(alpha = 0.8f), fontSize = 11.sp)
                    Slider(
                        value = detailSharpness,
                        onValueChange = { detailSharpness = it },
                        valueRange = 0f..1f
                    )
                }
            }

            // Camera Mode Selector Tabs
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                CameraMode.entries.forEach { mode ->
                    val selected = activeMode == mode
                    Text(
                        text = mode.title,
                        color = if (selected) Color(0xFFFFD54F) else Color.White.copy(alpha = 0.65f),
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 13.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { activeMode = mode }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            // Bottom Action Row: Gallery Thumbnail | Shutter Button | Camera Flip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Gallery Preview Circle
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF232730))
                        .border(1.5.dp, Color.White.copy(alpha = 0.4f), CircleShape)
                        .clickable {
                            lastSavedUri?.let { uri ->
                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(uri, "image/jpeg")
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                runCatching { context.startActivity(intent) }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    val thumb = lastThumbBitmap
                    if (thumb != null && !thumb.isRecycled) {
                        Image(
                            bitmap = thumb.asImageBitmap(),
                            contentDescription = "Last Photo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Text("IMG", color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp)
                    }
                }

                // Main DSLR Shutter Button
                Button(
                    onClick = {
                        if (isCapturing) return@Button
                        isCapturing = true

                        cameraEngine.captureProPhoto(
                            onPhotoReady = { rawBitmap: Bitmap ->
                                coroutineScope.launch {
                                    val processedBitmap = withContext(Dispatchers.Default) {
                                        val gradedOrPortrait = try {
                                            if (activeMode == CameraMode.PORTRAIT) {
                                                hybridEngine.renderIphoneVivoPortrait(
                                                    source = rawBitmap,
                                                    blurStrength = blurStrength,
                                                    vivoLightBoost = 1.28f,
                                                    colorPreset = selectedColorPreset
                                                )
                                            } else {
                                                hybridEngine.applyColorScience(rawBitmap, selectedColorPreset)
                                            }
                                        } finally {
                                            if (!rawBitmap.isRecycled) rawBitmap.recycle()
                                        }

                                        try {
                                            ZoomDetailEnhancer.enhanceFineDetails(
                                                source = gradedOrPortrait,
                                                zoomRatio = zoomRatio,
                                                detailStrength = detailSharpness
                                            )
                                        } finally {
                                            if (!gradedOrPortrait.isRecycled) gradedOrPortrait.recycle()
                                        }
                                    }

                                    val saveResult = GallerySaver.savePortraitToGallery(
                                        context = context,
                                        bitmap = processedBitmap
                                    )

                                    // Keep lightweight thumbnail for UI preview
                                    val oldThumb = lastThumbBitmap
                                    lastThumbBitmap = Bitmap.createScaledBitmap(processedBitmap, 128, 128, true)
                                    if (oldThumb != null && !oldThumb.isRecycled) {
                                        oldThumb.recycle()
                                    }

                                    if (!processedBitmap.isRecycled) {
                                        processedBitmap.recycle()
                                    }

                                    isCapturing = false

                                    saveResult.onSuccess { uri ->
                                        lastSavedUri = uri
                                        Toast.makeText(
                                            context,
                                            "Saved to Pictures/PORTCAM",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }.onFailure { err ->
                                        Toast.makeText(
                                            context,
                                            "Save failed: ${err.message}",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                }
                            },
                            onError = { errorMsg ->
                                isCapturing = false
                                Toast.makeText(context, errorMsg, Toast.LENGTH_LONG).show()
                            }
                        )
                    },
                    enabled = !isCapturing,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color.Black
                    ),
                    modifier = Modifier
                        .size(78.dp)
                        .border(3.dp, Color(0xFFFFD54F), CircleShape)
                ) {
                    if (isCapturing) {
                        CircularProgressIndicator(
                            color = Color.Black,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(28.dp)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(60.dp)
                                .background(Color.White, CircleShape)
                        )
                    }
                }

                // Front / Back Camera Switch Button
                Surface(
                    color = Color(0xFF232730),
                    shape = CircleShape,
                    modifier = Modifier
                        .size(52.dp)
                        .clickable {
                            previewViewRef?.let { pv ->
                                zoomRatio = 1.0f
                                flashOn = false
                                cameraEngine.switchCamera(pv)
                            }
                        }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "FLIP",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        )
                    }
                }
            }

            Text(
                text = "PORTCAM • Sarotech • Prashant latta",
                color = Color.White.copy(alpha = 0.55f),
                fontSize = 10.sp
            )
        }
    }
}
