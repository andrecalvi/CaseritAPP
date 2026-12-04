// app/src/main/java/bo/caserit/nativeapp/ConnectedMarket.kt
package bo.caserit.nativeapp

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI

@android.annotation.SuppressLint("ApplySharedPref")
class ConnectedMarket(context: Context) {
    private val prefs = context.getSharedPreferences("connection", Context.MODE_PRIVATE)
    private val local = Market(PhonePersistence(context))
    val url get() = prefs.getString("url", "") ?: ""
    val remote get() = url.isNotEmpty()
    private val token get() = prefs.getString("token", "") ?: ""
    @Volatile var connected = false
        private set
    fun published(b: JSONObject) = local.published(b)
    fun load(): JSONObject {
        if (!remote && !prefs.getBoolean("chosen", false)) autoConnect()
        return if (remote) {
            try { request("/api/state") }
            catch (_: SessionExpiredException) { request("/api/state", auth = "") }
        } else local.load()
    }
    private fun autoConnect() {
        if (DEFAULT_SERVER_URL.isNotEmpty()) runCatching { connect(DEFAULT_SERVER_URL) }
    }
    fun configure(raw: String): JSONObject =
        connect(raw).also { prefs.edit().putBoolean("chosen", true).commit() }
    private fun connect(raw: String): JSONObject {
        val target = raw.trim().trimEnd('/')
        if (target.isEmpty()) {
            prefs.edit().remove("url").remove("token").commit()
            return local.login(null)
        }
        val uri = URI(target)
        val host = uri.host ?: error("Escribe la dirección completa del servidor.")
        val privateIp = host == "localhost" || host == "127.0.0.1" || host == "10.0.2.2" ||
            Regex("""^10\.(\d{1,3}\.){2}\d{1,3}$|^192\.168\.\d{1,3}\.\d{1,3}$|^172\.(1[6-9]|2\d|3[01])\.\d{1,3}\.\d{1,3}$""").matches(host)
        require(uri.userInfo == null && uri.query == null && uri.fragment == null && uri.path.isNullOrEmpty()) { "Usa solo la dirección del servidor, sin rutas ni credenciales." }
        require(uri.scheme == "https" || (uri.scheme == "http" && privateIp)) { "Usa HTTPS; HTTP solo está permitido en una red local de confianza." }
        val health = request("/health", base = target, auth = "")
        require(health.text("service") == "caserit" && health.optInt("version") == 1) { "La dirección no corresponde a un servidor Caserit compatible." }
        val state = request("/api/state", base = target, auth = "")
        prefs.edit().putString("url", target).remove("token").commit()
        return state
    }
    fun login(id: String?): JSONObject {
        if (!remote) return local.login(id)
        require(id == null) { "Inicia sesión con correo y contraseña." }
        val result = runCatching { request("/api/logout", JSONObject(), timeout = 1500) }
        prefs.edit().remove("token").commit()
        return result.getOrElse { obj("user" to null) }
    }
    fun signIn(email: String, password: String): JSONObject = authenticate("/api/login", obj("email" to email, "password" to password))
    fun register(name: String, email: String, role: String, password: String = ""): JSONObject =
        if (!remote) local.register(name, email, role) else authenticate("/api/register",
            obj("name" to name, "email" to email, "role" to role, "password" to password))
    private fun authenticate(path: String, args: JSONObject): JSONObject {
        val result = request(path, args, auth = "")
        prefs.edit().putString("token", result.getString("token")).commit()
        return result.getJSONObject("state")
    }
    fun action(command: String, args: JSONObject): JSONObject = if (remote)
        request("/api/action", obj("command" to command, "args" to args)) else if (command == "saveBusiness") {
            local.sessionAction(local.load().getJSONObject("user").text("id"), command, args)
            local.load()
        } else local.action(command, args)
    fun upload(bytes: ByteArray) = request("/api/images", binary = bytes).getString("image")
    fun adminSaveAccount(args: JSONObject, password: String): JSONObject = if (remote)
        request("/api/admin/users", args.copy().put("password", password)) else {
            local.adminSaveAccount(local.load().getJSONObject("user").text("id"), args, null)
            local.load()
        }
    private fun request(path: String, body: JSONObject? = null, base: String = url, auth: String = token, binary: ByteArray? = null, timeout: Int? = null): JSONObject {
        val connection = URI(base + path).toURL().openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = timeout ?: 7000; connection.readTimeout = timeout ?: 12000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Accept", "application/json")
            if (auth.isNotEmpty()) connection.setRequestProperty("Authorization", "Bearer $auth")
            val payload = binary ?: body?.toString()?.toByteArray(Charsets.UTF_8)
            if (payload != null) {
                connection.requestMethod = "POST"; connection.doOutput = true
                connection.setRequestProperty("Content-Type", if (binary != null) "image/jpeg" else "application/json; charset=utf-8")
                connection.setFixedLengthStreamingMode(payload.size)
                connection.outputStream.use { it.write(payload) }
            }
            val code = connection.responseCode
            connected = true
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val result = stream?.bufferedReader(Charsets.UTF_8)?.use { JSONObject(it.readText()) } ?: JSONObject()
            if (code == 401 && auth.isNotEmpty()) {
                prefs.edit().remove("token").commit()
                throw SessionExpiredException()
            }
            check(code in 200..299) { result.text("error").ifBlank { "El servidor respondió con un error ($code)." } }
            return result
        } catch (e: java.io.IOException) {
            connected = false
            throw IllegalStateException("Sin conexión con el servidor. Revisa el Wi-Fi, la dirección y que la laptop esté encendida.", e)
        } finally { connection.disconnect() }
    }
}

class SessionExpiredException : IllegalStateException("Tu sesión terminó. Vuelve a iniciar sesión.")
