package com.sibvpn.app.data.network

import com.sibvpn.app.data.model.ApiErrorResponse
import com.sibvpn.app.data.model.ClientLoginRequest
import com.sibvpn.app.data.model.ClientLoginResponse
import com.sibvpn.app.data.model.ClientProfileResponse
import com.sibvpn.app.data.model.ClientRegisterRequest
import com.sibvpn.app.data.model.CryptoOrderRequest
import com.sibvpn.app.data.model.CryptoOrderResponse
import com.sibvpn.app.data.model.PaymentReceiptRequest
import com.sibvpn.app.data.model.PaymentReceiptResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

class SibVpnApiClient {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private fun normalizeBaseUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim().trimEnd('/')
        return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }

    suspend fun register(
        serverUrl: String,
        username: String,
        password: String,
        fullName: String,
        email: String
    ): Result<ClientLoginResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizeBaseUrl(serverUrl)
            val payload = json.encodeToString(
                ClientRegisterRequest(
                    username = username.trim(),
                    password = password,
                    fullName = fullName.trim(),
                    email = email.trim()
                )
            )
            val req = Request.Builder()
                .url("$base/api/v1/sibvpn/register")
                .post(payload.toRequestBody(jsonMediaType))
                .header("Accept", "application/json")
                .build()

            client.newCall(req).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = runCatching {
                        json.decodeFromString<ApiErrorResponse>(bodyStr).error
                    }.getOrElse { "خطای ثبت‌نام (HTTP ${resp.code})" }
                    error(msg)
                }
                json.decodeFromString<ClientLoginResponse>(bodyStr)
            }
        }
    }

    suspend fun login(
        serverUrl: String,
        username: String,
        password: String,
        deviceId: String
    ): Result<ClientLoginResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizeBaseUrl(serverUrl)
            val payload = json.encodeToString(
                ClientLoginRequest(
                    username = username.trim(),
                    password = password,
                    deviceId = deviceId
                )
            )
            val req = Request.Builder()
                .url("$base/api/v1/sibvpn/login")
                .post(payload.toRequestBody(jsonMediaType))
                .header("Accept", "application/json")
                .build()

            client.newCall(req).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = runCatching {
                        json.decodeFromString<ApiErrorResponse>(bodyStr).error
                    }.getOrElse { "خطای سرور (HTTP ${resp.code})" }
                    error(msg)
                }
                json.decodeFromString<ClientLoginResponse>(bodyStr)
            }
        }
    }

    suspend fun fetchProfile(
        serverUrl: String,
        token: String
    ): Result<ClientProfileResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizeBaseUrl(serverUrl)
            val req = Request.Builder()
                .url("$base/api/v1/sibvpn/profile")
                .get()
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/json")
                .build()

            client.newCall(req).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = runCatching {
                        json.decodeFromString<ApiErrorResponse>(bodyStr).error
                    }.getOrElse { "خطای دریافت پروفایل (HTTP ${resp.code})" }
                    error(msg)
                }
                json.decodeFromString<ClientProfileResponse>(bodyStr)
            }
        }
    }

    suspend fun createCryptoOrder(
        serverUrl: String,
        token: String,
        groupId: String,
        provider: String
    ): Result<CryptoOrderResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizeBaseUrl(serverUrl)
            val payload = json.encodeToString(CryptoOrderRequest(groupId = groupId, provider = provider))
            val req = Request.Builder()
                .url("$base/api/v1/sibvpn/orders/crypto")
                .post(payload.toRequestBody(jsonMediaType))
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/json")
                .build()

            client.newCall(req).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = runCatching {
                        json.decodeFromString<ApiErrorResponse>(bodyStr).error
                    }.getOrElse { "خطا در ایجاد فاکتور ارز دیجیتال (HTTP ${resp.code})" }
                    error(msg)
                }
                json.decodeFromString<CryptoOrderResponse>(bodyStr)
            }
        }
    }

    suspend fun submitPaymentReceipt(
        serverUrl: String,
        token: String,
        request: PaymentReceiptRequest
    ): Result<PaymentReceiptResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizeBaseUrl(serverUrl)
            val payload = json.encodeToString(request)
            val req = Request.Builder()
                .url("$base/api/v1/sibvpn/payment-receipt")
                .post(payload.toRequestBody(jsonMediaType))
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/json")
                .build()

            client.newCall(req).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = runCatching {
                        json.decodeFromString<ApiErrorResponse>(bodyStr).error
                    }.getOrElse { "خطا در ثبت رسید پرداخت (HTTP ${resp.code})" }
                    error(msg)
                }
                json.decodeFromString<PaymentReceiptResponse>(bodyStr)
            }
        }
    }
}
