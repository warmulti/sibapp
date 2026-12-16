package com.sibvpn.app.ui.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Router
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sibvpn.app.data.model.ClientUserSummary
import com.sibvpn.app.ui.AppUiState
import com.sibvpn.app.ui.theme.SibVpnColors
import com.sibvpn.app.ui.theme.protocolBadgeColor
import com.sibvpn.app.vpn.ConnectionStatus
import com.sibvpn.app.vpn.VpnRuntimeState
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun HomeScreen(
    uiState: AppUiState,
    vpnState: VpnRuntimeState,
    onToggleConnection: () -> Unit,
    onOpenServers: () -> Unit,
    onRefreshProfile: () -> Unit
) {
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(vpnState.status) {
        while (vpnState.status == ConnectionStatus.CONNECTED) {
            nowMs = System.currentTimeMillis()
            delay(1000)
        }
    }

    val isConnected = vpnState.status == ConnectionStatus.CONNECTED
    val isConnecting = vpnState.status == ConnectionStatus.CONNECTING
    val accentColor = when (vpnState.status) {
        ConnectionStatus.CONNECTED -> SibVpnColors.Success
        ConnectionStatus.CONNECTING -> SibVpnColors.Warning
        ConnectionStatus.ERROR -> SibVpnColors.Danger
        else -> SibVpnColors.Primary
    }

    val pulseTransition = rememberInfiniteTransition(label = "pulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = if (isConnecting || isConnected) 1.08f else 1.02f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (isConnecting) 700 else 1800),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SibVpnColors.Background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Header Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "SibVPN",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = SibVpnColors.TextPrimary
                )
                Text(
                    text = uiState.userSummary?.let { "کاربر: ${it.username}" } ?: "حالت آفلاین / دستی",
                    fontSize = 12.sp,
                    color = SibVpnColors.TextSecondary
                )
            }
            if (!uiState.isStandaloneMode) {
                IconButton(onClick = onRefreshProfile, enabled = !uiState.isSyncing) {
                    if (uiState.isSyncing) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = SibVpnColors.Primary)
                    } else {
                        Icon(Icons.Default.Refresh, contentDescription = "به‌روزرسانی", tint = SibVpnColors.PrimaryBright)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(22.dp))

        // Main Pulsing Power Button
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(204.dp)
        ) {
            // Outer glow ring
            Box(
                modifier = Modifier
                    .size(196.dp)
                    .scale(pulseScale)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.12f))
                    .border(2.dp, accentColor.copy(alpha = 0.45f), CircleShape)
            )
            // Inner button
            Box(
                modifier = Modifier
                    .size(146.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            listOf(accentColor.copy(alpha = 0.35f), SibVpnColors.SurfaceCard)
                        )
                    )
                    .border(3.dp, accentColor, CircleShape)
                    .clickable { onToggleConnection() },
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.PowerSettingsNew,
                        contentDescription = "اتصال / قطع",
                        tint = accentColor,
                        modifier = Modifier.size(54.dp)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = when (vpnState.status) {
                            ConnectionStatus.CONNECTED -> "قطع اتصال"
                            ConnectionStatus.CONNECTING -> "در حال اتصال..."
                            else -> "اتصال"
                        },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = SibVpnColors.TextPrimary
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Status & Live Duration
        Text(
            text = vpnState.statusMessage,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = accentColor
        )
        if (isConnected && vpnState.connectedSinceMs > 0L) {
            val elapsedSec = ((nowMs - vpnState.connectedSinceMs) / 1000L).coerceAtLeast(0L)
            Text(
                text = formatDuration(elapsedSec) + if (vpnState.assignedIp.isNotBlank()) "  •  IP: ${vpnState.assignedIp}" else "",
                fontSize = 13.sp,
                color = SibVpnColors.TextSecondary,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        if (!vpnState.errorMessage.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = vpnState.errorMessage,
                fontSize = 12.sp,
                color = SibVpnColors.Danger,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SibVpnColors.Danger.copy(alpha = 0.12f))
                    .border(1.dp, SibVpnColors.Danger.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                    .padding(12.dp)
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Live Speed & Traffic Cards
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SpeedStatCard(
                modifier = Modifier.weight(1f),
                title = "دانلود",
                rate = formatSpeed(vpnState.rxBps),
                total = formatBytes(vpnState.rxBytes),
                icon = Icons.Default.ArrowDownward,
                tint = SibVpnColors.Success
            )
            SpeedStatCard(
                modifier = Modifier.weight(1f),
                title = "آپلود",
                rate = formatSpeed(vpnState.txBps),
                total = formatBytes(vpnState.txBytes),
                icon = Icons.Default.ArrowUpward,
                tint = SibVpnColors.Secondary
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Selected Server / Windscribe-style Auto Best Card (Click to switch)
        val activeOrSelected = if (isConnected || isConnecting) {
            vpnState.activeProfile ?: uiState.selectedProfile
        } else {
            uiState.selectedProfile
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(SibVpnColors.SurfaceCard)
                .border(
                    1.dp,
                    if (uiState.autoBestMode) SibVpnColors.Primary.copy(alpha = 0.65f) else SibVpnColors.Border,
                    RoundedCornerShape(16.dp)
                )
                .clickable { onOpenServers() }
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (uiState.autoBestMode) Icons.Default.AutoAwesome else Icons.Default.Router,
                contentDescription = null,
                tint = if (uiState.autoBestMode) SibVpnColors.PrimaryBright else (activeOrSelected?.let { protocolBadgeColor(it.protocol) } ?: SibVpnColors.Primary),
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (uiState.autoBestMode) {
                        if (isConnected && vpnState.activeProfile != null) {
                            "هوشمند • ${vpnState.activeProfile.name}"
                        } else {
                            "بهترین سرور و پروتکل (خودکار)"
                        }
                    } else {
                        activeOrSelected?.name ?: "سروری انتخاب نشده است"
                    },
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = SibVpnColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (uiState.autoBestMode && !isConnected) {
                        "انتخاب و سوییچ خودکار بین ${uiState.allProfiles.size} سرور و پروتکل"
                    } else {
                        activeOrSelected?.let { "${it.protocol.displayName} • ${it.host}:${it.port}" }
                            ?: "برای انتخاب یا افزودن سرور کلیک کنید"
                    },
                    fontSize = 12.sp,
                    color = SibVpnColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (uiState.autoBestMode && !isConnected) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(SibVpnColors.Primary.copy(alpha = 0.2f))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "AUTO",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = SibVpnColors.PrimaryBright
                    )
                }
            } else if (activeOrSelected != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(protocolBadgeColor(activeOrSelected.protocol).copy(alpha = 0.2f))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = activeOrSelected.protocol.shortBadge,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = protocolBadgeColor(activeOrSelected.protocol)
                    )
                }
            }
            Spacer(modifier = Modifier.width(6.dp))
            Icon(Icons.Default.ChevronLeft, contentDescription = null, tint = SibVpnColors.TextMuted)
        }

        // SibVPN Subscription Quota Card
        uiState.userSummary?.let { summary ->
            Spacer(modifier = Modifier.height(14.dp))
            SibVpnAccountCard(summary = summary)
        }
    }
}

@Composable
private fun SpeedStatCard(
    modifier: Modifier,
    title: String,
    rate: String,
    total: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(SibVpnColors.SurfaceCard)
            .border(1.dp, SibVpnColors.Border, RoundedCornerShape(16.dp))
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(title, fontSize = 12.sp, color = SibVpnColors.TextSecondary)
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(rate, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = SibVpnColors.TextPrimary)
        Text("کل: $total", fontSize = 11.sp, color = SibVpnColors.TextMuted)
    }
}

@Composable
private fun SibVpnAccountCard(summary: ClientUserSummary) {
    val isUnlimited = summary.remainingBytes < 0 || summary.trafficMode == "unlimited"
    val limitBytes = when (summary.trafficMode) {
        "monthly" -> summary.monthlyTrafficLimitBytes
        else -> summary.trafficLimitBytes
    }
    val usedBytes = when (summary.trafficMode) {
        "monthly" -> summary.monthlyTrafficUsedBytes
        else -> summary.trafficUsedBytes
    }
    val progress = if (!isUnlimited && limitBytes > 0) {
        (usedBytes.toFloat() / limitBytes.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SibVpnColors.SurfaceCard)
            .border(1.dp, SibVpnColors.Border, RoundedCornerShape(16.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "وضعیت اشتراک SibVPN",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = SibVpnColors.TextPrimary
            )
            val statusColor = if (summary.status == "active") SibVpnColors.Success else SibVpnColors.Danger
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(statusColor.copy(alpha = 0.16f))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = if (summary.status == "active") "فعال" else summary.status,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = statusColor
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("سرویس: ${summary.groupName.ifBlank { "عمومی" }}", fontSize = 12.sp, color = SibVpnColors.TextSecondary)
            Text("نشست آنلاین: ${summary.onlineSessions}/${summary.simultaneousUse.coerceAtLeast(1)}", fontSize = 12.sp, color = SibVpnColors.TextSecondary)
        }

        if (isUnlimited) {
            Text("حجم: نامحدود (مصرف کل: ${formatBytes(summary.trafficUsedBytes)})", fontSize = 12.sp, color = SibVpnColors.PrimaryBright)
        } else {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = if (progress > 0.85f) SibVpnColors.Danger else SibVpnColors.Primary,
                trackColor = SibVpnColors.SurfaceElevated
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("مصرف‌شده: ${formatBytes(usedBytes)}", fontSize = 11.sp, color = SibVpnColors.TextSecondary)
                Text("باقی‌مانده: ${formatBytes(summary.remainingBytes)}", fontSize = 11.sp, color = SibVpnColors.PrimaryBright)
            }
        }

        summary.expiresAt?.takeIf { it.isNotBlank() }?.let { exp ->
            Text("انقضا: ${exp.take(10)}", fontSize = 11.sp, color = SibVpnColors.TextMuted)
        }
    }
}

private fun formatDuration(sec: Long): String {
    val h = sec / 3600
    val m = (sec % 3600) / 60
    val s = sec % 60
    return String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
}

private fun formatSpeed(bps: Long): String = when {
    bps >= 1_048_576 -> String.format(Locale.US, "%.1f MB/s", bps / 1_048_576.0)
    bps >= 1024 -> String.format(Locale.US, "%.1f KB/s", bps / 1024.0)
    else -> "$bps B/s"
}

private fun formatBytes(bytes: Long): String {
    val b = bytes.coerceAtLeast(0L)
    return when {
        b >= 1_073_741_824L -> String.format(Locale.US, "%.2f GB", b / 1_073_741_824.0)
        b >= 1_048_576L -> String.format(Locale.US, "%.1f MB", b / 1_048_576.0)
        b >= 1024L -> String.format(Locale.US, "%.1f KB", b / 1024.0)
        else -> "$b B"
    }
}
