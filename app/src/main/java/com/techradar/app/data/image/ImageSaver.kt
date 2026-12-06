package com.techradar.app.data.image

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

data class DownloadedImage(val bytes: ByteArray, val mimeType: String)

/**
 * Downloads the original image bytes (not the decoded thumbnail shown in the feed) and
 * writes them to the gallery on Android 10+. Older releases use the system document picker
 * from the viewer, which avoids both a storage permission and deprecated file APIs.
 */
object ImageSaver {

    private const val MAX_BYTES = 25 * 1024 * 1024
    private const val BUFFER_BYTES = 16 * 1024

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(45, TimeUnit.SECONDS)
            .build()
    }

    suspend fun download(url: String): DownloadedImage? = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "TechRadar/1.0 (Android)")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val mime = response.header("Content-Type")
                    ?.substringBefore(';')
                    ?.trim()
                    ?.lowercase()
                    ?.takeIf { it.startsWith("image/") }
                    ?: mimeFromUrl(url)
                    ?: return@use null
                val body = response.body
                if (body.contentLength() > MAX_BYTES) return@use null
                val output = ByteArrayOutputStream()
                var total = 0
                body.byteStream().use { input ->
                    val buffer = ByteArray(BUFFER_BYTES)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > MAX_BYTES) return@use null
                        output.write(buffer, 0, read)
                    }
                }
                val bytes = output.toByteArray()
                if (bytes.isEmpty()) null else DownloadedImage(bytes, mime)
            }
        }.getOrNull()
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    suspend fun saveToGallery(
        context: Context,
        image: DownloadedImage,
        fileName: String,
    ): Boolean = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, image.mimeType)
            put(
                MediaStore.Images.Media.RELATIVE_PATH,
                "${Environment.DIRECTORY_PICTURES}/TechRadar",
            )
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: return@withContext false
        runCatching {
            resolver.openOutputStream(uri)?.use { it.write(image.bytes) }
                ?: throw IOException("could not open gallery output")
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            true
        }.getOrElse {
            runCatching { resolver.delete(uri, null, null) }
            false
        }
    }

    suspend fun writeToDocument(context: Context, uri: Uri, bytes: ByteArray): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } != null
            }.getOrDefault(false)
        }

    fun fileName(mimeType: String, url: String): String =
        "techradar-${System.currentTimeMillis()}.${extension(mimeType, url)}"

    private fun extension(mimeType: String, url: String): String {
        val fromMime = when (mimeType.lowercase()) {
            "image/jpeg" -> "jpg"
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/gif" -> "gif"
            "image/avif" -> "avif"
            "image/heic" -> "heic"
            "image/heif" -> "heif"
            "image/bmp" -> "bmp"
            else -> null
        }
        if (fromMime != null) return fromMime
        val fromUrl = runCatching { java.net.URI(url).path }
            .getOrNull()
            ?.substringAfterLast('.', "")
            ?.lowercase()
        return if (fromUrl in IMAGE_EXTENSIONS) fromUrl ?: "jpg" else "jpg"
    }

    private fun mimeFromUrl(url: String): String? {
        val extension = runCatching { java.net.URI(url).path }
            .getOrNull()
            ?.substringAfterLast('.', "")
            ?.lowercase()
        return when (extension) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "avif" -> "image/avif"
            "heic" -> "image/heic"
            "heif" -> "image/heif"
            "bmp" -> "image/bmp"
            else -> null
        }
    }

    private val IMAGE_EXTENSIONS = setOf(
        "jpg", "jpeg", "png", "webp", "gif", "avif", "heic", "heif", "bmp",
    )
}
