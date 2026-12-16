package com.sibvpn.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CurrencyBitcoin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import com.sibvpn.app.data.model.ClientPlanItem
import com.sibvpn.app.ui.AppUiState
import com.sibvpn.app.ui.theme.SibVpnColors
import java.text.NumberFormat
import java.util.Locale

@Composable
fun ShopSupportScreen(
    uiState: AppUiState,
    onCreateCryptoOrder: (groupId: String, provider: String, onPayUrl: (String) -> Unit) -> Unit,
    onRefreshProfile: () -> Unit,
    onSubmitReceipt: (
        planName: String,
        paymentMethod: String,
        amount: String,
        trackingCode: String,
        note: String,
        onSuccess: () -> Unit
    ) -> Unit
) {
    val context = LocalContext.current
    val payment = uiState.paymentInfo

    var selectedPlan by remember(uiState.plans) { mutableStateOf(uiState.plans.firstOrNull()) }
    var tabMethod by remember { mutableStateOf("crypto") } // "crypto" (auto gateway) | "card_to_card" (telegram)
    var trackingCode by remember { mutableStateOf("") }
    var receiptNote by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SibVpnColors.Background)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "خرید اشتراک، پرداخت و پشتیبانی",
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = SibVpnColors.TextPrimary
            )
            IconButton(onClick = onRefreshProfile) {
                Icon(Icons.Default.Refresh, contentDescription = "بررسی وضعیت", tint = SibVpnColors.PrimaryBright)
            }
        }

        // Alert if account is unpaid / expired
        if (uiState.userSummary?.status == "expired") {
            Text(
                text = "اشتراک شما فعال نیست. برای اتصال به سرورها، یکی از پلن‌های زیر را با درگاه خودکار ارز دیجیتال یا کارت‌به‌کارت تهیه کنید.",
                fontSize = 12.sp,
                color = SibVpnColors.Warning,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SibVpnColors.Warning.copy(alpha = 0.14f))
                    .border(1.dp, SibVpnColors.Warning.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                    .padding(12.dp)
            )
        }

        // 1. Plans Section
        if (uiState.plans.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "۱. انتخاب تعرفه",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = SibVpnColors.PrimaryBright
                )
                uiState.plans.forEach { plan ->
                    PlanOptionCard(
                        plan = plan,
                        selected = selectedPlan?.id == plan.id,
                        onClick = { selectedPlan = plan }
                    )
                }
            }
        }

        // 2. Payment Method Selector
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(SibVpnColors.SurfaceCard)
                .border(1.dp, SibVpnColors.Border, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "۲. روش پرداخت",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = SibVpnColors.TextPrimary
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilterChip(
                    selected = tabMethod == "crypto",
                    onClick = { tabMethod = "crypto" },
                    label = { Text("ارز دیجیتال (خودکار)", fontWeight = FontWeight.Bold, fontSize = 12.sp) },
                    leadingIcon = { Icon(Icons.Default.CurrencyBitcoin, null, modifier = Modifier.size(18.dp)) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Color(0xFFF59E0B).copy(alpha = 0.25f),
                        selectedLabelColor = Color(0xFFFBBF24)
                    ),
                    modifier = Modifier.weight(1f)
                )
                FilterChip(
                    selected = tabMethod == "card_to_card",
                    onClick = { tabMethod = "card_to_card" },
                    label = { Text("کارت به کارت", fontWeight = FontWeight.Bold, fontSize = 12.sp) },
                    leadingIcon = { Icon(Icons.Default.AccountBalance, null, modifier = Modifier.size(18.dp)) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = SibVpnColors.Primary.copy(alpha = 0.25f),
                        selectedLabelColor = SibVpnColors.PrimaryBright
                    ),
                    modifier = Modifier.weight(1f)
                )
            }

            if (tabMethod == "crypto") {
                Text(
                    text = "پرداخت آنلاین با درگاه‌های بین‌المللی ارز دیجیتال؛ بلافاصله پس از تایید شبکه، اشتراک شما به‌صورت خودکار فعال می‌شود.",
                    fontSize = 12.sp,
                    color = SibVpnColors.TextSecondary
                )

                val plan = selectedPlan
                val anyGateway = payment.nowPaymentsEnabled || payment.coinPaymentsEnabled

                if (!anyGateway) {
                    Text(
                        text = "درگاه خودکار ارز دیجیتال (NOWPayments / CoinPayments) هنوز در پنل ادمین فعال نشده است.",
                        fontSize = 12.sp,
                        color = SibVpnColors.Warning
                    )
                } else if (plan != null) {
                    if (payment.nowPaymentsEnabled) {
                        Button(
                            onClick = {
                                onCreateCryptoOrder(plan.id, "nowpayments") { payUrl ->
                                    openUrl(context, payUrl)
                                }
                            },
                            enabled = !uiState.isCreatingCryptoOrder && !uiState.isStandaloneMode,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B)),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                        ) {
                            if (uiState.isCreatingCryptoOrder) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.Black, strokeWidth = 2.dp)
                            } else {
                                Text(
                                    text = "پرداخت خودکار با NOWPayments ($${String.format(Locale.US, "%.2f", plan.priceUsd)})",
                                    color = Color(0xFF1C1917),
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }

                    if (payment.coinPaymentsEnabled) {
                        Button(
                            onClick = {
                                onCreateCryptoOrder(plan.id, "coinpayments") { payUrl ->
                                    openUrl(context, payUrl)
                                }
                            },
                            enabled = !uiState.isCreatingCryptoOrder && !uiState.isStandaloneMode,
                            colors = ButtonDefaults.buttonColors(containerColor = SibVpnColors.Secondary),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                        ) {
                            Text(
                                text = "پرداخت خودکار با CoinPayments (${payment.coinPaymentsCurrency} • $${String.format(Locale.US, "%.2f", plan.priceUsd)})",
                                color = Color(0xFF082F49),
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = onRefreshProfile,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("پرداخت را انجام دادم — بررسی و فعال‌سازی اکانت", fontSize = 12.sp, color = SibVpnColors.PrimaryBright)
                    }
                }
            } else {
                // Card-to-Card -> Telegram Support
                if (payment.cardNumber.isNotBlank()) {
                    CopyablePaymentBox(
                        label = "شماره کارت${if (payment.cardHolder.isNotBlank()) " (${payment.cardHolder})" else ""}",
                        value = payment.cardNumber,
                        onCopy = { copyToClipboard(context, "شماره کارت", payment.cardNumber) }
                    )
                } else {
                    Text(
                        text = "شماره کارت هنوز در پنل ثبت نشده است؛ برای دریافت شماره کارت به پشتیبانی تلگرام پیام دهید.",
                        fontSize = 12.sp,
                        color = SibVpnColors.TextSecondary
                    )
                }

                OutlinedTextField(
                    value = trackingCode,
                    onValueChange = { trackingCode = it },
                    label = { Text("شماره پیگیری / ۴ رقم آخر کارت") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = receiptNote,
                    onValueChange = { receiptNote = it },
                    label = { Text("توضیحات (اختیاری)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        val pName = selectedPlan?.name ?: uiState.userSummary?.groupName ?: "تمدید اشتراک"
                        val amountStr = selectedPlan?.let { formatPrice(it.price) } ?: ""
                        onSubmitReceipt(pName, "card_to_card", amountStr, trackingCode, receiptNote) {
                            trackingCode = ""
                            receiptNote = ""
                        }
                    },
                    enabled = !uiState.isSubmittingReceipt && !uiState.isStandaloneMode,
                    colors = ButtonDefaults.buttonColors(containerColor = SibVpnColors.Primary),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    if (uiState.isSubmittingReceipt) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color(0xFF042F2E), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.AutoMirrored.Filled.Send, null, tint = Color(0xFF042F2E), modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("ثبت رسید کارت‌به‌کارت برای ادمین", color = Color(0xFF042F2E), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // 3. Direct Telegram Support & Receipt Photo
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF0C233A))
                .border(1.dp, SibVpnColors.Secondary.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.SupportAgent, null, tint = SibVpnColors.Secondary, modifier = Modifier.size(26.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "پشتیبانی تلگرام و ارسال عکس فیش واریزی",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = SibVpnColors.TextPrimary
                    )
                    Text(
                        text = payment.supportTelegram.ifBlank { "ارتباط مستقیم با پشتیبانی در تلگرام" },
                        fontSize = 12.sp,
                        color = SibVpnColors.Secondary
                    )
                }
            }

            OutlinedButton(
                onClick = {
                    val url = buildTelegramSupportUrl(
                        contact = payment.supportTelegram,
                        username = uiState.userSummary?.username ?: uiState.savedUsername,
                        planName = selectedPlan?.name.orEmpty()
                    )
                    if (url != null) {
                        openUrl(context, url)
                    } else {
                        Toast.makeText(context, "آیدی تلگرام پشتیبانی هنوز در پنل ثبت نشده است", Toast.LENGTH_SHORT).show()
                    }
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("باز کردن تلگرام (ارسال فیش کارت‌به‌کارت / پشتیبانی)", color = SibVpnColors.Secondary, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun PlanOptionCard(
    plan: ClientPlanItem,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) SibVpnColors.SurfaceElevated else SibVpnColors.SurfaceCard)
            .border(
                if (selected) 1.5.dp else 1.dp,
                if (selected) SibVpnColors.Primary else SibVpnColors.Border,
                RoundedCornerShape(14.dp)
            )
            .clickable { onClick() }
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = plan.name,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = SibVpnColors.TextPrimary
            )
            val desc = plan.description.ifBlank {
                "${plan.durationValue} ${plan.durationUnit} • ${plan.simultaneousUse} کاربر همزمان"
            }
            Text(text = desc, fontSize = 11.sp, color = SibVpnColors.TextSecondary)
        }
        Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(horizontal = 8.dp)) {
            Text(
                text = if (plan.price > 0) formatPrice(plan.price) else "توافقی",
                fontSize = 13.sp,
                fontWeight = FontWeight.ExtraBold,
                color = SibVpnColors.PrimaryBright
            )
            if (plan.priceUsd > 0) {
                Text(
                    text = "$${String.format(Locale.US, "%.2f", plan.priceUsd)}",
                    fontSize = 11.sp,
                    color = Color(0xFFFBBF24)
                )
            }
        }
        if (selected) {
            Icon(Icons.Default.CheckCircle, null, tint = SibVpnColors.PrimaryBright, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun CopyablePaymentBox(
    label: String,
    value: String,
    onCopy: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF070D19))
            .border(1.dp, SibVpnColors.Border, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, fontSize = 11.sp, color = SibVpnColors.TextSecondary)
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = value,
                fontSize = 13.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = SibVpnColors.TextPrimary
            )
        }
        IconButton(onClick = onCopy) {
            Icon(Icons.Default.ContentCopy, contentDescription = "کپی", tint = SibVpnColors.PrimaryBright)
        }
    }
}

private fun openUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }.onFailure {
        Toast.makeText(context, "مرورگر یا اپلیکیشن مربوطه یافت نشد", Toast.LENGTH_SHORT).show()
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "$label کپی شد", Toast.LENGTH_SHORT).show()
}

private fun formatPrice(price: Double): String {
    val nf = NumberFormat.getNumberInstance(Locale.US)
    return "${nf.format(price.toLong())} تومان"
}

private fun buildTelegramSupportUrl(contact: String, username: String, planName: String): String? {
    val clean = contact.trim()
    if (clean.isBlank()) return null
    val base = when {
        clean.startsWith("https://", ignoreCase = true) || clean.startsWith("http://", ignoreCase = true) -> clean
        clean.startsWith("@") -> "https://t.me/${clean.removePrefix("@")}"
        else -> "https://t.me/$clean"
    }
    val prefill = Uri.encode("سلام، نام کاربری SibVPN من: $username${if (planName.isNotBlank()) " | پلن: $planName" else ""}")
    return if (base.contains("?")) "$base&text=$prefill" else "$base?text=$prefill"
}
