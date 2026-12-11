package com.amperepulse.battery

import com.amperepulse.battery.domain.BatteryChargeStatus
import com.amperepulse.battery.domain.BatteryMath
import com.amperepulse.battery.domain.BatterySessionRecord
import com.amperepulse.battery.domain.CalibrationState
import com.amperepulse.battery.domain.PluggedType
import com.amperepulse.battery.domain.PolarityMode
import com.amperepulse.battery.domain.SessionType
import com.amperepulse.battery.domain.UnitMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryMathTest {

    @Test
    fun `standard AOSP microampere charging and discharging normalize accurately`() {
        var cal = CalibrationState()
        cal = BatteryMath.updateCalibration(
            current = cal,
            rawCurrentNow = -420_000,
            status = BatteryChargeStatus.DISCHARGING,
            pluggedType = PluggedType.NONE,
            levelPct = 65,
            screenOn = true
        )
        assertEquals(false, cal.detectedInvertedPolarity)
        assertEquals(false, cal.detectedIsMilliAmperes)

        val dischargeMa = BatteryMath.normalizeCurrentMa(
            rawCurrent = -420_000,
            unitMode = UnitMode.AUTO,
            polarityMode = PolarityMode.AUTO,
            calibration = cal,
            status = BatteryChargeStatus.DISCHARGING,
            dualCellMultiplier = 1
        )
        assertEquals(-420.0, dischargeMa, 0.01)

        val chargeMa = BatteryMath.normalizeCurrentMa(
            rawCurrent = 2_650_000,
            unitMode = UnitMode.AUTO,
            polarityMode = PolarityMode.AUTO,
            calibration = cal,
            status = BatteryChargeStatus.CHARGING,
            dualCellMultiplier = 1
        )
        assertEquals(2650.0, chargeMa, 0.01)
    }

    @Test
    fun `inverted OEM kernel polarity is detected and corrected in auto mode`() {
        var cal = CalibrationState()
        // OEM reports positive current when unplugged and discharging
        cal = BatteryMath.updateCalibration(
            current = cal,
            rawCurrentNow = 380_000,
            status = BatteryChargeStatus.DISCHARGING,
            pluggedType = PluggedType.NONE,
            levelPct = 50,
            screenOn = true
        )
        assertEquals(true, cal.detectedInvertedPolarity)

        val dischargeMa = BatteryMath.normalizeCurrentMa(
            rawCurrent = 380_000,
            unitMode = UnitMode.AUTO,
            polarityMode = PolarityMode.AUTO,
            calibration = cal,
            status = BatteryChargeStatus.DISCHARGING,
            dualCellMultiplier = 1
        )
        assertEquals(-380.0, dischargeMa, 0.01)

        // When charging, inverted OEM reports negative raw value -> normalized positive
        val chargeMa = BatteryMath.normalizeCurrentMa(
            rawCurrent = -3_100_000,
            unitMode = UnitMode.AUTO,
            polarityMode = PolarityMode.AUTO,
            calibration = cal,
            status = BatteryChargeStatus.CHARGING,
            dualCellMultiplier = 1
        )
        assertEquals(3100.0, chargeMa, 0.01)
    }

    @Test
    fun `trickle charge in microamperes at 100 percent is not misclassified as milliamperes`() {
        var cal = CalibrationState()
        repeat(6) {
            cal = BatteryMath.updateCalibration(
                current = cal,
                rawCurrentNow = 8_000, // 8 mA trickle in uA
                status = BatteryChargeStatus.FULL,
                pluggedType = PluggedType.AC,
                levelPct = 100,
                screenOn = false
            )
        }
        assertNull(cal.detectedIsMilliAmperes)
        val ma = BatteryMath.normalizeCurrentMa(
            rawCurrent = 8_000,
            unitMode = UnitMode.AUTO,
            polarityMode = PolarityMode.STANDARD_AOSP,
            calibration = cal,
            status = BatteryChargeStatus.FULL,
            dualCellMultiplier = 1
        )
        assertEquals(8.0, ma, 0.01)
    }

    @Test
    fun `milliampere kernel is detected during sustained active screen-on load`() {
        var cal = CalibrationState()
        repeat(5) {
            cal = BatteryMath.updateCalibration(
                current = cal,
                rawCurrentNow = -450,
                status = BatteryChargeStatus.DISCHARGING,
                pluggedType = PluggedType.NONE,
                levelPct = 60,
                screenOn = true
            )
        }
        assertEquals(true, cal.detectedIsMilliAmperes)
        val ma = BatteryMath.normalizeCurrentMa(
            rawCurrent = -450,
            unitMode = UnitMode.AUTO,
            polarityMode = PolarityMode.AUTO,
            calibration = cal,
            status = BatteryChargeStatus.DISCHARGING,
            dualCellMultiplier = 1
        )
        assertEquals(-450.0, ma, 0.01)
    }

    @Test
    fun `dual cell multiplier doubles normalized current`() {
        val ma = BatteryMath.normalizeCurrentMa(
            rawCurrent = 2_400_000,
            unitMode = UnitMode.MICROAMPERES,
            polarityMode = PolarityMode.STANDARD_AOSP,
            calibration = CalibrationState(),
            status = BatteryChargeStatus.CHARGING,
            dualCellMultiplier = 2
        )
        assertEquals(4800.0, ma, 0.01)
    }

    @Test
    fun `mah integration and power calculation match physical units`() {
        // 2000 mA for 30 minutes (1,800,000 ms) = 1000 mAh
        val mah = BatteryMath.integrateMah(2000.0, 1_800_000L)
        assertEquals(1000.0, mah, 0.01)

        // 2500 mA at 4400 mV = 11.0 W
        val watts = BatteryMath.computePowerWatts(2500.0, 4400)
        assertEquals(11.0, watts, 0.001)
    }

    @Test
    fun `health summary weights sessions by charged delta percent`() {
        val shortSession = BatterySessionRecord(
            id = "s1",
            type = SessionType.CHARGE,
            startTimeMs = 1000L,
            endTimeMs = 200_000L,
            startLevelPct = 60,
            endLevelPct = 80, // delta 20%
            mahAmount = 900.0, // implies 4500 mAh
            screenOnDurationMs = 0L,
            screenOffDurationMs = 199_000L,
            screenOnMah = 0.0,
            screenOffMah = 900.0,
            avgCurrentMa = 1500.0,
            peakCurrentMa = 2000.0,
            peakPowerWatts = 9.0,
            minTempC = 30.0,
            maxTempC = 35.0,
            estimatedCapacityMah = 4500.0
        )
        val longSession = shortSession.copy(
            id = "s2",
            startLevelPct = 10,
            endLevelPct = 90, // delta 80%
            mahAmount = 3760.0, // implies 4700 mAh
            estimatedCapacityMah = 4700.0
        )

        val summary = BatteryMath.computeHealthSummary(
            designCapacityMah = 5000,
            sessions = listOf(shortSession, longSession),
            latestHardwareCounterUah = 2_350_000L,
            latestLevelPct = 50,
            dualCellMultiplier = 1
        )

        // Weighted avg = (4500*20 + 4700*80) / 100 = 4660 mAh -> 93.2% health
        assertNotNull(summary.estimatedCapacityMah)
        assertEquals(4660.0, summary.estimatedCapacityMah!!, 0.1)
        assertEquals(93.2, summary.healthPercent!!, 0.1)
        assertEquals(6.8, summary.wearPercent!!, 0.1)
        assertEquals(1.0, summary.totalCyclesEstimated, 0.01)
        assertEquals(2, summary.qualifyingSessionCount)
        assertEquals(4700.0, summary.hardwareCounterEstimatedMah!!, 0.1)
    }

    @Test
    fun `charge and discharge ETA calculations behave sensibly`() {
        val eta80 = BatteryMath.estimateChargeMinutes(
            currentPct = 30,
            targetPct = 80,
            chargeCurrentMa = 2500.0,
            capacityMah = 5000
        )
        // 50% of 5000 = 2500 mAh at 2500 mA = 60 min
        assertEquals(60L, eta80)

        val drainEta = BatteryMath.estimateDischargeMinutes(
            currentPct = 50,
            drainPctPerHour = 10.0
        )
        assertEquals(300L, drainEta)
    }
}
