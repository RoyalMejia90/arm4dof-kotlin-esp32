package ec.edu.yachaytech.arm4dof.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ec.edu.yachaytech.arm4dof.core.Joints
import ec.edu.yachaytech.arm4dof.core.Kin
import ec.edu.yachaytech.arm4dof.core.fkChain
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Punto 3D en mm, marco del mundo de kinematics.c: X adelante, Y izquierda, Z arriba, origen en el piso bajo la base. */
data class P3(val x: Double, val y: Double, val z: Double) {
    operator fun plus(o: P3) = P3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: P3) = P3(x - o.x, y - o.y, z - o.z)
}

/** Puntos A..F en 3D (incluye la rotación de la base Rz(servo − 92)). */
fun armPoints3D(j: Joints): List<P3> {
    val ch = fkChain(j.elbow, j.shoulder, j.base - Kin.BASE_CENTER)
    fun p(i: Int) = P3(ch.w[i].px, ch.w[i].py, ch.w[i].pz)
    val a = p(0); val d = p(1); val c = p(2); val e = p(3); val f = p(4)
    val b = a + (c - d)                          // B = A + (C − D): lado AB del paralelogramo
    return listOf(a, b, c, d, e, f)
}

/** Proyección en perspectiva con cámara orbitando el punto [target]. */
private class Camera(val yawDeg: Float, val pitchDeg: Float, val zoom: Float, val w: Float, val h: Float) {
    private val cy = cos(Math.toRadians(yawDeg.toDouble())); private val sy = sin(Math.toRadians(yawDeg.toDouble()))
    private val cp = cos(Math.toRadians(pitchDeg.toDouble())); private val sp = sin(Math.toRadians(pitchDeg.toDouble()))
    private val target = P3(45.0, 0.0, 65.0)
    private val scale = min(w, h) / 260.0 * zoom
    private val dist = 650.0

    /** Devuelve (pantalla, profundidad). Profundidad mayor = más lejos. */
    fun project(p: P3): Pair<Offset, Double> {
        val x = p.x - target.x; val y = p.y - target.y; val z = p.z - target.z
        // giro alrededor de Z (yaw)
        val xr = cy * x + sy * y          // right on screen
        val yr = sy * x - cy * y          // toward the camera (+) / away (−); this sign keeps left = +Y (not mirrored)
        // inclinación (pitch) alrededor del eje horizontal de pantalla
        val up = cp * z - sp * yr
        val depth = -cp * yr - sp * z
        val f = dist / (dist + depth)
        return Offset((w / 2 + xr * f * scale).toFloat(), (h / 2 - up * f * scale).toFloat()) to depth
    }

    fun s(p: P3) = project(p).first
}

private data class Seg(val a: P3, val b: P3, val color: Color, val width: Float)

/**
 * Vista 3D del brazo dibujada con proyección propia en Canvas.
 * Arrastra con un dedo para girar la cámara y pellizca para hacer zoom.
 */
@Composable
fun Arm3DView(joints: Joints, trace: List<P3>, modifier: Modifier = Modifier, height: Dp = 360.dp, initialYaw: Float = -35f) {
    var yaw by remember { mutableFloatStateOf(initialYaw) }
    var pitch by remember { mutableFloatStateOf(22f) }
    var zoom by remember { mutableFloatStateOf(1f) }
    val tm = rememberTextMeasurer()
    val cs = MaterialTheme.colorScheme
    val pts = armPoints3D(joints)

    Canvas(
        modifier
            .fillMaxWidth()
            .height(height)
            .background(cs.surfaceVariant.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
            // Two fingers rotate (drag) and zoom (pinch). One finger is not consumed, so the page still scrolls.
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val ev = awaitPointerEvent()
                        if (ev.changes.count { it.pressed } >= 2) {
                            val pan = ev.calculatePan(); val z = ev.calculateZoom()
                            yaw += pan.x * 0.4f
                            pitch = (pitch + pan.y * 0.3f).coerceIn(-5f, 85f)
                            zoom = (zoom * z).coerceIn(0.5f, 3f)
                            ev.changes.forEach { it.consume() }
                        }
                    } while (ev.changes.any { it.pressed })
                }
            }
    ) {
        val cam = Camera(yaw, pitch, zoom, size.width, size.height)

        // piso: rejilla de 20 mm
        val grid = Q.Purple.copy(alpha = 0.45f)
        var g = -80.0
        while (g <= 180.0) {
            drawLine(grid, cam.s(P3(g, -120.0, 0.0)), cam.s(P3(g, 120.0, 0.0)), 1f)
            g += 20.0
        }
        g = -120.0
        while (g <= 120.0) {
            drawLine(grid, cam.s(P3(-80.0, g, 0.0)), cam.s(P3(180.0, g, 0.0)), 1f)
            g += 20.0
        }

        // espacio de trabajo en el piso: sector entre X 40 y 149 mm, base 47°..137°
        val sector = Path()
        val n = 24
        fun polar(r: Double, servo: Double): P3 {
            val t = Math.toRadians(servo - Kin.BASE_CENTER)
            return P3(r * cos(t), r * sin(t), 0.0)
        }
        for (i in 0..n) {
            val s = Kin.BASE_MIN + (Kin.BASE_MAX - Kin.BASE_MIN) * i / n
            val q = cam.s(polar(Kin.X_MAX, s))
            if (i == 0) sector.moveTo(q.x, q.y) else sector.lineTo(q.x, q.y)
        }
        for (i in n downTo 0) {
            val s = Kin.BASE_MIN + (Kin.BASE_MAX - Kin.BASE_MIN) * i / n
            val q = cam.s(polar(Kin.X_MIN, s))
            sector.lineTo(q.x, q.y)
        }
        sector.close()
        drawPath(sector, cs.primary.copy(alpha = 0.12f))
        drawPath(sector, cs.primary.copy(alpha = 0.4f), style = Stroke(1.5f))

        // ejes del mundo
        val o = cam.s(P3(0.0, 0.0, 0.0))
        val axStyle = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold)
        for ((end, col, name) in listOf(
            Triple(P3(60.0, 0.0, 0.0), Q.Danger, "X"),
            Triple(P3(0.0, 60.0, 0.0), Q.Lime, "Y"),
            Triple(P3(0.0, 0.0, 60.0), Q.Teal, "Z"),
        )) {
            val e = cam.s(end)
            drawLine(col, o, e, 3f)
            drawText(tm, name, e + Offset(4f, -8f), axStyle.copy(color = col))
        }

        // sombra del brazo en el piso
        val shadow = Color.Black.copy(alpha = 0.35f)
        val (a, b, c, d, e, f) = pts.let { Six(it[0], it[1], it[2], it[3], it[4], it[5]) }
        fun flat(p: P3) = P3(p.x, p.y, 0.0)
        for ((p, q) in listOf(a to d, a to b, c to e, e to f)) drawLine(shadow, cam.s(flat(p)), cam.s(flat(q)), 6f, StrokeCap.Round)

        // columna de la base y disco giratorio
        drawLine(Q.Purple, cam.s(P3(a.x, a.y, 0.0)), cam.s(a), 16f)
        val disc = Path()
        for (i in 0..32) {
            val t = 2 * Math.PI * i / 32
            val q = cam.s(P3(28 * cos(t), 28 * sin(t), 4.0))
            if (i == 0) disc.moveTo(q.x, q.y) else disc.lineTo(q.x, q.y)
        }
        drawPath(disc, Q.Purple.copy(alpha = 0.7f))
        drawPath(disc, Q.PurpleLight, style = Stroke(2f))

        // traza de la punta F
        for (i in 1 until trace.size) {
            val al = i.toFloat() / trace.size
            drawLine(Q.Lime.copy(alpha = 0.15f + 0.6f * al), cam.s(trace[i - 1]), cam.s(trace[i]), 3f)
        }

        // paralelogramo ABCD sombreado (en el plano del brazo, que gira con la base)
        val para = Path().apply {
            val pa = cam.s(a); val pb = cam.s(b); val pc = cam.s(c); val pd = cam.s(d)
            moveTo(pa.x, pa.y); lineTo(pb.x, pb.y); lineTo(pc.x, pc.y); lineTo(pd.x, pd.y); close()
        }
        drawPath(para, Q.PurpleLight.copy(alpha = 0.22f))

        // barras ordenadas de lejos a cerca
        val segs = listOf(
            Seg(b, c, ColElbow.copy(alpha = 0.75f), 7f),
            Seg(c, e, ColShoulder, 11f),
            Seg(a, d, ColElbow, 11f),
            Seg(a, b, ColShoulder, 11f),
            Seg(e, f, ColGrip, 9f),
        ).sortedByDescending { (cam.project(it.a).second + cam.project(it.b).second) / 2 }
        for (sg in segs) drawLine(sg.color, cam.s(sg.a), cam.s(sg.b), sg.width * zoom.coerceIn(0.7f, 1.6f), StrokeCap.Round)

        // pinza de acrílico con servo (como la de la foto), gira con la base
        val open = ((Kin.GRIP_CLOSED - joints.gripper) / (Kin.GRIP_CLOSED - Kin.GRIP_OPEN)).coerceIn(0.0, 1.0)
        drawGripper(cam, f, Math.toRadians(joints.base - Kin.BASE_CENTER), open)

        // puntos con etiqueta
        val ptStyle = TextStyle(color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        listOf("A" to a, "B" to b, "C" to c, "D" to d, "E" to e).forEach { (name, p) ->
            val q = cam.s(p)
            drawCircle(Color.Black, 8f, q); drawCircle(Color.White, 5f, q)
            drawText(tm, name, q + Offset(9f, -24f), ptStyle)
        }
        val qf = cam.s(f)
        drawCircle(Q.Lime, 8f, qf)
        drawText(tm, "F", qf + Offset(9f, -26f), ptStyle)
    }
}

/**
 * Pinza: placa de acrílico, servo morado encima, dos engranes (pivotes) y dos mandíbulas de acrílico
 * transparente con punta de goma. Las mandíbulas giran hacia afuera según la apertura [open] (0 cerrada, 1 abierta).
 */
private fun DrawScope.drawGripper(cam: Camera, f: P3, baseRad: Double, open: Double) {
    val k = 0.65                                             // escala del dibujo (mm del modelo)
    val fwd = P3(cos(baseRad), sin(baseRad), 0.0)
    val side = P3(-sin(baseRad), cos(baseRad), 0.0)
    fun at(along: Double, lat: Double, h: Double) = P3(
        f.x + (fwd.x * along + side.x * lat) * k,
        f.y + (fwd.y * along + side.y * lat) * k,
        f.z + h * k,
    )
    fun poly(pts: List<P3>): Path = Path().apply {
        pts.forEachIndexed { i, p -> val q = cam.s(p); if (i == 0) moveTo(q.x, q.y) else lineTo(q.x, q.y) }
        close()
    }
    val acrylic = Color.White.copy(alpha = 0.16f)
    val edge = Q.Teal.copy(alpha = 0.9f)

    // placa base de acrílico
    val plate = listOf(at(-8.0, -15.0, 0.0), at(12.0, -15.0, 0.0), at(12.0, 15.0, 0.0), at(-8.0, 15.0, 0.0))
    drawPath(poly(plate), acrylic)
    drawPath(poly(plate), edge, style = Stroke(1.5f))

    // mandíbulas (se dibujan antes que el servo las de atrás, después las de adelante)
    val theta = Math.toRadians(4.0 + 26.0 * open)
    val profile = listOf(0.0 to -1.0, 0.0 to 4.0, 10.0 to 6.5, 20.0 to 6.5, 28.0 to 3.0, 33.0 to -3.0,
        31.0 to -5.5, 26.0 to -1.0, 14.0 to 1.0, 4.0 to 1.0)
    val tip = listOf(25.0 to 0.0, 28.5 to 2.5, 33.0 to -3.0, 31.0 to -5.5)
    class Jaw(val top: List<P3>, val bottom: List<P3>, val tipTop: List<P3>, val pivot: P3, val depth: Double)
    val jaws = listOf(-1.0, 1.0).map { sgn ->
        val ca = cos(theta); val sa = sin(theta)
        fun jp(u: Double, w: Double, h: Double): P3 {
            // dirección de la mandíbula girada hacia afuera, w hacia afuera
            val along = 12.0 + u * ca - w * sa
            val lat = sgn * (4.0 + u * sa + w * ca)
            return at(along, lat, h)
        }
        val top = profile.map { (u, w) -> jp(u, w, 5.0) }
        Jaw(top, profile.map { (u, w) -> jp(u, w, 1.0) }, tip.map { (u, w) -> jp(u, w, 5.2) }, jp(0.0, 1.5, 5.5),
            top.map { cam.project(it).second }.average())
    }.sortedByDescending { it.depth }

    fun drawJaw(j: Jaw) {
        drawPath(poly(j.bottom), acrylic)
        for (i in j.top.indices step 2) drawLine(edge.copy(alpha = 0.5f), cam.s(j.top[i]), cam.s(j.bottom[i]), 1.5f)
        drawPath(poly(j.top), acrylic)
        drawPath(poly(j.top), edge, style = Stroke(2f))
        drawPath(poly(j.tipTop), Q.Ink)
        drawPath(poly(j.tipTop), Q.PurpleLight, style = Stroke(1.5f))
        // engrane del pivote
        val c = cam.s(j.pivot)
        drawCircle(Q.Lime, 7f, c, style = Stroke(3f)); drawCircle(Q.Lime, 2.5f, c)
    }

    drawJaw(jaws[0])

    // servo: caja morada sobre la placa
    val x0 = -7.0; val x1 = 7.0; val y0 = -6.0; val y1 = 6.0; val h0 = 0.5; val h1 = 13.0
    val c = listOf(at(x0, y0, h0), at(x1, y0, h0), at(x1, y1, h0), at(x0, y1, h0),
        at(x0, y0, h1), at(x1, y0, h1), at(x1, y1, h1), at(x0, y1, h1))
    val faces = listOf(listOf(0, 1, 2, 3), listOf(4, 5, 6, 7), listOf(0, 1, 5, 4), listOf(1, 2, 6, 5),
        listOf(2, 3, 7, 6), listOf(3, 0, 4, 7))
    faces.sortedByDescending { fc -> fc.map { cam.project(c[it]).second }.average() }.forEachIndexed { i, fc ->
        val path = poly(fc.map { c[it] })
        drawPath(path, if (fc == faces[1]) Q.PurpleLight.copy(alpha = 0.9f) else Q.Purple)
        drawPath(path, Q.PurpleLight, style = Stroke(1.5f))
    }
    // eje del servo
    drawCircle(Q.Teal, 5f, cam.s(at(3.0, 0.0, h1 + 0.5)))

    drawJaw(jaws[1])
}

private data class Six(val a: P3, val b: P3, val c: P3, val d: P3, val e: P3, val f: P3)

/** Small live 3D view (smoothed), used to watch the arm and gripper move in Demo, Control and the tutorial. */
@Composable
fun LiveArm3D(joints: Joints, height: Dp = 260.dp, smoothMs: Int = 120, initialYaw: Float = -35f) {
    val b by androidx.compose.animation.core.animateFloatAsState(joints.base.toFloat(), androidx.compose.animation.core.tween(smoothMs), label = "b")
    val h by androidx.compose.animation.core.animateFloatAsState(joints.shoulder.toFloat(), androidx.compose.animation.core.tween(smoothMs), label = "h")
    val e by androidx.compose.animation.core.animateFloatAsState(joints.elbow.toFloat(), androidx.compose.animation.core.tween(smoothMs), label = "e")
    val g by androidx.compose.animation.core.animateFloatAsState(joints.gripper.toFloat(), androidx.compose.animation.core.tween(smoothMs), label = "g")
    Arm3DView(Joints(b.toDouble(), h.toDouble(), e.toDouble(), g.toDouble()), emptyList(), height = height, initialYaw = initialYaw)
}
