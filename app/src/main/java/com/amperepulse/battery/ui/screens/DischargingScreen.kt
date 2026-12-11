package com.amperepulse.battery.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeviceThermostat
import androidx.compose.material.icons.rounded.ElectricBolt
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.amperepulse.battery.domain.BatteryChargeStatus
import com.amperepulse.battery.domain.BatteryMath
import com.amperepulse.battery.domain.MonitorUiState
import com.amperepulse.battery.domain.SessionType
import com.amperepulse.battery.ui.components.CurrentArcGauge
import com.amperepulse.battery.ui.components.Formatters
import com.amperepulse.battery.ui.components.InfoRow
import com.amperepulse.battery.ui.components.RealtimeCurrentChart
import com.amperepulse.battery.ui.components.SectionCard
import com.amperepulse.battery.ui.components.TabularTextStyle
import com.amperepulse.battery.ui.components.TelemetryMetricTile
import com.amperepulse.battery.ui.theme.PulseColors
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun DischargingScreen(
    state: MonitorUiState,
    onResetSession: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sample = state.latestSample
    val currentMa = sample?.currentMa ?: 0.0
    val powerWatts = sample?.powerWatts ?: 0.0
    val voltageMv = sample?.voltageMv ?: 0
    val tempC = sample?.temperatureC ?: 0.0
    val levelPct = sample?.levelPct ?: 0
    val status = sample?.status ?: BatteryChargeStatus.DISCHARGING

    val activeDischarge = state.activeSession?.takeIf { it.type == SessionType.DISCHARGE }
    val referenceSession = activeDischarge
    val capacityMah = (state.healthSummary.estimatedCapacityMah
        ?: state.healthSummary.designCapacityMah.toDouble()).roundToInt()

    val screenOnDrainPctH = referenceSession?.let {
        BatteryMath.computeDrainPctPerHour(it.screenOnMah, it.screenOnDurationMs, capacityMah)
    } ?: if (currentMa < -15.0 && sample?.screenOn == true) {
        (abs(currentMa) / capacityMah) * 100.0
    } else null

    val screenOffDrainPctH = referenceSession?.let {
        BatteryMath.computeDrainPctPerHour(it.screenOffMah, it.screenOffDurationMs, capacityMah)
    }

    val combinedDrainPctH = referenceSession?.let {
        BatteryMath.computeDrainPctPerHour(it.totalMah, it.totalDurationMs, capacityMah)
    } ?: screenOnDrainPctH

    val instantDrainPctH = if (currentMa < -10.0 && capacityMah > 0) {
        (abs(currentMa) / capacityMah) * 100.0
    } else null

    val etaScreenOn = BatteryMath.estimateDischargeMinutes(
        levelPct,
        screenOnDrainPctH ?: instantDrainPctH ?: 0.0
    )
    val etaScreenOff = BatteryMath.estimateDischargeMinutes(
        levelPct,
        screenOffDrainPctH ?: 0.0
    )
    val etaCombined = BatteryMath.estimateDischargeMinutes(
        levelPct,
        combinedDrainPctH ?: instantDrainPctH ?: 0.0
    )

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionCard {
                CurrentArcGauge(
                    currentMa = currentMa,
                    powerWatts = powerWatts,
                    voltageMv = voltageMv,
                    levelPct = levelPct,
                    status = status,
                    subtitleBadge = if (sample?.screenOn == true) "Sáng màn hình" else "Đang xả",
                    maxScaleMa = 3000.0
                )

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TelemetryMetricTile(
                        label = "Tốc độ tụt pin",
                        value = Formatters.pctPerHour(instantDrainPctH),
                        icon = Icons.AutoMirrored.Rounded.TrendingDown,
                        accent = PulseColors.DischargeAmber,
                        modifier = Modifier.weight(1f)
                    )
                    TelemetryMetricTile(
                        label = "Công suất tiêu thụ",
                        value = Formatters.watts(powerWatts),
                        icon = Icons.Rounded.ElectricBolt,
                        accent = PulseColors.DischargeAmber,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TelemetryMetricTile(
                        label = "Điện áp",
                        value = Formatters.voltageMv(voltageMv),
                        icon = Icons.Rounded.Bolt,
                        accent = PulseColors.InfoBlue,
                        modifier = Modifier.weight(1f)
                    )
                    TelemetryMetricTile(
                        label = "Nhiệt độ",
                        value = Formatters.tempC(tempC),
                        icon = Icons.Rounded.DeviceThermostat,
                        accent = if (tempC >= 40.0) PulseColors.HealthBad else PulseColors.InfoBlue,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item {
            RealtimeCurrentChart(
                points = state.chartHistory,
                title = "Biểu đồ dòng xả trực tiếp",
                accentColor = if (currentMa < 0) PulseColors.DischargeAmber else PulseColors.ChargeGreen
            )
        }

        item {
            SectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Tiêu thụ: Sáng vs Tắt màn hình",
                        style = MaterialTheme.typography.titleMedium,
                        color = PulseColors.TextPrimary
                    )
                    if (activeDischarge != null) {
                        IconButton(onClick = onResetSession) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Đặt lại phiên",
                                tint = PulseColors.TextSecondary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DrainSplitCard(
                        title = "Sáng màn hình",
                        icon = Icons.Rounded.LightMode,
                        accent = PulseColors.DischargeAmber,
                        pctPerHour = Formatters.pctPerHour(screenOnDrainPctH),
                        avgMa = activeDischarge?.let { Formatters.absMa(it.screenOnAvgMa) } ?: "-- mA",
                        usedMah = activeDischarge?.let { Formatters.mah(it.screenOnMah) } ?: "0 mAh",
                        duration = activeDischarge?.let { Formatters.durationMs(it.screenOnDurationMs) } ?: "0s",
                        modifier = Modifier.weight(1f)
                    )
                    DrainSplitCard(
                        title = "Tắt màn hình",
                        icon = Icons.Rounded.DarkMode,
                        accent = PulseColors.InfoBlue,
                        pctPerHour = Formatters.pctPerHour(screenOffDrainPctH),
                        avgMa = activeDischarge?.let { Formatters.absMa(it.screenOffAvgMa) } ?: "-- mA",
                        usedMah = activeDischarge?.let { Formatters.mah(it.screenOffMah) } ?: "0 mAh",
                        duration = activeDischarge?.let { Formatters.durationMs(it.screenOffDurationMs) } ?: "0s",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item {
            SectionCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Schedule,
                        contentDescription = null,
                        tint = PulseColors.InfoBlue
                    )
                    Text(
                        text = "Ước tính thời lượng pin còn lại ($levelPct%)",
                        style = MaterialTheme.typography.titleMedium,
                        color = PulseColors.TextPrimary
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                InfoRow("Khi sáng màn hình liên tục", Formatters.minutesEta(etaScreenOn), PulseColors.DischargeAmber)
                InfoRow("Khi tắt màn hình (chờ)", Formatters.minutesEta(etaScreenOff), PulseColors.InfoBlue)
                InfoRow("Sử dụng hỗn hợp", Formatters.minutesEta(etaCombined), PulseColors.TextPrimary)
            }
        }

        item {
            val shown = activeDischarge
            val last = state.lastDischargeSession
            SectionCard {
                Text(
                    text = if (shown != null) "Phiên xả hiện tại" else "Phiên xả gần nhất",
                    style = MaterialTheme.typography.titleMedium,
                    color = PulseColors.TextPrimary
                )
                Spacer(modifier = Modifier.height(6.dp))
                if (shown != null) {
                    InfoRow(
                        "Mức pin",
                        "${shown.startLevelPct}% → ${shown.currentLevelPct}% (-${shown.deltaPercent}%)",
                        PulseColors.DischargeAmber
                    )
                    InfoRow("Tổng dung lượng đã dùng", Formatters.mah(shown.totalMah))
                    InfoRow("Dòng xả trung bình", Formatters.absMa(shown.avgCurrentMa))
                    InfoRow("Dòng xả đỉnh", Formatters.absMa(shown.peakCurrentMa))
                    InfoRow("Thời gian theo dõi", Formatters.durationMs(shown.totalDurationMs))
                } else if (last != null) {
                    InfoRow("Thời điểm", Formatters.dateTime(last.endTimeMs))
                    InfoRow(
                        "Mức pin",
                        "${last.startLevelPct}% → ${last.endLevelPct}% (-${last.deltaPercent}%)",
                        PulseColors.DischargeAmber
                    )
                    InfoRow("Đã tiêu thụ", Formatters.mah(last.mahAmount))
                    InfoRow("Dòng xả trung bình", Formatters.absMa(last.avgCurrentMa))
                    InfoRow("Thời lượng", Formatters.durationMs(last.durationMs))
                } else {
                    Text(
                        text = "Rút sạc để theo dõi chi tiết tốc độ xả Sáng/Tắt màn hình và ước tính thời gian sử dụng còn lại.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = PulseColors.TextSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun DrainSplitCard(
    title: String,
    icon: ImageVector,
    accent: Color,
    pctPerHour: String,
    avgMa: String,
    usedMah: String,
    duration: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = PulseColors.SurfaceElevated,
        border = BorderStroke(1.dp, PulseColors.CardBorder)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(imageVector = icon, contentDescription = null, tint = accent)
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = PulseColors.TextSecondary
                )
            }
            Text(
                text = pctPerHour,
                style = TabularTextStyle.copy(
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = accent
                )
            )
            Text(
                text = "TB: $avgMa",
                style = TabularTextStyle.copy(fontSize = 12.sp, color = PulseColors.TextPrimary)
            )
            Text(
                text = "Đã dùng: $usedMah",
                style = TabularTextStyle.copy(fontSize = 12.sp, color = PulseColors.TextSecondary)
            )
            Text(
                text = "Thời gian: $duration",
                style = TabularTextStyle.copy(fontSize = 12.sp, color = PulseColors.TextMuted)
            )
        }
    }
}
