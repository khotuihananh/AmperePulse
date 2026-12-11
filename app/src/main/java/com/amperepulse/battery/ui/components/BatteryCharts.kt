package com.amperepulse.battery.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.amperepulse.battery.domain.BatteryChargeStatus
import com.amperepulse.battery.domain.ChartPoint
import com.amperepulse.battery.domain.NetworkChartPoint
import com.amperepulse.battery.domain.NetworkMath
import com.amperepulse.battery.domain.NetworkSpeedUnit
import com.amperepulse.battery.ui.theme.PulseColors
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

val TabularTextStyle = TextStyle(fontFeatureSettings = "tnum")

@Composable
fun SectionCard(
    modifier: Modifier = Modifier,
    borderColor: Color = PulseColors.CardBorder,
    containerColor: Color = PulseColors.SurfaceCard,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            content = content
        )
    }
}

@Composable
fun TelemetryMetricTile(
    label: String,
    value: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = PulseColors.SurfaceElevated,
        border = BorderStroke(1.dp, PulseColors.CardBorder)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = PulseColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = value,
                style = TabularTextStyle.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = PulseColors.TextPrimary
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun InfoRow(
    label: String,
    value: String,
    valueColor: Color = PulseColors.TextPrimary
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = PulseColors.TextSecondary
        )
        Text(
            text = value,
            style = TabularTextStyle.copy(
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = valueColor
            )
        )
    }
}

@Composable
fun CurrentArcGauge(
    currentMa: Double,
    powerWatts: Double,
    voltageMv: Int,
    levelPct: Int,
    status: BatteryChargeStatus,
    subtitleBadge: String,
    maxScaleMa: Double = 5000.0,
    modifier: Modifier = Modifier
) {
    val accent = when {
        status == BatteryChargeStatus.FULL -> PulseColors.InfoBlue
        currentMa > 15.0 -> PulseColors.ChargeGreen
        currentMa < -15.0 -> PulseColors.DischargeAmber
        else -> PulseColors.InfoBlue
    }
    val dimAccent = when (accent) {
        PulseColors.ChargeGreen -> PulseColors.ChargeGreenDim
        PulseColors.DischargeAmber -> PulseColors.DischargeAmberDim
        else -> PulseColors.InfoBlueDim
    }

    val targetFraction = (abs(currentMa) / maxScaleMa).toFloat().coerceIn(0.03f, 1f)
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = tween(durationMillis = 450),
        label = "gauge_sweep"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(236.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(218.dp)) {
            val strokePx = 14.dp.toPx()
            val arcMargin = strokePx / 2f + 10.dp.toPx()
            val arcSize = Size(size.width - arcMargin * 2, size.height - arcMargin * 2)
            val topLeft = Offset(arcMargin, arcMargin)
            val startAngle = 145f
            val totalSweep = 250f

            // Subtle outer precision tick marks
            val center = Offset(size.width / 2f, size.height / 2f)
            val outerRadius = size.minDimension / 2f - 2.dp.toPx()
            val innerRadius = outerRadius - 6.dp.toPx()
            for (i in 0..24) {
                val angleDeg = startAngle + (totalSweep * i / 24f)
                val rad = Math.toRadians(angleDeg.toDouble())
                val isMajor = i % 6 == 0
                val rIn = if (isMajor) innerRadius - 3.dp.toPx() else innerRadius
                drawLine(
                    color = if (i / 24f <= animatedFraction) accent.copy(alpha = 0.7f) else PulseColors.CardBorder,
                    start = Offset(
                        center.x + (rIn * cos(rad)).toFloat(),
                        center.y + (rIn * sin(rad)).toFloat()
                    ),
                    end = Offset(
                        center.x + (outerRadius * cos(rad)).toFloat(),
                        center.y + (outerRadius * sin(rad)).toFloat()
                    ),
                    strokeWidth = if (isMajor) 2.dp.toPx() else 1.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            // Track arc
            drawArc(
                color = PulseColors.SurfaceElevated,
                startAngle = startAngle,
                sweepAngle = totalSweep,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )

            // Active glowing progress arc
            drawArc(
                color = accent.copy(alpha = 0.22f),
                startAngle = startAngle,
                sweepAngle = totalSweep * animatedFraction,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx + 8.dp.toPx(), cap = StrokeCap.Round)
            )
            drawArc(
                color = accent,
                startAngle = startAngle,
                sweepAngle = totalSweep * animatedFraction,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = dimAccent
            ) {
                Text(
                    text = "$levelPct% • $subtitleBadge",
                    style = TabularTextStyle.copy(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = accent
                    ),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }

            Spacer(modifier = Modifier.height(2.dp))

            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = Formatters.signedMaNumberOnly(currentMa),
                    style = TabularTextStyle.copy(
                        fontSize = 36.sp,
                        fontWeight = FontWeight.Bold,
                        color = PulseColors.TextPrimary
                    )
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "mA",
                    style = MaterialTheme.typography.titleMedium.copy(
                        color = accent,
                        fontWeight = FontWeight.Bold
                    ),
                    modifier = Modifier.padding(bottom = 5.dp)
                )
            }

            Text(
                text = "${Formatters.watts(powerWatts)} • ${Formatters.voltageV(voltageMv)}",
                style = TabularTextStyle.copy(
                    fontSize = 13.sp,
                    color = PulseColors.TextSecondary
                )
            )
        }
    }
}

@Composable
fun RealtimeCurrentChart(
    points: List<ChartPoint>,
    title: String,
    accentColor: Color,
    useAbsoluteMagnitude: Boolean = false,
    modifier: Modifier = Modifier
) {
    SectionCard(modifier = modifier) {
        val values = points.map { if (useAbsoluteMagnitude) abs(it.currentMa) else it.currentMa }
        val minVal = values.minOrNull() ?: 0.0
        val maxVal = values.maxOrNull() ?: 0.0
        val avgVal = if (values.isNotEmpty()) values.average() else 0.0

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = PulseColors.TextPrimary
            )
            Text(
                text = "${points.size} mẫu",
                style = TabularTextStyle.copy(
                    fontSize = 12.sp,
                    color = PulseColors.TextMuted
                )
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ChartStatBadge("Min", Formatters.signedMa(minVal), PulseColors.TextSecondary)
            ChartStatBadge("TB", Formatters.signedMa(avgVal), accentColor)
            ChartStatBadge("Max", Formatters.signedMa(maxVal), PulseColors.TextPrimary)
        }

        Spacer(modifier = Modifier.height(12.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
        ) {
            if (values.size < 2) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Đang thu thập dữ liệu biểu đồ trực tiếp...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = PulseColors.TextMuted
                    )
                }
            } else {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val padTop = 8.dp.toPx()
                    val padBottom = 8.dp.toPx()
                    val usableH = (h - padTop - padBottom).coerceAtLeast(1f)

                    val rawMin = min(minVal, 0.0)
                    val rawMax = max(maxVal, 0.0)
                    val span = (rawMax - rawMin).let { if (it < 100.0) 100.0 else it * 1.15 }
                    val lowBound = if (rawMin < 0.0) rawMin - span * 0.05 else 0.0
                    val highBound = lowBound + span

                    fun yFor(v: Double): Float {
                        val norm = ((v - lowBound) / (highBound - lowBound)).toFloat().coerceIn(0f, 1f)
                        return padTop + usableH * (1f - norm)
                    }

                    // Grid lines
                    for (g in 0..3) {
                        val y = padTop + usableH * (g / 3f)
                        drawLine(
                            color = PulseColors.CardBorder.copy(alpha = 0.65f),
                            start = Offset(0f, y),
                            end = Offset(w, y),
                            strokeWidth = 1.dp.toPx()
                        )
                    }

                    // Zero line highlight if within range
                    if (lowBound < 0.0 && highBound > 0.0) {
                        val yZero = yFor(0.0)
                        drawLine(
                            color = PulseColors.TextMuted.copy(alpha = 0.5f),
                            start = Offset(0f, yZero),
                            end = Offset(w, yZero),
                            strokeWidth = 1.2.dp.toPx()
                        )
                    }

                    val linePath = Path()
                    val fillPath = Path()
                    val stepX = w / (values.size - 1).coerceAtLeast(1)

                    values.forEachIndexed { idx, v ->
                        val x = idx * stepX
                        val y = yFor(v)
                        if (idx == 0) {
                            linePath.moveTo(x, y)
                            fillPath.moveTo(x, h)
                            fillPath.lineTo(x, y)
                        } else {
                            linePath.lineTo(x, y)
                            fillPath.lineTo(x, y)
                        }
                    }

                    fillPath.lineTo((values.size - 1) * stepX, h)
                    fillPath.close()

                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                accentColor.copy(alpha = 0.30f),
                                accentColor.copy(alpha = 0.02f)
                            )
                        )
                    )

                    drawPath(
                        path = linePath,
                        color = accentColor,
                        style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
                    )

                    // Highlight latest sample point
                    val lastX = (values.size - 1) * stepX
                    val lastY = yFor(values.last())
                    drawCircle(
                        color = accentColor.copy(alpha = 0.3f),
                        radius = 7.dp.toPx(),
                        center = Offset(lastX, lastY)
                    )
                    drawCircle(
                        color = accentColor,
                        radius = 3.5.dp.toPx(),
                        center = Offset(lastX, lastY)
                    )
                }
            }
        }
    }
}

@Composable
private fun ChartStatBadge(label: String, value: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = "$label:",
            style = MaterialTheme.typography.labelMedium,
            color = PulseColors.TextMuted
        )
        Text(
            text = value,
            style = TabularTextStyle.copy(
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = color
            )
        )
    }
}

@Composable
fun CapacityComparisonBar(
    estimatedMah: Double?,
    designMah: Int,
    accentColor: Color
) {
    val ratio = if (estimatedMah != null && designMah > 0) {
        (estimatedMah / designMah).toFloat().coerceIn(0f, 1.15f)
    } else 0f

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(PulseColors.SurfaceElevated)
        ) {
            if (estimatedMah != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(ratio.coerceAtMost(1f))
                        .height(14.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(accentColor)
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Ước tính: ${estimatedMah?.let { Formatters.mah(it) } ?: "Chưa đủ dữ liệu"}",
                style = TabularTextStyle.copy(fontSize = 12.sp, color = accentColor, fontWeight = FontWeight.SemiBold)
            )
            Text(
                text = "Thiết kế: ${Formatters.mahInt(designMah)}",
                style = TabularTextStyle.copy(fontSize = 12.sp, color = PulseColors.TextSecondary)
            )
        }
    }
}

@Composable
fun RealtimeNetworkChart(
    points: List<NetworkChartPoint>,
    unit: NetworkSpeedUnit,
    modifier: Modifier = Modifier
) {
    SectionCard(modifier = modifier) {
        val dlValues = points.map { it.downloadBytesPerSec }
        val ulValues = points.map { it.uploadBytesPerSec }
        val peakDl = dlValues.maxOrNull() ?: 0.0
        val peakUl = ulValues.maxOrNull() ?: 0.0

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Biểu đồ tốc độ mạng trực tiếp",
                style = MaterialTheme.typography.titleMedium,
                color = PulseColors.TextPrimary
            )
            Text(
                text = "${points.size} mẫu",
                style = TabularTextStyle.copy(
                    fontSize = 12.sp,
                    color = PulseColors.TextMuted
                )
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ChartStatBadge("Đỉnh ↓", NetworkMath.formatSpeed(peakDl, unit), PulseColors.InfoBlue)
            ChartStatBadge("Đỉnh ↑", NetworkMath.formatSpeed(peakUl, unit), PulseColors.PurpleAccent)
        }

        Spacer(modifier = Modifier.height(12.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(132.dp)
        ) {
            if (points.size < 2) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Đang thu thập dữ liệu tốc độ mạng...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = PulseColors.TextMuted
                    )
                }
            } else {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val padTop = 8.dp.toPx()
                    val padBottom = 8.dp.toPx()
                    val usableH = (h - padTop - padBottom).coerceAtLeast(1f)

                    val maxPeak = max(peakDl, peakUl).let { if (it < 1024.0) 1024.0 else it * 1.15 }

                    fun yFor(v: Double): Float {
                        val norm = (v / maxPeak).toFloat().coerceIn(0f, 1f)
                        return padTop + usableH * (1f - norm)
                    }

                    for (g in 0..3) {
                        val y = padTop + usableH * (g / 3f)
                        drawLine(
                            color = PulseColors.CardBorder.copy(alpha = 0.65f),
                            start = Offset(0f, y),
                            end = Offset(w, y),
                            strokeWidth = 1.dp.toPx()
                        )
                    }

                    val stepX = w / (points.size - 1).coerceAtLeast(1)

                    fun drawSeries(values: List<Double>, color: Color, fill: Boolean) {
                        val linePath = Path()
                        val fillPath = Path()
                        values.forEachIndexed { idx, v ->
                            val x = idx * stepX
                            val y = yFor(v)
                            if (idx == 0) {
                                linePath.moveTo(x, y)
                                fillPath.moveTo(x, h)
                                fillPath.lineTo(x, y)
                            } else {
                                linePath.lineTo(x, y)
                                fillPath.lineTo(x, y)
                            }
                        }
                        if (fill) {
                            fillPath.lineTo((values.size - 1) * stepX, h)
                            fillPath.close()
                            drawPath(
                                path = fillPath,
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        color.copy(alpha = 0.28f),
                                        color.copy(alpha = 0.02f)
                                    )
                                )
                            )
                        }
                        drawPath(
                            path = linePath,
                            color = color,
                            style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }

                    drawSeries(ulValues, PulseColors.PurpleAccent, fill = false)
                    drawSeries(dlValues, PulseColors.InfoBlue, fill = true)

                    val lastX = (points.size - 1) * stepX
                    val lastY = yFor(dlValues.last())
                    drawCircle(
                        color = PulseColors.InfoBlue.copy(alpha = 0.3f),
                        radius = 6.dp.toPx(),
                        center = Offset(lastX, lastY)
                    )
                    drawCircle(
                        color = PulseColors.InfoBlue,
                        radius = 3.2.dp.toPx(),
                        center = Offset(lastX, lastY)
                    )
                }
            }
        }
    }
}
