package io.github.protohommer.meshpaper.whiplash

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.protohommer.meshpaper.MeshViewModel
import io.github.protohommer.meshpaper.ui.HudButton
import io.github.protohommer.meshpaper.ui.HudLabel
import io.github.protohommer.meshpaper.ui.HudPanel
import io.github.protohommer.meshpaper.ui.theme.HudTextDim
import kotlinx.coroutines.launch

/** Ajustes de la beta: alarma de emergencia y focos de incendio. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WhiplashPanel(vm: MeshViewModel) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val fix by vm.myFix.collectAsState()
    val estado by Focos.estado.collectAsState()
    var mostrar by remember { mutableStateOf(Focos.mostrar(ctx)) }
    var radio by remember { mutableIntStateOf(Focos.radioKm(ctx)) }
    var aviso by remember { mutableIntStateOf(Focos.avisoKm(ctx)) }
    var bajando by remember { mutableStateOf(false) }

    HudPanel(Modifier.fillMaxWidth(), title = "Emergencias (beta)") {
        Text(
            "Un SOS o un «no confirmó la vuelta» que llega por la malla suena como alarma en este teléfono.",
            style = MaterialTheme.typography.bodySmall, color = HudTextDim,
        )
        HudButton(onClick = { Whiplash.probarAlarma(ctx) }, modifier = Modifier.padding(top = 8.dp)) {
            Text("Probar alarma")
        }
    }
    HudPanel(Modifier.fillMaxWidth(), title = "Focos de incendio (beta)") {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Mostrar en el mapa", Modifier.weight(1f))
            Switch(checked = mostrar, onCheckedChange = { Focos.setMostrar(ctx, it); mostrar = it })
        }
        Text(
            "Focos de calor de los satélites de la NASA (FIRMS), últimas 24 h. Con internet se actualizan solos " +
                "cada 3 h; quedan guardados para verlos sin señal. Detecta calor: incendios, quemas o industrias.",
            style = MaterialTheme.typography.bodySmall, color = HudTextDim,
        )
        HudLabel("Alrededor de mí, hasta")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (km in listOf(50, 100, 150, 300)) FilterChip(selected = radio == km, onClick = {
                Focos.setRadioKm(ctx, km); radio = km
            }, label = { Text("$km km") })
        }
        HudLabel("Avisarme si hay uno a menos de")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (km in listOf(0, 10, 30, 50)) FilterChip(selected = aviso == km, onClick = {
                Focos.setAvisoKm(ctx, km); aviso = km
            }, label = { Text(if (km == 0) "No avisar" else "$km km") })
        }
        HudButton(enabled = !bajando, onClick = {
            val f = Focos.posicion(ctx, fix)
            if (f == null) {
                android.widget.Toast.makeText(ctx, "Sin ubicación del teléfono todavía", android.widget.Toast.LENGTH_LONG).show()
            } else {
                bajando = true
                scope.launch { Focos.actualizar(ctx, f.first, f.second); bajando = false }
            }
        }, modifier = Modifier.padding(top = 8.dp)) { Text(if (bajando) "Bajando…" else "Actualizar ahora") }
        if (estado.isNotEmpty()) Text(estado, style = MaterialTheme.typography.bodySmall, color = HudTextDim)
    }
}
