// app/src/main/java/bo/caserit/nativeapp/Mercator.kt
package bo.caserit.nativeapp

import kotlin.math.*

data class GeoPoint(val lat: Double, val lng: Double)
data class WorldPoint(val x: Double, val y: Double)

object Mercator {
    const val MAX_LAT = 85.0511287798066
    fun project(point: GeoPoint): WorldPoint {
        val lat = Math.toRadians(point.lat.coerceIn(-MAX_LAT, MAX_LAT))
        return WorldPoint((point.lng + 180.0) / 360.0, (1.0 - ln(tan(lat) + 1.0 / cos(lat)) / PI) / 2.0)
    }
    fun unproject(point: WorldPoint): GeoPoint {
        val x = ((point.x % 1.0) + 1.0) % 1.0
        return GeoPoint(Math.toDegrees(atan(sinh(PI * (1.0 - 2.0 * point.y.coerceIn(0.0, 1.0))))), x * 360.0 - 180.0)
    }
    fun wrapTile(x: Int, zoom: Int): Int { val size = 1 shl zoom; return ((x % size) + size) % size }
    fun wrapDelta(dx: Double) = dx - floor(dx + 0.5)
}
