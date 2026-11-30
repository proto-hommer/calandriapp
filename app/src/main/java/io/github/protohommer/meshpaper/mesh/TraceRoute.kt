package io.github.protohommer.meshpaper.mesh

import org.meshtastic.proto.MeshProtos.RouteDiscovery

/**
 * Traceroute (TRACEROUTE_APP): el nodo conectado le manda al destino un RouteDiscovery vacío y cada
 * repetidor de la ida se anota en `route`, con el SNR con que lo oyó en `snr_towards`. El destino
 * contesta y los de la vuelta se anotan en `route_back` / `snr_back`. Lo hace el firmware
 * (C:\mt src/modules/TraceRouteModule.cpp):
 *  - `route` y `route_back` traen solo los del medio, sin el origen ni el destino.
 *  - Hay un SNR más que repetidores: el último es el del destino (ida) o el de nuestro nodo (vuelta).
 *  - Un repetidor que no se anotó (firmware viejo) queda como 0xFFFFFFFF, y un SNR desconocido, -128.
 *  - El SNR viene en dB × 4.
 */
object TraceRoute {
    /** Cada cuánto deja el firmware mandar un traceroute desde la app (PhoneAPI: 30 s). */
    const val MIN_INTERVAL_MS = 30_000L
    /** Sin respuesta en este tiempo, se da por perdido. */
    const val TIMEOUT_MS = 90_000L

    private const val UNKNOWN_NODE = -1 // 0xFFFFFFFF como Int
    private const val UNKNOWN_SNR = -128

    /** Un salto: el nodo que recibió (null = no se sabe cuál) y con qué SNR (null = no se sabe). */
    data class Hop(val num: Int?, val snrDb: Float?)

    /** Camino completo: ida = [origen, …, destino], vuelta = [destino, …, origen]. */
    data class Path(val towards: List<Hop>, val back: List<Hop>?)

    /**
     * Arma los dos caminos. El primer elemento de cada uno es de donde sale (sin SNR); los siguientes,
     * quién lo recibió y con qué SNR. La vuelta es null si la respuesta no la trae (firmware viejo).
     */
    fun parse(r: RouteDiscovery, origin: Int, target: Int): Path {
        val towards = hops(origin, r.routeList, r.snrTowardsList, target)
        val back = if (r.snrBackCount > 0 || r.routeBackCount > 0) {
            hops(target, r.routeBackList, r.snrBackList, origin)
        } else null
        return Path(towards, back)
    }

    /** Calidad de un salto por su SNR. LongFast decodifica hasta unos -17 dB (los mismos cortes en la base). */
    enum class Quality { GOOD, FAIR, BAD, UNKNOWN }

    fun quality(snrDb: Float?): Quality = when {
        snrDb == null -> Quality.UNKNOWN
        snrDb >= -5f -> Quality.GOOD
        snrDb >= -12f -> Quality.FAIR
        else -> Quality.BAD
    }

    private fun hops(from: Int, mid: List<Int>, snr: List<Int>, to: Int): List<Hop> {
        val nodes = mid.map { it.takeIf { n -> n != UNKNOWN_NODE } } + to
        return listOf(Hop(from, null)) + nodes.mapIndexed { i, n ->
            Hop(n, snr.getOrNull(i)?.takeIf { it != UNKNOWN_SNR }?.let { it / 4f })
        }
    }
}
