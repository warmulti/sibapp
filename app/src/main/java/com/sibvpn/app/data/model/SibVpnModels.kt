package com.sibvpn.app.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ClientLoginRequest(
    val username: String,
    val password: String,
    @SerialName("device_id") val deviceId: String = "",
    @SerialName("app_version") val appVersion: String = "1.2.0"
)

@Serializable
data class ClientRegisterRequest(
    val username: String,
    val password: String,
    @SerialName("full_name") val fullName: String = "",
    val email: String = "",
    val phone: String = ""
)

@Serializable
data class ClientLoginResponse(
    val token: String,
    @SerialName("expires_in") val expiresIn: Int = 604800,
    val profile: ClientProfileResponse
)

@Serializable
data class ClientPaymentInfo(
    @SerialName("allow_registration") val allowRegistration: Boolean = true,
    @SerialName("trial_enabled") val trialEnabled: Boolean = false,
    @SerialName("card_number") val cardNumber: String = "",
    @SerialName("card_holder") val cardHolder: String = "",
    @SerialName("support_telegram") val supportTelegram: String = "",
    @SerialName("usd_rate_toman") val usdRateToman: Double = 65000.0,
    @SerialName("nowpayments_enabled") val nowPaymentsEnabled: Boolean = false,
    @SerialName("coinpayments_enabled") val coinPaymentsEnabled: Boolean = false,
    @SerialName("coinpayments_currency") val coinPaymentsCurrency: String = "USDT.TRC20"
)

@Serializable
data class ClientPlanItem(
    val id: String = "",
    val name: String = "",
    val description: String = "",
    val price: Double = 0.0,
    @SerialName("price_usd") val priceUsd: Double = 0.0,
    @SerialName("duration_value") val durationValue: Int = 1,
    @SerialName("duration_unit") val durationUnit: String = "months",
    @SerialName("traffic_mode") val trafficMode: String = "unlimited",
    @SerialName("monthly_traffic_bytes") val monthlyTrafficBytes: Long = 0,
    @SerialName("total_traffic_bytes") val totalTrafficBytes: Long = 0,
    @SerialName("simultaneous_use") val simultaneousUse: Int = 1
)

@Serializable
data class ClientProfileResponse(
    @SerialName("server_time") val serverTime: String = "",
    val user: ClientUserSummary,
    val servers: List<ClientVPNNodeDto> = emptyList(),
    @SerialName("payment_info") val paymentInfo: ClientPaymentInfo = ClientPaymentInfo(),
    val plans: List<ClientPlanItem> = emptyList()
)

@Serializable
data class CryptoOrderRequest(
    @SerialName("group_id") val groupId: String,
    val provider: String // "nowpayments" | "coinpayments"
)

@Serializable
data class CryptoOrderResponse(
    @SerialName("order_id") val orderId: String = "",
    val provider: String = "",
    @SerialName("amount_toman") val amountToman: Double = 0.0,
    @SerialName("amount_usd") val amountUsd: Double = 0.0,
    @SerialName("pay_url") val payUrl: String = "",
    val status: String = "pending"
)

@Serializable
data class PaymentReceiptRequest(
    @SerialName("plan_name") val planName: String,
    @SerialName("payment_method") val paymentMethod: String = "card_to_card",
    val amount: String,
    @SerialName("tracking_code") val trackingCode: String,
    val note: String = ""
)

@Serializable
data class PaymentReceiptResponse(
    val ok: Boolean = false,
    val message: String = ""
)

@Serializable
data class ClientUserSummary(
    val id: String = "",
    val username: String = "",
    @SerialName("full_name") val fullName: String = "",
    val status: String = "active",
    @SerialName("lock_reason") val lockReason: String = "",
    @SerialName("group_name") val groupName: String = "",
    @SerialName("traffic_mode") val trafficMode: String = "unlimited",
    @SerialName("traffic_limit_bytes") val trafficLimitBytes: Long = 0,
    @SerialName("traffic_used_bytes") val trafficUsedBytes: Long = 0,
    @SerialName("monthly_traffic_limit_bytes") val monthlyTrafficLimitBytes: Long = 0,
    @SerialName("monthly_traffic_used_bytes") val monthlyTrafficUsedBytes: Long = 0,
    @SerialName("remaining_bytes") val remainingBytes: Long = -1,
    @SerialName("download_kbps") val downloadKbps: Int = 0,
    @SerialName("upload_kbps") val uploadKbps: Int = 0,
    @SerialName("simultaneous_use") val simultaneousUse: Int = 1,
    @SerialName("online_sessions") val onlineSessions: Int = 0,
    @SerialName("first_login_at") val firstLoginAt: String? = null,
    @SerialName("expires_at") val expiresAt: String? = null,
    @SerialName("xui_sub_url") val xuiSubUrl: String = "",
    @SerialName("xui_share_link") val xuiShareLink: String = "",
    @SerialName("allowed_protocols") val allowedProtocols: List<String> = emptyList()
)

@Serializable
data class ClientVPNNodeDto(
    val id: String,
    val name: String,
    val protocol: String,
    val host: String,
    val port: Int = 443,
    val location: String = "",
    val username: String = "",
    val password: String = "",
    @SerialName("raw_uri") val rawUri: String = "",
    @SerialName("config_text") val configText: String = "",
    val psk: String = "",
    @SerialName("tls_insecure") val tlsInsecure: Boolean = false,
    val transport: String = "",
    val extra: Map<String, String> = emptyMap()
) {
    fun toVpnProfile(): VpnProfile {
        val proto = VpnProtocol.fromId(protocol)
        return VpnProfile(
            id = id,
            name = name,
            protocol = proto,
            host = host,
            port = if (port > 0) port else proto.defaultPort,
            location = location,
            username = username,
            password = password,
            rawUri = rawUri,
            configText = configText,
            psk = psk,
            tlsInsecure = tlsInsecure,
            transport = transport,
            isFromServer = true,
            extra = extra
        )
    }
}

@Serializable
data class ApiErrorResponse(
    val error: String = "خطای ناشناخته از سرور"
)
