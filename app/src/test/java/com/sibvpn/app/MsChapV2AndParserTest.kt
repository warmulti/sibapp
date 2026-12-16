package com.sibvpn.app

import com.sibvpn.app.data.model.VpnProfile
import com.sibvpn.app.data.model.VpnProtocol
import com.sibvpn.app.vpn.RankedCandidate
import com.sibvpn.app.vpn.SmartAutoSelector
import com.sibvpn.app.vpn.ppp.MsChapV2Crypto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MsChapV2AndParserTest {

    @Test
    fun md4MatchesRfc1320Vector() {
        // RFC 1320: MD4("") = 31d6cfe0d16ae931b73c59d7e0c089c0
        val empty = MsChapV2Crypto.md4(ByteArray(0)).toHex()
        assertEquals("31d6cfe0d16ae931b73c59d7e0c089c0", empty)

        // RFC 1320: MD4("abc") = a448017aaf21d8525fc10ae87aa6729d
        val abc = MsChapV2Crypto.md4("abc".toByteArray(Charsets.US_ASCII)).toHex()
        assertEquals("a448017aaf21d8525fc10ae87aa6729d", abc)
    }

    @Test
    fun ntPasswordHashMatchesRfc2759Vector() {
        // RFC 2759 Section 9.2: NtPasswordHash("clientPass") = 44ebba8d5312b8d611474411f56989ae
        val hash = MsChapV2Crypto.ntPasswordHash("clientPass").toHex()
        assertEquals("44ebba8d5312b8d611474411f56989ae", hash)
    }

    @Test
    fun parseWireGuardConfigDetectsEndpoint() {
        val wg = """
            [Interface]
            PrivateKey = AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=
            Address = 10.66.66.2/32
            DNS = 1.1.1.1

            [Peer]
            PublicKey = BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB=
            AllowedIPs = 0.0.0.0/0
            Endpoint = vpn.example.com:51820
        """.trimIndent()
        val res = VpnProfile.parseFromText(wg)
        assertTrue(res.isSuccess)
        val p = res.getOrThrow()
        assertEquals(VpnProtocol.WIREGUARD, p.protocol)
        assertEquals("vpn.example.com", p.host)
        assertEquals(51820, p.port)
    }

    @Test
    fun parseOpenVpnConfigDetectsRemoteAndProto() {
        val ovpn = """
            client
            dev tun
            proto tcp
            remote ovpn.example.com 443
            auth-user-pass
        """.trimIndent()
        val res = VpnProfile.parseFromText(ovpn)
        assertTrue(res.isSuccess)
        val p = res.getOrThrow()
        assertEquals(VpnProtocol.OPENVPN, p.protocol)
        assertEquals("ovpn.example.com", p.host)
        assertEquals(443, p.port)
        assertEquals("tcp", p.transport)
    }

    @Test
    fun smartAutoSelectorRanksBestReadyProtocolFirst() {
        val sstpFast = RankedCandidate(
            profile = VpnProfile(name = "DE-SSTP", protocol = VpnProtocol.SSTP, host = "de.example.com"),
            latencyMs = 45,
            score = 45 + SmartAutoSelector.protocolPenalty(VpnProtocol.SSTP),
            engineReady = true
        )
        val l2tpSlow = RankedCandidate(
            profile = VpnProfile(name = "US-L2TP", protocol = VpnProtocol.L2TP, host = "us.example.com"),
            latencyMs = 180,
            score = 180 + SmartAutoSelector.protocolPenalty(VpnProtocol.L2TP),
            engineReady = true
        )
        val wgFast = RankedCandidate(
            profile = VpnProfile(name = "NL-WG", protocol = VpnProtocol.WIREGUARD, host = "nl.example.com"),
            latencyMs = 40,
            score = 40 + SmartAutoSelector.protocolPenalty(VpnProtocol.WIREGUARD),
            engineReady = true
        )
        val unreadyReality = RankedCandidate(
            profile = VpnProfile(name = "DE-Reality", protocol = VpnProtocol.REALITY, host = "de.example.com"),
            latencyMs = -1,
            score = 9999,
            engineReady = false
        )

        val ranked = SmartAutoSelector.rankCandidates(listOf(l2tpSlow, unreadyReality, sstpFast, wgFast))
        assertEquals("NL-WG", ranked[0].profile.name)
        assertEquals("DE-SSTP", ranked[1].profile.name)
        assertEquals("US-L2TP", ranked[2].profile.name)
        assertEquals("DE-Reality", ranked[3].profile.name)
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}
