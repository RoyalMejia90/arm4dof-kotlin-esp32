package ec.edu.yachaytech.arm4dof.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.CardDefaults
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.pow
import kotlin.math.roundToInt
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
            containerColor = Q.Lime,
            contentColor = Color.Black,
            icon = { Icon(Icons.Filled.LockOpen, null) },
            text = { Text("RE-ARM", fontWeight = FontWeight.Bold, fontSize = 17.sp) },
        )
    } else {
        FloatingActionButton(
            onClick = onStop,
            modifier = Modifier.size(88.dp),
            shape = CircleShape,
            containerColor = Q.Danger,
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
            .background(if (s.estop) Q.DangerDark else MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "B${f1(j.base)}  H${f1(j.shoulder)}  C${f1(j.elbow)}  G${f1(j.gripper)}\n" +
                "X ${f1(s.x)} mm   Z ${f1(s.z)} mm",
            fontFamily = Mono, fontSize = 14.sp, modifier = Modifier.weight(1f),
        )
        if (s.estop) Flag("E-STOP", Q.Danger)
        if (s.moving) Flag("MOVING", Q.Teal)
        if (s.ikFail) Flag("IK REJECTED", Q.Lime)
        if (imu.shock) Flag("IMPACT", Q.Danger)
    }
}

@Composable
private fun Flag(t: String, c: Color) {
    Text(
        t, color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier
            .padding(start = 4.dp)
            .background(c, RoundedCornerShape(4.dp))
            .padding(horizontal = 5.dp, vertical = 1.dp),
    )
}

/**
 * Slider con etiqueta, valor y botones − / + que suben o bajan de a [step] (por defecto 1 unidad).
 * Mantén pulsado un botón para que repita y acelere.
 */
@Composable
fun LabeledSlider(
    label: String,
    value: Double,
    min: Double,
    max: Double,
    unit: String = "°",
    decimals: Int = 0,
    step: Double = 10.0.pow(-decimals),
    enabled: Boolean = true,
    onChangeEnd: (() -> Unit)? = null,
    onChange: (Double) -> Unit,
) {
    val cur by rememberUpdatedState(value.coerceIn(min, max))
    val change by rememberUpdatedState(onChange)
    val end by rememberUpdatedState(onChangeEnd)
    fun bump(dir: Int) {
        val snapped = (cur / step).roundToInt() + dir
        val nv = (snapped * step).coerceIn(min, max)
        if (nv != cur) change(nv)
    }
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
            Text(label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(
                String.format(Locale.US, "%.${decimals}f", value.coerceIn(min, max)) + unit,
                fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = Q.Lime,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            StepButton(Icons.Filled.Remove, "Decrease $label", enabled && cur > min, { bump(-1) }) { end?.invoke() }
            Slider(
                value = value.coerceIn(min, max).toFloat(),
                onValueChange = { onChange(it.toDouble()) },
                valueRange = min.toFloat()..max.toFloat(),
                onValueChangeFinished = onChangeEnd,
                enabled = enabled,
                modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
            )
            StepButton(Icons.Filled.Add, "Increase $label", enabled && cur < max, { bump(+1) }) { end?.invoke() }
        }
    }
}

/** Botón redondo que repite mientras se mantiene pulsado (400 ms de espera, luego cada vez más rápido). */
@Composable
fun StepButton(
    icon: ImageVector,
    description: String,
    enabled: Boolean,
    onStep: () -> Unit,
    onRelease: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val step by rememberUpdatedState(onStep)
    val release by rememberUpdatedState(onRelease)
    val tint = if (enabled) Q.Teal else Q.Muted
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(Q.SurfaceHigh)
            .border(1.5.dp, if (enabled) Q.Purple else Q.Muted.copy(alpha = 0.4f), CircleShape)
            .semantics { contentDescription = description }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures(onPress = {
                    val job = scope.launch {
                        step()
                        delay(400)
                        var d = 140L
                        while (true) { step(); delay(d); d = (d * 0.85).toLong().coerceAtLeast(35L) }
                    }
                    tryAwaitRelease()
                    job.cancel()
                    release()
                })
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(26.dp))
    }
}

@Composable
fun SectionCard(
    title: String,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        colors = CardDefaults.cardColors(containerColor = Q.Surface),
        border = BorderStroke(1.dp, Q.Purple),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                trailing?.invoke(this)
            }
            content()
        }
    }
}

val OutlineThin = BorderStroke(1.dp, Q.PurpleLight)

/** Tappable header that shows or hides a section (used for drop-down information). */
@Composable
fun ExpandHeader(title: String, expanded: Boolean, onToggle: () -> Unit) {
    Card(
        onClick = onToggle,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        colors = CardDefaults.cardColors(containerColor = Q.Surface),
        border = BorderStroke(1.dp, Q.Purple),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Icon(if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                if (expanded) "Hide" else "Show", tint = Q.Teal)
        }
    }
}
