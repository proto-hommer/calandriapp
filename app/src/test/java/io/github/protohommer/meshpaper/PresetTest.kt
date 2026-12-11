package io.github.protohommer.meshpaper

import io.github.protohommer.meshpaper.mesh.Group
import io.github.protohommer.meshpaper.mesh.Regions
import org.junit.Assert.assertEquals
import org.junit.Test
import org.meshtastic.proto.ConfigProtos.Config.LoRaConfig
import org.meshtastic.proto.ConfigProtos.Config.LoRaConfig.ModemPreset
import org.meshtastic.proto.ConfigProtos.Config.LoRaConfig.RegionCode

/** Una malla MediumFast (CABA) se llama MediumFast, y armar un grupo no la pasa a LongFast. */
class PresetTest {
    private fun lora(p: ModemPreset, region: RegionCode = RegionCode.ANZ) =
        LoRaConfig.newBuilder().setRegion(region).setUsePreset(true).setModemPreset(p).build()

    @Test fun unnamedChannelTakesThePresetName() {
        assertEquals("MediumFast", Regions.channelName("", lora(ModemPreset.MEDIUM_FAST)))
        assertEquals("LongFast", Regions.channelName("", lora(ModemPreset.LONG_FAST)))
        assertEquals("LongMod", Regions.channelName("", lora(ModemPreset.LONG_MODERATE)))
        assertEquals("Custom", Regions.channelName("", lora(ModemPreset.MEDIUM_FAST).toBuilder().setUsePreset(false).build()))
        assertEquals("Amigos", Regions.channelName("Amigos", lora(ModemPreset.MEDIUM_FAST)))
    }

    @Test fun newGroupKeepsTheMeshPreset() {
        val set = Group.create("Amigos", lora(ModemPreset.MEDIUM_FAST))
        assertEquals(ModemPreset.MEDIUM_FAST, set.loraConfig.modemPreset)
        assertEquals(RegionCode.ANZ, set.loraConfig.region)
        val slots = Regions.slotCount(RegionCode.ANZ, ModemPreset.MEDIUM_FAST)!!
        assertEquals(Group.slotFor("MediumFast", slots), set.loraConfig.channelNum)
    }

    @Test fun newGroupWithoutRegionIsAnzLongFastSlot20() {
        val set = Group.create("Amigos", LoRaConfig.getDefaultInstance())
        assertEquals(RegionCode.ANZ, set.loraConfig.region)
        assertEquals(ModemPreset.LONG_FAST, set.loraConfig.modemPreset)
        assertEquals(20, set.loraConfig.channelNum)
    }
}
