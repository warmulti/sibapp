package com.sibvpn.app.vpn

import android.net.VpnService
import com.sibvpn.app.data.model.VpnProfile

data class TunnelOptions(
    val dnsPrimary: String = "1.1.1.1",
    val dnsSecondary: String = "8.8.8.8",
    val bypassLan: Boolean = true,
    val disallowedPackages: Set<String> = emptySet()
)

interface ProtocolEngine {
    val engineName: String

    /**
     * Starts the tunnel on a background coroutine/thread and blocks until disconnected or failed.
     */
    suspend fun start(
        service: VpnService,
        profile: VpnProfile,
        options: TunnelOptions
    )

    /**
     * Stops the active tunnel and releases sockets/TUN descriptors cleanly.
     */
    fun stop()
}
