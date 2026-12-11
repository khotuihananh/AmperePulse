package com.amperepulse.battery.data

import android.content.Context
import com.amperepulse.battery.domain.DailyNetworkUsage
import java.io.File

object NetworkUsageCodec {

    private const val HEADER_V1 = "AMPEREPULSE_NET_V1"

    fun encode(records: List<DailyNetworkUsage>): String {
        val sb = StringBuilder()
        sb.appendLine(HEADER_V1)
        for (r in records) {
            sb.append(r.dateKey.replace("|", "_")).append('|')
            sb.append(r.dayStartMs).append('|')
            sb.append(r.mobileBytes.coerceAtLeast(0L)).append('|')
            sb.append(r.wifiBytes.coerceAtLeast(0L)).append('\n')
        }
        return sb.toString()
    }

    fun decode(raw: String): List<DailyNetworkUsage> {
        if (raw.isBlank()) return emptyList()
        val lines = raw.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        if (lines.isEmpty() || lines.first() != HEADER_V1) return emptyList()

        val result = ArrayList<DailyNetworkUsage>(lines.size - 1)
        for (i in 1 until lines.size) {
            val parts = lines[i].split('|')
            if (parts.size < 4) continue
            runCatching {
                DailyNetworkUsage(
                    dateKey = parts[0],
                    dayStartMs = parts[1].toLong(),
                    mobileBytes = parts[2].toLong().coerceAtLeast(0L),
                    wifiBytes = parts[3].toLong().coerceAtLeast(0L)
                )
            }.getOrNull()?.let { result.add(it) }
        }
        return result
    }
}

class NetworkStorage(context: Context) {

    private val dataFile = File(context.filesDir, "network_daily_v1.dat")
    private val tempFile = File(context.filesDir, "network_daily_v1.tmp")

    fun loadDailyUsage(): Map<String, DailyNetworkUsage> {
        if (!dataFile.exists()) return emptyMap()
        return runCatching {
            NetworkUsageCodec.decode(dataFile.readText(Charsets.UTF_8))
                .associateBy { it.dateKey }
        }.getOrDefault(emptyMap())
    }

    fun saveDailyUsage(records: Collection<DailyNetworkUsage>) {
        runCatching {
            val trimmed = records
                .sortedByDescending { it.dayStartMs }
                .take(MAX_STORED_DAYS)
            tempFile.writeText(NetworkUsageCodec.encode(trimmed), Charsets.UTF_8)
            if (dataFile.exists()) dataFile.delete()
            tempFile.renameTo(dataFile)
        }
    }

    fun clearDailyUsage() {
        runCatching {
            if (dataFile.exists()) dataFile.delete()
            if (tempFile.exists()) tempFile.delete()
        }
    }

    companion object {
        private const val MAX_STORED_DAYS = 90
    }
}
