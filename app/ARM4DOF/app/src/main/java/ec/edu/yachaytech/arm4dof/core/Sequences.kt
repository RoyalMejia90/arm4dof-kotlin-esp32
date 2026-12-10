package ec.edu.yachaytech.arm4dof.core

import kotlin.math.PI
import kotlin.math.sin

/**
 * Punto de una secuencia.
 * via = true: punto de paso; se envía y se sigue al siguiente tras [dwellMs] sin esperar a que llegue
 * (trayectoria continua). via = false: se espera a que el brazo llegue y luego se pausa [dwellMs].
 */
data class Waypoint(val joints: Joints, val dwellMs: Long = 300, val via: Boolean = false)

data class Sequence(
    val name: String,
    val points: List<Waypoint>,
    val builtIn: Boolean = false,
    val description: String = "",
    /** Velocidad sugerida (%) que se envía antes de reproducir; null = no cambiarla. */
    val speed: Int? = null,
)

private fun w(b: Double, h: Double, c: Double, g: Double, d: Long = 300) = Waypoint(Joints(b, h, c, g), d)

/**
 * Tomar y dejar con trayectoria curva.
 * Cambia aquí si tu izquierda/derecha están al revés: en el modelo, base > 92 gira hacia +Y (izquierda).
 */
object PickPlace {
    var BASE_LEFT = 132.0       // cerca del límite 137, con margen
    var BASE_RIGHT = 52.0       // cerca del límite 47, con margen
    var REACH_X = 130.0         // mm, lejos pero alcanzable a ambas alturas (el modelo llega a ~136 en Z 52)
    var PICK_Z = 35.0           // mm, altura para agarrar
    var SAFE_Z = 52.0           // mm, altura de traslado (más alto reduce el alcance)
    var INWARD = 55.0           // mm que la curva se acerca a la base en la mitad del recorrido
    var ARC_UP = 8.0            // mm extra de altura en la mitad del arco

    /** Pose (servos) para una posición X/Z en el plano del brazo, vía la misma IK del firmware. */
    fun pose(base: Double, x: Double, z: Double, grip: Double, guess: Joints? = null): Joints {
        // tolerancia fina (0.5 mm) para que la curva salga suave; el firmware acepta hasta 8 mm
        val r = ik(KinPoint(x, z), guess?.elbow ?: 90.0, guess?.shoulder ?: 90.0, tolMm = 0.5)
        return Joints(base, r.shoulder, r.elbow, grip).clamped()
    }

    fun build(): List<Waypoint> = build(
        BASE_LEFT, REACH_X, PICK_Z, BASE_RIGHT, REACH_X, PICK_Z, SAFE_Z, INWARD, ARC_UP)

    /**
     * Tomar en (pickBase, pickR, pickZ) y dejar en (placeBase, placeR, placeZ).
     * base = ángulo de servo, r = distancia horizontal desde el eje (X de la IK), z = altura (mm).
     * El traslado va a [safeZ] con un arco que se acerca [inward] mm a la base en la mitad.
     */
    fun build(
        pickBase: Double, pickR: Double, pickZ: Double,
        placeBase: Double, placeR: Double, placeZ: Double,
        safeZ: Double, inward: Double, arcUp: Double,
    ): List<Waypoint> {
        val open = Kin.GRIP_OPEN
        val closed = Kin.GRIP_CLOSED
        val out = mutableListOf<Waypoint>()
        var last: Joints = Joints.HOME
        fun add(j: Joints, dwell: Long = 300, via: Boolean = false) { out += Waypoint(j, dwell, via); last = j }
        fun line(base0: Double, base1: Double, x0: Double, x1: Double, z0: Double, z1: Double, grip: Double, n: Int) {
            for (i in 1..n) {
                val t = i.toDouble() / n
                add(pose(base0 + (base1 - base0) * t, x0 + (x1 - x0) * t, z0 + (z1 - z0) * t, grip, last),
                    dwell = 120, via = i < n)
            }
        }

        add(Joints.HOME)                                                        // 1. HOME, gripper fully open
        add(Joints.HOME.copy(base = pickBase), dwell = 200)                     // 2. turn the base while still high
        val homeTip = fk(Joints.HOME.elbow, Joints.HOME.shoulder)
        line(pickBase, pickBase, homeTip.x, pickR, homeTip.z, safeZ, open, 6)   // 3. go above the object (never low)
        line(pickBase, pickBase, pickR, pickR, safeZ, pickZ, open, 5)           // 3. baja recto
        add(last.copy(gripper = closed), dwell = 600)                           // 4. cierra la garra
        line(pickBase, pickBase, pickR, pickR, pickZ, safeZ, closed, 5)         // 5. sube recto

        // 6. Arco hacia adentro: la base barre de un lado al otro mientras el radio se acerca a la base
        //    en el medio del recorrido y vuelve a crecer al final.
        val n = 24
        for (i in 1..n) {
            val s = i.toDouble() / n
            val bump = sin(PI * s)
            val r = (pickR + (placeR - pickR) * s - inward * bump).coerceAtLeast(45.0)
            add(pose(pickBase + (placeBase - pickBase) * s, r, safeZ + arcUp * bump, closed, last),
                dwell = 110, via = i < n)
        }
        line(placeBase, placeBase, placeR, placeR, safeZ, placeZ, closed, 5)    // 7. baja en el destino
        add(last.copy(gripper = open), dwell = 600)                             // 8. abre: suelta el objeto
        line(placeBase, placeBase, placeR, placeR, placeZ, safeZ, open, 5)      // 9. sube
        add(Joints.HOME)                                                        // 10. HOME
        return out
    }
}

/** Secuencias predefinidas (todas dentro de los rangos seguros). Probar primero a velocidad baja. */
/** Cuántos mm se sube el "Workspace sweep" respecto a los ángulos originales (en el brazo real iba bajo). */
const val SWEEP_LIFT_Z_MM = 16.0

/**
 * Sweep point: takes the original angles, computes the tip and raises it SWEEP_LIFT_Z_MM with the IK.
 * If a corner cannot go that high (servo limits), it is raised as much as possible.
 */
internal fun sweep(base: Double, shoulder: Double, elbow: Double): Waypoint {
    val p = fk(elbow, shoulder)
    var dz = SWEEP_LIFT_Z_MM
    while (dz > 0) {
        val r = ik(KinPoint(p.x, p.z + dz), elbow, shoulder, tolMm = 0.5)
        if (r.ok) return Waypoint(Joints(base, r.shoulder, r.elbow, Kin.GRIP_OPEN).clamped())
        dz -= 1.0
    }
    return Waypoint(Joints(base, shoulder, elbow, Kin.GRIP_OPEN).clamped())
}

val BUILT_IN_SEQUENCES: List<Sequence> by lazy {
    listOf(
        Sequence("Pick left → place right (curve)", PickPlace.build(), builtIn = true, speed = 30,
            description = "Grabs far left, curves inward, releases far right"),
        Sequence("Pick and place", listOf(
            w(92.0, 90.0, 90.0, 88.0), w(70.0, 90.0, 110.0, 88.0), w(70.0, 70.0, 120.0, 88.0),
            w(70.0, 70.0, 120.0, 106.0, 600), w(70.0, 95.0, 100.0, 106.0), w(115.0, 95.0, 100.0, 106.0),
            w(115.0, 70.0, 120.0, 106.0), w(115.0, 70.0, 120.0, 88.0, 600), w(92.0, 90.0, 90.0, 88.0),
        ), builtIn = true, description = "Fixed poses by angles"),
        Sequence("Wave", listOf(
            w(92.0, 100.0, 80.0, 88.0), w(75.0, 110.0, 70.0, 106.0, 100), w(110.0, 110.0, 70.0, 88.0, 100),
            w(75.0, 110.0, 70.0, 106.0, 100), w(110.0, 110.0, 70.0, 88.0, 100), w(92.0, 90.0, 90.0, 88.0),
        ), builtIn = true, description = "Turns the base from side to side while opening and closing"),
        Sequence("Workspace sweep", listOf(
            w(92.0, 90.0, 90.0, 88.0), sweep(92.0, 60.0, 130.0), sweep(60.0, 60.0, 130.0),
            sweep(60.0, 110.0, 60.0), sweep(125.0, 110.0, 60.0), sweep(125.0, 60.0, 130.0),
            w(92.0, 90.0, 90.0, 88.0),
        ), builtIn = true, description = "Visits the corners of the servo range"),
    )
}
