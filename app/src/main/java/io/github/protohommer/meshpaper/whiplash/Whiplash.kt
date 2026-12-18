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
 * 2) Focos de incendio de NASA FIRMS en el mapa (ver [Focos]).
 */
object Whiplash {
    private const val TAG = "Whiplash"
    const val CH_EMERG = "emergencias"
    private const val EMERG_ID = 90_001
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("whiplash", Context.MODE_PRIVATE)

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
        val texto = limpio(m.text)
        try {
            if (!esEmergencia(texto)) return
            if (yaVisto("${m.from}|$texto")) return
            alarma(ctx, m, texto)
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
}
