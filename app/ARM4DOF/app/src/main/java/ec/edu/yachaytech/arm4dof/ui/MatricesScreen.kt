@file:OptIn(ExperimentalMaterial3Api::class)

package ec.edu.yachaytech.arm4dof.ui

import ec.edu.yachaytech.arm4dof.Features
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ec.edu.yachaytech.arm4dof.core.ArmViewModel
import ec.edu.yachaytech.arm4dof.core.BUILT_IN_SEQUENCES
import ec.edu.yachaytech.arm4dof.core.Sequence
import ec.edu.yachaytech.arm4dof.core.Waypoint
import ec.edu.yachaytech.arm4dof.core.Joints
import ec.edu.yachaytech.arm4dof.core.Kin
import ec.edu.yachaytech.arm4dof.core.KinChain
import ec.edu.yachaytech.arm4dof.core.KinPoint
import ec.edu.yachaytech.arm4dof.core.Mat4
import ec.edu.yachaytech.arm4dof.core.fkChain
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot

private const val SRC_LIVE = 0
private const val SRC_MANUAL = 1
private const val SRC_ANIM = 2

/** Recorrido general (todas las poses dentro de los rangos seguros). Incluye giro de base para ver el 3D. */
private val TOUR = Sequence("Workspace tour", listOf(
    Joints(92.0, 90.0, 90.0, 88.0),
    Joints(92.0, 115.0, 60.0, 88.0),     // arriba y cerca
    Joints(92.0, 115.0, 130.0, 88.0),    // arriba y lejos
    Joints(92.0, 50.0, 130.0, 106.0),    // abajo y lejos, cierra pinza
    Joints(92.0, 50.0, 60.0, 106.0),     // abajo y cerca
    Joints(60.0, 80.0, 100.0, 88.0),     // gira a un lado
    Joints(125.0, 80.0, 100.0, 106.0),   // gira al otro lado
    Joints(92.0, 90.0, 90.0, 88.0),
).map { Waypoint(it, 0) })

private val ANIM_CHOICES: List<Sequence> by lazy { listOf(TOUR) + BUILT_IN_SEQUENCES }

/** Línea de tiempo de una secuencia: tramos con duración según el giro más grande (~60 °/s) + pausas. */
private class Timeline(seq: Sequence) {
    val keys = listOf(Joints.HOME) + seq.points.map { it.joints }
    val times: DoubleArray
    init {
        val t = DoubleArray(keys.size)
        for (i in 1 until keys.size) {
            val a = keys[i - 1]; val b = keys[i]
            val d = maxOf(kotlin.math.abs(b.base - a.base), kotlin.math.abs(b.shoulder - a.shoulder),
                kotlin.math.abs(b.elbow - a.elbow), kotlin.math.abs(b.gripper - a.gripper))
            val wp = seq.points[i - 1]
            val move = maxOf(if (wp.via) 0.08 else 0.3, d / 60.0)
            t[i] = t[i - 1] + move + if (wp.via) 0.0 else wp.dwellMs / 1000.0
        }
        times = t
    }
    val total get() = times.last()

    fun at(time: Double): Joints {
        val tt = time % total
        var i = 1
        while (i < times.size - 1 && times[i] < tt) i++
        val a = keys[i - 1]; val b = keys[i]
        val span = times[i] - times[i - 1]
        // dentro del tramo: primero se mueve y luego (si no es punto de paso) se queda quieto la pausa
        val d = maxOf(kotlin.math.abs(b.base - a.base), kotlin.math.abs(b.shoulder - a.shoulder),
            kotlin.math.abs(b.elbow - a.elbow), kotlin.math.abs(b.gripper - a.gripper))
        val move = minOf(span, maxOf(0.08, d / 60.0))
        val u = if (move <= 0) 1.0 else ((tt - times[i - 1]) / move).coerceIn(0.0, 1.0)
        return lerpJ(a, b, u)
    }
}

private fun lerpJ(a: Joints, b: Joints, t: Double): Joints {
    val k = (1 - cos(PI * t)) / 2             // interpolación coseno, igual que arm_ctrl.c
    fun l(x: Double, y: Double) = x + (y - x) * k
    return Joints(l(a.base, b.base), l(a.shoulder, b.shoulder), l(a.elbow, b.elbow), l(a.gripper, b.gripper))
}

@Composable
fun MatricesScreen(vm: ArmViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    var src by rememberSaveable { mutableIntStateOf(SRC_LIVE) }
    var view3d by rememberSaveable { mutableStateOf(true) }
    var cumulative by rememberSaveable { mutableStateOf(true) }
    var showMats by rememberSaveable { mutableStateOf(false) }
    var manual by remember { mutableStateOf(Joints.HOME) }
    var animJ by remember { mutableStateOf(Joints.HOME) }
    var playing by remember { mutableStateOf(false) }
    var animSpeed by remember { mutableDoubleStateOf(1.0) }
    var animIdx by rememberSaveable { mutableIntStateOf(0) }
    val timeline = remember(animIdx) { Timeline(ANIM_CHOICES[animIdx]) }
    val trace3 = remember { mutableStateListOf<P3>() }
    val trace2 = remember { mutableStateListOf<KinPoint>() }

    // Animación de la secuencia elegida.
    LaunchedEffect(playing, src, timeline) {
        if (!playing || src != SRC_ANIM) return@LaunchedEffect
        var t = 0.0
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                val dt = if (last == 0L) 0.0 else (now - last) / 1e9
                last = now
                t += dt * animSpeed
                animJ = timeline.at(t)
            }
        }
    }

    val target = when (src) {
        SRC_LIVE -> state.joints
        SRC_MANUAL -> manual
        else -> animJ
    }
    // Suavizado de lo que llega por BLE a 10 Hz (en animación ya es suave cuadro a cuadro).
    val ms = if (src == SRC_ANIM) 0 else 120
    val b by animateFloatAsState(target.base.toFloat(), tween(ms, easing = LinearEasing), label = "b")
    val h by animateFloatAsState(target.shoulder.toFloat(), tween(ms, easing = LinearEasing), label = "h")
    val e by animateFloatAsState(target.elbow.toFloat(), tween(ms, easing = LinearEasing), label = "e")
    val g by animateFloatAsState(target.gripper.toFloat(), tween(ms, easing = LinearEasing), label = "g")
    val j = Joints(b.toDouble(), h.toDouble(), e.toDouble(), g.toDouble())

    val chain = fkChain(j.elbow, j.shoulder, j.base - Kin.BASE_CENTER)
    val f = chain.w[4]
    val mats = if (cumulative) chain.w else chain.t

    // Traza de la punta F (últimos 160 puntos, cada ≥ 1 mm).
    LaunchedEffect(f.px, f.py, f.pz) {
        val p = P3(f.px, f.py, f.pz)
        val lastP = trace3.lastOrNull()
        if (lastP == null || hypot(hypot(p.x - lastP.x, p.y - lastP.y), p.z - lastP.z) >= 1.0) {
            trace3.add(p)
            trace2.add(KinPoint(hypot(p.x, p.y), p.z))
            while (trace3.size > 160) { trace3.removeAt(0); trace2.removeAt(0) }
        }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 120.dp)) {
        item {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(selected = view3d, onClick = { view3d = true },
                        shape = SegmentedButtonDefaults.itemShape(0, 2)) { Text("3D") }
                    SegmentedButton(selected = !view3d, onClick = { view3d = false },
                        shape = SegmentedButtonDefaults.itemShape(1, 2)) { Text("2D side") }
                }
                Spacer(Modifier.padding(3.dp))
                if (view3d) Arm3DView(j, trace3) else GeometryView(j, trace2)
                Text(
                    if (view3d) "Two fingers: drag to rotate · pinch to zoom" else "Arm plane (X-Z)",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
                )
            }
        }
        item {
            SectionCard("Angle source") {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(selected = src == SRC_LIVE, onClick = { src = SRC_LIVE; playing = false },
                        shape = SegmentedButtonDefaults.itemShape(0, 3)) { Text("Arm") }
                    SegmentedButton(selected = src == SRC_MANUAL, onClick = { manual = j; src = SRC_MANUAL; playing = false },
                        shape = SegmentedButtonDefaults.itemShape(1, 3)) { Text("Manual") }
                    SegmentedButton(selected = src == SRC_ANIM, onClick = { src = SRC_ANIM; playing = true },
                        shape = SegmentedButtonDefaults.itemShape(2, 3)) { Text("Animate") }
                }
                when (src) {
                    SRC_MANUAL -> {
                        LabeledSlider("Base", manual.base, Kin.BASE_MIN, Kin.BASE_MAX, enabled = view3d) { manual = manual.copy(base = it) }
                        if (!view3d) Text("Base is disabled in the 2D side view (it only shows the arm plane).", fontSize = 14.sp, color = Q.Muted)
                        LabeledSlider("Shoulder", manual.shoulder, Kin.SHOULDER_MIN, Kin.SHOULDER_MAX) { manual = manual.copy(shoulder = it) }
                        LabeledSlider("Elbow", manual.elbow, Kin.ELBOW_MIN, Kin.ELBOW_MAX) { manual = manual.copy(elbow = it) }
                        LabeledSlider("Gripper", manual.gripper, Kin.GRIP_OPEN, Kin.GRIP_CLOSED) { manual = manual.copy(gripper = it) }
                    }
                    SRC_ANIM -> {
                        Text("View only: the animation does not move the real arm.", fontSize = 14.sp)
                        ANIM_CHOICES.forEachIndexed { i, sq ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = animIdx == i, onClick = { animIdx = i; trace3.clear(); trace2.clear() })
                                Text(sq.name, fontSize = 15.sp)
                            }
                        }
                        LabeledSlider("Speed", animSpeed, 0.25, 3.0, unit = "×", decimals = 2, step = 0.05) { animSpeed = it }
                    }
                    else -> Text("Follows the arm (or the demo) live.", fontSize = 14.sp)
                }
                Row {
                    if (src == SRC_ANIM) {
                        FilledTonalButton(onClick = { playing = !playing }, modifier = Modifier.weight(1f)) {
                            Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, null)
                            Spacer(Modifier.width(6.dp)); Text(if (playing) "Pause" else "Animate")
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                    OutlinedButton(onClick = { trace3.clear(); trace2.clear() }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.ClearAll, null); Spacer(Modifier.width(6.dp)); Text("Clear trace")
                    }
                }
            }
        }
        item {
            SectionCard("Parallelogram geometry") {
                val st = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono, fontSize = 14.sp)
                Legend(ColShoulder, "AB = 35 mm (shoulder) · DC ∥ AB · C-D-E = 115 mm ∥ AB")
                Legend(ColElbow, "AD = 80 mm (elbow) · BC ∥ AD")
                Legend(ColGrip, "EF = 33 mm (gripper, always horizontal)")
                Text("θAB = 108.87 − 0.5851·shoulder = ${f2(chain.thetaAB)}°", style = st)
                Text("θAD = 56.676 + 0.749·elbow   = ${f2(chain.thetaAD)}°", style = st)
                Text("θDAB = |θAD − θAB|            = ${f2(kotlin.math.abs(chain.thetaAD - chain.thetaAB))}°", style = st)
                Text("base = servo − 92            = ${f1(j.base - Kin.BASE_CENTER)}°", style = st)
                Text("Tip F:  X ${f1(f.px)}  Y ${f1(f.py)}  Z ${f1(f.pz)} mm",
                    style = st.copy(fontWeight = FontWeight.Bold))
                Text(
                    "The shoulder servo turns AB and the elbow servo turns AD. Because ABCD is a parallelogram, " +
                        "C = B + AD = D + AB, so the bar C-D-E always stays parallel to AB. Each servo " +
                        "controls one side on its own, and the tip F is the sum of the vectors. The base turns " +
                        "that whole plane around Z (Rz), which gives the third dimension.",
                    fontSize = 15.sp,
                )
            }
        }
        item {
            SectionCard("Position of each point (mm)") {
                val st = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono, fontSize = 14.sp)
                Row { listOf("Point", "X", "Y", "Z").forEachIndexed { i, hd -> Cell(hd, if (i == 0) 2f else 1f, st) } }
                for (i in 0 until 5) {
                    Row {
                        Cell(KinChain.NAMES[i], 2f, st)
                        Cell(f1(chain.w[i].px), 1f, st)
                        Cell(f1(chain.w[i].py), 1f, st)
                        Cell(f1(chain.w[i].pz), 1f, st)
                    }
                }
            }
        }
        if (Features.GEOMETRIA_MATRICES) item {
            ExpandHeader("Transformation matrices (FK)", showMats) { showMats = !showMats }
        }
        if (Features.GEOMETRIA_MATRICES && showMats) item {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                SegmentedButton(selected = cumulative, onClick = { cumulative = true },
                    shape = SegmentedButtonDefaults.itemShape(0, 2)) { Text("W = T0…Ti (world)", fontSize = 14.sp) }
                SegmentedButton(selected = !cumulative, onClick = { cumulative = false },
                    shape = SegmentedButtonDefaults.itemShape(1, 2)) { Text("Local Ti", fontSize = 14.sp) }
            }
        }
        if (!Features.GEOMETRIA_MATRICES) item { UnavailableCard("Transformation matrices") } else if (showMats) items(5) { i ->
            SectionCard(if (cumulative) "W$i  →  ${KinChain.NAMES[i]}" else KinChain.T_NAMES[i]) {
                MatrixGrid(mats[i])
            }
        }
    }
}

private fun f2(v: Double) = String.format(Locale.US, "%.2f", v)

@Composable
private fun Legend(c: Color, t: String) {
    Row {
        Spacer(Modifier.width(18.dp).padding(top = 7.dp, end = 4.dp).background(c).padding(vertical = 2.dp))
        Spacer(Modifier.width(6.dp))
        Text(t, fontSize = 14.sp)
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Cell(t: String, w: Float, st: androidx.compose.ui.text.TextStyle) {
    Text(t, style = st, modifier = Modifier.weight(w))
}

@Composable
fun MatrixGrid(m: Mat4) {
    val hl = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
    Column {
        for (r in 0 until 4) {
            Row {
                for (c in 0 until 4) {
                    Text(
                        String.format(Locale.US, if (c == 3) "%.2f" else "%.3f", m.m[r][c]),
                        fontFamily = Mono, fontSize = 15.sp, textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                            .then(if (c == 3 && r < 3) Modifier.background(hl) else Modifier)
                            .padding(vertical = 4.dp),
                    )
                }
            }
        }
    }
}
