package ec.edu.yachaytech.arm4dof.ui

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ec.edu.yachaytech.arm4dof.core.ArmViewModel
import ec.edu.yachaytech.arm4dof.core.Joints
import ec.edu.yachaytech.arm4dof.core.Kin
import kotlinx.coroutines.delay
import kotlin.math.atan2
import kotlin.math.sqrt

/** Filtro complementario con acelerómetro + giroscopio del celular. */
private class PhoneTilt : SensorEventListener {
    @Volatile var pitch = 0.0
    @Volatile var roll = 0.0
    @Volatile var gz = 0.0
    private var ax = 0.0; private var ay = 0.0; private var az = 9.8
    private var lastNs = 0L

    override fun onSensorChanged(e: SensorEvent) {
        when (e.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> { ax = e.values[0].toDouble(); ay = e.values[1].toDouble(); az = e.values[2].toDouble() }
            Sensor.TYPE_GYROSCOPE -> {
                val dt = if (lastNs == 0L) 0.0 else (e.timestamp - lastNs) / 1e9
                lastNs = e.timestamp
                if (dt <= 0 || dt > 0.2) return
                val accPitch = Math.toDegrees(atan2(-ax, sqrt(ay * ay + az * az)))
                val accRoll = Math.toDegrees(atan2(ay, az))
                val k = 0.96
                pitch = k * (pitch + Math.toDegrees(e.values[1].toDouble()) * dt) + (1 - k) * accPitch
                roll = k * (roll + Math.toDegrees(e.values[0].toDouble()) * dt) + (1 - k) * accRoll
                gz = e.values[2].toDouble()
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}

@Composable
fun MotionScreen(vm: ArmViewModel) {
    val ctx = LocalContext.current
    val state by vm.state.collectAsStateWithLifecycle()
    val imu by vm.imu.collectAsStateWithLifecycle()
    val link by vm.link.collectAsStateWithLifecycle()
    val connected = link != null

    var sensorsOn by remember { mutableStateOf(false) }
    var active by remember { mutableStateOf(false) }
    var sens by remember { mutableDoubleStateOf(1.0) }
    var pitch by remember { mutableDoubleStateOf(0.0) }
    var roll by remember { mutableDoubleStateOf(0.0) }
    var cmd by remember { mutableStateOf<Joints?>(null) }
    val tilt = remember { PhoneTilt() }
    val currentState by rememberUpdatedState(state)

    var pitch0 by remember { mutableDoubleStateOf(0.0) }
    var roll0 by remember { mutableDoubleStateOf(0.0) }
    var start by remember { mutableStateOf(Joints.HOME) }

    DisposableEffect(sensorsOn) {
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        if (sensorsOn) {
            sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sm.registerListener(tilt, it, SensorManager.SENSOR_DELAY_GAME) }
            sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE)?.let { sm.registerListener(tilt, it, SensorManager.SENSOR_DELAY_GAME) }
        }
        onDispose { sm.unregisterListener(tilt); active = false }
    }

    // Lazo de control a 10 Hz
    LaunchedEffect(sensorsOn) {
        while (sensorsOn) {
            pitch = tilt.pitch; roll = tilt.roll
            if (active && connected && !currentState.estop) {
                val dp = (tilt.pitch - pitch0) * sens
                val dr = (tilt.roll - roll0) * sens
                // Inclinar a los lados -> base; adelante/atrás -> hombro; girar sobre la pantalla -> codo.
                val j = Joints(
                    start.base - dr,
                    start.shoulder + dp,
                    (cmd?.elbow ?: start.elbow) + tilt.gz.coerceIn(-3.0, 3.0) * 3 * sens,
                    start.gripper,
                ).clamped()
                cmd = j
                vm.moveJointsThrottled(j)
            }
            delay(100)
        }
    }

    fun engage(on: Boolean) {
        if (on && !(sensorsOn && connected)) return
        active = on
        if (on) {
            pitch0 = tilt.pitch; roll0 = tilt.roll
            start = currentState.joints
            cmd = null
        }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 120.dp)) {
        item {
            SectionCard("Control con el celular", trailing = {
                Switch(checked = sensorsOn, onCheckedChange = { sensorsOn = it })
            }) {
                Text("Mantén presionado el botón grande para mover el brazo:\n" +
                    "• Inclinar izquierda/derecha → base\n" +
                    "• Inclinar adelante/atrás → hombro\n" +
                    "• Girar sobre la pantalla → codo\n" +
                    "Al soltar, el brazo se queda quieto.", fontSize = 14.sp)
                TiltRow("Celular", pitch - if (active) pitch0 else 0.0, roll - if (active) roll0 else 0.0)
                LabeledSlider("Sensib.", sens, 0.3, 2.0, unit = "×", decimals = 1) { sens = it }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(110.dp)
                        .background(
                            when {
                                active -> Color(0xFF2E7D32)
                                sensorsOn && connected -> Color(0xFF00695C)
                                else -> Color(0xFF424242)
                            },
                            RoundedCornerShape(16.dp),
                        )
                        .pointerInput(sensorsOn, connected) {
                            awaitPointerEventScope {
                                while (true) {
                                    val ev = awaitPointerEvent()
                                    when (ev.type) {
                                        PointerEventType.Press -> engage(true)
                                        PointerEventType.Release, PointerEventType.Exit -> engage(false)
                                        else -> {}
                                    }
                                }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        when {
                            !sensorsOn -> "Activa el interruptor"
                            !connected -> "Conecta el brazo o el demo"
                            active -> "MOVIENDO…\n${cmd?.label() ?: ""}"
                            else -> "MANTENER PARA MOVER"
                        },
                        fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                    )
                }
                Row {
                    OutlinedButton(onClick = { vm.moveJoints(state.joints.copy(gripper = Kin.GRIP_OPEN)) },
                        modifier = Modifier.weight(1f)) { Text("Abrir gripper") }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(onClick = { vm.moveJoints(state.joints.copy(gripper = Kin.GRIP_CLOSED)) },
                        modifier = Modifier.weight(1f)) { Text("Cerrar gripper") }
                }
            }
        }
        item {
            SectionCard("MPU6050 del gripper", trailing = {
                Icon(if (imu.ok) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline, null,
                    tint = if (imu.ok) Color(0xFF69F0AE) else Color.Gray)
            }) {
                if (!imu.ok) Text("Sin datos del IMU (sensor no conectado o \"MPU6050 not answering\").", fontSize = 13.sp)
                TiltRow("Gripper", imu.pitch, imu.roll)
                Text("|a| = ${String.format(java.util.Locale.US, "%.2f", imu.amag)} g", fontFamily = Mono)
                LinearProgressIndicator(
                    progress = { (imu.amag / 3.0).coerceIn(0.0, 1.0).toFloat() },
                    modifier = Modifier.fillMaxWidth(),
                    color = if (imu.amag - 1 > 1.5) Color.Red else androidx.compose.material3.MaterialTheme.colorScheme.primary,
                )
                Text("Protección: paro si |a| − 1 g > 1.5 g en 2 muestras.", fontSize = 12.sp)
                if (imu.shock) Text("⚠ GOLPE DETECTADO: el brazo se detuvo. Revisa y pulsa REARMAR.",
                    color = Color(0xFFFF5252), fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun TiltRow(who: String, pitch: Double, roll: Double) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
        Text(who, modifier = Modifier.width(68.dp))
        TiltBar("Pitch", pitch, Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        TiltBar("Roll", roll, Modifier.weight(1f))
    }
}

@Composable
private fun TiltBar(label: String, deg: Double, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text("$label ${f1(deg)}°", fontFamily = Mono, fontSize = 12.sp)
        LinearProgressIndicator(progress = { ((deg + 90) / 180).coerceIn(0.0, 1.0).toFloat() },
            modifier = Modifier.fillMaxWidth())
    }
}
