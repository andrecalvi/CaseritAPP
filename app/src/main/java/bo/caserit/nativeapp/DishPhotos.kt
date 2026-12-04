// app/src/main/java/bo/caserit/nativeapp/DishPhotos.kt
package bo.caserit.nativeapp

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.ImageView
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.util.UUID
import java.util.concurrent.Executors

internal fun photoSampleSize(width: Int, height: Int): Int {
    require(width > 0 && height > 0)
    var sample = 1
    while ((width - 1) / sample + 1 > 1600 || (height - 1) / sample + 1 > 1600) sample *= 2
    return sample
}

class DishPhotos(private val context: Context) {
    private val pool = Executors.newFixedThreadPool(2)
    private val main = Handler(Looper.getMainLooper())
    private val cache = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val localDir = File(context.filesDir, "dish-photos").apply { mkdirs() }
    fun prepare(uri: Uri): ByteArray {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "No se puede leer esta imagen. Prueba con una foto JPEG o PNG." }
        val sample = photoSampleSize(bounds.outWidth, bounds.outHeight)
        val decoded = context.contentResolver.openInputStream(uri).use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: error("No se pudo abrir la foto.")
        val orientation = runCatching { context.contentResolver.openInputStream(uri).use {
            android.media.ExifInterface(it!!).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)
        } }.getOrDefault(1)
        val transform = android.graphics.Matrix().apply {
            when (orientation) {
                2 -> setScale(-1f, 1f)
                3 -> setRotate(180f)
                4 -> setScale(1f, -1f)
                5 -> { setRotate(90f); postScale(-1f, 1f) }
                6 -> setRotate(90f)
                7 -> { setRotate(-90f); postScale(-1f, 1f) }
                8 -> setRotate(-90f)
            }
        }
        val bitmap = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, transform, true)
        if (bitmap !== decoded) decoded.recycle()
        return try {
            ByteArrayOutputStream().use { output ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 85, output)
                output.toByteArray().also { require(it.size <= 2 * 1024 * 1024) { "Elige una foto más pequeña." } }
            }
        } finally { bitmap.recycle() }
    }
    fun saveLocal(bytes: ByteArray): String {
        val name = UUID.randomUUID().toString() + ".jpg"
        File(localDir, name).writeBytes(bytes)
        return "local:$name"
    }
    fun show(view: ImageView, reference: String, base: String) {
        val key = base + reference
        view.tag = key
        cache.get(key)?.let { view.scaleType = ImageView.ScaleType.CENTER_CROP; view.setImageBitmap(it); return }
        pool.execute {
            val bitmap = runCatching {
                val bytes = if (reference.startsWith("local:") && Regex("""^local:[a-f0-9-]{36}\.jpg$""").matches(reference)) {
                    File(localDir, reference.removePrefix("local:")).readBytes()
                } else if (Regex("""^/images/[a-f0-9-]{36}\.jpg$""").matches(reference) && base.isNotEmpty()) {
                    val connection = URI(base + reference).toURL().openConnection() as HttpURLConnection
                    try {
                        connection.connectTimeout = 5000; connection.readTimeout = 8000; connection.instanceFollowRedirects = false
                        connection.inputStream.use { it.readBytesLimited(3 * 1024 * 1024) }
                    } finally { connection.disconnect() }
                } else return@runCatching null
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = 2 })
            }.getOrNull()
            if (bitmap != null) {
                cache.put(key, bitmap)
                main.post { if (view.tag == key) { view.scaleType = ImageView.ScaleType.CENTER_CROP; view.setImageBitmap(bitmap) } }
            }
        }
    }
    private fun java.io.InputStream.readBytesLimited(limit: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = read(buffer)
            if (count < 0) break
            require(output.size() + count <= limit)
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }
}
