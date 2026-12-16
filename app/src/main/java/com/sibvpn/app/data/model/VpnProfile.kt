package com.sibvpn.app.data.model

import android.net.Uri
import android.util.Base64
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.UUID

@Serializable
data class VpnProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val protocol: VpnProtocol,
    val host: String,
    val port: Int = protocol.defaultPort,
    val location: String = "",
    val username: String = "",
    val password: String = "",
    val rawUri: String = "",
    val configText: String = "",
    val psk: String = "",
    val tlsInsecure: Boolean = false,
    val transport: String = "",
    val isFromServer: Boolean = false,
    val latencyMs: Int? = null,
    val extra: Map<String, String> = emptyMap()
) {
    companion object {
        private val lenientJson = Json { ignoreUnknownKeys = true; isLenient = true }

        /**
         * Parses any pasted URI or config block:
         * - vless://... (auto-detects REALITY vs VLESS)
         * - vmess://... (base64 JSON)
         * - WireGuard INI ([Interface] ... [Peer] ...)
         * - OpenVPN .ovpn (remote ... / client / <ca>)
         */
        fun parseFromText(input: String, fallbackName: String = "سرور دستی"): Result<VpnProfile> {
            val text = input.trim()
            if (text.isEmpty()) {
                return Result.failure(IllegalArgumentException("متن کانفیگ خالی است"))
            }

            return when {
                text.startsWith("vless://", ignoreCase = true) -> parseVless(text, fallbackName)
                text.startsWith("vmess://", ignoreCase = true) -> parseVmess(text, fallbackName)
                text.contains("[Interface]", ignoreCase = true) && text.contains("[Peer]", ignoreCase = true) ->
                    parseWireGuard(text, fallbackName)
                text.contains("remote ", ignoreCase = true) &&
                    (text.contains("dev tun", ignoreCase = true) || text.contains("<ca>", ignoreCase = true) || text.contains("client", ignoreCase = true)) ->
                    parseOpenVpn(text, fallbackName)
                else -> Result.failure(
                    IllegalArgumentException("فرمت لینک یا کانفیگ شناسایی نشد (پشتیبانی از vless://, vmess://, WireGuard .conf, OpenVPN .ovpn)")
                )
            }
        }

        private fun parseVless(uriStr: String, fallbackName: String): Result<VpnProfile> {
            return runCatching {
                val uri = Uri.parse(uriStr)
                val host = uri.host ?: error("آدرس سرور (host) در لینک VLESS یافت نشد")
                val port = if (uri.port > 0) uri.port else 443
                val name = uri.fragment?.takeIf { it.isNotBlank() } ?: "$fallbackName ($host)"
                val security = uri.getQueryParameter("security")?.lowercase().orEmpty()
                val type = uri.getQueryParameter("type")?.lowercase().orEmpty().ifBlank { "tcp" }
                val proto = if (security == "reality") VpnProtocol.REALITY else VpnProtocol.VLESS

                VpnProfile(
                    name = name,
                    protocol = proto,
                    host = host,
                    port = port,
                    rawUri = uriStr,
                    transport = if (proto == VpnProtocol.REALITY) "reality/$type" else type,
                    isFromServer = false
                )
            }
        }

        private fun parseVmess(uriStr: String, fallbackName: String): Result<VpnProfile> {
            return runCatching {
                val b64 = uriStr.removePrefix("vmess://").removePrefix("VMESS://").trim()
                val decoded = String(Base64.decode(b64, Base64.DEFAULT), Charsets.UTF_8)
                val obj = lenientJson.parseToJsonElement(decoded).jsonObject
                val host = obj["add"]?.jsonPrimitive?.content ?: error("فیلد add در VMess یافت نشد")
                val port = obj["port"]?.jsonPrimitive?.content?.toIntOrNull() ?: 443
                val ps = obj["ps"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() } ?: "$fallbackName ($host)"
                val net = obj["net"]?.jsonPrimitive?.content ?: "tcp"

                VpnProfile(
                    name = ps,
                    protocol = VpnProtocol.VMESS,
                    host = host,
                    port = port,
                    rawUri = uriStr,
                    transport = net,
                    isFromServer = false
                )
            }
        }

        private fun parseWireGuard(conf: String, fallbackName: String): Result<VpnProfile> {
            var host = ""
            var port = 51820
            conf.lineSequence().forEach { rawLine ->
                val line = rawLine.trim()
                if (line.startsWith("Endpoint", ignoreCase = true) && line.contains("=")) {
                    val ep = line.substringAfter("=").trim()
                    val idx = ep.lastIndexOf(':')
                    if (idx > 0) {
                        host = ep.substring(0, idx).trim('[', ']')
                        port = ep.substring(idx + 1).toIntOrNull() ?: 51820
                    } else {
                        host = ep
                    }
                }
            }
            if (host.isBlank()) {
                return Result.failure(IllegalArgumentException("Endpoint در کانفیگ WireGuard یافت نشد"))
            }
            return Result.success(
                VpnProfile(
                    name = if (fallbackName == "سرور دستی") "WireGuard ($host)" else fallbackName,
                    protocol = VpnProtocol.WIREGUARD,
                    host = host,
                    port = port,
                    configText = conf,
                    transport = "udp",
                    isFromServer = false
                )
            )
        }

        private fun parseOpenVpn(ovpn: String, fallbackName: String): Result<VpnProfile> {
            var host = ""
            var port = 1194
            var proto = "udp"
            ovpn.lineSequence().forEach { rawLine ->
                val line = rawLine.trim()
                if (line.startsWith("remote ", ignoreCase = true)) {
                    val parts = line.split(Regex("\\s+"))
                    if (parts.size >= 2) host = parts[1]
                    if (parts.size >= 3) port = parts[2].toIntOrNull() ?: 1194
                } else if (line.startsWith("proto ", ignoreCase = true)) {
                    proto = line.substringAfter(" ").trim().lowercase()
                }
            }
            if (host.isBlank()) {
                return Result.failure(IllegalArgumentException("خط remote در فایل .ovpn یافت نشد"))
            }
            return Result.success(
                VpnProfile(
                    name = if (fallbackName == "سرور دستی") "OpenVPN ($host)" else fallbackName,
                    protocol = VpnProtocol.OPENVPN,
                    host = host,
                    port = port,
                    configText = ovpn,
                    transport = proto,
                    isFromServer = false
                )
            )
        }
    }
}
