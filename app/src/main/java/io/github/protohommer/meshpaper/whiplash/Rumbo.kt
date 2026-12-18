package io.github.protohommer.meshpaper.whiplash

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Point
import android.graphics.Typeface
import android.location.Location
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.protohommer.meshpaper.mesh.PhoneLocation
import io.github.protohommer.meshpaper.ui.HudLabel
import io.github.protohommer.meshpaper.ui.HudPanel
import io.github.protohommer.meshpaper.ui.HudStat
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Beta Whiplash: brújula transparente sobre el mapa (como el «bearing circle» de ATAK).
 *
 * Una rosa de rumbos centrada en uno (o en el centro del mapa sin GPS) que respeta el norte del
 * mapa, con una línea naranja hacia donde apunta el teléfono y, si hay destino, una línea verde
 * hacia el destino. El panel de abajo da el rumbo verdadero y el magnético, que es el que se le
 * carga a una brújula de mano o a una Casio Rangeman sin declinación configurada.
 */
object Rumbo {
    data class Destino(val nombre: String, val lat: Double, val lon: Double)

    /** Rumbo verdadero → magnético. La declinación es + al este y − al oeste (Argentina: −). */
    fun magnetico(verdadero: Float, declinacion: Float): Float = norm(verdadero - declinacion)

    fun norm(g: Float): Float = ((g % 360f) + 360f) % 360f

    /** Diferencia con signo de a hacia b, entre −180 y 180 (positivo = a la derecha). */
    fun desvio(a: Float, b: Float): Float = ((b - a + 540f) % 360f) - 180f

    fun grados(g: Float): String = "%03d°".format(norm(g).roundToInt() % 360)

    fun declinacionTexto(d: Float): String {
        val v = abs(d)
        return if (v < 0.05f) "0°" else "%.1f° %s".format(java.util.Locale.US, v, if (d < 0) "O" else "E").replace('.', ',')
    }
}

class RoseOverlay(
    ctx: Context,
    private val centro: () -> GeoPoint?,
    private val rumboTelefono: () -> Float?,
    private val destino: () -> Rumbo.Destino?,
    /** 0 = mapa oscuro, 1 = mapa claro (calles de día), 2 = satélite. */
    private val estilo: () -> Int = { 0 },
) : Overlay() {
    private val dp = ctx.resources.displayMetrics.density
    private val aro = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 1.5f * dp; color = 0xC800E5FF.toInt()
    }
    private val fondo = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = 0x22000000 }
    private val marca = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 1.2f * dp; color = 0xC800E5FF.toInt() }
    private val texto = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xE6FFFFFF.toInt(); textSize = 11f * dp; textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        setShadowLayer(2.5f * dp, 0f, 0f, 0xFF000000.toInt())
    }
    private val norte = Paint(texto).apply { color = 0xFFFF4040.toInt(); textSize = 15f * dp }
    private val proa = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 3f * dp; color = 0xF0FF9800.toInt(); strokeCap = Paint.Cap.ROUND
    }
    private val aDestino = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 3f * dp; color = 0xF000E676.toInt(); strokeCap = Paint.Cap.ROUND
        pathEffect = DashPathEffect(floatArrayOf(10f * dp, 6f * dp), 0f)
    }
    private val p = Point()
    private var estiloAplicado = -1

    /** Colores según el mapa: sobre claro, azul oscuro con halo blanco; sobre satélite, cian con borde negro. */
    private fun aplicar(e: Int) {
        if (e == estiloAplicado) return
        estiloAplicado = e
        val linea = when (e) { 1 -> 0xE00D2B5E.toInt(); else -> 0xE000E5FF.toInt() }
        val halo = if (e == 1) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
        aro.color = linea; marca.color = linea
        aro.strokeWidth = (if (e == 0) 1.5f else 2.2f) * dp
        marca.strokeWidth = (if (e == 0) 1.2f else 1.8f) * dp
        aro.setShadowLayer(if (e == 0) 0f else 2f * dp, 0f, 0f, halo)
        marca.setShadowLayer(if (e == 0) 0f else 2f * dp, 0f, 0f, halo)
        fondo.color = when (e) { 1 -> 0x22FFFFFF; 2 -> 0x1A000000; else -> 0x22000000 }
        texto.color = if (e == 1) 0xFF0D2B5E.toInt() else 0xF0FFFFFF.toInt()
        texto.setShadowLayer(2.5f * dp, 0f, 0f, halo)
        norte.color = if (e == 1) 0xFFD50000.toInt() else 0xFFFF4040.toInt()
        norte.setShadowLayer(2.5f * dp, 0f, 0f, halo)
        proa.setShadowLayer(if (e == 0) 0f else 2f * dp, 0f, 0f, halo)
        aDestino.color = if (e == 1) 0xF000A152.toInt() else 0xF000E676.toInt()
        aDestino.setShadowLayer(if (e == 0) 0f else 2f * dp, 0f, 0f, halo)
    }

    override fun draw(c: Canvas, map: MapView, shadow: Boolean) {
        if (shadow) return
        aplicar(estilo())
        val proj = map.projection
        val g = centro() ?: (map.mapCenter as? GeoPoint) ?: return
        proj.toPixels(g, p)
        val cx = p.x.toFloat(); val cy = p.y.toFloat()
        val r = min(map.width, map.height) * 0.36f
        // El canvas de osmdroid ya viene girado con el mapa: 0° de la rosa = norte del mapa.
        c.drawCircle(cx, cy, r, fondo)
        c.drawCircle(cx, cy, r, aro)
        val a0 = aro.alpha
        c.drawCircle(cx, cy, r * 0.62f, aro.apply { alpha = 90 })
        aro.alpha = a0
        for (deg in 0 until 360 step 5) {
            val largo = when { deg % 30 == 0 -> 14f; deg % 10 == 0 -> 9f; else -> 5f } * dp
            val a = Math.toRadians(deg.toDouble())
            val sx = sin(a).toFloat(); val sy = -cos(a).toFloat()
            c.drawLine(cx + sx * r, cy + sy * r, cx + sx * (r - largo), cy + sy * (r - largo), marca)
            if (deg % 30 == 0) {
                val rt = r - 26f * dp
                val label = when (deg) { 0 -> "N"; 90 -> "E"; 180 -> "S"; 270 -> "O"; else -> (deg / 10).toString() }
                val paint = if (deg == 0) norte else texto
                c.save()
                c.rotate(-map.mapOrientation, cx + sx * rt, cy + sy * rt) // letras derechas aunque gire el mapa
                c.drawText(label, cx + sx * rt, cy + sy * rt + paint.textSize * 0.35f, paint)
                c.restore()
            }
        }
        destino()?.let { d ->
            val (_, b) = PhoneLocation.distanceAndBearing(g.latitude, g.longitude, d.lat, d.lon)
            val a = Math.toRadians(Rumbo.norm(b).toDouble())
            c.drawLine(cx, cy, cx + sin(a).toFloat() * r * 1.12f, cy - cos(a).toFloat() * r * 1.12f, aDestino)
        }
        rumboTelefono()?.let { h ->
            val a = Math.toRadians(h.toDouble())
            val ex = cx + sin(a).toFloat() * r * 1.05f; val ey = cy - cos(a).toFloat() * r * 1.05f
            c.drawLine(cx, cy, ex, ey, proa)
            c.drawCircle(ex, ey, 4f * dp, proa)
        }
    }
}

/** Panel de rumbo: lo que se lee para caminar con brújula de mano o con la Rangeman. */
@Composable
fun RumboPanel(
    fix: Location?, rumboTelefono: Float?, declinacion: Float, poco: Boolean, destino: Rumbo.Destino?,
    modifier: Modifier, onIr: (() -> Unit)?, onQuitar: () -> Unit, onCerrar: () -> Unit,
) {
    HudPanel(modifier.width(300.dp), title = if (destino != null) "Rumbo a ${destino.nombre}" else "Brújula", onClose = onCerrar) {
        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            if (destino != null && fix != null) {
                val (d, b0) = PhoneLocation.distanceAndBearing(fix.latitude, fix.longitude, destino.lat, destino.lon)
                val b = Rumbo.norm(b0)
                val mag = Rumbo.magnetico(b, declinacion)
                HudStat("Rangeman (mag.)", Rumbo.grados(mag))
                HudStat("Verdadero", Rumbo.grados(b))
                HudStat("Dist", PhoneLocation.formatDistance(d))
                HudStat("Vuelta", Rumbo.grados(mag + 180f))
                rumboTelefono?.let { h ->
                    val dv = Rumbo.desvio(h, b)
                    HudStat(
                        "Corregí",
                        when { abs(dv) <= 5f -> "derecho"; dv > 0 -> "${dv.roundToInt()}° der."; else -> "${(-dv).roundToInt()}° izq." },
                    )
                }
            } else {
                rumboTelefono?.let { h ->
                    HudStat("Apuntás (mag.)", Rumbo.grados(Rumbo.magnetico(h, declinacion)))
                    HudStat("Verdadero", Rumbo.grados(h))
                }
            }
            HudStat("Declinación", Rumbo.declinacionTexto(declinacion))
        }
        Spacer(Modifier.padding(2.dp))
        when {
            destino != null && fix == null -> HudLabel("Esperando GPS para calcular el rumbo…", maxLines = 2)
            destino == null -> HudLabel("Tocá el mapa para fijar destino · mag. = Rangeman", maxLines = 2)
        }
        if (rumboTelefono == null) HudLabel("Sin brújula en el teléfono: el rumbo sale igual del GPS.", maxLines = 2)
        if (poco) HudLabel("Calibrá la brújula: mové el teléfono haciendo un 8.", maxLines = 2)
        if (destino != null) {
            @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (onIr != null) TextButton(onClick = onIr) { Text("Ir con ruta", softWrap = false) }
                TextButton(onClick = onQuitar) { Text("Quitar destino", softWrap = false) }
            }
        }
    }
}
