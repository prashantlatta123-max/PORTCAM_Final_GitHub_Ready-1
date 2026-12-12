package com.sarotech.portcam

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.vision.imagesegmenter.ImageSegmenter
import java.nio.FloatBuffer

enum class ColorSciencePreset(val label: String) {
    IPHONE_NATURAL("iPhone Natural"),
    IPHONE_WARM_SKIN("iPhone Warm Skin"),
    DSLR_LEICA("DSLR Leica"),
    VIVO_ZEISS_VIVID("Vivo Zeiss")
}

class IphoneVivoHybridEngine(
    private val imageSegmenter: ImageSegmenter?
) {

    fun applyColorScience(source: Bitmap, preset: ColorSciencePreset): Bitmap {
        val contrast: Float
        val rScale: Float
        val gScale: Float
        val bScale: Float
        val saturation: Float
        val warmthOffset: Float

        when (preset) {
            ColorSciencePreset.IPHONE_NATURAL -> {
                contrast = 1.06f
                rScale = 1.01f
                gScale = 1.00f
                bScale = 0.98f
                saturation = 1.05f
                warmthOffset = 2f
            }
            ColorSciencePreset.IPHONE_WARM_SKIN -> {
                contrast = 1.05f
                rScale = 1.04f
                gScale = 1.01f
                bScale = 0.94f
                saturation = 1.08f
                warmthOffset = 4f
            }
            ColorSciencePreset.DSLR_LEICA -> {
                contrast = 1.12f
                rScale = 1.02f
                gScale = 1.00f
                bScale = 0.99f
                saturation = 1.10f
                warmthOffset = 0f
            }
            ColorSciencePreset.VIVO_ZEISS_VIVID -> {
                contrast = 1.09f
                rScale = 1.03f
                gScale = 1.02f
                bScale = 1.04f
                saturation = 1.16f
                warmthOffset = 1f
            }
        }

        val translate = (-0.5f * contrast + 0.5f) * 255f
        val colorMatrix = ColorMatrix(
            floatArrayOf(
                contrast * rScale, 0.01f,             0.00f,             0f, translate + warmthOffset,
                0.00f,             contrast * gScale, 0.01f,             0f, translate + 1f,
                0.00f,             0.00f,             contrast * bScale, 0f, translate - 1f,
                0f,                0f,                0f,                1f, 0f
            )
        )
        colorMatrix.postConcat(ColorMatrix().apply { setSaturation(saturation) })

        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(colorMatrix)
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return out
    }

    fun renderIphoneVivoPortrait(
        source: Bitmap,
        blurStrength: Float = 0.72f,
        vivoLightBoost: Float = 1.28f,
        colorPreset: ColorSciencePreset = ColorSciencePreset.IPHONE_NATURAL
    ): Bitmap {
        val baseColorGraded = applyColorScience(source, colorPreset)
        val segmenter = imageSegmenter ?: return baseColorGraded

        val clampedStrength = blurStrength.coerceIn(0.0f, 1.0f)
        if (clampedStrength <= 0.05f) return baseColorGraded

        val mpImage = BitmapImageBuilder(baseColorGraded).build()
        val result = segmenter.segment(mpImage)
        val masks = result.confidenceMasks().orElse(null) ?: return baseColorGraded

        val bgMaskBuffer: FloatBuffer = masks[0].buffer
        val maskW = masks[0].width
        val maskH = masks[0].height

        val maskPixels = IntArray(maskW * maskH)
        bgMaskBuffer.rewind()
        for (i in maskPixels.indices) {
            val bgProb = bgMaskBuffer.get().coerceIn(0f, 1f)
            val fgProb = 1f - bgProb
            val smoothFg = fgProb * fgProb * (3f - 2f * fgProb)
            val alpha = (smoothFg * 255f).toInt().coerceIn(0, 255)
            maskPixels[i] = Color.argb(alpha, 255, 255, 255)
        }

        val rawMask = Bitmap.createBitmap(maskPixels, maskW, maskH, Bitmap.Config.ARGB_8888)
        val scaledMask = Bitmap.createScaledBitmap(rawMask, source.width, source.height, true)
        rawMask.recycle()

        val radiusPx = (clampedStrength * 34f).toInt().coerceAtLeast(4)
        val vivoBackground = createVivoBokehBackground(baseColorGraded, radiusPx, vivoLightBoost)

        val finalBitmap = vivoBackground.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(finalBitmap)

        val fgBitmap = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val fgCanvas = Canvas(fgBitmap)
        fgCanvas.drawBitmap(baseColorGraded, 0f, 0f, null)

        val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }
        fgCanvas.drawBitmap(scaledMask, 0f, 0f, maskPaint)

        canvas.drawBitmap(fgBitmap, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))

        baseColorGraded.recycle()
        scaledMask.recycle()
        vivoBackground.recycle()
        fgBitmap.recycle()

        return finalBitmap
    }

    private fun createVivoBokehBackground(
        src: Bitmap,
        radiusPx: Int,
        lightBoost: Float
    ): Bitmap {
        val downScale = 0.30f
        val w = (src.width * downScale).toInt().coerceAtLeast(1)
        val h = (src.height * downScale).toInt().coerceAtLeast(1)

        val small = Bitmap.createScaledBitmap(src, w, h, true)
        val pixels = IntArray(w * h)
        small.getPixels(pixels, 0, w, 0, 0, w, h)

        for (i in pixels.indices) {
            val c = pixels[i]
            val r = Color.red(c)
            val g = Color.green(c)
            val b = Color.blue(c)
            val luminance = 0.299f * r + 0.587f * g + 0.114f * b

            if (luminance > 195f) {
                pixels[i] = Color.rgb(
                    (r * lightBoost).toInt().coerceAtMost(255),
                    (g * lightBoost).toInt().coerceAtMost(255),
                    (b * lightBoost).toInt().coerceAtMost(255)
                )
            }
        }
        small.setPixels(pixels, 0, w, 0, 0, w, h)

        val scaledRadius = (radiusPx * downScale).toInt().coerceAtLeast(2)
        val blurredSmall = boxBlurTwoPass(small, scaledRadius)
        val result = Bitmap.createScaledBitmap(blurredSmall, src.width, src.height, true)

        small.recycle()
        blurredSmall.recycle()
        return result
    }

    private fun boxBlurTwoPass(bitmap: Bitmap, radius: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        val src = IntArray(w * h)
        val tmp = IntArray(w * h)
        val dst = IntArray(w * h)
        bitmap.getPixels(src, 0, w, 0, 0, w, h)

        val diam = radius * 2 + 1

        for (y in 0 until h) {
            var rSum = 0
            var gSum = 0
            var bSum = 0
            val rowOffset = y * w

            for (i in -radius..radius) {
                val x = i.coerceIn(0, w - 1)
                val p = src[rowOffset + x]
                rSum += (p ushr 16) and 0xFF
                gSum += (p ushr 8) and 0xFF
                bSum += p and 0xFF
            }

            for (x in 0 until w) {
                tmp[rowOffset + x] = (0xFF shl 24) or
                    ((rSum / diam) shl 16) or
                    ((gSum / diam) shl 8) or
                    (bSum / diam)

                val addX = (x + radius + 1).coerceIn(0, w - 1)
                val remX = (x - radius).coerceIn(0, w - 1)
                val pAdd = src[rowOffset + addX]
                val pRem = src[rowOffset + remX]

                rSum += ((pAdd ushr 16) and 0xFF) - ((pRem ushr 16) and 0xFF)
                gSum += ((pAdd ushr 8) and 0xFF) - ((pRem ushr 8) and 0xFF)
                bSum += (pAdd and 0xFF) - (pRem and 0xFF)
            }
        }

        for (x in 0 until w) {
            var rSum = 0
            var gSum = 0
            var bSum = 0

            for (i in -radius..radius) {
                val y = i.coerceIn(0, h - 1)
                val p = tmp[y * w + x]
                rSum += (p ushr 16) and 0xFF
                gSum += (p ushr 8) and 0xFF
                bSum += p and 0xFF
            }

            for (y in 0 until h) {
                dst[y * w + x] = (0xFF shl 24) or
                    ((rSum / diam) shl 16) or
                    ((gSum / diam) shl 8) or
                    (bSum / diam)

                val addY = (y + radius + 1).coerceIn(0, h - 1)
                val remY = (y - radius).coerceIn(0, h - 1)
                val pAdd = tmp[addY * w + x]
                val pRem = tmp[remY * w + x]

                rSum += ((pAdd ushr 16) and 0xFF) - ((pRem ushr 16) and 0xFF)
                gSum += ((pAdd ushr 8) and 0xFF) - ((pRem ushr 8) and 0xFF)
                bSum += (pAdd and 0xFF) - (pRem and 0xFF)
            }
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(dst, 0, w, 0, 0, w, h)
        return out
    }
}
