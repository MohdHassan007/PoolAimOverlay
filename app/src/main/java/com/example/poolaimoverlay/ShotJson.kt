package com.example.poolaimoverlay

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min

/** Parses the broadcast payload and builds demo payloads. */
object ShotJson {

    /** Returns null if the JSON is malformed or incomplete. */
    fun parse(json: String): ShotInput? = try {
        val o = JSONObject(json)
        val t = o.getJSONObject("table")
        val table = TableBounds(
            t.getDouble("left"), t.getDouble("top"),
            t.getDouble("right"), t.getDouble("bottom")
        )
        val balls = ArrayList<Vec2>()
        val arr: JSONArray? = o.optJSONArray("balls")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val b = arr.getJSONObject(i)
                balls.add(Vec2(b.getDouble("x"), b.getDouble("y")))
            }
        }
        val cue = o.getJSONObject("cueBall")
        ShotInput(
            table = table,
            radius = o.getDouble("radius"),
            cueBall = Vec2(cue.getDouble("x"), cue.getDouble("y")),
            angleRad = o.getDouble("angleRad"),
            balls = balls
        )
    } catch (e: JSONException) {
        null
    }

    /** True if the payload asks the overlay to clear itself: {"clear": true}. */
    fun isClear(json: String): Boolean = try {
        JSONObject(json).optBoolean("clear", false)
    } catch (e: JSONException) {
        false
    }

    // Offsets (in ball diameters) of the aim line from the object ball centre.
    // < 1 hits (cut), 0 is dead straight (cue stops), > 1 misses and bounces off cushions.
    private val demoOffsets = doubleArrayOf(0.5, 0.9, -0.5, -0.9, 0.0, 1.4)
    private var demoStep = 0

    /** Builds a demo payload scaled to the given screen; each call cycles the cut angle. */
    fun demoJson(screenW: Int, screenH: Int): String {
        val w = screenW.toDouble()
        val h = screenH.toDouble()

        val tw = min(w * 0.84, h * 0.84 * 2.0)
        val th = tw / 2.0
        val left = (w - tw) / 2.0
        val top = (h - th) / 2.0
        val radius = th * 0.03

        val cue = Vec2(left + tw * 0.25, top + th * 0.5)
        val obj = Vec2(left + tw * 0.60, top + th * 0.46)
        val other = Vec2(left + tw * 0.78, top + th * 0.68)

        val offset = demoOffsets[demoStep % demoOffsets.size]
        demoStep++

        val dx = obj.x - cue.x
        val dy = obj.y - cue.y
        val len = hypot(dx, dy)
        val px = -dy / len
        val py = dx / len
        val aimX = obj.x + px * offset * 2.0 * radius
        val aimY = obj.y + py * offset * 2.0 * radius
        val angle = atan2(aimY - cue.y, aimX - cue.x)

        val root = JSONObject()
        root.put(
            "table", JSONObject()
                .put("left", left).put("top", top)
                .put("right", left + tw).put("bottom", top + th)
        )
        root.put("radius", radius)
        root.put("cueBall", JSONObject().put("x", cue.x).put("y", cue.y))
        root.put("angleRad", angle)
        root.put(
            "balls", JSONArray()
                .put(JSONObject().put("x", obj.x).put("y", obj.y))
                .put(JSONObject().put("x", other.x).put("y", other.y))
        )
        return root.toString()
    }
}
