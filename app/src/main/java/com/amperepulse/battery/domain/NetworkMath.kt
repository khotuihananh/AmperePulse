package com.amperepulse.battery.domain

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object NetworkMath {

    data class SpeedDeltaResult(
        val downloadBytesPerSec: Double,
        val uploadBytesPerSec: Double,
        val mobileDeltaBytes: Long,
        val wifiDeltaBytes: Long
    )

    /**
     * Computes instantaneous download/upload speeds (bytes/sec) and daily byte increments
     * between two consecutive TrafficStats snapshots.
     */
    fun computeDelta(
        previous: RawNetworkSnapshot?,
        current: RawNetworkSnapshot
    ): SpeedDeltaResult {
        if (previous == null) {
            return SpeedDeltaResult(0.0, 0.0, 0L, 0L)
        }
        val dtMs = current.elapsedRealtimeMs - previous.elapsedRealtimeMs
        if (dtMs <= 0L) {
            return SpeedDeltaResult(0.0, 0.0, 0L, 0L)
        }

        val prevTotalRx = previous.totalRxBytes.coerceAtLeast(0L)
        val prevTotalTx = previous.totalTxBytes.coerceAtLeast(0L)
        val curTotalRx = current.totalRxBytes.coerceAtLeast(0L)
        val curTotalTx = current.totalTxBytes.coerceAtLeast(0L)

        val prevMobRx = previous.mobileRxBytes.coerceAtLeast(0L)
        val prevMobTx = previous.mobileTxBytes.coerceAtLeast(0L)
        val curMobRx = current.mobileRxBytes.coerceAtLeast(0L)
        val curMobTx = current.mobileTxBytes.coerceAtLeast(0L)

        // Guard against counter resets or TrafficStats.UNSUPPORTED (-1)
        val dTotalRx = if (current.totalRxBytes >= 0L && previous.totalRxBytes >= 0L && curTotalRx >= prevTotalRx) {
            curTotalRx - prevTotalRx
        } else 0L

        val dTotalTx = if (current.totalTxBytes >= 0L && previous.totalTxBytes >= 0L && curTotalTx >= prevTotalTx) {
            curTotalTx - prevTotalTx
        } else 0L

        val dMobRx = if (current.mobileRxBytes >= 0L && previous.mobileRxBytes >= 0L && curMobRx >= prevMobRx) {
            curMobRx - prevMobRx
        } else 0L

        val dMobTx = if (current.mobileTxBytes >= 0L && previous.mobileTxBytes >= 0L && curMobTx >= prevMobTx) {
            curMobTx - prevMobTx
        } else 0L

        val seconds = dtMs / 1000.0
        val downloadBps = dTotalRx / seconds
        val uploadBps = dTotalTx / seconds

        val mobileDelta = dMobRx + dMobTx
        val totalDelta = dTotalRx + dTotalTx

        val wifiDelta = when (current.connectionType) {
            NetworkConnectionType.WIFI, NetworkConnectionType.ETHERNET -> {
                (totalDelta - mobileDelta).coerceAtLeast(0L)
            }
            NetworkConnectionType.MOBILE, NetworkConnectionType.NONE -> 0L
        }

        return SpeedDeltaResult(
            downloadBytesPerSec = downloadBps,
            uploadBytesPerSec = uploadBps,
            mobileDeltaBytes = mobileDelta,
            wifiDeltaBytes = wifiDelta
        )
    }

    /**
     * Splits speed into a short value + unit pair suitable for status bar bitmap icons
     * and compact readouts (matching "0 / KB/s", "128 / KB/s", "2.4 / MB/s").
     */
    fun formatSpeedCompactParts(
        bytesPerSec: Double,
        unit: NetworkSpeedUnit = NetworkSpeedUnit.BYTES_PER_SEC
    ): Pair<String, String> {
        val safeBps = bytesPerSec.coerceAtLeast(0.0)
        return when (unit) {
            NetworkSpeedUnit.BYTES_PER_SEC -> {
                when {
                    safeBps < 1024.0 -> {
                        val b = safeBps.toInt()
                        if (b == 0) "0" to "KB/s" else "$b" to "B/s"
                    }
                    safeBps < 1024.0 * 1024.0 -> {
                        val kb = (safeBps / 1024.0).toInt()
                        "$kb" to "KB/s"
                    }
                    else -> {
                        val mb = safeBps / (1024.0 * 1024.0)
                        val text = if (mb >= 100.0) {
                            "${mb.toInt()}"
                        } else if (mb >= 10.0) {
                            String.format(Locale.US, "%.1f", mb)
                        } else {
                            String.format(Locale.US, "%.1f", mb)
                        }
                        text to "MB/s"
                    }
                }
            }
            NetworkSpeedUnit.BITS_PER_SEC -> {
                val bitsPerSec = safeBps * 8.0
                when {
                    bitsPerSec < 1000.0 -> {
                        val bps = bitsPerSec.toInt()
                        if (bps == 0) "0" to "Kbps" else "$bps" to "bps"
                    }
                    bitsPerSec < 1_000_000.0 -> {
                        val kbps = (bitsPerSec / 1000.0).toInt()
                        "$kbps" to "Kbps"
                    }
                    else -> {
                        val mbps = bitsPerSec / 1_000_000.0
                        val text = if (mbps >= 100.0) {
                            "${mbps.toInt()}"
                        } else {
                            String.format(Locale.US, "%.1f", mbps)
                        }
                        text to "Mbps"
                    }
                }
            }
        }
    }

    fun formatSpeed(
        bytesPerSec: Double,
        unit: NetworkSpeedUnit = NetworkSpeedUnit.BYTES_PER_SEC
    ): String {
        val (value, suffix) = formatSpeedCompactParts(bytesPerSec, unit)
        return "$value $suffix"
    }

    /**
     * Formats byte volume like "0 MB", "331 MB", "1,27 GB", "3 GB" (matching Internet Speed Meter style).
     */
    fun formatDataBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        if (safe == 0L) return "0 MB"
        val kb = safe / 1024.0
        val mb = safe / (1024.0 * 1024.0)
        val gb = safe / (1024.0 * 1024.0 * 1024.0)
        val symbols = DecimalFormatSymbols(Locale.forLanguageTag("vi-VN"))
        val df1or2 = DecimalFormat("#.##", symbols)
        val df1 = DecimalFormat("#.#", symbols)
        return when {
            gb >= 1.0 -> "${df1or2.format(gb)} GB"
            mb >= 1.0 -> "${df1.format(mb)} MB"
            kb >= 1.0 -> "${kb.toLong()} KB"
            else -> "$safe B"
        }
    }

    fun dateKeyFor(wallTimeMs: Long): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return fmt.format(Date(wallTimeMs))
    }

    fun dayStartMsFor(wallTimeMs: Long): Long {
        val cal = Calendar.getInstance()
        cal.timeInMillis = wallTimeMs
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    fun formatDayLabel(dayStartMs: Long, todayStartMs: Long): String {
        if (dayStartMs == todayStartMs) return "Hôm nay"
        val cal = Calendar.getInstance()
        cal.timeInMillis = dayStartMs
        val day = cal.get(Calendar.DAY_OF_MONTH)
        val month = cal.get(Calendar.MONTH) + 1
        val year = cal.get(Calendar.YEAR)
        return "$day Th$month, $year"
    }

    fun computeThisMonthSummary(
        records: List<DailyNetworkUsage>,
        nowWallTimeMs: Long
    ): MonthlyNetworkSummary {
        val cal = Calendar.getInstance()
        cal.timeInMillis = nowWallTimeMs
        val curYear = cal.get(Calendar.YEAR)
        val curMonth = cal.get(Calendar.MONTH)

        var mobileSum = 0L
        var wifiSum = 0L
        for (rec in records) {
            cal.timeInMillis = rec.dayStartMs
            if (cal.get(Calendar.YEAR) == curYear && cal.get(Calendar.MONTH) == curMonth) {
                mobileSum += rec.mobileBytes.coerceAtLeast(0L)
                wifiSum += rec.wifiBytes.coerceAtLeast(0L)
            }
        }
        return MonthlyNetworkSummary(
            monthLabel = "Tháng này",
            mobileBytes = mobileSum,
            wifiBytes = wifiSum
        )
    }
}
