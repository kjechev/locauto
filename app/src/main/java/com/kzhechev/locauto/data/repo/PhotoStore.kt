package com.kzhechev.locauto.data.repo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max

/** Photos live in app-internal storage; the database keeps only the file name. Files never change. */
@Singleton
class PhotoStore @Inject constructor(@param:ApplicationContext private val context: Context) {
    val directory: File get() = File(context.filesDir, "photos").apply { mkdirs() }

    fun file(name: String): File = File(directory, name)

    /** Target for the system camera app. The name survives process death, so it can be saved. */
    fun newCameraTarget(): Uri {
        val dir = File(context.cacheDir, "camera").apply { mkdirs() }
        val file = File(dir, "${UUID.randomUUID()}.jpg")
        return FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    }

    /** Copies an image in, downscaled and upright. Returns its file name. */
    @Throws(IOException::class)
    suspend fun import(uri: Uri): String = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        fun open() = resolver.openInputStream(uri) ?: throw IOException("Cannot open image")

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open().use { BitmapFactory.decodeStream(it, null, bounds) }
        val longEdge = max(bounds.outWidth, bounds.outHeight)
        if (longEdge <= 0) throw IOException("Not an image")

        var sample = 1
        while (longEdge / (sample * 2) >= MAX_EDGE) sample *= 2
        val decoded = open().use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: throw IOException("Not an image")
        val rotation = open().use { ExifInterface(it).rotationDegrees }

        val scale = (MAX_EDGE.toFloat() / max(decoded.width, decoded.height)).coerceAtMost(1f)
        val matrix = Matrix().apply {
            postScale(scale, scale)
            postRotate(rotation.toFloat())
        }
        val result = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)

        val name = "${UUID.randomUUID()}.jpg"
        val temp = File(directory, "$name.tmp")
        try {
            temp.outputStream().use {
                if (!result.compress(Bitmap.CompressFormat.JPEG, QUALITY, it)) throw IOException("Cannot save image")
            }
            if (!temp.renameTo(file(name))) throw IOException("Cannot save image")
        } finally {
            temp.delete()
        }
        name
    }

    suspend fun delete(names: Collection<String>): Unit = withContext(Dispatchers.IO) {
        names.forEach { file(it).delete() }
    }

    private companion object {
        const val MAX_EDGE = 1600
        const val QUALITY = 80
    }
}
