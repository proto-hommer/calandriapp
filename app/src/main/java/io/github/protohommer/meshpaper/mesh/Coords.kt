package io.github.protohommer.meshpaper.mesh

import kotlin.math.abs

/**
 * Coordenadas escritas en un mensaje, para tocarlas y verlas en el mapa. Los mismos formatos que
 * reconocen Calandria Base (static/coords.js) y los MK, así se lee igual en toda la familia:
 *
 * - Decimal con punto: `-31.459328, -64.305152` (también con `;`, `/` o solo espacios en el medio).
 * - Decimal con coma, como se escribe acá: `-31,4593 -64,3051` o `-31,4593; -64,3051`.
 * - Con hemisferio: `31.4593 S 64.3051 O`, `31°27'33.6"S 64°18'18.5"W` (O/W = oeste, E = este).
 * - Links: `geo:lat,lon`, Google Maps (`q=`, `ll=`, `@lat,lon`, `/place/lat,lon`), OpenStreetMap
 *   (`mlat=`/`mlon=` o `#map=z/lat/lon`).
 *
 * Para no confundir otros números (horas, alturas, frecuencias), los decimales piden al menos 3
 * cifras después del separador y los valores tienen que caer en rango.
 */
object Coords {
    data class Hit(val start: Int, val end: Int, val lat: Double, val lon: Double)

    private const val NUM = """[-+]?\d{1,3}"""
    private val patterns: List<Pair<Regex, (MatchResult) -> Pair<Double, Double>?>> = listOf(
        // Links primero: son los más específicos.
        Regex("""geo:([-+]?\d{1,2}(?:\.\d+)?),([-+]?\d{1,3}(?:\.\d+)?)""") to { m -> pair(m, 1, 2) },
        Regex("""https?://\S*?(?:[?&](?:q|ll|query|daddr|destination)=|@|/place/)([-+]?\d{1,2}\.\d+),\s*([-+]?\d{1,3}\.\d+)\S*""") to { m -> pair(m, 1, 2) },
        Regex("""https?://\S*?mlat=([-+]?\d{1,2}\.\d+)&mlon=([-+]?\d{1,3}\.\d+)\S*""") to { m -> pair(m, 1, 2) },
        Regex("""https?://\S*?#map=\d{1,2}/([-+]?\d{1,2}\.\d+)/([-+]?\d{1,3}\.\d+)\S*""") to { m -> pair(m, 1, 2) },
        // Grados, minutos y segundos con hemisferio.
        Regex(
            """(\d{1,2})\s*°\s*(\d{1,2})\s*['′’]\s*(?:(\d{1,2}(?:[.,]\d+)?)\s*(?:["″”]|''))?\s*([NSns])[\s,;]+""" +
                """(\d{1,3})\s*°\s*(\d{1,2})\s*['′’]\s*(?:(\d{1,2}(?:[.,]\d+)?)\s*(?:["″”]|''))?\s*([EOWeow])"""
        ) to { m ->
            val g = m.groupValues
            val lat = dms(g[1], g[2], g[3]) * if (g[4].uppercase() == "S") -1 else 1
            val lon = dms(g[5], g[6], g[7]) * if (g[8].uppercase() in setOf("O", "W")) -1 else 1
            check(lat, lon)
        },
        // Decimal con hemisferio: 31.4593° S 64.3051° O
        Regex("""(\d{1,2}[.,]\d{3,})\s*°?\s*([NSns])[\s,;]+(\d{1,3}[.,]\d{3,})\s*°?\s*([EOWeow])""") to { m ->
            val g = m.groupValues
            val lat = num(g[1]) * if (g[2].uppercase() == "S") -1 else 1
            val lon = num(g[3]) * if (g[4].uppercase() in setOf("O", "W")) -1 else 1
            check(lat, lon)
        },
        // Decimal con punto: -31.459328, -64.305152
        Regex("""(?<![\w.,])($NUM\.\d{3,})\s*(?:[,;/]\s*|\s+)($NUM\.\d{3,})(?![\w.])""") to { m -> pair(m, 1, 2) },
        // Decimal con coma: -31,4593 -64,3051 · -31,4593; -64,3051 · -31,4593, -64,3051 (coma + espacio)
        Regex("""(?<![\w.,])($NUM,\d{3,})(?:\s*[;/]\s*|,\s+|\s+)($NUM,\d{3,})(?![\w,])""") to { m -> pair(m, 1, 2) },
    )

    private fun num(s: String) = s.replace(',', '.').toDouble()
    private fun dms(d: String, m: String, s: String) = d.toDouble() + m.toDouble() / 60 + (if (s.isEmpty()) 0.0 else num(s)) / 3600
    private fun check(lat: Double, lon: Double) =
        if (abs(lat) <= 90 && abs(lon) <= 180 && !(lat == 0.0 && lon == 0.0)) lat to lon else null
    private fun pair(m: MatchResult, a: Int, b: Int) =
        runCatching { check(num(m.groupValues[a]), num(m.groupValues[b])) }.getOrNull()

    /** Todas las coordenadas del texto, sin superponerse, en orden. */
    fun find(text: String): List<Hit> {
        val hits = mutableListOf<Hit>()
        for ((re, conv) in patterns) {
            for (m in re.findAll(text)) {
                if (hits.any { m.range.first < it.end && it.start <= m.range.last }) continue
                val (lat, lon) = conv(m) ?: continue
                hits += Hit(m.range.first, m.range.last + 1, lat, lon)
            }
        }
        return hits.sortedBy { it.start }
    }
}
