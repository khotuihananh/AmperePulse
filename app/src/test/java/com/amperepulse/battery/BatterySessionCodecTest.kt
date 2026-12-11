package com.amperepulse.battery

import com.amperepulse.battery.data.BatterySessionCodec
import com.amperepulse.battery.domain.BatterySessionRecord
import com.amperepulse.battery.domain.SessionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BatterySessionCodecTest {

    @Test
    fun `session codec round-trips charge and discharge records faithfully`() {
        val records = listOf(
            BatterySessionRecord(
                id = "c1",
                type = SessionType.CHARGE,
                startTimeMs = 1_700_000_000_000L,
                endTimeMs = 1_700_003_600_000L,
                startLevelPct = 18,
                endLevelPct = 82,
                mahAmount = 3050.5,
                screenOnDurationMs = 300_000L,
                screenOffDurationMs = 3_300_000L,
                screenOnMah = 250.0,
                screenOffMah = 2800.5,
                avgCurrentMa = 2850.0,
                peakCurrentMa = 4500.0,
                peakPowerWatts = 20.25,
                minTempC = 29.4,
                maxTempC = 38.7,
                estimatedCapacityMah = 4766.4
            ),
            BatterySessionRecord(
                id = "d1",
                type = SessionType.DISCHARGE,
                startTimeMs = 1_700_004_000_000L,
                endTimeMs = 1_700_014_800_000L,
                startLevelPct = 82,
                endLevelPct = 55,
                mahAmount = 1280.0,
                screenOnDurationMs = 5_400_000L,
                screenOffDurationMs = 5_400_000L,
                screenOnMah = 1100.0,
                screenOffMah = 180.0,
                avgCurrentMa = 426.7,
                peakCurrentMa = 1250.0,
                peakPowerWatts = 4.9,
                minTempC = 27.1,
                maxTempC = 34.2,
                estimatedCapacityMah = null
            )
        )

        val encoded = BatterySessionCodec.encodeSessions(records)
        val decoded = BatterySessionCodec.decodeSessions(encoded)

        assertEquals(records, decoded)

        val csv = BatterySessionCodec.exportCsv(records)
        assertTrue(csv.startsWith("id,type,start_time,end_time"))
        assertTrue(csv.contains("c1,CHARGE"))
        assertTrue(csv.contains("d1,DISCHARGE"))
    }
}
