// Conexión BLE nativa con el ESP32 (NimBLE GATT "ARM4DOF").
package ec.edu.yachaytech.arm4dof.core

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

@SuppressLint("MissingPermission")
class BleArmLink private constructor(private val device: BluetoothDevice) : ArmLink {

    override val name: String = device.name ?: device.address
    override val isDemo = false
    override val states = MutableSharedFlow<ArmState>(extraBufferCapacity = 16)
    override val imu = MutableSharedFlow<ImuData>(extraBufferCapacity = 16)
    override val connected = MutableStateFlow(false)

    private var gatt: BluetoothGatt? = null
    private var cmdChr: BluetoothGattCharacteristic? = null
    private var estopChr: BluetoothGattCharacteristic? = null
    private var stateChr: BluetoothGattCharacteristic? = null
    private var imuChr: BluetoothGattCharacteristic? = null

    private val ready = CompletableDeferred<Unit>()
    private val opMutex = Mutex()                       // Android solo admite 1 operación GATT a la vez
    @Volatile private var pendingWrite: CompletableDeferred<Int>? = null
    @Volatile private var pendingDesc: CompletableDeferred<Int>? = null
    private val main = Handler(Looper.getMainLooper())

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                main.postDelayed({ g.discoverServices() }, 300)
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED || status != BluetoothGatt.GATT_SUCCESS) {
                connected.value = false
                if (!ready.isCompleted) ready.completeExceptionally(
                    IllegalStateException("No se pudo conectar (estado GATT $status). Intenta de nuevo."))
                pendingWrite?.complete(-1)
                pendingDesc?.complete(-1)
                g.close()
                gatt = null
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            val svc = g.getService(ArmUuids.SERVICE)
            if (status != BluetoothGatt.GATT_SUCCESS || svc == null) {
                ready.completeExceptionally(IllegalStateException("El dispositivo no tiene el servicio ARM4DOF"))
                return
            }
            cmdChr = svc.getCharacteristic(ArmUuids.CMD)
            estopChr = svc.getCharacteristic(ArmUuids.ESTOP)
            stateChr = svc.getCharacteristic(ArmUuids.STATE)
            imuChr = svc.getCharacteristic(ArmUuids.IMU)
            if (cmdChr == null || estopChr == null || stateChr == null) {
                ready.completeExceptionally(IllegalStateException("Faltan características en el servicio ARM4DOF"))
            } else {
                ready.complete(Unit)
            }
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            pendingWrite?.complete(status)
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            pendingDesc?.complete(status)
        }

        // Android 13+
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            handle(c.uuid, value)
        }

        // Android 12 o menor
        @Deprecated("Deprecated in Java")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                @Suppress("DEPRECATION")
                handle(c.uuid, c.value ?: return)
            }
        }
    }

    private fun handle(uuid: UUID, v: ByteArray) {
        when (uuid) {
            ArmUuids.STATE -> ArmProtocol.parseState(v)?.let { states.tryEmit(it) }
            ArmUuids.IMU -> ArmProtocol.parseImu(v)?.let { imu.tryEmit(it) }
        }
    }

    private suspend fun enableNotify(c: BluetoothGattCharacteristic) {
        val g = gatt ?: return
        g.setCharacteristicNotification(c, true)
        val d = c.getDescriptor(ArmUuids.CCCD) ?: return
        opMutex.withLock {
            val p = CompletableDeferred<Int>()
            pendingDesc = p
            val started = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                g.writeDescriptor(d, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) == 0
            } else {
                @Suppress("DEPRECATION")
                d.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                @Suppress("DEPRECATION")
                g.writeDescriptor(d)
            }
            if (started) withTimeoutOrNull(2000) { p.await() }
            pendingDesc = null
        }
    }

    private suspend fun write(c: BluetoothGattCharacteristic?, data: ByteArray, noResponse: Boolean) {
        val g = gatt ?: throw IllegalStateException("No conectado")
        val chr = c ?: throw IllegalStateException("Característica no disponible")
        opMutex.withLock {
            val p = CompletableDeferred<Int>()
            pendingWrite = p
            val type = if (noResponse) BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                       else BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            val started = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                g.writeCharacteristic(chr, data, type) == 0
            } else {
                chr.writeType = type
                @Suppress("DEPRECATION")
                chr.value = data
                @Suppress("DEPRECATION")
                g.writeCharacteristic(chr)
            }
            if (started) withTimeoutOrNull(1000) { p.await() }
            pendingWrite = null
            if (!started) throw IllegalStateException("BLE ocupado, no se envió el comando")
        }
    }

    override suspend fun writeCmd(data: ByteArray, fast: Boolean) = write(cmdChr, data, fast)

    override suspend fun writeEstop(stop: Boolean) = write(estopChr, ArmProtocol.estop(stop), false)

    override fun disconnect() {
        connected.value = false
        gatt?.disconnect()
        // close() se llama en onConnectionStateChange; por si no llega:
        main.postDelayed({ gatt?.close(); gatt = null }, 1000)
    }

    companion object {
        suspend fun connect(ctx: Context, device: BluetoothDevice): BleArmLink {
            val link = BleArmLink(device)
            link.gatt = device.connectGatt(ctx, false, link.callback, BluetoothDevice.TRANSPORT_LE)
            try {
                withTimeout(15_000) { link.ready.await() }
            } catch (e: Exception) {
                link.disconnect()
                throw if (e is kotlinx.coroutines.TimeoutCancellationException)
                    IllegalStateException("Tiempo de conexión agotado") else e
            }
            link.gatt?.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH)
            link.stateChr?.let { link.enableNotify(it) }
            link.imuChr?.let { link.enableNotify(it) }
            link.connected.value = true
            return link
        }
    }
}
