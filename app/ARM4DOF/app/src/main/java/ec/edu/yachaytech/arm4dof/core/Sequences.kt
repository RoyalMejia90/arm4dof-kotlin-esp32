package ec.edu.yachaytech.arm4dof.core

data class Waypoint(val joints: Joints, val dwellMs: Long = 300)

data class Sequence(val name: String, val points: List<Waypoint>, val builtIn: Boolean = false)

private fun w(b: Double, h: Double, c: Double, g: Double, d: Long = 300) = Waypoint(Joints(b, h, c, g), d)

/** Secuencias predefinidas (todas dentro de los rangos seguros). Probar primero a velocidad baja. */
val BUILT_IN_SEQUENCES = listOf(
    Sequence("Tomar y dejar", listOf(
        w(92.0, 90.0, 90.0, 88.0), w(70.0, 90.0, 110.0, 88.0), w(70.0, 70.0, 120.0, 88.0),
        w(70.0, 70.0, 120.0, 106.0, 600), w(70.0, 95.0, 100.0, 106.0), w(115.0, 95.0, 100.0, 106.0),
        w(115.0, 70.0, 120.0, 106.0), w(115.0, 70.0, 120.0, 88.0, 600), w(92.0, 90.0, 90.0, 88.0),
    ), builtIn = true),
    Sequence("Saludo", listOf(
        w(92.0, 100.0, 80.0, 88.0), w(75.0, 110.0, 70.0, 106.0, 100), w(110.0, 110.0, 70.0, 88.0, 100),
        w(75.0, 110.0, 70.0, 106.0, 100), w(110.0, 110.0, 70.0, 88.0, 100), w(92.0, 90.0, 90.0, 88.0),
    ), builtIn = true),
    Sequence("Barrido del espacio", listOf(
        w(92.0, 90.0, 90.0, 88.0), w(92.0, 60.0, 130.0, 88.0), w(60.0, 60.0, 130.0, 88.0),
        w(60.0, 110.0, 60.0, 88.0), w(125.0, 110.0, 60.0, 88.0), w(125.0, 60.0, 130.0, 88.0),
        w(92.0, 90.0, 90.0, 88.0),
    ), builtIn = true),
)
