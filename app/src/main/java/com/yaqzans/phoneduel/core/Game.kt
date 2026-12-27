package com.yaqzans.phoneduel.core

import com.yaqzans.phoneduel.core.Draw.What
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.random.Random

/** Time and timers. The app uses a Handler, tests use a fake clock. */
interface World {
    fun now(): Long
    fun after(ms: Long, f: () -> Unit)
}

/** Guests can only talk to the host. The host talks to everyone. */
interface Link {
    fun toHost(m: JSONObject)
    fun toGuest(id: String, m: JSONObject)
    /** The host went quiet. */
    fun hostLost()
}

enum class Sound { BELL, SET, HIT, SHOT, RICOCHET, DIE, WIN, FOOT, CLUCK, CROW, WIND, TWIG, LOCK, EMPTY, TICK, NOPE, KNOCK, THEME, STANDOFF, FAKE_LOW, FAKE_DULL }

/**
 * Everything the game has to tell a player who isn't looking at the screen. Each one sounds and
 * feels different. [beat] is buzz, pause, buzz... in milliseconds.
 */
enum class Cue(val sound: Sound, vararg val beat: Long) {
    MARKED(Sound.LOCK, 50),
    NOT_MARKED(Sound.NOPE, 40, 80, 40),
    CLOCK_ON(Sound.TICK, 200),
    SET(Sound.SET, 300),
    DRAW(Sound.BELL, 700),
    BANG(Sound.SHOT, 90),
    JAM(Sound.EMPTY, 25),
    MISS(Sound.RICOCHET, 40, 60, 40),
    FOOT(Sound.FOOT, 100, 60, 100, 60, 100, 60, 100),
    TOO_SOON(Sound.CLUCK, 500),
    DEAD(Sound.DIE, 1200),
    WIN(Sound.WIN, 100, 80, 100, 80, 300),
    NOBODY(Sound.NOPE, 150, 100, 150),
    CALLED_OFF(Sound.NOPE, 300, 150, 300, 150, 300),
}

/** Which of the drawn looks a screen uses. See Looks.kt. */
enum class Look { SALOON, MARK, READY, WANTED, DARK, GUN, FATE, POSTER, REPLAY, PAPER }
enum class Fate { DEAD, WIN, BOTH, NOBODY }
enum class Phase { LOBBY, MARK, LOWER, READY, WAIT, LIVE, DONE, RESULT, MATCH_OVER }

data class Screen(
    val look: Look, val big: String, val small: String = "", val bullets: Int? = null, val head: String = "",
    val lines: List<String> = emptyList(), val fate: Fate = Fate.NOBODY, val fired: Boolean = false,
    val outlaw: Outlaw? = null, val draws: List<Draw> = emptyList(), val bell: Boolean = true,
)
data class Player(val id: String, val name: String)

/**
 * The game picker, one screen that everybody shares. [turn] is where the cylinder is, in chambers.
 * [follow] is false for whoever is turning it, their own phone is already ahead of this.
 */
data class Menu(val turn: Float, val moving: Boolean, val spun: Boolean, /** Null with two players, it makes no difference. */ val knockout: Boolean?, val by: String, val follow: Boolean)

interface Fx {
    fun sound(s: Sound)
    fun buzz(beat: LongArray)
    fun cue(c: Cue) { sound(c.sound); buzz(c.beat) }
    fun show(s: Screen)
    /** The picker opened, or somebody touched it. */
    fun menu(m: Menu) {}
    /** The phone is going down, or coming back up to be read. */
    fun pocketMode(on: Boolean)
}

/**
 * The whole game for one phone. The host's phone also keeps the score.
 * Every phone times itself against the same bell on a shared clock, and nobody has won until every
 * phone has reported, so a slow connection can't decide a duel.
 */
class Game(
    val myId: String, val myName: String, val isHost: Boolean,
    private val world: World, private val link: Link, private val fx: Fx,
    private val random: Random = Random.Default,
    /** Playing alone: how many outlaws are already caught. */
    private val bounty: Int? = null,
    private val onCaught: (Int, Long) -> Unit = { _, _ -> },
) {
    var phase = Phase.LOBBY; private set
    var players = listOf(Player(myId, myName)); private set
    var wins: Map<String, Int> = emptyMap(); private set
    var bullets = Tuning.BULLETS; private set
    val arm = Arm()
    val sync = ClockSync()

    private var round = 0
    private var mode = Mode.QUICK
    private var bellAt = 0L         // host time. In High noon it is the silent seventh tick
    private var openAt = 0L         // host time. Raising before this is too soon
    private var jams = 0
    private var lastPress = Long.MIN_VALUE / 2
    private var readFrom = 0L
    private var lastMode: Mode? = null
    private var pickedAhead = false // the same game as last time, nothing new to read
    private var early = false
    private val marks = HashMap<String, Vec>()   // where everybody stands, pointed out once per match
    private val toMark = ArrayDeque<String>()
    private var lost = 0            // misses to the side in a row
    private var targets = listOf<String>()
    private var cash = false        // playing for the pot instead of rounds
    private var watching = false    // out of a last one standing match

    private fun toHostTime(t: Long) = if (isHost) t else t + sync.offset
    private fun toMyTime(t: Long) = if (isHost) t else t - sync.offset
    private fun hostNow() = toHostTime(world.now())
    private fun nameOf(id: String?) = players.firstOrNull { it.id == id }?.name ?: "Someone"
    private fun others() = players.filter { it.id != myId }

    // ---------------------------------------------------------------- joining

    fun start() {
        if (bounty != null) { startBounty(); return }
        lastHeard[HOST] = world.now()
        beat()
        if (isHost) { showLobby(); return }
        link.toHost(msg("hello").put("id", myId).put("name", myName))
        ping(12)
        showLobby()
    }

    private fun ping(times: Int) {
        if (isHost || times == 0) return
        link.toHost(msg("ping").put("id", myId).put("t", world.now()))
        world.after(60) { ping(times - 1) }
    }

    /** A phone can walk out of range without saying goodbye, so everyone checks in regularly. */
    private val lastHeard = HashMap<String, Long>()
    private fun beat() {
        val tooOld = world.now() - Tuning.SILENT_MS
        if (isHost) others().filter { (lastHeard[it.id] ?: 0) < tooOld }.forEach { onGuestGone(it.id) }
        else {
            if (lastHeard.getValue(HOST) < tooOld) { link.hostLost(); return }
            ping(1)
        }
        world.after(Tuning.BEAT_MS) { beat() }
    }

    private fun showLobby(note: String = "") {
        if (phase in PLAYING) fx.cue(Cue.CALLED_OFF)
        phase = Phase.LOBBY
        marks.clear()
        fx.pocketMode(false)
        val waiting = players.size < 2
        // The host is always first in the list.
        fx.show(if (waiting && !isHost) Screen(Look.SALOON, "Knock", "Waiting for them to open the door.")
            else Screen(Look.SALOON, "${players.first().name}'s", note, lines = players.map { it.name }))
    }

    // ---------------------------------------------------------------- the host's job

    private var pick: Mode? = null      // null shuffles
    private var knockout = false        // last one standing instead of first to 3
    private var alive = listOf<String>()
    private val ready = HashSet<String>()
    private val results = LinkedHashMap<String, JSONObject>()
    private var roundOpen = false
    private var fresh = false           // a new match: everybody points again
    private val forCash get() = pick == Mode.STANDOFF && !knockout
    private var outlawLate: JSONObject? = null
    private var level = bounty ?: 0
    private var lastOutlaw = Outlaw.at(level)

    val canJoin get() = isHost && bounty == null && (phase == Phase.LOBBY || phase == Phase.MATCH_OVER) && players.size < Tuning.MAX_PLAYERS

    fun startMatch(mode: Mode?, knockout: Boolean = false) {
        if (!isHost || players.size < 2) return
        pick = mode
        this.knockout = knockout && players.size > 2
        wins = players.associate { it.id to 0 }
        alive = players.map { it.id }
        fresh = true
        nextRound()
    }

    // ---------------------------------------------------------------- picking a game, together

    private var turn = 0f
    private var turning = false
    private var spun = false
    private var lastStanding = false
    private var driver = ""                       // whoever touched it last. Only they turn it
    private val touches = HashMap<String, Int>()  // how many of each player's touches the host knows about
    private var myTouches = 0
    private var hostShares = false                // 1.3 and older kept the picker to the host

    /** Anybody can, not only whoever started the duel. */
    val canPick get() = bounty == null && players.size > 1 && (isHost || hostShares)

    fun openMenu(at: Int) = ask("open", msg("ask").put("turn", at))
    fun flipRule() = ask("rule")
    fun closeMenu() = ask("back")
    /** Null shuffles. */
    fun play(mode: Mode?) = ask("play", msg("ask").put("mode", mode?.name ?: ""))
    /** [touch] is a new finger on it, which takes it over from whoever had it. */
    fun turnMenu(turn: Float, moving: Boolean, spun: Boolean, touch: Boolean) {
        if (touch) myTouches++
        ask("turn", msg("ask").put("turn", turn.toDouble()).put("moving", moving).put("spun", spun).put("touch", myTouches))
    }
    private fun ask(what: String, m: JSONObject = msg("ask")) = toReferee(m.put("what", what))

    /** Opening and closing start a new round number, so anything still on its way from before is ignored. */
    private fun onAsk(m: JSONObject) {
        if (phase != Phase.LOBBY && phase != Phase.MATCH_OVER || players.size < 2) return
        val id = m.getString("id")
        when (m.getString("what")) {
            "open" -> { round++; turn = m.getDouble("turn").toFloat(); turning = false; spun = false; driver = "" }
            "turn" -> {
                val touch = m.getInt("touch")
                if (touch > (touches[id] ?: 0)) { touches[id] = touch; driver = id }
                if (driver != id) return
                turn = m.getDouble("turn").toFloat(); turning = m.getBoolean("moving"); spun = m.getBoolean("spun")
            }
            "rule" -> lastStanding = !lastStanding
            "back" -> { round++; sendLobby(""); return }
            "play" -> { startMatch(m.getString("mode").let { if (it.isEmpty()) null else Mode.valueOf(it) }, lastStanding); return }
            else -> return
        }
        toAll(msg("menu").put("turn", turn.toDouble()).put("moving", turning).put("spun", spun).put("knockout", lastStanding).put("by", driver).put("touches", JSONObject(touches as Map<*, *>)))
    }

    private fun onMenu(m: JSONObject) {
        phase = Phase.LOBBY
        val by = m.getString("by")
        // Touched it a moment ago and the host hasn't heard yet? Then this is old news.
        val upToDate = m.getJSONObject("touches").optInt(myId) >= myTouches
        fx.menu(Menu(m.getDouble("turn").toFloat(), m.getBoolean("moving"), m.getBoolean("spun"), if (players.size > 2) m.getBoolean("knockout") else null, by, by != myId && upToDate))
    }

    private fun startBounty() {
        players = listOf(Player(myId, myName), Player(OUTLAW, ""))
        alive = players.map { it.id }
        wins = players.associate { it.id to 0 }
        nextRound()
    }

    private fun nextRound() {
        round++
        roundOpen = false
        ready.clear()
        results.clear()
        val next = if (bounty != null) Outlaw.at(level).also { o -> lastOutlaw = o; players = listOf(players[0], Player(OUTLAW, o.name)) }.mode
            else pick ?: (Mode.entries - mode).random(random)
        if (bounty != null) ready.add(OUTLAW)
        toAll(msg("round").put("mode", next.name).put("fresh", fresh).put("cash", forCash).put("alive", JSONArray(alive)).put("players", playerList()))
    }

    /** The pot starts at a dollar and grows by one every second. */
    private fun pot(ms: Long) = 1 + (ms / 1000).toInt()

    private fun playerList() = JSONArray().also { a -> players.forEach { a.put(JSONObject().put("id", it.id).put("name", it.name).put("wins", wins[it.id] ?: 0)) } }

    private fun toAll(m: JSONObject) {
        m.put("round", round)
        others().filter { it.id != OUTLAW }.forEach { link.toGuest(it.id, m) }
        receive(m)
    }

    fun onGuestGone(id: String) {
        if (!isHost || bounty != null || players.none { it.id == id }) return
        val name = nameOf(id)
        val midMatch = phase != Phase.LOBBY && phase != Phase.MATCH_OVER
        players = players.filter { it.id != id }
        round++
        roundOpen = false
        sendLobby(if (midMatch) "$name left. That round does not count." else "$name left.")
    }

    private fun sendLobby(note: String) { toAll(msg("lobby").put("players", playerList()).put("note", note).put("shared", true)) }

    private fun maybeGo() {
        if (roundOpen || !ready.containsAll(alive)) return
        roundOpen = true
        fresh = false
        // Time to settle, stare at each other and get nervous. Never less than 5 seconds.
        val begin = world.now() + if (mode == Mode.NOON) 3000 else 0
        val m = msg("go")
        val fakes = JSONArray()
        val bell = when (mode) {
            Mode.NOON -> begin + 6 * TICK
            Mode.STANDOFF -> begin + 4000 // no bell, this is when the clock starts
            Mode.FAKE -> {
                var t = begin + 2800 + random.nextLong(1500)
                repeat(1 + random.nextInt(3)) {
                    fakes.put(JSONObject().put("t", t).put("s", FAKES.random(random).name))
                    t += 1100 + random.nextLong(900)
                }
                maxOf(t, begin + MIN_WAIT)
            }
            else -> begin + MIN_WAIT + random.nextLong(4000)
        }
        toAll(m.put("begin", begin).put("bell", bell).put("fakes", fakes).put("jams", if (mode == Mode.RUSTY) 1 + random.nextInt(4) else 0))
        val r = round
        world.after(bell - world.now() + limit(mode) + 1500) { if (r == round && roundOpen) finishRound() }
        if (bounty != null) botDraws(bell)
    }

    /** The outlaw has no phone, so its draw is made up: a wait, then an arm coming up. */
    private fun botDraws(bell: Long) {
        val o = lastOutlaw
        val ms = (o.ms * random.nextDouble(0.94, 1.06)).roundToLong()
        val tilt = random.nextDouble(-6.0, 6.0)
        val curve = JSONArray()
        for (at in -100L..ms step 40) {
            val k = ((at - ms * 0.55) / (ms * 0.38)).coerceIn(0.0, 1.0)
            curve.put(at).put((-82 + (82 + tilt) * k * k * (3 - 2 * k)).roundToInt())
        }
        val r = round
        fun outlaw(what: What) = msg("result").put("id", OUTLAW).put("round", r).put("what", what.name).put("ms", if (what == What.SHOT) ms else 0L).put("side", 0.0).put("up", tilt).put("curve", curve)
        outlawLate = outlaw(What.LATE)
        world.after(bell + ms - world.now()) { if (r == round && roundOpen) receive(outlaw(What.SHOT)) }
    }

    private fun onResult(m: JSONObject) {
        val id = m.getString("id")
        if (!roundOpen || id !in alive || id in results) return
        results[id] = m
        // Shot first: a dead outlaw doesn't get to finish.
        if (bounty != null && id == myId && m.getString("what") == "SHOT") outlawLate?.let { results[OUTLAW] = it }
        val shot = results.values.filter { it.getString("what") == "SHOT" }
        val left = alive - results.keys
        val stillIn = alive.filter { results[it]?.getString("what") != "EARLY" }
        // A race is over once somebody fired. In last one standing it is over once one is left to fire.
        val decided = mode.race && shot.isNotEmpty() && (!knockout || left.size <= 1)
        // In High noon going early is the whole risk, so everybody gets to finish.
        if (left.isEmpty() || stillIn.size <= 1 && !knockout && mode != Mode.NOON) finishRound()
        else if (decided) toAll(msg("first").put("at", (if (knockout) shot.maxOf { it.getLong("ms") } else shot.minOf { it.getLong("ms") }) + bellAt))
    }

    private fun finishRound() {
        roundOpen = false
        fun what(id: String) = results[id]?.getString("what") ?: "NONE"
        fun score(id: String): Double {
            val m = results.getValue(id)
            return if (mode == Mode.EYE) Off(m.getDouble("side"), m.getDouble("up")).far else m.getLong("ms").toDouble()
        }
        val best = alive.filter { what(it) == "SHOT" }.sortedBy { score(it) }
        val tie = best.size > 1 && score(best[1]) - score(best[0]) <= if (mode == Mode.EYE) 0.3 else Tuning.TIE_MS.toDouble()
        // Everyone but one went too soon: that one wins without firing.
        val patient = alive.filter { what(it) != "EARLY" }
        var winner = if (tie) null else best.firstOrNull() ?: patient.singleOrNull()
        val dead: List<String>
        if (knockout) {
            val early = alive.filter { what(it) == "EARLY" }
            val slow = alive.filter { what(it) == "LATE" || what(it) == "NONE" }
            dead = (early.ifEmpty { slow }.ifEmpty { best.takeLast(1) }).let { if (it.size == alive.size) emptyList() else it }
            alive = alive - dead.toSet()
            winner = alive.singleOrNull()
        } else dead = if (winner == null) (if (tie) best.take(2) else emptyList()) else alive - winner
        val prize = if (forCash) results[winner]?.takeIf { it.getString("what") == "SHOT" }?.let { pot(it.getLong("ms")) } ?: 1 else 1
        if (winner != null) wins = wins + (winner to (wins[winner] ?: 0) + prize)
        if (bounty != null && winner == myId) { level++; onCaught(level, results[myId]?.optLong("ms") ?: 0) }
        val over = bounty == null && winner != null && (knockout || (wins[winner] ?: 0) >= if (forCash) CASH_NEEDED else Tuning.WINS_NEEDED)
        val all = JSONArray()
        results.values.forEach { all.put(it) }
        toAll(msg("end").put("winner", winner ?: "").put("dead", JSONArray(dead)).put("over", over).put("results", all).put("wins", JSONObject(wins)))
        val r = round
        if (!over) world.after(NEXT_MS) { if (r == round) nextRound() }
    }

    // ---------------------------------------------------------------- messages

    fun receive(m: JSONObject) {
        if (isHost) m.optString("id").let { if (it.isNotEmpty()) lastHeard[it] = world.now() }
        else lastHeard[HOST] = world.now()
        val sameRound = m.optInt("round", -1) == round
        when (m.getString("k")) {
            // to the host
            "hello" -> if (canJoin) {
                val id = m.getString("id")
                if (players.none { it.id == id }) players = players + Player(id, m.getString("name").take(14))
                round++
                sendLobby("")
            }
            "ping" -> if (isHost && players.any { it.id == m.getString("id") }) link.toGuest(m.getString("id"),
                msg("pong").put("t", m.getLong("t")).put("host", world.now()))
            "ready" -> if (isHost && sameRound && !roundOpen) { ready.add(m.getString("id")); maybeGo() }
            "result" -> if (isHost && sameRound) onResult(m)
            "asleep" -> if (isHost && sameRound && phase != Phase.RESULT) nextRound()
            "ask" -> if (isHost && sameRound) onAsk(m)
            // to everyone
            "pong" -> sync.onPong(m.getLong("t"), m.getLong("host"), world.now())
            "lobby" -> { round = m.getInt("round"); readPlayers(m); hostShares = m.optBoolean("shared"); showLobby(m.optString("note")) }
            "menu" -> { round = m.getInt("round"); onMenu(m) }
            "round" -> { round = m.getInt("round"); readPlayers(m); beginRound(m) }
            "go" -> if (sameRound && !watching) beginWait(m)
            "first" -> if (sameRound && (phase == Phase.LIVE || phase == Phase.WAIT)) {
                // Somebody fired. Give a press of ours that is still on its way a moment, then it's over.
                at(m.getLong("at") + Tuning.INPUT_LAG_MS, round) { if (phase == Phase.LIVE || phase == Phase.WAIT) report(What.LATE) }
            }
            "end" -> if (sameRound) onEnd(m)
        }
    }

    private fun readPlayers(m: JSONObject) {
        val a = m.getJSONArray("players")
        val list = (0 until a.length()).map { a.getJSONObject(it) }
        players = list.map { Player(it.getString("id"), it.getString("name")) }
        wins = list.associate { it.getString("id") to it.optInt("wins") }
    }

    private fun msg(kind: String) = JSONObject().put("k", kind)
    private fun toReferee(m: JSONObject) {
        m.put("id", myId).put("round", round)
        if (isHost) receive(m) else link.toHost(m)
    }

    // ---------------------------------------------------------------- playing a round

    private fun beginRound(m: JSONObject) {
        mode = Mode.valueOf(m.getString("mode"))
        if (m.optBoolean("fresh")) marks.clear()
        cash = m.optBoolean("cash")
        pickedAhead = mode == lastMode
        lastMode = mode
        bullets = Tuning.BULLETS
        arm.newRound()
        sync.reset()
        ping(12) // clocks wander, so line them up again every round
        val a = m.getJSONArray("alive")
        watching = (0 until a.length()).none { a.getString(it) == myId }
        if (watching) {
            phase = Phase.RESULT
            fx.show(Screen(Look.POSTER, "YOU'RE OUT", "Watch the rest, and be loud about it.", head = "BURIED WITH HONOURS"))
            return
        }
        targets = (0 until a.length()).map { a.getString(it) }.filter { it != myId }
        if (lost >= Tuning.LOST_AFTER) marks.clear()
        lost = 0
        if (wins.values.all { it == 0 }) fx.sound(Sound.STANDOFF)
        pointFirst()
    }

    /** Once per match: show the phone where everybody stands. */
    private fun pointFirst() {
        toMark.clear()
        toMark.addAll(targets.filter { it !in marks })
        if (toMark.isEmpty()) { lowerArm(); return }
        phase = Phase.MARK
        fx.pocketMode(false)
        askMark()
    }

    private fun askMark(problem: String = "") = fx.show(Screen(Look.MARK, if (toMark.first() == OUTLAW) "A DOOR" else nameOf(toMark.first()).uppercase(), problem.ifEmpty {
        if (toMark.first() == OUTLAW) "That's where outlaws show up. 3 big steps away is good. You only do this once." else "Any part of them is fine. You only do this once a match, so stay where you are." }))

    private fun markNow(t: Long) {
        val v = arm.mark(t)
        if (v == null) { fx.cue(Cue.NOT_MARKED); askMark("Not like that. Lay it flat, camera end forward, keep still, then press."); return }
        marks[toMark.removeFirst()] = v
        fx.cue(Cue.MARKED)
        if (toMark.isEmpty()) lowerArm() else askMark()
    }

    /** Where somebody is now. Outlaws hide to either side of the door. */
    private fun spot(id: String) = marks[id]?.turned(if (id == OUTLAW) lastOutlaw.place * Tuning.PLACE_DEG else 0.0)

    private fun lowerArm() {
        phase = Phase.LOWER
        // An arm that never came up would skip this screen, and then nobody knows which game it is.
        readFrom = world.now() + if (pickedAhead) 1000 else 2000
        fx.pocketMode(true)
        val out = if (bounty != null) lastOutlaw else null
        fx.show(if (out != null) Screen(Look.WANTED, mode.title, mode.rule, outlaw = out) else Screen(Look.READY, mode.title, mode.rule))
    }

    private fun ready() {
        phase = Phase.READY
        fx.cue(Cue.SET)
        fx.show(Screen(Look.DARK, "STEADY", if (players.size > 2) "Waiting for everybody." else mode.rule))
        toReferee(msg("ready"))
    }

    private fun beginWait(m: JSONObject) {
        // Phones that were never ready can't be in it. Ask for a fresh start.
        if (phase != Phase.READY) { toReferee(msg("asleep")); return }
        val r = round
        bellAt = m.getLong("bell")
        openAt = if (mode == Mode.NOON) m.getLong("begin") else bellAt
        jams = m.getInt("jams")
        phase = Phase.WAIT
        fx.show(Screen(Look.DARK, "STEADY", mode.rule))
        if (mode != Mode.NOON && mode != Mode.STANDOFF) world.after(2000) { wait(r) } // after "set" has rung out
        val fakes = m.getJSONArray("fakes")
        for (i in 0 until fakes.length()) {
            val f = fakes.getJSONObject(i)
            at(f.getLong("t"), r) { if (phase == Phase.WAIT) fx.sound(Sound.valueOf(f.getString("s"))) }
        }
        if (mode == Mode.NOON) for (i in 0 until 4) at(openAt + i * TICK, r) { if (phase == Phase.WAIT || phase == Phase.LIVE) { fx.sound(Sound.TICK); fx.buzz(longArrayOf(60)) } }
        at(openAt, r) {
            if (phase == Phase.WAIT) {
                phase = Phase.LIVE
                arm.bell()
                when (mode) {
                    Mode.NOON -> fx.show(gunScreen("COUNT", "Fire on the seventh"))
                    Mode.STANDOFF -> { fx.cue(Cue.CLOCK_ON); fx.show(gunScreen("\$1", "Draw when you dare")); world.after(1000) { grow(r, 2) } }
                    else -> { fx.cue(Cue.DRAW); fx.show(gunScreen("DRAW!", "")) }
                }
            }
        }
        at(bellAt + limit(mode), r) { if (phase == Phase.LIVE) report(What.NONE) }
    }

    private fun limit(m: Mode) = when (m) { Mode.EYE -> 3000L; Mode.NOON -> 2000L; Mode.STANDOFF -> 10_000L; else -> Tuning.TOO_SLOW_MS }

    /** Standoff: the pot grows with every tick. */
    private fun grow(r: Int, dollars: Int) {
        if (r != round || phase != Phase.LIVE || dollars > 10) return
        fx.sound(Sound.TICK)
        fx.show(gunScreen("\$$dollars", "Draw when you dare"))
        world.after(1000) { grow(r, dollars + 1) }
    }

    /** A soft clock while you wait: it is on, and the bell is coming. */
    private fun wait(r: Int) {
        if (r != round || phase != Phase.WAIT || bellAt - hostNow() < 500) return
        fx.sound(Sound.TICK)
        world.after(1000) { wait(r) }
    }

    private fun gunScreen(big: String, small: String, fired: Boolean = false) = Screen(Look.GUN, big, small, bullets, fired = fired)

    private fun at(hostTime: Long, r: Int, f: () -> Unit) =
        world.after(maxOf(0, hostTime - hostNow())) { if (r == round) f() }

    fun onPose(t: Long, v: Vec) {
        arm.onPose(t, v)
        when (phase) {
            Phase.LOWER -> if (world.now() >= readFrom && arm.tryRest(t)) ready()
            Phase.WAIT -> if (arm.raised(t) && toHostTime(t) < openAt) tooSoon(if (mode == Mode.STANDOFF) "The clock wasn't ticking yet." else "You drew before the bell.")
            else -> {}
        }
    }

    fun onCovered(t: Long, covered: Boolean) = arm.onCovered(t, covered)

    private fun tooSoon(why: String) {
        fx.cue(Cue.TOO_SOON)
        fx.show(Screen(Look.POSTER, "TOO SOON", why, head = "FOR SHAME, FOR SHAME"))
        report(What.EARLY)
    }

    /** The volume button. It says you're ready, and it shoots. */
    fun onTrigger(t: Long) {
        if (t - lastPress < Tuning.PRESS_GAP_MS) return
        lastPress = t
        when (phase) {
            Phase.MARK -> markNow(t)
            // Pressed while still holding it up: they moved, or it feels off. Point again.
            Phase.LOWER -> if (arm.forceRest(t)) ready() else if (world.now() >= readFrom) { targets.forEach { marks.remove(it) }; pointFirst() }
            Phase.WAIT, Phase.LIVE -> press(t)
            else -> {}
        }
    }

    private fun press(t: Long) {
        // Judged by when it was pressed, not by when the bell's own timer got round to running.
        val at = toHostTime(t)
        if (!arm.out(t)) {
            if (phase == Phase.WAIT) return // a nervous thumb, nothing raised
            bullets--
            fx.cue(Cue.FOOT)
            if (bullets == 0) { report(What.NONE); return }
            fx.show(Screen(Look.POSTER, "OW, MY FOOT", "Raise it first, then press.", bullets, head = "A MEDICAL NOTICE"))
            return
        }
        if (at < openAt) { tooSoon(if (mode == Mode.STANDOFF) "The clock wasn't ticking yet." else "You fired before the bell."); return }
        if (mode == Mode.NOON && at < bellAt) { tooSoon("%.2f seconds before the seventh tick.".format((bellAt - at) / 1000.0)); return }
        if (jams > 0) {
            jams--
            fx.cue(Cue.JAM)
            fx.show(gunScreen("JAMMED", "Press again!"))
            return
        }
        val v = arm.aimAt(t) ?: return
        val (who, off) = targets.mapNotNull { id -> spot(id)?.let { id to Off.between(v, it) } }.minByOrNull { it.second.score } ?: return
        bullets--
        fx.cue(Cue.BANG)
        if (off.hit) {
            lost = 0
            marks[who]?.let { marks[who] = it.turned(off.side * Tuning.FOLLOW) }
            fx.show(gunScreen("BANG", if (mode == Mode.EYE) "${off.words()}, ${degrees(off.far)} off" else "${off.words()}, ${seconds(at - bellAt)}", fired = true))
            report(What.SHOT, at - bellAt, off)
        } else {
            if (off.sideways) lost++
            fx.cue(Cue.MISS)
            if (bullets == 0) { report(What.NONE); return }
            fx.show(gunScreen("MISSED", "${off.words()}. Shoot again!", fired = true))
        }
    }

    private fun report(what: What, ms: Long = 0, off: Off = Off(0.0, 0.0)) {
        phase = Phase.DONE
        early = what == What.EARLY
        val zero = toMyTime(bellAt)
        val until = if (what == What.SHOT) zero + ms else world.now()
        val curve = JSONArray()
        arm.curve(maxOf(zero - 150, until - 3000), until, zero).forEach { (at, deg) -> curve.put(at).put(deg.roundToInt()) }
        toReferee(msg("result").put("what", what.name).put("ms", ms).put("side", off.side).put("up", off.up).put("curve", curve))
    }

    private fun onEnd(m: JSONObject) {
        val phase0 = phase
        val winner = m.getString("winner")
        val over = m.getBoolean("over")
        val d = m.getJSONArray("dead")
        val dead = (0 until d.length()).map { d.getString(it) }
        val w = m.getJSONObject("wins")
        wins = players.associate { it.id to w.optInt(it.id) }
        phase = if (over) Phase.MATCH_OVER else Phase.RESULT
        fx.pocketMode(false)
        val score = players.map { "${it.name}\u00a0${if (cash) "\$" else ""}${wins[it.id]}" } // name and number never split
        val fate = when {
            winner == myId -> Fate.WIN
            myId in dead -> if (winner.isEmpty() && dead.size == 2 && !watching) Fate.BOTH else Fate.DEAD
            else -> Fate.NOBODY
        }
        // Went too soon: they were just told so, a second death on top is only noise.
        val told = phase0 == Phase.DONE && early
        if (!told) when (fate) { Fate.WIN -> fx.cue(Cue.WIN); Fate.DEAD, Fate.BOTH -> fx.cue(Cue.DEAD); Fate.NOBODY -> if (!watching) fx.cue(Cue.NOBODY) }
        val draws = readDraws(m.getJSONArray("results"), winner)
        val big = when (fate) { Fate.WIN -> "YOU WIN"; Fate.DEAD -> "DEAD"; Fate.BOTH -> "BOTH DEAD"; Fate.NOBODY -> if (winner.isEmpty() && dead.isEmpty()) "NOBODY DIED" else "STILL ALIVE" }
        val small = when {
            bounty != null && fate == Fate.WIN -> "${players[1].name} is caught."
            bounty != null -> if (winner.isEmpty()) "Try that again." else "${players[1].name} was quicker."
            winner.isNotEmpty() && winner != myId -> "${nameOf(winner)} wins." + if (cash) "\n${score.joinToString("\u00a0\u00a0 ")}" else ""
            else -> score.joinToString("\u00a0\u00a0 ")
        }
        if (!told) fx.show(Screen(Look.FATE, big, small, fate = fate))
        val r = round
        val watchable = draws.filter { it.curve.size > 3 }
        if (watchable.isNotEmpty()) world.after(FATE_MS) {
            if (r == round && (phase == Phase.RESULT || phase == Phase.MATCH_OVER)) fx.show(Screen(Look.REPLAY, mode.title, replayWords(draws, winner), draws = pair(draws, winner), bell = mode != Mode.NOON))
        }
        if (over) world.after(if (watchable.isEmpty()) FATE_MS else NEXT_MS) {
            if (r == round && phase == Phase.MATCH_OVER) fx.show(Screen(Look.PAPER, if (winner == myId) "LEGEND" else "BURIED", if (canPick) "" else "${players.first().name} calls the rematch.",
                lines = listOf(score.joinToString(", ")), fate = if (winner == myId) Fate.WIN else Fate.DEAD))
        }
    }

    private fun readDraws(a: JSONArray, winner: String) = (0 until a.length()).map { a.getJSONObject(it) }.map { r ->
        val c = r.getJSONArray("curve")
        val id = r.getString("id")
        val seat = players.indexOfFirst { it.id == id }
        Draw(id, nameOf(id), if (id == OUTLAW) outlawFace else maxOf(0, seat), What.valueOf(r.getString("what")), r.getLong("ms"), Off(r.getDouble("side"), r.getDouble("up")),
            (0 until c.length() / 2).map { c.getInt(it * 2) to c.getDouble(it * 2 + 1) }, id == winner)
    }

    private val outlawFace get() = lastOutlaw.who

    /** Two arms fit on a screen: mine, and whoever matters most to me. */
    private fun pair(all: List<Draw>, winner: String): List<Draw> {
        val mine = all.firstOrNull { it.id == myId }
        val rivals = all.filter { it.id != myId }.sortedWith(compareBy({ it.id != winner }, { it.what != What.SHOT }, { it.ms }))
        return (listOfNotNull(mine) + rivals).take(2)
    }

    private fun replayWords(all: List<Draw>, winner: String): String {
        val shots = all.filter { it.what == What.SHOT }.sortedBy { if (mode == Mode.EYE) it.off.far else it.ms.toDouble() }
        val early = all.firstOrNull { it.what == What.EARLY }
        return when {
            early != null -> "${if (early.id == myId) "You" else early.name} went too soon."
            shots.size > 1 && mode == Mode.EYE -> "${degrees(shots[0].off.far)} off beats ${degrees(shots[1].off.far)}."
            shots.size > 1 -> "%.2f seconds in it.".format((shots[1].ms - shots[0].ms) / 1000.0)
            shots.size == 1 && mode == Mode.STANDOFF && cash -> "${if (winner == myId) "You take" else "${nameOf(winner)} takes"} \$${pot(shots[0].ms)}."
            shots.size == 1 && winner.isNotEmpty() -> "${shots[0].off.words()}. No answer."
            else -> "Nobody hit anything."
        }
    }

    /** The app was closed or the power button got pressed mid round. Nobody should lose to that. */
    fun onAsleep() { marks.clear(); if (phase in PLAYING) toReferee(msg("asleep")) }

    companion object {
        private const val HOST = "host"
        const val OUTLAW = "outlaw"
        const val TICK = 1000L
        const val MIN_WAIT = 5000L
        const val CASH_NEEDED = 15
        const val FATE_MS = 1700L
        const val NEXT_MS = 6500L
        private val PLAYING = setOf(Phase.MARK, Phase.LOWER, Phase.READY, Phase.WAIT, Phase.LIVE)
        val FAKES = listOf(Sound.FAKE_LOW, Sound.FAKE_DULL, Sound.CROW, Sound.TWIG, Sound.HIT)

        fun seconds(ms: Long) = "%.2f seconds".format(ms / 1000.0)
        fun degrees(tilt: Double) = abs(tilt).roundToInt().let { if (it == 1) "1 degree" else "$it degrees" }
    }
}
