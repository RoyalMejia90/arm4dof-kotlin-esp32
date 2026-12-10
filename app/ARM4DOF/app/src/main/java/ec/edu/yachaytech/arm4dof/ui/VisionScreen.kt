@file:OptIn(ExperimentalMaterial3Api::class)

package ec.edu.yachaytech.arm4dof.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import ec.edu.yachaytech.arm4dof.core.Joints
import ec.edu.yachaytech.arm4dof.core.Waypoint
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import ec.edu.yachaytech.arm4dof.Features
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VerticalAlignTop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ec.edu.yachaytech.arm4dof.core.ArmViewModel
import ec.edu.yachaytech.arm4dof.core.Kin
import ec.edu.yachaytech.arm4dof.core.Sequence
import ec.edu.yachaytech.arm4dof.vision.Pt
import ec.edu.yachaytech.arm4dof.vision.Reach
import ec.edu.yachaytech.arm4dof.vision.SheetVision
import ec.edu.yachaytech.arm4dof.vision.TapMode
import ec.edu.yachaytech.arm4dof.vision.VisionViewModel
import ec.edu.yachaytech.arm4dof.vision.reachPolygon
import ec.edu.yachaytech.arm4dof.vision.reachable
import java.io.File
import kotlin.math.hypot
import kotlin.math.roundToInt

@Composable
fun VisionScreen(arm: ArmViewModel, vv: VisionViewModel = viewModel()) {
    val ctx = LocalContext.current
    val link by arm.link.collectAsStateWithLifecycle()
    val playing by arm.playing.collectAsStateWithLifecycle()
    val finished by arm.finished.collectAsStateWithLifecycle()
    var cameraUri by remember { mutableStateOf<Uri?>(null) }
    var askHeight by remember { mutableStateOf<String?>(null) }      // "grab" o "hover"
    var confirm by remember { mutableStateOf<Pair<Sequence, String>?>(null) }

    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val u = cameraUri
        if (ok && u != null) vv.load(u)
    }
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vv.load(uri)
    }

    fun openCamera() {
        try {
            val dir = File(ctx.cacheDir, "photos").apply { mkdirs() }
            val f = File(dir, "sheet_${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", f)
            cameraUri = uri
            takePicture.launch(uri)
        } catch (e: Exception) {
            vv.alert = "Could not open the camera: ${e.message}"
        }
    }

    // ---- object height + grip height ----
    askHeight?.let { mode ->
        var hTxt by remember(mode) { mutableStateOf(vv.objH.roundToInt().toString()) }
        var gTxt by remember(mode) { mutableStateOf(vv.grabZ.roundToInt().toString()) }
        var gTouched by remember(mode) { mutableStateOf(false) }
        val h = hTxt.toDoubleOrNull() ?: vv.objH
        val g = gTxt.toDoubleOrNull() ?: (h / 2)
        AlertDialog(
            onDismissRequest = { askHeight = null },
            title = { Text("Object size") },
            text = {
                androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HeightSketch(h, g, VisionViewModel.SAFE_MARGIN)
                    OutlinedTextField(
                        value = hTxt,
                        onValueChange = { v ->
                            hTxt = v.filter { c -> c.isDigit() || c == '.' }
                            // default grip height = half of the object, unless the user typed one
                            if (!gTouched) hTxt.toDoubleOrNull()?.let { gTxt = (it / 2).roundToInt().toString() }
                        },
                        singleLine = true, label = { Text("Object height from the table (mm)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                    OutlinedTextField(
                        value = gTxt, onValueChange = { gTouched = true; gTxt = it.filter { c -> c.isDigit() || c == '.' } },
                        singleLine = true, label = { Text("Grip height: where the fingers close (mm)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                    Text("The gripper opens fully, moves above the object at height + ${VisionViewModel.SAFE_MARGIN.roundToInt()} mm, " +
                        "goes straight down to the grip height and only then closes.", fontSize = 14.sp, color = Q.Muted)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val hh = h.coerceIn(5.0, 70.0)
                    val z = g.coerceIn(8.0, hh.coerceAtLeast(8.0))
                    vv.updateObjH(hh); vv.updateGrabZ(z)
                    val (seq, msg) = if (mode == "grab") vv.buildGrasp(z) else vv.buildHover(z)
                    askHeight = null
                    if (seq == null) vv.alert = msg else confirm = seq to msg
                }) { Text("Continue") }
            },
            dismissButton = { TextButton(onClick = { askHeight = null }) { Text("Cancel") } },
        )
    }

    // ---- confirmación antes de mover ----
    confirm?.let { (seq, msg) ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(seq.name) },
            text = { Text("$msg\n\nSpeed 30 %. Keep your hand near the STOP button.", fontSize = 14.sp) },
            confirmButton = {
                TextButton(onClick = { arm.play(seq, 1); confirm = null }, enabled = link != null) {
                    Text(if (link == null) "Connect the arm or the demo" else "Move the arm")
                }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 120.dp)) {
        item {
            val t = vv.target
            val outOfReach = t != null && !vv.calib.reachable(t.first, t.second, vv.grabZ)
            val done = finished
            when {
                vv.busy -> AvatarTip(Pose.BUSCAR, "Looking for the sheet and the object…")
                playing != null -> AvatarTip(Pose.BUSCAR, "Moving the arm… keep your hand near STOP.")
                done != null && done.startsWith("Vision") -> AvatarTip(Pose.CELEBRAR, "I did it! Object moved.")
                vv.photo == null -> AvatarTip(Pose.IDEA, "Take a photo of the graph paper with the object on it.")
                outOfReach -> AvatarTip(Pose.DUDA, "That object is out of my reach. Move it into the green zone.")
                t == null -> AvatarTip(Pose.CARA, "Tap the object on the sheet to select it.")
                else -> AvatarTip(Pose.CARA, "Object selected. Check the height and press Grab.")
            }
        }
        val al = vv.alert
        if (al != null) item {
            AlertBox(if (al.contains("reach") || al.contains("rotation")) "Out of range" else "Something went wrong", al) { vv.alert = null }
        }
        item {
            SectionCard("1. Photo of the sheet", trailing = {
                if (vv.busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            }) {
                Row {
                    Button(onClick = ::openCamera, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.CameraAlt, null); Spacer(Modifier.width(6.dp)); Text("Camera")
                    }
                    Spacer(Modifier.width(8.dp))
                    FilledTonalButton(onClick = {
                        pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.PhotoLibrary, null); Spacer(Modifier.width(6.dp)); Text("Gallery")
                    }
                }
                Text("Paper size", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SheetVision.PAPERS.forEachIndexed { i, p ->
                        FilterChip(selected = vv.paperIdx == i, onClick = { vv.choosePaper(i) }, label = { Text(p.label) })
                    }
                }
                Text("Take the photo from above, facing the arm, with the whole sheet in view, even light " +
                    "and an object that contrasts with the sheet.", fontSize = 14.sp)
                vv.info?.let { Text(it, fontSize = 15.sp, color = Q.Lime) }
            }
        }

        val photo = vv.photo
        val corners = vv.corners
        if (photo != null && corners != null && vv.rect == null) item {
            SectionCard("2. Adjust the sheet corners") {
                CornerEditor(photo, corners) { vv.corners = it }
                Text("Drag the points to the real corners of the paper. The edge marked 'BASE' must be " +
                    "the one touching the arm; if not, use Rotate.", fontSize = 14.sp)
                Row {
                    OutlinedButton(onClick = vv::redetect, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.Search, null); Spacer(Modifier.width(4.dp)); Text("Detect")
                    }
                    Spacer(Modifier.width(6.dp))
                    OutlinedButton(onClick = vv::rotateCorners, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.RotateRight, null); Spacer(Modifier.width(4.dp)); Text("Rotate")
                    }
                    Spacer(Modifier.width(6.dp))
                    Button(onClick = vv::rectifyNow, modifier = Modifier.weight(1f)) { Text("Done") }
                }
            }
        }

        val rect = vv.rect
        if (rect != null) {
            item {
                val pp = SheetVision.PAPERS[vv.paperIdx]
                SectionCard("3. Top view · ${pp.label} mm", trailing = {
                    TextButton(onClick = vv::backToCorners) {
                        Icon(Icons.AutoMirrored.Filled.Undo, null); Spacer(Modifier.width(4.dp)); Text("Corners")
                    }
                }) {
                    SheetCanvas(vv)
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        val modes = listOf(TapMode.OBJECT to "Object", TapMode.DEST to "Target", TapMode.CALIB to "Calibrate")
                        modes.forEachIndexed { i, (m, l) ->
                            SegmentedButton(selected = vv.tapMode == m, onClick = { vv.tapMode = m },
                                shape = SegmentedButtonDefaults.itemShape(i, modes.size)) { Text(l, fontSize = 14.sp) }
                        }
                    }
                    Text(when (vv.tapMode) {
                        TapMode.OBJECT -> "Tap an object, or drag its marker if it is not exactly on it."
                        TapMode.DEST -> "Tap where to leave the object. If you don't choose, it goes to the other side."
                        TapMode.CALIB -> "With the arm at HOME in the photo, tap the gripper tip."
                    }, fontSize = 14.sp)
                    TargetInfo(vv)
                    LabeledSlider("Sensitivity", vv.darkDelta, 15.0, 90.0, unit = "", onChangeEnd = vv::detectObjectsNow) {
                        vv.darkDelta = it
                    }
                    Row {
                        OutlinedButton(onClick = vv::backToCorners, modifier = Modifier.weight(1f)) { Text("Back to corners") }
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(onClick = vv::detectObjectsNow, modifier = Modifier.weight(1f)) { Text("Find objects") }
                    }
                }
            }
            item {
                SectionCard("4. Base position relative to the sheet") {
                    val c = vv.calib
                    LabeledSlider("Axis (u)", c.baseU, 0.0, SheetVision.SHEET_W_MM, unit = " mm") {
                        vv.updateCalib(c.copy(baseU = it.roundToInt().toDouble()))
                    }
                    LabeledSlider("Outside", c.baseOff, 0.0, 90.0, unit = " mm") {
                        vv.updateCalib(c.copy(baseOff = it.roundToInt().toDouble()))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Photo taken from behind the arm (swaps left/right)", fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Switch(checked = c.mirror, onCheckedChange = { vv.updateCalib(c.copy(mirror = it)) })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Low calibration pose (recommended)", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(if (vv.lowCalib) "Tip at r 100 mm, 15 mm above the paper: almost no parallax in the photo."
                                else "HOME: tip 57 mm above the paper, so it looks shifted in the photo.", fontSize = 13.sp, color = Q.Muted)
                        }
                        Switch(checked = vv.lowCalib, onCheckedChange = vv::updateLowCalib)
                    }
                    FilledTonalButton(
                        onClick = {
                            val j = if (vv.lowCalib) vv.calibPoseJoints() else Joints.HOME
                            arm.play(Sequence("Calibration pose", listOf(Waypoint(Joints.HOME), Waypoint(j, 500)), speed = 30), 1)
                        },
                        enabled = link != null && playing == null, modifier = Modifier.fillMaxWidth(),
                    ) { Text("1) Move arm to the calibration pose") }
                    Text("2) Take the photo (step 1) while the arm stays there, then press:", fontSize = 14.sp)
                    Button(onClick = { vv.autoCalibrate() }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (vv.gripper != null) "Auto-calibrate from the gripper" else "Gripper not found in this photo")
                    }
                    Text("The app finds the two dark fingers and uses their tip. " +
                        "If it is a bit off, drag the purple TIP marker onto the real gripper tip. " +
                        "You can also drag the object and the target markers.",
                        fontSize = 14.sp)
                }
            }
            item {
                if (!Features.VISION_AGARRE) UnavailableCard("5. Grab") else SectionCard("5. Grab") {
                    Text("Object ${vv.objH.roundToInt()} mm high · grip at ${vv.grabZ.roundToInt()} mm (asked before moving).",
                        fontSize = 15.sp)
                    Row {
                        OutlinedButton(onClick = { askHeight = "hover" }, enabled = vv.target != null && playing == null,
                            modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.VerticalAlignTop, null); Spacer(Modifier.width(4.dp)); Text("Hover above")
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = { askHeight = "grab" }, enabled = vv.target != null && playing == null,
                            modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.PanTool, null); Spacer(Modifier.width(4.dp)); Text("Grab")
                        }
                    }
                    if (playing != null) TextButton(onClick = arm::stopPlaying) { Text("Stop sequence") }
                    Text("Fine aim (moves the object marker)", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Reach", fontSize = 14.sp, modifier = Modifier.width(48.dp))
                        OutlinedButton(onClick = { vv.nudge(-2.0, 0.0) }, enabled = vv.target != null, modifier = Modifier.weight(1f)) { Text("−2 mm") }
                        OutlinedButton(onClick = { vv.nudge(2.0, 0.0) }, enabled = vv.target != null, modifier = Modifier.weight(1f)) { Text("+2 mm") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Base", fontSize = 14.sp, modifier = Modifier.width(48.dp))
                        OutlinedButton(onClick = { vv.nudge(0.0, -1.0) }, enabled = vv.target != null, modifier = Modifier.weight(1f)) { Text("−1°") }
                        OutlinedButton(onClick = { vv.nudge(0.0, 1.0) }, enabled = vv.target != null, modifier = Modifier.weight(1f)) { Text("+1°") }
                    }
                    Text("Use 'Hover above' first. If the gripper is not centred over the object, use Fine aim " +
                        "and hover again. When it is centred, press Grab.", fontSize = 14.sp)
                }
            }
        }
    }
}

/** Foto con las 4 esquinas arrastrables (como una app de escaneo). */
@Composable
private fun CornerEditor(photo: android.graphics.Bitmap, corners: List<Pt>, onChange: (List<Pt>) -> Unit) {
    val img = remember(photo) { photo.asImageBitmap() }
    var active by remember { mutableIntStateOf(-1) }
    val tm = rememberTextMeasurer()
    val current by androidx.compose.runtime.rememberUpdatedState(corners)
    Canvas(
        Modifier
            .fillMaxWidth()
            .aspectRatio(photo.width.toFloat() / photo.height)
            .pointerInput(photo) {
                val k = size.width.toFloat() / photo.width
                detectDragGestures(
                    onDragStart = { p ->
                        val d = current.map { hypot(it.x * k - p.x, it.y * k - p.y) }
                        val i = d.indices.minByOrNull { d[it] } ?: -1
                        active = if (i >= 0 && d[i] < 80.dp.toPx()) i else -1
                    },
                    onDragEnd = { active = -1 },
                    onDragCancel = { active = -1 },
                ) { change, drag ->
                    val i = active
                    if (i >= 0) {
                        change.consume()
                        val c = current[i]
                        val n = Pt((c.x + drag.x / k).coerceIn(0f, photo.width.toFloat()),
                            (c.y + drag.y / k).coerceIn(0f, photo.height.toFloat()))
                        onChange(current.toMutableList().also { it[i] = n })
                    }
                }
            }
    ) {
        val k = size.width / photo.width
        drawImage(img, dstOffset = IntOffset.Zero, dstSize = IntSize(size.width.toInt(), size.height.toInt()))
        val pts = corners.map { Offset(it.x * k, it.y * k) }
        val path = Path().apply { moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) }; close() }
        drawPath(path, Q.Teal.copy(alpha = 0.25f))
        drawPath(path, Q.Teal, style = Stroke(4f))
        drawLine(Q.PurpleLight, pts[0], pts[1], 8f)                     // borde de la base (arriba)
        drawText(tm, "BASE", Offset((pts[0].x + pts[1].x) / 2 - 30, (pts[0].y + pts[1].y) / 2 - 40),
            TextStyle(color = Q.PurpleLight, fontSize = 15.sp, fontWeight = FontWeight.Bold))
        pts.forEachIndexed { i, p ->
            drawCircle(Color.White, if (i == active) 30f else 22f, p, style = Stroke(5f))
            drawCircle(Q.Teal.copy(alpha = 0.5f), if (i == active) 30f else 22f, p)
        }
    }
}

/** Hoja rectificada + zona alcanzable + objetos + base + destino. Toca para elegir. */
@Composable
private fun SheetCanvas(vv: VisionViewModel) {
    val rect = vv.rect ?: return
    val img = remember(rect) { rect.asImageBitmap() }
    val tm = rememberTextMeasurer()
    val c = vv.calib
    val z = vv.grabZ
    val poly = remember(c, z) { c.reachPolygon(z) }
    Canvas(
        Modifier
            .fillMaxWidth()
            .aspectRatio((SheetVision.SHEET_W_MM / SheetVision.SHEET_H_MM).toFloat())
            .pointerInput(Unit) {
                detectTapGestures { p ->
                    val s = size.width / SheetVision.SHEET_W_MM
                    vv.tap(p.x / s, p.y / s)
                }
            }
            // drag any marker (object, target, TIP). A touch far from every marker is left to scroll/tap.
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val s = size.width / SheetVision.SHEET_W_MM
                    val hit = vv.markerAt(down.position.x / s, down.position.y / s) ?: return@awaitEachGesture
                    down.consume()
                    var moved = false
                    drag(down.id) { ch ->
                        moved = true
                        vv.moveMarker(hit, ch.position.x / s, ch.position.y / s)
                        ch.consume()
                    }
                    if (!moved) vv.tap(down.position.x / s, down.position.y / s)
                }
            }
    ) {
        val s = (size.width / SheetVision.SHEET_W_MM).toFloat()
        fun o(u: Double, v: Double) = Offset((u * s).toFloat(), (v * s).toFloat())
        drawImage(img, dstOffset = IntOffset.Zero, dstSize = IntSize(size.width.toInt(), size.height.toInt()))

        // zona alcanzable a la altura de cierre
        if (poly.isNotEmpty()) {
            val path = Path().apply {
                val p0 = o(poly[0].first, poly[0].second); moveTo(p0.x, p0.y)
                poly.drop(1).forEach { val q = o(it.first, it.second); lineTo(q.x, q.y) }
                close()
            }
            drawPath(path, Q.Teal.copy(alpha = 0.18f))
            drawPath(path, Q.Teal, style = Stroke(3f))
        }
        // eje de la base (puede quedar fuera de la hoja, arriba)
        val b = o(c.baseU, -c.baseOff)
        drawCircle(Q.PurpleLight, 10f, b.copy(y = b.y.coerceAtLeast(10f)))
        drawLine(Q.PurpleLight, b, o(c.baseU, 40.0), 2f)

        // objetos detectados
        val small = TextStyle(color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        vv.blobs.forEachIndexed { i, bl ->
            val ok = c.reachable(bl.u, bl.v, z)
            val col = if (ok) Q.Lime else Q.Danger
            val p = o(bl.u, bl.v)
            drawCircle(col, (maxOf(bl.wMm, bl.hMm) / 2 * s).toFloat().coerceAtLeast(10f), p, style = Stroke(3f))
            drawText(tm, "${i + 1}", p + Offset(12f, -30f), small.copy(color = col))
        }
        // gripper found in the photo + calibrated HOME tip (drag TIP to fine-tune the calibration)
        vv.gripper?.fingers?.forEach { f ->
            drawRect(Q.PurpleLight, o(f.u - f.wMm / 2, f.v - f.hMm / 2),
                androidx.compose.ui.geometry.Size((f.wMm * s).toFloat(), (f.hMm * s).toFloat()), style = Stroke(2f))
        }
        vv.homeTip().let { (u, v) ->
            val p = o(u, v)
            drawCircle(Q.PurpleLight, 12f, p, style = Stroke(4f))
            drawCircle(Q.PurpleLight, 4f, p)
            drawText(tm, "TIP", p + Offset(14f, -12f), small.copy(color = Q.PurpleLight))
        }
        // objeto elegido
        vv.target?.let { (u, v) ->
            val p = o(u, v)
            drawCircle(Q.Lime, 7f, p)
            drawLine(Q.Lime, p - Offset(18f, 0f), p + Offset(18f, 0f), 3f)
            drawLine(Q.Lime, p - Offset(0f, 18f), p + Offset(0f, 18f), 3f)
            drawLine(Q.Lime.copy(alpha = 0.6f), b, p, 2f)
        }
        // destino
        vv.effectiveDest(z)?.let { (u, v) ->
            val p = o(u, v)
            drawCircle(Q.Teal, 14f, p, style = Stroke(4f))
            drawText(tm, "target", p + Offset(14f, 4f), small.copy(color = Q.Teal))
        }
    }
}

@Composable
private fun TargetInfo(vv: VisionViewModel) {
    val t = vv.target
    if (t == null) { Text("No object selected.", fontSize = 15.sp); return }
    val (servo, r) = vv.calib.toArm(t.first, t.second)
    val reach = Reach.at(vv.grabZ)
    val ok = vv.calib.reachable(t.first, t.second, vv.grabZ)
    if (!ok) {
        val why = when {
            reach == null -> "At ${f0(vv.grabZ)} mm height the gripper cannot reach any point. Try a lower height."
            servo !in Kin.BASE_MIN..Kin.BASE_MAX -> "The base can only turn 47–137°; this object needs ${f0(servo)}°. Move it toward the centre."
            r > reach.rMax -> "It is ${f0(r - reach.rMax)} mm too far (r ${f0(r)} mm, max ${f0(reach.rMax)} mm). Move it closer to the arm."
            else -> "It is ${f0(reach.rMin - r)} mm too close (r ${f0(r)} mm, min ${f0(reach.rMin)} mm). Move it away from the base."
        }
        AlertBox("Out of range", why)
    }
    Text(
        "Object at u ${f0(t.first)}, v ${f0(t.second)} mm → base ${f0(servo)}°, r ${f0(r)} mm\n" +
            (if (ok) "✔ Within reach" else "✖ Out of reach") +
            (reach?.let { " (at ${f0(vv.grabZ)} mm the reach is r ${f0(it.rMin)}–${f0(it.rMax)} mm, base 47–137°)" } ?: ""),
        fontFamily = Mono, fontSize = 14.sp,
        color = if (ok) Q.Lime else Q.Danger,
    )
}

/** Side sketch: table, object of height [h], grip line at [g] and the safe pass line above. */
@Composable
private fun HeightSketch(h: Double, g: Double, margin: Double) {
    val tm = rememberTextMeasurer()
    Canvas(Modifier.fillMaxWidth().height(150.dp).background(Q.SurfaceHigh, RoundedCornerShape(10.dp))) {
        val top = 12f; val floor = size.height - 22f
        val maxH = (h + margin + 10).coerceAtLeast(40.0)
        fun y(mm: Double) = (floor - (mm / maxH) * (floor - top)).toFloat()
        val st = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold)
        drawLine(Q.Muted, Offset(10f, floor), Offset(size.width - 10f, floor), 3f)
        drawText(tm, "table (0 mm)", Offset(14f, floor + 2f), st.copy(color = Q.Muted))
        val ox = size.width * 0.32f; val ow = size.width * 0.18f
        drawRect(Q.Purple, Offset(ox, y(h)), androidx.compose.ui.geometry.Size(ow, floor - y(h)))
        drawRect(Q.PurpleLight, Offset(ox, y(h)), androidx.compose.ui.geometry.Size(ow, floor - y(h)), style = Stroke(2f))
        drawText(tm, "object ${h.roundToInt()} mm", Offset(ox + ow + 8f, y(h) - 8f), st.copy(color = Q.PurpleLight))
        // grip line + jaws
        drawLine(Q.Lime, Offset(ox - 24f, y(g)), Offset(ox + ow + 24f, y(g)), 3f)
        drawLine(Q.Lime, Offset(ox - 10f, y(g) - 18f), Offset(ox - 4f, y(g)), 5f)
        drawLine(Q.Lime, Offset(ox + ow + 10f, y(g) - 18f), Offset(ox + ow + 4f, y(g)), 5f)
        drawText(tm, "grip ${g.roundToInt()} mm", Offset(ox + ow + 30f, y(g) - 8f), st.copy(color = Q.Lime))
        // safe pass
        val sy = y(h + margin)
        drawLine(Q.Teal, Offset(10f, sy), Offset(size.width - 10f, sy), 2f,
            pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
        drawText(tm, "pass above: ${(h + margin).roundToInt()} mm", Offset(14f, sy - 18f), st.copy(color = Q.Teal))
        // vertical arrow down
        val ax = ox + ow / 2
        drawLine(Q.Lime, Offset(ax, sy + 4f), Offset(ax, y(h) - 6f), 2f)
        drawLine(Q.Lime, Offset(ax, y(h) - 6f), Offset(ax - 6f, y(h) - 14f), 2f)
        drawLine(Q.Lime, Offset(ax, y(h) - 6f), Offset(ax + 6f, y(h) - 14f), 2f)
    }
}
