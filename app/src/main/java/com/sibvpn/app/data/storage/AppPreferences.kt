package com.sibvpn.app.data.storage

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.sibvpn.app.data.model.VpnProfile
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class AppPreferences(context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val prefs: SharedPreferences = runCatching {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "sibvpn_secure_prefs",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }.getOrElse {
        // Fallback if keystore is unavailable on an emulator image
        context.getSharedPreferences("sibvpn_fallback_prefs", Context.MODE_PRIVATE)
    }

    var serverUrl: String
        get() = prefs.getString(KEY_SERVER_URL, "https://ibsx.sibvpn.com") ?: "https://ibsx.sibvpn.com"
        set(value) = prefs.edit().putString(KEY_SERVER_URL, value.trim()).apply()

    var authToken: String
        get() = prefs.getString(KEY_TOKEN, "") ?: ""
        set(value) = prefs.edit().putString(KEY_TOKEN, value).apply()

    var savedUsername: String
        get() = prefs.getString(KEY_USERNAME, "") ?: ""
        set(value) = prefs.edit().putString(KEY_USERNAME, value).apply()

    var standaloneMode: Boolean
        get() = prefs.getBoolean(KEY_STANDALONE, false)
        set(value) = prefs.edit().putBoolean(KEY_STANDALONE, value).apply()

    var selectedProfileId: String
        get() = prefs.getString(KEY_SELECTED_PROFILE, "") ?: ""
        set(value) = prefs.edit().putString(KEY_SELECTED_PROFILE, value).apply()

    var customDnsPrimary: String
        get() = prefs.getString(KEY_DNS_PRIMARY, "1.1.1.1") ?: "1.1.1.1"
        set(value) = prefs.edit().putString(KEY_DNS_PRIMARY, value.trim()).apply()

    var customDnsSecondary: String
        get() = prefs.getString(KEY_DNS_SECONDARY, "8.8.8.8") ?: "8.8.8.8"
        set(value) = prefs.edit().putString(KEY_DNS_SECONDARY, value.trim()).apply()

    var autoBestMode: Boolean
        get() = prefs.getBoolean(KEY_AUTO_BEST_MODE, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_BEST_MODE, value).apply()

    var autoFallbackEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_FALLBACK, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_FALLBACK, value).apply()

    var bypassLanEnabled: Boolean
        get() = prefs.getBoolean(KEY_BYPASS_LAN, true)
        set(value) = prefs.edit().putBoolean(KEY_BYPASS_LAN, value).apply()

    var disallowedApps: Set<String>
        get() = prefs.getStringSet(KEY_DISALLOWED_APPS, emptySet()) ?: emptySet()
        set(value) = prefs.edit().putStringSet(KEY_DISALLOWED_APPS, value).apply()

    fun getCustomProfiles(): List<VpnProfile> {
        val raw = prefs.getString(KEY_CUSTOM_PROFILES, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<VpnProfile>>(raw) }.getOrDefault(emptyList())
    }

    fun saveCustomProfiles(list: List<VpnProfile>) {
        prefs.edit().putString(KEY_CUSTOM_PROFILES, json.encodeToString(list)).apply()
    }

    fun clearSession() {
        prefs.edit()
            .remove(KEY_TOKEN)
            .putBoolean(KEY_STANDALONE, false)
            .apply()
    }

    companion object {
        private const val KEY_SERVER_URL = "server_url"
        private const val KEY_TOKEN = "auth_token"
        private const val KEY_USERNAME = "saved_username"
        private const val KEY_STANDALONE = "standalone_mode"
        private const val KEY_SELECTED_PROFILE = "selected_profile_id"
        private const val KEY_CUSTOM_PROFILES = "custom_profiles_json"
        private const val KEY_DNS_PRIMARY = "dns_primary"
        private const val KEY_DNS_SECONDARY = "dns_secondary"
        private const val KEY_AUTO_BEST_MODE = "auto_best_mode"
        private const val KEY_AUTO_FALLBACK = "auto_fallback"
        private const val KEY_BYPASS_LAN = "bypass_lan"
        private const val KEY_DISALLOWED_APPS = "disallowed_apps"
    }
}
