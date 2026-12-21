package com.paintedmap.data.repository

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Singleton
class RegionPhotoRepo @Inject constructor(
    @ApplicationContext private val context: Context
) {
    suspend fun saveRegionPhoto(userId: Int, regionId: String, uri: Uri): String? =
        withContext(Dispatchers.IO) {
            if (uri.scheme != ContentResolver.SCHEME_CONTENT) return@withContext null

            runCatching {
                val dir = File(context.filesDir, "region_photos").apply { mkdirs() }
                val targetFile = File(dir, "user_${userId}_region_${regionId}.jpg")

                val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                    readLimited(input, maxBytes = 10 * 1024 * 1024)
                } ?: return@runCatching null

                val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOptions)
                if (boundsOptions.outWidth <= 0 || boundsOptions.outHeight <= 0) {
                    return@runCatching null
                }

                val sampleSize = calculateInSampleSize(boundsOptions, reqWidth = 512, reqHeight = 512)
                val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOptions)
                    ?: return@runCatching null

                FileOutputStream(targetFile).use { output ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 85, output)
                }
                bitmap.recycle()

                targetFile.absolutePath
            }.getOrNull()
        }

    private fun readLimited(input: InputStream, maxBytes: Int): ByteArray {
        val buffer = ByteArrayOutputStream()
        val chunk = ByteArray(8192)
        var totalRead = 0
        while (true) {
            val read = input.read(chunk)
            if (read == -1) break
            totalRead += read
            if (totalRead > maxBytes) {
                throw IllegalArgumentException("File exceeds maximum allowed size")
            }
            buffer.write(chunk, 0, read)
        }
        return buffer.toByteArray()
    }

    private fun calculateInSampleSize(
        options: BitmapFactory.Options,
        reqWidth: Int,
        reqHeight: Int
    ): Int {
        var inSampleSize = 1
        if (options.outHeight > reqHeight || options.outWidth > reqWidth) {
            val halfHeight = options.outHeight / 2
            val halfWidth = options.outWidth / 2
            while (halfHeight / inSampleSize >= reqHeight && halfWidth / inSampleSize >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return inSampleSize
    }
}