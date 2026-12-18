package io.github.protohommer.meshpaper.whiplash

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import io.github.protohommer.meshpaper.ui.theme.HudTextDim

/** Ajustes de la beta Whiplash: modo puente SMS y contactos de emergencia. */
@Composable
fun WhiplashPanel() {
    val ctx = LocalContext.current
    var puente by remember { mutableStateOf(Whiplash.puente(ctx)) }
    var contactos by remember { mutableStateOf(Whiplash.contactos(ctx)) }
    var permiso by remember { mutableStateOf(Whiplash.tienePermisoSms(ctx)) }
    val pedir = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        permiso = r[Manifest.permission.SEND_SMS] == true
        if (permiso) {
            Whiplash.setPuente(ctx, true)
            puente = true
        }
    }
    HudPanel(Modifier.fillMaxWidth(), title = if (io.github.protohommer.meshpaper.BuildConfig.PUENTE) "Puente SMS y emergencias (beta)" else "Emergencias (beta)") {
        if (!io.github.protohommer.meshpaper.BuildConfig.PUENTE) {
            Text(
                "Esta versión trae la alarma de emergencia. El modo puente SMS viene en «Calandria β Puente», " +
                    "para el teléfono que queda en casa.",
                style = MaterialTheme.typography.bodySmall, color = HudTextDim,
            )
            HudButton(onClick = { Whiplash.probarAlarma(ctx) }, modifier = Modifier.padding(top = 8.dp)) {
                Text("Probar alarma de emergencia")
            }
            return@HudPanel
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Modo puente SMS", Modifier.weight(1f))
            Switch(checked = puente, onCheckedChange = { on ->
                if (on && !Whiplash.tienePermisoSms(ctx)) {
                    pedir.launch(arrayOf(Manifest.permission.SEND_SMS, Manifest.permission.RECEIVE_SMS))
                } else {
                    Whiplash.setPuente(ctx, on)
                    puente = on
                }
            })
        }
        Text(
            "Para el teléfono que queda en casa, conectado a un nodo. Desde la malla te escriben en privado " +
                "«SMS 3511234567 texto» y sale como SMS con el chip de este teléfono; la respuesta vuelve por la " +
                "malla a quien lo pidió. Sólo mensajes privados, nunca el canal público. Tope: 20 SMS por hora.",
            style = MaterialTheme.typography.bodySmall, color = HudTextDim,
        )
        if (puente && !permiso) Text("Falta el permiso de SMS.", color = MaterialTheme.colorScheme.error)
        OutlinedTextField(
            value = contactos,
            onValueChange = { contactos = it; Whiplash.setContactos(ctx, it) },
            label = { Text("Contactos de emergencia (separados por coma)") },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
        Text(
            "Si por la malla llega un SOS o un «no confirmó la vuelta», con el puente prendido se les manda un SMS. " +
                "Lo que ellos respondan llega al grupo.",
            style = MaterialTheme.typography.bodySmall, color = HudTextDim,
        )
        HudButton(onClick = { Whiplash.probarAlarma(ctx) }, modifier = Modifier.padding(top = 8.dp)) {
            Text("Probar alarma de emergencia")
        }
    }
}
