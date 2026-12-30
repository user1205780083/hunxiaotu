package com.example.deobfuscate.util

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed class SaveResult {
    data class Success(val displayPath: String, val uri: Uri?) : SaveResult()
    data class Failure(val reason: String) : SaveResult()
}

object MediaStoreSaver {
    private const val SUB_FOLDER = "Unscramble"

    /**
     * Saves the bitmap losslessly as PNG into Pictures/Unscramble via MediaStore.
     */
    suspend fun saveBitmapAsPng(
        context: Context,
        bitmap: Bitmap,
        prefix: String = "unscramble"
    ): SaveResult = withContext(Dispatchers.IO) {
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "${prefix}_${timestamp}.png"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            saveWithMediaStoreQ(context, bitmap, fileName)
        } else {
            saveLegacy(context, bitmap, fileName)
        }
    }

    private fun saveWithMediaStoreQ(
        context: Context,
        bitmap: Bitmap,
        fileName: String
    ): SaveResult {
        val resolver = context.contentResolver
        val relativePath = "${Environment.DIRECTORY_PICTURES}/$SUB_FOLDER"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, relativePath)
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }

        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: return SaveResult.Failure("无法在相册中创建图片记录")

        return try {
            resolver.openOutputStream(uri)?.use { out ->
                val ok = bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                if (!ok) {
                    error("PNG 编码失败")
                }
            } ?: error("无法打开输出流")

            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)

            SaveResult.Success("$relativePath/$fileName", uri)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            SaveResult.Failure(e.message ?: "保存失败")
        }
    }

    @Suppress("DEPRECATION")
    private fun saveLegacy(
        context: Context,
        bitmap: Bitmap,
        fileName: String
    ): SaveResult {
        return try {
            val picturesDir = Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_PICTURES
            )
            val targetDir = File(picturesDir, SUB_FOLDER)
            if (!targetDir.exists() && !targetDir.mkdirs()) {
                return SaveResult.Failure("无法创建保存目录 Pictures/$SUB_FOLDER")
            }

            val outputFile = File(targetDir, fileName)
            FileOutputStream(outputFile).use { out ->
                val ok = bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                if (!ok) {
                    return SaveResult.Failure("PNG 编码失败")
                }
            }

            MediaScannerConnection.scanFile(
                context,
                arrayOf(outputFile.absolutePath),
                arrayOf("image/png"),
                null
            )

            SaveResult.Success("Pictures/$SUB_FOLDER/$fileName", Uri.fromFile(outputFile))
        } catch (e: Exception) {
            SaveResult.Failure(e.message ?: "保存失败（请检查存储权限）")
        }
    }
}
