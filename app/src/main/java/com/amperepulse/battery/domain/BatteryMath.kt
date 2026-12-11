package com.amperepulse.battery.domain

import kotlin.math.abs
import kotlin.math.roundToLong

object BatteryMath {

    private const val MIN_HEALTH_DELTA_PCT = 15
    private const val MIN_PLAUSIBLE_CAPACITY_MAH = 600.0
    private const val MAX_PLAUSIBLE_CAPACITY_MAH = 25_000.0

    /**
     * Updates auto-calibration state for sensor unit (µA vs mA) and sign polarity
     * without misclassifying trickle currents at ~100% battery as milliamperes.
     */
    fun updateCalibration(
        current: CalibrationState,
        rawCurrentNow: Int,
        status: BatteryChargeStatus,
        pluggedType: PluggedType,
        levelPct: Int,
        screenOn: Boolean
    ): CalibrationState {
        if (rawCurrentNow == Int.MIN_VALUE || rawCurrentNow == 0) return current

        val absRaw = abs(rawCurrentNow)
        var detectedMilli = current.detectedIsMilliAmperes
        var lowRawCount = current.activeLowRawCount

        if (absRaw > 15_000) {
            // Clearly in microamperes (> 15 mA in µA)
            detectedMilli = false
            lowRawCount = 0
        } else if (detectedMilli == null) {
            // Only infer mA-returning kernel when active load shouldn't plausibly be <= 15 mA
            val isActiveLoad =
                (status == BatteryChargeStatus.DISCHARGING && screenOn) ||
                    (status == BatteryChargeStatus.CHARGING && levelPct < 92)
            if (isActiveLoad && absRaw in 15..12_000) {
                lowRawCount += 1
                if (lowRawCount >= 4) {
                    detectedMilli = true
                }
            }
        }

        val unitScale = if (detectedMilli == true) 1.0 else 1000.0
        val magnitudeMa = absRaw / unitScale

        var detectedInverted = current.detectedInvertedPolarity
        if (status == BatteryChargeStatus.DISCHARGING &&
            pluggedType == PluggedType.NONE &&
            magnitudeMa >= 20.0
        ) {
            // Unplugged discharge must be negative in standard AOSP convention.
            detectedInverted = rawCurrentNow > 0
        } else if (detectedInverted == null &&
            status == BatteryChargeStatus.CHARGING &&
            pluggedType != PluggedType.NONE &&
            magnitudeMa >= 150.0
        ) {
            // Clear charging current should be positive in standard AOSP convention.
            detectedInverted = rawCurrentNow < 0
        }

        return CalibrationState(
            detectedInvertedPolarity = detectedInverted,
            detectedIsMilliAmperes = detectedMilli,
            activeLowRawCount = lowRawCount
        )
    }

    /**
     * Converts raw Android BatteryManager current reading into signed milliamperes
     * where positive = net charging into battery and negative = net discharging.
     */
    fun normalizeCurrentMa(
        rawCurrent: Int,
        unitMode: UnitMode,
        polarityMode: PolarityMode,
        calibration: CalibrationState,
        status: BatteryChargeStatus,
        dualCellMultiplier: Int
    ): Double {
        if (rawCurrent == Int.MIN_VALUE || rawCurrent == 0) return 0.0

        val useMilli = when (unitMode) {
            UnitMode.MICROAMPERES -> false
            UnitMode.MILLIAMPERES -> true
            UnitMode.AUTO -> {
                when {
                    abs(rawCurrent) > 15_000 -> false
                    calibration.detectedIsMilliAmperes == true -> true
                    else -> false
                }
            }
        }

        val baseMa = if (useMilli) rawCurrent.toDouble() else rawCurrent / 1000.0
        val invert = when (polarityMode) {
            PolarityMode.STANDARD_AOSP -> false
            PolarityMode.INVERTED -> true
            PolarityMode.AUTO -> {
                calibration.detectedInvertedPolarity ?: when (status) {
                    BatteryChargeStatus.CHARGING -> baseMa < -100.0
                    BatteryChargeStatus.DISCHARGING -> baseMa > 0.0
                    else -> false
                }
            }
        }

        val signedMa = if (invert) -baseMa else baseMa
        val multiplier = dualCellMultiplier.coerceIn(1, 2)
        return signedMa * multiplier
    }

    fun computePowerWatts(currentMa: Double, voltageMv: Int): Double {
        if (voltageMv <= 0) return 0.0
        return (currentMa / 1000.0) * (voltageMv / 1000.0)
    }

    /**
     * Integrates |I| * dt into mAh (with optional step cap to avoid over-extrapolating process pauses).
     */
    fun integrateMah(
        absCurrentMa: Double,
        deltaTimeMs: Long,
        maxStepMs: Long = Long.MAX_VALUE
    ): Double {
        if (deltaTimeMs <= 0L || absCurrentMa <= 0.0) return 0.0
        val clampedMs = deltaTimeMs.coerceAtMost(maxStepMs)
        return absCurrentMa * (clampedMs / 3_600_000.0)
    }

    /**
     * Estimates full battery capacity from a charging session when delta% is sufficient.
     */
    fun estimateCapacityFromCharge(chargedMah: Double, deltaPercent: Int): Double? {
        if (deltaPercent < MIN_HEALTH_DELTA_PCT || chargedMah <= 10.0) return null
        val estimated = chargedMah / (deltaPercent / 100.0)
        return if (estimated in MIN_PLAUSIBLE_CAPACITY_MAH..MAX_PLAUSIBLE_CAPACITY_MAH) {
            estimated
        } else null
    }

    fun estimateCapacityFromHardwareCounter(
        chargeCounterUah: Long,
        levelPct: Int,
        dualCellMultiplier: Int
    ): Double? {
        if (chargeCounterUah <= 0L || levelPct < 10) return null
        val remainingMah = (chargeCounterUah / 1000.0) * dualCellMultiplier.coerceIn(1, 2)
        val estimated = remainingMah / (levelPct / 100.0)
        return if (estimated in MIN_PLAUSIBLE_CAPACITY_MAH..MAX_PLAUSIBLE_CAPACITY_MAH) {
            estimated
        } else null
    }

    fun computeHealthSummary(
        designCapacityMah: Int,
        sessions: List<BatterySessionRecord>,
        latestHardwareCounterUah: Long,
        latestLevelPct: Int,
        dualCellMultiplier: Int
    ): HealthSummary {
        val safeDesign = designCapacityMah.coerceAtLeast(500)
        val qualifying = sessions.filter {
            it.type == SessionType.CHARGE &&
                it.deltaPercent >= MIN_HEALTH_DELTA_PCT &&
                it.estimatedCapacityMah != null &&
                it.estimatedCapacityMah in MIN_PLAUSIBLE_CAPACITY_MAH..MAX_PLAUSIBLE_CAPACITY_MAH
        }

        // Weight each session by deltaPercent so longer charge spans carry higher accuracy.
        val weightedEstimate = if (qualifying.isNotEmpty()) {
            var weightedSum = 0.0
            var totalWeight = 0.0
            for (record in qualifying) {
                val cap = record.estimatedCapacityMah ?: continue
                val w = record.deltaPercent.toDouble()
                weightedSum += cap * w
                totalWeight += w
            }
            if (totalWeight > 0.0) weightedSum / totalWeight else null
        } else null

        val hwCounterEstimate = estimateCapacityFromHardwareCounter(
            chargeCounterUah = latestHardwareCounterUah,
            levelPct = latestLevelPct,
            dualCellMultiplier = dualCellMultiplier
        )

        val totalChargedPct = sessions
            .filter { it.type == SessionType.CHARGE }
            .sumOf { it.deltaPercent }
        val totalCycles = totalChargedPct / 100.0

        val effectiveEstimate = weightedEstimate
        val healthPct = effectiveEstimate?.let { ((it / safeDesign) * 100.0).coerceIn(10.0, 120.0) }
        val wearPct = healthPct?.let { (100.0 - it).coerceAtLeast(0.0) }

        return HealthSummary(
            designCapacityMah = safeDesign,
            estimatedCapacityMah = effectiveEstimate,
            healthPercent = healthPct,
            wearPercent = wearPct,
            totalCyclesEstimated = totalCycles,
            qualifyingSessionCount = qualifying.size,
            hardwareCounterEstimatedMah = hwCounterEstimate
        )
    }

    /**
     * Estimates charging duration in minutes from currentPct to targetPct.
     * Applies a mild CV taper factor above 80% for realistic 100% estimates.
     */
    fun estimateChargeMinutes(
        currentPct: Int,
        targetPct: Int,
        chargeCurrentMa: Double,
        capacityMah: Int
    ): Long? {
        if (currentPct >= targetPct || chargeCurrentMa < 30.0 || capacityMah <= 0) return null
        val normalSpan = (targetPct.coerceAtMost(80) - currentPct).coerceAtLeast(0)
        val cvSpan = (targetPct - currentPct.coerceAtLeast(80)).coerceAtLeast(0)
        val effectivePct = normalSpan + (cvSpan * 1.25)
        val neededMah = capacityMah * (effectivePct / 100.0)
        val hours = neededMah / chargeCurrentMa
        return (hours * 60.0).roundToLong().coerceAtLeast(1L)
    }

    fun estimateDischargeMinutes(
        currentPct: Int,
        drainPctPerHour: Double
    ): Long? {
        if (currentPct <= 0 || drainPctPerHour <= 0.05) return null
        val hours = currentPct / drainPctPerHour
        return (hours * 60.0).roundToLong().coerceAtLeast(1L)
    }

    fun computeDrainPctPerHour(
        mahUsed: Double,
        durationMs: Long,
        capacityMah: Int
    ): Double? {
        if (durationMs < 5_000L || capacityMah <= 0 || mahUsed <= 0.0) return null
        val pctUsed = (mahUsed / capacityMah) * 100.0
        val hours = durationMs / 3_600_000.0
        return if (hours > 0.0) pctUsed / hours else null
    }

    fun classifyChargeSpeedLabel(currentMa: Double, powerWatts: Double): String {
        if (currentMa <= 0.0) return "Không sạc"
        val absW = abs(powerWatts)
        return when {
            currentMa < 100.0 -> "Sạc nhỏ giọt"
            absW >= 25.0 || currentMa >= 4500.0 -> "Sạc siêu nhanh"
            absW >= 12.0 || currentMa >= 2000.0 -> "Sạc nhanh"
            absW >= 5.0 || currentMa >= 800.0 -> "Sạc tiêu chuẩn"
            else -> "Sạc chậm"
        }
    }
}
