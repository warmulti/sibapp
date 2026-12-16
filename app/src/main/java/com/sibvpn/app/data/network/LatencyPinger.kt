package com.sibvpn.app.data.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

object LatencyPinger {
    /**
     * Measures TCP handshake latency in milliseconds. Returns -1 if unreachable.
     */
    suspend fun pingTcp(host: String, port: Int, timeoutMs: Int = 2500): Int = withContext(Dispatchers.IO) {
        if (host.isBlank() || port <= 0) return@withContext -1
        val start = System.currentTimeMillis()
        try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), timeoutMs)
            }
            (System.currentTimeMillis() - start).toInt().coerceAtLeast(1)
        } catch (_: Exception) {
            -1
        }
    }
}
