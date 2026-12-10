package ec.edu.yachaytech.arm4dof.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ec.edu.yachaytech.arm4dof.core.Joints
import ec.edu.yachaytech.arm4dof.core.Kin
import ec.edu.yachaytech.arm4dof.core.KinPoint
import ec.edu.yachaytech.arm4dof.core.fkChain
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

// Ventana (mm) que contiene todos los puntos A..F en todo el rango seguro de servos.
private const val GX_LO = -78.0
private const val GX_HI = 162.0
private const val GZ_LO = -6.0
private const val GZ_HI = 182.0

val ColShoulder = Q.Teal   // AB y lo que es paralelo a AB (DC, C-D-E)
val ColElbow = Q.PurpleLight      // AD y su paralela BC
val ColGrip = Q.Lime

/** Puntos del mecanismo en el plano lateral (mm): A, B, C, D, E, F. */
data class ArmGeometry(
    val a: KinPoint, val b: KinPoint, val c: KinPoint, val d: KinPoint, val e: KinPoint, val f: KinPoint,
    val thetaAB: Double, val thetaAD: Double,
) {
    /** Ángulo interior del paralelogramo en A (entre AB y AD). */
    val thetaDAB get() = abs(thetaAD - thetaAB)

    companion object {
        fun of(j: Joints): ArmGeometry {
            val ch = fkChain(j.elbow, j.shoulder, 0.0)
            val a = ch.w[0]; val d = ch.w[1]; val c = ch.w[2]; val e = ch.w[3]; val f = ch.w[4]
            return ArmGeometry(
                KinPoint(a.px, a.pz),
                KinPoint(a.px + (c.px - d.px), a.pz + (c.pz - d.pz)),   // B = A + (C − D)
                KinPoint(c.px, c.pz), KinPoint(d.px, d.pz), KinPoint(e.px, e.pz), KinPoint(f.px, f.pz),
                ch.thetaAB, ch.thetaAD,
            )
        }
    }
}

private class GMap(val w: Float, val h: Float) {
    val s = min(w / (GX_HI - GX_LO), h / (GZ_HI - GZ_LO)).toFloat()
    val ox = (w - ((GX_HI - GX_LO) * s).toFloat()) / 2
    val oy = (h - ((GZ_HI - GZ_LO) * s).toFloat()) / 2
    fun p(x: Double, z: Double) = Offset(ox + ((x - GX_LO) * s).toFloat(), h - oy - ((z - GZ_LO) * s).toFloat())
    fun p(k: KinPoint) = p(k.x, k.z)
}

/**
 * Vista grande de la geometría: paralelogramo ABCD sombreado, puntos A–F con etiquetas,
 * longitudes, ángulos θAB y θAD, línea horizontal de la pinza y la traza de la punta F.
 */
@Composable
fun GeometryView(joints: Joints, trace: List<KinPoint>, modifier: Modifier = Modifier) {
    val tm = rememberTextMeasurer()
    val cs = MaterialTheme.colorScheme
    val g = ArmGeometry.of(joints)
    Canvas(
        modifier
            .fillMaxWidth()
            .height(340.dp)
            .background(cs.surfaceVariant.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
    ) {
        val m = GMap(size.width, size.height)
        val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
        val small = TextStyle(color = cs.onSurfaceVariant, fontSize = 13.sp)

        // piso y espacio de trabajo medido
        drawLine(Q.Muted, m.p(GX_LO, 0.0), m.p(GX_HI, 0.0), 3f)
        label(tm, "floor (Z = 0)", m.p(GX_HI, 0.0) + Offset(-70f, 4f), small)
        val tl = m.p(Kin.X_MIN, Kin.Z_MAX); val br = m.p(Kin.X_MAX, Kin.Z_MIN)
        drawRect(cs.primary.copy(alpha = 0.08f), tl, Size(br.x - tl.x, br.y - tl.y))
        drawRect(cs.primary.copy(alpha = 0.45f), tl, Size(br.x - tl.x, br.y - tl.y),
            style = Stroke(1.5f, pathEffect = dash))
        label(tm, "measured workspace", tl + Offset(4f, 2f), small)

        // columna de la base
        drawLine(Q.Muted, m.p(g.a.x, 0.0), m.p(g.a), 18f)

        // traza de la punta F
        for (i in 1 until trace.size) {
            val alpha = i.toFloat() / trace.size
            drawLine(Q.Lime.copy(alpha = 0.15f + 0.6f * alpha), m.p(trace[i - 1]), m.p(trace[i]), 3f)
        }

        val pA = m.p(g.a); val pB = m.p(g.b); val pC = m.p(g.c)
        val pD = m.p(g.d); val pE = m.p(g.e); val pF = m.p(g.f)

        // paralelogramo ABCD sombreado
        val para = Path().apply { moveTo(pA.x, pA.y); lineTo(pB.x, pB.y); lineTo(pC.x, pC.y); lineTo(pD.x, pD.y); close() }
        drawPath(para, Q.PurpleLight.copy(alpha = 0.28f))

        // referencias horizontales: en A (para medir θ) y en E-F (pinza siempre horizontal)
        drawLine(Q.Muted, pA, pA - Offset(70f, 0f), 2f, pathEffect = dash)
        drawLine(Q.Muted, pE - Offset(30f, 0f), pF + Offset(30f, 0f), 1.5f, pathEffect = dash)

        // barras
        drawLine(ColElbow.copy(alpha = 0.75f), pB, pC, 7f, StrokeCap.Round)   // BC ∥ AD
        drawLine(ColShoulder, pC, pE, 12f, StrokeCap.Round)                  // C-D-E (∥ AB)
        drawLine(ColElbow, pA, pD, 12f, StrokeCap.Round)                     // AD (codo)
        drawLine(ColShoulder, pA, pB, 12f, StrokeCap.Round)                  // AB (hombro)
        drawLine(ColGrip, pE, pF, 10f, StrokeCap.Round)                      // EF (pinza)
        drawJaws(pF, joints.gripper)

        // ángulos θAB y θAD medidos desde la horizontal hacia atrás (−X), como en kinematics.c
        val rAB = 34f; val rAD = 52f
        drawArc(ColShoulder, -180f, g.thetaAB.toFloat(), false, pA - Offset(rAB, rAB), Size(2 * rAB, 2 * rAB),
            style = Stroke(3f))
        drawArc(ColElbow, -180f, g.thetaAD.toFloat(), false, pA - Offset(rAD, rAD), Size(2 * rAD, 2 * rAD),
            style = Stroke(3f))

        // longitudes a mitad de cada barra
        val lenStyle = TextStyle(color = Color.White, fontSize = 13.sp)
        mid(tm, "35", pA, pB, lenStyle)
        mid(tm, "80", pA, pD, lenStyle)
        mid(tm, "80", pB, pC, lenStyle)
        mid(tm, "35", pD, pC, lenStyle)
        mid(tm, "80", pD, pE, lenStyle)
        mid(tm, "33", pE, pF, lenStyle)

        // puntos
        val ptStyle = TextStyle(color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        for ((name, p) in listOf("A" to pA, "B" to pB, "C" to pC, "D" to pD, "E" to pE)) {
            drawCircle(Color.Black, 9f, p)
            drawCircle(Color.White, 6f, p)
            label(tm, name, p + Offset(10f, -26f), ptStyle)
        }
        drawCircle(Q.Lime, 9f, pF)
        label(tm, "F", pF + Offset(10f, -28f), ptStyle)
    }
}

private fun DrawScope.label(tm: TextMeasurer, t: String, at: Offset, st: TextStyle) {
    drawText(tm, t, at, st)
}

private fun DrawScope.mid(tm: TextMeasurer, t: String, p: Offset, q: Offset, st: TextStyle) {
    val c = Offset((p.x + q.x) / 2, (p.y + q.y) / 2)
    // desplazar perpendicular a la barra para no tapar la línea
    val dx = q.x - p.x; val dy = q.y - p.y
    val len = hypot(dx, dy).coerceAtLeast(1f)
    val n = Offset(-dy / len, dx / len) * 14f
    val r = tm.measure(t, st)
    val tl = c + n - Offset(r.size.width / 2f, r.size.height / 2f)
    drawRect(Color.Black.copy(alpha = 0.55f), tl - Offset(2f, 0f), Size(r.size.width + 4f, r.size.height.toFloat()))
    drawText(r, topLeft = tl)
}

/** Mandíbulas de la pinza: abiertas en 88°, cerradas en 106°. */
private fun DrawScope.drawJaws(f: Offset, gripper: Double) {
    val open = ((Kin.GRIP_CLOSED - gripper) / (Kin.GRIP_CLOSED - Kin.GRIP_OPEN)).coerceIn(0.0, 1.0).toFloat()
    val gap = 4f + 12f * open
    drawLine(ColGrip, f + Offset(0f, -gap), f + Offset(22f, -gap), 6f, StrokeCap.Round)
    drawLine(ColGrip, f + Offset(0f, gap), f + Offset(22f, gap), 6f, StrokeCap.Round)
}
