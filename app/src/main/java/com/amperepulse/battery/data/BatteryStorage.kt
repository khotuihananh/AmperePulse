package com.amperepulse.battery.data

import android.content.Context
import com.amperepulse.battery.domain.AppSettings
import com.amperepulse.battery.domain.BatterySessionRecord
import com.amperepulse.battery.domain.NetworkSpeedUnit
import com.amperepulse.battery.domain.PolarityMode
import com.amperepulse.battery.domain.UnitMode
import java.io.File

class BatteryStorage(context: Context) {

    private val prefs = context.getSharedPreferences("ampere_pulse_prefs", Context.MODE_PRIVATE)
    private val sessionsFile = File(context.filesDir, "sessions_v1.dat")
    private val tempSessionsFile = File(context.filesDir, "sessions_v1.tmp")

    fun loadSettings(): AppSettings {
        val overrideCap = if (prefs.contains(KEY_DESIGN_CAPACITY_OVERRIDE)) {
            prefs.getInt(KEY_DESIGN_CAPACITY_OVERRIDE, 0).takeIf { it > 0 }
        } else null

        val polarity = runCatching {
            PolarityMode.valueOf(prefs.getString(KEY_POLARITY_MODE, PolarityMode.AUTO.name)!!)
        }.getOrDefault(PolarityMode.AUTO)

        val unit = runCatching {
            UnitMode.valueOf(prefs.getString(KEY_UNIT_MODE, UnitMode.AUTO.name)!!)
        }.getOrDefault(UnitMode.AUTO)

        val netSpeedUnit = runCatching {
            NetworkSpeedUnit.valueOf(
                prefs.getString(KEY_NETWORK_SPEED_UNIT, NetworkSpeedUnit.BYTES_PER_SEC.name)!!
            )
        }.getOrDefault(NetworkSpeedUnit.BYTES_PER_SEC)

        return AppSettings(
            designCapacityMahOverride = overrideCap,
            dualCellMultiplier = prefs.getInt(KEY_DUAL_CELL_MULTIPLIER, 1).coerceIn(1, 2),
            polarityMode = polarity,
            unitMode = unit,
            sampleIntervalMs = prefs.getLong(KEY_SAMPLE_INTERVAL_MS, 1000L).coerceIn(500L, 10_000L),
            chargeAlarmEnabled = prefs.getBoolean(KEY_CHARGE_ALARM_ENABLED, true),
            chargeAlarmPercent = prefs.getInt(KEY_CHARGE_ALARM_PERCENT, 80).coerceIn(50, 100),
            chargeAlarmSound = prefs.getBoolean(KEY_CHARGE_ALARM_SOUND, true),
            chargeAlarmVibrate = prefs.getBoolean(KEY_CHARGE_ALARM_VIBRATE, true),
            foregroundMonitorEnabled = prefs.getBoolean(KEY_FOREGROUND_MONITOR_ENABLED, true),
            networkSpeedNotificationEnabled = prefs.getBoolean(KEY_NETWORK_SPEED_NOTIF, true),
            networkSpeedUnit = netSpeedUnit
        )
    }

    fun saveSettings(settings: AppSettings) {
        prefs.edit().apply {
            if (settings.designCapacityMahOverride != null && settings.designCapacityMahOverride > 0) {
                putInt(KEY_DESIGN_CAPACITY_OVERRIDE, settings.designCapacityMahOverride)
            } else {
                remove(KEY_DESIGN_CAPACITY_OVERRIDE)
            }
            putInt(KEY_DUAL_CELL_MULTIPLIER, settings.dualCellMultiplier.coerceIn(1, 2))
            putString(KEY_POLARITY_MODE, settings.polarityMode.name)
            putString(KEY_UNIT_MODE, settings.unitMode.name)
            putLong(KEY_SAMPLE_INTERVAL_MS, settings.sampleIntervalMs)
            putBoolean(KEY_CHARGE_ALARM_ENABLED, settings.chargeAlarmEnabled)
            putInt(KEY_CHARGE_ALARM_PERCENT, settings.chargeAlarmPercent)
            putBoolean(KEY_CHARGE_ALARM_SOUND, settings.chargeAlarmSound)
            putBoolean(KEY_CHARGE_ALARM_VIBRATE, settings.chargeAlarmVibrate)
            putBoolean(KEY_FOREGROUND_MONITOR_ENABLED, settings.foregroundMonitorEnabled)
            putBoolean(KEY_NETWORK_SPEED_NOTIF, settings.networkSpeedNotificationEnabled)
            putString(KEY_NETWORK_SPEED_UNIT, settings.networkSpeedUnit.name)
            apply()
        }
    }

    fun loadSessions(): List<BatterySessionRecord> {
        if (!sessionsFile.exists()) return emptyList()
        return runCatching {
            BatterySessionCodec.decodeSessions(sessionsFile.readText(Charsets.UTF_8))
        }.getOrDefault(emptyList())
    }

    fun saveSessions(records: List<BatterySessionRecord>) {
        runCatching {
            val trimmed = records.take(MAX_STORED_SESSIONS)
            tempSessionsFile.writeText(BatterySessionCodec.encodeSessions(trimmed), Charsets.UTF_8)
            if (sessionsFile.exists()) sessionsFile.delete()
            tempSessionsFile.renameTo(sessionsFile)
        }
    }

    fun clearSessions() {
        runCatching {
            if (sessionsFile.exists()) sessionsFile.delete()
            if (tempSessionsFile.exists()) tempSessionsFile.delete()
        }
    }

    companion object {
        private const val MAX_STORED_SESSIONS = 250
        private const val KEY_DESIGN_CAPACITY_OVERRIDE = "design_capacity_override"
        private const val KEY_DUAL_CELL_MULTIPLIER = "dual_cell_multiplier"
        private const val KEY_POLARITY_MODE = "polarity_mode"
        private const val KEY_UNIT_MODE = "unit_mode"
        private const val KEY_SAMPLE_INTERVAL_MS = "sample_interval_ms"
        private const val KEY_CHARGE_ALARM_ENABLED = "charge_alarm_enabled"
        private const val KEY_CHARGE_ALARM_PERCENT = "charge_alarm_percent"
        private const val KEY_CHARGE_ALARM_SOUND = "charge_alarm_sound"
        private const val KEY_CHARGE_ALARM_VIBRATE = "charge_alarm_vibrate"
        private const val KEY_FOREGROUND_MONITOR_ENABLED = "foreground_monitor_enabled"
        private const val KEY_NETWORK_SPEED_NOTIF = "network_speed_notification"
        private const val KEY_NETWORK_SPEED_UNIT = "network_speed_unit"
    }
}
