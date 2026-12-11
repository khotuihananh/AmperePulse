package com.amperepulse.battery.ui.screens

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
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.DeviceThermostat
import androidx.compose.material.icons.rounded.ElectricBolt
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Power
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.amperepulse.battery.domain.AppSettings
import com.amperepulse.battery.domain.BatteryChargeStatus
import com.amperepulse.battery.domain.BatteryMath
import com.amperepulse.battery.domain.MonitorUiState
import com.amperepulse.battery.domain.PluggedType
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
fun ChargingScreen(
    state: MonitorUiState,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onResetSession: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sample = state.latestSample
    val currentMa = sample?.currentMa ?: 0.0
    val powerWatts = sample?.powerWatts ?: 0.0
    val voltageMv = sample?.voltageMv ?: 0
    val tempC = sample?.temperatureC ?: 0.0
    val levelPct = sample?.levelPct ?: 0
    val status = sample?.status ?: BatteryChargeStatus.UNKNOWN
    val plugged = sample?.pluggedType ?: PluggedType.NONE

    val isCharging = plugged != PluggedType.NONE &&
        (status == BatteryChargeStatus.CHARGING || status == BatteryChargeStatus.FULL)

    val speedLabel = when {
        status == BatteryChargeStatus.FULL -> "Pin đầy"
        isCharging -> BatteryMath.classifyChargeSpeedLabel(currentMa, powerWatts)
        else -> "Đang xả"
    }

    val tempAccent = when {
        tempC >= 44.0 -> PulseColors.HealthBad
        tempC >= 39.0 -> PulseColors.DischargeAmber
        else -> PulseColors.InfoBlue
    }

    val maxScale = if (abs(currentMa) > 4800.0 || state.settings.dualCellMultiplier > 1) 8500.0 else 5000.0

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
                    subtitleBadge = speedLabel,
                    maxScaleMa = maxScale
                )

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TelemetryMetricTile(
                        label = "Công suất",
                        value = Formatters.watts(powerWatts),
                        icon = Icons.Rounded.ElectricBolt,
                        accent = if (currentMa >= 0) PulseColors.ChargeGreen else PulseColors.DischargeAmber,
                        modifier = Modifier.weight(1f)
                    )
                    TelemetryMetricTile(
                        label = "Điện áp",
                        value = Formatters.voltageMv(voltageMv),
                        icon = Icons.Rounded.Bolt,
                        accent = PulseColors.InfoBlue,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TelemetryMetricTile(
                        label = "Nhiệt độ",
                        value = Formatters.tempC(tempC),
                        icon = Icons.Rounded.DeviceThermostat,
                        accent = tempAccent,
                        modifier = Modifier.weight(1f)
                    )
                    TelemetryMetricTile(
                        label = "Nguồn điện",
                        value = plugged.labelVi,
                        icon = Icons.Rounded.Power,
                        accent = if (isCharging) PulseColors.ChargeGreen else PulseColors.TextSecondary,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item {
            RealtimeCurrentChart(
                points = state.chartHistory,
                title = "Dòng điện thời gian thực",
                accentColor = if (currentMa >= 0) PulseColors.ChargeGreen else PulseColors.DischargeAmber
            )
        }

        item {
            val alarmPct = state.settings.chargeAlarmPercent
            val effectiveCap = (state.healthSummary.estimatedCapacityMah
                ?: state.healthSummary.designCapacityMah.toDouble()).roundToInt()

            val effectiveChargeMa = when {
                state.activeSession?.type == SessionType.CHARGE && state.activeSession.avgCurrentMa > 80.0 ->
                    (currentMa.coerceAtLeast(0.0) * 0.6 + state.activeSession.avgCurrentMa * 0.4)
                else -> currentMa.coerceAtLeast(0.0)
            }

            val etaTarget = if (isCharging) {
                BatteryMath.estimateChargeMinutes(levelPct, alarmPct, effectiveChargeMa, effectiveCap)
            } else null
            val etaFull = if (isCharging) {
                BatteryMath.estimateChargeMinutes(levelPct, 100, effectiveChargeMa, effectiveCap)
            } else null

            SectionCard(
                borderColor = if (state.chargeAlarmTriggeredForSession) {
                    PulseColors.ChargeGreen
                } else PulseColors.CardBorder
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsActive,
                            contentDescription = null,
                            tint = PulseColors.ChargeGreen
                        )
                        Column {
                            Text(
                                text = "Cảnh báo mức sạc: $alarmPct%",
                                style = MaterialTheme.typography.titleMedium,
                                color = PulseColors.TextPrimary
                            )
                            Text(
                                text = "Rút sạc ở 80% giúp giảm đáng kể độ chai pin",
                                style = MaterialTheme.typography.labelMedium,
                                color = PulseColors.TextSecondary
                            )
                        }
                    }
                    Switch(
                        checked = state.settings.chargeAlarmEnabled,
                        onCheckedChange = { enabled ->
                            onUpdateSettings { it.copy(chargeAlarmEnabled = enabled) }
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = PulseColors.Background,
                            checkedTrackColor = PulseColors.ChargeGreen
                        )
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Slider(
                    value = alarmPct.toFloat(),
                    onValueChange = { v ->
                        val snapped = v.roundToInt().coerceIn(50, 100)
                        onUpdateSettings { it.copy(chargeAlarmPercent = snapped) }
                    },
                    valueRange = 50f..100f,
                    colors = SliderDefaults.colors(
                        thumbColor = PulseColors.ChargeGreen,
                        activeTrackColor = PulseColors.ChargeGreen,
                        inactiveTrackColor = PulseColors.SurfaceElevated
                    )
                )

                if (state.chargeAlarmTriggeredForSession && isCharging) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = PulseColors.ChargeGreenDim,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Pin đã đạt mục tiêu $alarmPct%! Bạn có thể rút bộ sạc ngay.",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = PulseColors.ChargeGreen,
                                fontWeight = FontWeight.SemiBold
                            ),
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                } else if (isCharging) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Đến $alarmPct%: ${Formatters.minutesEta(etaTarget)}",
                            style = TabularTextStyle.copy(
                                fontSize = 13.sp,
                                color = PulseColors.ChargeGreen,
                                fontWeight = FontWeight.Medium
                            )
                        )
                        Text(
                            text = "Đầy 100%: ${Formatters.minutesEta(etaFull)}",
                            style = TabularTextStyle.copy(
                                fontSize = 13.sp,
                                color = PulseColors.TextSecondary
                            )
                        )
                    }
                }
            }
        }

        item {
            val activeCharge = state.activeSession?.takeIf { it.type == SessionType.CHARGE }
            val lastCharge = state.lastChargeSession

            SectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BatteryChargingFull,
                            contentDescription = null,
                            tint = PulseColors.ChargeGreen
                        )
                        Text(
                            text = if (activeCharge != null) "Phiên sạc hiện tại" else "Phiên sạc gần nhất",
                            style = MaterialTheme.typography.titleMedium,
                            color = PulseColors.TextPrimary
                        )
                    }
                    if (activeCharge != null) {
                        IconButton(onClick = onResetSession) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Đặt lại phiên",
                                tint = PulseColors.TextSecondary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                if (activeCharge != null) {
                    InfoRow(
                        "Mức pin",
                        "${activeCharge.startLevelPct}% → ${activeCharge.currentLevelPct}% (+${activeCharge.deltaPercent}%)",
                        PulseColors.ChargeGreen
                    )
                    InfoRow("Dung lượng đã nạp", Formatters.mah(activeCharge.totalMah))
                    InfoRow("Dòng sạc trung bình", Formatters.absMa(activeCharge.avgCurrentMa))
                    InfoRow("Dòng sạc tối đa", Formatters.absMa(activeCharge.peakCurrentMa))
                    InfoRow("Công suất đỉnh", Formatters.watts(activeCharge.peakPowerWatts))
                    InfoRow("Nhiệt độ cao nhất", Formatters.tempC(activeCharge.maxTempC))
                    InfoRow("Thời gian sạc", Formatters.durationMs(activeCharge.totalDurationMs))
                } else if (lastCharge != null) {
                    InfoRow("Thời điểm", Formatters.dateTime(lastCharge.endTimeMs))
                    InfoRow(
                        "Mức pin",
                        "${lastCharge.startLevelPct}% → ${lastCharge.endLevelPct}% (+${lastCharge.deltaPercent}%)",
                        PulseColors.ChargeGreen
                    )
                    InfoRow("Dung lượng đã nạp", Formatters.mah(lastCharge.mahAmount))
                    InfoRow("Dòng sạc trung bình", Formatters.absMa(lastCharge.avgCurrentMa))
                    InfoRow("Công suất đỉnh", Formatters.watts(lastCharge.peakPowerWatts))
                    InfoRow("Thời gian sạc", Formatters.durationMs(lastCharge.durationMs))
                } else {
                    Text(
                        text = "Chưa có phiên sạc nào được ghi nhận. Cắm sạc để bắt đầu đo dòng nạp (mA), công suất (W) và tích lũy dung lượng (mAh).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = PulseColors.TextSecondary
                    )
                }
            }
        }
    }
}
