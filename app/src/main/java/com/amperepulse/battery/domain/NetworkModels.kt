package com.amperepulse.battery.domain

enum class NetworkConnectionType(val labelVi: String) {
    WIFI("WiFi"),
    MOBILE("Di động"),
    ETHERNET("Ethernet"),
    NONE("Không có mạng")
}

enum class NetworkSpeedUnit(val labelVi: String) {
    BYTES_PER_SEC("B/s • KB/s • MB/s"),
    BITS_PER_SEC("bps • Kbps • Mbps")
}

data class RawNetworkSnapshot(
    val wallTimeMs: Long,
    val elapsedRealtimeMs: Long,
    val totalRxBytes: Long,
    val totalTxBytes: Long,
    val mobileRxBytes: Long,
    val mobileTxBytes: Long,
    val connectionType: NetworkConnectionType,
    val networkLabel: String
)

data class NetworkSpeedSample(
    val wallTimeMs: Long,
    val elapsedRealtimeMs: Long,
    val connectionType: NetworkConnectionType,
    val networkLabel: String,
    val downloadBytesPerSec: Double,
    val uploadBytesPerSec: Double
) {
    val totalBytesPerSec: Double
        get() = downloadBytesPerSec + uploadBytesPerSec
}

data class NetworkChartPoint(
    val timestampMs: Long,
    val downloadBytesPerSec: Double,
    val uploadBytesPerSec: Double
)

data class DailyNetworkUsage(
    val dateKey: String,
    val dayStartMs: Long,
    val mobileBytes: Long,
    val wifiBytes: Long
) {
    val totalBytes: Long
        get() = (mobileBytes + wifiBytes).coerceAtLeast(0L)
}

data class MonthlyNetworkSummary(
    val monthLabel: String = "Tháng này",
    val mobileBytes: Long = 0L,
    val wifiBytes: Long = 0L
) {
    val totalBytes: Long
        get() = (mobileBytes + wifiBytes).coerceAtLeast(0L)
}

data class NetworkUiState(
    val latestSample: NetworkSpeedSample? = null,
    val chartHistory: List<NetworkChartPoint> = emptyList(),
    val todayUsage: DailyNetworkUsage? = null,
    val dailyHistory: List<DailyNetworkUsage> = emptyList(),
    val thisMonthSummary: MonthlyNetworkSummary = MonthlyNetworkSummary(),
    val hasUsageAccessPermission: Boolean = false
)
