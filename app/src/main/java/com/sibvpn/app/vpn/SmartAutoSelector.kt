package com.sibvpn.app.vpn

import android.content.Context
import com.sibvpn.app.data.model.VpnProfile
import com.sibvpn.app.data.model.VpnProtocol
import com.sibvpn.app.data.network.LatencyPinger
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.io.File

data class RankedCandidate(
    val profile: VpnProfile,
    val latencyMs: Int,
    val score: Int,
    val engineReady: Boolean,
    val readinessNote: String = ""
)

/**
 * Windscribe-style Smart Auto Selector:
 * Probes all synced MikroTik & 3X-UI servers in parallel, verifies which protocol engines
 * can execute on this device right now, and builds an ordered auto-failover queue
 * balancing protocol reliability + lowest latency.
 */
object SmartAutoSelector {

    /**
     * Lower penalty = higher preference in Auto mode (e.g. censorship-resistant & modern first).
     */
    fun protocolPenalty(protocol: VpnProtocol): Int = when (protocol) {
        VpnProtocol.REALITY -> 0
        VpnProtocol.VLESS -> 10
        VpnProtocol.WIREGUARD -> 15
        VpnProtocol.SSTP -> 25
        VpnProtocol.VMESS -> 35
        VpnProtocol.L2TP -> 45
        VpnProtocol.OPENVPN -> 60
        VpnProtocol.PPTP -> 250
    }

    /**
     * Checks whether the required native core / configuration exists on this Android device
     * so Auto Mode skips unconfigured or unavailable engines instead of wasting time.
     */
    fun checkEngineReadiness(context: Context, profile: VpnProfile): Pair<Boolean, String> {
        return when (profile.protocol) {
            VpnProtocol.WIREGUARD -> {
                if (profile.configText.contains("PrivateKey", ignoreCase = true) &&
                    profile.configText.contains("PublicKey", ignoreCase = true)
                ) {
                    true to "آماده (GoBackend)"
                } else {
                    false to "کلید WireGuard ناقص است"
                }
            }
            VpnProtocol.SSTP, VpnProtocol.L2TP -> {
                if (profile.host.isNotBlank() && profile.username.isNotBlank()) {
                    true to "آماده (Pure-Kotlin PPP)"
                } else {
                    false to "نام کاربری یا آدرس سرور خالی است"
                }
            }
            VpnProtocol.REALITY, VpnProtocol.VLESS, VpnProtocol.VMESS -> {
                val hasLink = profile.rawUri.isNotBlank() || profile.configText.trim().startsWith("{")
                val hasLibbox = runCatching { Class.forName("io.nekohasekai.libbox.Libbox") }.isSuccess
                val hasBin = File(context.applicationInfo.nativeLibraryDir, "libsingbox.so").let {
                    it.exists() && it.canExecute()
                }
                when {
                    !hasLink -> false to "لینک Xray موجود نیست"
                    hasLibbox || hasBin -> true to "آماده (sing-box)"
                    else -> false to "هسته libbox.aar اضافه نشده"
                }
            }
            VpnProtocol.OPENVPN -> {
                val hasCfg = profile.configText.isNotBlank()
                val hasBin = File(context.applicationInfo.nativeLibraryDir, "libovpnexec.so").let {
                    it.exists() && it.canExecute()
                }
                when {
                    !hasCfg -> false to "کانفیگ .ovpn موجود نیست"
                    hasBin -> true to "آماده (OpenVPN)"
                    else -> false to "هسته libovpnexec.so اضافه نشده"
                }
            }
            VpnProtocol.PPTP -> {
                val rooted = runCatching {
                    Runtime.getRuntime().exec(arrayOf("su", "-c", "which pppd")).waitFor() == 0
                }.getOrDefault(false)
                if (rooted) true to "آماده (Root GRE)" else false to "نیازمند Root برای GRE"
            }
        }
    }

    /**
     * Pure ranking function (also directly unit-testable).
     */
    fun rankCandidates(candidates: List<RankedCandidate>): List<RankedCandidate> {
        return candidates.sortedWith(
            compareByDescending<RankedCandidate> { it.engineReady }
                .thenByDescending { it.latencyMs > 0 }
                .thenBy { it.score }
        )
    }

    /**
     * Probes all profiles in parallel and returns an ordered failover queue of ready candidates.
     */
    suspend fun selectBestQueue(
        context: Context,
        profiles: List<VpnProfile>,
        maxCandidates: Int = 6
    ): List<RankedCandidate> = coroutineScope {
        if (profiles.isEmpty()) return@coroutineScope emptyList()

        VpnStateStore.log("AUTO", "اسکن هوشمند ${profiles.size} سرور و پروتکل برای یافتن بهترین اتصال...")

        val probed = profiles.map { profile ->
            async {
                val (ready, note) = checkEngineReadiness(context, profile)
                // Only probe TCP latency for ready engines (UDP protocols like WG/L2TP still get prioritized if ready)
                val isUdpOnly = profile.protocol == VpnProtocol.WIREGUARD || profile.protocol == VpnProtocol.L2TP ||
                    (profile.protocol == VpnProtocol.OPENVPN && !profile.transport.equals("tcp", ignoreCase = true))

                val ping = if (!ready) {
                    -1
                } else if (isUdpOnly) {
                    // For UDP-only protocols, probe common TCP port (443/80/port) to measure host RTT without falsely failing UDP
                    val tcpCheck = LatencyPinger.pingTcp(profile.host, 443, 1800)
                        .takeIf { it > 0 }
                        ?: LatencyPinger.pingTcp(profile.host, 80, 1500).takeIf { it > 0 }
                        ?: 120 // Assume moderate latency when server only exposes UDP port
                    tcpCheck
                } else {
                    LatencyPinger.pingTcp(profile.host, profile.port, 2200)
                }

                val effectiveLatency = if (ping > 0) ping else 9999
                val score = effectiveLatency + protocolPenalty(profile.protocol)
                RankedCandidate(
                    profile = profile.copy(latencyMs = if (ping > 0) ping else -1),
                    latencyMs = ping,
                    score = score,
                    engineReady = ready,
                    readinessNote = note
                )
            }
        }.awaitAll()

        val ranked = rankCandidates(probed)
        val readyOnly = ranked.filter { it.engineReady }
        val finalQueue = (if (readyOnly.isNotEmpty()) readyOnly else ranked).take(maxCandidates)

        finalQueue.forEachIndexed { idx, c ->
            val pingStr = if (c.latencyMs > 0) "${c.latencyMs}ms" else "نامشخص"
            VpnStateStore.log(
                "AUTO",
                "#${idx + 1}: ${c.profile.name} [${c.profile.protocol.shortBadge}] ($pingStr) • ${c.readinessNote}"
            )
        }
        finalQueue
    }
}
