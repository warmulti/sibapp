package com.sibvpn.app.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class VpnProtocol(
    val id: String,
    val displayName: String,
    val shortBadge: String,
    val defaultPort: Int,
    val category: String
) {
    @SerialName("reality")
    REALITY("reality", "VLESS Reality", "REALITY", 443, "Xray / Censorship-Resistant"),

    @SerialName("vless")
    VLESS("vless", "VLESS", "VLESS", 443, "Xray / Modern"),

    @SerialName("vmess")
    VMESS("vmess", "VMess", "VMESS", 443, "Xray / Legacy"),

    @SerialName("wireguard")
    WIREGUARD("wireguard", "WireGuard", "WG", 51820, "Modern Kernel/Userspace"),

    @SerialName("openvpn")
    OPENVPN("openvpn", "OpenVPN", "OVPN", 1194, "SSL/TLS Tunnel"),

    @SerialName("sstp")
    SSTP("sstp", "SSTP (TLS 443)", "SSTP", 443, "RADIUS / MikroTik / SoftEther"),

    @SerialName("l2tp")
    L2TP("l2tp", "L2TP (UDP 1701)", "L2TP", 1701, "RADIUS / MikroTik / accel-ppp"),

    @SerialName("pptp")
    PPTP("pptp", "PPTP (TCP 1723)", "PPTP", 1723, "Legacy RADIUS / MikroTik");

    companion object {
        fun fromId(raw: String?): VpnProtocol {
            val normalized = raw?.trim()?.lowercase() ?: return VLESS
            return when (normalized) {
                "reality", "vless-reality", "xtls-reality" -> REALITY
                "vless" -> VLESS
                "vmess" -> VMESS
                "wireguard", "wg" -> WIREGUARD
                "openvpn", "ovpn" -> OPENVPN
                "sstp" -> SSTP
                "l2tp", "l2tp-ipsec" -> L2TP
                "pptp" -> PPTP
                else -> VLESS
            }
        }
    }
}
