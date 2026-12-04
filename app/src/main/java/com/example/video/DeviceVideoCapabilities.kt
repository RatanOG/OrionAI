package com.example.video

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaCodecList
import android.media.MediaFormat
import android.net.Uri
import android.os.Build

data class DeviceVideoProfile(
    val isLowRamDevice: Boolean,
    val totalRamMb: Long,
    val supports720p: Boolean,
    val supports1080p: Boolean,
    val recommendedResolution: String,
    val recommendedFps: Int,
    val hardwareSummary: String
)

object DeviceVideoCapabilities {

    fun inspect(context: Context): DeviceVideoProfile {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val totalRamMb = (memInfo.totalMem / (1024L * 1024L)).coerceAtLeast(512L)
        val lowRam = (am?.isLowRamDevice == true) || totalRamMb < 2500L

        var codecSupports720p = true
        var codecSupports1080p = false

        try {
            val codecList = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            for (info in codecList.codecInfos) {
                if (!info.isEncoder) continue
                if (info.supportedTypes.none { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, ignoreCase = true) }) continue
                val caps = runCatching {
                    info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC).videoCapabilities
                }.getOrNull() ?: continue

                if (caps.isSizeSupported(1280, 720)) codecSupports720p = true
                if (caps.isSizeSupported(1920, 1080)) {
                    codecSupports1080p = true
                    break
                }
            }
        } catch (_: Exception) {
            codecSupports1080p = !lowRam && totalRamMb >= 3072L
        }

        // Guard Android 10 & low-RAM devices from OOM during 1080p encoding
        val allow1080p = codecSupports1080p && !lowRam && totalRamMb >= 3000L
        val recommendedRes = when {
            lowRam -> "480p"
            allow1080p && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> "720p"
            else -> "720p"
        }
        val recommendedFps = if (lowRam) 12 else 18

        val summary = buildString {
            append(if (allow1080p) "H.264 720p & 1080p Ready" else "H.264 720p Safe Mode")
            append(" • ${totalRamMb / 1024.0}".take(16))
            append(String.format(" (%.1f GB RAM", totalRamMb / 1024.0))
            if (lowRam) append(", Low-RAM Optimized")
            append(")")
        }

        return DeviceVideoProfile(
            isLowRamDevice = lowRam,
            totalRamMb = totalRamMb,
            supports720p = codecSupports720p,
            supports1080p = allow1080p,
            recommendedResolution = recommendedRes,
            recommendedFps = recommendedFps,
            hardwareSummary = if (allow1080p) {
                String.format("Hardware H.264: 720p & 1080p Ready (%.1f GB RAM)", totalRamMb / 1024.0)
            } else {
                String.format("Low-RAM / Android 10 Safe Mode: Up to 720p (%.1f GB RAM)", totalRamMb / 1024.0)
            }
        )
    }

    /**
     * Memory-safe sampled bitmap decoder for low-RAM devices (prevents OOM on 4K photos).
     */
    fun decodeSampledBitmapFromFile(
        path: String,
        reqWidth: Int,
        reqHeight: Int,
        preferRgb565: Boolean = false
    ): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val options = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, reqWidth, reqHeight)
            inPreferredConfig = if (preferRgb565) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
        }
        return runCatching { BitmapFactory.decodeFile(path, options) }.getOrNull()
    }

    fun decodeSampledBitmapFromUri(
        context: Context,
        uri: Uri,
        reqWidth: Int,
        reqHeight: Int
    ): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val options = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, reqWidth, reqHeight)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        }.getOrNull()
    }

    fun calculateInSampleSize(rawWidth: Int, rawHeight: Int, reqWidth: Int, reqHeight: Int): Int {
        var inSampleSize = 1
        if (rawHeight > reqHeight || rawWidth > reqWidth) {
            val halfHeight = rawHeight / 2
            val halfWidth = rawWidth / 2
            while ((halfHeight / inSampleSize) >= reqHeight && (halfWidth / inSampleSize) >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }
}
