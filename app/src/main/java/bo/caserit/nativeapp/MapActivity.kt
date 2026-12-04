// app/src/main/java/bo/caserit/nativeapp/MapActivity.kt
package bo.caserit.nativeapp

import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import org.json.JSONArray

class MapActivity : NativeUi() {
    private lateinit var map: OsmMapView
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val picking = intent.getBooleanExtra("picking", false)
        val array = JSONArray(intent.getStringExtra("markers") ?: "[]")
        val markers = (0 until array.length()).map { i ->
            val marker = array.getJSONObject(i); val loc = marker.getJSONObject("location")
            MapMarker(GeoPoint(loc.getDouble("lat"), loc.getDouble("lng")), marker.text("name"))
        }
        val initial = markers.firstOrNull()?.point ?: GeoPoint(-17.3895, -66.1568)
        val base = root()
        val heading = row().apply { setPadding(dp(12), dp(8), dp(12), 0) }
        heading.addView(quietButton("← Volver") { finish() }, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(8) })
        heading.addView(label(if (picking) "Elegir ubicación" else "Cochabamba", 21f, true), LinearLayout.LayoutParams(0, -2, 1f))
        base.addView(heading)
        val status = label("Cargando OpenStreetMap…", 13f).apply { setPadding(dp(12), dp(4), dp(12), dp(4)) }
        base.addView(status)
        val coordinates = label("", 14f).apply { setPadding(dp(12), dp(4), dp(12), dp(4)) }
        fun showPoint(p: GeoPoint) { coordinates.text = String.format(java.util.Locale.US, "%.6f, %.6f", p.lat, p.lng) }
        map = OsmMapView(this).apply {
            this.markers = markers; this.picking = picking; selected = if (picking) initial else null
            centerOn(initial); zoom = if (markers.size > 1) 13.0 else 15.0
            fitMarkersOnLayout = savedInstanceState == null && markers.size > 1
            onPoint = { showPoint(it) }; onStatus = { status.text = it }
            if (savedInstanceState != null) {
                center = WorldPoint(savedInstanceState.getDouble("centerX"), savedInstanceState.getDouble("centerY"))
                zoom = savedInstanceState.getDouble("zoom", 15.0)
                if (picking) selected = GeoPoint(savedInstanceState.getDouble("selectedLat", initial.lat),
                    savedInstanceState.getDouble("selectedLng", initial.lng))
            }
        }
        showPoint(map.selected ?: initial)
        base.addView(map, LinearLayout.LayoutParams(-1, 0, 1f))
        base.addView(quietButton("© OpenStreetMap contributors") { openLink("https://www.openstreetmap.org/copyright") }.apply { textSize = 12f })
        base.addView(coordinates)
        val controls = row().apply { setPadding(dp(8), 0, dp(8), dp(4)) }
        fun control(title: String, description: String = title, action: () -> Unit) {
            controls.addView(button(title, action).apply { contentDescription = description }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(3); marginEnd = dp(3) })
        }
        control("−", "Alejar mapa") { map.changeZoom(-1.0) }
        control("+", "Acercar mapa") { map.changeZoom(1.0) }
        control("Centrar") { map.centerOn(map.selected ?: initial) }
        control("Reintentar") { map.retry() }
        base.addView(controls)
        if (picking) base.addView(primaryButton("Usar esta ubicación") {
            val point = map.selected ?: initial
            setResult(RESULT_OK, Intent().putExtra("lat", point.lat).putExtra("lng", point.lng)); finish()
        })
        setContentView(base); base.requestApplyInsets()
    }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putDouble("centerX", map.center.x); outState.putDouble("centerY", map.center.y)
        outState.putDouble("zoom", map.zoom)
        map.selected?.let { outState.putDouble("selectedLat", it.lat); outState.putDouble("selectedLng", it.lng) }
        super.onSaveInstanceState(outState)
    }
}
