package com.amperepulse.battery.data

import android.app.AppOpsManager
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.os.Build
import android.os.Process
import android.os.SystemClock
import com.amperepulse.battery.domain.DailyNetworkUsage
import com.amperepulse.battery.domain.NetworkConnectionType
import com.amperepulse.battery.domain.NetworkMath
import com.amperepulse.battery.domain.RawNetworkSnapshot
import java.util.Calendar

class AndroidNetworkReader(private val context: Context) {

    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val networkStatsManager =
        context.getSystemService(Context.NETWORK_STATS_SERVICE) as? NetworkStatsManager

    fun readSnapshot(): RawNetworkSnapshot {
        val nowWall = System.currentTimeMillis()
        val nowElapsed = SystemClock.elapsedRealtime()
        val (connType, label) = detectConnectionType()

        return RawNetworkSnapshot(
            wallTimeMs = nowWall,
            elapsedRealtimeMs = nowElapsed,
            totalRxBytes = TrafficStats.getTotalRxBytes(),
            totalTxBytes = TrafficStats.getTotalTxBytes(),
            mobileRxBytes = TrafficStats.getMobileRxBytes(),
            mobileTxBytes = TrafficStats.getMobileTxBytes(),
            connectionType = connType,
            networkLabel = label
        )
    }

    fun hasUsageAccessPermission(): Boolean {
        return runCatching {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName
                )
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName
                )
            }
            mode == AppOpsManager.MODE_ALLOWED
        }.getOrDefault(false)
    }

    /**
     * Queries Android NetworkStatsManager for daily Mobile & WiFi bytes across recent days
     * and the entire current calendar month. Returns empty map if Usage Access is not granted.
     */
    fun querySystemDailyUsage(nowWallTimeMs: Long, minDaysBack: Int = 35): Map<String, DailyNetworkUsage> {
        if (!hasUsageAccessPermission() || networkStatsManager == null) return emptyMap()

        val result = LinkedHashMap<String, DailyNetworkUsage>()
        val todayCal = Calendar.getInstance().apply {
            timeInMillis = nowWallTimeMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        val daysInCurrentMonth = todayCal.get(Calendar.DAY_OF_MONTH)
        val totalDays = maxOf(minDaysBack, daysInCurrentMonth)

        for (offset in 0 until totalDays) {
            val dayStartCal = (todayCal.clone() as Calendar).apply {
                add(Calendar.DAY_OF_MONTH, -offset)
            }
            val dayEndCal = (dayStartCal.clone() as Calendar).apply {
                add(Calendar.DAY_OF_MONTH, 1)
            }

            val startMs = dayStartCal.timeInMillis
            val endMs = if (offset == 0) nowWallTimeMs.coerceAtLeast(startMs + 1L) else dayEndCal.timeInMillis
            val dateKey = NetworkMath.dateKeyFor(startMs)

            @Suppress("DEPRECATION")
            val mobileBytes = queryBucketBytes(ConnectivityManager.TYPE_MOBILE, startMs, endMs)
            @Suppress("DEPRECATION")
            val wifiBytes = queryBucketBytes(ConnectivityManager.TYPE_WIFI, startMs, endMs)

            result[dateKey] = DailyNetworkUsage(
                dateKey = dateKey,
                dayStartMs = startMs,
                mobileBytes = mobileBytes,
                wifiBytes = wifiBytes
            )
        }

        return result
    }

    @Suppress("DEPRECATION")
    private fun queryBucketBytes(networkType: Int, startMs: Long, endMs: Long): Long {
        if (endMs <= startMs) return 0L
        return runCatching {
            val bucket = networkStatsManager?.querySummaryForDevice(networkType, null, startMs, endMs)
            if (bucket != null) {
                (bucket.rxBytes + bucket.txBytes).coerceAtLeast(0L)
            } else 0L
        }.getOrDefault(0L)
    }

    private fun detectConnectionType(): Pair<NetworkConnectionType, String> {
        return runCatching {
            val active = connectivityManager.activeNetwork ?: return@runCatching NetworkConnectionType.NONE to "Không có mạng"
            val caps = connectivityManager.getNetworkCapabilities(active)
                ?: return@runCatching NetworkConnectionType.NONE to "Không có mạng"

            val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            if (!hasInternet) {
                return@runCatching NetworkConnectionType.NONE to "Không có mạng"
            }

            when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ->
                    NetworkConnectionType.WIFI to "WiFi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ->
                    NetworkConnectionType.MOBILE to "Di động"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ->
                    NetworkConnectionType.ETHERNET to "Ethernet"
                else -> NetworkConnectionType.NONE to "Không có mạng"
            }
        }.getOrDefault(NetworkConnectionType.NONE to "Không rõ")
    }
}
