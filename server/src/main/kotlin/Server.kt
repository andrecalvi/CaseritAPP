// server/src/main/kotlin/Server.kt
package bo.caserit.server

import bo.caserit.nativeapp.*
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import org.json.JSONObject
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.imageio.ImageIO

class Disk(private val directory: Path) : MarketPersistence {
    private val file = directory.resolve("market.json")
    init { Files.createDirectories(directory) }
    override fun read(): String = if (Files.exists(file)) Files.readString(file) else
        """{"version":1,"currentUserId":null,"users":[],"businesses":[],"products":[],"payments":[],"orders":[],"audit":[],"notifications":[]}"""
    override fun write(value: String) {
        val temp = directory.resolve("market.json.tmp")
        java.io.FileOutputStream(temp.toFile()).use { it.write(value.toByteArray(Charsets.UTF_8)); it.fd.sync() }
        Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }
}

object Passwords {
    private fun derive(password: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, 210_000, 256)
        return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
        finally { spec.clearPassword() }
    }
    fun hash(password: String): String {
        require(password.length in 10..128) { "Usa una contraseña de 10 a 128 caracteres." }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        return Base64.getEncoder().encodeToString(salt) + ":" + Base64.getEncoder().encodeToString(derive(password, salt))
    }
    fun matches(password: String, hash: String): Boolean = runCatching {
        require(password.length <= 128)
        val parts = hash.split(':')
        MessageDigest.isEqual(derive(password, Base64.getDecoder().decode(parts[0])), Base64.getDecoder().decode(parts[1]))
    }.getOrDefault(false)
}

fun persistenceFor(directory: Path): MarketPersistence {
    val settings = DatabaseSettings.load(directory) ?: return Disk(directory)
    return PostgresPersistence(settings, directory.resolve("market.json"))
}

class ApiServer(directory: Path, host: String = "127.0.0.1", port: Int = 8080) : AutoCloseable {
    private val storage = persistenceFor(directory)
    private val market = Market(storage)
    private val images = directory.resolve("images").also { Files.createDirectories(it) }
    private val lockChannel = java.nio.channels.FileChannel.open(directory.resolve("server.lock"),
        java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.WRITE)
    private val fileLock = lockChannel.tryLock() ?: error("Ya hay un servidor usando esta carpeta de datos.")
    private data class Session(val userId: String, val expires: Instant, val authVersion: Long)
    private val sessions = ConcurrentHashMap<String, Session>()
    private val attempts = ConcurrentHashMap<String, Pair<Long, Int>>()
    private val workers = Executors.newFixedThreadPool(8)
    private val http = HttpServer.create(InetSocketAddress(host, port), 64)
    val port: Int get() = http.address.port
    init {
        market.load()
        http.executor = workers
        http.createContext("/") { exchange ->
            try { handle(exchange) }
            catch (e: ApiError) { respond(exchange, e.code, obj("error" to e.message)) }
            catch (e: IllegalArgumentException) { respond(exchange, 400, obj("error" to (e.message ?: "Datos inválidos."))) }
            catch (e: org.json.JSONException) { respond(exchange, 400, obj("error" to "JSON inválido.")) }
            catch (e: Exception) {
                System.err.println("API: ${e.javaClass.simpleName}: ${e.message}")
                respond(exchange, 409, obj("error" to "No se pudo completar la operación. Actualiza los datos e inténtalo de nuevo."))
            } finally { exchange.close() }
        }
    }
    fun start() { http.start() }
    override fun close() {
        http.stop(0); workers.shutdownNow()
        (storage as? AutoCloseable)?.let { runCatching { it.close() } }
        fileLock.release(); lockChannel.close()
    }
    private class ApiError(val code: Int, message: String) : RuntimeException(message)
    private fun token(x: HttpExchange) = x.requestHeaders.getFirst("Authorization")?.removePrefix("Bearer ") ?: ""
    private fun actor(x: HttpExchange, required: Boolean = true): String? {
        val token = token(x)
        val session = sessions[token]
        if (session != null && session.expires.isAfter(Instant.now())) {
            val identity = market.sessionIdentity(session.userId)
            if (identity != null && !identity.optBoolean("disabled") && identity.optLong("authVersion") == session.authVersion) return session.userId
        }
        if (token.isNotEmpty()) sessions.remove(token)
        if (required || token.isNotEmpty()) throw ApiError(401, "Tu sesión terminó. Vuelve a iniciar sesión.")
        return null
    }
    private fun loginResult(id: String, authVersion: Long = 0): JSONObject {
        val identity = market.sessionIdentity(id) ?: throw ApiError(401, "Cuenta no disponible.")
        if (identity.optBoolean("disabled") || identity.optLong("authVersion") != authVersion) throw ApiError(401, "La cuenta cambió. Vuelve a iniciar sesión.")
        sessions.entries.removeIf { !it.value.expires.isAfter(Instant.now()) }
        val token = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also { SecureRandom().nextBytes(it) })
        sessions[token] = Session(id, Instant.now().plusSeconds(7 * 86400), authVersion)
        return obj("token" to token, "state" to market.sessionView(id))
    }
    private fun authLimit(x: HttpExchange) {
        val minute = System.currentTimeMillis() / 60000
        attempts.entries.removeIf { it.value.first < minute }
        val key = x.remoteAddress.address.hostAddress
        val count = attempts.compute(key) { _, old -> minute to (if (old?.first == minute) old.second + 1 else 1) }!!.second
        if (count > 20) throw ApiError(429, "Demasiados intentos. Espera un minuto.")
    }
    private fun bytes(x: HttpExchange, limit: Int): ByteArray {
        val data = x.requestBody.readNBytes(limit + 1)
        if (data.size > limit) throw ApiError(413, "El archivo es demasiado grande.")
        return data
    }
    private fun body(x: HttpExchange) = JSONObject(String(bytes(x, 256 * 1024), Charsets.UTF_8))
    private fun respond(x: HttpExchange, code: Int, value: JSONObject) {
        val bytes = value.toString().toByteArray(Charsets.UTF_8)
        x.responseHeaders.set("Content-Type", "application/json; charset=utf-8")
        x.responseHeaders.set("Cache-Control", "no-store")
        x.sendResponseHeaders(code, bytes.size.toLong())
        x.responseBody.use { it.write(bytes) }
    }
    private fun verifyStoredImage(command: String, args: JSONObject) {
        val keys = when (command) {
            "saveProduct" -> listOf("image")
            "saveBusiness" -> listOf("image", "qr")
            "submitPayment" -> listOf("receipt")
            "placeOrder" -> listOf("paymentReceipt")
            else -> return
        }
        keys.map { args.text(it) }.filter { it.isNotEmpty() }.forEach { reference ->
            require(Regex("""^/images/[a-f0-9-]{36}\.jpg$""").matches(reference) &&
                Files.exists(images.resolve(reference.substringAfterLast('/')))) { "Sube primero una imagen válida." }
        }
    }
    private fun handle(x: HttpExchange) {
        val path = x.requestURI.path
        val method = x.requestMethod
        when {
            path == "/health" && method == "GET" -> respond(x, 200, obj("service" to "caserit", "version" to 1))
            path == "/api/state" && method == "GET" -> respond(x, 200, market.sessionView(actor(x, false)))
            path == "/api/register" && method == "POST" -> {
                authLimit(x)
                val a = body(x)
                val id = market.registerAccount(a.text("name"), a.text("email"), a.text("role"), Passwords.hash(a.text("password")))
                respond(x, 201, loginResult(id))
            }
            path == "/api/login" && method == "POST" -> {
                authLimit(x)
                val a = body(x)
                val account = market.account(a.text("email"))
                if (account == null || !Passwords.matches(a.text("password"), account.text("credential")))
                    throw ApiError(401, "Correo o contraseña incorrectos.")
                if (account.optBoolean("disabled")) throw ApiError(403, "Tu cuenta está desactivada. Contacta al administrador.")
                respond(x, 200, loginResult(account.text("id"), account.optLong("authVersion")))
            }
            path == "/api/logout" && method == "POST" -> { sessions.remove(token(x)); respond(x, 200, market.sessionView(null)) }
            path == "/api/admin/users" && method == "POST" -> {
                val adminId = actor(x)!!
                if (market.sessionIdentity(adminId)?.text("role") != "admin") throw ApiError(403, "Solo el administrador puede gestionar usuarios.")
                val a = body(x)
                val credential = if (a.text("id").isEmpty() || a.text("password").isNotEmpty()) Passwords.hash(a.text("password")) else null
                respond(x, 200, market.adminSaveAccount(adminId, a, credential))
            }
            path == "/api/action" && method == "POST" -> {
                val userId = actor(x)!!
                val a = body(x)
                val args = a.getJSONObject("args")
                verifyStoredImage(a.text("command"), args)
                respond(x, 200, market.sessionAction(userId, a.text("command"), args))
            }
            path == "/api/images" && method == "POST" -> {
                val id = actor(x)!!
                require(market.sessionView(id).getJSONObject("user").text("role") in listOf("owner", "client")) {
                    "Inicia sesión para subir fotos."
                }
                val raw = bytes(x, 2 * 1024 * 1024)
                val name = UUID.randomUUID().toString() + ".jpg"
                ImageIO.createImageInputStream(raw.inputStream()).use { input ->
                    val readers = ImageIO.getImageReaders(input)
                    require(readers.hasNext()) { "Selecciona una imagen JPEG o PNG." }
                    val reader = readers.next()
                    try {
                        reader.input = input
                        require(reader.getWidth(0) in 1..1600 && reader.getHeight(0) in 1..1600) { "La foto debe medir hasta 1600 píxeles." }
                        val decoded = reader.read(0)
                        val rgb = java.awt.image.BufferedImage(decoded.width, decoded.height, java.awt.image.BufferedImage.TYPE_INT_RGB)
                        rgb.createGraphics().let { g -> g.color = java.awt.Color.WHITE; g.fillRect(0, 0, rgb.width, rgb.height); g.drawImage(decoded, 0, 0, null); g.dispose() }
                        require(ImageIO.write(rgb, "jpg", images.resolve(name).toFile()))
                    } finally { reader.dispose() }
                }
                respond(x, 201, obj("image" to "/images/$name"))
            }
            method == "GET" && Regex("""^/images/[a-f0-9-]{36}\.jpg$""").matches(path) -> {
                val file = images.resolve(path.substringAfterLast('/'))
                if (!Files.exists(file)) throw ApiError(404, "Foto no disponible.")
                x.responseHeaders.set("Content-Type", "image/jpeg")
                x.responseHeaders.set("X-Content-Type-Options", "nosniff")
                x.responseHeaders.set("Cache-Control", "public, max-age=31536000, immutable")
                x.sendResponseHeaders(200, Files.size(file))
                x.responseBody.use { Files.copy(file, it) }
            }
            else -> throw ApiError(404, "Ruta no encontrada.")
        }
    }
}

fun bootstrapInitialAdmin(directory: Path, name: String, email: String, password: String): String {
    Files.createDirectories(directory)
    java.nio.channels.FileChannel.open(directory.resolve("server.lock"), java.nio.file.StandardOpenOption.CREATE,
        java.nio.file.StandardOpenOption.WRITE).use { channel ->
        val lock = try { channel.tryLock() } catch (_: java.nio.channels.OverlappingFileLockException) { null }
        require(lock != null) { "Detén primero el servidor para crear el administrador inicial." }
        lock.use {
            val storage = persistenceFor(directory)
            try { return Market(storage).bootstrapAdmin(name, email, Passwords.hash(password)) }
            finally { (storage as? AutoCloseable)?.let { closeable -> runCatching { closeable.close() } } }
        }
    }
}

fun main(args: Array<String>) {
    val directory = Path.of(System.getenv("CASERIT_DATA") ?: "server/data").toAbsolutePath()
    if (args.contentEquals(arrayOf("--create-admin"))) {
        try {
            val console = System.console() ?: error("Abre crear-administrador.bat desde una terminal de Windows para introducir la contraseña en privado.")
            val email = console.readLine("Correo del administrador [admin@caserit.app]: ").trim().ifEmpty { "admin@caserit.app" }
            val name = console.readLine("Nombre [Administración]: ").trim().ifEmpty { "Administración" }
            val password = console.readPassword("Contraseña (10 a 128 caracteres): ")
            val confirmation = console.readPassword("Repite la contraseña: ")
            try {
                require(password.contentEquals(confirmation)) { "Las contraseñas no coinciden." }
                bootstrapInitialAdmin(directory, name, email, String(password))
            } finally { password.fill('\u0000'); confirmation.fill('\u0000') }
            println("Administrador creado: $email. Inicia el servidor y entra con esa cuenta desde Mi cuenta en el celular.")
        } catch (e: Exception) { System.err.println(e.message ?: "No se pudo crear el administrador."); kotlin.system.exitProcess(1) }
        return
    }
    require(args.isEmpty()) { "Argumento desconocido." }
    val host = System.getenv("CASERIT_HOST") ?: "0.0.0.0"
    val port = (System.getenv("CASERIT_PORT") ?: "8080").toInt()
    val server = ApiServer(directory, host, port)
    Runtime.getRuntime().addShutdownHook(Thread { server.close() })
    server.start()
    val settings = DatabaseSettings.load(directory)
    val backend = if (settings == null) "archivo JSON en $directory" else "PostgreSQL · base ${settings.label}"
    println("Caserit API en http://$host:${server.port} · datos: $backend")
    println("En el celular usa la IP Wi-Fi de esta laptop, no localhost. Ctrl+C para detener.")
}
