// server/src/main/kotlin/Database.kt
package bo.caserit.server

import bo.caserit.nativeapp.MarketPersistence
import bo.caserit.nativeapp.normalized
import bo.caserit.nativeapp.rows
import bo.caserit.nativeapp.text
import org.json.JSONArray
import org.json.JSONObject
import java.nio.file.Files
import java.nio.file.Path
import java.sql.Connection
import java.sql.DriverManager
import java.util.Properties

class DatabaseSettings(val url: String, val user: String, val password: String) {
    val label: String get() = url.substringAfterLast('/').substringBefore('?')

    companion object {
        fun load(directory: Path): DatabaseSettings? {
            System.getenv("CASERIT_DB_URL")?.takeIf { it.isNotBlank() }?.let {
                return DatabaseSettings(it, System.getenv("CASERIT_DB_USER") ?: "postgres",
                    System.getenv("CASERIT_DB_PASSWORD") ?: "")
            }
            val file = directory.resolve("db.properties")
            if (!Files.exists(file)) return null
            val values = Properties()
            Files.newInputStream(file).use { values.load(it) }
            val url = values.getProperty("url")?.takeIf { it.isNotBlank() } ?: return null
            return DatabaseSettings(url, values.getProperty("user") ?: "postgres", values.getProperty("password") ?: "")
        }
    }
}

class PostgresPersistence(private val settings: DatabaseSettings, private val legacy: Path?) : MarketPersistence, AutoCloseable {
    private var link: Connection? = null
    private var publishedViews = ""

    override fun read(): String {
        val connection = connect()
        val state = readState(connection)
        connection.commit()
        if (stateTables.any { state.getJSONArray(it.name).length() > 0 }) return state.toString()
        val imported = legacy?.takeIf { Files.exists(it) }?.let { Files.readString(it) }
        if (imported == null) return emptyState
        write(imported)
        return imported
    }

    override fun write(value: String) {
        val state = JSONObject(value)
        val connection = connect()
        try {
            writeState(connection, state)
            connection.commit()
        } catch (e: Exception) {
            runCatching { connection.rollback() }
            throw e
        }
        syncViews(connection, state)
    }

    override fun close() {
        runCatching { link?.close() }
        link = null
    }

    private fun connect(): Connection {
        val current = link
        if (current != null && !current.isClosed && current.isValid(3)) return current
        runCatching { current?.close() }
        createDatabase()
        val fresh = DriverManager.getConnection(settings.url, settings.user, settings.password)
        fresh.autoCommit = false
        createSchema(fresh)
        link = fresh
        publishedViews = ""
        return fresh
    }

    private fun createDatabase() {
        val separator = settings.url.lastIndexOf('/')
        if (separator < 0) return
        val name = settings.url.substring(separator + 1).substringBefore('?')
        if (!Regex("^[A-Za-z0-9_]{1,63}$").matches(name)) return
        val maintenance = settings.url.substring(0, separator + 1) + "postgres"
        runCatching {
            DriverManager.getConnection(maintenance, settings.user, settings.password).use { connection ->
                connection.prepareStatement("SELECT 1 FROM pg_database WHERE datname = ?").use { statement ->
                    statement.setString(1, name)
                    statement.executeQuery().use { if (it.next()) return }
                }
                connection.createStatement().use { it.execute("CREATE DATABASE \"$name\"") }
            }
        }
    }

    private fun createSchema(connection: Connection) {
        connection.createStatement().use { statement ->
            stateTables.forEach { table ->
                statement.execute("CREATE TABLE IF NOT EXISTS ${table.name} (id TEXT PRIMARY KEY, " +
                    table.columns.joinToString(", ") { it.name + " " + it.ddl } + ", ord INTEGER NOT NULL DEFAULT 0)")
                table.children.forEach { child ->
                    statement.execute("CREATE TABLE IF NOT EXISTS ${child.name} (${child.parentColumn} TEXT NOT NULL " +
                        "REFERENCES ${table.name}(id) ON DELETE CASCADE DEFERRABLE INITIALLY DEFERRED, ord INTEGER NOT NULL, " +
                        child.columns.joinToString(", ") { it.name + " " + it.ddl } +
                        ", PRIMARY KEY (${child.parentColumn}, ord))")
                }
            }
            stateTables.forEach { table ->
                table.columns.forEach { column ->
                    statement.execute("ALTER TABLE ${table.name} ADD COLUMN IF NOT EXISTS ${column.name} ${column.ddl}")
                }
                table.children.forEach { child ->
                    child.columns.forEach { column ->
                        statement.execute("ALTER TABLE ${child.name} ADD COLUMN IF NOT EXISTS ${column.name} ${column.ddl}")
                    }
                }
            }
            legacyConstraints.forEach { (table, name) ->
                statement.execute("ALTER TABLE $table DROP CONSTRAINT IF EXISTS $name")
            }
            stateConstraints.forEach { (table, name, rule) ->
                val savepoint = connection.setSavepoint()
                try {
                    statement.execute("ALTER TABLE $table DROP CONSTRAINT IF EXISTS $name")
                    statement.execute("ALTER TABLE $table ADD CONSTRAINT $name $rule")
                    connection.releaseSavepoint(savepoint)
                } catch (e: Exception) {
                    connection.rollback(savepoint)
                    System.err.println("Restricción $name: ${e.javaClass.simpleName}: ${e.message}")
                }
            }
            stateIndexes.forEach { statement.execute(it) }
        }
        connection.commit()
    }

    private fun readState(connection: Connection): JSONObject {
        val state = JSONObject().put("version", 1).put("currentUserId", JSONObject.NULL)
        stateTables.forEach { table ->
            val rows = mutableListOf<JSONObject>()
            connection.prepareStatement("SELECT * FROM ${table.name} ORDER BY ord").use { statement ->
                statement.executeQuery().use { result ->
                    while (result.next()) {
                        val row = JSONObject().put("id", result.getString("id"))
                        table.columns.forEach { it.read(result, row) }
                        rows.add(row)
                    }
                }
            }
            table.children.forEach { child ->
                connection.prepareStatement(
                    "SELECT * FROM ${child.name} WHERE ${child.parentColumn} = ? ORDER BY ord"
                ).use { statement ->
                    rows.forEach { row ->
                        statement.setString(1, row.text("id"))
                        val items = JSONArray()
                        statement.executeQuery().use { result ->
                            while (result.next()) {
                                val item = JSONObject()
                                child.columns.forEach { it.read(result, item) }
                                items.put(item)
                            }
                        }
                        row.put(child.field, items)
                    }
                }
            }
            state.put(table.name, JSONArray(rows))
        }
        return state
    }

    private fun writeState(connection: Connection, state: JSONObject) {
        stateTables.asReversed().forEach { table ->
            connection.prepareStatement("DELETE FROM ${table.name} WHERE NOT (id = ANY(?))").use { statement ->
                statement.setArray(1, connection.createArrayOf("text",
                    state.rows(table.name).map { it.text("id") }.toTypedArray()))
                statement.executeUpdate()
            }
        }
        stateTables.forEach { table ->
            val rows = state.rows(table.name)
            if (rows.isEmpty()) return@forEach
            val names = listOf("id") + table.columns.map { it.name } + "ord"
            val updates = (table.columns.map { it.name } + "ord").joinToString(", ") { "$it = EXCLUDED.$it" }
            connection.prepareStatement("INSERT INTO ${table.name} (" + names.joinToString(", ") + ") VALUES (" +
                names.joinToString(", ") { "?" } + ") ON CONFLICT (id) DO UPDATE SET $updates").use { statement ->
                rows.forEachIndexed { position, row ->
                    statement.setString(1, row.text("id"))
                    table.columns.forEachIndexed { index, column -> statement.setObject(index + 2, column.write(row)) }
                    statement.setInt(names.size, position)
                    statement.addBatch()
                }
                statement.executeBatch()
            }
            table.children.forEach { child -> writeChildren(connection, child, rows) }
        }
    }

    private fun writeChildren(connection: Connection, child: Child, rows: List<JSONObject>) {
        val names = listOf(child.parentColumn, "ord") + child.columns.map { it.name }
        val updates = child.columns.joinToString(", ") { it.name + " = EXCLUDED." + it.name }
        connection.prepareStatement("INSERT INTO ${child.name} (" + names.joinToString(", ") + ") VALUES (" +
            names.joinToString(", ") { "?" } + ") ON CONFLICT (${child.parentColumn}, ord) DO UPDATE SET $updates"
        ).use { statement ->
            var pending = false
            rows.forEach { row ->
                row.rows(child.field).forEachIndexed { position, item ->
                    statement.setString(1, row.text("id"))
                    statement.setInt(2, position)
                    child.columns.forEachIndexed { index, column -> statement.setObject(index + 3, column.write(item)) }
                    statement.addBatch()
                    pending = true
                }
            }
            if (pending) statement.executeBatch()
        }
    }

    private fun viewPlan(state: JSONObject): Map<String, String> {
        val taken = mutableSetOf<String>()
        val plan = linkedMapOf<String, String>()
        state.rows("businesses").forEach { business ->
            val base = normalized(business.text("name")).replace(Regex("[^a-z0-9]+"), "_").trim('_').take(40)
            val short = business.text("id").replace("-", "").take(6)
            val slug = (if (base.isEmpty()) "restaurante" else base).let { if (taken.add(it)) it else it + "_" + short }
            val id = business.text("id").replace("'", "''")
            plan["v_${slug}_info"] = "SELECT * FROM businesses WHERE id = '$id'"
            plan["v_${slug}_platos"] = "SELECT * FROM products WHERE business_id = '$id'"
            plan["v_${slug}_pedidos"] = "SELECT * FROM orders WHERE business_id = '$id'"
            plan["v_${slug}_pagos"] = "SELECT * FROM payments WHERE business_id = '$id'"
        }
        return plan
    }

    private fun syncViews(connection: Connection, state: JSONObject) {
        val plan = viewPlan(state)
        val signature = plan.entries.joinToString("|") { it.key + "=" + it.value }
        if (signature == publishedViews) return
        try {
            connection.createStatement().use { statement ->
                val existing = mutableListOf<String>()
                statement.executeQuery(
                    "SELECT table_name FROM information_schema.views WHERE table_schema = 'public' AND table_name LIKE 'v\\_%'"
                ).use { result -> while (result.next()) existing.add(result.getString(1)) }
                existing.filterNot { plan.containsKey(it) }.forEach { statement.execute("DROP VIEW IF EXISTS \"$it\"") }
                plan.forEach { (name, body) -> statement.execute("CREATE OR REPLACE VIEW \"$name\" AS $body") }
            }
            connection.commit()
            publishedViews = signature
        } catch (e: Exception) {
            runCatching { connection.rollback() }
            System.err.println("Vistas por restaurante: ${e.javaClass.simpleName}: ${e.message}")
        }
    }
}
