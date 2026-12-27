package com.yaqzans.phoneduel

import com.yaqzans.phoneduel.core.Fate
import com.yaqzans.phoneduel.core.Draw
import com.yaqzans.phoneduel.core.Game
import com.yaqzans.phoneduel.core.Mode
import com.yaqzans.phoneduel.core.Outlaw
import com.yaqzans.phoneduel.core.Tuning
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// The looks. Each owns certain screens:
//   cylinder  the home menu, the mode menu, and the gun in your hand
//   stare     getting ready, and who died
//   saloon    where people join
//   poster    outlaws, and announcing what you did wrong
//   noon      the slow motion replay
//   paper     the end of the match

private const val INK = 0xFF1B1A1F.toInt()
private const val CREAM = 0xFFFFF3E2.toInt()
private const val ORANGE = 0xFFFF5B2E.toInt()
private const val BRASS = 0xFFF2BE4B.toInt()
private const val BRASS_DARK = 0xFFB97E1C.toInt()
private const val STEEL = 0xFF3A3842.toInt()
private const val HOLE = 0xFF0C0B0F.toInt()
private const val BLACK = 0xFF0D0D0D.toInt()
private const val YELLOW = 0xFFF3E300.toInt()
private const val RED = 0xFFE5261F.toInt()
private const val WHITE = 0xFFFFFFFF.toInt()
private const val STOCK = 0xFFFFC91F.toInt()
private const val PRINT = 0xFF17120F.toInt()
private const val PRINT_RED = 0xFFD3202A.toInt()
private const val GLASS = 0xFF0D3B34.toInt()
private const val GOLD = 0xFFEDB84A.toInt()
private const val SIGN_RED = 0xFFC93A2B.toInt()
private const val PAPER = 0xFFECECE6.toInt()
private const val NEWS = 0xFF161616.toInt()

private fun ease(t: Float) = 1 - (1 - t.coerceIn(0f, 1f)).let { it * it * it }

/** Buttons give a little under the finger. */
private inline fun Pen.press(tap: Tap, draw: () -> Unit) {
    val s = if (pressed == tap.label) 0.94f else 1f
    val cx = tap.x + tap.w / 2
    val cy = tap.y + tap.h / 2
    at(cx, cy, 0f, s) { c.translate(-cx, -cy); draw() }
}

// ------------------------------------------------------------------ cylinder

private enum class Chamber { LIVE, SPENT, EMPTY }

private val NOTHING: (Int, Float, Float) -> Unit = { _, _, _ -> }

/** [turn] is in chambers: 1 = one click round. */
private fun Pen.cylinder(cx: Float, cy: Float, turn: Float, behind: Int, chamber: (Int) -> Chamber, on: (Int, Float, Float) -> Unit = NOTHING) {
    if (on === NOTHING) mark("[cylinder]", cx - 166, cy - 166, cx + 166, cy + 166)
    circle(cx, cy, 166f, INK)
    for (i in 0 until 6) {
        val a = (-60 + 60 * (i - turn)) * PI / 180
        circle(cx + 176 * cos(a).toFloat(), cy + 176 * sin(a).toFloat(), 26f, behind)
    }
    for (i in 0 until 6) {
        val a = (-90 + 60 * (i - turn)) * PI / 180
        val x = cx + 100 * cos(a).toFloat()
        val y = cy + 100 * sin(a).toFloat()
        when (chamber(i)) {
            Chamber.EMPTY -> { circle(x, y, 44f, STEEL); circle(x, y, 36f, HOLE) }
            Chamber.LIVE -> { circle(x, y, 44f, BRASS); circle(x, y, 36f, BRASS_DARK); circle(x, y, 33f, BRASS) }
            Chamber.SPENT -> { circle(x, y, 44f, STEEL); circle(x, y, 36f, BRASS_DARK); circle(x, y, 33f, 0xFF6E4C14.toInt()); circle(x, y, 9f, HOLE) }
        }
        on(i, x, y)
    }
    circle(cx, cy, 24f, STEEL)
    circle(cx, cy, 9f, INK)
}

/** Puts each tap back on its bullet after a spin. */
private fun follow(s: Spinner, spots: Map<Int, Tap>) = spots.forEach { (i, tap) ->
    val a = (-90 + 60 * (i - s.turn)) * PI / 180
    tap.x = s.cx + 100 * cos(a).toFloat() - tap.w / 2
    tap.y = s.cy + 100 * sin(a).toFloat() - tap.h / 2
}

class HomeScene(private val note: String, start: () -> Unit, join: () -> Unit, alone: () -> Unit, name: Field) : Scene("Phone duel. $note") {
    override val home = true
    override val intro = 0.9f
    private val spots = mapOf(0 to Tap("Start a duel", 126f, 290f, 108f, 100f, start), 2 to Tap("Join a duel", 213f, 440f, 108f, 100f, join),
        4 to Tap("Hunt outlaws", 39f, 440f, 108f, 100f, alone))
    override val spinner = Spinner(180f, 440f)
    override fun settled() = follow(spinner, spots)
    init { taps += spots.values; field = name; settled() }

    override fun draw(p: Pen, t: Float) = with(p) {
        fill(ORANGE)
        block(26f, 58f, 308f, 78f, "PHONE", Type.ANTON, INK)
        block(26f, 150f, 308f, 78f, "DUEL", Type.ANTON, CREAM)
        val turn = (1 - ease(t / 0.9f)) * 5
        cylinder(180f, 440f, turn + spinner.turn, ORANGE, { if (it % 2 == 0) Chamber.LIVE else Chamber.EMPTY }) { i, x, y ->
            val tap = spots[i] ?: return@cylinder
            if (pressed == tap.label) circle(x, y, 33f, CREAM)
            val (big, small) = when (i) { 0 -> "START" to "A DUEL"; 2 -> "JOIN" to "A DUEL"; else -> "HUNT" to "OUTLAWS" }
            text(x, y + 1, 21f, big, Type.ANTON, INK, 60f)
            text(x, y + 19, 14f, small, Type.ANTON, INK, 56f)
        }
        if (note.isEmpty()) text(180f, 658f, 26f, "PICK A BULLET", Type.ANTON, INK)
        else para(180f, 646f, 20f, note, Type.ANTON, INK, 310f)
        text(180f, 696f, 17f, "TAP TO CHANGE YOUR NAME", Type.ANTON, INK)
        rect(80f, 744f, 200f, 3f, CREAM)
        Unit
    }
}

/** Six games, six chambers. The one on top says what it is, and nothing starts before Play. Everybody in the duel sees it and can turn it. */
class ModeScene(pick: (Mode) -> Unit, knockout: Boolean?, flip: () -> Unit, back: Pair<String, () -> Unit>, start: Int = 0) : Scene("Pick a game") {
    override val intro = 0.7f
    private val modes = Mode.entries
    override val spinner = Spinner(180f, 346f, start)
    private val spots = modes.mapIndexed { i, m -> Tap("${m.title}. ${m.about}", 0f, 0f, 96f, 96f) { spinner.bring(i) } }
    override fun settled() = follow(spinner, spots.withIndex().associate { it.index to it.value })
    private val play = Tap("Play", 50f, 624f, 260f, 62f) { if (!deciding) pick(modes[spinner.top]) }
    private val rule = knockout?.let { Tap(ruleName(it), 26f, 706f, 196f, 46f, flip) }
    private fun ruleName(knockout: Boolean) = if (knockout) "Last one standing" else "First to 3"
    /** True if that was news. */
    fun rule(knockout: Boolean?): Boolean {
        val name = ruleName(knockout ?: return false)
        if (rule == null || rule.label == name) return false
        rule.label = name
        return true
    }
    /** Who else is turning it. */
    var mover = ""
    private val leaving = Tap(back.first, if (rule == null) 100f else 234f, 706f, if (rule == null) 160f else 100f, 46f, back.second)
    /** Flick it hard and it chooses for you. */
    private val deciding get() = spinner.spun && spinner.moving
    init { settled(); taps += spots; taps += play; rule?.let { taps += it }; taps += leaving }
    override fun draw(p: Pen, t: Float) = with(p) {
        fill(ORANGE)
        val m = modes[spinner.top]
        text(180f, 64f, 17f, if (spinner.led && mover.isNotEmpty()) "${mover.uppercase()} IS TURNING IT" else if (rule == null) "YOU CAN BOTH TAP, SPIN AND PLAY" else "EVERYBODY CAN TAP, SPIN AND PLAY", Type.ANTON, INK)
        block(26f, 74f, 308f, 64f, if (deciding) "FATE DECIDES" else m.title.uppercase(), Type.ANTON, CREAM)
        path("M168,148 h24 l-12,18Z", CREAM)
        cylinder(180f, 346f, (1 - ease(t / 0.7f)) * -4 + spinner.turn, ORANGE, { Chamber.LIVE }) { i, x, y ->
            if (pressed == spots[i].label || i == spinner.top && !deciding) circle(x, y, 33f, CREAM)
            val w = modes[i].title.uppercase().split(" ")
            if (w.size == 1) text(x, y + 7, 19f, w[0], Type.ANTON, INK, 62f)
            else { text(x, y, 20f, w[0], Type.ANTON, INK, 58f); text(x, y + 20, 20f, w[1], Type.ANTON, INK, 58f) }
        }
        if (!deciding) para(180f, 546f, 21f, m.about, Type.ANTON, INK, 316f)
        press(play) {
            rect(play.x, play.y, play.w, play.h, INK, 16f)
            text(180f, play.y + 43, 33f, "PLAY", Type.ANTON, if (deciding) BRASS_DARK else CREAM)
        }
        if (rule != null) press(rule) {
            rect(rule.x, rule.y, rule.w, rule.h, CREAM, 23f)
            text(rule.x + rule.w / 2, rule.y + 31, 20f, rule.label.uppercase(), Type.ANTON, INK, 172f)
        }
        press(leaving) { text(leaving.x + leaving.w / 2, 737f, 24f, leaving.label.uppercase(), Type.ANTON, CREAM) }
    }
}

/** The gun in your hand. The round on top is the next one to fire. */
class GunScene(private val big: String, private val small: String, bullets: Int?, private val justFired: Boolean) : Scene("$big. $small") {
    override val holdToQuit = true
    override val intro = 0.3f
    private val used = Tuning.BULLETS - (bullets ?: Tuning.BULLETS)
    override fun draw(p: Pen, t: Float) = with(p) {
        val back = if (justFired && t < 0.07f) CREAM else ORANGE
        fill(back)
        val kick = if (justFired) exp(-t * 14) * sin(t * 60) * 7 else 0f
        at(kick, 0f) {
            block(26f, 62f, 308f, 172f, big, Type.ANTON, INK)
            val turn = if (justFired) used - 1 + ease(t / 0.25f) else used.toFloat()
            cylinder(180f, 460f, turn, back, { if (it < used) Chamber.SPENT else Chamber.LIVE })
            path("M166,262 h28 l-14,21Z", CREAM)
            if (small.isNotEmpty()) para(180f, 690f, 30f, small.uppercase(), Type.ANTON, CREAM, 310f)
        }
    }
}

// ------------------------------------------------------------------ stare

private class Eyes(val skin: Int, val line: Int, val iris: Int, val brow: Int)
private val MINE = Eyes(0xFFD98B52.toInt(), 0xFF4A1D10.toInt(), 0xFF3E7C6B.toInt(), 0xFF2A120B.toInt())
private val THEIRS = Eyes(0xFF8C4B2E.toInt(), 0xFF2A0F08.toInt(), 0xFFC98B1E.toInt(), 0xFF120605.toInt())

/** A strip of face. [shutL] and [shutR]: 0 is wide open, 1 is closed. */
private fun Pen.eyes(y0: Float, y1: Float, mid: Float, e: Eyes, shutL: Float, shutR: Float, look: Float = 0f) {
    mark("[eyes]", 0f, y0, 360f, y1)
    band(y0, y1, e.skin)
    for (side in 0..1) {
        val shut = if (side == 0) shutL else shutR
        at(if (side == 0) 95f else 265f, mid, 0f, if (side == 0) 1f else -1f, 1f) {
            at(0f, 0f, 0f, 1f, 1 - shut * 0.9f) {
                path("M-52,4 Q-20,-20 34,-6 L48,6 Q0,24 -52,4Z", WHITE)
                val x = 2 + look * (if (side == 0) 1 else -1)
                circle(x, 0f, 13f, e.iris)
                circle(x, 0f, 6f, 0xFF111111.toInt())
                path("M-58,4 Q-20,-30 40,-10 L52,8 L36,-3 Q-18,-16 -58,4Z", e.line)
            }
            path("M-46,20 Q0,36 44,16", e.line, 3f)
            path("M-70,-4 l-16,-8 M-70,6 l-18,0 M-70,16 l-15,8", e.line, 3f)
            at(0f, shut * 9) { path("M-64,-26 Q-10,-50 52,-14 L50,-2 Q-10,-32 -62,-12Z", e.brow) }
        }
    }
    c.save()
    c.clipRect(left, y0, right, y1)
    path("M168,${mid - 8} L160,${mid + 90} M192,${mid - 8} L200,${mid + 90}", e.line, 3f)
    c.restore()
}

private fun Pen.crossed(y0: Float, y1: Float, e: Eyes, t: Float) {
    mark("[eyes]", 0f, y0, 360f, y1)
    band(y0, y1, e.skin)
    val mid = (y0 + y1) / 2
    for ((i, x) in listOf(95f, 265f).withIndex()) {
        val a = ease((t - 0.15f - i * 0.12f) / 0.15f) * 26
        if (a > 0) path("M${x - a},${mid - a} L${x + a},${mid + a} M${x + a},${mid - a} L${x - a},${mid + a}", e.line, 11f)
    }
}

/** Somebody in a duel, seen from the side, facing right. Their arm follows the real phone. */
private fun Pen.duelist(x: Float, y: Float, size: Float, color: Int, tilt: Float, flip: Boolean = false, fallen: Float = 0f, flash: Int? = null) =
    at(x, y - 16 * fallen, (if (flip) -84 else 84) * fallen, if (flip) -size else size, size) {
        path(HAT, color); rect(-7f, -86f, 14f, 14f, color, 4f); path(COAT, color); path(LEGS, color); path(ARM, color)
        at(9f, -68f, -tilt) {
            rect(-4f, -5f, 38f, 9f, color, 4f)
            rect(31f, -8f, 19f, 8f, color, 2f)
            if (flash != null) path("M54,-4 L62,-14 L63,-7 L76,-12 L69,-4 L78,3 L64,1 L62,9Z", flash)
        }
    }

/** The one picture that explains the whole game: arm down, bell, arm up and press. */
private fun Pen.howToDraw(cx: Float, cy: Float, ink: Int, hot: Int, sign: String = "BELL") = at(cx, cy) {
    mark("[how to draw]", -140f, -70f, 150f, 74f)
    duelist(-86f, 50f, 1.1f, ink, -86f)
    duelist(56f, 50f, 1.1f, ink, 0f, flash = hot)
    path("M-34,-8 H14 M4,-18 L15,-8 L4,2", hot, 5f)
    text(-86f, 72f, 16f, "ARM DOWN", Type.ANTON, ink)
    text(-10f, -26f, 16f, sign, Type.ANTON, hot)
    text(66f, 72f, 16f, "UP AND PRESS", Type.ANTON, ink)
}

private fun blink(t: Float, every: Float, at: Float) = max(0f, 1 - kotlin.math.abs((t + every - at) % every - 0.12f) / 0.12f)

/** Once per match: point at them. After that, direction counts. */
class MarkScene(private val who: String, private val small: String) : Scene("Point at $who and press volume. $small") {
    override val moves = true
    override fun draw(p: Pen, t: Float) = with(p) {
        fill(BLACK)
        val squint = 0.3f + 0.1f * sin(t * 1.3f)
        eyes(top - 1, 178f, 116f, THEIRS, squint, squint, 6 * sin(t * 0.7f))
        text(180f, 218f, 34f, "POINT AT", Type.BOWLBY, WHITE)
        block(26f, 234f, 308f, 74f, who, Type.BOWLBY, YELLOW)
        mark("[pointing]", 30f, 398f, 330f, 560f)
        duelist(86f, 548f, 1.9f, CREAM, 2f + 2 * sin(t * 2))
        duelist(300f, 548f, 1.3f, YELLOW, -86f, flip = true)
        path("M196,418 H244 M234,408 L245,418 L234,428", YELLOW, 4f)
        text(206f, 382f, 17f, "CAMERA END FORWARD", Type.ANTON, CREAM, 150f)
        text(180f, 598f, 25f, "THEN PRESS VOLUME", Type.BOWLBY, YELLOW, 316f)
        fitPara(180f, 636f, 19f, 110f, small, Type.BOWLBY, WHITE, 318f)
    }
}

/** Before every round: which game it is, and get your arm down. */
class ReadyScene(private val title: String, private val rule: String) : Scene("$title. $rule Drop your arm to start.") {
    override val moves = true
    override fun draw(p: Pen, t: Float) = with(p) {
        fill(BLACK)
        val squint = 0.35f + 0.12f * sin(t * 1.3f)
        eyes(top - 1, 178f, 116f, MINE, squint, squint)
        eyes(186f, 300f, 252f, THEIRS, max(0.25f, blink(t, 5.3f, 2f)), max(0.25f, blink(t, 5.3f, 2f)), 6 * sin(t * 0.7f))
        block(26f, 322f, 308f, 74f, title.uppercase(), Type.BOWLBY, YELLOW)
        val after = para(180f, 428f, 19f, rule, Type.BOWLBY, WHITE, 318f, 1.3f)
        howToDraw(180f, max(588f, after + 74), CREAM, YELLOW, when (title) { Mode.STANDOFF.title -> "CLOCK"; Mode.NOON.title -> "7TH"; else -> "BELL" })
        text(180f, 734f, 24f, "DROP YOUR ARM TO START", Type.BOWLBY, YELLOW, 316f)
        text(180f, 760f, 15f, "MOVED? PRESS VOLUME TO POINT AGAIN", Type.ANTON, CREAM, 316f)
    }
}

/** Goes into the pocket, so it is nearly all black. */
class DarkScene(private val big: String, private val small: String, private val bullets: Int?) : Scene("$big. $small") {
    override val holdToQuit = true
    override fun draw(p: Pen, t: Float) = with(p) {
        fill(BLACK)
        eyes(250f, 350f, 306f, Eyes(0xFF3A1D10.toInt(), BLACK, 0xFF7A5A12.toInt(), BLACK), 0.55f, 0.55f)
        text(180f, 216f, 60f, big, Type.BOWLBY, YELLOW)
        para(180f, 410f, 20f, small, Type.BOWLBY, WHITE, 310f, 1.35f)
        bullets?.let { n -> for (i in 0 until Tuning.BULLETS) circle(80f + 40 * i, 560f, 13f, if (i < n) BRASS else STEEL, if (i < n) 0f else 3f) }
        Unit
    }
}

/** End of a round. Red on black or black on yellow, so it reads from across the room. */
class FateScene(private val fate: Fate, private val big: String, private val small: String) : Scene("$big. $small") {
    override val moves = true
    override fun draw(p: Pen, t: Float) = with(p) {
        val won = fate == Fate.WIN
        fill(if (won) YELLOW else BLACK)
        if (fate == Fate.BOTH) crossed(top - 1, 214f, THEIRS, t)
        else {
            // The winner is pleased with themselves.
            val wink = if (won) max(0.2f, blink(t, 2.6f, 0.7f)) else 0.3f
            eyes(top - 1, 214f, 140f, if (won) MINE else THEIRS, wink, if (won) 0.2f else 0.3f)
        }
        val words = big.split(" ")
        val ink = when (fate) { Fate.WIN -> BLACK; Fate.NOBODY -> WHITE; else -> RED }
        if (words.size == 1) block(20f, 240f, 320f, 176f, big, Type.BOWLBY, ink)
        else words.forEachIndexed { i, w -> block(20f, 240f + i * 92, 320f, 82f, w, Type.BOWLBY, ink) }
        when (fate) {
            Fate.NOBODY -> eyes(440f, 600f, 526f, MINE, 0.1f, 0.1f, 8 * sin(t * 2))
            else -> crossed(440f, 600f, if (won) THEIRS else MINE, t)
        }
        fitPara(180f, 646f, 24f, 116f, small, Type.BOWLBY, if (won) BLACK else WHITE, 320f)
        Unit
    }
}

// ------------------------------------------------------------------ saloon

private const val WOOD = 0xFF7A3B22.toInt()
private const val WOOD_DARK = 0xFF532413.toInt()
private const val WOOD_LIGHT = 0xFFB0602F.toInt()
private const val GLASS_DARK = 0xFF0A2F2A.toInt()
private const val NIGHT = 0xFF1B2145.toInt()
private const val LAMP = 0xFFFFD166.toInt()

private class Regular(val skin: Int, val coat: Int, val hat: Int, val band: Int, val hair: Int)
private val REGULARS = listOf(
    Regular(0xFFD98B52.toInt(), 0xFFFF5B2E.toInt(), INK, BRASS, 0xFF2A120B.toInt()),
    Regular(0xFF8C4B2E.toInt(), 0xFFF2BE4B.toInt(), 0xFFFFF3E2.toInt(), 0xFFC93A2B.toInt(), 0xFF120605.toInt()),
    Regular(0xFFE9B07A.toInt(), 0xFF5E8FA8.toInt(), 0xFF7A3B22.toInt(), LAMP, 0xFFC4541C.toInt()),
    Regular(0xFFC67A48.toInt(), 0xFFC93A2B.toInt(), 0xFFB9A27C.toInt(), INK, 0xFFE8E2D6.toInt()),
    Regular(0xFF6E3A24.toInt(), 0xFFE9DCC0.toInt(), 0xFFC93A2B.toInt(), CREAM, 0xFF120605.toInt()),
    Regular(0xFFF0C091.toInt(), 0xFF6B4A7D.toInt(), 0xFF2F4B3A.toInt(), LAMP, 0xFF5B2A14.toInt()),
)

/** Somebody at the bar, from the chest up. 0,0 is the middle of the bar edge in front of them. */
private fun Pen.regular(who: Int, x: Float, y: Float, size: Float, t: Float, host: Boolean) = at(x, y, 0f, size) {
    val r = REGULARS[who % REGULARS.size]
    val shut = blink(t, 3.7f + who * 0.6f, 1f + who * 0.8f)
    at(0f, 0f, 1.2f * sin(t * 0.9f + who * 2)) {
        if (who % 6 == 1 || who % 6 == 5) path("M-36,-140 C-50,-110 -46,-80 -40,-58 H40 C46,-80 50,-110 36,-140Z", r.hair) // long hair
        path("M-92,4 L-80,-56 Q-60,-82 -26,-88 L26,-88 Q60,-82 80,-56 L92,4Z", r.coat)
        path("M-26,-88 L0,-44 L26,-88Z", CREAM)
        rect(-14f, -104f, 28f, 26f, r.skin, 6f)
        path("M-30,-92 Q0,-70 30,-92 L22,-74 L6,-66 L12,-46 L0,-54 L-12,-46 L-6,-66 L-22,-74Z", r.band) // neckerchief
        rect(-32f, -156f, 64f, 66f, r.skin, 24f)
        for (e in intArrayOf(-1, 1)) at(e * 14f, -126f, 0f, 1f, 1 - 0.9f * shut) { circle(0f, 0f, 4.5f, INK) }
        path("M-24,-137 L-7,-134 M24,-137 L7,-134", r.hair, 4.5f)
        when (who % 6) {
            0 -> path("M-26,-104 Q-12,-118 0,-108 Q12,-118 26,-104 Q12,-101 0,-104 Q-12,-101 -26,-104Z", r.hair)
            1 -> path("M-9,-106 Q0,-99 10,-107", INK, 3.5f)
            2 -> { path("M-32,-122 C-34,-84 -18,-76 0,-76 C18,-76 34,-84 32,-122 C24,-108 12,-114 0,-114 C-12,-114 -24,-108 -32,-122Z", r.hair); path("M-7,-102 H7", CREAM, 3.5f) }
            3 -> { path("M-34,-114 L34,-114 L22,-88 L0,-74 L-22,-88Z", INK); path("M-20,-104 h2 M-2,-100 h2 M16,-104 h2 M-10,-92 h2 M8,-92 h2", CREAM, 3.5f) }
            4 -> { path("M-34,-142 L30,-116", INK, 3.5f); circle(-14f, -127f, 9f, INK); path("M-8,-104 H10", INK, 3.5f); path("M2,-110 l0,12", INK, 2.5f) }
            else -> { circle(-14f, -126f, 10f, INK, 3f); circle(14f, -126f, 10f, INK, 3f); path("M-4,-126 H4", INK, 3f); path("M-8,-104 Q0,-100 8,-104", INK, 3.5f) }
        }
        path("M-84,-150 Q0,-126 84,-150 Q92,-168 72,-165 L45,-167 L36,-212 Q0,-196 -36,-212 L-45,-167 L-72,-165 Q-92,-168 -84,-150Z", r.hat)
        path("M-44,-170 Q0,-160 44,-170 L42,-181 Q0,-171 -42,-181Z", r.band)
        if (host) at(48f, -44f, 0f, 0.7f) { path("M0,-20 L6,-7 L20,-6 L9,3 L13,17 L0,9 L-13,17 L-9,3 L-20,-6 L-6,-7Z", if (r.coat == BRASS) INK else LAMP) }
    }
}

/** Nobody here yet. */
private fun Pen.stool(x: Float, y: Float, size: Float, t: Float) = at(x, y, 0f, size) {
    val up = 3 * sin(t * 2)
    path("M-84,${-150 + up} Q0,${-126 + up} 84,${-150 + up} Q92,${-168 + up} 72,${-165 + up} L45,${-167 + up} L36,${-212 + up} Q0,${-196 + up} -36,${-212 + up} L-45,${-167 + up} L-72,${-165 + up} Q-92,${-168 + up} -84,${-150 + up}Z", GOLD, 4f, 11f)
    path("M-80,4 L-70,-52 Q-54,-78 -24,-84 M80,4 L70,-52 Q54,-78 24,-84 M-32,-140 V-112 Q-30,-88 0,-88 Q30,-88 32,-112 V-140", GOLD, 4f, 11f)
    text(0f, -96f, 44f, "?", Type.BEVAN, GOLD)
}

private fun Pen.bottles(y: Float) {
    mark("[bottles]", 24f, y - 62, 336f, y + 7)
    val colours = intArrayOf(SIGN_RED, BRASS, 0xFF5E8FA8.toInt(), CREAM, ORANGE)
    for (i in 0 until 11) {
        val x = 40f + i * 28
        val c0 = colours[(i * 3 + i / 4) % 5]
        when (i % 3) {
            0 -> { path("M${x - 9},$y V${y - 32} Q${x - 9},${y - 40} ${x - 4},${y - 43} V${y - 58} H${x + 4} V${y - 43} Q${x + 9},${y - 40} ${x + 9},${y - 32} V${y}Z", c0); rect(x - 9, y - 27, 18f, 13f, INK) }
            1 -> { circle(x, y - 14, 14f, c0); rect(x - 4, y - 42, 8f, 20f, c0); rect(x - 6, y - 48, 12f, 7f, WOOD_LIGHT) }
            else -> { rect(x - 8, y - 36, 16f, 36f, c0, 3f); rect(x - 4, y - 50, 8f, 15f, c0); rect(x - 8, y - 24, 16f, 9f, GLASS_DARK) }
        }
    }
    rect(24f, y, 312f, 7f, WOOD_LIGHT)
}

private fun Pen.shaded(face: Int, draw: (Int) -> Unit) {
    for (d in 5 downTo 1) at(d.toFloat(), d.toFloat()) { draw(SIGN_RED) }
    draw(face)
}

/** The bar. Everyone who joins walks up to it. */
class SaloonScene(private val owner: String, private val people: List<String>, private val note: String, private val hint: String,
                  choices: List<Pair<String, () -> Unit>>, leave: Pair<String, () -> Unit>) : Scene("$owner's saloon. ${people.joinToString()}. $note $hint") {
    override val moves = true
    private val plaques = choices.mapIndexed { i, (label, act) -> Tap(label, 30f, 602f + 60f * i, 300f, 52f, act) }
    private val leaving = Tap(leave.first, 100f, 726f, 160f, 44f, leave.second)
    init { taps += plaques; taps += leaving }

    override fun draw(p: Pen, t: Float) = with(p) {
        fill(GLASS)
        var x = left - left % 30 - 30
        while (x < right) { rect(x, top, 15f, bottom - top, GLASS_DARK); x += 30 }

        // The sign has just been bumped by somebody walking in.
        at(180f, top, 3.5f * exp(-t * 2.2f) * cos(t * 7)) {
            c.translate(-180f, -top)
            path("M70,$top V60 M290,$top V60", BRASS_DARK, 4f)
            rect(24f, 48f, 312f, 176f, WOOD_DARK, 14f)
            rect(31f, 55f, 298f, 162f, GOLD, 9f, 2.5f)
            for ((bx, by) in listOf(42f to 66f, 318f to 66f, 42f to 206f, 318f to 206f)) circle(bx, by, 4f, GOLD)
            at(176f, 116f, -4f) { shaded(CREAM) { text(0f, 0f, 58f, "$owner's", Type.SCRIPT, it, 236f) } }
            shaded(GOLD) { block(56f, 146f, 244f, 56f, "SALOON", Type.BEVAN, it) }
        }

        if (note.isEmpty()) bottles(308f)
        else { // chalkboard over the shelf
            rect(34f, 236f, 292f, 78f, WOOD_LIGHT, 5f)
            rect(40f, 242f, 280f, 66f, INK, 2f)
            val size = if (height(18f, note, Type.OLD, 262f) <= 52) 18f else 15f
            fitPara(180f, 275 - height(size, note, Type.OLD, 262f) / 2 + size, size, 62f, note, Type.OLD, CREAM, 262f)
        }

        val rows = (people.size + 2) / 3
        val bar = if (plaques.isEmpty()) 616f - 32 * rows else 506f
        val n = max(2, people.size)
        mark("[people]", 10f, 326f, 350f, bar)
        if (n <= 3) {
            val size = min((bar - 330) / 216, 330f / n / if (n == 2) 180 else 140)
            // Middle one last, so nobody's face ends up behind a hat brim.
            for (i in listOf(0, 2, 1).filter { it < n }) {
                val px = 180 + (i - (n - 1) / 2f) * 330 / n
                if (i < people.size) regular(i, px, bar, size, t, i == 0) else stool(px, bar, size, t)
            }
        } else {
            // Two rows, like a team photo. The front row stands in the gaps when there are any.
            val size = min(0.72f, (bar - 330) / 318)
            for (i in 0 until 3) regular(i, 70f + i * 110, bar - 104 * size, size, t, i == 0)
            for (i in 3 until n) regular(i, 180 + (i - 3 - (n - 4) / 2f) * 110, bar, size, t, false)
        }

        band(bar, bottom + 1, WOOD)
        band(bar, bar + 14, WOOD_LIGHT)
        band(bar + 14, bar + 19, WOOD_DARK)
        // A glass each.
        for (i in 0 until min(3, n)) at(180 + (i - (min(3, n) - 1) / 2f) * 330 / min(3, n) + 44, bar + 5) { path("M-9,-22 H9 L7,0 H-7Z", CREAM); path("M-8,-13 H8 L7,0 H-7Z", BRASS_DARK) }

        people.forEachIndexed { i, name ->
            val inRow = if (n <= 3) n else if (i < 3) 3 else n - 3
            val w = 324f / max(inRow, if (n > 3) 3 else 2)
            val cx = 180 + ((i % 3) - (inRow - 1) / 2f) * w
            val y = bar + 27 + (i / 3) * 32
            rect(cx - w / 2 + 3, y, w - 6, 28f, BRASS, 4f)
            text(cx, y + 21, 19f, name.uppercase(), Type.ANTON, INK, w - 18)
        }
        if (hint.isNotEmpty()) text(180f, bar + 62 + rows * 32, 21f, hint, Type.BEVAN, CREAM, 308f)
        plaques.forEachIndexed { i, b -> press(b) {
            rect(b.x, b.y + 4, b.w, b.h, WOOD_DARK, 8f)
            rect(b.x, b.y, b.w, b.h, if (pressed == b.label) CREAM else if (i == 0) ORANGE else CREAM, 8f)
            text(180f, b.y + 35, 23f, b.label, Type.BEVAN, INK, 270f)
        } }
        press(leaving) { text(180f, 755f, 19f, leaving.label, Type.BEVAN, CREAM) }
    }
}

/** The street outside, at night. Every duel you can join hangs out a sign. */
class StreetScene(private val script: String, private val slab: String, private val small: String,
                  hosts: List<Pair<String, () -> Unit>>, back: Pair<String, () -> Unit>, private val knocking: Boolean = false) : Scene("$script $slab. $small") {
    override val moves = true
    private val ground = if (hosts.isEmpty()) 590f else min(590f, 706f - 58f * hosts.size)
    private val signs = hosts.mapIndexed { i, (label, act) -> Tap(label, 36f, ground + 18 + 58f * i, 288f, 50f, act) }
    private val leaving = Tap(back.first, 100f, 726f, 160f, 44f, back.second)
    init { taps += signs; taps += leaving }

    override fun draw(p: Pen, t: Float) = with(p) {
        fill(NIGHT)
        circle(312f, 74f, 30f, CREAM)
        circle(300f, 66f, 27f, NIGHT)
        for (i in 0 until 14) circle((i * 97 + 23) % 360f, 40f + (i * 53) % 110, if ((t * 1.3f + i).toInt() % 7 == 0) 2.6f else 1.6f, CREAM)
        val s = ground / 590
        at(180f, ground, 0f, s) { c.translate(-180f, -590f); front(t) }
        band(ground, bottom + 1, WOOD_DARK)
        band(ground, ground + 8, WOOD_LIGHT)
        if (signs.isEmpty()) fitPara(180f, ground + 42, 20f, 100f, small, Type.OLD, CREAM, 310f)
        for (b in signs) press(b) {
            rect(b.x, b.y + 4, b.w, b.h, INK, 6f)
            rect(b.x, b.y, b.w, b.h, if (pressed == b.label) CREAM else ORANGE, 6f)
            circle(b.x + 14, b.y + 25, 4f, INK)
            circle(b.x + b.w - 14, b.y + 25, 4f, INK)
            text(180f, b.y + 34, 23f, b.label, Type.BEVAN, INK, 240f)
        }
        press(leaving) { text(180f, 755f, 19f, leaving.label, Type.BEVAN, CREAM) }
    }

    private fun Pen.front(t: Float) {
        // building and its tall false front
        rect(28f, 318f, 304f, 272f, WOOD)
        for (i in 0 until 9) rect(28f, 346f + i * 28, 304f, 3f, WOOD_DARK)
        path("M34,300 V150 H74 V128 H112 Q180,72 248,128 H286 V150 H326 V300Z", SIGN_RED)
        path("M26,152 V138 H66 V116 H108 Q180,56 252,116 H294 V138 H334 V152 H282 V130 H246 Q180,76 114,130 H78 V152Z", CREAM)
        at(180f, 176f, -4f) { text(0f, 0f, 56f, script, Type.SCRIPT, CREAM, 220f) }
        block(58f, 200f, 244f, 76f, slab, Type.BEVAN, LAMP)
        // awning
        for (i in 0 until 10) path("M${20 + i * 32},292 H${52 + i * 32} V326 A16,14 0 0 1 ${20 + i * 32},326Z", if (i % 2 == 0) CREAM else ORANGE)
        // windows with company
        for (side in 0..1) {
            val x = if (side == 0) 44f else 244f
            rect(x, 372f, 72f, 116f, WOOD_DARK, 3f)
            rect(x + 6, 378f, 60f, 104f, LAMP)
            c.save()
            c.clipRect(x + 6, 378f, x + 66, 482f)
            val drift = 7 * sin(t * 0.6f + side * 2)
            gunslinger(x + 36 + drift, 548f, 1.35f, WOOD_DARK)
            c.restore()
            rect(x + 34, 378f, 4f, 104f, WOOD_DARK)
            rect(x - 5, 486f, 82f, 8f, CREAM)
        }
        // doorway
        rect(126f, 368f, 108f, 222f, WOOD_DARK)
        rect(133f, 376f, 94f, 214f, LAMP)
        val swing = if (knocking) 0.07f * sin(t * 22) * max(0f, sin(t * 4)) else 0.10f * exp(-t * 1.2f) * cos(t * 5)
        for (side in intArrayOf(-1, 1)) at(180f + side * 47, 498f, 0f, -side * (0.56f + swing), 0.82f) {
            path("M0,-86 C30,-86 52,-74 82,-48 V78 H0Z", SIGN_RED)
            path("M12,-66 C34,-66 50,-56 70,-38 V-6 H12Z M12,8 H70 V66 H12Z", WOOD_DARK)
            for (i in 0..4) rect(14f, 14f + i * 10, 54f, 5f, SIGN_RED)
            for (i in 0..2) rect(14f, -36f + i * 10, 54f, 5f, SIGN_RED)
        }
        // porch posts and a lantern
        for (x in floatArrayOf(22f, 326f)) rect(x, 326f, 12f, 264f, CREAM)
        at(180f, 334f, 5 * sin(t * 1.6f)) { path("M0,-6 V8", INK, 3f); path("M-9,8 H9 L12,30 H-12Z", LAMP); rect(-11f, 5f, 22f, 5f, INK); rect(-13f, 29f, 26f, 5f, INK) }
    }
}

// ------------------------------------------------------------------ poster

private fun Pen.rule(y: Float) { rect(24f, y, 312f, 5f, PRINT); rect(24f, y + 9, 312f, 2f, PRINT) }

/** Woodcuts for the bottom of a poster. Drawn around 0,0, about 200 tall. */
private fun Pen.woodcut(about: String) {
    mark("[woodcut]", -104f, -100f, 104f, 100f)
    when (about) {
        "OW, MY FOOT" -> {
            path("M-46,-96 H26 L20,-6 C44,14 92,16 104,40 L106,62 H-10 L-14,50 L-26,50 L-28,70 H-56 L-54,20 C-62,-20 -44,-50 -46,-96Z", PRINT)
            path("M-38,-78 H16 M-36,-66 H15 M-30,-40 C-10,-20 -6,-60 8,-34 M-34,-20 C-12,0 -8,-40 8,-14", STOCK, 4f)
            circle(-64f, 38f, 13f, PRINT_RED, 5f)
            circle(58f, 30f, 11f, STOCK)
            path("M58,8 V-26 M76,14 L98,-14 M40,12 L30,-6", PRINT_RED, 7f)
        }
        "TOO SOON" -> { // chicken
            path("M-92,-30 C-70,-20 -56,-2 -30,-2 C-4,-2 6,-26 14,-52 C20,-78 54,-80 62,-54 C70,-20 66,60 -4,62 C-62,62 -88,20 -92,-30Z", PRINT)
            path("M24,-72 C18,-92 32,-98 36,-82 C40,-102 54,-98 52,-80 C64,-90 70,-78 60,-66Z M62,-44 L88,-36 L62,-28Z M58,-26 C70,-24 70,-6 58,-8Z", PRINT_RED)
            circle(44f, -50f, 5f, STOCK)
            path("M-44,14 C-24,34 6,30 16,8 M-34,8 C-18,22 0,20 8,4", STOCK, 4f)
            path("M-16,62 V96 M-30,98 H2 M14,58 V96 M0,98 H32", PRINT, 6f)
        }
    }
}

class PosterScene(private val head: String, private val big: String, private val small: String, private val stamp: String = "",
                  choices: List<Pair<String, () -> Unit>> = emptyList(), quiet: List<Pair<String, () -> Unit>> = emptyList()) : Scene("$big. $small") {
    override val intro = 0.2f
    private val bars = ArrayList<Tap>()
    private val plain = ArrayList<Tap>()
    init {
        val step = if (choices.size > 4) 58f else 66f
        var y = 744f - quiet.size * 46 - choices.size * step
        for ((l, a) in choices) { bars += Tap(l, 24f, y, 312f, step - 8, a); y += step }
        for ((l, a) in quiet) { plain += Tap(l, 60f, y, 240f, 44f, a); y += 46 }
        taps += bars; taps += plain
    }


    override fun draw(p: Pen, t: Float) = with(p) {
        fill(STOCK)
        val s = 1.14f - 0.14f * ease(t / 0.14f) // slapped onto the wall
        at(180f, 390f, 0f, s) {
            c.translate(-180f, -390f)
            rule(52f)
            block(24f, 76f, 312f, 26f, head, Type.SMOKUM, PRINT)
            val lines = big.replace(",", "").split("\n", " ")
            val tall = if (bars.isEmpty()) 250f else if (bars.size > 4) 96f else 170f
            val each = (tall - 12 * (lines.size - 1)) / lines.size
            lines.forEachIndexed { i, l -> block(22f, 118 + i * (each + 12), 316f, each, l, Type.ULTRA, if ((i + lines.size) % 2 == 1) PRINT_RED else PRINT) }
            rule(136 + tall)
            val crowded = bars.size > 4
            val next = para(180f, (if (crowded) 168 else 180) + tall, if (crowded) 13f else 21f, small, Type.OLD, PRINT, 312f)
            if (stamp.isNotEmpty()) { rule(next - 4); block(24f, next + 24, 312f, 28f, stamp, Type.RYE, PRINT_RED); rule(next + 66) }
            if (big.startsWith("BOUNTY")) { // the usual suspects, as big as the gap allows
                val foot = bars[0].y - 14
                val size = min(0.62f, (foot - next + 8) / 214)
                if (size > 0.28f) {
                    mark("[suspects]", 40f, foot - 212 * size, 320f, foot)
                    c.save()
                    c.clipRect(24f, next - 20, 336f, foot)
                    for (i in intArrayOf(0, 2, 1)) regular(intArrayOf(2, 4, 5)[i], 180 + (i - 1) * 172 * size, foot + 2, size, 3f, false)
                    c.restore()
                    rect(24f, foot, 312f, 4f, PRINT)
                }
            }
            bars.forEachIndexed { i, b -> press(b) {
                rect(b.x, b.y, b.w, b.h, if (i % 2 == 0) PRINT else PRINT_RED)
                text(180f, b.y + b.h / 2 + 13, 38f, b.label.uppercase(), Type.SMOKUM, STOCK, 286f)
            } }
            for (b in plain) press(b) { text(180f, b.y + 31, 24f, b.label.uppercase(), Type.RYE, PRINT, 300f) }
            if (taps.isEmpty()) {
                rule(726f)
                val from = next + if (stamp.isEmpty()) 0 else 82
                at(180f, (from + 716) / 2, 0f, min(1f, (700 - from) / 205)) { woodcut(big) }
            }
        }
    }
}

/** The next outlaw. Dropping your arm accepts the challenge. */
class WantedScene(private val o: Outlaw, private val title: String, private val rule: String) : Scene("Wanted: ${o.name}, for ${o.crime}. $title. $rule Drop your arm to start.") {
    override val moves = true
    override fun draw(p: Pen, t: Float) = with(p) {
        fill(STOCK)
        val slap = 1.14f - 0.14f * ease(t / 0.14f)
        at(180f, 390f, 0f, slap) {
            c.translate(-180f, -390f)
            block(24f, 54f, 312f, 66f, "WANTED", Type.ULTRA, PRINT)
            rect(78f, 134f, 204f, 192f, 0xFFFFDC6B.toInt())
            c.save()
            c.clipRect(78f, 134f, 282f, 326f)
            regular(o.who, 180f, 330f, 0.88f, t, false)
            c.restore()
            rect(78f, 134f, 204f, 192f, PRINT, 0f, 4f)
            mark("[portrait]", 78f, 134f, 282f, 326f)
            if (o.place != 0) at(if (o.place < 0) 50f else 310f, 230f, 0f, o.place.toFloat(), 1f) { path("M-18,-14 H2 V-32 L26,0 L2,32 V14 H-18Z", PRINT_RED) }
            block(30f, 342f, 300f, 34f, o.name.uppercase(), Type.RYE, PRINT_RED)
            text(180f, 402f, 18f, "for ${o.crime.replaceFirstChar { it.lowercase() }}", Type.OLD, PRINT, 312f)
            rule(414f)
            text(180f, 460f, 27f, "\$${o.reward}, ${o.where.uppercase()}", Type.SMOKUM, PRINT_RED, 312f)
        }
        band(476f, bottom + 1, PRINT)
        text(180f, 514f, 32f, title.uppercase(), Type.SMOKUM, STOCK, 312f)
        fitPara(180f, 540f, 18f, 48f, rule, Type.OLD, CREAM, 316f)
        at(180f, 652f, 0f, 0.86f) { howToDraw(0f, 0f, CREAM, STOCK) }
        text(180f, 752f, 24f, "DROP YOUR ARM TO START", Type.ULTRA, PRINT_RED, 312f)
    }
}

// ------------------------------------------------------------------ high noon: the replay

private const val SKY = 0xFFF6A823.toInt()
private const val DIRT = 0xFFD4502A.toInt()
private const val DUSK = 0xFF3A1020.toInt()
private const val SUN = 0xFFFFF1C4.toInt()

/** Both draws again, slowed right down, with the arms moving exactly as the phones did. */
class ReplayScene(private val title: String, private val verdict: String, private val draws: List<Draw>, private val bell: Boolean) : Scene("Replay. $verdict") {
    private val end = (draws.maxOfOrNull { d -> if (d.what == Draw.What.SHOT) d.ms else d.curve.lastOrNull()?.first?.toLong() ?: 0 } ?: 0) + 260f
    private val from = min(-150f, draws.minOfOrNull { it.curve.firstOrNull()?.first ?: 0 }?.toFloat() ?: -150f).coerceAtLeast(-1200f)
    private val length = ((end - from) / 250).coerceIn(2.2f, 3.6f) // seconds on screen
    override val intro = length + 0.4f
    private val killer = draws.firstOrNull { it.won }

    private fun tilt(d: Draw, at: Float): Float {
        if (d.curve.isEmpty()) return -82f
        val i = d.curve.indexOfLast { it.first <= at }
        if (i < 0) return d.curve[0].second.toFloat()
        if (i == d.curve.lastIndex) return d.curve[i].second.toFloat()
        val (a, b) = d.curve[i] to d.curve[i + 1]
        return (a.second + (b.second - a.second) * ((at - a.first) / (b.first - a.first).coerceAtLeast(1))).toFloat()
    }

    override fun draw(p: Pen, t: Float) = with(p) {
        val now = from + (end - from) * (t / length).coerceIn(0f, 1f)
        fill(SKY)
        circle(180f, 330f, 96f, SUN)
        band(486f, bottom + 1, DIRT)
        text(180f, 72f, 21f, "SLOW MOTION: ${title.uppercase()}", Type.ANTON, DUSK, 230f)
        val clock = "%.2f".format(now.coerceAtMost(killer?.takeIf { it.what == Draw.What.SHOT }?.ms?.toFloat() ?: end) / 1000)
        block(90f, 90f, 180f, 84f, if (clock == "-0.00") "0.00" else clock, Type.ANTON, if (bell && now < 0) DIRT else DUSK)
        text(180f, 200f, 17f, if (!bell) "SECONDS FROM THE SEVENTH TICK" else if (title == Mode.STANDOFF.title) "SECONDS ON THE CLOCK" else if (now < 0) "WAITING FOR THE BELL" else "SECONDS AFTER THE BELL", Type.ANTON, DUSK, 300f)
        mark("[duel]", 20f, 330f, 340f, 512f)
        draws.take(2).forEachIndexed { i, d ->
            val x = if (i == 0) 78f else 282f
            val shot = d.what == Draw.What.SHOT && now >= d.ms
            val hitAt = if (killer != null && killer !== d && killer.what == Draw.What.SHOT) killer.ms.toFloat() else Float.MAX_VALUE
            val fall = ease((now - hitAt) / 240f)
            path("M${x - 26},506 H${x + 26} L${x + 34},522 H${x - 34}Z", 0xFFA93A22.toInt())
            duelist(x, 510f, 1.7f, if (d.what == Draw.What.EARLY) 0xFF7A2A2A.toInt() else DUSK, tilt(d, now) * (1 - fall) - 86 * fall, i == 1, fall, if (shot && now < d.ms + 170) SUN else null)
            val nx = if (i == 0) 92f else 268f
            text(nx, 562f, 26f, d.name.uppercase(), Type.ANTON, SUN, 156f)
            val say = when (d.what) {
                Draw.What.SHOT -> if (shot) "%.2f".format(d.ms / 1000.0) else "..."
                Draw.What.EARLY -> if (now >= (d.curve.lastOrNull()?.first ?: 0)) "TOO SOON" else "..."
                Draw.What.LATE -> if (fall > 0f || now >= end - 1) "TOO SLOW" else "..."
                Draw.What.NONE -> if (now >= end - 1) "NOTHING" else "..."
            }
            text(nx, 602f, 34f, say, Type.ANTON, if (d.won) LAMP else CREAM, 150f)
            if (shot) text(nx, 628f, 18f, d.off.words().uppercase(), Type.ANTON, CREAM, 150f)
        }
        if (now >= end - 1) fitPara(180f, 684f, 27f, 80f, verdict, Type.ANTON, SUN, 316f)
    }
}

// ------------------------------------------------------------------ front page

private const val HAT = "M-21,-83 Q0,-76 21,-83 Q24,-89 18,-88 L11,-89 L9,-101 Q0,-96 -9,-101 L-11,-89 L-18,-88 Q-24,-89 -21,-83Z"
private const val COAT = "M-14,-74 L14,-74 L20,-32 L9,-37 L-9,-37 L-20,-32Z"
private const val LEGS = "M-10,-40 L-1,-40 L-5,-6 L-4,0 L-19,0 L-16,-6Z M1,-40 L10,-40 L16,-6 L19,0 L4,0 L5,-6Z"
private const val ARM = "M-12,-73 L-28,-52 L-24,-36 L-18,-37 L-21,-51 L-10,-61Z"
private const val ARM2 = "M12,-73 L28,-52 L24,-36 L18,-37 L21,-51 L10,-61Z"

private fun Pen.gunslinger(x: Float, y: Float, size: Float, color: Int) = at(x, y, 0f, size) {
    path(HAT, color); rect(-7f, -86f, 14f, 14f, color, 4f); path(COAT, color); path(LEGS, color); path(ARM, color); path(ARM2, color)
}
private fun Pen.flatOut(x: Float, y: Float, size: Float, color: Int) {
    at(x, y, -90f, size) { rect(-7f, -86f, 14f, 14f, color, 4f); path(COAT, color); path(LEGS, color) }
    at(x - 112 * size, y - 2 * size, -28f, size) { c.translate(0f, 84f); path(HAT, color) }
}

class PaperScene(private val big: String, private val won: Boolean, private val score: String, private val small: String,
                 choices: List<Pair<String, () -> Unit>>, leave: Pair<String, () -> Unit>) : Scene("$big. $score. $small") {
    override val intro = 0.7f
    private val bars = choices.mapIndexed { i, (l, a) -> Tap(l, 22f, 566f + i * 64, 316f, 56f, a) }
    private val leaving = Tap(leave.first, 100f, 698f, 160f, 48f, leave.second)
    init { taps += bars; taps += leaving }

    override fun draw(p: Pen, t: Float) = with(p) {
        fill(NEWS)
        // Spins up out of nowhere, as newspapers do.
        val k = ease(t / 0.6f)
        at(180f, 390f, (1 - k) * -720, 0.05f + 0.95f * k) { c.translate(-180f, -390f); page() }
    }

    private fun Pen.page() {
        fill(PAPER)
        text(180f, 88f, 50f, "The Daily Draw", Type.FRAKTUR, NEWS)
        rect(22f, 100f, 316f, 2f, NEWS)
        text(180f, 117f, 13f, "NOON EDITION     SIX BULLETS     PRICE: PRIDE", Type.OLD, NEWS)
        rect(22f, 124f, 316f, 4f, NEWS)
        block(22f, 142f, 316f, 108f, big, Type.OLD, if (won) NEWS else PRINT_RED)
        text(180f, 280f, 23f, if (won) "RIVALS SLOW, SAY WITNESSES" else "LOCAL SLOW, SAY WITNESSES", Type.OLD, NEWS)
        rect(22f, 294f, 316f, 158f, NEWS)
        circle(262f, 372f, 58f, PRINT_RED)
        gunslinger(262f, 446f, 1.3f, PAPER)
        flatOut(182f, 424f, 1.05f, PAPER)
        // Two names make a headline. A whole saloon gets the column space instead.
        if (height(24f, score, Type.OLD, 312f) > 31) fitPara(180f, 476f, 22f, 78f, score, Type.OLD, NEWS, 312f)
        else { text(180f, 484f, 30f, score, Type.OLD, NEWS); for (col in 0..2) for (row in 0..4) rect(22f + col * 109, 500f + row * 9, if (row == 4) 58f else 98f, 3f, 0xFF8B8B86.toInt()) }
        if (small.isNotEmpty()) para(180f, 596f, 23f, small, Type.OLD, NEWS)
        bars.forEachIndexed { i, b -> press(b) {
            val solid = i == 0 || pressed == b.label
            rect(b.x + 2, b.y, b.w - 4, b.h, NEWS, 0f, if (solid) 0f else 4f)
            text(180f, b.y + 37, 26f, b.label.uppercase(), Type.OLD, if (solid) PAPER else NEWS, 290f)
        } }
        press(leaving) { text(180f, 728f, 22f, leaving.label, Type.OLD, NEWS) }
    }
}
