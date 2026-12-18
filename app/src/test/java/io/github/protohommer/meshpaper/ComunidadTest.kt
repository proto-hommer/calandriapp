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

class MapaMeshTest {
    @Test fun leeMapaMeshYUneConMeshmap() {
        val json = """{"messages":[],"status":{},"nodes":[
          {"node_id":"!735d0a95","short_name":"T4BV","long_name":"T4Lan Base Varela","role":"ROUTER","lat":-34.7865088,"lon":-58.2746112,"last_seen":1797607704.87,"hops":3,"snr":10.0},
          {"node_id":"!da75c02c","short_name":"PUTA","lat":null,"lon":null,"last_seen":1797603441.4}
        ]}"""
        val mm = Comunidad.parsearMapaMesh(json)
        assertEquals(1, mm.size)
        assertEquals("3 saltos · SNR 10 dB", mm[0].extra)
        val otro = mm[0].copy(fuente = "meshmap.net", extra = "", visto = 1797600000L, placa = "HELTEC_V3")
        val u = Comunidad.unir(mm + otro)
        assertEquals(1, u.size)
        assertEquals("mapa-mesh + meshmap.net", u[0].fuente)
        assertEquals(1797607704L, u[0].visto); assertEquals("HELTEC_V3", u[0].placa)
    }
}

class OtrasFuentesTest {
    @Test fun meshseerYMeshMonitor() {
        val ms = Comunidad.parsearMeshseer("""[{"node_id":"!735d0a95","short_name":"T4BV","long_name":"T4Lan Base Varela","hardware_model":"HELTEC_MESH_NODE_T114","role":"ROUTER","last_heard_at":"2026-12-18T16:28:23Z","latitude":-34.7865,"longitude":-58.2746,"hops_away":2,"is_mqtt":false},
            {"node_id":"!1","latitude":null,"longitude":null,"last_heard_at":"2026-12-18T16:28:23Z"}]""", "Nemexis")
        assertEquals(1, ms.size); assertEquals("HELTEC_MESH_NODE_T114", ms[0].placa); assertEquals("2 saltos", ms[0].extra)
        assertEquals(1797611303L, ms[0].visto)
        val mm = Comunidad.parsearMeshMonitor("""[{"nodeNum":1935477397,"user":{"id":"!735d0a95","shortName":"T4BV","longName":"T4Lan"},"position":{"latitude":-34.78,"longitude":-58.27},"lastHeard":1797611336,"viaMqtt":false},
            {"nodeNum":5,"user":{"id":"!00000005"},"position":{"latitude":-34.7,"longitude":-58.3},"lastHeard":1,"hideFromMap":true}]""", "Fernando")
        assertEquals(1, mm.size); assertEquals("!735d0a95", mm[0].id)
        assertEquals(false, Comunidad.OTRAS.any { it.habilitada }) // sin permiso de los dueños, apagadas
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
