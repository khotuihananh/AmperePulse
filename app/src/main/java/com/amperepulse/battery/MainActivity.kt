package com.amperepulse.battery

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.amperepulse.battery.domain.BatteryChargeStatus
import com.amperepulse.battery.domain.NetworkMath
import com.amperepulse.battery.domain.PluggedType
import com.amperepulse.battery.service.BatteryMonitorService
import com.amperepulse.battery.service.BatteryNotificationHelper
import com.amperepulse.battery.service.ChargingTriggerJobService
import com.amperepulse.battery.ui.components.Formatters
import com.amperepulse.battery.ui.components.TabularTextStyle
import com.amperepulse.battery.ui.screens.ChargingScreen
import com.amperepulse.battery.ui.screens.DesignCapacityDialog
import com.amperepulse.battery.ui.screens.DischargingScreen
import com.amperepulse.battery.ui.screens.HealthScreen
import com.amperepulse.battery.ui.screens.HistorySettingsScreen
import com.amperepulse.battery.ui.screens.NetworkScreen
import com.amperepulse.battery.ui.theme.AmperePulseTheme
import com.amperepulse.battery.ui.theme.PulseColors

private data class NavTab(
    val title: String,
    val icon: ImageVector
)

class MainActivity : ComponentActivity() {

    private val engine by lazy { (application as AmperePulseApp).engine }
    private var requestedTabState by mutableIntStateOf(-1)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(PulseColors.Background.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(PulseColors.SurfaceCard.toArgb())
        )
        handleIntentTab(intent)

        setContent {
            AmperePulseTheme {
                AmperePulseRoot(
                    engine = engine,
                    requestedTab = requestedTabState,
                    onConsumeRequestedTab = { requestedTabState = -1 }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntentTab(intent)
    }

    private fun handleIntentTab(intent: Intent?) {
        val tab = intent?.getIntExtra(EXTRA_INITIAL_TAB, -1) ?: -1
        if (tab in 0..4) {
            requestedTabState = tab
        }
    }

    override fun onStart() {
        super.onStart()
        engine.startUiFallbackTicker()
        engine.triggerImmediateSample()
    }

    override fun onResume() {
        super.onResume()
        engine.refreshNetworkUsageStats()
    }

    override fun onStop() {
        engine.stopUiFallbackTicker()
        super.onStop()
    }

    companion object {
        const val EXTRA_INITIAL_TAB = "extra_initial_tab"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AmperePulseRoot(
    engine: com.amperepulse.battery.data.BatteryMonitorEngine,
    requestedTab: Int,
    onConsumeRequestedTab: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by engine.uiState.collectAsStateWithLifecycle()

    fun hasRuntimeNotifPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else true
    }

    fun checkNotifPermission(): Boolean {
        return hasRuntimeNotifPermission() &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun startServiceSafely() {
        val result = runCatching { BatteryMonitorService.start(context) }
        if (result.isFailure) {
            val err = result.exceptionOrNull()
            engine.setServiceError(err?.let { "${it.javaClass.simpleName}: ${it.message}" })
        }
    }

    var hasNotifPermission by remember { mutableStateOf(checkNotifPermission()) }
    var notifDiagnostics by remember {
        mutableStateOf(BatteryNotificationHelper.inspectDiagnostics(context))
    }
    var permissionRequestedByUserButton by remember { mutableStateOf(false) }
    var autoPromptedNotif by rememberSaveable { mutableStateOf(false) }

    val sample = state.latestSample
    val isPlugged = sample != null && sample.pluggedType != PluggedType.NONE
    val shouldRunService = state.settings.networkSpeedNotificationEnabled ||
        (state.settings.foregroundMonitorEnabled && isPlugged)

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val fromUserButton = permissionRequestedByUserButton
        permissionRequestedByUserButton = false
        hasNotifPermission = granted && NotificationManagerCompat.from(context).areNotificationsEnabled()
        notifDiagnostics = BatteryNotificationHelper.inspectDiagnostics(context)
        if (hasNotifPermission && shouldRunService) {
            startServiceSafely()
        } else if (!hasNotifPermission && fromUserButton) {
            if (granted || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                openAppNotificationSettings(context)
            } else {
                val activity = context as? Activity
                val canShowRationale = activity != null &&
                    ActivityCompat.shouldShowRequestPermissionRationale(
                        activity,
                        Manifest.permission.POST_NOTIFICATIONS
                    )
                if (!canShowRationale) {
                    openAppNotificationSettings(context)
                }
            }
        }
    }

    val requestNotificationPermission: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasRuntimeNotifPermission()) {
            permissionRequestedByUserButton = true
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            openAppNotificationSettings(context)
        }
    }

    DisposableEffect(lifecycleOwner, shouldRunService) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val granted = checkNotifPermission()
                hasNotifPermission = granted
                notifDiagnostics = BatteryNotificationHelper.inspectDiagnostics(context)
                if (granted && shouldRunService) {
                    startServiceSafely()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Manage foreground monitor & charging trigger job based on settings and plug state.
    LaunchedEffect(
        state.settings.networkSpeedNotificationEnabled,
        state.settings.foregroundMonitorEnabled,
        isPlugged,
        hasNotifPermission
    ) {
        if (state.settings.foregroundMonitorEnabled) {
            ChargingTriggerJobService.schedule(context)
        } else {
            ChargingTriggerJobService.cancel(context)
        }

        notifDiagnostics = BatteryNotificationHelper.inspectDiagnostics(context)

        if (shouldRunService) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasRuntimeNotifPermission()) {
                if (!autoPromptedNotif) {
                    autoPromptedNotif = true
                    notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            } else if (hasNotifPermission) {
                startServiceSafely()
            }
        } else {
            runCatching { BatteryMonitorService.stop(context) }
        }
    }

    val tabs = remember {
        listOf(
            NavTab("Sạc", Icons.Rounded.BatteryChargingFull),
            NavTab("Xả", Icons.Rounded.BatteryStd),
            NavTab("Sức khỏe", Icons.Rounded.HealthAndSafety),
            NavTab("Mạng", Icons.Rounded.SwapVert),
            NavTab("Lịch sử", Icons.Rounded.History)
        )
    }

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(requestedTab) {
        if (requestedTab in 0..4) {
            selectedTab = requestedTab
            onConsumeRequestedTab()
        }
    }
    var showDesignDialog by remember { mutableStateOf(false) }

    if (showDesignDialog) {
        DesignCapacityDialog(
            currentMah = state.healthSummary.designCapacityMah,
            detectedMah = state.hardwareDesignCapacityMah,
            onDismiss = { showDesignDialog = false },
            onConfirm = { overrideValue ->
                engine.updateSettings { it.copy(designCapacityMahOverride = overrideValue) }
                showDesignDialog = false
            }
        )
    }

    val isCharging = sample != null &&
        sample.pluggedType != PluggedType.NONE &&
        (sample.status == BatteryChargeStatus.CHARGING || sample.status == BatteryChargeStatus.FULL)
    val livePillAccent = if (isCharging) PulseColors.ChargeGreen else PulseColors.DischargeAmber
    val netSample = state.networkState.latestSample

    Scaffold(
        containerColor = PulseColors.Background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = PulseColors.Background,
                    titleContentColor = PulseColors.TextPrimary
                ),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Bolt,
                            contentDescription = null,
                            tint = PulseColors.ChargeGreen,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "AmperePulse",
                            fontWeight = FontWeight.Bold,
                            fontSize = 19.sp
                        )
                    }
                },
                actions = {
                    if (selectedTab == 3 && netSample != null) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = PulseColors.InfoBlue.copy(alpha = 0.16f),
                            modifier = Modifier.padding(end = 14.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = NetworkMath.formatSpeed(
                                        netSample.totalBytesPerSec,
                                        state.settings.networkSpeedUnit
                                    ),
                                    style = TabularTextStyle.copy(
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = PulseColors.InfoBlue
                                    )
                                )
                                Text(
                                    text = "• ${netSample.connectionType.labelVi}",
                                    style = TabularTextStyle.copy(
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = PulseColors.TextPrimary
                                    )
                                )
                            }
                        }
                    } else if (sample != null) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = livePillAccent.copy(alpha = 0.16f),
                            modifier = Modifier.padding(end = 14.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = Formatters.signedMa(sample.currentMa),
                                    style = TabularTextStyle.copy(
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = livePillAccent
                                    )
                                )
                                Text(
                                    text = "• ${sample.levelPct}%",
                                    style = TabularTextStyle.copy(
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = PulseColors.TextPrimary
                                    )
                                )
                            }
                        }
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar(
                containerColor = PulseColors.SurfaceCard,
                contentColor = PulseColors.TextPrimary
            ) {
                tabs.forEachIndexed { index, tab ->
                    val selected = selectedTab == index
                    val selectedColor = when (index) {
                        0 -> PulseColors.ChargeGreen
                        1 -> PulseColors.DischargeAmber
                        2 -> PulseColors.HealthGood
                        3 -> PulseColors.InfoBlue
                        else -> PulseColors.PurpleAccent
                    }
                    NavigationBarItem(
                        selected = selected,
                        onClick = { selectedTab = index },
                        icon = {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.title
                            )
                        },
                        label = {
                            Text(
                                text = tab.title,
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = selectedColor,
                            selectedTextColor = selectedColor,
                            indicatorColor = selectedColor.copy(alpha = 0.14f),
                            unselectedIconColor = PulseColors.TextMuted,
                            unselectedTextColor = PulseColors.TextMuted
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Crossfade(targetState = selectedTab, label = "tab_crossfade") { tabIndex ->
                when (tabIndex) {
                    0 -> ChargingScreen(
                        state = state,
                        onUpdateSettings = { engine.updateSettings(it) },
                        onResetSession = { engine.resetCurrentSession() }
                    )
                    1 -> DischargingScreen(
                        state = state,
                        onResetSession = { engine.resetCurrentSession() }
                    )
                    2 -> HealthScreen(
                        state = state,
                        onEditDesignCapacity = { showDesignDialog = true }
                    )
                    3 -> NetworkScreen(
                        state = state,
                        hasNotificationPermission = hasNotifPermission,
                        notificationDiagnostics = notifDiagnostics,
                        onRequestNotificationPermission = requestNotificationPermission,
                        onOpenChannelSettings = { channelId ->
                            openChannelNotificationSettings(context, channelId)
                        },
                        onUpdateSettings = { engine.updateSettings(it) },
                        onRefreshUsageStats = { engine.refreshNetworkUsageStats() },
                        onClearTodayNetworkUsage = { engine.clearTodayNetworkUsage() },
                        onClearNetworkHistory = { engine.clearNetworkHistory() }
                    )
                    else -> HistorySettingsScreen(
                        state = state,
                        hasNotificationPermission = hasNotifPermission,
                        notificationDiagnostics = notifDiagnostics,
                        onRequestNotificationPermission = requestNotificationPermission,
                        onOpenNotificationSettings = { openAppNotificationSettings(context) },
                        onOpenChannelSettings = { channelId ->
                            openChannelNotificationSettings(context, channelId)
                        },
                        onToggleForegroundService = { enabled ->
                            engine.updateSettings { it.copy(foregroundMonitorEnabled = enabled) }
                        },
                        onUpdateSettings = { engine.updateSettings(it) },
                        onEditDesignCapacity = { showDesignDialog = true },
                        onExportCsv = {
                            val csv = engine.exportCsv()
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/csv"
                                putExtra(Intent.EXTRA_SUBJECT, "AmperePulse Battery Log")
                                putExtra(Intent.EXTRA_TEXT, csv)
                            }
                            context.startActivity(Intent.createChooser(sendIntent, "Xuất dữ liệu pin CSV"))
                        },
                        onClearHistory = { engine.clearHistory() }
                    )
                }
            }
        }
    }
}

private fun openAppNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    }
    runCatching { context.startActivity(intent) }
}

private fun openChannelNotificationSettings(context: Context, channelId: String) {
    val intent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
    }
    val launched = runCatching { context.startActivity(intent) }.isSuccess
    if (!launched) {
        openAppNotificationSettings(context)
    }
}
