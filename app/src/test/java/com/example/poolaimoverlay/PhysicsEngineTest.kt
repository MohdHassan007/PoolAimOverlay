package com.example.poolaimoverlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class PhysicsEngineTest {

    private val table = TableBounds(0.0, 0.0, 1000.0, 500.0)
    private val r = 10.0

    @Test
    fun straightHit_ghostIsTwoRadiiBeforeTarget_cueStops() {
        val shot = ShotInput(table, r, Vec2(200.0, 250.0), 0.0, listOf(Vec2(600.0, 250.0)))
        val p = PhysicsEngine.predict(shot)
        assertTrue(p.hit)
        assertEquals(580.0, p.ghostBall!!.x, 1e-6)
        assertEquals(250.0, p.ghostBall!!.y, 1e-6)
        assertTrue(p.cuePath.isEmpty())
        assertEquals(990.0, p.objectPath[1].x, 1e-6) // runs to the far cushion (inset by r)
    }

    @Test
    fun cutShot_cueAndObjectLeaveAtRightAngles() {
        val shot = ShotInput(table, r, Vec2(200.0, 250.0), 0.0, listOf(Vec2(600.0, 260.0)))
        val p = PhysicsEngine.predict(shot)
        assertTrue(p.hit)
        val o = (p.objectPath[1] - p.objectPath[0]).normalized()
        val c = (p.cuePath[1] - p.cuePath[0]).normalized()
        assertTrue(abs(o dot c) < 1e-6)
    }

    @Test
    fun miss_bouncesOffCushions() {
        val shot = ShotInput(table, r, Vec2(200.0, 100.0), Math.toRadians(30.0), emptyList())
        val p = PhysicsEngine.predict(shot)
        assertFalse(p.hit)
        assertEquals(PhysicsEngine.MAX_AIM_BOUNCES + 2, p.aimPath.size)
        for (pt in p.aimPath) {
            assertTrue(pt.x >= r - 1e-6 && pt.x <= 1000.0 - r + 1e-6)
            assertTrue(pt.y >= r - 1e-6 && pt.y <= 500.0 - r + 1e-6)
        }
    }

    @Test
    fun parsesJson() {
        val json = """{"table":{"left":0,"top":0,"right":100,"bottom":50},"radius":2,
            "cueBall":{"x":10,"y":25},"angleRad":0.5,"balls":[{"x":60,"y":25}]}"""
        val s = ShotJson.parse(json)!!
        assertEquals(1, s.balls.size)
        assertEquals(2.0, s.radius, 0.0)
    }
}
