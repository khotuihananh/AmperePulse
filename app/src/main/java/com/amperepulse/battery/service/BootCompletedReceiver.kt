package com.amperepulse.battery.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.amperepulse.battery.data.BatteryStorage

class BootCompletedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }

        val settings = BatteryStorage(context).loadSettings()
        if (settings.foregroundMonitorEnabled) {
            ChargingTriggerJobService.schedule(context)
        }
        if (settings.networkSpeedNotificationEnabled) {
            runCatching { BatteryMonitorService.start(context) }
        }
    }
}
