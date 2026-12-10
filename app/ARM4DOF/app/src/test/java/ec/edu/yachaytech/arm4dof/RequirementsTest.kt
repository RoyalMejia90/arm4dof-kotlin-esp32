package ec.edu.yachaytech.arm4dof

import ec.edu.yachaytech.arm4dof.core.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RequirementsTest {
    @Test fun gridMatchesSheet() {
        assertEquals(9, Reqs.GRID.size)
        assertEquals(GridPoint(1, 85.0, 60.0), Reqs.GRID[0])
        assertEquals(GridPoint(5, 100.0, 45.0), Reqs.GRID[4])
        assertEquals(GridPoint(9, 115.0, 30.0), Reqs.GRID[8])
    }

    @Test fun allGridPointsReachableAndAccurate() {
        for (p in Reqs.GRID) {
            assertTrue("${p.label} reachable", Reqs.reachable(p))
            val j = Reqs.joints(p)
            val f = fk(j.elbow, j.shoulder)
            println("${p.label}: S ${"%.1f".format(j.shoulder)} E ${"%.1f".format(j.elbow)} -> X ${"%.2f".format(f.x)} Z ${"%.2f".format(f.z)}")
            assertEquals(p.r, f.x, 0.6); assertEquals(p.z, f.z, 0.6)
        }
    }

    @Test fun repeatabilityIso9283() {
        val t = Reqs.GRID[4]
        val a = listOf(Measure(101.0, 45.0), Measure(99.0, 45.0), Measure(100.0, 46.0), Measure(100.0, 44.0))
        val r = repeatability(t, a)!!
        assertEquals(100.0, r.centroidR, 1e-9); assertEquals(45.0, r.centroidZ, 1e-9)
        assertEquals(1.0, r.meanL, 1e-9); assertEquals(1.0, r.rp, 1e-9); assertEquals(0.0, r.ap, 1e-9)
    }

    @Test fun driftPerMinute() {
        val s = (0..1200).map { i -> val t = i / 10.0; DriftSample(t, 0.01 * t, -0.02 * t, 0.1 * t) }
        val d = drift(s)!!
        assertEquals(0.6, d.pitchPerMin, 0.05); assertEquals(-1.2, d.rollPerMin, 0.05); assertEquals(6.0, d.gyroOnlyPerMin!!, 0.3)
    }

    @Test fun csvHasAllRows() {
        val m = mapOf((1 to 1) to Measure(86.0, 61.0))
        val g = Csv.grid(m, mapOf(1 to (85.2 to 60.1)))
        assertEquals(1 + 9 * Reqs.PASSES, g.trim().lines().size)
        assertTrue(g.lines()[1].startsWith("P1,85.00,60.00"))
        assertTrue(g.lines()[1].contains(",1.41,"))
        assertNotNull(stats(gridErrors(m).map { it.third }))
    }
}
