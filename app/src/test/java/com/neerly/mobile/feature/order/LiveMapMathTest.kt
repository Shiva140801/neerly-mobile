package com.neerly.mobile.feature.order

import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveMapMathTest {
    @Test fun decodesGooglesExamplePolyline() {
        val p = decodePolyline("_p~iF~ps|U_ulLnnqC_mqNvxq`@")
        assertEquals(3, p.size)
        assertEquals(38.5, p[0].latitude, 1e-5); assertEquals(-120.2, p[0].longitude, 1e-5)
        assertEquals(43.252, p[2].latitude, 1e-5); assertEquals(-126.453, p[2].longitude, 1e-5)
    }

    @Test fun bearing_pointsTheMarkerAlongTheRoad() {
        val a = LatLng(17.44, 78.34)
        assertEquals(0f, bearingDeg(a, LatLng(17.45, 78.34)), 0.5f)    // north
        assertEquals(90f, bearingDeg(a, LatLng(17.44, 78.35)), 0.5f)   // east
        assertEquals(180f, bearingDeg(a, LatLng(17.43, 78.34)), 0.5f)  // south
    }

    @Test fun glideMidpoint_isHalfway() {
        val m = lerp(LatLng(17.44, 78.34), LatLng(17.46, 78.36), 0.5f)
        assertEquals(17.45, m.latitude, 1e-9); assertEquals(78.35, m.longitude, 1e-9)
        assertTrue(metersBetween(LatLng(17.44, 78.34), m) in 1400.0..1700.0)
    }
}
