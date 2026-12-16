package com.sibvpn.app.vpn.engines

import android.content.Context
import android.net.VpnService
import com.sibvpn.app.data.model.VpnProfile
import com.sibvpn.app.vpn.ProtocolEngine
import com.sibvpn.app.vpn.TunnelOptions
import com.sibvpn.app.vpn.VpnStateStore
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.StringReader

/**
 * Production WireGuard Engine powered by the official com.wireguard.android:tunnel GoBackend.
 */
class WireGuardEngine(private val appContext: Context) : ProtocolEngine {

    override val engineName: String = "WireGuard (GoBackend)"

    private var backend: GoBackend? = null
    private var activeTunnel: SibVpnWgTunnel? = null
    @Volatile private var running = false

    private class SibVpnWgTunnel(private val tunnelName: String) : Tunnel {
        override fun getName(): String = tunnelName
        override fun onStateChange(newState: Tunnel.State) {
            VpnStateStore.log("WG", "تغییر وضعیت تونل WireGuard: $newState")
        }
    }

    override suspend fun start(
        service: VpnService,
        profile: VpnProfile,
        options: TunnelOptions
    ) = withContext(Dispatchers.IO) {
        val rawConfig = profile.configText.trim()
        if (rawConfig.isBlank()) {
            error("کانفیگ WireGuard (PrivateKey / PublicKey / Endpoint) برای این سرور تنظیم نشده است.")
        }

        val effectiveConfig = applyOptionsToWgConfig(rawConfig, options)
        val parsedConfig = Config.parse(BufferedReader(StringReader(effectiveConfig)))

        val wgBackend = backend ?: GoBackend(appContext).also { backend = it }
        val tunnel = SibVpnWgTunnel("sibvpn_wg").also { activeTunnel = it }

        VpnStateStore.log("WG", "راه‌اندازی تونل WireGuard GoBackend به ${profile.host}:${profile.port}...")
        wgBackend.setState(tunnel, Tunnel.State.UP, parsedConfig)
        running = true

        val assignedIp = parsedConfig.`interface`.addresses.firstOrNull()?.address?.hostAddress ?: "10.66.66.2"
        VpnStateStore.setConnected(profile, assignedIp, "متصل از طریق WireGuard")

        var prevRx = 0L
        var prevTx = 0L
        try {
            while (running && isActive) {
                delay(1000)
                val stats = runCatching { wgBackend.getStatistics(tunnel) }.getOrNull()
                if (stats != null) {
                    val rx = stats.totalRx()
                    val tx = stats.totalTx()
                    val dRx = (rx - prevRx).coerceAtLeast(0L)
                    val dTx = (tx - prevTx).coerceAtLeast(0L)
                    prevRx = rx
                    prevTx = tx
                    VpnStateStore.updateTraffic(dRx, dTx)
                    VpnStateStore.setRates(dRx, dTx)
                }
            }
        } catch (_: CancellationException) {
            // Normal shutdown
        } finally {
            stop()
        }
    }

    private fun applyOptionsToWgConfig(raw: String, options: TunnelOptions): String {
        val lines = raw.lines().toMutableList()
        val hasDns = lines.any { it.trim().startsWith("DNS", ignoreCase = true) }
        if (!hasDns && options.dnsPrimary.isNotBlank()) {
            val ifaceIdx = lines.indexOfFirst { it.trim().equals("[Interface]", ignoreCase = true) }
            if (ifaceIdx >= 0) {
                val dnsLine = if (options.dnsSecondary.isNotBlank()) {
                    "DNS = ${options.dnsPrimary}, ${options.dnsSecondary}"
                } else {
                    "DNS = ${options.dnsPrimary}"
                }
                lines.add(ifaceIdx + 1, dnsLine)
            }
        }
        return lines.joinToString("\n")
    }

    override fun stop() {
        running = false
        val wgBackend = backend
        val tunnel = activeTunnel
        if (wgBackend != null && tunnel != null) {
            runCatching { wgBackend.setState(tunnel, Tunnel.State.DOWN, null) }
        }
        activeTunnel = null
    }
}
