package bo.caserit.nativeapp

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class MercatorTest {
    @Test fun bolivianCitiesRoundTrip() {
        listOf(GeoPoint(-16.509, -68.127), GeoPoint(-17.374, -66.159), GeoPoint(-17.783, -63.182)).forEach { p ->
            val back = Mercator.unproject(Mercator.project(p))
            assertEquals(p.lat, back.lat, 1e-8)
            assertEquals(p.lng, back.lng, 1e-8)
        }
    }
    @Test fun equatorAndPrimeMeridianAreAtWorldCenter() {
        val center = Mercator.project(GeoPoint(0.0, 0.0))
        assertEquals(0.5, center.x, 1e-12); assertEquals(0.5, center.y, 1e-12)
    }
    @Test fun extremeLatitudesStayFinite() {
        listOf(-90.0, 90.0).forEach {
            val projected = Mercator.project(GeoPoint(it, 0.0))
            assertTrue(projected.y.isFinite())
            assertTrue(abs(Mercator.unproject(projected).lat) <= Mercator.MAX_LAT + 1e-10)
        }
    }
    @Test fun longitudeWrapAndTileNumbersMatchAcrossDateline() {
        assertEquals(7, Mercator.wrapTile(-1, 3))
        assertEquals(0, Mercator.wrapTile(8, 3))
        assertEquals(-180.0, Mercator.unproject(WorldPoint(1.0, 0.5)).lng, 1e-8)
        assertEquals(0.02, Mercator.wrapDelta(-0.98), 1e-8)
        assertEquals(-0.02, Mercator.wrapDelta(0.98), 1e-8)
    }
}
