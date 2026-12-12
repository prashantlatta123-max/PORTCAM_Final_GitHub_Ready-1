package com.sarotech.portcam

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.OutputStream

object GallerySaver {

    suspend fun savePortraitToGallery(
        context: Context,
        bitmap: Bitmap,
        fileNamePrefix: String = "PORTCAM_Sarotech"
    ): Result<Uri> = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            val timestamp = System.currentTimeMillis()
            val displayName = "${fileNamePrefix}_$timestamp.jpg"

            val contentValues = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(
                        MediaStore.MediaColumns.RELATIVE_PATH,
                        "${Environment.DIRECTORY_PICTURES}/PORTCAM"
                    )
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }

            val collectionUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            }

            val itemUri = resolver.insert(collectionUri, contentValues)
                ?: return@withContext Result.failure(IllegalStateException("MediaStore insert failed"))

            val outputStream: OutputStream? = resolver.openOutputStream(itemUri)
            if (outputStream == null) {
                resolver.delete(itemUri, null, null)
                return@withContext Result.failure(IllegalStateException("Failed to open output stream"))
            }

            outputStream.use { out ->
                val compressed = bitmap.compress(Bitmap.CompressFormat.JPEG, 98, out)
                if (!compressed) {
                    throw IllegalStateException("Bitmap JPEG compression failed")
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                contentValues.clear()
                contentValues.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(itemUri, contentValues, null, null)
            }

            Result.success(itemUri)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
