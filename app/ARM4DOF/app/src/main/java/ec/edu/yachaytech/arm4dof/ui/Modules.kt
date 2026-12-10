package ec.edu.yachaytech.arm4dof.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.PrecisionManufacturing
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import ec.edu.yachaytech.arm4dof.Features
import ec.edu.yachaytech.arm4dof.core.ArmViewModel

/**
 * One tab of the app. [screen] = null or [enabled] = false → it shows "Not available".
 * This list is the ONLY place that calls each screen: to remove a module, change its line here.
 */
class AppModule(
    val title: String,
    val label: String,
    val icon: ImageVector,
    val enabled: Boolean,
    /** Files you can delete if the module is removed (information only). */
    val files: String,
    val screen: (@Composable (vm: ArmViewModel, goTo: (Int) -> Unit) -> Unit)?,
) {
    val available get() = enabled && screen != null
}

val MODULES: List<AppModule> = listOf(
    AppModule("Connection", "Connect", Icons.Filled.Bluetooth, Features.CONEXION,
        "ui/ConnectScreen.kt") { vm, goTo -> ConnectScreen(vm) { goTo(1) } },
    AppModule("Control / IK", "Control", Icons.Filled.PrecisionManufacturing, Features.CONTROL,
        "ui/ControlScreen.kt, ui/ArmView.kt") { vm, _ -> ControlScreen(vm) },
    AppModule("3D geometry and FK matrices", "3D", Icons.Filled.ViewInAr, Features.GEOMETRIA,
        "ui/MatricesScreen.kt, ui/GeometryView.kt, ui/Arm3DView.kt") { vm, _ -> MatricesScreen(vm) },
    AppModule("Sequences", "Routines", Icons.AutoMirrored.Filled.PlaylistPlay, Features.SECUENCIAS,
        "ui/SequencesScreen.kt") { vm, _ -> SequencesScreen(vm) },
    AppModule("Motion", "Move", Icons.Filled.ScreenRotation, Features.MOVIMIENTO,
        "ui/MotionScreen.kt") { vm, _ -> MotionScreen(vm) },
    AppModule("Requirements (Project 7 tests)", "Tests", Icons.Filled.Checklist, Features.REQUIREMENTS,
        "ui/RequirementsScreen.kt, core/Requirements.kt, core/RequirementsViewModel.kt") { vm, _ -> RequirementsScreen(vm) },
    AppModule("Vision: paper sheet and grasp", "Vision", Icons.Filled.CameraAlt, Features.VISION,
        "vision/, ui/VisionScreen.kt (+ OpenCV in build.gradle.kts)") { vm, _ -> VisionScreen(vm) },
)
