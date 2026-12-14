package io.github.protohommer.meshpaper.mesh

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Nodos Calandria (firmware propio, repo proto-hommer/calandria-mk1-epaper).
 *
 * La tabla oficial de placas no tiene la nuestra (el nodo dice PRIVATE_HW), así que el firmware se
 * anuncia en un puerto privado (CalandriaBeacon.h): PRIVATE_APP + 67 = 323, por el canal primario,
 * en broadcast, a los 5 min de arrancar y cada 6 h. Texto UTF-8 separado por ';':
 *
 *   CALANDRIA/1;model=Calandria MK1 epaper;fw=2.8.3.de48e4f;env=calandria-mk1-epaper
 *
 * Un pedido en ese puerto con want_response se contesta directo (como mucho uno por minuto).
 * fw = APP_VERSION del firmware: "mayor.menor.build.<hash corto de git>".
 */
object Calandria {
    const val PORT = 323

    /**
     * [ver] = versión propia del Calandria ("0.6.0"), desde la 0.6.0; vacía en firmwares anteriores.
     * [fw] = la de Meshtastic sobre la que está hecho, con el commit ("2.8.3.edc1ef7").
     */
    data class Info(val model: String, val fw: String, val env: String, val seen: Long, val ver: String = "") {
        /** El hash de git del build ("de48e4f"), si el fw lo trae. */
        val commit: String? get() = fw.split('.').getOrNull(3)?.takeIf { h -> h.length >= 7 && h.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' } }
        /** "2.8.3" */
        val base: String get() = fw.split('.').take(3).joinToString(".")
    }

    fun parse(payload: ByteArray, now: Long): Info? {
        val s = runCatching { payload.toString(Charsets.UTF_8) }.getOrNull() ?: return null
        val parts = s.split(';')
        if (parts.isEmpty() || !parts[0].startsWith("CALANDRIA/")) return null
        val kv = parts.drop(1).mapNotNull { p -> p.indexOf('=').takeIf { it > 0 }?.let { p.substring(0, it) to p.substring(it + 1) } }.toMap()
        val model = kv["model"]?.takeIf { it.isNotBlank() } ?: return null
        val ver = kv["ver"].orEmpty().take(20).takeIf { v -> v.all { it.isDigit() || it == '.' } }.orEmpty()
        return Info(model.take(40), kv["fw"].orEmpty().take(40), kv["env"].orEmpty().take(40), now, ver)
    }

    // ---------- Antena compartida con el grupo ----------
    //
    // Cada uno carga la antena de SU nodo y la app (o Calandria Base) se la manda al grupo, por el
    // mismo puerto, en broadcast por el primario (el canal privado del grupo):
    //
    //   CALANDRIA/1;ant=<dBi>,<altura m>,<cable dB>,<potencia dBm>,<1 = altura del GPS>
    //
    // Es de quien lo manda (from). El firmware y las apps viejas lo ignoran (no trae model=/latest=).

    fun antennaText(a: Antenna): String =
        "CALANDRIA/1;ant=" + listOf(num(a.gainDbi), num(a.heightM), num(a.cableDb), a.txDbm.toString(), if (a.gpsHeight) "1" else "0").joinToString(",")

    /** La antena de un "ant=", o null si no es eso o trae valores imposibles. */
    fun parseAntenna(payload: ByteArray): Antenna? {
        val s = runCatching { payload.toString(Charsets.UTF_8) }.getOrNull() ?: return null
        val parts = s.split(';')
        if (parts.isEmpty() || !parts[0].startsWith("CALANDRIA/")) return null
        val v = parts.drop(1).firstOrNull { it.startsWith("ant=") }?.substring(4)?.split(',') ?: return null
        if (v.size < 4) return null
        val gain = v[0].toDoubleOrNull()?.takeIf { it in -10.0..30.0 } ?: return null
        val height = v[1].toDoubleOrNull()?.takeIf { it in 0.0..500.0 } ?: return null
        val cable = v[2].toDoubleOrNull()?.takeIf { it in 0.0..30.0 } ?: return null
        val tx = v[3].toIntOrNull()?.takeIf { it in 1..30 } ?: return null
        return Antenna(gain, height, cable, tx, gpsHeight = v.getOrNull(4) == "1")
    }

    private fun num(d: Double): String =
        if (d == Math.rint(d)) d.toLong().toString() else String.format(java.util.Locale.ROOT, "%.1f", d)

    fun encode(i: Info) =listOf(i.model, i.fw, i.env, i.seen.toString(), i.ver).joinToString("\u001f")
    fun decode(s: String): Info? = s.split('\u001f').takeIf { it.size == 4 || it.size == 5 }
        ?.let { Info(it[0], it[1], it[2], it[3].toLongOrNull() ?: 0, it.getOrElse(4) { "" }) }

    /**
     * Nombre corto de un release: "calandria-0.6.0" → "0.6.0", "calandria-mk2-0.1.0" → "0.1.0";
     * los viejos "v2.8.3-ws154.5" → "ws154.5".
     */
    fun shortTag(tag: String): String =
        TAG_RE.matchEntire(tag)?.groupValues?.get(1) ?: tag.substringAfterLast('-')

    private val TAG_RE = Regex("calandria-(?:mk[0-9]+-)?(.+)")

    /** Cada modelo publica en su repo: el MK1 en calandria-mk1-epaper, el MK2 en calandria-mk2. */
    const val REPO_MK1 = "proto-hommer/calandria-mk1-epaper"
    const val REPO_MK2 = "proto-hommer/calandria-mk2"
    private val REPOS = listOf(REPO_MK1, REPO_MK2)

    /** El repo de ese modelo; null si todavía no tiene versiones publicadas (el MK3): no se compara con otro. */
    fun repoOf(i: Info): String? = when {
        i.env.startsWith("calandria-mk2") -> REPO_MK2
        i.env.startsWith("calandria-mk") && !i.env.startsWith("calandria-mk1") -> null
        i.model.contains("MK3", ignoreCase = true) -> null
        else -> REPO_MK1
    }

    /** El último release del repo de ese nodo, si ya se consultó. */
    fun latestFor(i: Info, all: Map<String, Release>): Release? = repoOf(i)?.let { all[it] }

    // ---------- Última versión publicada del firmware ----------

    data class Release(val tag: String, val commit: String, val url: String)

    private val _latest = MutableStateFlow<Map<String, Release>>(emptyMap())
    /** La última versión publicada en GitHub de cada repo (ver [latestFor]), las que ya se consultaron. */
    val latest: StateFlow<Map<String, Release>> = _latest
    /** Cuándo se consultó por última vez con éxito (ms). La app puede quedar viva días: se vuelve a mirar. */
    private var checkedAt = 0L
    private const val RECHECK_MS = 30 * 60 * 1000L

    /** Consulta GitHub (sin datos del usuario ni del nodo), como mucho cada 30 min. */
    suspend fun checkLatest() {
        val now = System.currentTimeMillis()
        if (checkedAt != 0L && now - checkedAt < RECHECK_MS) return
        checkedAt = now
        var failed = false
        for (repo in REPOS) {
            try {
                val found = withContext(Dispatchers.IO) { fetchLatest(repo) }
                if (found != null) _latest.value = _latest.value + (repo to found) else failed = true // queda la anterior
            } catch (e: Exception) {
                failed = true
                Log.w("Calandria", "no pude consultar la última versión de $repo: ${e.message}")
            }
        }
        if (failed) checkedAt = 0L // otro intento la próxima vez
    }

    private fun fetchLatest(repo: String): Release? = try {
        val api = "https://api.github.com/repos/$repo"
        val rel = try {
            JSONObject(get("$api/releases/latest"))
        } catch (e: IllegalStateException) {
            // Sin release "latest" (el MK2 por ahora solo tiene pre-releases): el publicado más nuevo.
            if (e.message?.endsWith("404") != true) throw e
            val list = org.json.JSONArray(get("$api/releases?per_page=20"))
            (0 until list.length()).map { list.getJSONObject(it) }
                .filter { !it.optBoolean("draft") && it.optString("published_at").isNotEmpty() }
                .maxByOrNull { it.optString("published_at") } ?: return null
        }
        val tag = rel.optString("tag_name").takeIf { it.isNotEmpty() }
        val sha = tag?.let { JSONObject(get("$api/commits/$it")).optString("sha") }
        if (tag == null || sha == null || sha.length < 7) null else Release(tag, sha, rel.optString("html_url"))
    } catch (e: Exception) {
        // Límite de la API (datos móviles con IP compartida): las páginas web no lo tienen.
        if (!io.github.protohommer.meshpaper.GitHubWeb.isRateLimit(e)) throw e
        val tag = io.github.protohommer.meshpaper.GitHubWeb.latestTag(repo)
        val sha = tag?.let { io.github.protohommer.meshpaper.GitHubWeb.tagCommit(repo, it) }
        if (tag == null || sha == null) null else Release(tag, sha, "https://github.com/$repo/releases/tag/$tag")
    }

    private fun get(url: String): String {
        val c = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000; readTimeout = 20_000
            setRequestProperty("User-Agent", "CalandriApp-Android")
            setRequestProperty("Accept", "application/vnd.github+json")
        }
        try {
            if (c.responseCode != 200) throw IllegalStateException("GitHub respondió ${c.responseCode}")
            return c.inputStream.bufferedReader().readText()
        } finally {
            c.disconnect()
        }
    }

    /**
     * null = no se puede saber (build sin hash o sin consulta).
     * Con versión propia de los dos lados ("0.7.0" contra "calandria-0.6.0") manda el número: un build
     * más nuevo que el último publicado (uno de prueba, grabado antes del release) está al día.
     * Sin versión, el commit: los firmwares de antes de la 0.6.0.
     */
    fun upToDate(i: Info, r: Release?): Boolean? {
        r ?: return null
        compareVersions(i.ver, r)?.let { return it >= 0 }
        val c = i.commit ?: return null
        return r.commit.startsWith(c, ignoreCase = true)
    }

    /** El nodo tiene una versión posterior a la última publicada (un build de prueba). */
    fun newerThanLatest(i: Info, r: Release?): Boolean = r != null && (compareVersions(i.ver, r) ?: 0) > 0

    /** ver del nodo contra el tag del release: <0, 0, >0; null si alguno no es "calandria-x.y.z". */
    private fun compareVersions(ver: String, r: Release): Int? {
        val b = TAG_RE.matchEntire(r.tag)?.groupValues?.get(1)?.let { numbers(it) } ?: return null
        val a = numbers(ver) ?: return null
        for (k in 0 until maxOf(a.size, b.size)) {
            val d = a.getOrElse(k) { 0 }.compareTo(b.getOrElse(k) { 0 })
            if (d != 0) return d
        }
        return 0
    }

    private fun numbers(v: String): List<Int>? =
        v.takeIf { it.isNotEmpty() }?.split('.')?.map { it.toIntOrNull() ?: return null }
}
