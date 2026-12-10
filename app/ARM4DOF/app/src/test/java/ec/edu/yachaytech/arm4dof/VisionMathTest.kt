package ec.edu.yachaytech.arm4dof

import ec.edu.yachaytech.arm4dof.core.Kin
import ec.edu.yachaytech.arm4dof.core.PickPlace
import ec.edu.yachaytech.arm4dof.core.fk
import ec.edu.yachaytech.arm4dof.vision.Reach
import ec.edu.yachaytech.arm4dof.vision.SheetCalib
import ec.edu.yachaytech.arm4dof.vision.reachPolygon
import ec.edu.yachaytech.arm4dof.vision.reachable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class VisionMathTest {
    @Test fun roundTripSheetArm() {
        for (c in listOf(SheetCalib(), SheetCalib(120.0, 25.0, true))) {
            for ((u, v) in listOf(50.0 to 40.0, 150.0 to 100.0, 260.0 to 15.0)) {
                val (s, r) = c.toArm(u, v)
                val (u2, v2) = c.toSheet(s, r)
                assertEquals(u, u2, 1e-6); assertEquals(v, v2, 1e-6)
            }
        }
    }

    @Test fun homeTapCalibration() {
        val c = SheetCalib().calibratedFromHomeTap(110.0, 60.0)
        val (servo, r) = c.toArm(110.0, 60.0)
        assertEquals(Kin.BASE_CENTER, servo, 1e-6)
        assertEquals(fk(90.0, 90.0).x, r, 1e-6)
    }

    @Test fun mirrorFlipsSide() {
        val a = SheetCalib(150.0, 30.0, false).toArm(200.0, 50.0).first
        val b = SheetCalib(150.0, 30.0, true).toArm(200.0, 50.0).first
        assertTrue(a > Kin.BASE_CENTER && b < Kin.BASE_CENTER)
    }

    @Test fun reachAtTypicalHeights() {
        val r30 = Reach.at(30.0); assertNotNull(r30)
        println("Alcance z=30: ${r30!!.rMin}..${r30.rMax}; z=52: ${Reach.at(52.0)}; z=10: ${Reach.at(10.0)}")
        assertTrue(r30.rMax > r30.rMin + 20)
        val c = SheetCalib(150.0, 30.0)
        assertTrue(c.reachPolygon(30.0).size > 10)
        assertTrue(c.reachable(150.0, (r30.rMin + r30.rMax) / 2 - 30.0, 30.0))
        assertFalse(c.reachable(150.0, 205.0, 30.0))
    }

    @Test fun graspFromSheetIsSmoothAndInRange() {
        val c = SheetCalib(150.0, 30.0)
        val z = 30.0
        val reach = Reach.at(z)!!
        val mid = (reach.rMin + reach.rMax) / 2
        val (pb, pr) = c.toArm(110.0, mid - 30.0)
        val (db, dr) = c.toArm(190.0, mid - 30.0)
        val safe = maxOf(z + 5, minOf(z + 25, Reach.maxZAt(pr, z, 77.0), Reach.maxZAt(dr, z, 77.0)))
        val pts = PickPlace.build(pb, pr, z, db, dr, z, safe, 10.0, 5.0)
        assertTrue(pts.size > 20)
        for (w in pts) {
            val j = w.joints
            assertTrue(j.base in Kin.BASE_MIN..Kin.BASE_MAX)
            assertTrue(j.shoulder in Kin.SHOULDER_MIN..Kin.SHOULDER_MAX)
            assertTrue(j.elbow in Kin.ELBOW_MIN..Kin.ELBOW_MAX)
        }
        for (k in 1 until pts.size) {
            val a = pts[k - 1].joints; val b = pts[k].joints
            assertTrue("salto en $k", abs(a.shoulder - b.shoulder) < 35 && abs(a.elbow - b.elbow) < 35)
        }
    }

    @Test fun sweepIsLifted() {
        val sw = ec.edu.yachaytech.arm4dof.core.BUILT_IN_SEQUENCES.first { it.name == "Workspace sweep" }
        val orig = listOf(60.0 to 130.0, 60.0 to 130.0, 110.0 to 60.0, 110.0 to 60.0, 60.0 to 130.0)
        sw.points.subList(1, 6).zip(orig).forEach { (w, o) ->
            val dz = fk(w.joints.elbow, w.joints.shoulder).z - fk(o.second, o.first).z
            println("sweep corner S${o.first} E${o.second}: +${"%.1f".format(dz)} mm")
            assertTrue(dz > 5.4 && dz < ec.edu.yachaytech.arm4dof.core.SWEEP_LIFT_Z_MM + 0.6)
        }
    }
}
