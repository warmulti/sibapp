package com.sibvpn.app.vpn.engines

import android.net.VpnService
import com.sibvpn.app.data.model.VpnProfile
import com.sibvpn.app.vpn.ProtocolEngine
import com.sibvpn.app.vpn.TunnelOptions
import com.sibvpn.app.vpn.VpnStateStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File

/**
 * OpenVPN (.ovpn) Engine with automatic SibVPN RADIUS auth-user-pass injection.
 *
 * Bridges directly to a bundled `libovpnexec.so` binary in jniLibs (from ics-openvpn / OpenVPN3)
 * and writes sanitized `.ovpn` + credential files inside private app storage.
 */
class OpenVpnEngine : ProtocolEngine {

    override val engineName: String = "OpenVPN (.ovpn)"

    @Volatile private var running = false
    private var ovpnProcess: Process? = null

    override suspend fun start(
        service: VpnService,
        profile: VpnProfile,
        options: TunnelOptions
    ) = withContext(Dispatchers.IO) {
        if (profile.configText.isBlank()) {
            error("محتوای فایل .ovpn برای این سرور تنظیم نشده است.")
        }

        running = true
        val workDir = File(service.filesDir, "openvpn").apply { mkdirs() }
        val authFile = File(workDir, "sibvpn_auth.txt")
        val cfgFile = File(workDir, "active.ovpn")

        val sanitized = prepareOvpnConfig(profile, authFile, options)
        cfgFile.writeText(sanitized)
        VpnStateStore.log("OVPN", "پروفایل OpenVPN آماده شد (${profile.host}:${profile.port})")

        val ovpnBin = File(service.applicationInfo.nativeLibraryDir, "libovpnexec.so")
        if (!ovpnBin.exists() || !ovpnBin.canExecute()) {
            error(
                "پروفایل OpenVPN و اطلاعات اکانت SibVPN آماده شد، اما هسته بومی libovpnexec.so در jniLibs قرار داده نشده است. فایل‌های ics-openvpn را از طریق اسکریپت fetch-vpn-cores.ps1 اضافه کنید."
            )
        }

        val proc = ProcessBuilder(
            ovpnBin.absolutePath,
            "--config", cfgFile.absolutePath,
            "--management-client",
            "--verb", "3"
        ).directory(workDir).redirectErrorStream(true).start()
        ovpnProcess = proc

        VpnStateStore.setConnected(profile, "TUN", "متصل از طریق OpenVPN")
        try {
            val reader = proc.inputStream.bufferedReader()
            while (running && isActive && proc.isAlive) {
                val line = reader.readLine() ?: break
                if (line.isNotBlank()) {
                    VpnStateStore.log("OVPN", line.take(120))
                }
                delay(50)
            }
        } catch (_: CancellationException) {
            // Normal disconnect
        } finally {
            stop()
            runCatching { authFile.delete() }
        }
    }

    private fun prepareOvpnConfig(profile: VpnProfile, authFile: File, options: TunnelOptions): String {
        val sb = StringBuilder()
        var hasAuthDirective = false

        profile.configText.lineSequence().forEach { raw ->
            val trimmed = raw.trim()
            if (trimmed.startsWith("auth-user-pass", ignoreCase = true)) {
                hasAuthDirective = true
                if (profile.username.isNotBlank()) {
                    authFile.writeText("${profile.username}\n${profile.password}\n")
                    sb.appendLine("auth-user-pass ${authFile.absolutePath}")
                }
            } else {
                sb.appendLine(raw)
            }
        }

        if (!hasAuthDirective && profile.username.isNotBlank()) {
            authFile.writeText("${profile.username}\n${profile.password}\n")
            sb.appendLine("auth-user-pass ${authFile.absolutePath}")
        }
        if (options.dnsPrimary.isNotBlank()) {
            sb.appendLine("dhcp-option DNS ${options.dnsPrimary}")
        }
        return sb.toString()
    }

    override fun stop() {
        running = false
        runCatching { ovpnProcess?.destroy() }
        ovpnProcess = null
    }
}
