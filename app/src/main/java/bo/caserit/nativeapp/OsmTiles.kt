// app/src/main/java/bo/caserit/nativeapp/OsmTiles.kt
package bo.caserit.nativeapp

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.AtomicFile
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

data class TileKey(val z: Int, val x: Int, val y: Int) {
    val name get() = z.toString() + "_" + x + "_" + y
}
data class TileResult(val bitmap: Bitmap, val stale: Boolean)

class OsmTiles(context: Context) {
    private val directory = File(context.cacheDir, "osm_tiles").apply { mkdirs() }
    @Volatile private var backoffUntil = 0L
    fun load(key: TileKey): TileResult {
        require(key.z in 0..19 && key.x in 0 until (1 shl key.z) && key.y in 0 until (1 shl key.z))
        val tileFile = File(directory, key.name + ".png")
        val metadataFile = File(directory, key.name + ".json")
        val metadata = runCatching { JSONObject(metadataFile.readText()) }.getOrDefault(JSONObject())
        val cached = if (tileFile.exists()) BitmapFactory.decodeFile(tileFile.path) else null
        val expiry = metadata.optLong("expires", tileFile.lastModified() + WEEK)
        val now = System.currentTimeMillis()
        if (cached != null && now < expiry) return TileResult(cached, false)
        if (now < backoffUntil) {
            if (cached != null) return TileResult(cached, true)
            throw IOException("El servicio de mapas pidió esperar. Reintenta dentro de un minuto.")
        }
        val connection = URL(BASE + "/" + key.z + "/" + key.x + "/" + key.y + ".png").openConnection() as HttpURLConnection
        connection.connectTimeout = 10000; connection.readTimeout = 15000
        connection.setRequestProperty("User-Agent", "CaseritAPP-Native/1.0 (Android; bo.caserit.nativeapp)")
        connection.setRequestProperty("Accept", "image/png")
        if (cached != null) {
            metadata.text("etag").takeIf { it.isNotEmpty() }?.let { connection.setRequestProperty("If-None-Match", it) }
            metadata.text("modified").takeIf { it.isNotEmpty() }?.let { connection.setRequestProperty("If-Modified-Since", it) }
        }
        try {
            val code = connection.responseCode
            if (code == 429 || code == 403 || code == 503) {
                val seconds = connection.getHeaderField("Retry-After")?.toLongOrNull()?.coerceIn(60, 86400) ?: 60
                backoffUntil = now + seconds * 1000
            }
            if (code != 200 && code != 304) throw IOException("Mapa no disponible (HTTP " + code + ").")
            val control = connection.getHeaderField("Cache-Control").orEmpty().lowercase()
            val maxAge = Regex("""(?:^|,)\s*max-age=(\d+)""").find(control)?.groupValues?.get(1)?.toLongOrNull()
            val expiresHeader = runCatching {
                ZonedDateTime.parse(connection.getHeaderField("Expires"), DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
            }.getOrNull()
            val age = connection.getHeaderField("Age")?.toLongOrNull()?.coerceAtLeast(0) ?: 0
            val expires = when {
                "no-cache" in control || "no-store" in control -> now
                maxAge != null -> now + (maxAge.coerceAtMost(31536000) - age).coerceAtLeast(0) * 1000
                expiresHeader != null -> expiresHeader
                else -> now + WEEK
            }
            val meta = obj("expires" to expires,
                "etag" to (connection.getHeaderField("ETag") ?: metadata.text("etag")),
                "modified" to (connection.getHeaderField("Last-Modified") ?: metadata.text("modified")))
            if (code == 304) {
                if (cached == null) throw IOException("Respuesta de mapa sin imagen local.")
                if ("no-store" in control) { tileFile.delete(); metadataFile.delete() }
                else runCatching { save(metadataFile, meta.toString().toByteArray()) }
                return TileResult(cached, false)
            }
            val bytes = connection.inputStream.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (output.size() + count > 2 * 1024 * 1024) throw IOException("Mosaico demasiado grande.")
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            }
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: throw IOException("Imagen de mapa inválida.")
            if ("no-store" !in control) {
                runCatching { save(tileFile, bytes); save(metadataFile, meta.toString().toByteArray()) }
            } else {
                tileFile.delete(); metadataFile.delete()
            }
            return TileResult(bitmap, false)
        } catch (e: Exception) {
            if (cached != null) return TileResult(cached, true)
            throw e
        } finally { connection.disconnect() }
    }
    fun prune() {
        val files = directory.listFiles()?.filter { it.extension == "png" } ?: return
        var size = files.sumOf { it.length() }
        if (size <= 64L * 1024 * 1024) return
        val now = System.currentTimeMillis()
        files.sortedBy { it.lastModified() }.forEach { f ->
            if (size <= 64L * 1024 * 1024) return
            val metadata = File(directory, f.nameWithoutExtension + ".json")
            val expiry = runCatching { JSONObject(metadata.readText()).optLong("expires") }.getOrDefault(f.lastModified() + WEEK)
            if (now > maxOf(expiry, f.lastModified() + WEEK)) {
                val length = f.length()
                if (f.delete()) { size -= length; metadata.delete() }
            }
        }
    }
    private fun save(file: File, bytes: ByteArray) {
        val atomic = AtomicFile(file)
        val stream = atomic.startWrite()
        try { stream.write(bytes); atomic.finishWrite(stream) }
        catch (e: Exception) { atomic.failWrite(stream); throw e }
    }
    companion object {
        const val BASE = "https://tile.openstreetmap.org"
        private const val WEEK = 7L * 24 * 60 * 60 * 1000
    }
}
