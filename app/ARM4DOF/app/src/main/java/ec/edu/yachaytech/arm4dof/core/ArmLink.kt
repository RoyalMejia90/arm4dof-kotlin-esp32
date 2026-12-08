// Transporte: BLE real o simulador del firmware (modo demo).
package ec.edu.yachaytech.arm4dof.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

interface ArmLink {
    val name: String
    val isDemo: Boolean
    /** STATE notify (~10 Hz). */
    val states: SharedFlow<ArmState>
    /** IMU notify (~10 Hz). */
    val imu: SharedFlow<ImuData>
    /** true mientras está conectado. */
    val connected: StateFlow<Boolean>
    suspend fun writeCmd(data: ByteArray, fast: Boolean = false)
    suspend fun writeEstop(stop: Boolean)
    fun disconnect()
}

/** Imita arm_ctrl.c: interpolación coseno, e-stop, IK, hold. */
class MockArmLink(scope: CoroutineScope) : ArmLink {
    override val name = "Simulador (demo)"
    override val isDemo = true
    override val states = MutableSharedFlow<ArmState>(extraBufferCapacity = 8)
    override val imu = MutableSharedFlow<ImuData>(extraBufferCapacity = 8)
    override val connected = MutableStateFlow(true)

    private val lock = Any()
    private var cur = Joints.HOME
    private var from = Joints.HOME
    private var to = Joints.HOME
    private var t = 1.0
    private var dur = 0.0
    private var estop = false
    private var ikFail = false
    private var speed = 50
    private val rnd = Random(1)

    private val job: Job = scope.launch {
        var tick = 0
        while (isActive) {
            delay(20)
            step(0.02)
            if (++tick % 5 == 0) emit()
        }
    }

    private fun startMove(target: Joints) {
        synchronized(lock) { startMoveLocked(target) }
    }

    private fun startMoveLocked(target: Joints) {
        if (estop) return
        from = cur
        to = target.clamped()
        val maxDelta = maxOf(abs(to.base - from.base), abs(to.shoulder - from.shoulder),
            abs(to.elbow - from.elbow), abs(to.gripper - from.gripper))
        val degPerSec = 20 + 1.6 * speed
        dur = max(0.15, maxDelta / degPerSec)
        t = 0.0
    }

    private fun step(dt: Double) {
        synchronized(lock) { stepLocked(dt) }
    }

    private fun stepLocked(dt: Double) {
        if (t < 1) {
            t = min(1.0, t + dt / dur)
            val k = (1 - cos(PI * t)) / 2
            fun l(a: Double, b: Double) = a + (b - a) * k
            cur = Joints(l(from.base, to.base), l(from.shoulder, to.shoulder),
                l(from.elbow, to.elbow), l(from.gripper, to.gripper))
        }
    }

    private fun emit() {
        val (j, moving) = synchronized(lock) { cur to (t < 1) }
        val p = fk(j.elbow, j.shoulder)
        states.tryEmit(ArmState(j, p.x, p.z, estop = estop, moving = moving, ikFail = ikFail))
        val c = fkChain(j.elbow, j.shoulder, j.base - Kin.BASE_CENTER)
        imu.tryEmit(ImuData(
            pitch = (c.thetaAB - 56) * 0.05 + (rnd.nextDouble() - .5) * 0.6,
            roll = (rnd.nextDouble() - .5) * 0.6,
            amag = 1.0 + (if (moving) 0.04 else 0.0) + (rnd.nextDouble() - .5) * 0.02,
            ok = true))
    }

    override suspend fun writeCmd(data: ByteArray, fast: Boolean) {
        if (data.isEmpty()) return
        when (data[0].toInt()) {
            0x01 -> if (data.size == 9) {
                val v = ArmProtocol.decode4(data)
                startMove(Joints(v[0], v[1], v[2], v[3]))
            }
            0x02 -> if (data.size == 9 && !estop) {
                val v = ArmProtocol.decode4(data)
                val c = synchronized(lock) { cur }
                val r = ik(KinPoint(v[0], v[1]), c.elbow, c.shoulder)
                ikFail = !r.ok
                if (r.ok) startMove(Joints(v[2], r.shoulder, r.elbow, v[3]))
            }
            0x03 -> startMove(Joints.HOME)
            0x04 -> if (data.size == 2) speed = data[1].toInt().coerceIn(1, 100)
        }
    }

    override suspend fun writeEstop(stop: Boolean) {
        synchronized(lock) {
            estop = stop
            if (stop) { t = 1.0; to = cur }
        }
    }

    override fun disconnect() {
        job.cancel()
        connected.value = false
    }
}
