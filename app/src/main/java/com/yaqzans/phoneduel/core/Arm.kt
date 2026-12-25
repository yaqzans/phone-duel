package com.yaqzans.phoneduel.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/** Every limit that decides what counts. */
object Tuning {
    const val DOWN_DEG = -35.0          // arm hanging at your side
    const val DOWN_MS = 250L
    const val COVERED_MS = 500L         // in a pocket, whichever way it lies. A passing hand is shorter
    const val READING_MIN_DEG = 20.0    // held between these somebody is reading, even with a finger on the sensor
    const val READING_MAX_DEG = 65.0
    const val REST_MS = 300L
    const val REST_WOBBLE_DEG = 20.0    // people sway, and phones settle in pockets
    const val UPRIGHT_DEG = 75.0        // top up in a pocket the sensor missed. Nobody reads that upright
    const val UPRIGHT_MS = 3000L
    const val LOWERED_DEG = 15.0        // further down than it rested: still on its way down, not a draw
    const val RAISED_DEG = -25.0
    const val RAISED_MS = 60L
    const val OUT_DEG = 30.0            // turned this far from where it rested
    const val UNCOVERED_MS = 250L       // cheap sensors flicker
    const val SWING_DEG_S = 80.0        // faster than this is an arm on its way, not a sway
    const val SWUNG_DEG = 20.0          // this much of it after the bell means the phone is out

    // Measured from where you pointed at the start of the match. A person 3 big steps away is about
    // 5 degrees to each side, 10 up and 22 down. The rest is room for a hurried hand.
    const val HIT_SIDE_DEG = 20.0
    const val HIT_UP_DEG = 28.0
    const val HIT_DOWN_DEG = 30.0
    const val MARK_MS = 250L
    const val MARK_WOBBLE_DEG = 10.0
    const val MARK_TILT_DEG = 45.0
    const val FOLLOW = 0.4              // every hit pulls the mark this far along, so slow sensor drift never adds up
    const val LOST_AFTER = 2            // misses to the side in a row before it asks you to point again
    const val PLACE_DEG = 40.0          // how far to your left or right an outlaw stands

    const val TIE_MS = 10L
    const val PRESS_GAP_MS = 120L
    const val INPUT_LAG_MS = 60L
    const val TOO_SLOW_MS = 4000L
    const val BEAT_MS = 2000L
    const val SILENT_MS = 8000L         // no word for this long = gone
    const val BULLETS = 6
    const val WINS_NEEDED = 3
    const val MAX_PLAYERS = 6
}

private const val DEG = 180.0 / PI

/** A direction in the world. x and y are level, z is up. */
data class Vec(val x: Double, val y: Double, val z: Double) {
    fun unit(): Vec {
        val n = sqrt(x * x + y * y + z * z)
        return if (n < 1e-9) this else Vec(x / n, y / n, z / n)
    }
    fun angleTo(o: Vec): Double = acos((x * o.x + y * o.y + z * o.z).coerceIn(-1.0, 1.0)) * DEG
    /** 0 is level, 90 straight up, -90 straight down. */
    val tilt get() = asin(z.coerceIn(-1.0, 1.0)) * DEG

    val heading get() = atan2(x, y) * DEG

    /** The same height, turned this many degrees to the right. */
    fun turned(deg: Double): Vec { val a = deg / DEG; return Vec(x * cos(a) + y * sin(a), y * cos(a) - x * sin(a), z) }

    companion object {
        /** Where the phone's camera end points, from an Android rotation vector (x, y, z, w). */
        fun topEdge(x: Double, y: Double, z: Double, w: Double) =
            Vec(2 * (x * y - w * z), 1 - 2 * (x * x + z * z), 2 * (y * z + w * x)).unit()

        fun mean(vs: List<Vec>) = Vec(vs.sumOf { it.x }, vs.sumOf { it.y }, vs.sumOf { it.z }).unit()
    }
}

/** How far a shot was from the target, in degrees. side > 0 is to the right, up > 0 is above. */
data class Off(val side: Double, val up: Double) {
    /** Distance in bodies: up to 1 is a hit. Square rather than round, so a head counts as much as a chest. */
    val score get() = max(abs(side) / Tuning.HIT_SIDE_DEG, if (up > 0) up / Tuning.HIT_UP_DEG else -up / Tuning.HIT_DOWN_DEG)
    val hit get() = score <= 1
    val sideways get() = abs(side) > Tuning.HIT_SIDE_DEG
    /** For the mode that is all about aim. */
    val far get() = hypot(side, up)

    fun words(): String {
        val way = if (abs(side) / Tuning.HIT_SIDE_DEG >= abs(up) / Tuning.HIT_UP_DEG) (if (side > 0) "right" else "left") else (if (up > 0) "high" else "low")
        return when {
            hit && abs(side) > 14 -> "Just clipped them"
            hit && far <= 4 -> "Dead centre"
            hit && up > 5 -> "Headshot"
            hit && up < -12 -> "Leg shot"
            hit -> "Body shot"
            score <= 1.6 -> "Just missed, a bit $way"
            way == "left" || way == "right" -> "Way off to the $way"
            up > 0 -> "Into the sky"
            else -> "Into the dirt"
        }
    }

    companion object {
        /** Side is measured away from the upright plane through you and the target, so tilting the phone never swings it. */
        fun between(aim: Vec, ref: Vec): Off {
            val flat = Vec(ref.x, ref.y, 0.0).unit()
            val side = asin((aim.x * flat.y - aim.y * flat.x).coerceIn(-1.0, 1.0)) * DEG
            var up = atan2(aim.z, aim.x * flat.x + aim.y * flat.y) * DEG - ref.tilt
            if (up > 180) up -= 360
            if (up < -180) up += 360
            return Off(side, up)
        }
    }
}

/** One player's arm: is it down, is it up, and how level was it when they pressed. Times are this phone's own clock. */
class Arm {
    private class Sample(val t: Long, val v: Vec)
    private val samples = ArrayDeque<Sample>()
    private var rest: Vec? = null
    private var byCover = false
    private var moved = false
    private var following = true // until the bell, the resting pose keeps up with a pocket or a swinging arm
    private var raisedSince = -1L
    private var swung = 0.0        // how far the arm has really travelled since the bell
    private var step: Sample? = null

    /** Null on phones without a sensor for it. */
    private var covered: Boolean? = null
    private var coveredSince = 0L
    private var uncoveredSince = 0L

    val resting get() = rest != null

    fun onCovered(t: Long, now: Boolean) {
        if (now && covered != true) coveredSince = t
        if (!now && covered != false) uncoveredSince = t
        covered = now
    }

    fun newRound() {
        rest = null
        byCover = false
        moved = false
        following = true
        raisedSince = -1
        swung = 0.0
        step = null
    }

    /** From here any big move is the draw. */
    fun bell() { following = false }

    fun onPose(t: Long, v: Vec) {
        samples.addLast(Sample(t, v))
        while (samples.first().t < t - 6000) samples.removeFirst()
        val r = rest ?: return
        if (!following) {
            // Sitting down, a drawn phone can end up pointing exactly as it did in the pocket. The way there still shows.
            val from = step ?: Sample(t, v).also { step = it }
            if (t - from.t >= 50) { val d = v.angleTo(from.v); if (d * 1000 / (t - from.t) > Tuning.SWING_DEG_S) swung += d; step = Sample(t, v) }
        }
        if (v.angleTo(r) > Tuning.OUT_DEG) moved = true
        val pulled = moved || byCover && covered == false && t - uncoveredSince >= Tuning.UNCOVERED_MS
        // An arm coming down passes through level too, and that must never count as a draw.
        val lowering = r.tilt < 45 && v.tilt < r.tilt - Tuning.LOWERED_DEG
        if (!pulled || lowering || v.tilt < Tuning.RAISED_DEG) raisedSince = -1 else if (raisedSince < 0) raisedSince = t
        if (following && raisedSince < 0) settled(t)?.let { rest = it; moved = false }
    }

    private fun steady(t: Long, ms: Long, wobble: Double): Vec? {
        if (samples.isEmpty() || samples.first().t > t - ms) return null
        val recent = ArrayList<Vec>()
        for (i in samples.indices.reversed()) { val s = samples[i]; if (s.t < t - ms) break; recent += s.v }
        if (recent.size < 5) return null
        val m = Vec.mean(recent)
        return if (recent.all { it.angleTo(m) <= wobble }) m else null
    }

    private fun reading(v: Vec) = v.tilt > Tuning.READING_MIN_DEG && v.tilt < Tuning.READING_MAX_DEG

    private var checked = Long.MIN_VALUE / 2
    private fun settled(t: Long): Vec? {
        if (t - checked < 30) return null // 200 times a second would only warm the phone
        checked = t
        val v = samples.lastOrNull()?.v ?: return null
        return when {
            covered == true && t - coveredSince >= Tuning.COVERED_MS && !reading(v) -> steady(t, Tuning.REST_MS, Tuning.REST_WOBBLE_DEG)
            v.tilt < Tuning.DOWN_DEG -> steady(t, Tuning.DOWN_MS, Tuning.REST_WOBBLE_DEG)
            v.tilt > Tuning.UPRIGHT_DEG -> steady(t, Tuning.UPRIGHT_MS, Tuning.REST_WOBBLE_DEG / 2)
            else -> null // held flat or tilted, somebody is reading. Volume says ready if they mean it
        }
    }

    /** True once the arm is down, or the phone is in a pocket. */
    fun tryRest(t: Long): Boolean {
        rest = settled(t) ?: return false
        byCover = covered == true
        return true
    }

    /** The player says so themselves, by pressing volume. Not while holding it up to read. */
    fun forceRest(t: Long): Boolean {
        val v = at(t) ?: return false
        if (v.tilt > -10 && v.tilt < Tuning.READING_MAX_DEG && covered != true || reading(v)) return false
        rest = v
        byCover = covered == true
        return true
    }

    /** Up, and not just for a blink. */
    fun raised(t: Long) = raisedSince >= 0 && t - raisedSince >= Tuning.RAISED_MS

    /** Out of the holster, so a press now is a shot and not an accident. */
    fun out(t: Long): Boolean {
        val r = rest ?: return false
        return moved || swung > Tuning.SWUNG_DEG || byCover && covered == false || (at(t) ?: return false).angleTo(r) > Tuning.OUT_DEG
    }

    private fun at(t: Long): Vec? = samples.minByOrNull { abs(it.t - t) }?.v
    fun tiltAt(t: Long): Double = at(t)?.tilt ?: 0.0
    fun aimAt(t: Long): Vec? = at(t)

    /** Pointing at somebody on purpose: still, and more or less level. */
    fun mark(t: Long): Vec? = steady(t, Tuning.MARK_MS, Tuning.MARK_WOBBLE_DEG)?.takeIf { abs(it.tilt) <= Tuning.MARK_TILT_DEG }

    /** The movement itself, for the replay: how many ms after [zero], and the tilt then. */
    fun curve(from: Long, to: Long, zero: Long): List<Pair<Int, Double>> {
        val out = ArrayList<Pair<Int, Double>>()
        var next = from
        for (s in samples) if (s.t in from..to && s.t >= next) { out += (s.t - zero).toInt() to s.v.tilt; next = s.t + 25 }
        return out
    }
}

/** Works out how far another phone's clock is from ours. The fastest round trip is the most honest. */
class ClockSync {
    private var bestTrip = Long.MAX_VALUE
    var offset = 0L; private set      // host time = our time + offset
    var count = 0; private set
    val errorMs get() = if (count == 0) Long.MAX_VALUE else bestTrip / 2

    fun reset() { bestTrip = Long.MAX_VALUE; count = 0 }

    fun onPong(sent: Long, hostTime: Long, back: Long) {
        val trip = back - sent
        if (trip < 0) return
        count++
        if (trip < bestTrip) {
            bestTrip = trip
            offset = hostTime - (sent + back) / 2
        }
    }
}
