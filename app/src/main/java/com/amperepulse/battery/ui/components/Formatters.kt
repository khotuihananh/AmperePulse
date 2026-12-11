package com.amperepulse.battery.ui.components

import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

object Formatters {
    private val intFormat = NumberFormat.getIntegerInstance(Locale.US)
    private val dateTimeFormat = SimpleDateFormat("HH:mm • dd/MM", Locale.getDefault())

    fun signedMa(ma: Double): String {
        val rounded = ma.roundToInt()
        val sign = when {
            rounded > 0 -> "+"
            rounded < 0 -> "-"
            else -> ""
        }
        return "$sign${intFormat.format(abs(rounded))} mA"
    }

    fun signedMaNumberOnly(ma: Double): String {
        val rounded = ma.roundToInt()
        val sign = when {
            rounded > 0 -> "+"
            rounded < 0 -> "-"
            else -> ""
        }
        return "$sign${intFormat.format(abs(rounded))}"
    }

    fun absMa(ma: Double): String {
        return "${intFormat.format(abs(ma).roundToInt())} mA"
    }

    fun watts(w: Double): String {
        return String.format(Locale.US, "%.2f W", abs(w))
    }

    fun voltageMv(mv: Int): String {
        return if (mv > 0) "${intFormat.format(mv)} mV" else "-- mV"
    }

    fun voltageV(mv: Int): String {
        return if (mv > 0) String.format(Locale.US, "%.2f V", mv / 1000.0) else "-- V"
    }

    fun tempC(c: Double): String {
        return String.format(Locale.US, "%.1f °C", c)
    }

    fun mah(mah: Double): String {
        return "${intFormat.format(mah.roundToInt())} mAh"
    }

    fun mahInt(mah: Int): String {
        return "${intFormat.format(mah)} mAh"
    }

    fun pctPerHour(rate: Double?): String {
        if (rate == null) return "-- %/h"
        return String.format(Locale.US, "%.1f %%/h", rate)
    }

    fun durationMs(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val hours = totalSec / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L
        return when {
            hours > 0L -> "${hours}g ${mins}p"
            mins > 0L -> "${mins}p ${secs}s"
            else -> "${secs}s"
        }
    }

    fun minutesEta(minutes: Long?): String {
        if (minutes == null || minutes <= 0L) return "--"
        val hours = minutes / 60L
        val mins = minutes % 60L
        return when {
            hours >= 48L -> "> ${hours / 24} ngày"
            hours > 0L -> "~${hours}g ${mins}p"
            else -> "~${mins} phút"
        }
    }

    fun dateTime(ms: Long): String = dateTimeFormat.format(Date(ms))
}
