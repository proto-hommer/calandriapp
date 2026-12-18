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
 * posición en los mapas públicos (por ahora meshmap.net, que junta lo que sube por MQTT y guarda
 * 24 h). Se baja con internet, se guarda en el teléfono y se ve sin señal.
 *
 * Lo que dejó de oírse queda guardado con la última vez que se oyó: así se ve como «apagado»
 * (gris) aunque meshmap.net ya lo haya sacado. Ojo: «apagado» es «no se oye hace X»; ningún mapa
 * sabe si el nodo está apagado de verdad.
 */
object Comunidad {
    private const val TAG = "Comunidad"
    private const val URL_MESHMAP = "https://meshmap.net/nodes.json"
    /** Argentina, con un margen. */
    private const val LAT_MIN = -56.0; private const val LAT_MAX = -21.0
    private const val LON_MIN = -74.5; private const val LON_MAX = -53.0
    /** Más viejo que esto se borra. */
    private const val OLVIDAR_S = 30L * 86_400
    const val CADA_S = 6L * 3600

    data class Nodo(
        val id: String, val corto: String, val largo: String, val placa: String, val rol: String,
        val lat: Double, val lon: Double, val visto: Long, val fuente: String,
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
            _nodos.value = (0 until a.length()).map { deJson(a.getJSONObject(it)) }.associateBy { it.id }
        }
    }

    /** Baja meshmap.net y mezcla con lo guardado. Devuelve null si salió bien, o el motivo. */
    suspend fun actualizar(ctx: Context): String? = withContext(Dispatchers.IO) {
        cargar(ctx)
        estado.value = "Bajando…"
        val nuevos = runCatching { bajarMeshmap() }.getOrElse {
            Log.w(TAG, "meshmap.net: ${it.message}")
            estado.value = "Sin conexión: quedan los guardados"
            return@withContext it.message ?: "error"
        }
        val ahora = System.currentTimeMillis() / 1000
        val mezcla = (_nodos.value + nuevos.associateBy { it.id }.mapValues { (id, n) ->
            // Si el guardado se oyó más tarde (no debería), queda el más nuevo.
            _nodos.value[id]?.takeIf { it.visto > n.visto } ?: n
        }).filterValues { ahora - it.visto < OLVIDAR_S }
        _nodos.value = mezcla
        val a = JSONArray(); mezcla.values.forEach { a.put(aJson(it)) }
        archivo(ctx).writeText(a.toString())
        prefs(ctx).edit().putLong("ultima", ahora).apply()
        estado.value = "${mezcla.size} nodos · ${nuevos.size} oídos en 24 h"
        TakServer.comunidad(mezcla.values)
        null
    }

    /** Si la capa está prendida y pasaron [CADA_S], actualiza. */
    suspend fun alDia(ctx: Context) {
        if (!mostrar(ctx)) return
        cargar(ctx)
        if (System.currentTimeMillis() / 1000 - ultima(ctx) > CADA_S) actualizar(ctx)
    }

    private fun bajarMeshmap(): List<Nodo> {
        val c = (URL(URL_MESHMAP).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000; readTimeout = 60_000
            setRequestProperty("User-Agent", "CalandriApp-Android/1.0")
        }
        val texto = c.inputStream.bufferedReader().use { it.readText() }
        return parsearMeshmap(texto)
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
        put("la", n.lat); put("lo", n.lon); put("v", n.visto); put("f", n.fuente)
    }

    private fun deJson(o: JSONObject) = Nodo(
        o.getString("id"), o.optString("c"), o.optString("l"), o.optString("p"), o.optString("r"),
        o.getDouble("la"), o.getDouble("lo"), o.getLong("v"), o.optString("f"),
    )
}
