// Formato BLE exacto de firmware/main/arm_ble.h. Little-endian, int16 = valor * 10.
package ec.edu.yachaytech.arm4dof.core

import java.util.UUID
import kotlin.math.roundToInt

object ArmUuids {
    private const val SUFFIX = "-5e1b-4c3a-9f10-2b6c8d7e0001"
    val SERVICE: UUID = UUID.fromString("a4d10000$SUFFIX")
    val CMD: UUID = UUID.fromString("a4d10002$SUFFIX")    // write / write-without-response
    val STATE: UUID = UUID.fromString("a4d10003$SUFFIX")  // read + notify (13 bytes)
    val ESTOP: UUID = UUID.fromString("a4d10004$SUFFIX")  // write: 01 = STOP, 00 = rearmar
    val IMU: UUID = UUID.fromString("a4d10005$SUFFIX")    // read + notify (7 bytes)
    val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    const val DEVICE_NAME = "ARM4DOF"
}

data class Joints(val base: Double, val shoulder: Double, val elbow: Double, val gripper: Double) {
    /** Siempre recortado a los rangos seguros. */
    fun clamped() = Joints(
        clampD(base, Kin.BASE_MIN, Kin.BASE_MAX),
        clampD(shoulder, Kin.SHOULDER_MIN, Kin.SHOULDER_MAX),
        clampD(elbow, Kin.ELBOW_MIN, Kin.ELBOW_MAX),
        clampD(gripper, Kin.GRIP_OPEN, Kin.GRIP_CLOSED),
    )

    fun label() = "B%.0f H%.0f C%.0f G%.0f".format(java.util.Locale.US, base, shoulder, elbow, gripper)

    companion object {
        val HOME = Joints(Kin.BASE_CENTER, 90.0, 90.0, Kin.GRIP_OPEN)
    }
}

data class ArmState(
    val joints: Joints,
    val x: Double,
    val z: Double,
    val estop: Boolean = false,
    val moving: Boolean = false,
    val ikFail: Boolean = false,
) {
    companion object {
        val INITIAL: ArmState = fk(90.0, 90.0).let { ArmState(Joints.HOME, it.x, it.z) }
    }
}

data class ImuData(
    val pitch: Double = 0.0,
    val roll: Double = 0.0,
    val amag: Double = 0.0,
    val ok: Boolean = false,
    val shock: Boolean = false,
)

object ArmProtocol {
    private fun i16(v: Double, scale: Double): Int = (v * scale).roundToInt().coerceIn(-32768, 32767)

    private fun put16(b: ByteArray, o: Int, v: Int) {
        b[o] = (v and 0xFF).toByte()
        b[o + 1] = ((v shr 8) and 0xFF).toByte()
    }

    private fun get16(b: ByteArray, o: Int): Int =
        ((b[o].toInt() and 0xFF) or (b[o + 1].toInt() shl 8)).toShort().toInt()

    private fun pack4(type: Int, a: Double, b: Double, c: Double, d: Double): ByteArray {
        val p = ByteArray(9)
        p[0] = type.toByte()
        put16(p, 1, i16(a, 10.0)); put16(p, 3, i16(b, 10.0))
        put16(p, 5, i16(c, 10.0)); put16(p, 7, i16(d, 10.0))
        return p
    }

    /** 0x01 JOINTS: base, hombro, codo, gripper (°·10). */
    fun joints(j: Joints): ByteArray = j.clamped().let { pack4(0x01, it.base, it.shoulder, it.elbow, it.gripper) }

    /** 0x02 XZ: x, z (mm·10), base, gripper (°·10). */
    fun xz(x: Double, z: Double, base: Double, gripper: Double): ByteArray = pack4(
        0x02, x, z, clampD(base, Kin.BASE_MIN, Kin.BASE_MAX), clampD(gripper, Kin.GRIP_OPEN, Kin.GRIP_CLOSED))

    fun home(): ByteArray = byteArrayOf(0x03)

    fun speed(percent: Int): ByteArray = byteArrayOf(0x04, percent.coerceIn(1, 100).toByte())

    fun estop(stop: Boolean): ByteArray = byteArrayOf(if (stop) 1 else 0)

    fun parseState(v: ByteArray): ArmState? {
        if (v.size < 13) return null
        fun r(o: Int) = get16(v, o) / 10.0
        val f = v[12].toInt()
        return ArmState(Joints(r(0), r(2), r(4), r(6)), r(8), r(10),
            estop = f and 1 != 0, moving = f and 2 != 0, ikFail = f and 4 != 0)
    }

    fun parseImu(v: ByteArray): ImuData? {
        if (v.size < 7) return null
        val f = v[6].toInt()
        return ImuData(get16(v, 0) / 10.0, get16(v, 2) / 10.0, get16(v, 4) / 100.0,
            ok = f and 1 != 0, shock = f and 2 != 0)
    }

    /** Decodifica un paquete CMD (lo usa el simulador). */
    fun decode4(v: ByteArray): DoubleArray = doubleArrayOf(
        get16(v, 1) / 10.0, get16(v, 3) / 10.0, get16(v, 5) / 10.0, get16(v, 7) / 10.0)
}
