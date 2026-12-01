package io.github.protohommer.meshpaper

import io.github.protohommer.meshpaper.mesh.Calandria
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class CalandriaInfoTest {
    @Test fun parsesOwnVersion() {
        val i = Calandria.parse("CALANDRIA/1;model=Calandria MK1 epaper;fw=2.8.3.abc1234;env=x;ver=0.6.0".toByteArray(), 1)
        assertNotNull(i)
        assertEquals("0.6.0", i!!.ver)
        assertEquals("2.8.3", i.base)
        assertEquals("abc1234", i.commit)
    }

    @Test fun oldFirmwareHasNoVersion() {
        val i = Calandria.parse("CALANDRIA/1;model=Calandria MK1 epaper;fw=2.8.3.edc1ef7;env=x".toByteArray(), 1)!!
        assertEquals("", i.ver)
    }

    @Test fun antennaRoundTrips() {
        val a = io.github.protohommer.meshpaper.mesh.Antenna(5.8, 12.0, 1.5, 20, gpsHeight = true)
        val text = Calandria.antennaText(a)
        assertEquals("CALANDRIA/1;ant=5.8,12,1.5,20,1", text)
        assertEquals(a, Calandria.parseAntenna(text.toByteArray()))
        // No es una identidad, y una identidad no es una antena.
        org.junit.Assert.assertNull(Calandria.parse(text.toByteArray(), 1))
        org.junit.Assert.assertNull(Calandria.parseAntenna("CALANDRIA/1;model=M;fw=1;env=e".toByteArray()))
        // Valores imposibles: se descarta.
        org.junit.Assert.assertNull(Calandria.parseAntenna("CALANDRIA/1;ant=99,12,0,22".toByteArray()))
    }

    @Test fun storedInfoRoundTrips() {
        val i = Calandria.Info("M", "2.8.3.abc1234", "e", 5, "0.6.0")
        assertEquals(i, Calandria.decode(Calandria.encode(i)))
        // Guardado por una versión anterior de la app (4 campos).
        assertEquals("", Calandria.decode("M\u001f2.8.3.abc1234\u001fe\u001f5")!!.ver)
    }

    @Test fun shortTags() {
        assertEquals("0.6.0", Calandria.shortTag("calandria-0.6.0"))
        assertEquals("ws154.5", Calandria.shortTag("v2.8.3-ws154.5"))
        assertEquals("0.1.0", Calandria.shortTag("calandria-mk2-0.1.0"))
    }

    @Test fun cadaModeloContraSuRepo() {
        val mk1 = Calandria.Info("Calandria MK1 epaper", "2.8.3.cbaea64", "calandria-mk1-epaper", 0, "0.9.3")
        val mk2 = Calandria.Info("Calandria MK2", "2.8.3.cbaea64", "calandria-mk2", 0, "0.1.0")
        assertEquals(Calandria.REPO_MK1, Calandria.repoOf(mk1))
        assertEquals(Calandria.REPO_MK2, Calandria.repoOf(mk2))
        val r2 = Calandria.Release("calandria-mk2-0.1.0", "cbaea64668b0", "")
        assertEquals(true, Calandria.upToDate(mk2, r2))
        assertEquals(false, Calandria.upToDate(mk2.copy(ver = "0.0.9"), r2))
    }
}
