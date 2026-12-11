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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.amperepulse.battery.domain.BatteryMath
import com.amperepulse.battery.domain.MonitorUiState
import com.amperepulse.battery.domain.SessionType
import com.amperepulse.battery.ui.components.CapacityComparisonBar
import com.amperepulse.battery.ui.components.Formatters
import com.amperepulse.battery.ui.components.InfoRow
import com.amperepulse.battery.ui.components.SectionCard
import com.amperepulse.battery.ui.components.TabularTextStyle
import com.amperepulse.battery.ui.theme.PulseColors
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun HealthScreen(
    state: MonitorUiState,
    onEditDesignCapacity: () -> Unit,
    modifier: Modifier = Modifier
) {
    val health = state.healthSummary
    val healthPct = health.healthPercent
    val accent = when {
        healthPct == null -> PulseColors.InfoBlue
        healthPct >= 88.0 -> PulseColors.HealthGood
        healthPct >= 75.0 -> PulseColors.HealthWarn
        else -> PulseColors.HealthBad
    }
    val statusText = when {
        healthPct == null -> "Đang thu thập dữ liệu đo"
        healthPct >= 90.0 -> "Pin rất tốt"
        healthPct >= 80.0 -> "Pin còn tốt"
        healthPct >= 70.0 -> "Pin bắt đầu chai"
        else -> "Nên kiểm tra / thay pin"
    }

    val activeCharge = state.activeSession?.takeIf { it.type == SessionType.CHARGE }
    val activeEstimate = activeCharge?.let {
        BatteryMath.estimateCapacityFromCharge(it.totalMah, it.deltaPercent)
    }

    val qualifyingSessions = state.sessionHistory.filter {
        it.type == SessionType.CHARGE && it.estimatedCapacityMah != null
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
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
                            imageVector = Icons.Rounded.HealthAndSafety,
                            contentDescription = null,
                            tint = accent
                        )
                        Text(
                            text = "Sức khỏe pin",
                            style = MaterialTheme.typography.titleLarge,
                            color = PulseColors.TextPrimary
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = accent.copy(alpha = 0.15f)
                    ) {
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelMedium.copy(
                                color = accent,
                                fontWeight = FontWeight.SemiBold
                            ),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Text(
                        text = healthPct?.let { "${it.roundToInt()}%" } ?: "--%",
                        style = TabularTextStyle.copy(
                            fontSize = 46.sp,
                            fontWeight = FontWeight.Bold,
                            color = accent
                        )
                    )
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "Độ chai ước tính",
                            style = MaterialTheme.typography.labelMedium,
                            color = PulseColors.TextSecondary
                        )
                        Text(
                            text = health.wearPercent?.let {
                                String.format(Locale.US, "%.1f%%", it)
                            } ?: "--",
                            style = TabularTextStyle.copy(
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PulseColors.TextPrimary
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                CapacityComparisonBar(
                    estimatedMah = health.estimatedCapacityMah,
                    designMah = health.designCapacityMah,
                    accentColor = accent
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Dung lượng thiết kế: ${Formatters.mahInt(health.designCapacityMah)}",
                            style = TabularTextStyle.copy(
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PulseColors.TextPrimary
                            )
                        )
                        Text(
                            text = "Nguồn: ${if (state.settings.designCapacityMahOverride != null) "Tùy chỉnh thủ công" else state.hardwareDesignCapacitySource}",
                            style = MaterialTheme.typography.labelMedium,
                            color = PulseColors.TextMuted
                        )
                    }
                    IconButton(onClick = onEditDesignCapacity) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Chỉnh dung lượng thiết kế",
                            tint = PulseColors.InfoBlue
                        )
                    }
                }

                InfoRow(
                    "Số phiên sạc đạt chuẩn (>= 15%)",
                    "${health.qualifyingSessionCount} phiên"
                )
                InfoRow(
                    "Tổng chu kỳ sạc đã ghi nhận",
                    String.format(Locale.US, "%.2f chu kỳ", health.totalCyclesEstimated)
                )
            }
        }

        if (activeCharge != null) {
            item {
                SectionCard(borderColor = PulseColors.ChargeGreen.copy(alpha = 0.5f)) {
                    Text(
                        text = "Phiên sạc đang diễn ra (+${activeCharge.deltaPercent}%)",
                        style = MaterialTheme.typography.titleMedium,
                        color = PulseColors.ChargeGreen
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    if (activeEstimate != null) {
                        val livePct = ((activeEstimate / health.designCapacityMah) * 100.0).roundToInt()
                        Text(
                            text = "Ước tính trực tiếp từ phiên này: ${Formatters.mah(activeEstimate)} (~$livePct% sức khỏe). Sẽ tự động lưu vào thống kê khi rút sạc.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = PulseColors.TextPrimary
                        )
                    } else {
                        Text(
                            text = "Cần sạc thêm ít nhất ${15 - activeCharge.deltaPercent}% nữa (tổng >= 15%) để phiên này đủ điều kiện tính sức khỏe pin chính xác.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = PulseColors.TextSecondary
                        )
                    }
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
                        imageVector = Icons.Rounded.Memory,
                        contentDescription = null,
                        tint = PulseColors.InfoBlue
                    )
                    Text(
                        text = "Chỉ số phần cứng (Charge Counter)",
                        style = MaterialTheme.typography.titleMedium,
                        color = PulseColors.TextPrimary
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                val hwEst = health.hardwareCounterEstimatedMah
                InfoRow(
                    "Ước tính theo thanh ghi BMS",
                    hwEst?.let { Formatters.mah(it) } ?: "Thiết bị không hỗ trợ",
                    PulseColors.InfoBlue
                )
                InfoRow(
                    "Sức khỏe phần cứng Android",
                    state.latestSample?.healthStatus?.labelVi ?: "--"
                )
                InfoRow(
                    "Công nghệ pin",
                    state.latestSample?.technology ?: "--"
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Lưu ý: Giống AccuBattery, phép đo chính xác nhất dựa trên tích phân dòng điện thực tế (mAh) qua các phiên sạc từ 15% trở lên, đặc biệt là sạc từ dưới 15% lên 80–100%.",
                    style = MaterialTheme.typography.labelMedium,
                    color = PulseColors.TextMuted
                )
            }
        }

        if (qualifyingSessions.isNotEmpty()) {
            item {
                Text(
                    text = "Các phiên sạc dùng để tính sức khỏe",
                    style = MaterialTheme.typography.titleMedium,
                    color = PulseColors.TextPrimary,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            items(qualifyingSessions.take(15), key = { it.id }) { rec ->
                val est = rec.estimatedCapacityMah ?: 0.0
                val recHealth = ((est / health.designCapacityMah) * 100.0).roundToInt()
                SectionCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "${rec.startLevelPct}% → ${rec.endLevelPct}% (+${rec.deltaPercent}%)",
                                style = TabularTextStyle.copy(
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PulseColors.ChargeGreen
                                )
                            )
                            Text(
                                text = Formatters.dateTime(rec.endTimeMs),
                                style = MaterialTheme.typography.labelMedium,
                                color = PulseColors.TextMuted
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = Formatters.mah(est),
                                style = TabularTextStyle.copy(
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = PulseColors.TextPrimary
                                )
                            )
                            Text(
                                text = "$recHealth% sức khỏe • Đã nạp ${Formatters.mah(rec.mahAmount)}",
                                style = TabularTextStyle.copy(
                                    fontSize = 12.sp,
                                    color = PulseColors.TextSecondary
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}
