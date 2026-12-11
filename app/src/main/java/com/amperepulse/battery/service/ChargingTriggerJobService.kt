package com.amperepulse.battery.service

import android.app.NotificationManager
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import com.amperepulse.battery.AmperePulseApp
import com.amperepulse.battery.domain.PluggedType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Wakes up automatically when the charger is plugged in while the app/service is closed,
 * so the charging current notification still appears on the status bar.
 */
class ChargingTriggerJobService : JobService() {

    private var jobScope: CoroutineScope? = null
    private var monitorJob: Job? = null

    override fun onStartJob(params: JobParameters?): Boolean {
        val app = application as? AmperePulseApp ?: return false
        val settings = app.engine.uiState.value.settings
        if (!settings.foregroundMonitorEnabled) {
            return false
        }

        val startedFgs = runCatching {
            BatteryMonitorService.start(this)
            true
        }.getOrDefault(false)

        if (startedFgs) {
            return false
        }

        // On Android 12+, background FGS starts may be blocked; keep updating the notification
        // directly from this charging-constrained JobService while the charger stays connected.
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        jobScope = scope
        monitorJob = scope.launch {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            while (isActive) {
                app.engine.sampleNow()
                val state = app.engine.uiState.value
                val sample = state.latestSample
                val isPlugged = sample != null && sample.pluggedType != PluggedType.NONE
                if (!state.settings.foregroundMonitorEnabled || !isPlugged) {
                    nm.cancel(BatteryNotificationHelper.LIVE_NOTIFICATION_ID)
                    break
                }
                val notif = BatteryNotificationHelper.buildLiveNotification(
                    this@ChargingTriggerJobService,
                    sample,
                    state.activeSession
                )
                runCatching { nm.notify(BatteryNotificationHelper.LIVE_NOTIFICATION_ID, notif) }
                delay(state.settings.sampleIntervalMs)
            }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        monitorJob?.cancel()
        jobScope?.cancel()
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching { nm.cancel(BatteryNotificationHelper.LIVE_NOTIFICATION_ID) }
        val app = application as? AmperePulseApp
        if (app?.engine?.uiState?.value?.settings?.foregroundMonitorEnabled == true) {
            schedule(this)
        }
        return false
    }

    companion object {
        private const val JOB_ID = 4201

        fun schedule(context: Context) {
            runCatching {
                val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
                if (scheduler.getPendingJob(JOB_ID) != null) return
                val component = ComponentName(context, ChargingTriggerJobService::class.java)
                val info = JobInfo.Builder(JOB_ID, component)
                    .setRequiresCharging(true)
                    .setPersisted(true)
                    .build()
                scheduler.schedule(info)
            }
        }

        fun cancel(context: Context) {
            runCatching {
                val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
                scheduler.cancel(JOB_ID)
            }
        }
    }
}
