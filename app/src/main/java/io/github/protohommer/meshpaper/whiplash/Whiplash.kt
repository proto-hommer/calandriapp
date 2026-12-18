package io.github.protohommer.meshpaper.whiplash

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import io.github.protohommer.meshpaper.MeshViewModel
import io.github.protohommer.meshpaper.Notifier
import io.github.protohommer.meshpaper.R
import io.github.protohommer.meshpaper.mesh.ChatMsg
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import java.util.concurrent.Executors

/**
 * Beta Whiplash (fork de CalandriApp, 18-dic-2026).
 *
 * 1) Alarma: un SOS (🆘) o un «no confirmó la vuelta» que llega por la malla suena como alarma.
 * 2) Avisos por internet: si este teléfono tiene internet, publica esas emergencias (y los «llegó bien»)
 *    en un tema de ntfy (app libre, sin cuenta): a la familia le suena en el celular, y ntfy puede
 *    además reenviarlo por mail. Sin SMS: Play Protect bloquea las apps de afuera de la tienda que lo piden.
 */
object Whiplash {
    private const val TAG = "Whiplash"
    const val CH_EMERG = "emergencias"
    private const val EMERG_ID = 90_001
    const val NTFY = "https://ntfy.sh"
    private val red = Executors.newSingleThreadExecutor()

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("whiplash", Context.MODE_PRIVATE)

    fun avisosInternet(ctx: Context) = prefs(ctx).getBoolean("internet", false)
    fun setAvisosInternet(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("internet", on).apply()
    fun mails(ctx: Context): String = prefs(ctx).getString("mails", "").orEmpty()
    fun setMails(ctx: Context, s: String) = prefs(ctx).edit().putString("mails", s.trim()).apply()
    fun listaMails(ctx: Context) = mails(ctx).split(',', ';', ' ', '\n').map { it.trim() }.filter { '@' in it && '.' in it }

    /** Tema secreto de ntfy: quien lo sabe, recibe los avisos. Se genera una vez, al azar. */
    fun tema(ctx: Context): String {
        prefs(ctx).getString("tema", null)?.let { return it }
        val abc = "abcdefghijkmnpqrstuvwxyz23456789"
        val r = SecureRandom()
        val t = "whiplash-" + (1..12).map { abc[r.nextInt(abc.length)] }.joinToString("")
        prefs(ctx).edit().putString("tema", t).apply()
        return t
    }

    fun linkTema(ctx: Context) = "$NTFY/${tema(ctx)}"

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

    /** Prueba local de la alarma: no manda nada a la malla ni a internet. */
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

    fun esEmergencia(text: String) = text.contains("🆘") || text.contains("no confirmó la vuelta")
    fun esLlegada(text: String) = text.startsWith("✅") && text.contains("llegó bien")

    private fun limpio(text: String) = text.replace("\u0007", "").trim()

    private val vistos = ArrayDeque<Pair<String, Long>>() // el SOS llega por varios canales: se atiende una vez

    private fun yaVisto(firma: String): Boolean {
        val ahora = System.currentTimeMillis()
        while (vistos.isNotEmpty() && ahora - vistos.first().second > 10 * 60 * 1000) vistos.removeFirst()
        if (vistos.any { it.first == firma }) return true
        vistos.addLast(firma to ahora)
        return false
    }

    /** La llama MeshViewModel.onText con cada mensaje ajeno. */
    fun onText(vm: MeshViewModel, m: ChatMsg) {
        if (m.mine) return
        val ctx = vm.getApplication<android.app.Application>()
        val sender = vm.nodes.value[m.from]?.let { it.longName.ifEmpty { it.shortName } } ?: "!%08x".format(m.from)
        val texto = limpio(m.text)
        try {
            val emerg = esEmergencia(texto)
            if (!emerg && !esLlegada(texto)) return
            if (yaVisto("${m.from}|$texto")) return
            if (emerg) alarma(ctx, m, texto)
            if (avisosInternet(ctx)) publicar(ctx, texto, sender, emerg)
        } catch (e: Exception) {
            Log.e(TAG, "onText", e)
        }
    }

    private fun alarma(ctx: Context, m: ChatMsg, texto: String) {
        if (!Notifier.canPost(ctx)) return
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

    private val reMapa = Regex("""https?://\S+""")

    /** Publica en el tema de ntfy (y por mail, si hay mails cargados). En segundo plano. */
    fun publicar(ctx: Context, texto: String, sender: String, urgente: Boolean, alTerminar: ((String) -> Unit)? = null) {
        val tema = tema(ctx)
        val mails = listaMails(ctx)
        val titulo = if (urgente) "EMERGENCIA en la malla LoRa" else "Aviso de la malla LoRa"
        val cuerpo = "$texto\n(vía malla LoRa, recibido de $sender)"
        val mapa = reMapa.find(texto)?.value
        red.execute {
            // Un pedido para el celular y uno por cada mail (ntfy reenvía un mail por pedido).
            val destinos: List<String?> = listOf(null) + mails
            var ok = 0
            var error = ""
            for (mail in destinos) {
                try {
                    val c = URL("$NTFY/$tema").openConnection() as HttpURLConnection
                    c.requestMethod = "POST"
                    c.doOutput = true
                    c.connectTimeout = 15_000
                    c.readTimeout = 15_000
                    c.setRequestProperty("Title", titulo)
                    c.setRequestProperty("Priority", if (urgente) "urgent" else "default")
                    c.setRequestProperty("Tags", if (urgente) "sos,rotating_light" else "white_check_mark")
                    mapa?.let { c.setRequestProperty("Click", it) }
                    mail?.let { c.setRequestProperty("Email", it) }
                    c.outputStream.use { it.write(cuerpo.toByteArray(Charsets.UTF_8)) }
                    val code = c.responseCode
                    if (code in 200..299) ok++ else error = "HTTP $code"
                    c.disconnect()
                } catch (e: Exception) {
                    error = e.javaClass.simpleName
                    Log.w(TAG, "ntfy ${mail ?: "celular"}", e)
                }
            }
            Log.i(TAG, "ntfy: $ok/${destinos.size} publicados")
            alTerminar?.invoke(if (ok == destinos.size) "Enviado (${destinos.size - 1} mail/s)" else "Falló: $ok de ${destinos.size} ($error)")
        }
    }
}
