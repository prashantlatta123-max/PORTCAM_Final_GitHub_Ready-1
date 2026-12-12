package com.sarotech.portcam

import android.graphics.Bitmap
import androidx.camera.core.Camera
import kotlin.math.abs

object ZoomDetailEnhancer {

    fun applySafeZoom(camera: Camera?, targetZoom: Float): Float {
        val cam = camera ?: return 1.0f
        val zoomState = cam.cameraInfo.zoomState.value ?: return 1.0f
        val safeZoom = targetZoom.coerceIn(zoomState.minZoomRatio, zoomState.maxZoomRatio)
        cam.cameraControl.setZoomRatio(safeZoom)
        return safeZoom
    }

    fun enhanceFineDetails(
        source: Bitmap,
        zoomRatio: Float,
        detailStrength: Float = 0.72f
    ): Bitmap {
        val clampedStrength = detailStrength.coerceIn(0.0f, 1.0f)
        if (clampedStrength <= 0.02f || zoomRatio <= 1.05f) {
            return source.copy(Bitmap.Config.ARGB_8888, true)
        }

        val zoomFactor = ((zoomRatio - 1.0f) * 0.45f + 0.75f).coerceIn(0.75f, 1.45f)
        val amount = clampedStrength * zoomFactor * 1.15f

        val w = source.width
        val h = source.height
        val totalPixels = w * h

        val origPixels = IntArray(totalPixels)
        source.getPixels(origPixels, 0, w, 0, 0, w, h)

        val softBitmap = createSoftDetailBase(source)
        val softPixels = IntArray(totalPixels)
        softBitmap.getPixels(softPixels, 0, w, 0, 0, w, h)
        softBitmap.recycle()

        val outPixels = IntArray(totalPixels)

        for (i in 0 until totalPixels) {
            val cOrig = origPixels[i]
            val cSoft = softPixels[i]

            val r0 = (cOrig ushr 16) and 0xFF
            val g0 = (cOrig ushr 8) and 0xFF
            val b0 = cOrig and 0xFF

            val rS = (cSoft ushr 16) and 0xFF
            val gS = (cSoft ushr 8) and 0xFF
            val bS = cSoft and 0xFF

            val dr = r0 - rS
            val dg = g0 - gS
            val db = b0 - bS

            val diffMag = (abs(dr) + abs(dg) + abs(db)) / 3f
            if (diffMag <= 3f) {
                outPixels[i] = cOrig
                continue
            }

            val luma = 0.299f * r0 + 0.587f * g0 + 0.114f * b0
            val tonalGuard = when {
                luma > 235f -> 0.25f
                luma < 18f -> 0.35f
                else -> 1.0f
            }

            val effectiveAmount = amount * tonalGuard

            val rOut = (r0 + dr * effectiveAmount).toInt().coerceIn(0, 255)
            val gOut = (g0 + dg * effectiveAmount).toInt().coerceIn(0, 255)
            val bOut = (b0 + db * effectiveAmount).toInt().coerceIn(0, 255)

            outPixels[i] = (0xFF shl 24) or (rOut shl 16) or (gOut shl 8) or bOut
        }

        val result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        result.setPixels(outPixels, 0, w, 0, 0, w, h)
        return result
    }

    private fun createSoftDetailBase(src: Bitmap): Bitmap {
        val scale = 0.5f
        val sw = (src.width * scale).toInt().coerceAtLeast(1)
        val sh = (src.height * scale).toInt().coerceAtLeast(1)

        val small = Bitmap.createScaledBitmap(src, sw, sh, true)
        val soft = Bitmap.createScaledBitmap(small, src.width, src.height, true)
        small.recycle()
        return soft
    }
}
