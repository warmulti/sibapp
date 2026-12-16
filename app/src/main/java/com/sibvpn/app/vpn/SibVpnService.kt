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
        const val ACTION_DISCONNECT = "com.sibvpn.app.ACTION_DISCONNECT"
        const val EXTRA_PROFILE_JSON = "extra_profile_json"
        const val CHANNEL_ID = "sibvpn_channel"
        private const val NOTIFICATION_ID = 44301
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
                startForeground(NOTIFICATION_ID, buildNotification(profile, "در حال اتصال..."))
                launchProfile(profile)
            }
        }
        return START_STICKY
    }

    private fun launchProfile(profile: VpnProfile) {
        stopCurrentEngine()
        VpnStateStore.setConnecting(profile, "اتصال با ${profile.protocol.displayName}...")

        val prefs = AppPreferences(applicationContext)
        val options = TunnelOptions(
            dnsPrimary = prefs.customDnsPrimary,
            dnsSecondary = prefs.customDnsSecondary,
            bypassLan = prefs.bypassLanEnabled,
            disallowedPackages = prefs.disallowedApps
        )

        val engine: ProtocolEngine = when (profile.protocol) {
            VpnProtocol.WIREGUARD -> WireGuardEngine(applicationContext)
            VpnProtocol.SSTP -> SstpEngine()
            VpnProtocol.L2TP -> L2tpEngine()
            VpnProtocol.PPTP -> PptpEngine()
            VpnProtocol.OPENVPN -> OpenVpnEngine()
            VpnProtocol.REALITY, VpnProtocol.VLESS, VpnProtocol.VMESS -> SingBoxXrayEngine()
        }
        activeEngine = engine

        // Start throughput speed calculator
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
                    updateNotification(profile, "متصل • ${profile.protocol.shortBadge} (${cur.assignedIp})")
                }
            }
        }

        engineJob = scope.launch {
            try {
                engine.start(this@SibVpnService, profile, options)
                if (VpnStateStore.state.value.status != ConnectionStatus.ERROR) {
                    VpnStateStore.setDisconnected("اتصال بسته شد")
                }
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
                description = "وضعیت اتصال SibVPN Multi-Protocol VPN"
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun updateNotification(profile: VpnProfile, text: String) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIFICATION_ID, buildNotification(profile, text))
    }

    private fun buildNotification(profile: VpnProfile, text: String): Notification {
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
            .setContentTitle("SibVPN • ${profile.name}")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)
            .addAction(0, "قطع اتصال", disconnectIntent)
            .build()
    }
}
