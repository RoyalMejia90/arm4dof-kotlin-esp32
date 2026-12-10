package ec.edu.yachaytech.arm4dof.core

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import org.json.JSONArray
import org.json.JSONObject

/** Holds the measurements of the Requirements tab and saves them, so nothing is lost if the app closes. */
class RequirementsViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("requirements", Context.MODE_PRIVATE)

    val grid = mutableStateMapOf<Pair<Int, Int>, Measure>()
    val fw = mutableStateMapOf<Int, Pair<Double, Double>>()
    var pass by mutableStateOf(1)
    var fromHome by mutableStateOf(true)
    /** Gripper angle kept during every test move (so a marker clipped in the jaws keeps its place). */
    var gripDeg by mutableStateOf(prefs.getFloat("grip", Kin.GRIP_OPEN.toFloat()).toDouble())
    /** Index (0..8) of the point that "Next point" will send. */
    var nextIdx by mutableStateOf(0)

    fun setGrip(g: Double) { gripDeg = g; prefs.edit().putFloat("grip", g.toFloat()).apply() }

    /** Returns the point to send now and moves the cursor; after P9 it goes to the next pass. */
    fun takeNext(): GridPoint {
        val p = Reqs.GRID[nextIdx]
        if (nextIdx == Reqs.GRID.lastIndex) { nextIdx = 0; if (pass < Reqs.PASSES) pass++ } else nextIdx++
        return p
    }

    var repTarget by mutableStateOf(5); private set
    val repeats = mutableStateListOf<Measure>().apply { repeat(Reqs.RETURNS) { add(Measure()) } }
    var dwellSec by mutableStateOf(4.0)

    var driftSource by mutableStateOf("phone")          // "phone" or "mpu"
    val driftSamples = mutableStateListOf<DriftSample>()
    var driftRunning by mutableStateOf(false)

    init { load() }

    val repPoint get() = Reqs.GRID.first { it.id == repTarget }

    fun setGrid(id: Int, pass: Int, m: Measure) { grid[id to pass] = m; save() }
    fun setRepeat(i: Int, m: Measure) { repeats[i] = m; save() }
    fun chooseRepTarget(id: Int) { repTarget = id; save() }
    fun logFirmware(id: Int, x: Double, z: Double) { fw[id] = x to z; save() }

    fun clearAll() {
        grid.clear(); fw.clear()
        for (i in repeats.indices) repeats[i] = Measure()
        driftSamples.clear()
        save()
    }

    // ---- simple JSON persistence ----
    private fun Measure.json() = JSONObject().apply { r?.let { put("r", it) }; z?.let { put("z", it) } }
    private fun JSONObject.measure() = Measure(if (has("r")) getDouble("r") else null, if (has("z")) getDouble("z") else null)

    private fun save() {
        val o = JSONObject()
        o.put("grid", JSONArray().apply {
            grid.forEach { (k, v) -> put(v.json().put("id", k.first).put("pass", k.second)) }
        })
        o.put("fw", JSONArray().apply { fw.forEach { (k, v) -> put(JSONObject().put("id", k).put("x", v.first).put("z", v.second)) } })
        o.put("repTarget", repTarget)
        o.put("repeats", JSONArray().apply { repeats.forEach { put(it.json()) } })
        prefs.edit().putString("data", o.toString()).apply()
    }

    private fun load() {
        val s = prefs.getString("data", null) ?: return
        runCatching {
            val o = JSONObject(s)
            val g = o.getJSONArray("grid")
            for (i in 0 until g.length()) { val x = g.getJSONObject(i); grid[x.getInt("id") to x.getInt("pass")] = x.measure() }
            val f = o.optJSONArray("fw") ?: JSONArray()
            for (i in 0 until f.length()) { val x = f.getJSONObject(i); fw[x.getInt("id")] = x.getDouble("x") to x.getDouble("z") }
            repTarget = o.optInt("repTarget", 5)
            val r = o.getJSONArray("repeats")
            for (i in 0 until minOf(r.length(), repeats.size)) repeats[i] = r.getJSONObject(i).measure()
        }
    }
}
