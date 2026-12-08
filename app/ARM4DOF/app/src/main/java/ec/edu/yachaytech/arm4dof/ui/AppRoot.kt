@file:OptIn(ExperimentalMaterial3Api::class)

package ec.edu.yachaytech.arm4dof.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.PrecisionManufacturing
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ec.edu.yachaytech.arm4dof.core.ArmViewModel

private data class Tab(val title: String, val label: String, val icon: ImageVector)

private val TABS = listOf(
    Tab("Conexión", "Conexión", Icons.Filled.Bluetooth),
    Tab("Control / IK", "Control", Icons.Filled.PrecisionManufacturing),
    Tab("Matrices FK", "Matrices", Icons.Filled.GridOn),
    Tab("Secuencias", "Secuencias", Icons.AutoMirrored.Filled.PlaylistPlay),
    Tab("Movimiento", "Movimiento", Icons.Filled.ScreenRotation),
)

@Composable
fun AppRoot(vm: ArmViewModel = viewModel()) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val state by vm.state.collectAsStateWithLifecycle()
    val imu by vm.imu.collectAsStateWithLifecycle()
    val link by vm.link.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        vm.messages.collect { snackbar.showSnackbar(it) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(TABS[tab].title) },
                actions = {
                    val l = link
                    val color = when {
                        l == null -> Color.Gray
                        l.isDemo -> Color(0xFFE040FB)
                        else -> Color(0xFF69F0AE)
                    }
                    AssistChip(
                        onClick = { tab = 0 },
                        label = { Text(if (l == null) "OFF" else if (l.isDemo) "DEMO" else "BLE") },
                        leadingIcon = {
                            Icon(if (l?.isDemo == true) Icons.Filled.Science else Icons.Filled.BluetoothConnected,
                                null, tint = color)
                        },
                        border = AssistChipDefaults.assistChipBorder(enabled = true, borderColor = color),
                    )
                    Spacer(Modifier.width(8.dp))
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            EstopButton(
                latched = state.estop,
                connected = link != null,
                onStop = vm::estop,
                onRearm = vm::rearm,
            )
        },
        bottomBar = {
            NavigationBar {
                TABS.forEachIndexed { i, t ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = { Icon(t.icon, null) },
                        label = { Text(t.label, maxLines = 1) },
                    )
                }
            }
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            StatusBar(state, imu)
            when (tab) {
                0 -> ConnectScreen(vm) { tab = 1 }
                1 -> ControlScreen(vm)
                2 -> MatricesScreen(vm)
                3 -> SequencesScreen(vm)
                else -> MotionScreen(vm)
            }
        }
    }
}
