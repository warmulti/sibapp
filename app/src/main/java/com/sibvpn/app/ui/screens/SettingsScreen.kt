package com.sibvpn.app.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sibvpn.app.ui.AppUiState
import com.sibvpn.app.ui.theme.SibVpnColors
import com.sibvpn.app.vpn.VpnRuntimeState

@Composable
fun SettingsScreen(
    uiState: AppUiState,
    vpnState: VpnRuntimeState,
    onSaveDns: (String, String) -> Unit,
    onToggleBypassLan: (Boolean) -> Unit,
    onToggleAutoFallback: (Boolean) -> Unit,
    onClearLogs: () -> Unit,
    onLogout: () -> Unit
) {
    val context = LocalContext.current
    var dns1 by remember(uiState.dnsPrimary) { mutableStateOf(uiState.dnsPrimary) }
    var dns2 by remember(uiState.dnsSecondary) { mutableStateOf(uiState.dnsSecondary) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SibVpnColors.Background)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "تنظیمات و لاگ اتصال",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = SibVpnColors.TextPrimary
        )

        // DNS Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(SibVpnColors.SurfaceCard)
                .border(1.dp, SibVpnColors.Border, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("تنظیمات DNS اختصاصی", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = SibVpnColors.TextPrimary)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = dns1,
                    onValueChange = { dns1 = it },
                    label = { Text("DNS اول") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = dns2,
                    onValueChange = { dns2 = it },
                    label = { Text("DNS دوم") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            Button(
                onClick = { onSaveDns(dns1, dns2) },
                colors = ButtonDefaults.buttonColors(containerColor = SibVpnColors.Primary),
                modifier = Modifier.align(Alignment.End)
            ) {
                Text("ذخیره DNS", color = Color(0xFF042F2E), fontWeight = FontWeight.Bold)
            }
        }

        // Routing & Kill-Switch Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(SibVpnColors.SurfaceCard)
                .border(1.dp, SibVpnColors.Border, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("مسیریابی و امنیت", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = SibVpnColors.TextPrimary)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("عبور مستقیم شبکه محلی (Bypass LAN)", fontSize = 13.sp, color = SibVpnColors.TextPrimary)
                    Text("آدرس‌های محلی 192.168.x.x و 10.x.x.x بدون تونل", fontSize = 11.sp, color = SibVpnColors.TextSecondary)
                }
                Switch(checked = uiState.bypassLan, onCheckedChange = onToggleBypassLan)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("جایگزینی هوشمند پروتکل (Smart Fallback)", fontSize = 13.sp, color = SibVpnColors.TextPrimary)
                    Text("پیشنهاد پروتکل پایدارتر در صورت مسدودی پورت", fontSize = 11.sp, color = SibVpnColors.TextSecondary)
                }
                Switch(checked = uiState.autoFallback, onCheckedChange = onToggleAutoFallback)
            }

            OutlinedButton(
                onClick = {
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_VPN_SETTINGS))
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("تنظیم Always-On VPN / Kill-Switch اندروید", fontSize = 12.sp, color = SibVpnColors.PrimaryBright)
            }
        }

        // Live Diagnostic Logs
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(SibVpnColors.SurfaceCard)
                .border(1.dp, SibVpnColors.Border, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("لاگ زنده تونل (PPP / SSTP / L2TP / WG / Xray)", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = SibVpnColors.TextPrimary)
                TextButton(onClick = onClearLogs) {
                    Text("پاک کردن", fontSize = 12.sp, color = SibVpnColors.TextSecondary)
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF040812))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (vpnState.logs.isEmpty()) {
                    Text("هنوز لاگی ثبت نشده است.", fontSize = 11.sp, color = SibVpnColors.TextMuted)
                } else {
                    vpnState.logs.takeLast(25).forEach { line ->
                        Text(
                            text = line,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            color = if (line.contains("[ERROR]")) SibVpnColors.Danger else Color(0xFF93C5FD)
                        )
                    }
                }
            }
        }

        // Account / Logout
        Button(
            onClick = onLogout,
            colors = ButtonDefaults.buttonColors(containerColor = SibVpnColors.Danger.copy(alpha = 0.2f)),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("خروج از حساب کاربری SibVPN", color = SibVpnColors.Danger, fontWeight = FontWeight.Bold)
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}
