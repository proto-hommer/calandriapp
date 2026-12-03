package io.github.protohommer.meshpaper.mesh

import org.meshtastic.proto.ChannelProtos.Channel
import kotlin.math.pow

/**
 * Ubicación por grupo. Cada canal tiene su `position_precision`: 0 = no manda, 32 = exacta, el resto
 * redondea a una celda (como hace el firmware, PositionPrecision.cpp).
 *
 * El firmware manda la posición automática por UN solo canal: el primero con precisión distinta de 0
 * (`findPositionChannel`). A los otros grupos con ubicación se la manda la app mientras está conectada,
 * por ese canal; el firmware la redondea a la precisión del canal antes de transmitirla
 * (PositionModule::alterReceivedProtobuf), igual que la suya.
 */
object PositionShare {
    /** Lo más fino que el firmware deja mandar por un canal con clave pública (MAX_POSITION_PRECISION_PUBLIC_KEY). */
    const val MAX_PUBLIC_BITS = 15

    /** La precisión con la que sale de verdad por ese canal: 0 si está apagado, y la pública recortada. */
    fun effectiveBits(ch: Channel): Int {
        if (ch.role == Channel.Role.DISABLED) return 0
        val s = ch.settings
        val bits = if (s.hasModuleSettings()) s.moduleSettings.positionPrecision else 0
        return if (bits > MAX_PUBLIC_BITS && !Group.isPrivate(s)) MAX_PUBLIC_BITS else bits
    }

    /** El canal por el que el propio nodo manda la posición (el primero con ubicación), o null si ninguno. */
    fun nodeChannel(channels: Map<Int, Channel>): Int? =
        channels.toSortedMap().entries.firstOrNull { effectiveBits(it.value) > 0 }?.key

    /** Los otros canales con ubicación, con su precisión: a esos se la manda la app. */
    fun appChannels(channels: Map<Int, Channel>): Map<Int, Int> {
        val first = nodeChannel(channels) ?: return emptyMap()
        return channels.toSortedMap()
            .mapValues { effectiveBits(it.value) }
            .filter { (i, bits) -> i != first && bits > 0 }
    }

    /** Lado de la celda en metros (N-S) para esa precisión; 0 si es exacta o no manda. */
    fun cellMeters(bits: Int): Double =
        if (bits <= 0 || bits >= 32) 0.0 else 2.0.pow(32 - bits) * 1e-7 * 111_320
}
