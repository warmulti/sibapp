package com.sibvpn.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sibvpn.app.data.model.VpnProfile
import com.sibvpn.app.data.model.VpnProtocol
import com.sibvpn.app.ui.AppUiState
import com.sibvpn.app.ui.theme.SibVpnColors
import com.sibvpn.app.ui.theme.protocolBadgeColor

@Composable
fun ServersScreen(
    uiState: AppUiState,
    onSelectAutoBest: () -> Unit,
    onSelectProfile: (VpnProfile) -> Unit,
    onSetFilter: (VpnProtocol?) -> Unit,
    onPingAll: () -> Unit,
    onSyncServer: () -> Unit,
    onImportText: (rawText: String, name: String) -> Boolean,
    onAddManualCreds: (
        name: String,
        protocol: VpnProtocol,
        host: String,
        port: Int,
        username: String,
        password: String,
        psk: String,
        tlsInsecure: Boolean
    ) -> Unit,
    onDeleteCustom: (String) -> Unit
) {
    var showAddDialog by remember { mutableStateOf(false) }

    val filtered = remember(uiState.allProfiles, uiState.activeProtocolFilter) {
        val f = uiState.activeProtocolFilter
        if (f == null) uiState.allProfiles else uiState.allProfiles.filter { it.protocol == f }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SibVpnColors.Background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "سرورها و پروتکل‌ها",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = SibVpnColors.TextPrimary
                    )
                    Text(
                        text = "${uiState.allProfiles.size} پروفایل آماده اتصال",
                        fontSize = 12.sp,
                        color = SibVpnColors.TextSecondary
                    )
                }
                Row {
                    IconButton(onClick = onPingAll, enabled = !uiState.isPinging) {
                        if (uiState.isPinging) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = SibVpnColors.Primary)
                        } else {
                            Icon(Icons.Default.NetworkCheck, contentDescription = "تست پینگ", tint = SibVpnColors.Secondary)
                        }
                    }
                    if (!uiState.isStandaloneMode) {
                        IconButton(onClick = onSyncServer, enabled = !uiState.isSyncing) {
                            Icon(Icons.Default.Refresh, contentDescription = "همگام‌سازی SibVPN", tint = SibVpnColors.PrimaryBright)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 8-Protocol Filter Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = uiState.activeProtocolFilter == null,
                    onClick = { onSetFilter(null) },
                    label = { Text("همه (${uiState.allProfiles.size})", fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = SibVpnColors.Primary.copy(alpha = 0.25f),
                        selectedLabelColor = SibVpnColors.PrimaryBright
                    )
                )
                VpnProtocol.entries.forEach { proto ->
                    val count = uiState.allProfiles.count { it.protocol == proto }
                    FilterChip(
                        selected = uiState.activeProtocolFilter == proto,
                        onClick = { onSetFilter(if (uiState.activeProtocolFilter == proto) null else proto) },
                        label = { Text("${proto.shortBadge}${if (count > 0) " ($count)" else ""}", fontSize = 12.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = protocolBadgeColor(proto).copy(alpha = 0.25f),
                            selectedLabelColor = protocolBadgeColor(proto)
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Windscribe-style Auto Best Server & Protocol Card
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        if (uiState.autoBestMode) SibVpnColors.Primary.copy(alpha = 0.16f)
                        else SibVpnColors.SurfaceCard
                    )
                    .border(
                        if (uiState.autoBestMode) 1.5.dp else 1.dp,
                        if (uiState.autoBestMode) SibVpnColors.Primary else SibVpnColors.Border,
                        RoundedCornerShape(16.dp)
                    )
                    .clickable { onSelectAutoBest() }
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = SibVpnColors.PrimaryBright,
                    modifier = Modifier.size(26.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "بهترین سرور و پروتکل (هوشمند • Auto)",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = SibVpnColors.TextPrimary
                    )
                    Text(
                        text = "تست پینگ خودکار و سوییچ آنی در صورت اختلال یا مسدودی پروتکل",
                        fontSize = 11.sp,
                        color = SibVpnColors.TextSecondary
                    )
                }
                if (uiState.autoBestMode) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = SibVpnColors.PrimaryBright,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "سروری برای این فیلتر یافت نشد",
                            color = SibVpnColors.TextSecondary,
                            fontSize = 14.sp
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = { showAddDialog = true },
                            colors = ButtonDefaults.buttonColors(containerColor = SibVpnColors.Primary)
                        ) {
                            Text("افزودن کانفیگ دستی", color = Color(0xFF042F2E), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(filtered, key = { it.id }) { profile ->
                        ServerProfileCard(
                            profile = profile,
                            isSelected = !uiState.autoBestMode && profile.id == uiState.selectedProfile?.id,
                            onSelect = { onSelectProfile(profile) },
                            onDelete = if (!profile.isFromServer) ({ onDeleteCustom(profile.id) }) else null
                        )
                    }
                    item { Spacer(modifier = Modifier.height(72.dp)) }
                }
            }
        }

        FloatingActionButton(
            onClick = { showAddDialog = true },
            containerColor = SibVpnColors.Primary,
            contentColor = Color(0xFF042F2E),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(20.dp)
        ) {
            Icon(Icons.Default.Add, contentDescription = "افزودن سرور")
        }
    }

    if (showAddDialog) {
        AddProfileDialog(
            defaultUsername = uiState.userSummary?.username ?: uiState.savedUsername,
            onDismiss = { showAddDialog = false },
            onImportText = { text, name ->
                if (onImportText(text, name)) showAddDialog = false
            },
            onAddManual = { name, proto, host, port, user, pass, psk, insecure ->
                onAddManualCreds(name, proto, host, port, user, pass, psk, insecure)
                showAddDialog = false
            }
        )
    }
}

@Composable
private fun ServerProfileCard(
    profile: VpnProfile,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onDelete: (() -> Unit)?
) {
    val badgeColor = protocolBadgeColor(profile.protocol)
    val borderColor = if (isSelected) SibVpnColors.Primary else SibVpnColors.Border

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (isSelected) SibVpnColors.SurfaceElevated else SibVpnColors.SurfaceCard)
            .border(if (isSelected) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(16.dp))
            .clickable { onSelect() }
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(badgeColor.copy(alpha = 0.2f))
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Text(
                text = profile.protocol.shortBadge,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                color = badgeColor
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = profile.name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = SibVpnColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (profile.isFromServer) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "SibVPN",
                        fontSize = 10.sp,
                        color = SibVpnColors.PrimaryBright,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(SibVpnColors.Primary.copy(alpha = 0.16f))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
            }
            Text(
                text = "${profile.host}:${profile.port}${if (profile.location.isNotBlank()) " • ${profile.location}" else ""}",
                fontSize = 12.sp,
                color = SibVpnColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        profile.latencyMs?.let { ms ->
            val pingColor = when {
                ms < 0 -> SibVpnColors.Danger
                ms < 150 -> SibVpnColors.Success
                ms < 350 -> SibVpnColors.Warning
                else -> SibVpnColors.Danger
            }
            Text(
                text = if (ms < 0) "قطع" else "${ms}ms",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = pingColor,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }

        if (isSelected) {
            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = SibVpnColors.PrimaryBright, modifier = Modifier.size(20.dp))
        }
        if (onDelete != null) {
            IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.Delete, contentDescription = "حذف", tint = SibVpnColors.TextMuted, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun AddProfileDialog(
    defaultUsername: String,
    onDismiss: () -> Unit,
    onImportText: (rawText: String, name: String) -> Unit,
    onAddManual: (
        name: String,
        protocol: VpnProtocol,
        host: String,
        port: Int,
        username: String,
        password: String,
        psk: String,
        tlsInsecure: Boolean
    ) -> Unit
) {
    var tabIdx by remember { mutableIntStateOf(0) }
    var pasteName by remember { mutableStateOf("") }
    var pasteText by remember { mutableStateOf("") }

    var manualProto by remember { mutableStateOf(VpnProtocol.SSTP) }
    var manualName by remember { mutableStateOf("") }
    var manualHost by remember { mutableStateOf("") }
    var manualPort by remember { mutableStateOf("443") }
    var manualUser by remember { mutableStateOf(defaultUsername) }
    var manualPass by remember { mutableStateOf("") }
    var manualPsk by remember { mutableStateOf("") }
    var tlsInsecure by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SibVpnColors.SurfaceCard,
        title = { Text("افزودن سرور VPN", fontWeight = FontWeight.Bold, color = SibVpnColors.TextPrimary) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TabRow(selectedTabIndex = tabIdx, containerColor = SibVpnColors.Surface) {
                    Tab(selected = tabIdx == 0, onClick = { tabIdx = 0 }, text = { Text("لینک / فایل", fontSize = 12.sp) })
                    Tab(selected = tabIdx == 1, onClick = { tabIdx = 1 }, text = { Text("SSTP / L2TP / PPTP", fontSize = 12.sp) })
                }

                if (tabIdx == 0) {
                    Text(
                        text = "لینک vless:// (شامل Reality)، vmess://، متن WireGuard .conf یا فایل .ovpn را جای‌گذاری کنید:",
                        fontSize = 12.sp,
                        color = SibVpnColors.TextSecondary
                    )
                    OutlinedTextField(
                        value = pasteName,
                        onValueChange = { pasteName = it },
                        label = { Text("نام دلخواه (اختیاری)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = pasteText,
                        onValueChange = { pasteText = it },
                        label = { Text("لینک یا متن کانفیگ") },
                        minLines = 4,
                        maxLines = 7,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(VpnProtocol.SSTP, VpnProtocol.L2TP, VpnProtocol.PPTP).forEach { p ->
                            FilterChip(
                                selected = manualProto == p,
                                onClick = {
                                    manualProto = p
                                    manualPort = p.defaultPort.toString()
                                },
                                label = { Text(p.shortBadge, fontSize = 11.sp) }
                            )
                        }
                    }
                    OutlinedTextField(value = manualName, onValueChange = { manualName = it }, label = { Text("نام سرور") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = manualHost, onValueChange = { manualHost = it }, label = { Text("IP یا دامنه سرور") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = manualPort, onValueChange = { manualPort = it }, label = { Text("پورت") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = manualUser, onValueChange = { manualUser = it }, label = { Text("نام کاربری SibVPN") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = manualPass, onValueChange = { manualPass = it }, label = { Text("رمز عبور") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    if (manualProto == VpnProtocol.L2TP) {
                        OutlinedTextField(value = manualPsk, onValueChange = { manualPsk = it }, label = { Text("IPsec PSK (اختیاری)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                    if (manualProto == VpnProtocol.SSTP) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("پذیرش گواهی SSL Self-Signed", fontSize = 12.sp, color = SibVpnColors.TextSecondary)
                            Switch(checked = tlsInsecure, onCheckedChange = { tlsInsecure = it })
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (tabIdx == 0) {
                        onImportText(pasteText, pasteName)
                    } else {
                        onAddManual(
                            manualName,
                            manualProto,
                            manualHost,
                            manualPort.toIntOrNull() ?: manualProto.defaultPort,
                            manualUser,
                            manualPass,
                            manualPsk,
                            tlsInsecure
                        )
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = SibVpnColors.Primary)
            ) {
                Text("ذخیره", color = Color(0xFF042F2E), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("انصراف", color = SibVpnColors.TextSecondary)
            }
        }
    )
}
