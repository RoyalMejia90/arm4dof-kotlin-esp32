package ec.edu.yachaytech.arm4dof.ui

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
    val user by vm.userSequences.collectAsStateWithLifecycle()
    var loops by rememberSaveable { mutableIntStateOf(1) }
    var askName by remember { mutableStateOf(false) }
    val connected = link != null

    if (askName) {
        var name by remember { mutableStateOf("Secuencia ${user.size + 1}") }
        AlertDialog(
            onDismissRequest = { askName = false },
            title = { Text("Guardar secuencia") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    if (name.isNotBlank()) vm.finishRecording(name.trim())
                    askName = false
                }) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { askName = false }) { Text("Cancelar") } },
        )
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 120.dp)) {
        item {
            SectionCard("Grabar movimiento") {
                val r = rec
                if (r == null) {
                    Text("Mueve el brazo desde Control (o con el celular en Movimiento) y guarda cada pose " +
                        "como un punto. Luego reprodúcelo.", fontSize = 14.sp)
                    Button(onClick = vm::startRecording, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.FiberManualRecord, null, tint = Color.Red)
                        Spacer(Modifier.width(6.dp)); Text("Nueva grabación")
                    }
                } else {
                    Text("Grabando: ${r.size} puntos", color = Color(0xFFFF5252))
                    r.forEachIndexed { i, w ->
                        Text("${i + 1}. ${w.joints.label()}", fontFamily = Mono, fontSize = 12.sp)
                    }
                    Button(onClick = vm::addWaypoint, enabled = connected, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.AddLocationAlt, null); Spacer(Modifier.width(6.dp))
                        Text("Guardar pose actual (${state.joints.label()})")
                    }
                    Row {
                        OutlinedButton(onClick = vm::cancelRecording, modifier = Modifier.weight(1f)) { Text("Descartar") }
                        Spacer(Modifier.width(8.dp))
                        FilledTonalButton(onClick = { askName = true }, enabled = r.isNotEmpty(),
                            modifier = Modifier.weight(1f)) { Text("Terminar") }
                    }
                }
            }
        }
        item {
            SectionCard("Reproducción", trailing = {
                if (playing != null) {
                    Button(onClick = vm::stopPlaying,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD32F2F))) {
                        Icon(Icons.Filled.Stop, null); Text("Detener")
                    }
                }
            }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Repeticiones")
                    Slider(value = loops.toFloat(), onValueChange = { loops = it.toInt() },
                        valueRange = 1f..10f, steps = 8, modifier = Modifier.weight(1f))
                    Text("$loops×")
                }
            }
        }
        item { SeqList("Predefinidas", BUILT_IN_SEQUENCES, playing, connected, loops, vm) }
        item { SeqList("Mis secuencias", user, playing, connected, loops, vm) }
    }
}

@Composable
private fun SeqList(title: String, list: List<Sequence>, playing: Playing?, connected: Boolean, loops: Int, vm: ArmViewModel) {
    SectionCard(title) {
        if (list.isEmpty()) Text("Todavía no hay secuencias grabadas.", fontSize = 14.sp)
        list.forEach { s ->
            val isPlaying = playing?.name == s.name
            ListItem(
                leadingContent = {
                    Icon(if (isPlaying) Icons.Filled.PlayCircle else Icons.Filled.Route, null,
                        tint = if (isPlaying) Color(0xFF69F0AE) else Color.Gray)
                },
                headlineContent = { Text(s.name) },
                supportingContent = {
                    Text(if (isPlaying && playing != null) "Punto ${playing.index + 1} de ${playing.total}"
                         else "${s.points.size} puntos")
                },
                trailingContent = {
                    Row {
                        if (!s.builtIn) IconButton(onClick = { vm.deleteSequence(s) }, enabled = playing == null) {
                            Icon(Icons.Filled.Delete, "Borrar")
                        }
                        FilledTonalIconButton(onClick = { vm.play(s, loops) }, enabled = connected && playing == null) {
                            Icon(Icons.Filled.PlayArrow, "Reproducir")
                        }
                    }
                },
            )
        }
    }
}
