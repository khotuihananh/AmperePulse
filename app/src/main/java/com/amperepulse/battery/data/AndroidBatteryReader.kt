package com.amperepulse.battery.data

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import android.os.SystemClock
import com.amperepulse.battery.domain.BatteryChargeStatus
import com.amperepulse.battery.domain.BatteryHealthStatus
import com.amperepulse.battery.domain.PluggedType
import com.amperepulse.battery.domain.RawBatterySnapshot
import java.io.File

class AndroidBatteryReader(private val context: Context) {

    private val batteryManager =
        context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
    private val powerManager =
        context.getSystemService(Context.POWER_SERVICE) as PowerManager

    fun readSnapshot(): RawBatterySnapshot {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))

        val rawCurrentNow = safeIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        val rawCurrentAvg = safeIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE)
        val chargeCounter = safeLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
        val energyCounter = safeLongProperty(BatteryManager.BATTERY_PROPERTY_ENERGY_COUNTER)
        val hwCapacity = safeIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)

        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val voltageMv = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val tempTenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val statusInt = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
            ?: BatteryManager.BATTERY_STATUS_UNKNOWN
        val pluggedInt = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val healthInt = intent?.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN)
            ?: BatteryManager.BATTERY_HEALTH_UNKNOWN
        val technology = intent?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY)?.takeIf { it.isNotBlank() }
            ?: "Li-ion"
        val present = intent?.getBooleanExtra(BatteryManager.EXTRA_PRESENT, true) ?: true

        val sysfsProbe = readSysfsCurrentProbe()

        return RawBatterySnapshot(
            wallTimeMs = System.currentTimeMillis(),
            elapsedRealtimeMs = SystemClock.elapsedRealtime(),
            rawCurrentNow = rawCurrentNow,
            rawCurrentAvg = rawCurrentAvg,
            chargeCounterUah = chargeCounter,
            energyCounterNwh = energyCounter,
            hardwareCapacityPct = hwCapacity.takeIf { it in 0..100 } ?: 0,
            level = level,
            scale = scale,
            voltageMv = voltageMv,
            temperatureTenthsC = tempTenths,
            status = mapStatus(statusInt),
            pluggedType = mapPlugged(pluggedInt),
            healthStatus = mapHealth(healthInt),
            technology = technology,
            present = present,
            screenOn = powerManager.isInteractive,
            sysfsCurrentNowRaw = sysfsProbe
        )
    }

    @SuppressLint("PrivateApi")
    fun detectDesignCapacityMah(): Pair<Int, String> {
        // Primary method used by battery utilities on Android: PowerProfile reflection.
        runCatching {
            val powerProfileClass = Class.forName("com.android.internal.os.PowerProfile")
            val instance = powerProfileClass.getConstructor(Context::class.java).newInstance(context)
            val method = powerProfileClass.getMethod("getBatteryCapacity")
            val capacity = (method.invoke(instance) as? Double)?.toInt() ?: 0
            if (capacity in 500..25_000) {
                return capacity to "PowerProfile hệ thống"
            }
        }

        // Secondary optional read-only sysfs fallback on devices exposing charge_full_design.
        runCatching {
            val file = File("/sys/class/power_supply/battery/charge_full_design")
            if (file.canRead()) {
                val raw = file.readText().trim().toLongOrNull()
                if (raw != null && raw > 0L) {
                    val mah = if (raw > 100_000L) (raw / 1000L).toInt() else raw.toInt()
                    if (mah in 500..25_000) {
                        return mah to "Sysfs charge_full_design"
                    }
                }
            }
        }

        return 5000 to "Mặc định (có thể chỉnh tay)"
    }

    private fun readSysfsCurrentProbe(): String? {
        return runCatching {
            val file = File("/sys/class/power_supply/battery/current_now")
            if (file.canRead()) file.readText().trim().take(32) else null
        }.getOrNull()
    }

    private fun safeIntProperty(id: Int): Int {
        return runCatching { batteryManager.getIntProperty(id) }.getOrDefault(Int.MIN_VALUE)
    }

    private fun safeLongProperty(id: Int): Long {
        return runCatching { batteryManager.getLongProperty(id) }.getOrDefault(Long.MIN_VALUE)
    }

    private fun mapStatus(status: Int): BatteryChargeStatus = when (status) {
        BatteryManager.BATTERY_STATUS_CHARGING -> BatteryChargeStatus.CHARGING
        BatteryManager.BATTERY_STATUS_DISCHARGING -> BatteryChargeStatus.DISCHARGING
        BatteryManager.BATTERY_STATUS_FULL -> BatteryChargeStatus.FULL
        BatteryManager.BATTERY_STATUS_NOT_CHARGING -> BatteryChargeStatus.NOT_CHARGING
        else -> BatteryChargeStatus.UNKNOWN
    }

    private fun mapPlugged(plugged: Int): PluggedType = when {
        (plugged and BatteryManager.BATTERY_PLUGGED_AC) != 0 -> PluggedType.AC
        (plugged and BatteryManager.BATTERY_PLUGGED_USB) != 0 -> PluggedType.USB
        (plugged and BatteryManager.BATTERY_PLUGGED_WIRELESS) != 0 -> PluggedType.WIRELESS
        (plugged and BatteryManager.BATTERY_PLUGGED_DOCK) != 0 -> PluggedType.DOCK
        else -> PluggedType.NONE
    }

    private fun mapHealth(health: Int): BatteryHealthStatus = when (health) {
        BatteryManager.BATTERY_HEALTH_GOOD -> BatteryHealthStatus.GOOD
        BatteryManager.BATTERY_HEALTH_OVERHEAT -> BatteryHealthStatus.OVERHEAT
        BatteryManager.BATTERY_HEALTH_DEAD -> BatteryHealthStatus.DEAD
        BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> BatteryHealthStatus.OVER_VOLTAGE
        BatteryManager.BATTERY_HEALTH_COLD -> BatteryHealthStatus.COLD
        BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> BatteryHealthStatus.UNSPECIFIED_FAILURE
        else -> BatteryHealthStatus.UNKNOWN
    }
}
