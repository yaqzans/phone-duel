package com.yaqzans.phoneduel

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.SoundPool
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.Toast
import com.yaqzans.phoneduel.core.*
import org.json.JSONException
import org.json.JSONObject
import java.util.UUID
import kotlin.math.roundToInt

class MainActivity : Activity(), World, Fx, SensorEventListener {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var sensors: SensorManager
    private lateinit var vibrator: Vibrator
    private lateinit var pool: SoundPool
    private val soundIds = HashMap<Sound, Int>()
    private var darkLock: PowerManager.WakeLock? = null
    private lateinit var awake: PowerManager.WakeLock
    private var multicast: WifiManager.MulticastLock? = null

    internal lateinit var stage: Stage
    private var game: Game? = null
    private var solo = false
    private var lastPick = Mode.QUICK.ordinal // the easiest one to start with
    private var volumeBefore = -1
    private var muted = false
    private var lastBack = -60_000L
    private val prefs by lazy { getSharedPreferences("duel", MODE_PRIVATE) }
    private val myName get() = prefs.getString("name", null)?.takeIf { it.isNotBlank() } ?: Build.MODEL.take(14)

    // ------------------------------------------------------------ setup

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        volumeControlStream = AudioManager.STREAM_MUSIC
        sensors = getSystemService(SENSOR_SERVICE) as SensorManager
        @Suppress("DEPRECATION")
        vibrator = getSystemService(VIBRATOR_SERVICE) as Vibrator
        val power = getSystemService(POWER_SERVICE) as PowerManager
        // In a pocket the screen goes off, and many phones then put the processor to sleep too: no
        // movement seen, no timers, no bell. This keeps it awake while a round is on.
        awake = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "phoneduel:awake").apply { setReferenceCounted(false) }
        // The trick phone calls use: screen really off while covered, buttons still ours.
        if (power.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) {
            darkLock = power.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "phoneduel:pocket")
                .apply { setReferenceCounted(false) }
        }
        multicast = (applicationContext.getSystemService(WIFI_SERVICE) as WifiManager)
            .createMulticastLock("phoneduel").apply { setReferenceCounted(false) }
        pool = SoundPool.Builder().setMaxStreams(8).setAudioAttributes(playing).build()
        Sound.entries.forEach { soundIds[it] = pool.load(this, file(it), 1) }
        // The theme plays once, when the game opens.
        pool.setOnLoadCompleteListener { _, id, _ -> if (id == soundIds[Sound.THEME] && stage.scene is HomeScene) sound(Sound.THEME) }

        stage = Stage(this)
        muted = prefs.getBoolean("muted", false) || intent.getBooleanExtra("quiet", false)
        // Closed in the middle of a game last time? Then the volume is still where we put it.
        volumeBefore = prefs.getInt("volumeBefore", -1)
        loud(false)
        stage.soundOn = !muted
        stage.flipSound = { mute(!muted) }
        stage.onClick = { sound(Sound.EMPTY); buzz(longArrayOf(12)) }
        stage.exit = { if (solo) bountyBoard() else home() }
        setContentView(stage)
        home()
    }

    private val playing = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()

    /**
     * The volume buttons are the trigger, so nobody can turn it up mid duel. Do it for them, and put
     * it back after. Not with headphones on, that would hurt.
     */
    private fun mute(on: Boolean) {
        muted = on
        prefs.edit().putBoolean("muted", on).apply()
        if (on) { pool.autoPause(); hush() }
        loud(!on && inPlay())
        stage.soundOn = !on
        stage.rebuild()
    }

    private fun loud(on: Boolean) {
        val audio = getSystemService(AUDIO_SERVICE) as AudioManager
        val now = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        if (on) {
            val want = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) * 85 / 100
            val ears = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
                it.type in setOf(AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                    22, 23, 26) // USB headset, hearing aid, Bluetooth LE headset. Not SCO: a watch has that, and music never plays there
            }
            // Silent mode, or turned all the way down, means they want it quiet.
            if (muted || now == 0 || audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
            if (volumeBefore >= 0 || ears || now >= want) return
            volumeBefore = now
            prefs.edit().putInt("volumeBefore", now).commit()
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, want, 0)
        } else if (volumeBefore >= 0) {
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, volumeBefore, 0)
            volumeBefore = -1
            prefs.edit().remove("volumeBefore").apply()
        }
    }

    override fun onWindowFocusChanged(has: Boolean) {
        super.onWindowFocusChanged(has)
        if (has) hideBars()
    }

    @Suppress("DEPRECATION")
    private fun hideBars() {
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
            View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
    }

    override fun onStop() {
        super.onStop()
        hush()
        listen(false)
        loud(false)
        if (inPlay() && game != null) {
            game?.onAsleep()
            pocketMode(false)
        } else if (party != null || solo) home("Closed because you left the app.")
    }

    override fun onStart() {
        super.onStart()
        if (game != null) { listen(true); if (inPlay()) loud(true) }
    }

    override fun onDestroy() {
        leave()
        pool.release()
        main.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    // ------------------------------------------------------------ screens

    private fun home(note: String = "") {
        leave()
        glow(-1f)
        if (sensors.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR) == null) {
            stage.show(PosterScene("WE REGRET TO SAY", "NO\nGYRO", "This phone can't feel itself moving, so it can't duel. Sorry."))
            return
        }
        stage.show(HomeScene(note,
            start = { saveName(); withRadios { hostDuel() } },
            join = { saveName(); withRadios { findDuel() } },
            alone = { saveName(); bountyBoard() },
            name = Field(nameBox(), 60f, 702f, 240f, 44f, 28f)))
    }

    private fun nameBox() = EditText(this).apply {
        id = R.id.name
        setText(myName)
        hint = "Your name"
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        imeOptions = EditorInfo.IME_ACTION_DONE
        filters = arrayOf(InputFilter.LengthFilter(14))
        typeface = Typeface.createFromAsset(assets, "fonts/anton.ttf")
        setTextColor(Color.WHITE)
        setHintTextColor(0xCCFFFFFF.toInt())
        background = null
        setPadding(0, 0, 0, 0)
        gravity = Gravity.CENTER
        setOnEditorActionListener { v, _, _ -> saveName(); v.clearFocus(); true }
    }

    private fun saveName() {
        hush()
        val n = findViewById<EditText>(R.id.name)?.text?.toString()?.trim() ?: return
        prefs.edit().putString("name", n).apply()
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
            .hideSoftInputFromWindow(stage.windowToken, 0)
        hideBars()
    }

    private fun bountyBoard() {
        leave()
        glow(-1f)
        val caught = prefs.getInt("caught", 0)
        val best = prefs.getLong("best", 0)
        val next = Outlaw.at(caught)
        val story = if (caught == 0) "Six outlaws, each quicker than the last. Nobody else needed."
            else "Caught: $caught." + (if (best > 0) " Fastest: ${Game.seconds(best)}." else "") + "\nNext: ${next.name}, \$${next.reward}."
        stage.show(PosterScene("ALL BY YOURSELF", "BOUNTY\nHUNT", story,
            choices = listOf((if (caught == 0) "Start hunting" else "Keep hunting") to { hunt() }, "Learn the sounds" to { learnSounds() }),
            quiet = listOfNotNull(if (caught > 0) "Start over" to { prefs.edit().remove("caught").apply(); bountyBoard() } else null, "Back" to { home() })))
    }

    private fun hunt() {
        leave()
        solo = true
        val nobody = object : Link {
            override fun toHost(m: JSONObject) {}
            override fun toGuest(id: String, m: JSONObject) {}
            override fun hostLost() {}
        }
        game = Game("me", myName, true, this, nobody, this, bounty = prefs.getInt("caught", 0)) { caught, ms ->
            val best = prefs.getLong("best", 0)
            prefs.edit().putInt("caught", caught).putLong("best", if (ms > 0 && (best == 0L || ms < best)) ms else best).apply()
        }
        listen(true)
        game?.start()
    }

    /** Tap to hear and feel each thing the phone can tell you while you're not looking at it. */
    private fun learnSounds() {
        loud(true)
        stage.show(PosterScene("TAP TO HEAR AND FEEL", "SOUNDS", "Instruments: FluidR3 by Frank Wen, CC BY 3.0",
            choices = listOf("Aim is set" to Cue.MARKED, "Ready, now wait" to Cue.SET, "The bell: draw!" to Cue.DRAW, "You win" to Cue.WIN, "You're dead" to Cue.DEAD,
                "Too soon" to Cue.TOO_SOON, "Missed" to Cue.MISS).map { (name, c) -> name to { cue(c) } }, quiet = listOf("Back" to { bountyBoard() })))
    }

    /** The picker is the same screen on every phone, so all of it goes through the game. */
    override fun menu(m: Menu) {
        val g = game ?: return
        if (!m.moving) lastPick = Math.floorMod(m.turn.roundToInt(), 6)
        val open = stage.scene as? ModeScene
        if (open == null) {
            log("screen: picker")
            glow(-1f)
            stage.show(ModeScene({ g.play(it) }, m.knockout, { g.flipRule() }, "Back" to { g.closeMenu() }, m.turn.roundToInt()).also { it.spinner.onTurn = g::turnMenu })
            return
        }
        open.mover = g.players.firstOrNull { it.id == m.by && it.id != g.myId }?.name ?: ""
        if (open.rule(m.knockout)) stage.rebuild()
        if (m.follow) stage.lead(m.turn, m.moving, m.spun)
    }

    /** Gives whatever the game says its look, plus the buttons that make sense right now. */
    override fun show(s: Screen) {
        log("screen: ${s.big.replace('\n', ' ')}")
        // Nearly black in the pocket, full blast when it matters.
        glow(when (s.look) { Look.DARK -> 0.02f; Look.SALOON, Look.POSTER, Look.PAPER -> -1f; else -> 1f })
        val g = game
        if (g != null) loud(g.phase != Phase.LOBBY)
        val duels = if (g?.canPick == true) listOf("Pick a game" to { g.openMenu(lastPick) }, "Shuffle them all" to { g.play(null) })
            else emptyList()
        val leave = "Leave" to { home() }
        stage.show(when (s.look) {
            Look.SALOON -> if (s.lines.isEmpty()) StreetScene("Knock", "KNOCK", s.small, emptyList(), leave, knocking = true)
                else SaloonScene(s.lines.first(), s.lines, s.small, when {
                    duels.isNotEmpty() -> ""
                    g?.isHost == true -> "Tell them to press Join."
                    else -> "${s.lines.first()} starts the duel."
                }, duels, leave)
            Look.MARK -> MarkScene(s.big, s.small)
            Look.READY -> ReadyScene(s.big, s.small)
            Look.WANTED -> WantedScene(s.outlaw!!, s.big, s.small)
            Look.REPLAY -> ReplayScene(s.big, s.small, s.draws, s.bell)
            Look.DARK -> DarkScene(s.big, s.small, s.bullets)
            Look.GUN -> GunScene(s.big, s.small, s.bullets, s.fired)
            Look.FATE -> FateScene(s.fate, s.big, s.small)
            Look.PAPER -> PaperScene(s.big, s.fate == Fate.WIN, s.lines.joinToString(), s.small, duels, leave)
            Look.POSTER -> PosterScene(s.head, s.big, s.small, stamp = s.bullets?.let { if (it == 1) "1 BULLET LEFT" else "$it BULLETS LEFT" } ?: "")
        })
    }

    private fun glow(level: Float) { window.attributes = window.attributes.apply { screenBrightness = level } }

    // ------------------------------------------------------------ connecting

    private var transports = listOf<Transport>()
    private var party: Party? = null

    /** One hosting or joining session. Late callbacks from an old one are ignored. */
    private inner class Party(val hosting: Boolean) : Link {
        val idOf = HashMap<String, String>()                    // peer -> player id
        val routeOf = HashMap<String, Pair<Transport, String>>() // player id -> way to reach them
        var hostRoute: Pair<Transport, String>? = null
        var joining = false

        override fun toHost(m: JSONObject) { hostRoute?.let { it.first.send(it.second, m.toString()) } }
        override fun hostLost() = home("Lost the connection.")
        override fun toGuest(id: String, m: JSONObject) { routeOf[id]?.let { it.first.send(it.second, m.toString()) } }

        fun events(transport: () -> Transport) = object : TransportEvents {
            private fun ui(f: () -> Unit) { main.post { if (party === this@Party) f() } }
            override fun onFound(f: Found) = ui { if (!joining && game == null) addFound(f, transport()) }
            override fun onLost(same: String) = ui { dropFound(same) }
            override fun onConnected(peer: String) = ui {
                if (!hosting && hostRoute == null) {
                    hostRoute = transport() to peer
                    begin(this@Party)
                }
            }
            override fun onMessage(peer: String, text: String) = ui {
                try {
                    val m = JSONObject(text)
                    if (hosting && m.getString("k") == "hello") {
                        val g = game ?: return@ui
                        if (!g.canJoin) {
                            transport().send(peer, JSONObject().put("k", "full").toString())
                            return@ui
                        }
                        idOf[peer] = m.getString("id")
                        routeOf[m.getString("id")] = transport() to peer
                    }
                    if (m.getString("k") == "full") home("That duel is full or already going. Try again when it ends.") else game?.receive(m)
                } catch (e: JSONException) { /* garbled, skip it */ }
            }
            override fun onGone(peer: String) = ui {
                if (hosting) idOf.remove(peer)?.let { routeOf.remove(it); game?.onGuestGone(it) }
                else if (hostRoute == null || hostRoute?.second == peer) home("Lost the connection.")
            }
        }
    }

    private fun connect(p: Party): List<Transport> {
        party = p
        multicast?.acquire()
        lateinit var lan: Transport
        lateinit var near: Transport
        lan = LanTransport(p.events { lan })
        near = NearbyTransport(applicationContext, myName, p.events { near }) { why ->
            main.post { if (party === p) Toast.makeText(this, why, Toast.LENGTH_LONG).show() }
        }
        return listOf(lan, near).also { transports = it }
    }

    private fun hostDuel() {
        val p = Party(true)
        connect(p).forEach { it.host(myName) }
        begin(p)
    }

    private class Listing(var f: Found, val via: Transport, var seen: Long)
    private val listings = LinkedHashMap<String, Listing>()
    private fun findDuel() {
        val p = Party(false)
        listings.clear()
        showFound()
        connect(p).forEach { it.search() }
        sweepFound(p)
    }

    /** Wi-Fi hosts shout constantly, so one that goes quiet has stopped hosting. */
    private fun sweepFound(p: Party) {
        if (party !== p || p.joining || game != null) return
        listings.filter { it.value.f.via == LanTransport.WIFI && now() - it.value.seen > 4000 }.keys.forEach { dropFound(it) }
        after(1000) { sweepFound(p) }
    }

    private fun showFound() = stage.show(StreetScene("Find a", "DUEL",
        if (listings.isEmpty()) "Ask the other person to start one. Not showing up? Join the same Wi-Fi, or one phone's hotspot." else "Whose saloon?",
        listings.values.take(4).map { l -> "${l.f.name} (${l.f.via})" to { knock(l) } }, "Back" to { home() }))

    private fun dropFound(same: String) { if (listings.remove(same) != null && party?.joining == false && game == null) showFound() }

    private fun addFound(f: Found, t: Transport) {
        listings[f.same]?.let { it.f = f; it.seen = now(); return }
        listings[f.same] = Listing(f, t, now())
        showFound()
    }

    private fun knock(l: Listing) {
        val p = party ?: return
        if (p.joining) return
        p.joining = true
        stage.show(StreetScene("Knock", "KNOCK", "Asking ${l.f.name} to let you in.", emptyList(), "Back" to { home() }, knocking = true))
        l.via.join(l.f)
    }

    private fun begin(p: Party) {
        game = Game(UUID.randomUUID().toString().take(8), myName, p.hosting, this, p, this)
        if (!p.hosting) transports.forEach { it.stopLooking() }
        listen(true)
        game?.start()
    }

    private fun leave() {
        lastBack = -60_000L
        main.removeCallbacksAndMessages(null) // or the old round's bell still rings
        party = null
        game = null
        solo = false
        hush()
        loud(false)
        listen(false)
        pocketMode(false)
        transports.forEach { it.stop() }
        transports = emptyList()
        multicast?.let { if (it.isHeld) it.release() }
    }

    private var afterAsking: (() -> Unit)? = null
    private fun withRadios(f: () -> Unit) {
        val need = when {
            Build.VERSION.SDK_INT >= 33 -> listOf(Manifest.permission.BLUETOOTH_ADVERTISE, Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.NEARBY_WIFI_DEVICES)
            Build.VERSION.SDK_INT >= 31 -> listOf(Manifest.permission.BLUETOOTH_ADVERTISE, Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            else -> listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        }.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (need.isEmpty()) f() else { afterAsking = f; requestPermissions(need.toTypedArray(), 1) }
    }

    // Said no? Carry on, the Wi-Fi way needs none of these.
    override fun onRequestPermissionsResult(code: Int, p: Array<out String>, r: IntArray) {
        afterAsking?.let { afterAsking = null; it() }
    }

    // ------------------------------------------------------------ input

    private fun inPlay() = game?.phase?.let { it != Phase.LOBBY && it != Phase.MATCH_OVER } == true

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        val volume = e.keyCode == KeyEvent.KEYCODE_VOLUME_UP || e.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
        if (!volume || !inPlay()) return super.dispatchKeyEvent(e)
        if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0) trigger(e.eventTime)
        return true
    }

    /** Input events use a clock that stops in deep sleep, sensors use one that does not. */
    private fun trigger(eventTime: Long) {
        val t = eventTime + SystemClock.elapsedRealtime() - SystemClock.uptimeMillis()
        log("volume key in ${game?.phase}, sensor covered=$covered, ${SystemClock.uptimeMillis() - eventTime} ms old")
        game?.onTrigger(t)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (stage.scene is HomeScene) { @Suppress("DEPRECATION") super.onBackPressed(); return }
        if (game == null) { home(); return } // just a menu, nothing to lose
        val now = SystemClock.elapsedRealtime()
        if (now - lastBack < 2500) { if (solo) bountyBoard() else home() }
        else { lastBack = now; Toast.makeText(this, "Press back again to leave", Toast.LENGTH_SHORT).show() }
    }

    @SuppressLint("WakelockTimeout")
    private fun listen(on: Boolean) {
        if (on) awake.acquire(30 * 60_000L) else if (awake.isHeld) awake.release()
        sensors.unregisterListener(this)
        clockFix = null
        if (!on) return
        sensors.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)?.let { sensors.registerListener(this, it, 5000) }
        sensors.getDefaultSensor(Sensor.TYPE_PROXIMITY)?.let { sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_FASTEST) }
    }

    private var covered = false
    private var lastTilt = 0.0
    private fun log(s: String) { android.util.Log.i("PhoneDuel", s) }
    private var clockFix: Long? = null
    private val q = FloatArray(4)
    override fun onSensorChanged(e: SensorEvent) {
        // Some older phones stamp sensor events with a different clock. Shift those onto ours.
        val fix = clockFix ?: (SystemClock.elapsedRealtimeNanos() - e.timestamp)
            .let { if (kotlin.math.abs(it) > 1_000_000_000L) it else 0L }.also { clockFix = it }
        val t = (e.timestamp + fix) / 1_000_000
        val v = e.values
        when (e.sensor.type) {
            Sensor.TYPE_GAME_ROTATION_VECTOR -> {
                SensorManager.getQuaternionFromVector(q, v) // gives w, x, y, z
                val w = q[0].toDouble(); val x = q[1].toDouble(); val y = q[2].toDouble(); val z = q[3].toDouble()
                val edge = Vec.topEdge(x, y, z, w)
                lastTilt = edge.tilt
                game?.onPose(t, edge)
            }
            Sensor.TYPE_PROXIMITY -> {
                covered = v[0] < minOf(e.sensor.maximumRange, 5f)
                log("sensor covered=$covered in ${game?.phase}")
                game?.onCovered(t, covered)
            }
        }
    }
    override fun onAccuracyChanged(s: Sensor?, a: Int) {}

    // ------------------------------------------------------------ what the game asks for

    override fun now() = SystemClock.elapsedRealtime()
    override fun after(ms: Long, f: () -> Unit) { main.postDelayed(f, ms) }
    private var music = 0
    private fun hush() { if (music != 0) pool.stop(music); music = 0 }
    override fun sound(s: Sound) {
        if (muted) return
        val tune = s == Sound.THEME || s == Sound.STANDOFF
        if (tune || s == Sound.SET || s == Sound.BELL) hush()
        val stream = soundIds[s]?.let { pool.play(it, 1f, 1f, if (s == Sound.BELL || s == Sound.SHOT) 2 else 1, 0, 1f) } ?: 0
        if (tune) music = stream
    }

    private fun file(s: Sound) = when (s) {
        Sound.BELL -> R.raw.bell; Sound.SET -> R.raw.set; Sound.HIT -> R.raw.hit; Sound.SHOT -> R.raw.shot
        Sound.RICOCHET -> R.raw.ricochet; Sound.DIE -> R.raw.die; Sound.WIN -> R.raw.win; Sound.FOOT -> R.raw.foot
        Sound.CLUCK -> R.raw.cluck; Sound.CROW -> R.raw.crow; Sound.WIND -> R.raw.wind; Sound.TWIG -> R.raw.twig
        Sound.LOCK -> R.raw.lock; Sound.EMPTY -> R.raw.empty; Sound.TICK -> R.raw.tick; Sound.NOPE -> R.raw.nope
        Sound.KNOCK -> R.raw.knock; Sound.THEME -> R.raw.theme; Sound.STANDOFF -> R.raw.standoff
        Sound.FAKE_LOW -> R.raw.fake_low; Sound.FAKE_DULL -> R.raw.fake_dull
    }

    @Suppress("DEPRECATION")
    // Says "this is a game". Unlabelled buzzes count as key-tap feedback, and phones with that turned
    // off silently drop every one of them.
    override fun buzz(beat: LongArray) {
        val timed = longArrayOf(0) + beat
        if (Build.VERSION.SDK_INT >= 26) vibrator.vibrate(VibrationEffect.createWaveform(timed, IntArray(timed.size) { if (it % 2 == 1) 255 else 0 }, -1), playing)
        else vibrator.vibrate(timed, -1, playing)
    }

    override fun cue(c: Cue) { log("cue: $c, sensor covered=$covered, tilt ${lastTilt.toInt()}"); super.cue(c) }

    @SuppressLint("WakelockTimeout")
    override fun pocketMode(on: Boolean) {
        val l = darkLock ?: return
        if (on) l.acquire(5 * 60_000L) else if (l.isHeld) l.release(PowerManager.RELEASE_FLAG_WAIT_FOR_NO_PROXIMITY) // stay dark until it's out
    }
}
