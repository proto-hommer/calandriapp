package io.github.protohommer.meshpaper

import com.google.protobuf.ByteString

import android.annotation.SuppressLint
import android.app.Application
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.ParcelUuid
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.protohommer.meshpaper.ble.LinkState
import io.github.protohommer.meshpaper.ble.MeshBle
import io.github.protohommer.meshpaper.ble.MeshUuids
import io.github.protohommer.meshpaper.mesh.Antenna
import io.github.protohommer.meshpaper.mesh.BROADCAST
import io.github.protohommer.meshpaper.mesh.ChatMsg
import io.github.protohommer.meshpaper.mesh.Conv
import io.github.protohommer.meshpaper.mesh.Group
import io.github.protohommer.meshpaper.mesh.Regions
import io.github.protohommer.meshpaper.mesh.hopsOf
import io.github.protohommer.meshpaper.mesh.MAX_TEXT_BYTES
import io.github.protohommer.meshpaper.mesh.MessageStore
import io.github.protohommer.meshpaper.mesh.MsgStatus
import io.github.protohommer.meshpaper.mesh.PhoneLocation
import io.github.protohommer.meshpaper.mesh.TrackPoint
import io.github.protohommer.meshpaper.mesh.TrackStore
import io.github.protohommer.meshpaper.mesh.TraceRoute
import io.github.protohommer.meshpaper.mesh.WaypointStore
import io.github.protohommer.meshpaper.mesh.Wpt
import android.location.Location
import io.github.protohommer.meshpaper.mesh.routingErrorText
import io.github.protohommer.meshpaper.mesh.Calandria
import io.github.protohommer.meshpaper.mesh.PositionShare
import kotlin.math.roundToInt
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.meshtastic.proto.AdminProtos.AdminMessage
import org.meshtastic.proto.AppOnlyProtos.ChannelSet
import org.meshtastic.proto.ChannelProtos.Channel
import org.meshtastic.proto.ChannelProtos.ChannelSettings
import org.meshtastic.proto.ConfigProtos.Config
import org.meshtastic.proto.ConfigProtos.Config.DeviceConfig
import org.meshtastic.proto.ConfigProtos.Config.LoRaConfig
import org.meshtastic.proto.ConfigProtos.Config.PositionConfig
import org.meshtastic.proto.MeshProtos
import org.meshtastic.proto.MeshProtos.FromRadio
import org.meshtastic.proto.MeshProtos.MeshPacket
import org.meshtastic.proto.MeshProtos.NodeInfo
import org.meshtastic.proto.MeshProtos.Routing
import org.meshtastic.proto.MeshProtos.ToRadio
import org.meshtastic.proto.MeshProtos.Waypoint
import org.meshtastic.proto.Portnums.PortNum

data class FoundDevice(val device: BluetoothDevice, val name: String, val rssi: Int, val bonded: Boolean)

/** rssi de un emparejado que no vimos anunciarse. */
const val NO_RSSI = Int.MIN_VALUE
private const val RECONNECT_TOTAL_MS = 120_000L
/** Administradores que acepta un nodo (security.admin_key). */
const val MAX_ADMINS = 3
/** Cuánto esperar cada respuesta de un nodo a distancia (varios saltos, con reintentos). */
private const val REMOTE_TIMEOUT_MS = 60_000L

/** Roles con los que el firmware apaga el Bluetooth en un ESP32 apenas no hay teléfono conectado. */
val BLUETOOTH_OFF_ROLES = setOf(DeviceConfig.Role.ROUTER, DeviceConfig.Role.ROUTER_LATE)
/** Lo que entra en set_canned_message_module_messages (char[201] en el firmware). */
const val CANNED_MAX_BYTES = 200
private const val SCAN_MS = 30_000L
/** Nombre BLE por defecto del firmware: "<nombre corto o Meshtastic>_<4 hex del nodo>". */
private val MESH_NAME = Regex(".*_[0-9a-fA-F]{4}")

/** Días sin oír un nodo para considerarlo fantasma (Ajustes → Mantenimiento → Limpiar fantasmas). */
const val GHOST_STALE_DAYS = 7

data class MeshNode(
    val num: Int,
    val id: String,
    val longName: String,
    val shortName: String,
    val lastHeard: Long,      // segundos epoch, 0 = desconocido
    val snr: Float,
    val hopsAway: Int?,
    val battery: Int?,
    val lat: Double?,
    val lon: Double?,
    val channel: Int?,        // índice local del canal en que lo oímos (0 = primario); null = sin prueba
    val rssi: Int? = null,    // del último paquete que llegó directo (0 saltos)
    val mute: Boolean = false, // rol CLIENT_MUTE: no repite, no aporta cobertura
    val group: Boolean = false, // alguna vez lo oímos (con prueba) por un canal privado: tiene la clave
    /** Índices de los canales privados (grupos) en que lo oímos. Con un solo grupo, {0}. */
    val groups: Set<Int> = emptySet(),
    val role: DeviceConfig.Role? = null, // del NodeInfo; null = todavía no sabemos
    val hw: MeshProtos.HardwareModel? = null, // modelo de placa, del NodeInfo
    val alt: Int? = null,     // altitud sobre el nivel del mar (m), si la manda
    val precisionBits: Int? = null, // bits de precisión de la posición (32 = exacta)
    val favorite: Boolean = false, // marcado como favorito en el nodo (NodeInfo.is_favorite)
    val ignored: Boolean = false,  // ignorado en el nodo (NodeInfo.is_ignored)
    /** Nombre y rol sacados de lo que la app recordaba: el nodo conectado no tiene su ficha (NodeInfo). */
    val identCached: Boolean = false,
) {
    /** Ni el nodo ni la app saben cómo se llama ni qué rol tiene. */
    val noIdent: Boolean get() = longName.isEmpty() && shortName.isEmpty()
    /**
     * Error de la posición si viene redondeada a propósito (canal con precisión reducida):
     * el firmware deja los [precisionBits] bits altos de latitude_i (1e-7°) y centra el resto.
     */
    val positionErrorM: Double?
        get() = precisionBits?.takeIf { it in 1..31 }?.let { (1L shl (32 - it)) * 1e-7 * 111_320 / 2 }
}

/**
 * Altitud sobre el nivel del mar de una posición. El firmware difunde `altitude` (MSL) por
 * defecto y manda 0 cuando no la tiene; si viene la elipsoidal (HAE) con la separación del
 * geoide, MSL = HAE − separación. La HAE sola no sirve: según la zona difiere del nivel del mar
 * hasta en decenas de metros.
 */
fun mslOf(p: MeshProtos.Position): Int? = when {
    p.hasAltitude() && p.altitude != 0 -> p.altitude
    p.hasAltitudeHae() && p.hasAltitudeGeoidalSeparation() && p.altitudeHae != 0 ->
        p.altitudeHae - p.altitudeGeoidalSeparation
    else -> null
}

/**
 * ¿Es del grupo? Alguna vez lo oímos por el canal privado (índice 0) después de armar el grupo.
 * El resto de los nodos solo sirven de repetidores. El canal tiene que estar probado
 * (ver [channelProof] y [MeshViewModel.upsert]): un 0 sin prueba no cuenta. Es "pegajoso":
 * un miembro que tiene el público como primario manda su NodeInfo y telemetría por el público,
 * pero si alguna vez habló por el privado, tiene la clave.
 */
fun isGroupMember(n: MeshNode, me: Int?, hasGroup: Boolean, since: Long): Boolean =
    n.num == me || (hasGroup && n.group && n.lastHeard > 0 && n.lastHeard >= since)

/**
 * Canal que un paquete prueba para su emisor, o null si no prueba nada. Dos casos traen
 * channel = 0 sin ser del canal privado:
 * - DM cifrado con PKI: viaja con hash 0 y queda en 0 al descifrarlo (nodo ajeno que nos escribe).
 * - Replay de la NodeDB al conectar (posición/telemetría, sin rx_rssi): repite el canal guardado,
 *   que el firmware solo asigna al recibir un NodeInfo; sin NodeInfo queda en 0 por defecto.
 * Todo paquete recibido de verdad por radio trae rx_rssi... salvo con señal muy fuerte: el
 * chip mide 0 dBm (nodos a pocos metros con mucha potencia) y un firmware 2.7 manda el 0 como
 * "sin dato". Por eso los tipos que el firmware nunca repite desde la NodeDB (solo repite
 * posición, telemetría y estado: ver PhoneAPI::makeReplay*) cuentan aunque no traigan rx_rssi.
 */
private fun channelProof(p: MeshPacket): Int? =
    if (p.hasDecoded() && !p.pkiEncrypted && (p.hasRxRssi() || p.decoded.portnum in LIVE_ONLY_PORTS)) p.channel else null

/** Paquetes que solo pueden haber llegado por radio en el momento (nunca son un replay). */
private val LIVE_ONLY_PORTS = setOf(
    PortNum.TEXT_MESSAGE_APP, PortNum.WAYPOINT_APP, PortNum.NODEINFO_APP, PortNum.ROUTING_APP,
)

/** Ajustes del nodo conectado que cambiaron. null / vacío = no tocar. */
data class NodeEdits(
    val owner: MeshProtos.User? = null,
    val device: DeviceConfig? = null,
    val position: PositionConfig? = null,
    val fixed: MeshProtos.Position? = null,   // poner (o mover) la posición fija
    val removeFixed: Boolean = false,         // volver a la posición del celular
    val lora: LoRaConfig? = null,
    val channels: List<Channel> = emptyList(),
) {
    val isEmpty: Boolean
        get() = owner == null && device == null && position == null && fixed == null && !removeFixed &&
            lora == null && channels.isEmpty()
}

sealed interface ApplyState {
    data object Idle : ApplyState
    data class Working(val step: String) : ApplyState
    data class Done(val text: String) : ApplyState
    data class Failed(val reason: String) : ApplyState
}

@SuppressLint("MissingPermission")
class MeshViewModel(app: Application) : AndroidViewModel(app) {
    private val adapter = app.getSystemService(BluetoothManager::class.java)?.adapter
    private val prefs = app.getSharedPreferences("mesh", Context.MODE_PRIVATE)

    private val _found = MutableStateFlow<List<FoundDevice>>(emptyList())
    val found: StateFlow<List<FoundDevice>> = _found

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning

    /** Por qué la búsqueda no puede andar (ubicación apagada, Bluetooth apagado, error). null = bien. */
    private val _scanHint = MutableStateFlow<String?>(null)
    val scanHint: StateFlow<String?> = _scanHint

    private val _myNodeNum = MutableStateFlow<Int?>(null)
    val myNodeNum: StateFlow<Int?> = _myNodeNum

    private val _nodes = MutableStateFlow<Map<Int, MeshNode>>(emptyMap())
    val nodes: StateFlow<Map<Int, MeshNode>> = _nodes

    /**
     * Miembros de cada grupo: huella del canal privado (nombre + clave, [Group.fingerprint]) → nodos
     * que oímos por ese canal. Por huella y no por índice: un grupo puede cambiar de lugar (hacerlo
     * principal) sin perder a sus miembros. Se guarda por nodo propio.
     */
    @Volatile private var groupMembers: Map<String, Set<Int>> = emptyMap()

    /** Todos los miembros de los grupos que tiene hoy el nodo (la unión). */
    @Volatile private var groupNums: Set<Int> = emptySet()

    /** Canales del nodo, por índice (solo los activos). */
    private val _channels = MutableStateFlow<Map<Int, Channel>>(emptyMap())
    val channels: StateFlow<Map<Int, Channel>> = _channels

    private val _lora = MutableStateFlow<LoRaConfig?>(null)
    val lora: StateFlow<LoRaConfig?> = _lora

    private val _apply = MutableStateFlow<ApplyState>(ApplyState.Idle)
    val apply: StateFlow<ApplyState> = _apply

    /** Nodos Calandria que se anunciaron (modelo y firmware), por número. Se guarda entre sesiones. */
    private val _calandria = MutableStateFlow(loadCalandria())
    val calandria: StateFlow<Map<Int, Calandria.Info>> = _calandria
    /**
     * A quién ya le preguntamos "¿qué sos?" y cuándo (epoch s). Se guarda: reconectar no vuelve a preguntar
     * hasta pasadas 24 h. Además, como mucho una pregunta cada 30 s en total, para no cargar la malla.
     */
    private val askedIdentity: MutableMap<Int, Long> = prefs.getString("identAsked", "")!!.split(',')
        .mapNotNull { e -> e.split(':').takeIf { it.size == 2 }?.let { (k, v) -> k.toIntOrNull()?.let { it to (v.toLongOrNull() ?: 0L) } } }
        .toMap(mutableMapOf())
    private var lastIdentityAsk = 0L

    private fun saveAskedIdentity() {
        val cut = System.currentTimeMillis() / 1000 - IDENT_ASK_EVERY_S
        askedIdentity.entries.removeIf { it.value < cut }
        prefs.edit().putString("identAsked", askedIdentity.entries.joinToString(",") { "${it.key}:${it.value}" }).apply()
    }

    /** Mensajes rápidos del nodo conectado; null = todavía no los leímos. */
    private val _canned = MutableStateFlow<List<String>?>(null)
    val canned: StateFlow<List<String>?> = _canned

    /** Desde cuándo (epoch s) este nodo está en el grupo actual. Para no contar nodos viejos. */
    private val _groupSince = MutableStateFlow(0L)
    val groupSince: StateFlow<Long> = _groupSince

    private val ble = MeshBle(app, viewModelScope, ::onFromRadio).apply {
        knownPin = prefs.getString("pin", MeshBle.DEFAULT_PIN) ?: MeshBle.DEFAULT_PIN
        onPinAccepted = { prefs.edit().putString("pin", it).apply() }
    }
    /** En la variante demo (capturas del README) la app se muestra conectada, sin nodo de verdad. */
    val link: StateFlow<LinkState> = if (BuildConfig.DEMO) MutableStateFlow<LinkState>(LinkState.Connected) else ble.state
    /** Señal del Bluetooth con el nodo (dBm). */
    val bleRssi: StateFlow<Int?> = if (BuildConfig.DEMO) MutableStateFlow<Int?>(-64) else ble.rssi

    private val store = MessageStore(app.filesDir)

    /** Mensajes del nodo local conectado (todas las conversaciones), en orden de llegada. */
    private val _messages = MutableStateFlow<List<ChatMsg>>(emptyList())
    val messages: StateFlow<List<ChatMsg>> = _messages

    /** Última vez (epoch s) que se leyó cada conversación. */
    private val _lastRead = MutableStateFlow<Map<String, Long>>(emptyMap())
    val lastRead: StateFlow<Map<String, Long>> = _lastRead

    private val ackTimeouts = mutableMapOf<Int, Job>()

    // ---------- Mapa: rastros y waypoints ----------

    private val trackStore = TrackStore(app.filesDir)

    // ---------- Mediciones de señal (paquetes directos con posición) ----------

    private val measureStore = io.github.protohommer.meshpaper.mesh.MeasureStore(app.filesDir)
    private val _measurements = MutableStateFlow<List<io.github.protohommer.meshpaper.mesh.Measurement>>(emptyList())
    /** Lo medido con el nodo local actual: para el mapa de lo medido y para ver cuánto le erra el modelo. */
    val measurements: StateFlow<List<io.github.protohommer.meshpaper.mesh.Measurement>> = _measurements
    private val _recordMeasurements = MutableStateFlow(prefs.getBoolean("recordMeasurements", true))
    val recordMeasurements: StateFlow<Boolean> = _recordMeasurements
    private val lastMeasured = mutableMapOf<Int, Long>()

    fun setRecordMeasurements(on: Boolean) {
        _recordMeasurements.value = on
        prefs.edit().putBoolean("recordMeasurements", on).apply()
    }

    fun clearMeasurements() {
        val me = _myNodeNum.value ?: return
        _measurements.value = emptyList()
        viewModelScope.launch(Dispatchers.IO) { measureStore.clear(me) }
    }

    /** CSV para compartir (lo pide el usuario: lleva posiciones). */
    fun measurementsCsv(): String = buildString {
        append("time_utc,from,rx_lat,rx_lon,rx_acc_m,tx_lat,tx_lon,tx_pos_age_s,distance_m,rssi_dbm,snr_db,signal_dbm\n")
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
        for (m in _measurements.value) {
            append(fmt.format(java.util.Date(m.time * 1000))).append(',')
            append("!%08x".format(m.from)).append(',')
            append("%.6f,%.6f,%d,%.6f,%.6f,%d,%.0f,%d,%.1f,%.1f".format(java.util.Locale.US,
                m.rxLat, m.rxLon, m.rxAccM, m.txLat, m.txLon, m.txAgeS, m.distanceM, m.rssi, m.snr, m.signalDbm))
            append('\n')
        }
    }

    /**
     * Un paquete llegó directo: si sabemos dónde estábamos (GPS del teléfono, reciente y preciso) y
     * dónde estaba el otro, queda una medición. Solo en el teléfono; no sale a ningún lado.
     */
    private fun recordMeasurement(from: Int, p: MeshPacket, t: Long) {
        if (BuildConfig.DEMO || !_recordMeasurements.value) return
        val me = _myNodeNum.value ?: return
        if (!p.hasRxRssi() || p.rxRssi == 0) return
        val now = System.currentTimeMillis() / 1000
        if (kotlin.math.abs(now - t) > 120) return // de la cola del nodo, no de recién
        if (now - (lastMeasured[from] ?: 0L) < io.github.protohommer.meshpaper.mesh.MeasureStore.MIN_GAP_S) return
        val fix = _myFix.value ?: return
        if (now - fix.time / 1000 > io.github.protohommer.meshpaper.mesh.MeasureStore.MAX_FIX_AGE_S) return
        if (!fix.hasAccuracy() || fix.accuracy > io.github.protohommer.meshpaper.mesh.MeasureStore.MAX_FIX_ACC_M) return
        val n = _nodes.value[from] ?: return
        val la = n.lat ?: return; val lo = n.lon ?: return
        // Posición redondeada a propósito (canal con precisión reducida): no sirve para medir.
        if ((n.precisionBits ?: 32) in 1..31) return
        val posTime = _tracks.value[from]?.lastOrNull()?.time ?: return
        val m = io.github.protohommer.meshpaper.mesh.Measurement(
            time = now, from = from,
            rxLat = fix.latitude, rxLon = fix.longitude, rxAccM = fix.accuracy.toInt(),
            txLat = la, txLon = lo, txAgeS = (now - posTime).coerceAtLeast(0),
            rssi = p.rxRssi, snr = p.rxSnr,
        )
        lastMeasured[from] = now
        val list = _measurements.value + m
        _measurements.value = if (list.size > io.github.protohommer.meshpaper.mesh.MeasureStore.MAX) list.takeLast(io.github.protohommer.meshpaper.mesh.MeasureStore.MAX) else list
        viewModelScope.launch(Dispatchers.IO) {
            measureStore.append(me, m)
            if (list.size > io.github.protohommer.meshpaper.mesh.MeasureStore.MAX + 1000) measureStore.save(me, _measurements.value)
        }
    }
    private val waypointStore = WaypointStore(app.filesDir)

    /** Rastro de cada nodo (incluido el propio, con el GPS del teléfono). */
    private val _tracks = MutableStateFlow<Map<Int, List<TrackPoint>>>(emptyMap())
    val tracks: StateFlow<Map<Int, List<TrackPoint>>> = _tracks

    /** Waypoints conocidos por id (incluye vencidos; la UI filtra). */
    private val _waypoints = MutableStateFlow<Map<Int, Wpt>>(emptyMap())
    val waypoints: StateFlow<Map<Int, Wpt>> = _waypoints

    // ---------- Posición del teléfono ----------

    private val _position = MutableStateFlow<PositionConfig?>(null)
    val positionConfig: StateFlow<PositionConfig?> = _position

    // ---------- Ajustes del nodo conectado ----------

    /** WiFi del nodo (NetworkConfig). Trae la clave: no se muestra nunca. */
    private val _network = MutableStateFlow<Config.NetworkConfig?>(null)
    /** Seguridad del nodo conectado: su llave y quién lo puede administrar a distancia. */
    private val _security = MutableStateFlow<Config.SecurityConfig?>(null)
    val security: StateFlow<Config.SecurityConfig?> = _security
    val networkConfig: StateFlow<Config.NetworkConfig?> = _network

    private val _device = MutableStateFlow<DeviceConfig?>(null)
    val deviceConfig: StateFlow<DeviceConfig?> = _device

    /** El User del nodo conectado, tal como lo manda en su NodeInfo. */
    private val _owner = MutableStateFlow<MeshProtos.User?>(null)
    val owner: StateFlow<MeshProtos.User?> = _owner

    private val _metadata = MutableStateFlow<MeshProtos.DeviceMetadata?>(null)
    val metadata: StateFlow<MeshProtos.DeviceMetadata?> = _metadata

    // ---------- Antenas (cargadas a mano, por nodo, para estimar alcance) ----------

    private val antennaPrefs = app.getSharedPreferences("antennas", Context.MODE_PRIVATE)
    private val _antennas = MutableStateFlow(
        antennaPrefs.all.mapNotNull { (k, v) ->
            val num = k.toLongOrNull(16)?.toInt() ?: return@mapNotNull null
            (v as? String)?.let(Antenna::decode)?.let { num to it }
        }.toMap()
    )
    val antennas: StateFlow<Map<Int, Antenna>> = _antennas

    fun setAntenna(num: Int, a: Antenna?) {
        val key = "%08x".format(num)
        antennaPrefs.edit().apply { if (a == null) remove(key) else putString(key, a.encode()) }.apply()
        _antennas.update { if (a == null) it - num else it + (num to a) }
        if (num == _myNodeNum.value && a != null) shareMyAntenna(force = true)
    }

    // Las que mandó cada uno de su propio nodo (Calandria.antennaText), por el canal del grupo.
    private val sharedAntennaPrefs = app.getSharedPreferences("antennas_shared", Context.MODE_PRIVATE)
    private val _sharedAntennas = MutableStateFlow(
        sharedAntennaPrefs.all.mapNotNull { (k, v) ->
            val num = k.toLongOrNull(16)?.toInt() ?: return@mapNotNull null
            (v as? String)?.let(Antenna::decode)?.let { num to it }
        }.toMap()
    )
    /** Antenas que compartió su dueño por el grupo (las cargadas a mano acá les ganan). */
    val sharedAntennas: StateFlow<Map<Int, Antenna>> = _sharedAntennas

    /** La antena de cada nodo que se conoce: la cargada a mano o, si no, la que compartió su dueño. */
    val allAntennas: StateFlow<Map<Int, Antenna>> = kotlinx.coroutines.flow.combine(_sharedAntennas, _antennas) { s, m -> s + m }
        .stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.Eagerly, _sharedAntennas.value + _antennas.value)

    private fun onSharedAntenna(p: MeshPacket, a: Antenna) {
        val me = _myNodeNum.value
        // Solo por el primario (el canal privado del grupo) y de otro nodo: la nuestra la cargamos acá.
        if (p.from == 0 || p.from == me || p.channel != 0) return
        if (_sharedAntennas.value[p.from] == a) return
        sharedAntennaPrefs.edit().putString("%08x".format(p.from), a.encode()).apply()
        _sharedAntennas.update { it + (p.from to a) }
    }

    /**
     * Le cuenta al grupo la antena de nuestro nodo, si está cargada: al guardarla, y al conectar si
     * cambió o pasaron 12 h (así la reciben los que se sumaron después). Broadcast por el primario.
     */
    private fun shareMyAntenna(force: Boolean = false) {
        if (BuildConfig.DEMO || link.value != LinkState.Connected) return
        val me = _myNodeNum.value ?: return
        val a = _antennas.value[me] ?: return
        val text = Calandria.antennaText(a)
        val key = "antSent_%08x".format(me)
        val last = prefs.getString(key, null)
        val now = System.currentTimeMillis()
        val lastAt = last?.substringBefore('|')?.toLongOrNull() ?: 0L
        if (!force && last?.substringAfter('|') == text && now - lastAt < 12 * 3600_000L) return
        val packet = MeshPacket.newBuilder()
            .setTo(BROADCAST)
            .setId(newPacketId())
            .setChannel(0)
            .setDecoded(MeshProtos.Data.newBuilder().setPortnumValue(Calandria.PORT).setPayload(ByteString.copyFromUtf8(text)))
            .build()
        viewModelScope.launch {
            runCatching { ble.send(ToRadio.newBuilder().setPacket(packet).build()) }
                .onSuccess { prefs.edit().putString(key, "$now|$text").apply() }
        }
    }

    /**
     * Beta Whiplash: manda un texto por el puerto de Calandria (rutas y zonas), en broadcast por
     * [channel]. Devuelve null si salió hacia el nodo, o el motivo si no.
     */
    fun sendTak(bytes: ByteArray, channel: Int): String? {
        if (link.value != LinkState.Connected) return "No hay nodo conectado: quedó guardado sólo en este teléfono."
        val packet = MeshPacket.newBuilder()
            .setTo(BROADCAST)
            .setId(newPacketId())
            .setChannel(channel)
            .setDecoded(MeshProtos.Data.newBuilder().setPortnumValue(io.github.protohommer.meshpaper.whiplash.Tak.PORT).setPayload(ByteString.copyFrom(bytes)))
            .build()
        viewModelScope.launch { runCatching { ble.send(ToRadio.newBuilder().setPacket(packet).build()) } }
        return null
    }

    /** Beta Whiplash: paquete TAK (ATAK) que llegó por la malla. */
    private fun onTak(p: MeshPacket) {
        if (p.from == 0 || p.from == _myNodeNum.value) return
        val aviso = io.github.protohommer.meshpaper.whiplash.Tak.recibir(getApplication(), p.from, p.decoded.payload.toByteArray()) ?: return
        if (_messages.value.any { it.id == p.id && it.from == p.from }) return
        val m = ChatMsg(
            conv = Conv.Channel(p.channel).key, id = p.id, from = p.from, to = BROADCAST, channel = p.channel,
            text = aviso, time = System.currentTimeMillis() / 1000, mine = false, status = MsgStatus.RECEIVED,
            hops = hopsOf(p.hopStart, p.hopLimit),
        )
        addMessage(m)
        notifyIncoming(m)
        io.github.protohommer.meshpaper.whiplash.Whiplash.onText(this, m)
    }

    fun sendCalandriaText(text: String, channel: Int): String? {
        if (link.value != LinkState.Connected) return "No hay nodo conectado: quedó guardado sólo en este teléfono."
        val packet = MeshPacket.newBuilder()
            .setTo(BROADCAST)
            .setId(newPacketId())
            .setChannel(channel)
            .setDecoded(MeshProtos.Data.newBuilder().setPortnumValue(Calandria.PORT).setPayload(ByteString.copyFromUtf8(text)))
            .build()
        viewModelScope.launch { runCatching { ble.send(ToRadio.newBuilder().setPacket(packet).build()) } }
        return null
    }

    /** Compartir la posición del celular con el grupo (a través del nodo). Apagado hasta que lo decidas. */
    private val _sharePosition = MutableStateFlow(prefs.getBoolean("sharePosition", false))
    val sharePosition: StateFlow<Boolean> = _sharePosition
    /** ¿Ya se preguntó (o se tocó el interruptor)? Si no, la app pregunta una vez al conectar. */
    private val _shareDecided = MutableStateFlow(prefs.contains("sharePosition"))
    val shareDecided: StateFlow<Boolean> = _shareDecided

    /** Canales (no el principal) a los que la app manda tu ubicación sola. Apagados de entrada: se prenden por grupo. */
    private val _autoPosChannels = MutableStateFlow(
        prefs.getStringSet("autoPosChannels", emptySet())!!.mapNotNull { it.toIntOrNull() }.toSet())
    val autoPosChannels: StateFlow<Set<Int>> = _autoPosChannels

    fun setAutoPosition(channel: Int, on: Boolean) {
        val now = if (on) _autoPosChannels.value + channel else _autoPosChannels.value - channel
        _autoPosChannels.value = now
        prefs.edit().putStringSet("autoPosChannels", now.map { it.toString() }.toSet()).apply()
        if (on) groupPosSent.remove(channel) // que salga en la próxima vuelta
    }

    /** Último fix del teléfono (aunque no se haya mandado). */
    private val _myFix = MutableStateFlow<Location?>(null)
    val myFix: StateFlow<Location?> = _myFix

    /** Cuándo (epoch ms) se mandó la última posición al nodo. 0 = nunca en esta sesión. */
    private val _lastPosSent = MutableStateFlow(0L)
    val lastPosSent: StateFlow<Long> = _lastPosSent
    private var lastSentFix: Location? = null
    /** La última ubicación buena del celular (para "mandar mi posición a este grupo"). */
    private var lastFix: Location? = null

    private val phoneLocation = PhoneLocation(app) { loc ->
        if (BuildConfig.DEMO) return@PhoneLocation // la posición es la inventada
        _myFix.value = loc
        if (!loc.hasAccuracy() || loc.accuracy <= MAX_FIX_ACCURACY_M) {
            _myNodeNum.value?.let { recordTrack(it, loc.latitude, loc.longitude, loc.time / 1000) }
        }
        maybeSendPosition(loc)
    }

    /** La UI avisa cuándo hay permiso de ubicación; arranca o frena el GPS según la conexión. */
    var locationPermitted = false
        set(v) { field = v; updateLocationUpdates() }

    val bluetoothOn: Boolean get() = adapter?.isEnabled == true

    // ---------- Sesión en segundo plano y avisos ----------

    /**
     * true desde que se conecta a un nodo hasta que se toca Desconectar: mientras tanto corre el
     * [MeshService] (aviso fijo) y, si se pierde el enlace, se reintenta solo.
     */
    private val _keepAlive = MutableStateFlow(false)
    val keepAlive: StateFlow<Boolean> = _keepAlive
    private var reconnectJob: Job? = null

    /** La app está en pantalla (lo marca MainActivity). Si no, los mensajes van como notificación. */
    @Volatile var uiVisible = false
    /** Conversación abierta en pantalla: de esa no se avisa. */
    @Volatile var viewingConv: String? = null

    /** Mensajes ajenos recién llegados, para el cartel dentro de la app. */
    private val _incoming = MutableSharedFlow<ChatMsg>(extraBufferCapacity = 8)
    val incoming: SharedFlow<ChatMsg> = _incoming

    /** Conversación a abrir pedida desde una notificación. */
    val openRequest = MutableStateFlow<String?>(null)

    /** Nodo a mostrar en el mapa, pedido desde la lista de nodos. */
    val focusNode = MutableStateFlow<Int?>(null)
    /** Coordenadas tocadas en un mensaje: el mapa las centra con un pin (Coords.kt). */
    val focusPoint = MutableStateFlow<Pair<Double, Double>?>(null)

    /** Mensajes sin leer por conversación desde la última notificación (para apilarlos). */
    private val notified = mutableMapOf<String, MutableList<Pair<String, String>>>()

    /** Carga los datos inventados de [Demo] (solo en la variante demo). */
    private fun loadDemo() {
        val d = Demo.build(System.currentTimeMillis() / 1000)
        _groupSince.value = 1L
        groupNums = d.group
        _myNodeNum.value = Demo.ME
        _channels.value = d.channels
        d.channels[0]?.let { groupMembers = mapOf(Group.fingerprint(it.settings) to d.group) }
        _lora.value = d.lora
        _owner.value = d.owner
        _device.value = d.device
        _position.value = trackingPosition(d.position) // ya ajustado para rastreo
        _nodes.value = d.nodes
        _messages.value = d.messages
        _tracks.value = d.tracks
        _waypoints.value = d.waypoints
        _antennas.value = d.antennas
        _measurements.value = d.measurements
        _myFix.value = d.fix
    }

    init {
        if (BuildConfig.DEMO) loadDemo()
        if (BuildConfig.BETA) {
            // Beta Whiplash: servidor TAK local para ATAK en el mismo teléfono (127.0.0.1:8088).
            io.github.protohommer.meshpaper.whiplash.TakServer.aLaMalla = { b -> sendTak(b, privateGroups().firstOrNull()?.index ?: 0) }
            io.github.protohommer.meshpaper.whiplash.TakServer.aCalandria = { p ->
                // La posición del propio ATAK no se dibuja: es este mismo teléfono.
                if (p.payload !is org.meshtastic.tak.TakPacketV2Data.Payload.None && p.payload !is org.meshtastic.tak.TakPacketV2Data.Payload.Pli)
                    io.github.protohommer.meshpaper.whiplash.Tak.procesar(getApplication(), _myNodeNum.value ?: 0, p)
            }
            io.github.protohommer.meshpaper.whiplash.TakServer.aTexto = { t ->
                val g = privateGroups().firstOrNull()?.index ?: 0
                sendText(Conv.Channel(g).key, t)
            }
            io.github.protohommer.meshpaper.whiplash.TakServer.alConectar = {
                val ahora = System.currentTimeMillis() / 1000
                for (n in _nodes.value.values) {
                    val la = n.lat ?: continue; val lo = n.lon ?: continue
                    if (n.num == _myNodeNum.value || ahora - n.lastHeard > 24 * 3600) continue
                    io.github.protohommer.meshpaper.whiplash.TakServer.nodo(n.id, n.shortName.ifEmpty { n.longName.ifEmpty { n.id } }, la, lo, n.num in groupNums, n.battery)
                }
                val yo = owner.value?.shortName ?: "Calandria"
                for (f in io.github.protohommer.meshpaper.whiplash.Formas.lista.value.values) if (f.takUid.isEmpty()) io.github.protohommer.meshpaper.whiplash.TakServer.cot(io.github.protohommer.meshpaper.whiplash.Tak.xml(f, yo))
                if (io.github.protohommer.meshpaper.whiplash.Comunidad.mostrar(getApplication())) io.github.protohommer.meshpaper.whiplash.TakServer.comunidad(io.github.protohommer.meshpaper.whiplash.Comunidad.nodos.value.values)
            }
            io.github.protohommer.meshpaper.whiplash.TakServer.iniciar(viewModelScope)
        }
        viewModelScope.launch {
            var prev: LinkState = LinkState.Disconnected
            link.collect {
                updateLocationUpdates()
                if (it == LinkState.Connected) {
                    lastDevice?.let { d -> prefs.edit().putString("lastDevice", d.address).apply() }
                    reconnectJob?.cancel(); reconnectJob = null
                    _canned.value = null
                    launch {
                        delay(3_000) // que termine de llegar la config
                        _myNodeNum.value?.let { me -> askIdentity(me) }
                        syncTimezone()
                        if (Updater.autoCheck(getApplication())) Calandria.checkLatest()
                        // Al Calandria conectado, cuál es su último firmware (él no tiene internet).
                        delay(5_000) // la identidad del nodo llega en ~1 s
                        tellLatestFirmware()
                        shareMyAntenna()
                    }
                    startGroupPositions()
                }
                // Se cortó estando conectados (nodo fuera de alcance, se apagó…): reintentar solo.
                if (prev == LinkState.Connected && it is LinkState.Failed && _keepAlive.value && applyJob?.isActive != true) startReconnect()
                prev = it
            }
        }
    }

    /** Reintenta conectar al mismo nodo, cada vez más espaciado, hasta lograrlo o que se corte la sesión. */
    private fun startReconnect() {
        if (reconnectJob?.isActive == true) return
        val d = lastDevice ?: return
        reconnectJob = viewModelScope.launch {
            var wait = 5_000L
            while (_keepAlive.value && link.value != LinkState.Connected) {
                delay(wait)
                if (!_keepAlive.value || applyJob?.isActive == true) break
                val st = link.value
                if (st is LinkState.Failed || st == LinkState.Disconnected) connectDevice(d)
                // Esperar a que ese intento termine (conecta o falla) antes del siguiente.
                link.first { it == LinkState.Connected || it is LinkState.Failed || it == LinkState.Disconnected }
                wait = (wait * 2).coerceAtMost(120_000L)
            }
        }
    }

    private fun notifyIncoming(m: ChatMsg) {
        val ctx = getApplication<Application>()
        if (uiVisible) {
            if (viewingConv != m.conv) _incoming.tryEmit(m)
            return
        }
        val sender = _nodes.value[m.from]?.let { it.longName.ifEmpty { it.shortName } } ?: "!%08x".format(m.from)
        val c = Conv.parse(m.conv)
        val channel = when {
            c is Conv.Direct -> Notifier.CH_DM
            c is Conv.Channel && c.index == 0 && hasPrivateGroup() -> Notifier.CH_GROUP
            else -> Notifier.CH_PUBLIC
        }
        val title = if (c is Conv.Direct) "Mensaje de $sender"
        else io.github.protohommer.meshpaper.ui.convTitle(this, m.conv)
        val list = notified.getOrPut(m.conv) { mutableListOf() }
        list += sender to m.text
        Notifier.message(ctx, m.conv, channel, title, list)
    }

    /** Nombre del último nodo al que nos conectamos (para el botón "Reconectar"). */
    fun lastDeviceName(): String? = lastBonded()?.let { runCatching { it.name }.getOrNull() ?: it.address }

    /**
     * El último nodo al que nos conectamos. Si no hay uno guardado, un emparejado que tenga en
     * caché el servicio de Meshtastic.
     */
    private fun lastBonded(): BluetoothDevice? = runCatching {
        val bonded = adapter?.bondedDevices.orEmpty()
        val addr = prefs.getString("lastDevice", null)
        if (addr != null) bonded.firstOrNull { it.address == addr }
        else bonded.firstOrNull { d -> looksMeshtastic(d, null, runCatching { d.name }.getOrNull()) }
    }.getOrNull()

    private var autoTried = false

    /** Al abrir la app: reconecta solo al último nodo emparejado (una vez). */
    fun autoConnect() {
        if (autoTried) return
        autoTried = true
        if (link.value == LinkState.Disconnected) reconnectLast()
    }

    /** Reconecta al último nodo, si sigue emparejado. Devuelve false si no hay a cuál. */
    fun reconnectLast(): Boolean {
        val d = lastBonded() ?: return false
        stopScan()
        connectDevice(d)
        return true
    }

    fun setSharePosition(on: Boolean) {
        prefs.edit().putBoolean("sharePosition", on).apply()
        _sharePosition.value = on
        _shareDecided.value = true
        updateLocationUpdates()
    }

    /** Navegación guiada en pantalla: GPS cada segundo, aunque no haya nodo ni se comparta la posición. */
    private var guidedLocation = false

    fun setGuidedLocation(on: Boolean) {
        if (on == guidedLocation) return
        guidedLocation = on
        phoneLocation.setFast(on)
        updateLocationUpdates()
    }

    private fun updateLocationUpdates() {
        val forNode = _sharePosition.value && link.value == LinkState.Connected
        if (locationPermitted && (forNode || guidedLocation)) phoneLocation.start()
        else phoneLocation.stop()
    }

    /**
     * Le pasa al nodo la posición del teléfono. El nodo la difunde por el primer canal con
     * position_precision > 0 (el privado del grupo), con su difusión "smart".
     * Mandamos si nos movimos >= 10 m (cada 30 s como mucho) o cada 2 min igual, para que
     * el nodo tenga hora y posición frescas. El firmware descarta más de una cada 10 s.
     */
    private fun maybeSendPosition(loc: Location) {
        if (!loc.hasAccuracy() || loc.accuracy <= MAX_FIX_ACCURACY_M) lastFix = loc
        val me = _myNodeNum.value ?: return
        if (link.value != LinkState.Connected || !_sharePosition.value) return
        if (loc.hasAccuracy() && loc.accuracy > MAX_FIX_ACCURACY_M) return
        val now = System.currentTimeMillis()
        val since = now - _lastPosSent.value
        val moved = lastSentFix?.distanceTo(loc) ?: Float.MAX_VALUE
        val due = since >= POS_HEARTBEAT_MS || (since >= POS_MIN_INTERVAL_MS && moved >= POS_MIN_MOVE_M)
        if (!due) return
        _lastPosSent.value = now
        lastSentFix = loc
        viewModelScope.launch {
            try {
                // Android da la altitud elipsoidal; desde Android 14 se puede pasar al nivel del mar.
                if (android.os.Build.VERSION.SDK_INT >= 34 && loc.hasAltitude()) withContext(Dispatchers.IO) {
                    runCatching { android.location.altitude.AltitudeConverter().addMslAltitudeToLocation(getApplication(), loc) }
                }
                if (!sendPosition(PhoneLocation.toPacket(loc, me, newPacketId()))) _lastPosSent.value = 0L
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                Log.e(TAG, "no pude mandar la posición", e)
                _lastPosSent.value = 0L
            }
        }
    }

    /**
     * Config de posición del nodo para rastreo de campo: difusión "smart" (sale antes si se mueve
     * 25 m, como mucho una por minuto) y un latido cada 5 min. Nada de posición fija: así el nodo
     * acepta la del teléfono. Respeta el resto de lo que ya tenga (pines de GPS, flags).
     */
    private fun trackingPosition(current: PositionConfig?): PositionConfig =
        (current?.toBuilder() ?: PositionConfig.newBuilder())
            .setFixedPosition(false)
            .setPositionBroadcastSmartEnabled(true)
            .setBroadcastSmartMinimumDistance(25)
            .setBroadcastSmartMinimumIntervalSecs(60)
            .setPositionBroadcastSecs(300)
            .build()

    private var lastDevice: BluetoothDevice? = null
    private var lastLoaded: String? = null
    private var applyJob: Job? = null

    /**
     * ¿Es un nodo Meshtastic? Por el servicio anunciado o, si el anuncio no lo trae (pasa con
     * algunas placas y celulares), por el nombre por defecto del firmware: "<nombre>_abcd".
     */
    private fun looksMeshtastic(d: BluetoothDevice, uuids: List<ParcelUuid>?, name: String?): Boolean =
        uuids?.any { it.uuid == MeshUuids.SERVICE } == true ||
            runCatching { d.uuids?.any { it.uuid == MeshUuids.SERVICE } == true }.getOrDefault(false) ||
            (name != null && MESH_NAME.matches(name))

    /**
     * Cada nodo queda en su fila: se actualiza su señal, pero no se reordena la lista con cada lectura
     * (con dos nodos de señal parecida las filas se cruzaban justo al tocar, y se conectaba el otro).
     * Uno nuevo entra según su señal, entre los que ya estaban.
     */
    private fun addFound(f: FoundDevice) = _found.update { list ->
        val i = list.indexOfFirst { it.device.address == f.device.address }
        when {
            i >= 0 -> list.toMutableList().also { it[i] = f }
            else -> {
                val at = list.indexOfFirst { f.rssi != NO_RSSI && (it.rssi == NO_RSSI || it.rssi < f.rssi) }
                list.toMutableList().also { if (at < 0) it.add(f) else it.add(at, f) }
            }
        }
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val d = result.device
            val adName = result.scanRecord?.deviceName ?: runCatching { d.name }.getOrNull()
            if (!looksMeshtastic(d, result.scanRecord?.serviceUuids, adName)) return
            addFound(FoundDevice(d, adName ?: d.address, result.rssi, d.bondState == BluetoothDevice.BOND_BONDED))
        }

        override fun onBatchScanResults(results: MutableList<ScanResult>) = results.forEach { onScanResult(0, it) }

        override fun onScanFailed(errorCode: Int) {
            _scanning.value = false
            _scanHint.value = "No se pudo buscar (error $errorCode). Apagá y prendé el Bluetooth y probá de nuevo."
        }
    }

    private var scanTimeout: Job? = null

    fun startScan() {
        val a = adapter
        if (a == null || !a.isEnabled) {
            _scanHint.value = "El Bluetooth del teléfono está apagado."
            return
        }
        val scanner = a.bluetoothLeScanner ?: return
        // Android 8–11 no devuelve ningún resultado si la ubicación del teléfono está apagada.
        val lm = getApplication<Application>().getSystemService(android.location.LocationManager::class.java)
        _scanHint.value = if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S && lm != null &&
            !androidx.core.location.LocationManagerCompat.isLocationEnabled(lm)
        ) "Prendé la ubicación del teléfono: en este Android hace falta para buscar por Bluetooth." else null
        // Los nodos ya emparejados van primero aunque no estén anunciándose
        // (un nodo conectado a otra app deja de anunciarse).
        _found.value = emptyList()
        runCatching { a.bondedDevices }.getOrNull().orEmpty()
            .filter { looksMeshtastic(it, null, runCatching { it.name }.getOrNull()) }
            .forEach { addFound(FoundDevice(it, runCatching { it.name }.getOrNull() ?: it.address, NO_RSSI, true)) }
        // Sin filtro por hardware: en varios celulares el filtro por UUID de 128 bits no anda.
        // Filtramos en onScanResult.
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        try {
            scanner.startScan(null, settings, scanCallback)
        } catch (e: Exception) {
            _scanHint.value = "No se pudo buscar: ${e.message}"
            return
        }
        _scanning.value = true
        scanTimeout?.cancel()
        scanTimeout = viewModelScope.launch { kotlinx.coroutines.delay(SCAN_MS); stopScan() }
    }

    fun stopScan() {
        scanTimeout?.cancel()
        if (!_scanning.value) return
        runCatching { adapter?.bluetoothLeScanner?.stopScan(scanCallback) }
        _scanning.value = false
    }

    /** El emparejamiento (diálogo de PIN de Android) ocurre dentro de la conexión. */
    fun pairAndConnect(d: FoundDevice) = connect(d)

    fun connect(d: FoundDevice) {
        stopScan()
        connectDevice(d.device)
    }

    private fun connectDevice(device: BluetoothDevice) {
        _keepAlive.value = true
        lastDevice = device
        _nodes.value = emptyMap()
        _channels.value = emptyMap()
        _lora.value = null
        _position.value = null
        _device.value = null
        _network.value = null
        _security.value = null
        _owner.value = null
        _metadata.value = null
        _lastPosSent.value = 0L
        lastSentFix = null
        if (lastLoaded != device.address) {
            _myNodeNum.value = null
            _messages.value = emptyList()
            _tracks.value = emptyMap()
            _waypoints.value = emptyMap()
        }
        lastLoaded = device.address
        ble.connect(device)
    }

    fun submitPin(pin: String) = ble.submitPin(pin)

    /**
     * Para configurar otro nodo: suelta el actual (sin reconectar solo) y empieza a buscar.
     * El nodo que se suelta vuelve a anunciarse y también aparece en la lista.
     */
    fun switchNode() {
        disconnect()
        startScan()
    }

    /** El botón CANCELAR mientras se aplica o se reconecta: corta todo y suelta el Bluetooth. */
    fun cancelApply() {
        applyJob?.cancel(); applyJob = null
        _keepAlive.value = false
        reconnectJob?.cancel(); reconnectJob = null
        ble.disconnect()
        _apply.value = ApplyState.Failed("cancelado: conectá a mano cuando el nodo esté listo")
    }

    fun disconnect() {
        _keepAlive.value = false
        reconnectJob?.cancel(); reconnectJob = null
        applyJob?.cancel()
        _apply.value = ApplyState.Idle
        ble.disconnect()
    }

    // ---------- Grupo ----------

    /** El ChannelSet que tiene hoy el nodo (para mostrar el QR). */
    fun currentChannelSet(): ChannelSet? {
        val ch = _channels.value
        val primary = ch.values.firstOrNull { it.role == Channel.Role.PRIMARY } ?: return null
        val b = ChannelSet.newBuilder().addSettings(primary.settings)
        ch.values.filter { it.role == Channel.Role.SECONDARY }.sortedBy { it.index }
            .forEach { b.addSettings(it.settings) }
        _lora.value?.let { b.setLoraConfig(it) }
        return b.build()
    }

    /** ¿El canal principal es un grupo privado? (si no, la posición sale por el público). */
    fun hasPrivateGroup(): Boolean =
        _channels.value[0]?.let { it.role == Channel.Role.PRIMARY && Group.isPrivate(it.settings) } == true

    /** Los grupos del nodo: sus canales privados, del principal (0) para adelante. */
    fun privateGroups(): List<Channel> = _channels.value.values
        .filter { it.role != Channel.Role.DISABLED && Group.isPrivate(it.settings) }.sortedBy { it.index }

    /** Nombre del grupo del canal [index], o null si ese canal no es un grupo. */
    fun groupName(index: Int): String? =
        _channels.value[index]?.takeIf { it.role != Channel.Role.DISABLED && Group.isPrivate(it.settings) }?.settings?.name

    /** Cuántos miembros (con prueba) tiene el grupo del canal [index], sin contarnos. */
    fun groupMemberCount(index: Int): Int {
        val ch = _channels.value[index] ?: return 0
        return groupMembers[Group.fingerprint(ch.settings)]?.count { it != _myNodeNum.value } ?: 0
    }

    /**
     * El QR de UN grupo: su canal privado + el público + la radio. Así quien lo escanea entra a
     * ese grupo solo, aunque este nodo esté en varios.
     */
    fun groupChannelSet(index: Int): ChannelSet? {
        val ch = _channels.value[index]?.takeIf { Group.isPrivate(it.settings) } ?: return null
        val b = ChannelSet.newBuilder().addSettings(ch.settings)
        val public = _channels.value.values.firstOrNull { it.role != Channel.Role.DISABLED && !Group.isPrivate(it.settings) }
        b.addSettings(public?.settings ?: Group.publicSettings())
        _lora.value?.let { b.setLoraConfig(it) }
        return b.build()
    }

    /**
     * ¿Se puede sumar este grupo sin cambiar la radio? Un nodo tiene una sola radio para todos sus
     * canales: región, modo y slot tienen que ser los mismos. Devuelve el motivo si no, o null.
     */
    fun addIncompatibility(set: ChannelSet): String? {
        if (!set.hasLoraConfig()) return null
        val g = set.loraConfig
        val cur = _lora.value ?: return null
        val diff = buildList {
            if (g.region != cur.region) add("región ${g.region} (este nodo: ${cur.region})")
            if (g.modemPreset != cur.modemPreset || g.usePreset != cur.usePreset) add("modo ${g.modemPreset} (este nodo: ${cur.modemPreset})")
            if (g.channelNum != 0 && cur.channelNum != 0 && g.channelNum != cur.channelNum) add("slot ${g.channelNum} (este nodo: ${cur.channelNum})")
        }
        return if (diff.isEmpty()) null else diff.joinToString(", ")
    }

    /**
     * Qué le cambia al nodo aplicar [set] reemplazando todo: la radio (región, modo, frecuencia,
     * saltos), el rastreo de posición y los grupos que se pierden. Lista vacía: nada que no se vea
     * en el resumen. Para mostrarlo antes de que el usuario confirme.
     */
    fun replaceChanges(set: ChannelSet): List<String> = buildList {
        val cur = _lora.value
        if (set.hasLoraConfig() && cur != null) {
            val new = Group.mergeLora(set.loraConfig, cur)
            fun slot(l: LoRaConfig, primary: String): Int? = if (l.channelNum != 0) l.channelNum
                else Regions.slotCount(l.region, l.modemPreset)?.let { Group.slotFor(Regions.channelName(primary, l), it) }
            fun freq(l: LoRaConfig, primary: String): String {
                if (l.overrideFrequency > 0f) return "%.3f MHz (fija a mano)".format(l.overrideFrequency)
                val sl = slot(l, primary) ?: return "?"
                val f = Regions.frequencyMHz(l.region, l.modemPreset, sl)
                return if (f != null) "%.3f MHz (slot %d)".format(f, sl) else "slot $sl"
            }
            if (new.region != cur.region) add("Región: ${cur.region} → ${new.region}")
            if (new.modemPreset != cur.modemPreset || new.usePreset != cur.usePreset)
                add("Modo de la radio: ${Regions.presetName(cur.modemPreset)} → ${if (new.usePreset) Regions.presetName(new.modemPreset) else "a medida"}")
            val fOld = freq(cur, _channels.value[0]?.settings?.name.orEmpty())
            val fNew = freq(new, set.settingsList.firstOrNull()?.name.orEmpty())
            if (fOld != fNew) add("Frecuencia: $fOld → $fNew")
            if (new.channelNum == 0) add("La frecuencia sale del nombre del grupo: si alguien lo renombra, cambia.")
            if (new.hopLimit != cur.hopLimit) add("Saltos: ${cur.hopLimit} → ${new.hopLimit}")
        }
        val pos = _position.value
        val want = trackingPosition(pos)
        if (pos == null || pos != want) {
            val bits = buildList {
                if (pos?.fixedPosition == true) add("se le saca la posición fija")
                if (pos?.positionBroadcastSmartEnabled != true) add("manda su posición al moverse (cada 25 m, no más de una por minuto)")
                if (pos?.positionBroadcastSecs != 300) add(if (isEmpty()) "si está quieto, la manda cada 5 min" else "y si está quieto, cada 5 min")
            }
            if (bits.isNotEmpty()) add("Rastreo: ${bits.joinToString(", ")}.")
        }
        val keep = set.settingsList.filter { Group.isPrivate(it) }.map { Group.fingerprint(it) }.toSet()
        val lost = privateGroups().filter { Group.fingerprint(it.settings) !in keep }.map { groupName(it.index) ?: "canal ${it.index}" }
        if (lost.isNotEmpty()) add("Salís de: ${lost.joinToString(", ")}.")
    }

    /** Los grupos privados de [set] que este nodo todavía no tiene. */
    fun newGroupsIn(set: ChannelSet): List<ChannelSettings> {
        val have = privateGroups().map { Group.fingerprint(it.settings) }.toSet()
        return set.settingsList.filter { Group.isPrivate(it) && Group.fingerprint(it) !in have }
    }

    /**
     * Suma los grupos privados de [set] como canales secundarios, sin tocar los que ya hay ni la
     * radio. La posición automática sigue saliendo por el principal.
     */
    fun addGroups(set: ChannelSet) = runEdit("Sumando el grupo…", "Grupo sumado: ahora estás en ${privateGroups().size + newGroupsIn(set).size} grupos.") { me ->
        val add = newGroupsIn(set)
        if (add.isEmpty()) error("ya estás en ese grupo")
        val used = _channels.value.filterValues { it.role != Channel.Role.DISABLED }.keys
        val free = (1 until MAX_CHANNELS).filter { it !in used }
        if (free.size < add.size) error("no quedan canales libres (un nodo tiene 8)")
        add.zip(free).forEach { (s, i) ->
            val ch = Channel.newBuilder().setIndex(i).setSettings(s).setRole(Channel.Role.SECONDARY)
            sendAdmin(me, AdminMessage.newBuilder().setSetChannel(ch).build())
        }
    }

    /**
     * Pasa el grupo del canal [index] al lugar del principal (0), intercambiándolos. El principal
     * es el que recibe la posición automática y la ficha del nodo. Los mensajes y waypoints de
     * cada grupo se mueven con él.
     */
    fun makePrimary(index: Int) = runEdit("Cambiando el grupo principal…", "Listo: ${groupName(index).orEmpty()} es el principal.") { me ->
        swapChannels(me, 0, index)
    }

    /** Sale del grupo del canal [index]. Si es el principal, antes pasa otro canal a ese lugar. */
    fun leaveGroup(index: Int) = runEdit("Saliendo del grupo…", "Saliste de ${groupName(index).orEmpty()}.") { me ->
        var target = index
        if (index == 0) {
            val next = privateGroups().firstOrNull { it.index != 0 }?.index
                ?: _channels.value.values.filter { it.role != Channel.Role.DISABLED && it.index != 0 }.minOfOrNull { it.index }
                ?: error("es el único canal del nodo: creá o sumá otro antes de salir")
            swapChannels(me, 0, next)
            target = next
        }
        val off = Channel.newBuilder().setIndex(target).setSettings(ChannelSettings.getDefaultInstance()).setRole(Channel.Role.DISABLED)
        sendAdmin(me, AdminMessage.newBuilder().setSetChannel(off).build())
    }

    private suspend fun swapChannels(me: Int, a: Int, b: Int) {
        if (a == b) return
        val ca = _channels.value[a] ?: error("no existe el canal $a")
        val cb = _channels.value[b] ?: error("no existe el canal $b")
        // Si el slot de frecuencia no está fijo, sale del nombre del principal: lo fijamos en el actual.
        val lora = _lora.value
        if (lora != null && lora.channelNum == 0 && (a == 0 || b == 0)) {
            Regions.slotCount(lora.region, lora.modemPreset)?.let { slots ->
                val primaryName = _channels.value[0]?.settings?.name.orEmpty()
                sendAdmin(me, AdminMessage.newBuilder().setSetConfig(
                    Config.newBuilder().setLora(lora.toBuilder().setChannelNum(Group.slotFor(Regions.channelName(primaryName, lora), slots)))
                ).build())
            }
        }
        fun role(i: Int) = if (i == 0) Channel.Role.PRIMARY else Channel.Role.SECONDARY
        sendAdmin(me, AdminMessage.newBuilder().setSetChannel(Channel.newBuilder().setIndex(a).setSettings(cb.settings).setRole(role(a))).build())
        sendAdmin(me, AdminMessage.newBuilder().setSetChannel(Channel.newBuilder().setIndex(b).setSettings(ca.settings).setRole(role(b))).build())
        remapChannels(mapOf(a to b, b to a))
    }

    /** Los mensajes, lo leído y los waypoints de cada canal siguen a su grupo cuando cambia de lugar. */
    private fun remapChannels(m: Map<Int, Int>) {
        val me = _myNodeNum.value ?: return
        fun key(i: Int) = Conv.Channel(i).key
        val convs = m.entries.associate { (from, to) -> key(from) to key(to) }
        _messages.update { list ->
            list.map { msg ->
                val to = convs[msg.conv]
                if (to != null) msg.copy(conv = to, channel = m[msg.channel] ?: msg.channel) else msg
            }
        }
        persist()
        val read = _lastRead.value
        val e = prefs.edit()
        _lastRead.value = read.mapKeys { (k, _) -> convs[k] ?: k }
        for ((from, to) in convs) e.putLong(readKey(me, to), read[from] ?: 0L)
        e.apply()
        _waypoints.update { w -> w.mapValues { (_, x) -> m[x.channel]?.let { x.copy(channel = it) } ?: x } }
        persistWaypoints()
    }

    fun newGroup(name: String): ChannelSet = Group.create(name, _lora.value)

    /**
     * Le cambia el nombre al grupo (el canal principal), con la misma clave. El nombre entra en el
     * "hash" del canal que viaja en cada paquete: hasta que los demás escaneen el QR nuevo no se
     * leen entre ustedes. Si el slot de frecuencia no está fijo, sale del nombre: lo fijamos en el
     * actual para no cambiar de frecuencia.
     */
    fun renameGroup(name: String, index: Int = 0) = runEdit("Cambiando el nombre del grupo…", "Grupo renombrado: compartí el QR nuevo.") { me ->
        val ch0 = _channels.value[index] ?: error("el nodo no tiene ese canal")
        val lora = _lora.value
        if (index == 0 && lora != null && lora.channelNum == 0) {
            val slots = Regions.slotCount(lora.region, lora.modemPreset)
            if (slots != null) {
                val old = ch0.settings.name
                sendAdmin(me, AdminMessage.newBuilder().setSetConfig(
                    Config.newBuilder().setLora(lora.toBuilder().setChannelNum(Group.slotFor(Regions.channelName(old, lora), slots)))
                ).build())
            }
        }
        val renamed = ch0.toBuilder().setSettings(ch0.settings.toBuilder().setName(name.take(Group.MAX_NAME)))
        sendAdmin(me, AdminMessage.newBuilder().setSetChannel(renamed).build())
    }

    fun dismissApply() {
        _apply.value = ApplyState.Idle
    }

    /**
     * Escribe el ChannelSet en el nodo dentro de una transacción de edición:
     * begin_edit → set_channel (0..7) → set_config(lora) → commit_edit.
     * Al hacer commit el nodo guarda, apaga el BLE y puede reiniciarse: reconectamos solos.
     */
    fun applyChannelSet(set: ChannelSet) = runEdit("Escribiendo canales en el nodo…", "Grupo aplicado al nodo.") { me ->
        for (i in 0 until MAX_CHANNELS) {
            val ch = Channel.newBuilder().setIndex(i)
            if (i < set.settingsCount) {
                ch.setSettings(set.getSettings(i))
                    .setRole(if (i == 0) Channel.Role.PRIMARY else Channel.Role.SECONDARY)
            } else {
                ch.setSettings(ChannelSettings.getDefaultInstance()).setRole(Channel.Role.DISABLED)
            }
            sendAdmin(me, AdminMessage.newBuilder().setSetChannel(ch).build())
        }
        if (set.hasLoraConfig()) {
            val lora = Group.mergeLora(set.loraConfig, _lora.value)
            sendAdmin(me, AdminMessage.newBuilder().setSetConfig(Config.newBuilder().setLora(lora)).build())
        }
        val pos = trackingPosition(_position.value)
        if (pos != _position.value) {
            sendAdmin(me, AdminMessage.newBuilder().setSetConfig(Config.newBuilder().setPosition(pos)).build())
        }
        val primary = set.settingsList.firstOrNull()
        resetGroup(me, primary?.takeIf { Group.isPrivate(it) }?.let { Group.fingerprint(it) })
    }

    /** Grupos nuevos (reemplazan a todos): nadie es miembro hasta que lo oigamos por un privado. */
    private fun resetGroup(me: Int, id: String?) {
        val now = System.currentTimeMillis() / 1000
        val e = prefs.edit().putLong(sinceKey(me), now).putString(idKey(me), id).remove(groupKey(me))
        for (fp in groupMembers.keys) e.remove(memberKey(me, fp))
        e.apply()
        _groupSince.value = now
        groupMembers = emptyMap()
        groupNums = emptySet()
        _nodes.update { m -> m.mapValues { it.value.copy(group = false, groups = emptySet()) } }
    }

    /** Huella del grupo que tiene ahora el nodo, o null si el primario no es privado. */
    private fun currentGroupId(): String? =
        _channels.value[0]?.takeIf { it.role == Channel.Role.PRIMARY && Group.isPrivate(it.settings) }
            ?.let { Group.fingerprint(it.settings) }

    /**
     * Si el grupo del nodo no es el que anotamos (se cambió por fuera de esta app, o es la
     * primera vez con esta versión), los miembros guardados no valen: se empieza de cero.
     */
    private fun syncGroup() {
        val me = _myNodeNum.value ?: return
        val groups = privateGroups()
        if (groups.isEmpty()) {
            groupNums = emptySet()
            return
        }
        val since = _groupSince.value
        val legacyId = prefs.getString(idKey(me), null)
        val m = groupMembers.toMutableMap()
        for (ch in groups) {
            val fp = Group.fingerprint(ch.settings)
            if (fp in m) continue
            var set = prefs.getStringSet(memberKey(me, fp), emptySet()).orEmpty()
                .mapNotNull { it.toLongOrNull(16)?.toInt() }.toSet()
            // Hasta la 2.3: un solo grupo, guardado sin huella. Pasa a ser el del grupo que era.
            if (legacyId == fp) set = set + loadGroup(me)
            // Lo que probaron tus otros nodos con el mismo grupo también vale: la prueba es la clave.
            set = set + loadShared(fp) - me
            // Los mensajes guardados de ese canal también prueban que el emisor tiene la clave.
            set = set + _messages.value
                .filter { !it.mine && it.conv == Conv.Channel(ch.index).key && it.time >= since && it.from != me }
                .map { it.from }
            m[fp] = set
            if (set.isNotEmpty()) { saveMembers(me, fp, set); addShared(fp, set) }
        }
        groupMembers = m
        groupNums = groups.flatMap { m[Group.fingerprint(it.settings)].orEmpty() }.toSet()
        currentGroupId()?.let { if (it != legacyId) prefs.edit().putString(idKey(me), it).apply() }
        _nodes.update { nodes -> nodes.mapValues { (num, n) -> n.copy(group = num in groupNums, groups = groupsOf(num)) } }
    }

    /** Índices de los canales privados en cuyo grupo está [num]. */
    private fun groupsOf(num: Int): Set<Int> = privateGroups()
        .filter { num in groupMembers[Group.fingerprint(it.settings)].orEmpty() }.map { it.index }.toSet()

    private fun memberKey(me: Int, fp: String) = "groupm:%08x:%s".format(me, fp)

    private fun saveMembers(me: Int, fp: String, set: Set<Int>) {
        prefs.edit().putStringSet(memberKey(me, fp), set.map { "%08x".format(it) }.toSet()).apply()
    }

    /**
     * Miembros de un grupo para todos los nodos de esta app, no solo el conectado: un paquete
     * descifrado con la clave del grupo prueba que el emisor la tiene, lo haya oído el nodo que
     * sea. Así un nodo recién conectado (o recién flasheado) arranca con el grupo completo.
     */
    private fun sharedKey(fp: String) = "groupshared:$fp"

    private fun loadShared(fp: String): Set<Int> {
        val key = sharedKey(fp)
        val raw = prefs.getStringSet(key, null) ?: run {
            // Primera vez con esta versión: se juntan los miembros que tenía cada nodo con ese grupo.
            val suffix = ":$fp"
            val all = prefs.all.filterKeys { it.startsWith("groupm:") && it.endsWith(suffix) }
                .values.flatMap { (it as? Set<*>).orEmpty().filterIsInstance<String>() }.toSet()
            prefs.edit().putStringSet(key, all).apply()
            all
        }
        return raw.mapNotNull { it.toLongOrNull(16)?.toInt() }.toSet()
    }

    private fun addShared(fp: String, nums: Set<Int>) {
        val now = loadShared(fp)
        if (now.containsAll(nums)) return
        prefs.edit().putStringSet(sharedKey(fp), (now + nums).map { "%08x".format(it) }.toSet()).apply()
    }

    private fun removeShared(fp: String, nums: Set<Int>) {
        val now = loadShared(fp)
        if (now.none { it in nums }) return
        prefs.edit().putStringSet(sharedKey(fp), (now - nums).map { "%08x".format(it) }.toSet()).apply()
    }

    private fun groupKey(me: Int) = "group:%08x".format(me)
    private fun idKey(me: Int) = "groupId:%08x".format(me)
    private fun sinceKey(me: Int) = "groupSince:%08x".format(me)

    private fun loadGroup(me: Int): Set<Int> =
        prefs.getStringSet(groupKey(me), emptySet()).orEmpty().mapNotNull { it.toLongOrNull(16)?.toInt() }.toSet()

    /**
     * Anota un miembro probado del grupo del canal [channel] (y lo guarda, para que siga siéndolo
     * al reconectar). Un paquete por un canal privado prueba que el emisor tiene esa clave.
     */
    private fun markGroup(num: Int, channel: Int?) {
        val me = _myNodeNum.value ?: return
        if (channel == null || num == me) return
        val ch = _channels.value[channel]?.takeIf { it.role != Channel.Role.DISABLED && Group.isPrivate(it.settings) } ?: return
        val fp = Group.fingerprint(ch.settings)
        val set = groupMembers[fp].orEmpty()
        if (num in set) return
        val now = set + num
        groupMembers = groupMembers + (fp to now)
        groupNums = groupNums + num
        saveMembers(me, fp, now)
        addShared(fp, setOf(num))
    }

    /**
     * Guarda los ajustes que cambiaron en el nodo conectado, en una sola transacción.
     * Orden: el dueño antes que el rol (un rol nuevo instala defaults, p. ej. is_unmessagable,
     * que un set_owner posterior pisaría) y el rol antes que la posición (para que lo que
     * eligió el usuario le gane a los defaults del rol).
     */
    fun saveNodeSettings(e: NodeEdits) = runEdit(
        "Guardando los ajustes…",
        if (e.device?.role in BLUETOOTH_OFF_ROLES) "Guardado. Como router, el nodo apaga el Bluetooth: la app ya no se puede conectar."
        else "Ajustes guardados.",
        // Un router (ROUTER / ROUTER_LATE) en un ESP32 apaga el Bluetooth al segundo de quedar sin
        // teléfono (wait_bluetooth_secs = 1 y light sleep, PowerFSM.cpp / Default.h): reintentar
        // conectar es inútil y dejaba la app colgada varios minutos.
        reconnect = e.device?.role !in BLUETOOTH_OFF_ROLES,
    ) { me ->
        fun cfg(c: Config.Builder) = AdminMessage.newBuilder().setSetConfig(c).build()
        e.owner?.let { sendAdmin(me, AdminMessage.newBuilder().setSetOwner(it).build()) }
        e.device?.let { sendAdmin(me, cfg(Config.newBuilder().setDevice(it))) }
        if (e.removeFixed) sendAdmin(me, AdminMessage.newBuilder().setRemoveFixedPosition(true).build())
        e.position?.let { sendAdmin(me, cfg(Config.newBuilder().setPosition(it))) }
        e.fixed?.let { sendAdmin(me, AdminMessage.newBuilder().setSetFixedPosition(it).build()) }
        e.lora?.let { sendAdmin(me, cfg(Config.newBuilder().setLora(it))) }
        for (ch in e.channels) sendAdmin(me, AdminMessage.newBuilder().setSetChannel(ch).build())
    }

    /**
     * Red WiFi del nodo: [ssid], [psk] (vacía = la que ya tiene: el firmware conserva la guardada si
     * recibe "sekrit", AdminModule.cpp writeSecret) y si queda prendido. En ESP32, con WiFi el Bluetooth
     * no arranca (main-esp32.cpp): prenderlo corta la app y no tiene sentido reconectar.
     */
    fun saveWifi(ssid: String, psk: String, enabled: Boolean) {
        val net = _network.value ?: Config.NetworkConfig.getDefaultInstance()
        val next = net.toBuilder()
            .setWifiSsid(ssid.trim())
            .setWifiPsk(psk.ifEmpty { "sekrit" })
            .setWifiEnabled(enabled)
            .build()
        runEdit(
            "Guardando el WiFi…",
            if (enabled) "WiFi prendido. El nodo reinicia sin Bluetooth: la app ya no se puede conectar hasta que lo apagues."
            else "WiFi guardado.",
            reconnect = !enabled,
        ) { me ->
            sendAdmin(me, AdminMessage.newBuilder().setSetConfig(Config.newBuilder().setNetwork(next)).build())
        }
    }

    fun rebootNode() = runEdit("Reiniciando el nodo…", "Nodo reiniciado.", transaction = false) { me ->
        sendAdmin(me, AdminMessage.newBuilder().setRebootSeconds(2).build())
    }

    /** Borra la lista de nodos conocidos (guarda los favoritos) y reinicia. Sirve para limpiar fantasmas. */
    fun forgetNodes() = runEdit("Borrando la lista de nodos…", "Lista de nodos borrada.", transaction = false) { me ->
        sendAdmin(me, AdminMessage.newBuilder().setNodedbReset(true).build())
    }

    /**
     * Olvida nodos sueltos (fantasmas, duplicados): el nodo conectado los borra de su lista con
     * `remove_by_nodenum`, sin reiniciar, y salen del mapa y de la lista. Si alguno vuelve a
     * transmitir, reaparece solo. Devuelve cuántos mandó a borrar (0 sin conexión).
     */
    fun forgetSome(nums: Collection<Int>): Int {
        val me = _myNodeNum.value ?: return 0
        if (link.value != LinkState.Connected) return 0
        val list = nums.filter { it != me }
        if (list.isEmpty()) return 0
        viewModelScope.launch {
            for (n in list) sendAdmin(me, AdminMessage.newBuilder().setRemoveByNodenum(n).build())
        }
        _nodes.update { it - list.toSet() }
        for (n in list) { publicKeys.remove(n); keyConflicts.remove(n) }
        if (list.any { it in groupNums }) {
            val gone = list.toSet()
            groupMembers = groupMembers.mapValues { (fp, set) ->
                (set - gone).also { if (it.size != set.size) saveMembers(me, fp, it) }
            }
            // Olvidado (fantasma, duplicado): tampoco cuenta para los otros nodos.
            for (fp in groupMembers.keys) removeShared(fp, gone)
            groupNums = groupNums - gone
        }
        return list.size
    }

    /**
     * Marca o desmarca un nodo como favorito en el nodo conectado (`set_favorite_node` /
     * `remove_favorite_node`, sin reiniciar). En rol Base, el nodo prioriza los paquetes de sus
     * favoritos y hacia ellos. Devuelve false sin conexión.
     */
    fun setFavorite(num: Int, on: Boolean): Boolean {
        val me = _myNodeNum.value ?: return false
        if (link.value != LinkState.Connected || num == me) return false
        viewModelScope.launch {
            sendAdmin(me, AdminMessage.newBuilder().apply { if (on) setSetFavoriteNode(num) else setRemoveFavoriteNode(num) }.build())
        }
        _nodes.update { m -> m[num]?.let { m + (num to it.copy(favorite = on)) } ?: m }
        return true
    }

    // ---------- Fichas recordadas (nombre y rol de cada nodo) ----------

    /** Lo que la app sabe de un nodo aunque el nodo conectado pierda su ficha (NodeInfo). */
    private data class Ident(val longName: String, val shortName: String, val role: DeviceConfig.Role?, val hw: MeshProtos.HardwareModel?)

    private val idents: MutableMap<Int, Ident> by lazy { loadIdents() }

    private fun loadIdents(): MutableMap<Int, Ident> =
        prefs.getStringSet("idents", emptySet()).orEmpty().mapNotNull { e ->
            val k = e.substringBefore('=').toLongOrNull(16)?.toInt() ?: return@mapNotNull null
            val f = e.substringAfter('=').split('')
            if (f.size != 4) return@mapNotNull null
            k to Ident(
                f[0], f[1],
                f[2].toIntOrNull()?.let { DeviceConfig.Role.forNumber(it) },
                f[3].toIntOrNull()?.let { MeshProtos.HardwareModel.forNumber(it) },
            )
        }.toMap().toMutableMap()

    private fun rememberIdent(num: Int, u: MeshProtos.User) {
        if (u.longName.isEmpty() && u.shortName.isEmpty()) return
        val id = Ident(u.longName, u.shortName, DeviceConfig.Role.forNumber(u.roleValue), MeshProtos.HardwareModel.forNumber(u.hwModelValue))
        if (idents[num] == id) return
        idents[num] = id
        // Tope: los 400 más recientes alcanzan de sobra (la NodeDB del nodo guarda menos).
        while (idents.size > 400) idents.remove(idents.keys.first())
        prefs.edit().putStringSet("idents", idents.map { (k, v) ->
            "%08x=%s".format(k, listOf(v.longName, v.shortName, v.role?.number ?: "", v.hw?.number ?: "").joinToString(""))
        }.toSet()).apply()
    }

    private val identAsked = mutableMapOf<Int, Long>()

    /**
     * Le pide la ficha a un nodo: le manda la nuestra (NODEINFO_APP) con want_response, como la app
     * oficial; el firmware contesta con la suya. Gasta aire: solo cuando lo pide el usuario, y como
     * mucho una vez por minuto por nodo. Devuelve false sin conexión o si se pidió hace poco.
     */
    fun requestNodeInfo(num: Int): Boolean {
        val me = _myNodeNum.value ?: return false
        val owner = _owner.value ?: return false
        if (BuildConfig.DEMO || link.value != LinkState.Connected || num == me) return false
        val now = System.currentTimeMillis()
        if (now - (identAsked[num] ?: 0L) < 60_000) return false
        identAsked[num] = now
        val packet = MeshPacket.newBuilder()
            .setTo(num)
            .setId(newPacketId())
            .setChannel(_nodes.value[num]?.channel ?: 0)
            .setDecoded(MeshProtos.Data.newBuilder().setPortnum(PortNum.NODEINFO_APP).setPayload(owner.toByteString()).setWantResponse(true))
            .build()
        viewModelScope.launch { runCatching { ble.send(ToRadio.newBuilder().setPacket(packet).build()) } }
        return true
    }

    /** El último traceroute pedido: a quién, y cómo va (esperando, con el camino, o con el error). */
    data class Trace(
        val target: Int,
        val packetId: Int,
        val sentAt: Long,
        val path: TraceRoute.Path? = null,
        val error: String? = null,
        val doneAt: Long? = null,
    ) {
        val waiting get() = path == null && error == null
    }

    private val _trace = MutableStateFlow<Trace?>(null)
    val trace: StateFlow<Trace?> = _trace
    private var traceTimeout: Job? = null

    /**
     * Traza la ruta hasta un nodo (TRACEROUTE_APP con want_response, como la app oficial). Gasta aire
     * en toda la red: uno a la vez, y el firmware no deja más de uno cada 30 s. Devuelve null si salió,
     * o por qué no.
     */
    fun traceRoute(num: Int): String? {
        val me = _myNodeNum.value ?: return "Sin conexión con el nodo."
        if (BuildConfig.DEMO || link.value != LinkState.Connected) return "Sin conexión con el nodo."
        if (num == me) return "Es tu propio nodo."
        val now = System.currentTimeMillis()
        _trace.value?.let { t ->
            if (t.waiting) return "Ya hay una ruta en curso: esperá la respuesta."
            val wait = TraceRoute.MIN_INTERVAL_MS - (now - t.sentAt)
            if (wait > 0) return "El nodo deja trazar una ruta cada 30 s: probá en ${(wait + 999) / 1000} s."
        }
        val id = newPacketId()
        val packet = MeshPacket.newBuilder()
            .setTo(num)
            .setId(id)
            .setChannel(_nodes.value[num]?.channel ?: 0)
            .setDecoded(
                MeshProtos.Data.newBuilder().setPortnum(PortNum.TRACEROUTE_APP)
                    .setPayload(MeshProtos.RouteDiscovery.getDefaultInstance().toByteString()).setWantResponse(true),
            )
            .build()
        _trace.value = Trace(num, id, now)
        traceTimeout?.cancel()
        traceTimeout = viewModelScope.launch {
            delay(TraceRoute.TIMEOUT_MS)
            _trace.update { t -> if (t?.packetId == id && t.waiting) t.copy(error = "No contestó.", doneAt = System.currentTimeMillis()) else t }
        }
        viewModelScope.launch {
            runCatching { ble.send(ToRadio.newBuilder().setPacket(packet).build()) }.onFailure {
                traceFailed(id, "No se pudo mandar.")
            }
        }
        return null
    }

    /** Borra el resultado (deja de dibujarse en el mapa). */
    fun clearTrace() {
        if (_trace.value?.waiting == true) return
        _trace.value = null
    }

    private fun traceFailed(id: Int, why: String) {
        _trace.update { t -> if (t?.packetId == id && t.waiting) t.copy(error = why, doneAt = System.currentTimeMillis()) else t }
        if (_trace.value?.packetId == id) traceTimeout?.cancel()
    }

    private fun onTraceroute(p: MeshPacket) {
        val t = _trace.value ?: return
        // Aunque ya se haya dado por fallado (un error de ruteo o el tiempo): si la respuesta llega, vale.
        if (p.decoded.requestId != t.packetId || t.path != null) return
        val me = _myNodeNum.value ?: return
        val r = try { MeshProtos.RouteDiscovery.parseFrom(p.decoded.payload) } catch (e: Exception) { return }
        traceTimeout?.cancel()
        _trace.value = t.copy(path = TraceRoute.parse(r, me, t.target), error = null, doneAt = System.currentTimeMillis())
    }

    /** Miembros del grupo que todavía no son favoritos del nodo conectado. */
    fun groupNotFavorite(): List<MeshNode> {
        val me = _myNodeNum.value
        return _nodes.value.values.filter { it.num != me && it.group && !it.favorite && !it.ignored }
    }

    /** Marca como favoritos a todos los del grupo. Devuelve cuántos. */
    fun favoriteGroup(): Int {
        val list = groupNotFavorite()
        if (list.isEmpty()) return 0
        val me = _myNodeNum.value ?: return 0
        if (link.value != LinkState.Connected) return 0
        viewModelScope.launch { for (n in list) sendAdmin(me, AdminMessage.newBuilder().setSetFavoriteNode(n.num).build()) }
        val nums = list.map { it.num }.toSet()
        _nodes.update { m -> m.mapValues { if (it.key in nums) it.value.copy(favorite = true) else it.value } }
        return list.size
    }

    /**
     * Posibles fantasmas: otro nodo con el mismo nombre largo se oyó más recientemente (pasa al
     * reflashear o cambiar de placa: el número de nodo cambia y el viejo queda en la lista), o no
     * se oye hace más de [GHOST_STALE_DAYS] días. Nunca el propio, ni favoritos ni ignorados.
     */
    fun ghostNodes(now: Long = System.currentTimeMillis() / 1000): List<MeshNode> {
        val me = _myNodeNum.value
        // Favoritos e ignorados nunca: un ignorado borrado vuelve a aparecer sin estar ignorado.
        val all = _nodes.value.values.filter { it.num != me && !it.favorite && !it.ignored }
        val dup = all.filter { n -> n.longName.isNotBlank() && duplicateOf(n) != null }
        val old = all.filter { it.lastHeard > 0 && now - it.lastHeard > GHOST_STALE_DAYS * 86_400L }
        return (dup + old).distinctBy { it.num }
    }

    /** El nodo más nuevo con el mismo nombre largo que [n], si [n] es el más viejo de los dos. */
    fun duplicateOf(n: MeshNode): MeshNode? {
        if (n.longName.isBlank()) return null
        return _nodes.value.values
            .filter { it.num != n.num && it.longName == n.longName && it.lastHeard > n.lastHeard }
            .maxByOrNull { it.lastHeard }
    }

    /** ¿El nodo ya tiene la config de posición para rastreo? (null = todavía no la leímos) */
    fun trackingConfigured(): Boolean? = _position.value?.let { it == trackingPosition(it) }

    /** Solo la config de posición para rastreo (nodos que ya tenían el grupo). */
    fun applyTracking() = runEdit("Ajustando la posición del nodo…", "Nodo listo para rastreo.") { me ->
        sendAdmin(me, AdminMessage.newBuilder()
            .setSetConfig(Config.newBuilder().setPosition(trackingPosition(_position.value))).build())
    }

    /**
     * Transacción de edición: begin_edit → [escrituras] → commit_edit. Al hacer commit el nodo
     * guarda, apaga el BLE y puede reiniciarse: reconectamos solos.
     */
    /**
     * Manda mensajes de admin al nodo local y espera a que reinicie para reconectar.
     * Con [transaction], van dentro de begin_edit/commit_edit (el commit guarda y reinicia);
     * sin ella, los mensajes mismos tienen que reiniciar el nodo (reboot, nodedb_reset).
     */
    private fun runEdit(
        firstStep: String,
        doneText: String,
        transaction: Boolean = true,
        reconnect: Boolean = true,
        writes: suspend (me: Int) -> Unit,
    ) {
        val me = _myNodeNum.value ?: run {
            _apply.value = ApplyState.Failed("todavía no sé cuál es el nodo local")
            return
        }
        val device = lastDevice ?: return
        applyJob?.cancel()
        applyJob = viewModelScope.launch {
            try {
                _apply.value = ApplyState.Working(firstStep)
                if (transaction) sendAdmin(me, AdminMessage.newBuilder().setBeginEditSettings(true).build())
                writes(me)
                if (transaction) sendAdmin(me, AdminMessage.newBuilder().setCommitEditSettings(true).build())

                _apply.value = ApplyState.Working("El nodo está guardando y reiniciando…")
                // Esperar a que el nodo corte y volver a conectar.
                withTimeoutOrNull(15_000) { link.first { it !is LinkState.Connected } }
                ble.disconnect()
                if (!reconnect) {
                    _keepAlive.value = false
                    _apply.value = ApplyState.Done(doneText)
                    return@launch
                }
                // Tope total: cada intento de conexión puede tardar más de un minuto (connectWithRetry),
                // y antes eran 6 seguidos sin forma de cortarlos.
                val ok = withTimeoutOrNull(RECONNECT_TOTAL_MS) {
                    var attempt = 0
                    while (true) {
                        attempt++
                        delay(if (attempt == 1) 8_000 else 5_000)
                        _apply.value = ApplyState.Working("Reconectando (intento $attempt)…")
                        connectDevice(device)
                        val st = withTimeoutOrNull(60_000) {
                            link.first { it is LinkState.Connected || it is LinkState.Failed }
                        }
                        if (st is LinkState.Connected) return@withTimeoutOrNull true
                    }
                    @Suppress("UNREACHABLE_CODE") false
                } == true
                if (!ok) {
                    // Soltar el intento en curso: si queda un connectGatt pendiente, el Bluetooth del
                    // teléfono puede quedar trabado hasta reiniciarlo.
                    _keepAlive.value = false
                    ble.disconnect()
                }
                _apply.value = if (ok) ApplyState.Done(doneText)
                else ApplyState.Failed("se aplicó, pero no pude reconectar en 2 minutos: probá Conectar a mano")
            } catch (e: Exception) {
                // Un corte por tiempo de una escritura BLE (el nodo dejó de contestar) también es una
                // CancellationException: si se relanzaba, la pantalla quedaba en "Guardando…" para siempre.
                if (e is kotlinx.coroutines.CancellationException && e !is kotlinx.coroutines.TimeoutCancellationException) throw e
                Log.e(TAG, "applyChannelSet", e)
                _keepAlive.value = false
                ble.disconnect()
                _apply.value = ApplyState.Failed(
                    if (e is kotlinx.coroutines.TimeoutCancellationException)
                        "el nodo dejó de contestar. Puede que parte de los cambios no se haya aplicado: reconectá y revisá"
                    else e.message ?: e.javaClass.simpleName
                )
            }
        }
    }

    private suspend fun sendAdmin(to: Int, msg: AdminMessage, wantResponse: Boolean = false) {
        val packet = MeshPacket.newBuilder()
            .setTo(to)
            .setId((1..Int.MAX_VALUE).random())
            .setChannel(0)
            .setDecoded(
                MeshProtos.Data.newBuilder()
                    .setPortnum(PortNum.ADMIN_APP)
                    .setPayload(msg.toByteString())
                    .setWantResponse(wantResponse)
            )
            .build()
        ble.send(ToRadio.newBuilder().setPacket(packet).build())
        delay(150) // no saturar la cola del nodo
    }

    // ---------- Mensajes ----------

    private fun readKey(me: Int, conv: String) = "read:%08x:%s".format(me, conv)

    fun markRead(conv: String) {
        val me = _myNodeNum.value ?: return
        val t = System.currentTimeMillis() / 1000
        prefs.edit().putLong(readKey(me, conv), t).apply()
        _lastRead.update { it + (conv to t) }
        notified.remove(conv)
        Notifier.cancel(getApplication(), conv)
    }

    /** Manda texto a una conversación. Devuelve null si salió, o el motivo si no se puede. */
    fun sendText(conv: String, raw: String, replyTo: Int? = null): String? {
        val text = raw.trim()
        if (text.isEmpty()) return "mensaje vacío"
        if (text.toByteArray(Charsets.UTF_8).size > MAX_TEXT_BYTES) return "mensaje demasiado largo"
        val me = _myNodeNum.value ?: return "sin conexión con el nodo"
        val c = Conv.parse(conv) ?: return "conversación inválida"
        val (to, ch) = when (c) {
            is Conv.Channel -> BROADCAST to c.index
            // DM: el firmware lo cifra con PKI si conoce la clave del destino; si no, con el canal.
            is Conv.Direct -> c.num to (_nodes.value[c.num]?.channel ?: 0)
        }
        val m = ChatMsg(
            conv = conv, id = newPacketId(), from = me, to = to, channel = ch, text = text,
            time = System.currentTimeMillis() / 1000, mine = true, status = MsgStatus.SENDING,
            replyTo = replyTo,
        )
        addMessage(m)
        transmit(m)
        markRead(conv)
        return null
    }

    /** Reintento manual de un mensaje fallido: sale con id nuevo. */
    fun retry(m: ChatMsg) {
        if (!m.mine || m.status != MsgStatus.FAILED) return
        val again = m.copy(id = newPacketId(), status = MsgStatus.SENDING, error = null, attempt = m.attempt + 1)
        replaceMessage(m.id, again)
        transmit(again)
    }

    private fun transmit(m: ChatMsg) {
        if (link.value != LinkState.Connected) {
            fail(m.id, "sin conexión con el nodo", autoRetry = false)
            return
        }
        val packet = MeshPacket.newBuilder()
            .setTo(m.to)
            .setId(m.id)
            .setChannel(m.channel)
            .setWantAck(true)
            .setDecoded(
                MeshProtos.Data.newBuilder()
                    .setPortnum(PortNum.TEXT_MESSAGE_APP)
                    .setPayload(com.google.protobuf.ByteString.copyFromUtf8(m.text))
                    .apply { m.replyTo?.let { setReplyId(it) } }
            )
            .build()
        viewModelScope.launch {
            try {
                ble.send(ToRadio.newBuilder().setPacket(packet).build())
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                fail(m.id, "no se pudo pasar al nodo", autoRetry = false)
                return@launch
            }
            // El firmware siempre contesta (ACK o MAX_RETRANSMIT); esto es por si se corta el BLE.
            ackTimeouts.remove(m.id)?.cancel()
            ackTimeouts[m.id] = launch {
                delay(ACK_TIMEOUT_MS)
                if (_messages.value.any { it.id == m.id && it.status == MsgStatus.SENDING }) {
                    fail(m.id, "sin confirmación", autoRetry = false)
                }
            }
        }
    }

    private fun onRouting(p: MeshPacket) {
        val reqId = p.decoded.requestId
        if (reqId == 0) return
        if (onRemoteRouting(p, reqId)) return
        _trace.value?.takeIf { it.packetId == reqId && it.waiting }?.let {
            // El firmware le pone want_ack al traceroute: si no llega, avisa con un error de ruteo.
            val r = try { Routing.parseFrom(p.decoded.payload) } catch (e: Exception) { return }
            if (r.variantCase == Routing.VariantCase.ERROR_REASON && r.errorReason != Routing.Error.NONE) {
                traceFailed(reqId, routingErrorText(r.errorReason))
            }
            return
        }
        val m = _messages.value.firstOrNull { it.mine && it.id == reqId } ?: return
        val r = try { Routing.parseFrom(p.decoded.payload) } catch (e: Exception) { return }
        if (r.variantCase != Routing.VariantCase.ERROR_REASON) return
        Log.e(TAG, "ACK de ${"%08x".format(p.from)} para ${m.id}: ${r.errorReason}")
        if (m.status == MsgStatus.DELIVERED) return
        if (r.errorReason == Routing.Error.NONE) {
            // ACK real = viene del destinatario. ACK implícito = viene de nuestro propio nodo
            // (oyó que otro lo repitió).
            val delivered = m.to != BROADCAST && p.from == m.to
            ackTimeouts.remove(m.id)?.cancel()
            // Si ya estaba "repetido", un segundo repetidor no cambia nada (se queda con el primero).
            if (!delivered && m.status == MsgStatus.RELAYED) return
            val relay = (p.relayNode and 0xFF).takeIf { !delivered && it != 0 && it != ((_myNodeNum.value ?: 0) and 0xFF) }
            replaceMessage(m.id, m.copy(
                status = if (delivered) MsgStatus.DELIVERED else MsgStatus.RELAYED, error = null,
                hops = if (delivered) hopsOf(p.hopStart, p.hopLimit) else m.hops,
                relay = relay ?: m.relay,
            ))
        } else {
            // Reintento automático solo en privado y solo si nadie lo confirmó: en un canal, un reenvío con id
            // nuevo puede duplicarse (el primero quizá llegó). Con el aire lleno o el tope, no se insiste.
            val retry = m.to != BROADCAST && m.status != MsgStatus.RELAYED &&
                r.errorReason in setOf(Routing.Error.MAX_RETRANSMIT, Routing.Error.TIMEOUT, Routing.Error.NO_RESPONSE)
            if (m.status == MsgStatus.RELAYED && r.errorReason == Routing.Error.MAX_RETRANSMIT) {
                // Un vecino lo repitió pero el destinatario no confirmó: queda "en camino", no "falló".
                ackTimeouts.remove(m.id)?.cancel()
                return
            }
            fail(m.id, routingErrorText(r.errorReason), autoRetry = retry)
        }
    }

    /** Marca el mensaje como fallido; la primera vez lo reenvía solo, con id nuevo. */
    private fun fail(id: Int, why: String, autoRetry: Boolean) {
        ackTimeouts.remove(id)?.cancel()
        val m = _messages.value.firstOrNull { it.mine && it.id == id } ?: return
        if (autoRetry && m.attempt < AUTO_ATTEMPTS && link.value == LinkState.Connected) {
            Log.e(TAG, "mensaje ${m.id} falló ($why), reintento automático")
            val again = m.copy(id = newPacketId(), status = MsgStatus.SENDING, error = null, attempt = m.attempt + 1)
            replaceMessage(id, again)
            transmit(again)
        } else {
            replaceMessage(id, m.copy(status = MsgStatus.FAILED, error = why))
        }
    }

    private fun onText(packet: MeshPacket) {
        val me = _myNodeNum.value ?: return
        // Lo que manda la pantalla del nodo puede llegar con from = 0 (la copia se hace antes de que el
        // router ponga el número): es nuestro. Se normaliza, así el duplicado se reconoce igual.
        val p = if (packet.from == 0) packet.toBuilder().setFrom(me).build() else packet
        val mine = p.from == me
        val conv = when {
            p.to == me -> Conv.Direct(p.from).key
            mine && p.to != BROADCAST -> Conv.Direct(p.to).key // mandado desde la pantalla del nodo
            else -> Conv.Channel(p.channel).key
        }
        if (_messages.value.any { it.id == p.id && it.from == p.from }) return // duplicado
        val t = if (p.hasRxTime() && p.rxTime != 0) p.rxTime.toLong() and 0xffffffffL
        else System.currentTimeMillis() / 1000
        addMessage(
            ChatMsg(
                conv = conv, id = p.id, from = p.from, to = p.to, channel = p.channel,
                text = p.decoded.payload.toStringUtf8(), time = t, mine = mine,
                status = if (mine) MsgStatus.RELAYED else MsgStatus.RECEIVED,
                hops = if (mine) null else hopsOf(p.hopStart, p.hopLimit),
                replyTo = p.decoded.replyId.takeIf { it != 0 },
            )
        )
        if (!mine) _messages.value.lastOrNull { it.id == p.id && it.from == p.from }?.let(::notifyIncoming)
        if (!mine) _messages.value.lastOrNull { it.id == p.id && it.from == p.from }?.let {
            io.github.protohommer.meshpaper.whiplash.Whiplash.onText(this, it)
        }
        // Beta Whiplash: el chat de la malla también en el chat de ATAK (si hay uno conectado).
        if (BuildConfig.BETA && !mine) _nodes.value[p.from].let { n ->
            io.github.protohommer.meshpaper.whiplash.TakServer.chat(
                n?.id ?: "!%08x".format(p.from), n?.shortName?.ifEmpty { null } ?: n?.longName?.ifEmpty { null } ?: "!%08x".format(p.from),
                p.decoded.payload.toStringUtf8(), n?.lat, n?.lon,
            )
        }
    }

    private fun addMessage(m: ChatMsg) {
        _messages.update { it + m }
        persist()
    }

    private fun replaceMessage(id: Int, m: ChatMsg) {
        _messages.update { list -> list.map { if (it.id == id && it.mine) m else it } }
        persist()
    }

    private fun persist() {
        val me = _myNodeNum.value ?: return
        val snapshot = _messages.value
        viewModelScope.launch(Dispatchers.IO) {
            try { store.save(me, snapshot) } catch (e: Exception) { Log.e(TAG, "guardar mensajes", e) }
        }
    }

    private fun newPacketId(): Int = (1..Int.MAX_VALUE).random()

    // ---------- Rastros ----------

    private fun recordTrack(num: Int, lat: Double, lon: Double, time: Long) {
        val me = _myNodeNum.value ?: return
        var changed = false
        _tracks.update { map ->
            val next = TrackStore.append(map[num].orEmpty(), TrackPoint(lat, lon, time))
            changed = next != null
            if (next == null) map else map + (num to next)
        }
        if (!changed) return
        val snapshot = _tracks.value
        viewModelScope.launch(Dispatchers.IO) {
            try { trackStore.save(me, snapshot) } catch (e: Exception) { Log.e(TAG, "guardar rastros", e) }
        }
    }

    fun clearTracks() {
        val me = _myNodeNum.value ?: return
        _tracks.value = emptyMap()
        viewModelScope.launch(Dispatchers.IO) { runCatching { trackStore.save(me, emptyMap()) } }
    }

    /**
     * Manda la posición del celular ahora, a todo el grupo del canal [channel]. La automática sale
     * solo por un canal (el primero con posición); así los otros grupos también te ven.
     */
    fun sendPositionTo(channel: Int): String? = sendMyPosition(BROADCAST, channel)

    // ---------- Una sola fila para las posiciones ----------
    // El firmware acepta UNA posición del celular cada 10 s (PhoneAPI, por puerto) y descarta en silencio
    // las que llegan antes. Todas (la del celular al nodo, las de los otros grupos y las que mandás a mano)
    // pasan por acá, separadas, y la que el nodo rechaza (QueueStatus con error) no cuenta como mandada.
    private val posMutex = kotlinx.coroutines.sync.Mutex()
    private var lastPosToRadio = 0L
    private val posRejected = java.util.concurrent.ConcurrentHashMap.newKeySet<Int>()

    /** true si el nodo la aceptó (o no dijo nada en 1,5 s). */
    private suspend fun sendPosition(p: MeshPacket): Boolean = posMutex.withLock {
        val wait = lastPosToRadio + POS_RADIO_GAP_MS - System.currentTimeMillis()
        if (wait > 0) delay(wait)
        ble.send(ToRadio.newBuilder().setPacket(p).build())
        lastPosToRadio = System.currentTimeMillis()
        delay(1_500) // si la rechaza, el QueueStatus llega enseguida
        !posRejected.remove(p.id)
    }

    /** El nodo avisa con QueueStatus cuando no acepta un paquete (cola llena o tope por puerto). */
    private fun onQueueStatus(q: MeshProtos.QueueStatus) {
        if (q.res == 0 || q.meshPacketId == 0) return
        Log.w(TAG, "el nodo no aceptó el paquete ${q.meshPacketId} (res ${q.res}, libre ${q.free}/${q.maxlen})")
        posRejected.add(q.meshPacketId)
        _messages.value.firstOrNull { it.mine && it.id == q.meshPacketId && it.status == MsgStatus.SENDING }?.let {
            fail(it.id, "el nodo no lo aceptó: está lleno o mandaste muy seguido, probá en un rato", autoRetry = false)
        }
    }

    /**
     * Mi ubicación ahora, a mano (como "mandar ubicación" en el nodo): a todo un canal ([to] = BROADCAST)
     * o en privado a un nodo. Sale la del celular si es fresca; si el nodo tiene posición fija o GPS
     * propio, la de él. Devuelve null si salió, o el motivo.
     */
    fun sendMyPosition(to: Int, channel: Int): String? {
        if (link.value != LinkState.Connected) return "sin conexión con el nodo"
        val me = _myNodeNum.value ?: return "sin conexión con el nodo"
        val node = _nodes.value[me]?.let { n -> if (n.lat != null && n.lon != null) n.lat to n.lon else null }
        val fresh = lastFix?.takeIf { System.currentTimeMillis() - it.time < 5 * 60_000 }
        val (lat, lon) = (if (_position.value?.fixedPosition == true) node else null)
            ?: fresh?.let { it.latitude to it.longitude } ?: node
            ?: return "todavía no hay ubicación (¿GPS prendido y \"Compartir mi posición\" activado?)"
        val pos = MeshProtos.Position.newBuilder()
            .setLatitudeI((lat * 1e7).roundToInt()).setLongitudeI((lon * 1e7).roundToInt())
            .setTime((System.currentTimeMillis() / 1000).toInt())
            .setLocationSource(MeshProtos.Position.LocSource.LOC_EXTERNAL)
            .build()
        val p = MeshPacket.newBuilder()
            .setTo(to).setId(newPacketId()).setChannel(channel)
            .setWantAck(to != BROADCAST) // en privado: que avise si llegó
            .setPriority(MeshPacket.Priority.RELIABLE)
            .setDecoded(MeshProtos.Data.newBuilder().setPortnum(PortNum.POSITION_APP).setPayload(pos.toByteString()))
            .build()
        viewModelScope.launch {
            try { sendPosition(p) } catch (e: Exception) { Log.e(TAG, "mandar mi posición", e) }
        }
        return null
    }

    /** Mi ubicación en privado a [num], por el canal en que lo conocemos (el firmware la cifra con PKI si puede). */
    fun sendMyPositionTo(num: Int): String? = sendMyPosition(num, _nodes.value[num]?.channel ?: 0)

    /** Los canales por los que se puede mandar la ubicación a mano: (índice, nombre, es público). */
    fun positionChannels(): List<Triple<Int, String, Boolean>> = _channels.value.values
        .filter { PositionShare.effectiveBits(it) > 0 }
        .sortedBy { it.index }
        .map { Triple(it.index, Regions.channelName(it.settings.name, _lora.value), !Group.isPrivate(it.settings)) }

    // ---------- Ubicación a los otros grupos ----------

    private var groupPosJob: Job? = null
    /** Por canal: cuándo y dónde se mandó la última vez. */
    private val groupPosSent = mutableMapOf<Int, Triple<Long, Double, Double>>()

    /**
     * El nodo manda su posición solo por el primer canal con ubicación ([PositionShare]). A los otros
     * grupos con ubicación (exacta o aproximada) se la manda la app, mientras está conectada: al ritmo
     * de la del nodo (como mínimo cada 5 min) o antes si te moviste más que la celda (cada 2 min como mucho).
     * El firmware la redondea a la precisión de cada canal antes de transmitirla.
     */
    private fun startGroupPositions() {
        if (groupPosJob?.isActive == true) return
        groupPosJob = viewModelScope.launch {
            delay(20_000) // que termine de llegar la config y la primera posición
            while (link.value == LinkState.Connected) {
                runCatching { sendGroupPositions() }.onFailure { Log.w(TAG, "posición a los grupos", it) }
                delay(30_000)
            }
        }
    }

    private suspend fun sendGroupPositions() {
        val me = _myNodeNum.value ?: return
        // Solo los grupos que prendiste, y nada si no compartís tu ubicación (salvo un nodo fijo: esa la elegiste en el nodo).
        if (!_sharePosition.value && _position.value?.fixedPosition != true) return
        val targets = PositionShare.appChannels(_channels.value).filterKeys { it in _autoPosChannels.value }
        if (targets.isEmpty()) return
        val (lat, lon) = groupPositionSource(me) ?: return
        val now = System.currentTimeMillis()
        val every = 1000L * ((_position.value?.positionBroadcastSecs ?: 0).takeIf { it > 0 } ?: 900).coerceAtLeast(300)
        for ((ch, bits) in targets) {
            val last = groupPosSent[ch]
            val moved = last?.let { FloatArray(1).also { r -> Location.distanceBetween(it.second, it.third, lat, lon, r) }[0] } ?: Float.MAX_VALUE
            val due = last == null || now - last.first >= every ||
                (now - last.first >= 120_000 && moved >= maxOf(100.0, PositionShare.cellMeters(bits)))
            if (!due) continue
            val pos = MeshProtos.Position.newBuilder()
                .setLatitudeI((lat * 1e7).roundToInt()).setLongitudeI((lon * 1e7).roundToInt())
                .setTime((now / 1000).toInt())
                .setLocationSource(MeshProtos.Position.LocSource.LOC_EXTERNAL)
                .build()
            val p = MeshPacket.newBuilder()
                .setTo(BROADCAST).setId(newPacketId()).setChannel(ch)
                .setPriority(MeshPacket.Priority.BACKGROUND)
                .setDecoded(MeshProtos.Data.newBuilder().setPortnum(PortNum.POSITION_APP).setPayload(pos.toByteString()))
                .build()
            if (sendPosition(p)) groupPosSent[ch] = Triple(now, lat, lon)
        }
    }

    /**
     * De dónde sale la posición para los otros grupos: la fija del nodo si tiene; si no, la del celular
     * cuando la estás compartiendo (fresca y buena); si no, la que el nodo dice tener (su GPS).
     */
    private fun groupPositionSource(me: Int): Pair<Double, Double>? {
        val node = _nodes.value[me]?.let { n -> if (n.lat != null && n.lon != null) n.lat to n.lon else null }
        if (_position.value?.fixedPosition == true) return node
        val fix = lastFix?.takeIf {
            _sharePosition.value && System.currentTimeMillis() - it.time < 5 * 60_000 &&
                (!it.hasAccuracy() || it.accuracy <= MAX_FIX_ACCURACY_M)
        }
        return fix?.let { it.latitude to it.longitude } ?: node
    }

    // ---------- Waypoints ----------

    /**
     * Crea un waypoint y lo difunde por el primario (el canal privado del grupo).
     * Queda bloqueado a nuestro nodo: solo nosotros lo podemos cambiar o borrar.
     * Devuelve null si salió, o el motivo si no se puede.
     */
    fun sendWaypoint(lat: Double, lon: Double, name: String, description: String, icon: Int, expire: Long, channel: Int = 0): String? {
        val me = _myNodeNum.value ?: return "sin conexión con el nodo"
        if (link.value != LinkState.Connected) return "sin conexión con el nodo"
        val n = Wpt.fitBytes(name.trim(), Wpt.MAX_NAME)
        if (n.isEmpty()) return "ponele un nombre"
        val w = Wpt(
            id = newPacketId(), lat = lat, lon = lon, name = n,
            description = Wpt.fitBytes(description.trim(), Wpt.MAX_DESCRIPTION),
            icon = icon, expire = expire, lockedTo = me, from = me, time = System.currentTimeMillis() / 1000,
            channel = channel,
        )
        broadcastWaypoint(w.toProto(), channel)
        putWaypoint(w)
        return null
    }

    /** ¿Lo podemos borrar para todos? (lo creamos nosotros o no está bloqueado) */
    fun canDeleteForAll(w: Wpt): Boolean {
        val me = _myNodeNum.value ?: return false
        return w.lockedTo == 0 || w.lockedTo == me
    }

    /**
     * Borra un waypoint. Si es nuestro (o libre), lo difunde con expire = 1, que es la convención
     * de la malla para "borrar". Si está bloqueado a otro nodo, solo lo saca de este teléfono.
     */
    fun deleteWaypoint(w: Wpt) {
        if (canDeleteForAll(w) && link.value == LinkState.Connected) {
            broadcastWaypoint(w.toProto().toBuilder().setExpire(1).build(), w.channel)
        }
        removeWaypoint(w.id)
    }

    private fun broadcastWaypoint(w: Waypoint, channel: Int = 0) {
        val packet = MeshPacket.newBuilder()
            .setTo(BROADCAST)
            .setId(newPacketId())
            .setChannel(channel)
            .setDecoded(
                MeshProtos.Data.newBuilder()
                    .setPortnum(PortNum.WAYPOINT_APP)
                    .setPayload(w.toByteString())
            )
            .build()
        viewModelScope.launch {
            try {
                ble.send(ToRadio.newBuilder().setPacket(packet).build())
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                Log.e(TAG, "no pude mandar el waypoint", e)
            }
        }
    }

    private fun onWaypoint(p: MeshPacket) {
        val w = try { Waypoint.parseFrom(p.decoded.payload) } catch (e: Exception) { return }
        val from = if (p.from == 0) _myNodeNum.value ?: 0 else p.from
        val now = System.currentTimeMillis() / 1000
        val old = _waypoints.value[w.id]
        // Respetar el bloqueo: solo el dueño lo puede cambiar o borrar.
        if (old != null && old.lockedTo != 0 && old.lockedTo != from) return
        val wpt = Wpt.fromProto(w, from, now)?.copy(channel = p.channel)
        if (wpt == null || !wpt.isActive(now)) {
            if (old != null) removeWaypoint(w.id)
            return
        }
        putWaypoint(wpt)
    }

    private fun putWaypoint(w: Wpt) {
        _waypoints.update { it + (w.id to w) }
        persistWaypoints()
    }

    private fun removeWaypoint(id: Int) {
        _waypoints.update { it - id }
        persistWaypoints()
    }

    private fun persistWaypoints() {
        val me = _myNodeNum.value ?: return
        val snapshot = _waypoints.value
        viewModelScope.launch(Dispatchers.IO) {
            try { waypointStore.save(me, snapshot) } catch (e: Exception) { Log.e(TAG, "guardar waypoints", e) }
        }
    }

    // ---------- FromRadio ----------

    private fun onFromRadio(msg: FromRadio) {
        when (msg.payloadVariantCase) {
            FromRadio.PayloadVariantCase.MY_INFO -> onMyInfo(msg.myInfo.myNodeNum)
            FromRadio.PayloadVariantCase.NODE_INFO -> upsert(msg.nodeInfo)
            FromRadio.PayloadVariantCase.CHANNEL -> {
                val c = msg.channel
                _channels.update { if (c.role == Channel.Role.DISABLED) it - c.index else it + (c.index to c) }
                syncGroup()
            }
            FromRadio.PayloadVariantCase.CONFIG -> when (msg.config.payloadVariantCase) {
                Config.PayloadVariantCase.LORA -> _lora.value = msg.config.lora
                Config.PayloadVariantCase.DEVICE -> _device.value = msg.config.device
                Config.PayloadVariantCase.POSITION -> _position.value = msg.config.position
                Config.PayloadVariantCase.NETWORK -> _network.value = msg.config.network
                Config.PayloadVariantCase.SECURITY -> _security.value = msg.config.security
                else -> Unit
            }
            FromRadio.PayloadVariantCase.PACKET -> onPacket(msg.packet)
            FromRadio.PayloadVariantCase.QUEUESTATUS -> onQueueStatus(msg.queueStatus)
            FromRadio.PayloadVariantCase.METADATA -> _metadata.value = msg.metadata
            else -> Unit
        }
    }

    private fun onMyInfo(num: Int) {
        if (_myNodeNum.value == num && _messages.value.isNotEmpty()) return
        _myNodeNum.value = num
        _messages.value = store.load(num)
        // Los mensajes guardados del canal privado también prueban que el emisor tiene la clave.
        val since = prefs.getLong(sinceKey(num), Long.MAX_VALUE)
        _groupSince.value = since.takeIf { it != Long.MAX_VALUE } ?: 0L
        groupMembers = emptyMap() // se arman por grupo en syncGroup(), cuando llegan los canales
        groupNums = emptySet()
        _tracks.value = trackStore.load(num)
        _measurements.value = measureStore.load(num)
        _waypoints.value = waypointStore.load(num)
        syncGroup()
        _lastRead.value = _messages.value.map { it.conv }.distinct()
            .associateWith { prefs.getLong(readKey(num, it), 0L) }
    }

    /** Cada paquete recibido actualiza "último oído" y el canal del nodo que lo mandó. */
    /**
     * Telemetría del nodo (DeviceMetrics): la batería. La NodeDB que llega al conectar trae la de ese
     * momento y después no se vuelve a mandar, así que sin esto el porcentaje quedaba congelado (por
     * ejemplo en 51 % mientras cargaba). El nodo conectado manda la suya al teléfono cada tanto
     * (from = él o 0), y los demás la mandan por la malla.
     */
    private fun onTelemetry(p: MeshPacket) {
        val t = try { org.meshtastic.proto.TelemetryProtos.Telemetry.parseFrom(p.decoded.payload) } catch (e: Exception) { return }
        if (!t.hasDeviceMetrics() || !t.deviceMetrics.hasBatteryLevel()) return
        val from = if (p.from == 0) _myNodeNum.value ?: return else p.from
        val level = t.deviceMetrics.batteryLevel
        _nodes.update { map -> map[from]?.let { if (it.battery == level) map else map + (from to it.copy(battery = level)) } ?: map }
    }

    private fun onPacket(p: MeshPacket) {
        if (p.hasDecoded()) when (p.decoded.portnum) {
            PortNum.ROUTING_APP -> onRouting(p)
            PortNum.TEXT_MESSAGE_APP -> onText(p)
            PortNum.POSITION_APP -> onPosition(p)
            PortNum.WAYPOINT_APP -> onWaypoint(p)
            PortNum.ADMIN_APP -> onAdmin(p)
            PortNum.TRACEROUTE_APP -> onTraceroute(p)
            PortNum.TELEMETRY_APP -> onTelemetry(p)
            else -> if (p.decoded.portnumValue == Calandria.PORT) onCalandria(p)
                else if (BuildConfig.BETA && p.decoded.portnumValue == io.github.protohommer.meshpaper.whiplash.Tak.PORT) onTak(p)
        }
        val from = p.from
        if (from == 0 || from == _myNodeNum.value) return
        val t = if (p.hasRxTime()) p.rxTime.toLong() and 0xffffffffL else System.currentTimeMillis() / 1000
        val user = if (p.hasDecoded() && p.decoded.portnum == PortNum.NODEINFO_APP) {
            try { MeshProtos.User.parseFrom(p.decoded.payload) } catch (e: Exception) { null }
        } else null
        // Saltos: hop_start - hop_limit. hop_start == 0 = firmware viejo o desconocido.
        val hops = if (p.hopStart != 0 && p.hopStart >= p.hopLimit) p.hopStart - p.hopLimit else null
        val direct = hops == 0
        val channel = channelProof(p)
        if (channel != null) markGroup(from, channel)
        if (user != null) rememberIdent(from, user)
        if (user != null) rememberKey(from, user)
        _nodes.update { map ->
            val old = map[from] ?: MeshNode(
                from, "!%08x".format(from), "", "", 0, 0f, null, null, null, null, channel,
            )
            map + (from to old.copy(
                lastHeard = t,
                hopsAway = hops ?: old.hopsAway,
                // SNR/RSSI de un paquete repetido son del repetidor, no del nodo: solo si llegó directo.
                snr = if (direct && p.rxSnr != 0f) p.rxSnr else old.snr,
                rssi = if (direct && p.hasRxRssi()) p.rxRssi else old.rssi,
                channel = channel ?: old.channel,
                longName = user?.longName?.ifEmpty { null } ?: old.longName,
                shortName = user?.shortName?.ifEmpty { null } ?: old.shortName,
                id = user?.id?.ifEmpty { null } ?: old.id,
                identCached = if (user != null) false else old.identCached,
                mute = user?.let { it.role == Config.DeviceConfig.Role.CLIENT_MUTE } ?: old.mute,
                role = user?.role ?: old.role,
                hw = user?.hwModel ?: old.hw,
                group = from in groupNums,
                groups = groupsOf(from),
            ))
        }
        _nodes.value[from]?.let(::maybeAskIdentity)
        if (direct) recordMeasurement(from, p, t)
    }

    // ---------- Calandria ----------

    private fun loadCalandria(): Map<Int, Calandria.Info> =
        prefs.getStringSet("calandria", emptySet()).orEmpty().mapNotNull { e ->
            val k = e.substringBefore('=').toLongOrNull(16)?.toInt() ?: return@mapNotNull null
            Calandria.decode(e.substringAfter('='))?.let { k to it }
        }.toMap()

    private fun saveCalandria(m: Map<Int, Calandria.Info>) {
        prefs.edit().putStringSet("calandria", m.map { (k, v) -> "%08x=%s".format(k, Calandria.encode(v)) }.toSet()).apply()
    }

    /** El anuncio de un nodo Calandria (o la respuesta a nuestro pedido). */
    private fun onCalandria(p: MeshPacket) {
        if (BuildConfig.BETA && p.from != 0 && p.from != _myNodeNum.value &&
            io.github.protohommer.meshpaper.whiplash.Formas.recibir(getApplication(), p.from, p.decoded.payload.toByteArray())) return
        Calandria.parseAntenna(p.decoded.payload.toByteArray())?.let { onSharedAntenna(p, it); return }
        val from = if (p.from == 0) _myNodeNum.value ?: return else p.from
        val info = Calandria.parse(p.decoded.payload.toByteArray(), System.currentTimeMillis() / 1000) ?: return
        val old = _calandria.value[from]
        if (old != null && old.model == info.model && old.fw == info.fw && old.env == info.env && old.ver == info.ver) return
        _calandria.update { it + (from to info) }
        saveCalandria(_calandria.value)
    }

    /**
     * "¿Qué sos?" a un nodo con placa propia que todavía no se anunció: el firmware Calandria
     * contesta directo (los demás lo ignoran). Una vez por nodo y por conexión, y solo a los que
     * oímos por el canal primario (el anuncio y la respuesta van por ahí).
     */
    private fun askIdentity(num: Int) {
        if (BuildConfig.DEMO || link.value != LinkState.Connected) return
        val me = _myNodeNum.value
        val ch = if (num == me) 0 else _nodes.value[num]?.channel ?: return
        if (ch != 0) return
        // El propio nodo contesta adentro (no sale al aire): a ese, en cada conexión (pudo cambiar de firmware).
        if (num != me) {
            val nowS = System.currentTimeMillis() / 1000
            if (nowS - (askedIdentity[num] ?: 0L) < IDENT_ASK_EVERY_S) return
            if (System.currentTimeMillis() - lastIdentityAsk < IDENT_ASK_GAP_MS) return // ya va a volver a oírlo
            lastIdentityAsk = System.currentTimeMillis()
            askedIdentity[num] = nowS
            saveAskedIdentity()
        }
        val packet = MeshPacket.newBuilder()
            .setTo(num)
            .setId(newPacketId())
            .setChannel(0)
            .setDecoded(MeshProtos.Data.newBuilder().setPortnumValue(Calandria.PORT).setWantResponse(true))
            .build()
        viewModelScope.launch {
            try { ble.send(ToRadio.newBuilder().setPacket(packet).build()) } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                askedIdentity.remove(num); saveAskedIdentity()
            }
        }
    }

    /**
     * Le pasa al nodo conectado la zona horaria del teléfono (config.device.tzdef, formato POSIX),
     * si la que tiene es otra: si no, la pantalla del nodo muestra la hora UTC. Cambiar solo tzdef
     * no reinicia el nodo (AdminModule); el firmware estándar la aplica en el próximo arranque.
     */
    private suspend fun syncTimezone() {
        if (BuildConfig.DEMO || link.value != LinkState.Connected) return
        val me = _myNodeNum.value ?: return
        val dev = _device.value ?: return
        val tz = runCatching { io.github.protohommer.meshpaper.mesh.PosixTz.of() }.getOrNull() ?: return
        if (dev.tzdef == tz) return
        Log.i(TAG, "zona horaria del nodo: '${dev.tzdef}' -> '$tz'")
        val next = dev.toBuilder().setTzdef(tz).build()
        sendAdmin(me, AdminMessage.newBuilder().setSetConfig(Config.newBuilder().setDevice(next)).build())
        _device.value = next
    }

    /**
     * Al Calandria conectado le cuenta cuál es el último firmware publicado, para que lo muestre en
     * su pantalla. Va solo al nodo local (no se retransmite), por el puerto Calandria:
     *   CALANDRIA/1;latest=v2.8.3-ws154.5;commit=37413903f…
     */
    private fun tellLatestFirmware() {
        if (BuildConfig.DEMO || link.value != LinkState.Connected) return
        val me = _myNodeNum.value ?: return
        val info = _calandria.value[me] ?: return
        val r = Calandria.latestFor(info, Calandria.latest.value) ?: return
        // Un build más nuevo que el publicado compara por commit en el nodo y diría "hay <vieja>": no avisar
        if (Calandria.newerThanLatest(info, r)) return
        val text = "CALANDRIA/1;latest=${r.tag};commit=${r.commit}"
        val packet = MeshPacket.newBuilder()
            .setTo(me)
            .setId(newPacketId())
            .setChannel(0)
            .setDecoded(MeshProtos.Data.newBuilder().setPortnumValue(Calandria.PORT).setPayload(ByteString.copyFromUtf8(text)))
            .build()
        viewModelScope.launch {
            runCatching { ble.send(ToRadio.newBuilder().setPacket(packet).build()) }
        }
    }

    private fun maybeAskIdentity(n: MeshNode) {
        // El MK1 dice PRIVATE_HW; el MK2 se anuncia como XIAO S3 (la app oficial lo reconoce así).
        val maybe = n.hw == MeshProtos.HardwareModel.PRIVATE_HW || n.hw == MeshProtos.HardwareModel.SEEED_XIAO_S3
        if (maybe && n.channel == 0 && n.num !in _calandria.value) askIdentity(n.num)
    }

    // ---------- Mensajes rápidos (canned messages del nodo) ----------

    /** Respuestas de administración del nodo conectado. */
    private fun onAdmin(p: MeshPacket) {
        val a = try { AdminMessage.parseFrom(p.decoded.payload) } catch (e: Exception) { return }
        if (onRemoteAdmin(p, a)) return
        if (a.payloadVariantCase == AdminMessage.PayloadVariantCase.GET_CANNED_MESSAGE_MODULE_MESSAGES_RESPONSE) {
            _canned.value = a.getCannedMessageModuleMessagesResponse.split('|').map { it.trim() }.filter { it.isNotEmpty() }
        }
    }

    // ---------- Administración a distancia ----------
    //
    // Meshtastic 2.5+: el nodo a administrar guarda hasta 3 llaves públicas de administradores
    // (security.admin_key). El administrador le manda AdminMessage cifrados con PKI; el nodo los acepta
    // si la llave del que manda está en su lista. Antes de cambiar algo hay que pedirle un dato: la
    // respuesta trae un session_passkey que vale 5 minutos y que tiene que ir en cada cambio.
    // (C:\mt/src/modules/AdminModule.cpp: PKC admin, checkPassKey).

    /** Llaves públicas de los nodos que oímos (de su NodeInfo). Sin la llave no se le puede cifrar nada. */
    private val publicKeys = java.util.concurrent.ConcurrentHashMap<Int, ByteString>()

    private fun rememberKey(num: Int, user: MeshProtos.User) {
        if (user.publicKey.size() != 32) return
        val known = publicKeys[num]
        if (known != null && known != user.publicKey) {
            // No se reemplaza en silencio: puede ser otro nodo haciéndose pasar. Hasta "Olvidar" ese nodo,
            // queda la primera y no se lo puede autorizar.
            if (keyConflicts.add(num)) Log.w(TAG, "el nodo ${"%08x".format(num)} anunció otra llave: me quedo con la primera")
            return
        }
        publicKeys[num] = user.publicKey
    }

    /** Nodos que anunciaron una llave distinta de la que conocíamos. */
    private val keyConflicts = java.util.concurrent.ConcurrentHashMap.newKeySet<Int>()
    fun keyConflict(num: Int): Boolean = num in keyConflicts

    /** Huella corta de una llave (SHA-256, 6 bytes): para compararla de palabra con el dueño del otro nodo. */
    fun keyFingerprint(key: ByteString): String =
        java.security.MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).take(6)
            .joinToString("") { "%02x".format(it) }.chunked(4).joinToString(" ")

    fun keyFingerprintOf(num: Int): String? = publicKeys[num]?.let(::keyFingerprint)

    /** La huella del nodo conectado (la que le dicta el dueño a quien lo autoriza). */
    fun myFingerprint(): String? = _security.value?.publicKey?.takeIf { it.size() == 32 }?.let(::keyFingerprint)

    /** Saca una llave de administrador aunque no sepamos de qué nodo es. */
    fun removeAdminKey(key: ByteString) {
        adminEditProblem()?.let { _apply.value = ApplyState.Failed(it); return }
        val next = adminKeys().filter { it != key }
        val sec = _security.value!!.toBuilder().clearAdminKey().addAllAdminKey(next).build()
        runEdit("Sacando el permiso…", "Esa llave ya no puede administrar este nodo.") { me ->
            sendAdmin(me, AdminMessage.newBuilder().setSetConfig(Config.newBuilder().setSecurity(sec)).build())
        }
    }

    fun hasPublicKey(num: Int): Boolean = publicKeys.containsKey(num)

    /** El nodo que tiene esta llave, si lo conocemos. */
    fun nodeForKey(key: ByteString): Int? = publicKeys.entries.firstOrNull { it.value == key }?.key

    /** Llaves autorizadas a administrar el nodo conectado. */
    fun adminKeys(): List<ByteString> = _security.value?.adminKeyList.orEmpty()

    /** null si se puede cambiar quién administra el nodo conectado; si no, por qué. */
    fun adminEditProblem(): String? {
        val s = _security.value ?: return "todavía no llegó la configuración de seguridad del nodo"
        // Mandamos la config entera: sin la clave privada, un firmware viejo generaría otra identidad.
        if (s.privateKey.size() != 32) return "este nodo no le muestra su configuración de seguridad a la app"
        return null
    }

    /** Autoriza (o deja de autorizar) a [num] a administrar el nodo conectado. Hasta 3. */
    fun setAdmin(num: Int, allow: Boolean) {
        adminEditProblem()?.let { _apply.value = ApplyState.Failed(it); return }
        val key = publicKeys[num] ?: run { _apply.value = ApplyState.Failed("todavía no tengo la llave de ese nodo: esperá a que mande su ficha"); return }
        if (allow && num in keyConflicts) { _apply.value = ApplyState.Failed("ese nodo cambió de llave: no lo autorizo. Si es legítimo, olvidalo y esperá su ficha"); return }
        val now = adminKeys()
        val next = if (allow) now.filter { it != key } + listOf(key) else now.filter { it != key }
        if (next.size > MAX_ADMINS) { _apply.value = ApplyState.Failed("el nodo acepta hasta $MAX_ADMINS administradores: sacá uno primero"); return }
        val name = _nodes.value[num]?.shortName?.ifEmpty { null } ?: "%08x".format(num)
        val sec = _security.value!!.toBuilder().clearAdminKey().addAllAdminKey(next).build()
        runEdit(
            if (allow) "Autorizando a $name…" else "Sacándole el permiso a $name…",
            if (allow) "$name ya puede administrar este nodo." else "$name ya no puede administrar este nodo.",
        ) { me -> sendAdmin(me, AdminMessage.newBuilder().setSetConfig(Config.newBuilder().setSecurity(sec)).build()) }
    }

    /** Lo que trajimos del nodo administrado a distancia, y cómo va. */
    data class Remote(
        val target: Int,
        val owner: MeshProtos.User? = null,
        val device: DeviceConfig? = null,
        val lora: LoRaConfig? = null,
        val position: PositionConfig? = null,
        val working: String? = null,
        val error: String? = null,
        val done: String? = null,
    ) {
        val loaded get() = owner != null && device != null && lora != null && position != null
    }

    /** Cambios para un nodo a distancia: solo lo que no puede dejarlo incomunicado. */
    data class RemoteEdits(
        val longName: String,
        val shortName: String,
        val role: DeviceConfig.Role,
        val rebroadcast: DeviceConfig.RebroadcastMode,
        val hopLimit: Int,
        val txPower: Int,
        val positionSecs: Int,
        /** true = fijarlo donde está ahora; false = sacar la posición fija; null = no tocar. */
        val fixedHere: Boolean?,
    )

    private class RemoteFailure(msg: String) : Exception(msg)

    private val _remote = MutableStateFlow<Remote?>(null)
    val remote: StateFlow<Remote?> = _remote
    private var remoteJob: Job? = null
    @Volatile private var remotePasskey: ByteString? = null
    @Volatile private var remotePasskeyAt = 0L
    /** Pedidos esperando respuesta (por id del paquete): la respuesta, o un error de ruteo. */
    private val remoteWaiting = java.util.concurrent.ConcurrentHashMap<Int, kotlinx.coroutines.CompletableDeferred<AdminMessage?>>()
    /** Ids de los pedidos: esos no se dan por cumplidos con el ACK, esperan la respuesta. */
    private val remoteAsks: MutableSet<Int> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    /** null si se puede intentar administrar a [num]; si no, por qué (en criollo). */
    fun remoteProblem(num: Int): String? {
        val me = _myNodeNum.value ?: return "sin conexión con el nodo"
        if (BuildConfig.DEMO || link.value != LinkState.Connected) return "sin conexión con el nodo"
        if (num == me) return "es tu propio nodo: sus ajustes están en Ajustes"
        if (_security.value?.publicKey?.size() != 32) return "tu nodo necesita firmware 2.5 o más nuevo"
        if (!publicKeys.containsKey(num)) return "todavía no tengo la llave de ese nodo: esperá a que mande su ficha (pasa solo cada tanto)"
        return null
    }

    /** Abre la administración de [num]: le pide nombre, rol, radio y posición. */
    fun remoteOpen(num: Int) {
        remoteProblem(num)?.let { _remote.value = Remote(num, error = it); return }
        if (_remote.value?.target != num) { remotePasskey = null; remotePasskeyAt = 0 }
        _remote.value = Remote(num, working = "Pidiéndole sus datos…")
        remoteJob?.cancel()
        remoteJob = viewModelScope.launch {
            try {
                val o = remoteAsk(num, AdminMessage.newBuilder().setGetOwnerRequest(true).build(), "su nombre")
                _remote.update { it?.copy(owner = o.getOwnerResponse, working = "Pidiéndole el rol…") }
                val d = remoteAsk(num, configRequest(AdminMessage.ConfigType.DEVICE_CONFIG), "el rol")
                _remote.update { it?.copy(device = d.getConfigResponse.device, working = "Pidiéndole la radio…") }
                val l = remoteAsk(num, configRequest(AdminMessage.ConfigType.LORA_CONFIG), "la radio")
                _remote.update { it?.copy(lora = l.getConfigResponse.lora, working = "Pidiéndole la posición…") }
                val p = remoteAsk(num, configRequest(AdminMessage.ConfigType.POSITION_CONFIG), "la posición")
                _remote.update { it?.copy(position = p.getConfigResponse.position, working = null) }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _remote.update { it?.copy(working = null, error = e.message ?: "no se pudo") }
            }
        }
    }

    /** Guarda los cambios en el nodo a distancia, todos juntos (begin/commit de edición). */
    fun remoteSave(e: RemoteEdits) {
        val r = _remote.value ?: return
        val owner = r.owner ?: return
        val device = r.device ?: return
        val lora = r.lora ?: return
        val pos = r.position ?: return
        remoteProblem(r.target)?.let { _remote.value = r.copy(error = it); return }
        val num = r.target
        val newOwner = owner.toBuilder().setLongName(e.longName.trim()).setShortName(e.shortName.trim()).build().takeIf { it != owner }
        val newDevice = device.toBuilder().setRole(e.role).setRebroadcastMode(e.rebroadcast).build().takeIf { it != device }
        // Solo saltos y potencia: región, preset, slot y canales no se tocan a distancia (si quedan mal, el
        // nodo deja de oírnos y hay que ir hasta donde está).
        val newLora = lora.toBuilder().setHopLimit(e.hopLimit).setTxPower(e.txPower).build().takeIf { it != lora }
        val newPos = pos.toBuilder().setPositionBroadcastSecs(e.positionSecs).build().takeIf { it != pos }
        val here = _nodes.value[num]?.takeIf { it.lat != null && it.lon != null }
        val fix = e.fixedHere?.takeIf { it != pos.fixedPosition }
        if (fix == true && here == null) { _remote.value = r.copy(error = "no sé dónde está ese nodo: no lo puedo fijar ahí"); return }
        if (newOwner == null && newDevice == null && newLora == null && newPos == null && fix == null) {
            _remote.value = r.copy(done = "No había nada para cambiar.", error = null); return
        }
        _remote.value = r.copy(working = "Mandando los cambios…", error = null, done = null)
        remoteJob?.cancel()
        remoteJob = viewModelScope.launch {
            try {
                // Sesión nueva siempre: si el nodo se reinició, la vieja ya no vale, y el firmware igual
                // contesta con un ACK común (descarta el error porque el cambio no pide respuesta).
                _remote.update { it?.copy(working = "Abriendo la sesión…") }
                remoteAsk(num, AdminMessage.newBuilder().setGetOwnerRequest(true).build(), "la sesión")
                val steps = buildList<Pair<String, AdminMessage.Builder>> {
                    add("Empezando…" to AdminMessage.newBuilder().setBeginEditSettings(true))
                    newOwner?.let { add("Cambiando el nombre…" to AdminMessage.newBuilder().setSetOwner(it)) }
                    newDevice?.let { add("Cambiando el rol…" to AdminMessage.newBuilder().setSetConfig(Config.newBuilder().setDevice(it))) }
                    newLora?.let { add("Cambiando saltos y potencia…" to AdminMessage.newBuilder().setSetConfig(Config.newBuilder().setLora(it))) }
                    newPos?.let { add("Cambiando la posición…" to AdminMessage.newBuilder().setSetConfig(Config.newBuilder().setPosition(it))) }
                    when (fix) {
                        true -> add("Fijando la posición…" to AdminMessage.newBuilder().setSetFixedPosition(
                            MeshProtos.Position.newBuilder()
                                .setLatitudeI((here!!.lat!! * 1e7).roundToInt())
                                .setLongitudeI((here.lon!! * 1e7).roundToInt())
                                .apply { here.alt?.let { setAltitude(it) } }
                                .setLocationSource(MeshProtos.Position.LocSource.LOC_MANUAL)))
                        false -> add("Sacando la posición fija…" to AdminMessage.newBuilder().setRemoveFixedPosition(true))
                        null -> Unit
                    }
                    add("Guardando…" to AdminMessage.newBuilder().setCommitEditSettings(true))
                }
                for ((text, msg) in steps) {
                    _remote.update { it?.copy(working = text) }
                    remoteTell(num, msg)
                }
                // Que llegó no quiere decir que quedó: se vuelve a leer lo que se cambió y se compara.
                val rebooting = newDevice != null || newLora != null
                _remote.update { it?.copy(working = if (rebooting) "Esperando que reinicie para confirmar…" else "Confirmando…") }
                delay(if (rebooting) 25_000 else 4_000)
                val wrong = mutableListOf<String>()
                suspend fun <T> check(what: String, ask: suspend () -> T): T? {
                    for (i in 1..2) {
                        try { return ask() } catch (ex: RemoteFailure) { if (i == 2) wrong += "no pude leer $what" else delay(10_000) }
                    }
                    return null
                }
                newOwner?.let { want ->
                    check("el nombre") { remoteAsk(num, AdminMessage.newBuilder().setGetOwnerRequest(true).build(), "su nombre").getOwnerResponse }
                        ?.let { got -> if (got.longName != want.longName || got.shortName != want.shortName) wrong += "el nombre" }
                }
                newDevice?.let { want ->
                    check("el rol") { remoteAsk(num, configRequest(AdminMessage.ConfigType.DEVICE_CONFIG), "el rol").getConfigResponse.device }
                        ?.let { got -> if (got.role != want.role || got.rebroadcastMode != want.rebroadcastMode) wrong += "el rol o la repetición" }
                }
                newLora?.let { want ->
                    check("la radio") { remoteAsk(num, configRequest(AdminMessage.ConfigType.LORA_CONFIG), "la radio").getConfigResponse.lora }
                        ?.let { got -> if (got.hopLimit != want.hopLimit || got.txPower != want.txPower) wrong += "saltos o potencia" }
                }
                if (newPos != null || fix != null) {
                    check("la posición") { remoteAsk(num, configRequest(AdminMessage.ConfigType.POSITION_CONFIG), "la posición").getConfigResponse.position }
                        ?.let { got ->
                            if (newPos != null && got.positionBroadcastSecs != newPos.positionBroadcastSecs) wrong += "el intervalo de posición"
                            if (fix != null && got.fixedPosition != fix) wrong += "la posición fija"
                        }
                }
                if (wrong.isNotEmpty()) {
                    _remote.update {
                        it?.copy(working = null, error = "No se pudo confirmar: ${wrong.joinToString(", ")}. " +
                            "Cerrá y abrí Administrar para ver cómo quedó.")
                    }
                    return@launch
                }
                _remote.update {
                    it?.copy(
                        working = null, done = "Quedó aplicado: el nodo lo confirmó.",
                        owner = newOwner ?: it.owner, device = newDevice ?: it.device,
                        lora = newLora ?: it.lora,
                        position = (newPos ?: it.position)?.let { p -> if (fix != null) p.toBuilder().setFixedPosition(fix).build() else p },
                    )
                }
            } catch (ex: Exception) {
                if (ex is kotlinx.coroutines.CancellationException) throw ex
                _remote.update { it?.copy(working = null, error = ex.message ?: "no se pudo") }
            }
        }
    }

    /** Reinicia el nodo a distancia en 5 s. */
    fun remoteReboot() {
        val r = _remote.value ?: return
        remoteProblem(r.target)?.let { _remote.value = r.copy(error = it); return }
        _remote.value = r.copy(working = "Mandando el reinicio…", error = null, done = null)
        remoteJob?.cancel()
        remoteJob = viewModelScope.launch {
            try {
                remoteAsk(r.target, AdminMessage.newBuilder().setGetOwnerRequest(true).build(), "la sesión")
                remoteTell(r.target, AdminMessage.newBuilder().setRebootSeconds(5))
                _remote.update { it?.copy(working = null, done = "Se reinicia en 5 segundos.") }
            } catch (ex: Exception) {
                if (ex is kotlinx.coroutines.CancellationException) throw ex
                _remote.update { it?.copy(working = null, error = ex.message ?: "no se pudo") }
            }
        }
    }

    fun remoteClose() {
        remoteJob?.cancel()
        _remote.value = null
    }

    private fun configRequest(t: AdminMessage.ConfigType) = AdminMessage.newBuilder().setGetConfigRequest(t).build()

    /** Pide algo y espera la respuesta (con el reintento de la malla). */
    private suspend fun remoteAsk(num: Int, msg: AdminMessage, what: String): AdminMessage =
        remoteSend(num, msg, wantResponse = true)
            ?: throw RemoteFailure("no llegó la respuesta con $what")

    /** Manda un cambio (con la sesión) y espera la confirmación de entrega del nodo. */
    private suspend fun remoteTell(num: Int, msg: AdminMessage.Builder) {
        val key = remotePasskey ?: throw RemoteFailure("la sesión venció: tocá Guardar de nuevo")
        remoteSend(num, msg.setSessionPasskey(key).build(), wantResponse = false)
    }

    private suspend fun remoteSend(num: Int, msg: AdminMessage, wantResponse: Boolean): AdminMessage? {
        val id = newPacketId()
        val wait = kotlinx.coroutines.CompletableDeferred<AdminMessage?>()
        remoteWaiting[id] = wait
        if (wantResponse) remoteAsks += id
        try {
            val packet = MeshPacket.newBuilder()
                .setTo(num)
                .setId(id)
                .setChannel(0)
                .setWantAck(true)
                .setPkiEncrypted(true)
                .setDecoded(
                    MeshProtos.Data.newBuilder().setPortnum(PortNum.ADMIN_APP)
                        .setPayload(msg.toByteString()).setWantResponse(wantResponse),
                )
                .build()
            ble.send(ToRadio.newBuilder().setPacket(packet).build())
            // El ACK de un cambio completa con null: no confundirlo con que se venció el tiempo.
            val got = withTimeoutOrNull(REMOTE_TIMEOUT_MS) { Result.success(wait.await()) }
                ?: throw RemoteFailure("no contestó: puede estar lejos o apagado (probá Trazar ruta)")
            return got.getOrNull()
        } finally {
            remoteWaiting.remove(id)
            remoteAsks -= id
        }
    }

    /** Respuesta de admin de otro nodo. Devuelve true si era de una sesión remota. */
    private fun onRemoteAdmin(p: MeshPacket, a: AdminMessage): Boolean {
        val r = _remote.value ?: return false
        if (p.from != r.target) return false
        // Solo respuestas cifradas con la clave de ese nodo (PKI): así sabemos que vienen de él.
        if (!p.pkiEncrypted) { Log.w(TAG, "respuesta de admin sin PKI de ${"%08x".format(p.from)}: la ignoro"); return true }
        if (a.sessionPasskey.size() > 0) { remotePasskey = a.sessionPasskey; remotePasskeyAt = System.currentTimeMillis() }
        remoteWaiting[p.decoded.requestId]?.complete(a)
        return true
    }

    /** Confirmación o error de ruteo de un paquete de admin remoto. Devuelve true si era uno. */
    private fun onRemoteRouting(p: MeshPacket, reqId: Int): Boolean {
        val wait = remoteWaiting[reqId] ?: return false
        val r = try { Routing.parseFrom(p.decoded.payload) } catch (e: Exception) { return true }
        if (r.variantCase != Routing.VariantCase.ERROR_REASON) return true
        val target = _remote.value?.target
        if (r.errorReason == Routing.Error.NONE) {
            // ACK del destino = le llegó. Para un cambio, alcanza; un pedido sigue esperando la respuesta.
            if (p.from == target && reqId !in remoteAsks) wait.complete(null)
            return true
        }
        wait.completeExceptionally(RemoteFailure(remoteErrorText(r.errorReason)))
        return true
    }

    private fun remoteErrorText(e: Routing.Error): String = when (e) {
        Routing.Error.ADMIN_PUBLIC_KEY_UNAUTHORIZED, Routing.Error.NOT_AUTHORIZED ->
            "ese nodo no te autorizó: conectate a él una vez y en Ajustes → Nodo → Administradores elegí tu nodo"
        Routing.Error.ADMIN_BAD_SESSION_KEY -> "la sesión venció: tocá de nuevo"
        Routing.Error.PKI_FAILED, Routing.Error.PKI_UNKNOWN_PUBKEY, Routing.Error.PKI_SEND_FAIL_PUBLIC_KEY ->
            "le falta tu llave o a vos la suya: esperá a que los dos manden su ficha y probá de nuevo"
        Routing.Error.MAX_RETRANSMIT, Routing.Error.NO_ROUTE, Routing.Error.TIMEOUT, Routing.Error.NO_RESPONSE ->
            "no llega hasta ese nodo (probá Trazar ruta)"
        else -> routingErrorText(e)
    }

    /** Pide al nodo sus mensajes rápidos (llegan por [canned]). */
    fun loadCanned() {
        val me = _myNodeNum.value ?: return
        if (link.value != LinkState.Connected) return
        viewModelScope.launch {
            // Sin want_response el firmware arma la respuesta vacía y no manda nada
            // (CannedMessageModule::handleGetCannedMessageModuleMessages).
            try { sendAdmin(me, AdminMessage.newBuilder().setGetCannedMessageModuleMessagesRequest(true).build(), wantResponse = true) }
            catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e }
        }
    }

    /**
     * Guarda los mensajes rápidos en el nodo. El firmware los guarda sin reiniciar; en el e-paper
     * aparecen en el menú para mandarlos con el encoder. Máximo [CANNED_MAX_BYTES] en total.
     * Devuelve null si salió, o el motivo si no se puede.
     */
    fun saveCanned(list: List<String>): String? {
        val me = _myNodeNum.value ?: return "sin conexión con el nodo"
        if (link.value != LinkState.Connected) return "sin conexión con el nodo"
        val clean = list.map { it.replace("|", "/").trim() }.filter { it.isNotEmpty() }
        val joined = clean.joinToString("|")
        if (joined.toByteArray(Charsets.UTF_8).size > CANNED_MAX_BYTES) return "no entran: hasta $CANNED_MAX_BYTES caracteres en total"
        viewModelScope.launch {
            try {
                sendAdmin(me, AdminMessage.newBuilder().setSetCannedMessageModuleMessages(joined).build())
                _canned.value = clean
                _apply.value = ApplyState.Done("Mensajes rápidos guardados en el nodo.")
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _apply.value = ApplyState.Failed("no pude guardar los mensajes rápidos")
            }
        }
        return null
    }

    /** Posición que llega por la malla (o la propia que el nodo nos reenvía). */
    private fun onPosition(p: MeshPacket) {
        val pos = try { MeshProtos.Position.parseFrom(p.decoded.payload) } catch (e: Exception) { return }
        if (!pos.hasLatitudeI() || !pos.hasLongitudeI() || (pos.latitudeI == 0 && pos.longitudeI == 0)) return
        val from = if (p.from == 0) _myNodeNum.value ?: return else p.from
        _nodes.update { map ->
            val old = map[from] ?: MeshNode(
                from, "!%08x".format(from), "", "", 0, 0f, null, null, null, null, channelProof(p),
            )
            map + (from to old.copy(lat = pos.latitudeI / 1e7, lon = pos.longitudeI / 1e7, alt = mslOf(pos), precisionBits = pos.precisionBits, group = from in groupNums, groups = groupsOf(from)))
        }
        val t = when {
            pos.time != 0 -> pos.time.toLong() and 0xffffffffL
            p.rxTime != 0 -> p.rxTime.toLong() and 0xffffffffL
            else -> System.currentTimeMillis() / 1000
        }
        // El propio nodo: su rastro sale del GPS del teléfono, no del eco de su posición.
        if (from != _myNodeNum.value) recordTrack(from, pos.latitudeI / 1e7, pos.longitudeI / 1e7, t)
        // Beta Whiplash: los nodos de la malla aparecen en ATAK (si hay uno conectado a Calandria).
        if (BuildConfig.BETA && from != _myNodeNum.value) _nodes.value[from]?.let { n ->
            io.github.protohommer.meshpaper.whiplash.TakServer.nodo(
                n.id, n.shortName.ifEmpty { n.longName.ifEmpty { n.id } }, pos.latitudeI / 1e7, pos.longitudeI / 1e7,
                from in groupNums, n.battery,
            )
        }
    }

    private fun upsert(n: NodeInfo) {
        if (n.num == _myNodeNum.value && n.hasUser()) _owner.value = n.user
        if (n.hasUser() && n.num != _myNodeNum.value) markGroup(n.num, n.channel)
        if (n.hasUser()) rememberIdent(n.num, n.user)
        if (n.hasUser()) rememberKey(n.num, n.user)
        // Sin ficha en el nodo conectado: lo último que la app supo de él (nombre, rol, placa).
        val known = if (n.hasUser()) null else idents[n.num] ?: _nodes.value[n.num]?.takeIf { !it.noIdent }?.let {
            Ident(it.longName, it.shortName, it.role, it.hw)
        }
        val node = MeshNode(
            num = n.num,
            id = n.user.id.ifEmpty { "!%08x".format(n.num) },
            longName = if (n.hasUser()) n.user.longName else known?.longName.orEmpty(),
            shortName = if (n.hasUser()) n.user.shortName else known?.shortName.orEmpty(),
            lastHeard = n.lastHeard.toLong() and 0xffffffffL,
            snr = n.snr,
            hopsAway = if (n.hasHopsAway()) n.hopsAway else null,
            battery = if (n.deviceMetrics.hasBatteryLevel()) n.deviceMetrics.batteryLevel else null,
            lat = if (n.position.hasLatitudeI()) n.position.latitudeI / 1e7 else null,
            lon = if (n.position.hasLongitudeI()) n.position.longitudeI / 1e7 else null,
            // La NodeDB asigna el canal solo al recibir un NodeInfo (updateUser): sin user queda en 0
            // por defecto, aunque lo hayamos oído por el público. Ese 0 no prueba nada.
            channel = if (n.hasUser()) n.channel else _nodes.value[n.num]?.channel,
            mute = (if (n.hasUser()) n.user.role else known?.role) == Config.DeviceConfig.Role.CLIENT_MUTE,
            role = if (n.hasUser()) n.user.role else known?.role,
            hw = if (n.hasUser()) n.user.hwModel else known?.hw,
            alt = if (n.position.hasLatitudeI()) mslOf(n.position) else _nodes.value[n.num]?.alt,
            precisionBits = if (n.position.hasLatitudeI()) n.position.precisionBits else _nodes.value[n.num]?.precisionBits,
            group = n.num in groupNums,
            groups = groupsOf(n.num),
            favorite = n.isFavorite,
            ignored = n.isIgnored,
            identCached = known != null,
        )
        _nodes.update { it + (n.num to node) }
        maybeAskIdentity(node)
        if (node.lat != null && node.lon != null && n.num != _myNodeNum.value &&
            !(n.position.latitudeI == 0 && n.position.longitudeI == 0)) {
            val t = (n.position.time.toLong() and 0xffffffffL).takeIf { it != 0L } ?: node.lastHeard
            if (t != 0L) recordTrack(n.num, node.lat, node.lon, t)
        }
    }

    override fun onCleared() {
        if (BuildConfig.BETA) io.github.protohommer.meshpaper.whiplash.TakServer.detener()
        phoneLocation.stop()
        stopScan()
        ble.disconnect()
    }

    private companion object {
        const val TAG = "MeshVM"
        const val MAX_CHANNELS = 8
        const val AUTO_ATTEMPTS = 2           // 1 envío + 1 reintento automático
        const val IDENT_ASK_EVERY_S = 24 * 3600L  // a un mismo nodo, una vez por día
        const val IDENT_ASK_GAP_MS = 30_000L      // entre preguntas a nodos distintos
        const val POS_RADIO_GAP_MS = 10_500L  // el firmware: una posición del celular cada 10 s
        const val ACK_TIMEOUT_MS = 180_000L   // el firmware se rinde antes; esto cubre cortes de BLE
        const val MAX_FIX_ACCURACY_M = 100f
        const val POS_MIN_INTERVAL_MS = 30_000L
        const val POS_HEARTBEAT_MS = 120_000L
        const val POS_MIN_MOVE_M = 10f
    }
}
