package io.github.protohommer.meshpaper.whiplash

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import io.github.protohommer.meshpaper.Notifier
import io.github.protohommer.meshpaper.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Focos de calor de NASA FIRMS (satélites VIIRS), últimas 24 h, alrededor de una posición.
 * Archivos públicos por continente: no hace falta clave ni cuenta. Se guardan en el teléfono, así
 * que se siguen viendo sin señal. FIRMS detecta CALOR (incendios, quemas, industrias), con unas
 * horas de atraso: es alerta temprana, no tiempo real.
 */
data class Foco(
    val lat: Double, val lon: Double,
    val conf: String,      // "alta" | "normal" | "baja"
    val frp: Double,       // potencia radiada (MW)
    val hora: Long,        // epoch s (UTC) de la pasada
    val sat: String,
) {
    val id get() = "%.4f,%.4f,%d".format(Locale.US, lat, lon, hora)
}

object Focos {
    private const val TAG = "Focos"
    const val CH_FOCOS = "focos"
    private val FUENTES = listOf(
        "noaa-20-viirs-c2/csv/J1_VIIRS_C2_South_America_24h.csv" to "NOAA-20",
        "noaa-21-viirs-c2/csv/J2_VIIRS_C2_South_America_24h.csv" to "NOAA-21",
        "suomi-npp-viirs-c2/csv/SUOMI_VIIRS_C2_South_America_24h.csv" to "Suomi NPP",
    )
    private const val BASE = "https://firms.modaps.eosdis.nasa.gov/data/active_fire/"

    private val _lista = MutableStateFlow<List<Foco>>(emptyList())
    val lista: StateFlow<List<Foco>> = _lista
    private val _estado = MutableStateFlow("")
    val estado: StateFlow<String> = _estado

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("focos", Context.MODE_PRIVATE)
    fun mostrar(ctx: Context) = prefs(ctx).getBoolean("mostrar", true)
    fun setMostrar(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("mostrar", on).apply()
    fun radioKm(ctx: Context) = prefs(ctx).getInt("radio", 150)
    fun setRadioKm(ctx: Context, km: Int) = prefs(ctx).edit().putInt("radio", km).apply()
    fun avisoKm(ctx: Context) = prefs(ctx).getInt("aviso", 30)
    fun setAvisoKm(ctx: Context, km: Int) = prefs(ctx).edit().putInt("aviso", km).apply()
    fun ultima(ctx: Context) = prefs(ctx).getLong("ultima", 0)

    private fun cache(ctx: Context) = File(ctx.filesDir, "focos.json")

    fun cargar(ctx: Context) {
        if (_lista.value.isNotEmpty()) return
        try {
            val a = JSONArray(cache(ctx).readText())
            _lista.value = (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                Foco(o.getDouble("lat"), o.getDouble("lon"), o.getString("conf"), o.getDouble("frp"), o.getLong("hora"), o.getString("sat"))
            }
            if (ultima(ctx) > 0) _estado.value = "Última actualización: ${horaTxt(ultima(ctx) / 1000)}"
        } catch (_: Exception) {}
    }

    fun createChannels(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        ctx.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(CH_FOCOS, "Focos de incendio cerca", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Foco de calor detectado por satélite cerca de tu posición"
            }
        )
    }

    /** Dónde buscar: el GPS que ya usa la app, o la última ubicación conocida del teléfono (sin nodo conectado). */
    @android.annotation.SuppressLint("MissingPermission")
    fun posicion(ctx: Context, fix: android.location.Location?): Pair<Double, Double>? {
        fix?.let { return it.latitude to it.longitude }
        val ok = androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.ACCESS_COARSE_LOCATION) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!ok) return null
        val lm = ctx.getSystemService(android.location.LocationManager::class.java) ?: return null
        return runCatching {
            lm.getProviders(true).mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time }
        }.getOrNull()?.let { it.latitude to it.longitude }
    }

    fun distKm(a: Double, b: Double, c: Double, d: Double): Double {
        val r = 6371.0
        val la1 = Math.toRadians(a); val la2 = Math.toRadians(c)
        val dla = la2 - la1; val dlo = Math.toRadians(d - b)
        val h = sin(dla / 2) * sin(dla / 2) + cos(la1) * cos(la2) * sin(dlo / 2) * sin(dlo / 2)
        return 2 * r * asin(sqrt(h))
    }

    fun rumbo(a: Double, b: Double, c: Double, d: Double): String {
        val y = sin(Math.toRadians(d - b)) * cos(Math.toRadians(c))
        val x = cos(Math.toRadians(a)) * sin(Math.toRadians(c)) - sin(Math.toRadians(a)) * cos(Math.toRadians(c)) * cos(Math.toRadians(d - b))
        val g = (Math.toDegrees(atan2(y, x)) + 360) % 360
        return listOf("N", "NE", "E", "SE", "S", "SO", "O", "NO")[((g + 22.5) / 45).toInt() % 8]
    }

    fun horaTxt(epoch: Long): String = SimpleDateFormat("dd/MM HH:mm", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("America/Argentina/Buenos_Aires")
    }.format(java.util.Date(epoch * 1000))

    /** Baja los focos alrededor de (lat, lon). Devuelve null si salió bien o el error. */
    suspend fun actualizar(ctx: Context, lat: Double, lon: Double): String? = withContext(Dispatchers.IO) {
        _estado.value = "Bajando focos…"
        val radio = radioKm(ctx)
        val fmt = SimpleDateFormat("yyyy-MM-ddHHmm", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val nuevos = mutableListOf<Foco>()
        var ok = 0
        var error: String? = null
        for ((ruta, sat) in FUENTES) {
            try {
                val c = (URL(BASE + ruta).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20_000; readTimeout = 60_000
                    setRequestProperty("User-Agent", "Calandria-beta")
                }
                if (c.responseCode != 200) { error = "HTTP ${c.responseCode}"; continue }
                c.inputStream.bufferedReader().useLines { lineas ->
                    var m: Map<String, Int>? = null
                    for (l in lineas) {
                        val p = l.split(',')
                        if (m == null) { m = p.withIndex().associate { it.value.trim() to it.index }; continue }
                        val la = p.getOrNull(0)?.toDoubleOrNull() ?: continue
                        val lo = p.getOrNull(1)?.toDoubleOrNull() ?: continue
                        if (kotlin.math.abs(la - lat) > radio / 100.0 || kotlin.math.abs(lo - lon) > radio / 80.0) continue
                        if (distKm(lat, lon, la, lo) > radio) continue
                        val conf = when (p.getOrNull(m["confidence"] ?: -1)?.trim()?.lowercase()) {
                            "h", "high" -> "alta"; "l", "low" -> "baja"; else -> "normal"
                        }
                        val t = runCatching {
                            fmt.parse(p[m["acq_date"]!!] + p[m["acq_time"]!!].padStart(4, '0'))!!.time / 1000
                        }.getOrDefault(0L)
                        nuevos += Foco(la, lo, conf, p.getOrNull(m["frp"] ?: -1)?.toDoubleOrNull() ?: 0.0, t, sat)
                    }
                }
                ok++
            } catch (e: Exception) {
                error = e.javaClass.simpleName
                Log.w(TAG, ruta, e)
            }
        }
        if (ok == 0) {
            _estado.value = "No se pudo actualizar ($error). Se muestran los guardados."
            return@withContext error ?: "sin datos"
        }
        val lista = nuevos.distinctBy { it.id }.sortedByDescending { it.hora }
        _lista.value = lista
        cache(ctx).writeText(JSONArray(lista.map {
            JSONObject().put("lat", it.lat).put("lon", it.lon).put("conf", it.conf).put("frp", it.frp).put("hora", it.hora).put("sat", it.sat)
        }).toString())
        prefs(ctx).edit().putLong("ultima", System.currentTimeMillis()).apply()
        _estado.value = "${lista.size} focos a menos de $radio km · ${horaTxt(System.currentTimeMillis() / 1000)}"
        avisar(ctx, lista, lat, lon)
        null
    }

    /** Aviso de foco cerca (sin repetir el mismo foco). Los de confianza baja no avisan. */
    private fun avisar(ctx: Context, lista: List<Foco>, lat: Double, lon: Double) {
        val km = avisoKm(ctx)
        if (km <= 0 || !Notifier.canPost(ctx)) return
        val p = prefs(ctx)
        val avisados = p.getStringSet("avisados", emptySet())!!.toMutableSet()
        val cerca = lista.filter { it.conf != "baja" && it.id !in avisados && distKm(lat, lon, it.lat, it.lon) <= km }
        if (cerca.isEmpty()) return
        val f = cerca.minBy { distKm(lat, lon, it.lat, it.lon) }
        val d = distKm(lat, lon, f.lat, f.lon)
        val txt = "A %.0f km al %s · confianza %s · %s (%s)".format(Locale.US, d, rumbo(lat, lon, f.lat, f.lon), f.conf, horaTxt(f.hora), f.sat) +
            if (cerca.size > 1) " · y ${cerca.size - 1} más" else ""
        val n = NotificationCompat.Builder(ctx, CH_FOCOS)
            .setSmallIcon(R.drawable.ic_stat_mensaje)
            .setContentTitle("🔥 Foco de calor cerca")
            .setContentText(txt)
            .setStyle(NotificationCompat.BigTextStyle().bigText("$txt\nDetectado por satélite: puede ser un incendio o una quema. Verificá antes de alarmar."))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(Notifier.openApp(ctx))
            .setAutoCancel(true)
            .build()
        try { NotificationManagerCompat.from(ctx).notify(90_100, n) } catch (_: SecurityException) {}
        avisados += cerca.map { it.id }
        p.edit().putStringSet("avisados", avisados.toList().takeLast(300).toSet()).apply()
    }
}
