package io.github.protohommer.meshpaper.whiplash

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import io.github.protohommer.meshpaper.MeshViewModel
import io.github.protohommer.meshpaper.mesh.PhoneLocation
import io.github.protohommer.meshpaper.ui.HudLabel
import io.github.protohommer.meshpaper.ui.HudPanel
import io.github.protohommer.meshpaper.ui.HudStat

/**
 * Capa para dibujar con el dedo sobre el mapa. Mientras está, el mapa no se mueve: se dibuja un
 * trazo y al levantar el dedo se entregan los puntos de pantalla.
 */
@Composable
fun DibujoCapa(tipo: Char, color: Int, onListo: (List<Offset>) -> Unit) {
    val trazo = remember { mutableStateListOf<Offset>() }
    Box(
        Modifier.fillMaxSize().pointerInput(tipo) {
            detectDragGestures(
                onDragStart = { trazo.clear(); trazo.add(it) },
                onDrag = { ch, _ -> trazo.add(ch.position); ch.consume() },
                onDragEnd = { if (trazo.size >= 3) onListo(trazo.toList()); trazo.clear() },
                onDragCancel = { trazo.clear() },
            )
        },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            if (trazo.size < 2) return@Canvas
            val p = Path().apply {
                moveTo(trazo[0].x, trazo[0].y)
                for (i in 1 until trazo.size) lineTo(trazo[i].x, trazo[i].y)
                if (tipo == Formas.ZONA) close()
            }
            val c = Color(color)
            if (tipo == Formas.ZONA) drawPath(p, c.copy(alpha = 0.2f))
            drawPath(p, c, style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** Barra de arriba mientras se dibuja: qué dibujar, color y salir. */
@Composable
fun DibujoBarra(tipo: Char, color: Int, modifier: Modifier, onTipo: (Char) -> Unit, onColor: (Int) -> Unit, onSalir: () -> Unit) {
    HudPanel(modifier.width(300.dp), title = "Dibujar · pasá el dedo", onClose = onSalir, padding = androidx.compose.foundation.layout.PaddingValues(10.dp)) {
        androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = tipo == Formas.RUTA, onClick = { onTipo(Formas.RUTA) }, label = { Text("Ruta") })
            FilterChip(selected = tipo == Formas.ZONA, onClick = { onTipo(Formas.ZONA) }, label = { Text("Zona") })
            TextButton(onClick = { onColor((color + 1) % Formas.COLORES.size) }) {
                Text("● ${Formas.NOMBRES_COLOR[color]}", color = Color(Formas.COLORES[color]), softWrap = false)
            }
        }
    }
}

private val VENCE = listOf("Nunca" to 0L, "1 h" to 3600L, "6 h" to 21_600L, "1 día" to 86_400L, "1 sem" to 604_800L)

/** Nombre, vencimiento y grupo de lo que se acaba de dibujar. */
@Composable
fun FormaDialog(
    vm: MeshViewModel, tipo: Char, color: Int, puntos: List<Pair<Double, Double>>,
    onDone: () -> Unit,
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var nombre by remember { mutableStateOf(if (tipo == Formas.RUTA) "Ruta" else "Zona") }
    var vence by remember { mutableIntStateOf(3) }
    val grupos = remember { vm.privateGroups() }
    var canal by remember { mutableIntStateOf(grupos.firstOrNull()?.index ?: 0) }
    var aviso by remember { mutableStateOf<String?>(null) }
    val cerrada = tipo == Formas.ZONA

    fun crear(): Formas.Forma {
        val secs = VENCE[vence].second
        return Formas.Forma(
            Formas.nuevoId(), tipo, color, nombre.trim().ifEmpty { if (cerrada) "Zona" else "Ruta" },
            vm.myNodeNum.value ?: 0, Formas.simplificar(puntos, 0.000005, cerrada),
            if (secs == 0L) 0L else System.currentTimeMillis() / 1000 + secs, System.currentTimeMillis() / 1000,
        )
    }

    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(if (cerrada) "Nueva zona" else "Nueva ruta") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                HudLabel(
                    if (cerrada) "Área ${Formas.areaTexto(Formas.areaM2(puntos))} · perímetro ${PhoneLocation.formatDistance(Formas.largoM(puntos, true).toFloat())}"
                    else "Largo ${PhoneLocation.formatDistance(Formas.largoM(puntos, false).toFloat())}",
                    maxLines = 2,
                )
                OutlinedTextField(value = nombre, singleLine = true, label = { Text("Nombre") }, onValueChange = { nombre = it.take(30) })
                HudLabel("Vence")
                @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    VENCE.forEachIndexed { i, (l, _) -> FilterChip(selected = vence == i, onClick = { vence = i }, label = { Text(l, softWrap = false) }) }
                }
                if (grupos.size > 1) {
                    HudLabel("Para qué grupo")
                    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                    androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (g in grupos) FilterChip(selected = canal == g.index, onClick = { canal = g.index }, label = { Text(g.settings.name, softWrap = false) })
                    }
                }
                if (grupos.isEmpty()) HudLabel("Sin grupo privado: sale por el canal principal.", maxLines = 2)
                aviso?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                // Sale en formato TAK (puerto 78): la ven otros Calandria y los que van con ATAK.
                val f0 = crear()
                val pq = Tak.paquete(f0, vm.owner.value?.shortName ?: "Calandria")
                if (pq == null) { aviso = "No entra en un paquete: dibujala más simple."; return@TextButton }
                val err = vm.sendTak(pq.first, canal)
                Formas.agregar(ctx, pq.second.copy(enviada = err == null))
                TakServer.cot(Tak.xml(pq.second, vm.owner.value?.shortName ?: "Calandria"))
                if (err == null) onDone() else aviso = err
            }) { Text("Mandar al grupo") }
        },
        dismissButton = {
            TextButton(onClick = { Formas.agregar(ctx, crear()); onDone() }) { Text("Sólo acá") }
        },
    )
}

/** Ficha de una ruta o zona tocada en el mapa. */
@Composable
fun FormaCard(
    vm: MeshViewModel, f: Formas.Forma, autor: String, mia: Boolean, modifier: Modifier,
    onRumbo: () -> Unit, onClose: () -> Unit,
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val cerrada = f.tipo == Formas.ZONA
    HudPanel(modifier.width(300.dp), title = if (cerrada) "Zona" else "Ruta", accent = Color(f.argb), onClose = onClose) {
        Text(f.nombre, style = MaterialTheme.typography.titleMedium)
        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            HudStat("De", autor)
            if (cerrada) {
                HudStat("Área", Formas.areaTexto(Formas.areaM2(f.puntos)))
                HudStat("Perímetro", PhoneLocation.formatDistance(Formas.largoM(f.puntos, true).toFloat()))
            } else HudStat("Largo", PhoneLocation.formatDistance(Formas.largoM(f.puntos, false).toFloat()))
            HudStat("Vence", if (f.vence == 0L) "nunca" else java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.US).format(java.util.Date(f.vence * 1000)))
        }
        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
        androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = {
                if (mia && f.enviada) Tak.paqueteBorrar(f)?.let { vm.sendTak(it, vm.privateGroups().firstOrNull()?.index ?: 0) }
                Formas.quitar(ctx, f.id); onClose()
            }) { Text(if (mia) "BORRAR" else "OCULTAR", color = MaterialTheme.colorScheme.error, softWrap = false) }
            TextButton(onClick = onRumbo) { Text(if (cerrada) "Rumbo al centro" else "Rumbo al inicio", softWrap = false) }
            TextButton(onClick = onClose) { Text("Cerrar", softWrap = false) }
        }
    }
}
