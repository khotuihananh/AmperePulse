package com.amperepulse.battery.service

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.os.Build
import android.util.DisplayMetrics
import androidx.core.graphics.drawable.IconCompat
import com.amperepulse.battery.domain.NetworkMath
import com.amperepulse.battery.domain.NetworkSpeedUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

object StatusBarIconRenderer {

    private const val ICON_SIZE_PX = 96

    fun createNetworkSpeedIcon(
        bytesPerSec: Double,
        unit: NetworkSpeedUnit
    ): IconCompat {
        val (valueText, unitText) = NetworkMath.formatSpeedCompactParts(bytesPerSec, unit)
        return IconCompat.createWithBitmap(renderTwoLineBitmap(valueText, unitText))
    }

    fun createCombinedSpeedAndChargeIcon(
        bytesPerSec: Double,
        unit: NetworkSpeedUnit,
        currentMa: Double
    ): IconCompat {
        val speedLine = formatCompactSpeedLine(bytesPerSec, unit)
        val chargeLine = formatCompactAmpsLine(currentMa)
        return IconCompat.createWithBitmap(
            renderTwoLineBitmap(
                topText = speedLine,
                bottomText = chargeLine,
                topInitialSize = 46f,
                bottomInitialSize = 46f,
                topCenterY = 26f,
                bottomCenterY = 72f
            )
        )
    }

    fun createChargingCurrentIcon(currentMa: Double): IconCompat {
        val numberText = formatChargingAmpsNumber(currentMa)
        return IconCompat.createWithBitmap(renderSingleLineBitmap(numberText))
    }

    fun formatChargingAmpsNumber(currentMa: Double): String {
        return formatChargingAmpsParts(currentMa).first
    }

    fun formatCompactSpeedLine(
        bytesPerSec: Double,
        unit: NetworkSpeedUnit = NetworkSpeedUnit.BYTES_PER_SEC
    ): String {
        val safeBps = bytesPerSec.coerceAtLeast(0.0)
        return when (unit) {
            NetworkSpeedUnit.BYTES_PER_SEC -> when {
                safeBps < 1024.0 -> {
                    val b = safeBps.toInt()
                    if (b == 0) "0KB" else "${b}B"
                }
                safeBps < 1024.0 * 1024.0 -> "${(safeBps / 1024.0).toInt()}KB"
                else -> {
                    val mb = safeBps / (1024.0 * 1024.0)
                    if (mb >= 10.0) "${mb.toInt()}MB"
                    else String.format(Locale.US, "%.1fMB", mb)
                }
            }
            NetworkSpeedUnit.BITS_PER_SEC -> {
                val bits = safeBps * 8.0
                when {
                    bits < 1000.0 -> {
                        val bps = bits.toInt()
                        if (bps == 0) "0Kb" else "${bps}b"
                    }
                    bits < 1_000_000.0 -> "${(bits / 1000.0).toInt()}Kb"
                    else -> {
                        val mbps = bits / 1_000_000.0
                        if (mbps >= 10.0) "${mbps.toInt()}Mb"
                        else String.format(Locale.US, "%.1fMb", mbps)
                    }
                }
            }
        }
    }

    fun formatCompactAmpsLine(currentMa: Double): String {
        val (value, unit) = formatChargingAmpsParts(currentMa)
        return "$value$unit"
    }

    /**
     * Converts milliamperes to compact Ampere readout for status bar icon,
     * e.g. 2700 mA -> ("2.7", "A"), 735 mA -> ("0.7", "A"), -350 mA -> ("-0.4", "A").
     */
    fun formatChargingAmpsParts(currentMa: Double): Pair<String, String> {
        val tenths = (currentMa / 100.0).roundToInt()
        if (tenths == 0) return "0.0" to "A"
        val amps = tenths / 10.0
        val text = if (abs(amps) >= 10.0) {
            String.format(Locale.US, "%.1f", amps)
        } else {
            String.format(Locale.US, "%.1f", amps)
        }
        return text to "A"
    }

    private fun renderSingleLineBitmap(text: String): Bitmap {
        val bitmap = Bitmap.createBitmap(ICON_SIZE_PX, ICON_SIZE_PX, Bitmap.Config.ARGB_8888).apply {
            density = DisplayMetrics.DENSITY_XXXHIGH
        }
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.TRANSPARENT)

        val maxTextWidth = ICON_SIZE_PX - 4f
        val heavyTypeface = createHeavyTypeface()

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            typeface = heavyTypeface
            style = Paint.Style.FILL_AND_STROKE
            strokeWidth = 2.6f
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
            textSize = fitTextSize(this, text, initialSize = 84f, minSize = 28f, maxWidth = maxTextWidth)
        }

        val bounds = Rect()
        paint.getTextBounds(text, 0, text.length, bounds)
        val centerX = ICON_SIZE_PX / 2f
        val centerY = ICON_SIZE_PX / 2f
        val baseline = centerY - (bounds.top + bounds.bottom) / 2f

        canvas.drawText(text, centerX, baseline, paint)
        return bitmap
    }

    private fun createHeavyTypeface(): Typeface {
        val baseCondensed = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            ?: Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Typeface.create(baseCondensed, 800, false)
        } else {
            baseCondensed
        }
    }

    private fun renderTwoLineBitmap(
        topText: String,
        bottomText: String,
        topInitialSize: Float = 66f,
        bottomInitialSize: Float = if (bottomText.length <= 2) 44f else 38f,
        topCenterY: Float = 28f,
        bottomCenterY: Float = 75f
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(ICON_SIZE_PX, ICON_SIZE_PX, Bitmap.Config.ARGB_8888).apply {
            // Treat 96px as 24dp (xxxhdpi) so status bar slots across all densities measure 24dp x 24dp.
            density = DisplayMetrics.DENSITY_XXXHIGH
        }
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.TRANSPARENT)

        val maxTextWidth = ICON_SIZE_PX - 6f
        val heavyTypeface = createHeavyTypeface()

        val topPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            typeface = heavyTypeface
            style = Paint.Style.FILL_AND_STROKE
            strokeWidth = 2.0f
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
            textSize = fitTextSize(this, topText, initialSize = topInitialSize, minSize = 22f, maxWidth = maxTextWidth)
        }

        val bottomPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            typeface = heavyTypeface
            style = Paint.Style.FILL_AND_STROKE
            strokeWidth = 1.4f
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
            textSize = fitTextSize(this, bottomText, initialSize = bottomInitialSize, minSize = 18f, maxWidth = maxTextWidth)
        }

        val centerX = ICON_SIZE_PX / 2f
        val topBounds = Rect()
        topPaint.getTextBounds(topText, 0, topText.length, topBounds)
        val topBaseline = topCenterY - (topBounds.top + topBounds.bottom) / 2f

        val bottomBounds = Rect()
        bottomPaint.getTextBounds(bottomText, 0, bottomText.length, bottomBounds)
        val bottomBaseline = bottomCenterY - (bottomBounds.top + bottomBounds.bottom) / 2f

        canvas.drawText(topText, centerX, topBaseline, topPaint)
        canvas.drawText(bottomText, centerX, bottomBaseline, bottomPaint)
        return bitmap
    }

    private fun fitTextSize(
        paint: Paint,
        text: String,
        initialSize: Float,
        minSize: Float,
        maxWidth: Float
    ): Float {
        var size = initialSize
        paint.textSize = size
        while (size > minSize && paint.measureText(text) > maxWidth) {
            size -= 2f
            paint.textSize = size
        }
        return size
    }
}
