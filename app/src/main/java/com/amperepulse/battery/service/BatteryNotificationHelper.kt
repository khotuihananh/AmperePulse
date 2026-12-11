package com.amperepulse.battery.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.amperepulse.battery.MainActivity
import com.amperepulse.battery.R
import com.amperepulse.battery.domain.ActiveSessionState
import com.amperepulse.battery.domain.BatteryChargeStatus
import com.amperepulse.battery.domain.BatterySample
import com.amperepulse.battery.domain.NetworkMath
import com.amperepulse.battery.domain.NetworkSpeedUnit
import com.amperepulse.battery.domain.NetworkUiState
import com.amperepulse.battery.domain.SessionType
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

object BatteryNotificationHelper {

    const val CHANNEL_LIVE_MONITOR = "ampere_live_monitor_v3"
    const val CHANNEL_CHARGE_ALARM = "ampere_charge_alarm"
    const val CHANNEL_NETWORK_SPEED = "ampere_network_speed_v3"

    private val LEGACY_CHANNELS = listOf(
        "ampere_live_monitor",
        "ampere_live_monitor_v2",
        "ampere_network_speed",
        "ampere_network_speed_v2"
    )

    const val LIVE_NOTIFICATION_ID = 1001
    const val ALARM_NOTIFICATION_ID = 1002
    const val NETWORK_NOTIFICATION_ID = 1003

    private const val GROUP_NETWORK = "ampere_group_network"
    private const val GROUP_CHARGING = "ampere_group_charging"

    private const val COLOR_CHARGE_GREEN = 0xFF22C55E.toInt()
    private const val COLOR_INFO_BLUE = 0xFF38BDF8.toInt()

    @Volatile
    private var channelsEnsured = false

    data class NotificationDiagnostics(
        val notificationsEnabled: Boolean,
        val networkChannelImportance: Int,
        val networkChannelSilent: Boolean,
        val chargingChannelImportance: Int,
        val chargingChannelSilent: Boolean
    )

    fun inspectDiagnostics(context: Context): NotificationDiagnostics {
        ensureChannels(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val enabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
        val netCh = nm.getNotificationChannel(CHANNEL_NETWORK_SPEED)
        val chgCh = nm.getNotificationChannel(CHANNEL_LIVE_MONITOR)
        return NotificationDiagnostics(
            notificationsEnabled = enabled,
            networkChannelImportance = netCh?.importance ?: NotificationManager.IMPORTANCE_NONE,
            networkChannelSilent = netCh == null ||
                netCh.importance < NotificationManager.IMPORTANCE_DEFAULT ||
                (netCh.sound == null && !netCh.shouldVibrate()),
            chargingChannelImportance = chgCh?.importance ?: NotificationManager.IMPORTANCE_NONE,
            chargingChannelSilent = chgCh == null ||
                chgCh.importance < NotificationManager.IMPORTANCE_DEFAULT ||
                (chgCh.sound == null && !chgCh.shouldVibrate())
        )
    }

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (channelsEnsured &&
            manager.getNotificationChannel(CHANNEL_NETWORK_SPEED) != null &&
            manager.getNotificationChannel(CHANNEL_LIVE_MONITOR) != null
        ) {
            return
        }

        // Remove legacy IMPORTANCE_LOW / sound=null channels that One UI & Android 10+ hide from the status bar.
        runCatching {
            LEGACY_CHANNELS.forEach { manager.deleteNotificationChannel(it) }
        }

        val rawEntryName = context.resources.getResourceEntryName(R.raw.silent_notification)
        val silentSoundUri = Uri.parse(
            "${ContentResolver.SCHEME_ANDROID_RESOURCE}://${context.packageName}/raw/$rawEntryName"
        )
        val silentAudioAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val liveChannel = NotificationChannel(
            CHANNEL_LIVE_MONITOR,
            "Dòng sạc pin trên thanh trạng thái",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Hiển thị dòng sạc (A), công suất (W) và nhiệt độ pin khi cắm sạc"
            setSound(silentSoundUri, silentAudioAttrs)
            setShowBadge(false)
            enableLights(false)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val networkChannel = NotificationChannel(
            CHANNEL_NETWORK_SPEED,
            "Tốc độ mạng thời gian thực",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Hiển thị tốc độ mạng trên thanh trạng thái và tổng lưu lượng trong ngày"
            setSound(silentSoundUri, silentAudioAttrs)
            setShowBadge(false)
            enableLights(false)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val alarmChannel = NotificationChannel(
            CHANNEL_CHARGE_ALARM,
            "Cảnh báo mức sạc pin",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Thông báo khi pin đạt mức sạc mục tiêu"
            enableLights(true)
            enableVibration(true)
        }

        manager.createNotificationChannel(liveChannel)
        manager.createNotificationChannel(networkChannel)
        manager.createNotificationChannel(alarmChannel)
        channelsEnsured = true
    }

    fun buildLiveNotification(
        context: Context,
        sample: BatterySample?,
        session: ActiveSessionState?
    ): Notification {
        ensureChannels(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_INITIAL_TAB, 0)
        }
        val openPending = PendingIntent.getActivity(
            context,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(context, BatteryMonitorService::class.java).apply {
            action = BatteryMonitorService.ACTION_STOP_BATTERY
        }
        val stopPending = PendingIntent.getService(
            context,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title: String
        val body: String

        if (sample == null) {
            title = "Đang đo dòng sạc..."
            body = "Đang đọc cảm biến dòng điện pin"
        } else {
            val sign = if (sample.currentMa >= 0) "+" else "-"
            val absMa = abs(sample.currentMa).roundToInt()
            val ampsText = String.format(Locale.US, "%.1f A", abs(sample.currentMa) / 1000.0)
            val maText = "${sign}$ampsText ($absMa mA)"
            val wattsText = String.format(Locale.US, "%.1fW", abs(sample.powerWatts))
            val tempText = String.format(Locale.US, "%.1f°C", sample.temperatureC)
            val statusText = when (sample.status) {
                BatteryChargeStatus.CHARGING -> "Đang sạc (${sample.pluggedType.labelVi})"
                BatteryChargeStatus.FULL -> "Pin đầy (${sample.pluggedType.labelVi})"
                else -> "Cắm nguồn (${sample.pluggedType.labelVi})"
            }

            title = "$maText • $wattsText • $tempText • ${sample.levelPct}%"
            body = if (session != null && session.type == SessionType.CHARGE) {
                val mahText = String.format(Locale.US, "%.0f mAh", session.totalMah)
                "$statusText | Đã nạp $mahText (${session.startLevelPct}% → ${session.currentLevelPct}%)"
            } else {
                "$statusText | ${sample.voltageMv} mV"
            }
        }

        val dynamicIcon = StatusBarIconRenderer.createChargingCurrentIcon(sample?.currentMa ?: 0.0)
        val nowMs = System.currentTimeMillis() - 200L

        return NotificationCompat.Builder(context, CHANNEL_LIVE_MONITOR)
            .setSmallIcon(R.drawable.ic_stat_bolt)
            .setSmallIcon(dynamicIcon)
            .setColor(COLOR_CHARGE_GREEN)
            .setContentTitle(title)
            .setContentText(body)
            .setGroup(GROUP_CHARGING)
            .setGroupSummary(false)
            .setSortKey("02")
            .setWhen(nowMs)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPending)
            .addAction(0, "Tắt thông báo sạc", stopPending)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    fun buildNetworkSpeedNotification(
        context: Context,
        networkState: NetworkUiState,
        unit: NetworkSpeedUnit,
        includeCharging: Boolean = false,
        chargingSample: BatterySample? = null
    ): Notification {
        ensureChannels(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_INITIAL_TAB, if (includeCharging) 0 else 3)
        }
        val openPending = PendingIntent.getActivity(
            context,
            10,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val speedSample = networkState.latestSample
        val totalBps = speedSample?.totalBytesPerSec ?: 0.0

        val today = networkState.todayUsage
        val mobileToday = NetworkMath.formatDataBytes(today?.mobileBytes ?: 0L)
        val wifiToday = NetworkMath.formatDataBytes(today?.wifiBytes ?: 0L)

        val speedText = if (totalBps < 1.0 && unit == NetworkSpeedUnit.BYTES_PER_SEC) {
            "0 B/s"
        } else {
            NetworkMath.formatSpeed(totalBps, unit)
        }

        val title = if (includeCharging) {
            val currentMa = chargingSample?.currentMa ?: 0.0
            val sign = if (currentMa >= 0) "+" else "-"
            val ampsText = String.format(Locale.US, "%.1f A", abs(currentMa) / 1000.0)
            "Tốc độ: $speedText • Sạc: ${sign}$ampsText"
        } else {
            "Tốc độ: $speedText"
        }
        val body = "Di động: $mobileToday   WiFi: $wifiToday"

        val dynamicIcon = if (includeCharging) {
            StatusBarIconRenderer.createChargingCurrentIcon(chargingSample?.currentMa ?: 0.0)
        } else {
            StatusBarIconRenderer.createNetworkSpeedIcon(totalBps, unit)
        }
        val nowMs = System.currentTimeMillis()

        return NotificationCompat.Builder(context, CHANNEL_NETWORK_SPEED)
            .setSmallIcon(R.drawable.ic_stat_bolt)
            .setSmallIcon(dynamicIcon)
            .setColor(COLOR_INFO_BLUE)
            .setContentTitle(title)
            .setContentText(body)
            .setGroup(GROUP_NETWORK)
            .setGroupSummary(false)
            .setSortKey("01")
            .setWhen(nowMs)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPending)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    fun showChargeAlarm(
        context: Context,
        levelPct: Int,
        playSound: Boolean,
        vibrate: Boolean
    ) {
        ensureChannels(context)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_INITIAL_TAB, 0)
        }
        val openPending = PendingIntent.getActivity(
            context,
            2,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_CHARGE_ALARM)
            .setSmallIcon(R.drawable.ic_stat_bolt)
            .setContentTitle("Pin đã đạt $levelPct%!")
            .setContentText("Bạn có thể rút sạc để giảm độ chai pin và kéo dài tuổi thọ.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openPending)

        if (playSound) {
            runCatching {
                val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                builder.setSound(uri)
            }
        } else {
            builder.setSilent(true)
        }

        runCatching {
            manager.notify(ALARM_NOTIFICATION_ID, builder.build())
        }

        if (vibrate) {
            triggerVibration(context)
        }
    }

    private fun triggerVibration(context: Context) {
        runCatching {
            val pattern = longArrayOf(0, 350, 180, 350, 180, 500)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
            } else {
                @Suppress("DEPRECATION")
                val v = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                v.vibrate(VibrationEffect.createWaveform(pattern, -1))
            }
        }
    }
}
