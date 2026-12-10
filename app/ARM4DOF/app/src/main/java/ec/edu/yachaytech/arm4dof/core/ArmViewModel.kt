// Estado global de la app + comandos seguros al brazo.
package ec.edu.yachaytech.arm4dof.core

import android.annotation.SuppressLint
import android.app.Application
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.ParcelUuid
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

data class FoundDevice(val device: BluetoothDevice, val name: String, val address: String, val rssi: Int, val isArm: Boolean)

data class Playing(val name: String, val index: Int, val total: Int)

@SuppressLint("MissingPermission")
class ArmViewModel(app: Application) : AndroidViewModel(app) {

    private val ctx: Context get() = getApplication()

    private val _link = MutableStateFlow<ArmLink?>(null)
    val link: StateFlow<ArmLink?> = _link

    private val _state = MutableStateFlow(ArmState.INITIAL)
    val state: StateFlow<ArmState> = _state

    private val _imu = MutableStateFlow(ImuData())
    val imu: StateFlow<ImuData> = _imu

    private val _speed = MutableStateFlow(50)
    val speed: StateFlow<Int> = _speed

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages

    private val _userSequences = MutableStateFlow<List<Sequence>>(emptyList())
    val userSequences: StateFlow<List<Sequence>> = _userSequences

    private val _recording = MutableStateFlow<List<Waypoint>?>(null)
    val recording: StateFlow<List<Waypoint>?> = _recording

    private val _playing = MutableStateFlow<Playing?>(null)
    val playing: StateFlow<Playing?> = _playing

    /** Nombre de la última secuencia que terminó completa (para que el avatar celebre); null al empezar otra. */
    private val _finished = MutableStateFlow<String?>(null)
    val finished: StateFlow<String?> = _finished

    private val _scanResults = MutableStateFlow<List<FoundDevice>>(emptyList())
    val scanResults: StateFlow<List<FoundDevice>> = _scanResults

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning

    private val _connecting = MutableStateFlow<String?>(null)
    val connecting: StateFlow<String?> = _connecting

    private var linkJobs = listOf<Job>()
    private var playJob: Job? = null

    // Envío limitado: como máximo 1 paquete de articulaciones cada 70 ms (se descarta lo viejo).
    private val pendingJoints = MutableSharedFlow<Joints>(
        extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    init {
        loadSequences()
        viewModelScope.launch {
            pendingJoints.collect { j ->
                send { it.writeCmd(ArmProtocol.joints(j), fast = true) }
                delay(70)
            }
        }
    }

    // ---------------- Bluetooth ----------------
    val adapter: BluetoothAdapter?
        get() = (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val rec = result.scanRecord
            val name = rec?.deviceName ?: result.device.name ?: ""
            val hasSvc = rec?.serviceUuids?.contains(ParcelUuid(ArmUuids.SERVICE)) == true
            val isArm = hasSvc || name == ArmUuids.DEVICE_NAME
            if (name.isEmpty() && !isArm) return
            val f = FoundDevice(result.device, name.ifEmpty { "Unknown" }, result.device.address, result.rssi, isArm)
            _scanResults.value = (_scanResults.value.filter { it.address != f.address } + f)
                .sortedWith(compareByDescending<FoundDevice> { it.isArm }.thenByDescending { it.rssi })
        }

        override fun onScanFailed(errorCode: Int) {
            _scanning.value = false
            msg("BLE scan failed (code $errorCode)")
        }
    }

    fun startScan() {
        val a = adapter
        if (a == null) { msg("This phone has no Bluetooth"); return }
        if (!a.isEnabled) { msg("Turn on Bluetooth"); return }
        val scanner = a.bluetoothLeScanner ?: run { msg("BLE scanner not available"); return }
        _scanResults.value = emptyList()
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        try {
            scanner.startScan(null, settings, scanCallback)
            _scanning.value = true
            viewModelScope.launch {
                delay(10_000)
                stopScan()
            }
        } catch (e: SecurityException) {
            msg("Bluetooth permission is missing")
        }
    }

    fun stopScan() {
        if (!_scanning.value) return
        _scanning.value = false
        try { adapter?.bluetoothLeScanner?.stopScan(scanCallback) } catch (_: Exception) {}
    }

    fun connect(d: FoundDevice, onDone: () -> Unit) {
        stopScan()
        _connecting.value = d.address
        viewModelScope.launch {
            try {
                val l = BleArmLink.connect(ctx, d.device)
                attach(l)
                onDone()
            } catch (e: Exception) {
                msg("Connection error: ${e.message}")
            } finally {
                _connecting.value = null
            }
        }
    }

    fun startDemo(onDone: () -> Unit) {
        attach(MockArmLink(viewModelScope))
        onDone()
    }

    private fun attach(l: ArmLink) {
        detach()
        _link.value = l
        linkJobs = listOf(
            viewModelScope.launch { l.states.collect { _state.value = it } },
            viewModelScope.launch { l.imu.collect { _imu.value = it } },
            viewModelScope.launch {
                var wasConnected = l.connected.value
                l.connected.collect { c ->
                    if (wasConnected && !c && _link.value === l) {
                        cleanup()
                        msg("Connection lost. The arm keeps its position.")
                    }
                    wasConnected = wasConnected || c
                }
            },
        )
        viewModelScope.launch { send { it.writeCmd(ArmProtocol.speed(_speed.value)) } }
    }

    private fun cleanup() {
        playJob?.cancel()
        linkJobs.forEach { it.cancel() }
        linkJobs = emptyList()
        _link.value = null
    }

    fun detach() {
        val l = _link.value
        cleanup()
        l?.disconnect()
    }

    private suspend fun send(block: suspend (ArmLink) -> Unit) {
        val l = _link.value
        if (l == null) { msg("Not connected"); return }
        try { block(l) } catch (e: Exception) { msg("BLE error: ${e.message}") }
    }

    private fun msg(s: String) { _messages.tryEmit(s) }

    // ---------------- comandos ----------------
    fun estop() {
        playJob?.cancel()
        viewModelScope.launch { send { it.writeEstop(true) } }
    }

    fun rearm() { viewModelScope.launch { send { it.writeEstop(false) } } }

    fun home() { viewModelScope.launch { send { it.writeCmd(ArmProtocol.home()) } } }

    fun setSpeedLocal(p: Int) { _speed.value = p.coerceIn(1, 100) }

    fun sendSpeed() { viewModelScope.launch { send { it.writeCmd(ArmProtocol.speed(_speed.value)) } } }

    fun moveJoints(j: Joints) { viewModelScope.launch { send { it.writeCmd(ArmProtocol.joints(j)) } } }

    /** Para sliders y control por movimiento. */
    fun moveJointsThrottled(j: Joints) { if (_link.value != null) pendingJoints.tryEmit(j.clamped()) }

    /** Verifica la IK localmente (mismas constantes que el firmware) y envía 0x02. */
    fun moveXZ(x: Double, z: Double, base: Double, gripper: Double): IkResult {
        val s = _state.value.joints
        val r = ik(KinPoint(x, z), s.elbow, s.shoulder)
        if (!r.ok) {
            msg("Target out of reach (error %.1f mm > 8 mm)".format(r.errorMm))
            return r
        }
        viewModelScope.launch { send { it.writeCmd(ArmProtocol.xz(x, z, base, gripper)) } }
        return r
    }

    // ---------------- grabación / reproducción ----------------
    fun startRecording() { _recording.value = emptyList() }

    fun addWaypoint() { _recording.value = _recording.value?.plus(Waypoint(_state.value.joints)) }

    fun cancelRecording() { _recording.value = null }

    fun finishRecording(name: String) {
        val r = _recording.value
        _recording.value = null
        if (!r.isNullOrEmpty()) {
            _userSequences.value = _userSequences.value + Sequence(name, r)
            saveSequences()
        }
    }

    fun deleteSequence(s: Sequence) {
        _userSequences.value = _userSequences.value - s
        saveSequences()
    }

    fun play(s: Sequence, loops: Int) {
        if (_link.value == null || _playing.value != null) return
        if (_state.value.estop) { msg("Emergency stop is active: re-arm first"); return }
        _finished.value = null
        playJob = viewModelScope.launch {
            try {
                s.speed?.let { sp ->
                    _speed.value = sp
                    send { it.writeCmd(ArmProtocol.speed(sp)) }
                }
                repeat(loops) {
                    s.points.forEachIndexed { i, wp ->
                        _playing.value = Playing(s.name, i, s.points.size)
                        send { it.writeCmd(ArmProtocol.joints(wp.joints)) }
                        if (wp.via) {
                            delay(wp.dwellMs)          // punto de paso: no se detiene, trayectoria continua
                        } else {
                            waitArrived(wp.joints)
                            delay(wp.dwellMs)
                        }
                    }
                }
                if (!_state.value.estop) _finished.value = s.name
            } finally {
                _playing.value = null
            }
        }
    }

    fun stopPlaying() { playJob?.cancel() }

    private suspend fun waitArrived(t: Joints) {
        delay(250)
        val t0 = System.currentTimeMillis()
        while (System.currentTimeMillis() - t0 < 8000) {
            val s = _state.value
            if (s.estop) { playJob?.cancel(); return }
            val j = s.joints
            val close = abs(j.base - t.base) < 2 && abs(j.shoulder - t.shoulder) < 2 &&
                abs(j.elbow - t.elbow) < 2 && abs(j.gripper - t.gripper) < 2
            if (!s.moving && close) return
            delay(50)
        }
    }

    private fun prefs() = ctx.getSharedPreferences("arm4dof", Context.MODE_PRIVATE)

    private fun saveSequences() {
        val arr = JSONArray()
        for (s in _userSequences.value) {
            val pts = JSONArray()
            for (p in s.points) {
                pts.put(JSONObject().put("j", JSONArray(listOf(p.joints.base, p.joints.shoulder, p.joints.elbow, p.joints.gripper)))
                    .put("d", p.dwellMs))
            }
            arr.put(JSONObject().put("n", s.name).put("p", pts))
        }
        prefs().edit().putString("sequences", arr.toString()).apply()
    }

    private fun loadSequences() {
        try {
            val raw = prefs().getString("sequences", null) ?: return
            val arr = JSONArray(raw)
            _userSequences.value = (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val pts = o.getJSONArray("p")
                Sequence(o.getString("n"), (0 until pts.length()).map { k ->
                    val p = pts.getJSONObject(k)
                    val j = p.getJSONArray("j")
                    Waypoint(Joints(j.getDouble(0), j.getDouble(1), j.getDouble(2), j.getDouble(3)), p.optLong("d", 300))
                })
            }
        } catch (_: Exception) {}
    }

    override fun onCleared() {
        stopScan()
        detach()
        super.onCleared()
    }
}
