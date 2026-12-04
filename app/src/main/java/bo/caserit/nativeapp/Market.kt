// app/src/main/java/bo/caserit/nativeapp/Market.kt
package bo.caserit.nativeapp

import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

fun obj(vararg pairs: Pair<String, Any?>) = JSONObject().apply {
    pairs.forEach { (key, value) -> put(key, value ?: JSONObject.NULL) }
}
fun JSONObject.text(key: String) = if (isNull(key)) "" else optString(key, "")
fun JSONObject.rows(key: String): List<JSONObject> {
    val array = optJSONArray(key) ?: return emptyList()
    return (0 until array.length()).map { array.getJSONObject(it) }
}
fun JSONObject.copy() = JSONObject(toString())
fun money(cents: Long) = String.format(Locale.US, "Bs %.2f", cents / 100.0)
fun decimalAmount(cents: Long) = java.math.BigDecimal.valueOf(cents, 2).toPlainString()
fun cents(raw: String): Long {
    val text = raw.trim().replace(',', '.')
    require(Regex("""^\d{1,7}(\.\d{1,2})?$""").matches(text)) { "Ingresa un precio válido, con hasta dos decimales." }
    return text.toBigDecimal().movePointRight(2).longValueExact()
}
fun normalized(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT)
fun dateLabel(raw: String): String = runCatching {
    DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ZoneId.of("America/La_Paz")).format(Instant.parse(raw))
}.getOrDefault("Sin vigencia")
fun statusLabel(status: String) = when (status) {
    "received" -> "Pedido aceptado"
    "onWay" -> "En camino"
    "delivered" -> "Recibido por el cliente"
    "rejected" -> "Pedido rechazado por el restaurante"
    else -> "Pedido registrado · pendiente de confirmación"
}

fun paymentMethodLabel(method: String) = when (method) {
    "qr" -> "Pago por QR"
    else -> "Efectivo contra entrega"
}

interface MarketPersistence {
    fun read(): String?
    fun write(value: String)
}

class Market(private val persistence: MarketPersistence, private val now: () -> Instant = { Instant.now() }) {
    private var state: JSONObject? = null
    private val collections = listOf("users", "businesses", "products", "payments", "orders", "audit", "notifications")

    @Synchronized fun load(): JSONObject {
        if (state == null) {
            try {
                val raw = persistence.read()
                val loaded = if (raw == null) seed() else JSONObject(raw)
                require(loaded.getInt("version") == 1)
                collections.forEach { key ->
                    val array = loaded.getJSONArray(key)
                    (0 until array.length()).forEach { array.getJSONObject(it) }
                }
                val updated = refreshCatalogText(loaded)
                if (raw == null || updated) persistence.write(loaded.toString())
                state = loaded
            } catch (e: Exception) {
                throw IllegalStateException("No se pudo cargar la información. Libera espacio y reintenta.", e)
            }
        }
        return view(state!!)
    }

    @Synchronized fun login(id: String?): JSONObject = change { s ->
        if (id != null) activeUser(find(s, "users", id))
        s.put("currentUserId", id ?: JSONObject.NULL)
    }

    @Synchronized fun register(name: String, email: String, role: String): JSONObject = change { s ->
        val mail = checkedText(email, "el correo", 5, 254).lowercase(Locale.ROOT)
        require(Regex("""^[^\s@]+@[^\s@]+\.[^\s@]+$""").matches(mail)) { "Ingresa un correo válido." }
        require(role in listOf("client", "owner")) { "Elige cliente o dueño." }
        require(s.rows("users").none { it.text("email") == mail }) { "Ya existe un perfil con ese correo." }
        val user = obj("id" to id(), "name" to checkedText(name, "el nombre", 3, 120), "email" to mail, "role" to role)
        s.getJSONArray("users").put(user)
        s.put("currentUserId", user.text("id"))
    }

    @Synchronized fun action(command: String, args: JSONObject): JSONObject = change { s ->
        val user = s.rows("users").find { it.text("id") == s.text("currentUserId") }
            ?: error("Selecciona un perfil para continuar.")
        activeUser(user)
        execute(s, user, command, args)
    }

    @Synchronized fun sessionView(userId: String?): JSONObject {
        load()
        if (userId != null) activeUser(find(state!!, "users", userId))
        return remoteView(state!!, userId)
    }

    @Synchronized fun account(email: String): JSONObject? {
        load()
        return state!!.rows("users").find { it.text("email") == email.trim().lowercase(Locale.ROOT) }?.copy()
    }

    @Synchronized fun sessionIdentity(userId: String): JSONObject? {
        load()
        return state!!.rows("users").find { it.text("id") == userId }?.let {
            obj("disabled" to it.optBoolean("disabled"), "authVersion" to it.optLong("authVersion"), "role" to it.text("role"))
        }
    }

    @Synchronized fun bootstrapAdmin(name: String, email: String, credential: String): String {
        require(credential.isNotBlank()) { "Configura una contraseña para el administrador." }
        val userId = id()
        change { s ->
            require(s.rows("users").none { it.text("role") == "admin" }) { "Ya existe un administrador. Usa su cuenta para gestionar usuarios." }
            val account = newAccount(s, name, email, "admin", credential, userId)
            s.getJSONArray("users").put(account)
            audit(s, account, "bootstrapAdmin", userId, "Creación inicial de administrador")
        }
        return userId
    }

    @Synchronized fun adminSaveAccount(actorId: String, args: JSONObject, credential: String?): JSONObject {
        change { s ->
            val actor = find(s, "users", actorId)
            activeUser(actor); role(actor, "admin")
            if (args.text("id").isEmpty()) {
                require(args.text("role") in listOf("client", "owner", "admin")) { "Elige un rol válido." }
                val account = newAccount(s, args.text("name"), args.text("email"), args.text("role"), credential ?: "", id())
                s.getJSONArray("users").put(account)
                audit(s, actor, "createUser", account.text("id"), account.text("email") + " · " + account.text("role"))
            } else {
                val target = find(s, "users", args.text("id"))
                val email = checkedEmail(args.text("email"))
                require(s.rows("users").none { it.text("id") != target.text("id") && it.text("email") == email }) { "Ya existe una cuenta con ese correo." }
                if (email != target.text("email") || credential != null) target.put("authVersion", target.optLong("authVersion") + 1)
                target.put("name", checkedText(args.text("name"), "el nombre", 3, 120)).put("email", email)
                if (credential != null) target.put("credential", credential)
                audit(s, actor, "updateUser", target.text("id"), email)
            }
        }
        return remoteView(state!!, actorId)
    }

    private fun checkedEmail(raw: String): String {
        val email = checkedText(raw, "el correo", 5, 254).lowercase(Locale.ROOT)
        require(Regex("""^[^\s@]+@[^\s@]+\.[^\s@]+$""").matches(email)) { "Ingresa un correo válido." }
        return email
    }
    private fun newAccount(s: JSONObject, name: String, rawEmail: String, role: String, credential: String, userId: String): JSONObject {
        val email = checkedEmail(rawEmail)
        require(s.rows("users").none { it.text("email") == email }) { "Ya existe una cuenta con ese correo." }
        return obj("id" to userId, "name" to checkedText(name, "el nombre", 3, 120), "email" to email,
            "role" to role, "credential" to credential, "disabled" to false, "authVersion" to 0)
    }

    @Synchronized fun registerAccount(name: String, email: String, role: String, credential: String): String {
        val mail = checkedText(email, "el correo", 5, 254).lowercase(Locale.ROOT)
        require(Regex("""^[^\s@]+@[^\s@]+\.[^\s@]+$""").matches(mail)) { "Ingresa un correo válido." }
        require(role in listOf("client", "owner")) { "Elige cliente o dueño." }
        val userId = id()
        change { s ->
            require(s.rows("users").none { it.text("email") == mail }) { "Ya existe una cuenta con ese correo." }
            s.getJSONArray("users").put(obj("id" to userId, "name" to checkedText(name, "el nombre", 3, 120),
                "email" to mail, "role" to role, "credential" to credential))
        }
        return userId
    }

    @Synchronized fun sessionAction(userId: String, command: String, args: JSONObject): JSONObject {
        change { s ->
            val actor = find(s, "users", userId)
            activeUser(actor)
            require(command in setOf("saveBusiness", "toggleOpen", "saveProduct", "placeOrder", "receiveOrder",
                "dispatchOrder", "confirmOrder", "rejectOrder", "readNotifications", "submitPayment", "reviewPayment",
                "reviewBusiness", "suspendBusiness", "setUserDisabled")) { "Operación no disponible." }
            execute(s, actor, command, args)
        }
        return remoteView(state!!, userId)
    }

    private fun remoteView(s: JSONObject, userId: String?): JSONObject {
        val scoped = s.copy().put("currentUserId", userId ?: JSONObject.NULL)
        scoped.rows("users").forEach { it.remove("credential") }
        return view(scoped).apply { remove("profiles") }
    }

    private fun change(mutation: (JSONObject) -> Unit): JSONObject {
        load()
        val next = state!!.copy()
        mutation(next)
        try { persistence.write(next.toString()) }
        catch (e: Exception) { throw IllegalStateException("No se pudieron guardar los cambios. Libera espacio y vuelve a intentar.", e) }
        state = next
        return view(next)
    }

    fun published(b: JSONObject): Boolean = inCochabamba(b) && b.optBoolean("approved") && !b.optBoolean("suspended") && !b.optBoolean("ownerDisabled") &&
        runCatching { Instant.parse(b.text("paidUntil")).isAfter(now()) }.getOrDefault(false)

    private fun view(s: JSONObject): JSONObject {
        val user = s.rows("users").find { it.text("id") == s.text("currentUserId") }
        val admin = user?.text("role") == "admin"
        fun own(id: String) = user != null && s.rows("businesses").any { it.text("id") == id && it.text("ownerId") == user.text("id") }
        val visible = s.rows("businesses").filter { published(it) || admin || own(it.text("id")) }
        fun safeUser(u: JSONObject) = u.copy().apply { remove("credential"); remove("authVersion") }
        return obj(
            "user" to user?.let(::safeUser), "profiles" to JSONArray(s.rows("users").map(::safeUser)),
            "businesses" to JSONArray(visible.map {
                it.copy().apply { if (!admin && !own(text("id"))) { remove("ownerId"); remove("reviewNote") } }
            }),
            "products" to JSONArray(s.rows("products").filter { p ->
                visible.any { it.text("id") == p.text("businessId") } &&
                    (p.optBoolean("active") || admin || own(p.text("businessId")))
            }),
            "payments" to JSONArray(s.rows("payments").filter { admin || own(it.text("businessId")) }),
            "orders" to JSONArray(s.rows("orders").filter {
                admin || (user?.text("role") == "client" && it.text("customerId") == user.text("id")) ||
                    (user?.text("role") == "owner" && own(it.text("businessId")))
            }.let { if (admin) it.take(250) else it }),
            "notifications" to JSONArray(s.rows("notifications").filter { user != null && it.text("userId") == user.text("id") }.take(100)),
            "audit" to JSONArray(if (admin) s.rows("audit").take(250) else emptyList<JSONObject>())
        ).apply {
            if (admin) put("users", JSONArray(s.rows("users").map(::safeUser)))
        }.copy()
    }

    private fun execute(s: JSONObject, u: JSONObject, command: String, a: JSONObject) {
        when (command) {
            "setUserDisabled" -> {
                role(u, "admin")
                val target = find(s, "users", a.text("id"))
                require(target.text("id") != u.text("id")) { "No puedes desactivar tu propia cuenta." }
                require(a.opt("disabled") is Boolean) { "Indica el estado de la cuenta." }
                val disabled = a.getBoolean("disabled")
                if (disabled && target.text("role") == "admin") require(s.rows("users").any {
                    it.text("id") != target.text("id") && it.text("role") == "admin" && !it.optBoolean("disabled")
                }) { "Debe quedar al menos un administrador activo." }
                val note = checkedText(a.text("note"), "el motivo", 3, 500)
                if (target.optBoolean("disabled") != disabled) target.put("authVersion", target.optLong("authVersion") + 1)
                target.put("disabled", disabled)
                s.rows("businesses").filter { it.text("ownerId") == target.text("id") }.forEach { it.put("ownerDisabled", disabled) }
                audit(s, u, command, target.text("id"), (if (disabled) "Desactivado: " else "Activado: ") + note)
            }
            "saveBusiness" -> {
                role(u, "owner")
                val existing = a.text("id").isNotEmpty()
                val b = if (existing) owned(s, u, a.text("id")) else obj(
                    "id" to id(), "ownerId" to u.text("id"), "suspended" to false, "paidUntil" to null, "createdAt" to now().toString()
                )
                val limits = listOf(
                    Triple("name", 3, 100), Triple("type", 2, 50), Triple("category", 2, 60),
                    Triple("description", 10, 2000), Triple("address", 5, 300), Triple("city", 2, 80),
                    Triple("zone", 2, 80), Triple("hours", 3, 150)
                )
                limits.forEach { (key, min, max) -> b.put(key, checkedText(a.text(key), fieldLabel(key), min, max)) }
                b.put("phone", phone(a.text("phone"))).put("location", point(a.optJSONObject("location")))
                    .put("shipping", number(a, "shipping", 0, 100000))
                    .put("open", a.optBoolean("open")).put("approved", false)
                    .put("reviewNote", "Información pendiente de revisión.")
                if (a.has("image")) b.put("image", imageReference(a.text("image")))
                if (a.has("qr")) b.put("qr", imageReference(a.text("qr")))
                require(inCochabamba(b)) { "Solo se admiten restaurantes de Cochabamba. Revisa la ubicación en el mapa." }
                if (!existing) s.getJSONArray("businesses").put(b)
                audit(s, u, command, b.text("id"), b.text("name"))
            }
            "toggleOpen" -> owned(s, u, a.text("id")).put("open", a.optBoolean("open"))
            "saveProduct" -> {
                val b = owned(s, u, a.text("businessId"))
                val existing = a.text("id").isNotEmpty()
                val p = if (existing) find(s, "products", a.text("id"))
                    else obj("id" to id(), "businessId" to b.text("id"))
                require(p.text("businessId") == b.text("id")) { "El producto pertenece a otro negocio." }
                p.put("name", checkedText(a.text("name"), "el nombre", 2, 120))
                    .put("category", checkedText(a.text("category"), "la categoría", 2, 60))
                    .put("description", checkedText(a.text("description"), "la descripción", 0, 1000))
                    .put("price", number(a, "price", 1, 100000000))
                    .put("stock", number(a, "stock", 0, 1000000)).put("active", a.optBoolean("active"))
                if (a.has("image")) p.put("image", imageReference(a.text("image")))
                if (!existing) s.getJSONArray("products").put(p)
                audit(s, u, command, p.text("id"), p.text("name"))
            }
            "submitPayment" -> {
                val b = owned(s, u, a.text("businessId"))
                val key = checkedText(a.text("requestId"), "el identificador", 8, 100)
                if (s.rows("payments").any { it.text("requestId") == key && it.text("businessId") == b.text("id") }) return
                require(s.rows("payments").none { it.text("businessId") == b.text("id") && it.text("status") == "pending" }) {
                    "Ya existe una afiliación pendiente de revisión."
                }
                val ref = checkedText(a.text("reference"), "la referencia", 4, 120)
                require(s.rows("payments").none { it.text("reference") == ref && it.text("status") != "rejected" }) {
                    "La referencia ya fue registrada."
                }
                val receipt = imageReference(a.text("receipt"))
                require(receipt.isNotEmpty()) { "Adjunta la foto del comprobante de pago." }
                val p = obj("id" to id(), "businessId" to b.text("id"), "requestId" to key, "reference" to ref,
                    "receipt" to receipt, "amount" to 9900, "days" to 30, "status" to "pending", "note" to "", "at" to now().toString())
                prepend(s, "payments", p)
                audit(s, u, command, p.text("id"), ref)
            }
            "reviewPayment" -> {
                role(u, "admin")
                val p = find(s, "payments", a.text("id"))
                require(p.text("status") == "pending") { "Esta afiliación ya fue revisada." }
                val b = find(s, "businesses", p.text("businessId"))
                p.put("note", checkedText(a.text("note"), "el resultado de la revisión", 3, 500))
                    .put("status", if (a.optBoolean("approve")) "approved" else "rejected").put("reviewedAt", now().toString())
                    .put("reviewerId", u.text("id")).put("reviewerName", u.text("name"))
                if (a.optBoolean("approve")) {
                    val old = runCatching { Instant.parse(b.text("paidUntil")) }.getOrDefault(now())
                    b.put("paidUntil", maxOf(old, now()).plusSeconds(p.getLong("days") * 86400).toString())
                }
                audit(s, u, command, p.text("id"), p.text("note"))
                notify(s, b.text("ownerId"), "Afiliación de " + b.text("name") + ": " + p.text("note"))
            }
            "reviewBusiness", "suspendBusiness" -> {
                role(u, "admin")
                val b = find(s, "businesses", a.text("id"))
                b.put("reviewNote", checkedText(a.text("note"), "el motivo", 3, 500))
                if (command == "reviewBusiness") b.put("approved", a.optBoolean("approve"))
                else b.put("suspended", a.optBoolean("suspend"))
                audit(s, u, command, b.text("id"), b.text("reviewNote"))
                notify(s, b.text("ownerId"), b.text("name") + ": " + b.text("reviewNote"))
            }
            "placeOrder" -> placeOrder(s, u, a)
            "rejectOrder" -> {
                val o = find(s, "orders", a.text("id"))
                owned(s, u, o.text("businessId"))
                require(o.text("status").isEmpty()) { "Solo puedes rechazar un pedido que todavía no aceptaste." }
                val note = checkedText(a.text("note"), "el motivo", 3, 500)
                o.rows("lines").forEach { l ->
                    val p = s.rows("products").find { it.text("id") == l.text("productId") }
                    p?.put("stock", p.getLong("stock") + l.getLong("quantity"))
                }
                o.put("status", "rejected").put("reviewNote", note)
                o.getJSONArray("timeline").put(obj("status" to "rejected", "at" to now().toString()))
                audit(s, u, command, o.text("id"), note)
                notify(s, o.text("customerId"), "Tu pedido en " + o.text("businessName") + " fue rechazado: " + note)
            }
            "receiveOrder", "dispatchOrder", "confirmOrder" -> {
                val o = find(s, "orders", a.text("id"))
                if (command == "confirmOrder") {
                    role(u, "client")
                    require(o.text("customerId") == u.text("id")) { "Este pedido no te pertenece." }
                    require(o.text("status") == "onWay") { "Solo puedes confirmar un pedido en camino." }
                    o.put("status", "delivered")
                } else {
                    owned(s, u, o.text("businessId"))
                    if (command == "receiveOrder") {
                        require(o.text("status").isEmpty()) { "El pedido ya fue recibido." }
                        o.put("status", "received")
                    } else {
                        require(o.text("status") == "received") { "Primero confirma la recepción del pedido." }
                        o.put("driver", obj("name" to checkedText(a.text("driverName"), "el conductor", 3, 120),
                            "phone" to phone(a.text("driverPhone")))).put("status", "onWay")
                    }
                }
                o.getJSONArray("timeline").put(obj("status" to o.text("status"), "at" to now().toString()))
                audit(s, u, command, o.text("id"), o.text("status"))
                notify(s, if (command == "confirmOrder") find(s, "businesses", o.text("businessId")).text("ownerId")
                    else o.text("customerId"), "Pedido: " + statusLabel(o.text("status")))
            }
            "readNotifications" -> s.rows("notifications").filter { it.text("userId") == u.text("id") }.forEach { it.put("read", true) }
            else -> error("Operación no reconocida.")
        }
    }

    private fun placeOrder(s: JSONObject, u: JSONObject, a: JSONObject) {
        role(u, "client")
        val key = checkedText(a.text("requestId"), "el identificador", 8, 100)
        if (s.rows("orders").any { it.text("requestId") == key && it.text("customerId") == u.text("id") }) return
        val b = find(s, "businesses", a.text("businessId"))
        require(published(b) && b.optBoolean("open")) { "El negocio no está disponible para recibir pedidos." }
        val requested = a.rows("lines")
        require(requested.size in 1..100) { "Revisa los productos del pedido." }
        val seen = mutableSetOf<String>()
        val lines = requested.map { l ->
            val p = find(s, "products", l.text("productId"))
            val qty = number(l, "quantity", 1, 1000)
            require(seen.add(p.text("id"))) { "Producto duplicado." }
            require(p.text("businessId") == b.text("id") && p.optBoolean("active") && p.getLong("stock") >= qty) {
                "No hay disponibilidad de " + p.text("name") + "."
            }
            require(number(l, "unitPrice", 1, 100000000) == p.getLong("price")) { "Los precios cambiaron. Actualiza el carrito." }
            obj("productId" to p.text("id"), "name" to p.text("name"), "unitPrice" to p.getLong("price"), "quantity" to qty)
        }
        require(number(a, "shipping", 0, 100000) == b.getLong("shipping")) { "El costo de envío cambió. Revisa el total." }
        val method = a.text("paymentMethod").ifEmpty { "cash_on_delivery" }
        require(method in listOf("cash_on_delivery", "qr")) { "Elige una forma de pago." }
        val receipt = imageReference(a.text("paymentReceipt"))
        if (method == "qr") {
            require(b.text("qr").isNotEmpty()) { "Este restaurante aún no publicó su QR. Elige pago en efectivo." }
            require(receipt.isNotEmpty()) { "Sube la foto del comprobante del pago por QR." }
        }
        val o = obj("id" to id(), "requestId" to key, "customerId" to u.text("id"), "businessId" to b.text("id"),
            "businessName" to b.text("name"), "customer" to checkedText(a.text("customer"), "el destinatario", 3, 120),
            "phone" to phone(a.text("phone")), "address" to checkedText(a.text("address"), "la dirección", 8, 300),
            "notes" to checkedText(a.text("notes"), "las indicaciones", 0, 500), "location" to point(a.optJSONObject("location")),
            "lines" to JSONArray(lines), "shipping" to b.getLong("shipping"),
            "total" to lines.sumOf { it.getLong("unitPrice") * it.getLong("quantity") } + b.getLong("shipping"),
            "status" to null, "createdAt" to now().toString(), "timeline" to JSONArray(), "driver" to null,
            "paymentMethod" to method, "paymentReceipt" to (if (method == "qr") receipt else ""), "reviewNote" to "")
        lines.forEach { l ->
            val p = find(s, "products", l.text("productId"))
            p.put("stock", p.getLong("stock") - l.getLong("quantity"))
        }
        prepend(s, "orders", o)
        audit(s, u, "placeOrder", o.text("id"), "Total " + o.getLong("total"))
        notify(s, b.text("ownerId"), "Pedido de " + o.text("customer") + " en " + b.text("name") + ".")
    }

    private fun id() = UUID.randomUUID().toString()
    private fun activeUser(user: JSONObject) = require(!user.optBoolean("disabled")) { "Esta cuenta está desactivada. Contacta al administrador." }
    private fun find(s: JSONObject, key: String, id: String) = s.rows(key).find { it.text("id") == id } ?: error("No se encontró el registro.")
    private fun role(u: JSONObject, expected: String) = require(u.text("role") == expected) { "No tienes permiso para esta operación." }
    private fun owned(s: JSONObject, u: JSONObject, id: String): JSONObject {
        role(u, "owner")
        return find(s, "businesses", id).also { require(it.text("ownerId") == u.text("id")) { "Este negocio no te pertenece." } }
    }
    private fun imageReference(raw: String): String = raw.trim().also {
        require(it.isEmpty() || Regex("""^(?:/images/|local:)[a-f0-9-]{36}\.jpg$""").matches(it)) { "La imagen no es válida." }
    }
    private fun checkedText(raw: String, label: String, min: Int, max: Int): String = raw.trim().also {
        require(it.length in min..max) { "Revisa " + label + " (" + min + "–" + max + " caracteres)." }
    }
    private fun number(a: JSONObject, key: String, min: Long, max: Long): Long {
        val value = a.opt(key)
        require(value is Int || value is Long) { "Revisa " + fieldLabel(key) + "." }
        return (value as Number).toLong().also { require(it in min..max) { "Revisa " + fieldLabel(key) + "." } }
    }
    private fun phone(raw: String): String = raw.trim().replace(" ", "").replace("-", "").also {
        require(Regex("""^(?:\+?591)?[67]\d{7}$""").matches(it)) { "Ingresa un celular boliviano válido." }
    }
    private fun point(value: JSONObject?): JSONObject {
        require(value != null) { "Selecciona una ubicación." }
        val lat = value.optDouble("lat", Double.NaN)
        val lng = value.optDouble("lng", Double.NaN)
        require(lat.isFinite() && lng.isFinite() && lat in -90.0..90.0 && lng in -180.0..180.0) { "Ingresa coordenadas válidas." }
        return obj("lat" to lat, "lng" to lng)
    }
    private fun prepend(s: JSONObject, key: String, item: JSONObject) { s.put(key, JSONArray(listOf(item) + s.rows(key))) }
    private fun audit(s: JSONObject, u: JSONObject, action: String, resource: String, detail: String) {
        prepend(s, "audit", obj("id" to id(), "actorId" to u.text("id"), "actorName" to u.text("name"),
            "action" to action, "resource" to resource, "detail" to detail, "at" to now().toString()))
    }
    private fun notify(s: JSONObject, userId: String, message: String) {
        prepend(s, "notifications", obj("id" to id(), "userId" to userId, "message" to message, "at" to now().toString(), "read" to false))
    }
    private fun refreshCatalogText(s: JSONObject): Boolean {
        var changed = false
        s.rows("businesses").forEach { b ->
            if (b.text("address") == b.text("zone") + ", local de ejemplo") {
                b.put("address", b.text("zone") + ", " + b.text("city"))
                changed = true
            }
        }
        s.rows("products").forEach { p ->
            if (p.text("description") == "Producto de ejemplo local.") {
                p.put("description", "Una selección de la casa para disfrutar.")
                changed = true
            }
        }
        return changed
    }

    private fun seed(): JSONObject {
        val s = obj("version" to 1, "currentUserId" to null)
        collections.forEach { s.put(it, JSONArray()) }
        listOf(
            listOf("local-client", "Andrea Gutiérrez", "cliente@caserit.app", "client"),
            listOf("local-owner", "María Salazar", "dueno@caserit.app", "owner"),
            listOf("local-admin", "Administración", "admin@caserit.app", "admin")
        ).forEach { s.getJSONArray("users").put(obj("id" to it[0], "name" to it[1], "email" to it[2], "role" to it[3])) }
        data class Example(val name: String, val type: String, val category: String, val zone: String,
            val lat: Double, val lng: Double, val city: String, val product: String, val price: Long, val description: String)
        listOf(
            Example("La Caserita", "Restaurante", "Comida boliviana", "Recoleta", -17.378, -66.153, "Cochabamba",
                "Sajta de pollo", 2800, "Sabor de casa, porciones generosas y recetas de nuestra tierra."),
            Example("Sabor del Valle", "Restaurante", "Comida criolla", "Queru Queru", -17.374, -66.159, "Cochabamba",
                "Pique macho", 3500, "Recetas cochabambinas y el sabor de compartir en familia."),
            Example("La Mesa de la Esquina", "Restaurante", "Comida casera", "Centro", -17.393, -66.157, "Cochabamba",
                "Café con cuñapé", 1800, "Café boliviano, horno encendido y algo dulce.")
        ).forEach { e ->
            val businessId = id()
            s.getJSONArray("businesses").put(obj("id" to businessId, "ownerId" to "local-owner", "name" to e.name,
                "type" to e.type, "category" to e.category, "zone" to e.zone, "city" to e.city, "description" to e.description,
                "location" to obj("lat" to e.lat, "lng" to e.lng), "phone" to "70712345",
                "address" to (e.zone + ", " + e.city), "hours" to "Lunes a sábado · 09:00 a 20:00",
                "shipping" to 1000, "open" to true, "approved" to true, "suspended" to false,
                "paidUntil" to "2099-01-01T00:00:00Z", "reviewNote" to "", "createdAt" to now().toString()))
            listOf(Triple(e.product, e.price, "Favoritos"), Triple("Jugo natural", 1000L, "Bebidas"),
                Triple("Combo de la casa", e.price + 1200, "Favoritos")).forEach { (name, price, category) ->
                s.getJSONArray("products").put(obj("id" to id(), "businessId" to businessId, "name" to name,
                    "category" to category, "description" to "Una selección de la casa para disfrutar.", "price" to price, "stock" to 50, "active" to true))
            }
        }
        return s
    }
}

fun inCochabamba(b: JSONObject): Boolean {
    val point = b.optJSONObject("location") ?: return false
    return normalized(b.text("city")) == "cochabamba" && normalized(b.text("type")) == "restaurante" &&
        point.optDouble("lat") in -18.7..-15.7 && point.optDouble("lng") in -67.6..-64.4
}

fun fieldLabel(key: String) = when (key) {
    "name" -> "el nombre"; "type" -> "el tipo"; "category" -> "la categoría"
    "description" -> "la descripción"; "address" -> "la dirección"; "city" -> "la ciudad"
    "zone" -> "la zona"; "hours" -> "los horarios"; "shipping" -> "el envío"
    "stock" -> "las existencias"; "price", "unitPrice" -> "el precio"; "quantity" -> "la cantidad"
    else -> key
}
