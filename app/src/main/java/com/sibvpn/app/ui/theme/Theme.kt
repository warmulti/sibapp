package com.sibvpn.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.sibvpn.app.data.model.VpnProtocol

object SibVpnColors {
    val Background = Color(0xFF070D19)
    val Surface = Color(0xFF0F172A)
    val SurfaceCard = Color(0xFF162033)
    val SurfaceElevated = Color(0xFF1E293B)
    val Border = Color(0xFF283548)

    val Primary = Color(0xFF14B8A6)      // Neon Teal
    val PrimaryBright = Color(0xFF2DD4BF)
    val Secondary = Color(0xFF38BDF8)    // Sky Cyan
    val Success = Color(0xFF22C55E)      // Connected Emerald
    val Warning = Color(0xFFF59E0B)      // Connecting Amber
    val Danger = Color(0xFFEF4444)       // Error / Disconnect Rose

    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFF94A3B8)
    val TextMuted = Color(0xFF64748B)
}

fun protocolBadgeColor(protocol: VpnProtocol): Color = when (protocol) {
    VpnProtocol.REALITY -> Color(0xFF10B981)
    VpnProtocol.VLESS -> Color(0xFF14B8A6)
    VpnProtocol.VMESS -> Color(0xFF0EA5E9)
    VpnProtocol.WIREGUARD -> Color(0xFFF43F5E)
    VpnProtocol.OPENVPN -> Color(0xFFF97316)
    VpnProtocol.SSTP -> Color(0xFF8B5CF6)
    VpnProtocol.L2TP -> Color(0xFFEAB308)
    VpnProtocol.PPTP -> Color(0xFF64748B)
}

private val DarkColorScheme = darkColorScheme(
    primary = SibVpnColors.Primary,
    onPrimary = Color(0xFF042F2E),
    secondary = SibVpnColors.Secondary,
    onSecondary = Color(0xFF082F49),
    background = SibVpnColors.Background,
    onBackground = SibVpnColors.TextPrimary,
    surface = SibVpnColors.Surface,
    onSurface = SibVpnColors.TextPrimary,
    surfaceVariant = SibVpnColors.SurfaceCard,
    onSurfaceVariant = SibVpnColors.TextSecondary,
    error = SibVpnColors.Danger,
    onError = Color.White,
    outline = SibVpnColors.Border
)

@Composable
fun SibVpnTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        content = content
    )
}
