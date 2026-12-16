package com.sibvpn.app.vpn

import com.sibvpn.app.data.model.VpnProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ConnectionStatus {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    DISCONNECTING,
    ERROR
}

data class VpnRuntimeState(
    val status: ConnectionStatus = ConnectionStatus.DISCONNECTED,
    val activeProfile: VpnProfile? = null,
    val assignedIp: String = "",
    val connectedSinceMs: Long = 0L,
    val rxBytes: Long = 0L,
    val txBytes: Long = 0L,
    val rxBps: Long = 0L,
    val txBps: Long = 0L,
    val statusMessage: String = "آماده اتصال",
    val errorMessage: String? = null,
    val logs: List<String> = emptyList()
)

object VpnStateStore {
    private val _state = MutableStateFlow(VpnRuntimeState())
    val state: StateFlow<VpnRuntimeState> = _state.asStateFlow()

    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    fun update(transform: (VpnRuntimeState) -> VpnRuntimeState) {
        _state.update(transform)
    }

    fun log(tag: String, message: String) {
        val line = "[${timeFmt.format(Date())}] [$tag] $message"
        _state.update { cur ->
            val next = (cur.logs + line).takeLast(120)
            cur.copy(logs = next)
        }
    }

    fun clearLogs() {
        _state.update { it.copy(logs = emptyList()) }
    }

    fun setConnecting(profile: VpnProfile, msg: String = "در حال اتصال...") {
        log(profile.protocol.shortBadge, "شروع اتصال به ${profile.name} (${profile.host}:${profile.port})")
        _state.update {
            it.copy(
                status = ConnectionStatus.CONNECTING,
                activeProfile = profile,
                statusMessage = msg,
                errorMessage = null,
                rxBytes = 0L,
                txBytes = 0L,
                rxBps = 0L,
                txBps = 0L
            )
        }
    }

    fun setConnected(profile: VpnProfile, assignedIp: String = "", msg: String = "متصل شد") {
        log(profile.protocol.shortBadge, "اتصال برقرار شد${if (assignedIp.isNotBlank()) " • IP: $assignedIp" else ""}")
        _state.update {
            it.copy(
                status = ConnectionStatus.CONNECTED,
                activeProfile = profile,
                assignedIp = assignedIp,
                connectedSinceMs = System.currentTimeMillis(),
                statusMessage = msg,
                errorMessage = null
            )
        }
    }

    fun setDisconnected(msg: String = "قطع شد") {
        log("VPN", msg)
        _state.update {
            it.copy(
                status = ConnectionStatus.DISCONNECTED,
                assignedIp = "",
                connectedSinceMs = 0L,
                rxBps = 0L,
                txBps = 0L,
                statusMessage = msg
            )
        }
    }

    fun setError(message: String) {
        log("ERROR", message)
        _state.update {
            it.copy(
                status = ConnectionStatus.ERROR,
                connectedSinceMs = 0L,
                rxBps = 0L,
                txBps = 0L,
                statusMessage = "خطا در اتصال",
                errorMessage = message
            )
        }
    }

    fun updateTraffic(rxDelta: Long, txDelta: Long) {
        _state.update { cur ->
            cur.copy(
                rxBytes = cur.rxBytes + rxDelta,
                txBytes = cur.txBytes + txDelta
            )
        }
    }

    fun setRates(rxBps: Long, txBps: Long) {
        _state.update { it.copy(rxBps = rxBps, txBps = txBps) }
    }
}
