package io.github.protohommer.meshpaper

import com.google.protobuf.ByteString
import io.github.protohommer.meshpaper.mesh.PositionShare
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.meshtastic.proto.ChannelProtos.Channel
import org.meshtastic.proto.ChannelProtos.ChannelSettings
import org.meshtastic.proto.ChannelProtos.ModuleSettings

class PositionShareTest {
    private fun ch(i: Int, bits: Int, private: Boolean, role: Channel.Role = Channel.Role.SECONDARY) =
        Channel.newBuilder().setIndex(i).setRole(role).setSettings(
            ChannelSettings.newBuilder().setName("c$i")
                .setPsk(ByteString.copyFrom(ByteArray(if (private) 32 else 1) { 1 }))
                .setModuleSettings(ModuleSettings.newBuilder().setPositionPrecision(bits))
        ).build()

    @Test fun nodeSendsOnFirstAppOnTheRest() {
        val chs = mapOf(
            0 to ch(0, 32, true, Channel.Role.PRIMARY), // grupo A: exacta, la manda el nodo
            1 to ch(1, 0, false),                     // LongFast: apagada
            2 to ch(2, 15, true),                     // grupo B: aproximada, la manda la app
        )
        assertEquals(0, PositionShare.nodeChannel(chs))
        assertEquals(mapOf(2 to 15), PositionShare.appChannels(chs))
    }

    @Test fun publicIsClampedAndDisabledIsOff() {
        assertEquals(PositionShare.MAX_PUBLIC_BITS, PositionShare.effectiveBits(ch(1, 32, false)))
        assertEquals(0, PositionShare.effectiveBits(ch(3, 32, true, Channel.Role.DISABLED)))
        // Primario apagado: el nodo manda por el primero que tenga ubicación.
        val chs = mapOf(0 to ch(0, 0, true, Channel.Role.PRIMARY), 1 to ch(1, 13, false), 2 to ch(2, 32, true))
        assertEquals(1, PositionShare.nodeChannel(chs))
        assertEquals(mapOf(2 to 32), PositionShare.appChannels(chs))
        assertNull(PositionShare.nodeChannel(mapOf(0 to ch(0, 0, true, Channel.Role.PRIMARY))))
    }
}
