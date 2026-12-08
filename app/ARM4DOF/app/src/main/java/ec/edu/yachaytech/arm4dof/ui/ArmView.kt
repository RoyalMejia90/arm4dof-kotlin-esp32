package ec.edu.yachaytech.arm4dof.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ec.edu.yachaytech.arm4dof.core.Joints
import ec.edu.yachaytech.arm4dof.core.Kin
import ec.edu.yachaytech.arm4dof.core.KinPoint
import ec.edu.yachaytech.arm4dof.core.fkChain
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private const val X_LO = -60.0
private const val X_HI = 180.0
private const val Z_LO = -5.0
private const val Z_HI = 165.0

/** Mapeo mm <-> píxeles de la vista lateral. */
private class SideMap(val w: Float, val h: Float) {
    val s = min(w / (X_HI - X_LO), h / (Z_HI - Z_LO)).toFloat()
    val ox = (w - (X_HI - X_LO).toFloat() * s) / 2
    val oy = (h - (Z_HI - Z_LO).toFloat() * s) / 2
    fun map(x: Double, z: Double) = Offset(ox + ((x - X_LO) * s).toFloat(), h - oy - ((z - Z_LO) * s).toFloat())
    fun inv(p: Offset) = KinPoint((p.x - ox) / s + X_LO, (h - oy - p.y) / s + Z_LO)
}

/**
 * Vista lateral (plano X-Z) dibujada con la cadena FK + vista superior de la base.
 * Si [onTap] no es null, tocar la vista lateral elige un objetivo X/Z.
 */
@Composable
fun ArmView(
    joints: Joints,
    ghost: Joints? = null,
    target: KinPoint? = null,
    onTap: ((Double, Double) -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    val panel = cs.surfaceVariant.copy(alpha = 0.45f)
    Row(Modifier.fillMaxWidth().height(220.dp).padding(horizontal = 12.dp, vertical = 6.dp)) {
        Box(Modifier.weight(3f).fillMaxHeight().background(panel, RoundedCornerShape(12.dp))) {
            Canvas(
                Modifier
                    .fillMaxSize()
                    .then(
                        if (onTap != null) Modifier.pointerInput(Unit) {
                            detectTapGestures { p ->
                                val q = SideMap(size.width.toFloat(), size.height.toFloat()).inv(p)
                                onTap(q.x, q.z)
                            }
                        } else Modifier
                    )
            ) {
                val m = SideMap(size.width, size.height)
                // piso
                drawLine(Color.Gray, m.map(X_LO, 0.0), m.map(X_HI, 0.0), 3f)
                // espacio de trabajo medido
                val tl = m.map(Kin.X_MIN, Kin.Z_MAX)
                val br = m.map(Kin.X_MAX, Kin.Z_MIN)
                drawRect(cs.primary.copy(alpha = 0.10f), tl, Size(br.x - tl.x, br.y - tl.y))
                drawRect(cs.primary.copy(alpha = 0.5f), tl, Size(br.x - tl.x, br.y - tl.y), style = Stroke(2f))
                // columna de la base
                val a = fkChain(90.0, 90.0, 0.0).w[0]
                drawLine(Color.Gray, m.map(a.px, 0.0), m.map(a.px, a.pz), 16f)

                if (ghost != null) drawArm(m, ghost, cs.tertiary.copy(alpha = 0.5f), 6f)
                drawArm(m, joints, cs.primary, 10f)

                if (target != null) {
                    val p = m.map(target.x, target.z)
                    val c = Color(0xFFFFAB40)
                    drawCircle(c, 14f, p, style = Stroke(4f))
                    drawLine(c, p - Offset(22f, 0f), p + Offset(22f, 0f), 3f)
                    drawLine(c, p - Offset(0f, 22f), p + Offset(0f, 22f), 3f)
                }
            }
            Text("Vista lateral X-Z · área = espacio medido", fontSize = 10.sp,
                color = cs.onSurfaceVariant, modifier = Modifier.padding(6.dp))
        }
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f).fillMaxHeight().background(panel, RoundedCornerShape(12.dp))) {
            Canvas(Modifier.fillMaxSize()) {
                val c = Offset(size.width / 2, size.height * 0.72f)
                val r = min(size.width / 2 - 10f, size.height * 0.62f)
                fun ang(servo: Double) = (-90.0 - (servo - Kin.BASE_CENTER)).toFloat()
                drawArc(cs.primary.copy(alpha = 0.25f), ang(Kin.BASE_MAX), (Kin.BASE_MAX - Kin.BASE_MIN).toFloat(),
                    true, c - Offset(r, r), Size(2 * r, 2 * r))
                val rad = ang(joints.base) * PI / 180.0
                drawLine(cs.primary, c, c + Offset((cos(rad) * r).toFloat(), (sin(rad) * r).toFloat()), 10f, StrokeCap.Round)
                drawCircle(Color.White, 10f, c)
            }
            Text("Base ${f0(joints.base)}°", fontSize = 11.sp, color = cs.onSurfaceVariant,
                modifier = Modifier.align(Alignment.BottomCenter).padding(4.dp))
        }
    }
}

private fun DrawScope.drawArm(m: SideMap, j: Joints, color: Color, w: Float) {
    val c = fkChain(j.elbow, j.shoulder, 0.0)
    val a = c.w[0]; val d = c.w[1]; val cc = c.w[2]; val e = c.w[3]; val f = c.w[4]
    val pA = m.map(a.px, a.pz)
    val pB = m.map(a.px + (cc.px - d.px), a.pz + (cc.pz - d.pz))
    val pC = m.map(cc.px, cc.pz)
    val pD = m.map(d.px, d.pz)
    val pE = m.map(e.px, e.pz)
    val pF = m.map(f.px, f.pz)
    drawLine(color, pA, pB, w, StrokeCap.Round)            // AB (hombro)
    drawLine(color, pA, pD, w, StrokeCap.Round)            // AD (codo)
    drawLine(color.copy(alpha = color.alpha * 0.7f), pB, pC, w * 0.6f, StrokeCap.Round) // BC ∥ AD
    drawLine(color, pC, pE, w, StrokeCap.Round)            // C-D-E
    drawLine(color, pE, pF, w, StrokeCap.Round)            // EF (gripper)
    for (p in listOf(pA, pB, pC, pD, pE)) drawCircle(Color.White, w * 0.45f, p)
    drawCircle(Color(0xFFFFAB40), w * 0.8f, pF)
}
