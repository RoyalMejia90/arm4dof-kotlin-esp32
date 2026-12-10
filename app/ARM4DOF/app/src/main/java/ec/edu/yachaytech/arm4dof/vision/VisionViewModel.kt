package ec.edu.yachaytech.arm4dof.vision

import ec.edu.yachaytech.arm4dof.core.fk
import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import ec.edu.yachaytech.arm4dof.core.Joints
import ec.edu.yachaytech.arm4dof.core.Kin
import ec.edu.yachaytech.arm4dof.core.PickPlace
import ec.edu.yachaytech.arm4dof.core.Sequence
import ec.edu.yachaytech.arm4dof.core.Waypoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

enum class TapMode { OBJECT, DEST, CALIB }

/** Estado de la pestaña Visión (sobrevive al cambiar de pestaña). */
class VisionViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("vision", Context.MODE_PRIVATE)

    var photo by mutableStateOf<Bitmap?>(null); private set
    var corners by mutableStateOf<List<Pt>?>(null)
    var rect by mutableStateOf<Bitmap?>(null); private set
    var blobs by mutableStateOf<List<Blob>>(emptyList()); private set
    /** Objeto elegido (mm en la hoja). Puede venir de un blob o de un toque manual. */
    var target by mutableStateOf<Pair<Double, Double>?>(null)
    var dest by mutableStateOf<Pair<Double, Double>?>(null)
    var tapMode by mutableStateOf(TapMode.OBJECT)
    var busy by mutableStateOf(false); private set
    var info by mutableStateOf<String?>(null)
    var darkDelta by mutableStateOf(45.0)
    /** Error to show in the red alert box (out of range, cannot open photo…). */
    var alert by mutableStateOf<String?>(null)
    /** Gripper found in the top view (tip used for auto-calibration at HOME). */
    var gripper by mutableStateOf<GripperHit?>(null); private set

    /** Calibrates the base from the detected gripper tip (the arm must be at HOME in the photo). */
    fun autoCalibrate(): Boolean {
        val g = gripper ?: run { alert = "I couldn't find the gripper (two dark fingers). Drag the TIP marker onto the gripper tip instead."; return false }
        updateCalib(calib.calibratedFromTip(g.tipU, g.tipV, calibR))
        info = "Calibrated from the gripper tip (${if (g.twoFingers) "both fingers" else "one finger"} found): axis " +
            "${"%.0f".format(calib.baseU)} mm from the left edge, ${"%.0f".format(calib.baseOff)} mm outside the sheet."
        return true
    }

    // ---------------- draggable markers ----------------
    sealed interface Marker
    object TargetMk : Marker
    object DestMk : Marker
    object TipMk : Marker
    data class BlobMk(val i: Int) : Marker

    /** Calibrated HOME tip position on the sheet (where the gripper tip should be with the arm at HOME). */
    fun homeTip(): Pair<Double, Double> = calib.toSheet(Kin.BASE_CENTER, calibR)

    /** Marker within 12 mm of (u, v), if any. Target, destination and tip win over detected objects. */
    fun markerAt(u: Double, v: Double): Marker? {
        val r = 12.0
        fun near(p: Pair<Double, Double>?) = p != null && hypot(p.first - u, p.second - v) <= r
        if (near(target)) return TargetMk
        if (near(dest ?: effectiveDest(grabZ))) return DestMk
        if (near(homeTip())) return TipMk
        val i = blobs.indices.minByOrNull { hypot(blobs[it].u - u, blobs[it].v - v) } ?: return null
        return if (hypot(blobs[i].u - u, blobs[i].v - v) <= max(r, maxOf(blobs[i].wMm, blobs[i].hMm) / 2)) BlobMk(i) else null
    }

    fun moveMarker(m: Marker, u: Double, v: Double) {
        val uu = u.coerceIn(0.0, SheetVision.SHEET_W_MM); val vv = v.coerceIn(0.0, SheetVision.SHEET_H_MM)
        when (m) {
            TargetMk -> target = uu to vv
            DestMk -> dest = uu to vv
            TipMk -> updateCalib(calib.calibratedFromTip(uu, vv, calibR))
            is BlobMk -> if (m.i in blobs.indices) {
                blobs = blobs.toMutableList().also { it[m.i] = it[m.i].copy(u = uu, v = vv) }
                target = uu to vv
            }
        }
    }
    var paperIdx by mutableStateOf(prefs.getInt("paper", 0).coerceIn(0, SheetVision.PAPERS.lastIndex)); private set

    init { SheetVision.paper = SheetVision.PAPERS[paperIdx] }

    fun choosePaper(i: Int) {
        paperIdx = i
        SheetVision.paper = SheetVision.PAPERS[i]
        prefs.edit().putInt("paper", i).apply()
        target = null; dest = null
        if (rect != null) rectifyNow()            // redo the top view with the new size
    }

    var calib by mutableStateOf(SheetCalib(
        prefs.getFloat("baseU", 150f).toDouble(),
        prefs.getFloat("baseOff", 30f).toDouble(),
        prefs.getBoolean("mirror", false),
    ))
        private set
    var grabZ by mutableStateOf(prefs.getFloat("grabZ", 30f).toDouble()); private set

    fun updateCalib(c: SheetCalib) {
        calib = c
        prefs.edit().putFloat("baseU", c.baseU.toFloat()).putFloat("baseOff", c.baseOff.toFloat())
            .putBoolean("mirror", c.mirror).apply()
    }

    fun updateGrabZ(z: Double) {
        grabZ = z
        prefs.edit().putFloat("grabZ", z.toFloat()).apply()
    }

    /** Height of the object above the table (mm). The gripper passes over it with SAFE_MARGIN of clearance. */
    var objH by mutableStateOf(prefs.getFloat("objH", 40f).toDouble()); private set
    fun updateObjH(h: Double) { objH = h; prefs.edit().putFloat("objH", h.toFloat()).apply() }

    /**
     * Calibration pose. LOW (recommended): base 92°, tip at r = 100 mm and z = 15 mm, almost on the paper, so the
     * photo has almost no parallax. HOME: tip at r = 96.9 mm but 57 mm above the paper (the photo shows it shifted).
     */
    var lowCalib by mutableStateOf(prefs.getBoolean("lowCalib", true)); private set
    fun updateLowCalib(b: Boolean) { lowCalib = b; prefs.edit().putBoolean("lowCalib", b).apply() }
    val calibR: Double get() = if (lowCalib) CALIB_R else fk(90.0, 90.0).x

    /** Fine aim: moves the selected object [dr] mm along the arm and [dBase] degrees around the base. */
    fun nudge(dr: Double, dBase: Double) {
        val t = target ?: return
        val (b, r) = calib.toArm(t.first, t.second)
        target = calib.toSheet(b + dBase, (r + dr).coerceAtLeast(20.0))
    }

    // ---------------- foto ----------------
    fun load(uri: Uri) {
        busy = true; info = null
        viewModelScope.launch {
            try {
                val bmp = withContext(Dispatchers.IO) { decode(getApplication(), uri) }
                photo = bmp; rect = null; blobs = emptyList(); target = null; dest = null; gripper = null
                corners = withContext(Dispatchers.Default) { SheetVision.detectSheet(bmp)?.let { SheetVision.landscape(it) } }
                    ?: defaultCorners(bmp)
                info = if (corners != null) "Check the corners and drag them if needed." else null
            } catch (e: Throwable) {
                info = "Could not open the photo: ${e.message}"
            } finally { busy = false }
        }
    }

    fun redetect() {
        val bmp = photo ?: return
        busy = true
        viewModelScope.launch {
            val c = withContext(Dispatchers.Default) {
                try { SheetVision.detectSheet(bmp)?.let { SheetVision.landscape(it) } } catch (_: Throwable) { null }
            }
            if (c == null) info = "I couldn't find the sheet: adjust the corners by hand." else corners = c
            busy = false
        }
    }

    private fun defaultCorners(b: Bitmap): List<Pt> {
        val w = b.width.toFloat(); val h = b.height.toFloat()
        info = "I couldn't find the sheet automatically: drag the 4 corners."
        return listOf(Pt(w * .15f, h * .2f), Pt(w * .85f, h * .2f), Pt(w * .85f, h * .8f), Pt(w * .15f, h * .8f))
    }

    fun rotateCorners() { corners = corners?.let { SheetVision.rotate(it) } }

    fun rectifyNow() {
        val bmp = photo ?: return
        val c = corners ?: return
        busy = true
        viewModelScope.launch {
            try {
                val r = withContext(Dispatchers.Default) { SheetVision.rectify(bmp, c) }
                rect = r
                detectObjectsNow()
            } catch (e: Throwable) {
                info = "Rectification error: ${e.message}"
            } finally { busy = false }
        }
    }

    fun backToCorners() { rect = null; blobs = emptyList(); gripper = null }

    fun detectObjectsNow() {
        val r = rect ?: return
        viewModelScope.launch {
            val g = withContext(Dispatchers.Default) { try { SheetVision.detectGripper(r) } catch (_: Throwable) { null } }
            gripper = g
            if (g != null && g.twoFingers) autoCalibrate()       // photo is taken with the arm at HOME
            val all = withContext(Dispatchers.Default) {
                try { SheetVision.detectObjects(r, darkDelta = darkDelta) } catch (_: Throwable) { emptyList() }
            }
            // the gripper fingers are not objects to grab
            val b = all.filter { o -> g?.fingers?.none { f -> hypot(f.u - o.u, f.v - o.v) < 6 } ?: true }
            blobs = b
            // por defecto: el objeto más grande que esté al alcance; si ninguno, el más grande
            val pick = b.firstOrNull { calib.reachable(it.u, it.v, grabZ) } ?: b.firstOrNull()
            target = pick?.let { it.u to it.v }
            info = when {
                b.isEmpty() -> "I didn't see any contrasting object. Tap the object on the sheet or raise the sensitivity."
                else -> "I found ${b.size} object(s). Tap another one to select it."
            }
        }
    }

    /** Toque sobre la hoja rectificada (mm). */
    fun tap(u: Double, v: Double) {
        when (tapMode) {
            TapMode.OBJECT -> {
                val near = blobs.minByOrNull { hypot(it.u - u, it.v - v) }
                target = if (near != null && hypot(near.u - u, near.v - v) < 15) near.u to near.v else u to v
            }
            TapMode.DEST -> dest = u to v
            TapMode.CALIB -> {
                updateCalib(calib.calibratedFromTip(u, v, calibR))
                info = "Base calibrated: axis ${"%.0f".format(calib.baseU)} mm from the left edge and " +
                    "${"%.0f".format(calib.baseOff)} mm outside the sheet."
                tapMode = TapMode.OBJECT
            }
        }
    }

    // ---------------- agarre ----------------
    /** Destino por defecto: el punto simétrico al otro lado de la base (o al frente si no alcanza). */
    fun effectiveDest(z: Double): Pair<Double, Double>? {
        dest?.let { return it }
        val t = target ?: return null
        val mirror = (2 * calib.baseU - t.first) to t.second
        if (calib.reachable(mirror.first, mirror.second, z)) return mirror
        val (_, r) = calib.toArm(t.first, t.second)
        return calib.toSheet(Kin.BASE_CENTER, r)
    }

    /** Arma la secuencia de agarre. Devuelve el texto del error si no se puede. */
    fun buildGrasp(z: Double): Pair<Sequence?, String> {
        val t = target ?: return null to "Select the object first."
        val d = effectiveDest(z) ?: return null to "Choose a target."
        val (pb, pr) = calib.toArm(t.first, t.second)
        val (db, dr) = calib.toArm(d.first, d.second)
        val reach = Reach.at(z) ?: return null to "At ${"%.0f".format(z)} mm height the gripper cannot reach any point."
        if (pb !in Kin.BASE_MIN..Kin.BASE_MAX || !reach.contains(pr))
            return null to "The object is out of reach (base ${"%.0f".format(pb)}°, r ${"%.0f".format(pr)} mm; " +
                "at that height the reach is ${"%.0f".format(reach.rMin)} to ${"%.0f".format(reach.rMax)} mm)."
        if (db !in Kin.BASE_MIN..Kin.BASE_MAX || !reach.contains(dr))
            return null to "The target is out of reach."
        // pass over the object with SAFE_MARGIN of clearance, then go straight down
        val want = max(objH + SAFE_MARGIN, z + 15)
        val canReach = min(Reach.maxZAt(pr, z, 80.0), Reach.maxZAt(dr, z, 80.0))
        if (canReach < objH + 8)
            return null to "The object is too tall for that spot: there the gripper can only rise to " +
                "${"%.0f".format(canReach)} mm, and the object is ${"%.0f".format(objH)} mm high. Move it closer to the arm."
        val safeZ = min(want, canReach)
        val inward = max(0.0, min(30.0, min(pr, dr) - reach.rMin - 5))
        val pts = PickPlace.build(pb, pr, z, db, dr, z, safeZ, inward, 5.0)
        return Sequence("Vision: grab and carry", pts, speed = 30) to
            "Object: base ${"%.0f".format(pb)}°, r ${"%.0f".format(pr)} mm, close at ${"%.0f".format(z)} mm · " +
            "target: base ${"%.0f".format(db)}°, r ${"%.0f".format(dr)} mm · carry at ${"%.0f".format(safeZ)} mm"
    }

    /** Solo se pone encima del objeto (para comprobar la calibración sin agarrar). */
    fun buildHover(z: Double): Pair<Sequence?, String> {
        val t = target ?: return null to "Select the object first."
        val (pb, pr) = calib.toArm(t.first, t.second)
        if (pb !in Kin.BASE_MIN..Kin.BASE_MAX) return null to "The object is outside the base rotation."
        val hz = min(max(objH + SAFE_MARGIN, z + 15), Reach.maxZAt(pr, z, 80.0))
        val above = PickPlace.pose(pb, pr, hz, Kin.GRIP_OPEN)
        val pts = listOf(Waypoint(Joints.HOME), Waypoint(Joints.HOME.copy(base = pb), 200), Waypoint(above, 1500))
        return Sequence("Vision: hover above object", pts, speed = 30) to
            "Above the object at ${"%.0f".format(hz)} mm (base ${"%.0f".format(pb)}°, r ${"%.0f".format(pr)} mm)"
    }

    /** Sends the arm to the low calibration pose (take the photo when it stops). */
    fun calibPoseJoints(): Joints = PickPlace.pose(Kin.BASE_CENTER, CALIB_R, CALIB_Z, Kin.GRIP_OPEN)

    companion object {
        const val SAFE_MARGIN = 20.0
        const val CALIB_R = 100.0
        const val CALIB_Z = 15.0

        fun decode(ctx: Context, uri: Uri): Bitmap {
            val maxSide = 2000
            val bmp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val src = ImageDecoder.createSource(ctx.contentResolver, uri)
                ImageDecoder.decodeBitmap(src) { dec, info, _ ->
                    dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE        // OpenCV necesita bitmap en memoria
                    val m = max(info.size.width, info.size.height)
                    if (m > maxSide) {
                        val k = maxSide.toFloat() / m
                        dec.setTargetSize((info.size.width * k).toInt(), (info.size.height * k).toInt())
                    }
                }
            } else {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                ctx.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
                var sample = 1
                while (max(bounds.outWidth, bounds.outHeight) / sample > maxSide) sample *= 2
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                ctx.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, opts) }
                    ?: error("unsupported format")
            }
            return if (bmp.config == Bitmap.Config.ARGB_8888) bmp else bmp.copy(Bitmap.Config.ARGB_8888, false)
        }
    }
}
