package com.yaqzans.phoneduel

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.AssetManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.os.SystemClock
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.core.graphics.PathParser
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

enum class Type(val file: String) {
    ANTON("anton"), BOWLBY("bowlby"), BEVAN("bevan"), SCRIPT("yellowtail"), ULTRA("ultra"),
    SMOKUM("smokum"), RYE("rye"), FRAKTUR("fraktur"), OLD("oldstandard")
}

/** Draws in a 360 by 780 space, whatever the real screen is. */
class Pen(assets: AssetManager) {
    lateinit var c: Canvas
    var left = 0f; var top = 0f; var right = 360f; var bottom = 780f // what is really visible
    var pressed: String? = null
    private val fonts = Type.entries.associateWith { Typeface.createFromAsset(assets, "fonts/${it.file}.ttf") }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val paths = HashMap<String, Path>()
    private val box = RectF()
    private val bounds = Rect()
    private val shapes = HashMap<Pair<Type, String>, Pair<Path, Rect>>()

    /** Tests switch this on to learn where every word and picture landed. */
    var seen: ArrayList<Pair<String, RectF>>? = null
    val tooSmall = ArrayList<String>()
    @Suppress("DEPRECATION")
    fun mark(what: String, l: Float, t: Float, r: Float, b: Float) {
        seen?.add(what to RectF(l, t, r, b).also { c.matrix.mapRect(it) })
    }

    private fun ink(color: Int, stroke: Float) = paint.apply {
        reset()
        isAntiAlias = true
        this.color = color
        style = if (stroke > 0) Paint.Style.STROKE else Paint.Style.FILL
        strokeWidth = stroke
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    fun fill(color: Int) = c.drawRect(left - 1, top - 1, right + 1, bottom + 1, ink(color, 0f))
    fun band(y0: Float, y1: Float, color: Int) = c.drawRect(left - 1, y0, right + 1, y1, ink(color, 0f))
    fun rect(x: Float, y: Float, w: Float, h: Float, color: Int, round: Float = 0f, stroke: Float = 0f) {
        box.set(x, y, x + w, y + h)
        c.drawRoundRect(box, round, round, ink(color, stroke))
    }
    fun circle(x: Float, y: Float, r: Float, color: Int, stroke: Float = 0f) = c.drawCircle(x, y, r, ink(color, stroke))
    fun path(d: String, color: Int, stroke: Float = 0f, dash: Float = 0f) {
        val p = ink(color, stroke)
        if (dash > 0) p.pathEffect = DashPathEffect(floatArrayOf(dash, dash), 0f)
        c.drawPath(paths.getOrPut(d) { PathParser.createPathFromPathData(d) }, p)
    }

    inline fun at(x: Float, y: Float, turn: Float = 0f, sx: Float = 1f, sy: Float = sx, draw: () -> Unit) {
        c.save()
        c.translate(x, y)
        if (turn != 0f) c.rotate(turn)
        c.scale(sx, sy)
        draw()
        c.restore()
    }

    private fun type(size: Float, font: Type, color: Int, align: Paint.Align) = ink(color, 0f).apply {
        typeface = fonts[font]
        textSize = size
        textAlign = align
    }

    /** One line. Shrinks if it would be wider than [max]. */
    fun text(x: Float, y: Float, size: Float, s: String, font: Type, color: Int, max: Float = 316f, align: Paint.Align = Paint.Align.CENTER) {
        val p = type(size, font, color, align)
        if (widths.size > 400) widths.clear()
        val w = widths.getOrPut(Measured(s, font, size)) { p.measureText(s) }
        if (w > max) p.textSize = size * max / w
        c.drawText(s, x, y, p)
        if (seen != null && s.isNotEmpty()) {
            if (p.textSize < 12) tooSmall += s
            p.getTextBounds(s, 0, s.length, bounds)
            val from = if (align == Paint.Align.CENTER) x - p.measureText(s) / 2 else x
            mark(s, from + bounds.left, y + bounds.top, from + bounds.right, y + bounds.bottom)
        }
    }

    /** Wrapped lines. Returns the baseline after the last one. */
    fun para(x: Float, y: Float, size: Float, s: String, font: Type, color: Int, max: Float = 300f, gap: Float = 1.25f): Float {
        var line = y
        for (l in wrap(size, s, font, max)) {
            text(x, line, size, l, font, color, max)
            line += size * gap
        }
        return line
    }

    /** Wrapped lines that get smaller until they fit in [tall]. */
    fun fitPara(x: Float, y: Float, size: Float, tall: Float, s: String, font: Type, color: Int, max: Float) {
        var now = size
        while (now > 12.5f && height(now, s, font, max) > tall) now -= 0.5f
        para(x, y, now, s, font, color, max)
    }

    /** How tall [para] will be. */
    fun height(size: Float, s: String, font: Type, max: Float, gap: Float = 1.25f): Float = wrap(size, s, font, max).size * size * gap

    // Measuring words is what makes a frame slow, and the words hardly ever change.
    private data class Measured(val s: String, val font: Type, val size: Float, val max: Float = 0f)
    private val widths = HashMap<Measured, Float>()
    private val wrapped = HashMap<Measured, List<String>>()
    private fun wrap(size: Float, s: String, font: Type, max: Float): List<String> {
        if (wrapped.size > 200) wrapped.clear()
        return wrapped.getOrPut(Measured(s, font, size, max)) { split(size, s, font, max) }
    }

    private fun split(size: Float, s: String, font: Type, max: Float): List<String> {
        val p = type(size, font, Color.WHITE, Paint.Align.CENTER)
        val out = ArrayList<String>()
        for (part in s.split("\n")) {
            var now = ""
            for (word in part.split(" ")) {
                val next = if (now.isEmpty()) word else "$now $word"
                if (now.isNotEmpty() && p.measureText(next) > max) { out += now.trim('\u00a0'); now = word } else now = next
            }
            out += now
        }
        return out
    }

    /** Type stretched to fill a box exactly, the way wood type gets picked to fill a poster. */
    fun block(x: Float, y: Float, w: Float, h: Float, s: String, font: Type, color: Int) {
        val p = type(100f, font, color, Paint.Align.LEFT)
        // Shaping big letters is slow, so do it once and keep it.
        if (shapes.size > 80) shapes.clear()
        val (shape, bounds) = shapes.getOrPut(font to s) { Path().also { p.getTextPath(s, 0, s.length, 0f, 0f, it) } to Rect().also { p.getTextBounds(s, 0, s.length, it) } }
        if (bounds.isEmpty) return
        mark(s, x, y, x + w, y + h)
        // As a shape rather than text, or tall stretches come out soft.
        at(x, y, 0f, w / bounds.width(), h / bounds.height()) {
            c.translate(-bounds.left.toFloat(), -bounds.top.toFloat())
            c.drawPath(shape, p)
        }
    }
}

/** Something to press. The drawing belongs to the scene, this is where fingers and TalkBack find it. */
class Tap(var label: String, var x: Float, var y: Float, val w: Float, val h: Float, val act: () -> Unit)

/** A real view placed on the drawing, for typing a name. */
class Field(val view: TextView, val x: Float, val y: Float, val w: Float, val h: Float, val size: Float)

/**
 * A cylinder you can flick. It clicks past every chamber, slows down and settles on one.
 * [turn] is in chambers, the same way round as the drawing.
 */
class Spinner(val cx: Float, val cy: Float, start: Int = 0) {
    var turn = start.toFloat(); private set
    private var goal: Int? = null
    private var speed = 0f // chambers a second
    private var last = 0f
    private var held = false
    private var lead: Float? = null // where somebody on another phone has it
    private var leadMoves = false
    private var untold = 0f
    /** Told where it is while this phone turns it: turn, moving, spun, and whether it's a new touch. */
    var onTurn: (Float, Boolean, Boolean, Boolean) -> Unit = { _, _, _, _ -> }
    val led get() = lead != null
    var moving = false; private set
    var spun = false; private set // has been flicked properly at least once
    fun covers(x: Float, y: Float) = hypot(x - cx, y - cy) < 180

    fun grab(x: Float, y: Float) { goal = null; lead = null; held = true; moving = true; spun = false; speed = 0f; last = angle(x, y); tell(true) }
    private fun tell(touch: Boolean = false) { untold = 0f; onTurn(goal?.toFloat() ?: turn, moving && goal == null, spun, touch) }
    /** Often enough to look alive on the other phone, without a message for every frame. */
    private fun tellSometimes(dt: Float) { untold += dt; if (untold > 0.07f || !moving) tell() }

    /** Somebody else is turning it: go where they are. Takes it out of this phone's fingers. */
    fun follow(to: Float, stillMoving: Boolean, spun: Boolean) {
        held = false; goal = null; speed = 0f
        lead = to; leadMoves = stillMoving; moving = true
        this.spun = spun
    }
    /** Goes straight there, for people without animations. */
    fun land() { turn = lead ?: return; if (!leadMoves) { lead = null; moving = false } }

    private fun angle(x: Float, y: Float) = Math.toDegrees(atan2(y - cy, x - cx).toDouble()).toFloat()

    /** Follows the finger. [dt] in seconds. */
    fun drag(x: Float, y: Float, dt: Float) {
        if (!held) return
        val a = angle(x, y)
        var d = a - last
        if (d > 180) d -= 360
        if (d < -180) d += 360
        last = a
        turn -= d / 60
        if (dt > 0) speed = speed * 0.5f + (-d / 60 / dt).coerceIn(-40f, 40f) * 0.5f
        tellSometimes(dt)
    }

    fun letGo() { if (!held) return; held = false; if (abs(speed) > 4) spun = true }

    /** Turns chamber [i] to the top, the short way round. */
    fun bring(i: Int) {
        val now = turn.roundToInt()
        val d = Math.floorMod(i - now, 6)
        goal = now + if (d > 3) d - 6 else d
        lead = null; speed = 0f; spun = false; moving = true
        tell(true)
    }

    /** One step on its own. True while it still moves. */
    fun step(dt: Float): Boolean {
        if (held || !moving) return moving
        lead?.let {
            turn += (it - turn) * min(1f, dt * 12)
            if (!leadMoves && abs(it - turn) < 0.004f) { turn = it; moving = false; lead = null }
            return moving
        }
        goal?.let {
            turn += (it - turn) * min(1f, dt * 9)
            if (abs(it - turn) < 0.004f) { turn = it.toFloat(); moving = false; goal = null }
            return moving
        }
        if (abs(speed) > 1.3f) { turn += speed * dt; speed *= exp(-0.9f * dt) }
        else {
            val home = (turn + speed * 0.25f).roundToInt().toFloat()
            speed *= exp(-9f * dt)
            turn += (home - turn) * min(1f, dt * 9)
            if (abs(home - turn) < 0.004f && abs(speed) < 0.05f) { turn = home; speed = 0f; moving = false }
        }
        tellSometimes(dt)
        return moving
    }

    /** Which chamber sits at the top. */
    val top get() = Math.floorMod(goal ?: (if (leadMoves) null else lead)?.roundToInt() ?: turn.roundToInt(), 6)
}

abstract class Scene(val words: String) {
    open val spinner: Spinner? = null
    /** The cylinder stopped: move the taps to where the bullets are now. */
    open fun settled() {}
    /** Seconds until the entrance is over and drawing can stop. */
    open val intro = 0f
    open val moves = false
    open val home = false
    open val holdToQuit = false
    val taps = ArrayList<Tap>()
    var field: Field? = null
    abstract fun draw(p: Pen, t: Float)
}

@SuppressLint("ViewConstructor")
class Stage(context: Context) : ViewGroup(context) {
    internal val pen = Pen(context.assets)
    var scene: Scene? = null; private set
    private var since = 0L
    private var scale = 1f
    private var dx = 0f
    private var dy = 0f

    init {
        setWillNotDraw(false)
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }

    /** One chamber went past. */
    var onClick: () -> Unit = {}
    private var clicked = 0
    private var lastFrame = 0L
    private var grabbed = false
    private var downAt = Pair(0f, 0f)
    private var lastMove = 0L

    // Fingers on the cylinder: a tap still belongs to the bullet, a drag turns it.
    private fun at(e: MotionEvent) = Pair((e.x - dx) / scale, (e.y - dy) / scale)
    override fun onInterceptTouchEvent(e: MotionEvent): Boolean = follow(e)
    @SuppressLint("ClickableViewAccessibility") // the bullets themselves are real buttons
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val s = scene?.spinner ?: return false
        if (e.actionMasked == MotionEvent.ACTION_DOWN) { val (x, y) = at(e); return s.covers(x, y) }
        follow(e)
        return true
    }
    private fun follow(e: MotionEvent): Boolean {
        val s = scene?.spinner ?: return false
        val (x, y) = at(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downAt = x to y; grabbed = false }
            MotionEvent.ACTION_MOVE -> {
                if (!grabbed && s.covers(downAt.first, downAt.second) && hypot(x - downAt.first, y - downAt.second) > 10) {
                    grabbed = true
                    s.grab(x, y)
                } else if (grabbed) s.drag(x, y, (e.eventTime - lastMove) / 1000f)
                lastMove = e.eventTime
                if (grabbed) { clicks(s); postInvalidateOnAnimation() }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (grabbed) {
                if (e.eventTime - lastMove > 90) s.drag(x, y, 0.1f) // stopped first, then let go
                s.letGo(); grabbed = false
                coast()
            }
        }
        return grabbed
    }
    /** Lets the cylinder run on its own. */
    private fun coast() {
        val s = scene?.spinner ?: return
        if (!s.moving) return
        lastFrame = SystemClock.uptimeMillis()
        if (still && !s.led) { while (s.step(0.02f)) Unit; rest() }
        postInvalidateOnAnimation()
    }
    /** Somebody else's finger is on the cylinder. */
    fun lead(turn: Float, moving: Boolean, spun: Boolean) {
        val s = scene?.spinner ?: return
        if (!s.moving) lastFrame = SystemClock.uptimeMillis()
        s.follow(turn, moving, spun)
        if (still) { s.land(); if (!moving) rest() }
        postInvalidateOnAnimation()
    }
    private fun clicks(s: Spinner) { val n = s.turn.roundToInt(); if (n != clicked) { clicked = n; onClick() } }
    private fun rest() { scene?.settled(); requestLayout() }

    /** Tests hold the picture at one moment. */
    internal var frozenAt: Float? = null

    /** People who turned animations off get the finished picture straight away. */
    private val still get() = Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled()

    /** Leaves the current screen. Drawn on every scene that has no Back or Leave of its own. */
    var exit: () -> Unit = {}
    private var way: Tap? = null

    /** The volume buttons are the trigger, so there has to be another way to shut it up. On every screen. */
    var soundOn = true
    var flipSound: () -> Unit = {}
    private var speaker: Tap? = null

    fun show(s: Scene) {
        scene = s
        way = if (s.home || s.taps.any { it.label == "Back" || it.label == "Leave" }) null
            else Tap(if (s.holdToQuit) "HOLD TO QUIT" else "BACK", 26f, 10f, if (s.holdToQuit) 112f else 72f, 34f) { exit() }
        since = SystemClock.uptimeMillis()
        contentDescription = s.words
        rebuild()
    }

    /** Call after changing the scene's taps. */
    fun rebuild() {
        val s = scene ?: return
        val label = if (s.holdToQuit) (if (soundOn) "HOLD TO MUTE" else "HOLD FOR SOUND") else if (soundOn) "SOUND ON" else "MUTED"
        val wide = if (s.holdToQuit) 112f else 82f
        speaker = Tap(label, 334f - wide, 10f, wide, 34f) { flipSound() }
        removeAllViews()
        s.field?.let { addView(it.view); it.view.tag = it }
        for (t in s.taps + listOfNotNull(way, speaker)) addView(PressArea(context).apply {
            tag = t
            text = t.label
            // A pocket can brush the screen, so in the dark one brush must not end the game.
            if ((t === way || t === speaker) && s.holdToQuit) setOnLongClickListener { t.act(); true } else setOnClickListener { t.act(); coast() }
        })
        requestLayout()
        invalidate()
    }

    private inner class PressArea(c: Context) : Button(c) {
        init {
            background = null
            stateListAnimator = null
            setTextColor(Color.TRANSPARENT)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 1f)
            minWidth = 0; minHeight = 0; minimumWidth = 0; minimumHeight = 0
        }
        override fun drawableStateChanged() {
            super.drawableStateChanged()
            this@Stage.invalidate()
        }
    }

    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(MeasureSpec.getSize(w), MeasureSpec.getSize(h))
        scale = min(measuredWidth / 360f, measuredHeight / 780f).coerceAtLeast(0.01f)
        dx = (measuredWidth - 360 * scale) / 2
        dy = (measuredHeight - 780 * scale) / 2
        eachChild { v, _, _, cw, ch ->
            (v.tag as? Field)?.let { (v as TextView).setTextSize(TypedValue.COMPLEX_UNIT_PX, it.size * scale) }
            v.measure(MeasureSpec.makeMeasureSpec((cw * scale).toInt(), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec((ch * scale).toInt(), MeasureSpec.EXACTLY))
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) = eachChild { v, x, y, _, _ ->
        val px = (dx + x * scale).toInt()
        val py = (dy + y * scale).toInt()
        v.layout(px, py, px + v.measuredWidth, py + v.measuredHeight)
    }

    private inline fun eachChild(f: (View, Float, Float, Float, Float) -> Unit) {
        for (i in 0 until childCount) when (val g = getChildAt(i).tag) {
            is Tap -> f(getChildAt(i), g.x, g.y, g.w, g.h)
            is Field -> f(getChildAt(i), g.x, g.y, g.w, g.h)
        }
    }

    override fun onDraw(canvas: Canvas) {
        val s = scene ?: return
        val spin = s.spinner
        val before = spin?.moving == true
        if (spin != null && before) {
            val now = SystemClock.uptimeMillis()
            spin.step(((now - lastFrame) / 1000f).coerceIn(0f, 0.05f))
            lastFrame = now
            clicks(spin)
            if (!spin.moving) post { rest() }
        }
        val t = frozenAt ?: if (still) 1000f else (SystemClock.uptimeMillis() - since) / 1000f
        pen.c = canvas
        pen.left = -dx / scale; pen.right = 360 + dx / scale
        pen.top = -dy / scale; pen.bottom = 780 + dy / scale
        pen.pressed = (0 until childCount).map { getChildAt(it) }.firstOrNull { it.isPressed && it.tag is Tap }?.let { (it.tag as Tap).label }
        canvas.save()
        canvas.translate(dx, dy)
        canvas.scale(scale, scale)
        s.draw(pen, t)
        for (it in listOfNotNull(way, speaker)) {
            pen.rect(it.x, it.y + 3, it.w, it.h - 6, if (pen.pressed == it.label) 0xFFF2BE4B.toInt() else 0xFF1B1A1F.toInt(), 6f)
            pen.text(it.x + it.w / 2, it.y + 23, 16f, it.label, Type.ANTON, if (pen.pressed == it.label) 0xFF1B1A1F.toInt() else 0xFFFFF3E2.toInt(), it.w - 12)
        }
        canvas.restore()
        if (spin?.moving == true) postInvalidateOnAnimation()
        // Entrances run at full speed. Blinking and swaying afterwards is fine at 30 a second, and saves battery.
        if (frozenAt == null && !still) { if (t < s.intro) postInvalidateOnAnimation() else if (s.moves) postInvalidateDelayed(30) }
    }
}
