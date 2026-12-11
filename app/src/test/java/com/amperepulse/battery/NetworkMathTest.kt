package com.amperepulse.battery

import com.amperepulse.battery.data.NetworkUsageCodec
import com.amperepulse.battery.domain.DailyNetworkUsage
import com.amperepulse.battery.domain.NetworkConnectionType
import com.amperepulse.battery.domain.NetworkMath
import com.amperepulse.battery.domain.NetworkSpeedUnit
import com.amperepulse.battery.domain.RawNetworkSnapshot
import com.amperepulse.battery.service.StatusBarIconRenderer
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

class NetworkMathTest {

    @Test
    fun `computeDelta calculates wifi download upload speeds and attribution`() {
        val t1 = RawNetworkSnapshot(
            wallTimeMs = 1_700_000_000_000L,
            elapsedRealtimeMs = 10_000L,
            totalRxBytes = 1_000_000L,
            totalTxBytes = 200_000L,
            mobileRxBytes = 500_000L,
            mobileTxBytes = 100_000L,
            connectionType = NetworkConnectionType.WIFI,
            networkLabel = "WiFi"
        )
        val t2 = RawNetworkSnapshot(
            wallTimeMs = 1_700_000_002_000L,
            elapsedRealtimeMs = 12_000L,
            totalRxBytes = 3_048_000L, // +2,048,000 B in 2s = 1,024,000 B/s
            totalTxBytes = 404_800L,   // +204,800 B in 2s = 102,400 B/s
            mobileRxBytes = 500_000L,
            mobileTxBytes = 100_000L,
            connectionType = NetworkConnectionType.WIFI,
            networkLabel = "WiFi"
        )

        val delta = NetworkMath.computeDelta(t1, t2)
        assertEquals(1_024_000.0, delta.downloadBytesPerSec, 0.1)
        assertEquals(102_400.0, delta.uploadBytesPerSec, 0.1)
        assertEquals(0L, delta.mobileDeltaBytes)
        assertEquals(2_252_800L, delta.wifiDeltaBytes)
    }

    @Test
    fun `computeDelta attributes mobile traffic only when on mobile`() {
        val t1 = RawNetworkSnapshot(
            wallTimeMs = 1_700_000_000_000L,
            elapsedRealtimeMs = 1_000L,
            totalRxBytes = 100_000L,
            totalTxBytes = 50_000L,
            mobileRxBytes = 100_000L,
            mobileTxBytes = 50_000L,
            connectionType = NetworkConnectionType.MOBILE,
            networkLabel = "Di động"
        )
        val t2 = RawNetworkSnapshot(
            wallTimeMs = 1_700_000_001_000L,
            elapsedRealtimeMs = 2_000L,
            totalRxBytes = 612_000L,
            totalTxBytes = 100_000L,
            mobileRxBytes = 356_000L,
            mobileTxBytes = 100_000L,
            connectionType = NetworkConnectionType.MOBILE,
            networkLabel = "Di động"
        )

        val delta = NetworkMath.computeDelta(t1, t2)
        assertEquals(306_000L, delta.mobileDeltaBytes)
        assertEquals(0L, delta.wifiDeltaBytes)
    }

    @Test
    fun `formatSpeedCompactParts formats bytes and bits cleanly`() {
        assertEquals("0" to "KB/s", NetworkMath.formatSpeedCompactParts(0.0, NetworkSpeedUnit.BYTES_PER_SEC))
        assertEquals("500" to "B/s", NetworkMath.formatSpeedCompactParts(500.0, NetworkSpeedUnit.BYTES_PER_SEC))
        assertEquals("125" to "KB/s", NetworkMath.formatSpeedCompactParts(125.0 * 1024.0, NetworkSpeedUnit.BYTES_PER_SEC))
        assertEquals("2.5" to "MB/s", NetworkMath.formatSpeedCompactParts(2.5 * 1024.0 * 1024.0, NetworkSpeedUnit.BYTES_PER_SEC))
        assertEquals("8.0" to "Mbps", NetworkMath.formatSpeedCompactParts(1_000_000.0, NetworkSpeedUnit.BITS_PER_SEC))
    }

    @Test
    fun `formatDataBytes formats MB and GB accurately`() {
        assertEquals("0 MB", NetworkMath.formatDataBytes(0L))
        assertEquals("331 MB", NetworkMath.formatDataBytes(331L * 1024L * 1024L))
        assertEquals("448,1 MB", NetworkMath.formatDataBytes((448.1 * 1024.0 * 1024.0).toLong()))
        assertEquals("3 GB", NetworkMath.formatDataBytes(3L * 1024L * 1024L * 1024L))
    }

    @Test
    fun `computeThisMonthSummary sums only current calendar month`() {
        val cal = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 10, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val dec10 = NetworkMath.dayStartMsFor(cal.timeInMillis)
        val dec1 = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 1, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val nov30 = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 30, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val records = listOf(
            DailyNetworkUsage("2026-12-10", dec10, 100_000_000L, 50_000_000L),
            DailyNetworkUsage("2026-12-01", dec1, 200_000_000L, 150_000_000L),
            DailyNetworkUsage("2026-11-30", nov30, 999_000_000L, 999_000_000L)
        )

        val summary = NetworkMath.computeThisMonthSummary(records, cal.timeInMillis)
        assertEquals(300_000_000L, summary.mobileBytes)
        assertEquals(200_000_000L, summary.wifiBytes)
        assertEquals(500_000_000L, summary.totalBytes)
    }

    @Test
    fun `network usage codec round-trips records faithfully`() {
        val records = listOf(
            DailyNetworkUsage("2026-12-10", 1_796_860_800_000L, 347_078_656L, 0L),
            DailyNetworkUsage("2026-12-09", 1_796_774_400_000L, 3_221_225_472L, 822_083_584L)
        )
        val encoded = NetworkUsageCodec.encode(records)
        val decoded = NetworkUsageCodec.decode(encoded)
        assertEquals(records, decoded)
    }

    @Test
    fun `charging icon formats milliamperes to compact amperes`() {
        assertEquals("2.7" to "A", StatusBarIconRenderer.formatChargingAmpsParts(2700.0))
        assertEquals("0.7" to "A", StatusBarIconRenderer.formatChargingAmpsParts(735.0))
        assertEquals("0.0" to "A", StatusBarIconRenderer.formatChargingAmpsParts(20.0))
        assertEquals("-0.4" to "A", StatusBarIconRenderer.formatChargingAmpsParts(-360.0))
        assertEquals("12.5" to "A", StatusBarIconRenderer.formatChargingAmpsParts(12_500.0))
    }

    @Test
    fun `combined status icon formats compact speed and amperes lines`() {
        assertEquals("0KB", StatusBarIconRenderer.formatCompactSpeedLine(0.0, NetworkSpeedUnit.BYTES_PER_SEC))
        assertEquals("512B", StatusBarIconRenderer.formatCompactSpeedLine(512.0, NetworkSpeedUnit.BYTES_PER_SEC))
        assertEquals("128KB", StatusBarIconRenderer.formatCompactSpeedLine(128.0 * 1024.0, NetworkSpeedUnit.BYTES_PER_SEC))
        assertEquals("5.0MB", StatusBarIconRenderer.formatCompactSpeedLine(5.0 * 1024.0 * 1024.0, NetworkSpeedUnit.BYTES_PER_SEC))
        assertEquals("12MB", StatusBarIconRenderer.formatCompactSpeedLine(12.4 * 1024.0 * 1024.0, NetworkSpeedUnit.BYTES_PER_SEC))
        assertEquals("2.5A", StatusBarIconRenderer.formatCompactAmpsLine(2500.0))
        assertEquals("2.5", StatusBarIconRenderer.formatChargingAmpsNumber(2500.0))
        assertEquals("0.7", StatusBarIconRenderer.formatChargingAmpsNumber(735.0))
    }

    @Test
    fun `stepCounter ignores transient zero drop and boot-counter bounce`() {
        val bootCounter = 48_290_000_000L
        var state = NetworkMath.SanitizedCounterState()

        // T=1s: healthy baseline at 48.29 GB cumulative since boot
        val s1 = RawNetworkSnapshot(
            wallTimeMs = 1_700_000_001_000L,
            elapsedRealtimeMs = 10_000L,
            totalRxBytes = bootCounter + 1_000_000L,
            totalTxBytes = 200_000L,
            mobileRxBytes = bootCounter,
            mobileTxBytes = 100_000L,
            connectionType = NetworkConnectionType.MOBILE,
            networkLabel = "Di động"
        )
        val r1 = NetworkMath.stepCounter(state, s1)
        state = r1.first
        assertEquals(0L, r1.second.mobileDeltaBytes)

        // T=2s: transient drop to 0 while switching Wi-Fi <-> Mobile
        val s2 = s1.copy(
            wallTimeMs = 1_700_000_002_000L,
            elapsedRealtimeMs = 11_000L,
            mobileRxBytes = 0L,
            mobileTxBytes = 0L,
            connectionType = NetworkConnectionType.WIFI,
            networkLabel = "WiFi"
        )
        val r2 = NetworkMath.stepCounter(state, s2)
        state = r2.first
        assertEquals(0L, r2.second.mobileDeltaBytes)

        // T=3s: mobile interface restores 48.29 GB + 50 KB real usage -> only 50 KB counted!
        val s3 = s1.copy(
            wallTimeMs = 1_700_000_003_000L,
            elapsedRealtimeMs = 12_000L,
            totalRxBytes = bootCounter + 1_050_000L,
            mobileRxBytes = bootCounter + 50_000L,
            connectionType = NetworkConnectionType.MOBILE,
            networkLabel = "Di động"
        )
        val r3 = NetworkMath.stepCounter(state, s3)
        assertEquals(50_000L, r3.second.mobileDeltaBytes)
    }

    @Test
    fun `computeDelta rejects sudden jump from zero to multi-GB boot counter`() {
        val prev = RawNetworkSnapshot(
            wallTimeMs = 1_700_000_000_000L,
            elapsedRealtimeMs = 1_000L,
            totalRxBytes = 50_000_000_000L,
            totalTxBytes = 1_000_000L,
            mobileRxBytes = 0L,
            mobileTxBytes = 0L,
            connectionType = NetworkConnectionType.WIFI,
            networkLabel = "WiFi"
        )
        val cur = prev.copy(
            wallTimeMs = 1_700_000_060_000L,
            elapsedRealtimeMs = 61_000L,
            totalRxBytes = 50_000_100_000L,
            mobileRxBytes = 48_290_000_000L,
            connectionType = NetworkConnectionType.MOBILE,
            networkLabel = "Di động"
        )
        val delta = NetworkMath.computeDelta(prev, cur)
        assertEquals(0L, delta.mobileDeltaBytes)
    }
}
