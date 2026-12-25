package com.yaqzans.phoneduel

import android.content.Context
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import com.yaqzans.phoneduel.core.Found
import com.yaqzans.phoneduel.core.Transport
import com.yaqzans.phoneduel.core.TransportEvents

/** Phone to phone over Bluetooth and Wi-Fi radios, with no network at all. */
class NearbyTransport(
    context: Context,
    private val myName: String,
    private val events: TransportEvents,
    private val problem: (String) -> Unit,
) : Transport {
    private val client = Nearby.getConnectionsClient(context)
    private val service = "com.yaqzans.phoneduel"

    private val payloads = object : PayloadCallback() {
        override fun onPayloadReceived(peer: String, p: Payload) {
            p.asBytes()?.let { events.onMessage(peer, String(it)) }
        }
        override fun onPayloadTransferUpdate(peer: String, u: PayloadTransferUpdate) {}
    }

    private val life = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(peer: String, info: ConnectionInfo) {
            client.acceptConnection(peer, payloads)
        }
        override fun onConnectionResult(peer: String, r: ConnectionResolution) {
            if (r.status.isSuccess) events.onConnected(peer) else events.onGone(peer)
        }
        override fun onDisconnected(peer: String) = events.onGone(peer)
    }

    override fun host(name: String) {
        client.startAdvertising(name, service, life,
            AdvertisingOptions.Builder().setStrategy(Strategy.P2P_STAR).build())
            .addOnFailureListener { problem("Direct connection is off (${it.message}). Same Wi-Fi or hotspot still works.") }
    }

    override fun search() {
        client.startDiscovery(service, object : EndpointDiscoveryCallback() {
            override fun onEndpointFound(id: String, info: DiscoveredEndpointInfo) =
                events.onFound(Found(id, info.endpointName.take(14), "direct", id))
            override fun onEndpointLost(id: String) = events.onLost(id)
        }, DiscoveryOptions.Builder().setStrategy(Strategy.P2P_STAR).build())
            .addOnFailureListener { problem("Direct connection is off (${it.message}). Same Wi-Fi or hotspot still works.") }
    }

    override fun join(f: Found) {
        client.stopDiscovery()
        client.requestConnection(myName, f.key, life).addOnFailureListener { events.onGone(f.key) }
    }

    override fun send(peer: String, text: String) {
        client.sendPayload(peer, Payload.fromBytes(text.toByteArray()))
    }

    override fun stopLooking() {
        client.stopAdvertising()
        client.stopDiscovery()
    }

    override fun stop() {
        stopLooking()
        client.stopAllEndpoints()
    }
}
