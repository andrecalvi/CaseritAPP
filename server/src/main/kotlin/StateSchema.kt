// server/src/main/kotlin/StateSchema.kt
package bo.caserit.server

import bo.caserit.nativeapp.text
import org.json.JSONObject
import java.sql.ResultSet
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset

internal class Column(
    val name: String,
    val ddl: String,
    val write: (JSONObject) -> Any?,
    val read: (ResultSet, JSONObject) -> Unit
)

internal class Child(
    val name: String,
    val field: String,
    val parentColumn: String,
    val columns: List<Column>
)

internal class Table(
    val name: String,
    val columns: List<Column>,
    val children: List<Child> = emptyList()
)

private fun nested(row: JSONObject, key: String): JSONObject =
    row.optJSONObject(key) ?: JSONObject().also { row.put(key, it) }

private fun textOf(name: String, key: String, ddl: String = "TEXT NOT NULL DEFAULT ''") = Column(name, ddl,
    { it.text(key) }, { rs, row -> row.put(key, rs.getString(name) ?: "") })

private fun optionalOf(name: String, key: String, ddl: String = "TEXT") = Column(name, ddl,
    { it.text(key).ifEmpty { null } }, { rs, row -> rs.getString(name)?.let { row.put(key, it) } })

private fun numberOf(name: String, key: String, ddl: String = "BIGINT NOT NULL DEFAULT 0") = Column(name, ddl,
    { it.optLong(key) }, { rs, row -> row.put(key, rs.getLong(name)) })

private fun flagOf(name: String, key: String, ddl: String = "BOOLEAN NOT NULL DEFAULT FALSE") = Column(name, ddl,
    { it.optBoolean(key) }, { rs, row -> row.put(key, rs.getBoolean(name)) })

private fun momentOf(name: String, key: String, ddl: String = "TIMESTAMPTZ") = Column(name, ddl,
    { runCatching { Instant.parse(it.text(key)).atOffset(ZoneOffset.UTC) }.getOrNull() },
    { rs, row -> rs.getObject(name, OffsetDateTime::class.java)?.let { row.put(key, it.toInstant().toString()) } })

private fun pointOf(name: String, axis: String) = Column(name, "DOUBLE PRECISION NOT NULL DEFAULT 0",
    { it.optJSONObject("location")?.optDouble(axis) ?: 0.0 },
    { rs, row -> nested(row, "location").put(axis, rs.getDouble(name)) })

private fun driverOf(name: String, key: String) = Column(name, "TEXT",
    { it.optJSONObject("driver")?.text(key)?.ifEmpty { null } },
    { rs, row -> rs.getString(name)?.let { nested(row, "driver").put(key, it) } })

private fun reference(table: String, cascade: Boolean = false, required: Boolean = true) =
    (if (required) "TEXT NOT NULL" else "TEXT") + " REFERENCES " + table + "(id)" +
        (if (cascade) " ON DELETE CASCADE" else "") + " DEFERRABLE INITIALLY DEFERRED"

internal val stateTables = listOf(
    Table("users", listOf(
        textOf("name", "name"),
        textOf("email", "email", "TEXT NOT NULL UNIQUE"),
        textOf("role", "role"),
        textOf("credential", "credential"),
        flagOf("disabled", "disabled"),
        numberOf("auth_version", "authVersion")
    )),
    Table("businesses", listOf(
        optionalOf("owner_id", "ownerId", reference("users", required = false)),
        textOf("name", "name"),
        textOf("type", "type"),
        textOf("category", "category"),
        textOf("description", "description"),
        textOf("address", "address"),
        textOf("city", "city"),
        textOf("zone", "zone"),
        textOf("hours", "hours"),
        textOf("phone", "phone"),
        pointOf("lat", "lat"),
        pointOf("lng", "lng"),
        numberOf("shipping_cents", "shipping"),
        flagOf("is_open", "open"),
        flagOf("approved", "approved"),
        flagOf("suspended", "suspended"),
        flagOf("owner_disabled", "ownerDisabled"),
        momentOf("paid_until", "paidUntil"),
        textOf("review_note", "reviewNote"),
        textOf("image", "image"),
        textOf("qr", "qr"),
        momentOf("created_at", "createdAt")
    )),
    Table("products", listOf(
        textOf("business_id", "businessId", reference("businesses", cascade = true)),
        textOf("name", "name"),
        textOf("category", "category"),
        textOf("description", "description"),
        numberOf("price_cents", "price"),
        numberOf("stock", "stock"),
        flagOf("active", "active"),
        textOf("image", "image")
    )),
    Table("payments", listOf(
        textOf("business_id", "businessId", reference("businesses", cascade = true)),
        textOf("request_id", "requestId"),
        textOf("reference", "reference"),
        textOf("receipt", "receipt"),
        numberOf("amount_cents", "amount"),
        numberOf("days", "days"),
        textOf("status", "status"),
        textOf("note", "note"),
        momentOf("created_at", "at"),
        momentOf("reviewed_at", "reviewedAt"),
        optionalOf("reviewer_id", "reviewerId", reference("users", required = false)),
        optionalOf("reviewer_name", "reviewerName")
    )),
    Table("orders", listOf(
        textOf("request_id", "requestId"),
        textOf("customer_id", "customerId", reference("users")),
        textOf("business_id", "businessId", reference("businesses")),
        textOf("business_name", "businessName"),
        textOf("customer", "customer"),
        textOf("phone", "phone"),
        textOf("address", "address"),
        textOf("notes", "notes"),
        pointOf("lat", "lat"),
        pointOf("lng", "lng"),
        numberOf("shipping_cents", "shipping"),
        numberOf("total_cents", "total"),
        optionalOf("status", "status"),
        driverOf("driver_name", "name"),
        driverOf("driver_phone", "phone"),
        textOf("payment_method", "paymentMethod"),
        textOf("payment_receipt", "paymentReceipt"),
        textOf("review_note", "reviewNote"),
        momentOf("created_at", "createdAt")
    ), listOf(
        Child("order_lines", "lines", "order_id", listOf(
            textOf("product_id", "productId", reference("products")),
            textOf("name", "name"),
            numberOf("unit_price_cents", "unitPrice"),
            numberOf("quantity", "quantity")
        )),
        Child("order_timeline", "timeline", "order_id", listOf(
            textOf("status", "status"),
            momentOf("at", "at")
        ))
    )),
    Table("audit", listOf(
        textOf("actor_id", "actorId", reference("users")),
        textOf("actor_name", "actorName"),
        textOf("action", "action"),
        textOf("resource", "resource"),
        textOf("detail", "detail"),
        momentOf("at", "at")
    )),
    Table("notifications", listOf(
        textOf("user_id", "userId", reference("users", cascade = true)),
        textOf("message", "message"),
        momentOf("at", "at"),
        flagOf("is_read", "read")
    ))
)

internal val legacyConstraints = listOf(
    "users" to "users_role_check",
    "payments" to "payments_status_check",
    "orders" to "orders_status_check"
)

internal val stateConstraints = listOf(
    Triple("users", "users_role_valid", "CHECK (role IN ('client', 'owner', 'admin'))"),
    Triple("payments", "payments_status_valid", "CHECK (status IN ('pending', 'approved', 'rejected'))"),
    Triple("orders", "orders_status_valid", "CHECK (status IS NULL OR status IN ('received', 'onWay', 'delivered', 'rejected'))"),
    Triple("orders", "orders_payment_valid", "CHECK (payment_method IN ('cash_on_delivery', 'qr'))")
)

internal val stateIndexes = listOf(
    "CREATE INDEX IF NOT EXISTS businesses_owner ON businesses (owner_id)",
    "CREATE INDEX IF NOT EXISTS products_business ON products (business_id)",
    "CREATE INDEX IF NOT EXISTS payments_business ON payments (business_id)",
    "CREATE INDEX IF NOT EXISTS orders_business ON orders (business_id)",
    "CREATE INDEX IF NOT EXISTS orders_customer ON orders (customer_id)",
    "CREATE INDEX IF NOT EXISTS notifications_user ON notifications (user_id)",
    "CREATE UNIQUE INDEX IF NOT EXISTS payments_una_pendiente ON payments (business_id) WHERE status = 'pending'",
    "CREATE UNIQUE INDEX IF NOT EXISTS payments_solicitud ON payments (business_id, request_id)",
    "CREATE UNIQUE INDEX IF NOT EXISTS orders_solicitud ON orders (customer_id, request_id)"
)

internal val emptyState = JSONObject()
    .put("version", 1)
    .put("currentUserId", JSONObject.NULL)
    .also { state -> stateTables.forEach { state.put(it.name, org.json.JSONArray()) } }
    .toString()
