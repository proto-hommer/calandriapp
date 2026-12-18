package io.github.protohommer.meshpaper.whiplash

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import org.meshtastic.tak.CotMeshSanitizer
import org.meshtastic.tak.CotXmlParser
import org.meshtastic.tak.TakCompressor
import org.meshtastic.tak.TakPacketV2Data
import org.meshtastic.tak.TakPacketV2Data.Payload
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Beta Whiplash: Calandria habla TAK (el idioma de ATAK) por la malla.
 *
 * Puerto 78 (ATAK_PLUGIN_V2): el formato oficial TAKPacketV2 comprimido con zstd + diccionario
 * (meshtastic/TAKPacket-SDK, GPLv3), el mismo que usan la app de Meshtastic con ATAK y el plugin.
 *
 * Recibe: posiciones de los que van con ATAK, marcas, formas dibujadas (polígonos, líneas,
 * círculos, rectángulos), rutas, chat y alertas de emergencia. Las formas y rutas entran a
 * [Formas] (se ven y se borran igual que las de Calandria); el resto va a [contactos] y [marcas].
 *
 * Manda: las rutas y zonas que se dibujan en Calandria, como ruta (b-m-r) y polígono (u-d-p) de
 * ATAK. Así las ve tanto otro Calandria como alguien con ATAK.
 */
object Tak {
    private const val TAG = "Tak"
    const val PORT = 78
    const val MAX_BYTES = 220 // 225 del formato menos el margen de un canal con autenticación

    private val parser by lazy { CotXmlParser() }
    private val compressor by lazy { TakCompressor() }

    data class Contacto(
        val uid: String, val callsign: String, val lat: Double, val lon: Double,
        val equipo: Int, val bateria: Int, val visto: Long, val nodo: Int,
    )

    data class Marca(
        val uid: String, val nombre: String, val lat: Double, val lon: Double, val argb: Int,
        val tipo: String, val de: String, val vence: Long, val recibida: Long,
    )

    data class Chat(val de: String, val texto: String, val sala: String, val hora: Long)

    private val _contactos = MutableStateFlow<Map<String, Contacto>>(emptyMap())
    /** Los que van con ATAK y mandaron su posición por la malla (uid → último dato). */
    val contactos: StateFlow<Map<String, Contacto>> = _contactos

    private val _marcas = MutableStateFlow<Map<String, Marca>>(emptyMap())
    /** Marcas puestas desde ATAK. */
    val marcas: StateFlow<Map<String, Marca>> = _marcas

    private val _chats = MutableStateFlow<List<Chat>>(emptyList())
    val chats: StateFlow<List<Chat>> = _chats

    /** Lo último que llegó (para el aviso del mapa). */
    val ultimo = MutableStateFlow<String?>(null)

    // ---------- Recibir ----------

    /** Paquete del puerto 78. Devuelve un texto para avisar (chat o emergencia), o null. */
    fun recibir(ctx: Context, nodo: Int, payload: ByteArray): String? {
        val p = runCatching { compressor.decompress(payload) }.getOrElse {
            Log.w(TAG, "no pude leer un paquete TAK de !%08x: %s".format(nodo, it.message)); return null
        }
        TakServer.desdeMalla(p)
        return procesar(ctx, nodo, p)
    }

    /** Pura salvo [Formas]: se prueba con paquetes armados a mano. */
    fun procesar(ctx: Context?, nodo: Int, p: TakPacketV2Data): String? {
        val tipo = p.cotTypeString()
        val lat = p.latitudeI / 1e7
        val lon = p.longitudeI / 1e7
        val ahora = System.currentTimeMillis() / 1000
        val vence = if (p.staleSeconds > 0) ahora + p.staleSeconds else 0L
        val nombre = p.callsign.ifEmpty { p.deviceCallsign }
        ultimo.value = "$tipo ${nombre.ifEmpty { p.uid.take(12) }}"
        if (tipo == "t-x-d-d") {
            borrarUid(ctx, p.uid); return null
        }
        when (val pl = p.payload) {
            is Payload.Chat -> {
                if (pl.message.isEmpty()) return null // acuse de recibo
                val de = pl.toCallsign ?: nombre.ifEmpty { "ATAK" }
                _chats.update { (it + Chat(de, pl.message, pl.to ?: "Todos", ahora)).takeLast(200) }
                return "💬 $de (ATAK): ${pl.message}"
            }
            is Payload.EmergencyAlert -> {
                val de = nombre.ifEmpty { "ATAK" }
                if (pl.type == 6) return "✅ $de canceló la emergencia"
                marcaDe(p, "🆘", 0xFFFF1744.toInt(), vence, ahora)
                return "🆘 EMERGENCIA de $de (ATAK)"
            }
            is Payload.DrawnShape -> {
                formaDeDibujo(p, pl, nodo, vence)?.let { f -> ctx?.let { Formas.agregar(it, f) } ?: Formas.agregarSinGuardar(f) }
                return null
            }
            is Payload.Route -> {
                val pts = pl.links.map { it.latI / 1e7 to it.lonI / 1e7 }
                if (pts.size >= 2) {
                    val f = Formas.Forma(idDe(p.uid), Formas.RUTA, 3, nombre.ifEmpty { "Ruta ATAK" }, nodo, pts, vence, ahora, enviada = true, takUid = p.uid)
                    ctx?.let { Formas.agregar(it, f) } ?: Formas.agregarSinGuardar(f)
                }
                return null
            }
            is Payload.Marker -> {
                marcaDe(p, iconoDe(tipo), pl.colorArgb.takeIf { it != 0 } ?: 0xFFFFFFFF.toInt(), vence, ahora)
                return null
            }
            else -> {
                if (tipo.startsWith("a-")) {
                    _contactos.update {
                        it + (p.uid to Contacto(p.uid, nombre.ifEmpty { p.uid.takeLast(6) }, lat, lon, p.team, p.battery, ahora, nodo))
                    }
                } else if (tipo.startsWith("b-m-p") || tipo.startsWith("b-")) {
                    marcaDe(p, iconoDe(tipo), 0xFFFFFFFF.toInt(), vence, ahora)
                }
                return null
            }
        }
    }

    private fun marcaDe(p: TakPacketV2Data, icono: String, argb: Int, vence: Long, ahora: Long) {
        val m = Marca(
            p.uid, p.callsign.ifEmpty { icono }, p.latitudeI / 1e7, p.longitudeI / 1e7, argb,
            icono, (p.payload as? Payload.Marker)?.parentCallsign.orEmpty(), vence, ahora,
        )
        _marcas.update { it + (p.uid to m) }
    }

    private fun iconoDe(tipo: String): String = when {
        tipo.startsWith("b-m-p-w") -> "📍"
        tipo.startsWith("b-m-p-c") -> "🏁"
        tipo.startsWith("b-m-p-s") -> "🔴"
        tipo.startsWith("a-h") -> "⛔" // hostil
        tipo.startsWith("a-n") -> "◻️" // neutral
        tipo.startsWith("a-u") -> "❓" // desconocido
        else -> "📌"
    }

    private fun formaDeDibujo(p: TakPacketV2Data, d: Payload.DrawnShape, nodo: Int, vence: Long): Formas.Forma? {
        val lat = p.latitudeI / 1e7
        val lon = p.longitudeI / 1e7
        val circulo = d.kind == CotXmlParser.SHAPE_KIND_CIRCLE || d.kind == CotXmlParser.SHAPE_KIND_ELLIPSE ||
            d.kind == CotXmlParser.SHAPE_KIND_RANGING_CIRCLE
        val pts: List<Pair<Double, Double>> = if (circulo && d.majorCm > 0) {
            val rLat = d.majorCm / 100.0 / 111_320.0
            val rLon = (if (d.minorCm > 0) d.minorCm else d.majorCm) / 100.0 / (111_320.0 * Math.cos(Math.toRadians(lat)))
            (0 until 24).map { i -> val a = i * Math.PI / 12; lat + rLat * Math.cos(a) to lon + rLon * Math.sin(a) }
        } else d.vertices.map { it.latI / 1e7 to it.lonI / 1e7 }
        if (pts.size < 2) return null
        val abierta = d.kind == CotXmlParser.SHAPE_KIND_FREEFORM || d.kind == CotXmlParser.SHAPE_KIND_TELESTRATION
        val tipo = if (abierta || pts.size < 3) Formas.RUTA else Formas.ZONA
        val nombre = p.callsign.ifEmpty { if (tipo == Formas.ZONA) "Zona ATAK" else "Línea ATAK" }
        return Formas.Forma(idDe(p.uid), tipo, colorMasCercano(d.strokeArgb), nombre, nodo, pts, vence, System.currentTimeMillis() / 1000, enviada = true, takUid = p.uid)
    }

    private fun borrarUid(ctx: Context?, uid: String) {
        _marcas.update { it - uid }
        _contactos.update { it - uid }
        val id = Formas.lista.value.values.firstOrNull { it.takUid == uid }?.id ?: return
        if (ctx != null) Formas.quitar(ctx, id) else Formas.quitarSinGuardar(id)
    }

    /** id de Calandria para un uid de ATAK. Los nuestros ("calandria-<hex>") vuelven a su id. */
    fun idDe(uid: String): Int =
        uid.removePrefix("calandria-").takeIf { it != uid }?.toLongOrNull(16)?.toInt()
            ?: (uid.hashCode() and 0x7FFFFFFF)

    fun uidDe(f: Formas.Forma): String = f.takUid.ifEmpty { "calandria-" + Integer.toHexString(f.id) }

    private fun colorMasCercano(argb: Int): Int {
        if (argb == 0) return 0
        fun d(a: Int, b: Int): Int {
            val r = ((a shr 16) and 255) - ((b shr 16) and 255)
            val g = ((a shr 8) and 255) - ((b shr 8) and 255)
            val bb = (a and 255) - (b and 255)
            return r * r + g * g + bb * bb
        }
        return Formas.COLORES.indices.minBy { d(argb, Formas.COLORES[it]) }
    }

    // ---------- Mandar ----------

    private fun hora(segundosDesdeAhora: Long): String =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
            .format(Date(System.currentTimeMillis() + segundosDesdeAhora * 1000))

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
    private fun c(v: Double) = String.format(Locale.US, "%.5f", v)

    /** CoT de una ruta (b-m-r) o zona (u-d-p) de Calandria, como la arma ATAK. */
    fun xml(f: Formas.Forma, miCallsign: String): String {
        val uid = uidDe(f)
        val stale = if (f.vence > 0) (f.vence - System.currentTimeMillis() / 1000).coerceAtLeast(60) else 30L * 86_400
        val (la0, lo0) = f.puntos.first()
        val detalle = if (f.tipo == Formas.RUTA) {
            val links = f.puntos.mapIndexed { i, (la, lo) ->
                """<link uid="$uid-$i" type="b-m-p-w" callsign="P${i + 1}" point="${c(la)},${c(lo)}"/>"""
            }.joinToString("")
            """<__routeinfo/><link_attr method="Walking" direction="Infil" prefix="P" stroke="3" color="${f.argb}"/>$links""" +
                """<contact callsign="${esc(f.nombre)}"/><remarks>${esc(miCallsign)}</remarks><archive/><labels_on value="false"/>"""
        } else {
            val links = f.puntos.joinToString("") { (la, lo) -> """<link point="${c(la)},${c(lo)}"/>""" }
            val relleno = (f.argb and 0x00FFFFFF) or 0x40000000
            """$links<strokeColor value="${f.argb}"/><strokeWeight value="3.0"/><fillColor value="$relleno"/>""" +
                """<contact callsign="${esc(f.nombre)}"/><remarks>${esc(miCallsign)}</remarks><archive/><labels_on value="true"/>"""
        }
        val tipo = if (f.tipo == Formas.RUTA) "b-m-r" else "u-d-p"
        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<event version="2.0" uid="$uid" type="$tipo" time="${hora(0)}" start="${hora(0)}" stale="${hora(stale)}" how="h-e">""" +
            """<point lat="${c(la0)}" lon="${c(lo0)}" hae="9999999.0" ce="9999999.0" le="9999999.0"/>""" +
            """<detail>$detalle</detail></event>"""
    }

    /**
     * Los bytes para el puerto 78. Si no entra en un paquete, se simplifica la forma hasta que
     * entre. Devuelve la forma tal como salió (puede tener menos puntos).
     */
    fun paquete(f: Formas.Forma, miCallsign: String): Pair<ByteArray, Formas.Forma>? {
        var forma = f
        var tol = 0.00002
        repeat(30) {
            val b = runCatching { compressor.compress(parser.parse(limpio(xml(forma, miCallsign)))) }.getOrNull()
            if (b != null && b.size <= MAX_BYTES) return b to forma
            if (forma.puntos.size <= 3) return null
            forma = forma.copy(puntos = Formas.simplificar(f.puntos, tol, f.tipo == Formas.ZONA).let { s ->
                if (s.size >= forma.puntos.size) forma.puntos.filterIndexed { i, _ -> i % 2 == 0 || i == forma.puntos.size - 1 } else s
            })
            tol *= 1.5
        }
        return null
    }

    /** Borrado de una forma nuestra para ATAK. */
    fun paqueteBorrar(f: Formas.Forma): ByteArray? {
        val uid = uidDe(f)
        val x = """<?xml version="1.0" encoding="UTF-8"?><event version="2.0" uid="$uid" type="t-x-d-d" how="h-g-i-g-o" """ +
            """time="${hora(0)}" start="${hora(0)}" stale="${hora(20)}"><point lat="0" lon="0" hae="0" ce="9999999" le="9999999"/>""" +
            """<detail><link relation="p-p" uid="$uid" type="${if (f.tipo == Formas.RUTA) "b-m-r" else "u-d-p"}"/></detail></event>"""
        return runCatching { compressor.compress(parser.parse(x)) }.getOrNull()
    }

    private fun limpio(x: String) = CotMeshSanitizer.stripNonEssentialForMesh(CotMeshSanitizer.normalizeCotXml(x))
}
