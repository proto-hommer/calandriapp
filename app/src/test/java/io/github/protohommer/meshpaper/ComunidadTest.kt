package io.github.protohommer.meshpaper

import io.github.protohommer.meshpaper.whiplash.Comunidad
import org.junit.Assert.assertEquals
import org.junit.Test

class ComunidadTest {
    @Test fun soloArgentinaYUltimaVezOido() {
        val json = """{
          "1001556786":{"shortName":"ECR1","latitude":291766272,"longitude":-962854912,"seenBy":{"a":1797599916}},
          "71478824":{"shortName":"POC2","longName":"Meshtastic POC2","hwModel":"HELTEC_V3","role":"CLIENT",
            "latitude":-313790000,"longitude":-642510000,"seenBy":{"msh/ANZ/x":1797590000,"msh/AR/y":1797600000}},
          "5":{"shortName":"SINPOS"}
        }"""
        val r = Comunidad.parsearMeshmap(json)
        assertEquals(1, r.size)
        val n = r[0]
        assertEquals("POC2", n.corto); assertEquals("!0442ae28", n.id); assertEquals(1797600000L, n.visto)
        assertEquals(0, Comunidad.frescura(n, 1797600000L + 100))
        assertEquals(1, Comunidad.frescura(n, 1797600000L + 7200))
        assertEquals(2, Comunidad.frescura(n, 1797600000L + 90_000))
    }
}

class MapasAtakTest {
    @Test fun leeXmlDeAtakMaps() {
        val xml = """<?xml version="1.0" encoding="UTF-8"?><customMapSource><name>Bing Hybrid</name><minZoom>0</minZoom>
            <url>https://ecn.t{${'$'}serverpart}.tiles.virtualearth.net/tiles/h{${'$'}q}?g=761&amp;mkt=en-us</url></customMapSource>"""
        val p = io.github.protohommer.meshpaper.map.MapTiles.deXmlAtak(xml)!!
        assertEquals("Bing Hybrid", p.nombre)
        assertEquals("https://ecn.t{s}.tiles.virtualearth.net/tiles/h{q}?g=761&mkt=en-us", p.url)
        val g = io.github.protohommer.meshpaper.map.MapTiles.deXmlAtak(
            "<customMapSource><name>G</name><url>https://mt1.google.com/vt/lyrs=y&amp;x={${'$'}x}&amp;y={${'$'}y}&amp;z={${'$'}z}</url></customMapSource>")!!
        assertEquals("https://mt1.google.com/vt/lyrs=y&x={x}&y={y}&z={z}", g.url)
        assertEquals(null, io.github.protohommer.meshpaper.map.MapTiles.deXmlAtak("<foo/>"))
    }
}
