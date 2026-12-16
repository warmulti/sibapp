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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CurrencyBitcoin
import androidx.compose.material.icons.filled.Send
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
    var paymentMethod by remember { mutableStateOf("card_to_card") } // "card_to_card" | "crypto"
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
        Text(
            text = "تمدید اشتراک، پرداخت و پشتیبانی",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = SibVpnColors.TextPrimary
        )

        // 1. Plans Section (fetched live from IBSx)
        if (uiState.plans.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "۱. انتخاب تعرفه تمدید",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = SibVpnColors.PrimaryBright
                )
                uiState.plans.forEach { plan ->
                    val isSelected = selectedPlan?.id == plan.id
                    PlanOptionCard(
                        plan = plan,
                        selected = isSelected,
                        onClick = { selectedPlan = plan }
                    )
                }
            }
        }

        // 2. Payment Method Selector (Card-to-Card & Crypto)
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
                    selected = paymentMethod == "card_to_card",
                    onClick = { paymentMethod = "card_to_card" },
                    label = { Text("کارت به کارت", fontWeight = FontWeight.Bold) },
                    leadingIcon = { Icon(Icons.Default.AccountBalance, null, modifier = Modifier.size(18.dp)) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = SibVpnColors.Primary.copy(alpha = 0.25f),
                        selectedLabelColor = SibVpnColors.PrimaryBright
                    ),
                    modifier = Modifier.weight(1f)
                )
                FilterChip(
                    selected = paymentMethod == "crypto",
                    onClick = { paymentMethod = "crypto" },
                    label = { Text("ارز دیجیتال", fontWeight = FontWeight.Bold) },
                    leadingIcon = { Icon(Icons.Default.CurrencyBitcoin, null, modifier = Modifier.size(18.dp)) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Color(0xFFF59E0B).copy(alpha = 0.25f),
                        selectedLabelColor = Color(0xFFFBBF24)
                    ),
                    modifier = Modifier.weight(1f)
                )
            }

            if (paymentMethod == "card_to_card") {
                if (payment.cardNumber.isNotBlank()) {
                    CopyablePaymentBox(
                        label = "شماره کارت${if (payment.cardHolder.isNotBlank()) " (${payment.cardHolder})" else ""}",
                        value = payment.cardNumber,
                        onCopy = { copyToClipboard(context, "شماره کارت", payment.cardNumber) }
                    )
                } else {
                    Text(
                        text = "شماره کارت هنوز در تنظیمات سرور ثبت نشده است؛ برای دریافت شماره کارت به پشتیبانی تلگرام پیام دهید.",
                        fontSize = 12.sp,
                        color = SibVpnColors.TextSecondary
                    )
                }
            } else {
                val hasCrypto = payment.cryptoUsdtTrc20.isNotBlank() ||
                    payment.cryptoTon.isNotBlank() ||
                    payment.cryptoTrx.isNotBlank()
                if (!hasCrypto) {
                    Text(
                        text = "آدرس کیف پول ارز دیجیتال هنوز در سرور تنظیم نشده است؛ برای دریافت آدرس ولت به پشتیبانی تلگرام پیام دهید.",
                        fontSize = 12.sp,
                        color = SibVpnColors.TextSecondary
                    )
                } else {
                    if (payment.cryptoUsdtTrc20.isNotBlank()) {
                        CopyablePaymentBox(
                            label = "تتر USDT (شبکه TRC20)",
                            value = payment.cryptoUsdtTrc20,
                            onCopy = { copyToClipboard(context, "آدرس USDT TRC20", payment.cryptoUsdtTrc20) }
                        )
                    }
                    if (payment.cryptoTon.isNotBlank()) {
                        CopyablePaymentBox(
                            label = "تون‌کوین (TON)",
                            value = payment.cryptoTon,
                            onCopy = { copyToClipboard(context, "آدرس TON", payment.cryptoTon) }
                        )
                    }
                    if (payment.cryptoTrx.isNotBlank()) {
                        CopyablePaymentBox(
                            label = "ترون (TRX)",
                            value = payment.cryptoTrx,
                            onCopy = { copyToClipboard(context, "آدرس TRX", payment.cryptoTrx) }
                        )
                    }
                }
            }
        }

        // 3. Submit Receipt / Tracking Code directly to IBSx + Admin Telegram Bot
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(SibVpnColors.SurfaceCard)
                .border(1.dp, SibVpnColors.Border, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "۳. ثبت شماره پیگیری / فیش واریزی",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = SibVpnColors.TextPrimary
            )
            OutlinedTextField(
                value = trackingCode,
                onValueChange = { trackingCode = it },
                label = {
                    Text(
                        if (paymentMethod == "crypto") "هش تراکنش (TXID)" else "شماره پیگیری / ۴ رقم آخر کارت"
                    )
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = receiptNote,
                onValueChange = { receiptNote = it },
                label = { Text("توضیحات اختیاری (مبلغ یا زمان واریز)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = {
                    val pName = selectedPlan?.name ?: uiState.userSummary?.groupName ?: "تمدید اشتراک"
                    val amountStr = selectedPlan?.let { formatPrice(it.price) } ?: ""
                    onSubmitReceipt(pName, paymentMethod, amountStr, trackingCode, receiptNote) {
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
                    Icon(Icons.Default.Send, null, tint = Color(0xFF042F2E), modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("ارسال رسید به پشتیبانی", color = Color(0xFF042F2E), fontWeight = FontWeight.Bold)
                }
            }
        }

        // 4. Direct Telegram Support & Receipt Photo Card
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
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }.onFailure {
                            Toast.makeText(context, "تلگرام روی دستگاه یافت نشد", Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        Toast.makeText(context, "آیدی تلگرام پشتیبانی هنوز در سرور ثبت نشده است", Toast.LENGTH_SHORT).show()
                    }
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("باز کردن تلگرام و ارسال فیش / پیام پشتیبانی", color = SibVpnColors.Secondary, fontWeight = FontWeight.Bold)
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
            Text(
                text = desc,
                fontSize = 11.sp,
                color = SibVpnColors.TextSecondary
            )
        }
        Text(
            text = if (plan.price > 0) formatPrice(plan.price) else "توافقی",
            fontSize = 13.sp,
            fontWeight = FontWeight.ExtraBold,
            color = SibVpnColors.PrimaryBright,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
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
