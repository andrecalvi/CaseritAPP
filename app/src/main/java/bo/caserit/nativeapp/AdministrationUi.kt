// app/src/main/java/bo/caserit/nativeapp/AdministrationUi.kt
package bo.caserit.nativeapp

import android.widget.LinearLayout
import org.json.JSONObject

internal fun roleLabel(role: String) = when (role) { "admin" -> "Administrador"; "owner" -> "Dueño"; else -> "Cliente" }
internal fun paymentLabel(status: String) = when (status) { "approved" -> "Aprobado"; "rejected" -> "Rechazado"; else -> "Pendiente" }

class AdministrationUi(
    private val ui: NativeUi,
    private val state: JSONObject,
    private val published: (JSONObject) -> Boolean,
    private val navigate: (String) -> Unit,
    private val editUser: (JSONObject) -> Unit,
    private val action: (String, JSONObject, () -> Unit) -> Unit,
    private val refresh: () -> Unit,
    private val showPhoto: (LinearLayout, String, String, Int) -> Unit
) {
    private fun heading(body: LinearLayout, title: String, subtitle: String) = with(ui) {
        sectionTitle(body, title, subtitle)
        body.addView(quietButton("Actualizar información") { refresh() })
    }

    fun dashboard(body: LinearLayout) = with(ui) {
        hero(body, "Administración", "Panel Caserit", "Tu comunidad, en orden. Revisa lo que necesita atención.")
        val pendingPayments = state.rows("payments").count { it.text("status") == "pending" }
        val pendingBusinesses = state.rows("businesses").count { !it.optBoolean("approved") }
        statRow(body, listOf(
            Triple("Pagos por revisar", pendingPayments.toString(), Palette.accentSoft),
            Triple("Negocios por revisar", pendingBusinesses.toString(), Palette.warningSoft)
        ))
        statRow(body, listOf(
            Triple("Usuarios", state.rows("users").size.toString(), Palette.sage),
            Triple("Restaurantes", state.rows("businesses").size.toString(), Palette.sage)
        ))
        statRow(body, listOf(
            Triple("Pedidos registrados", state.rows("orders").size.toString(), Palette.positiveSoft),
            Triple("Pedidos en curso", state.rows("orders").count { it.text("status") != "delivered" }.toString(), Palette.sage)
        ))
        body.addView(primaryButton("Revisar comprobantes de pago") { navigate("adminPayments") })
        body.addView(brandButton("Gestionar usuarios") { navigate("adminUsers") })
        body.addView(button("Pedidos de la plataforma") { navigate("adminOrders") })
        body.addView(button("Restaurantes y publicación") { navigate("adminBusinesses") })
        body.addView(button("Historial de acciones") { navigate("adminAudit") })
    }

    fun users(body: LinearLayout, query: String, filter: String, onSearch: (String) -> Unit, onFilter: (String) -> Unit) = with(ui) {
        heading(body, "Usuarios", "Crea cuentas, actualiza sus datos y controla el acceso.")
        card(body) {
            val search = edit(this, "Buscar", query, hint = "Nombre o correo")
            addView(primaryButton("Buscar") { onSearch(search.text.toString()) })
            addView(button("+ Crear usuario") { editUser(obj("role" to "client")) })
        }
        chips(body, listOf("Todos", "Clientes", "Dueños", "Administradores", "Desactivados"), filter) { onFilter(it) }
        val users = state.rows("users").filter {
            (query.isBlank() || normalized(it.text("name") + " " + it.text("email")).contains(normalized(query))) &&
                when (filter) {
                    "Clientes" -> it.text("role") == "client"
                    "Dueños" -> it.text("role") == "owner"
                    "Administradores" -> it.text("role") == "admin"
                    "Desactivados" -> it.optBoolean("disabled")
                    else -> true
                }
        }
        if (users.isEmpty()) emptyState(body, "Sin coincidencias", "Prueba otro nombre, correo o filtro.", "account")
        users.forEach { user ->
            card(body) {
                addView(badge(roleLabel(user.text("role")) + if (user.optBoolean("disabled")) " · Desactivado" else " · Activo",
                    tone(!user.optBoolean("disabled"))))
                addView(display(user.text("name"), 21f))
                metaLine(this, "account", user.text("email"))
                addView(button("Editar datos / contraseña") { editUser(user.copy()) })
                if (user.text("id") != state.optJSONObject("user")?.text("id")) {
                    addView(quietButton(if (user.optBoolean("disabled")) "Reactivar cuenta" else "Desactivar cuenta") {
                        reviewDialog(if (user.optBoolean("disabled")) "Reactivar cuenta" else "Desactivar cuenta",
                            user.text("email") + if (user.text("role") == "owner")
                                "\nDesactivar al dueño oculta sus restaurantes y cierra sus sesiones."
                            else "\nDesactivar la cuenta cierra sus sesiones.",
                            "Confirmar", "setUserDisabled",
                            obj("id" to user.text("id"), "disabled" to !user.optBoolean("disabled")))
                    })
                }
            }
        }
    }

    fun payments(body: LinearLayout, filter: String, onFilter: (String) -> Unit) = with(ui) {
        heading(body, "Comprobantes de pago", "Revisa la foto del comprobante y la referencia antes de aprobar. La app registra tu decisión; no consulta al banco.")
        chips(body, listOf("Pendientes", "Aprobados", "Rechazados", "Todos"), filter) { onFilter(it) }
        val status = when (filter) {
            "Pendientes" -> "pending"
            "Aprobados" -> "approved"
            "Rechazados" -> "rejected"
            else -> ""
        }
        val payments = state.rows("payments").filter { status.isEmpty() || it.text("status") == status }
        if (payments.isEmpty()) emptyState(body, "No hay pagos en esta lista",
            "Los comprobantes que suban los dueños aparecerán aquí.", "adminPayments")
        payments.forEach { payment ->
            card(body) {
                val business = state.rows("businesses").find { it.text("id") == payment.text("businessId") }
                val owner = state.rows("users").find { it.text("id") == business?.text("ownerId") }
                addView(badge(paymentLabel(payment.text("status")), when (payment.text("status")) {
                    "approved" -> Tone.POSITIVE
                    "rejected" -> Tone.WARNING
                    else -> Tone.ACCENT
                }))
                addView(display(business?.text("name") ?: "Restaurante", 22f))
                metaLine(this, "account", owner?.text("email") ?: "Dueño no disponible")
                metaLine(this, "money", money(payment.getLong("amount")) + " · " + payment.getLong("days") + " días")
                metaLine(this, "orders", "Referencia: " + payment.text("reference"))
                metaLine(this, "clock", "Registrado: " + dateLabel(payment.text("at")))
                addView(overline("Comprobante enviado"))
                showPhoto(this, payment.text("receipt"), "Comprobante de " + payment.text("reference"), 220)
                if (payment.text("receipt").isEmpty()) addView(caption("Este pago se registró sin foto de comprobante."))
                if (payment.text("status") == "pending") {
                    addView(primaryButton("Aprobar pago") {
                        reviewDialog("Aprobar pago", payment.text("reference") + " · " + money(payment.getLong("amount")) +
                            "\nConfirma que verificaste el comprobante. La vigencia se ampliará " + payment.getLong("days") + " días.",
                            "Aprobar", "reviewPayment", obj("id" to payment.text("id"), "approve" to true))
                    })
                    addView(quietButton("Rechazar pago") {
                        reviewDialog("Rechazar pago", "Indica al dueño por qué no se pudo aceptar este comprobante.",
                            "Rechazar", "reviewPayment", obj("id" to payment.text("id"), "approve" to false))
                    })
                } else {
                    divider(this)
                    addView(caption(payment.text("note"), Palette.ink))
                    addView(caption("Revisó: " + payment.text("reviewerName") + " · " + dateLabel(payment.text("reviewedAt"))))
                }
            }
        }
    }

    fun orders(body: LinearLayout, filter: String, onFilter: (String) -> Unit) = with(ui) {
        heading(body, "Pedidos de la plataforma", "Seguimiento de todos los pedidos. Aceptarlos y despacharlos le corresponde a cada dueño.")
        chips(body, listOf("Todos", "Por aceptar", "En curso", "Entregados"), filter) { onFilter(it) }
        val orders = state.rows("orders").filter {
            when (filter) {
                "Por aceptar" -> it.text("status").isEmpty()
                "En curso" -> it.text("status") in listOf("received", "onWay")
                "Entregados" -> it.text("status") == "delivered"
                else -> true
            }
        }
        if (orders.isEmpty()) emptyState(body, "No hay pedidos en esta lista",
            "Los pedidos de los clientes aparecerán aquí apenas se registren.", "orders")
        orders.forEach { order ->
            card(body) {
                addView(badge(statusLabel(order.text("status")), tone(order.text("status") == "delivered")))
                addView(display(order.text("businessName"), 21f))
                metaLine(this, "account", order.text("customer") + " · " + order.text("phone"))
                metaLine(this, "location", order.text("address"))
                metaLine(this, "money", paymentMethodLabel(order.text("paymentMethod")))
                metaLine(this, "clock", dateLabel(order.text("createdAt")))
                if (order.text("paymentReceipt").isNotEmpty()) {
                    addView(overline("Comprobante del pago por QR"))
                    showPhoto(this, order.text("paymentReceipt"), "Comprobante del pedido", 190)
                }
                if (order.text("reviewNote").isNotBlank()) addView(caption("Motivo: " + order.text("reviewNote"), Palette.ink))
                divider(this)
                order.rows("lines").forEach { line ->
                    val item = row()
                    item.addView(caption(line.getInt("quantity").toString() + " × " + line.text("name"), Palette.ink), weighted())
                    item.addView(label(money(line.getLong("unitPrice") * line.getLong("quantity")), 14f, true))
                    addView(item, stretch().apply { topMargin = dp(2); bottomMargin = dp(2) })
                }
                divider(this)
                val totals = row()
                totals.addView(caption("Envío " + money(order.getLong("shipping")), Palette.ink), weighted())
                totals.addView(label("Total " + money(order.getLong("total")), 17f, true, Palette.accent))
                addView(totals)
                order.optJSONObject("driver")?.let { driver ->
                    metaLine(this, "truck", "Repartidor: " + driver.text("name") + " · " + driver.text("phone"))
                }
                order.rows("timeline").forEach { step ->
                    metaLine(this, "check", statusLabel(step.text("status")) + " · " + dateLabel(step.text("at")))
                }
            }
        }
    }

    fun businesses(body: LinearLayout) = with(ui) {
        heading(body, "Restaurantes", "La aprobación del restaurante y la revisión de su afiliación son independientes.")
        if (state.rows("businesses").isEmpty()) emptyState(body, "Aún no hay restaurantes",
            "Los dueños pueden registrar su negocio desde su cuenta.", "manage")
        state.rows("businesses").forEach { business ->
            card(body) {
                val status = when {
                    business.optBoolean("ownerDisabled") -> "Cuenta del dueño desactivada"
                    business.optBoolean("suspended") -> "Suspendido"
                    !business.optBoolean("approved") -> "Pendiente de aprobación"
                    !published(business) -> "Afiliación pendiente o vencida"
                    else -> "Publicado"
                }
                showPhoto(this, business.text("image"), "Portada de " + business.text("name"), 150)
                addView(badge(status, tone(published(business))))
                addView(display(business.text("name"), 22f))
                metaLine(this, "account", state.rows("users").find { it.text("id") == business.text("ownerId") }?.text("email") ?: "")
                addView(caption(business.text("description")))
                metaLine(this, "location", business.text("address") + " · " + business.text("city"))
                metaLine(this, "money", "Afiliación hasta: " + dateLabel(business.text("paidUntil")))
                if (business.text("reviewNote").isNotBlank()) addView(caption(business.text("reviewNote"), Palette.ink))
                if (!business.optBoolean("approved")) {
                    addView(primaryButton("Aprobar restaurante") {
                        reviewDialog("Aprobar restaurante", "Revisa los datos de " + business.text("name") +
                            ". Su afiliación también debe estar vigente para aparecer al público.",
                            "Aprobar", "reviewBusiness", obj("id" to business.text("id"), "approve" to true))
                    })
                    addView(quietButton("Solicitar corrección") {
                        reviewDialog("Solicitar corrección", "Explica al dueño qué datos debe corregir.",
                            "Enviar revisión", "reviewBusiness", obj("id" to business.text("id"), "approve" to false))
                    })
                }
                addView(button(if (business.optBoolean("suspended")) "Levantar suspensión" else "Suspender restaurante") {
                    reviewDialog("Estado del restaurante", business.text("name"), "Confirmar", "suspendBusiness",
                        obj("id" to business.text("id"), "suspend" to !business.optBoolean("suspended")))
                })
            }
        }
    }

    fun audit(body: LinearLayout) = with(ui) {
        heading(body, "Historial de acciones", "Últimas 250 acciones registradas. Las contraseñas no se muestran ni se guardan aquí.")
        if (state.rows("audit").isEmpty()) emptyState(body, "Sin movimientos todavía",
            "Las acciones de gestión aparecerán en este historial.", "orders")
        state.rows("audit").forEach { item ->
            card(body) {
                val title = when (item.text("action")) {
                    "bootstrapAdmin" -> "Administrador inicial"
                    "createUser" -> "Usuario creado"
                    "updateUser" -> "Usuario actualizado"
                    "setUserDisabled" -> "Estado de cuenta"
                    "submitPayment" -> "Comprobante registrado"
                    "reviewPayment" -> "Pago revisado"
                    "reviewBusiness" -> "Restaurante revisado"
                    "suspendBusiness" -> "Estado de restaurante"
                    "saveBusiness" -> "Datos de restaurante"
                    "saveProduct" -> "Plato actualizado"
                    "placeOrder" -> "Pedido registrado"
                    "rejectOrder" -> "Pedido rechazado"
                    else -> "Pedido actualizado"
                }
                addView(overline(title, Palette.accent))
                addView(label(item.text("detail"), 15f))
                addView(caption(item.text("actorName") + " · " + dateLabel(item.text("at"))))
            }
        }
    }

    private fun reviewDialog(title: String, message: String, confirm: String, command: String, args: JSONObject) = with(ui) {
        val form = dialogForm()
        form.addView(caption(message, Palette.ink))
        val note = edit(form, "Observación o motivo (obligatorio)")
        dialog(title, form, confirm, onConfirm = { created ->
            val text = note.text.toString().trim()
            if (text.length !in 3..500) note.error = "Escribe entre 3 y 500 caracteres"
            else action(command, args.copy().put("note", text)) { created.dismiss() }
        })
    }
}
