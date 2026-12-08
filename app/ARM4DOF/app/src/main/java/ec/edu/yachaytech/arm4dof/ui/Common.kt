package ec.edu.yachaytech.arm4dof.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material3.Card
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ec.edu.yachaytech.arm4dof.core.ArmState
import ec.edu.yachaytech.arm4dof.core.ImuData
import java.util.Locale

fun f1(v: Double) = String.format(Locale.US, "%.1f", v)
fun f0(v: Double) = String.format(Locale.US, "%.0f", v)

val Mono = FontFamily.Monospace

/** Botón de PARO DE EMERGENCIA, visible en todas las pantallas. */
@Composable
fun EstopButton(latched: Boolean, connected: Boolean, onStop: () -> Unit, onRearm: () -> Unit) {
    if (latched) {
        ExtendedFloatingActionButton(
            onClick = { if (connected) onRearm() },
            containerColor = Color(0xFFFFA000),
            contentColor = Color.Black,
            icon = { Icon(Icons.Filled.LockOpen, null) },
            text = { Text("REARMAR", fontWeight = FontWeight.Bold) },
        )
    } else {
        FloatingActionButton(
            onClick = onStop,
            modifier = Modifier.size(88.dp),
            shape = CircleShape,
            containerColor = Color(0xFFD32F2F),
            contentColor = Color.White,
        ) {
            Text("STOP", fontWeight = FontWeight.Black, fontSize = 20.sp)
        }
    }
}

@Composable
fun StatusBar(s: ArmState, imu: ImuData) {
    val j = s.joints
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (s.estop) Color(0xFF8B1A1A) else MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "B${f1(j.base)}  H${f1(j.shoulder)}  C${f1(j.elbow)}  G${f1(j.gripper)}\n" +
                "X ${f1(s.x)} mm   Z ${f1(s.z)} mm",
            fontFamily = Mono, fontSize = 12.sp, modifier = Modifier.weight(1f),
        )
        if (s.estop) Flag("E-STOP", Color(0xFFFF5252))
        if (s.moving) Flag("MOVIENDO", Color(0xFF81D4FA))
        if (s.ikFail) Flag("IK RECHAZADA", Color(0xFFFFB74D))
        if (imu.shock) Flag("GOLPE", Color(0xFFFF5252))
    }
}

@Composable
private fun Flag(t: String, c: Color) {
    Text(
        t, color = Color.Black, fontSize = 10.sp,
        modifier = Modifier
            .padding(start = 4.dp)
            .background(c, RoundedCornerShape(4.dp))
            .padding(horizontal = 5.dp, vertical = 1.dp),
    )
}

/** Slider con etiqueta, límites y valor. */
@Composable
fun LabeledSlider(
    label: String,
    value: Double,
    min: Double,
    max: Double,
    unit: String = "°",
    decimals: Int = 0,
    onChangeEnd: (() -> Unit)? = null,
    onChange: (Double) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, modifier = Modifier.width(68.dp), fontSize = 14.sp)
        Slider(
            value = value.coerceIn(min, max).toFloat(),
            onValueChange = { onChange(it.toDouble()) },
            valueRange = min.toFloat()..max.toFloat(),
            onValueChangeFinished = onChangeEnd,
            modifier = Modifier.weight(1f),
        )
        Text(
            String.format(Locale.US, "%.${decimals}f", value.coerceIn(min, max)) + unit,
            modifier = Modifier.width(70.dp), textAlign = TextAlign.End,
            fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 13.sp,
        )
    }
}

@Composable
fun SectionCard(
    title: String,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                trailing?.invoke(this)
            }
            content()
        }
    }
}

val OutlineThin = BorderStroke(1.dp, Color.Gray)
