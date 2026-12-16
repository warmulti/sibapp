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
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.UUID
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Pure-Kotlin MS-SSTP (Secure Socket Tunneling Protocol) Engine over TLS 443 + PPP (PAP/MS-CHAPv2/IPCP).
 * Connects directly to MikroTik SSTP, SoftEther SSTP, and accel-ppp SSTP authenticated by SibVPN RADIUS.
 */
class SstpEngine : ProtocolEngine {

    override val engineName: String = "MS-SSTP (TLS + PPP)"

    companion object {
        private const val SSTP_VERSION: Byte = 0x10
        private const val SSTP_CTRL_FLAG: Byte = 0x01
        private const val SSTP_DATA_FLAG: Byte = 0x00

        private const val MSG_CALL_CONNECT_REQUEST = 0x0001
        private const val MSG_CALL_CONNECT_ACK = 0x0002
        private const val MSG_CALL_CONNECT_NAK = 0x0003
        private const val MSG_CALL_CONNECTED = 0x0004
        private const val MSG_CALL_ABORT = 0x0005
        private const val MSG_CALL_DISCONNECT = 0x0006
        private const val MSG_CALL_DISCONNECT_ACK = 0x0007
        private const val MSG_ECHO_REQUEST = 0x0008
        private const val MSG_ECHO_RESPONSE = 0x0009
    }

    @Volatile private var running = false
    private var sslSocket: SSLSocket? = null
    private var tunInterface: ParcelFileDescriptor? = null
    private val writeLock = Any()

    override suspend fun start(
        service: VpnService,
        profile: VpnProfile,
        options: TunnelOptions
    ) = withContext(Dispatchers.IO) {
        if (profile.host.isBlank()) error("آدرس سرور SSTP خالی است")
        if (profile.username.isBlank()) error("نام کاربری SibVPN برای SSTP وارد نشده است")

        running = true
        val port = if (profile.port > 0) profile.port else 443
        VpnStateStore.log("SSTP", "برقراری اتصال TLS به ${profile.host}:$port...")

        val rawSocket = Socket()
        if (!service.protect(rawSocket)) {
            error("محافظت از سوکت SSTP با VpnService.protect ناموفق بود")
        }
        rawSocket.connect(InetSocketAddress(profile.host, port), 12000)
        rawSocket.tcpNoDelay = true

        val sslFactory = createSslSocketFactory(profile.tlsInsecure)
        val socket = sslFactory.createSocket(rawSocket, profile.host, port, true) as SSLSocket
        socket.soTimeout = 30000
        socket.startHandshake()
        sslSocket = socket
        VpnStateStore.log("SSTP", "TLS Handshake موفق (${socket.session.protocol} / ${socket.session.cipherSuite})")

        val outStream = socket.outputStream
        val inStream = DataInputStream(BufferedInputStream(socket.inputStream, 32768))

        // 1. Send HTTP SSTP_DUPLEX_POST request
        val corrId = UUID.randomUUID().toString()
        val httpReq = buildString {
            append("SSTP_DUPLEX_POST /sra_{BA195980-CD49-458b-9E23-C84EE0ADCD75}/ HTTP/1.1\r\n")
            append("Host: ${profile.host}\r\n")
            append("Content-Length: 18446744073709551615\r\n")
            append("SSTPCORRELATIONID: {$corrId}\r\n")
            append("\r\n")
        }
        outStream.write(httpReq.toByteArray(Charsets.US_ASCII))
        outStream.flush()

        val statusLine = readHttpHeaderLine(inStream)
        if (!statusLine.contains("200")) {
            error("سرور درخواست SSTP_DUPLEX_POST را نپذیرفت: $statusLine")
        }
        while (true) {
            val header = readHttpHeaderLine(inStream)
            if (header.isEmpty()) break
        }
        VpnStateStore.log("SSTP", "HTTP SSTP_DUPLEX_POST 200 OK دریافت شد")

        // 2. Send SSTP_MSG_CALL_CONNECT_REQUEST (Encapsulated Protocol = PPP 0x0001)
        sendCallConnectRequest(outStream)

        var tunOut: FileOutputStream? = null
        var tunReaderJob: Job? = null
        var cryptoBindingSent = false

        coroutineScope {
            lateinit var ppp: PppSession
            ppp = PppSession(
                tag = "SSTP",
                username = profile.username,
                password = profile.password,
                sendPppFrame = { proto, payload ->
                    sendSstpDataPacket(outStream, proto, payload)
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
                        .setSession("SibVPN SSTP (${profile.name})")
                        .setMtu(1380)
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
                    VpnStateStore.setConnected(profile, ip, "متصل از طریق SSTP")

                    // Start TUN -> SSTP upload loop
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

            // Keepalive echo job
            val echoJob = launch(Dispatchers.IO) {
                while (running && isActive) {
                    delay(20_000)
                    if (ppp.ipcpReady) {
                        runCatching { sendSstpControlEmpty(outStream, MSG_ECHO_REQUEST) }
                    }
                }
            }

            try {
                // Main SSTP packet read loop
                while (running && isActive) {
                    val version = inStream.readByte()
                    val flags = inStream.readByte()
                    val length = inStream.readUnsignedShort() and 0x0FFF
                    if (length < 4) error("بسته SSTP نامعتبر (length=$length)")
                    val body = ByteArray(length - 4)
                    inStream.readFully(body)

                    if (version != SSTP_VERSION) continue
                    val isControl = (flags.toInt() and 0x01) != 0

                    if (isControl) {
                        if (body.size < 4) continue
                        val msgType = ((body[0].toInt() and 0xFF) shl 8) or (body[1].toInt() and 0xFF)
                        when (msgType) {
                            MSG_CALL_CONNECT_ACK -> {
                                VpnStateStore.log("SSTP", "CALL_CONNECT_ACK دریافت شد -> شروع مذاکره PPP")
                                ppp.startLcp()
                            }
                            MSG_CALL_CONNECT_NAK -> error("سرور SSTP اتصال را رد کرد (CALL_CONNECT_NAK)")
                            MSG_CALL_ABORT, MSG_CALL_DISCONNECT -> {
                                runCatching { sendSstpControlEmpty(outStream, MSG_CALL_DISCONNECT_ACK) }
                                break
                            }
                            MSG_ECHO_REQUEST -> sendSstpControlEmpty(outStream, MSG_ECHO_RESPONSE)
                            MSG_ECHO_RESPONSE -> Unit
                        }
                    } else {
                        // SSTP Data Packet containing PPP frame (FF 03 <2-byte proto> <payload>)
                        var offset = 0
                        if (body.size >= 2 && (body[0].toInt() and 0xFF) == 0xFF && (body[1].toInt() and 0xFF) == 0x03) {
                            offset = 2
                        }
                        if (body.size < offset + 2) continue
                        val proto = ((body[offset].toInt() and 0xFF) shl 8) or (body[offset + 1].toInt() and 0xFF)
                        val payload = body.copyOfRange(offset + 2, body.size)
                        ppp.handleIncomingFrame(proto, payload)

                        if (ppp.authCompleted && !cryptoBindingSent) {
                            cryptoBindingSent = true
                            sendCallConnectedZeroBinding(outStream)
                        }
                        ppp.authError?.let { error(it) }
                    }
                }
            } catch (_: CancellationException) {
                // Expected on disconnect
            } finally {
                echoJob.cancel()
                tunReaderJob?.cancel()
                runCatching { ppp.sendLcpTerminate() }
                stop()
            }
        }
    }

    private fun sendCallConnectRequest(out: OutputStream) {
        // SSTP Header (4) + MsgType(2) + NumAttr(2) + Attr(EncapProto: id=1, len=6, proto=0x0001)
        val pkt = byteArrayOf(
            SSTP_VERSION, SSTP_CTRL_FLAG, 0x00, 0x0E,
            0x00, MSG_CALL_CONNECT_REQUEST.toByte(), 0x00, 0x01,
            0x00, 0x01, 0x00, 0x06, 0x00, 0x01
        )
        synchronized(writeLock) {
            out.write(pkt)
            out.flush()
        }
    }

    private fun sendCallConnectedZeroBinding(out: OutputStream) {
        // SSTP_MSG_CALL_CONNECTED with Crypto-Binding attribute (SHA-256 = 0x02)
        val attrLen = 104
        val totalLen = 4 + 4 + attrLen
        val pkt = ByteArray(totalLen)
        pkt[0] = SSTP_VERSION
        pkt[1] = SSTP_CTRL_FLAG
        pkt[2] = ((totalLen shr 8) and 0x0F).toByte()
        pkt[3] = (totalLen and 0xFF).toByte()
        pkt[5] = MSG_CALL_CONNECTED.toByte()
        pkt[7] = 0x01 // 1 attribute
        pkt[9] = 0x03 // SSTP_ATTRIB_CRYPTO_BINDING
        pkt[10] = ((attrLen shr 8) and 0xFF).toByte()
        pkt[11] = (attrLen and 0xFF).toByte()
        pkt[15] = 0x02 // CERT_HASH_PROTOCOL_SHA256
        synchronized(writeLock) {
            out.write(pkt)
            out.flush()
        }
    }

    private fun sendSstpControlEmpty(out: OutputStream, msgType: Int) {
        val pkt = byteArrayOf(
            SSTP_VERSION, SSTP_CTRL_FLAG, 0x00, 0x08,
            ((msgType shr 8) and 0xFF).toByte(), (msgType and 0xFF).toByte(),
            0x00, 0x00
        )
        synchronized(writeLock) {
            out.write(pkt)
            out.flush()
        }
    }

    private fun sendSstpDataPacket(out: OutputStream, pppProto: Int, payload: ByteArray) {
        val totalLen = 4 + 4 + payload.size // 4 SSTP hdr + 2 FF03 + 2 PPP proto + payload
        val pkt = ByteArray(totalLen)
        pkt[0] = SSTP_VERSION
        pkt[1] = SSTP_DATA_FLAG
        pkt[2] = ((totalLen shr 8) and 0x0F).toByte()
        pkt[3] = (totalLen and 0xFF).toByte()
        pkt[4] = 0xFF.toByte()
        pkt[5] = 0x03.toByte()
        pkt[6] = ((pppProto shr 8) and 0xFF).toByte()
        pkt[7] = (pppProto and 0xFF).toByte()
        System.arraycopy(payload, 0, pkt, 8, payload.size)
        synchronized(writeLock) {
            out.write(pkt)
            out.flush()
        }
    }

    private fun readHttpHeaderLine(input: DataInputStream): String {
        val sb = StringBuilder()
        while (true) {
            val b = input.read()
            if (b == -1) break
            if (b == '\n'.code) break
            if (b != '\r'.code) sb.append(b.toChar())
        }
        return sb.toString()
    }

    private fun createSslSocketFactory(insecure: Boolean): javax.net.ssl.SSLSocketFactory {
        if (!insecure) return javax.net.ssl.SSLSocketFactory.getDefault() as javax.net.ssl.SSLSocketFactory
        val trustAll = arrayOf<TrustManager>(object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = Unit
            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) = Unit
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        })
        val ctx = SSLContext.getInstance("TLS")
        ctx.init(null, trustAll, SecureRandom())
        return ctx.socketFactory
    }

    override fun stop() {
        running = false
        runCatching { tunInterface?.close() }
        tunInterface = null
        runCatching { sslSocket?.close() }
        sslSocket = null
    }
}
