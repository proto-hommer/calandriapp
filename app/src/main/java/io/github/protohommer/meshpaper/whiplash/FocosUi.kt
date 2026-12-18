package io.github.protohommer.meshpaper.whiplash

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import io.github.protohommer.meshpaper.MeshViewModel
import io.github.protohommer.meshpaper.ui.theme.HudTextDim
import java.util.Locale

/** Ficha de un foco tocado en el mapa: datos y «Compartir con el grupo» (waypoint 🔥 por la malla). */
@Composable
fun FocoDialog(vm: MeshViewModel, f: Foco, aquiLat: Double?, aquiLon: Double?, onClose: () -> Unit) {
    var msg by remember { mutableStateOf<String?>(null) }
    val distancia = if (aquiLat != null && aquiLon != null)
        "A %.1f km al %s de vos".format(Locale.US, Focos.distKm(aquiLat, aquiLon, f.lat, f.lon), Focos.rumbo(aquiLat, aquiLon, f.lat, f.lon))
    else null
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("🔥 Foco de calor") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Confianza: ${f.conf}")
                Text("Satélite: ${f.sat} (VIIRS) · ${Focos.horaTxt(f.hora)}")
                if (f.frp > 0) Text("Intensidad: %.1f MW".format(Locale.US, f.frp))
                distancia?.let { Text(it) }
                Text("%.5f, %.5f".format(Locale.US, f.lat, f.lon), color = HudTextDim)
                Text(
                    "Detectado por satélite: puede ser un incendio, una quema o una industria. Verificá antes de alarmar.",
                    style = MaterialTheme.typography.bodySmall, color = HudTextDim,
                )
                msg?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val canal = vm.privateGroups().firstOrNull()?.index ?: 0
                val desc = "Satélite ${Focos.horaTxt(f.hora)}, confianza ${f.conf}"
                val err = vm.sendWaypoint(f.lat, f.lon, "Foco de calor", desc, 0x1F525, System.currentTimeMillis() / 1000 + 12 * 3600, canal)
                msg = err ?: "Compartido con el grupo (vence en 12 h)"
            }) { Text("Compartir con el grupo") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cerrar") } },
    )
}
