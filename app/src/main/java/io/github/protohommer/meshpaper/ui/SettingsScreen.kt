package io.github.protohommer.meshpaper.ui

import android.location.Location
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.protohommer.meshpaper.MeshViewModel
import io.github.protohommer.meshpaper.NodeEdits
import io.github.protohommer.meshpaper.mesh.Group
import io.github.protohommer.meshpaper.mesh.PositionShare
import io.github.protohommer.meshpaper.mesh.Range
import io.github.protohommer.meshpaper.mesh.Regions
import io.github.protohommer.meshpaper.mesh.Hardware
import io.github.protohommer.meshpaper.ui.theme.HudCyan
import io.github.protohommer.meshpaper.ui.theme.HudLine
import io.github.protohommer.meshpaper.ui.theme.HudSurface
import io.github.protohommer.meshpaper.ui.theme.HudTextDim
import io.github.protohommer.meshpaper.ui.theme.SigFair
import io.github.protohommer.meshpaper.ui.theme.SigWeak
import org.meshtastic.proto.ChannelProtos.Channel
import org.meshtastic.proto.ConfigProtos.Config.DeviceConfig
import org.meshtastic.proto.ConfigProtos.Config.DeviceConfig.RebroadcastMode
import org.meshtastic.proto.ConfigProtos.Config.DeviceConfig.Role
import org.meshtastic.proto.ConfigProtos.Config.LoRaConfig
import org.meshtastic.proto.ConfigProtos.Config.LoRaConfig.ModemPreset
import org.meshtastic.proto.ConfigProtos.Config.LoRaConfig.RegionCode
import org.meshtastic.proto.ConfigProtos.Config.PositionConfig
import org.meshtastic.proto.MeshProtos
import java.util.Locale
import kotlin.math.pow
import kotlin.math.roundToInt

/** Secciones de Ajustes. */
private enum class SettingsTab(val label: String) { NODE("Nodo"), LORA("LoRa"), APP("App"), ABOUT("Acerca de") }

/** Ajustes en pestañas: el nodo (nombre, rol, posición…), su radio LoRa, la app y Acerca de. */
@Composable
fun SettingsScreen(vm: MeshViewModel, connected: Boolean = true) {
    val owner by vm.owner.collectAsState()
    val device by vm.deviceConfig.collectAsState()
    val pos by vm.positionConfig.collectAsState()
    val lora by vm.lora.collectAsState()
    val channels by vm.channels.collectAsState()
    val phoneFix by vm.myFix.collectAsState()
    val here = phoneFix?.let { it.latitude to it.longitude }
    val o = owner; val d = device; val p = pos; val l = lora
    val ready = connected && o != null && d != null && p != null && l != null && channels.isNotEmpty()
    // Sin nodo arranca en App (mapas sin conexión, etc.): lo del nodo no se puede ver.
    var tabName by rememberSaveable { mutableStateOf(if (connected) SettingsTab.NODE.name else SettingsTab.APP.name) }
    val tab = SettingsTab.valueOf(tabName)
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp)) {
            HudHeader("Ajustes")
            SettingsTabs(tab) { tabName = it.name }
        }
        when (tab) {
            SettingsTab.APP -> ScrollPanels {
                if (io.github.protohommer.meshpaper.BuildConfig.BETA) io.github.protohommer.meshpaper.whiplash.WhiplashPanel(vm)
                AppearancePanel()
                MeasurementsPanel(vm)
                OfflineMapsPanel()
                RoutesPanel(here)
            }
            SettingsTab.ABOUT -> ScrollPanels { AboutPanels() }
            SettingsTab.NODE, SettingsTab.LORA ->
                if (ready) SettingsContent(vm, o!!, d!!, p!!, l!!, channels, tab)
                else ScrollPanels {
                    Text(
                        if (connected) "Leyendo la configuración del nodo…" else "Conectá un nodo para ver y cambiar sus ajustes.",
                        color = HudTextDim,
                    )
                }
        }
    }
}

@Composable
private fun ScrollPanels(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        content()
        Spacer(Modifier.height(8.dp))
    }
}

/** Fila de pestañas, con el estilo de la barra de abajo (texto y raya cian en la elegida). */
@Composable
private fun SettingsTabs(tab: SettingsTab, onSelect: (SettingsTab) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        for (t in SettingsTab.entries) {
            val sel = t == tab
            Column(
                Modifier.weight(1f).clickable { onSelect(t) }.padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    t.label.uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (sel) HudCyan else HudTextDim,
                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1, softWrap = false,
                )
                Spacer(Modifier.height(4.dp))
                Box(Modifier.fillMaxWidth(0.7f).height(2.dp).background(if (sel) HudCyan else Color.Transparent))
            }
        }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(HudLine))
}

/** Versión, actualizaciones, qué es la app y licencias. */
@Composable
private fun AboutPanels() {
    Column(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("CalandriApp", style = MaterialTheme.typography.titleMedium, color = HudCyan)
        HudLabel("versión ${appVersion()}")
        val uri = androidx.compose.ui.platform.LocalUriHandler.current
        Text(
            "Software libre (GPL-3.0) · código en github.com/proto-hommer/calandriapp",
            Modifier.padding(top = 4.dp).clickable { uri.openUri(SOURCE_URL) },
            style = MaterialTheme.typography.bodySmall, color = HudCyan,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
    UpdatesPanel()
    HudPanel(Modifier.fillMaxWidth(), title = "Información") {
        Text("powered by Meshtastic®", style = MaterialTheme.typography.bodySmall)
        Text(
            "Meshtastic® es una marca registrada de Meshtastic LLC. Los componentes de software de " +
                "Meshtastic se publican bajo distintas licencias; ver GitHub para más detalles. " +
                "CalandriApp es una app independiente: no es la app oficial ni está patrocinada " +
                "ni respaldada por el proyecto Meshtastic. Sin garantía: se usa bajo tu propio riesgo.",
            style = MaterialTheme.typography.bodySmall, color = HudTextDim,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
    HudPanel(Modifier.fillMaxWidth(), title = "Licencias") {
        for ((what, license) in LICENSES) {
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                Text(what, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                Text(license, style = MaterialTheme.typography.bodySmall, color = HudTextDim)
            }
        }
        Note("Datos del mapa © colaboradores de OpenStreetMap, disponibles bajo la licencia ODbL (openstreetmap.org/copyright).")
    }
}

@Composable
private fun SettingsContent(
    vm: MeshViewModel,
    owner: MeshProtos.User,
    device: DeviceConfig,
    pos: PositionConfig,
    lora: LoRaConfig,
    channels: Map<Int, Channel>,
    tab: SettingsTab,
) {
    val meta by vm.metadata.collectAsState()
    val me by vm.myNodeNum.collectAsState()
    val nodes by vm.nodes.collectAsState()
    val fix by vm.myFix.collectAsState()
    val myNode = me?.let { nodes[it] }

    // ---- estado editable (se reinicia cuando el nodo manda la config de nuevo) ----
    var longName by remember(owner) { mutableStateOf(owner.longName) }
    var shortName by remember(owner) { mutableStateOf(owner.shortName) }
    var role by remember(device) { mutableStateOf(device.role) }
    var rebroadcast by remember(device) { mutableStateOf(device.rebroadcastMode) }
    var fixed by remember(pos) { mutableStateOf(pos.fixedPosition) }
    val curLat = if (pos.fixedPosition) myNode?.lat else null
    val curLon = if (pos.fixedPosition) myNode?.lon else null
    var latText by remember(pos, curLat) { mutableStateOf(curLat?.let { "%.6f".format(Locale.US, it) } ?: "") }
    var lonText by remember(pos, curLon) { mutableStateOf(curLon?.let { "%.6f".format(Locale.US, it) } ?: "") }
    var altitude by remember(pos) { mutableStateOf<Int?>(null) }
    var posSecs by remember(pos) { mutableIntStateOf(pos.positionBroadcastSecs) }
    var smart by remember(pos) { mutableStateOf(pos.positionBroadcastSmartEnabled) }
    var smartDist by remember(pos) { mutableIntStateOf(pos.broadcastSmartMinimumDistance) }
    var smartSecs by remember(pos) { mutableIntStateOf(pos.broadcastSmartMinimumIntervalSecs) }
    var preset by remember(lora) { mutableStateOf(lora.modemPreset) }
    var slot by remember(lora) { mutableIntStateOf(lora.channelNum) }
    var hops by remember(lora) { mutableIntStateOf(lora.hopLimit) }
    // Radio en modo manual (use_preset apagado): el botón del aviso lo vuelve a poner en preset.
    var fixPreset by remember(lora) { mutableStateOf(false) }
    var txPower by remember(lora) { mutableIntStateOf(lora.txPower) }
    var precision by remember(channels) {
        mutableStateOf(channels.mapValues { it.value.settings.moduleSettings.positionPrecision })
    }
    var primary by remember(channels) { mutableIntStateOf(0) }
    var confirm by remember { mutableStateOf<NodeEdits?>(null) }
    var askReboot by remember { mutableStateOf(false) }
    var askForget by remember { mutableStateOf(false) }
    var askGhosts by remember { mutableStateOf(false) }

    // ---- validación y armado de los cambios ----
    val longOk = longName.isNotBlank() && longName.toByteArray().size <= MAX_LONG_NAME
    val shortOk = shortName.isNotBlank() && shortName.toByteArray().size <= MAX_SHORT_NAME
    val lat = latText.replace(',', '.').toDoubleOrNull()?.takeIf { it in -90.0..90.0 && it != 0.0 }
    val lon = lonText.replace(',', '.').toDoubleOrNull()?.takeIf { it in -180.0..180.0 && it != 0.0 }
    val fixedOk = !fixed || (lat != null && lon != null)
    val valid = longOk && shortOk && fixedOk

    val edits = run {
        val newOwner = if (longName != owner.longName || shortName != owner.shortName)
            owner.toBuilder().setLongName(longName.trim()).setShortName(shortName.trim()).build() else null
        val newDevice = device.toBuilder().setRole(role).setRebroadcastMode(rebroadcast).build()
            .takeIf { it != device }
        val newPos = pos.toBuilder()
            .setFixedPosition(fixed)
            .setPositionBroadcastSecs(posSecs)
            .setPositionBroadcastSmartEnabled(smart)
            .setBroadcastSmartMinimumDistance(smartDist)
            .setBroadcastSmartMinimumIntervalSecs(smartSecs)
            .build().takeIf { it != pos }
        val movedFix = fixed && lat != null && lon != null &&
            (!pos.fixedPosition || curLat == null || curLon == null ||
                (lat * 1e7).roundToInt() != (curLat * 1e7).roundToInt() ||
                (lon * 1e7).roundToInt() != (curLon * 1e7).roundToInt())
        val newFix = if (movedFix) MeshProtos.Position.newBuilder()
            .setLatitudeI((lat!! * 1e7).roundToInt())
            .setLongitudeI((lon!! * 1e7).roundToInt())
            .apply { altitude?.let { setAltitude(it) } }
            .setLocationSource(MeshProtos.Position.LocSource.LOC_MANUAL)
            .build() else null
        val newLora = lora.toBuilder().setModemPreset(preset).setChannelNum(slot).setHopLimit(hops).setTxPower(txPower)
            .apply { if (preset != lora.modemPreset || fixPreset) setUsePreset(true) }
            .build().takeIf { it != lora }
        NodeEdits(
            owner = newOwner, device = newDevice, position = newPos, fixed = newFix,
            removeFixed = pos.fixedPosition && !fixed, lora = newLora,
            channels = editedChannels(channels, precision, primary),
        )
    }

    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (tab == SettingsTab.NODE) {
            // ---------- Enlace ----------
            HudPanel(Modifier.fillMaxWidth(), title = "Enlace") {
                Text(
                    "Conectado a ${owner.shortName.ifEmpty { owner.id }}" + owner.longName.takeIf { it.isNotEmpty() }?.let { " · $it" }.orEmpty(),
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(6.dp))
                LinkActions(vm)
            }

            // ---------- Identidad ----------
            HudPanel(Modifier.fillMaxWidth(), title = "Identidad") {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    HudStat("Id", owner.id.ifEmpty { me?.let { "!%08x".format(it) } ?: "—" })
                    val calandria by vm.calandria.collectAsState()
                    val cal = me?.let { calandria[it] }
                    HudStat("Placa", boardName(cal, owner.hwModel) ?: Hardware.name(owner.hwModel), Modifier.weight(1f, fill = false))
                    meta?.firmwareVersion?.takeIf { it.isNotEmpty() }?.let { HudStat("Firmware", it.substringBeforeLast('.')) }
                }
                firmwareWarning(meta?.firmwareVersion)?.let { Warn(it, SigWeak) }
                me?.let { vm.calandria.collectAsState().value[it] }?.let { CalandriaFirmware(it) }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = longName,
                    onValueChange = { longName = it.fitBytes(MAX_LONG_NAME) },
                    label = { Text("Nombre largo") },
                    singleLine = true,
                    isError = !longOk,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = shortName,
                    onValueChange = { shortName = it.fitBytes(MAX_SHORT_NAME) },
                    label = { Text("Nombre corto (hasta 4)") },
                    singleLine = true,
                    isError = !shortOk,
                    modifier = Modifier.fillMaxWidth(),
                )
                Note("El corto es el que se ve en el mapa y en la pantalla de los otros nodos.")
            }

            // ---------- Rol ----------
            HudPanel(Modifier.fillMaxWidth(), title = "Rol") {
                Select("Qué hace el nodo", role, ROLES.map { it.first }, { roleName(it) }, { r -> ROLES.first { it.first == r }.second }) { role = it }
                Note(ROLES.firstOrNull { it.first == role }?.second ?: "")
                if (role != device.role && role in io.github.protohommer.meshpaper.BLUETOOTH_OFF_ROLES) Warn(
                    "Como router, el nodo apaga el Bluetooth apenas no hay un teléfono conectado (así funciona " +
                        "Meshtastic en estas placas, para ahorrar batería). Después de guardar, ni esta app ni la " +
                        "oficial se van a poder conectar. Para volverlo a Cliente: desde su pantalla (Menú → " +
                        "Node Config → Device → Role → Client) o por USB.",
                    SigWeak,
                )
                else if (role != device.role && role in WARN_ROLES) Warn("Este rol cambia también intervalos del nodo y lo marca como \"no recibe mensajes directos\".")
                if (role == Role.CLIENT_BASE) {
                    // Base repite como un router (con prioridad y sin gastar saltos) solo lo que viene de sus
                    // favoritos o va hacia ellos (FloodingRouter.cpp / NextHopRouter.cpp). Sin favoritos no gana nada.
                    val notFav = remember(nodes) { vm.groupNotFavorite() }
                    Note(
                        "Base le da prioridad a lo que viene de sus favoritos o va hacia ellos. Marcá como favoritos " +
                            "a los del grupo (acá abajo, o en la ficha de cada nodo: ☆ Fav). El Bluetooth sigue andando."
                    )
                    if (role == device.role) HudOutlinedButton(onClick = { vm.favoriteGroup() }, enabled = notFav.isNotEmpty()) {
                        Text(if (notFav.isEmpty()) "GRUPO EN FAVORITOS" else "MARCAR AL GRUPO COMO FAVORITOS (${notFav.size})")
                    }
                }
                Spacer(Modifier.height(8.dp))
                Select("Qué repite", rebroadcast, REBROADCAST.map { it.first }, { rebroadcastName(it) }, { m -> REBROADCAST.first { it.first == m }.second }) { rebroadcast = it }
                Note(REBROADCAST.firstOrNull { it.first == rebroadcast }?.second ?: "")
                if (rebroadcast == RebroadcastMode.NONE && role in listOf(Role.ROUTER, Role.ROUTER_LATE)) {
                    Warn("Un router no puede tener \"Nada\": el nodo lo va a dejar en \"Todo\".")
                }
            }

            // ---------- WiFi (solo si la placa tiene) ----------
            if (meta?.hasWifi == true) WifiPanel(vm)

            // ---------- Mensajes rápidos ----------
            CannedPanel(vm)

            // ---------- Posición ----------
            HudPanel(Modifier.fillMaxWidth(), title = "Posición") {
                Choice("Del GPS del nodo o del celular", !fixed) { fixed = false }
                Choice("Fija (cargada a mano)", fixed) { fixed = true }
                if (fixed) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = latText, onValueChange = { latText = it; altitude = null },
                            label = { Text("Latitud") }, singleLine = true, isError = lat == null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = lonText, onValueChange = { lonText = it; altitude = null },
                            label = { Text("Longitud") }, singleLine = true, isError = lon == null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    HudOutlinedButton(onClick = { fix?.let { useFix(it) { la, lo, alt -> latText = la; lonText = lo; altitude = alt } } }, enabled = fix != null) {
                        Text(if (fix != null) "USAR MI UBICACIÓN (±${fix!!.accuracy.toInt()} m)" else "SIN GPS EN EL CELU")
                    }
                    Note("Con posición fija el nodo ignora la del celular. Sirve para nodos que quedan quietos (una base, un repetidor).")
                } else {
                    // El firmware acepta la posición del celular mientras no sea fija; si la placa tiene GPS
                    // con señal, también usa la suya. La config no dice si el GPS existe de verdad.
                    Note(
                        "Si la placa tiene GPS, usa el suyo; además toma la del celular conectado " +
                            "(interruptor \"Tu posición al grupo\" en Nodos). Sin GPS, depende del celular."
                    )
                }
                Spacer(Modifier.height(8.dp))
                Select("Mandar la posición cada", posSecs, withCurrent(INTERVALS.map { it.first }, posSecs), { intervalName(it) }) { posSecs = it }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Difusión inteligente")
                        Note("Además, manda antes si se movió.")
                    }
                    Switch(checked = smart, onCheckedChange = { smart = it })
                }
                if (smart) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.weight(1f)) {
                            Select("Si se movió", smartDist, withCurrent(SMART_DISTANCES, smartDist), { if (it == 0) "por defecto" else "$it m" }) { smartDist = it }
                        }
                        Box(Modifier.weight(1f)) {
                            Select("Como mucho cada", smartSecs, withCurrent(SMART_INTERVALS, smartSecs), { intervalName(it) }) { smartSecs = it }
                        }
                    }
                }

                // ---- Ubicación por grupo ----
                Spacer(Modifier.height(12.dp))
                HudLabel("Ubicación por grupo")
                Note("A cada grupo le mostrás lo que elijas: la exacta, una aproximada (una zona) o nada.")
                val edited = channels.mapValues { (i, ch) ->
                    val want = precision[i] ?: return@mapValues ch
                    ch.toBuilder().setSettings(ch.settings.toBuilder().setModuleSettings(
                        ch.settings.moduleSettings.toBuilder().setPositionPrecision(want))).build()
                }
                for ((i, ch) in channels.toSortedMap()) {
                    if (ch.role == Channel.Role.DISABLED) continue
                    val st = ch.settings
                    val public = !Group.isPrivate(st)
                    val prec = precision[i] ?: 0
                    val options = if (public) GROUP_PRECISIONS.filter { it == 0 || it <= PositionShare.MAX_PUBLIC_BITS } else GROUP_PRECISIONS
                    Select(
                        st.name.ifEmpty { presetName(lora.modemPreset) } + if (public) " · público, lo ve cualquiera" else " · grupo privado",
                        prec, withCurrent(options, prec), { groupPrecisionName(it) },
                    ) { precision = precision + (i to it) }
                    if (public && prec > PositionShare.MAX_PUBLIC_BITS) {
                        Warn("En un canal público el nodo no manda más fino que ${groupPrecisionName(PositionShare.MAX_PUBLIC_BITS)}.")
                    }
                }
                val byNode = PositionShare.nodeChannel(edited)
                val byApp = PositionShare.appChannels(edited)
                val name = { i: Int -> edited[i]?.settings?.name?.ifEmpty { presetName(lora.modemPreset) } ?: "canal $i" }
                when {
                    byNode == null -> Note("No le mandás la ubicación a ningún grupo.")
                    byApp.isEmpty() -> Note("La manda el nodo solo, por ${name(byNode)}.")
                    else -> Note(
                        "Por ${name(byNode)} la manda el nodo solo. A ${byApp.keys.joinToString(", ") { name(it) }} " +
                            "se la manda la app mientras está conectada al nodo (el nodo manda por un solo canal); " +
                            "el nodo la redondea según lo que elegiste para cada uno."
                    )
                }
            }

            // ---------- Administradores (administración a distancia) ----------
            AdminsPanel(vm)

            // ---------- Mantenimiento ----------
            HudPanel(Modifier.fillMaxWidth(), title = "Mantenimiento") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HudOutlinedButton(onClick = { askReboot = true }) { Text("Reiniciar") }
                    HudOutlinedButton(onClick = { askForget = true }) { Text("Olvidar nodos") }
                }
                Note("Olvidar nodos borra la lista de nodos conocidos (deja los favoritos) y reinicia el nodo.")
                val ghosts = remember(nodes) { vm.ghostNodes() }
                HudOutlinedButton(onClick = { askGhosts = true }, enabled = ghosts.isNotEmpty()) {
                    Text(if (ghosts.isEmpty()) "SIN FANTASMAS" else "LIMPIAR FANTASMAS (${ghosts.size})")
                }
                Note(
                    "Fantasmas: nodos repetidos con el mismo nombre (queda el más reciente; pasa al reflashear o " +
                        "cambiar de placa) y los que no se oyen hace más de ${io.github.protohommer.meshpaper.GHOST_STALE_DAYS} días, " +
                        "salvo favoritos e ignorados. " +
                        "Se borran solo de este nodo, sin reiniciar. Los demás nodos de la zona tienen su propia " +
                        "lista: ninguno puede borrar la de otro."
                )
            }
            }

            if (tab == SettingsTab.LORA) {
            // ---------- Radio ----------
            HudPanel(Modifier.fillMaxWidth(), title = "Radio") {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    HudStat("Región", lora.region.name)
                    HudStat("Frecuencia", frequencyText(lora.region, preset, slot) ?: "—")
                }
                Spacer(Modifier.height(8.dp))
                Select("Preset (velocidad / alcance)", preset, withCurrent(presetsFor(lora.region), preset), { presetName(it) }) { preset = it }
                // Con "usar preset" apagado, el firmware llama "Custom" a los canales sin nombre (el
                // público): su clave ya no coincide con LongFast y el nodo deja de ver a los ajenos.
                // Pasa, p. ej., al editar la radio a mano desde la app oficial de iOS.
                if (!lora.usePreset && !fixPreset && preset == lora.modemPreset) {
                    Warn(
                        "La radio está en modo manual: el canal público queda como \"Custom\" en vez de " +
                            "\"${presetName(preset)}\", así que este nodo no ve a los nodos ajenos ni lee el canal público.",
                        SigWeak,
                    )
                    TextButton(onClick = { fixPreset = true }) { Text("USAR EL PRESET ${presetName(preset).uppercase()}") }
                } else if (fixPreset) {
                    Note("Se guarda con el preset ${presetName(preset)} (tocá GUARDAR). El nodo se reinicia.")
                }
                val slots = slotCount(lora.region, preset)
                if (slots != null) {
                    Select("Canal de frecuencia (slot)", slot, (0..slots).toList(), { s ->
                        if (s == 0) "automático (sale del nombre del canal principal)"
                        else "slot $s · ${frequencyText(lora.region, preset, s)}"
                    }) { slot = it }
                } else {
                    OutlinedTextField(
                        value = slot.toString(), onValueChange = { slot = it.filter(Char::isDigit).take(3).toIntOrNull() ?: 0 },
                        label = { Text("Canal de frecuencia (slot, 0 = automático)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) {
                        Select("Saltos", hops, (1..7).toList(), { "$it" }) { hops = it }
                    }
                    Box(Modifier.weight(1f)) {
                        Select("Potencia", txPower, withCurrent(txPowersFor(lora.region), txPower), { if (it == 0) "máxima" else "$it dBm" }) { txPower = it }
                    }
                }
                if (preset != lora.modemPreset || slot != lora.channelNum) {
                    Warn("Con otro preset o slot, este nodo deja de oír a los que no tengan lo mismo: el grupo y la malla de tu zona tienen que usar el mismo preset y slot.")
                }
            }

            // ---------- Canales ----------
            HudPanel(Modifier.fillMaxWidth(), title = "Canales") {
                val private0 = channels[0]?.settings?.let(Group::isPrivate) == true
                val privateOther = channels.entries.firstOrNull { it.key != 0 && Group.isPrivate(it.value.settings) }
                if (!private0 && privateOther != null && primary == 0) {
                    Warn("El canal privado no es el principal: el nombre, la batería y la posición de este nodo salen por el público.")
                }
                for ((i, ch) in channels.toSortedMap()) {
                    val s = ch.settings
                    val shownIndex = when (i) { primary -> 0; 0 -> primary; else -> i }
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                s.name.ifEmpty { presetName(lora.modemPreset) },
                                fontWeight = if (shownIndex == 0) FontWeight.Bold else FontWeight.Normal,
                            )
                            HudLabel(
                                (if (shownIndex == 0) "principal" else "secundario $shownIndex") + " · " + when {
                                    Group.isPrivate(s) -> "privado"
                                    s.psk.size() == 1 -> "público"
                                    s.psk.isEmpty -> "sin cifrar"
                                    else -> "clave propia"
                                },
                                color = if (Group.isPrivate(s)) HudCyan else HudTextDim,
                            )
                        }
                        if (i != 0 && shownIndex != 0) {
                            TextButton(onClick = { primary = i }) { Text("Hacer principal") }
                        } else if (i != 0) {
                            TextButton(onClick = { primary = 0 }) { Text("Deshacer") }
                        }
                    }
                    HudLabel("Ubicación: " + groupPrecisionName(precision[i] ?: 0) + " (se cambia en Nodo → Posición)", maxLines = 2)
                }
                if (primary != 0 && lora.channelNum == 0) {
                    Warn("El slot está en automático: cambiar el principal cambia la frecuencia. Fijá el slot en Radio.")
                }
                Note("El nombre y la clave de los canales se cambian en la pestaña Grupo.")
            }

            }
            Spacer(Modifier.height(8.dp))
        }

        // ---------- barra de guardar ----------
        Column(Modifier.fillMaxWidth().background(HudSurface)) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(HudLine))
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    when {
                        !valid -> "Revisá los campos en rojo"
                        edits.isEmpty -> "Sin cambios"
                        else -> "Cambios: " + changedSections(edits).joinToString(", ")
                    },
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (!valid) SigWeak else HudTextDim,
                    maxLines = 2,
                )
                HudButton(onClick = { confirm = edits }, enabled = valid && !edits.isEmpty) { Text("Guardar") }
            }
        }
    }

    confirm?.let { e ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("Guardar en el nodo") },
            text = { Text("Se cambia: ${changedSections(e).joinToString(", ")}.\n\nEl nodo guarda y se reinicia; la app se vuelve a conectar sola.") },
            confirmButton = { TextButton(onClick = { vm.saveNodeSettings(e); confirm = null }) { Text("Guardar") } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancelar") } },
        )
    }
    if (askReboot) {
        AlertDialog(
            onDismissRequest = { askReboot = false },
            title = { Text("Reiniciar el nodo") },
            text = { Text("Se corta el Bluetooth unos segundos y la app se vuelve a conectar sola.") },
            confirmButton = { TextButton(onClick = { vm.rebootNode(); askReboot = false }) { Text("Reiniciar") } },
            dismissButton = { TextButton(onClick = { askReboot = false }) { Text("Cancelar") } },
        )
    }
    if (askGhosts) {
        val ghosts = vm.ghostNodes()
        AlertDialog(
            onDismissRequest = { askGhosts = false },
            title = { Text("Limpiar fantasmas") },
            text = {
                Text(
                    "Se olvidan ${ghosts.size} nodos: " +
                        ghosts.joinToString(", ") { it.shortName.ifEmpty { it.id } } +
                        ". Si alguno sigue activo, vuelve a aparecer cuando transmita."
                )
            },
            confirmButton = { TextButton(onClick = { vm.forgetSome(ghosts.map { it.num }); askGhosts = false }) { Text("Limpiar") } },
            dismissButton = { TextButton(onClick = { askGhosts = false }) { Text("Cancelar") } },
        )
    }
    if (askForget) {
        AlertDialog(
            onDismissRequest = { askForget = false },
            title = { Text("Olvidar nodos") },
            text = { Text("El nodo borra su lista de nodos conocidos (menos los favoritos) y se reinicia. Los va a ir conociendo de nuevo a medida que los oiga.") },
            confirmButton = { TextButton(onClick = { vm.forgetNodes(); askForget = false }) { Text("Olvidar") } },
            dismissButton = { TextButton(onClick = { askForget = false }) { Text("Cancelar") } },
        )
    }
}

// ---------- piezas de UI ----------

@Composable
internal fun <T> Select(
    label: String,
    value: T,
    options: List<T>,
    text: (T) -> String,
    detail: ((T) -> String?)? = null,
    onSelect: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Column(Modifier.padding(top = 4.dp)) {
        HudLabel(label)
        Spacer(Modifier.height(2.dp))
        Box {
            Row(
                Modifier.fillMaxWidth().border(1.dp, HudLine, HudButtonShape).clickable { open = true }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text(value), Modifier.weight(1f), maxLines = 1)
                Text("▾", color = HudCyan)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                for (o in options) {
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(text(o), fontWeight = if (o == value) FontWeight.Bold else FontWeight.Normal)
                                detail?.invoke(o)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = HudTextDim) }
                            }
                        },
                        onClick = { onSelect(o); open = false },
                    )
                }
            }
        }
    }
}

@Composable
private fun Choice(text: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = onClick)
        Text(text)
    }
}

/**
 * Red WiFi del nodo. Aparte del "Guardar" general: prenderlo apaga el Bluetooth, así que va con su
 * propia confirmación. La clave nunca se muestra; vacía = queda la que tiene.
 */
@Composable
private fun WifiPanel(vm: MeshViewModel) {
    val net by vm.networkConfig.collectAsState()
    val me by vm.myNodeNum.collectAsState()
    val calandria by vm.calandria.collectAsState()
    val isCalandria = me?.let { it in calandria } == true
    val cur = net
    var ssid by remember(cur) { mutableStateOf(cur?.wifiSsid.orEmpty()) }
    var psk by remember(cur) { mutableStateOf("") }
    var askOn by remember { mutableStateOf(false) }
    val hasPsk = !cur?.wifiPsk.isNullOrEmpty()
    val on = cur?.wifiEnabled == true
    val ssidOk = ssid.isNotBlank() && ssid.toByteArray().size <= 32
    val pskOk = psk.isEmpty() || psk.toByteArray().size in 8..63
    val changed = cur != null && (ssid.trim() != cur.wifiSsid || psk.isNotEmpty())

    HudPanel(Modifier.fillMaxWidth(), title = "WiFi") {
        Note(
            when {
                cur == null -> "Todavía no llegó la configuración de red del nodo."
                on -> "Prendido · red ${cur.wifiSsid.ifEmpty { "(sin red)" }}"
                cur.wifiSsid.isNotEmpty() -> "Apagado · red cargada: ${cur.wifiSsid}"
                else -> "Apagado · sin red cargada"
            }
        )
        OutlinedTextField(
            value = ssid, onValueChange = { ssid = it.take(32) },
            label = { Text("Red (nombre)") }, singleLine = true, isError = ssid.isNotEmpty() && !ssidOk,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = psk, onValueChange = { psk = it.take(63) },
            label = { Text(if (hasPsk) "Clave (vacía = la que ya tiene)" else "Clave") },
            singleLine = true, isError = !pskOk,
            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth(),
        )
        if (!pskOk) Warn("La clave de WiFi tiene entre 8 y 63 caracteres.")
        Note(
            "Hora por internet: con WiFi el nodo toma la hora de " +
                (cur?.ntpServer?.ifEmpty { null } ?: "meshtastic.pool.ntp.org") + "."
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HudOutlinedButton(
                onClick = { vm.saveWifi(ssid, psk, on) }, enabled = changed && ssidOk && pskOk,
                modifier = Modifier.weight(1f),
            ) { Text("GUARDAR RED", softWrap = false) }
            HudOutlinedButton(
                onClick = { if (on) vm.saveWifi(ssid, psk, false) else askOn = true },
                enabled = cur != null && (on || (ssidOk && pskOk && (hasPsk || psk.isNotEmpty()))),
                modifier = Modifier.weight(1f),
            ) { Text(if (on) "APAGAR WIFI" else "PRENDER WIFI", softWrap = false) }
        }
        Note("El WiFi es para una base en casa: mientras está prendido, el nodo no tiene Bluetooth.")
    }
    if (askOn) {
        AlertDialog(
            onDismissRequest = { askOn = false },
            title = { Text("¿Prender el WiFi?") },
            text = {
                Text(
                    "El nodo reinicia y se conecta a \"${ssid.trim()}\". Mientras tenga WiFi, el Bluetooth queda " +
                        "apagado: ni esta app ni la oficial se van a poder conectar.\n\n" +
                        if (isCalandria) "Para volver: en el MK1, Estado → WiFi → Apagar WiFi. Si no conecta en 3 minutos, " +
                            "el Inicio lo avisa y con un clic vuelve al Bluetooth. También: mantener BOOT al arrancar."
                        else "Para volver: apagalo desde la pantalla del nodo o por USB."
                )
            },
            confirmButton = { TextButton(onClick = { askOn = false; vm.saveWifi(ssid, psk, true) }) { Text("Prender") } },
            dismissButton = { TextButton(onClick = { askOn = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
internal fun Note(text: String) {
    if (text.isNotEmpty()) Text(text, style = MaterialTheme.typography.bodySmall, color = HudTextDim, modifier = Modifier.padding(top = 4.dp))
}

@Composable
internal fun Warn(text: String, color: Color = SigFair) {
    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.Top) {
        Text("▲", color = color, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = color)
    }
}

/** Noche (la de siempre), día (clara, para usar al sol) o automático (como el teléfono). */
@Composable
private fun AppearancePanel() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val system = androidx.compose.foundation.isSystemInDarkTheme()
    val mode = io.github.protohommer.meshpaper.ui.theme.Appearance.mode
    HudPanel(Modifier.fillMaxWidth(), title = "Apariencia") {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (m in io.github.protohommer.meshpaper.ui.theme.ThemeMode.entries) {
                androidx.compose.material3.FilterChip(
                    selected = mode == m,
                    onClick = {
                        io.github.protohommer.meshpaper.ui.theme.Appearance.set(ctx, m)
                        // El mapa acompaña: oscuro de noche, normal de día (se puede cambiar en CAPA).
                        val night = when (m) {
                            io.github.protohommer.meshpaper.ui.theme.ThemeMode.NIGHT -> true
                            io.github.protohommer.meshpaper.ui.theme.ThemeMode.DAY -> false
                            io.github.protohommer.meshpaper.ui.theme.ThemeMode.AUTO -> system
                        }
                        io.github.protohommer.meshpaper.map.MapTiles.setDarkMap(ctx, night)
                    },
                    label = { Text(m.label, softWrap = false) },
                )
            }
        }
        Text(
            when (mode) {
                io.github.protohommer.meshpaper.ui.theme.ThemeMode.NIGHT -> "Oscuro y sin brillos: ahorra batería en pantallas OLED. El cian sos vos, el naranja lo que pide atención."
                io.github.protohommer.meshpaper.ui.theme.ThemeMode.DAY -> "Claro, para leer al sol. Los mismos colores con el mismo significado."
                io.github.protohommer.meshpaper.ui.theme.ThemeMode.AUTO -> "Noche o día según el tema oscuro del teléfono."
            },
            style = MaterialTheme.typography.bodySmall, color = HudTextDim,
        )
    }
}

/** Código fuente de la app (la GPL-3.0 pide que esté disponible para quien la reciba). */
private const val SOURCE_URL = "https://github.com/proto-hommer/calandriapp"

/** Lo que la app incluye o usa, con su licencia. */
private val LICENSES = listOf(
    "Protobufs de Meshtastic" to "GPL-3.0",
    "osmdroid" to "Apache-2.0",
    "ZXing / zxing-android-embedded" to "Apache-2.0",
    "Haze (vidrio esmerilado)" to "Apache-2.0",
    "BRouter (motor de rutas)" to "MIT",
    "Protocol Buffers (lite)" to "BSD-3-Clause",
    "AndroidX y Jetpack Compose" to "Apache-2.0",
    "Kotlin y kotlinx.coroutines" to "Apache-2.0",
    "Space Grotesk (logo)" to "OFL-1.1",
    "Barlow (nombre en la intro)" to "OFL-1.1",
    "Datos de OpenStreetMap" to "ODbL",
    "Relieve SRTM (USGS, vía Terrain Tiles)" to "Dominio público",
)

@Composable
private fun appVersion(): String {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    return remember {
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "—"
    }
}

// ---------- datos ----------

private const val MAX_LONG_NAME = 39  // User.long_name max_size:40 (incluye el \0)
private const val MAX_SHORT_NAME = 4  // User.short_name max_size:5

/** Corta el texto para que entre en [max] bytes UTF-8 sin partir caracteres. */
private fun String.fitBytes(max: Int): String {
    var out = this
    while (out.toByteArray().size > max) out = out.dropLast(1)
    return out
}

private fun useFix(loc: Location, set: (String, String, Int?) -> Unit) {
    set(
        "%.6f".format(Locale.US, loc.latitude),
        "%.6f".format(Locale.US, loc.longitude),
        if (loc.hasAltitude()) loc.altitude.roundToInt() else null,
    )
}

/** Roles vigentes (sin los deprecados), en el orden en que conviene elegirlos. */
internal val ROLES: List<Pair<Role, String>> = listOf(
    Role.CLIENT to "Lo normal: manda y recibe, y repite lo que oye.",
    Role.CLIENT_MUTE to "No repite nada. Para un nodo pegado a otro del grupo, así no duplican.",
    Role.CLIENT_HIDDEN to "Transmite lo mínimo indispensable (sigilo o ahorro de batería).",
    Role.CLIENT_BASE to "Para un techo o altillo: repite como router lo de tus favoritos y como cliente lo demás.",
    Role.TRACKER to "Prioriza mandar la posición.",
    Role.SENSOR to "Prioriza mandar telemetría (sensores).",
    Role.ROUTER to "Infraestructura en un cerro o torre con muy buena cobertura. No para techos ni móviles.",
    Role.ROUTER_LATE to "Repite siempre, pero después de los demás. Para cubrir huecos.",
    Role.LOST_AND_FOUND to "Manda su ubicación como mensaje por el canal público cada 5 min. Solo para recuperarlo.",
    Role.TAK to "Para usar con ATAK; reduce los envíos de rutina.",
    Role.TAK_TRACKER to "Para ATAK: manda la posición seguido y reduce lo demás.",
)

internal val WARN_ROLES = setOf(Role.ROUTER, Role.ROUTER_LATE, Role.SENSOR, Role.TRACKER, Role.TAK_TRACKER)

internal fun roleName(r: Role): String = when (r) {
    Role.CLIENT -> "Cliente"
    Role.CLIENT_MUTE -> "Cliente mudo"
    Role.CLIENT_HIDDEN -> "Cliente oculto"
    Role.CLIENT_BASE -> "Base"
    Role.TRACKER -> "Rastreador"
    Role.SENSOR -> "Sensor"
    Role.ROUTER -> "Router"
    Role.ROUTER_LATE -> "Router tardío"
    Role.LOST_AND_FOUND -> "Objeto perdido"
    Role.TAK -> "TAK"
    Role.TAK_TRACKER -> "TAK rastreador"
    else -> r.name.lowercase().replace('_', ' ')
}

internal val REBROADCAST: List<Pair<RebroadcastMode, String>> = listOf(
    RebroadcastMode.ALL to "Repite todo, también lo de otras redes con la misma radio. Lo normal: ayuda a todos.",
    RebroadcastMode.LOCAL_ONLY to "Solo lo de sus propios canales; ignora redes ajenas.",
    RebroadcastMode.KNOWN_ONLY to "Como el anterior, y además solo de nodos que ya conoce.",
    RebroadcastMode.CORE_PORTNUMS_ONLY to "Solo lo básico: mensajes, posición, telemetría, nodos, waypoints.",
    RebroadcastMode.NONE to "No repite nada (como el cliente mudo).",
)

internal fun rebroadcastName(m: RebroadcastMode): String = when (m) {
    RebroadcastMode.ALL -> "Todo"
    RebroadcastMode.LOCAL_ONLY -> "Solo mis canales"
    RebroadcastMode.KNOWN_ONLY -> "Solo nodos conocidos"
    RebroadcastMode.CORE_PORTNUMS_ONLY -> "Solo lo básico"
    RebroadcastMode.NONE -> "Nada"
    else -> m.name.lowercase().replace('_', ' ')
}

internal val INTERVALS: List<Pair<Int, String>> = listOf(
    60 to "1 min", 120 to "2 min", 300 to "5 min", 600 to "10 min", 900 to "15 min",
    1800 to "30 min", 3600 to "1 h", 3 * 3600 to "3 h", 12 * 3600 to "12 h", 24 * 3600 to "24 h",
)
private val SMART_DISTANCES = listOf(10, 25, 50, 100, 250, 500)
private val SMART_INTERVALS = listOf(15, 30, 60, 120, 300, 600)

internal fun intervalName(s: Int): String = when {
    s == 0 -> "por defecto"
    s % 3600 == 0 -> "${s / 3600} h"
    s % 60 == 0 -> "${s / 60} min"
    else -> "$s s"
}

/** Ubicación por grupo: exacta, aproximada (de ≈ 90 m a ≈ 6 km) o apagada. 32 = exacta, 0 = no manda. */
private val GROUP_PRECISIONS = listOf(32, 19, 17, 16, 15, 14, 13, 0)

private fun groupPrecisionName(bits: Int): String = when {
    bits == 0 -> "apagada"
    bits >= 32 -> "exacta"
    else -> precisionName(bits).replaceFirstChar { it.uppercase() }.replace("Aproximada, ", "aproximada ")
}

private fun precisionName(bits: Int): String = when {
    bits == 0 -> "no manda la posición"
    bits >= 32 -> "exacta"
    else -> {
        // Tamaño de la celda N-S: 2^(32-bits) unidades de 1e-7 grados.
        val m = 2.0.pow(32 - bits) * 1e-7 * 111_320
        "aproximada, ≈ " + if (m >= 1000) "%.1f km".format(Locale.forLanguageTag("es-AR"), m / 1000) else "${m.roundToInt()} m"
    }
}

/** Presets que acepta el firmware en la región (perfiles de RadioInterface.cpp). */
private fun presetsFor(region: RegionCode): List<ModemPreset> = Regions.presets(region)

private fun presetName(p: ModemPreset): String = Regions.presetName(p)

private fun slotCount(region: RegionCode, p: ModemPreset): Int? = Regions.slotCount(region, p)

private fun frequencyText(region: RegionCode, p: ModemPreset, slot: Int): String? {
    if (slot == 0) return "automática"
    val mhz = Regions.frequencyMHz(region, p, slot) ?: return null
    return "%.3f MHz".format(Locale.forLanguageTag("es-AR"), mhz)
}

/** Potencias para elegir, hasta el máximo legal de la región (el firmware además lo limita al de la radio). */
internal fun txPowersFor(region: RegionCode): List<Int> {
    val max = Regions.band(region)?.maxDbm ?: 30
    return listOf(0) + listOf(30, 27, 24, 22, 20, 17, 14, 10, 7).filter { it <= max }
}

/** Avisos sobre el firmware del nodo: el formato es "2.7.26.54e0d8d". */
private fun firmwareWarning(version: String?): String? {
    val parts = version?.split('.')?.mapNotNull { it.toIntOrNull() } ?: return null
    if (parts.size < 2) return null
    val (major, minor) = parts
    return when {
        major < 2 || (major == 2 && minor < 3) ->
            "Firmware muy viejo: no informa los saltos y varias funciones no andan. Actualizalo (flasher.meshtastic.org)."
        major == 2 && minor < 5 ->
            "Firmware viejo: sin mensajes directos cifrados (PKI). Conviene actualizarlo (flasher.meshtastic.org)."
        else -> null
    }
}

/** Si el valor actual no está en la lista (lo puso otra app), lo agrega para no perderlo. */
internal fun <T> withCurrent(options: List<T>, current: T): List<T> =
    if (current in options) options else options + current

/** Canales que cambian: precisión por canal y, si se eligió otro principal, el intercambio con el 0. */
private fun editedChannels(channels: Map<Int, Channel>, precision: Map<Int, Int>, primary: Int): List<Channel> {
    val edited = channels.mapValues { (i, ch) ->
        val s = ch.settings
        val want = precision[i] ?: s.moduleSettings.positionPrecision
        if (want == s.moduleSettings.positionPrecision) ch
        else ch.toBuilder().setSettings(
            s.toBuilder().setModuleSettings(s.moduleSettings.toBuilder().setPositionPrecision(want))
        ).build()
    }
    val swapped = if (primary != 0 && edited[0] != null && edited[primary] != null) {
        val a = edited.getValue(0)
        val b = edited.getValue(primary)
        edited + (0 to a.toBuilder().setSettings(b.settings).build()) +
            (primary to b.toBuilder().setSettings(a.settings).build())
    } else edited
    return swapped.filter { (i, ch) -> ch != channels[i] }.values.sortedBy { it.index }
}

private fun changedSections(e: NodeEdits): List<String> = buildList {
    if (e.owner != null) add("nombre")
    if (e.device != null) add("rol")
    if (e.position != null || e.fixed != null || e.removeFixed) add("posición")
    if (e.lora != null) add("radio")
    if (e.channels.isNotEmpty()) add("canales")
}

/** Soltar el nodo conectado: para configurar otro, o para dejarlo libre para otra app. */
@Composable
fun LinkActions(vm: MeshViewModel, onDone: () -> Unit = {}) {
    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        HudButton(onClick = { vm.switchNode(); onDone() }) { Text("Cambiar de nodo", softWrap = false) }
        HudOutlinedButton(onClick = { vm.disconnect(); onDone() }) { Text("Desconectar", softWrap = false) }
    }
    Note("Cambiar de nodo lo suelta y busca los que hay cerca. Desconectar lo deja libre (por ejemplo, para la app oficial). El grupo y la configuración quedan guardados en cada nodo.")
}
