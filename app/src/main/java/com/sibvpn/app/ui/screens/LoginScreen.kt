package com.sibvpn.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sibvpn.app.ui.AppUiState
import com.sibvpn.app.ui.theme.SibVpnColors

@Composable
fun LoginScreen(
    uiState: AppUiState,
    onLogin: (serverUrl: String, username: String, password: String) -> Unit,
    onRegister: (serverUrl: String, username: String, password: String, fullName: String, email: String) -> Unit,
    onStandalone: () -> Unit
) {
    var modeTab by remember { mutableIntStateOf(0) } // 0 = Login, 1 = Register
    var serverUrl by remember { mutableStateOf(uiState.serverUrl) }
    var username by remember { mutableStateOf(uiState.savedUsername) }
    var password by remember { mutableStateOf("") }
    var fullName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF050B16), SibVpnColors.Background, Color(0xFF0A192F))
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(80.dp)
                    .clip(CircleShape)
                    .background(SibVpnColors.Primary.copy(alpha = 0.14f))
                    .border(2.dp, SibVpnColors.Primary.copy(alpha = 0.6f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Shield,
                    contentDescription = null,
                    tint = SibVpnColors.PrimaryBright,
                    modifier = Modifier.size(42.dp)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "SibVPN",
                fontSize = 28.sp,
                fontWeight = FontWeight.ExtraBold,
                color = SibVpnColors.TextPrimary
            )
            Text(
                text = "اپلیکیشن چندپروتکله هوشمند • انتخاب خودکار بهترین سرور",
                fontSize = 12.sp,
                color = SibVpnColors.TextSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp)
            )
            Text(
                text = "Reality • VLESS • VMess • WireGuard • OpenVPN • SSTP • L2TP • PPTP",
                fontSize = 10.sp,
                color = SibVpnColors.PrimaryBright,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 6.dp)
            )

            Spacer(modifier = Modifier.height(22.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(SibVpnColors.SurfaceCard)
                    .border(1.dp, SibVpnColors.Border, RoundedCornerShape(20.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TabRow(
                    selectedTabIndex = modeTab,
                    containerColor = SibVpnColors.Surface,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp))
                ) {
                    Tab(
                        selected = modeTab == 0,
                        onClick = { modeTab = 0 },
                        text = { Text("ورود به حساب", fontWeight = FontWeight.Bold, fontSize = 13.sp) }
                    )
                    Tab(
                        selected = modeTab == 1,
                        onClick = { modeTab = 1 },
                        text = { Text("ثبت‌نام جدید", fontWeight = FontWeight.Bold, fontSize = 13.sp) }
                    )
                }

                val fieldColors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = SibVpnColors.Primary,
                    unfocusedBorderColor = SibVpnColors.Border,
                    focusedLabelColor = SibVpnColors.PrimaryBright,
                    unfocusedLabelColor = SibVpnColors.TextSecondary,
                    focusedTextColor = SibVpnColors.TextPrimary,
                    unfocusedTextColor = SibVpnColors.TextPrimary
                )

                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = { serverUrl = it },
                    label = { Text("آدرس سرور (پیش‌فرض https://ibsx.sibvpn.com)") },
                    leadingIcon = { Icon(Icons.Default.Dns, null, tint = SibVpnColors.PrimaryBright) },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("نام کاربری (انگلیسی)") },
                    leadingIcon = { Icon(Icons.Default.Person, null, tint = SibVpnColors.PrimaryBright) },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("رمز عبور") },
                    leadingIcon = { Icon(Icons.Default.Lock, null, tint = SibVpnColors.PrimaryBright) },
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = null,
                                tint = SibVpnColors.TextSecondary
                            )
                        }
                    },
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                if (modeTab == 1) {
                    OutlinedTextField(
                        value = fullName,
                        onValueChange = { fullName = it },
                        label = { Text("نام و نام خانوادگی (اختیاری)") },
                        leadingIcon = { Icon(Icons.Default.Badge, null, tint = SibVpnColors.PrimaryBright) },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it },
                        label = { Text("ایمیل (اختیاری، برای رسید ارز دیجیتال)") },
                        leadingIcon = { Icon(Icons.Default.Email, null, tint = SibVpnColors.PrimaryBright) },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (!uiState.loginError.isNullOrBlank()) {
                    Text(
                        text = uiState.loginError,
                        color = SibVpnColors.Danger,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(SibVpnColors.Danger.copy(alpha = 0.12f))
                            .padding(10.dp)
                    )
                }

                Button(
                    onClick = {
                        if (modeTab == 0) {
                            onLogin(serverUrl, username, password)
                        } else {
                            onRegister(serverUrl, username, password, fullName, email)
                        }
                    },
                    enabled = !uiState.isLoading,
                    colors = ButtonDefaults.buttonColors(containerColor = SibVpnColors.Primary),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    if (uiState.isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = Color(0xFF042F2E),
                            strokeWidth = 2.5.dp
                        )
                    } else {
                        Text(
                            text = if (modeTab == 0) "ورود و دریافت خودکار سرورها" else "ایجاد حساب کاربری",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = Color(0xFF042F2E)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            OutlinedButton(
                onClick = onStandalone,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "استفاده آفلاین / وارد کردن دستی کانفیگ",
                        color = SibVpnColors.TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}
