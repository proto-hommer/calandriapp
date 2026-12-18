package io.github.protohommer.meshpaper

import io.github.protohommer.meshpaper.whiplash.Formas
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class FormasTest {
    private fun ruta(n: Int): List<Pair<Double, Double>> =
        (0 until n).map { i -> -31.41 + i * 0.0004 to -64.22 + kotlin.math.sin(i / 5.0) * 0.003 }

    @Test fun idaYVueltaRutaCorta() {
        val f = Formas.Forma(0x1234abcd, Formas.RUTA, 3, "Subida al cerro", 0, ruta(8), 1_800_000_000L, 0)
        val (txt, enviada) = Formas.texto(f)
        val r = Formas.decodificar(txt, 0x55, 7)
        assertNotNull(r); r!!
        assertEquals(f.id, r.id); assertEquals('R', r.tipo); assertEquals(3, r.color)
        assertEquals("Subida al cerro", r.nombre); assertEquals(1_800_000_000L, r.vence); assertEquals(0x55, r.from)
        assertEquals(enviada.puntos.size, r.puntos.size)
        enviada.puntos.zip(r.puntos).forEach { (a, b) ->
            assertTrue(abs(a.first - b.first) < 1.1e-5 && abs(a.second - b.second) < 1.1e-5)
        }
    }

    @Test fun rutaLargaEntraEnUnPaquete() {
        val f = Formas.Forma(7, Formas.RUTA, 0, "Travesía larga con tildes ñandú", 0, ruta(400), 0, 0)
        val (txt, enviada) = Formas.texto(f)
        assertTrue("${txt.toByteArray().size} B", txt.toByteArray().size <= Formas.MAX_BYTES)
        assertTrue("pts=${enviada.puntos.size} $txt", enviada.puntos.size >= 8)
        assertNotNull(Formas.decodificar(txt, 1, 0))
    }

    @Test fun zonaYArea() {
        // Cuadrado de ~100 m de lado: ~1 ha.
        val d = 100.0 / 111_320
        val k = d / kotlin.math.cos(Math.toRadians(-31.41))
        val sq = listOf(-31.41 to -64.22, -31.41 to -64.22 + k, -31.41 + d to -64.22 + k, -31.41 + d to -64.22)
        assertTrue(abs(Formas.areaM2(sq) - 10_000) < 200)
        val (txt, _) = Formas.texto(Formas.Forma(9, Formas.ZONA, 4, "Zona; peligro", 0, sq, 0, 0))
        val r = Formas.decodificar(txt, 2, 0)!!
        assertEquals('Z', r.tipo); assertEquals(4, r.puntos.size); assertEquals("Zona, peligro", r.nombre)
    }

    @Test fun trazoAManoRealistaConservaDetalle() {
        // 3 km con dos curvas suaves, 300 puntos de dedo.
        val pts = (0 until 300).map { i -> -31.41 + i * 0.0001 to -64.22 + kotlin.math.sin(i / 60.0) * 0.002 }
        val (txt, enviada) = Formas.texto(Formas.Forma(8, Formas.RUTA, 1, "Ruta", 0, pts, 0, 0))
        assertTrue(txt.toByteArray().size <= Formas.MAX_BYTES)
        assertTrue("pts=${enviada.puntos.size}", enviada.puntos.size >= 6)
    }

    @Test fun basuraNoRompe() {
        assertEquals(null, Formas.decodificar("CALANDRIA/1;shp=zz,R,1", 1, 0))
        assertEquals(null, Formas.decodificar("CALANDRIA/1;shp=1,X,1,0,1,2,3,4", 1, 0))
        assertEquals(null, Formas.decodificar("CALANDRIA/1;ant=3,2,1,20", 1, 0))
    }
}
