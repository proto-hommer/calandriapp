package io.github.protohommer.meshpaper.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.protohommer.meshpaper.BLUETOOTH_OFF_ROLES
import io.github.protohommer.meshpaper.MAX_ADMINS
import io.github.protohommer.meshpaper.MeshViewModel
import io.github.protohommer.meshpaper.ui.theme.HudText
import io.github.protohommer.meshpaper.ui.theme.SigGood
import io.github.protohommer.meshpaper.ui.theme.SigWeak

private const val MAX_LONG = 39
private val INFRA_ROLES = setOf(
    org.meshtastic.proto.ConfigProtos.Config.DeviceConfig.Role.ROUTER,
    org.meshtastic.proto.ConfigProtos.Config.DeviceConfig.Role.ROUTER_LATE,
    org.meshtastic.proto.ConfigProtos.Config.DeviceConfig.Role.REPEATER,
    org.meshtastic.proto.ConfigProtos.Config.DeviceConfig.Role.CLIENT_BASE,
)
private const val MAX_SHORT = 4

/**
 * Ajustes → Nodo: quién puede administrar este nodo a distancia. Se elige de la lista del grupo
 * (la app copia la llave pública sola: nada de pegar base64).
 */
@Composable
fun AdminsPanel(vm: MeshViewModel) {
    val security by vm.security.collectAsState()
    val nodes by vm.nodes.collectAsState()
    val me by vm.myNodeNum.collectAsState()
    if (security == null) return
    val keys = security?.adminKeyList.orEmpty()
    val problem = vm.adminEditProblem()
    HudPanel(Modifier.fillMaxWidth(), title = "Administradores") {
        Note(
            "Nodos que pueden cambiarle los ajustes a este a distancia, por radio. Sirve para un repetidor en " +
                "el techo o en un cerro, o el nodo de un familiar. Hasta $MAX_ADMINS."
        )
        problem?.let { Warn(it, SigWeak) }
        vm.myFingerprint()?.let { Note("Huella de este nodo: $it (la que le decís a quien te quiera autorizar a vos).") }
        if (keys.isEmpty()) Note("Por ahora nadie: solo se configura conectándose a él.")
        for (k in keys) {
            val num = vm.nodeForKey(k)
            val n = num?.let { nodes[it] }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        n?.let { it.shortName.ifEmpty { it.id } + it.longName.takeIf { l -> l.isNotEmpty() }?.let { l -> " · $l" }.orEmpty() }
                            ?: "Un nodo que este teléfono no conoce",
                    )
                    Text("huella ${vm.keyFingerprint(k)}", style = MaterialTheme.typography.labelSmall)
                }
                if (problem == null) TextButton(onClick = { vm.removeAdminKey(k) }) { Text("Quitar") }
            }
        }
        if (problem == null && keys.size < MAX_ADMINS) {
            val already = keys.mapNotNull { vm.nodeForKey(it) }.toSet()
            val candidates = nodes.values
                .filter { it.group && it.num != me && it.num !in already && vm.hasPublicKey(it.num) }
                .sortedBy { it.shortName.lowercase() }
            if (candidates.isEmpty()) {
                Note("Para sumar a alguien, tiene que ser de tu grupo y haber mandado su ficha (pasa solo cada tanto).")
            } else {
                var pick by remember { mutableStateOf<Int?>(null) }
                Select(
                    "Sumar un administrador", pick, listOf<Int?>(null) + candidates.map { it.num },
                    { num -> num?.let { nodes[it]?.let { n -> n.shortName.ifEmpty { n.id } + if (n.longName.isNotEmpty()) " · ${n.longName}" else "" } } ?: "Elegí un nodo del grupo" },
                ) { pick = it }
                pick?.let { num ->
                    if (vm.keyConflict(num)) Warn("Ese nodo anunció otra llave hace poco: no se puede autorizar. Si cambió de verdad, olvidalo y esperá su ficha.", SigWeak)
                    vm.keyFingerprintOf(num)?.let {
                        Note("Huella: $it. Antes de autorizar, pedile al dueño que te diga la huella que ve en su app " +
                            "(Ajustes → Nodo → Administradores) y fijate que sea la misma: así sabés que es su nodo.")
                    }
                    HudButton(onClick = { vm.setAdmin(num, true); pick = null }, Modifier.fillMaxWidth()) {
                        Text("Autorizar a ${nodes[num]?.shortName?.ifEmpty { null } ?: "ese nodo"}")
                    }
                    Note("El nodo guarda el cambio y se reinicia: la app se reconecta sola.")
                }
            }
        }
    }
}

/** Administrar un nodo a distancia: pide sus datos por radio, muestra lo que se puede tocar y lo guarda. */
@Composable
fun RemoteAdminDialog(vm: MeshViewModel, num: Int, onClose: () -> Unit) {
    LaunchedEffect(num) { vm.remoteOpen(num) }
    val r by vm.remote.collectAsState()
    val nodes by vm.nodes.collectAsState()
    val n = nodes[num]
    val name = n?.shortName?.ifEmpty { null } ?: n?.id ?: "%08x".format(num)
    val state = r?.takeIf { it.target == num }
    val close = { vm.remoteClose(); onClose() }

    val owner = state?.owner
    val device = state?.device
    val lora = state?.lora
    val pos = state?.position
    var longName by remember(owner) { mutableStateOf(owner?.longName.orEmpty()) }
    var shortName by remember(owner) { mutableStateOf(owner?.shortName.orEmpty()) }
    var role by remember(device) { mutableStateOf(device?.role) }
    var rebroadcast by remember(device) { mutableStateOf(device?.rebroadcastMode) }
    var hops by remember(lora) { mutableIntStateOf(lora?.hopLimit ?: 3) }
    var power by remember(lora) { mutableIntStateOf(lora?.txPower ?: 0) }
    var posSecs by remember(pos) { mutableIntStateOf(pos?.positionBroadcastSecs ?: 0) }
    var fixed by remember(pos) { mutableStateOf(pos?.fixedPosition ?: false) }
    var askReboot by remember { mutableStateOf(false) }
    val busy = state?.working != null
    val loaded = state?.loaded == true
    val namesOk = longName.isNotBlank() && shortName.isNotBlank() &&
        longName.toByteArray().size <= MAX_LONG && shortName.toByteArray().size <= MAX_SHORT

    AlertDialog(
        onDismissRequest = close,
        title = { Text("Administrar $name") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // El estado va fuera del scroll: así se ve aunque estés abajo, en la posición o el reinicio.
                state?.working?.let {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(it)
                    }
                    Note("Va por radio: cada paso puede tardar unos segundos, más si está a varios saltos.")
                }
                state?.error?.let { Warn(it, SigWeak) }
                state?.done?.let { Text(it, color = SigGood) }
                if (!loaded && !busy && state?.error != null) {
                    TextButton(onClick = { vm.remoteOpen(num) }) { Text("Reintentar") }
                }
            Column(
                Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (loaded && owner != null && device != null && lora != null && pos != null) {
                    // Un repetidor o una base sostiene la red de otros: un mal cambio corta rutas que no ves.
                    if (device.role in INFRA_ROLES) Warn(
                        "Es un repetidor o una base: otros dependen de él. Cambiar el rol, qué repite, los saltos o la " +
                            "potencia afecta a toda la zona, y si queda mal hay que ir hasta donde está.", SigWeak,
                    )
                    OutlinedTextField(
                        value = longName, onValueChange = { if (it.toByteArray().size <= MAX_LONG) longName = it },
                        label = { Text("Nombre largo") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = shortName, onValueChange = { if (it.toByteArray().size <= MAX_SHORT) shortName = it },
                        label = { Text("Nombre corto (hasta 4)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                    role?.let { cur ->
                        Select("Rol", cur, withCurrent(ROLES.map { it.first }, cur), { roleName(it) }, { x -> ROLES.firstOrNull { it.first == x }?.second }) { role = it }
                        if (cur != device.role && cur in BLUETOOTH_OFF_ROLES) Warn(
                            "Como router apaga el Bluetooth: no te vas a poder conectar a él con el teléfono, pero lo " +
                                "seguís administrando desde acá.",
                        )
                        else if (cur != device.role && cur in WARN_ROLES) Warn("Este rol cambia también intervalos del nodo.")
                    }
                    rebroadcast?.let { cur ->
                        Select("Qué repite", cur, withCurrent(REBROADCAST.map { it.first }, cur), { rebroadcastName(it) }, { x -> REBROADCAST.firstOrNull { it.first == x }?.second }) { rebroadcast = it }
                    }
                    Select("Saltos", hops, withCurrent((1..7).toList(), hops), { "$it" }) { hops = it }
                    Select("Potencia", power, withCurrent(txPowersFor(lora.region), power), { if (it == 0) "máxima" else "$it dBm" }) { power = it }
                    Select("Mandar la posición cada", posSecs, withCurrent(INTERVALS.map { it.first }, posSecs), { intervalName(it) }) { posSecs = it }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = fixed, onCheckedChange = { fixed = it })
                        Text(if (pos.fixedPosition) "Posición fija" else "Fijar la posición donde está ahora")
                    }
                    if (fixed && !pos.fixedPosition && (n?.lat == null || n.lon == null)) Warn("No sé dónde está: no lo puedo fijar.")
                    Note(
                        "La región, el modo de la radio y los canales no se cambian a distancia: si quedan mal, " +
                            "el nodo deja de oírte y hay que ir hasta donde está."
                    )
                    TextButton(onClick = { askReboot = true }, enabled = !busy) { Text("Reiniciar el nodo", color = HudText) }
                }
                Spacer(Modifier.height(2.dp))
            }
            }
        },
        confirmButton = {
            if (loaded) TextButton(
                enabled = !busy && namesOk,
                onClick = {
                    vm.remoteSave(
                        MeshViewModel.RemoteEdits(
                            longName = longName, shortName = shortName,
                            role = role ?: device!!.role, rebroadcast = rebroadcast ?: device!!.rebroadcastMode,
                            hopLimit = hops, txPower = power, positionSecs = posSecs,
                            fixedHere = fixed.takeIf { it != pos?.fixedPosition },
                        )
                    )
                },
            ) { Text("Guardar", fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton(onClick = close) { Text("Cerrar") } },
    )
    if (askReboot) AlertDialog(
        onDismissRequest = { askReboot = false },
        title = { Text("¿Reiniciar $name?") },
        text = { Text("Se apaga y vuelve a arrancar en unos segundos. Mientras tanto no repite.") },
        confirmButton = { TextButton(onClick = { askReboot = false; vm.remoteReboot() }) { Text("Reiniciar") } },
        dismissButton = { TextButton(onClick = { askReboot = false }) { Text("Cancelar") } },
    )
}
