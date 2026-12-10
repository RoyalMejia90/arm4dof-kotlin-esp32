@file:OptIn(ExperimentalMaterial3Api::class)

package ec.edu.yachaytech.arm4dof.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.Science
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ec.edu.yachaytech.arm4dof.core.ArmViewModel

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
                title = { Text(MODULES[tab].title, fontWeight = FontWeight.Bold, color = Q.Lime, maxLines = 1) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Q.Ink),
                actions = {
                    // HOME from any tab
                    FilledTonalIconButton(
                        onClick = vm::home,
                        enabled = link != null && !state.estop,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = Q.Purple, contentColor = Q.Lime),
                    ) { Icon(Icons.Filled.Home, "Go to HOME") }
                    Spacer(Modifier.width(4.dp))
                    val l = link
                    val color = when {
                        l == null -> Q.Muted
                        l.isDemo -> Q.PurpleLight
                        else -> Q.Lime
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
            NavigationBar(containerColor = Q.SurfaceHigh) {
                MODULES.forEachIndexed { i, m ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = { Icon(m.icon, m.title, modifier = Modifier.size(26.dp)) },
                        label = {
                            Text(m.label, maxLines = 1, fontSize = 12.sp, textAlign = TextAlign.Center,
                                fontWeight = if (tab == i) FontWeight.Bold else FontWeight.Normal)
                        },
                        enabled = true,
                        modifier = if (m.available) Modifier else Modifier.alpha(0.4f),
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Q.Ink, indicatorColor = Q.Teal,
                            selectedTextColor = Q.Teal, unselectedIconColor = Q.PurpleLight,
                            unselectedTextColor = Q.Text.copy(alpha = 0.8f),
                        ),
                    )
                }
            }
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            StatusBar(state, imu)
            val m = MODULES[tab]
            val screen = m.screen
            if (m.enabled && screen != null) screen(vm) { tab = it } else UnavailableScreen(m.title)
        }
    }
}
