package com.sibvpn.app.vpn.engines

import android.net.Uri
import android.net.VpnService
import android.os.ParcelFileDescriptor
import android.util.Base64
import com.sibvpn.app.data.model.VpnProfile
import com.sibvpn.app.data.model.VpnProtocol
import com.sibvpn.app.vpn.ProtocolEngine
import com.sibvpn.app.vpn.TunnelOptions
import com.sibvpn.app.vpn.VpnStateStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File

/**
 * Unified Xray / sing-box Engine supporting VLESS, VMess, and XTLS-Reality.
 *
 * - Converts any vless:// (including security=reality, pbk, sid, fp, flow=xtls-rprx-vision) or vmess://
 *   share link from SibVPN / 3X-UI into a full sing-box TUN JSON configuration.
 * - Automatically binds to SagerNet's `libbox.aar` (dropped in app/libs/libbox.aar) OR a native
 *   `libsingbox.so` / `libxray.so` binary in jniLibs.
 */
class SingBoxXrayEngine : ProtocolEngine {

    override val engineName: String = "sing-box / Xray (VLESS / VMess / Reality)"

    @Volatile private var running = false
    private var tunInterface: ParcelFileDescriptor? = null
    private var libboxServiceInstance: Any? = null
    private var nativeProcess: Process? = null

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        isLenient = true
    }

    override suspend fun start(
        service: VpnService,
        profile: VpnProfile,
        options: TunnelOptions
    ) = withContext(Dispatchers.IO) {
        if (profile.rawUri.isBlank() && profile.configText.isBlank()) {
            error("لینک VLESS/VMess/Reality برای این سرور موجود نیست.")
        }

        running = true
        val singBoxConfigJson = if (profile.configText.trim().startsWith("{")) {
            profile.configText
        } else {
            buildSingBoxConfig(profile, options)
        }

        val configFile = File(service.filesDir, "active_singbox_config.json")
        configFile.writeText(singBoxConfigJson)
        VpnStateStore.log(profile.protocol.shortBadge, "کانفیگ sing-box با موفقیت تولید شد (${configFile.length()} بایت)")

        // Strategy 1: Official SagerNet libbox.aar in app/libs/
        val libboxClass = runCatching { Class.forName("io.nekohasekai.libbox.Libbox") }.getOrNull()
        if (libboxClass != null) {
            startWithLibboxAar(service, profile, options, singBoxConfigJson, libboxClass)
            return@withContext
        }

        // Strategy 2: Native sing-box / xray binary in nativeLibraryDir (libsingbox.so)
        val nativeBin = File(service.applicationInfo.nativeLibraryDir, "libsingbox.so")
        if (nativeBin.exists() && nativeBin.canExecute()) {
            startWithNativeBinary(service, profile, options, nativeBin, configFile)
            return@withContext
        }

        // Core binary not yet fetched into app/libs/
        error(
            "کانفیگ ${profile.protocol.displayName} آماده است، اما فایل هسته sing-box (app/libs/libbox.aar) هنوز دانلود نشده است. اسکریپت sibvpn-android/scripts/fetch-vpn-cores.ps1 را اجرا و APK را مجدد بیلد کنید."
        )
    }

    private suspend fun startWithLibboxAar(
        service: VpnService,
        profile: VpnProfile,
        options: TunnelOptions,
        configJson: String,
        libboxClass: Class<*>
    ) {
        VpnStateStore.log(profile.protocol.shortBadge, "هسته libbox.aar شناسایی شد -> راه‌اندازی TUN...")
        val builder = service.Builder()
            .setSession("SibVPN ${profile.protocol.displayName}")
            .setMtu(9000)
            .addAddress("172.19.0.1", 30)
            .addRoute("0.0.0.0", 0)
            .addDnsServer(options.dnsPrimary.ifBlank { "1.1.1.1" })
        runCatching { builder.addDisallowedApplication(service.packageName) }
        options.disallowedPackages.forEach { pkg ->
            runCatching { builder.addDisallowedApplication(pkg) }
        }
        val pfd = builder.establish() ?: error("ساخت رابط TUN اندروید ناموفق بود")
        tunInterface = pfd

        // Invoke Libbox.newService(configJson, platformInterface) dynamically
        val platformClass = Class.forName("io.nekohasekai.libbox.PlatformInterface")
        val proxy = java.lang.reflect.Proxy.newProxyInstance(
            platformClass.classLoader,
            arrayOf(platformClass)
        ) { _, method, args ->
            when (method.name) {
                "openTun" -> pfd.fd
                "autoDetectInterfaceControl" -> {
                    val fd = (args?.firstOrNull() as? Int) ?: -1
                    if (fd >= 0) service.protect(fd)
                    Unit
                }
                "usePlatformAutoDetectInterfaceControl" -> true
                "useProcFS" -> false
                else -> null
            }
        }
        val newServiceMethod = libboxClass.getMethod("newService", String::class.java, platformClass)
        val boxService = newServiceMethod.invoke(null, configJson, proxy)
        libboxServiceInstance = boxService
        boxService.javaClass.getMethod("start").invoke(boxService)

        VpnStateStore.setConnected(profile, "172.19.0.1", "متصل از طریق ${profile.protocol.displayName}")
        try {
            while (running && kotlinx.coroutines.currentCoroutineContext().isActive) {
                delay(1000)
            }
        } catch (_: CancellationException) {
            // Normal disconnect
        } finally {
            stop()
        }
    }

    private suspend fun startWithNativeBinary(
        service: VpnService,
        profile: VpnProfile,
        options: TunnelOptions,
        bin: File,
        configFile: File
    ) {
        VpnStateStore.log(profile.protocol.shortBadge, "اجرای هسته بومی ${bin.name}...")
        val proc = ProcessBuilder(bin.absolutePath, "run", "-c", configFile.absolutePath)
            .redirectErrorStream(true)
            .start()
        nativeProcess = proc
        VpnStateStore.setConnected(profile, "172.19.0.1", "متصل از طریق ${profile.protocol.displayName}")
        try {
            while (running && kotlinx.coroutines.currentCoroutineContext().isActive && proc.isAlive) {
                delay(1000)
            }
        } catch (_: CancellationException) {
            // Normal disconnect
        } finally {
            stop()
        }
    }

    /**
     * Generates a complete sing-box JSON config for VLESS, VLESS-Reality, and VMess share links.
     */
    fun buildSingBoxConfig(profile: VpnProfile, options: TunnelOptions): String {
        val outbound = when (profile.protocol) {
            VpnProtocol.VLESS, VpnProtocol.REALITY -> buildVlessOutbound(profile.rawUri)
            VpnProtocol.VMESS -> buildVmessOutbound(profile.rawUri)
            else -> error("پروتکل نامعتبر برای SingBoxXrayEngine: ${profile.protocol}")
        }

        val root = buildJsonObject {
            put("log", buildJsonObject {
                put("level", "info")
                put("timestamp", true)
            })
            put("dns", buildJsonObject {
                put("servers", buildJsonArray {
                    add(buildJsonObject {
                        put("tag", "remote")
                        put("address", "https://${options.dnsPrimary.ifBlank { "1.1.1.1" }}/dns-query")
                        put("detour", "proxy")
                    })
                    add(buildJsonObject {
                        put("tag", "local")
                        put("address", "223.5.5.5")
                        put("detour", "direct")
                    })
                })
                put("final", "remote")
            })
            put("inbounds", buildJsonArray {
                add(buildJsonObject {
                    put("type", "tun")
                    put("tag", "tun-in")
                    put("inet4_address", "172.19.0.1/30")
                    put("mtu", 9000)
                    put("auto_route", true)
                    put("strict_route", true)
                    put("stack", "system")
                    put("sniff", true)
                })
            })
            put("outbounds", buildJsonArray {
                add(outbound)
                add(buildJsonObject {
                    put("type", "direct")
                    put("tag", "direct")
                })
                add(buildJsonObject {
                    put("type", "dns")
                    put("tag", "dns-out")
                })
            })
            put("route", buildJsonObject {
                put("auto_detect_interface", true)
                put("rules", buildJsonArray {
                    add(buildJsonObject {
                        put("protocol", "dns")
                        put("outbound", "dns-out")
                    })
                    if (options.bypassLan) {
                        add(buildJsonObject {
                            put("ip_is_private", true)
                            put("outbound", "direct")
                        })
                    }
                })
                put("final", "proxy")
            })
        }
        return json.encodeToString(JsonObject.serializer(), root)
    }

    private fun buildVlessOutbound(rawUri: String): JsonObject {
        val uri = Uri.parse(rawUri)
        val uuid = uri.userInfo ?: error("UUID در لینک VLESS یافت نشد")
        val host = uri.host ?: error("Host در لینک VLESS یافت نشد")
        val port = if (uri.port > 0) uri.port else 443
        val security = uri.getQueryParameter("security")?.lowercase().orEmpty()
        val type = uri.getQueryParameter("type")?.lowercase().orEmpty().ifBlank { "tcp" }
        val sni = uri.getQueryParameter("sni").orEmpty().ifBlank { host }
        val fp = uri.getQueryParameter("fp").orEmpty().ifBlank { "chrome" }
        val flow = uri.getQueryParameter("flow").orEmpty()
        val pbk = uri.getQueryParameter("pbk").orEmpty()
        val sid = uri.getQueryParameter("sid").orEmpty()
        val path = uri.getQueryParameter("path").orEmpty().ifBlank { "/" }
        val wsHost = uri.getQueryParameter("host").orEmpty().ifBlank { sni }
        val serviceName = uri.getQueryParameter("serviceName").orEmpty()

        return buildJsonObject {
            put("type", "vless")
            put("tag", "proxy")
            put("server", host)
            put("server_port", port)
            put("uuid", uuid)
            if (flow.isNotBlank()) put("flow", flow)

            if (security == "tls" || security == "reality") {
                put("tls", buildJsonObject {
                    put("enabled", true)
                    put("server_name", sni)
                    put("utls", buildJsonObject {
                        put("enabled", true)
                        put("fingerprint", fp)
                    })
                    if (security == "reality") {
                        put("reality", buildJsonObject {
                            put("enabled", true)
                            put("public_key", pbk)
                            put("short_id", sid)
                        })
                    }
                })
            }

            when (type) {
                "ws" -> put("transport", buildJsonObject {
                    put("type", "ws")
                    put("path", path)
                    put("headers", buildJsonObject { put("Host", wsHost) })
                })
                "grpc" -> put("transport", buildJsonObject {
                    put("type", "grpc")
                    put("service_name", serviceName)
                })
                "http", "h2" -> put("transport", buildJsonObject {
                    put("type", "http")
                    put("path", path)
                })
            }
        }
    }

    private fun buildVmessOutbound(rawUri: String): JsonObject {
        val b64 = rawUri.removePrefix("vmess://").removePrefix("VMESS://").trim()
        val decoded = String(Base64.decode(b64, Base64.DEFAULT), Charsets.UTF_8)
        val vm = json.parseToJsonElement(decoded).jsonObject

        val host = vm["add"]?.jsonPrimitive?.content ?: error("VMess add خالی است")
        val port = vm["port"]?.jsonPrimitive?.content?.toIntOrNull() ?: 443
        val uuid = vm["id"]?.jsonPrimitive?.content ?: error("VMess id خالی است")
        val aid = vm["aid"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0
        val scy = vm["scy"]?.jsonPrimitive?.content?.ifBlank { "auto" } ?: "auto"
        val net = vm["net"]?.jsonPrimitive?.content?.lowercase() ?: "tcp"
        val tls = vm["tls"]?.jsonPrimitive?.content?.lowercase().orEmpty()
        val sni = vm["sni"]?.jsonPrimitive?.content?.ifBlank { host } ?: host
        val path = vm["path"]?.jsonPrimitive?.content?.ifBlank { "/" } ?: "/"
        val wsHost = vm["host"]?.jsonPrimitive?.content?.ifBlank { sni } ?: sni

        return buildJsonObject {
            put("type", "vmess")
            put("tag", "proxy")
            put("server", host)
            put("server_port", port)
            put("uuid", uuid)
            put("alter_id", aid)
            put("security", scy)

            if (tls == "tls") {
                put("tls", buildJsonObject {
                    put("enabled", true)
                    put("server_name", sni)
                })
            }
            if (net == "ws") {
                put("transport", buildJsonObject {
                    put("type", "ws")
                    put("path", path)
                    put("headers", buildJsonObject { put("Host", wsHost) })
                })
            } else if (net == "grpc") {
                put("transport", buildJsonObject {
                    put("type", "grpc")
                    put("service_name", path.trimStart('/'))
                })
            }
        }
    }

    override fun stop() {
        running = false
        libboxServiceInstance?.let { svc ->
            runCatching { svc.javaClass.getMethod("close").invoke(svc) }
        }
        libboxServiceInstance = null
        runCatching { nativeProcess?.destroy() }
        nativeProcess = null
        runCatching { tunInterface?.close() }
        tunInterface = null
    }
}
