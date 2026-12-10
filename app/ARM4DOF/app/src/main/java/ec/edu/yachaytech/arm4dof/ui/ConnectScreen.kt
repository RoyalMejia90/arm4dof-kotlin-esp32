package ec.edu.yachaytech.arm4dof.ui

import androidx.compose.material.icons.filled.PlayArrow
import ec.edu.yachaytech.arm4dof.core.BUILT_IN_SEQUENCES
import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BluetoothSearching
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.PrecisionManufacturing
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ec.edu.yachaytech.arm4dof.core.ArmUuids
import ec.edu.yachaytech.arm4dof.core.ArmViewModel

private fun blePermissions(): Array<String> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
        arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

@Composable
fun ConnectScreen(vm: ArmViewModel, onConnected: () -> Unit) {
    val ctx = LocalContext.current
    val link by vm.link.collectAsStateWithLifecycle()
    val armState by vm.state.collectAsStateWithLifecycle()
    val results by vm.scanResults.collectAsStateWithLifecycle()
    val scanning by vm.scanning.collectAsStateWithLifecycle()
    val connecting by vm.connecting.collectAsStateWithLifecycle()

    val enableBt = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (vm.adapter?.isEnabled == true) vm.startScan()
    }
    val askPerms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res.values.all { it }) {
            if (vm.adapter?.isEnabled == true) vm.startScan()
            else enableBt.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
        }
    }

    fun scan() {
        val missing = blePermissions().any {
            ContextCompat.checkSelfPermission(ctx, it) != PackageManager.PERMISSION_GRANTED
        }
        when {
            missing -> askPerms.launch(blePermissions())
            vm.adapter?.isEnabled != true -> enableBt.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            else -> vm.startScan()
        }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 120.dp)) {
        val l = link
        item {
            AvatarTip(
                if (l == null) Pose.SALUDO else Pose.CARA,
                when {
                    l == null -> "Hi! Connect the arm over Bluetooth or try the demo mode."
                    l.isDemo -> "I'm in demo mode. Try the controls, nothing can break."
                    else -> "Ready! I'm connected to ${l.name}."
                },
            )
        }
        if (l != null) item {
            SectionCard("Connected to ${l.name}", trailing = {
                TextButton(onClick = vm::detach) {
                    Icon(Icons.Filled.LinkOff, null); Spacer(Modifier.width(4.dp)); Text("Disconnect")
                }
            }) {
                Text(
                    if (l.isDemo) "Demo mode: the simulator copies the firmware (smooth motion, IK, emergency " +
                        "stop). Nothing is sent over Bluetooth."
                    else "When you disconnect, the arm holds its position.",
                    fontSize = 14.sp,
                )
            }
        }
        if (l != null) item {
            SectionCard(if (l.isDemo) "Demo: live 3D view" else "Live 3D view") {
                LiveArm3D(armState.joints, 260.dp)
                val busy by vm.playing.collectAsStateWithLifecycle()
                FilledTonalButton(
                    onClick = { val p = busy; if (p == null) vm.play(BUILT_IN_SEQUENCES.first(), 1) else vm.stopPlaying() },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(if (busy == null) Icons.Filled.PlayArrow else Icons.Filled.Stop, null); Spacer(Modifier.width(6.dp))
                    Text(if (busy == null) "Show a pick-and-place motion" else "Stop motion")
                }
                Text("Two fingers to rotate or zoom. Move the arm in Control or play a routine to see the gripper move.",
                    fontSize = 14.sp, color = Q.Muted)
            }
        }
        item {
            SectionCard("Real arm (BLE \"${ArmUuids.DEVICE_NAME}\")", trailing = {
                if (scanning) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            }) {
                Button(onClick = { if (scanning) vm.stopScan() else scan() }, modifier = Modifier.fillMaxWidth()) {
                    Icon(if (scanning) Icons.Filled.Stop else Icons.Filled.BluetoothSearching, null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (scanning) "Stop scanning" else "Scan for ARM4DOF")
                }
                if (results.isEmpty() && !scanning) {
                    Text("The ESP32 must be on and show \"advertising as ARM4DOF\" in the monitor. " +
                        "If it is connected in nRF Connect, disconnect it there first.", fontSize = 15.sp)
                }
                results.forEach { d ->
                    ListItem(
                        leadingContent = {
                            Icon(Icons.Filled.PrecisionManufacturing, null,
                                tint = if (d.isArm) Q.Lime else Q.Muted)
                        },
                        headlineContent = { Text(d.name) },
                        supportingContent = { Text("${d.address} · ${d.rssi} dBm" + if (d.isArm) " · ARM4DOF" else "") },
                        trailingContent = {
                            if (connecting == d.address) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                            else FilledTonalButton(onClick = { vm.connect(d, onConnected) }, enabled = connecting == null) {
                                Text("Connect")
                            }
                        },
                    )
                }
            }
        }
        item {
            SectionCard("No arm: demo mode") {
                Text("Try the whole interface without the ESP32. It uses the same kinematics and limits as the firmware.",
                    fontSize = 14.sp)
                OutlinedButton(onClick = { vm.startDemo(onConnected) }, enabled = l?.isDemo != true,
                    modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Science, null); Spacer(Modifier.width(6.dp)); Text("Start demo mode")
                }
            }
        }
        item {
            SectionCard("Safety") {
                Text(
                    "• The red STOP button is on every screen (ESTOP = 01).\n" +
                        "• After a stop, press RE-ARM (ESTOP = 00).\n" +
                        "• The app limits every angle to the calibrated ranges: base 47–137°, " +
                        "shoulder 40–120°, elbow 35–140°, gripper 88–106°.\n" +
                        "• Power the ESP32 USB first and the servo supply last.",
                    fontSize = 15.sp,
                )
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}
