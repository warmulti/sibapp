package com.sibvpn.app.vpn.engines

import android.net.VpnService
import android.os.ParcelFileDescriptor
import com.sibvpn.app.data.model.VpnProfile
import com.sibvpn.app.vpn.ProtocolEngine
import com.sibvpn.app.vpn.TunnelOptions
import com.sibvpn.app.vpn.VpnStateStore
import com.sibvpn.app.vpn.ppp.PppSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import kotlin.random.Random

/**
 * Pure-Kotlin RFC 2661 L2TPv2 Userspace Client over UDP 1701 + PPP (PAP/MS-CHAPv2/IPCP).
 * Works on unrooted Android 12/13/14/15 even after Android removed legacy built-in L2TP!
 */
class L2tpEngine : ProtocolEngine {

    override val engineName: String = "L2TPv2 (UDP 1701 + PPP)"

    companion object {
        private const val MSG_SCCRQ = 1
        private const val MSG_SCCRP = 2
        private const val MSG_SCCCN = 3
        private const val MSG_STOPCCN = 4
        private const val MSG_HELLO = 6
        private const val MSG_ICRQ = 10
        private const val MSG_ICRP = 11
        private const val MSG_ICCN = 12
        private const val MSG_CDN = 14
    }

    @Volatile private var running = false
    private var udpSocket: DatagramSocket? = null
    private var tunInterface: ParcelFileDescriptor? = null

    private var localTunnelId = 0
    private var remoteTunnelId = 0
    private var localSessionId = 0
    private var remoteSessionId = 0
    private var ns = 0
    private var nr = 0

    override suspend fun start(
        service: VpnService,
        profile: VpnProfile,
        options: TunnelOptions
    ) = withContext(Dispatchers.IO) {
        if (profile.host.isBlank()) error("آدرس سرور L2TP خالی است")
        if (profile.username.isBlank()) error("نام کاربری SibVPN برای L2TP وارد نشده است")

        running = true
        val port = if (profile.port > 0) profile.port else 1701
        val remoteAddr = InetAddress.getByName(profile.host)

        localTunnelId = Random.nextInt(1000, 60000)
        localSessionId = Random.nextInt(1000, 60000)
        remoteTunnelId = 0
        remoteSessionId = 0
        ns = 0
        nr = 0

        if (profile.psk.isNotBlank()) {
            VpnStateStore.log("L2TP", "توجه: حالت userspace L2TPv2 روی UDP $port (بدون IPsec PSK) راه‌اندازی می‌شود؛ برای سرورهای MikroTik/accel-ppp گزینه Use IPsec=no یا yes-optional باشد.")
        }

        val sock = DatagramSocket()
        if (!service.protect(sock)) {
            error("محافظت از سوکت UDP L2TP با VpnService.protect ناموفق بود")
        }
        sock.soTimeout = 5000
        udpSocket = sock

        VpnStateStore.log("L2TP", "ارسال SCCRQ به ${profile.host}:$port (TunnelID=$localTunnelId)...")
        sendSccrq(sock, remoteAddr, port)

        var tunOut: FileOutputStream? = null
        var tunReaderJob: Job? = null

        coroutineScope {
            lateinit var ppp: PppSession
            ppp = PppSession(
                tag = "L2TP",
                username = profile.username,
                password = profile.password,
                sendPppFrame = { proto, payload ->
                    sendL2tpData(sock, remoteAddr, port, proto, payload)
                },
                onIpPacketReceived = { ipPkt ->
                    tunOut?.let { out ->
                        runCatching {
                            out.write(ipPkt)
                            VpnStateStore.updateTraffic(ipPkt.size.toLong(), 0L)
                        }
                    }
                },
                onIpcpReady = { ip, d1, d2 ->
                    val dns1 = options.dnsPrimary.ifBlank { d1 }
                    val dns2 = options.dnsSecondary.ifBlank { d2 }
                    val builder = service.Builder()
                        .setSession("SibVPN L2TP (${profile.name})")
                        .setMtu(1360)
                        .addAddress(ip, 32)
                        .addRoute("0.0.0.0", 0)
                        .addDnsServer(dns1)
                    if (dns2.isNotBlank() && dns2 != dns1) builder.addDnsServer(dns2)
                    runCatching { builder.addDisallowedApplication(service.packageName) }
                    options.disallowedPackages.forEach { pkg ->
                        runCatching { builder.addDisallowedApplication(pkg) }
                    }

                    val pfd = builder.establish() ?: error("ساخت رابط TUN اندروید ناموفق بود")
                    tunInterface = pfd
                    tunOut = FileOutputStream(pfd.fileDescriptor)
                    VpnStateStore.setConnected(profile, ip, "متصل از طریق L2TPv2")

                    tunReaderJob = launch(Dispatchers.IO) {
                        val tunIn = FileInputStream(pfd.fileDescriptor)
                        val buf = ByteArray(2048)
                        while (running && isActive) {
                            val n = tunIn.read(buf)
                            if (n > 0) {
                                val pkt = buf.copyOf(n)
                                ppp.sendIpPacket(pkt)
                                VpnStateStore.updateTraffic(0L, n.toLong())
                            }
                        }
                    }
                }
            )

            val helloJob = launch(Dispatchers.IO) {
                while (running && isActive) {
                    delay(25_000)
                    if (remoteTunnelId > 0) {
                        runCatching { sendControlMessage(sock, remoteAddr, port, remoteTunnelId, 0, listOf(avpUint16(0, MSG_HELLO))) }
                    }
                }
            }

            try {
                val recvBuf = ByteArray(4096)
                var timeouts = 0
                while (running && isActive) {
                    val dp = DatagramPacket(recvBuf, recvBuf.size)
                    try {
                        sock.receive(dp)
                        timeouts = 0
                    } catch (_: SocketTimeoutException) {
                        timeouts++
                        if (remoteTunnelId == 0 && timeouts <= 2) {
                            VpnStateStore.log("L2TP", "تلاش مجدد ارسال SCCRQ...")
                            sendSccrq(sock, remoteAddr, port)
                            continue
                        }
                        if (remoteTunnelId == 0) {
                            error("پاسخی از سرور L2TP روی پورت UDP $port دریافت نشد")
                        }
                        continue
                    }

                    val data = dp.data.copyOf(dp.length)
                    if (data.size < 6) continue
                    val flags = ((data[0].toInt() and 0xFF) shl 8) or (data[1].toInt() and 0xFF)
                    val isControl = (flags and 0x8000) != 0
                    val hasLength = (flags and 0x4000) != 0
                    val hasSeq = (flags and 0x0800) != 0
                    val hasOffset = (flags and 0x0200) != 0

                    var off = 2
                    if (hasLength) off += 2
                    if (data.size < off + 4) continue
                    off += 4 // tunnelId + sessionId
                    var pktNs = 0
                    if (hasSeq) {
                        pktNs = ((data[off].toInt() and 0xFF) shl 8) or (data[off + 1].toInt() and 0xFF)
                        off += 4
                    }
                    if (hasOffset && data.size >= off + 2) {
                        val pad = ((data[off].toInt() and 0xFF) shl 8) or (data[off + 1].toInt() and 0xFF)
                        off += 2 + pad
                    }
                    if (off > data.size) continue

                    if (isControl) {
                        if (off == data.size) continue // ZLB Ack
                        nr = (pktNs + 1) and 0xFFFF
                        val avps = parseAvps(data, off)
                        val msgType = avps[0]?.let { readUint16(it) } ?: continue
                        when (msgType) {
                            MSG_SCCRP -> {
                                remoteTunnelId = avps[9]?.let { readUint16(it) } ?: 0
                                VpnStateStore.log("L2TP", "SCCRP دریافت شد (RemoteTunnel=$remoteTunnelId) -> ارسال SCCCN و ICRQ")
                                sendControlMessage(sock, remoteAddr, port, remoteTunnelId, 0, listOf(avpUint16(0, MSG_SCCCN)))
                                sendIcrq(sock, remoteAddr, port)
                            }
                            MSG_ICRP -> {
                                remoteSessionId = avps[14]?.let { readUint16(it) } ?: 0
                                VpnStateStore.log("L2TP", "ICRP دریافت شد (RemoteSession=$remoteSessionId) -> ارسال ICCN و شروع PPP")
                                sendIccn(sock, remoteAddr, port)
                                ppp.startLcp()
                            }
                            MSG_HELLO -> sendZlb(sock, remoteAddr, port)
                            MSG_STOPCCN, MSG_CDN -> {
                                sendZlb(sock, remoteAddr, port)
                                error("سرور نشست L2TP را خاتمه داد")
                            }
                        }
                    } else {
                        // L2TP Data Packet -> PPP frame
                        var pOff = off
                        if (data.size >= pOff + 2 && (data[pOff].toInt() and 0xFF) == 0xFF && (data[pOff + 1].toInt() and 0xFF) == 0x03) {
                            pOff += 2
                        }
                        if (data.size < pOff + 2) continue
                        val proto = ((data[pOff].toInt() and 0xFF) shl 8) or (data[pOff + 1].toInt() and 0xFF)
                        val payload = data.copyOfRange(pOff + 2, data.size)
                        ppp.handleIncomingFrame(proto, payload)
                        ppp.authError?.let { error(it) }
                    }
                }
            } catch (_: CancellationException) {
                // Expected on stop
            } finally {
                helloJob.cancel()
                tunReaderJob?.cancel()
                runCatching { ppp.sendLcpTerminate() }
                stop()
            }
        }
    }

    private fun sendSccrq(sock: DatagramSocket, addr: InetAddress, port: Int) {
        val avps = listOf(
            avpUint16(0, MSG_SCCRQ),
            avpUint16(2, 0x0100), // Protocol Version 1.0
            avpUint32(3, 3),      // Framing: Sync + Async
            avpString(7, "sibvpn-android"),
            avpUint16(9, localTunnelId),
            avpUint16(10, 8)      // Receive Window Size
        )
        sendControlMessage(sock, addr, port, 0, 0, avps)
    }

    private fun sendIcrq(sock: DatagramSocket, addr: InetAddress, port: Int) {
        val avps = listOf(
            avpUint16(0, MSG_ICRQ),
            avpUint16(14, localSessionId),
            avpUint32(15, 1) // Call Serial Number
        )
        sendControlMessage(sock, addr, port, remoteTunnelId, 0, avps)
    }

    private fun sendIccn(sock: DatagramSocket, addr: InetAddress, port: Int) {
        val avps = listOf(
            avpUint16(0, MSG_ICCN),
            avpUint32(24, 100_000_000), // Tx Connect Speed
            avpUint32(19, 1)            // Framing Type
        )
        sendControlMessage(sock, addr, port, remoteTunnelId, remoteSessionId, avps)
    }

    private fun sendControlMessage(
        sock: DatagramSocket,
        addr: InetAddress,
        port: Int,
        tunnelId: Int,
        sessionId: Int,
        avps: List<ByteArray>
    ) {
        val body = ByteArrayOutputStream()
        avps.forEach { body.write(it) }
        val payload = body.toByteArray()
        val totalLen = 12 + payload.size
        val pkt = ByteArray(totalLen)
        pkt[0] = 0xC8.toByte() // T=1, L=1, S=1
        pkt[1] = 0x02.toByte() // Ver=2
        writeUint16(pkt, 2, totalLen)
        writeUint16(pkt, 4, tunnelId)
        writeUint16(pkt, 6, sessionId)
        writeUint16(pkt, 8, ns)
        writeUint16(pkt, 10, nr)
        ns = (ns + 1) and 0xFFFF
        System.arraycopy(payload, 0, pkt, 12, payload.size)
        sock.send(DatagramPacket(pkt, pkt.size, addr, port))
    }

    private fun sendZlb(sock: DatagramSocket, addr: InetAddress, port: Int) {
        val pkt = ByteArray(12)
        pkt[0] = 0xC8.toByte()
        pkt[1] = 0x02.toByte()
        writeUint16(pkt, 2, 12)
        writeUint16(pkt, 4, remoteTunnelId)
        writeUint16(pkt, 6, 0)
        writeUint16(pkt, 8, ns)
        writeUint16(pkt, 10, nr)
        sock.send(DatagramPacket(pkt, pkt.size, addr, port))
    }

    private fun sendL2tpData(sock: DatagramSocket, addr: InetAddress, port: Int, pppProto: Int, payload: ByteArray) {
        if (remoteTunnelId == 0 || remoteSessionId == 0) return
        val pkt = ByteArray(6 + 4 + payload.size)
        pkt[0] = 0x00 // T=0 (Data)
        pkt[1] = 0x02 // Ver=2
        writeUint16(pkt, 2, remoteTunnelId)
        writeUint16(pkt, 4, remoteSessionId)
        pkt[6] = 0xFF.toByte()
        pkt[7] = 0x03.toByte()
        writeUint16(pkt, 8, pppProto)
        System.arraycopy(payload, 0, pkt, 10, payload.size)
        sock.send(DatagramPacket(pkt, pkt.size, addr, port))
    }

    private fun parseAvps(data: ByteArray, startOffset: Int): Map<Int, ByteArray> {
        val map = mutableMapOf<Int, ByteArray>()
        var pos = startOffset
        while (pos + 6 <= data.size) {
            val lenField = ((data[pos].toInt() and 0xFF) shl 8) or (data[pos + 1].toInt() and 0xFF)
            val avpLen = lenField and 0x03FF
            if (avpLen < 6 || pos + avpLen > data.size) break
            val attrType = ((data[pos + 4].toInt() and 0xFF) shl 8) or (data[pos + 5].toInt() and 0xFF)
            map[attrType] = data.copyOfRange(pos + 6, pos + avpLen)
            pos += avpLen
        }
        return map
    }

    private fun avpUint16(attrType: Int, value: Int): ByteArray {
        val b = ByteArray(8)
        writeUint16(b, 0, 0x8000 or 8)
        writeUint16(b, 4, attrType)
        writeUint16(b, 6, value)
        return b
    }

    private fun avpUint32(attrType: Int, value: Int): ByteArray {
        val b = ByteArray(10)
        writeUint16(b, 0, 0x8000 or 10)
        writeUint16(b, 4, attrType)
        b[6] = ((value shr 24) and 0xFF).toByte()
        b[7] = ((value shr 16) and 0xFF).toByte()
        b[8] = ((value shr 8) and 0xFF).toByte()
        b[9] = (value and 0xFF).toByte()
        return b
    }

    private fun avpString(attrType: Int, s: String): ByteArray {
        val bytes = s.toByteArray(Charsets.US_ASCII)
        val len = 6 + bytes.size
        val b = ByteArray(len)
        writeUint16(b, 0, 0x8000 or len)
        writeUint16(b, 4, attrType)
        System.arraycopy(bytes, 0, b, 6, bytes.size)
        return b
    }

    private fun writeUint16(buf: ByteArray, offset: Int, v: Int) {
        buf[offset] = ((v shr 8) and 0xFF).toByte()
        buf[offset + 1] = (v and 0xFF).toByte()
    }

    private fun readUint16(b: ByteArray): Int =
        if (b.size >= 2) ((b[0].toInt() and 0xFF) shl 8) or (b[1].toInt() and 0xFF) else 0

    override fun stop() {
        running = false
        runCatching { tunInterface?.close() }
        tunInterface = null
        runCatching { udpSocket?.close() }
        udpSocket = null
    }
}
