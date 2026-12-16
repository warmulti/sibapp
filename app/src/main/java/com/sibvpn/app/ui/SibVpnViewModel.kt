package com.sibvpn.app.ui

import android.app.Application
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sibvpn.app.data.model.ClientPaymentInfo
import com.sibvpn.app.data.model.ClientPlanItem
import com.sibvpn.app.data.model.ClientUserSummary
import com.sibvpn.app.data.model.PaymentReceiptRequest
import com.sibvpn.app.data.model.VpnProfile
import com.sibvpn.app.data.model.VpnProtocol
import com.sibvpn.app.data.network.SibVpnApiClient
import com.sibvpn.app.data.network.LatencyPinger
import com.sibvpn.app.data.storage.AppPreferences
import com.sibvpn.app.vpn.ConnectionStatus
import com.sibvpn.app.vpn.VpnController
import com.sibvpn.app.vpn.VpnRuntimeState
import com.sibvpn.app.vpn.VpnStateStore
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AppUiState(
    val isAuthenticated: Boolean = false,
    val isStandaloneMode: Boolean = false,
    val isLoading: Boolean = false,
    val isSyncing: Boolean = false,
    val isPinging: Boolean = false,
    val isSubmittingReceipt: Boolean = false,
    val isCreatingCryptoOrder: Boolean = false,
    val serverUrl: String = "https://ibsx.sibvpn.com",
    val savedUsername: String = "",
    val loginError: String? = null,
    val snackbarMessage: String? = null,
    val userSummary: ClientUserSummary? = null,
    val paymentInfo: ClientPaymentInfo = ClientPaymentInfo(),
    val plans: List<ClientPlanItem> = emptyList(),
    val serverProfiles: List<VpnProfile> = emptyList(),
    val customProfiles: List<VpnProfile> = emptyList(),
    val selectedProfileId: String = "",
    val autoBestMode: Boolean = true,
    val activeProtocolFilter: VpnProtocol? = null,
    val dnsPrimary: String = "1.1.1.1",
    val dnsSecondary: String = "8.8.8.8",
    val bypassLan: Boolean = true,
    val autoFallback: Boolean = true
) {
    val allProfiles: List<VpnProfile>
        get() = serverProfiles + customProfiles

    val selectedProfile: VpnProfile?
        get() = allProfiles.firstOrNull { it.id == selectedProfileId } ?: allProfiles.firstOrNull()
}

class SibVpnViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = AppPreferences(application)
    private val api = SibVpnApiClient()

    private val _uiState = MutableStateFlow(
        AppUiState(
            isAuthenticated = prefs.authToken.isNotBlank() || prefs.standaloneMode,
            isStandaloneMode = prefs.standaloneMode,
            serverUrl = prefs.serverUrl,
            savedUsername = prefs.savedUsername,
            customProfiles = prefs.getCustomProfiles(),
            selectedProfileId = prefs.selectedProfileId,
            autoBestMode = prefs.autoBestMode,
            dnsPrimary = prefs.customDnsPrimary,
            dnsSecondary = prefs.customDnsSecondary,
            bypassLan = prefs.bypassLanEnabled,
            autoFallback = prefs.autoFallbackEnabled
        )
    )
    val uiState: StateFlow<AppUiState> = _uiState.asStateFlow()
    val vpnState: StateFlow<VpnRuntimeState> = VpnStateStore.state

    init {
        if (prefs.authToken.isNotBlank() && !prefs.standaloneMode) {
            refreshServerProfile(silent = true)
        }
    }

    fun loginToServer(serverUrl: String, username: String, password: String) {
        if (serverUrl.isBlank() || username.isBlank() || password.isBlank()) {
            _uiState.update { it.copy(loginError = "لطفاً آدرس سرور SibVPN، نام کاربری و رمز عبور را وارد کنید") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loginError = null) }
            val deviceId = runCatching {
                Settings.Secure.getString(getApplication<Application>().contentResolver, Settings.Secure.ANDROID_ID)
            }.getOrDefault("android")

            api.login(serverUrl, username, password, deviceId)
                .onSuccess { resp ->
                    prefs.serverUrl = serverUrl
                    prefs.authToken = resp.token
                    prefs.savedUsername = username.trim()
                    prefs.standaloneMode = false

                    val mapped = resp.profile.servers.map { it.toVpnProfile() }
                    val pickedId = prefs.selectedProfileId.takeIf { id ->
                        mapped.any { it.id == id } || _uiState.value.customProfiles.any { it.id == id }
                    } ?: mapped.firstOrNull()?.id.orEmpty()
                    if (pickedId.isNotBlank()) prefs.selectedProfileId = pickedId

                    VpnStateStore.log("SibVPN", "ورود موفق برای ${resp.profile.user.username} (${mapped.size} سرور همگام‌سازی شد)")
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isAuthenticated = true,
                            isStandaloneMode = false,
                            serverUrl = serverUrl.trim(),
                            savedUsername = username.trim(),
                            userSummary = resp.profile.user,
                            paymentInfo = resp.profile.paymentInfo,
                            plans = resp.profile.plans,
                            serverProfiles = mapped,
                            selectedProfileId = pickedId,
                            snackbarMessage = "خوش آمدید! ${mapped.size} پروفایل VPN از SibVPN دریافت شد"
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            loginError = err.message ?: "خطا در اتصال به سرور SibVPN"
                        )
                    }
                }
        }
    }

    fun registerOnServer(
        serverUrl: String,
        username: String,
        password: String,
        fullName: String,
        email: String
    ) {
        if (serverUrl.isBlank() || username.isBlank() || password.isBlank()) {
            _uiState.update { it.copy(loginError = "لطفاً آدرس سرور، نام کاربری و رمز عبور را وارد کنید") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loginError = null) }
            api.register(serverUrl, username, password, fullName, email)
                .onSuccess { resp ->
                    prefs.serverUrl = serverUrl
                    prefs.authToken = resp.token
                    prefs.savedUsername = username.trim()
                    prefs.standaloneMode = false

                    val mapped = resp.profile.servers.map { it.toVpnProfile() }
                    val msg = if (resp.profile.user.status == "active") {
                        "ثبت‌نام انجام شد! اشتراک شما فعال است"
                    } else {
                        "ثبت‌نام انجام شد! برای فعال‌سازی VPN، از تب تمدید اشتراک خرید کنید"
                    }
                    VpnStateStore.log("SibVPN", "ثبت‌نام موفق کاربر ${resp.profile.user.username}")
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isAuthenticated = true,
                            isStandaloneMode = false,
                            serverUrl = serverUrl.trim(),
                            savedUsername = username.trim(),
                            userSummary = resp.profile.user,
                            paymentInfo = resp.profile.paymentInfo,
                            plans = resp.profile.plans,
                            serverProfiles = mapped,
                            snackbarMessage = msg
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            loginError = err.message ?: "خطا در ثبت‌نام"
                        )
                    }
                }
        }
    }

    fun createCryptoCheckout(
        groupId: String,
        provider: String,
        onPayUrlReady: (String) -> Unit
    ) {
        val token = prefs.authToken
        val url = prefs.serverUrl
        if (token.isBlank()) {
            _uiState.update { it.copy(snackbarMessage = "ابتدا وارد حساب کاربری خود شوید") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isCreatingCryptoOrder = true) }
            api.createCryptoOrder(url, token, groupId, provider)
                .onSuccess { order ->
                    _uiState.update {
                        it.copy(
                            isCreatingCryptoOrder = false,
                            snackbarMessage = "فاکتور ${order.provider} به مبلغ $${order.amountUsd} ایجاد شد — پس از پرداخت اکانت خودکار فعال می‌شود"
                        )
                    }
                    if (order.payUrl.isNotBlank()) {
                        onPayUrlReady(order.payUrl)
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isCreatingCryptoOrder = false,
                            snackbarMessage = err.message ?: "خطا در اتصال به درگاه ارز دیجیتال"
                        )
                    }
                }
        }
    }

    fun enterStandaloneMode() {
        prefs.standaloneMode = true
        _uiState.update {
            it.copy(
                isAuthenticated = true,
                isStandaloneMode = true,
                loginError = null,
                snackbarMessage = "حالت آفلاین فعال شد — می‌توانید کانفیگ‌های خود را دستی وارد کنید"
            )
        }
    }

    fun refreshServerProfile(silent: Boolean = false) {
        val token = prefs.authToken
        val url = prefs.serverUrl
        if (token.isBlank() || url.isBlank()) return

        viewModelScope.launch {
            _uiState.update { it.copy(isSyncing = true) }
            api.fetchProfile(url, token)
                .onSuccess { prof ->
                    val mapped = prof.servers.map { it.toVpnProfile() }
                    val curSel = _uiState.value.selectedProfileId
                    val nextSel = if (curSel.isBlank() && mapped.isNotEmpty()) mapped.first().id else curSel
                    if (nextSel.isNotBlank()) prefs.selectedProfileId = nextSel

                    _uiState.update {
                        it.copy(
                            isSyncing = false,
                            userSummary = prof.user,
                            paymentInfo = prof.paymentInfo,
                            plans = prof.plans,
                            serverProfiles = mapped,
                            selectedProfileId = nextSel,
                            snackbarMessage = if (silent) null else "پروفایل و حجم اکانت SibVPN به‌روزرسانی شد"
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isSyncing = false,
                            snackbarMessage = if (silent) null else "خطا در همگام‌سازی SibVPN: ${err.message}"
                        )
                    }
                }
        }
    }

    fun selectProfile(profile: VpnProfile) {
        prefs.selectedProfileId = profile.id
        prefs.autoBestMode = false
        _uiState.update { it.copy(selectedProfileId = profile.id, autoBestMode = false) }
    }

    fun enableAutoBestMode() {
        prefs.autoBestMode = true
        _uiState.update {
            it.copy(
                autoBestMode = true,
                snackbarMessage = "حالت هوشمند فعال شد: انتخاب خودکار بهترین سرور و پروتکل"
            )
        }
    }

    fun setProtocolFilter(protocol: VpnProtocol?) {
        _uiState.update { it.copy(activeProtocolFilter = protocol) }
    }

    fun importConfigFromText(rawText: String, customName: String = ""): Boolean {
        val parsed = VpnProfile.parseFromText(rawText, customName.ifBlank { "سرور دستی" })
        return parsed.fold(
            onSuccess = { profile ->
                val finalProfile = if (customName.isNotBlank()) profile.copy(name = customName.trim()) else profile
                addCustomProfile(finalProfile)
                true
            },
            onFailure = { err ->
                _uiState.update { it.copy(snackbarMessage = err.message ?: "خطا در خواندن کانفیگ") }
                false
            }
        )
    }

    fun addManualCredentialsProfile(
        name: String,
        protocol: VpnProtocol,
        host: String,
        port: Int,
        username: String,
        password: String,
        psk: String = "",
        tlsInsecure: Boolean = false
    ) {
        if (host.isBlank()) {
            _uiState.update { it.copy(snackbarMessage = "آدرس سرور الزامی است") }
            return
        }
        val profile = VpnProfile(
            name = name.ifBlank { "${protocol.shortBadge} ($host)" },
            protocol = protocol,
            host = host.trim(),
            port = if (port > 0) port else protocol.defaultPort,
            username = username.trim(),
            password = password,
            psk = psk.trim(),
            tlsInsecure = tlsInsecure,
            isFromServer = false
        )
        addCustomProfile(profile)
    }

    private fun addCustomProfile(profile: VpnProfile) {
        val updated = _uiState.value.customProfiles + profile
        prefs.saveCustomProfiles(updated)
        prefs.selectedProfileId = profile.id
        _uiState.update {
            it.copy(
                customProfiles = updated,
                selectedProfileId = profile.id,
                snackbarMessage = "سرور «${profile.name}» (${profile.protocol.shortBadge}) اضافه شد"
            )
        }
    }

    fun deleteCustomProfile(profileId: String) {
        val updated = _uiState.value.customProfiles.filterNot { it.id == profileId }
        prefs.saveCustomProfiles(updated)
        _uiState.update {
            it.copy(
                customProfiles = updated,
                selectedProfileId = if (it.selectedProfileId == profileId) {
                    (it.serverProfiles + updated).firstOrNull()?.id.orEmpty()
                } else it.selectedProfileId
            )
        }
    }

    fun pingAllServers() {
        val profiles = _uiState.value.allProfiles
        if (profiles.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isPinging = true) }
            val results = profiles.map { p ->
                async { p.id to LatencyPinger.pingTcp(p.host, p.port) }
            }.awaitAll().toMap()

            _uiState.update { cur ->
                cur.copy(
                    isPinging = false,
                    serverProfiles = cur.serverProfiles.map { it.copy(latencyMs = results[it.id]) },
                    customProfiles = cur.customProfiles.map { it.copy(latencyMs = results[it.id]) },
                    snackbarMessage = "تست پینگ ${profiles.size} سرور انجام شد"
                )
            }
        }
    }

    fun startVpnConnection() {
        val state = _uiState.value
        val all = state.allProfiles
        if (all.isEmpty()) {
            _uiState.update { it.copy(snackbarMessage = "هیچ سروری یافت نشد — ابتدا سرورها را همگام‌سازی یا اضافه کنید") }
            return
        }
        if (state.autoBestMode) {
            VpnController.connectAuto(getApplication(), all)
        } else {
            val profile = state.selectedProfile ?: all.first()
            VpnController.connect(getApplication(), profile)
        }
    }

    fun stopVpnConnection() {
        VpnController.disconnect(getApplication())
    }

    fun updateDns(primary: String, secondary: String) {
        prefs.customDnsPrimary = primary
        prefs.customDnsSecondary = secondary
        _uiState.update {
            it.copy(
                dnsPrimary = primary.trim(),
                dnsSecondary = secondary.trim(),
                snackbarMessage = "تنظیمات DNS ذخیره شد"
            )
        }
    }

    fun setBypassLan(enabled: Boolean) {
        prefs.bypassLanEnabled = enabled
        _uiState.update { it.copy(bypassLan = enabled) }
    }

    fun setAutoFallback(enabled: Boolean) {
        prefs.autoFallbackEnabled = enabled
        _uiState.update { it.copy(autoFallback = enabled) }
    }

    fun submitPaymentReceipt(
        planName: String,
        paymentMethod: String,
        amount: String,
        trackingCode: String,
        note: String,
        onSuccess: () -> Unit
    ) {
        val token = prefs.authToken
        val url = prefs.serverUrl
        if (token.isBlank()) {
            _uiState.update { it.copy(snackbarMessage = "برای ثبت رسید ابتدا با اکانت خود وارد شوید") }
            return
        }
        if (trackingCode.isBlank()) {
            _uiState.update { it.copy(snackbarMessage = "لطفاً شماره پیگیری یا هش تراکنش (TXID) را وارد کنید") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingReceipt = true) }
            api.submitPaymentReceipt(
                serverUrl = url,
                token = token,
                request = PaymentReceiptRequest(
                    planName = planName,
                    paymentMethod = paymentMethod,
                    amount = amount,
                    trackingCode = trackingCode.trim(),
                    note = note.trim()
                )
            ).onSuccess { resp ->
                _uiState.update {
                    it.copy(
                        isSubmittingReceipt = false,
                        snackbarMessage = resp.message.ifBlank { "رسید پرداخت با موفقیت برای پشتیبانی ارسال شد" }
                    )
                }
                onSuccess()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isSubmittingReceipt = false,
                        snackbarMessage = err.message ?: "خطا در ارسال رسید پرداخت"
                    )
                }
            }
        }
    }

    fun clearLogs() = VpnStateStore.clearLogs()

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun logout() {
        if (vpnState.value.status == ConnectionStatus.CONNECTED || vpnState.value.status == ConnectionStatus.CONNECTING) {
            stopVpnConnection()
        }
        prefs.clearSession()
        _uiState.update {
            it.copy(
                isAuthenticated = false,
                isStandaloneMode = false,
                userSummary = null,
                serverProfiles = emptyList(),
                loginError = null
            )
        }
    }
}
