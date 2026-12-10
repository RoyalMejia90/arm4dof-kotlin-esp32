package ec.edu.yachaytech.arm4dof.ui

import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.LinearEasing
import ec.edu.yachaytech.arm4dof.Features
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

/** Complementary filter (alpha = 0.96) with the phone accelerometer + gyroscope. */
internal class PhoneTilt : SensorEventListener {
    @Volatile var pitch = 0.0
    /** Pitch from the gyroscope alone (no accelerometer correction): shows why fusion is needed. */
    @Volatile var gyroPitch = 0.0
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
                gyroPitch += Math.toDegrees(e.values[1].toDouble()) * dt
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
        if (Features.MOVIMIENTO_CELULAR) item { MotionTutorial() }
        item {
            if (!Features.MOVIMIENTO_CELULAR) UnavailableCard("Phone control") else SectionCard("Phone control", trailing = {
                Switch(checked = sensorsOn, onCheckedChange = { sensorsOn = it })
            }) {
                Text("Turn on the switch, then hold the big button and move the phone as in the tutorial.", fontSize = 15.sp)
                TiltRow("Phone", pitch - if (active) pitch0 else 0.0, roll - if (active) roll0 else 0.0)
                LabeledSlider("Sensitivity", sens, 0.3, 2.0, unit = "×", decimals = 1) { sens = it }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(110.dp)
                        .background(
                            when {
                                active -> Q.Teal
                                sensorsOn && connected -> Q.Purple
                                else -> Q.Muted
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
                            !sensorsOn -> "Turn on the switch"
                            !connected -> "Connect the arm or the demo"
                            active -> "MOVING…\n${cmd?.label() ?: ""}"
                            else -> "HOLD TO MOVE"
                        },
                        fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                    )
                }
                Row {
                    OutlinedButton(onClick = { vm.moveJoints(state.joints.copy(gripper = Kin.GRIP_OPEN)) },
                        modifier = Modifier.weight(1f)) { Text("Open gripper") }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(onClick = { vm.moveJoints(state.joints.copy(gripper = Kin.GRIP_CLOSED)) },
                        modifier = Modifier.weight(1f)) { Text("Close gripper") }
                }
            }
        }
        item {
            if (!Features.MOVIMIENTO_MPU6050) UnavailableCard("Gripper MPU6050") else SectionCard("Gripper MPU6050", trailing = {
                Icon(if (imu.ok) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline, null,
                    tint = if (imu.ok) Q.Lime else Q.Muted)
            }) {
                if (!imu.ok) Text("No IMU data (sensor not connected or \"MPU6050 not answering\").", fontSize = 15.sp)
                TiltRow("Gripper", imu.pitch, imu.roll)
                Text("|a| = ${String.format(java.util.Locale.US, "%.2f", imu.amag)} g", fontFamily = Mono)
                LinearProgressIndicator(
                    progress = { (imu.amag / 3.0).coerceIn(0.0, 1.0).toFloat() },
                    modifier = Modifier.fillMaxWidth(),
                    color = if (imu.amag - 1 > 1.5) Q.Danger else androidx.compose.material3.MaterialTheme.colorScheme.primary,
                )
                Text("Protection: stop if |a| − 1 g > 1.5 g in 2 samples.", fontSize = 14.sp)
                if (imu.shock) Text("⚠ IMPACT DETECTED: the arm stopped. Check it and press RE-ARM.",
                    color = Q.Danger, fontWeight = FontWeight.Bold)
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
        Text("$label ${f1(deg)}°", fontFamily = Mono, fontSize = 14.sp)
        LinearProgressIndicator(progress = { ((deg + 90) / 180).coerceIn(0.0, 1.0).toFloat() },
            modifier = Modifier.fillMaxWidth())
    }
}

// ---------------- Animated tutorial ----------------

private class TutStep(val title: String, val text: String)

private val TUT = listOf(
    TutStep("1 · Hold the button", "Press and hold HOLD TO MOVE. The arm only moves while you hold it."),
    TutStep("2 · Tilt left / right", "Tilt the phone to the sides: the base turns left or right."),
    TutStep("3 · Tilt forward / back", "Tilt the top of the phone away or toward you: the shoulder moves the arm forward or back."),
    TutStep("4 · Turn it flat", "Keep the phone flat and turn it like a steering wheel on the table: the elbow raises or lowers the gripper."),
    TutStep("5 · Gripper", "Use Open / Close gripper. Let go of the button and the arm stays where it is."),
)

/** Shows the phone movement and the arm movement side by side, step by step. */
@Composable
fun MotionTutorial() {
    var step by remember { mutableIntStateOf(0) }
    var auto by remember { mutableStateOf(true) }
    val t = rememberInfiniteTransition(label = "tut")
    val w by t.animateFloat(-1f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Reverse), label = "w")
    LaunchedEffect(auto, step) {
        if (!auto) return@LaunchedEffect
        delay(4500); step = (step + 1) % TUT.size
    }
    val home = Joints.HOME
    val held = step > 0
    val joints = when (step) {
        1 -> home.copy(base = home.base + 30 * w)
        2 -> home.copy(shoulder = home.shoulder + 22 * w)
        3 -> home.copy(elbow = home.elbow + 25 * w)
        4 -> home.copy(gripper = if (w > 0) Kin.GRIP_CLOSED else Kin.GRIP_OPEN)
        else -> home
    }
    SectionCard("How it works (tutorial)") {
        val s = TUT[step]
        Text(s.title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Q.Lime)
        Text(s.text, fontSize = 15.sp, modifier = Modifier.height(64.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            PhoneDrawing(step, w, held, Modifier.weight(1f).height(210.dp))
            Box(Modifier.weight(1.3f)) { LiveArm3D(joints, 210.dp, smoothMs = 0, initialYaw = -50f) }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { auto = false; step = (step + TUT.size - 1) % TUT.size }) { Text("Back") }
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center) {
                TUT.indices.forEach { i ->
                    Box(Modifier.padding(3.dp).size(if (i == step) 12.dp else 8.dp)
                        .background(if (i == step) Q.Teal else Q.Muted, CircleShape))
                }
            }
            OutlinedButton(onClick = { auto = false; step = (step + 1) % TUT.size }) { Text("Next") }
        }
    }
}

@Composable
private fun PhoneDrawing(step: Int, w: Float, held: Boolean, modifier: Modifier) {
    Canvas(modifier.background(Q.SurfaceHigh, RoundedCornerShape(10.dp))) {
        val c = Offset(size.width / 2, size.height / 2)
        val pw = size.width * 0.42f; val ph = pw * 1.9f
        // step 1: roll (rotate on screen) · step 2: pitch (looks shorter) · step 3: flat turn (seen from above)
        val angle = when (step) { 1 -> 25f * w; 3 -> 35f * w; else -> 0f }
        val squash = if (step == 2) 1f - 0.35f * (w + 1f) / 2f else 1f
        rotate(angle, c) {
            val tl = Offset(c.x - pw / 2, c.y - ph * squash / 2)
            drawRoundRect(Q.Purple, tl, Size(pw, ph * squash), CornerRadius(18f))
            drawRoundRect(Q.PurpleLight, tl, Size(pw, ph * squash), CornerRadius(18f), style = Stroke(3f))
            drawRoundRect(Q.Ink, tl + Offset(6f, 10f), Size(pw - 12f, ph * squash - 20f), CornerRadius(10f))
            // the big button on the screen
            val bc = Offset(c.x, c.y + ph * squash * 0.22f)
            drawCircle(if (held) Q.Lime else Q.Teal.copy(alpha = 0.5f), pw * 0.22f, bc)
            if (step == 0) drawCircle(Q.Lime, pw * 0.3f * (0.8f + 0.2f * w), bc, style = Stroke(4f))
            if (step == 4) {
                drawCircle(Q.Teal, pw * 0.12f, Offset(c.x - pw * 0.2f, c.y - ph * squash * 0.15f))
                drawCircle(Q.Danger, pw * 0.12f, Offset(c.x + pw * 0.2f, c.y - ph * squash * 0.15f))
            }
        }
        // arrows that show the motion
        val a = Q.Lime
        when (step) {
            1 -> { drawArc(a, 200f, 140f, false, c - Offset(ph * 0.6f, ph * 0.6f), Size(ph * 1.2f, ph * 1.2f), style = Stroke(4f)) }
            2 -> { drawLine(a, Offset(size.width - 18f, c.y - 50f), Offset(size.width - 18f, c.y + 50f), 4f)
                drawLine(a, Offset(size.width - 18f, c.y - 50f), Offset(size.width - 28f, c.y - 36f), 4f)
                drawLine(a, Offset(size.width - 18f, c.y + 50f), Offset(size.width - 28f, c.y + 36f), 4f) }
            3 -> { drawArc(a, -60f, 120f, false, c - Offset(ph * 0.55f, ph * 0.55f), Size(ph * 1.1f, ph * 1.1f), style = Stroke(4f))
                drawArc(a, 120f, 120f, false, c - Offset(ph * 0.55f, ph * 0.55f), Size(ph * 1.1f, ph * 1.1f), style = Stroke(4f)) }
            else -> {}
        }
    }
}
