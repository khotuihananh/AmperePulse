package com.amperepulse.battery.domain

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object NetworkMath {

    private const val MAX_PLAUSIBLE_TOTAL_BYTES_PER_SEC = 350_000_000.0 // 350 MB/s (~2.8 Gbps)
    private const val MAX_PLAUSIBLE_MOBILE_BYTES_PER_SEC = 150_000_000.0 // 150 MB/s (~1.2 Gbps)
    private const val ZERO_WAKE_JUMP_THRESHOLD_BYTES = 25_000_000L // 25 MB instant jump from literal 0
    private const val BOOT_WAKE_JUMP_THRESHOLD_BYTES = 5_000_000L
    private const val BOOT_WAKE_WINDOW_MS = 15_000L
    private const val MOBILE_TOTAL_SLACK_BYTES = 262_144L
    private const val LOWER_COUNTER_RESET_STREAK = 5

    data class SpeedDeltaResult(
        val downloadBytesPerSec: Double,
        val uploadBytesPerSec: Double,
        val mobileDeltaBytes: Long,
        val wifiDeltaBytes: Long
    )

    data class SanitizedCounterState(
        val snapshot: RawNetworkSnapshot? = null,
        val totalRxLowerStreak: Int = 0,
        val totalTxLowerStreak: Int = 0,
        val mobileRxLowerStreak: Int = 0,
        val mobileTxLowerStreak: Int = 0
    )

    /**
     * Stateful step function for TrafficStats polling: preserves high-water baselines across
     * transient 0 / -1 / lower-value glitches when switching Wi-Fi <-> Mobile, and computes
     * sanitized deltas via [computeDelta].
     */
    fun stepCounter(
        state: SanitizedCounterState,
        current: RawNetworkSnapshot
    ): Pair<SanitizedCounterState, SpeedDeltaResult> {
        val prev = state.snapshot ?: return SanitizedCounterState(snapshot = current) to
            SpeedDeltaResult(0.0, 0.0, 0L, 0L)

        val delta = computeDelta(prev, current)

        val (nextTotalRx, nextTotalRxStreak) = stabilizeChannel(
            prev.totalRxBytes, current.totalRxBytes, state.totalRxLowerStreak
        )
        val (nextTotalTx, nextTotalTxStreak) = stabilizeChannel(
            prev.totalTxBytes, current.totalTxBytes, state.totalTxLowerStreak
        )
        val (nextMobRx, nextMobRxStreak) = stabilizeChannel(
            prev.mobileRxBytes, current.mobileRxBytes, state.mobileRxLowerStreak
        )
        val (nextMobTx, nextMobTxStreak) = stabilizeChannel(
            prev.mobileTxBytes, current.mobileTxBytes, state.mobileTxLowerStreak
        )

        val nextSnapshot = current.copy(
            totalRxBytes = nextTotalRx,
            totalTxBytes = nextTotalTx,
            mobileRxBytes = nextMobRx,
            mobileTxBytes = nextMobTx
        )
        val nextState = SanitizedCounterState(
            snapshot = nextSnapshot,
            totalRxLowerStreak = nextTotalRxStreak,
            totalTxLowerStreak = nextTotalTxStreak,
            mobileRxLowerStreak = nextMobRxStreak,
            mobileTxLowerStreak = nextMobTxStreak
        )
        return nextState to delta
    }

    private fun stabilizeChannel(prevRaw: Long, curRaw: Long, lowerStreak: Int): Pair<Long, Int> {
        if (curRaw < 0L) {
            return (if (prevRaw >= 0L) prevRaw else curRaw) to 0
        }
        if (prevRaw < 0L) {
            return curRaw to 0
        }
        if (curRaw == 0L && prevRaw > 0L) {
            // Never let a transient 0 reading wipe a multi-GB cumulative counter baseline.
            return prevRaw to 0
        }
        if (curRaw < prevRaw) {
            val streak = lowerStreak + 1
            return if (streak >= LOWER_COUNTER_RESET_STREAK) {
                curRaw to 0
            } else {
                prevRaw to streak
            }
        }
        return curRaw to 0
    }

    /**
     * Computes instantaneous download/upload speeds (bytes/sec) and daily byte increments
     * between two consecutive TrafficStats snapshots, guarding against interface resets,
     * zero-drop bounces (0 -> cumulative boot counter), and impossible per-tick jumps.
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
        val seconds = dtMs / 1000.0

        val dTotalRx = safeChannelDelta(
            prevRaw = previous.totalRxBytes,
            curRaw = current.totalRxBytes,
            dtMs = dtMs,
            seconds = seconds,
            maxBytesPerSec = MAX_PLAUSIBLE_TOTAL_BYTES_PER_SEC
        )
        val dTotalTx = safeChannelDelta(
            prevRaw = previous.totalTxBytes,
            curRaw = current.totalTxBytes,
            dtMs = dtMs,
            seconds = seconds,
            maxBytesPerSec = MAX_PLAUSIBLE_TOTAL_BYTES_PER_SEC
        )

        var dMobRx = safeChannelDelta(
            prevRaw = previous.mobileRxBytes,
            curRaw = current.mobileRxBytes,
            dtMs = dtMs,
            seconds = seconds,
            maxBytesPerSec = MAX_PLAUSIBLE_MOBILE_BYTES_PER_SEC
        )
        var dMobTx = safeChannelDelta(
            prevRaw = previous.mobileTxBytes,
            curRaw = current.mobileTxBytes,
            dtMs = dtMs,
            seconds = seconds,
            maxBytesPerSec = MAX_PLAUSIBLE_MOBILE_BYTES_PER_SEC
        )

        // Mobile traffic is a subset of total traffic; reject bogus mobile counter jumps when total did not move.
        val totalValid = current.totalRxBytes >= 0L && previous.totalRxBytes >= 0L &&
            current.totalTxBytes >= 0L && previous.totalTxBytes >= 0L
        if (totalValid) {
            if (dMobRx > dTotalRx + MOBILE_TOTAL_SLACK_BYTES) {
                dMobRx = 0L
            }
            if (dMobTx > dTotalTx + MOBILE_TOTAL_SLACK_BYTES) {
                dMobTx = 0L
            }
        }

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

    private fun safeChannelDelta(
        prevRaw: Long,
        curRaw: Long,
        dtMs: Long,
        seconds: Double,
        maxBytesPerSec: Double
    ): Long {
        if (curRaw < 0L || prevRaw < 0L || curRaw < prevRaw) return 0L
        val delta = curRaw - prevRaw
        if (delta == 0L) return 0L
        // Guard against interface waking up from 0 with an existing cumulative boot total (e.g. 48 GB).
        if (prevRaw == 0L && (delta > ZERO_WAKE_JUMP_THRESHOLD_BYTES ||
                (dtMs <= BOOT_WAKE_WINDOW_MS && delta > BOOT_WAKE_JUMP_THRESHOLD_BYTES))
        ) {
            return 0L
        }
        // Guard against impossible speeds caused by kernel counter bounce/wrap.
        if (delta / seconds > maxBytesPerSec) {
            return 0L
        }
        return delta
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
