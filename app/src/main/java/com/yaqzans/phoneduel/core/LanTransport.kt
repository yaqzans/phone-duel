package com.yaqzans.phoneduel.core

import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.concurrent.thread

/** [key] is how to reach it, [same] recognises the same host seen twice. */
data class Found(val key: String, val name: String, val via: String, val same: String)

/** Called from background threads. The app moves everything onto the main thread. */
interface TransportEvents {
    fun onFound(f: Found)
    fun onLost(same: String) {}
    fun onConnected(peer: String)
    fun onMessage(peer: String, text: String)
    fun onGone(peer: String)
}

/** One way of moving text between phones. A guest has one peer (the host), a host has many. */
interface Transport {
    fun host(name: String)
    fun search()
    fun join(f: Found)
    fun send(peer: String, text: String)
    /** The match is on: stop looking for phones, keep the ones we have. */
    fun stopLooking()
    fun stop()
}

/** Same Wi-Fi or one phone's hotspot. The host shouts its name, guests connect to it. */
class LanTransport(private val events: TransportEvents, private val shoutPort: Int = 47474) : Transport {
    private class Peer(val socket: Socket) {
        val writer = Executors.newSingleThreadExecutor()
    }
    private val peers = ConcurrentHashMap<String, Peer>()
    @Volatile private var looking = false
    @Volatile private var server: ServerSocket? = null
    @Volatile private var ear: DatagramSocket? = null

    override fun host(name: String) {
        val s = ServerSocket(0)
        server = s
        looking = true
        thread(isDaemon = true) {
            try { while (true) attach(s.accept()) } catch (e: java.io.IOException) { /* closed */ }
        }
        thread(isDaemon = true) {
            val shout = JSONObject().put("app", APP).put("name", name).put("port", s.localPort).toString().toByteArray()
            DatagramSocket().use { d ->
                d.broadcast = true
                while (looking) {
                    for (a in broadcastAddresses()) {
                        try { d.send(DatagramPacket(shout, shout.size, a, shoutPort)) } catch (e: java.io.IOException) { /* that network is down */ }
                    }
                    Thread.sleep(700)
                }
            }
        }
    }

    override fun search() {
        looking = true
        thread(isDaemon = true) {
            try {
                val d = DatagramSocket(null)
                d.reuseAddress = true
                d.bind(InetSocketAddress(shoutPort))
                ear = d
                val buf = ByteArray(1024)
                while (looking) {
                    val p = DatagramPacket(buf, buf.size)
                    d.receive(p)
                    try {
                        val m = JSONObject(String(p.data, 0, p.length))
                        if (m.optString("app") == APP) {
                            val name = m.getString("name").take(14)
                            val port = m.getInt("port")
                            events.onFound(Found("${p.address.hostAddress}:$port", name, WIFI, "$name:$port"))
                        }
                    } catch (e: org.json.JSONException) { /* not ours */ }
                }
            } catch (e: java.io.IOException) { /* closed, or the port is taken */ }
        }
    }

    override fun join(f: Found) {
        thread(isDaemon = true) {
            try {
                val s = Socket()
                s.connect(InetSocketAddress(f.key.substringBeforeLast(":"), f.key.substringAfterLast(":").toInt()), 4000)
                attach(s)
            } catch (e: java.io.IOException) { events.onGone(f.key) }
        }
    }

    private fun attach(s: Socket) {
        s.tcpNoDelay = true
        val id = "${s.inetAddress.hostAddress}:${s.port}"
        peers[id] = Peer(s)
        events.onConnected(id)
        thread(isDaemon = true) {
            try {
                val r = BufferedReader(InputStreamReader(s.getInputStream()))
                while (true) events.onMessage(id, r.readLine() ?: break)
            } catch (e: java.io.IOException) { /* dropped */ }
            peers.remove(id)?.writer?.shutdown()
            s.close()
            events.onGone(id)
        }
    }

    override fun send(peer: String, text: String) {
        val p = peers[peer] ?: return
        try {
            p.writer.execute {
                try { p.socket.getOutputStream().write((text + "\n").toByteArray()) } catch (e: java.io.IOException) { p.socket.close() }
            }
        } catch (e: java.util.concurrent.RejectedExecutionException) { /* just left */ }
    }

    override fun stopLooking() {
        looking = false
        ear?.close()
    }

    override fun stop() {
        stopLooking()
        server?.close()
        peers.values.forEach { it.socket.close() }
    }

    private fun broadcastAddresses(): List<InetAddress> = try {
        NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp }
            .flatMap { i -> i.interfaceAddresses.mapNotNull { it.broadcast } }.distinct()
    } catch (e: java.io.IOException) { emptyList() }

    companion object {
        const val APP = "phone-duel-1"
        const val WIFI = "Wi-Fi"
    }
}
