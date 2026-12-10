package ec.edu.yachaytech.arm4dof

/**
 * APP SWITCHES: one place to turn each section on or off.
 *
 * - Set a value to `false` and that tab or section shows "Not available" (nothing breaks).
 * - To DELETE the code of a tab completely:
 *     1. Set its switch to `false` here.
 *     2. In ui/Modules.kt change its `{ vm, _ -> ... }` block to `null` (it is the only line that calls the screen).
 *     3. Delete its files (Modules.kt lists them for each module).
 *   Example, Vision: delete the vision/ folder and ui/VisionScreen.kt, and remove
 *   `implementation("org.opencv:opencv:4.10.0")` from app/build.gradle.kts.
 */
object Features {
    // ---- Tabs ----
    const val CONEXION = true
    const val CONTROL = true
    const val GEOMETRIA = true
    const val SECUENCIAS = true
    const val MOVIMIENTO = true
    const val REQUIREMENTS = true           // Project 7 tests: grid, repeatability, drift, CSV
    const val VISION = true

    // ---- Sections inside a tab ----
    const val CONTROL_IK = true             // "Inverse kinematics" card in Control
    const val GEOMETRIA_MATRICES = true     // T / W matrices in 3D
    const val SECUENCIAS_GRABAR = true      // record your own motions
    const val MOVIMIENTO_CELULAR = true     // move the arm by tilting the phone
    const val MOVIMIENTO_MPU6050 = true     // gripper MPU6050 data
    const val VISION_AGARRE = true          // "Hover above" / "Grab" buttons in Vision

    // ---- Look ----
    const val AVATAR = true                 // mascot with poses for each situation
}
