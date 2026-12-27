package com.yaqzans.phoneduel

import com.yaqzans.phoneduel.core.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.PriorityQueue
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.random.Random

/** Whole duels between pretend phones with different clocks and a laggy connection. */
class DuelTest {
    private class Job(val t: Long, val n: Long, val f: () -> Unit)

    private inner class Table(names: List<String>, val lag: (Random) -> Long = { 3L + it.nextLong(20) }, seed: Int = 1, bounty: Int? = null) {
        val rnd = Random(seed)
        var time = 0L
        private var n = 0L
        private val jobs = PriorityQueue<Job>(compareBy({ it.t }, { it.n }))
        val caught = ArrayList<Int>()
        fun later(ms: Long, f: () -> Unit) { jobs.add(Job(time + ms, n++, f)) }
        val phones = names.mapIndexed { i, name -> Phone(name, i == 0, i * 7_654_321L, seed, bounty) }
        val host get() = phones[0]

        inner class Phone(val name: String, isHost: Boolean, val clockOff: Long, seed: Int, bounty: Int?) : World, Link, Fx {
            val cues = ArrayList<Pair<Long, Cue>>()
            val sounds = ArrayList<Pair<Long, Sound>>()
            val screens = ArrayList<Screen>()
            var pose = dir(0.0, 30.0)
            var cutOff = false
            var extraLag = 0L
            var lostHost = false
            private val outAt = HashMap<String, Long>() // messages stay in order, like TCP
            val game = Game(name, name, isHost, this, this, this, Random(seed), bounty) { level, _ -> caught += level }
            override fun now() = time + clockOff
            override fun after(ms: Long, f: () -> Unit) = later(ms, f)
            override fun hostLost() { lostHost = true }
            private fun deliver(to: Phone, m: JSONObject) {
                if (cutOff || to.cutOff) return
                val text = m.toString()
                val at = maxOf(time + lag(rnd) + extraLag, outAt[to.name] ?: 0)
                outAt[to.name] = at
                later(at - time) { to.game.receive(JSONObject(text)) }
            }
            override fun toHost(m: JSONObject) = deliver(host, m)
            override fun toGuest(id: String, m: JSONObject) = deliver(phones.first { it.name == id }, m)
            override fun sound(s: Sound) { sounds.add(time to s) }
            override fun buzz(beat: LongArray) {}
            override fun cue(c: Cue) { cues.add(time to c); super.cue(c) }
            override fun show(s: Screen) { screens.add(s); wheel = null }
            /** The picker as the app wires it up, null while it's closed. */
            var wheel: Spinner? = null
            var menu: Menu? = null
            override fun menu(m: Menu) {
                menu = m
                val w = wheel
                if (w == null) wheel = Spinner(180f, 346f, Math.round(m.turn)).also { it.onTurn = game::turnMenu }
                else if (m.follow) w.follow(m.turn, m.moving, m.spun)
            }
            /** Flicks it, [speed] sideways a frame. Slow ones only turn it. */
            fun flick(speed: Float, frames: Int = 6) { wheel!!.grab(180f, 246f); for (i in 1..frames) { run(16); wheel!!.drag(180f + speed * i, 246f, 0.016f) }; wheel!!.letGo() }
            override fun pocketMode(on: Boolean) {}
            fun press() = game.onTrigger(now())
            var facing = 0.0 // everybody's sensor has its own idea of north
            val at = HashMap<String, Double>()
            fun tilt(deg: Double, side: Double = 0.0) { pose = dir(facing + side, deg) }
            val big get() = screens.last().big
            fun saw(s: String) = screens.any { it.big == s }
            fun fate() = screens.last { it.look == Look.FATE }
            fun felt() = cues.map { it.second }
        }

        fun run(ms: Long) {
            val end = time + ms
            while (time < end) {
                time++
                while (jobs.isNotEmpty() && jobs.peek().t <= time) jobs.poll().f()
                if (time % 16 == 0L) phones.forEach { it.wheel?.step(0.016f) }
                if (time % 5 == 0L) phones.forEach { it.game.onCovered(it.now(), false); it.game.onPose(it.now(), it.pose) }
            }
        }
        fun runUntil(max: Long = 60_000, done: () -> Boolean) {
            val end = time + max
            while (!done()) { assertTrue("timed out in ${phones.map { it.game.phase }}", time < end); run(1) }
        }
        fun join() { phones.forEach { it.game.start() }; run(1500) }
        fun begin(mode: Mode?, knockout: Boolean = false) { join(); host.game.startMatch(mode, knockout); run(300); point() }
        /** Everybody points at everybody, once. */
        fun point() {
            phones.forEachIndexed { i, p ->
                p.facing = 70.0 * i
                var n = 0
                while (p.game.phase == Phase.MARK) { p.facing = 70.0 * i + 35 * n++; p.tilt(6.0); run(400); p.press(); run(10); assertTrue("stuck pointing", n < 8) }
                p.facing = 70.0 * i
                p.tilt(30.0)
            }
        }
        fun lower(who: List<Phone> = phones) { who.forEach { it.tilt(-80.0) }; runUntil { who.all { it.game.phase in setOf(Phase.WAIT, Phase.LIVE) } } }
        fun bell(who: List<Phone> = phones) = runUntil { who.all { it.game.phase == Phase.LIVE } }
        fun shoot(i: Int, after: Long, deg: Double = 6.0, side: Double = 0.0) { run(after); phones[i].tilt(deg, side); run(100); phones[i].press() }
    }

    private fun duel(mode: Mode = Mode.QUICK, lag: (Random) -> Long = { 3L + it.nextLong(20) }, seed: Int = 1) =
        Table(listOf("ann", "bob"), lag, seed).apply { begin(mode); lower() }

    // ------------------------------------------------------------ picking together

    private fun saloon(vararg names: String, lag: (Random) -> Long = { 3L + it.nextLong(20) }, seed: Int = 1) = Table(names.toList(), lag, seed).apply { join() }
    private fun Table.agree(why: String = "") = assertEquals("$why ${phones.map { it.wheel?.turn }}", 1, phones.map { assertFalse("$why still moving", it.wheel!!.moving); it.wheel!!.turn }.distinct().size)

    @Test fun everybodySeesThePickerAndAnybodyCanUseIt() {
        for (opener in 0..1) for (picker in 0..1) {
            val t = saloon("ann", "bob"); assertTrue(t.phones.all { it.game.canPick })
            t.phones[opener].game.openMenu(1); t.run(200); assertTrue("open on both", t.phones.all { it.wheel?.top == 1 })
            t.phones[picker].wheel!!.bring(4); t.run(1500); t.agree(); assertTrue(t.phones.all { it.wheel!!.top == 4 })
            assertEquals("the other one is told who", t.phones[picker].name, t.phones[1 - picker].menu!!.by)
            t.phones[picker].game.play(Mode.EYE); t.run(300)
            assertTrue("$opener $picker", t.phones.all { it.game.phase == Phase.MARK }); t.point(); t.lower(); assertTrue(t.phones.all { it.screens.last().small == Mode.EYE.rule })
        }
    }

    @Test fun theOtherPhoneWatchesTheSpinLive() {
        for (who in 0..1) for (seed in 1..5) {
            val t = saloon("ann", "bob", seed = seed); t.host.game.openMenu(1); t.run(200)
            val a = t.phones[who]; val b = t.phones[1 - who]
            a.flick(14f); var apart = 0f; var watched = 0
            while (a.wheel!!.moving) { t.run(16); if (b.wheel!!.moving) watched++; apart = maxOf(apart, Math.abs(a.wheel!!.turn - b.wheel!!.turn)); if (a.wheel!!.moving && watched == 20) assertTrue("fate decides on both", b.wheel!!.spun) }
            t.run(1500); t.agree(); assertTrue("it moved along: $watched", watched > 60); assertTrue("never far behind: $apart", apart < 6)
        }
    }

    @Test fun twoFingersAtOnceStillEndOnTheSameGame() {
        for (seed in 1..60) {
            val r = Random(seed); val t = saloon("ann", "bob", "cat", lag = { 10L + it.nextLong(140) }, seed = seed); t.phones[r.nextInt(3)].game.openMenu(r.nextInt(6)); t.run(400)
            repeat(8) { val p = t.phones[r.nextInt(3)]; if (r.nextBoolean()) p.wheel!!.bring(r.nextInt(6)) else p.flick(r.nextInt(2, 16).toFloat()); t.run(r.nextLong(500)) }
            t.run(12_000); t.agree("seed $seed")
        }
    }

    @Test fun thePickerClosesForEverybody() {
        val t = saloon("ann", "bob"); t.phones[1].game.openMenu(2); t.run(200); t.phones[1].wheel!!.bring(5); t.phones[1].game.closeMenu(); t.run(500)
        assertTrue("back in the saloon", t.phones.all { it.wheel == null && it.screens.last().look == Look.SALOON })
        // Both open it, both press Play, for different games: one of them counts, on both phones.
        t.phones.forEach { it.game.openMenu(0) }; t.run(300); t.agree()
        t.phones[1].game.play(Mode.NOON); t.phones[0].game.play(Mode.RUSTY); t.run(500)
        assertTrue(t.phones.all { it.game.phase == Phase.MARK && it.wheel == null }); t.point(); t.lower(); assertEquals(1, t.phones.map { it.screens.last().small }.distinct().size)
        // Somebody walks out while the others are choosing.
        val u = saloon("ann", "bob", "cat"); u.host.game.openMenu(0); u.run(200); assertEquals(false, u.phones[2].menu!!.knockout)
        u.phones[2].game.flipRule(); u.run(200); assertTrue("the rule is shared too", u.phones.all { it.menu!!.knockout == true })
        u.host.game.onGuestGone("cat"); u.run(200); assertTrue(u.phones.take(2).all { it.wheel == null && it.screens.last().small == "cat left." })
    }

    @Test fun aGuestCanCallTheRematch() {
        val t = duel(); repeat(3) { t.bell(); t.shoot(0, 300); if (it < 2) { t.run(9000); t.lower() } }
        t.runUntil { t.phones.all { it.screens.last().look == Look.PAPER } }; assertEquals("", t.phones[1].screens.last().small)
        t.phones[1].game.openMenu(1); t.run(8000); assertTrue("nothing pops up over it", t.phones.all { it.wheel != null })
        t.phones[1].game.play(null); t.run(300); assertTrue(t.phones.all { it.game.phase == Phase.MARK && it.game.wins.values.all { w -> w == 0 } })
    }

    @Test fun aRoundStartsWithinSecondsAndTheBellIsTogether() {
        for (seed in 1..30) {
            val t = Table(listOf("ann", "bob"), seed = seed); t.begin(Mode.QUICK); val from = t.time
            t.lower(); t.bell(); t.run(40)
            for (p in t.phones) { val set = p.cues.first { it.second == Cue.SET }.first; val bell = p.cues.last { it.second == Cue.DRAW }.first
                assertTrue("time to get ready: ${bell - set}", bell - set >= 4900); assertTrue("you can hear it is on", p.sounds.count { it.second == Sound.TICK } >= 2) }
            val at = t.phones.map { p -> p.cues.last { it.second == Cue.DRAW }.first }
            assertTrue("${at[0] - from}", at[0] - from in 5000..13_000)
            assertTrue("bells apart: $at", Math.abs(at[0] - at[1]) <= 12)
            assertEquals(listOf(Cue.MARKED, Cue.SET, Cue.DRAW), t.phones[1].felt())
        }
    }

    @Test fun theFasterArmWinsHoweverBadTheConnection() {
        for (stall in listOf(0L, 300L, 900L)) for (seed in 1..10) {
            val t = duel(lag = { 40L + it.nextLong(60) }, seed = seed); t.bell()
            t.phones[1].extraLag = stall
            t.phones.forEach { it.tilt(3.0) }; t.run(300)
            t.phones[1].press(); t.run(50); t.phones[0].press(); t.run(2500)
            assertEquals("stall $stall", "YOU WIN", t.phones[1].fate().big); assertEquals("DEAD", t.phones[0].fate().big)
            assertEquals(1, t.phones[0].game.wins["bob"])
        }
    }

    @Test fun theLoserHearsItAtOnce() {
        val t = duel(); t.bell(); t.shoot(0, 100); t.run(250)
        assertEquals("DEAD", t.phones[1].big); assertEquals(listOf(Cue.MARKED, Cue.SET, Cue.DRAW, Cue.DEAD), t.phones[1].felt())
        assertEquals(listOf(Cue.MARKED, Cue.SET, Cue.DRAW, Cue.BANG, Cue.WIN), t.phones[0].felt())
    }

    @Test fun drawingEarlyLoses() {
        val t = duel(); t.phones[1].tilt(0.0); t.run(400)
        assertTrue(t.phones[1].saw("TOO SOON")); assertEquals("YOU WIN", t.phones[0].fate().big)
        assertEquals("told once, not twice", listOf(Cue.MARKED, Cue.SET, Cue.TOO_SOON), t.phones[1].felt()); assertEquals(1, t.host.game.wins["ann"])
    }

    @Test fun shootingTheDirtLetsYouTryAgain() {
        val t = duel(); t.bell(); t.shoot(0, 50, -28.0) // hip height, pointing down
        t.phones[0].tilt(-30.0); t.run(200); t.phones[0].press(); assertTrue(t.phones[0].saw("MISSED"))
        t.phones[0].tilt(5.0); t.run(200); t.phones[0].press(); t.run(300)
        assertEquals("YOU WIN", t.phones[0].fate().big)
    }

    @Test fun pressingWithTheArmDownIsYourFootNotAKill() {
        val t = duel(); t.bell(); t.run(50); t.phones[0].press(); t.run(200)
        assertEquals("OW, MY FOOT", t.phones[0].big); assertEquals(Phase.LIVE, t.phones[1].game.phase)
        t.shoot(1, 50); t.run(300); assertEquals("YOU WIN", t.phones[1].fate().big)
    }

    @Test fun deadHeatKillsBoth() {
        val t = duel(); t.bell(); t.phones.forEach { it.tilt(0.0) }; t.run(200)
        val skew = t.phones[0].game.sync.offset; t.phones[0].press(); t.run(4); t.phones[1].press(); t.run(600)
        assertEquals("skew $skew", "BOTH DEAD", t.phones[0].fate().big); assertEquals("BOTH DEAD", t.phones[1].fate().big)
        assertEquals(0, t.phones[0].game.wins.values.sum())
    }

    @Test fun nobodyShootsAndItMovesOn() {
        val t = duel(); t.bell(); t.run(5000)
        assertEquals("NOBODY DIED", t.phones[0].fate().big)
        t.runUntil(8000) { t.phones.all { it.game.phase in setOf(Phase.LOWER, Phase.READY, Phase.WAIT) } }
    }

    @Test fun firstToThreeThenAPaperAndARematch() {
        val t = duel()
        for (r in 1..3) { if (r > 1) { t.runUntil { t.phones.all { it.game.phase == Phase.LOWER } }; t.lower() }; t.bell(); t.shoot(0, 100); t.run(400) }
        assertEquals(Phase.MATCH_OVER, t.phones[1].game.phase); t.run(7000)
        assertEquals("LEGEND", t.phones[0].big); assertEquals("BURIED", t.phones[1].big)
        t.host.game.startMatch(null); t.run(200); assertEquals("a new match, point again", Phase.MARK, t.phones[1].game.phase)
    }

    @Test fun fakeOutTricksEarsButNeverBuzzes() {
        var fakes = 0
        for (seed in 1..25) {
            val t = duel(Mode.FAKE, seed = seed); t.bell(); t.run(20)
            for (p in t.phones) {
                val heard = p.sounds.filter { it.second in Game.FAKES }; fakes += heard.size
                val bell = p.sounds.single { it.second == Sound.BELL }.first
                assertTrue("between 1 and 3 fakes: $heard", heard.size in 1..3); assertTrue(heard.all { it.first < bell - 300 })
                assertEquals("only the real bell buzzes", listOf(Cue.MARKED, Cue.SET, Cue.DRAW), p.felt())
            }
        }
        val t = duel(Mode.FAKE); t.runUntil { t.phones[1].sounds.any { it.second in Game.FAKES } }
        t.phones[1].tilt(0.0); t.run(300); assertTrue(t.phones[1].saw("TOO SOON")); assertEquals("YOU WIN", t.phones[0].fate().big)
    }

    @Test fun rustyGunJamsTheSameForBoth() {
        for (seed in 1..12) {
            val t = duel(Mode.RUSTY, seed = seed); t.bell(); t.phones.forEach { it.tilt(0.0) }; t.run(200)
            val n = t.phones.map { p -> var c = 0; while (p.game.phase == Phase.LIVE && c < 9) { p.game.onTrigger(p.now()); c++; t.time += 130 }; c }
            assertEquals("seed $seed", n[0], n[1]); assertTrue("$n", n[0] in 2..5)
        }
    }

    @Test fun deadLevelRewardsAFlatPhoneNotAFastOne() {
        val t = duel(Mode.EYE); t.bell(); t.shoot(0, 100, 14.0, 9.0); t.run(700)
        assertEquals("the slow one still gets to shoot", Phase.LIVE, t.phones[1].game.phase)
        t.shoot(1, 300, 5.0, 1.0); t.run(400)
        assertEquals("YOU WIN", t.phones[1].fate().big)
    }

    @Test fun highNoonIsAboutTheSilentSeventhTick() {
        val t = duel(Mode.NOON); t.bell(); val first = t.phones[0].sounds.first { it.second == Sound.TICK }.first
        t.phones.forEach { it.tilt(0.0) } // arms may go up early here, only firing early loses
        t.run(first + 6000 - t.time + 90); t.phones[1].press(); t.run(200); t.phones[0].press(); t.run(500)
        assertEquals(4, t.phones[0].sounds.count { it.second == Sound.TICK }); assertFalse(Cue.DRAW in t.phones[0].felt())
        assertEquals("YOU WIN", t.phones[1].fate().big)
        val e = duel(Mode.NOON); e.bell(); e.phones.forEach { it.tilt(0.0) }; e.run(3000); e.phones[0].press(); e.run(300)
        assertTrue(e.phones[0].saw("TOO SOON")); assertEquals("the other one may still ruin it", Phase.LIVE, e.phones[1].game.phase)
        e.phones[1].press(); e.run(500); assertEquals(0, e.host.game.wins.values.sum()); assertEquals(Phase.RESULT, e.phones[0].game.phase)
    }

    @Test fun youPointOncePerMatchAndThenDirectionCounts() {
        val t = duel(); t.bell(); t.shoot(0, 100, 6.0, 60.0); t.run(300)
        assertTrue("pointing north does nothing", t.phones[0].saw("MISSED")); assertEquals(Phase.LIVE, t.phones[1].game.phase)
        assertEquals("Way off to the right. Shoot again!", t.phones[0].screens.last().small)
        t.phones[0].tilt(75.0); t.run(200); t.phones[0].press(); assertEquals("Into the sky. Shoot again!", t.phones[0].screens.last().small)
        t.phones[0].tilt(9.0, -7.0); t.run(200); t.phones[0].press(); t.run(300); assertEquals("YOU WIN", t.phones[0].fate().big)
        t.runUntil { t.phones.all { it.game.phase == Phase.LOWER } }; assertEquals("not every round", 1, t.phones[0].felt().count { it == Cue.MARKED })
    }

    @Test fun slowSensorDriftNeverAddsUp() {
        val t = Table(listOf("ann", "bob")); t.begin(Mode.STANDOFF); var drift = 0.0
        for (r in 1..12) {
            if (t.phones[0].game.phase == Phase.MATCH_OVER) break
            if (r > 1) t.runUntil { t.phones.all { it.game.phase == Phase.LOWER } }
            drift += 4.0; t.lower(); t.bell(); t.shoot(0, 100, 6.0, drift); t.run(500)
            assertEquals("round $r, drifted $drift", "YOU WIN", t.phones[0].fate().big)
        }
    }

    @Test fun losingYourBearingsAsksYouToPointAgain() {
        val t = duel(); t.bell(); t.shoot(0, 50, 6.0, 50.0); t.run(200); t.phones[0].press(); t.shoot(1, 50); t.run(400)
        t.runUntil { t.phones[1].game.phase == Phase.LOWER }; t.run(60); assertEquals(Phase.MARK, t.phones[0].game.phase); assertEquals(Phase.LOWER, t.phones[1].game.phase)
        val u = Table(listOf("ann", "bob")); u.begin(Mode.QUICK); u.run(2500) // reading, then presses volume
        assertEquals(Phase.LOWER, u.phones[0].game.phase); u.phones[0].press(); assertEquals("never goes dark in your hands", Phase.MARK, u.phones[0].game.phase)
        u.phones[0].tilt(4.0); u.run(400); u.phones[0].press(); assertEquals(Phase.LOWER, u.phones[0].game.phase)
        u.lower(); u.bell(); u.shoot(0, 100); u.run(300); assertEquals("YOU WIN", u.phones[0].fate().big)
    }

    @Test fun standoffHasNoBellAndAGrowingPot() {
        val t = Table(listOf("ann", "bob")); t.begin(Mode.STANDOFF); t.lower(); t.bell()
        t.run(3300); assertEquals("$4", t.phones[1].big); assertFalse(Cue.DRAW in t.phones[1].felt()); assertEquals(0, t.phones[1].sounds.count { it.second == Sound.BELL })
        t.shoot(1, 0); t.run(2500)
        assertEquals("YOU WIN", t.phones[1].fate().big); assertEquals("the pot, not a point", 4, t.phones[0].game.wins["bob"]); assertEquals("You take $4.", t.phones[1].screens.last().small)
        t.runUntil { t.phones.all { it.game.phase == Phase.LOWER } }; t.lower(); t.phones[0].tilt(6.0); t.run(300); assertTrue("before the clock", t.phones[0].saw("TOO SOON"))
        t.runUntil { t.phones.all { it.game.phase == Phase.LOWER } }; t.lower(); t.bell(); t.run(11_000); assertEquals("nobody dared", "NOBODY DIED", t.phones[0].fate().big)
        repeat(9) { if (t.host.game.phase != Phase.MATCH_OVER) { t.runUntil { t.phones.all { it.game.phase == Phase.LOWER } }; t.lower(); t.bell(); t.run(4000); t.shoot(0, 0); t.run(400) } }
        assertEquals("first to fifteen dollars", Phase.MATCH_OVER, t.host.game.phase); assertTrue(t.host.game.wins.getValue("ann") >= 15)
    }

    @Test fun inACrowdYouHaveToHitSomebodyWhoIsStillThere() {
        val t = Table(listOf("ann", "bob", "cat")); t.begin(Mode.QUICK); t.lower(); t.bell()
        t.shoot(0, 100, 6.0, 35.0); t.run(400); assertEquals("cat was the second one pointed at", "YOU WIN", t.phones[0].fate().big)
        t.runUntil { t.phones.all { it.game.phase == Phase.LOWER } }; t.lower(); t.bell(); t.shoot(0, 100, 6.0, 100.0); t.run(200); assertTrue(t.phones[0].saw("MISSED"))
    }

    @Test fun outlawsStandWhereThePosterSays() {
        val level = (0..5).first { Outlaw.at(it).place == -1 }
        for ((side, hit) in listOf(-40.0 to true, 0.0 to false, 40.0 to false)) {
            val t = Table(listOf("me"), bounty = level); t.host.game.start(); t.run(50); t.point(); t.lower(); t.bell(); t.shoot(0, 100, 6.0, side); t.run(100)
            assertEquals("$side", hit, t.host.saw("YOU WIN")); assertEquals("$side", !hit, t.host.saw("MISSED"))
        }
        assertTrue("all three places turn up", (0..40).map { Outlaw.at(it).place }.toSet() == setOf(-1, 0, 1))
    }

    @Test fun shuffleNeverRepeatsAndCoversEverything() {
        val t = Table(listOf("ann", "bob")); t.begin(null); val seen = ArrayList<String>()
        repeat(14) { t.runUntil { t.phones.all { it.game.phase == Phase.LOWER } }; seen += t.phones[1].big; t.lower(); t.bell(); t.runUntil { t.phones.all { it.game.phase == Phase.RESULT } } }
        for (i in 1 until seen.size) assertNotEquals("$seen", seen[i - 1], seen[i])
        assertTrue("$seen", seen.toSet().size >= 5)
    }

    @Test fun lastOneStandingBuriesTheSlowestEachRound() {
        val t = Table(listOf("ann", "bob", "cat", "dan")); t.begin(Mode.QUICK, true); t.lower(); t.bell()
        t.shoot(0, 100); t.shoot(1, 50); t.shoot(2, 50); t.run(500) // dan never fires
        assertEquals("DEAD", t.phones[3].fate().big); assertEquals("STILL ALIVE", t.phones[0].fate().big)
        t.runUntil { t.phones[0].game.phase == Phase.LOWER }; t.run(60); assertEquals("YOU'RE OUT", t.phones[3].big)
        var left = t.phones.take(3); t.lower(left); left[2].tilt(0.0); t.run(300) // cat jumps the gun
        t.bell(left.take(2)); t.shoot(0, 100); t.run(400); t.shoot(1, 50); t.run(500)
        assertTrue(t.phones[2].saw("TOO SOON")); left = left.take(2)
        t.runUntil { t.phones[0].game.phase == Phase.LOWER }; t.lower(left); t.bell(left); t.shoot(1, 100); t.run(500)
        assertEquals("YOU WIN", t.phones[1].fate().big); assertTrue(t.phones.all { it.game.phase == Phase.MATCH_OVER })
    }

    @Test fun theReplayShowsBothArms() {
        val t = duel(); t.bell(); t.shoot(0, 200); t.run(2500)
        for (p in t.phones) {
            val s = p.screens.last(); assertEquals(Look.REPLAY, s.look); assertEquals(2, s.draws.size); assertEquals("mine comes first", p.name, s.draws[0].id)
            val ann = s.draws.first { it.id == "ann" }; assertTrue(ann.won); assertEquals(300.0, ann.ms.toDouble(), 15.0)
            assertTrue("starts down: ${ann.curve.first()}", ann.curve.first().second < -70); assertTrue("ends up: ${ann.curve.last()}", ann.curve.last().second > -5)
            assertTrue("small enough to send", ann.curve.size < 130)
        }
    }

    @Test fun huntingOutlawsAlone() {
        val t = Table(listOf("me"), bounty = 0); t.host.game.start(); t.run(50); val me = t.host
        assertEquals(Look.MARK, me.screens.last().look); t.point()
        assertEquals(Look.WANTED, me.screens.last().look); assertEquals("Sleepy Sue", me.screens.last().outlaw!!.name)
        t.lower(); t.bell(); t.shoot(0, 600); t.run(400)
        assertEquals("YOU WIN", me.fate().big); assertEquals(listOf(1), t.caught); t.run(2000); assertEquals(Look.REPLAY, me.big.let { me.screens.last().look })
        assertEquals("Sleepy Sue", me.screens.last().draws[1].name); assertEquals(2, me.screens.last().draws[1].who)
        t.runUntil { me.game.phase == Phase.LOWER }; assertEquals("Moustache Pete", me.screens.last().outlaw!!.name)
        t.lower(); t.bell(); t.run(4000); assertEquals("DEAD", me.fate().big); assertEquals(listOf(1), t.caught)
        t.runUntil { me.game.phase == Phase.LOWER }; assertEquals("same one again", "Moustache Pete", me.screens.last().outlaw!!.name)
    }

    @Test fun everyOutlawCanBeBeatenAndCanBeatYou() {
        for (level in 0..11) for (win in listOf(true, false)) {
            val t = Table(listOf("me"), bounty = level, seed = level + 1); t.host.game.start(); t.run(50); t.point(); t.lower(); t.bell(); val me = t.host
            if (win) { me.tilt(6.0, Outlaw.at(level).place * Tuning.PLACE_DEG); t.run(120); repeat(5) { if (me.game.phase == Phase.LIVE) { me.press(); t.run(125) } }; t.run(300) } else t.run(5000)
            assertEquals("${Outlaw.at(level)}", if (win) "YOU WIN" else "DEAD", me.fate().big)
        }
    }

    @Test fun peopleLeavingSleepingOrVanishingNeverHangsIt() {
        var t = duel(); t.host.game.onGuestGone("bob"); t.run(20_000); assertEquals(Phase.LOBBY, t.host.game.phase)
        t = duel(); t.phones[1].game.onAsleep(); t.run(200); assertEquals("it lost its bearings", Phase.MARK, t.phones[1].game.phase); assertTrue(t.phones[0].game.phase in setOf(Phase.LOWER, Phase.READY))
        t = duel(); t.phones[1].cutOff = true; t.run(13_000); assertEquals(1, t.host.game.players.size); assertTrue(t.phones[1].lostHost)
        t = duel(); assertFalse(t.host.game.canJoin); t.host.game.receive(JSONObject().put("k", "hello").put("id", "x").put("name", "X")); assertEquals(2, t.host.game.players.size)
        t = Table(listOf("ann", "bob")); t.join(); t.run(120_000); assertEquals(2, t.host.game.players.size); assertFalse(t.phones[1].lostHost)
    }

    @Test fun everyCueFeelsDifferent() {
        val feels = Cue.entries.groupBy { it.beat.toList() }.filter { it.value.size > 1 }
        assertTrue("same buzz: $feels", feels.isEmpty())
    }

    @Test fun realSocketsCarryMessages() {
        val log = ConcurrentLinkedQueue<String>()
        lateinit var server: LanTransport; lateinit var guest: LanTransport
        val found = ConcurrentLinkedQueue<Found>()
        server = LanTransport(object : TransportEvents {
            override fun onFound(f: Found) {}
            override fun onConnected(peer: String) {}
            override fun onMessage(peer: String, text: String) { log.add("host got $text"); server.send(peer, "hi back") }
            override fun onGone(peer: String) { log.add("host lost guest") }
        }, 47999)
        guest = LanTransport(object : TransportEvents {
            override fun onFound(f: Found) { found.add(f) }
            override fun onConnected(peer: String) { guest.send(peer, "hello") }
            override fun onMessage(peer: String, text: String) { log.add("guest got $text") }
            override fun onGone(peer: String) {}
        }, 47999)
        fun await(what: String, ok: () -> Boolean) { repeat(100) { if (ok()) return; Thread.sleep(50) }; fail("no $what, log=$log") }
        guest.search(); Thread.sleep(200); server.host("ann")
        await("shout") { found.isNotEmpty() }
        assertEquals("ann", found.first().name)
        guest.join(found.first())
        await("reply") { "guest got hi back" in log }
        guest.stop(); await("goodbye") { "host lost guest" in log }; server.stop()
    }
}
