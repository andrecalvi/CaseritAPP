// app/src/main/java/bo/caserit/nativeapp/OwnerUi.kt
package bo.caserit.nativeapp

import android.widget.EditText
import android.widget.LinearLayout
import org.json.JSONObject
import java.util.UUID

interface EditorHost {
    val ui: NativeUi
    val state: JSONObject
    val user: JSONObject?
    val editorDraft: JSONObject
    fun isPublished(business: JSONObject): Boolean
    fun navigate(target: String)
    fun submit(command: String, args: JSONObject, done: () -> Unit = {})
    fun openEditor(draft: JSONObject, target: String)
    fun draftField(parent: LinearLayout, key: String, title: String, numeric: Boolean = false): EditText
    fun draftCheck(parent: LinearLayout, key: String, title: String)
    fun captureDraft()
    fun pickPhoto(key: String)
    fun showPhoto(parent: LinearLayout, reference: String, description: String, height: Int)
    fun showThumb(parent: LinearLayout, reference: String, description: String, size: Int)
    fun pickBusinessLocation()
    fun reload()
}

class OwnerUi(private val host: EditorHost) {
    private val ui get() = host.ui
    private val state get() = host.state
    private val draft get() = host.editorDraft

    private fun businesses() = state.rows("businesses").filter { it.text("ownerId") == host.user?.text("id") }

    private fun statusBadge(business: JSONObject) = with(ui) {
        when {
            business.optBoolean("suspended") -> badge("Suspendido por administración", Tone.WARNING)
            !business.optBoolean("approved") -> badge("Datos en revisión", Tone.WARNING)
            !host.isPublished(business) -> badge("Afiliación pendiente o vencida", Tone.WARNING)
            business.optBoolean("open") -> badge("● Publicado y recibiendo pedidos", Tone.POSITIVE)
            else -> badge("Publicado · cerrado por ahora", Tone.NEUTRAL)
        }
    }

    fun manage(body: LinearLayout) = with(ui) {
        hero(body, "Panel del dueño", "Mi restaurante", "Tu menú, fresco cada día. Los clientes ven tus cambios al actualizarse el catálogo.")
        val quick = row()
        quick.addView(primaryButton("+ Crear restaurante") {
            host.openEditor(obj("type" to "Restaurante", "city" to "Cochabamba", "lat" to "-17.3895",
                "lng" to "-66.1568", "shippingInput" to "0", "open" to true), "businessEdit")
        }, weighted().apply { marginEnd = dp(8) })
        quick.addView(button("Afiliación") { host.navigate("membership") }, weighted())
        body.addView(quick)
        val owned = businesses()
        if (owned.isEmpty()) emptyState(body, "Aún no tienes restaurantes",
            "Crea tu restaurante de Cochabamba, agrega platos y envíalo a revisión.", "manage")
        owned.forEach { business ->
            card(body) {
                host.showPhoto(this, business.text("image"), "Portada de " + business.text("name"), 150)
                addView(statusBadge(business))
                addView(display(business.text("name"), 22f))
                if (!inCochabamba(business)) addView(caption("Este registro anterior no aparece en el catálogo de Cochabamba."))
                if (business.text("reviewNote").isNotBlank()) addView(caption(business.text("reviewNote")))
                metaLine(this, "clock", business.text("hours"))
                metaLine(this, "truck", "Envío " + money(business.getLong("shipping")))
                metaLine(this, "money", "Afiliación vigente hasta " + dateLabel(business.text("paidUntil")))
                metaLine(this, "orders", if (business.text("qr").isEmpty())
                    "Sin QR publicado · solo recibes pagos en efectivo" else "QR publicado · aceptas pagos por QR")
                val controls = row()
                controls.addView(button(if (business.optBoolean("open")) "Cerrar" else "Abrir") {
                    host.submit("toggleOpen", obj("id" to business.text("id"), "open" to !business.optBoolean("open")))
                }, weighted().apply { marginEnd = dp(8) })
                controls.addView(button("Editar datos") {
                    host.openEditor(business.copy()
                        .put("lat", business.getJSONObject("location").getDouble("lat").toString())
                        .put("lng", business.getJSONObject("location").getDouble("lng").toString())
                        .put("shippingInput", decimalAmount(business.getLong("shipping"))), "businessEdit")
                }, weighted())
                addView(controls)
                addView(primaryButton("+ Agregar plato") {
                    host.openEditor(obj("businessId" to business.text("id"), "stock" to "20", "active" to true), "productEdit")
                })
                val dishes = state.rows("products").filter { it.text("businessId") == business.text("id") }
                if (dishes.isNotEmpty()) addView(overline("Menú · ${dishes.size} platos"))
                dishes.forEach { dish ->
                    val line = row().apply {
                        setPadding(dp(10), dp(10), dp(10), dp(10))
                        background = rounded(Palette.canvas, 16)
                        isClickable = true
                        setOnClickListener {
                            if (canInteract()) host.openEditor(dish.copy().put("priceInput", decimalAmount(dish.getLong("price"))), "productEdit")
                        }
                    }
                    host.showThumb(line, dish.text("image"), "Foto de " + dish.text("name"), 58)
                    val texts = column()
                    texts.addView(label(dish.text("name"), 16f, true))
                    texts.addView(caption(money(dish.getLong("price")) + " · " + dish.getLong("stock") + " porciones" +
                        if (dish.optBoolean("active")) "" else " · oculto"))
                    line.addView(texts, weighted())
                    line.addView(iconView("chevron", Palette.muted, 18))
                    addView(line, stretch().apply { topMargin = dp(4); bottomMargin = dp(4) })
                }
            }
        }
    }

    fun businessEditor(body: LinearLayout) = with(ui) {
        sectionTitle(body, if (draft.text("id").isEmpty()) "Nuevo restaurante" else "Editar restaurante",
            "Al guardar, la información se envía a revisión administrativa. La afiliación debe estar vigente para publicar.")
        card(body) {
            addView(overline("Foto de portada"))
            host.showPhoto(this, draft.text("image"), "Portada del restaurante", 160)
            addView(button(if (draft.text("image").isEmpty()) "Elegir foto de portada" else "Cambiar foto de portada") { host.pickPhoto("image") })
            if (draft.text("image").isNotEmpty()) addView(quietButton("Quitar portada") {
                draft.put("image", ""); host.navigate("businessEdit")
            })
        }
        card(body) {
            addView(overline("Código QR para cobrar"))
            addView(caption("Sube la foto de tu QR y déjalo publicado. Los clientes podrán pagar antes de que aceptes el pedido; si no subes ninguno, solo recibirás pagos en efectivo."))
            host.showPhoto(this, draft.text("qr"), "Código QR del restaurante", 230)
            addView(button(if (draft.text("qr").isEmpty()) "Subir mi código QR" else "Cambiar código QR") { host.pickPhoto("qr") })
            if (draft.text("qr").isNotEmpty()) addView(quietButton("Quitar el QR") {
                draft.put("qr", ""); host.navigate("businessEdit")
            })
        }
        card(body) {
            addView(overline("Datos del restaurante"))
            listOf("name" to "Nombre", "category" to "Tipo de comida", "description" to "Descripción",
                "address" to "Dirección", "zone" to "Zona", "phone" to "Celular", "hours" to "Horario")
                .forEach { (key, title) -> host.draftField(this, key, title) }
            host.draftField(this, "shippingInput", "Costo de envío (Bs)", true)
        }
        card(body) {
            addView(overline("Ubicación en Cochabamba"))
            host.draftField(this, "lat", "Latitud", true)
            host.draftField(this, "lng", "Longitud", true)
            addView(button("Elegir ubicación en OpenStreetMap") { host.pickBusinessLocation() })
        }
        host.draftCheck(body, "open", "Abierto para recibir pedidos")
        body.addView(primaryButton("Guardar restaurante") {
            host.captureDraft()
            try {
                val args = draft.copy().put("city", "Cochabamba").put("type", "Restaurante")
                    .put("shipping", cents(draft.text("shippingInput")))
                    .put("location", obj("lat" to draft.text("lat").replace(',', '.').toDouble(),
                        "lng" to draft.text("lng").replace(',', '.').toDouble()))
                host.submit("saveBusiness", args) { host.navigate("manage"); toast("Restaurante enviado a revisión.") }
            } catch (e: Exception) { showError(e.message ?: "Revisa los datos.") }
        })
        body.addView(quietButton("Volver a mi restaurante") { host.navigate("manage") })
    }

    fun productEditor(body: LinearLayout) = with(ui) {
        sectionTitle(body, "Un plato para antojarse", "Una buena foto y una descripción corta venden más.")
        card(body) {
            host.showPhoto(this, draft.text("image"), draft.text("name").ifEmpty { "Plato sin foto" }, 170)
            addView(button(if (draft.text("image").isEmpty()) "Elegir foto del celular" else "Cambiar foto") { host.pickPhoto("image") })
            if (draft.text("image").isNotEmpty()) addView(quietButton("Quitar foto") {
                draft.put("image", ""); host.navigate("productEdit")
            })
        }
        card(body) {
            host.draftField(this, "name", "Nombre del plato")
            host.draftField(this, "category", "Categoría")
            host.draftField(this, "description", "Descripción")
            host.draftField(this, "priceInput", "Precio (Bs)", true)
            host.draftField(this, "stock", "Porciones disponibles", true)
        }
        host.draftCheck(body, "active", "Mostrar este plato a los clientes")
        body.addView(primaryButton("Guardar plato") {
            host.captureDraft()
            try {
                val args = draft.copy().put("price", cents(draft.text("priceInput")))
                    .put("stock", draft.text("stock").toLong())
                host.submit("saveProduct", args) { host.navigate("manage"); toast("Plato guardado.") }
            } catch (e: Exception) { showError(e.message ?: "Revisa el precio y las porciones.") }
        })
        body.addView(quietButton("Volver a mi restaurante") { host.navigate("manage") })
    }

    fun membership(body: LinearLayout) = with(ui) {
        hero(body, "Afiliación", "Plan Caserit", "Bs 99 por 30 días. Sube el comprobante y administración lo revisa.")
        body.addView(quietButton("Actualizar información") { host.reload() })
        val owned = businesses()
        if (owned.isEmpty()) emptyState(body, "Primero crea tu restaurante",
            "Vuelve a Mi negocio para completar sus datos.", "manage")
        owned.forEach { business ->
            card(body) {
                addView(display(business.text("name"), 21f))
                addView(badge("Vigencia hasta " + dateLabel(business.text("paidUntil")),
                    tone(host.isPublished(business))))
                val payments = state.rows("payments").filter { it.text("businessId") == business.text("id") }
                val pending = payments.any { it.text("status") == "pending" }
                addView(primaryButton(if (pending) "Pago pendiente de revisión" else "Subir comprobante de pago") {
                    host.openEditor(obj("businessId" to business.text("id"),
                        "requestId" to UUID.randomUUID().toString()), "paymentEdit")
                }.apply { isEnabled = !pending })
                if (payments.isNotEmpty()) addView(overline("Historial de pagos"))
                payments.forEach { payment ->
                    divider(this)
                    addView(badge(paymentLabel(payment.text("status")), when (payment.text("status")) {
                        "approved" -> Tone.POSITIVE
                        "rejected" -> Tone.WARNING
                        else -> Tone.ACCENT
                    }))
                    addView(label(payment.text("reference") + " · " + money(payment.getLong("amount")), 16f, true))
                    addView(caption(dateLabel(payment.text("at"))))
                    host.showPhoto(this, payment.text("receipt"), "Comprobante de " + payment.text("reference"), 150)
                    if (payment.text("note").isNotBlank()) addView(caption(payment.text("note"), Palette.ink))
                }
            }
        }
    }

    fun paymentEditor(body: LinearLayout) = with(ui) {
        sectionTitle(body, "Comprobante de afiliación",
            state.rows("businesses").find { it.text("id") == draft.text("businessId") }?.text("name") ?: "Restaurante")
        card(body) {
            addView(badge("Bs 99.00 · 30 días", Tone.ACCENT))
            addView(caption("Realiza la transferencia o el depósito, toma una foto del comprobante y súbela aquí. " +
                "Guardar este formulario no hace un cobro ni confirma el pago automáticamente."))
        }
        card(body) {
            addView(overline("Comprobante de pago"))
            host.showPhoto(this, draft.text("receipt"), "Comprobante de pago", 190)
            addView(button(if (draft.text("receipt").isEmpty()) "Subir foto del comprobante" else "Cambiar comprobante") { host.pickPhoto("receipt") })
            if (draft.text("receipt").isEmpty()) addView(caption("La foto es obligatoria para enviar la afiliación."))
        }
        card(body) {
            host.draftField(this, "reference", "Referencia de la transferencia o recibo")
        }
        body.addView(primaryButton("Enviar para revisión") {
            host.captureDraft()
            host.submit("submitPayment", draft.copy()) {
                host.navigate("membership"); toast("Comprobante enviado a administración.")
            }
        }.apply { isEnabled = draft.text("receipt").isNotEmpty() })
        body.addView(quietButton("Volver a afiliaciones") { host.navigate("membership") })
    }
}
