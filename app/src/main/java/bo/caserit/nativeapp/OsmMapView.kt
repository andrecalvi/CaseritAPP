// app/src/main/java/bo/caserit/nativeapp/OsmMapView.kt
package bo.caserit.nativeapp

import android.content.Context
import android.graphics.*
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.util.LruCache
import java.util.concurrent.Executors
import kotlin.math.*

data class MapMarker(val point: GeoPoint, val name: String)

class OsmMapView(context: Context) : View(context) {
    var markers: List<MapMarker> = emptyList()
    var picking = false
    var selected: GeoPoint? = null
    var onPoint: ((GeoPoint) -> Unit)? = null
    var onStatus: ((String) -> Unit)? = null
    var center = Mercator.project(GeoPoint(-17.3895, -66.1568))
    var zoom = 14.0
    var fitMarkersOnLayout = false
    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val tileRect = RectF()
    private var pendingClick: GeoPoint? = null
    private val tiles = OsmTiles(context.applicationContext)
    private val workers = Executors.newFixedThreadPool(2)
    private val memory = object : LruCache<TileKey, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: TileKey, value: Bitmap) = value.byteCount
    }
    private val pending = mutableSetOf<TileKey>()
    private val failures = mutableMapOf<TileKey, Long>()
    @Volatile private var visible = emptySet<TileKey>()
    @Volatile private var closed = false
    private var lastStatus = ""
    private var pinched = false
    private var lastStale = false
    private val world get() = 256.0 * density * 2.0.pow(zoom)
    private val scale = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScaleBegin(detector: ScaleGestureDetector): Boolean { pinched = true; return true }
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            changeZoom(log2(detector.scaleFactor.toDouble()), detector.focusX, detector.focusY)
            return true
        }
    })
    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(event: MotionEvent) = true
        override fun onScroll(first: MotionEvent?, current: MotionEvent, dx: Float, dy: Float): Boolean {
            if (!scale.isInProgress && !pinched) {
                center = WorldPoint(center.x + dx / world, (center.y + dy / world).coerceIn(0.0, 1.0))
                normalizeCenter(); invalidate()
            }
            return true
        }
        override fun onDoubleTap(event: MotionEvent): Boolean { changeZoom(1.0, event.x, event.y); return true }
        override fun onSingleTapConfirmed(event: MotionEvent): Boolean {
            if (pinched) return false
            if (picking) {
                pendingClick = Mercator.unproject(WorldPoint(center.x + (event.x - width / 2) / world,
                    center.y + (event.y - height / 2) / world))
                performClick()
            } else {
                markers.minByOrNull { m ->
                    val p = screen(m.point); hypot((p.x - event.x).toDouble(), (p.y - event.y).toDouble())
                }?.let { m ->
                    val p = screen(m.point)
                    if (hypot((p.x - event.x).toDouble(), (p.y - event.y).toDouble()) < 40 * density)
                        android.widget.Toast.makeText(context, m.name, android.widget.Toast.LENGTH_SHORT).show()
                }
            }
            return true
        }
    })
    init {
        contentDescription = "Mapa OpenStreetMap. Arrastra para mover, pellizca para acercar. Usa los botones de zoom o las coordenadas para seleccionar una ubicación."
        isFocusable = true; isClickable = true
        workers.execute { runCatching { tiles.prune() } }
    }
    fun changeZoom(amount: Double, focusX: Float = width / 2f, focusY: Float = height / 2f) {
        val anchorX = center.x + (focusX - width / 2.0) / world
        val anchorY = center.y + (focusY - height / 2.0) / world
        zoom = (zoom + amount).coerceIn(2.0, 19.0)
        center = WorldPoint(anchorX - (focusX - width / 2.0) / world, anchorY - (focusY - height / 2.0) / world)
        normalizeCenter(); invalidate()
    }
    fun centerOn(point: GeoPoint) { center = Mercator.project(point); invalidate() }
    fun retry() { failures.clear(); lastStale = false; invalidate() }
    private fun normalizeCenter() { center = WorldPoint(((center.x % 1) + 1) % 1, center.y.coerceIn(0.0, 1.0)) }
    private fun screen(point: GeoPoint): PointF {
        val p = Mercator.project(point)
        return PointF((width / 2.0 + Mercator.wrapDelta(p.x - center.x) * world).toFloat(),
            (height / 2.0 + (p.y - center.y) * world).toFloat())
    }
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (fitMarkersOnLayout && w > 0 && h > 0 && markers.isNotEmpty()) {
            fitMarkersOnLayout = false
            val points = markers.map { Mercator.project(it.point) }
            val minX = points.minOf { it.x }; val maxX = points.maxOf { it.x }
            val minY = points.minOf { it.y }; val maxY = points.maxOf { it.y }
            center = WorldPoint((minX + maxX) / 2, (minY + maxY) / 2)
            val horizontal = (w - 80 * density).coerceAtLeast(1f) / (maxX - minX).coerceAtLeast(1e-7)
            val vertical = (h - 100 * density).coerceAtLeast(1f) / (maxY - minY).coerceAtLeast(1e-7)
            zoom = log2(min(horizontal, vertical) / (256 * density)).coerceIn(2.0, 17.0)
        }
    }
    @android.annotation.SuppressLint("ClickableViewAccessibility") // GestureDetector calls performClick only for confirmed taps.
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) pinched = false
        parent?.requestDisallowInterceptTouchEvent(true)
        scale.onTouchEvent(event); gestures.onTouchEvent(event)
        return true
    }
    override fun performClick(): Boolean {
        super.performClick()
        if (picking) {
            selected = pendingClick ?: Mercator.unproject(center)
            pendingClick = null
            onPoint?.invoke(selected!!)
            invalidate()
        }
        return true
    }
    @android.annotation.SuppressLint("DrawAllocation") // Tile keys represent a small viewport; bitmap decoding/network work stays on workers.
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(Color.rgb(232, 237, 225))
        val z = floor(zoom).toInt()
        val count = 1 shl z
        val tileSize = world / count
        val left = center.x * world - width / 2.0
        val top = center.y * world - height / 2.0
        val x0 = floor(left / tileSize).toInt()
        val x1 = floor((left + width - 1) / tileSize).toInt()
        val y0 = floor(top / tileSize).toInt().coerceAtLeast(0)
        val y1 = floor((top + height - 1) / tileSize).toInt().coerceAtMost(count - 1)
        val needed = mutableSetOf<TileKey>()
        var loaded = 0
        for (x in x0..x1) for (y in y0..y1) {
            val key = TileKey(z, Mercator.wrapTile(x, z), y)
            needed.add(key)
            tileRect.set((x * tileSize - left).toFloat(), (y * tileSize - top).toFloat(),
                ((x + 1) * tileSize - left).toFloat(), ((y + 1) * tileSize - top).toFloat())
            val bitmap = memory.get(key)
            if (bitmap != null) { canvas.drawBitmap(bitmap, null, tileRect, paint); loaded++ }
            else {
                paint.color = Color.rgb(213, 221, 205); paint.style = Paint.Style.STROKE
                canvas.drawRect(tileRect, paint); paint.style = Paint.Style.FILL
            }
        }
        visible = needed
        needed.forEach { if (memory.get(it) == null) request(it) }
        val hasFailure = needed.any { (failures[it] ?: 0) > System.currentTimeMillis() }
        val status = when {
            hasFailure || lastStale -> "No se pudo actualizar todo el mapa. Revisa internet y pulsa Reintentar."
            loaded < needed.size -> "Cargando OpenStreetMap…"
            picking -> "Toca el mapa para marcar el punto y confirma abajo."
            else -> "OpenStreetMap · arrastra para explorar y usa + / − para acercar."
        }
        if (status != lastStatus) { lastStatus = status; post { if (!closed) onStatus?.invoke(status) } }
        (if (picking) listOfNotNull(selected?.let { MapMarker(it, "Punto seleccionado") }) else markers).forEach { marker ->
            val p = screen(marker.point)
            paint.color = Color.WHITE
            canvas.drawCircle(p.x, p.y, 12 * density, paint)
            paint.color = Color.rgb(202, 79, 55)
            canvas.drawCircle(p.x, p.y, 9 * density, paint)
            paint.color = Color.rgb(24, 58, 48); paint.textSize = 13 * density; paint.typeface = Typeface.DEFAULT_BOLD
            val name = marker.name.take(30)
            val w = paint.measureText(name)
            paint.color = Color.WHITE
            canvas.drawRoundRect(p.x - w / 2 - 5 * density, p.y - 36 * density, p.x + w / 2 + 5 * density,
                p.y - 16 * density, 4 * density, 4 * density, paint)
            paint.color = Color.rgb(24, 58, 48)
            canvas.drawText(name, p.x - w / 2, p.y - 21 * density, paint)
            paint.typeface = Typeface.DEFAULT
        }
    }
    private fun request(key: TileKey) {
        if (closed || key in pending || (failures[key] ?: 0) > System.currentTimeMillis()) return
        pending.add(key)
        workers.execute {
            if (closed || key !in visible) { post { pending.remove(key); if (!closed) invalidate() }; return@execute }
            val result = runCatching { tiles.load(key) }
            post {
                pending.remove(key)
                if (!closed) {
                    result.onSuccess { memory.put(key, it.bitmap); if (it.stale) lastStale = true }
                        .onFailure { failures[key] = System.currentTimeMillis() + 30000 }
                    invalidate()
                }
            }
        }
    }
    override fun onDetachedFromWindow() {
        closed = true; visible = emptySet(); workers.shutdownNow()
        super.onDetachedFromWindow()
    }
}
