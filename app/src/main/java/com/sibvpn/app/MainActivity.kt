package com.sibvpn.app

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.ContextCompat
import com.sibvpn.app.ui.SibVpnViewModel
import com.sibvpn.app.ui.screens.HomeScreen
import com.sibvpn.app.ui.screens.LoginScreen
import com.sibvpn.app.ui.screens.ServersScreen
import com.sibvpn.app.ui.screens.SettingsScreen
import com.sibvpn.app.ui.screens.ShopSupportScreen
import com.sibvpn.app.ui.theme.SibVpnColors
import com.sibvpn.app.ui.theme.SibVpnTheme
import com.sibvpn.app.vpn.ConnectionStatus
import com.sibvpn.app.vpn.VpnController

class MainActivity : ComponentActivity() {

    private val viewModel: SibVpnViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            SibVpnTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    SibVpnRootApp(viewModel = viewModel)
                }
            }
        }
    }
}

@Composable
private fun SibVpnRootApp(viewModel: SibVpnViewModel) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()
    val vpnState by viewModel.vpnState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    var currentTab by remember { mutableIntStateOf(0) }

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            viewModel.startVpnConnection()
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(uiState.snackbarMessage) {
        uiState.snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeSnackbar()
        }
    }

    val handleToggleConnection = {
        if (vpnState.status == ConnectionStatus.CONNECTED || vpnState.status == ConnectionStatus.CONNECTING) {
            viewModel.stopVpnConnection()
        } else {
            val prepIntent = VpnController.prepareVpnPermission(context)
            if (prepIntent != null) {
                vpnPermissionLauncher.launch(prepIntent)
            } else {
                viewModel.startVpnConnection()
            }
        }
    }

    if (!uiState.isAuthenticated) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            containerColor = SibVpnColors.Background
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                LoginScreen(
                    uiState = uiState,
                    onLogin = viewModel::loginToServer,
                    onRegister = viewModel::registerOnServer,
                    onStandalone = viewModel::enterStandaloneMode
                )
            }
        }
        return
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = SibVpnColors.Background,
        bottomBar = {
            NavigationBar(containerColor = SibVpnColors.Surface) {
                val navColors = NavigationBarItemDefaults.colors(
                    selectedIconColor = SibVpnColors.PrimaryBright,
                    selectedTextColor = SibVpnColors.PrimaryBright,
                    unselectedIconColor = SibVpnColors.TextMuted,
                    unselectedTextColor = SibVpnColors.TextMuted,
                    indicatorColor = SibVpnColors.Primary.copy(alpha = 0.16f)
                )
                NavigationBarItem(
                    selected = currentTab == 0,
                    onClick = { currentTab = 0 },
                    icon = { Icon(Icons.Default.Shield, contentDescription = null) },
                    label = { Text("اتصال") },
                    colors = navColors
                )
                NavigationBarItem(
                    selected = currentTab == 1,
                    onClick = { currentTab = 1 },
                    icon = { Icon(Icons.Default.Dns, contentDescription = null) },
                    label = { Text("سرورها") },
                    colors = navColors
                )
                NavigationBarItem(
                    selected = currentTab == 2,
                    onClick = { currentTab = 2 },
                    icon = { Icon(Icons.Default.CreditCard, contentDescription = null) },
                    label = { Text("تمدید") },
                    colors = navColors
                )
                NavigationBarItem(
                    selected = currentTab == 3,
                    onClick = { currentTab = 3 },
                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                    label = { Text("تنظیمات") },
                    colors = navColors
                )
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            when (currentTab) {
                0 -> HomeScreen(
                    uiState = uiState,
                    vpnState = vpnState,
                    onToggleConnection = handleToggleConnection,
                    onOpenServers = { currentTab = 1 },
                    onRefreshProfile = { viewModel.refreshServerProfile() }
                )
                1 -> ServersScreen(
                    uiState = uiState,
                    onSelectAutoBest = {
                        viewModel.enableAutoBestMode()
                        currentTab = 0
                    },
                    onSelectProfile = {
                        viewModel.selectProfile(it)
                        currentTab = 0
                    },
                    onSetFilter = viewModel::setProtocolFilter,
                    onPingAll = viewModel::pingAllServers,
                    onSyncServer = { viewModel.refreshServerProfile() },
                    onImportText = viewModel::importConfigFromText,
                    onAddManualCreds = viewModel::addManualCredentialsProfile,
                    onDeleteCustom = viewModel::deleteCustomProfile
                )
                2 -> ShopSupportScreen(
                    uiState = uiState,
                    onCreateCryptoOrder = viewModel::createCryptoCheckout,
                    onRefreshProfile = { viewModel.refreshServerProfile() },
                    onSubmitReceipt = viewModel::submitPaymentReceipt
                )
                3 -> SettingsScreen(
                    uiState = uiState,
                    vpnState = vpnState,
                    onSaveDns = viewModel::updateDns,
                    onToggleBypassLan = viewModel::setBypassLan,
                    onToggleAutoFallback = viewModel::setAutoFallback,
                    onClearLogs = viewModel::clearLogs,
                    onLogout = viewModel::logout
                )
            }
        }
    }
}
