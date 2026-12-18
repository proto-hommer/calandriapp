package io.github.protohommer.meshpaper.whiplash

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Beta Whiplash: capa «Comunidad» con los nodos de Meshtastic de Argentina que publican su
 * posición en los mapas públicos. Fuentes:
 *  - meshmap.net: lo que sube por MQTT, guarda 24 h.
 *  - mapa-mesh (Mar, MeshArg): LoRa puro, desde su receptor en AMBA. Con permiso de Mar
 *    (18-dic-2026), consultado como mucho cada 6 h.
 * Se baja con internet, se guarda en el teléfono y se ve sin señal.
 *
 * Retención: [OLVIDAR_S] = 72 h, la misma política de mapa-mesh (alguien puede mandar mal su GPS:
 * no se guarda más de lo necesario). En ese lapso, lo que dejó de oírse se ve gris («apagado»).
 * Ojo: «apagado» es «no se oye hace X»; ningún mapa sabe si el nodo está apagado de verdad.
 */
object Comunidad {
    private const val TAG = "Comunidad"
    private const val URL_MESHMAP = "https://meshmap.net/nodes.json"
    private const val URL_MAPAMESH = "https://mapa-mesh.hopto.org/api/nodes"

    /**
     * Otros mapas de LoRa puro de la lista de MeshArg. Se usan SÓLO con permiso de su dueño:
     * [habilitada] = false hasta que lo dé (pedido el 18-dic-2026).
     */
    data class Fuente(val nombre: String, val url: String, val formato: String, val habilitada: Boolean)
    val OTRAS = listOf(
        Fuente("sharemymesh", "https://mapa.sharemymesh.com/api/nodes", "mapamesh", false),
        Fuente("Nemexis", "https://meshseer.nemexix.com/api/nodes/roster", "meshseer", false),
        Fuente("Fernando", "https://mesh.fermunoz.com.ar/api/nodes", "meshmonitor", false),
    )
    /** Argentina, con un margen. */
    private const val LAT_MIN = -56.0; private const val LAT_MAX = -21.0
    private const val LON_MIN = -74.5; private const val LON_MAX = -53.0
    /** Más viejo que esto se borra (política de retención de mapa-mesh: 72 h). */
    const val OLVIDAR_S = 72L * 3600
    const val CADA_S = 6L * 3600

    data class Nodo(
        val id: String, val corto: String, val largo: String, val placa: String, val rol: String,
        val lat: Double, val lon: Double, val visto: Long, val fuente: String,
        /** Lo que suma cada fuente (p. ej. «3 saltos · SNR 10 dB» de mapa-mesh). */
        val extra: String = "",
    )

    private val _nodos = MutableStateFlow<Map<String, Nodo>>(emptyMap())
    val nodos: StateFlow<Map<String, Nodo>> = _nodos
    val estado = MutableStateFlow<String?>(null)
    private var cargado = false

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("whiplash_comunidad", Context.MODE_PRIVATE)
    private fun archivo(ctx: Context) = File(ctx.filesDir, "comunidad.json")

    fun mostrar(ctx: Context) = prefs(ctx).getBoolean("mostrar", false)
    fun setMostrar(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("mostrar", on).apply()
    fun ultima(ctx: Context) = prefs(ctx).getLong("ultima", 0L)

    fun cargar(ctx: Context) {
        if (cargado) return
        cargado = true
        runCatching {
            val a = JSONArray(archivo(ctx).readText())
            val ahora = System.currentTimeMillis() / 1000
            _nodos.value = (0 until a.length()).map { deJson(a.getJSONObject(it)) }
                .filter { ahora - it.visto < OLVIDAR_S }.associateBy { it.id }
        }
    }

    /** Baja meshmap.net y mezcla con lo guardado. Devuelve null si salió bien, o el motivo. */
    suspend fun actualizar(ctx: Context): String? = withContext(Dispatchers.IO) {
        cargar(ctx)
        estado.value = "Bajando…"
        val deMeshmap = runCatching { parsearMeshmap(bajar(URL_MESHMAP)) }
            .onFailure { Log.w(TAG, "meshmap.net: ${it.message}") }.getOrNull()
        val deMapaMesh = runCatching { parsearMapaMesh(bajar(URL_MAPAMESH)) }
            .onFailure { Log.w(TAG, "mapa-mesh: ${it.message}") }.getOrNull()
        if (deMeshmap == null && deMapaMesh == null) {
            estado.value = "Sin conexión: quedan los guardados"
            return@withContext "sin conexión"
        }
        val deOtras = OTRAS.filter { it.habilitada }.flatMap { f ->
            runCatching {
                val t = bajar(f.url)
                when (f.formato) {
                    "mapamesh" -> parsearMapaMesh(t).map { it.copy(fuente = f.nombre) }
                    "meshseer" -> parsearMeshseer(t, f.nombre)
                    else -> parsearMeshMonitor(t, f.nombre)
                }
            }.onFailure { Log.w(TAG, "${f.nombre}: ${it.message}") }.getOrDefault(emptyList())
        }
        val nuevos = unir(deMeshmap.orEmpty() + deMapaMesh.orEmpty() + deOtras)
        val ahora = System.currentTimeMillis() / 1000
        val mezcla = (_nodos.value + nuevos.associateBy { it.id }.mapValues { (id, n) ->
            // Si el guardado se oyó más tarde (no debería), queda el más nuevo.
            _nodos.value[id]?.takeIf { it.visto > n.visto } ?: n
        }).filterValues { ahora - it.visto < OLVIDAR_S }
        _nodos.value = mezcla
        val a = JSONArray(); mezcla.values.forEach { a.put(aJson(it)) }
        archivo(ctx).writeText(a.toString())
        prefs(ctx).edit().putLong("ultima", ahora).apply()
        estado.value = "${mezcla.size} nodos · meshmap.net ${deMeshmap?.size ?: "sin datos"} · mapa-mesh ${deMapaMesh?.size ?: "sin datos"}"
        TakServer.comunidad(mezcla.values)
        null
    }

    /** Si la capa está prendida y pasaron [CADA_S], actualiza. */
    suspend fun alDia(ctx: Context) {
        if (!mostrar(ctx)) return
        cargar(ctx)
        if (System.currentTimeMillis() / 1000 - ultima(ctx) > CADA_S) actualizar(ctx)
    }

    private fun bajar(url: String): String {
        val c = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000; readTimeout = 60_000
            setRequestProperty("User-Agent", "CalandriApp-Android/1.0")
        }
        return c.inputStream.bufferedReader().use { it.readText() }
    }

    /** El mismo nodo visto por varias fuentes: queda el oído más tarde, con las fuentes juntas. */
    fun unir(l: List<Nodo>): List<Nodo> = l.groupBy { it.id }.map { (_, vs) ->
        val m = vs.maxBy { it.visto }
        m.copy(
            fuente = vs.map { it.fuente }.distinct().joinToString(" + "),
            extra = vs.map { it.extra }.filter { it.isNotEmpty() }.distinct().joinToString(" · "),
            corto = m.corto.ifEmpty { vs.firstNotNullOfOrNull { it.corto.ifEmpty { null } }.orEmpty() },
            largo = m.largo.ifEmpty { vs.firstNotNullOfOrNull { it.largo.ifEmpty { null } }.orEmpty() },
            placa = m.placa.ifEmpty { vs.firstNotNullOfOrNull { it.placa.ifEmpty { null } }.orEmpty() },
        )
    }

    /** meshseer (Nemexis): `[{node_id, short_name, long_name, hardware_model, role, last_heard_at ISO, latitude, longitude, hops_away, is_mqtt…}]`. */
    fun parsearMeshseer(texto: String, fuente: String): List<Nodo> {
        val a = JSONArray(texto)
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
        val r = ArrayList<Nodo>()
        for (i in 0 until a.length()) {
            val n = a.optJSONObject(i) ?: continue
            if (n.isNull("latitude") || n.isNull("longitude")) continue
            val lat = n.optDouble("latitude"); val lon = n.optDouble("longitude")
            if (lat.isNaN() || lon.isNaN() || lat !in LAT_MIN..LAT_MAX || lon !in LON_MIN..LON_MAX) continue
            val visto = runCatching { fmt.parse(n.optString("last_heard_at").take(19))!!.time / 1000 }.getOrDefault(0L)
            val extra = buildList {
                if (!n.isNull("hops_away")) add("${n.optInt("hops_away")} saltos")
                if (n.optBoolean("is_mqtt")) add("por MQTT")
            }.joinToString(" · ")
            r += Nodo(n.optString("node_id"), n.optString("short_name"), n.optString("long_name"), n.optString("hardware_model"),
                n.optString("role"), lat, lon, visto, fuente, extra)
        }
        return r
    }

    /** MeshMonitor (Fernando): `[{nodeNum, user{id, shortName, longName}, position{latitude, longitude}, lastHeard, hideFromMap…}]`. */
    fun parsearMeshMonitor(texto: String, fuente: String): List<Nodo> {
        val a = JSONArray(texto)
        val r = ArrayList<Nodo>()
        for (i in 0 until a.length()) {
            val n = a.optJSONObject(i) ?: continue
            // Lo que el dueño del mapa marcó como oculto o privado no se toma.
            if (n.optBoolean("hideFromMap") || n.optBoolean("isIgnored") || n.optBoolean("positionOverrideIsPrivate")) continue
            val pos = n.optJSONObject("position") ?: continue
            val lat = pos.optDouble("latitude"); val lon = pos.optDouble("longitude")
            if (lat.isNaN() || lon.isNaN() || lat !in LAT_MIN..LAT_MAX || lon !in LON_MIN..LON_MAX) continue
            val u = n.optJSONObject("user")
            val id = u?.optString("id")?.ifEmpty { null } ?: "!%08x".format(n.optLong("nodeNum"))
            r += Nodo(id, u?.optString("shortName").orEmpty(), u?.optString("longName").orEmpty(), "", "",
                lat, lon, n.optLong("lastHeard"), fuente, if (n.optBoolean("viaMqtt")) "por MQTT" else "")
        }
        return r
    }

    /** mapa-mesh (LoRa puro): `{"nodes":[{node_id, short_name, long_name, role, lat, lon, last_seen, hops, snr…}]}`. */
    fun parsearMapaMesh(texto: String): List<Nodo> {
        val a = JSONObject(texto).optJSONArray("nodes") ?: return emptyList()
        val r = ArrayList<Nodo>()
        for (i in 0 until a.length()) {
            val n = a.optJSONObject(i) ?: continue
            if (n.isNull("lat") || n.isNull("lon")) continue
            val lat = n.optDouble("lat"); val lon = n.optDouble("lon")
            if (lat.isNaN() || lon.isNaN() || lat !in LAT_MIN..LAT_MAX || lon !in LON_MIN..LON_MAX) continue
            val extra = buildList {
                if (!n.isNull("hops")) add("${n.optInt("hops")} saltos")
                if (!n.isNull("snr")) add("SNR ${n.optDouble("snr").toInt()} dB")
            }.joinToString(" · ")
            r += Nodo(
                n.optString("node_id"), n.optString("short_name"), n.optString("long_name"), "",
                n.optString("role"), lat, lon, n.optDouble("last_seen", 0.0).toLong(), "mapa-mesh", extra,
            )
        }
        return r
    }

    /** Pura: se prueba con un JSON de ejemplo. */
    fun parsearMeshmap(texto: String): List<Nodo> {
        val o = JSONObject(texto)
        val r = ArrayList<Nodo>()
        for (k in o.keys()) {
            val n = o.optJSONObject(k) ?: continue
            if (!n.has("latitude") || !n.has("longitude")) continue
            val lat = n.optLong("latitude") / 1e7
            val lon = n.optLong("longitude") / 1e7
            if (lat !in LAT_MIN..LAT_MAX || lon !in LON_MIN..LON_MAX) continue
            var visto = 0L
            n.optJSONObject("seenBy")?.let { s -> for (t in s.keys()) visto = maxOf(visto, s.optLong(t)) }
            val id = k.toLongOrNull()?.let { "!%08x".format(it) } ?: k
            r += Nodo(
                id, n.optString("shortName"), n.optString("longName"), n.optString("hwModel"),
                n.optString("role"), lat, lon, visto, "meshmap.net",
            )
        }
        return r
    }

    /** 0 = oído en la última hora, 1 = en el día, 2 = hace más («apagado»). */
    fun frescura(n: Nodo, ahora: Long): Int = when {
        ahora - n.visto < 3600 -> 0
        ahora - n.visto < 86_400 -> 1
        else -> 2
    }

    private fun aJson(n: Nodo) = JSONObject().apply {
        put("id", n.id); put("c", n.corto); put("l", n.largo); put("p", n.placa); put("r", n.rol)
        put("la", n.lat); put("lo", n.lon); put("v", n.visto); put("f", n.fuente); put("x", n.extra)
    }

    private fun deJson(o: JSONObject) = Nodo(
        o.getString("id"), o.optString("c"), o.optString("l"), o.optString("p"), o.optString("r"),
        o.getDouble("la"), o.getDouble("lo"), o.getLong("v"), o.optString("f"), o.optString("x"),
    )
}
