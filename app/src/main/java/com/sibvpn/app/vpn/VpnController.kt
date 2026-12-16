package com.sibvpn.app.vpn

import android.content.Context
import android.content.Intent
import android.net.VpnService
import androidx.core.content.ContextCompat
import com.sibvpn.app.data.model.VpnProfile
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

object VpnController {
    private val json = Json { encodeDefaults = true }

    fun prepareVpnPermission(context: Context): Intent? = VpnService.prepare(context)

    fun connect(context: Context, profile: VpnProfile) {
        val intent = Intent(context, SibVpnService::class.java).apply {
            action = SibVpnService.ACTION_CONNECT
            putExtra(SibVpnService.EXTRA_PROFILE_JSON, json.encodeToString(profile))
        }
        ContextCompat.startForegroundService(context, intent)
    }

    /**
     * Windscribe-style Auto Best Server & Protocol connection:
     * Probes all profiles, picks the fastest reliable protocol, and automatically fails over if blocked.
     */
    fun connectAuto(context: Context, profiles: List<VpnProfile>) {
        val intent = Intent(context, SibVpnService::class.java).apply {
            action = SibVpnService.ACTION_CONNECT_AUTO
            putExtra(SibVpnService.EXTRA_PROFILES_LIST_JSON, json.encodeToString(profiles))
        }
        ContextCompat.startForegroundService(context, intent)
    }

    fun disconnect(context: Context) {
        val intent = Intent(context, SibVpnService::class.java).apply {
            action = SibVpnService.ACTION_DISCONNECT
        }
        context.startService(intent)
    }
}
