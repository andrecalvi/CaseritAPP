// server/src/test/kotlin/PostgresPersistenceTest.kt
package bo.caserit.server

import bo.caserit.nativeapp.Market
import bo.caserit.nativeapp.obj
import bo.caserit.nativeapp.rows
import bo.caserit.nativeapp.text
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume
import org.junit.Before
import org.junit.Test
import java.sql.DriverManager
import java.time.Duration
import java.time.Instant

class PostgresPersistenceTest {
    private val url = System.getenv("CASERIT_TEST_DB_URL") ?: ""
    private val user = System.getenv("CASERIT_TEST_DB_USER") ?: "postgres"
    private val password = System.getenv("CASERIT_TEST_DB_PASSWORD") ?: ""
    private lateinit var settings: DatabaseSettings
    private var storage: PostgresPersistence? = null

    @Before fun requireDatabase() {
        Assume.assumeTrue("Define CASERIT_TEST_DB_URL para ejecutar las pruebas de PostgreSQL", url.isNotBlank())
        settings = DatabaseSettings(url, user, password)
        storage = PostgresPersistence(settings, null).also { it.write(emptyState) }
    }

    @After fun release() { storage?.close() }

    private fun reopened(): PostgresPersistence = PostgresPersistence(settings, null)

    private fun query(sql: String): List<List<String>> {
        DriverManager.getConnection(settings.url, settings.user, settings.password).use { connection ->
            connection.createStatement().use { statement ->
                statement.executeQuery(sql).use { result ->
                    val rows = mutableListOf<List<String>>()
                    while (result.next()) {
                        rows.add((1..result.metaData.columnCount).map { result.getString(it) ?: "" })
                    }
                    return rows
                }
            }
        }
    }

    private fun restaurant() = obj("name" to "La Caserita", "type" to "Restaurante", "category" to "Comida boliviana",
        "description" to "Sabor de casa y recetas de nuestra tierra", "city" to "Cochabamba", "zone" to "Recoleta",
        "address" to "Avenida Pando 123", "hours" to "Lunes a sábado 09:00 a 20:00", "phone" to "70712345",
        "location" to obj("lat" to -17.378, "lng" to -66.153), "shipping" to 1000, "open" to true)

    @Test fun completeFlowIsStoredInRelationalTablesAndSurvivesReopening() {
        val market = Market(storage!!)
        val adminId = market.bootstrapAdmin("Administración", "admin@prueba.bo", "hash-administrador")
        val ownerId = market.registerAccount("María Salazar", "duena@prueba.bo", "owner", "hash-duena")
        val clientId = market.registerAccount("Andrea Gutiérrez", "cliente@prueba.bo", "client", "hash-cliente")

        val businessId = market.sessionAction(ownerId, "saveBusiness", restaurant())
            .rows("businesses").single().text("id")
        val receipt = "local:11111111-2222-3333-4444-555555555555.jpg"
        val paymentId = market.sessionAction(ownerId, "submitPayment", obj("businessId" to businessId,
            "requestId" to "solicitud-afiliacion-1", "reference" to "TRANSFERENCIA-001", "receipt" to receipt))
            .rows("payments").single().text("id")
        market.sessionAction(adminId, "reviewPayment", obj("id" to paymentId, "approve" to true, "note" to "Comprobante verificado"))
        market.sessionAction(adminId, "reviewBusiness", obj("id" to businessId, "approve" to true, "note" to "Datos verificados"))
        val productId = market.sessionAction(ownerId, "saveProduct", obj("businessId" to businessId, "name" to "Sajta de pollo",
            "category" to "Favoritos", "description" to "Receta de la casa", "price" to 2800, "stock" to 20,
            "active" to true, "image" to "local:66666666-7777-8888-9999-000000000000.jpg"))
            .rows("products").single().text("id")
        val orderId = market.sessionAction(clientId, "placeOrder", obj("requestId" to "solicitud-pedido-1",
            "businessId" to businessId, "customer" to "Andrea Gutiérrez", "phone" to "70798765",
            "address" to "Calle Lanza 456 entre Colombia y Ecuador", "notes" to "Timbre azul",
            "location" to obj("lat" to -17.3895, "lng" to -66.1568), "shipping" to 1000,
            "lines" to JSONArray(listOf(obj("productId" to productId, "unitPrice" to 2800, "quantity" to 2)))))
            .rows("orders").single().text("id")
        market.sessionAction(ownerId, "receiveOrder", obj("id" to orderId))
        market.sessionAction(ownerId, "dispatchOrder", obj("id" to orderId, "driverName" to "Luis Pérez", "driverPhone" to "70711223"))
        market.sessionAction(clientId, "confirmOrder", obj("id" to orderId))

        val before = market.sessionView(ownerId)
        storage!!.close()

        val market2 = Market(reopened())
        val after = market2.sessionView(ownerId)
        assertEquals(3, query("select id from users").size)
        assertEquals(listOf(listOf("Sajta de pollo", "2800", "18", "t")),
            query("select name, price_cents, stock, active from products"))
        assertEquals(listOf(listOf("TRANSFERENCIA-001", receipt, "9900", "approved", "Administración")),
            query("select reference, receipt, amount_cents, status, reviewer_name from payments"))
        assertEquals(listOf(listOf("delivered", "6600", "Luis Pérez", "cash_on_delivery")),
            query("select status, total_cents, driver_name, payment_method from orders"))
        assertEquals(listOf(listOf("Sajta de pollo", "2", "2800")),
            query("select name, quantity, unit_price_cents from order_lines"))
        assertEquals(listOf(listOf("received"), listOf("onWay"), listOf("delivered")),
            query("select status from order_timeline order by ord"))
        assertEquals(4, query("select table_name from information_schema.views where table_schema = 'public' and table_name like 'v\\_%'").size)

        val storedBusiness = after.rows("businesses").single()
        assertEquals("La Caserita", storedBusiness.text("name"))
        assertEquals(-17.378, storedBusiness.getJSONObject("location").getDouble("lat"), 0.000001)
        assertEquals(1000, storedBusiness.getLong("shipping"))
        assertTrue(storedBusiness.optBoolean("approved"))
        assertSameMoment(before.rows("businesses").single().text("paidUntil"), storedBusiness.text("paidUntil"))
        val storedOrder = after.rows("orders").single()
        assertEquals("delivered", storedOrder.text("status"))
        assertEquals(6600, storedOrder.getLong("total"))
        assertEquals("Luis Pérez", storedOrder.getJSONObject("driver").text("name"))
        assertEquals(3, storedOrder.rows("timeline").size)
        assertEquals(2, storedOrder.rows("lines").single().getLong("quantity"))
        assertEquals(listOf(listOf("confirmOrder")), query("select action from audit order by ord limit 1"))
        assertTrue(query("select id from audit").size >= 8)
        assertTrue(query("select id from notifications").size >= 4)
        assertFalse(after.toString().contains("hash-duena"))
    }

    @Test fun editingAnExistingRecordUpdatesItsRowInsteadOfDuplicating() {
        val market = Market(storage!!)
        val ownerId = market.registerAccount("María Salazar", "duena@prueba.bo", "owner", "hash-duena")
        val created = market.sessionAction(ownerId, "saveBusiness", restaurant()).rows("businesses").single()
        market.sessionAction(ownerId, "saveBusiness", created.put("name", "La Caserita del Centro"))
        assertEquals(listOf(listOf("La Caserita del Centro", "f")), query("select name, approved from businesses"))
        assertEquals(1, query("select id from businesses").size)
        val views = query("select table_name from information_schema.views where table_schema = 'public' and table_name like 'v\\_%' order by 1")
        assertEquals(listOf("v_la_caserita_del_centro_info", "v_la_caserita_del_centro_pagos",
            "v_la_caserita_del_centro_pedidos", "v_la_caserita_del_centro_platos"), views.map { it.single() })
    }

    private fun assertSameMoment(expected: String, actual: String) {
        val difference = Duration.between(Instant.parse(expected), Instant.parse(actual)).abs()
        assertTrue("$expected vs $actual", difference < Duration.ofMillis(1))
    }

    @Test fun emptyingTheStateClearsEveryTableAndView() {
        val market = Market(storage!!)
        val ownerId = market.registerAccount("María Salazar", "duena@prueba.bo", "owner", "hash-duena")
        market.sessionAction(ownerId, "saveBusiness", restaurant())
        assertEquals(1, query("select id from businesses").size)
        storage!!.write(emptyState)
        stateTables.forEach { assertEquals(it.name, 0, query("select 1 from ${it.name}").size) }
        assertEquals(0, query("select table_name from information_schema.views where table_schema = 'public' and table_name like 'v\\_%'").size)
        assertEquals(JSONObject(emptyState).toString().length, JSONObject(storage!!.read()).toString().length)
    }
}
