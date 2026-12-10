// Project 7 evaluation tests: 9-point grid error, repeatability (ISO 9283) and IMU drift.
// No Android dependencies, so it is unit-tested on the PC.
package ec.edu.yachaytech.arm4dof.core

import java.util.Locale
import kotlin.math.hypot
import kotlin.math.sqrt

/** One grid target. r = distance from the base axis, z = height above the table (mm). App X = r, Z = z. */
data class GridPoint(val id: Int, val r: Double, val z: Double) {
    val label get() = "P$id"
}

object Reqs {
    /** Same order as the printed sheet "ARM4DOF grilla 9 puntos.pdf": top row first, left to right. */
    val R = listOf(85.0, 100.0, 115.0)
    val Z = listOf(60.0, 45.0, 30.0)
    val GRID: List<GridPoint> = Z.flatMap { z -> R.map { r -> z to r } }
        .mapIndexed { i, (z, r) -> GridPoint(i + 1, r, z) }

    const val PASSES = 3
    const val RETURNS = 10
    const val DRIFT_SECONDS = 120
    const val BASE_FOR_TESTS = Kin.BASE_CENTER

    /** Joint angles for a target, solved with the app IK (0.5 mm tolerance). */
    fun joints(p: GridPoint, gripper: Double = Kin.GRIP_OPEN): Joints = PickPlace.pose(BASE_FOR_TESTS, p.r, p.z, gripper)

    fun reachable(p: GridPoint): Boolean = ik(KinPoint(p.r, p.z), tolMm = 1.0).ok

    /** Euclidean error in the r-z plane (mm). */
    fun error(cmdR: Double, cmdZ: Double, r: Double, z: Double) = hypot(r - cmdR, z - cmdZ)
}

/** A measured position (mm), or null fields when not measured yet. */
data class Measure(val r: Double? = null, val z: Double? = null) {
    val complete get() = r != null && z != null
}

data class Stats(val n: Int, val mean: Double, val max: Double, val std: Double)

fun stats(v: List<Double>): Stats? {
    if (v.isEmpty()) return null
    val m = v.average()
    val sd = if (v.size > 1) sqrt(v.sumOf { (it - m) * (it - m) } / (v.size - 1)) else 0.0
    return Stats(v.size, m, v.max(), sd)
}

/** Grid errors of every complete measurement: (point, pass, error). */
fun gridErrors(m: Map<Pair<Int, Int>, Measure>): List<Triple<GridPoint, Int, Double>> =
    Reqs.GRID.flatMap { p ->
        (1..Reqs.PASSES).mapNotNull { pass ->
            val x = m[p.id to pass]
            if (x != null && x.complete) Triple(p, pass, Reqs.error(p.r, p.z, x.r!!, x.z!!)) else null
        }
    }

/**
 * ISO 9283 pose repeatability: RP = mean(l) + 3·S(l), with l = distance of each attempt to the
 * centroid of all attempts. Also gives the accuracy AP = distance from the centroid to the target.
 */
data class Repeatability(val n: Int, val centroidR: Double, val centroidZ: Double,
                         val meanL: Double, val stdL: Double, val rp: Double, val ap: Double)

fun repeatability(target: GridPoint, attempts: List<Measure>): Repeatability? {
    val pts = attempts.filter { it.complete }.map { it.r!! to it.z!! }
    if (pts.size < 2) return null
    val cr = pts.map { it.first }.average(); val cz = pts.map { it.second }.average()
    val l = pts.map { hypot(it.first - cr, it.second - cz) }
    val s = stats(l)!!
    return Repeatability(pts.size, cr, cz, s.mean, s.std, s.mean + 3 * s.std, hypot(cr - target.r, cz - target.z))
}

/** One IMU sample (t in s, angles in degrees). gyroOnly = angle from integrating the gyro alone (no fusion). */
data class DriftSample(val t: Double, val pitch: Double, val roll: Double, val gyroOnly: Double? = null)

data class DriftResult(val seconds: Double, val dPitch: Double, val dRoll: Double,
                       val pitchPerMin: Double, val rollPerMin: Double, val dGyroOnly: Double?, val gyroOnlyPerMin: Double?)

fun drift(s: List<DriftSample>): DriftResult? {
    if (s.size < 2) return null
    // average the first and last 2 s to reduce noise
    val t0 = s.first().t; val t1 = s.last().t
    val head = s.filter { it.t <= t0 + 2 }; val tail = s.filter { it.t >= t1 - 2 }
    val secs = t1 - t0
    if (secs <= 0) return null
    val dp = tail.map { it.pitch }.average() - head.map { it.pitch }.average()
    val dr = tail.map { it.roll }.average() - head.map { it.roll }.average()
    val g0 = head.mapNotNull { it.gyroOnly }; val g1 = tail.mapNotNull { it.gyroOnly }
    val dg = if (g0.isNotEmpty() && g1.isNotEmpty()) g1.average() - g0.average() else null
    val perMin = 60.0 / secs
    return DriftResult(secs, dp, dr, dp * perMin, dr * perMin, dg, dg?.times(perMin))
}

object Csv {
    private fun n(v: Double?) = if (v == null) "" else String.format(Locale.US, "%.2f", v)

    fun grid(m: Map<Pair<Int, Int>, Measure>, fw: Map<Int, Pair<Double, Double>>): String = buildString {
        appendLine("point,r_cmd_mm,z_cmd_mm,shoulder_deg,elbow_deg,pass,r_meas_mm,z_meas_mm,error_mm,r_fw_mm,z_fw_mm")
        for (p in Reqs.GRID) {
            val j = Reqs.joints(p)
            for (pass in 1..Reqs.PASSES) {
                val x = m[p.id to pass] ?: Measure()
                val e = if (x.complete) Reqs.error(p.r, p.z, x.r!!, x.z!!) else null
                val f = fw[p.id]
                appendLine("${p.label},${n(p.r)},${n(p.z)},${n(j.shoulder)},${n(j.elbow)},$pass,${n(x.r)},${n(x.z)},${n(e)},${n(f?.first)},${n(f?.second)}")
            }
        }
    }

    fun repeat(target: GridPoint, a: List<Measure>): String = buildString {
        appendLine("attempt,r_target_mm,z_target_mm,r_meas_mm,z_meas_mm")
        a.forEachIndexed { i, x -> appendLine("${i + 1},${n(target.r)},${n(target.z)},${n(x.r)},${n(x.z)}") }
        repeatability(target, a)?.let {
            appendLine()
            appendLine("centroid_r_mm,centroid_z_mm,mean_l_mm,std_l_mm,RP_mm,AP_mm")
            appendLine("${n(it.centroidR)},${n(it.centroidZ)},${n(it.meanL)},${n(it.stdL)},${n(it.rp)},${n(it.ap)}")
        }
    }

    fun drift(source: String, s: List<DriftSample>): String = buildString {
        appendLine("# source: $source")
        appendLine("t_s,pitch_deg,roll_deg,gyro_only_deg")
        for (x in s) appendLine("${n(x.t)},${n(x.pitch)},${n(x.roll)},${n(x.gyroOnly)}")
    }
}
