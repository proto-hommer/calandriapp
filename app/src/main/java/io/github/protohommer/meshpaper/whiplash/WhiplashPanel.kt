package io.github.protohommer.meshpaper.whiplash

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.protohommer.meshpaper.ui.HudButton
import io.github.protohommer.meshpaper.ui.HudPanel
import io.github.protohommer.meshpaper.ui.theme.HudCyan
import io.github.protohommer.meshpaper.ui.theme.HudTextDim

/** Ajustes de la beta Whiplash: alarma de emergencia y avisos por internet (ntfy + mail). */
@Composable
fun WhiplashPanel() {
    val ctx = LocalContext.current
    var internet by remember { mutableStateOf(Whiplash.avisosInternet(ctx)) }
    var mails by remember { mutableStateOf(Whiplash.mails(ctx)) }
    val link = remember { Whiplash.linkTema(ctx) }
    val main = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    HudPanel(Modifier.fillMaxWidth(), title = "Emergencias (beta)") {
        Text(
            "Un SOS o un «no confirmó la vuelta» que llega por la malla suena como alarma en este teléfono.",
            style = MaterialTheme.typography.bodySmall, color = HudTextDim,
        )
        HudButton(onClick = { Whiplash.probarAlarma(ctx) }, modifier = Modifier.padding(top = 8.dp)) {
            Text("Probar alarma")
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Avisar por internet", Modifier.weight(1f))
            Switch(checked = internet, onCheckedChange = { Whiplash.setAvisosInternet(ctx, it); internet = it })
        }
        Text(
            "Si este teléfono tiene internet, reenvía los SOS y los «llegó bien» de la malla. La familia instala " +
                "la app ntfy (gratis, sin cuenta) y se suscribe a este tema. Le suena como alarma.",
            style = MaterialTheme.typography.bodySmall, color = HudTextDim,
        )
        Text(link, color = HudCyan, modifier = Modifier.padding(top = 6.dp))
        Row(Modifier.padding(top = 6.dp)) {
            HudButton(onClick = {
                val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(
                    Intent.EXTRA_TEXT,
                    "Avisos de emergencia de la malla LoRa: instalá la app «ntfy» y suscribite a este tema:\n$link",
                )
                ctx.startActivity(Intent.createChooser(i, "Compartir tema"))
            }) { Text("Compartir") }
            Spacer(Modifier.width(8.dp))
            HudButton(onClick = {
                Whiplash.publicar(ctx, "Prueba de aviso: si te llegó, está todo bien configurado.", "prueba", true) { r ->
                    main.post { Toast.makeText(ctx, r, Toast.LENGTH_LONG).show() }
                }
            }) { Text("Mandar prueba") }
        }
        OutlinedTextField(
            value = mails,
            onValueChange = { mails = it; Whiplash.setMails(ctx, it) },
            label = { Text("Además por mail (separados por coma)") },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
    }
}
