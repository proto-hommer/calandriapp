package io.github.protohommer.meshpaper

import io.github.protohommer.meshpaper.whiplash.Formas
import io.github.protohommer.meshpaper.whiplash.Tak
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.meshtastic.tak.CotMeshSanitizer
import org.meshtastic.tak.CotXmlParser
import org.meshtastic.tak.TakCompressor
import kotlin.math.abs

/** Calandria ⇄ TAK con los ejemplos reales de ATAK del TAKPacket-SDK. */
class TakTest {
    private val comp = TakCompressor()
    private val parser = CotXmlParser()

    private fun deAtak(nombre: String): ByteArray {
        val xml = javaClass.getResource("/tak/$nombre.xml")!!.readText()
        val limpio = CotMeshSanitizer.stripNonEssentialForMesh(CotMeshSanitizer.normalizeCotXml(xml))
        return comp.compress(parser.parse(limpio)).also { assertTrue("$nombre: ${it.size} B", it.size <= 225) }
    }

    private fun recibir(nombre: String): String? = Tak.procesar(null, 0x1234, comp.decompress(deAtak(nombre)))

    @Test fun poligonoDeAtakEsZona() {
        recibir("drawing_polygon")
        val f = Formas.lista.value.values.first { it.takUid == "c9e8b7a6-5d4c-4a3b-9e2f-018374659821" }
        assertEquals(Formas.ZONA, f.tipo); assertEquals("Polygon 1", f.nombre); assertEquals(5, f.puntos.size)
        assertEquals(1, f.color) // verde
        assertTrue(abs(f.puntos[0].first - 33.12972) < 1e-5)
    }

    @Test fun lineaLibreDeAtakEsRuta() {
        recibir("drawing_freeform")
        val f = Formas.lista.value.values.first { it.nombre == "Freeform 1" }
        assertEquals(Formas.RUTA, f.tipo); assertEquals(6, f.puntos.size); assertEquals(4, f.color) // rojo
    }

    @Test fun circuloDeAtakEsZonaRedonda() {
        recibir("drawing_circle")
        val f = Formas.lista.value.values.first { it.takUid.isNotEmpty() && it.puntos.size == 24 }
        assertEquals(Formas.ZONA, f.tipo)
    }

    @Test fun rutaDeAtak() {
        recibir("route_3wp")
        assertTrue(Formas.lista.value.values.any { it.tipo == Formas.RUTA && it.puntos.size == 3 && it.takUid.isNotEmpty() })
    }

    @Test fun chatDeAtakAvisa() {
        val aviso = recibir("geochat_simple")
        assertNotNull(aviso); assertTrue(aviso!!, aviso.startsWith("💬"))
        assertTrue(Tak.chats.value.isNotEmpty())
    }

    @Test fun posicionYMarca() {
        recibir("pli_basic")
        assertTrue(Tak.contactos.value.isNotEmpty())
        recibir("marker_spot")
        assertTrue(Tak.marcas.value.values.any { it.nombre == "R 1" })
    }

    @Test fun emergenciaSuena() {
        val aviso = recibir("emergency_911")
        assertNotNull(aviso); assertTrue(aviso!!, aviso.contains("🆘"))
    }

    @Test fun nuestraZonaIdaYVuelta() {
        val sq = listOf(-31.41 to -64.22, -31.41 to -64.218, -31.408 to -64.218, -31.408 to -64.22)
        val f = Formas.Forma(0x0abc1234, Formas.ZONA, 4, "Zona peligro", 0, sq, System.currentTimeMillis() / 1000 + 3600, 0)
        val (bytes, enviada) = Tak.paquete(f, "WL01")!!
        assertTrue(bytes.size <= Tak.MAX_BYTES)
        Formas.quitarSinGuardar(f.id)
        Tak.procesar(null, 0x99, comp.decompress(bytes))
        val r = Formas.lista.value[f.id]!!
        assertEquals(Formas.ZONA, r.tipo); assertEquals("Zona peligro", r.nombre); assertEquals(4, r.color)
        assertEquals(enviada.puntos.size, r.puntos.size)
        // Y el borrado la saca.
        Tak.procesar(null, 0x99, comp.decompress(Tak.paqueteBorrar(f)!!))
        assertEquals(null, Formas.lista.value[f.id])
    }

    @Test fun nuestraRutaLargaEntra() {
        val pts = (0 until 300).map { i -> -31.41 + i * 0.0001 to -64.22 + kotlin.math.sin(i / 60.0) * 0.002 }
        val f = Formas.Forma(0x0bcd0001, Formas.RUTA, 2, "Subida", 0, pts, 0, 0)
        val (bytes, enviada) = Tak.paquete(f, "WL01")!!
        assertTrue("${bytes.size} B", bytes.size <= Tak.MAX_BYTES)
        assertTrue("pts=${enviada.puntos.size}", enviada.puntos.size >= 5)
        Tak.procesar(null, 0x99, comp.decompress(bytes))
        assertEquals(Formas.RUTA, Formas.lista.value[f.id]!!.tipo)
    }

    @Test fun marcaDelPythonDelComando() {
        val hex = "00000015040024060810507275656261206d6172636120574c3235f83846ed3dd0bcb7d932663732392d663831642d343639662d386364363163373039a038c2010e6465736465206c612052797a656e9a022fff2a10434f4d414e444f2d574849504c415348d802e02208308066a044703163318745a74423a87dc662246de157b506f06f61a184"
        val b = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val p = comp.decompress(b)
        println("tipo=${p.cotTypeString()} payload=${p.payload::class.simpleName} stale=${p.staleSeconds} cs=${p.callsign}")
        Tak.procesar(null, 0x55, p)
        assertTrue(Tak.marcas.value.values.any { it.nombre == "Prueba marca WL2" })
    }
}
