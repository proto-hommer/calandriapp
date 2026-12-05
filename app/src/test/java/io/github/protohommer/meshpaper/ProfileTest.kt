package io.github.protohommer.meshpaper

import io.github.protohommer.meshpaper.mesh.Antenna
import io.github.protohommer.meshpaper.mesh.Profile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.meshtastic.proto.ConfigProtos.Config.LoRaConfig.ModemPreset

class ProfileTest {
    /** dist * n / n puede pasarse de dist: la raíz de Fresnel daba NaN y el gráfico salía vacío. */
    @Test
    fun fresnelIsFiniteAtTheEnds() {
        val ant = Antenna(5.0, 30.0)
        for (k in 0 until 200) {
            val a = Profile.End(-31.36, -64.23, ant)
            val b = Profile.End(-31.40785 + k * 0.0003, -64.20239 + k * 0.0002, ant)
            val n = Profile.samplePoints(a, b).size
            val r = Profile.compute(a, b, List(n) { 400.0 + it % 7 }, 919.875, ModemPreset.LONG_FAST)
            assertTrue("fresnel con NaN en el caso $k", r.fresnel.all { it.isFinite() })
            assertEquals(r.distanceM, r.xs.last(), 0.0)
            assertEquals(0.0, r.fresnel.last(), 0.0)
        }
    }
}
