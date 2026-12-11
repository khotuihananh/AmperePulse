package com.amperepulse.battery.domain

enum class PluggedType(val labelVi: String) {
    NONE("Không cắm sạc"),
    AC("Sạc AC"),
    USB("Cổng USB"),
    WIRELESS("Sạc không dây"),
    DOCK("Dock sạc")
}

enum class BatteryChargeStatus(val labelVi: String) {
    CHARGING("Đang sạc"),
    DISCHARGING("Đang xả"),
    FULL("Pin đầy"),
    NOT_CHARGING("Không sạc"),
    UNKNOWN("Không rõ")
}

enum class BatteryHealthStatus(val labelVi: String) {
    GOOD("Tốt"),
    OVERHEAT("Quá nhiệt"),
    DEAD("Hỏng pin"),
    OVER_VOLTAGE("Quá áp"),
    COLD("Quá lạnh"),
    UNSPECIFIED_FAILURE("Lỗi phần cứng"),
    UNKNOWN("Không rõ")
}

enum class PolarityMode(val labelVi: String) {
    AUTO("Tự động"),
    STANDARD_AOSP("Chuẩn (+ sạc / - xả)"),
    INVERTED("Đảo dấu")
}

enum class UnitMode(val labelVi: String) {
    AUTO("Tự động (µA/mA)"),
    MICROAMPERES("Microampere (µA)"),
    MILLIAMPERES("Milliampere (mA)")
}

enum class SessionType {
    CHARGE,
    DISCHARGE
}

data class RawBatterySnapshot(
    val wallTimeMs: Long,
    val elapsedRealtimeMs: Long,
    val rawCurrentNow: Int,
    val rawCurrentAvg: Int,
    val chargeCounterUah: Long,
    val energyCounterNwh: Long,
    val hardwareCapacityPct: Int,
    val level: Int,
    val scale: Int,
    val voltageMv: Int,
    val temperatureTenthsC: Int,
    val status: BatteryChargeStatus,
    val pluggedType: PluggedType,
    val healthStatus: BatteryHealthStatus,
    val technology: String,
    val present: Boolean,
    val screenOn: Boolean,
    val sysfsCurrentNowRaw: String? = null
) {
    val levelPct: Int
        get() = if (scale > 0) ((level * 100f) / scale).toInt().coerceIn(0, 100)
        else hardwareCapacityPct.coerceIn(0, 100)

    val temperatureC: Double
        get() = temperatureTenthsC / 10.0

    val hasValidCurrentNow: Boolean
        get() = rawCurrentNow != Int.MIN_VALUE

    val hasValidCurrentAvg: Boolean
        get() = rawCurrentAvg != Int.MIN_VALUE
}

data class BatterySample(
    val wallTimeMs: Long,
    val elapsedRealtimeMs: Long,
    val rawCurrentNow: Int,
    val rawCurrentAvg: Int,
    val currentMa: Double,
    val avgCurrentMa: Double,
    val voltageMv: Int,
    val temperatureC: Double,
    val powerWatts: Double,
    val levelPct: Int,
    val status: BatteryChargeStatus,
    val pluggedType: PluggedType,
    val healthStatus: BatteryHealthStatus,
    val technology: String,
    val screenOn: Boolean,
    val chargeCounterUah: Long,
    val sysfsCurrentNowRaw: String? = null
)

data class ChartPoint(
    val timestampMs: Long,
    val currentMa: Double,
    val voltageMv: Int,
    val temperatureC: Double,
    val powerWatts: Double
)

data class ActiveSessionState(
    val id: String,
    val type: SessionType,
    val startWallTimeMs: Long,
    val lastUpdateWallTimeMs: Long,
    val startElapsedMs: Long,
    val lastElapsedMs: Long,
    val startLevelPct: Int,
    val currentLevelPct: Int,
    val totalMah: Double = 0.0,
    val screenOnDurationMs: Long = 0L,
    val screenOffDurationMs: Long = 0L,
    val screenOnMah: Double = 0.0,
    val screenOffMah: Double = 0.0,
    val sumAbsCurrentWeighted: Double = 0.0,
    val totalWeightedDurationMs: Long = 0L,
    val peakCurrentMa: Double = 0.0,
    val peakPowerWatts: Double = 0.0,
    val minTempC: Double = 999.0,
    val maxTempC: Double = -999.0
) {
    val totalDurationMs: Long
        get() = (screenOnDurationMs + screenOffDurationMs).coerceAtLeast(0L)

    val deltaPercent: Int
        get() = if (type == SessionType.CHARGE) {
            (currentLevelPct - startLevelPct).coerceAtLeast(0)
        } else {
            (startLevelPct - currentLevelPct).coerceAtLeast(0)
        }

    val avgCurrentMa: Double
        get() = if (totalWeightedDurationMs > 0L) {
            sumAbsCurrentWeighted / totalWeightedDurationMs
        } else 0.0

    val screenOnAvgMa: Double
        get() = if (screenOnDurationMs > 0L) {
            screenOnMah / (screenOnDurationMs / 3_600_000.0)
        } else 0.0

    val screenOffAvgMa: Double
        get() = if (screenOffDurationMs > 0L) {
            screenOffMah / (screenOffDurationMs / 3_600_000.0)
        } else 0.0
}

data class BatterySessionRecord(
    val id: String,
    val type: SessionType,
    val startTimeMs: Long,
    val endTimeMs: Long,
    val startLevelPct: Int,
    val endLevelPct: Int,
    val mahAmount: Double,
    val screenOnDurationMs: Long,
    val screenOffDurationMs: Long,
    val screenOnMah: Double,
    val screenOffMah: Double,
    val avgCurrentMa: Double,
    val peakCurrentMa: Double,
    val peakPowerWatts: Double,
    val minTempC: Double,
    val maxTempC: Double,
    val estimatedCapacityMah: Double? = null
) {
    val durationMs: Long
        get() = (endTimeMs - startTimeMs).coerceAtLeast(0L)

    val deltaPercent: Int
        get() = if (type == SessionType.CHARGE) {
            (endLevelPct - startLevelPct).coerceAtLeast(0)
        } else {
            (startLevelPct - endLevelPct).coerceAtLeast(0)
        }
}

data class HealthSummary(
    val designCapacityMah: Int,
    val estimatedCapacityMah: Double?,
    val healthPercent: Double?,
    val wearPercent: Double?,
    val totalCyclesEstimated: Double,
    val qualifyingSessionCount: Int,
    val hardwareCounterEstimatedMah: Double?
)

data class AppSettings(
    val designCapacityMahOverride: Int? = null,
    val dualCellMultiplier: Int = 1,
    val polarityMode: PolarityMode = PolarityMode.AUTO,
    val unitMode: UnitMode = UnitMode.AUTO,
    val sampleIntervalMs: Long = 1000L,
    val chargeAlarmEnabled: Boolean = true,
    val chargeAlarmPercent: Int = 80,
    val chargeAlarmSound: Boolean = true,
    val chargeAlarmVibrate: Boolean = true,
    val foregroundMonitorEnabled: Boolean = true,
    val networkSpeedNotificationEnabled: Boolean = true,
    val networkSpeedUnit: NetworkSpeedUnit = NetworkSpeedUnit.BYTES_PER_SEC
)

data class CalibrationState(
    val detectedInvertedPolarity: Boolean? = null,
    val detectedIsMilliAmperes: Boolean? = null,
    val activeLowRawCount: Int = 0
)

data class MonitorUiState(
    val latestSample: BatterySample? = null,
    val chartHistory: List<ChartPoint> = emptyList(),
    val activeSession: ActiveSessionState? = null,
    val lastChargeSession: BatterySessionRecord? = null,
    val lastDischargeSession: BatterySessionRecord? = null,
    val sessionHistory: List<BatterySessionRecord> = emptyList(),
    val healthSummary: HealthSummary = HealthSummary(
        designCapacityMah = 5000,
        estimatedCapacityMah = null,
        healthPercent = null,
        wearPercent = null,
        totalCyclesEstimated = 0.0,
        qualifyingSessionCount = 0,
        hardwareCounterEstimatedMah = null
    ),
    val hardwareDesignCapacityMah: Int = 5000,
    val hardwareDesignCapacitySource: String = "Mặc định",
    val calibration: CalibrationState = CalibrationState(),
    val settings: AppSettings = AppSettings(),
    val isServiceRunning: Boolean = false,
    val lastServiceError: String? = null,
    val chargeAlarmTriggeredForSession: Boolean = false,
    val networkState: NetworkUiState = NetworkUiState()
)
