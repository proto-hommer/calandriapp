package io.github.protohommer.meshpaper.whiplash

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToLong

/**
 * Beta Whiplash: rutas y zonas dibujadas con el dedo y compartidas con el grupo (como en ATAK).
 *
 * Viajan por el puerto privado de Calandria (323), en broadcast por el canal del grupo, en texto:
 *
 *   CALANDRIA/1;shp=<id hex>,<R|Z>,<color>,<vence s>,<lat·1e5>,<lon·1e5>,<Δlat>,<Δlon>,…;n=<nombre>
 *   CALANDRIA/1;shpdel=<id hex>
 *
 * Los Δ van en base 36 con signo (1e-5° ≈ 1 m). La forma se simplifica (Douglas-Peucker) hasta que
 * el paquete entra en [MAX_BYTES]: una ruta de varios km entra con 15-25 puntos.
 */
object Formas {
    const val MAX_BYTES = 200
    const val RUTA = 'R'
    const val ZONA = 'Z'

    /** Colores: cian, verde, amarillo, naranja, rojo, violeta. */
    val COLORES = intArrayOf(0xFF00E5FF.toInt(), 0xFF00E676.toInt(), 0xFFFFEB3B.toInt(), 0xFFFF9800.toInt(), 0xFFFF1744.toInt(), 0xFFD500F9.toInt())
    val NOMBRES_COLOR = listOf("Cian", "Verde", "Amarillo", "Naranja", "Rojo", "Violeta")

    data class Forma(
        val id: Int, val tipo: Char, val color: Int, val nombre: String, val from: Int,
        val puntos: List<Pair<Double, Double>>, val vence: Long, val creada: Long,
        /** Se mandó a la malla (las que quedaron «sólo acá» se borran sin avisar a nadie). */
        val enviada: Boolean = false,
        /** uid de ATAK (las que vinieron por TAK); vacío en las propias. */
        val takUid: String = "",
    ) {
        val argb: Int get() = COLORES[color.coerceIn(0, COLORES.size - 1)]
    }

    private val _lista = MutableStateFlow<Map<Int, Forma>>(emptyMap())
    val lista: StateFlow<Map<Int, Forma>> = _lista
    private var cargado = false

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("whiplash_formas", Context.MODE_PRIVATE)

    fun cargar(ctx: Context) {
        if (cargado) return
        cargado = true
        val s = prefs(ctx).getString("lista", null) ?: return
        runCatching {
            val a = JSONArray(s)
            val m = (0 until a.length()).mapNotNull { i -> deJson(a.getJSONObject(i)) }.associateBy { it.id }
            _lista.value = m
        }
        limpiarVencidas(ctx)
    }

    private fun guardar(ctx: Context) {
        val a = JSONArray()
        _lista.value.values.forEach { a.put(aJson(it)) }
        prefs(ctx).edit().putString("lista", a.toString()).apply()
    }

    fun limpiarVencidas(ctx: Context) {
        val now = System.currentTimeMillis() / 1000
        val antes = _lista.value.size
        _lista.update { m -> m.filterValues { it.vence == 0L || it.vence > now } }
        if (_lista.value.size != antes) guardar(ctx)
    }

    fun agregar(ctx: Context, f: Forma) {
        _lista.update { it + (f.id to f) }
        guardar(ctx)
    }

    /** Para las pruebas sin Android. */
    fun agregarSinGuardar(f: Forma) { _lista.update { it + (f.id to f) } }
    fun quitarSinGuardar(id: Int) { _lista.update { it - id } }

    fun quitar(ctx: Context, id: Int) {
        _lista.update { it - id }
        guardar(ctx)
    }

    fun nuevoId(): Int = (1..0x7FFFFFFF).random()

    // ---------- Mensajes por la malla ----------

    /** El texto a mandar; la forma puede quedar simplificada para entrar en un paquete. */
    fun texto(f: Forma): Pair<String, Forma> {
        var tol = 0.0
        var pts = f.puntos
        var ultima: Pair<String, Forma>? = null
        while (true) {
            val t = armar(f.copy(puntos = pts))
            if (t.toByteArray().size <= MAX_BYTES) return t to f.copy(puntos = pts)
            ultima = t to f.copy(puntos = pts)
            if (pts.size <= 2) break
            tol = if (tol == 0.0) 0.00002 else tol * 1.3
            pts = simplificar(f.puntos, tol, cerrada = f.tipo == ZONA)
            // Antes de quedar en una recta (pierde la forma), mejor muestrear parejo hasta que entre.
            if (pts.size < 6 && f.puntos.size >= 6) break
        }
        var n = minOf(f.puntos.size, 40)
        while (n >= 3) {
            val m = (0 until n).map { f.puntos[it * (f.puntos.size - 1) / (n - 1)] }
            val t = armar(f.copy(puntos = m))
            if (t.toByteArray().size <= MAX_BYTES) return t to f.copy(puntos = m)
            n--
        }
        return ultima!!
    }

    private fun armar(f: Forma): String {
        val sb = StringBuilder("CALANDRIA/1;shp=")
        sb.append(Integer.toHexString(f.id)).append(',').append(f.tipo).append(',').append(f.color).append(',').append(f.vence)
        var la = 0L; var lo = 0L
        f.puntos.forEachIndexed { i, (lat, lon) ->
            val a = (lat * 1e5).roundToLong(); val o = (lon * 1e5).roundToLong()
            if (i == 0) sb.append(',').append(a).append(',').append(o)
            else sb.append(',').append((a - la).toString(36)).append(',').append((o - lo).toString(36))
            la = a; lo = o
        }
        val nombre = f.nombre.replace(";", ",").take(30)
        sb.append(";n=").append(nombre)
        return sb.toString()
    }

    fun textoBorrar(id: Int) = "CALANDRIA/1;shpdel=" + Integer.toHexString(id)

    /** Si el paquete es de formas, lo procesa y devuelve true. */
    fun recibir(ctx: Context, from: Int, payload: ByteArray): Boolean {
        val s = runCatching { payload.toString(Charsets.UTF_8) }.getOrNull() ?: return false
        if (!s.startsWith("CALANDRIA/")) return false
        val partes = s.split(';')
        val del = partes.firstOrNull { it.startsWith("shpdel=") }
        if (del != null) {
            val id = del.substring(7).toLongOrNull(16)?.toInt() ?: return true
            val f = _lista.value[id]
            if (f != null && f.from == from) quitar(ctx, id)
            return true
        }
        if (partes.none { it.startsWith("shp=") }) return false
        decodificar(s, from, System.currentTimeMillis() / 1000)?.let { agregar(ctx, it) }
        return true
    }

    /** La forma de un texto «shp=», o null si viene mal. Pura: se puede probar sin Android. */
    fun decodificar(s: String, from: Int, ahora: Long): Forma? {
        val partes = s.split(';')
        val shp = partes.firstOrNull { it.startsWith("shp=") } ?: return null
        val nombre = partes.firstOrNull { it.startsWith("n=") }?.substring(2).orEmpty()
        val v = shp.substring(4).split(',')
        if (v.size < 8) return null
        val id = v[0].toLongOrNull(16)?.toInt() ?: return null
        val tipo = v[1].firstOrNull()?.takeIf { it == RUTA || it == ZONA } ?: return null
        val color = v[2].toIntOrNull()?.coerceIn(0, COLORES.size - 1) ?: 0
        val vence = v[3].toLongOrNull() ?: 0L
        val pts = ArrayList<Pair<Double, Double>>()
        var la = v[4].toLongOrNull() ?: return null
        var lo = v[5].toLongOrNull() ?: return null
        pts += la / 1e5 to lo / 1e5
        var i = 6
        while (i + 1 < v.size) {
            la += v[i].toLongOrNull(36) ?: return null
            lo += v[i + 1].toLongOrNull(36) ?: return null
            if (abs(la) > 9_000_000 || abs(lo) > 18_000_000) return null
            pts += la / 1e5 to lo / 1e5
            i += 2
        }
        if (pts.size < 2) return null
        return Forma(id, tipo, color, nombre.take(30), from, pts, vence, ahora, enviada = true)
    }

    // ---------- Geometría ----------

    private const val R = 6_371_000.0

    private fun xy(p: Pair<Double, Double>, lat0: Double): Pair<Double, Double> =
        Math.toRadians(p.second) * R * cos(Math.toRadians(lat0)) to Math.toRadians(p.first) * R

    fun largoM(pts: List<Pair<Double, Double>>, cerrada: Boolean): Double {
        if (pts.size < 2) return 0.0
        val lat0 = pts.map { it.first }.average()
        val q = pts.map { xy(it, lat0) }
        var d = 0.0
        for (i in 1 until q.size) d += Math.hypot(q[i].first - q[i - 1].first, q[i].second - q[i - 1].second)
        if (cerrada) d += Math.hypot(q.first().first - q.last().first, q.first().second - q.last().second)
        return d
    }

    fun areaM2(pts: List<Pair<Double, Double>>): Double {
        if (pts.size < 3) return 0.0
        val lat0 = pts.map { it.first }.average()
        val q = pts.map { xy(it, lat0) }
        var a = 0.0
        for (i in q.indices) {
            val j = (i + 1) % q.size
            a += q[i].first * q[j].second - q[j].first * q[i].second
        }
        return abs(a) / 2
    }

    fun areaTexto(m2: Double): String = when {
        m2 >= 1_000_000 -> "%.2f km²".format(m2 / 1_000_000)
        m2 >= 10_000 -> "%.1f ha".format(m2 / 10_000)
        else -> "%.0f m²".format(m2)
    }.replace('.', ',')

    /** Douglas-Peucker en grados (suficiente para tramos cortos). */
    fun simplificar(pts: List<Pair<Double, Double>>, tol: Double, cerrada: Boolean = false): List<Pair<Double, Double>> {
        if (pts.size <= 2) return pts
        val k = cos(Math.toRadians(pts[0].first))
        fun dist(p: Pair<Double, Double>, a: Pair<Double, Double>, b: Pair<Double, Double>): Double {
            val ax = a.second * k; val ay = a.first; val bx = b.second * k; val by = b.first
            val px = p.second * k; val py = p.first
            val dx = bx - ax; val dy = by - ay
            val l2 = dx * dx + dy * dy
            if (l2 == 0.0) return Math.hypot(px - ax, py - ay)
            val t = (((px - ax) * dx + (py - ay) * dy) / l2).coerceIn(0.0, 1.0)
            return Math.hypot(px - (ax + t * dx), py - (ay + t * dy))
        }
        val keep = BooleanArray(pts.size)
        keep[0] = true; keep[pts.size - 1] = true
        val pila = ArrayDeque<Pair<Int, Int>>().apply { add(0 to pts.size - 1) }
        while (pila.isNotEmpty()) {
            val (a, b) = pila.removeLast()
            var maxD = 0.0; var idx = -1
            for (i in a + 1 until b) {
                val d = dist(pts[i], pts[a], pts[b])
                if (d > maxD) { maxD = d; idx = i }
            }
            if (idx >= 0 && maxD > tol) { keep[idx] = true; pila.add(a to idx); pila.add(idx to b) }
        }
        val r = pts.filterIndexed { i, _ -> keep[i] }
        // Una zona necesita al menos 3 vértices.
        return if (cerrada && r.size < 3 && pts.size >= 3) listOf(pts[0], pts[pts.size / 2], pts.last()) else r
    }

    // ---------- JSON ----------

    private fun aJson(f: Forma) = JSONObject().apply {
        put("id", f.id); put("t", f.tipo.toString()); put("c", f.color); put("n", f.nombre); put("f", f.from)
        put("v", f.vence); put("cr", f.creada); put("e", f.enviada); put("tu", f.takUid)
        put("p", JSONArray().apply { f.puntos.forEach { put(it.first); put(it.second) } })
    }

    private fun deJson(o: JSONObject): Forma? = runCatching {
        val p = o.getJSONArray("p")
        val pts = (0 until p.length() / 2).map { p.getDouble(it * 2) to p.getDouble(it * 2 + 1) }
        Forma(o.getInt("id"), o.getString("t")[0], o.getInt("c"), o.getString("n"), o.getInt("f"), pts, o.getLong("v"), o.getLong("cr"), o.optBoolean("e", false), o.optString("tu", ""))
    }.getOrNull()
}
