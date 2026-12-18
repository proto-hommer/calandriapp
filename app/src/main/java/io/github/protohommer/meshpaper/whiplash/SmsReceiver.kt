package io.github.protohommer.meshpaper.whiplash

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import io.github.protohommer.meshpaper.CalandriApp

/** SMS que llega al teléfono puente ⇒ a la malla (sólo si el modo puente está prendido). */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        if (!Whiplash.puente(ctx)) return
        val partes = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        val de = partes.firstOrNull()?.originatingAddress ?: return
        val texto = partes.joinToString("") { it.messageBody.orEmpty() }
        val app = ctx.applicationContext as? CalandriApp ?: return
        Whiplash.onSms(ctx, app.mesh, de, texto)
    }
}
