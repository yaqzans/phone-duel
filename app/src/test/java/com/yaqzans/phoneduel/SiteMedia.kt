package com.yaqzans.phoneduel

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.EditText
import com.yaqzans.phoneduel.core.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.BufferedOutputStream
import java.io.File
import java.nio.ByteBuffer

/** Pictures and film for the website, drawn by the app itself. Only runs when asked: scripts/site_media.sh */
class SiteMedia : AppBench() {
    private val out = File("../runs/site").apply { mkdirs() }
    private val w = 720
    private val h = 1560
    private val none = emptyList<Pair<String, () -> Unit>>()
    private val back = "Back" to {}
    private val leave = "Leave" to {}

    @Before fun onlyWhenAsked() { assumeTrue(System.getenv("SITE_MEDIA") == "1") }

    private fun name(text: String) = Field(EditText(act).apply {
        setText(text); isCursorVisible = false; background = null; setPadding(0, 0, 0, 0); gravity = android.view.Gravity.CENTER
        setTextColor(android.graphics.Color.WHITE); typeface = android.graphics.Typeface.createFromAsset(act.assets, "fonts/anton.ttf")
    }, 60f, 702f, 240f, 44f, 28f)
    private fun home() = HomeScene("", {}, {}, {}, name("Yaqzan"))
    private fun modes() = ModeScene({}, null, {}, back)
    private fun arm(ms: Long, tilt: Double, from: Double = 0.35) = (-200..ms.toInt() step 20).map { at -> val k = ((at - ms * from) / (ms * 0.45)).coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) }; at to -84 + (84 + tilt) * k }
    private val draws = listOf(Draw("a", "Yaqzan", 0, Draw.What.SHOT, 540, Off(2.0, 9.0), arm(540, 5.0), true), Draw("b", "Nadia", 1, Draw.What.LATE, 0, Off(0.0, 0.0), arm(690, 4.0, 0.42).filter { it.first < 600 }, false))
    private fun replay() = ReplayScene(Mode.QUICK.title, "0.15 seconds in it.", draws, true)
    private fun saloon(vararg n: String, open: Boolean = true) = SaloonScene(n[0], n.toList(), "", if (open) "" else "Tell them to press Join.", if (open) listOf("Pick a game" to {}, "Shuffle them all" to {}) else none, leave)

    private val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(bmp)
    private fun put(s: Scene) {
        act.stage.show(s)
        act.stage.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        act.stage.layout(0, 0, w, h)
    }
    private fun frame(t: Float) { act.stage.frozenAt = t; act.stage.draw(canvas) }

    @Test fun shots() {
        fun shot(n: String, s: Scene, t: Float = 5f) { put(s); frame(t); File(out, "$n.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        shot("home", home()); shot("modes", modes()); shot("saloon", saloon("Yaqzan", "Nadia")); shot("saloon-six", saloon("Yaqzan", "Nadia", "Zed", "Ann", "Bob", "Rafi"))
        shot("saloon-wait", saloon("Yaqzan", open = false)); shot("street", StreetScene("Find a", "DUEL", "", listOf("Nadia (direct)" to {}, "Zed (Wi-Fi)" to {}), back))
        shot("mark", MarkScene("NADIA", "Any part of them is fine. You only do this once a match, so stay where you are."))
        for (m in Mode.entries) shot("mode-${m.name.lowercase()}", ReadyScene(m.title, m.rule))
        for (i in 0..5) shot("wanted-$i", Outlaw.at(i).let { WantedScene(it, it.mode.title, it.mode.rule) })
        shot("draw", GunScene("DRAW!", "", 6, false)); shot("bang", GunScene("BANG", "Headshot, 0.54 seconds", 5, true)); shot("jammed", GunScene("JAMMED", "Press again!", 6, false)); shot("pot", GunScene("$4", "Draw when you dare", 6, false))
        shot("win", FateScene(Fate.WIN, "YOU WIN", "Yaqzan\u00a02\u00a0\u00a0 Nadia\u00a01")); shot("dead", FateScene(Fate.DEAD, "DEAD", "Nadia wins."))
        shot("replay", replay(), 1.9f); shot("paper", PaperScene("LEGEND", true, "Yaqzan 3, Nadia 1", "", listOf("Pick a game" to {}, "Shuffle them all" to {}), leave)); shot("toosoon", PosterScene("FOR SHAME, FOR SHAME", "TOO SOON", "You drew before the bell."))
    }

    /** Raw frames, 30 a second, for ffmpeg. */
    private fun film(file: String, parts: List<Triple<Scene, Float, Float>>) {
        val buf = ByteBuffer.allocate(w * h * 4)
        BufferedOutputStream(File(out, "$file.rgba").outputStream(), 1 shl 20).use { o ->
            for ((s, from, seconds) in parts) {
                put(s)
                val sp = s.spinner
                val n = (seconds * 30).toInt()
                val flick = if (seconds > 3) 38 else 14
                for (i in 0 until n) {
                    if (sp != null) when {
                        i == flick -> sp.grab(sp.cx - 60, sp.cy - 110)
                        i in flick + 1..flick + 4 -> { val a = Math.toRadians(-118.0 + 24 * (i - flick)); sp.drag(sp.cx + 125 * Math.cos(a).toFloat(), sp.cy + 125 * Math.sin(a).toFloat(), 1 / 30f); if (i == flick + 4) sp.letGo() }
                        i > flick + 4 -> repeat(2) { sp.step(1 / 60f) }
                    }
                    frame(from + i / 30f)
                    buf.rewind(); bmp.copyPixelsToBuffer(buf); o.write(buf.array())
                }
            }
        }
    }

    @Test fun trailer() = film("trailer", listOf(
        Triple(home(), 0f, 4.2f), Triple(MarkScene("NADIA", "Any part of them is fine. You only do this once a match, so stay where you are."), 0f, 2.2f),
        Triple(ReadyScene(Mode.QUICK.title, Mode.QUICK.rule), 0f, 2.2f), Triple(DarkScene("STEADY", Mode.QUICK.rule, null), 0f, 3.0f), Triple(GunScene("DRAW!", "", 6, false), 0f, 0.6f),
        Triple(GunScene("BANG", "Headshot, 0.54 seconds", 5, true), 0f, 1.0f), Triple(FateScene(Fate.WIN, "YOU WIN", "Yaqzan\u00a02\u00a0\u00a0 Nadia\u00a01"), 0f, 2.0f), Triple(replay(), 0f, 4.4f),
        Triple(WantedScene(Outlaw.at(2), Outlaw.at(2).mode.title, Outlaw.at(2).mode.rule), 0f, 2.4f), Triple(modes(), 0f, 2.9f), Triple(saloon("Yaqzan", "Nadia", "Zed"), 0f, 2.6f), Triple(home(), 1.2f, 2.0f)))

    @Test fun replayLoop() = film("replay", listOf(Triple(replay(), 0f, 5.0f)))
}
