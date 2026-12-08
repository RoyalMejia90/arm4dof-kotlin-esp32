@file:OptIn(ExperimentalMaterial3Api::class)

package ec.edu.yachaytech.arm4dof.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ec.edu.yachaytech.arm4dof.core.ArmViewModel
import ec.edu.yachaytech.arm4dof.core.Joints
import ec.edu.yachaytech.arm4dof.core.Kin
import ec.edu.yachaytech.arm4dof.core.KinChain
import ec.edu.yachaytech.arm4dof.core.Mat4
import ec.edu.yachaytech.arm4dof.core.fkChain
import java.util.Locale

@Composable
fun MatricesScreen(vm: ArmViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    var live by rememberSaveable { mutableStateOf(true) }
    var cumulative by rememberSaveable { mutableStateOf(true) }
    var manual by remember { mutableStateOf(Joints.HOME) }

    val j = if (live) state.joints else manual
    val chain = fkChain(j.elbow, j.shoulder, j.base - Kin.BASE_CENTER)
    val f = chain.w[4]
    val mats = if (cumulative) chain.w else chain.t

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 120.dp)) {
        item {
            SectionCard("Fuente de ángulos") {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(selected = live, onClick = { live = true },
                        shape = SegmentedButtonDefaults.itemShape(0, 2)) { Text("Brazo (en vivo)") }
                    SegmentedButton(selected = !live, onClick = { manual = state.joints; live = false },
                        shape = SegmentedButtonDefaults.itemShape(1, 2)) { Text("Manual") }
                }
                if (!live) {
                    LabeledSlider("Base", manual.base, Kin.BASE_MIN, Kin.BASE_MAX) { manual = manual.copy(base = it) }
                    LabeledSlider("Hombro", manual.shoulder, Kin.SHOULDER_MIN, Kin.SHOULDER_MAX) { manual = manual.copy(shoulder = it) }
                    LabeledSlider("Codo", manual.elbow, Kin.ELBOW_MIN, Kin.ELBOW_MAX) { manual = manual.copy(elbow = it) }
                }
            }
        }
        item {
            SectionCard("Resultado FK") {
                val st = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono, fontSize = 12.sp)
                Text("θAB = 108.87 − 0.5851·hombro = ${String.format(Locale.US, "%.2f", chain.thetaAB)}°", style = st)
                Text("θAD = 56.676 + 0.749·codo   = ${String.format(Locale.US, "%.2f", chain.thetaAD)}°", style = st)
                Text("base rel. = ${f1(j.base - Kin.BASE_CENTER)}°", style = st)
                Text("Punta F:  X ${f1(f.px)}  Y ${f1(f.py)}  Z ${f1(f.pz)} mm",
                    style = st.copy(fontWeight = FontWeight.Bold))
                Row { listOf("Punto", "X", "Y", "Z").forEachIndexed { i, h -> Cell(h, if (i == 0) 2f else 1f, st) } }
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
        item {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                SegmentedButton(selected = cumulative, onClick = { cumulative = true },
                    shape = SegmentedButtonDefaults.itemShape(0, 2)) { Text("W = T0…Ti (mundo)", fontSize = 12.sp) }
                SegmentedButton(selected = !cumulative, onClick = { cumulative = false },
                    shape = SegmentedButtonDefaults.itemShape(1, 2)) { Text("Ti locales", fontSize = 12.sp) }
            }
        }
        items(5) { i ->
            SectionCard(if (cumulative) "W$i  →  ${KinChain.NAMES[i]}" else KinChain.T_NAMES[i]) {
                MatrixGrid(mats[i])
            }
        }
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
                    val v = m.m[r][c]
                    Text(
                        String.format(Locale.US, if (c == 3) "%.2f" else "%.3f", v),
                        fontFamily = Mono, fontSize = 13.sp, textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                            .then(if (c == 3 && r < 3) Modifier.background(hl) else Modifier)
                            .padding(vertical = 4.dp),
                    )
                }
            }
        }
    }
}
