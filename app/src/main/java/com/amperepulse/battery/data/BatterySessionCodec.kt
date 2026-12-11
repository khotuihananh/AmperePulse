package com.amperepulse.battery.data

import com.amperepulse.battery.domain.BatterySessionRecord
import com.amperepulse.battery.domain.SessionType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object BatterySessionCodec {

    private const val HEADER_V1 = "AMPEREPULSE_SESSIONS_V1"

    fun encodeSessions(records: List<BatterySessionRecord>): String {
        val sb = StringBuilder()
        sb.appendLine(HEADER_V1)
        for (r in records) {
            sb.append(r.id.replace("|", "_")).append('|')
            sb.append(r.type.name).append('|')
            sb.append(r.startTimeMs).append('|')
            sb.append(r.endTimeMs).append('|')
            sb.append(r.startLevelPct).append('|')
            sb.append(r.endLevelPct).append('|')
            sb.append(r.mahAmount).append('|')
            sb.append(r.screenOnDurationMs).append('|')
            sb.append(r.screenOffDurationMs).append('|')
            sb.append(r.screenOnMah).append('|')
            sb.append(r.screenOffMah).append('|')
            sb.append(r.avgCurrentMa).append('|')
            sb.append(r.peakCurrentMa).append('|')
            sb.append(r.peakPowerWatts).append('|')
            sb.append(r.minTempC).append('|')
            sb.append(r.maxTempC).append('|')
            sb.append(r.estimatedCapacityMah?.toString() ?: "")
            sb.append('\n')
        }
        return sb.toString()
    }

    fun decodeSessions(raw: String): List<BatterySessionRecord> {
        if (raw.isBlank()) return emptyList()
        val lines = raw.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        if (lines.isEmpty() || lines.first() != HEADER_V1) return emptyList()

        val result = ArrayList<BatterySessionRecord>(lines.size - 1)
        for (i in 1 until lines.size) {
            val parts = lines[i].split('|')
            if (parts.size < 17) continue
            runCatching {
                BatterySessionRecord(
                    id = parts[0],
                    type = SessionType.valueOf(parts[1]),
                    startTimeMs = parts[2].toLong(),
                    endTimeMs = parts[3].toLong(),
                    startLevelPct = parts[4].toInt(),
                    endLevelPct = parts[5].toInt(),
                    mahAmount = parts[6].toDouble(),
                    screenOnDurationMs = parts[7].toLong(),
                    screenOffDurationMs = parts[8].toLong(),
                    screenOnMah = parts[9].toDouble(),
                    screenOffMah = parts[10].toDouble(),
                    avgCurrentMa = parts[11].toDouble(),
                    peakCurrentMa = parts[12].toDouble(),
                    peakPowerWatts = parts[13].toDouble(),
                    minTempC = parts[14].toDouble(),
                    maxTempC = parts[15].toDouble(),
                    estimatedCapacityMah = parts[16].takeIf { it.isNotEmpty() }?.toDouble()
                )
            }.getOrNull()?.let { result.add(it) }
        }
        return result
    }

    fun exportCsv(records: List<BatterySessionRecord>): String {
        val df = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        val sb = StringBuilder()
        sb.appendLine("id,type,start_time,end_time,start_pct,end_pct,delta_pct,mah,avg_ma,peak_ma,peak_w,min_temp_c,max_temp_c,screen_on_min,screen_off_min,estimated_capacity_mah")
        for (r in records) {
            sb.append(r.id).append(',')
            sb.append(r.type.name).append(',')
            sb.append(df.format(Date(r.startTimeMs))).append(',')
            sb.append(df.format(Date(r.endTimeMs))).append(',')
            sb.append(r.startLevelPct).append(',')
            sb.append(r.endLevelPct).append(',')
            sb.append(r.deltaPercent).append(',')
            sb.append(String.format(Locale.US, "%.2f", r.mahAmount)).append(',')
            sb.append(String.format(Locale.US, "%.1f", r.avgCurrentMa)).append(',')
            sb.append(String.format(Locale.US, "%.1f", r.peakCurrentMa)).append(',')
            sb.append(String.format(Locale.US, "%.2f", r.peakPowerWatts)).append(',')
            sb.append(String.format(Locale.US, "%.1f", r.minTempC)).append(',')
            sb.append(String.format(Locale.US, "%.1f", r.maxTempC)).append(',')
            sb.append(String.format(Locale.US, "%.1f", r.screenOnDurationMs / 60_000.0)).append(',')
            sb.append(String.format(Locale.US, "%.1f", r.screenOffDurationMs / 60_000.0)).append(',')
            sb.append(r.estimatedCapacityMah?.let { String.format(Locale.US, "%.0f", it) } ?: "")
            sb.append('\n')
        }
        return sb.toString()
    }
}
