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
