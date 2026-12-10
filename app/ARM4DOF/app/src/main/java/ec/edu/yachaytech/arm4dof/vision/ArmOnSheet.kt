// Relación entre la hoja (mm) y el brazo. Sin dependencias de Android: se prueba en la PC.
package ec.edu.yachaytech.arm4dof.vision

import ec.edu.yachaytech.arm4dof.core.Kin
import ec.edu.yachaytech.arm4dof.core.KinPoint
import ec.edu.yachaytech.arm4dof.core.fk
import ec.edu.yachaytech.arm4dof.core.ik
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Coordenadas de la hoja rectificada: u (0..297 mm) de izquierda a derecha, v (0..210 mm) de arriba
 * hacia abajo. El borde de arriba (v = 0) es el que toca la base del brazo.
 *
 * @param baseU   posición del eje de la base a lo largo del borde superior (mm desde la esquina izquierda)
 * @param baseOff distancia del eje de la base al borde de la hoja (mm, la base está fuera de la hoja)
 * @param mirror  true si en la foto la izquierda del brazo sale a la izquierda (foto tomada desde detrás del brazo)
 */
data class SheetCalib(val baseU: Double = 150.0, val baseOff: Double = 30.0, val mirror: Boolean = false) {

    /** Brazo mirando hacia +v. Su izquierda (+Y del modelo) es +u en la foto tomada de frente. */
    private val s get() = if (mirror) -1.0 else 1.0

    /** Hoja (u, v) -> (servo de base, distancia horizontal r desde el eje). */
    fun toArm(u: Double, v: Double): Pair<Double, Double> {
        val x = v + baseOff
        val y = s * (u - baseU)
        val servo = Kin.BASE_CENTER + Math.toDegrees(atan2(y, x))
        return servo to hypot(x, y)
    }

    /** (servo de base, r) -> hoja (u, v). */
    fun toSheet(servo: Double, r: Double): Pair<Double, Double> {
        val a = Math.toRadians(servo - Kin.BASE_CENTER)
        val x = r * cos(a); val y = r * sin(a)
        return (baseU + y / s) to (x - baseOff)
    }

    /** Calibra con un toque en la punta de la garra con el brazo en HOME (base 92°, punta a X ≈ 97 mm). */
    fun calibratedFromHomeTap(u: Double, v: Double): SheetCalib {
        val homeX = fk(90.0, 90.0).x
        return copy(baseU = u, baseOff = homeX - v)
    }

    /** Calibrates with the gripper tip seen at (u, v) when the arm is at base 92° and reach [r] mm. */
    fun calibratedFromTip(u: Double, v: Double, r: Double): SheetCalib = copy(baseU = u, baseOff = r - v)
}

/** Alcance radial de la punta a una altura z (mm), según la IK del firmware. */
data class Reach(val rMin: Double, val rMax: Double) {
    fun contains(r: Double) = r in rMin..rMax

    companion object {
        private val cache = HashMap<Int, Reach?>()

        /** null si a esa altura no hay ninguna distancia alcanzable. */
        fun at(z: Double, tolMm: Double = 3.0): Reach? = cache.getOrPut(z.toInt()) {
            var lo = Double.NaN; var hi = Double.NaN
            var r = 20.0
            while (r <= 170.0) {
                if (ik(KinPoint(r, z), tolMm = tolMm).ok) { if (lo.isNaN()) lo = r; hi = r }
                r += 1.0
            }
            if (lo.isNaN()) null else Reach(lo, hi)
        }

        /** Altura máxima alcanzable a la distancia r (para elegir la altura de traslado). */
        fun maxZAt(r: Double, from: Double, to: Double): Double {
            var best = from
            var z = from
            while (z <= to) { if (ik(KinPoint(r, z), tolMm = 2.0).ok) best = z; z += 1.0 }
            return best
        }
    }
}

/** ¿El punto de la hoja es alcanzable a la altura z? */
fun SheetCalib.reachable(u: Double, v: Double, z: Double): Boolean {
    val (servo, r) = toArm(u, v)
    val reach = Reach.at(z) ?: return false
    return servo in Kin.BASE_MIN..Kin.BASE_MAX && reach.contains(r)
}

/** Contorno de la zona alcanzable sobre la hoja (mm), para dibujarla. */
fun SheetCalib.reachPolygon(z: Double, steps: Int = 40): List<Pair<Double, Double>> {
    val reach = Reach.at(z) ?: return emptyList()
    val outer = (0..steps).map { i -> toSheet(Kin.BASE_MIN + (Kin.BASE_MAX - Kin.BASE_MIN) * i / steps, reach.rMax) }
    val inner = (steps downTo 0).map { i -> toSheet(Kin.BASE_MIN + (Kin.BASE_MAX - Kin.BASE_MIN) * i / steps, reach.rMin) }
    return outer + inner
}
