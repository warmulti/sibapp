package com.sibvpn.app.vpn.ppp

import com.sibvpn.app.vpn.VpnStateStore
import java.io.ByteArrayOutputStream
import java.security.SecureRandom

/**
 * Pure-Kotlin PPP Protocol Engine (RFC 1661 LCP, RFC 1334 PAP, RFC 2759 MS-CHAPv2, RFC 1332 IPCP)
 * shared between our SSTP and L2TPv2 tunnel engines.
 */
class PppSession(
    private val tag: String,
    private val username: String,
    private val password: String,
    private val sendPppFrame: (protocol: Int, payload: ByteArray) -> Unit,
    private val onIpPacketReceived: (ipPacket: ByteArray) -> Unit,
    private val onIpcpReady: (ip: String, dns1: String, dns2: String) -> Unit
) {
    companion object {
        const val PROTO_IP = 0x0021
        const val PROTO_IPCP = 0x8021
        const val PROTO_CCP = 0x80FD
        const val PROTO_LCP = 0xC021
        const val PROTO_PAP = 0xC023
        const val PROTO_CHAP = 0xC223

        const val CODE_CONF_REQ = 1
        const val CODE_CONF_ACK = 2
        const val CODE_CONF_NAK = 3
        const val CODE_CONF_REJ = 4
        const val CODE_TERM_REQ = 5
        const val CODE_TERM_ACK = 6
        const val CODE_CODE_REJ = 7
        const val CODE_PROTO_REJ = 8
        const val CODE_ECHO_REQ = 9
        const val CODE_ECHO_REP = 10
    }

    private val random = SecureRandom()
    private var nextId = 1

    @Volatile var lcpOurAcked = false
    @Volatile var lcpPeerAcked = false
    @Volatile var authCompleted = false
    @Volatile var ipcpReady = false
    @Volatile var authError: String? = null

    private var negotiatedAuthProto: Int = PROTO_PAP
    private var negotiatedChapAlg: Int = 0x81 // MS-CHAPv2

    var assignedIp = byteArrayOf(0, 0, 0, 0)
    var dnsPrimary = byteArrayOf(1, 1, 1, 1)
    var dnsSecondary = byteArrayOf(8, 8, 8, 8)

    fun startLcp() {
        val id = nextId++ and 0xFF
        // Request MRU=1400 (0x0578)
        val body = byteArrayOf(
            CODE_CONF_REQ.toByte(), id.toByte(), 0x00, 0x08,
            0x01, 0x04, 0x05, 0x78
        )
        VpnStateStore.log(tag, "PPP -> ارسال LCP Configure-Request (MRU=1400)")
        sendPppFrame(PROTO_LCP, body)
    }

    fun sendIpPacket(ipPacket: ByteArray) {
        if (!ipcpReady) return
        sendPppFrame(PROTO_IP, ipPacket)
    }

    fun sendLcpTerminate() {
        val id = nextId++ and 0xFF
        sendPppFrame(PROTO_LCP, byteArrayOf(CODE_TERM_REQ.toByte(), id.toByte(), 0x00, 0x04))
    }

    fun handleIncomingFrame(protocol: Int, payload: ByteArray) {
        if (payload.isEmpty()) return
        when (protocol) {
            PROTO_IP -> onIpPacketReceived(payload)
            PROTO_LCP -> handleLcp(payload)
            PROTO_PAP -> handlePap(payload)
            PROTO_CHAP -> handleChap(payload)
            PROTO_IPCP -> handleIpcp(payload)
            PROTO_CCP -> {
                // Reject CCP compression to keep raw IPv4 frames clean
                if (payload.size >= 4 && (payload[0].toInt() and 0xFF) == CODE_CONF_REQ) {
                    val id = payload[1]
                    sendPppFrame(PROTO_CCP, byteArrayOf(CODE_TERM_REQ.toByte(), id, 0x00, 0x04))
                }
            }
            else -> {
                // Reject unknown network protocols (e.g., IPv6CP 0x8057) cleanly via LCP Protocol-Reject
                val id = nextId++ and 0xFF
                val rej = ByteArrayOutputStream()
                val totalLen = 6 + minOf(payload.size, 32)
                rej.write(CODE_PROTO_REJ)
                rej.write(id)
                rej.write((totalLen shr 8) and 0xFF)
                rej.write(totalLen and 0xFF)
                rej.write((protocol shr 8) and 0xFF)
                rej.write(protocol and 0xFF)
                rej.write(payload, 0, minOf(payload.size, 32))
                sendPppFrame(PROTO_LCP, rej.toByteArray())
            }
        }
    }

    private fun handleLcp(pkt: ByteArray) {
        if (pkt.size < 4) return
        val code = pkt[0].toInt() and 0xFF
        val id = pkt[1].toInt() and 0xFF
        val len = ((pkt[2].toInt() and 0xFF) shl 8) or (pkt[3].toInt() and 0xFF)
        val end = minOf(len, pkt.size)

        when (code) {
            CODE_CONF_REQ -> {
                val ackOpts = ByteArrayOutputStream()
                val rejOpts = ByteArrayOutputStream()
                var pos = 4
                while (pos + 2 <= end) {
                    val optType = pkt[pos].toInt() and 0xFF
                    val optLen = pkt[pos + 1].toInt() and 0xFF
                    if (optLen < 2 || pos + optLen > end) break
                    when (optType) {
                        1, 2, 5, 7, 8 -> {
                            // MRU, ACCM, Magic-Number, PFC, ACFC -> accept
                            ackOpts.write(pkt, pos, optLen)
                        }
                        3 -> {
                            // Authentication-Protocol
                            val authP = if (optLen >= 4) {
                                ((pkt[pos + 2].toInt() and 0xFF) shl 8) or (pkt[pos + 3].toInt() and 0xFF)
                            } else 0
                            if (authP == PROTO_PAP) {
                                negotiatedAuthProto = PROTO_PAP
                                ackOpts.write(pkt, pos, optLen)
                            } else if (authP == PROTO_CHAP && optLen >= 5) {
                                val alg = pkt[pos + 4].toInt() and 0xFF
                                if (alg == 0x81 || alg == 0x05) {
                                    negotiatedAuthProto = PROTO_CHAP
                                    negotiatedChapAlg = alg
                                    ackOpts.write(pkt, pos, optLen)
                                } else {
                                    rejOpts.write(pkt, pos, optLen)
                                }
                            } else {
                                rejOpts.write(pkt, pos, optLen)
                            }
                        }
                        else -> rejOpts.write(pkt, pos, optLen)
                    }
                    pos += optLen
                }

                if (rejOpts.size() > 0) {
                    sendControl(PROTO_LCP, CODE_CONF_REJ, id, rejOpts.toByteArray())
                } else {
                    sendControl(PROTO_LCP, CODE_CONF_ACK, id, ackOpts.toByteArray())
                    lcpPeerAcked = true
                    maybeStartAuth()
                }
            }
            CODE_CONF_ACK -> {
                lcpOurAcked = true
                maybeStartAuth()
            }
            CODE_CONF_NAK, CODE_CONF_REJ -> {
                // Retry with minimal empty LCP Configure-Request
                val next = nextId++ and 0xFF
                sendControl(PROTO_LCP, CODE_CONF_REQ, next, ByteArray(0))
            }
            CODE_ECHO_REQ -> {
                // Reply with our Echo-Reply (zero magic number)
                val body = ByteArray(maxOf(4, end - 4))
                sendControl(PROTO_LCP, CODE_ECHO_REP, id, body)
            }
            CODE_TERM_REQ -> {
                sendControl(PROTO_LCP, CODE_TERM_ACK, id, ByteArray(0))
                authError = "سرور اتصال PPP را قطع کرد"
            }
        }
    }

    private fun maybeStartAuth() {
        if (!lcpOurAcked || !lcpPeerAcked || authCompleted) return
        if (negotiatedAuthProto == PROTO_PAP) {
            val uBytes = username.toByteArray(Charsets.UTF_8)
            val pBytes = password.toByteArray(Charsets.UTF_8)
            val data = ByteArrayOutputStream()
            data.write(uBytes.size)
            data.write(uBytes)
            data.write(pBytes.size)
            data.write(pBytes)
            VpnStateStore.log(tag, "PPP -> احراز هویت PAP برای کاربر $username")
            sendControl(PROTO_PAP, 1, nextId++ and 0xFF, data.toByteArray())
        } else {
            VpnStateStore.log(tag, "PPP -> انتظار برای Challenge احراز هویت CHAP/MS-CHAPv2")
        }
    }

    private fun handlePap(pkt: ByteArray) {
        if (pkt.size < 4) return
        val code = pkt[0].toInt() and 0xFF
        if (code == 2) { // Authenticate-Ack
            VpnStateStore.log(tag, "PPP -> احراز هویت PAP تایید شد ✓")
            authCompleted = true
            startIpcp()
        } else if (code == 3) { // Authenticate-Nak
            authError = "احراز هویت RADIUS/PAP ناموفق بود (نام کاربری/رمز یا اعتبار SibVPN را بررسی کنید)"
        }
    }

    private fun handleChap(pkt: ByteArray) {
        if (pkt.size < 5) return
        val code = pkt[0].toInt() and 0xFF
        val id = pkt[1].toInt() and 0xFF
        when (code) {
            1 -> { // Challenge
                val valueLen = pkt[4].toInt() and 0xFF
                if (pkt.size < 5 + valueLen) return
                val challenge = pkt.copyOfRange(5, 5 + valueLen)
                val userBytes = username.toByteArray(Charsets.UTF_8)

                if (negotiatedChapAlg == 0x81 && valueLen == 16) {
                    // RFC 2759 MS-CHAPv2 Response (49 bytes: 16 peerChallenge + 8 reserved + 24 ntResponse + 1 flags)
                    val peerChallenge = ByteArray(16).also { random.nextBytes(it) }
                    val ntResp = MsChapV2Crypto.generateNTResponse(challenge, peerChallenge, username, password)
                    val respData = ByteArrayOutputStream()
                    respData.write(49)
                    respData.write(peerChallenge)
                    respData.write(ByteArray(8))
                    respData.write(ntResp)
                    respData.write(0)
                    respData.write(userBytes)
                    VpnStateStore.log(tag, "PPP -> ارسال پاسخ MS-CHAPv2 برای $username")
                    sendControl(PROTO_CHAP, 2, id, respData.toByteArray())
                } else {
                    // Standard MD5 CHAP
                    val md5 = java.security.MessageDigest.getInstance("MD5")
                    md5.update(id.toByte())
                    md5.update(password.toByteArray(Charsets.UTF_8))
                    md5.update(challenge)
                    val digest = md5.digest()
                    val respData = ByteArrayOutputStream()
                    respData.write(digest.size)
                    respData.write(digest)
                    respData.write(userBytes)
                    VpnStateStore.log(tag, "PPP -> ارسال پاسخ CHAP-MD5 برای $username")
                    sendControl(PROTO_CHAP, 2, id, respData.toByteArray())
                }
            }
            3 -> { // Success
                VpnStateStore.log(tag, "PPP -> احراز هویت MS-CHAPv2 تایید شد ✓")
                authCompleted = true
                startIpcp()
            }
            4 -> { // Failure
                authError = "احراز هویت MS-CHAPv2 توسط SibVPN/RADIUS رد شد"
            }
        }
    }

    private fun startIpcp() {
        val opts = ByteArrayOutputStream()
        // Option 3: IP-Address (request 0.0.0.0 so server assigns our Framed-IP)
        opts.write(byteArrayOf(3, 6))
        opts.write(assignedIp)
        // Option 129: Primary DNS
        opts.write(byteArrayOf(129.toByte(), 6, 0, 0, 0, 0))
        // Option 131: Secondary DNS
        opts.write(byteArrayOf(131.toByte(), 6, 0, 0, 0, 0))
        VpnStateStore.log(tag, "PPP -> درخواست آدرس IP و DNS از طریق IPCP")
        sendControl(PROTO_IPCP, CODE_CONF_REQ, nextId++ and 0xFF, opts.toByteArray())
    }

    private fun handleIpcp(pkt: ByteArray) {
        if (pkt.size < 4) return
        val code = pkt[0].toInt() and 0xFF
        val id = pkt[1].toInt() and 0xFF
        val len = ((pkt[2].toInt() and 0xFF) shl 8) or (pkt[3].toInt() and 0xFF)
        val end = minOf(len, pkt.size)

        when (code) {
            CODE_CONF_REQ -> {
                // Accept server's IPCP request
                sendControl(PROTO_IPCP, CODE_CONF_ACK, id, pkt.copyOfRange(4, end))
            }
            CODE_CONF_NAK -> {
                // Server tells us our assigned Framed-IP and DNS!
                var pos = 4
                while (pos + 2 <= end) {
                    val t = pkt[pos].toInt() and 0xFF
                    val l = pkt[pos + 1].toInt() and 0xFF
                    if (l < 2 || pos + l > end) break
                    if (t == 3 && l == 6) assignedIp = pkt.copyOfRange(pos + 2, pos + 6)
                    if (t == 129 && l == 6) dnsPrimary = pkt.copyOfRange(pos + 2, pos + 6)
                    if (t == 131 && l == 6) dnsSecondary = pkt.copyOfRange(pos + 2, pos + 6)
                    pos += l
                }
                val opts = ByteArrayOutputStream()
                opts.write(byteArrayOf(3, 6))
                opts.write(assignedIp)
                sendControl(PROTO_IPCP, CODE_CONF_REQ, nextId++ and 0xFF, opts.toByteArray())
            }
            CODE_CONF_REJ -> {
                // Server rejected DNS options; request IP only
                val opts = ByteArrayOutputStream()
                opts.write(byteArrayOf(3, 6))
                opts.write(assignedIp)
                sendControl(PROTO_IPCP, CODE_CONF_REQ, nextId++ and 0xFF, opts.toByteArray())
            }
            CODE_CONF_ACK -> {
                val ipStr = formatIp(assignedIp)
                val d1 = formatIp(dnsPrimary).takeIf { it != "0.0.0.0" } ?: "1.1.1.1"
                val d2 = formatIp(dnsSecondary).takeIf { it != "0.0.0.0" } ?: "8.8.8.8"
                if (!ipcpReady && ipStr != "0.0.0.0") {
                    ipcpReady = true
                    VpnStateStore.log(tag, "PPP -> IPCP تکمیل شد (IP=$ipStr, DNS=$d1)")
                    onIpcpReady(ipStr, d1, d2)
                }
            }
        }
    }

    private fun sendControl(proto: Int, code: Int, id: Int, payload: ByteArray) {
        val totalLen = 4 + payload.size
        val out = ByteArray(totalLen)
        out[0] = code.toByte()
        out[1] = id.toByte()
        out[2] = ((totalLen shr 8) and 0xFF).toByte()
        out[3] = (totalLen and 0xFF).toByte()
        System.arraycopy(payload, 0, out, 4, payload.size)
        sendPppFrame(proto, out)
    }

    private fun formatIp(b: ByteArray): String =
        "${b[0].toInt() and 0xFF}.${b[1].toInt() and 0xFF}.${b[2].toInt() and 0xFF}.${b[3].toInt() and 0xFF}"
}
