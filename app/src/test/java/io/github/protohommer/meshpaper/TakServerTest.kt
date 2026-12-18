package io.github.protohommer.meshpaper

import io.github.protohommer.meshpaper.whiplash.TakServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TakServerTest {
    @Test fun cortaElFlujoDeAtakEnEventos() {
        val a = javaClass.getResource("/tak/geochat_simple.xml")!!.readText()
        val b = javaClass.getResource("/tak/marker_spot.xml")!!.readText()
        // Pegados, partidos en pedazos raros, con un ping en el medio.
        val flujo = a + "<event version=\"2.0\" uid=\"x\" type=\"t-x-c-t\"><point lat=\"0\" lon=\"0\"/></event>" + b
        val r = mutableListOf<String>()
        TakServer.leerEventos(flujo.byteInputStream().let { s ->
            object : java.io.InputStream() {
                override fun read(): Int = s.read()
                override fun read(buf: ByteArray, off: Int, len: Int): Int = s.read(buf, off, minOf(len, 37))
            }
        }) { r += it }
        assertEquals(3, r.size)
        assertTrue(r[0].contains("b-t-f")); assertTrue(r[2].contains("b-m-p-s-m"))
    }

    @Test fun deAtakAMallaComprimido() {
        var enviado: ByteArray? = null
        TakServer.aLaMalla = { enviado = it; null }
        TakServer.aCalandria = null
        val chat = javaClass.getResource("/tak/geochat_simple.xml")!!.readText()
        assertEquals(null, TakServer.deAtak(chat))
        assertNotNull(enviado); assertTrue(enviado!!.size <= 225)
        // Pings y ecos nuestros no salen.
        enviado = null
        assertEquals("no va", TakServer.deAtak("<event type=\"t-x-c-t\" uid=\"p\"></event>"))
        assertEquals("eco", TakServer.deAtak("<event uid=\"MESH-!1234\" type=\"a-f-G-U-C\"></event>"))
        assertEquals(null, enviado)
    }
}
