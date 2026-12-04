package com.example.media

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.min
import kotlin.math.roundToInt

enum class LocalPhotoFilter(val label: String) {
    ORIGINAL("Original"),
    NOIR("Noir B&W"),
    CYBER_BLUE("Cyber Blue"),
    WARM_SUNSET("Warm Sunset"),
    VIVID_POP("Vivid Pop"),
    CINEMA_FADE("Cinema")
}

enum class LocalCropRatio(val label: String, val ratio: Float?) {
    ORIGINAL("Original", null),
    SQUARE("1:1", 1f),
    LANDSCAPE("16:9", 16f / 9f),
    PORTRAIT("9:16", 9f / 16f),
    CLASSIC("4:3", 4f / 3f),
    TALL("3:4", 3f / 4f)
}

data class LocalPhotoEditParams(
    val filter: LocalPhotoFilter = LocalPhotoFilter.ORIGINAL,
    val cropRatio: LocalCropRatio = LocalCropRatio.ORIGINAL,
    val brightness: Float = 0f,     // -60f .. +60f
    val contrast: Float = 1f,       // 0.5f .. 1.8f
    val saturation: Float = 1f,     // 0.0f .. 2.0f
    val vignette: Float = 0f,       // 0.0f .. 1.0f
    val titleOverlay: String = "",
    val subtitleOverlay: String = "",
    val overlayPosition: String = "BOTTOM" // TOP, CENTER, BOTTOM
)

/**
 * 100% on-device, offline, unlimited photo editing & studio renderer.
 * Zero cloud API quota, zero billing, low-RAM safe.
 */
object LocalPhotoEditor {

    fun render(source: Bitmap, params: LocalPhotoEditParams, maxDimension: Int = 1600): Bitmap {
        val croppedRect = computeCenterCropRect(source.width, source.height, params.cropRatio.ratio)
        val scale = min(
            1f,
            maxDimension.toFloat() / maxOf(croppedRect.width(), croppedRect.height()).coerceAtLeast(1)
        )
        val outW = (croppedRect.width() * scale).roundToInt().coerceAtLeast(1)
        val outH = (croppedRect.height() * scale).roundToInt().coerceAtLeast(1)

        val output = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)

        val colorMatrix = buildColorMatrix(params)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(colorMatrix)
        }
        canvas.drawBitmap(source, croppedRect, Rect(0, 0, outW, outH), paint)

        if (params.vignette > 0.01f) {
            drawVignette(canvas, outW, outH, params.vignette.coerceIn(0f, 1f))
        }

        if (params.titleOverlay.isNotBlank() || params.subtitleOverlay.isNotBlank()) {
            drawTextOverlay(
                canvas = canvas,
                width = outW,
                height = outH,
                title = params.titleOverlay.trim(),
                subtitle = params.subtitleOverlay.trim(),
                position = params.overlayPosition
            )
        }

        return output
    }

    internal fun computeCenterCropRect(width: Int, height: Int, targetRatio: Float?): Rect {
        if (targetRatio == null || width <= 0 || height <= 0) {
            return Rect(0, 0, width.coerceAtLeast(1), height.coerceAtLeast(1))
        }
        val currentRatio = width.toFloat() / height.toFloat()
        return if (currentRatio > targetRatio) {
            val newWidth = (height * targetRatio).roundToInt().coerceIn(1, width)
            val left = (width - newWidth) / 2
            Rect(left, 0, left + newWidth, height)
        } else {
            val newHeight = (width / targetRatio).roundToInt().coerceIn(1, height)
            val top = (height - newHeight) / 2
            Rect(0, top, width, top + newHeight)
        }
    }

    private fun buildColorMatrix(params: LocalPhotoEditParams): ColorMatrix {
        val result = ColorMatrix()

        // 1. Preset filter matrix
        when (params.filter) {
            LocalPhotoFilter.ORIGINAL -> Unit
            LocalPhotoFilter.NOIR -> {
                val bw = ColorMatrix().apply { setSaturation(0f) }
                val punch = ColorMatrix(
                    floatArrayOf(
                        1.18f, 0f, 0f, 0f, -14f,
                        0f, 1.18f, 0f, 0f, -14f,
                        0f, 0f, 1.18f, 0f, -14f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                result.postConcat(bw)
                result.postConcat(punch)
            }
            LocalPhotoFilter.CYBER_BLUE -> {
                result.postConcat(
                    ColorMatrix(
                        floatArrayOf(
                            0.90f, 0f, 0.08f, 0f, -8f,
                            0f, 1.04f, 0.12f, 0f, 0f,
                            0.06f, 0.10f, 1.28f, 0f, 14f,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                )
            }
            LocalPhotoFilter.WARM_SUNSET -> {
                result.postConcat(
                    ColorMatrix(
                        floatArrayOf(
                            1.18f, 0.06f, 0f, 0f, 10f,
                            0f, 1.04f, 0f, 0f, 4f,
                            0f, 0f, 0.86f, 0f, -6f,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                )
            }
            LocalPhotoFilter.VIVID_POP -> {
                val sat = ColorMatrix().apply { setSaturation(1.38f) }
                result.postConcat(sat)
            }
            LocalPhotoFilter.CINEMA_FADE -> {
                result.postConcat(
                    ColorMatrix(
                        floatArrayOf(
                            1.05f, 0f, 0f, 0f, 6f,
                            0f, 1.02f, 0.04f, 0f, 4f,
                            0f, 0.04f, 1.10f, 0f, 10f,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                )
            }
        }

        // 2. User saturation
        if (params.saturation != 1f) {
            val satMatrix = ColorMatrix().apply { setSaturation(params.saturation.coerceIn(0f, 2f)) }
            result.postConcat(satMatrix)
        }

        // 3. User contrast + brightness
        val c = params.contrast.coerceIn(0.5f, 1.8f)
        val t = (-0.5f * c + 0.5f) * 255f + params.brightness.coerceIn(-60f, 60f)
        if (c != 1f || params.brightness != 0f) {
            result.postConcat(
                ColorMatrix(
                    floatArrayOf(
                        c, 0f, 0f, 0f, t,
                        0f, c, 0f, 0f, t,
                        0f, 0f, c, 0f, t,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }

        return result
    }

    private fun drawVignette(canvas: Canvas, width: Int, height: Int, strength: Float) {
        val radius = maxOf(width, height) * 0.72f
        val alpha = (strength * 190).roundToInt().coerceIn(0, 210)
        val shader = RadialGradient(
            width / 2f,
            height / 2f,
            radius,
            intArrayOf(Color.TRANSPARENT, Color.argb(alpha / 3, 0, 0, 0), Color.argb(alpha, 0, 0, 0)),
            floatArrayOf(0.45f, 0.78f, 1f),
            Shader.TileMode.CLAMP
        )
        val vignettePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), vignettePaint)
    }

    private fun drawTextOverlay(
        canvas: Canvas,
        width: Int,
        height: Int,
        title: String,
        subtitle: String,
        position: String
    ) {
        val baseSize = (min(width, height) * 0.055f).coerceIn(22f, 72f)
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = baseSize
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            setShadowLayer(8f, 0f, 2f, Color.BLACK)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(235, 224, 240, 255)
            textSize = baseSize * 0.62f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
            setShadowLayer(6f, 0f, 2f, Color.BLACK)
        }

        val hasTitle = title.isNotBlank()
        val hasSubtitle = subtitle.isNotBlank()
        val padX = baseSize * 0.8f
        val padY = baseSize * 0.55f
        val lineGap = if (hasTitle && hasSubtitle) baseSize * 0.35f else 0f
        val totalTextHeight =
            (if (hasTitle) baseSize else 0f) + (if (hasSubtitle) subtitlePaint.textSize else 0f) + lineGap

        val boxWidth = min(
            width * 0.88f,
            maxOf(
                if (hasTitle) titlePaint.measureText(title) else 0f,
                if (hasSubtitle) subtitlePaint.measureText(subtitle) else 0f
            ) + padX * 2f
        )
        val boxHeight = totalTextHeight + padY * 2f
        val centerX = width / 2f
        val boxTop = when (position.uppercase()) {
            "TOP" -> height * 0.07f
            "CENTER" -> (height - boxHeight) / 2f
            else -> height - boxHeight - height * 0.07f
        }

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(150, 8, 14, 28)
        }
        val boxRect = RectF(centerX - boxWidth / 2f, boxTop, centerX + boxWidth / 2f, boxTop + boxHeight)
        canvas.drawRoundRect(boxRect, baseSize * 0.45f, baseSize * 0.45f, bgPaint)

        var cursorY = boxTop + padY
        if (hasTitle) {
            cursorY += baseSize * 0.86f
            canvas.drawText(title, centerX, cursorY, titlePaint)
            cursorY += lineGap
        }
        if (hasSubtitle) {
            cursorY += subtitlePaint.textSize * 0.88f
            canvas.drawText(subtitle, centerX, cursorY, subtitlePaint)
        }
    }
}
