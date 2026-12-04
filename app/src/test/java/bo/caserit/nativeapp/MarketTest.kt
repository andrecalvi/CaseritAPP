package bo.caserit.nativeapp

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.time.Instant

class MarketTest {
    private class Memory : MarketPersistence {
        var raw: String? = null
        var fail = false
        override fun read() = raw
        override fun write(value: String) { if (fail) error("Disco lleno"); raw = value }
    }
    private lateinit var disk: Memory
    private lateinit var market: Market
    private lateinit var business: JSONObject
    private lateinit var product: JSONObject
    @Before fun setup() {
        disk = Memory()
        market = Market(disk) { Instant.parse("2026-11-17T12:00:00Z") }
        val state = market.login("local-client")
        business = state.rows("businesses").first()
        product = state.rows("products").first { it.text("businessId") == business.text("id") }
    }
    private fun order(key: String = "request-12345", qty: Int = 2) = obj(
        "requestId" to key, "businessId" to business.text("id"), "customer" to "Ana Pérez", "phone" to "70712345",
        "address" to "Calle de prueba 123", "notes" to "", "location" to obj("lat" to -16.51, "lng" to -68.12),
        "shipping" to business.getLong("shipping"), "lines" to JSONArray(listOf(
            obj("productId" to product.text("id"), "unitPrice" to product.getLong("price"), "quantity" to qty))))
    private fun fails(block: () -> Unit) {
        try { block(); fail("La operación debía rechazarse") } catch (_: IllegalArgumentException) {} catch (_: IllegalStateException) {}
    }
    @Test fun orderPersistsWithExactTotalAndStock() {
        val s = market.action("placeOrder", order())
        val o = s.rows("orders").single()
        assertEquals(2 * product.getLong("price") + business.getLong("shipping"), o.getLong("total"))
        assertEquals(48, s.rows("products").first { it.text("id") == product.text("id") }.getInt("stock"))
        val reopened = Market(disk).load()
        assertEquals(o.text("id"), reopened.rows("orders").single().text("id"))
        assertEquals("local-client", reopened.getJSONObject("user").text("id"))
    }
    @Test fun refreshesOriginalCatalogTextWithoutLosingOrdersOrCustomDescriptions() {
        market.action("placeOrder", order())
        val saved = JSONObject(disk.raw!!)
        val b = saved.rows("businesses").first()
        b.put("address", b.text("zone") + ", local de ejemplo")
        saved.rows("products")[0].put("description", "Producto de ejemplo local.")
        saved.rows("products")[1].put("description", "Receta especial del negocio")
        disk.raw = saved.toString()

        val reopened = Market(disk).load()
        assertEquals(b.text("zone") + ", " + b.text("city"), reopened.rows("businesses").first().text("address"))
        assertEquals("Una selección de la casa para disfrutar.", reopened.rows("products")[0].text("description"))
        assertEquals("Receta especial del negocio", reopened.rows("products")[1].text("description"))
        assertEquals(saved.getJSONArray("orders").toString(), reopened.getJSONArray("orders").toString())
        assertEquals(48, reopened.rows("products")[0].getInt("stock"))
        assertEquals("local-client", reopened.getJSONObject("user").text("id"))
        assertEquals(reopened.rows("businesses").first().text("address"),
            JSONObject(disk.raw!!).rows("businesses").first().text("address"))
    }

    @Test fun duplicateRequestDoesNotDeductStockTwice() {
        market.action("placeOrder", order())
        val state = market.action("placeOrder", order())
        assertEquals(1, state.rows("orders").size)
        assertEquals(48, state.rows("products").first { it.text("id") == product.text("id") }.getInt("stock"))
    }
    @Test fun failedSaveLeavesOrderAndInventoryUnchangedThenRetryWorks() {
        val before = disk.raw
        disk.fail = true
        fails { market.action("placeOrder", order()) }
        assertEquals(before, disk.raw)
        assertTrue(market.load().rows("orders").isEmpty())
        assertEquals(50, market.load().rows("products").first { it.text("id") == product.text("id") }.getInt("stock"))
        disk.fail = false
        assertEquals(1, market.action("placeOrder", order()).rows("orders").size)
    }
    @Test fun stockShortageDoesNotWrite() {
        val before = disk.raw
        fails { market.action("placeOrder", order(qty = 51)) }
        assertEquals(before, disk.raw)
    }
    @Test fun rejectsChangedPriceAndShipping() {
        val a = order()
        a.getJSONArray("lines").getJSONObject(0).put("unitPrice", 1)
        fails { market.action("placeOrder", a) }
        fails { market.action("placeOrder", order().put("shipping", 0)) }
        assertTrue(market.load().rows("orders").isEmpty())
    }
    @Test fun rejectsDuplicateProductsAndMixedBusinesses() {
        val duplicate = order()
        duplicate.getJSONArray("lines").put(duplicate.getJSONArray("lines").getJSONObject(0).copy())
        fails { market.action("placeOrder", duplicate) }
        val other = market.load().rows("products").first { it.text("businessId") != business.text("id") }
        val mixed = order()
        mixed.getJSONArray("lines").put(obj("productId" to other.text("id"), "unitPrice" to other.getLong("price"), "quantity" to 1))
        fails { market.action("placeOrder", mixed) }
    }
    @Test fun completeOrderLifecycleWithRoleChecksAndNotifications() {
        val id = market.action("placeOrder", order()).rows("orders").single().text("id")
        fails { market.action("receiveOrder", obj("id" to id)) }
        fails { market.action("confirmOrder", obj("id" to id)) }
        val owner = market.login("local-owner")
        assertFalse(owner.rows("notifications").isEmpty())
        fails { market.action("dispatchOrder", obj("id" to id, "driverName" to "Juan López", "driverPhone" to "70712345")) }
        market.action("receiveOrder", obj("id" to id))
        fails { market.action("receiveOrder", obj("id" to id)) }
        market.action("dispatchOrder", obj("id" to id, "driverName" to "Juan López", "driverPhone" to "70712345"))
        fails { market.action("confirmOrder", obj("id" to id)) }
        market.login("local-client")
        val delivered = market.action("confirmOrder", obj("id" to id)).rows("orders").single()
        assertEquals("delivered", delivered.text("status"))
        assertEquals(3, delivered.rows("timeline").size)
        assertEquals("Juan López", delivered.getJSONObject("driver").text("name"))
        assertTrue(market.action("readNotifications", JSONObject()).rows("notifications").all { it.optBoolean("read") })
    }
    @Test fun foreignProfilesCannotManageBusinessesOrOrders() {
        val id = market.action("placeOrder", order()).rows("orders").single().text("id")
        market.register("Otro dueño", "otro@ejemplo.bo", "owner")
        fails { market.action("toggleOpen", obj("id" to business.text("id"), "open" to false)) }
        fails { market.action("receiveOrder", obj("id" to id)) }
        market.register("Otro cliente", "cliente2@ejemplo.bo", "client")
        assertTrue(market.load().rows("orders").isEmpty())
        fails { market.action("confirmOrder", obj("id" to id)) }
    }
    @Test fun guestsHaveNoPrivateRecords() {
        market.action("placeOrder", order())
        val guest = market.login(null)
        assertTrue(guest.rows("orders").isEmpty())
        assertTrue(guest.rows("payments").isEmpty())
        assertTrue(guest.rows("audit").isEmpty())
        assertTrue(guest.rows("businesses").none { it.has("ownerId") || it.has("reviewNote") })
        fails { market.action("placeOrder", order()) }
    }
    @Test fun editedBusinessRequiresApprovalAndCannotReceiveOrders() {
        market.login("local-owner")
        val edited = business.copy().put("name", "Nuevo nombre")
        market.action("saveBusiness", edited)
        val client = market.login("local-client")
        assertTrue(client.rows("businesses").none { it.text("id") == business.text("id") })
        fails { market.action("placeOrder", order()) }
        market.login("local-admin")
        market.action("reviewBusiness", obj("id" to business.text("id"), "approve" to true, "note" to "Datos correctos"))
        assertTrue(market.login("local-client").rows("businesses").any { it.text("id") == business.text("id") })
    }
    @Test fun membershipReviewIsSeparateFromBusinessApprovalAndIdempotent() {
        market.login("local-owner")
        val fresh = business.copy().apply { remove("id") }.put("name", "Nuevo negocio")
        val created = market.action("saveBusiness", fresh).rows("businesses").last()
        val bid = created.text("id")
        val receipt = "local:12345678-1234-1234-1234-123456789abc.jpg"
        val args = obj("businessId" to bid, "requestId" to "membership-123", "reference" to "REF-12345", "receipt" to receipt)
        fails { market.action("submitPayment", args.copy().apply { remove("receipt") }) }
        fails { market.action("submitPayment", args.copy().put("receipt", "file:///private/comprobante.jpg")) }
        val first = market.action("submitPayment", args)
        val payment = first.rows("payments").first()
        assertEquals(receipt, payment.text("receipt"))
        assertEquals(1, market.action("submitPayment", args).rows("payments").size)
        fails { market.action("reviewPayment", obj("id" to payment.text("id"), "approve" to true, "note" to "Correcto")) }
        market.login("local-admin")
        val reviewed = market.action("reviewPayment", obj("id" to payment.text("id"), "approve" to true, "note" to "Correcto"))
        val b = reviewed.rows("businesses").first { it.text("id") == bid }
        assertFalse(market.published(b))
        assertEquals("2026-12-17T12:00:00Z", b.text("paidUntil"))
        fails { market.action("reviewPayment", obj("id" to payment.text("id"), "approve" to true, "note" to "Correcto")) }
        val approved = market.action("reviewBusiness", obj("id" to bid, "approve" to true, "note" to "Información correcta"))
        assertTrue(market.published(approved.rows("businesses").first { it.text("id") == bid }))
        val suspended = market.action("suspendBusiness", obj("id" to bid, "suspend" to true, "note" to "Revisión pendiente"))
        assertFalse(market.published(suspended.rows("businesses").first { it.text("id") == bid }))
    }
    @Test fun expiredBusinessIsNotPublic() {
        assertFalse(market.published(business.copy().put("paidUntil", "2020-01-01T00:00:00Z")))
    }
    @Test fun legacyRestaurantsOutsideCochabambaArePreservedButNotPublic() {
        val saved = JSONObject(disk.raw!!)
        val legacy = saved.rows("businesses").first()
        legacy.put("city", "La Paz").put("location", obj("lat" to -16.509, "lng" to -68.127))
        disk.raw = saved.toString()
        val reopened = Market(disk)
        assertTrue(reopened.login("local-client").rows("businesses").none { it.text("id") == legacy.text("id") })
        assertTrue(reopened.login("local-owner").rows("businesses").any { it.text("id") == legacy.text("id") && it.text("city") == "La Paz" })
        assertEquals(3, JSONObject(disk.raw!!).rows("businesses").size)
    }
    @Test fun dishImageIsPreservedUnlessExplicitlyReplacedOrRemoved() {
        market.login("local-owner")
        val image = "local:12345678-1234-1234-1234-123456789abc.jpg"
        market.action("saveProduct", product.copy().put("image", image))
        assertEquals(image, market.action("saveProduct", product.copy().put("name", "Sajta especial")).rows("products").first().text("image"))
        fails { market.action("saveProduct", product.copy().put("image", "file:///private/photo.jpg")) }
        assertEquals("", market.action("saveProduct", product.copy().put("image", "")).rows("products").first().text("image"))
    }
    @Test fun businessCoverPhotoIsValidatedAndPreserved() {
        market.login("local-owner")
        val cover = "local:aaaaaaaa-1111-2222-3333-444444444444.jpg"
        val saved = market.action("saveBusiness", business.copy().put("image", cover))
        assertEquals(cover, saved.rows("businesses").first { it.text("id") == business.text("id") }.text("image"))
        val kept = market.action("saveBusiness", business.copy().apply { remove("image") })
        assertEquals(cover, kept.rows("businesses").first { it.text("id") == business.text("id") }.text("image"))
        fails { market.action("saveBusiness", business.copy().put("image", "http://ejemplo.com/foto.jpg")) }
    }
    @Test fun qrOrdersNeedThePublishedCodeAndItsReceipt() {
        val receipt = "local:99999999-8888-7777-6666-555555555555.jpg"
        fails { market.action("placeOrder", order().put("paymentMethod", "qr").put("paymentReceipt", receipt)) }
        market.login("local-owner")
        market.action("saveBusiness", business.copy().put("qr", "local:11112222-3333-4444-5555-666677778888.jpg"))
        market.login("local-admin")
        market.action("reviewBusiness", obj("id" to business.text("id"), "approve" to true, "note" to "Datos correctos"))
        market.login("local-client")
        fails { market.action("placeOrder", order().put("paymentMethod", "qr")) }
        fails { market.action("placeOrder", order().put("paymentMethod", "tarjeta")) }
        val placed = market.action("placeOrder", order().put("paymentMethod", "qr")
            .put("paymentReceipt", receipt)).rows("orders").first()
        assertEquals("qr", placed.text("paymentMethod"))
        assertEquals(receipt, placed.text("paymentReceipt"))
    }

    @Test fun cashOrdersKeepWorkingWithoutAnyReceipt() {
        val placed = market.action("placeOrder", order()).rows("orders").first()
        assertEquals("cash_on_delivery", placed.text("paymentMethod"))
        assertEquals("", placed.text("paymentReceipt"))
    }

    @Test fun rejectingAnOrderReturnsThePortionsAndClosesIt() {
        val placed = market.action("placeOrder", order()).rows("orders").first()
        assertEquals(48, market.load().rows("products").first { it.text("id") == product.text("id") }.getInt("stock"))
        market.login("local-owner")
        fails { market.action("rejectOrder", obj("id" to placed.text("id"))) }
        val reviewed = market.action("rejectOrder", obj("id" to placed.text("id"), "note" to "Hoy no hay ingredientes"))
        val closed = reviewed.rows("orders").first()
        assertEquals("rejected", closed.text("status"))
        assertEquals("Hoy no hay ingredientes", closed.text("reviewNote"))
        assertEquals(50, reviewed.rows("products").first { it.text("id") == product.text("id") }.getInt("stock"))
        fails { market.action("receiveOrder", obj("id" to placed.text("id"))) }
        fails { market.action("rejectOrder", obj("id" to placed.text("id"), "note" to "Otro motivo")) }
    }

    @Test fun corruptDataIsNotOverwritten() {
        val broken = Memory().apply { raw = "{malformed" }
        fails { Market(broken).load() }
        assertEquals("{malformed", broken.raw)
    }
    @Test fun coordinatesAndPhoneAreValidated() {
        fails { market.action("placeOrder", order().put("location", obj("lat" to 91, "lng" to 0))) }
        fails { market.action("placeOrder", order().put("location", obj("lat" to 0, "lng" to 181))) }
        fails { market.action("placeOrder", order().put("phone", "12345678")) }
        assertEquals(1, market.action("placeOrder", order().put("phone", "+591 70712345")).rows("orders").size)
    }
    @Test fun profileValidationAndSaveFailurePreserveSelection() {
        fails { market.register("Admin", "a@b.bo", "admin") }
        fails { market.register("Ana", "no-es-correo", "client") }
        fails { market.register("Ana", "cliente@caserit.app", "client") }
        disk.fail = true
        fails { market.login("local-owner") }
        assertEquals("client", market.load().getJSONObject("user").text("role"))
    }
    @Test fun editsToReturnedViewDoNotChangeStoredData() {
        market.load().rows("products").first().put("stock", 0)
        assertEquals(50, market.load().rows("products").first().getInt("stock"))
    }
    @Test fun currencyDoesNotUseFloatingPointParsing() {
        assertEquals(9900, cents("99"))
        assertEquals(1234, cents("12,34"))
        assertEquals(1, cents("0.01"))
        fails { cents("1.999") }
        fails { cents("-1") }
        fails { cents("NaN") }
        assertEquals("cafe", normalized("Café"))
    }

    @Test fun administrativeUserChangesAreAtomicAndNeverExposeCredentials() {
        market.login("local-admin")
        val args = obj("name" to "Nuevo usuario", "email" to "nuevo@caserit.app", "role" to "owner")
        disk.fail = true
        fails { market.adminSaveAccount("local-admin", args, "stored-hash") }
        disk.fail = false
        assertFalse(market.load().rows("users").any { it.text("email") == "nuevo@caserit.app" })
        val created = market.adminSaveAccount("local-admin", args, "stored-hash")
        assertFalse(created.toString().contains("stored-hash"))
        val account = created.rows("users").single { it.text("email") == "nuevo@caserit.app" }
        fails { market.adminSaveAccount("local-client", account.copy().put("name", "Intento ajeno"), null) }
        fails { market.adminSaveAccount("local-admin", account.copy().put("email", "cliente@caserit.app"), null) }
        assertEquals("Nuevo usuario", market.sessionView("local-admin").rows("users").single { it.text("id") == account.text("id") }.text("name"))
    }

    @Test fun disabledAccountsCannotPerformActionsAndReactivationKeepsBusinessSuspension() {
        market.login("local-admin")
        market.action("suspendBusiness", obj("id" to business.text("id"), "suspend" to true, "note" to "Revisión necesaria"))
        market.action("setUserDisabled", obj("id" to "local-owner", "disabled" to true, "note" to "Cuenta en revisión"))
        fails { market.login("local-owner") }
        fails { market.sessionAction("local-owner", "toggleOpen", obj("id" to business.text("id"), "open" to true)) }
        market.action("setUserDisabled", obj("id" to "local-owner", "disabled" to false, "note" to "Cuenta verificada"))
        val restored = market.login("local-owner").rows("businesses").single { it.text("id") == business.text("id") }
        assertTrue(restored.optBoolean("suspended"))
        assertFalse(market.published(restored))
    }
}
