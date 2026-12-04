package bo.caserit.server

import bo.caserit.nativeapp.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.Assert.*
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path

class ApiServerTest {
    private lateinit var directory: Path
    private lateinit var server: ApiServer
    private val http = HttpClient.newHttpClient()
    private val password = "Prueba-segura-2026"
    private lateinit var admin: String
    private val base get() = "http://127.0.0.1:${server.port}"
    @Before fun setup() {
        directory = Files.createTempDirectory("caserit-api-test-")
        bootstrapInitialAdmin(directory, "Administración", "admin@caserit.app", password)
        server = ApiServer(directory, port = 0); server.start()
        admin = request("/api/login", body = obj("email" to "admin@caserit.app", "password" to password)).text("token")
    }
    @After fun finish() { server.close(); directory.toFile().deleteRecursively() }
    private fun request(path: String, token: String = "", body: JSONObject? = null, expected: Int = 200): JSONObject {
        val builder = HttpRequest.newBuilder(URI(base + path))
        if (token.isNotEmpty()) builder.header("Authorization", "Bearer $token")
        if (body != null) builder.POST(HttpRequest.BodyPublishers.ofString(body.toString())).header("Content-Type", "application/json")
        val response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString())
        assertEquals(response.body(), expected, response.statusCode())
        return JSONObject(response.body())
    }
    private fun register(email: String, role: String = "owner") = request("/api/register", body = obj(
        "name" to "Persona de prueba", "email" to email, "role" to role, "password" to password), expected = 201).text("token")
    private fun action(token: String, command: String, args: JSONObject, expected: Int = 200) =
        request("/api/action", token, obj("command" to command, "args" to args), expected)
    private fun restaurant() = obj("name" to "Sabores de la Llajta", "type" to "Restaurante", "category" to "Comida casera",
        "description" to "Platos hechos en casa cada día", "city" to "Cochabamba", "zone" to "Recoleta", "address" to "Avenida América 123",
        "hours" to "Lunes a sábado 10 a 20", "phone" to "70712345", "location" to obj("lat" to -17.378, "lng" to -66.153),
        "shipping" to 500, "open" to true)
    private fun dish(businessId: String) = obj("businessId" to businessId, "name" to "Pique macho", "category" to "Almuerzos",
        "description" to "Una porción para compartir", "price" to 3500, "stock" to 1, "active" to true)

    private fun uploadedImage(token: String): String {
        val buffer = java.io.ByteArrayOutputStream()
        javax.imageio.ImageIO.write(java.awt.image.BufferedImage(30, 20, java.awt.image.BufferedImage.TYPE_INT_RGB), "jpg", buffer)
        val response = http.send(HttpRequest.newBuilder(URI(base + "/api/images"))
            .header("Authorization", "Bearer $token")
            .POST(HttpRequest.BodyPublishers.ofByteArray(buffer.toByteArray())).build(), HttpResponse.BodyHandlers.ofString())
        assertEquals(response.body(), 201, response.statusCode())
        return JSONObject(response.body()).text("image")
    }

    private fun publishedRestaurant(owner: String): JSONObject {
        val business = action(owner, "saveBusiness", restaurant()).rows("businesses").single()
        val payment = action(owner, "submitPayment", obj("businessId" to business.text("id"),
            "requestId" to java.util.UUID.randomUUID().toString(), "reference" to java.util.UUID.randomUUID().toString(),
            "receipt" to uploadedImage(owner))).rows("payments").first()
        action(admin, "reviewPayment", obj("id" to payment.text("id"), "approve" to true, "note" to "Pago verificado"))
        action(admin, "reviewBusiness", obj("id" to business.text("id"), "approve" to true, "note" to "Datos verificados"))
        return request("/api/state", owner).rows("businesses").single()
    }

    @Test fun ownerEditsReachClientsAndOtherOwnersCannotWrite() {
        val owner = register("owner@example.com")
        val otherOwner = register("other@example.com")
        val client = register("client@example.com", "client")
        val b = publishedRestaurant(owner)
        val p = action(owner, "saveProduct", dish(b.text("id"))).rows("products").single()
        val public = request("/api/state", client)
        assertEquals("Pique macho", public.rows("products").single().text("name"))
        assertFalse(public.has("profiles")); assertFalse(public.toString().contains("credential"))
        assertFalse(public.rows("businesses").single().has("ownerId"))
        action(otherOwner, "toggleOpen", obj("id" to b.text("id"), "open" to false), 400)
        action(client, "saveProduct", p.put("price", 1), 400)
        action(owner, "saveProduct", p.put("price", 4200).put("name", "Pique especial"))
        assertEquals(4200, request("/api/state", client).rows("products").single().getInt("price"))
        action(owner, "toggleOpen", obj("id" to b.text("id"), "open" to false))
        assertFalse(request("/api/state", client).rows("businesses").single().getBoolean("open"))
        action(owner, "saveProduct", p.put("active", false))
        assertTrue(request("/api/state", client).rows("products").isEmpty())
        assertEquals(1, request("/api/state", owner).rows("products").size)
    }

    @Test fun accountsPersistAndSessionsCannotBeSelectedById() {
        request("/api/register", body = obj("name" to "Admin", "email" to "admin@example.com", "role" to "admin", "password" to password), expected = 400)
        request("/api/register", body = obj("name" to "Owner", "email" to "owner@example.com", "role" to "owner", "password" to "123"), expected = 400)
        val token = register("owner@example.com")
        action(token, "saveBusiness", restaurant())
        request("/api/state", "invented-token", expected = 401)
        request("/api/action", body = obj("command" to "toggleOpen", "args" to obj()), expected = 401)
        request("/api/login", body = obj("email" to "owner@example.com", "password" to "incorrect"), expected = 401)
        server.close(); server = ApiServer(directory, port = 0); server.start()
        request("/api/state", token, expected = 401)
        val next = request("/api/login", body = obj("email" to "owner@example.com", "password" to password))
        assertEquals(1, next.getJSONObject("state").rows("businesses").size)
        assertFalse(Files.readString(directory.resolve("market.json")).contains(password))
        request("/api/logout", next.text("token"), obj())
        request("/api/state", next.text("token"), expected = 401)
    }

    @Test fun onlyCochabambaRestaurantsAreAccepted() {
        val owner = register("owner@example.com")
        action(owner, "saveBusiness", restaurant().put("city", "La Paz"), 400)
        action(owner, "saveBusiness", restaurant().put("type", "Tienda"), 400)
        action(owner, "saveBusiness", restaurant().put("location", obj("lat" to -16.5, "lng" to -68.1)), 400)
        assertTrue(request("/api/state").rows("businesses").isEmpty())
        publishedRestaurant(owner)
        assertEquals("Cochabamba", request("/api/state").rows("businesses").single().text("city"))
    }

    @Test fun photosAreValidatedPublishedAndSurviveRestart() {
        val owner = register("owner@example.com")
        val b = publishedRestaurant(owner)
        val buffer = java.io.ByteArrayOutputStream()
        javax.imageio.ImageIO.write(java.awt.image.BufferedImage(30, 20, java.awt.image.BufferedImage.TYPE_INT_RGB), "jpg", buffer)
        fun upload(bytes: ByteArray, token: String = owner) = http.send(HttpRequest.newBuilder(URI(base + "/api/images"))
            .header("Authorization", "Bearer $token").POST(HttpRequest.BodyPublishers.ofByteArray(bytes)).build(), HttpResponse.BodyHandlers.ofString())
        assertEquals(400, upload("not a photo".toByteArray()).statusCode())
        assertEquals(401, upload(buffer.toByteArray(), "bad-token").statusCode())
        val response = upload(buffer.toByteArray())
        assertEquals(201, response.statusCode())
        val image = JSONObject(response.body()).text("image")
        action(owner, "saveProduct", dish(b.text("id")).put("image", image))
        assertEquals(image, request("/api/state").rows("products").single().text("image"))
        val cover = uploadedImage(owner)
        action(owner, "saveBusiness", b.copy().put("image", "/images/" + java.util.UUID.randomUUID() + ".jpg"), 400)
        action(owner, "saveBusiness", b.copy().put("image", cover))
        assertEquals(cover, request("/api/state", owner).rows("businesses").single().text("image"))
        server.close(); server = ApiServer(directory, port = 0); server.start()
        val photo = http.send(HttpRequest.newBuilder(URI(base + image)).build(), HttpResponse.BodyHandlers.ofByteArray())
        assertEquals(200, photo.statusCode()); assertTrue(photo.body().size > 100)
        assertEquals("image/jpeg", photo.headers().firstValue("Content-Type").get())
    }

    @Test fun simultaneousOrdersDoNotOversellAndOrderStatusIsShared() {
        val owner = register("owner@example.com")
        val first = register("first@example.com", "client")
        val second = register("second@example.com", "client")
        val b = publishedRestaurant(owner)
        val p = action(owner, "saveProduct", dish(b.text("id"))).rows("products").single()
        fun order(key: String) = obj("requestId" to key, "businessId" to b.text("id"), "customer" to "Ana Pérez", "phone" to "70712345",
            "address" to "Avenida de prueba 123", "notes" to "", "location" to obj("lat" to -17.38, "lng" to -66.15),
            "shipping" to 500, "lines" to JSONArray(listOf(obj("productId" to p.text("id"), "unitPrice" to 3500, "quantity" to 1))))
        val tasks = listOf(first to "request-first", second to "request-second").map { (token, key) ->
            val payload = obj("command" to "placeOrder", "args" to order(key))
            http.sendAsync(HttpRequest.newBuilder(URI(base + "/api/action")).header("Authorization", "Bearer $token")
                .POST(HttpRequest.BodyPublishers.ofString(payload.toString())).build(), HttpResponse.BodyHandlers.ofString())
        }
        val results = tasks.map { it.join() }
        assertEquals(listOf(200, 400), results.map { it.statusCode() }.sorted())
        val winner = if (results[0].statusCode() == 200) first else second
        val key = if (winner == first) "request-first" else "request-second"
        action(winner, "placeOrder", order(key)) // duplicate retry is harmless
        val owned = request("/api/state", owner)
        assertEquals(0, owned.rows("products").single().getInt("stock"))
        val id = owned.rows("orders").single().text("id")
        action(owner, "receiveOrder", obj("id" to id))
        action(owner, "dispatchOrder", obj("id" to id, "driverName" to "Luis Pérez", "driverPhone" to "70712345"))
        assertEquals("onWay", request("/api/state", winner).rows("orders").single().text("status"))
        action(winner, "confirmOrder", obj("id" to id))
        assertEquals("delivered", request("/api/state", owner).rows("orders").single().text("status"))
        assertTrue(request("/api/state", if (winner == first) second else first).rows("orders").isEmpty())
        val supervised = request("/api/state", admin).rows("orders").single()
        assertEquals("delivered", supervised.text("status"))
        assertEquals("Ana Pérez", supervised.text("customer"))
    }

    @Test fun qrPaymentsNeedTheReceiptAndOwnersCanRejectTheOrder() {
        val owner = register("owner@example.com")
        val client = register("client@example.com", "client")
        val business = publishedRestaurant(owner)
        val product = action(owner, "saveProduct", dish(business.text("id")).put("stock", 5)).rows("products").single()
        fun order(key: String) = obj("requestId" to key, "businessId" to business.text("id"), "customer" to "Ana Pérez",
            "phone" to "70712345", "address" to "Avenida de prueba 123", "notes" to "",
            "location" to obj("lat" to -17.38, "lng" to -66.15), "shipping" to 500,
            "lines" to JSONArray(listOf(obj("productId" to product.text("id"), "unitPrice" to 3500, "quantity" to 2))))
        action(client, "placeOrder", order("sin-qr-publicado").put("paymentMethod", "qr"), 400)
        val code = uploadedImage(owner)
        action(owner, "saveBusiness", business.copy().put("qr", code))
        action(admin, "reviewBusiness", obj("id" to business.text("id"), "approve" to true, "note" to "Datos verificados"))
        assertEquals(code, request("/api/state").rows("businesses").single().text("qr"))
        val receipt = uploadedImage(client)
        action(client, "placeOrder", order("sin-comprobante").put("paymentMethod", "qr"), 400)
        action(client, "placeOrder", order("comprobante-inventado").put("paymentMethod", "qr")
            .put("paymentReceipt", "/images/" + java.util.UUID.randomUUID() + ".jpg"), 400)
        val placed = action(client, "placeOrder", order("pago-con-qr").put("paymentMethod", "qr")
            .put("paymentReceipt", receipt)).rows("orders").single()
        assertEquals("qr", placed.text("paymentMethod"))
        assertEquals(receipt, placed.text("paymentReceipt"))
        assertEquals(3, request("/api/state", owner).rows("products").single().getInt("stock"))
        action(client, "rejectOrder", obj("id" to placed.text("id"), "note" to "Intento sin permiso"), 400)
        action(owner, "rejectOrder", obj("id" to placed.text("id"), "note" to "El pago no llegó a la cuenta"))
        val closed = request("/api/state", client).rows("orders").single()
        assertEquals("rejected", closed.text("status"))
        assertEquals("El pago no llegó a la cuenta", closed.text("reviewNote"))
        assertEquals(5, request("/api/state", owner).rows("products").single().getInt("stock"))
        action(owner, "receiveOrder", obj("id" to placed.text("id")), 400)
    }

    @Test fun administratorManagesAccountsWithoutExposingSecretsOrAllowingEscalation() {
        val client = register("visitor@example.com", "client")
        val newUser = obj("name" to "Nuevo dueño", "email" to "new@example.com", "role" to "owner", "password" to password)
        request("/api/admin/users", client, newUser, 403)
        request("/api/admin/users", body = newUser, expected = 401)
        request("/api/bootstrap", body = newUser, expected = 404)
        val created = request("/api/admin/users", admin, newUser)
        assertFalse(created.toString().contains("credential")); assertFalse(created.toString().contains(password))
        assertFalse(created.toString().contains("authVersion"))
        assertFalse(request("/api/state", client).has("users"))
        val owner = created.rows("users").single { it.text("email") == "new@example.com" }
        val token = request("/api/login", body = obj("email" to "new@example.com", "password" to password)).text("token")
        val changedPassword = "Otra-clave-segura-2026"
        request("/api/admin/users", admin, owner.copy().put("email", "updated@example.com").put("password", changedPassword).put("role", "admin"))
        request("/api/state", token, expected = 401)
        request("/api/login", body = obj("email" to "new@example.com", "password" to password), expected = 401)
        val updated = request("/api/login", body = obj("email" to "updated@example.com", "password" to changedPassword))
        assertEquals("owner", updated.getJSONObject("state").getJSONObject("user").text("role"))
        val adminId = created.getJSONObject("user").text("id")
        action(admin, "setUserDisabled", obj("id" to adminId, "disabled" to true, "note" to "Auto bloqueo"), 400)
        assertEquals("admin", request("/api/state", admin).getJSONObject("user").text("role"))
        assertFalse(Files.readString(directory.resolve("market.json")).contains(changedPassword))
    }

    @Test fun disablingAnOwnerRevokesSessionsAndHidesRestaurantsUntilReactivated() {
        val ownerToken = register("owner@example.com")
        publishedRestaurant(ownerToken)
        val ownerId = request("/api/state", ownerToken).getJSONObject("user").text("id")
        action(admin, "setUserDisabled", obj("id" to ownerId, "disabled" to true, "note" to "Revisión de cuenta"))
        request("/api/state", ownerToken, expected = 401)
        request("/api/login", body = obj("email" to "owner@example.com", "password" to password), expected = 403)
        assertTrue(request("/api/state").rows("businesses").isEmpty())
        action(admin, "setUserDisabled", obj("id" to ownerId, "disabled" to false, "note" to "Cuenta verificada"))
        request("/api/state", ownerToken, expected = 401)
        val fresh = request("/api/login", body = obj("email" to "owner@example.com", "password" to password))
        assertEquals(1, fresh.getJSONObject("state").rows("businesses").size)
        assertEquals(1, request("/api/state").rows("businesses").size)
    }

    @Test fun paymentAndBusinessApprovalsAreIndependentAndCannotBeBypassedByOwners() {
        val owner = register("owner@example.com")
        val client = register("client@example.com", "client")
        val business = action(owner, "saveBusiness", restaurant()).rows("businesses").single()
        assertTrue(request("/api/state").rows("businesses").isEmpty())
        val submission = obj("businessId" to business.text("id"), "requestId" to "payment-request-001", "reference" to "REF-VERIFICADA-001",
            "receipt" to uploadedImage(owner), "amount" to 1, "days" to 9999, "status" to "approved")
        action(owner, "submitPayment", submission.copy().apply { remove("receipt") }, 400)
        action(owner, "submitPayment", submission.copy().put("receipt", "/images/" + java.util.UUID.randomUUID() + ".jpg"), 400)
        val payment = action(owner, "submitPayment", submission).rows("payments").single()
        assertEquals(submission.text("receipt"), payment.text("receipt"))
        assertEquals(9900, payment.getInt("amount")); assertEquals(30, payment.getInt("days")); assertEquals("pending", payment.text("status"))
        assertTrue(request("/api/state", client).rows("payments").isEmpty())
        action(owner, "reviewPayment", obj("id" to payment.text("id"), "approve" to true, "note" to "Intento sin permiso"), 400)
        val review = obj("command" to "reviewPayment", "args" to obj("id" to payment.text("id"), "approve" to true, "note" to "Verificado en banco"))
        val before = java.time.Instant.now()
        val reviews = (1..2).map { http.sendAsync(HttpRequest.newBuilder(URI(base + "/api/action"))
            .header("Authorization", "Bearer $admin").POST(HttpRequest.BodyPublishers.ofString(review.toString())).build(), HttpResponse.BodyHandlers.ofString()) }
        assertEquals(listOf(200, 400), reviews.map { it.join().statusCode() }.sorted())
        val state = request("/api/state", owner)
        val expiry = java.time.Instant.parse(state.rows("businesses").single().text("paidUntil"))
        assertTrue(expiry.isAfter(before.plusSeconds(29 * 86400)))
        assertTrue(expiry.isBefore(before.plusSeconds(31 * 86400)))
        assertEquals("Administración", state.rows("payments").single().text("reviewerName"))
        assertTrue(request("/api/state").rows("businesses").isEmpty())
        assertEquals(1, action(owner, "submitPayment", submission).rows("payments").size)
        action(admin, "reviewBusiness", obj("id" to business.text("id"), "approve" to true, "note" to "Restaurante verificado"))
        assertEquals(1, request("/api/state").rows("businesses").size)
        action(owner, "saveBusiness", business.copy().put("name", "Nombre actualizado"))
        assertTrue(request("/api/state").rows("businesses").isEmpty())
        assertEquals(expiry.toString(), request("/api/state", owner).rows("businesses").single().text("paidUntil"))
    }

    @Test fun rejectedPaymentsKeepTheirHistoryAndBootstrapCannotReplaceAnAdmin() {
        val owner = register("owner@example.com")
        val business = action(owner, "saveBusiness", restaurant()).rows("businesses").single()
        val args = obj("businessId" to business.text("id"), "requestId" to "rejected-payment-001",
            "reference" to "REFERENCIA-001", "receipt" to uploadedImage(owner))
        val payment = action(owner, "submitPayment", args).rows("payments").single()
        action(admin, "reviewPayment", obj("id" to payment.text("id"), "approve" to false, "note" to "Referencia no encontrada"))
        val payments = action(owner, "submitPayment", args.copy().put("requestId", "replacement-payment-002").put("reference", "REFERENCIA-002")).rows("payments")
        assertEquals(setOf("pending", "rejected"), payments.map { it.text("status") }.toSet())
        server.close()
        try { bootstrapInitialAdmin(directory, "Otro admin", "replacement@example.com", password); fail("No debe reemplazar al administrador") }
        catch (_: IllegalArgumentException) { /* protected bootstrap */ }
        finally { server = ApiServer(directory, port = 0); server.start() }
        request("/api/login", body = obj("email" to "admin@caserit.app", "password" to password))
        request("/api/login", body = obj("email" to "replacement@example.com", "password" to password), expected = 401)
    }
}
