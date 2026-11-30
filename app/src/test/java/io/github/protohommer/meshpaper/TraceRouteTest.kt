package io.github.protohommer.meshpaper

import io.github.protohommer.meshpaper.mesh.TraceRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.meshtastic.proto.MeshProtos.RouteDiscovery

class TraceRouteTest {
    private val me = 0x1111
    private val dest = 0x2222
    private val rpt = 0x3333

    @Test fun directo() {
        val r = RouteDiscovery.newBuilder().addSnrTowards(25).addSnrBack(-30).build()
        val p = TraceRoute.parse(r, me, dest)
        assertEquals(listOf(TraceRoute.Hop(me, null), TraceRoute.Hop(dest, 6.25f)), p.towards)
        assertEquals(listOf(TraceRoute.Hop(dest, null), TraceRoute.Hop(me, -7.5f)), p.back)
    }

    @Test fun conRepetidorYDesconocido() {
        val r = RouteDiscovery.newBuilder()
            .addRoute(rpt).addRoute(-1).addSnrTowards(8).addSnrTowards(-128).addSnrTowards(-40)
            .addRouteBack(rpt).addSnrBack(4).addSnrBack(12)
            .build()
        val p = TraceRoute.parse(r, me, dest)
        assertEquals(
            listOf(TraceRoute.Hop(me, null), TraceRoute.Hop(rpt, 2f), TraceRoute.Hop(null, null), TraceRoute.Hop(dest, -10f)),
            p.towards,
        )
        assertEquals(listOf(TraceRoute.Hop(dest, null), TraceRoute.Hop(rpt, 1f), TraceRoute.Hop(me, 3f)), p.back)
    }

    @Test fun sinVuelta() {
        val r = RouteDiscovery.newBuilder().addSnrTowards(10).build()
        assertNull(TraceRoute.parse(r, me, dest).back)
    }

    @Test fun calidad() {
        assertEquals(TraceRoute.Quality.GOOD, TraceRoute.quality(6.25f))
        assertEquals(TraceRoute.Quality.GOOD, TraceRoute.quality(-5f))
        assertEquals(TraceRoute.Quality.FAIR, TraceRoute.quality(-5.25f))
        assertEquals(TraceRoute.Quality.FAIR, TraceRoute.quality(-12f))
        assertEquals(TraceRoute.Quality.BAD, TraceRoute.quality(-12.25f))
        assertEquals(TraceRoute.Quality.UNKNOWN, TraceRoute.quality(null))
    }
}
