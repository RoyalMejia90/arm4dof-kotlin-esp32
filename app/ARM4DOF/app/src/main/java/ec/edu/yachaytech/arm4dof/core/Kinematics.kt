// Port 1:1 de firmware/main/kinematics/kinematics.c — mantener las MISMAS constantes.
package ec.edu.yachaytech.arm4dof.core

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

object Kin {
    // Longitudes de eslabones (mm)
    const val AB = 35.0
    const val AD = 80.0
    const val CE = 115.0
    const val EF = 33.0

    // Servo -> ángulo de eslabón (mínimos cuadrados sobre 8 poses medidas)
    const val THAB_A = 108.87   // thetaAB = A + B * hombro
    const val THAB_B = -0.5851
    const val THAD_A = 56.676   // thetaAD = A + B * codo
    const val THAD_B = 0.749
    const val X_OFFSET = 25.4   // X_base = -Fx - X_OFFSET
    const val Z_OFFSET = 56.8   // Z_piso = Fz + Z_OFFSET

    // Rangos seguros (grados de servo). Nunca 0 ni 180.
    const val BASE_MIN = 47.0
    const val BASE_MAX = 137.0
    const val BASE_CENTER = 92.0
    const val SHOULDER_MIN = 40.0
    const val SHOULDER_MAX = 120.0
    const val ELBOW_MIN = 35.0
    const val ELBOW_MAX = 140.0
    const val GRIP_OPEN = 88.0
    const val GRIP_CLOSED = 106.0

    // Espacio de trabajo medido (mm)
    const val X_MIN = 40.0
    const val X_MAX = 149.0
    const val Z_MIN = 23.0
    const val Z_MAX = 77.0
    const val HOME_X = 102.0
    const val HOME_Z = 57.0

    /** El firmware rechaza objetivos con error > 8 mm. */
    const val IK_TOL_MM = 8.0
}

private const val D2R = Math.PI / 180.0

fun clampD(v: Double, lo: Double, hi: Double) = if (v < lo) lo else if (v > hi) hi else v

/** Matriz homogénea 4x4, fila mayor. */
class Mat4(val m: Array<DoubleArray>) {
    operator fun times(b: Mat4): Mat4 {
        val r = Array(4) { DoubleArray(4) }
        for (i in 0 until 4) for (j in 0 until 4) {
            var s = 0.0
            for (k in 0 until 4) s += m[i][k] * b.m[k][j]
            r[i][j] = s
        }
        return Mat4(r)
    }

    val px get() = m[0][3]
    val py get() = m[1][3]
    val pz get() = m[2][3]

    /** Igual que kin_mat4_format() del firmware. */
    fun format(): String = m.joinToString("\n") { r ->
        "[%8.3f %8.3f %8.3f %8.2f]".format(java.util.Locale.US, r[0], r[1], r[2], r[3])
    }

    companion object {
        fun identity() = Mat4(arrayOf(
            doubleArrayOf(1.0, 0.0, 0.0, 0.0), doubleArrayOf(0.0, 1.0, 0.0, 0.0),
            doubleArrayOf(0.0, 0.0, 1.0, 0.0), doubleArrayOf(0.0, 0.0, 0.0, 1.0)))

        /** Rotación en el plano del brazo (X adelante, Z arriba). */
        fun rotPlane(aDeg: Double): Mat4 {
            val a = aDeg * D2R; val c = cos(a); val s = sin(a)
            return Mat4(arrayOf(
                doubleArrayOf(c, 0.0, -s, 0.0), doubleArrayOf(0.0, 1.0, 0.0, 0.0),
                doubleArrayOf(s, 0.0, c, 0.0), doubleArrayOf(0.0, 0.0, 0.0, 1.0)))
        }

        fun rotZ(aDeg: Double): Mat4 {
            val a = aDeg * D2R; val c = cos(a); val s = sin(a)
            return Mat4(arrayOf(
                doubleArrayOf(c, -s, 0.0, 0.0), doubleArrayOf(s, c, 0.0, 0.0),
                doubleArrayOf(0.0, 0.0, 1.0, 0.0), doubleArrayOf(0.0, 0.0, 0.0, 1.0)))
        }

        fun trans(x: Double, y: Double, z: Double): Mat4 {
            val r = identity()
            r.m[0][3] = x; r.m[1][3] = y; r.m[2][3] = z
            return r
        }
    }
}

/** Cadena world -> A -> D -> C -> E -> F. W[0]=A, W[1]=D, W[2]=C, W[3]=E, W[4]=F (punta). */
class KinChain(val t: List<Mat4>, val w: List<Mat4>, val thetaAB: Double, val thetaAD: Double) {
    companion object {
        val NAMES = listOf("A (pivote)", "D (codo)", "C", "E", "F (punta)")
        val T_NAMES = listOf(
            "T0 = Rz(base)·Trans(A)",
            "T1 = Rot(φD)·Trans(AD)",
            "T2 = Rot(φB−φD)·Trans(AB)",
            "T3 = Rot(180°)·Trans(CE)",
            "T4 = Rot(−(φB+180°))·Trans(EF)",
        )
    }
}

/** [baseDeg] es la rotación relativa al centro (servo − 92). */
fun fkChain(elbowDeg: Double, shoulderDeg: Double, baseDeg: Double): KinChain {
    val thAb = Kin.THAB_A + Kin.THAB_B * shoulderDeg
    val thAd = Kin.THAD_A + Kin.THAD_B * elbowDeg
    val phiB = 180.0 - thAb
    val phiD = 180.0 - thAd
    val t = listOf(
        Mat4.rotZ(baseDeg) * Mat4.trans(-Kin.X_OFFSET, 0.0, Kin.Z_OFFSET),
        Mat4.rotPlane(phiD) * Mat4.trans(Kin.AD, 0.0, 0.0),
        Mat4.rotPlane(phiB - phiD) * Mat4.trans(Kin.AB, 0.0, 0.0),
        Mat4.rotPlane(180.0) * Mat4.trans(Kin.CE, 0.0, 0.0),
        Mat4.rotPlane(-(phiB + 180.0)) * Mat4.trans(Kin.EF, 0.0, 0.0),
    )
    val w = ArrayList<Mat4>(5)
    w.add(t[0])
    for (i in 1 until 5) w.add(w[i - 1] * t[i])
    return KinChain(t, w, thAb, thAd)
}

data class KinPoint(val x: Double, val z: Double)

/** Servos (°) -> punta del gripper (mm) en el plano del brazo. */
fun fk(elbowDeg: Double, shoulderDeg: Double): KinPoint {
    val c = fkChain(elbowDeg, shoulderDeg, 0.0)
    return KinPoint(c.w[4].px, c.w[4].pz)
}

data class IkResult(val elbow: Double, val shoulder: Double, val ok: Boolean, val errorMm: Double)

private data class Newton(val elbow: Double, val shoulder: Double, val ok: Boolean)

private fun newton(t: KinPoint, e0: Double, s0: Double, tol: Double): Newton {
    var e = e0; var s = s0
    for (it in 0 until 60) {
        val p = fk(e, s)
        val ex = t.x - p.x; val ez = t.z - p.z
        if (sqrt(ex * ex + ez * ez) < tol) return Newton(e, s, true)
        val h = 0.5
        val pe = fk(e + h, s)
        val ph = fk(e, s + h)
        val j11 = (pe.x - p.x) / h; val j21 = (pe.z - p.z) / h
        val j12 = (ph.x - p.x) / h; val j22 = (ph.z - p.z) / h
        val lam = 0.5
        val a = j11 * j11 + j21 * j21 + lam; val b = j11 * j12 + j21 * j22
        val c = b; val d = j12 * j12 + j22 * j22 + lam
        val r1 = j11 * ex + j21 * ez; val r2 = j12 * ex + j22 * ez
        val det = a * d - b * c
        if (abs(det) < 1e-6) break
        val de = clampD((d * r1 - b * r2) / det, -5.0, 5.0)
        val dh = clampD((-c * r1 + a * r2) / det, -5.0, 5.0)
        e = clampD(e + de, Kin.ELBOW_MIN, Kin.ELBOW_MAX)
        s = clampD(s + dh, Kin.SHOULDER_MIN, Kin.SHOULDER_MAX)
    }
    val p = fk(e, s)
    return Newton(e, s, hypot(t.x - p.x, t.z - p.z) < tol)
}

/** Objetivo (mm) -> servos (°). Igual que kin_ik(); el resultado siempre está en rango seguro. */
fun ik(target: KinPoint, guessElbow: Double = 90.0, guessShoulder: Double = 90.0,
       tolMm: Double = Kin.IK_TOL_MM): IkResult {
    fun err(e: Double, s: Double): Double { val p = fk(e, s); return hypot(target.x - p.x, target.z - p.z) }
    val g = newton(target, clampD(guessElbow, Kin.ELBOW_MIN, Kin.ELBOW_MAX),
        clampD(guessShoulder, Kin.SHOULDER_MIN, Kin.SHOULDER_MAX), tolMm)
    if (g.ok) return IkResult(g.elbow, g.shoulder, true, err(g.elbow, g.shoulder))
    var best = g
    var bestErr = Double.MAX_VALUE
    for (e in listOf(60.0, 90.0, 120.0)) for (h in listOf(60.0, 80.0, 100.0)) {
        val r = newton(target, e, h, tolMm)
        val er = err(r.elbow, r.shoulder)
        if (r.ok) return IkResult(r.elbow, r.shoulder, true, er)
        if (er < bestErr) { bestErr = er; best = r }
    }
    return IkResult(best.elbow, best.shoulder, false, err(best.elbow, best.shoulder))
}
