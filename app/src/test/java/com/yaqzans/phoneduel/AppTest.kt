package com.yaqzans.phoneduel

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import com.yaqzans.phoneduel.core.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSensor
import org.robolectric.shadows.ShadowSensorManager
import java.io.File
import java.time.Duration
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.cos
import kotlin.math.sin

/** Runs the real activity on the PC, fed with fake sensors, and saves pictures of its screens. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class AppBench {
    protected val app get() = RuntimeEnvironment.getApplication()
    protected lateinit var sensors: ShadowSensorManager
    protected lateinit var act: MainActivity

    @Before fun setUp() {
        sensors = shadowOf(app.getSystemService(Activity.SENSOR_SERVICE) as SensorManager)
        listOf(Sensor.TYPE_GAME_ROTATION_VECTOR, Sensor.TYPE_GYROSCOPE, Sensor.TYPE_PROXIMITY)
            .forEach { type -> sensors.addSensor(ShadowSensor.newInstance(type).also { shadowOf(it).setMaximumRange(5f) }) }
        shadowOf(app).grantPermissions("android.permission.BLUETOOTH_ADVERTISE", "android.permission.BLUETOOTH_CONNECT",
            "android.permission.BLUETOOTH_SCAN", "android.permission.NEARBY_WIFI_DEVICES")
        act = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        views().filterIsInstance<Stage>().single().frozenAt = 3f // drawing animations nobody sees makes tests slow
    }

    protected fun <T> on(phone: MainActivity, f: () -> T): T { val was = act; act = phone; try { return f() } finally { act = was } }
    protected fun views(v: View = act.window.decorView): List<View> =
        listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { views(v.getChildAt(it)) } else emptyList()
    protected fun words() = views().joinToString(" | ") { (it as? TextView)?.text ?: it.contentDescription ?: "" }
    protected fun click(label: String) {
        (views().filterIsInstance<Button>().firstOrNull { it.text.startsWith(label) } ?: fail("no '$label' in ${words()}") as Button).performClick()
        shadowOf(Looper.getMainLooper()).idle()
    }
    protected fun snap(name: String) {
        shadowOf(Looper.getMainLooper()).idle()
        val v = act.window.decorView
        v.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2340, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, 1080, 2340)
        val b = Bitmap.createBitmap(1080, 2340, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        val f = File("../runs/screens/$name.png").apply { parentFile!!.mkdirs() }
        f.outputStream().use { Bitmap.createScaledBitmap(b, 360, 780, true).compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Hold the phone tilted (90 = top edge up) and turned (degrees clockwise) for a while. */
    protected fun hold(tilt: Double, turn: Double, ms: Long) {
        val a = Math.toRadians(tilt) / 2; val b = Math.toRadians(-turn) / 2
        // turn about up, after tilting about the phone's side axis
        val q = doubleArrayOf(cos(b) * sin(a), sin(b) * sin(a), sin(b) * cos(a), cos(b) * cos(a))
        repeat((ms / 10).toInt()) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
            val e = ShadowSensorManager.createSensorEvent(4, Sensor.TYPE_GAME_ROTATION_VECTOR)
            for (i in 0..3) e.values[i] = q[i].toFloat()
            e.timestamp = SystemClock.elapsedRealtimeNanos()
            sensors.sendSensorEventToListeners(e)
            val g = ShadowSensorManager.createSensorEvent(3, Sensor.TYPE_GYROSCOPE)
            g.timestamp = e.timestamp
            sensors.sendSensorEventToListeners(g)
            if (it == 0) {
                val n = ShadowSensorManager.createSensorEvent(1, Sensor.TYPE_PROXIMITY)
                shadowOf(n.sensor).setMaximumRange(5f)
                n.values[0] = if (tilt < -60) 0f else 5f
                n.timestamp = e.timestamp
                sensors.sendSensorEventToListeners(n)
            }
        }
    }
    protected fun volume() {
        val t = SystemClock.uptimeMillis()
        assertTrue("volume key must not reach the system", act.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_DOWN, 0)))
        act.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_VOLUME_DOWN, 0))
    }
    /** The one press at the start of a match. */
    protected fun point() { assertTrue(words(), "Point at" in words()); hold(6.0, 0.0, 500); volume(); assertFalse(words(), "Point at" in words()) }
}

// Several classes, so they can run at the same time.

class HuntTest : AppBench() {
    private fun waitFor(what: String, max: Long = 9000, tilt: Double = -80.0) { var n = 0L; while (what !in words()) { hold(tilt, 0.0, 50); n += 50; assertTrue("no $what in ${words()}", n < max) } }

    @Test fun catchTheFirstOutlawFromTheHomeScreen() {
        snap("01-home"); click("Hunt outlaws"); snap("02-board"); click("Start hunting"); snap("02-point"); point(); snap("03-wanted")
        assertTrue(words(), "Sleepy Sue" in words())
        hold(30.0, 0.0, 400); waitFor("STEADY", 3200); snap("04-steady"); waitFor("DRAW!", 12_000); snap("05-draw")
        hold(6.0, 0.0, 300); volume(); assertTrue(words(), "YOU WIN" in words()); snap("06-win")
        waitFor("Replay", 3000, 3.0); act.stage.frozenAt = 1.6f; snap("07-replay-middle"); act.stage.frozenAt = 30f; snap("08-replay-end"); act.stage.frozenAt = 3f
        waitFor("Moustache Pete", 9000, 30.0); act.onBackPressed(); act.onBackPressed()
        assertTrue(words(), "Caught: 1" in words()); snap("09-board-later")
        click("Start over"); assertTrue(words(), "Six outlaws" in words())
    }

    @Test fun everyScreenHasAWayOut() {
        fun out() = views().filterIsInstance<Button>().firstOrNull { it.text.toString() in listOf("BACK", "HOLD TO QUIT", "Back", "Leave") } ?: fail("no way out of ${words()}") as Button
        click("Hunt outlaws"); out(); click("Start hunting"); out(); point(); out(); waitFor("STEADY", 3200)
        val quit = out(); assertEquals("HOLD TO QUIT", quit.text.toString())
        quit.performClick(); assertTrue("a brush in the pocket must not quit", "BOUNTY" !in words())
        quit.performLongClick(); assertTrue(words(), "BOUNTY" in words())
        for (l in Look.entries) { act.show(Screen(l, "x", "x", lines = listOf("a"), outlaw = Outlaw.at(0))); out() }
    }

    /** Drags a finger round the cylinder, lets go, and lets it run out. */
    private fun spin(cy: Float, degrees: Int, ms: Long) {
        act.stage.frozenAt = null
        val s = act.stage; val k = minOf(s.width / 360f, s.height / 780f); val ox = (s.width - 360 * k) / 2; val oy = (s.height - 780 * k) / 2
        val t0 = SystemClock.uptimeMillis()
        fun send(what: Int, deg: Double, at: Long) {
            val a = Math.toRadians(deg); val e = android.view.MotionEvent.obtain(t0, at, what, ox + (180 + 120 * cos(a)).toFloat() * k, oy + (cy + 120 * sin(a)).toFloat() * k, 0)
            s.dispatchTouchEvent(e); e.recycle()
        }
        send(android.view.MotionEvent.ACTION_DOWN, -60.0, t0)
        for (i in 1..10) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms / 10)); send(android.view.MotionEvent.ACTION_MOVE, -60.0 + degrees * i / 10.0, t0 + ms * i / 10) }
        send(android.view.MotionEvent.ACTION_UP, -60.0 + degrees, t0 + ms)
        val c = Canvas(Bitmap.createBitmap(108, 240, Bitmap.Config.ARGB_8888))
        repeat(900) { if (s.scene!!.spinner!!.moving) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16)); s.draw(c) } }
        assertFalse("it has to stop some time", s.scene!!.spinner!!.moving); shadowOf(Looper.getMainLooper()).idle()
        s.measure(View.MeasureSpec.makeMeasureSpec(s.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(s.height, View.MeasureSpec.EXACTLY)); s.layout(0, 0, s.width, s.height)
        s.frozenAt = 3f
    }

    @Test fun theCylinderSpinsAndTheBulletsStillWork() {
        val s = act.stage; s.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY)); s.layout(0, 0, 1080, 2400)
        var clicks = 0; s.onClick = { clicks++ }
        fun hunt() = views().filterIsInstance<Button>().first { it.text.startsWith("Hunt") }
        val before = hunt().x to hunt().y
        spin(440f, 125, 700); snap("73-home-turned") // slowly, about two chambers
        assertTrue("clicks past each chamber: $clicks", clicks >= 2); assertNotEquals("the button follows its bullet", before, hunt().x to hunt().y)
        assertEquals("settles on a chamber", s.scene!!.spinner!!.turn, Math.round(s.scene!!.spinner!!.turn).toFloat(), 1e-4f)
        val k = 3f; val b = hunt(); val x = b.x + b.width / 2; val y = b.y + b.height / 2
        assertEquals("on the ring", 100.0, kotlin.math.hypot((x / k - 180).toDouble(), ((y - (s.height - 2340) / 2) / k - 440).toDouble()), 3.0)
        clicks = 0; spin(440f, 170, 90); assertTrue("a hard flick runs on: $clicks", clicks > 8)
        click("Hunt outlaws"); assertTrue(words(), "BOUNTY" in words())
        val landed = HashSet<Int>()
        for (i in 0 until 10) { act.stage.show(ModeScene({}, null, {}, "Back" to {})); spin(346f, 120 + i * 17, 80L + i * 3); landed += act.stage.scene!!.spinner!!.top }
        snap("74-fate"); assertTrue("it is not always the same one: $landed", landed.size >= 3)
        repeat(2) { act.stage.show(ModeScene({}, if (it == 0) null else true, {}, "Back" to {}).apply { mover = "Mohammad Wasim" }); act.stage.lead(2f, true, false); snap("77-somebody-else-$it") }
        val m = act.stage.scene!!; val up = m.taps.take(6).minByOrNull { it.y }!!; assertTrue("the top one is the one it names", up.label.startsWith(Mode.entries[m.spinner!!.top].title))
    }

    @Test fun soundsPageOpensAndGoesBack() {
        click("Hunt outlaws"); click("Learn the sounds"); snap("10-sounds")
        for (b in listOf("Aim is set", "Ready", "The bell", "You win", "You're dead", "Too soon", "Missed")) {
            click(b)
            val v = shadowOf(app.getSystemService(Activity.VIBRATOR_SERVICE) as android.os.Vibrator)
            val label = v.vibrationAttributesFromLastVibration as android.os.VibrationAttributes?
            assertEquals("$b must be labelled as a game buzz", android.os.VibrationAttributes.USAGE_MEDIA, label?.usage)
        }
        click("Back"); assertTrue(words(), "BOUNTY" in words())
    }
}

class HabitsTest : AppBench() {
    @Test fun volumeGoesUpToPlayAndBackAfter() {
        val audio = app.getSystemService(Activity.AUDIO_SERVICE) as android.media.AudioManager
        val music = android.media.AudioManager.STREAM_MUSIC
        fun plugIn(type: Int) = shadowOf(audio).setOutputDevices(listOf(org.robolectric.shadows.AudioDeviceInfoBuilder.newBuilder().setType(type).build()))
        fun during(): Int { click("Hunt outlaws"); assertEquals(3, audio.getStreamVolume(music)); click("Start hunting"); val v = audio.getStreamVolume(music); act.onBackPressed(); act.onBackPressed(); assertEquals(3, audio.getStreamVolume(music)); click("Back"); return v }
        audio.setStreamVolume(music, 3, 0); assertTrue(during() > 10)
        plugIn(android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO); assertTrue("a watch is not headphones", during() > 10)
        plugIn(android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP); assertEquals("never blast real headphones", 3, during())
    }

    @Test fun youCanAlwaysShutItUp() {
        val audio = app.getSystemService(Activity.AUDIO_SERVICE) as android.media.AudioManager
        val music = android.media.AudioManager.STREAM_MUSIC
        audio.setStreamVolume(music, 3, 0)
        click("Hunt outlaws"); click("Start hunting"); assertTrue(audio.getStreamVolume(music) > 10)
        point(); click("SOUND ON"); assertEquals("back down at once", 3, audio.getStreamVolume(music)); assertTrue(words(), "MUTED" in words())
        hold(-80.0, 0.0, 3000); assertTrue(words(), "HOLD FOR SOUND" in words())
        act.onBackPressed(); act.onBackPressed(); click("Start hunting"); assertEquals("stays muted", 3, audio.getStreamVolume(music))
        val again = Robolectric.buildActivity(MainActivity::class.java).setup().get(); assertFalse("and after a restart", again.stage.soundOn)
        click("MUTED"); assertTrue(audio.getStreamVolume(music) > 10)
        // Killed in the middle of a game: the next start puts the volume back.
        Robolectric.buildActivity(MainActivity::class.java).setup().get(); assertEquals(3, audio.getStreamVolume(music))
    }

    @Test fun silentPhonesStaySilent() {
        val audio = app.getSystemService(Activity.AUDIO_SERVICE) as android.media.AudioManager
        val music = android.media.AudioManager.STREAM_MUSIC
        audio.setStreamVolume(music, 0, 0); click("Hunt outlaws"); click("Start hunting"); assertEquals(0, audio.getStreamVolume(music))
        act.onBackPressed(); act.onBackPressed()
        audio.setStreamVolume(music, 4, 0); audio.ringerMode = android.media.AudioManager.RINGER_MODE_VIBRATE
        click("Start hunting"); assertEquals(4, audio.getStreamVolume(music))
    }

    @Test fun theProcessorStaysAwakeOnlyWhilePlaying() {
        val awake = MainActivity::class.java.getDeclaredField("awake").apply { isAccessible = true }.get(act) as android.os.PowerManager.WakeLock
        assertFalse(awake.isHeld); click("Hunt outlaws"); assertFalse(awake.isHeld); click("Start hunting"); assertTrue(awake.isHeld)
        act.onBackPressed(); act.onBackPressed(); assertFalse(awake.isHeld)
    }

    @Test fun backStepsOutOneScreenAtATime() {
        for (menu in listOf("Hunt outlaws", "Join a duel")) {
            click(menu); act.onBackPressed(); assertFalse(menu, act.isFinishing); assertTrue(words(), "Hunt outlaws" in words())
        }
        act.onBackPressed(); assertTrue(act.isFinishing)
    }

    @Test fun leavingSilencesTheBell() {
        click("Hunt outlaws"); click("Start hunting"); point(); hold(-80.0, 0.0, 3000); assertTrue(words(), "STEADY" in words())
        act.onBackPressed(); act.onBackPressed(); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(10))
        assertTrue(words(), "BOUNTY" in words())
    }
}

class ScreensTest : AppBench() {
    private fun stage() = views().filterIsInstance<Stage>().single()

    /** Draws the current screen and complains about words that touch other words, pictures or the edge. */
    private fun collisions(name: String): List<String> {
        val st = stage()
        st.frozenAt = 3f
        st.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2392, View.MeasureSpec.EXACTLY))
        st.layout(0, 0, 1080, 2392)
        val all = ArrayList<Pair<String, android.graphics.RectF>>()
        st.pen.seen = all
        st.draw(Canvas(Bitmap.createBitmap(1080, 2392, Bitmap.Config.ARGB_8888)))
        st.pen.seen = null
        val out = ArrayList(st.pen.tooSmall.map { "$name: '$it' too small to read" })
        st.pen.tooSmall.clear()
        assertTrue("$name drew nothing", all.isNotEmpty())
        val chips = listOf("BACK", "HOLD TO QUIT", "SOUND ON", "MUTED", "HOLD TO MUTE", "HOLD FOR SOUND")
        // Captions that belong to a drawing, and the way out, which brings its own background.
        val own = listOf("?", "ARM DOWN", "BELL", "CLOCK", "7TH", "UP AND PRESS") + chips
        for ((i, a) in all.withIndex()) {
            val word = !a.first.startsWith("[")
            if (word && (a.second.left < 20 || a.second.right > 1060 || a.second.top < (if (a.first in chips) 50 else 110) || a.second.bottom > 2360)) out += "$name: '${a.first}' too near the edge ${a.second}"
            for (b in all.drop(i + 1)) {
                if (!word && b.first.startsWith("[") || a.first == b.first || b.first in own) continue // the sign's shadow repeats its own word
                val r = android.graphics.RectF(a.second)
                if (r.intersect(b.second) && r.width() > 2 && r.height() > 2) out += "$name: '${a.first}' on top of '${b.first}' by ${r.width().toInt()} x ${r.height().toInt()} px"
            }
        }
        return out
    }

    @Test fun nothingIsEverPrintedOverAnythingElse() {
        val wide = "MOHAMMAD WASIM"
        val bad = ArrayList<String>()
        for (who in listOf("Jo", "Yaqzan", wide)) {
            val left = "$who left. That round does not count."
            val vol = "Your volume is low. Turn it up."
            val none = emptyList<Pair<String, () -> Unit>>()
            val duel = listOf<Pair<String, () -> Unit>>("Pick a game" to {}, "Shuffle them all" to {})
            val leave = "Leave" to {}
            for (n in 1..6) for (note in listOf("", vol, "$who left.\n$vol", "$left\n$vol")) for (b in listOf(none, duel)) {
                val names = listOf(who) + List(n - 1) { who.dropLast(1) + it }
                stage().show(SaloonScene(who, names, note, if (b.isEmpty()) "$who starts the duel." else "", b, leave)); bad += collisions("saloon $n players, note '$note', ${b.size} buttons")
            }
            for (n in 0..4) {
                stage().show(StreetScene("Find a", "DUEL", if (n == 0) "Ask the other person to start one. Not showing up? Join the same Wi-Fi, or one phone's hotspot." else "Whose saloon?",
                    List(n) { "$who$it (Wi-Fi)" to {} }, "Back" to {})); bad += collisions("looking, $n found")
            }
            stage().show(StreetScene("Knock", "KNOCK", "Asking $who to let you in.", none, leave, true)); bad += collisions("knock")
            val six = List(6) { "$who\u00a0$it" }.joinToString("\u00a0\u00a0 ")
            val far = mine.copy(name = who, off = Off(17.0, 1.0)); val slow = theirs.copy(name = who)
            for (s in Mode.entries.map { Screen(Look.READY, it.title, it.rule) } + Mode.entries.map { Screen(Look.DARK, "STEADY", it.rule) } + (0..11).map { Screen(Look.WANTED, Outlaw.at(it).mode.title, Outlaw.at(it).mode.rule, outlaw = Outlaw.at(it)) } +
                Mode.entries.map { Screen(Look.WANTED, it.title, it.rule, outlaw = Outlaw.at(4)) } + listOf(
                Screen(Look.MARK, who.uppercase(), "Any part of them is fine. You only do this once a match, so stay where you are."), Screen(Look.MARK, "A DOOR", "That's where outlaws show up. 3 big steps away is good. You only do this once."),
                Screen(Look.MARK, who.uppercase(), "Not like that. Lay it flat, camera end forward, keep still, then press."), Screen(Look.GUN, "\$10", "Draw when you dare", 6), Screen(Look.GUN, "BANG", "Just clipped them, 0.98 seconds", 5, fired = true),
                Screen(Look.GUN, "COUNT", "Fire on the seventh", 6), Screen(Look.GUN, "MISSED", "Just missed, a bit right. Shoot again!", 0, fired = true), Screen(Look.GUN, "JAMMED", "Press again!", 1),
                Screen(Look.POSTER, "OW, MY FOOT", "Raise it first, then press.", 1, head = "A MEDICAL NOTICE"), Screen(Look.POSTER, "TOO SOON", "0.12 seconds before the seventh tick.", head = "FOR SHAME, FOR SHAME"),
                Screen(Look.POSTER, "YOU'RE OUT", "Watch the rest, and be loud about it.", head = "BURIED WITH HONOURS"),
                Screen(Look.FATE, "DEAD", "$who was quicker.", fate = Fate.DEAD), Screen(Look.FATE, "YOU WIN", six, fate = Fate.WIN), Screen(Look.FATE, "NOBODY DIED", six), Screen(Look.FATE, "BOTH DEAD", six, fate = Fate.BOTH),
                Screen(Look.FATE, "STILL ALIVE", six), Screen(Look.REPLAY, "Quick draw", "$who went too soon.", draws = listOf(far, slow)), Screen(Look.REPLAY, "High noon", "Only one shot was fired.", draws = listOf(slow.copy(what = Draw.What.EARLY), far), bell = false),
                Screen(Look.PAPER, "BURIED", "$who calls the rematch.", lines = listOf(List(6) { "$who\u00a0$it" }.joinToString(", ")), fate = Fate.DEAD),
            )) { act.show(s); bad += collisions("${s.look} ${s.big} / ${s.small.take(30)}") }
            stage().show(PaperScene("LEGEND", true, "$who 3, Nadia 1", "", duel, leave)); bad += collisions("rematch")
        }
        for (k in listOf(null, true, false)) for (led in listOf("", wide)) for (m in Mode.entries) { stage().show(ModeScene({}, k, {}, "Back" to {}, m.ordinal).apply { mover = led; if (led.isNotEmpty()) spinner.follow(m.ordinal.toFloat(), true, false) }); bad += collisions("modes $k $m"); snap("76-pick-${m.name}-$k") }
        stage().show(PosterScene("ALL BY YOURSELF", "BOUNTY\nHUNT", "Caught: 123. Fastest: 0.42 seconds.\nNext: One Eyed Wanda, \$2050.",
            choices = listOf("Keep hunting" to {}, "Learn the sounds" to {}), quiet = listOf("Start over" to {}, "Back" to {}))); bad += collisions("board")
        stage().show(PosterScene("TAP TO HEAR AND FEEL", "SOUNDS", "Instruments: FluidR3 by Frank Wen, CC BY 3.0", choices = listOf("Aim is set", "Ready, now wait", "The bell: draw!", "You win", "You're dead", "Too soon", "Missed").map { it to {} }, quiet = listOf("Back" to {}))); bad += collisions("sounds")
        for (note in listOf("", "Lost the connection.", "Closed because you left the app.", "That duel is full or already going. Try again when it ends.")) {
            stage().show(HomeScene(note, {}, {}, {}, Field(android.widget.EditText(act), 60f, 702f, 240f, 44f, 28f))); bad += collisions("home '$note'")
        }
        // One line per pair of things, however many screens it happens on.
        val once = bad.groupBy { it.substringAfter(": ").substringBefore(" by ").substringBefore(" RectF") }.map { "${it.value.size}x ${it.value.last()}" }
        assertTrue("${once.size} problems:\n" + once.joinToString("\n"), bad.isEmpty())
    }

    private fun arm(ms: Long, tilt: Double) = (-100..ms.toInt() step 25).map { at -> val k = ((at - ms * 0.4) / (ms * 0.5)).coerceIn(0.0, 1.0); at to -82 + (82 + tilt) * k }
    private val mine = Draw("a", "Yaqzan", 0, Draw.What.SHOT, 540, Off(2.0, 4.0), arm(540, 4.0), true)
    private val theirs = Draw("b", "Nadia", 1, Draw.What.LATE, 0, Off(0.0, 0.0), arm(700, 10.0).filter { it.first < 600 }, false)

    @Test fun everyDuelScreenDraws() {
        for ((n, s) in Mode.entries.mapIndexed { i, m -> "2$i-ready-${m.name.lowercase()}" to Screen(Look.READY, m.title, m.rule) } + (0..5).map { "3$it-wanted" to Screen(Look.WANTED, Outlaw.at(it).mode.title, Outlaw.at(it).mode.rule, outlaw = Outlaw.at(it)) } + listOf(
            "39-mark" to Screen(Look.MARK, "NADIA", "Any part of them is fine. You only do this once a match, so stay where you are."), "40-pot" to Screen(Look.GUN, "\$4", "Draw when you dare", 6),
            "40-dark" to Screen(Look.DARK, "STEADY", Mode.QUICK.rule), "41-jam" to Screen(Look.GUN, "JAMMED", "Press again!", 6),
            "42-missed" to Screen(Look.GUN, "MISSED", "Just missed, a bit right. Shoot again!", 4, fired = true), "43-bang" to Screen(Look.GUN, "BANG", "0.54 seconds", 5, fired = true),
            "44-foot" to Screen(Look.POSTER, "OW, MY FOOT", "Raise it first, then press.", 5, head = "A MEDICAL NOTICE"), "45-toosoon" to Screen(Look.POSTER, "TOO SOON", "You drew before the bell.", head = "FOR SHAME, FOR SHAME"),
            "46-out" to Screen(Look.POSTER, "YOU'RE OUT", "Watch the rest, and be loud about it.", head = "BURIED WITH HONOURS"),
            "47-dead" to Screen(Look.FATE, "DEAD", "Nadia wins.", fate = Fate.DEAD), "48-alive" to Screen(Look.FATE, "STILL ALIVE", "Yaqzan 1   Nadia 1", fate = Fate.NOBODY),
            "50-legend" to Screen(Look.PAPER, "LEGEND", "Nadia calls the rematch.", lines = listOf("Yaqzan 3, Nadia 1"), fate = Fate.WIN),
        )) { act.show(s); assertTrue(words(), s.big in words()); snap(n) }
        act.show(Screen(Look.REPLAY, "Quick draw", "0.12 seconds in it.", draws = listOf(mine, theirs)))
        for ((i, at) in listOf(0.2f, 1.5f, 2.4f, 9f).withIndex()) { act.stage.frozenAt = at; snap("6$i-replay") }; act.stage.frozenAt = 3f
        act.stage.show(ModeScene({}, true, {}, "Back" to {})); snap("70-modes")
        act.show(Screen(Look.SALOON, "Nadia's", "", lines = listOf("Nadia", "Yaqzan", "Zed"))); snap("71-saloon")
    }

}

class ConnectTest : AppBench() {
    /** The app hosts, a second player joins over a real socket, and the round starts on both. */
    @Test fun hostsAGuestOverRealSockets() {
        val inbox = ConcurrentLinkedQueue<JSONObject>()
        val found = ConcurrentLinkedQueue<Found>()
        val peer = ConcurrentLinkedQueue<String>()
        val guest = LanTransport(object : TransportEvents {
            override fun onFound(f: Found) { found.add(f) }
            override fun onConnected(peer0: String) { peer.add(peer0) }
            override fun onMessage(peer0: String, text: String) { inbox.add(JSONObject(text)) }
            override fun onGone(peer0: String) {}
        })
        fun await(what: String, ok: () -> Boolean) {
            repeat(120) { shadowOf(Looper.getMainLooper()).idle(); if (ok()) return; Thread.sleep(50) }
            fail("no $what. Screen: ${words()} inbox: $inbox")
        }
        guest.search(); Thread.sleep(200)
        click("Start a duel"); snap("21-waiting")
        await("host shout") { found.any { it.name == "robolectric" } } // not a real phone on this Wi-Fi
        guest.join(found.first { it.name == "robolectric" }); await("connection") { peer.isNotEmpty() }
        guest.send(peer.first(), """{"k":"hello","id":"g1","name":"Nadia"}""")
        await("lobby") { "Nadia" in words() }; snap("22-lobby")
        act.show(Screen(Look.PAPER, "LEGEND", "", lines = listOf("Yaqzan 3, Nadia 1"), fate = Fate.WIN)); snap("27-rematch")
        guest.send(peer.first(), "not json"); guest.send(peer.first(), "{}")
        guest.send(peer.first(), """{"k":"ping","id":"g1","t":5}""")
        await("pong") { inbox.any { it.getString("k") == "pong" } }
        click("Pick a game"); snap("72-modes-two"); click("Rusty gun")
        assertTrue("a tap explains, it does not start", inbox.none { it.getString("k") == "round" })
        act.stage.frozenAt = null; val c = Canvas(Bitmap.createBitmap(108, 240, Bitmap.Config.ARGB_8888))
        repeat(200) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16)); act.stage.draw(c) }; act.stage.frozenAt = 3f
        assertFalse("it comes to a stop", act.stage.scene!!.spinner!!.moving); assertEquals("RUSTY", Mode.entries[act.stage.scene!!.spinner!!.top].name); snap("75-rusty-picked"); click("Play")
        await("round") { inbox.any { it.getString("k") == "round" && it.getString("mode") == "RUSTY" } }
        assertTrue(words(), "Point at NADIA" in words()); hold(5.0, 0.0, 500); volume(); assertTrue(words(), "Rusty gun" in words())
        guest.stop()
        await("guest leaving") { "Nadia left" in words() }
        click("Leave"); assertTrue(words(), "Hunt outlaws" in words())
    }

    /** The whole app twice, a host and a guest, over real sockets. Both see the picker, and the guest picks. */
    @Test fun bothPhonesSeeAndUseThePicker() {
        val a = act; val b = Robolectric.buildActivity(MainActivity::class.java).setup().get(); b.stage.frozenAt = 3f
        a.getSharedPreferences("duel", 0).edit().putString("name", "Yaqzan").apply()
        val both = listOf(a, b); val c = Canvas(Bitmap.createBitmap(108, 240, Bitmap.Config.ARGB_8888))
        fun await(what: String, ok: () -> Boolean) {
            repeat(200) { shadowOf(Looper.getMainLooper()).idle(); if (ok()) return; Thread.sleep(25) }
            fail("no $what. Screens: ${both.map { on(it) { words() } }}")
        }
        fun turnOut() { both.forEach { it.stage.frozenAt = null }; repeat(150) { Thread.sleep(2); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16)); both.forEach { it.stage.draw(c) } }; both.forEach { it.stage.frozenAt = 3f } }
        fun tops() = both.map { Mode.entries[it.stage.scene!!.spinner!!.top].name }
        on(a) { click("Start a duel") }; on(b) { click("Join a duel") }
        val name = on(a) { words() }.let { Regex("([^|]+)'s saloon").find(it)!!.groupValues[1].trim() }
        await("the host in the list") { on(b) { "$name (Wi-Fi)" in words() } }; on(b) { click("$name (Wi-Fi)") }
        await("the choice on both") { both.all { on(it) { "Pick a game" in words() } } }; on(b) { snap("78-guest-saloon") }
        on(b) { click("Pick a game") }; await("the picker on both") { both.all { it.stage.scene is ModeScene } }; assertEquals(listOf("QUICK", "QUICK"), tops())
        on(b) { click("Rusty gun") }; await("the host to follow") { a.stage.scene!!.spinner!!.moving }; turnOut(); assertEquals(listOf("RUSTY", "RUSTY"), tops())
        on(a) { click("High noon") }; await("the guest to follow") { b.stage.scene!!.spinner!!.moving }; turnOut(); assertEquals(listOf("NOON", "NOON"), tops()); on(b) { snap("79-guest-picker") }
        on(b) { click("Back") }; await("the saloon on both") { both.all { on(it) { "Pick a game" in words() } } }
        on(a) { click("Pick a game") }; await("the picker again") { both.all { it.stage.scene is ModeScene } }; assertEquals("remembers the last one", listOf("NOON", "NOON"), tops())
        on(b) { click("Play") }; await("the round on both") { both.all { on(it) { "Point at" in words() } } }
        both.forEach { on(it) { act.onBackPressed(); act.onBackPressed() } }
    }

    /** The app joins somebody else's duel, and drops hosts that vanish from its list. */
    @Test fun joinsAHostOverRealSockets() {
        val got = ConcurrentLinkedQueue<JSONObject>()
        val peer = ConcurrentLinkedQueue<String>()
        val host = LanTransport(object : TransportEvents {
            override fun onFound(f: Found) {}
            override fun onConnected(peer0: String) { peer.add(peer0) }
            override fun onMessage(peer0: String, text: String) { got.add(JSONObject(text)) }
            override fun onGone(peer0: String) {}
        })
        fun await(what: String, ok: () -> Boolean) {
            repeat(120) { shadowOf(Looper.getMainLooper()).idle(); if (ok()) return; Thread.sleep(50) }
            fail("no $what. Screen: ${words()}")
        }
        click("Join a duel"); snap("23-looking"); host.host("Nadia")
        await("Nadia in the list") { "Nadia (Wi-Fi)" in words() }
        assertEquals(1, views().filterIsInstance<Button>().count { it.text.startsWith("Nadia") }); snap("24-found")
        click("Nadia"); await("hello") { got.any { it.getString("k") == "hello" } }
        host.send(peer.first(), """{"k":"lobby","round":1,"note":"","players":[{"id":"h","name":"Nadia"},{"id":"me","name":"Yaqzan"}]}""")
        await("lobby") { "Nadia's saloon" in words() }; snap("25-guest")
        assertFalse("1.3 can't share its picker", "Pick a game" in words()); assertTrue(words(), "Nadia starts the duel" in words())
        host.stop(); await("lost host") { "Lost the connection" in words() }
    }
}
