package io.github.protohommer.meshpaper.whiplash

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.meshtastic.tak.CotMeshSanitizer
import org.meshtastic.tak.CotXmlBuilder
import org.meshtastic.tak.CotXmlParser
import org.meshtastic.tak.TakCompressor
import org.meshtastic.tak.TakPacketV2Data
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Beta Whiplash: Calandria hace de servidor TAK para ATAK en el mismo teléfono.
 *
 * ATAK se conecta a 127.0.0.1:[PUERTO] por TCP (en ATAK: Configuración → Red → Servidores TAK,
 * «127.0.0.1:8088:tcp»). Es el mismo esquema que usa la app oficial de Meshtastic (que usa 8087),
 * así un teléfono con un solo nodo alcanza: el nodo va con Calandria y ATAK ve la malla.
 *
 *  - De ATAK a la malla: lo que ATAK manda (chat, marcas, dibujos, rutas, emergencias, borrados y
 *    su posición, ésta como mucho cada [PLI_CADA_MS]) se comprime en TAKPacketV2 y sale por el
 *    puerto 78. También entra a Calandria, así se ve en los dos.
 *  - De la malla a ATAK: lo que llega por el puerto 78 se vuelve CoT y se le pasa a ATAK; además,
 *    la posición de los nodos de la malla (los del grupo y los demás) aparece en ATAK como
 *    unidades amigas, y lo que se dibuja en Calandria también.
 *
 * Sólo escucha en 127.0.0.1: nada de afuera del teléfono puede conectarse.
 */
object TakServer {
    private const val TAG = "TakServer"
    const val PUERTO = 8088
    private const val PLI_CADA_MS = 5 * 60_000L

    private val parser by lazy { CotXmlParser() }
    private val builder by lazy { CotXmlBuilder() }
    private val compressor by lazy { TakCompressor() }

    private val clientes = CopyOnWriteArrayList<Socket>()
    private var server: ServerSocket? = null
    private var job: Job? = null

    private val _conectados = MutableStateFlow(0)
    /** Cuántos ATAK hay conectados. */
    val conectados: StateFlow<Int> = _conectados

    /** Manda bytes TAK a la malla (lo pone el ViewModel). Devuelve null si salió. */
    @Volatile var aLaMalla: ((ByteArray) -> String?)? = null
    /** Lo que viene de ATAK también se muestra en Calandria (lo pone el ViewModel). */
    @Volatile var aCalandria: ((TakPacketV2Data) -> Unit)? = null
    /** Chat de ATAK: sale como mensaje de texto común al canal del grupo (lo ve cualquier app). */
    @Volatile var aTexto: ((String) -> String?)? = null
    /** Al conectarse un ATAK: le pasamos lo que ya sabemos (nodos, formas). Lo pone el ViewModel. */
    @Volatile var alConectar: (() -> Unit)? = null

    private var ultimoPli = 0L

    /** Respuesta al ping de ATAK; también sirve de «sigo acá» cada [LATIDO_MS]. */
    fun pong(): String {
        val ahora = System.currentTimeMillis()
        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<event version="2.0" uid="takPong" type="t-x-c-t-r" how="h-g-i-g-o" time="${hora(ahora)}" start="${hora(ahora)}" stale="${hora(ahora + 20_000)}">""" +
            """<point lat="0.0" lon="0.0" hae="0.0" ce="9999999.0" le="9999999.0"/><detail/></event>"""
    }

    private const val LATIDO_MS = 10_000L

    fun iniciar(scope: CoroutineScope) {
        if (job?.isActive == true) return
        scope.launch(Dispatchers.IO) {
            while (isActive) {
                kotlinx.coroutines.delay(LATIDO_MS)
                if (clientes.isNotEmpty()) escribir(pong())
            }
        }
        job = scope.launch(Dispatchers.IO) {
            try {
                val ss = ServerSocket(PUERTO, 4, InetAddress.getByName("127.0.0.1")).also { it.reuseAddress = true }
                server = ss
                Log.i(TAG, "escuchando en 127.0.0.1:$PUERTO")
                while (isActive) {
                    val s = ss.accept()
                    clientes += s
                    _conectados.value = clientes.size
                    runCatching { alConectar?.invoke() }
                    launch { atender(s) }
                }
            } catch (e: Exception) {
                Log.w(TAG, "servidor TAK: ${e.message}")
            }
        }
    }

    fun detener() {
        job?.cancel(); job = null
        runCatching { server?.close() }; server = null
        clientes.forEach { runCatching { it.close() } }; clientes.clear()
        _conectados.value = 0
    }

    private fun atender(s: Socket) {
        try {
            leerEventos(s.getInputStream()) { xml ->
                // ATAK corta si en 25 s no recibe nada: al ping (t-x-c-t) se le contesta en el acto.
                if (xml.contains("type=\"t-x-c-t\"")) escritor.execute { escribirA(s, pong().toByteArray(Charsets.UTF_8)) }
                else deAtak(xml)
            }
        } catch (e: Exception) {
            Log.i(TAG, "ATAK se desconectó: ${e.message}")
        } finally {
            clientes -= s
            _conectados.value = clientes.size
            runCatching { s.close() }
        }
    }

    /** Corta el flujo de ATAK en eventos `<event …>…</event>`. Público para probarlo. */
    fun leerEventos(input: InputStream, alEvento: (String) -> Unit) {
        val buf = StringBuilder()
        val bytes = ByteArray(8192)
        while (true) {
            val n = input.read(bytes)
            if (n < 0) return
            buf.append(String(bytes, 0, n, Charsets.UTF_8))
            while (true) {
                val fin = buf.indexOf("</event>")
                if (fin < 0) break
                val ini = buf.indexOf("<event").let { e ->
                    // Con el encabezado <?xml …?> si lo trae, si no desde <event.
                    val x = buf.lastIndexOf("<?xml", e).takeIf { it in 0..e } ?: e
                    x
                }
                val ev = if (ini in 0 until fin) buf.substring(ini, fin + 8) else null
                buf.delete(0, fin + 8)
                if (ev != null) alEvento(ev)
            }
            if (buf.length > 256_000) buf.setLength(0) // basura: se descarta
        }
    }

    /** Un evento de ATAK: decide si va a la malla. Devuelve el motivo si no salió. */
    fun deAtak(xml: String): String? {
        val tipo = Regex("""type="([^"]+)"""").find(xml)?.groupValues?.get(1) ?: return "sin tipo"
        // Lo que no le sirve a la malla: pings, acuses, cosas del servidor.
        if (tipo.startsWith("t-x-c") || tipo == "t-x-takp-v" || tipo.startsWith("t-x-m") || tipo == "b-t-f-d" || tipo == "b-t-f-r") return "no va"
        // Lo que nosotros le pasamos a ATAK vuelve a veces: no se reenvía.
        if (Regex("""uid="(MESH-|calandria-)""").containsMatchIn(xml)) return "eco"
        if (tipo.startsWith("a-f-G") && !tipo.startsWith("a-f-G-U-C-I")) {
            val ahora = System.currentTimeMillis()
            if (ahora - ultimoPli < PLI_CADA_MS) return "pli muy seguido"
            ultimoPli = ahora
        }
        val p = runCatching {
            parser.parse(CotMeshSanitizer.stripNonEssentialForMesh(CotMeshSanitizer.normalizeCotXml(xml)))
        }.getOrElse { return "no se pudo leer: ${it.message}" }
        // El chat de ATAK va como texto común: así lo leen también los de la app oficial y Calandria.
        val ch = p.payload as? TakPacketV2Data.Payload.Chat
        if (ch != null && ch.message.isNotBlank() && aTexto != null) return aTexto?.invoke(ch.message)
        val b = runCatching { compressor.compressWithRemarksFallback(p, Tak.MAX_BYTES) }.getOrNull() ?: return "no entra en un paquete"
        aCalandria?.invoke(p)
        return aLaMalla?.invoke(b) ?: null
    }

    // ---------- Hacia ATAK ----------

    /** Un solo hilo para escribir: en orden y nunca desde la pantalla (Android no deja usar la red ahí). */
    private val escritor = java.util.concurrent.Executors.newSingleThreadExecutor()

    private fun escribir(xml: String) {
        if (clientes.isEmpty()) return
        val b = xml.toByteArray(Charsets.UTF_8)
        escritor.execute { escribirYa(b) }
    }

    private fun escribirA(s: Socket, b: ByteArray) {
        runCatching { synchronized(s) { s.getOutputStream().apply { write(b); flush() } } }
            .onFailure { runCatching { s.close() }; clientes -= s; _conectados.value = clientes.size }
    }

    private fun escribirYa(b: ByteArray) {
        for (s in clientes) {
            runCatching { synchronized(s) { val o: OutputStream = s.getOutputStream(); o.write(b); o.flush() } }
                .onFailure { runCatching { s.close() }; clientes -= s; _conectados.value = clientes.size }
        }
    }

    /** Un paquete TAK que llegó de la malla. */
    fun desdeMalla(p: TakPacketV2Data) {
        if (clientes.isEmpty()) return
        runCatching { escribir(builder.build(p)) }.onFailure { Log.w(TAG, "CoT: ${it.message}") }
    }

    /** CoT ya armado (las formas de Calandria). */
    fun cot(xml: String) = escribir(xml)

    private fun hora(ms: Long) =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(ms))

    /** Un mensaje de la malla en el chat de ATAK («Todas las salas de chat»). */
    fun chat(deId: String, deNombre: String, texto: String, lat: Double?, lon: Double?) {
        if (clientes.isEmpty()) return
        val ahora = System.currentTimeMillis()
        fun e(x: String) = x.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
        val uidDe = "MESH-$deId"
        val sala = "All Chat Rooms"
        val mid = java.util.UUID.randomUUID().toString().take(8)
        val la = lat ?: 0.0; val lo = lon ?: 0.0
        val xml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<event version="2.0" uid="GeoChat.$uidDe.$sala.$mid" type="b-t-f" time="${hora(ahora)}" start="${hora(ahora)}" stale="${hora(ahora + 86_400_000L)}" how="h-g-i-g-o">""" +
            """<point lat="${"%.6f".format(Locale.US, la)}" lon="${"%.6f".format(Locale.US, lo)}" hae="9999999.0" ce="9999999.0" le="9999999.0"/>""" +
            """<detail><__chat parent="RootContactGroup" groupOwner="false" messageId="$mid" chatroom="$sala" id="$sala" senderCallsign="${e(deNombre)}">""" +
            """<chatgrp uid0="$uidDe" uid1="$sala" id="$sala"/></__chat><link uid="$uidDe" type="a-f-G-U-C" relation="p-p"/>""" +
            """<remarks source="BAO.F.ATAK.$uidDe" to="$sala" time="${hora(ahora)}">${e(texto)}</remarks></detail></event>"""
        escribir(xml)
    }

    /** Nodos de la capa «Comunidad» en ATAK, como neutrales (no son del grupo). */
    fun comunidad(nodos: Collection<Comunidad.Nodo>) {
        if (clientes.isEmpty()) return
        val ahora = System.currentTimeMillis()
        for (n in nodos) {
            val nombre = (n.corto.ifEmpty { n.id }).replace("&", "&amp;").replace("<", "&lt;").replace("\"", "&quot;")
            val visto = n.visto * 1000
            // Se ve hasta 1 día después de la última vez que se oyó (como el gris de Calandria).
            val stale = maxOf(ahora + 3_600_000L, visto + 86_400_000L)
            escribir(
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
                    """<event version="2.0" uid="MESH-COM-${n.id}" type="a-n-G" time="${hora(ahora)}" start="${hora(ahora)}" stale="${hora(stale)}" how="h-e">""" +
                    """<point lat="${"%.6f".format(Locale.US, n.lat)}" lon="${"%.6f".format(Locale.US, n.lon)}" hae="9999999.0" ce="9999999.0" le="9999999.0"/>""" +
                    """<detail><contact callsign="$nombre"/><remarks>${n.id} · ${n.rol} ${n.placa} · comunidad (${n.fuente})</remarks></detail></event>"""
            )
        }
    }

    /**
     * Un nodo de la malla, como unidad amiga en ATAK. Los del grupo en verde (equipo «Green»),
     * los demás en gris. uid MESH-<id> para que no se mezcle con los de ATAK.
     */
    fun nodo(id: String, nombre: String, lat: Double, lon: Double, delGrupo: Boolean, bateria: Int?) {
        if (clientes.isEmpty()) return
        val ahora = System.currentTimeMillis()
        val esc = nombre.replace("&", "&amp;").replace("<", "&lt;").replace("\"", "&quot;")
        val bat = bateria?.let { """<status battery="$it"/>""" }.orEmpty()
        val xml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<event version="2.0" uid="MESH-$id" type="a-f-G-U-C" time="${hora(ahora)}" start="${hora(ahora)}" stale="${hora(ahora + 30 * 60_000L)}" how="m-g">""" +
            """<point lat="${"%.6f".format(Locale.US, lat)}" lon="${"%.6f".format(Locale.US, lon)}" hae="9999999.0" ce="50.0" le="9999999.0"/>""" +
            """<detail><contact callsign="$esc"/><__group name="${if (delGrupo) "Green" else "White"}" role="Team Member"/>$bat""" +
            """<takv device="Meshtastic" platform="Calandria" os="Android" version="1"/><remarks>$id · por la malla (Calandria)</remarks></detail></event>"""
        escribir(xml)
    }
}
