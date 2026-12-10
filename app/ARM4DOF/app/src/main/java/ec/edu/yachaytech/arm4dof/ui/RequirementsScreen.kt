@file:OptIn(ExperimentalMaterial3Api::class)

package ec.edu.yachaytech.arm4dof.ui

import kotlin.math.roundToInt
import ec.edu.yachaytech.arm4dof.core.Kin
import androidx.compose.material.icons.filled.SkipNext
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorManager
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ec.edu.yachaytech.arm4dof.core.ArmViewModel
import ec.edu.yachaytech.arm4dof.core.Csv
import ec.edu.yachaytech.arm4dof.core.DriftSample
import ec.edu.yachaytech.arm4dof.core.GridPoint
import ec.edu.yachaytech.arm4dof.core.Joints
import ec.edu.yachaytech.arm4dof.core.Measure
import ec.edu.yachaytech.arm4dof.core.Reqs
import ec.edu.yachaytech.arm4dof.core.RequirementsViewModel
import ec.edu.yachaytech.arm4dof.core.Sequence
import ec.edu.yachaytech.arm4dof.core.Waypoint
import ec.edu.yachaytech.arm4dof.core.drift
import ec.edu.yachaytech.arm4dof.core.gridErrors
import ec.edu.yachaytech.arm4dof.core.repeatability
import ec.edu.yachaytech.arm4dof.core.stats
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

private const val GRID_SEQ = "Grid "
private const val REPEAT_SEQ = "Repeatability "

/** Requirements tab: the Project 7 evaluation tests, with data entry and CSV export. */
@Composable
fun RequirementsScreen(arm: ArmViewModel, rv: RequirementsViewModel = viewModel()) {
    val ctx = LocalContext.current
    val link by arm.link.collectAsStateWithLifecycle()
    val playing by arm.playing.collectAsStateWithLifecycle()
    val finished by arm.finished.collectAsStateWithLifecycle()
    val state by arm.state.collectAsStateWithLifecycle()
    val connected = link != null
    var askClear by remember { mutableStateOf(false) }

    // Log the position the firmware reports when a grid move ends (its own FK, not the real tip).
    LaunchedEffect(finished) {
        val f = finished ?: return@LaunchedEffect
        if (f.startsWith(GRID_SEQ)) {
            val id = f.removePrefix(GRID_SEQ).removePrefix("P").toIntOrNull() ?: return@LaunchedEffect
            delay(300)
            val s = arm.state.value
            rv.logFirmware(id, s.x, s.z)
        }
    }

    fun goTo(p: GridPoint) {
        val pts = buildList {
            if (rv.fromHome) add(Waypoint(Joints.HOME.copy(gripper = rv.gripDeg), 600))
            add(Waypoint(Reqs.joints(p, rv.gripDeg), 500))
        }
        arm.play(Sequence("$GRID_SEQ${p.label}", pts, speed = 30), 1)
    }

    fun runRepeat() {
        val p = rv.repPoint
        val pts = (1..Reqs.RETURNS).flatMap {
            listOf(Waypoint(Joints.HOME.copy(gripper = rv.gripDeg), 800), Waypoint(Reqs.joints(p, rv.gripDeg), (rv.dwellSec * 1000).toLong()))
        } + Waypoint(Joints.HOME.copy(gripper = rv.gripDeg), 300)
        arm.play(Sequence("$REPEAT_SEQ${p.label}", pts, speed = 30), 1)
    }

    if (askClear) {
        AlertDialog(
            onDismissRequest = { askClear = false },
            title = { Text("Delete all test data?") },
            text = { Text("This clears the grid, repeatability and drift data. Export the CSV first if you need it.") },
            confirmButton = { TextButton(onClick = { rv.clearAll(); askClear = false }) { Text("Delete", color = Q.Danger) } },
            dismissButton = { TextButton(onClick = { askClear = false }) { Text("Cancel") } },
        )
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 120.dp)) {
        item {
            val p = playing
            when {
                p != null && p.name.startsWith(REPEAT_SEQ) -> {
                    val attempt = (p.index / 2) + 1
                    AvatarTip(Pose.BUSCAR, "Return ${attempt.coerceAtMost(Reqs.RETURNS)} of ${Reqs.RETURNS}. Mark the tip position when the arm stops.")
                }
                p != null -> AvatarTip(Pose.BUSCAR, "Moving to ${p.name.removePrefix(GRID_SEQ)}… mark the tip when it stops.")
                !connected -> AvatarTip(Pose.DUDA, "Connect the arm (or the demo) to run the tests.")
                else -> AvatarTip(Pose.IDEA, "Print the grid sheet at 100 % scale and tape it behind the arm, parallel to the arm plane, with the blue line on the base axis.")
            }
        }

        // ---------------- 1. Grid ----------------
        item {
            SectionCard("1. 9-point grid error") {
                Text("Targets in mm: r = distance from the base axis (app X), z = height above the table (app Z). " +
                    "Send each point, mark where the tip lands on the sheet and type the measured r and z.",
                    fontSize = 15.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Pass", fontSize = 16.sp, modifier = Modifier.width(52.dp))
                    SingleChoiceSegmentedButtonRow(Modifier.weight(1f)) {
                        for (i in 1..Reqs.PASSES) {
                            SegmentedButton(selected = rv.pass == i, onClick = { rv.pass = i },
                                shape = SegmentedButtonDefaults.itemShape(i - 1, Reqs.PASSES)) { Text("$i") }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Approach every point from HOME", fontSize = 15.sp, modifier = Modifier.weight(1f))
                    Switch(checked = rv.fromHome, onCheckedChange = { rv.fromHome = it })
                }
                LabeledSlider("Gripper (marker clip)", rv.gripDeg, Kin.GRIP_OPEN, Kin.GRIP_CLOSED) {
                    val g = it.roundToInt().toDouble()
                    rv.setGrip(g)
                    // open/close the gripper right away, keeping the other joints where they are
                    if (connected && playing == null && !state.estop) arm.moveJointsThrottled(arm.state.value.joints.copy(gripper = g))
                }
                Text("This opening is kept in every test move, so the marker always sits the same way. " +
                    "Tip: align the sheet once with P5 and do not move it again until the 3 passes are done.",
                    fontSize = 14.sp, color = Q.Muted)
                val nxt = Reqs.GRID[rv.nextIdx]
                Button(
                    onClick = { goTo(rv.takeNext()) },
                    enabled = connected && playing == null && !state.estop,
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                ) {
                    Icon(Icons.Filled.SkipNext, null); Spacer(Modifier.width(8.dp))
                    Text("Next point: ${nxt.label}  (pass ${rv.pass})", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { rv.nextIdx = (rv.nextIdx + Reqs.GRID.size - 1) % Reqs.GRID.size },
                        modifier = Modifier.weight(1f)) { Text("◀ Previous") }
                    OutlinedButton(onClick = { rv.nextIdx = 0 }, modifier = Modifier.weight(1f)) { Text("Restart at P1") }
                }
            }
        }
        items(Reqs.GRID.size) { i ->
            val p = Reqs.GRID[i]
            GridRow(p, rv.pass, rv.grid[p.id to rv.pass] ?: Measure(), rv.fw[p.id],
                canMove = connected && playing == null && !state.estop,
                onGo = { goTo(p) }) { rv.setGrid(p.id, rv.pass, it) }
        }
        item {
            val errs = gridErrors(rv.grid)
            SectionCard("Grid results") {
                val s = stats(errs.map { it.third })
                if (s == null) {
                    Text("No measurements yet.", color = Q.Muted)
                } else {
                    Text("Measurements: ${s.n} of ${Reqs.GRID.size * Reqs.PASSES}\n" +
                        "Mean error: ${f1(s.mean)} mm   Max error: ${f1(s.max)} mm   SD: ${f1(s.std)} mm",
                        fontFamily = Mono, fontSize = 15.sp)
                }
                Text("Heat map (mean error of all passes per point)", fontSize = 14.sp, color = Q.Muted)
                HeatMap(errs.groupBy { it.first.id }.mapValues { (_, v) -> v.map { it.third }.average() })
            }
        }

        // ---------------- 2. Repeatability ----------------
        item {
            SectionCard("2. Repeatability (10 returns, ISO 9283)") {
                Text("The arm goes HOME → pose A ten times and waits at A so you can mark the tip. " +
                    "Result: RP = mean + 3·SD of the distance to the centre of all attempts.", fontSize = 15.sp)
                Text("Pose A", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Reqs.GRID.forEach { g ->
                        FilterChip(selected = rv.repTarget == g.id, onClick = { rv.chooseRepTarget(g.id) },
                            label = { Text("${g.label} (${f0(g.r)}, ${f0(g.z)})") })
                    }
                }
                LabeledSlider("Wait at A", rv.dwellSec, 2.0, 10.0, unit = " s") { rv.dwellSec = it }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = ::runRepeat, enabled = connected && playing == null && !state.estop,
                        modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text("Run 10 returns")
                    }
                    OutlinedButton(onClick = arm::stopPlaying, enabled = playing != null) {
                        Icon(Icons.Filled.Stop, null); Spacer(Modifier.width(4.dp)); Text("Stop")
                    }
                }
                rv.repeats.forEachIndexed { i, m ->
                    MeasureRow("#${i + 1}", m, highlight = playing?.name?.startsWith(REPEAT_SEQ) == true &&
                        (playing!!.index / 2) == i) { rv.setRepeat(i, it) }
                }
                val r = repeatability(rv.repPoint, rv.repeats)
                if (r == null) Text("Type at least 2 attempts to see the result.", color = Q.Muted)
                else Text(
                    "Attempts: ${r.n}   Centre: r ${f1(r.centroidR)}, z ${f1(r.centroidZ)} mm\n" +
                        "Mean distance: ${f2(r.meanL)} mm   SD: ${f2(r.stdL)} mm\n" +
                        "RP (repeatability) = ${f2(r.rp)} mm\nAP (accuracy) = ${f2(r.ap)} mm",
                    fontFamily = Mono, fontSize = 15.sp, color = Q.Lime,
                )
            }
        }

        // ---------------- 3. Drift ----------------
        item { DriftCard(rv, arm) }

        // ---------------- 4. Export ----------------
        item {
            SectionCard("4. Export data (CSV)") {
                Text("Creates one CSV file per test and opens the share menu (Drive, email, WhatsApp…).", fontSize = 15.sp)
                Button(onClick = { shareCsv(ctx, rv) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Share, null); Spacer(Modifier.width(6.dp)); Text("Export CSV files")
                }
                OutlinedButton(onClick = { askClear = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Delete, null, tint = Q.Danger); Spacer(Modifier.width(6.dp))
                    Text("Delete all test data", color = Q.Danger)
                }
            }
        }
    }
}

@Composable
private fun GridRow(
    p: GridPoint, pass: Int, m: Measure, fw: Pair<Double, Double>?,
    canMove: Boolean, onGo: () -> Unit, onChange: (Measure) -> Unit,
) {
    val j = remember(p) { Reqs.joints(p) }      // shoulder/elbow do not depend on the gripper
    SectionCard("${p.label}   r ${f0(p.r)}  ·  z ${f0(p.z)} mm", trailing = {
        FilledTonalButton(onClick = onGo, enabled = canMove) {
            Icon(Icons.AutoMirrored.Filled.Send, null); Spacer(Modifier.width(4.dp)); Text("Go")
        }
    }) {
        Text("Shoulder ${f1(j.shoulder)}°  Elbow ${f1(j.elbow)}°" +
            (fw?.let { "   Firmware: X ${f1(it.first)}  Z ${f1(it.second)}" } ?: ""),
            fontFamily = Mono, fontSize = 14.sp, color = Q.Muted)
        MeasureRow("Pass $pass", m, target = p, onChange = onChange)
    }
}

/** Two number fields (measured r and z) and, if a target is given, the error. */
@Composable
private fun MeasureRow(label: String, m: Measure, target: GridPoint? = null, highlight: Boolean = false,
                       onChange: (Measure) -> Unit) {
    // the text is kept per row so the user can type "8" before "85" without it being rejected
    var rt by remember(label, target, m.r == null) { mutableStateOf(m.r?.let { f1(it) } ?: "") }
    var zt by remember(label, target, m.z == null) { mutableStateOf(m.z?.let { f1(it) } ?: "") }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth()
            .background(if (highlight) Q.Purple.copy(alpha = 0.5f) else Color.Transparent, RoundedCornerShape(8.dp)),
    ) {
        Text(label, fontSize = 15.sp, modifier = Modifier.width(64.dp))
        NumField("r", rt, Modifier.weight(1f)) { rt = it; onChange(Measure(it.toDoubleOrNull(), m.z)) }
        NumField("z", zt, Modifier.weight(1f)) { zt = it; onChange(Measure(m.r, it.toDoubleOrNull())) }
        if (target != null) {
            val e = if (m.complete) Reqs.error(target.r, target.z, m.r!!, m.z!!) else null
            Text(e?.let { "${f1(it)}\nmm" } ?: "–", fontFamily = Mono, fontSize = 15.sp, textAlign = TextAlign.Center,
                color = e?.let { errorColor(it) } ?: Q.Muted, modifier = Modifier.width(56.dp))
        }
    }
}

@Composable
private fun NumField(label: String, value: String, modifier: Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { v -> onChange(v.replace(',', '.').filter { it.isDigit() || it == '.' || it == '-' }) },
        label = { Text("$label (mm)") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier,
    )
}

/** Green (0 mm) → lime (4 mm) → red (8 mm or more). */
private fun errorColor(e: Double): Color =
    if (e <= 4) lerp(Q.Teal, Q.Lime, (e / 4).toFloat()) else lerp(Q.Lime, Q.Danger, ((e - 4) / 4).coerceAtMost(1.0).toFloat())

@Composable
private fun HeatMap(meanById: Map<Int, Double>) {
    val tm = rememberTextMeasurer()
    Canvas(Modifier.fillMaxWidth().height(200.dp).background(Q.SurfaceHigh, RoundedCornerShape(10.dp))) {
        val padL = 56f; val padB = 36f
        val cw = (size.width - padL - 12f) / 3; val ch = (size.height - padB - 12f) / 3
        val label = TextStyle(color = Q.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        val axis = TextStyle(color = Q.Muted, fontSize = 12.sp)
        Reqs.GRID.forEach { p ->
            val col = Reqs.R.indexOf(p.r); val row = Reqs.Z.indexOf(p.z)
            val tl = Offset(padL + col * cw, 6f + row * ch)
            val e = meanById[p.id]
            drawRect(e?.let { errorColor(it) } ?: Q.Muted.copy(alpha = 0.25f), tl + Offset(3f, 3f), Size(cw - 6f, ch - 6f))
            val txt = "${p.label}\n${e?.let { "${f1(it)} mm" } ?: "–"}"
            val lay = tm.measure(txt, label.copy(color = if (e == null) Q.Text else Q.Ink, textAlign = TextAlign.Center))
            drawText(lay, topLeft = tl + Offset((cw - lay.size.width) / 2, (ch - lay.size.height) / 2))
        }
        Reqs.R.forEachIndexed { i, r ->
            drawText(tm, "r ${f0(r)}", Offset(padL + i * cw + cw / 2 - 22f, size.height - padB + 6f), axis)
        }
        Reqs.Z.forEachIndexed { i, z -> drawText(tm, "z ${f0(z)}", Offset(4f, 6f + i * ch + ch / 2 - 10f), axis) }
    }
}

// ---------------- Drift ----------------

@Composable
private fun DriftCard(rv: RequirementsViewModel, arm: ArmViewModel) {
    val ctx = LocalContext.current
    val imu by arm.imu.collectAsStateWithLifecycle()
    val tilt = remember { PhoneTilt() }
    val phone = rv.driftSource == "phone"

    DisposableEffect(rv.driftRunning, phone) {
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        if (rv.driftRunning && phone) {
            sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sm.registerListener(tilt, it, SensorManager.SENSOR_DELAY_GAME) }
            sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE)?.let { sm.registerListener(tilt, it, SensorManager.SENSOR_DELAY_GAME) }
        }
        onDispose { sm.unregisterListener(tilt) }
    }
    LaunchedEffect(rv.driftRunning) {
        if (!rv.driftRunning) return@LaunchedEffect
        rv.driftSamples.clear()
        if (phone) { delay(1500); tilt.gyroPitch = 0.0 }      // let the filter settle before t = 0
        val t0 = System.currentTimeMillis()
        while (rv.driftRunning) {
            val t = (System.currentTimeMillis() - t0) / 1000.0
            if (t > Reqs.DRIFT_SECONDS) break
            rv.driftSamples.add(
                if (phone) DriftSample(t, tilt.pitch, tilt.roll, tilt.gyroPitch)
                else arm.imu.value.let { DriftSample(t, it.pitch, it.roll) }
            )
            delay(100)                                         // 10 Hz
        }
        rv.driftRunning = false
    }

    SectionCard("3. IMU drift (2 minutes)") {
        Text("Leave the sensor completely still on the table and press Start. The app records the angle at 10 Hz " +
            "for ${Reqs.DRIFT_SECONDS} s. Result: final − initial angle and degrees per minute.", fontSize = 15.sp)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            SegmentedButton(selected = phone, onClick = { if (!rv.driftRunning) rv.driftSource = "phone" },
                shape = SegmentedButtonDefaults.itemShape(0, 2)) { Text("Phone IMU") }
            SegmentedButton(selected = !phone, onClick = { if (!rv.driftRunning) rv.driftSource = "mpu" },
                shape = SegmentedButtonDefaults.itemShape(1, 2)) { Text("MPU6050") }
        }
        Text(
            if (phone) "Phone: accelerometer + gyroscope, complementary filter α = 0.96. " +
                "The dashed line is the gyroscope alone (no fusion), to show the drift that fusion removes."
            else "MPU6050 on the gripper (angles sent by the ESP32 over BLE)." +
                if (!imu.ok) "  ⚠ No MPU6050 data right now." else "",
            fontSize = 14.sp, color = Q.Muted,
        )
        val last = rv.driftSamples.lastOrNull()
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!rv.driftRunning) {
                Button(onClick = { rv.driftRunning = true }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text("Start (${Reqs.DRIFT_SECONDS} s)")
                }
            } else {
                OutlinedButton(onClick = { rv.driftRunning = false }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.Stop, null); Spacer(Modifier.width(6.dp)); Text("Stop")
                }
            }
            Text(
                if (rv.driftRunning) "${(Reqs.DRIFT_SECONDS - (last?.t ?: 0.0)).toInt()} s left" else "${rv.driftSamples.size} samples",
                fontFamily = Mono, fontSize = 15.sp, color = Q.Lime,
            )
        }
        DriftPlot(rv.driftSamples)
        drift(rv.driftSamples)?.let { d ->
            Text(
                "Time: ${f0(d.seconds)} s\n" +
                    "Pitch: Δ ${f2(d.dPitch)}°  →  ${f2(d.pitchPerMin)} °/min\n" +
                    "Roll:  Δ ${f2(d.dRoll)}°  →  ${f2(d.rollPerMin)} °/min" +
                    (d.dGyroOnly?.let { "\nGyro only: Δ ${f2(it)}°  →  ${f2(d.gyroOnlyPerMin!!)} °/min" } ?: ""),
                fontFamily = Mono, fontSize = 15.sp, color = Q.Lime,
            )
        }
    }
}

@Composable
private fun DriftPlot(s: List<DriftSample>) {
    val tm = rememberTextMeasurer()
    Canvas(Modifier.fillMaxWidth().height(170.dp).background(Q.SurfaceHigh, RoundedCornerShape(10.dp))) {
        if (s.size < 2) return@Canvas
        val p0 = s.first()
        fun all(x: DriftSample) = listOfNotNull(x.pitch - p0.pitch, x.roll - p0.roll, x.gyroOnly?.minus(p0.gyroOnly ?: 0.0))
        val span = max(0.5, s.maxOf { x -> all(x).maxOf { abs(it) } })
        val w = size.width; val h = size.height
        fun px(t: Double) = (t / Reqs.DRIFT_SECONDS * (w - 16f) + 8f).toFloat()
        fun py(v: Double) = (h / 2 - v / span * (h / 2 - 14f)).toFloat()
        drawLine(Q.Muted, Offset(8f, h / 2), Offset(w - 8f, h / 2), 1f)
        fun line(c: Color, dashed: Boolean, f: (DriftSample) -> Double?) {
            val path = Path(); var started = false
            s.forEach { x -> val v = f(x) ?: return@forEach
                if (!started) { path.moveTo(px(x.t), py(v)); started = true } else path.lineTo(px(x.t), py(v)) }
            drawPath(path, c, style = Stroke(3f, pathEffect = if (dashed)
                androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10f, 8f)) else null))
        }
        line(Q.Teal, false) { it.pitch - p0.pitch }
        line(Q.Lime, false) { it.roll - p0.roll }
        line(Q.PurpleLight, true) { x -> x.gyroOnly?.let { it - (p0.gyroOnly ?: 0.0) } }
        val st = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold)
        drawText(tm, "±${f2(span)}°", Offset(10f, 4f), st.copy(color = Q.Muted))
        drawText(tm, "pitch", Offset(w - 170f, 4f), st.copy(color = Q.Teal))
        drawText(tm, "roll", Offset(w - 115f, 4f), st.copy(color = Q.Lime))
        if (s.any { it.gyroOnly != null }) drawText(tm, "gyro", Offset(w - 70f, 4f), st.copy(color = Q.PurpleLight))
    }
}

// ---------------- CSV ----------------

private fun shareCsv(ctx: Context, rv: RequirementsViewModel) {
    val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
    val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
    val files = buildList {
        add(File(dir, "arm4dof_grid_$stamp.csv").apply { writeText(Csv.grid(rv.grid, rv.fw)) })
        add(File(dir, "arm4dof_repeatability_$stamp.csv").apply { writeText(Csv.repeat(rv.repPoint, rv.repeats)) })
        if (rv.driftSamples.isNotEmpty()) add(File(dir, "arm4dof_drift_${rv.driftSource}_$stamp.csv").apply {
            writeText(Csv.drift(if (rv.driftSource == "phone") "phone accel+gyro, complementary alpha 0.96" else "MPU6050", rv.driftSamples))
        })
    }
    val uris = ArrayList<Uri>(files.map { FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", it) })
    val send = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
        type = "text/csv"
        putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        putExtra(Intent.EXTRA_SUBJECT, "ARM4DOF test data $stamp")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    ctx.startActivity(Intent.createChooser(send, "Export CSV").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

private fun f2(v: Double) = String.format(Locale.US, "%.2f", v)
