package ec.edu.yachaytech.arm4dof.ui

import ec.edu.yachaytech.arm4dof.Features
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddLocationAlt
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ec.edu.yachaytech.arm4dof.core.ArmViewModel
import ec.edu.yachaytech.arm4dof.core.BUILT_IN_SEQUENCES
import ec.edu.yachaytech.arm4dof.core.Playing
import ec.edu.yachaytech.arm4dof.core.Sequence

@Composable
fun SequencesScreen(vm: ArmViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val link by vm.link.collectAsStateWithLifecycle()
    val rec by vm.recording.collectAsStateWithLifecycle()
    val playing by vm.playing.collectAsStateWithLifecycle()
    val finished by vm.finished.collectAsStateWithLifecycle()
    val user by vm.userSequences.collectAsStateWithLifecycle()
    var loops by rememberSaveable { mutableIntStateOf(1) }
    var askName by remember { mutableStateOf(false) }
    val connected = link != null

    if (askName) {
        var name by remember { mutableStateOf("Sequence ${user.size + 1}") }
        AlertDialog(
            onDismissRequest = { askName = false },
            title = { Text("Save sequence") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    if (name.isNotBlank()) vm.finishRecording(name.trim())
                    askName = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { askName = false }) { Text("Cancel") } },
        )
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 120.dp)) {
        item {
            val p = playing
            val done = finished
            when {
                p != null -> AvatarTip(Pose.BUSCAR, "Running \"${p.name}\" (${p.index + 1}/${p.total}).")
                done != null -> AvatarTip(Pose.CELEBRAR, "I finished \"$done\"!")
                else -> AvatarTip(Pose.IDEA, "Pick a routine or record your own.")
            }
        }
        item {
            if (!Features.SECUENCIAS_GRABAR) UnavailableCard("Record motion") else SectionCard("Record motion") {
                val r = rec
                if (r == null) {
                    Text("Move the arm from Control (or with the phone in Move) and save each pose " +
                        "as a point. Then play it back.", fontSize = 14.sp)
                    Button(onClick = vm::startRecording, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.FiberManualRecord, null, tint = Q.Danger)
                        Spacer(Modifier.width(6.dp)); Text("New recording")
                    }
                } else {
                    Text("Recording: ${r.size} points", color = Q.Danger)
                    r.forEachIndexed { i, w ->
                        Text("${i + 1}. ${w.joints.label()}", fontFamily = Mono, fontSize = 14.sp)
                    }
                    Button(onClick = vm::addWaypoint, enabled = connected, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.AddLocationAlt, null); Spacer(Modifier.width(6.dp))
                        Text("Save current pose (${state.joints.label()})")
                    }
                    Row {
                        OutlinedButton(onClick = vm::cancelRecording, modifier = Modifier.weight(1f)) { Text("Discard") }
                        Spacer(Modifier.width(8.dp))
                        FilledTonalButton(onClick = { askName = true }, enabled = r.isNotEmpty(),
                            modifier = Modifier.weight(1f)) { Text("Finish") }
                    }
                }
            }
        }
        item {
            SectionCard("Playback", trailing = {
                if (playing != null) {
                    Button(onClick = vm::stopPlaying,
                        colors = ButtonDefaults.buttonColors(containerColor = Q.Danger)) {
                        Icon(Icons.Filled.Stop, null); Text("Stop")
                    }
                }
            }) {
                LabeledSlider("Repetitions", loops.toDouble(), 1.0, 10.0, unit = "×") { loops = it.roundToInt() }
            }
        }
        item { SeqList("Built-in", BUILT_IN_SEQUENCES, playing, connected, loops, vm) }
        item { SeqList("My sequences", user, playing, connected, loops, vm) }
    }
}

@Composable
private fun SeqList(title: String, list: List<Sequence>, playing: Playing?, connected: Boolean, loops: Int, vm: ArmViewModel) {
    SectionCard(title) {
        if (list.isEmpty()) Text("No recorded sequences yet.", fontSize = 14.sp)
        list.forEach { s ->
            val isPlaying = playing?.name == s.name
            ListItem(
                leadingContent = {
                    Icon(if (isPlaying) Icons.Filled.PlayCircle else Icons.Filled.Route, null,
                        tint = if (isPlaying) Q.Lime else Q.Muted)
                },
                headlineContent = { Text(s.name) },
                supportingContent = {
                    Text(if (isPlaying && playing != null) "Point ${playing.index + 1} of ${playing.total}"
                         else listOf(s.description, "${s.points.size} points" + (s.speed?.let { " · speed $it %" } ?: ""))
                             .filter { it.isNotEmpty() }.joinToString("\n"))
                },
                trailingContent = {
                    Row {
                        if (!s.builtIn) IconButton(onClick = { vm.deleteSequence(s) }, enabled = playing == null) {
                            Icon(Icons.Filled.Delete, "Delete")
                        }
                        FilledTonalIconButton(onClick = { vm.play(s, loops) }, enabled = connected && playing == null) {
                            Icon(Icons.Filled.PlayArrow, "Play")
                        }
                    }
                },
            )
        }
    }
}
