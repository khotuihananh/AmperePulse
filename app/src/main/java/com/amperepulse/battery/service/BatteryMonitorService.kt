package com.amperepulse.battery.service

import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.amperepulse.battery.AmperePulseApp
import com.amperepulse.battery.domain.MonitorUiState
import com.amperepulse.battery.domain.PluggedType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class BatteryMonitorService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var collectorJob: Job? = null
    private var receiverRegistered = false
    private var networkCallbackRegistered = false
    private var activeForegroundId: Int = 0

    private val systemEventReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val app = application as? AmperePulseApp ?: return
            app.engine.triggerImmediateSample()
        }
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            (application as? AmperePulseApp)?.engine?.triggerImmediateSample()
        }

        override fun onLost(network: Network) {
            (application as? AmperePulseApp)?.engine?.triggerImmediateSample()
        }
    }

    override fun onCreate() {
        super.onCreate()
        BatteryNotificationHelper.ensureChannels(this)

        val app = application as AmperePulseApp

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        ContextCompat.registerReceiver(
            this,
            systemEventReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        receiverRegistered = true

        runCatching {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            cm.registerDefaultNetworkCallback(networkCallback)
            networkCallbackRegistered = true
        }

        val initialState = app.engine.uiState.value
        val initialPlugged = isCurrentlyPlugged(initialState)

        syncNotifications(initialState, isPluggedOverride = initialPlugged, allowStop = false)

        app.engine.startServiceTicker()
        app.engine.triggerImmediateSample()

        collectorJob = serviceScope.launch {
            app.engine.uiState.collectLatest { state ->
                syncNotifications(state, isPluggedOverride = isCurrentlyPlugged(state), allowStop = true)
            }
        }
    }

    private fun isCurrentlyPlugged(state: MonitorUiState): Boolean {
        state.latestSample?.let { return it.pluggedType != PluggedType.NONE }
        val stickyBattery = runCatching {
            registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        return (stickyBattery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
    }

    private fun syncNotifications(
        state: MonitorUiState,
        isPluggedOverride: Boolean,
        allowStop: Boolean
    ) {
        val app = application as? AmperePulseApp
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val showNetwork = state.settings.networkSpeedNotificationEnabled
        val showBattery = state.settings.foregroundMonitorEnabled && isPluggedOverride

        val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }

        when {
            showNetwork -> {
                val netNotif = BatteryNotificationHelper.buildNetworkSpeedNotification(
                    context = this,
                    networkState = state.networkState,
                    unit = state.settings.networkSpeedUnit,
                    includeCharging = showBattery,
                    chargingSample = if (showBattery) state.latestSample else null
                )
                if (activeForegroundId != BatteryNotificationHelper.NETWORK_NOTIFICATION_ID) {
                    val previousId = activeForegroundId
                    val fgRes = runCatching {
                        ServiceCompat.startForeground(
                            this,
                            BatteryNotificationHelper.NETWORK_NOTIFICATION_ID,
                            netNotif,
                            fgType
                        )
                    }
                    if (fgRes.isFailure) {
                        app?.engine?.setServiceError(fgRes.exceptionOrNull()?.let { "${it.javaClass.simpleName}: ${it.message}" })
                    } else {
                        activeForegroundId = BatteryNotificationHelper.NETWORK_NOTIFICATION_ID
                        app?.engine?.setServiceError(null)
                        if (previousId != 0 && previousId != activeForegroundId) {
                            runCatching { nm.cancel(previousId) }
                        }
                    }
                } else {
                    val netRes = runCatching { nm.notify(BatteryNotificationHelper.NETWORK_NOTIFICATION_ID, netNotif) }
                    if (netRes.isFailure) {
                        app?.engine?.setServiceError(netRes.exceptionOrNull()?.let { "${it.javaClass.simpleName}: ${it.message}" })
                    } else if (state.lastServiceError != null) {
                        app?.engine?.setServiceError(null)
                    }
                }

                // Keep only one notification icon in status bar so One UI does not alternate/blink between two slots.
                runCatching { nm.cancel(BatteryNotificationHelper.LIVE_NOTIFICATION_ID) }
            }

            showBattery -> {
                val batteryNotif = BatteryNotificationHelper.buildLiveNotification(
                    this,
                    state.latestSample,
                    state.activeSession
                )
                if (activeForegroundId != BatteryNotificationHelper.LIVE_NOTIFICATION_ID) {
                    val previousId = activeForegroundId
                    val fgRes = runCatching {
                        ServiceCompat.startForeground(
                            this,
                            BatteryNotificationHelper.LIVE_NOTIFICATION_ID,
                            batteryNotif,
                            fgType
                        )
                    }
                    if (fgRes.isFailure) {
                        app?.engine?.setServiceError(fgRes.exceptionOrNull()?.let { "${it.javaClass.simpleName}: ${it.message}" })
                    } else {
                        activeForegroundId = BatteryNotificationHelper.LIVE_NOTIFICATION_ID
                        app?.engine?.setServiceError(null)
                        if (previousId != 0 && previousId != activeForegroundId) {
                            runCatching { nm.cancel(previousId) }
                        }
                    }
                } else {
                    val batRes = runCatching { nm.notify(BatteryNotificationHelper.LIVE_NOTIFICATION_ID, batteryNotif) }
                    if (batRes.isFailure) {
                        app?.engine?.setServiceError(batRes.exceptionOrNull()?.let { "${it.javaClass.simpleName}: ${it.message}" })
                    } else if (state.lastServiceError != null) {
                        app?.engine?.setServiceError(null)
                    }
                }
                runCatching { nm.cancel(BatteryNotificationHelper.NETWORK_NOTIFICATION_ID) }
            }

            else -> {
                if (!allowStop && activeForegroundId == 0) {
                    // Satisfy startForegroundService contract on initial launch before stopping.
                    val placeholder = BatteryNotificationHelper.buildLiveNotification(
                        this,
                        state.latestSample,
                        state.activeSession
                    )
                    runCatching {
                        ServiceCompat.startForeground(
                            this,
                            BatteryNotificationHelper.LIVE_NOTIFICATION_ID,
                            placeholder,
                            fgType
                        )
                        activeForegroundId = BatteryNotificationHelper.LIVE_NOTIFICATION_ID
                    }
                }
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                runCatching { nm.cancel(BatteryNotificationHelper.LIVE_NOTIFICATION_ID) }
                runCatching { nm.cancel(BatteryNotificationHelper.NETWORK_NOTIFICATION_ID) }
                activeForegroundId = 0
                if (state.settings.foregroundMonitorEnabled) {
                    ChargingTriggerJobService.schedule(this)
                }
                stopSelf()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as? AmperePulseApp
        when (intent?.action) {
            ACTION_STOP -> {
                app?.engine?.updateSettings {
                    it.copy(
                        foregroundMonitorEnabled = false,
                        networkSpeedNotificationEnabled = false
                    )
                }
                ChargingTriggerJobService.cancel(this)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_STOP_BATTERY -> {
                app?.engine?.updateSettings { it.copy(foregroundMonitorEnabled = false) }
                ChargingTriggerJobService.cancel(this)
                return START_STICKY
            }
            ACTION_STOP_NETWORK -> {
                app?.engine?.updateSettings { it.copy(networkSpeedNotificationEnabled = false) }
                return START_STICKY
            }
        }

        if (app != null) {
            BatteryNotificationHelper.ensureChannels(this)
            val state = app.engine.uiState.value
            if (activeForegroundId == 0) {
                syncNotifications(state, isPluggedOverride = isCurrentlyPlugged(state), allowStop = false)
            }
            app.engine.startServiceTicker()
            app.engine.triggerImmediateSample()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        activeForegroundId = 0
        val app = application as? AmperePulseApp
        app?.engine?.stopServiceTicker()
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching { nm.cancel(BatteryNotificationHelper.LIVE_NOTIFICATION_ID) }
        runCatching { nm.cancel(BatteryNotificationHelper.NETWORK_NOTIFICATION_ID) }
        if (receiverRegistered) {
            runCatching { unregisterReceiver(systemEventReceiver) }
            receiverRegistered = false
        }
        if (networkCallbackRegistered) {
            runCatching {
                val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
                cm.unregisterNetworkCallback(networkCallback)
            }
            networkCallbackRegistered = false
        }
        collectorJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_STOP = "com.amperepulse.battery.ACTION_STOP_MONITOR"
        const val ACTION_STOP_BATTERY = "com.amperepulse.battery.ACTION_STOP_BATTERY"
        const val ACTION_STOP_NETWORK = "com.amperepulse.battery.ACTION_STOP_NETWORK"

        fun start(context: Context) {
            val intent = Intent(context, BatteryMonitorService::class.java)
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, BatteryMonitorService::class.java)
            context.stopService(intent)
        }
    }
}
