package com.example.deobfuscate.algorithm

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

data class DecodedImage(
    val bitmap: Bitmap,
    val originalWidth: Int,
    val originalHeight: Int,
    val wasDownsampled: Boolean,
    val downsampleReason: String? = null
)

object ImageCodec {

    /**
     * Loads a bitmap at exact 1:1 original resolution as a software ARGB_8888 Bitmap.
     *
     * IMPORTANT for pixel-level image deobfuscation:
     * Never downsample or interpolate before unscrambling by default, because any scaling
     * destroys exact pixel positions and causes severe blur/misalignment.
     * Downsampling is triggered ONLY if decoding at full original resolution actually throws
     * OutOfMemoryError.
     */
    suspend fun loadBitmapSafely(
        context: Context,
        uri: Uri
    ): DecodedImage = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val mimeType = try {
            resolver.getType(uri)
        } catch (_: Exception) {
            null
        }

        // Verify URI is readable before decoding so error messages stay accurate.
        try {
            val probeStream = resolver.openInputStream(uri)
                ?: throw IOException("系统未能打开图片流（MIME: ${mimeType ?: "未知"}，URI: $uri）")
            probeStream.close()
        } catch (e: SecurityException) {
            throw IOException("没有读取该图片的权限：${e.message ?: "SecurityException"}", e)
        } catch (e: Exception) {
            throw IOException("无法打开所选图片：${e.message ?: e.javaClass.simpleName}", e)
        }

        val decoded = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            var firstError: Throwable? = null
            var oomTriggered = false
            try {
                decodeWithImageDecoderFullRes(context, uri)
            } catch (e: Throwable) {
                firstError = e
                oomTriggered = e is OutOfMemoryError
                null
            } ?: try {
                decodeWithBitmapFactory(
                    context = context,
                    uri = uri,
                    initialSampleSize = if (oomTriggered) 2 else 1,
                    initialOomTriggered = oomTriggered
                )
            } catch (fallbackError: Throwable) {
                val primaryMsg = firstError?.let { "${it.javaClass.simpleName}: ${it.message}" } ?: "未知"
                val fallbackMsg = "${fallbackError.javaClass.simpleName}: ${fallbackError.message}"
                throw IOException(
                    "图片解码失败（格式: ${mimeType ?: "未知"}）\n主解码器: $primaryMsg\n兜底解码器: $fallbackMsg",
                    fallbackError
                )
            }
        } else {
            try {
                decodeWithBitmapFactory(
                    context = context,
                    uri = uri,
                    initialSampleSize = 1,
                    initialOomTriggered = false
                )
            } catch (e: Throwable) {
                throw IOException(
                    "图片解码失败（格式: ${mimeType ?: "未知"}）：${e.message ?: e.javaClass.simpleName}",
                    e
                )
            }
        }

        val softwareBitmap = ensureSoftwareArgb8888(decoded.bitmap)
        DecodedImage(
            bitmap = softwareBitmap,
            originalWidth = decoded.originalWidth,
            originalHeight = decoded.originalHeight,
            wasDownsampled = decoded.wasDownsampled,
            downsampleReason = decoded.downsampleReason
        )
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun decodeWithImageDecoderFullRes(
        context: Context,
        uri: Uri
    ): DecodedImage {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        var origW = 0
        var origH = 0

        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            origW = info.size.width
            origH = info.size.height

            // Do NOT call decoder.setTargetSize(...) here: preserve 1:1 original pixel resolution.
            // Force software bitmap so Bitmap.getPixels() never throws IllegalStateException.
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = false
        }

        if (origW <= 0 || origH <= 0) {
            throw IOException("ImageDecoder 读取到的图片尺寸无效（${origW}×${origH}）")
        }

        val wasScaled = bitmap.width != origW || bitmap.height != origH
        return DecodedImage(
            bitmap = bitmap,
            originalWidth = origW,
            originalHeight = origH,
            wasDownsampled = wasScaled,
            downsampleReason = if (wasScaled) "解码器返回的尺寸与原图信息不一致" else null
        )
    }

    private fun decodeWithBitmapFactory(
        context: Context,
        uri: Uri,
        initialSampleSize: Int,
        initialOomTriggered: Boolean
    ): DecodedImage {
        val resolver = context.contentResolver

        // Note: decodeStream with inJustDecodeBounds=true ALWAYS returns null by design!
        // Do NOT treat a null return value from this call as an error.
        val boundsOptions = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
            inScaled = false
        }
        val boundsStream = resolver.openInputStream(uri)
            ?: throw IOException("无法打开图片流以读取尺寸")
        boundsStream.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOptions)
        }

        val origW = boundsOptions.outWidth
        val origH = boundsOptions.outHeight
        if (origW <= 0 || origH <= 0) {
            throw IOException(
                "图片格式不支持或文件已损坏（MIME: ${boundsOptions.outMimeType ?: "未知"}，尺寸: ${origW}×${origH}）"
            )
        }

        var sampleSize = initialSampleSize.coerceAtLeast(1)
        var rawBitmap: Bitmap? = null
        var lastOom: OutOfMemoryError? = null
        var oomHappened = initialOomTriggered

        // Always start at 1:1 original resolution unless caller already hit OOM.
        // Only increase inSampleSize if OutOfMemoryError is actually thrown.
        while (rawBitmap == null && sampleSize <= 16) {
            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inScaled = false
                inDensity = 0
                inTargetDensity = 0
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inMutable = false
            }
            val decodeStream = resolver.openInputStream(uri)
                ?: throw IOException("重新打开图片流失败")
            try {
                rawBitmap = decodeStream.use { stream ->
                    BitmapFactory.decodeStream(stream, null, decodeOptions)
                }
                if (rawBitmap == null) {
                    throw IOException("BitmapFactory 解码返回空值（可能为不支持的编码格式）")
                }
            } catch (e: OutOfMemoryError) {
                lastOom = e
                oomHappened = true
                sampleSize *= 2
            }
        }

        val decoded = rawBitmap
            ?: throw IOException("内存不足，无法解码该图片", lastOom)

        val oriented = applyExifOrientation(context, uri, decoded)
        val wasDownsampled = sampleSize > 1 ||
            (oriented.width < origW && oriented.height < origH && oriented.width * oriented.height < origW * origH)
        val reason = if (wasDownsampled && oomHappened) {
            "原图分辨率过大导致内存不足（OOM），已降采样 ${sampleSize} 倍以防止闪退"
        } else {
            null
        }

        return DecodedImage(
            bitmap = oriented,
            originalWidth = origW,
            originalHeight = origH,
            wasDownsampled = wasDownsampled,
            downsampleReason = reason
        )
    }

    private fun ensureSoftwareArgb8888(bitmap: Bitmap): Bitmap {
        val isHardware = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            bitmap.config == Bitmap.Config.HARDWARE
        if (!isHardware && bitmap.config == Bitmap.Config.ARGB_8888) {
            return bitmap
        }
        return bitmap.copy(Bitmap.Config.ARGB_8888, false).also { copied ->
            if (copied !== bitmap && !bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
    }

    private fun applyExifOrientation(context: Context, uri: Uri, bitmap: Bitmap): Bitmap {
        val orientation = try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            else -> return bitmap
        }

        return try {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true).also {
                if (it !== bitmap && !bitmap.isRecycled) {
                    bitmap.recycle()
                }
            }
        } catch (_: OutOfMemoryError) {
            bitmap
        }
    }
}
