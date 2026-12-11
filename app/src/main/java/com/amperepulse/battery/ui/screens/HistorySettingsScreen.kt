package com.amperepulse.battery.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.amperepulse.battery.domain.AppSettings
import com.amperepulse.battery.domain.BatterySessionRecord
import com.amperepulse.battery.domain.MonitorUiState
import com.amperepulse.battery.domain.PolarityMode
import com.amperepulse.battery.domain.SessionType
import com.amperepulse.battery.domain.UnitMode
import com.amperepulse.battery.service.BatteryNotificationHelper
import com.amperepulse.battery.ui.components.Formatters
import com.amperepulse.battery.ui.components.InfoRow
import com.amperepulse.battery.ui.components.SectionCard
import com.amperepulse.battery.ui.components.TabularTextStyle
import com.amperepulse.battery.ui.theme.PulseColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HistorySettingsScreen(
    state: MonitorUiState,
    hasNotificationPermission: Boolean,
    notificationDiagnostics: BatteryNotificationHelper.NotificationDiagnostics,
    onRequestNotificationPermission: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenChannelSettings: (String) -> Unit,
    onToggleForegroundService: (Boolean) -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onEditDesignCapacity: () -> Unit,
    onExportCsv: () -> Unit,
    onClearHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedSubTab by remember { mutableIntStateOf(0) }
    var showClearConfirm by remember { mutableStateOf(false) }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = PulseColors.SurfaceCard,
            title = { Text("Xóa toàn bộ lịch sử?", color = PulseColors.TextPrimary) },
            text = {
                Text(
                    "Thao tác này sẽ xóa các phiên sạc/xả đã lưu và đặt lại ước tính sức khỏe pin dựa trên phiên.",
                    color = PulseColors.TextSecondary
                )
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("Hủy", color = PulseColors.TextSecondary)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showClearConfirm = false
                    onClearHistory()
                }) {
                    Text("Xóa", color = PulseColors.HealthBad)
                }
            }
        )
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SubTabChip(
                text = "Cài đặt & Cảm biến",
                selected = selectedSubTab == 0,
                onClick = { selectedSubTab = 0 },
                modifier = Modifier.weight(1f)
            )
            SubTabChip(
                text = "Lịch sử (${state.sessionHistory.size})",
                selected = selectedSubTab == 1,
                onClick = { selectedSubTab = 1 },
                modifier = Modifier.weight(1f)
            )
        }

        if (selectedSubTab == 0) {
            SettingsAndDiagnosticsTab(
                state = state,
                hasNotificationPermission = hasNotificationPermission,
                notificationDiagnostics = notificationDiagnostics,
                onRequestNotificationPermission = onRequestNotificationPermission,
                onOpenNotificationSettings = onOpenNotificationSettings,
                onOpenChannelSettings = onOpenChannelSettings,
                onToggleForegroundService = onToggleForegroundService,
                onUpdateSettings = onUpdateSettings,
                onEditDesignCapacity = onEditDesignCapacity
            )
        } else {
            SessionHistoryTab(
                sessions = state.sessionHistory,
                onExportCsv = onExportCsv,
                onRequestClear = { showClearConfirm = true }
            )
        }
    }
}

@Composable
private fun SubTabChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) PulseColors.ChargeGreenDim else PulseColors.SurfaceCard,
        border = BorderStroke(
            1.dp,
            if (selected) PulseColors.ChargeGreen else PulseColors.CardBorder
        )
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) PulseColors.ChargeGreen else PulseColors.TextSecondary
            ),
            modifier = Modifier
                .padding(vertical = 10.dp, horizontal = 12.dp)
                .fillMaxWidth(),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsAndDiagnosticsTab(
    state: MonitorUiState,
    hasNotificationPermission: Boolean,
    notificationDiagnostics: BatteryNotificationHelper.NotificationDiagnostics,
    onRequestNotificationPermission: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenChannelSettings: (String) -> Unit,
    onToggleForegroundService: (Boolean) -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onEditDesignCapacity: () -> Unit
) {
    val settings = state.settings
    val sample = state.latestSample

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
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
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Notifications,
                            contentDescription = null,
                            tint = PulseColors.ChargeGreen
                        )
                        Column {
                            Text(
                                text = "Dòng sạc trên thanh trạng thái",
                                style = MaterialTheme.typography.titleMedium,
                                color = PulseColors.TextPrimary
                            )
                            Text(
                                text = "Chỉ hiển thị khi cắm sạc; tự động ẩn khi rút sạc",
                                style = MaterialTheme.typography.labelMedium,
                                color = PulseColors.TextSecondary
                            )
                        }
                    }
                    Switch(
                        checked = settings.foregroundMonitorEnabled,
                        onCheckedChange = onToggleForegroundService,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = PulseColors.Background,
                            checkedTrackColor = PulseColors.ChargeGreen
                        )
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Tốc độ mạng trên thanh trạng thái",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = PulseColors.TextPrimary
                        )
                        Text(
                            text = "Hiển thị tốc độ tải xuống/lên thời gian thực",
                            style = MaterialTheme.typography.labelMedium,
                            color = PulseColors.TextSecondary
                        )
                    }
                    Switch(
                        checked = settings.networkSpeedNotificationEnabled,
                        onCheckedChange = { enabled ->
                            onUpdateSettings { it.copy(networkSpeedNotificationEnabled = enabled) }
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = PulseColors.Background,
                            checkedTrackColor = PulseColors.InfoBlue
                        )
                    )
                }

                if (!hasNotificationPermission) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = onRequestNotificationPermission,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PulseColors.InfoBlue,
                            contentColor = PulseColors.Background
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Cấp quyền thông báo để hiển thị trên thanh trạng thái")
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                val serviceStatus = if (state.isServiceRunning) "Đang chạy" else "Đang dừng"
                val netChLabel = if (notificationDiagnostics.networkChannelSilent) "Bị ẩn/Im lặng" else "Báo hiệu (Hiện icon)"
                val chgChLabel = if (notificationDiagnostics.chargingChannelSilent) "Bị ẩn/Im lặng" else "Báo hiệu (Hiện icon)"
                Text(
                    text = "Dịch vụ nền: $serviceStatus • Kênh mạng: $netChLabel • Kênh sạc: $chgChLabel",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (notificationDiagnostics.networkChannelSilent || notificationDiagnostics.chargingChannelSilent || state.lastServiceError != null) {
                        PulseColors.DischargeAmber
                    } else {
                        PulseColors.TextSecondary
                    }
                )
                if (state.lastServiceError != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Lỗi gần nhất: ${state.lastServiceError}",
                        style = MaterialTheme.typography.labelMedium,
                        color = PulseColors.HealthBad
                    )
                }
                if (notificationDiagnostics.networkChannelSilent || notificationDiagnostics.chargingChannelSilent) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onOpenChannelSettings(BatteryNotificationHelper.CHANNEL_NETWORK_SPEED) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Kênh mạng", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = { onOpenChannelSettings(BatteryNotificationHelper.CHANNEL_LIVE_MONITOR) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Kênh sạc", fontSize = 12.sp)
                        }
                    }
                } else {
                    Spacer(modifier = Modifier.height(4.dp))
                    TextButton(
                        onClick = onOpenNotificationSettings,
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        Text(
                            text = "Mở cài đặt thông báo hệ thống",
                            style = MaterialTheme.typography.labelMedium,
                            color = PulseColors.InfoBlue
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
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = null,
                        tint = PulseColors.InfoBlue
                    )
                    Text(
                        text = "Hiệu chuẩn & Cảm biến dòng điện",
                        style = MaterialTheme.typography.titleMedium,
                        color = PulseColors.TextPrimary
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onEditDesignCapacity)
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Dung lượng thiết kế",
                            style = MaterialTheme.typography.bodyMedium,
                            color = PulseColors.TextPrimary
                        )
                        Text(
                            text = "Chạm để chỉnh sửa cho đúng thông số máy",
                            style = MaterialTheme.typography.labelMedium,
                            color = PulseColors.TextMuted
                        )
                    }
                    Text(
                        text = Formatters.mahInt(state.healthSummary.designCapacityMah),
                        style = TabularTextStyle.copy(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = PulseColors.InfoBlue
                        )
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Chế độ Pin kép (2 Cell • x2)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = PulseColors.TextPrimary
                        )
                        Text(
                            text = "Bật nếu máy sạc siêu nhanh 67W–120W chỉ báo nửa dòng",
                            style = MaterialTheme.typography.labelMedium,
                            color = PulseColors.TextMuted
                        )
                    }
                    Switch(
                        checked = settings.dualCellMultiplier == 2,
                        onCheckedChange = { checked ->
                            onUpdateSettings { it.copy(dualCellMultiplier = if (checked) 2 else 1) }
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = PulseColors.Background,
                            checkedTrackColor = PulseColors.ChargeGreen
                        )
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = "Chiều dấu dòng điện (Polarity)",
                    style = MaterialTheme.typography.labelMedium,
                    color = PulseColors.TextSecondary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    PolarityMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.polarityMode == mode,
                            onClick = { onUpdateSettings { it.copy(polarityMode = mode) } },
                            label = { Text(mode.labelVi, fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = PulseColors.ChargeGreenDim,
                                selectedLabelColor = PulseColors.ChargeGreen
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "Đơn vị cảm biến",
                    style = MaterialTheme.typography.labelMedium,
                    color = PulseColors.TextSecondary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    UnitMode.entries.forEach { unit ->
                        FilterChip(
                            selected = settings.unitMode == unit,
                            onClick = { onUpdateSettings { it.copy(unitMode = unit) } },
                            label = { Text(unit.labelVi, fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = PulseColors.InfoBlueDim,
                                selectedLabelColor = PulseColors.InfoBlue
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "Chu kỳ lấy mẫu",
                    style = MaterialTheme.typography.labelMedium,
                    color = PulseColors.TextSecondary
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    listOf(1000L to "1 giây", 2000L to "2 giây", 5000L to "5 giây").forEach { (ms, label) ->
                        FilterChip(
                            selected = settings.sampleIntervalMs == ms,
                            onClick = { onUpdateSettings { it.copy(sampleIntervalMs = ms) } },
                            label = { Text(label, fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = PulseColors.ChargeGreenDim,
                                selectedLabelColor = PulseColors.ChargeGreen
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Âm thanh khi đạt ngưỡng sạc",
                        style = MaterialTheme.typography.bodyMedium,
                        color = PulseColors.TextPrimary
                    )
                    Switch(
                        checked = settings.chargeAlarmSound,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(chargeAlarmSound = v) } }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Rung khi đạt ngưỡng sạc",
                        style = MaterialTheme.typography.bodyMedium,
                        color = PulseColors.TextPrimary
                    )
                    Switch(
                        checked = settings.chargeAlarmVibrate,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(chargeAlarmVibrate = v) } }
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
                        imageVector = Icons.Rounded.Sensors,
                        contentDescription = null,
                        tint = PulseColors.PurpleAccent
                    )
                    Text(
                        text = "Chẩn đoán cảm biến phần cứng",
                        style = MaterialTheme.typography.titleMedium,
                        color = PulseColors.TextPrimary
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))

                InfoRow(
                    "CURRENT_NOW (gốc)",
                    sample?.let {
                        if (it.rawCurrentNow == Int.MIN_VALUE) "Không hỗ trợ" else "${it.rawCurrentNow}"
                    } ?: "--"
                )
                InfoRow(
                    "CURRENT_AVERAGE (gốc)",
                    sample?.let {
                        if (it.rawCurrentAvg == Int.MIN_VALUE) "Không hỗ trợ" else "${it.rawCurrentAvg}"
                    } ?: "--"
                )
                InfoRow(
                    "CHARGE_COUNTER",
                    sample?.let {
                        if (it.chargeCounterUah <= 0L) "Không hỗ trợ" else "${it.chargeCounterUah} µAh"
                    } ?: "--"
                )
                InfoRow(
                    "Sysfs current_now",
                    sample?.sysfsCurrentNowRaw ?: "SELinux chặn / N/A"
                )
                InfoRow(
                    "Đảo dấu tự động",
                    when (state.calibration.detectedInvertedPolarity) {
                        true -> "Có (Kernel đảo dấu)"
                        false -> "Không (Chuẩn AOSP)"
                        null -> "Đang dò..."
                    }
                )
                InfoRow(
                    "Đơn vị phát hiện",
                    when (state.calibration.detectedIsMilliAmperes) {
                        true -> "mA trực tiếp"
                        false -> "µA (chia 1000)"
                        null -> "Mặc định µA"
                    }
                )
                InfoRow("Công nghệ pin", sample?.technology ?: "--")
                InfoRow("Trạng thái phần cứng", sample?.healthStatus?.labelVi ?: "--")
            }
        }
    }
}

@Composable
private fun SessionHistoryTab(
    sessions: List<BatterySessionRecord>,
    onExportCsv: () -> Unit,
    onRequestClear: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onExportCsv,
                    enabled = sessions.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, PulseColors.InfoBlue)
                ) {
                    Icon(Icons.Rounded.FileDownload, contentDescription = null, tint = PulseColors.InfoBlue)
                    Spacer(modifier = Modifier.padding(4.dp))
                    Text("Xuất CSV", color = PulseColors.InfoBlue)
                }
                OutlinedButton(
                    onClick = onRequestClear,
                    enabled = sessions.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, PulseColors.HealthBad.copy(alpha = 0.7f))
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = PulseColors.HealthBad)
                    Spacer(modifier = Modifier.padding(4.dp))
                    Text("Xóa lịch sử", color = PulseColors.HealthBad)
                }
            }
        }

        if (sessions.isEmpty()) {
            item {
                SectionCard {
                    Text(
                        text = "Chưa có phiên nào được lưu",
                        style = MaterialTheme.typography.titleMedium,
                        color = PulseColors.TextPrimary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Mỗi khi bạn cắm sạc hoặc rút sạc (kéo dài từ 20 giây trở lên hoặc thay đổi >= 1% pin), phiên sẽ tự động được lưu lại tại đây.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = PulseColors.TextSecondary
                    )
                }
            }
        } else {
            items(sessions, key = { it.id }) { item ->
                val isCharge = item.type == SessionType.CHARGE
                val accent = if (isCharge) PulseColors.ChargeGreen else PulseColors.DischargeAmber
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
                                imageVector = if (isCharge) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryStd,
                                contentDescription = null,
                                tint = accent
                            )
                            Column {
                                Text(
                                    text = if (isCharge) {
                                        "Sạc ${item.startLevelPct}% → ${item.endLevelPct}% (+${item.deltaPercent}%)"
                                    } else {
                                        "Xả ${item.startLevelPct}% → ${item.endLevelPct}% (-${item.deltaPercent}%)"
                                    },
                                    style = TabularTextStyle.copy(
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = accent
                                    )
                                )
                                Text(
                                    text = "${Formatters.dateTime(item.startTimeMs)} • ${Formatters.durationMs(item.durationMs)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = PulseColors.TextMuted
                                )
                            }
                        }
                        Text(
                            text = Formatters.mah(item.mahAmount),
                            style = TabularTextStyle.copy(
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = PulseColors.TextPrimary
                            )
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "TB: ${Formatters.absMa(item.avgCurrentMa)}",
                            style = TabularTextStyle.copy(fontSize = 12.sp, color = PulseColors.TextSecondary)
                        )
                        Text(
                            text = "Đỉnh: ${Formatters.watts(item.peakPowerWatts)}",
                            style = TabularTextStyle.copy(fontSize = 12.sp, color = PulseColors.TextSecondary)
                        )
                        Text(
                            text = "Max: ${Formatters.tempC(item.maxTempC)}",
                            style = TabularTextStyle.copy(fontSize = 12.sp, color = PulseColors.TextSecondary)
                        )
                    }
                }
            }
        }
    }
}
