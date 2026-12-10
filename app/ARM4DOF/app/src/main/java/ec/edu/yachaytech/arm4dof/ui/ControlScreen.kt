@file:OptIn(ExperimentalMaterial3Api::class)

package ec.edu.yachaytech.arm4dof.ui

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import ec.edu.yachaytech.arm4dof.Features
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ec.edu.yachaytech.arm4dof.core.ArmViewModel
import ec.edu.yachaytech.arm4dof.core.Joints
import ec.edu.yachaytech.arm4dof.core.Kin
import ec.edu.yachaytech.arm4dof.core.KinPoint
import ec.edu.yachaytech.arm4dof.core.clampD
import ec.edu.yachaytech.arm4dof.core.fk
import ec.edu.yachaytech.arm4dof.core.ik
import kotlin.math.roundToInt

@Composable
fun ControlScreen(vm: ArmViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val link by vm.link.collectAsStateWithLifecycle()
    val speed by vm.speed.collectAsStateWithLifecycle()
    val connected = link != null

    var ikMode by rememberSaveable { mutableStateOf(false) }
    var live by rememberSaveable { mutableStateOf(true) }
    var j by remember { mutableStateOf(Joints.HOME) }
    var x by rememberSaveable { mutableDoubleStateOf(Kin.HOME_X) }
    var z by rememberSaveable { mutableDoubleStateOf(Kin.HOME_Z) }
    var base by rememberSaveable { mutableDoubleStateOf(Kin.BASE_CENTER) }
    var grip by rememberSaveable { mutableDoubleStateOf(Kin.GRIP_OPEN) }
    var liveXZ by rememberSaveable { mutableStateOf(false) }
    var show3d by rememberSaveable { mutableStateOf(true) }

    val preview by remember {
        derivedStateOf { ik(KinPoint(x, z), state.joints.elbow, state.joints.shoulder) }
    }

    // "Move live" in X/Z mode: send the target ~80 ms after the last change, only if it is reachable.
    LaunchedEffect(x, z, base, grip, liveXZ, ikMode) {
        if (!liveXZ || !ikMode || !connected) return@LaunchedEffect
        delay(80)
        if (preview.ok) vm.moveXZ(x, z, base, grip)
    }

    fun setJ(n: Joints) {
        j = n.clamped()
        if (live && connected) vm.moveJointsThrottled(j)
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 120.dp)) {
        item {
            ArmView(
                joints = state.joints,
                ghost = if (ikMode) Joints(base, preview.shoulder, preview.elbow, grip) else j,
                target = if (ikMode) KinPoint(x, z) else null,
                onTap = if (ikMode) ({ tx: Double, tz: Double ->
                    x = clampD(tx, Kin.X_MIN, Kin.X_MAX).roundToInt().toDouble()
                    z = clampD(tz, Kin.Z_MIN, Kin.Z_MAX).roundToInt().toDouble()
                }) else null,
            )
        }
        item { ExpandHeader("3D gripper view", show3d) { show3d = !show3d } }
        if (show3d) item {
            Column(Modifier.padding(horizontal = 12.dp)) {
                LiveArm3D(state.joints, 240.dp)
                Text("Use two fingers to rotate or zoom; one finger scrolls the page.", fontSize = 13.sp, color = Q.Muted)
            }
        }
        item {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                SegmentedButton(selected = !ikMode, onClick = { ikMode = false },
                    shape = SegmentedButtonDefaults.itemShape(0, 2)) { Text("Joints") }
                SegmentedButton(selected = ikMode, onClick = { ikMode = true },
                    shape = SegmentedButtonDefaults.itemShape(1, 2)) { Text("X/Z position") }
            }
        }
        if (!ikMode) item {
            SectionCard("Servo angles", trailing = {
                Text("Live", fontSize = 15.sp)
                Spacer(Modifier.width(6.dp))
                Switch(checked = live, onCheckedChange = { live = it })
            }) {
                LabeledSlider("Base", j.base, Kin.BASE_MIN, Kin.BASE_MAX) { setJ(j.copy(base = it)) }
                LabeledSlider("Shoulder", j.shoulder, Kin.SHOULDER_MIN, Kin.SHOULDER_MAX) { setJ(j.copy(shoulder = it)) }
                LabeledSlider("Elbow", j.elbow, Kin.ELBOW_MIN, Kin.ELBOW_MAX) { setJ(j.copy(elbow = it)) }
                LabeledSlider("Gripper", j.gripper, Kin.GRIP_OPEN, Kin.GRIP_CLOSED) { setJ(j.copy(gripper = it)) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { setJ(j.copy(gripper = Kin.GRIP_OPEN)) }) { Text("Open") }
                    TextButton(onClick = { setJ(j.copy(gripper = Kin.GRIP_CLOSED)) }) { Text("Close") }
                    val f = fk(j.elbow, j.shoulder)
                    Text("FK: X ${f1(f.x)}  Z ${f1(f.z)} mm", fontFamily = Mono, fontSize = 14.sp,
                        textAlign = TextAlign.End, modifier = Modifier.weight(1f))
                }
                if (!live) {
                    Button(onClick = { vm.moveJoints(j) }, enabled = connected, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.AutoMirrored.Filled.Send, null); Spacer(Modifier.width(6.dp)); Text("Send")
                    }
                }
            }
        }
        if (ikMode) item {
            if (!Features.CONTROL_IK) UnavailableCard("Inverse kinematics") else SectionCard("Inverse kinematics") {
                Text("Tap the side view or use the sliders.", fontSize = 14.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Move live", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text("The arm follows the sliders while you move them.", fontSize = 14.sp, color = Q.Muted)
                    }
                    Switch(checked = liveXZ, onCheckedChange = { liveXZ = it }, enabled = connected)
                }
                LabeledSlider("X (reach)", x, Kin.X_MIN, Kin.X_MAX, unit = " mm") { x = it.roundToInt().toDouble() }
                LabeledSlider("Z (height)", z, Kin.Z_MIN, Kin.Z_MAX, unit = " mm") { z = it.roundToInt().toDouble() }
                LabeledSlider("Base", base, Kin.BASE_MIN, Kin.BASE_MAX) { base = it }
                LabeledSlider("Gripper", grip, Kin.GRIP_OPEN, Kin.GRIP_CLOSED) { grip = it }
                val ok = preview.ok
                if (!ok) AvatarTip(Pose.DUDA, "That point is out of my reach.", size = 64.dp)
                Text(
                    (if (ok) "✔ Reachable" else "✖ Out of reach") +
                        "  (error ${f1(preview.errorMm)} mm, limit 8 mm)\n" +
                        "IK → shoulder ${f1(preview.shoulder)}°, elbow ${f1(preview.elbow)}°",
                    fontFamily = Mono, fontSize = 14.sp,
                    modifier = Modifier.fillMaxWidth()
                        .background((if (ok) Q.Teal else Q.Danger).copy(alpha = 0.2f),
                            RoundedCornerShape(8.dp))
                        .padding(8.dp),
                )
                Button(onClick = { vm.moveXZ(x, z, base, grip) }, enabled = connected && ok,
                    modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.AutoMirrored.Filled.Send, null); Spacer(Modifier.width(6.dp))
                    Text("Go to X=${f0(x)}  Z=${f0(z)}")
                }
            }
        }
        item {
            SectionCard("Motion") {
                LabeledSlider("Speed", speed.toDouble(), 1.0, 100.0, unit = "%",
                    onChangeEnd = vm::sendSpeed) { vm.setSpeedLocal(it.roundToInt()) }
                Row {
                    FilledTonalButton(onClick = vm::home, enabled = connected, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.Home, null); Spacer(Modifier.width(6.dp)); Text("HOME")
                    }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(onClick = {
                        j = state.joints
                        x = clampD(state.x, Kin.X_MIN, Kin.X_MAX).roundToInt().toDouble()
                        z = clampD(state.z, Kin.Z_MIN, Kin.Z_MAX).roundToInt().toDouble()
                        base = state.joints.base
                        grip = state.joints.gripper
                    }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.Sync, null); Spacer(Modifier.width(6.dp)); Text("Copy pose")
                    }
                }
            }
        }
    }
}
