package io.github.protohommer.meshpaper.whiplash

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.telephony.SmsManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.protohommer.meshpaper.MeshViewModel
import io.github.protohommer.meshpaper.Notifier
import io.github.protohommer.meshpaper.R
import io.github.protohommer.meshpaper.mesh.ChatMsg
import io.github.protohommer.meshpaper.mesh.Conv
import io.github.protohommer.meshpaper.mesh.MAX_TEXT_BYTES
import org.json.JSONObject

/**
 * Beta Whiplash (fork de CalandriApp, 18-dic-2026).
 *
 * 1) Emergencias: un SOS (🆘) o un «no confirmó la vuelta» que llega por la malla suena como alarma,
 *    con su propio canal de notificación, aunque la app esté cerrada.
 * 2) Modo puente SMS: el teléfono queda en casa, conectado a un nodo, y hace de puente con la red celular.
 *    - Privado «SMS <número> <texto>» desde la malla ⇒ sale como SMS y se confirma al que lo pidió.
 *    - La respuesta a ese número vuelve por la malla, en privado, a quien lo pidió (48 h).
 *    - Un SOS o un aviso de vuelta que llega por la malla ⇒ SMS a los contactos de emergencia.
 *    Sólo por mensajes privados (nunca por el canal público) y con tope por hora.
 */
object Whiplash {
    private const val TAG = "Whiplash"
    const val CH_EMERG = "emergencias"
    private const val EMERG_ID = 90_001
    private const val TOPE_POR_HORA = 20
    private const val VIGENCIA_MS = 48L * 3600 * 1000

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("whiplash", Context.MODE_PRIVATE)

    fun puente(ctx: Context) = io.github.protohommer.meshpaper.BuildConfig.PUENTE && prefs(ctx).getBoolean("puente", false)
    fun setPuente(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("puente", on).apply()
    fun contactos(ctx: Context): String = prefs(ctx).getString("contactos", "").orEmpty()
    fun setContactos(ctx: Context, s: String) = prefs(ctx).edit().putString("contactos", s.trim()).apply()

    fun listaContactos(ctx: Context): List<String> =
        contactos(ctx).split(',', ';', '\n').map { it.trim() }.filter { soloDigitos(it).length >= 8 }

    fun soloDigitos(n: String) = n.filter { it.isDigit() }

    /** Los últimos 10 dígitos: así +54 9 351… y 351… se reconocen como el mismo número. */
    private fun clave(n: String) = soloDigitos(n).takeLast(10)

    fun tienePermisoSms(ctx: Context) =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED

    fun createChannels(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CH_EMERG, "Emergencias (SOS)", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "SOS y avisos de vuelta que llegan por la malla. Suena como alarma."
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 800, 400, 800, 400, 800, 400, 800)
                setSound(
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
                )
                setBypassDnd(true)
            }
        )
    }

    /** Prueba local de la alarma: no manda nada a la malla ni SMS. */
    fun probarAlarma(ctx: Context) {
        if (!Notifier.canPost(ctx)) return
        val n = NotificationCompat.Builder(ctx, CH_EMERG)
            .setSmallIcon(R.drawable.ic_stat_mensaje)
            .setContentTitle("🆘 PRUEBA de alarma")
            .setContentText("Así suena un SOS que llega por la malla. (Prueba local: no se mandó nada.)")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setAutoCancel(true)
            .build()
        try { NotificationManagerCompat.from(ctx).notify(EMERG_ID - 1, n) } catch (_: SecurityException) {}
    }

    fun esEmergencia(text: String) =
        text.contains("🆘") || text.contains("no confirmó la vuelta")

    private fun limpio(text: String) = text.replace("\u0007", "").trim()

    // --------------------------------------------------------------------------------------------
    // Entrada desde la malla (la llama MeshViewModel.onText con cada mensaje ajeno).
    // --------------------------------------------------------------------------------------------
    private val vistos = ArrayDeque<Pair<String, Long>>() // emergencias ya atendidas (el SOS llega por varios canales)

    fun onText(vm: MeshViewModel, m: ChatMsg) {
        if (m.mine) return
        val ctx = vm.getApplication<android.app.Application>()
        val sender = vm.nodes.value[m.from]?.let { it.longName.ifEmpty { it.shortName } } ?: "!%08x".format(m.from)
        try {
            if (esEmergencia(m.text)) emergencia(ctx, m, sender)
            if (!puente(ctx)) return
            val c = Conv.parse(m.conv)
            if (c is Conv.Direct) pedidoSms(vm, ctx, m, sender)
        } catch (e: Exception) {
            Log.e(TAG, "onText", e)
        }
    }

    private fun emergencia(ctx: Context, m: ChatMsg, sender: String) {
        val texto = limpio(m.text)
        val ahora = System.currentTimeMillis()
        while (vistos.isNotEmpty() && ahora - vistos.first().second > 10 * 60 * 1000) vistos.removeFirst()
        val firma = "${m.from}|$texto"
        if (vistos.any { it.first == firma }) return
        vistos.addLast(firma to ahora)

        if (Notifier.canPost(ctx)) {
            val n = NotificationCompat.Builder(ctx, CH_EMERG)
                .setSmallIcon(R.drawable.ic_stat_mensaje)
                .setContentTitle("🆘 EMERGENCIA en la malla")
                .setContentText(texto)
                .setStyle(NotificationCompat.BigTextStyle().bigText(texto))
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setContentIntent(Notifier.openApp(ctx, m.conv))
                .setAutoCancel(true)
                .build()
            try { NotificationManagerCompat.from(ctx).notify(EMERG_ID + (m.from and 0xff), n) } catch (_: SecurityException) {}
        }
        if (puente(ctx)) {
            val destinos = listaContactos(ctx)
            if (destinos.isNotEmpty()) {
                val sms = "$texto (vía malla LoRa, de $sender)"
                destinos.forEach { mandarSms(ctx, it, sms) }
            }
        }
    }

    private val reSms = Regex("""^\s*sms\s+(\+?\d[\d\-]{6,})\s*[:\-]?\s+(.+)$""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

    private fun pedidoSms(vm: MeshViewModel, ctx: Context, m: ChatMsg, sender: String) {
        val r = reSms.find(limpio(m.text)) ?: return
        val numero = r.groupValues[1].replace(" ", "").replace("-", "")
        val cuerpo = r.groupValues[2].trim()
        val dm = Conv.Direct(m.from).key
        if (!tienePermisoSms(ctx)) {
            vm.sendText(dm, "📱 El puente no tiene permiso de SMS. Avisale al dueño del teléfono.")
            return
        }
        if (!cupo(ctx)) {
            vm.sendText(dm, "📱 Tope de SMS por hora alcanzado. Probá más tarde.")
            return
        }
        val ok = mandarSms(ctx, numero, "$cuerpo\n— $sender (vía malla LoRa). Respondé a este número.")
        if (ok) recordar(ctx, numero, m.from)
        vm.sendText(dm, if (ok) "📱 SMS a $numero: salió del puente" else "📱 SMS a $numero: NO salió (error del teléfono)")
    }

    private fun cupo(ctx: Context): Boolean {
        val p = prefs(ctx)
        val ahora = System.currentTimeMillis()
        val lista = p.getString("envios", "").orEmpty().split(',').mapNotNull { it.toLongOrNull() }
            .filter { ahora - it < 3600_000 }
        if (lista.size >= TOPE_POR_HORA) return false
        p.edit().putString("envios", (lista + ahora).joinToString(",")).apply()
        return true
    }

    private fun recordar(ctx: Context, numero: String, nodo: Int) {
        val p = prefs(ctx)
        val o = runCatching { JSONObject(p.getString("conversaciones", "{}")!!) }.getOrDefault(JSONObject())
        o.put(clave(numero), JSONObject().put("nodo", nodo).put("t", System.currentTimeMillis()))
        p.edit().putString("conversaciones", o.toString()).apply()
    }

    private fun nodoPara(ctx: Context, numero: String): Int? {
        val o = runCatching { JSONObject(prefs(ctx).getString("conversaciones", "{}")!!) }.getOrNull() ?: return null
        val e = o.optJSONObject(clave(numero)) ?: return null
        if (System.currentTimeMillis() - e.optLong("t") > VIGENCIA_MS) return null
        return e.optInt("nodo").takeIf { it != 0 }
    }

    @Suppress("DEPRECATION")
    fun mandarSms(ctx: Context, numero: String, texto: String): Boolean = try {
        val sm = if (Build.VERSION.SDK_INT >= 31) ctx.getSystemService(SmsManager::class.java) else SmsManager.getDefault()
        val partes = sm.divideMessage(texto)
        sm.sendMultipartTextMessage(numero, null, partes, null, null)
        Log.i(TAG, "SMS a $numero (${partes.size} parte/s)")
        true
    } catch (e: Exception) {
        Log.e(TAG, "SMS a $numero", e)
        false
    }

    // --------------------------------------------------------------------------------------------
    // Entrada desde la red celular (la llama SmsReceiver).
    // --------------------------------------------------------------------------------------------
    fun onSms(ctx: Context, vm: MeshViewModel, de: String, texto: String) {
        if (!puente(ctx)) return
        val nodo = nodoPara(ctx, de)
        val contacto = listaContactos(ctx).any { clave(it) == clave(de) }
        val conv = when {
            nodo != null -> Conv.Direct(nodo).key
            contacto && vm.hasPrivateGroup() -> Conv.Channel(0).key // un contacto de emergencia escribe al grupo
            else -> return // número desconocido: no se repite en la malla
        }
        var msg = "📱 $de: ${texto.trim()}"
        while (msg.toByteArray(Charsets.UTF_8).size > MAX_TEXT_BYTES) msg = msg.dropLast(2) + "…"
        vm.sendText(conv, msg)?.let { Log.w(TAG, "no se pudo pasar el SMS a la malla: $it") }
    }
}
