package ec.edu.yachaytech.arm4dof.ui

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
        if (l != null) item {
            SectionCard("Conectado a ${l.name}", trailing = {
                TextButton(onClick = vm::detach) {
                    Icon(Icons.Filled.LinkOff, null); Spacer(Modifier.width(4.dp)); Text("Desconectar")
                }
            }) {
                Text(
                    if (l.isDemo) "Modo demo: el simulador imita el firmware (movimiento suave, IK, paro de " +
                        "emergencia). Nada se envía por Bluetooth."
                    else "Al desconectar, el brazo mantiene su posición (hold).",
                    fontSize = 14.sp,
                )
            }
        }
        item {
            SectionCard("Brazo real (BLE \"${ArmUuids.DEVICE_NAME}\")", trailing = {
                if (scanning) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            }) {
                Button(onClick = { if (scanning) vm.stopScan() else scan() }, modifier = Modifier.fillMaxWidth()) {
                    Icon(if (scanning) Icons.Filled.Stop else Icons.Filled.BluetoothSearching, null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (scanning) "Detener búsqueda" else "Buscar ARM4DOF")
                }
                if (results.isEmpty() && !scanning) {
                    Text("El ESP32 debe estar encendido y mostrar \"advertising as ARM4DOF\" en el monitor. " +
                        "Si ya está conectado desde nRF Connect, desconéctalo allí primero.", fontSize = 13.sp)
                }
                results.forEach { d ->
                    ListItem(
                        leadingContent = {
                            Icon(Icons.Filled.PrecisionManufacturing, null,
                                tint = if (d.isArm) Color(0xFF69F0AE) else Color.Gray)
                        },
                        headlineContent = { Text(d.name) },
                        supportingContent = { Text("${d.address} · ${d.rssi} dBm" + if (d.isArm) " · ARM4DOF" else "") },
                        trailingContent = {
                            if (connecting == d.address) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                            else FilledTonalButton(onClick = { vm.connect(d, onConnected) }, enabled = connecting == null) {
                                Text("Conectar")
                            }
                        },
                    )
                }
            }
        }
        item {
            SectionCard("Sin brazo: modo demo") {
                Text("Prueba toda la interfaz sin el ESP32. Usa la misma cinemática y los mismos límites que el firmware.",
                    fontSize = 14.sp)
                OutlinedButton(onClick = { vm.startDemo(onConnected) }, enabled = l?.isDemo != true,
                    modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Science, null); Spacer(Modifier.width(6.dp)); Text("Iniciar modo demo")
                }
            }
        }
        item {
            SectionCard("Seguridad") {
                Text(
                    "• El botón STOP rojo está en todas las pantallas (ESTOP = 01).\n" +
                        "• Tras un paro, pulsa REARMAR (ESTOP = 00).\n" +
                        "• La app recorta todos los ángulos a los rangos calibrados: base 47–137°, " +
                        "hombro 40–120°, codo 35–140°, gripper 88–106°.\n" +
                        "• Enciende primero el USB del ESP32 y al final la fuente de los servos.",
                    fontSize = 13.sp,
                )
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}
