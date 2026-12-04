// app/src/main/java/bo/caserit/nativeapp/MainActivity.kt
package bo.caserit.nativeapp

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class MainActivity : NativeUi(), EditorHost {
    private val app get() = application as CaseritApplication
    override var state = JSONObject()
    private var page = "explore"
    private var businessId = ""
    private var query = ""
    private var filters = JSONObject()
    private var orderFilter = "Todos"
    private val cart = linkedMapOf<String, Int>()
    private var cartBusinessId = ""
    private var busy = false
    private var draft = JSONObject()
    private val inputs = linkedMapOf<String, EditText>()
    private var profileDraft = JSONObject()
    private var inputDraft = draft
    private var photoKey = "image"
    private var photoIntoCart = false
    private val adminPages = setOf("admin", "adminUsers", "adminPayments", "adminOrders", "adminBusinesses", "adminAudit", "userEdit")
    private val ownerPages = setOf("manage", "businessEdit", "productEdit", "membership", "paymentEdit")
    private val pages = setOf("explore", "business", "cart", "orders", "account") + ownerPages + adminPages
    private var adminQuery = ""
    private var userFilter = "Todos"
    private var paymentFilter = "Pendientes"
    private var adminOrderFilter = "Todos"
    override var editorDraft = JSONObject()
    private var connectionLabel: TextView? = null
    private var connectionMessage = ""
    private var resumed = false
    private var refreshing = false
    private var operationGeneration = 0
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val refresh = object : Runnable {
        override fun run() {
            if (!resumed) return
            if (!busy && !refreshing && app.market.remote) refreshRemote()
            handler.postDelayed(this, 5000)
        }
    }
    private var progress: ProgressBar? = null
    private val owner by lazy { OwnerUi(this) }
    override val ui: NativeUi get() = this
    override val user get() = state.optJSONObject("user")
    private val role get() = user?.text("role") ?: "guest"
    private fun homePage() = when (role) { "admin" -> "admin"; "owner" -> "manage"; else -> "explore" }
    override fun canInteract() = !busy
    private fun business(id: String) = state.rows("businesses").find { it.text("id") == id }
    private fun product(id: String) = state.rows("products").find { it.text("id") == id }

    override fun isPublished(business: JSONObject) = app.market.published(business)
    override fun openEditor(draft: JSONObject, target: String) { editorDraft = draft; navigate(target) }
    override fun submit(command: String, args: JSONObject, done: () -> Unit) = action(command, args, done)
    override fun reload() = runOperation({ app.market.load() }) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.let {
            page = it.getString("page", "explore"); businessId = it.getString("businessId", "")
            query = it.getString("query", ""); filters = JSONObject(it.getString("filters", "{}"))
            orderFilter = it.getString("orderFilter", "Todos")
            cartBusinessId = it.getString("cartBusinessId", "")
            val savedCart = JSONObject(it.getString("cart", "{}"))
            savedCart.keys().forEach { key -> cart[key] = savedCart.getInt(key) }
            profileDraft = JSONObject(it.getString("profileDraft", "{}"))
            draft = JSONObject(it.getString("draft", "{}"))
            editorDraft = JSONObject(it.getString("editorDraft", "{}"))
            photoKey = it.getString("photoKey", "image")
            photoIntoCart = it.getBoolean("photoIntoCart", false)
            adminQuery = it.getString("adminQuery", ""); userFilter = it.getString("userFilter", "Todos")
            paymentFilter = it.getString("paymentFilter", "Pendientes")
            adminOrderFilter = it.getString("adminOrderFilter", "Todos")
        }
        if (page !in pages) page = "explore"
        if (Build.VERSION.SDK_INT >= 33) onBackInvokedDispatcher.registerOnBackInvokedCallback(0) { navigateBack() }
        render()
        runOperation({ app.market.load() }) {
            if (role != "client") clearCart()
            if (role != "owner" && page in ownerPages) page = "account"
            if (role != "admin" && page in adminPages) page = "account"
            if (role == "admin" && page == "explore") page = "admin"
            val pending = photoTarget().text("pendingPhotoUri")
            if (pending.isNotEmpty() && page in setOf("productEdit", "businessEdit", "paymentEdit", "cart")) {
                processPhoto(Uri.parse(pending))
            }
        }
    }

    override fun onStart() { super.onStart(); resumed = true; handler.postDelayed(refresh, 5000) }
    override fun onStop() { resumed = false; handler.removeCallbacks(refresh); super.onStop() }

    private fun refreshRemote() {
        refreshing = true
        val generation = operationGeneration
        app.worker.execute {
            val result = runCatching { app.market.load() }
            runOnUiThread {
                if (isDestroyed || isFinishing) return@runOnUiThread
                refreshing = false
                if (generation != operationGeneration) return@runOnUiThread
                result.onSuccess { latest ->
                    connectionMessage = "Conectado · actualización automática"
                    if (latest.toString() != state.toString()) {
                        val identityChanged = user?.text("id") != latest.optJSONObject("user")?.text("id")
                        if (page != "cart" || identityChanged) state = latest
                        if (identityChanged) { clearCart(); inputs.clear(); editorDraft = JSONObject(); page = "account" }
                        if (identityChanged || page !in setOf("account", "businessEdit", "productEdit", "cart", "userEdit", "paymentEdit", "adminUsers")) {
                            val content = findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as? LinearLayout
                            val oldScroll = (0 until (content?.childCount ?: 0)).map { content!!.getChildAt(it) }
                                .filterIsInstance<ScrollView>().firstOrNull()?.scrollY ?: 0
                            render()
                            val root = findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as LinearLayout
                            (0 until root.childCount).map { root.getChildAt(it) }.filterIsInstance<ScrollView>()
                                .firstOrNull()?.let { it.post { it.scrollTo(0, oldScroll) } }
                        }
                    }
                }.onFailure { connectionMessage = "Sin sincronizar · revisa tu conexión en Mi cuenta" }
                connectionLabel?.text = connectionMessage
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        captureDraft()
        outState.putString("page", page); outState.putString("businessId", businessId)
        outState.putString("query", query); outState.putString("filters", filters.toString())
        outState.putString("orderFilter", orderFilter); outState.putString("cartBusinessId", cartBusinessId)
        outState.putString("cart", JSONObject(cart.toMap()).toString())
        outState.putString("profileDraft", profileDraft.toString())
        outState.putString("draft", draft.toString())
        outState.putString("editorDraft", editorDraft.toString())
        outState.putString("photoKey", photoKey)
        outState.putBoolean("photoIntoCart", photoIntoCart)
        outState.putString("adminQuery", adminQuery); outState.putString("userFilter", userFilter)
        outState.putString("paymentFilter", paymentFilter)
        outState.putString("adminOrderFilter", adminOrderFilter)
        super.onSaveInstanceState(outState)
    }

    @Deprecated("Legacy Android back callback")
    @android.annotation.SuppressLint("GestureBackNavigation")
    override fun onBackPressed() { navigateBack() }

    private fun navigateBack() {
        if (busy) return
        when (page) {
            "businessEdit", "productEdit" -> page = "manage"
            "userEdit" -> page = "adminUsers"
            "paymentEdit" -> page = "membership"
            "membership" -> page = "manage"
            "adminUsers", "adminPayments", "adminOrders", "adminBusinesses", "adminAudit" -> page = "admin"
            "admin" -> { finish(); return }
            "business" -> page = "explore"
            "explore" -> { finish(); return }
            else -> page = homePage()
        }
        render()
    }

    private fun runOperation(work: () -> JSONObject, done: () -> Unit) {
        if (busy) return
        captureDraft()
        operationGeneration++
        busy = true; progress?.visibility = View.VISIBLE
        app.worker.execute {
            val result = runCatching(work)
            runOnUiThread {
                if (isDestroyed || isFinishing) return@runOnUiThread
                busy = false
                result.onSuccess {
                    state = it
                    connectionMessage = if (app.market.connected) "Conectado · catálogo actualizado" else "Sin conexión con el servidor"
                    done(); render()
                }.onFailure {
                    progress?.visibility = View.GONE
                    if (it is SessionExpiredException) {
                        state = JSONObject(); clearCart(); inputs.clear(); editorDraft = JSONObject(); page = "account"
                        render()
                    }
                    if (app.market.remote && !app.market.connected) {
                        connectionMessage = "Sin sincronizar · revisa tu conexión en Mi cuenta"
                        connectionLabel?.text = connectionMessage
                    }
                    showError(it.message ?: "No se pudo completar la operación.")
                }
            }
        }
    }

    private fun action(command: String, args: JSONObject, done: () -> Unit = {}) =
        runOperation({ app.market.action(command, args) }, done)

    override fun navigate(target: String) {
        if (!busy && target in pages) {
            page = if (target in adminPages && role != "admin") "account" else target
            render()
        }
    }

    private fun render() {
        captureDraft()
        inputs.clear()
        val base = root()
        base.addView(topBar())
        connectionLabel = caption(if (app.market.remote) connectionMessage.ifBlank { "Conectando con tu comunidad…" }
        else "Sabores de nuestra Llajta").apply { setPadding(dp(20), 0, dp(20), dp(6)) }
        base.addView(connectionLabel)
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true
            indeterminateTintList = ColorStateList.valueOf(Palette.accent)
            visibility = if (busy) View.VISIBLE else View.GONE
        }
        base.addView(progress, LinearLayout.LayoutParams(-1, dp(3)))
        val body = scroll(base)
        when (page) {
            "business" -> businessPage(body)
            "cart" -> cartPage(body)
            "orders" -> ordersPage(body)
            "account" -> accountPage(body)
            "manage" -> ownerScreen(body) { owner.manage(body) }
            "businessEdit" -> ownerScreen(body) { owner.businessEditor(body) }
            "productEdit" -> ownerScreen(body) { owner.productEditor(body) }
            "membership" -> ownerScreen(body) { owner.membership(body) }
            "paymentEdit" -> ownerScreen(body) { owner.paymentEditor(body) }
            in adminPages -> administrationScreen(body)
            else -> explorePage(body)
        }
        base.addView(navigationBar(tabs()) { navigate(it) })
        setContentView(base)
        base.requestApplyInsets()
    }

    private fun topBar(): LinearLayout {
        val bar = row().apply { setPadding(dp(20), dp(14), dp(20), dp(2)) }
        bar.addView(column().apply {
            gravity = Gravity.CENTER
            background = rounded(Palette.sage, 14)
            addView(iconView("dish", Palette.forest, 21), LinearLayout.LayoutParams(dp(21), dp(21)))
        }, LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginEnd = dp(11) })
        bar.addView(display(APP_NAME, 23f).apply { maxLines = 1 }, weighted())
        bar.addView(badge("Cochabamba", Tone.ACCENT))
        return bar
    }

    private fun tabs(): List<Triple<String, String, Boolean>> {
        val entries = if (role == "admin") listOf("admin" to "Panel", "adminUsers" to "Usuarios",
            "adminPayments" to "Pagos", "account" to "Mi cuenta")
        else listOf("explore" to "Explorar",
            if (role == "owner") "manage" to "Mi negocio"
            else "cart" to (if (cart.isEmpty()) "Carrito" else "Carrito · " + cart.values.sum()),
            "orders" to "Pedidos", "account" to "Mi cuenta")
        val selected = when (page) {
            "business" -> "explore"
            "businessEdit", "productEdit", "membership", "paymentEdit" -> "manage"
            "userEdit" -> "adminUsers"
            "adminOrders", "adminBusinesses", "adminAudit" -> "admin"
            else -> page
        }
        return entries.map { (target, title) -> Triple(target, title, target == selected) }
    }

    private fun ownerScreen(body: LinearLayout, block: () -> Unit) {
        if (role != "owner") {
            emptyState(body, "Esta sección es para dueños", "Inicia sesión con una cuenta de dueño desde Mi cuenta.", "manage")
            body.addView(primaryButton("Ir a Mi cuenta") { navigate("account") })
            return
        }
        block()
    }

    private fun administrationScreen(body: LinearLayout) {
        if (role != "admin") {
            emptyState(body, "Acceso administrativo", "Inicia sesión como administrador para continuar.", "admin")
            body.addView(primaryButton("Ir a Mi cuenta") { navigate("account") })
            return
        }
        if (page == "userEdit") { userEditor(body); return }
        val adminUi = AdministrationUi(this, state, { app.market.published(it) }, { navigate(it) },
            { editorDraft = it; navigate("userEdit") }, { command, args, done -> action(command, args, done) },
            { reload() }, { parent, reference, description, height -> showPhoto(parent, reference, description, height) })
        when (page) {
            "adminUsers" -> adminUi.users(body, adminQuery, userFilter, { adminQuery = it; render() }, { userFilter = it; render() })
            "adminPayments" -> adminUi.payments(body, paymentFilter) { paymentFilter = it; render() }
            "adminOrders" -> adminUi.orders(body, adminOrderFilter) { adminOrderFilter = it; render() }
            "adminBusinesses" -> adminUi.businesses(body)
            "adminAudit" -> adminUi.audit(body)
            else -> adminUi.dashboard(body)
        }
    }

    private fun explorePage(body: LinearLayout) {
        hero(body, "Sabor local · hecho con cariño", "Tu próximo antojo\nestá cerca.",
            "Descubre los restaurantes de nuestra Llajta.")
        val search = edit(body, "Buscar", query, hint = "Un restaurante o tu plato favorito").apply {
            setSingleLine(true)
            imeOptions = EditorInfo.IME_ACTION_SEARCH
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { query = s.toString() }
            override fun afterTextChanged(s: Editable?) {}
        })
        fun searchNow() {
            if (busy) return
            query = search.text.toString()
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(search.windowToken, 0)
            render()
        }
        search.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) { searchNow(); true } else false
        }
        val searchActions = row()
        searchActions.addView(primaryButton("Buscar") { searchNow() }, weighted().apply { marginEnd = dp(8) })
        searchActions.addView(button("Más filtros") { filterDialog() }, weighted())
        body.addView(searchActions)
        val published = state.rows("businesses").filter { app.market.published(it) }
        val categories = listOf("Todos") + published.map { it.text("category") }.distinct().sorted()
        if (categories.size > 1) chips(body, categories, filters.text("category").ifEmpty { "Todos" }) { picked ->
            if (picked == "Todos") filters.remove("category") else filters.put("category", picked)
            render()
        }
        if (filters.length() > 0) body.addView(quietButton("Limpiar filtros") { filters = JSONObject(); query = ""; render() })
        val businesses = published.filter { b ->
            (query.isBlank() || normalized(b.text("name")).contains(normalized(query)) ||
                state.rows("products").any { it.text("businessId") == b.text("id") && normalized(it.text("name")).contains(normalized(query)) }) &&
                listOf("type", "category", "city", "zone").all { filters.text(it).isEmpty() || b.text(it) == filters.text(it) } &&
                (!filters.optBoolean("open") || b.optBoolean("open"))
        }
        if (businesses.isNotEmpty()) body.addView(button("Ver restaurantes en el mapa") { openMap(businesses, false) })
        sectionTitle(body, "De nuestra Llajta", "${businesses.size} restaurantes para descubrir")
        if (businesses.isEmpty()) emptyState(body, "Un nuevo antojo está por llegar",
            "Prueba otra búsqueda o vuelve pronto para descubrir restaurantes.")
        businesses.forEach { b ->
            card(body) {
                showPhoto(this, b.text("image"), "Portada de " + b.text("name"), 160)
                addView(badge(if (b.optBoolean("open")) "● Abierto ahora" else "Cerrado por ahora", tone(b.optBoolean("open"))))
                addView(overline(b.text("category")))
                addView(display(b.text("name"), 22f))
                addView(caption(b.text("description")))
                metaLine(this, "location", b.text("zone") + " · " + b.text("city"))
                metaLine(this, "truck", "Envío " + money(b.getLong("shipping")))
                addView(primaryButton("Ver menú") { businessId = b.text("id"); navigate("business") })
            }
        }
    }

    private fun filterDialog() {
        val box = dialogForm()
        val spinners = mutableMapOf<String, Spinner>()
        listOf("category" to "Tipo de comida", "zone" to "Zona").forEach { (key, title) ->
            box.addView(overline(title))
            val values = listOf("Todos") + state.rows("businesses").filter { app.market.published(it) }
                .map { it.text(key) }.distinct().sorted()
            spinners[key] = Spinner(this).apply {
                adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, values)
                setSelection(values.indexOf(filters.text(key)).coerceAtLeast(0))
                box.addView(this)
            }
        }
        var onlyOpen = filters.optBoolean("open")
        checkbox(box, "Solo abiertos", onlyOpen) { onlyOpen = it }
        dialog("Encuentra tu antojo", box, "Aplicar", onConfirm = { created ->
            filters = JSONObject()
            spinners.forEach { (key, spinner) -> if (spinner.selectedItemPosition > 0) filters.put(key, spinner.selectedItem.toString()) }
            if (onlyOpen) filters.put("open", true)
            created.dismiss()
            render()
        })
    }

    private fun businessPage(body: LinearLayout) {
        body.addView(quietButton("Explorar restaurantes") { navigate("explore") })
        val b = business(businessId)
        if (b == null) {
            emptyState(body, "Restaurante no disponible", "Vuelve a Explorar para ver el catálogo actualizado.")
            return
        }
        card(body) {
            showPhoto(this, b.text("image"), "Portada de " + b.text("name"), 190)
            addView(badge(if (b.optBoolean("open")) "● Abierto ahora" else "Cerrado por ahora", tone(b.optBoolean("open"))))
            addView(display(b.text("name"), 27f))
            addView(caption(b.text("description"), Palette.ink))
            metaLine(this, "location", b.text("address") + " · " + b.text("city"))
            metaLine(this, "clock", b.text("hours"))
            metaLine(this, "truck", "Envío " + money(b.getLong("shipping")))
            if (b.text("qr").isNotEmpty()) addView(badge("Acepta pago por QR", Tone.ACCENT))
            addView(button("Ver ubicación en el mapa") { openMap(listOf(b), false) })
        }
        val products = state.rows("products").filter { it.text("businessId") == b.text("id") && it.optBoolean("active") }
        if (products.isEmpty()) emptyState(body, "El menú está en preparación",
            "Vuelve pronto para conocer los platos de este restaurante.")
        products.groupBy { it.text("category") }.forEach { (category, items) ->
            sectionTitle(body, category)
            items.forEach { p ->
                card(body) {
                    val top = row().apply { gravity = Gravity.TOP }
                    showThumb(top, p.text("image"), "Foto de " + p.text("name"), 88)
                    val texts = column()
                    texts.addView(label(p.text("name"), 18f, true))
                    texts.addView(caption(p.text("description")))
                    texts.addView(pricePill(money(p.getLong("price"))))
                    top.addView(texts, weighted())
                    addView(top)
                    addView(badge(if (p.getLong("stock") > 0) "${p.getLong("stock")} porciones disponibles" else "Agotado por hoy",
                        tone(p.getLong("stock") > 0)))
                    addView(primaryButton("Agregar al carrito") {
                        if (role != "client") navigate("account") else changeQuantity(p, (cart[p.text("id")] ?: 0) + 1)
                    }.apply { isEnabled = p.getLong("stock") > 0 && b.optBoolean("open") && app.market.published(b) })
                }
            }
        }
    }

    private fun changeQuantity(p: JSONObject, count: Int) {
        if (busy) return
        try {
            require(role == "client") { "Selecciona un perfil de cliente." }
            val previous = cart[p.text("id")] ?: 0
            require(count >= 0 && (count < previous || count <= p.getLong("stock"))) { "No hay existencias suficientes." }
            require(cart.isEmpty() || cartBusinessId == p.text("businessId")) { "Tu carrito pertenece a otro negocio. Vacíalo o completa el pedido." }
            if (cart.isEmpty()) draft = JSONObject()
            if (count == 0) cart.remove(p.text("id")) else cart[p.text("id")] = count
            cartBusinessId = if (cart.isEmpty()) "" else p.text("businessId")
            render()
        } catch (e: IllegalArgumentException) { showError(e.message!!) }
    }

    private fun cartPage(body: LinearLayout) {
        sectionTitle(body, "Tu carrito", "Pago contra entrega.")
        if (app.market.remote) body.addView(quietButton("Actualizar precios y disponibilidad") { reload() })
        if (role != "client") {
            emptyState(body, "Inicia sesión para pedir", "Selecciona tu perfil de cliente para preparar tu pedido.", "cart")
            body.addView(primaryButton("Ir a Mi cuenta") { navigate("account") })
            return
        }
        if (cart.isEmpty()) {
            emptyState(body, "Tu próximo antojo te espera", "Agrega tus platos favoritos y prepara tu pedido.", "cart")
            body.addView(primaryButton("Descubrir restaurantes") { navigate("explore") })
            return
        }
        body.addView(overline(business(cartBusinessId)?.text("name") ?: "Negocio no disponible", Palette.forest))
        cart.toMap().forEach { (id, qty) ->
            val p = product(id)
            card(body) {
                val top = row().apply { gravity = Gravity.TOP }
                showThumb(top, p?.text("image") ?: "", "Foto del plato", 72)
                val texts = column()
                texts.addView(label(p?.text("name") ?: "Producto no disponible", 18f, true))
                texts.addView(caption(qty.toString() + " × " + money(p?.optLong("price") ?: 0)))
                texts.addView(label(money((p?.optLong("price") ?: 0) * qty), 19f, true))
                top.addView(texts, weighted())
                addView(top)
                if (p == null || qty > p.optLong("stock")) addView(badge("Revisa la disponibilidad de este plato", Tone.WARNING))
                val controls = row()
                controls.addView(button("−") { if (p != null) changeQuantity(p, qty - 1) }.apply {
                    contentDescription = "Reducir cantidad"; isEnabled = p != null
                }, weighted().apply { marginEnd = dp(6) })
                controls.addView(button("+") { if (p != null) changeQuantity(p, qty + 1) }.apply {
                    contentDescription = "Aumentar cantidad"; isEnabled = p != null && qty < p.optLong("stock")
                }, weighted().apply { marginEnd = dp(6) })
                controls.addView(quietButton("Quitar") {
                    if (!busy) { cart.remove(id); if (cart.isEmpty()) clearCart(); render() }
                }, weighted(1.3f))
                addView(controls)
            }
        }
        val subtotal = cart.entries.sumOf { (id, qty) -> (product(id)?.optLong("price") ?: 0) * qty }
        val shipping = business(cartBusinessId)?.optLong("shipping") ?: 0
        card(body) {
            addView(overline("Resumen del pedido"))
            listOf("Platos" to subtotal, "Envío" to shipping).forEach { (title, amount) ->
                val line = row()
                line.addView(caption(title, Palette.ink), weighted())
                line.addView(label(money(amount), 15f, true))
                addView(line, stretch().apply { topMargin = dp(3); bottomMargin = dp(3) })
            }
            divider(this)
            val total = row()
            total.addView(label("Total", 17f, true), weighted())
            total.addView(display(money(subtotal + shipping), 24f, Palette.accent))
            addView(total)
        }
        body.addView(quietButton("Vaciar carrito") { if (!busy) { clearCart(); render() } })
        checkoutFields(body)
    }

    private fun ordersPage(body: LinearLayout) {
        sectionTitle(body, "Tus pedidos", if (role == "owner") "Los pedidos de tus clientes." else "Sigue el estado de cada pedido.")
        if (role !in listOf("client", "owner")) {
            emptyState(body, "Inicia sesión para ver tus pedidos", "Selecciona tu perfil desde Mi cuenta.", "orders")
            body.addView(primaryButton("Ir a Mi cuenta") { navigate("account") })
            return
        }
        chips(body, listOf("Todos", "En curso", "Recibidos"), orderFilter) { orderFilter = it; render() }
        val orders = state.rows("orders").filter {
            orderFilter == "Todos" || (orderFilter == "Recibidos") == (it.text("status") == "delivered")
        }
        if (orders.isEmpty()) emptyState(body, "Aquí empieza cada pedido",
            if (role == "owner") "Los pedidos de tus clientes aparecerán aquí." else "Cuando hagas un pedido podrás seguir su estado aquí.", "orders")
        orders.forEach { o ->
            card(body) {
                addView(badge(statusLabel(o.text("status")), tone(o.text("status") == "delivered")))
                addView(display(o.text("businessName"), 21f))
                addView(caption(dateLabel(o.text("createdAt"))))
                divider(this)
                o.rows("lines").forEach { line ->
                    val item = row()
                    item.addView(caption(line.getInt("quantity").toString() + " × " + line.text("name"), Palette.ink), weighted())
                    item.addView(label(money(line.getLong("unitPrice") * line.getLong("quantity")), 14f, true))
                    addView(item, stretch().apply { topMargin = dp(2); bottomMargin = dp(2) })
                }
                divider(this)
                val totals = row()
                totals.addView(caption("Envío " + money(o.getLong("shipping")), Palette.ink), weighted())
                totals.addView(label("Total " + money(o.getLong("total")), 17f, true, Palette.accent))
                addView(totals)
                metaLine(this, "account", o.text("customer"))
                metaLine(this, "location", o.text("address"))
                metaLine(this, "money", paymentMethodLabel(o.text("paymentMethod")))
                if (o.text("notes").isNotBlank()) metaLine(this, "orders", o.text("notes"))
                if (o.text("paymentReceipt").isNotEmpty()) {
                    addView(overline("Comprobante del pago por QR"))
                    showPhoto(this, o.text("paymentReceipt"), "Comprobante del pedido", 190)
                }
                if (o.text("reviewNote").isNotBlank()) addView(caption("Motivo: " + o.text("reviewNote"), Palette.ink))
                val links = row()
                links.addView(button("Entrega") {
                    openMap(listOf(obj("name" to "Entrega: " + o.text("customer"), "location" to o.getJSONObject("location"))), false)
                }, weighted().apply { marginEnd = dp(8) })
                links.addView(button("Llamar") { openLink("tel:" + o.text("phone")) }, weighted())
                addView(links)
                o.optJSONObject("driver")?.let { driver ->
                    metaLine(this, "truck", "Repartidor: " + driver.text("name"))
                    addView(button("Llamar al repartidor") { openLink("tel:" + driver.text("phone")) })
                }
                o.rows("timeline").forEach { step ->
                    metaLine(this, "check", statusLabel(step.text("status")) + " · " + dateLabel(step.text("at")))
                }
                if (role == "owner" && o.text("status").isEmpty()) {
                    addView(primaryButton("Aceptar pedido") { action("receiveOrder", obj("id" to o.text("id"))) })
                    addView(quietButton("Rechazar pedido") { rejectDialog(o) })
                }
                if (role == "owner" && o.text("status") == "received") addView(primaryButton("Enviar pedido") { dispatchDialog(o) })
                if (role == "client" && o.text("status") == "onWay") addView(primaryButton("Ya recibí mi pedido") {
                    confirm("¿Confirmas que recibiste este pedido?", "Confirmar") { action("confirmOrder", obj("id" to o.text("id"))) }
                })
            }
        }
    }

    private fun dispatchDialog(order: JSONObject) {
        val form = dialogForm()
        val driver = edit(form, "Nombre del repartidor")
        val phone = edit(form, "Celular del repartidor")
        dialog("Datos de entrega", form, "Despachar", onConfirm = { created ->
            if (!busy) action("dispatchOrder", obj("id" to order.text("id"),
                "driverName" to driver.text.toString(), "driverPhone" to phone.text.toString())) { created.dismiss() }
        })
    }

    private fun clearCart() {
        cart.clear(); cartBusinessId = ""; draft = JSONObject()
    }

    private fun accountPage(body: LinearLayout) {
        sectionTitle(body, "Mi cuenta")
        if (user != null) {
            card(body) {
                val head = row()
                head.addView(column().apply {
                    gravity = Gravity.CENTER
                    background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Palette.forest) }
                    addView(label(user!!.text("name").take(1).uppercase(), 22f, true, Palette.onDark))
                }, LinearLayout.LayoutParams(dp(52), dp(52)).apply { marginEnd = dp(14) })
                val texts = column()
                texts.addView(display(user!!.text("name"), 21f))
                texts.addView(caption(user!!.text("email")))
                head.addView(texts, weighted())
                addView(head)
                addView(badge(roleLabel(role), Tone.ACCENT))
                if (role == "owner") addView(primaryButton("Administrar mi restaurante") { navigate("manage") })
                if (role == "admin") addView(primaryButton("Abrir panel administrativo") { navigate("admin") })
                addView(quietButton("Cerrar sesión") {
                    runOperation({ app.market.login(null) }) {
                        clearCart(); inputs.clear(); profileDraft = JSONObject(); editorDraft = JSONObject(); page = "account"
                    }
                })
            }
        }
        if (!app.market.remote) card(body) {
            addView(overline("Perfiles en este celular"))
            addView(caption("Para compartir datos entre celulares, conecta el servidor al final de esta pantalla."))
            state.rows("profiles").filter { !it.optBoolean("disabled") }.forEach { profile ->
                addView(button(profile.text("name") + " · " + roleLabel(profile.text("role"))) {
                    runOperation({ app.market.login(profile.text("id")) }) {
                        clearCart(); inputs.clear(); editorDraft = JSONObject(); page = homePage()
                    }
                }.apply { isEnabled = profile.text("id") != user?.text("id") })
            }
        }
        if (!app.market.remote || user == null) card(body) {
            val creating = !app.market.remote || profileDraft.optBoolean("creating")
            addView(display(if (creating) "Únete a la mesa" else "Qué bueno verte de nuevo", 22f))
            addView(caption(if (creating) "Crea tu cuenta y disfruta lo nuestro." else "Entra para pedir o administrar tu restaurante."))
            inputDraft = profileDraft
            if (creating) inputs["name"] = edit(this, "Tu nombre", profileDraft.text("name"))
            inputs["email"] = edit(this, "Correo electrónico", profileDraft.text("email")).apply {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                setSingleLine(true)
            }
            val password = if (app.market.remote)
                passwordField(this, if (creating) "Contraseña · mínimo 10 caracteres" else "Contraseña") else null
            if (creating) checkbox(this, "Soy dueño de un restaurante", profileDraft.optBoolean("owner")) {
                profileDraft.put("owner", it)
            }
            addView(primaryButton(if (creating) "Crear cuenta" else "Iniciar sesión") {
                captureDraft()
                val name = profileDraft.text("name")
                val mail = profileDraft.text("email")
                val secret = password?.text?.toString() ?: ""
                val accountRole = if (profileDraft.optBoolean("owner")) "owner" else "client"
                runOperation({
                    if (creating) app.market.register(name, mail, accountRole, secret) else app.market.signIn(mail, secret)
                }) { clearCart(); inputs.clear(); profileDraft = JSONObject(); page = homePage() }
            })
            if (app.market.remote) addView(quietButton(if (creating) "Ya tengo una cuenta" else "Crear una cuenta nueva") {
                captureDraft(); profileDraft.put("creating", !creating); render()
            })
        }
    }

    override fun captureDraft() {
        inputs.forEach { (key, input) -> inputDraft.put(key, input.text.toString()) }
    }

    private fun checkoutFields(body: LinearLayout) {
        if (!draft.has("requestId")) draft.put("requestId", UUID.randomUUID().toString())
        if (!draft.has("customer")) draft.put("customer", user?.text("name"))
        inputDraft = draft
        card(body) {
            addView(overline("Datos de entrega"))
            addView(caption("Pago contra entrega. Selecciona el punto exacto y completa la dirección."))
            listOf("customer" to "Nombre de quien recibe", "phone" to "Celular", "address" to "Dirección completa",
                "notes" to "Indicaciones (opcional)").forEach { (key, title) ->
                inputs[key] = edit(this, title, draft.text(key))
            }
            inputs["phone"]?.inputType = InputType.TYPE_CLASS_PHONE
            listOf("latInput" to "Latitud", "lngInput" to "Longitud").forEach { (key, title) ->
                inputs[key] = edit(this, title, draft.text(key), true)
            }
            addView(button("Elegir punto en OpenStreetMap") {
                if (!busy) {
                    captureDraft()
                    val lat = draft.text("latInput").replace(',', '.').toDoubleOrNull()
                    val lng = draft.text("lngInput").replace(',', '.').toDoubleOrNull()
                    val start = if (lat != null && lng != null && lat.isFinite() && lng.isFinite() &&
                        lat in -90.0..90.0 && lng in -180.0..180.0) obj("lat" to lat, "lng" to lng)
                    else business(cartBusinessId)?.optJSONObject("location") ?: obj("lat" to -17.3895, "lng" to -66.1568)
                    openMap(listOf(obj("name" to "Punto de entrega", "location" to start)), true)
                }
            })
        }
        paymentFields(body)
        body.addView(primaryButton("Confirmar pedido") { submitOrder() }.apply {
            isEnabled = !busy && business(cartBusinessId)?.optBoolean("open") == true &&
                cart.all { (id, qty) -> product(id)?.optLong("stock")?.let { it >= qty } == true } &&
                (draft.text("paymentMethod") != "qr" || draft.text("paymentReceipt").isNotEmpty())
        })
    }

    private fun paymentFields(body: LinearLayout) {
        val place = business(cartBusinessId)
        val qr = place?.text("qr").orEmpty()
        if (!draft.has("paymentMethod")) draft.put("paymentMethod", "cash_on_delivery")
        if (qr.isEmpty()) draft.put("paymentMethod", "cash_on_delivery")
        val total = cart.entries.sumOf { (id, quantity) -> (product(id)?.optLong("price") ?: 0) * quantity } +
            (place?.optLong("shipping") ?: 0)
        val byQr = draft.text("paymentMethod") == "qr"
        card(body) {
            addView(overline("¿Cómo quieres pagar?"))
            val cash = "Efectivo contra entrega"
            val digital = "Pago con QR"
            val options = if (qr.isEmpty()) listOf(cash) else listOf(cash, digital)
            chips(this, options, if (byQr) digital else cash) { picked ->
                draft.put("paymentMethod", if (picked == digital) "qr" else "cash_on_delivery")
                render()
            }
            if (qr.isEmpty()) {
                addView(caption("Este restaurante todavía no publicó su QR, así que el pago es en efectivo."))
            } else if (!byQr) {
                addView(caption("Le pagas al repartidor cuando llegue con tu pedido."))
            } else {
                addView(caption("Escanea este QR, paga " + money(total) +
                    " y sube la foto del comprobante. El restaurante revisa el pago antes de aceptar tu pedido."))
                showPhoto(this, qr, "Código QR de " + (place?.text("name") ?: "el restaurante"), 250)
                addView(overline("Tu comprobante"))
                showPhoto(this, draft.text("paymentReceipt"), "Comprobante del pago", 180)
                addView(button(if (draft.text("paymentReceipt").isEmpty()) "Subir comprobante del pago" else "Cambiar comprobante") {
                    pickCartPhoto("paymentReceipt")
                })
                if (draft.text("paymentReceipt").isEmpty()) addView(caption("Sin el comprobante no puedes confirmar el pedido."))
            }
        }
    }

    private fun rejectDialog(order: JSONObject) {
        val form = dialogForm()
        form.addView(caption("Explica al cliente por qué no puedes aceptar su pedido. Las porciones vuelven a tu menú.", Palette.ink))
        val note = edit(form, "Motivo (obligatorio)")
        dialog("Rechazar pedido", form, "Rechazar", onConfirm = { created ->
            val text = note.text.toString().trim()
            if (text.length !in 3..500) note.error = "Escribe entre 3 y 500 caracteres"
            else action("rejectOrder", obj("id" to order.text("id"), "note" to text)) { created.dismiss() }
        })
    }

    private fun submitOrder() {
        if (busy) return
        captureDraft()
        try {
            val values = draft.copy()
            val lat = draft.text("latInput").replace(',', '.').toDoubleOrNull()
            val lng = draft.text("lngInput").replace(',', '.').toDoubleOrNull()
            require(lat != null && lng != null && lat.isFinite() && lng.isFinite()) {
                "Selecciona un punto en el mapa o ingresa las coordenadas."
            }
            values.put("location", obj("lat" to lat, "lng" to lng))
            val b = business(cartBusinessId) ?: error("El negocio ya no está disponible.")
            values.put("businessId", cartBusinessId).put("shipping", b.getLong("shipping"))
                .put("lines", JSONArray(cart.map { (id, qty) ->
                    obj("productId" to id, "quantity" to qty, "unitPrice" to
                        (product(id)?.getLong("price") ?: error("Producto no disponible.")))
                }))
            action("placeOrder", values) {
                clearCart(); orderFilter = "Todos"; page = "orders"
                toast("Pedido registrado.")
            }
        } catch (e: Exception) { showError(e.message ?: "Revisa los datos de entrega.") }
    }

    @Suppress("DEPRECATION")
    private fun openMap(markers: List<JSONObject>, picking: Boolean) {
        if (busy) return
        startActivityForResult(Intent(this, MapActivity::class.java)
            .putExtra("markers", JSONArray(markers).toString())
            .putExtra("picking", picking), if (picking) 10 else 11)
    }

    override fun pickBusinessLocation() {
        if (busy) return
        captureDraft()
        val lat = editorDraft.text("lat").replace(',', '.').toDoubleOrNull()
        val lng = editorDraft.text("lng").replace(',', '.').toDoubleOrNull()
        if (lat == null || lng == null || !lat.isFinite() || !lng.isFinite() || lat !in -90.0..90.0 || lng !in -180.0..180.0) {
            showError("Revisa las coordenadas antes de abrir el mapa.")
            return
        }
        @Suppress("DEPRECATION")
        startActivityForResult(Intent(this, MapActivity::class.java).putExtra("markers",
            JSONArray(listOf(obj("name" to "Mi restaurante", "location" to obj("lat" to lat, "lng" to lng)))).toString())
            .putExtra("picking", true), 21)
    }

    private fun photoTarget() = if (photoIntoCart) draft else editorDraft

    private fun pickCartPhoto(key: String) { photoIntoCart = true; startPhotoPicker(key) }

    override fun pickPhoto(key: String) { photoIntoCart = false; startPhotoPicker(key) }

    private fun startPhotoPicker(key: String) {
        if (busy) return
        captureDraft()
        photoKey = key
        @Suppress("DEPRECATION")
        try {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*")
                .addCategory(Intent.CATEGORY_OPENABLE), 20)
        } catch (_: android.content.ActivityNotFoundException) {
            showError("No se encontró un selector de imágenes en este celular.")
        }
    }

    @Deprecated("Activity result bridge for platform Activities")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 20 && resultCode == RESULT_OK && data?.data != null) {
            val uri = data.data!!
            captureDraft()
            runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            photoTarget().put("pendingPhotoUri", uri.toString())
            processPhoto(uri)
        }
        if (requestCode == 21 && resultCode == RESULT_OK && data != null) {
            captureDraft(); inputs.clear()
            editorDraft.put("lat", data.getDoubleExtra("lat", -17.3895).toString())
                .put("lng", data.getDoubleExtra("lng", -66.1568).toString())
            render()
        }
        if (requestCode == 10 && resultCode == RESULT_OK && data != null) {
            captureDraft(); inputs.clear()
            draft.put("latInput", data.getDoubleExtra("lat", -17.3895).toString())
            draft.put("lngInput", data.getDoubleExtra("lng", -66.1568).toString())
            render()
        }
    }

    private fun processPhoto(uri: Uri) {
        var image = ""
        val key = photoKey
        val currentState = state.copy()
        runOperation({
            val bytes = app.photos.prepare(uri)
            image = if (app.market.remote) app.market.upload(bytes) else app.photos.saveLocal(bytes)
            currentState
        }) {
            photoTarget().put(key, image).remove("pendingPhotoUri")
            runCatching { contentResolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            toast(when (key) {
                "receipt" -> "Comprobante listo. Envíalo para revisión."
                "paymentReceipt" -> "Comprobante listo. Ya puedes confirmar el pedido."
                "qr" -> "QR listo. Guarda el restaurante para publicarlo."
                else -> "Foto lista. Guarda el formulario para publicarla."
            })
        }
    }

    override fun showPhoto(parent: LinearLayout, reference: String, description: String, height: Int) {
        loadPhoto(photoFrame(parent, height, description), reference)
    }

    override fun showThumb(parent: LinearLayout, reference: String, description: String, size: Int) {
        loadPhoto(thumbFrame(parent, size, description), reference)
    }

    private fun loadPhoto(view: ImageView, reference: String) {
        if (reference.isEmpty()) return
        app.photos.show(view, reference, app.market.url)
    }

    override fun draftField(parent: LinearLayout, key: String, title: String, numeric: Boolean): EditText {
        inputDraft = editorDraft
        return edit(parent, title, editorDraft.text(key), numeric).also {
            inputs[key] = it
            if (key == "phone") it.inputType = InputType.TYPE_CLASS_PHONE
            if (key == "stock") it.inputType = InputType.TYPE_CLASS_NUMBER
            if (key in listOf("shippingInput", "priceInput")) {
                it.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            }
        }
    }

    override fun draftCheck(parent: LinearLayout, key: String, title: String) {
        checkbox(parent, title, editorDraft.optBoolean(key, true)) { editorDraft.put(key, it) }
    }

    private fun userEditor(body: LinearLayout) {
        val creating = editorDraft.text("id").isEmpty()
        sectionTitle(body, if (creating) "Crear usuario" else "Editar usuario")
        card(body) {
            draftField(this, "name", "Nombre", false)
            draftField(this, "email", "Correo electrónico", false).apply {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                setSingleLine(true)
            }
            if (creating) {
                val roles = listOf("client", "owner", "admin")
                addView(overline("Tipo de cuenta"))
                addView(Spinner(this@MainActivity).apply {
                    adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, roles.map(::roleLabel))
                    setSelection(roles.indexOf(editorDraft.text("role")).coerceAtLeast(0))
                    onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                        override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                            editorDraft.put("role", roles[position])
                        }
                        override fun onNothingSelected(parent: AdapterView<*>?) {}
                    }
                })
            } else addView(badge(roleLabel(editorDraft.text("role")), Tone.ACCENT))
            val password = if (app.market.remote) passwordField(this,
                if (creating) "Contraseña inicial (mínimo 10 caracteres)" else "Nueva contraseña (vacío para conservar)") else null
            if (!creating && app.market.remote) addView(caption("Cambiar correo o contraseña cierra las sesiones de esta cuenta. El rol se conserva para proteger sus restaurantes y pedidos."))
            addView(primaryButton("Guardar usuario") {
                captureDraft()
                val args = editorDraft.copy()
                val secret = password?.text?.toString() ?: ""
                runOperation({ app.market.adminSaveAccount(args, secret) }) {
                    inputs.clear(); editorDraft = JSONObject(); page = "adminUsers"; toast("Usuario guardado.")
                }
            })
        }
        body.addView(quietButton("Volver a usuarios") { navigate("adminUsers") })
    }
}
