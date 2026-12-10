// Visión con OpenCV (todo en el celular, sin internet).
// 1) Detecta la hoja A4 como las apps de escaneo: umbral de brillo -> contorno más grande ->
//    envolvente convexa -> cuadrilátero -> refinamiento subpíxel de esquinas.
// 2) Rectifica la hoja a 297 x 210 mm con una homografía (getPerspectiveTransform + warpPerspective).
// 3) Detecta objetos que contrastan con la hoja (oscuros o de color), ignorando la cuadrícula.
package ec.edu.yachaytech.arm4dof.vision

import android.graphics.Bitmap
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfInt
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Size
import org.opencv.core.TermCriteria
import org.opencv.imgproc.Imgproc
import kotlin.math.hypot
import kotlin.math.max

/** Punto en píxeles de la imagen original. */
data class Pt(val x: Float, val y: Float)

/** Objeto detectado sobre la hoja, en mm (u: izquierda→derecha, v: arriba→abajo de la hoja rectificada). */
data class Blob(val u: Double, val v: Double, val areaMm2: Double, val wMm: Double, val hMm: Double)

/** Gripper found in the photo: tip (mm on the sheet) and the finger blobs. */
data class GripperHit(val tipU: Double, val tipV: Double, val fingers: List<Blob>, val twoFingers: Boolean)

/** Paper size in landscape (w = long side), mm. */
data class Paper(val name: String, val wMm: Double, val hMm: Double) {
    val label get() = "$name ${fmt(wMm)}×${fmt(hMm)}"
    private fun fmt(v: Double) = if (v % 1.0 == 0.0) "%.0f".format(v) else "%.1f".format(v)
}

object SheetVision {
    /** 5 common sheet sizes. */
    val PAPERS = listOf(
        Paper("A4", 297.0, 210.0),
        Paper("Letter", 279.4, 215.9),
        Paper("Legal", 355.6, 215.9),
        Paper("A5", 210.0, 148.0),
        Paper("A3", 420.0, 297.0),
    )
    @Volatile var paper: Paper = PAPERS[0]
    val SHEET_W_MM: Double get() = paper.wMm
    val SHEET_H_MM: Double get() = paper.hMm
    const val PX_PER_MM = 3.0

    @Volatile private var ready = false

    fun init(): Boolean {
        if (!ready) ready = OpenCVLoader.initLocal()
        return ready
    }

    /** Devuelve las 4 esquinas (sup-izq, sup-der, inf-der, inf-izq) en píxeles, o null si no encuentra la hoja. */
    fun detectSheet(bmp: Bitmap): List<Pt>? {
        check(init()) { "OpenCV could not be loaded" }
        val rgba = Mat(); Utils.bitmapToMat(bmp, rgba)
        val grayFull = Mat(); Imgproc.cvtColor(rgba, grayFull, Imgproc.COLOR_RGBA2GRAY)
        val k = 1000.0 / max(bmp.width, bmp.height)
        val small = Mat(); Imgproc.resize(grayFull, small, Size(bmp.width * k, bmp.height * k), 0.0, 0.0, Imgproc.INTER_AREA)
        Imgproc.GaussianBlur(small, small, Size(5.0, 5.0), 0.0)
        val th = Mat()
        Imgproc.threshold(small, th, 0.0, 255.0, Imgproc.THRESH_BINARY + Imgproc.THRESH_OTSU)
        Imgproc.morphologyEx(th, th, Imgproc.MORPH_CLOSE, Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(9.0, 9.0)))

        val contours = ArrayList<MatOfPoint>()
        Imgproc.findContours(th, contours, Mat(), Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)
        val biggest = contours.maxByOrNull { Imgproc.contourArea(it) } ?: return null
        if (Imgproc.contourArea(biggest) < 0.08 * small.rows() * small.cols()) return null

        // envolvente convexa: tolera que la garra o un objeto tape parte del borde
        val hullIdx = MatOfInt(); Imgproc.convexHull(biggest, hullIdx)
        val pts = biggest.toArray(); val hull = MatOfPoint2f(*hullIdx.toArray().map { pts[it] }.toTypedArray())
        val peri = Imgproc.arcLength(hull, true)
        var quad: Array<Point>? = null
        var eps = 0.01
        while (eps <= 0.08 && quad == null) {
            val ap = MatOfPoint2f(); Imgproc.approxPolyDP(hull, ap, eps * peri, true)
            if (ap.total() == 4L) quad = ap.toArray()
            eps += 0.005
        }
        if (quad == null) {                                 // respaldo: rectángulo de área mínima
            val box = Imgproc.minAreaRect(hull); quad = arrayOfNulls<Point>(4).let { a -> box.points(a); a.requireNoNulls() }
        }
        val full = quad!!.map { Point(it.x / k, it.y / k) }
        val ordered = order(full)

        // refinamiento subpíxel sobre la imagen completa
        val corners = MatOfPoint2f(*ordered.toTypedArray())
        try {
            Imgproc.cornerSubPix(grayFull, corners, Size(5.0, 5.0), Size(-1.0, -1.0),
                TermCriteria(TermCriteria.EPS + TermCriteria.MAX_ITER, 30, 0.01))
        } catch (_: Exception) {}
        val res = corners.toArray().map { Pt(it.x.toFloat(), it.y.toFloat()) }
        listOf(rgba, grayFull, small, th).forEach { it.release() }
        return res
    }

    /** Ordena como sup-izq, sup-der, inf-der, inf-izq. */
    private fun order(p: List<Point>): List<Point> {
        val tl = p.minByOrNull { it.x + it.y }!!
        val br = p.maxByOrNull { it.x + it.y }!!
        val tr = p.minByOrNull { it.y - it.x }!!
        val bl = p.maxByOrNull { it.y - it.x }!!
        return listOf(tl, tr, br, bl)
    }

    /** Rota el orden de las esquinas 90° (para que el borde de la base quede arriba). */
    fun rotate(c: List<Pt>): List<Pt> = listOf(c[3], c[0], c[1], c[2])

    /** Si la hoja sale vertical en la foto, rota para que el lado largo (297 mm) quede horizontal. */
    fun landscape(c: List<Pt>): List<Pt> {
        fun d(a: Pt, b: Pt) = hypot((a.x - b.x).toDouble(), (a.y - b.y).toDouble())
        val horiz = d(c[0], c[1]) + d(c[3], c[2])
        val vert = d(c[0], c[3]) + d(c[1], c[2])
        return if (horiz >= vert) c else rotate(c)
    }

    /** Hoja rectificada (vista desde arriba) de 297 x 210 mm a [PX_PER_MM] px/mm. */
    fun rectify(bmp: Bitmap, c: List<Pt>): Bitmap {
        check(init()) { "OpenCV could not be loaded" }
        val w = SHEET_W_MM * PX_PER_MM; val h = SHEET_H_MM * PX_PER_MM
        val src = MatOfPoint2f(*c.map { Point(it.x.toDouble(), it.y.toDouble()) }.toTypedArray())
        val dst = MatOfPoint2f(Point(0.0, 0.0), Point(w, 0.0), Point(w, h), Point(0.0, h))
        val m = Imgproc.getPerspectiveTransform(src, dst)
        val rgba = Mat(); Utils.bitmapToMat(bmp, rgba)
        val out = Mat()
        Imgproc.warpPerspective(rgba, out, m, Size(w, h), Imgproc.INTER_LINEAR)
        val res = Bitmap.createBitmap(w.toInt(), h.toInt(), Bitmap.Config.ARGB_8888)
        Utils.matToBitmap(out, res)
        listOf(rgba, out, m).forEach { it.release() }
        return res
    }

    /**
     * Objetos que contrastan con la hoja. Usa cierre morfológico (borra las líneas finas y oscuras de la
     * cuadrícula) y apertura sobre la saturación (borra las líneas finas de color). Descarta lo que toca
     * el margen de [marginMm] (bordes, la base del brazo, la mesa).
     */
    fun detectObjects(rect: Bitmap, darkDelta: Double = 45.0, satMin: Double = 70.0, marginMm: Double = 5.0): List<Blob> {
        check(init()) { "OpenCV could not be loaded" }
        val px = PX_PER_MM
        val rgba = Mat(); Utils.bitmapToMat(rect, rgba)
        val rgb = Mat(); Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)
        val gray = Mat(); Imgproc.cvtColor(rgb, gray, Imgproc.COLOR_RGB2GRAY)
        val hsv = Mat(); Imgproc.cvtColor(rgb, hsv, Imgproc.COLOR_RGB2HSV)
        val ks = ((4 * px).toInt()) or 1
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(ks.toDouble(), ks.toDouble()))

        val closed = Mat(); Imgproc.morphologyEx(gray, closed, Imgproc.MORPH_CLOSE, kernel)
        val paper = median(closed)
        val dark = Mat(); Imgproc.threshold(closed, dark, paper - darkDelta, 255.0, Imgproc.THRESH_BINARY_INV)

        val ch = ArrayList<Mat>(); Core.split(hsv, ch)
        val sat = Mat(); Imgproc.morphologyEx(ch[1], sat, Imgproc.MORPH_OPEN, kernel)
        val colored = Mat(); Imgproc.threshold(sat, colored, satMin, 255.0, Imgproc.THRESH_BINARY)

        val mask = Mat(); Core.bitwise_or(dark, colored, mask)
        Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_OPEN,
            Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(5.0, 5.0)))

        val contours = ArrayList<MatOfPoint>()
        Imgproc.findContours(mask, contours, Mat(), Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)
        val m = marginMm * px
        val out = contours.mapNotNull { c ->
            val area = Imgproc.contourArea(c) / (px * px)
            if (area < 25.0) return@mapNotNull null
            val r = Imgproc.boundingRect(c)
            if (r.x <= m || r.y <= m || r.x + r.width >= mask.cols() - m || r.y + r.height >= mask.rows() - m)
                return@mapNotNull null
            val mo = Imgproc.moments(c)
            if (mo.m00 <= 0) return@mapNotNull null
            Blob(mo.m10 / mo.m00 / px, mo.m01 / mo.m00 / px, area, r.width / px, r.height / px)
        }.sortedByDescending { it.areaMm2 }
        listOf(rgba, rgb, gray, hsv, closed, dark, sat, colored, mask).forEach { it.release() }
        ch.forEach { it.release() }
        return out
    }

    /**
     * Finds the gripper in the top view: two dark, elongated fingers (V shape) of similar size, close to each
     * other. The tip is the midpoint of the two finger ends farthest from the base edge (largest v).
     * Classic vision (threshold + shape), no trained model: it works offline and needs no training data.
     */
    fun detectGripper(rect: Bitmap, darkDelta: Double = 60.0): GripperHit? {
        check(init()) { "OpenCV could not be loaded" }
        val px = PX_PER_MM
        val rgba = Mat(); Utils.bitmapToMat(rect, rgba)
        val gray = Mat(); Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
        val ks = ((4 * px).toInt()) or 1
        val closed = Mat()
        Imgproc.morphologyEx(gray, closed, Imgproc.MORPH_CLOSE,
            Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(ks.toDouble(), ks.toDouble())))
        val paper = median(closed)
        val dark = Mat(); Imgproc.threshold(closed, dark, paper - darkDelta, 255.0, Imgproc.THRESH_BINARY_INV)
        Imgproc.morphologyEx(dark, dark, Imgproc.MORPH_OPEN, Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(5.0, 5.0)))
        val contours = ArrayList<MatOfPoint>()
        Imgproc.findContours(dark, contours, Mat(), Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)
        val m = 3 * px
        class Finger(val blob: Blob, val endU: Double, val endV: Double)
        val fingers = contours.mapNotNull { c ->
            val area = Imgproc.contourArea(c) / (px * px)
            if (area < 60 || area > 1500) return@mapNotNull null
            val r = Imgproc.boundingRect(c)
            if (r.y <= m || r.x <= m || r.x + r.width >= dark.cols() - m || r.y + r.height >= dark.rows() - m) return@mapNotNull null
            val rr = Imgproc.minAreaRect(MatOfPoint2f(*c.toArray()))
            val elong = max(rr.size.width, rr.size.height) / max(1.0, minOf(rr.size.width, rr.size.height))
            if (elong < 1.7) return@mapNotNull null
            val mo = Imgproc.moments(c)
            if (mo.m00 <= 0) return@mapNotNull null
            val end = c.toArray().maxByOrNull { it.y } ?: return@mapNotNull null
            Finger(Blob(mo.m10 / mo.m00 / px, mo.m01 / mo.m00 / px, area, r.width / px, r.height / px), end.x / px, end.y / px)
        }.sortedByDescending { it.blob.areaMm2 }.take(6)
        listOf(rgba, gray, closed, dark).forEach { it.release() }
        if (fingers.isEmpty()) return null
        var best: Pair<Finger, Finger>? = null; var bestScore = Double.MAX_VALUE
        for (i in fingers.indices) for (j in i + 1 until fingers.size) {
            val a = fingers[i]; val b = fingers[j]
            val d = hypot(a.blob.u - b.blob.u, a.blob.v - b.blob.v)
            if (d < 10 || d > 70 || kotlin.math.abs(a.endV - b.endV) > 25) continue
            val score = kotlin.math.abs(a.blob.areaMm2 - b.blob.areaMm2) / max(a.blob.areaMm2, b.blob.areaMm2) + d / 100
            if (score < bestScore) { bestScore = score; best = a to b }
        }
        val pair = best
        return if (pair != null) GripperHit((pair.first.endU + pair.second.endU) / 2, (pair.first.endV + pair.second.endV) / 2,
            listOf(pair.first.blob, pair.second.blob), twoFingers = true)
        else fingers.first().let { GripperHit(it.endU, it.endV, listOf(it.blob), twoFingers = false) }
    }

    private fun median(m: Mat): Double {
        val small = Mat(); Imgproc.resize(m, small, Size(m.cols() / 4.0, m.rows() / 4.0))
        val arr = ByteArray((small.total() * small.channels()).toInt())
        small.get(0, 0, arr); small.release()
        val v = arr.map { it.toInt() and 0xFF }.sorted()
        return v[v.size / 2].toDouble()
    }

    @Suppress("unused") private val keepCvType = CvType.CV_8U
}
