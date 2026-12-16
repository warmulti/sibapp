package com.sibvpn.app.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Build
import androidx.core.app.NotificationCompat
import com.sibvpn.app.MainActivity
import com.sibvpn.app.R
import com.sibvpn.app.data.model.VpnProfile
import com.sibvpn.app.data.model.VpnProtocol
import com.sibvpn.app.data.storage.AppPreferences
import com.sibvpn.app.vpn.engines.L2tpEngine
import com.sibvpn.app.vpn.engines.OpenVpnEngine
import com.sibvpn.app.vpn.engines.PptpEngine
import com.sibvpn.app.vpn.engines.SingBoxXrayEngine
import com.sibvpn.app.vpn.engines.SstpEngine
import com.sibvpn.app.vpn.engines.WireGuardEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

class SibVpnService : VpnService() {

    companion object {
        const val ACTION_CONNECT = "com.sibvpn.app.ACTION_CONNECT"
        const val ACTION_CONNECT_AUTO = "com.sibvpn.app.ACTION_CONNECT_AUTO"
        const val ACTION_DISCONNECT = "com.sibvpn.app.ACTION_DISCONNECT"
        const val EXTRA_PROFILE_JSON = "extra_profile_json"
        const val EXTRA_PROFILES_LIST_JSON = "extra_profiles_list_json"
        const val CHANNEL_ID = "sibvpn_channel"
        private const val NOTIFICATION_ID = 44301
        private const val AUTO_HANDSHAKE_TIMEOUT_MS = 12_000L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private var activeEngine: ProtocolEngine? = null
    private var engineJob: Job? = null
    private var rateMonitorJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_DISCONNECT -> {
                disconnectNow("اتصال توسط کاربر قطع شد")
                return START_NOT_STICKY
            }
            ACTION_CONNECT -> {
                val rawProfile = intent.getStringExtra(EXTRA_PROFILE_JSON)
                if (rawProfile.isNullOrBlank()) {
                    VpnStateStore.setError("پروفایل VPN ارسال نشد")
                    stopSelf()
                    return START_NOT_STICKY
                }
                val profile = runCatching { json.decodeFromString<VpnProfile>(rawProfile) }.getOrNull()
                if (profile == null) {
                    VpnStateStore.setError("خطا در خواندن پروفایل VPN")
                    stopSelf()
                    return START_NOT_STICKY
                }
                startForeground(NOTIFICATION_ID, buildNotification(profile.name, "در حال اتصال..."))
                launchSingleProfile(profile)
            }
            ACTION_CONNECT_AUTO -> {
                val rawList = intent.getStringExtra(EXTRA_PROFILES_LIST_JSON)
                val profiles = runCatching {
                    json.decodeFromString<List<VpnProfile>>(rawList.orEmpty())
                }.getOrDefault(emptyList())
                if (profiles.isEmpty()) {
                    VpnStateStore.setError("هیچ سروری برای اتصال هوشمند یافت نشد")
                    stopSelf()
                    return START_NOT_STICKY
                }
                startForeground(NOTIFICATION_ID, buildNotification("حالت هوشمند (Auto)", "در حال اسکن بهترین سرور و پروتکل..."))
                launchAutoBestFailover(profiles)
            }
        }
        return START_STICKY
    }

    private fun buildOptions(): TunnelOptions {
        val prefs = AppPreferences(applicationContext)
        return TunnelOptions(
            dnsPrimary = prefs.customDnsPrimary,
            dnsSecondary = prefs.customDnsSecondary,
            bypassLan = prefs.bypassLanEnabled,
            disallowedPackages = prefs.disallowedApps
        )
    }

    private fun createEngine(protocol: VpnProtocol): ProtocolEngine = when (protocol) {
        VpnProtocol.WIREGUARD -> WireGuardEngine(applicationContext)
        VpnProtocol.SSTP -> SstpEngine()
        VpnProtocol.L2TP -> L2tpEngine()
        VpnProtocol.PPTP -> PptpEngine()
        VpnProtocol.OPENVPN -> OpenVpnEngine()
        VpnProtocol.REALITY, VpnProtocol.VLESS, VpnProtocol.VMESS -> SingBoxXrayEngine()
    }

    private fun startRateMonitor(profile: VpnProfile) {
        rateMonitorJob?.cancel()
        rateMonitorJob = scope.launch {
            var lastRx = 0L
            var lastTx = 0L
            while (isActive) {
                delay(1000)
                val cur = VpnStateStore.state.value
                if (cur.status == ConnectionStatus.CONNECTED) {
                    val drx = (cur.rxBytes - lastRx).coerceAtLeast(0L)
                    val dtx = (cur.txBytes - lastTx).coerceAtLeast(0L)
                    lastRx = cur.rxBytes
                    lastTx = cur.txBytes
                    if (profile.protocol != VpnProtocol.WIREGUARD) {
                        VpnStateStore.setRates(drx, dtx)
                    }
                    updateNotification(
                        profile.name,
                        "متصل • ${profile.protocol.shortBadge}${if (cur.assignedIp.isNotBlank()) " (${cur.assignedIp})" else ""}"
                    )
                }
            }
        }
    }

    private fun launchSingleProfile(profile: VpnProfile) {
        stopCurrentEngine()
        VpnStateStore.setConnecting(profile, "اتصال با ${profile.protocol.displayName}...")
        val options = buildOptions()
        val engine = createEngine(profile.protocol)
        activeEngine = engine
        startRateMonitor(profile)

        engineJob = scope.launch {
            try {
                engine.start(this@SibVpnService, profile, options)
                if (VpnStateStore.state.value.status != ConnectionStatus.ERROR) {
                    VpnStateStore.setDisconnected("اتصال بسته شد")
                }
            } catch (_: CancellationException) {
                // Disconnected cleanly
            } catch (e: Exception) {
                val msg = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
                VpnStateStore.setError(msg)
            } finally {
                rateMonitorJob?.cancel()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    /**
     * Windscribe-style Auto Connect:
     * 1. Probes all servers in parallel via SmartAutoSelector.
     * 2. Tries each ranked server/protocol in order with a 12s handshake watchdog.
     * 3. Automatically rolls over to the next protocol/server if blocked or unresponsive.
     */
    private fun launchAutoBestFailover(profiles: List<VpnProfile>) {
        stopCurrentEngine()
        val options = buildOptions()

        engineJob = scope.launch {
            try {
                VpnStateStore.update {
                    it.copy(
                        status = ConnectionStatus.CONNECTING,
                        statusMessage = "اسکن هوشمند ${profiles.size} سرور برای انتخاب بهترین پروتکل...",
                        errorMessage = null,
                        rxBytes = 0L,
                        txBytes = 0L,
                        rxBps = 0L,
                        txBps = 0L
                    )
                }

                val queue = SmartAutoSelector.selectBestQueue(applicationContext, profiles, maxCandidates = 6)
                if (queue.isEmpty()) {
                    VpnStateStore.setError("هیچ سرور قابل اتصالی یافت نشد")
                    return@launch
                }

                var lastError = "اتصال به هیچ‌کدام از سرورها برقرار نشد"
                for ((idx, candidate) in queue.withIndex()) {
                    if (!isActive) break
                    val profile = candidate.profile
                    val pingInfo = if (candidate.latencyMs > 0) " (${candidate.latencyMs}ms)" else ""
                    val attemptMsg = "تلاش هوشمند ${idx + 1}/${queue.size}: ${profile.protocol.shortBadge} • ${profile.name}$pingInfo"
                    VpnStateStore.setConnecting(profile, attemptMsg)
                    updateNotification(profile.name, attemptMsg)

                    val engine = createEngine(profile.protocol)
                    activeEngine = engine
                    startRateMonitor(profile)

                    var timedOut = false
                    var connectedSuccessfully = false
                    var attemptError: String? = null

                    val runJob = launch {
                        try {
                            engine.start(this@SibVpnService, profile, options)
                        } catch (_: CancellationException) {
                            // Handled by watchdog or user stop
                        } catch (e: Exception) {
                            attemptError = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
                        }
                    }

                    // Watchdog: wait up to AUTO_HANDSHAKE_TIMEOUT_MS for engine to reach CONNECTED
                    val deadline = System.currentTimeMillis() + AUTO_HANDSHAKE_TIMEOUT_MS
                    while (runJob.isActive && isActive) {
                        val st = VpnStateStore.state.value.status
                        if (st == ConnectionStatus.CONNECTED) {
                            connectedSuccessfully = true
                            break
                        }
                        if (System.currentTimeMillis() >= deadline) {
                            timedOut = true
                            VpnStateStore.log("AUTO", "تایم‌اوت اتصال به ${profile.name} (${profile.protocol.shortBadge}) -> سوییچ خودکار...")
                            runCatching { engine.stop() }
                            runJob.cancel()
                            break
                        }
                        delay(250)
                    }

                    if (connectedSuccessfully) {
                        // Stay connected until disconnected or dropped
                        runJob.join()
                        if (VpnStateStore.state.value.status != ConnectionStatus.ERROR) {
                            VpnStateStore.setDisconnected("اتصال بسته شد")
                        }
                        return@launch
                    } else {
                        runJob.join()
                        rateMonitorJob?.cancel()
                        runCatching { engine.stop() }
                        activeEngine = null
                        lastError = when {
                            timedOut -> "تایم‌اوت روی ${profile.protocol.shortBadge} (${profile.host})"
                            !attemptError.isNullOrBlank() -> "${profile.protocol.shortBadge}: $attemptError"
                            else -> "اتصال ${profile.protocol.shortBadge} برقرار نشد"
                        }
                        if (idx + 1 < queue.size) {
                            VpnStateStore.log("AUTO", "$lastError — انتقال خودکار به گزینه بعدی...")
                        }
                    }
                }

                VpnStateStore.setError("همه سرورها و پروتکل‌ها تست شدند اما اتصال برقرار نشد. آخرین خطا: $lastError")
            } catch (_: CancellationException) {
                // Normal disconnect
            } finally {
                rateMonitorJob?.cancel()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private fun stopCurrentEngine() {
        rateMonitorJob?.cancel()
        rateMonitorJob = null
        runCatching { activeEngine?.stop() }
        activeEngine = null
        engineJob?.cancel()
        engineJob = null
    }

    private fun disconnectNow(reason: String) {
        stopCurrentEngine()
        VpnStateStore.setDisconnected(reason)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onRevoke() {
        disconnectNow("مجوز VPN توسط سیستم لغو شد")
        super.onRevoke()
    }

    override fun onDestroy() {
        stopCurrentEngine()
        scope.cancel()
        super.onDestroy()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.vpn_notification_channel),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "وضعیت اتصال SibVPN"
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun updateNotification(title: String, text: String) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIFICATION_ID, buildNotification(title, text))
    }

    private fun buildNotification(title: String, text: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val disconnectIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, SibVpnService::class.java).apply {
                action = ACTION_DISCONNECT
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_vpn_shield)
            .setContentTitle("SibVPN • $title")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)
            .addAction(0, "قطع اتصال", disconnectIntent)
            .build()
    }
}
