package ec.edu.yachaytech.arm4dof

import ec.edu.yachaytech.arm4dof.core.ArmProtocol
import ec.edu.yachaytech.arm4dof.core.Joints
import ec.edu.yachaytech.arm4dof.core.Kin
import ec.edu.yachaytech.arm4dof.core.KinPoint
import ec.edu.yachaytech.arm4dof.core.fk
import ec.edu.yachaytech.arm4dof.core.fkChain
import ec.edu.yachaytech.arm4dof.core.ik
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class CoreTest {
    @Test fun fkHomeMatchesFirmware() {
        val p = fk(90.0, 90.0)
        println("HOME FK: $p")
        assertEquals(97.0, p.x, 2.0)
        assertEquals(57.0, p.z, 2.0)
    }

    @Test fun ikRoundTrip() {
        var ok = 0; var n = 0
        var x = 60.0
        while (x <= 140) {
            var z = 30.0
            while (z <= 75) {
                n++
                val r = ik(KinPoint(x, z))
                assertTrue(r.elbow in Kin.ELBOW_MIN..Kin.ELBOW_MAX)
                assertTrue(r.shoulder in Kin.SHOULDER_MIN..Kin.SHOULDER_MAX)
                if (r.ok) {
                    ok++
                    val p = fk(r.elbow, r.shoulder)
                    assertTrue(abs(p.x - x) + abs(p.z - z) < 12)
                }
                z += 15
            }
            x += 20
        }
        println("IK alcanzables: $ok / $n")
        assertTrue(ok > n / 2)
    }

    @Test fun jointsPacketHome() {
        val exp = intArrayOf(0x01, 0x98, 0x03, 0x84, 0x03, 0x84, 0x03, 0x70, 0x03).map { it.toByte() }.toByteArray()
        assertArrayEquals(exp, ArmProtocol.joints(Joints.HOME))
    }

    @Test fun packetsAreClamped() {
        val b = ArmProtocol.joints(Joints(0.0, 180.0, 0.0, 180.0))
        val s = ArmProtocol.parseState(b.copyOfRange(1, 9) + ByteArray(5))!!
        assertEquals(Kin.BASE_MIN, s.joints.base, 1e-9)
        assertEquals(Kin.SHOULDER_MAX, s.joints.shoulder, 1e-9)
        assertEquals(Kin.ELBOW_MIN, s.joints.elbow, 1e-9)
        assertEquals(Kin.GRIP_CLOSED, s.joints.gripper, 1e-9)
    }

    @Test fun parseStateAndImu() {
        val st = intArrayOf(0x98, 0x03, 0x84, 0x03, 0x84, 0x03, 0x70, 0x03, 0xF4, 0x03, 0x3A, 0x02, 0x05)
            .map { it.toByte() }.toByteArray()
        val s = ArmProtocol.parseState(st)!!
        assertEquals(92.0, s.joints.base, 1e-9)
        assertEquals(101.2, s.x, 1e-9)
        assertEquals(57.0, s.z, 1e-9)
        assertTrue(s.estop && !s.moving && s.ikFail)
        val m = ArmProtocol.parseImu(intArrayOf(0xF6, 0xFF, 0x0A, 0x00, 0x64, 0x00, 0x03).map { it.toByte() }.toByteArray())!!
        assertEquals(-1.0, m.pitch, 1e-9)
        assertEquals(1.0, m.roll, 1e-9)
        assertEquals(1.0, m.amag, 1e-9)
        assertTrue(m.ok && m.shock)
    }

    @Test fun matrixFormat() {
        val txt = fkChain(90.0, 90.0, 0.0).w[4].format()
        println(txt)
        assertEquals(4, txt.lines().size)
    }

    @Test fun xzPacketRange() {
        val p = ArmProtocol.xz(102.0, 57.0, 200.0, 0.0)
        val v = ArmProtocol.decode4(p)
        assertEquals(102.0, v[0], 1e-9); assertEquals(57.0, v[1], 1e-9)
        assertEquals(Kin.BASE_MAX, v[2], 1e-9); assertEquals(Kin.GRIP_OPEN, v[3], 1e-9)
    }
}

class PickPlaceTest {
    @Test fun allPointsReachableAndSafe() {
        val pk = ec.edu.yachaytech.arm4dof.core.PickPlace
        // puntos objetivo de la trayectoria: deben ser alcanzables (error < 8 mm)
        val targets = mutableListOf(KinPoint(pk.REACH_X, pk.SAFE_Z), KinPoint(pk.REACH_X, pk.PICK_Z))
        for (i in 0..24) {
            val s = i / 24.0; val bump = Math.sin(Math.PI * s)
            targets += KinPoint(pk.REACH_X - pk.INWARD * bump, pk.SAFE_Z + pk.ARC_UP * bump)
        }
        for (t in targets) {
            val r = ik(t, tolMm = 0.5)
            println("IK $t -> hombro %.1f codo %.1f err %.1f ok=${r.ok}".format(r.shoulder, r.elbow, r.errorMm))
            assertTrue("no alcanzable: $t", r.ok)
        }
        val seq = pk.build()
        println("Puntos de la secuencia: ${seq.size}")
        for (w in seq) assertEquals(w.joints, w.joints.clamped())
    }
}
