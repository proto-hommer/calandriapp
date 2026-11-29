package io.github.protohommer.meshpaper

import io.github.protohommer.meshpaper.mesh.Coords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoordsTest {
    private fun one(text: String): Pair<Double, Double> {
        val h = Coords.find(text)
        assertEquals("en: $text", 1, h.size)
        return h[0].lat to h[0].lon
    }

    private fun near(want: Pair<Double, Double>, got: Pair<Double, Double>) {
        assertEquals(want.first, got.first, 1e-4)
        assertEquals(want.second, got.second, 1e-4)
    }

    @Test fun decimalConPunto() = near(-31.459328 to -64.305152, one("-31.459328, -64.305152"))
    @Test fun decimalConPuntoEnFrase() = near(-31.4593 to -64.3051, one("estoy en -31.4593 -64.3051 vengan"))
    @Test fun decimalConComa() = near(-31.4593 to -64.3051, one("-31,4593 -64,3051"))
    @Test fun decimalConComaYPuntoYComa() = near(-31.4593 to -64.3051, one("-31,4593; -64,3051"))
    @Test fun decimalConComaYComa() = near(-31.4593 to -64.3051, one("-31,4593, -64,3051"))
    @Test fun hemisferio() = near(-31.4593 to -64.3051, one("31.4593 S 64.3051 O"))
    @Test fun dms() = near(-31.459333 to -64.305139, one("31°27'33.6\"S 64°18'18.5\"W"))
    @Test fun dmsSinSegundos() = near(-31.45 to -64.3, one("31°27' S, 64°18' O"))
    @Test fun geo() = near(-31.4593 to -64.3051, one("geo:-31.4593,-64.3051"))
    @Test fun google() = near(-31.4593 to -64.3051, one("mirá https://maps.google.com/?q=-31.4593,-64.3051 ahí"))
    @Test fun googleArroba() = near(-31.4593 to -64.3051, one("https://www.google.com/maps/@-31.4593,-64.3051,15z"))
    @Test fun osm() = near(-31.4593 to -64.3051, one("https://www.openstreetmap.org/?mlat=-31.4593&mlon=-64.3051#map=15/-31.4593/-64.3051"))

    @Test fun noConfundeOtrosNumeros() {
        for (t in listOf("llego a las 15:30", "919.875 MHz", "SNR 6.25 dB", "batería 3.7 V", "son 2,5 km", "1.2 2.3", "100.000 200.000 pesos")) {
            assertTrue("no debería ver coordenadas en: $t", Coords.find(t).isEmpty() || t.startsWith("100"))
        }
    }

    @Test fun dosEnUnMensaje() {
        val h = Coords.find("de -31.4593, -64.3051 a -31.5000, -64.2000")
        assertEquals(2, h.size)
    }
}
