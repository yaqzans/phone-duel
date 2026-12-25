package com.yaqzans.phoneduel

import com.yaqzans.phoneduel.core.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** heading: 0 = north, 90 = east. tilt: 90 = straight up. */
fun dir(heading: Double, tilt: Double): Vec {
    val h = Math.toRadians(heading); val e = Math.toRadians(tilt)
    return Vec(sin(h) * cos(e), cos(h) * cos(e), sin(e))
}

/** Moves a phone like a person does, always swaying a bit. */
class Person(val arm: Arm, seed: Int) {
    private val rnd = Random(seed)
    var t = 0L; var tilt = 20.0; var head = 0.0; var restAt = -1L; var raisedAt = -1L
    fun go(toHead: Double, toTilt: Double, ms: Long, sway: Double = 3.0) {
        val h0 = head; val t0 = tilt; val start = t
        while (t < start + ms) {
            t += 5
            val k = ((t - start).toDouble() / ms).coerceAtMost(1.0).let { it * it * (3 - 2 * it) }
            head = h0 + (toHead - h0) * k; tilt = t0 + (toTilt - t0) * k
            val s = t / 1000.0
            arm.onPose(t, dir(head + sway * sin(s * 5.1) + rnd.nextDouble(-1.0, 1.0), (tilt + sway * sin(s * 3.7 + 1) + rnd.nextDouble(-1.0, 1.0)).coerceIn(-89.0, 89.0)))
            if (restAt < 0 && arm.tryRest(t)) restAt = t
            if (raisedAt < 0 && arm.raised(t)) raisedAt = t
        }
    }
}

class ArmTest {
    @Test fun rotationVectorGivesTopEdge() {
        assertEquals(0.0, Vec.topEdge(0.0, 0.0, 0.0, 1.0).tilt, 1e-3)
        val s = sqrt(0.5)
        assertEquals(90.0, Vec.topEdge(s, 0.0, 0.0, s).tilt, 1e-3)
        assertEquals(-90.0, Vec.topEdge(-s, 0.0, 0.0, s).tilt, 1e-3)
    }

    private class Case(val name: String, val head: Double, val tilt: Double, val covered: Boolean?, val within: Long)
    private val cases = listOf(
        Case("arm down", 10.0, -80.0, false, 450), Case("arm down, no cover sensor", 10.0, -80.0, null, 450), Case("arm lazily down", 10.0, -48.0, false, 450),
        Case("pocket, upside down", 10.0, -75.0, true, 700), Case("pocket, top up", 10.0, 80.0, true, 900), Case("pocket, sitting", 5.0, -3.0, true, 900), Case("pocket, sitting low", 5.0, -17.0, true, 900),
        Case("pocket, top up, sensor missed it", 10.0, 85.0, false, 4200))

    @Test fun setComesFastHoweverYouHoldIt() {
        val slow = ArrayList<String>()
        for (c in cases) for (seed in 1..40) {
            val a = Arm(); val p = Person(a, seed); if (c.covered != null) a.onCovered(0, false)
            p.go(0.0, 30.0, 700); p.go(c.head, c.tilt, 350); val from = p.t; if (c.covered == true) a.onCovered(p.t, true)
            p.go(c.head, c.tilt, 5000)
            if (p.restAt < 0 || p.restAt - from > c.within) slow += "${c.name}: ${p.restAt - from} ms"
        }
        assertTrue(slow.take(8).joinToString("\n"), slow.isEmpty())
    }

    @Test fun swayingIsNeverARaiseAndARaiseIsNeverMissed() {
        for (c in cases) for (seed in 1..40) {
            val a = Arm(); val p = Person(a, seed); if (c.covered != null) a.onCovered(0, false)
            p.go(0.0, 30.0, 300); p.go(c.head, c.tilt, 350); if (c.covered == true) a.onCovered(p.t, true)
            p.go(c.head, c.tilt, 4600)
            p.raisedAt = -1
            p.go(c.head + 14, c.tilt - 8, 900, 5.0); p.go(c.head, c.tilt, 900, 5.0)
            assertEquals("${c.name}, seed $seed: shifting is not drawing", -1L, p.raisedAt)
            assertFalse("${c.name}: a press down there is not a shot", a.out(p.t))
            a.bell(); val from = p.t
            if (c.covered == true && seed % 3 != 0) a.onCovered(p.t + 60, false) // sometimes the sensor never lets go
            p.go(c.head + 40, 45.0, 120); p.go(c.head + 40, 4.0, 200); p.go(c.head + 40, 4.0, 150)
            assertTrue("${c.name}, seed $seed: raise missed", p.raisedAt in from..(from + 470)); assertTrue(a.out(p.t))
            assertEquals(4.0, a.tiltAt(p.t), 5.0)
        }
    }

    @Test fun readingTheScreenNeverStartsARound() {
        for (tilt in listOf(0.0, 15.0, 28.0, 40.0, 55.0, 68.0)) for (seed in 1..10) {
            val a = Arm(); val p = Person(a, seed); a.onCovered(0, false); p.tilt = tilt; p.go(0.0, tilt, 15_000, 2.0)
            assertEquals("tilt $tilt", -1L, p.restAt); if (tilt < 65) assertFalse(a.forceRest(p.t))
        }
    }

    /** 12:35 am: read the screen with the phone almost flat, lowered the arm as told, and was shot for drawing. */
    @Test fun loweringYourArmIsNeverADraw() {
        for (seed in 1..60) for (held in listOf(5.0, 13.0, 18.0, 40.0)) for (pressed in listOf(false, true)) {
            val a = Arm(); val p = Person(a, seed); a.onCovered(0, false); p.tilt = held
            p.go(0.0, held, 5000, 2.0); assertEquals("reading is not ready", -1L, p.restAt)
            if (pressed) assertFalse("not while reading", a.forceRest(p.t))
            p.go(20.0, -78.0, if (seed % 2 == 0) 300 else 900); p.go(20.0, -78.0, 600)
            assertEquals("held at $held, pressed $pressed, seed $seed", -1L, p.raisedAt)
            assertTrue(p.restAt > 0)
            a.bell(); p.go(20.0, 3.0, 300); p.go(20.0, 3.0, 120); assertTrue("and a real draw still counts", p.raisedAt > 0)
        }
    }

    @Test fun aFlickerOfTheSensorIsNotADraw() {
        val a = Arm(); val p = Person(a, 3); a.onCovered(0, true); p.go(0.0, -3.0, 1500); assertTrue(p.restAt > 0)
        repeat(5) { a.onCovered(p.t, false); p.go(0.0, -3.0, 150); a.onCovered(p.t, true); p.go(0.0, -3.0, 400) }
        assertEquals(-1L, p.raisedAt)
    }

    /** 12:55:31 am: drawn from a pocket while sitting, pointing just as it did in the pocket, and called a foot shot. */
    @Test fun aDrawThatEndsWhereThePocketPointedStillCounts() {
        for (seed in 1..60) for (letsGo in listOf(true, false)) {
            val a = Arm(); val p = Person(a, seed); a.onCovered(0, false); p.go(0.0, 30.0, 300); p.go(0.0, -17.0, 350); a.onCovered(p.t, true); p.go(0.0, -17.0, 3000)
            assertTrue(p.restAt > 0); a.bell(); p.go(2.0, -14.0, 1200, 4.0)
            assertFalse("shifting in the chair, seed $seed", a.out(p.t))
            p.go(12.0, 14.0, 180); if (letsGo) a.onCovered(p.t, false); p.go(1.0, -13.0, 180); p.go(0.0, -15.0, 80)
            assertTrue("seed $seed", a.out(p.t))
        }
    }

    /** 12:55:39 am: a volume press while reading was taken for "ready", and the screen went black. */
    @Test fun pressingVolumeWhileReadingIsNotReady() {
        for (held in listOf(0.0, 13.0, 30.0, 54.0)) { val a = Arm(); val p = Person(a, 1); a.onCovered(0, false); p.tilt = held; p.go(0.0, held, 600); assertFalse("$held", a.forceRest(p.t)) }
        for ((tilt, cover) in listOf(-60.0 to false, 80.0 to false, -5.0 to true)) { val a = Arm(); val p = Person(a, 1); a.onCovered(0, cover); p.tilt = tilt; p.go(0.0, tilt, 600); assertTrue("$tilt", a.forceRest(p.t)) }
    }

    @Test fun aFingerOnTheSensorWhileReadingDoesNothing() {
        for (tilt in listOf(25.0, 40.0, 60.0)) { val a = Arm(); val p = Person(a, 2); a.onCovered(0, true); p.tilt = tilt; p.go(0.0, tilt, 8000, 2.0); assertEquals("$tilt", -1L, p.restAt) }
        val a = Arm(); val p = Person(a, 2); a.onCovered(0, false); p.tilt = 5.0; p.go(0.0, 5.0, 500); a.onCovered(p.t, true); p.go(0.0, 5.0, 350); a.onCovered(p.t, false); p.go(0.0, 5.0, 3000)
        assertEquals("a hand passing by", -1L, p.restAt)
    }

    /** Point at the chest once, then hit the head. Or any two spots, for any two people. */
    @Test fun theWholeBodyCountsWhereverYouPointedFirst() {
        for (distance in listOf(2.5, 3.0, 4.0, 5.0)) for (me in listOf(1.45, 1.65, 1.9)) for (them in listOf(1.45, 1.65, 1.9)) {
            fun spot(high: Double, side: Double) = Vec(side, distance, them * high - me * 0.72).unit()
            for (set in listOf(0.55, 0.72, 0.85)) for (shoot in listOf(0.2, 0.5, 0.72, 0.85, 0.94, 1.0)) for (a in listOf(-0.2, 0.2)) for (b in listOf(-0.25, 0.0, 0.25)) for (slip in listOf(-4.0, 4.0)) {
                val o = Off.between(spot(shoot, b).turned(slip), spot(set, a))
                assertTrue("set $set, shot $shoot, $distance m, me $me, them $them: $o", o.hit)
            }
        }
    }

    @Test fun northOrTheSkyIsAMiss() {
        val chest = Vec(0.0, 3.0, 0.05).unit()
        for (metres in listOf(-3.0, -1.5, 1.5, 3.0)) assertFalse("$metres m beside them", Off.between(Vec(metres, 3.0, 0.0).unit(), chest).hit)
        for (h in listOf(30.0, 90.0, 180.0, 270.0)) assertFalse("$h", Off.between(dir(h, 0.0), chest).hit)
        for (t in listOf(35.0, 60.0, 89.0, -35.0, -80.0)) assertFalse("$t", Off.between(dir(0.0, t), chest).hit)
        assertEquals("Way off to the right", Off.between(dir(60.0, 0.0), dir(0.0, 0.0)).words()); assertEquals("Into the sky", Off.between(dir(0.0, 70.0), dir(0.0, 0.0)).words())
        assertEquals("Headshot", Off.between(dir(0.0, 10.0), dir(0.0, 0.0)).words()); assertEquals("Dead centre", Off.between(dir(2.0, 1.0), dir(0.0, 0.0)).words())
        assertEquals("turning right is to the right", 40.0, Off.between(dir(0.0, 5.0).turned(40.0), dir(0.0, 5.0)).side, 1.0)
    }

    @Test fun clockSyncTrustsFastestTrip() {
        val c = ClockSync()
        c.onPong(0, 5100, 100); c.onPong(200, 5207, 210); c.onPong(400, 5450, 480)
        assertEquals(5002, c.offset); assertEquals(5, c.errorMs)
    }

    @Test fun outlawsKeepGettingFaster() {
        val times = (0..30).map { Outlaw.at(it).ms }
        for (i in 6..30) assertTrue("$times", times[i] <= times[i - 6])
        // A jammed gun takes extra presses, so that one gets more time.
        val clean = (0..5).map { Outlaw.at(it) }.filter { it.mode != Mode.RUSTY }.map { it.ms }
        assertEquals(clean.sortedDescending(), clean)
        assertTrue(times.all { it >= 350 })
    }
}
