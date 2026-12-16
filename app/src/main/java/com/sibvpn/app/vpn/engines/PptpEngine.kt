package com.sibvpn.app.vpn.engines

import android.net.VpnService
import com.sibvpn.app.data.model.VpnProfile
import com.sibvpn.app.vpn.ProtocolEngine
import com.sibvpn.app.vpn.TunnelOptions
import com.sibvpn.app.vpn.VpnStateStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer

/**
 * RFC 2637 PPTP Control Channel + Root GRE/pppd Handler.
 *
 * Important Android OS Constraint:
 * PPTP encapsulates PPP data inside IP Protocol 47 (GRE), which requires raw sockets (CAP_NET_RAW / root).
 * On rooted Android devices, this engine launches pppd/pptp directly; on unrooted Android 12+,
 * it validates the PPTP TCP 1723 handshake and triggers a clear diagnostic or Smart Fallback to SSTP/L2TP.
 */
class PptpEngine : ProtocolEngine {

    override val engineName: String = "PPTP (RFC 2637 TCP 1723 + GRE)"

    @Volatile private var running = false
    private var ctrlSocket: Socket? = null
    private var rootProcess: Process? = null

    override suspend fun start(
        service: VpnService,
        profile: VpnProfile,
        options: TunnelOptions
    ) = withContext(Dispatchers.IO) {
        if (profile.host.isBlank()) error("آدرس سرور PPTP خالی است")
        val port = if (profile.port > 0) profile.port else 1723
        running = true

        // 1. Verify PPTP Control Channel handshake (Start-Control-Connection-Request on TCP 1723)
        VpnStateStore.log("PPTP", "اتصال کانال کنترل PPTP به ${profile.host}:$port...")
        val sock = Socket()
        if (!service.protect(sock)) error("VpnService.protect برای سوکت PPTP ناموفق بود")
        sock.connect(InetSocketAddress(profile.host, port), 10000)
        sock.soTimeout = 10000
        ctrlSocket = sock

        val sccrq = buildStartControlConnectionRequest()
        sock.outputStream.write(sccrq)
        sock.outputStream.flush()

        val dis = DataInputStream(sock.inputStream)
        val hdrLen = dis.readUnsignedShort()
        val msgType = dis.readUnsignedShort()
        val magic = dis.readInt()
        if (msgType != 1 || magic != 0x1A2B3C4D) {
            error("پاسخ سرور PPTP معتبر نیست (magic=0x${magic.toString(16)})")
        }
        val rem = (hdrLen - 8).coerceAtLeast(0)
        if (rem > 0) dis.skipBytes(rem)
        VpnStateStore.log("PPTP", "کانال کنترل PPTP (TCP $port) تایید شد ✓")
        sock.close()
        ctrlSocket = null

        // 2. Check if rooted device with pppd/pptp binary is available for GRE (IP proto 47)
        if (hasRootAndPppd()) {
            VpnStateStore.log("PPTP", "دسترسی Root یافت شد -> راه‌اندازی تونل GRE با pppd...")
            val cmd = arrayOf(
                "su", "-c",
                "pppd pty 'pptp ${profile.host} --nolaunchpppd' user '${profile.username}' password '${profile.password}' require-mppe-128 defaultroute usepeerdns noauth nodetach"
            )
            val proc = Runtime.getRuntime().exec(cmd)
            rootProcess = proc
            VpnStateStore.setConnected(profile, "GRE/Root", "متصل از طریق PPTP (Root)")
            while (running && isActive && proc.isAlive) {
                delay(1000)
            }
            stop()
        } else {
            error(
                "سرور PPTP (${profile.host}:$port) پاسخ داد، اما اندروید بدون روت اجازه باز کردن سوکت خام GRE (پروتکل ۴۷) را به اپ‌ها نمی‌دهد. لطفاً پروتکل SSTP یا L2TP یا Reality را روی همین اکانت SibVPN انتخاب کنید."
            )
        }
    }

    private fun buildStartControlConnectionRequest(): ByteArray {
        val buf = ByteBuffer.allocate(156)
        buf.putShort(156)                 // Length
        buf.putShort(1)                   // PPTP Control Message
        buf.putInt(0x1A2B3C4D)            // Magic Cookie
        buf.putShort(1)                   // Start-Control-Connection-Request
        buf.putShort(0)                   // Reserved
        buf.putShort(0x0100)              // Protocol Version 1.0
        buf.putShort(0)                   // Reserved
        buf.putInt(3)                     // Framing Capabilities
        buf.putInt(3)                     // Bearer Capabilities
        buf.putShort(1)                   // Max Channels
        buf.putShort(1)                   // Firmware Revision
        val host = "sibvpn-android".toByteArray(Charsets.US_ASCII)
        buf.put(host)
        buf.position(28 + 64)
        val vendor = "SibVPN".toByteArray(Charsets.US_ASCII)
        buf.put(vendor)
        return buf.array()
    }

    private fun hasRootAndPppd(): Boolean = runCatching {
        val p = Runtime.getRuntime().exec(arrayOf("su", "-c", "which pppd"))
        p.waitFor() == 0
    }.getOrDefault(false)

    override fun stop() {
        running = false
        runCatching { ctrlSocket?.close() }
        ctrlSocket = null
        runCatching { rootProcess?.destroy() }
        rootProcess = null
    }
}
