package com.amperepulse.battery.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.SignalWifiOff
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.amperepulse.battery.domain.AppSettings
import com.amperepulse.battery.domain.DailyNetworkUsage
import com.amperepulse.battery.domain.MonitorUiState
import com.amperepulse.battery.domain.NetworkConnectionType
import com.amperepulse.battery.domain.NetworkMath
import com.amperepulse.battery.domain.NetworkSpeedUnit
import com.amperepulse.battery.service.BatteryNotificationHelper
import com.amperepulse.battery.ui.components.RealtimeNetworkChart
import com.amperepulse.battery.ui.components.SectionCard
import com.amperepulse.battery.ui.components.TabularTextStyle
import com.amperepulse.battery.ui.components.TelemetryMetricTile
import com.amperepulse.battery.ui.theme.PulseColors

@Composable
fun NetworkScreen(
    state: MonitorUiState,
    hasNotificationPermission: Boolean,
    notificationDiagnostics: BatteryNotificationHelper.NotificationDiagnostics,
    onRequestNotificationPermission: () -> Unit,
    onOpenChannelSettings: (String) -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onRefreshUsageStats: () -> Unit,
    onClearTodayNetworkUsage: () -> Unit,
    onClearNetworkHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val net = state.networkState
    val sample = net.latestSample
    val unit = state.settings.networkSpeedUnit

    val totalBps = sample?.totalBytesPerSec ?: 0.0
    val dlBps = sample?.downloadBytesPerSec ?: 0.0
    val ulBps = sample?.uploadBytesPerSec ?: 0.0
    val connType = sample?.connectionType ?: NetworkConnectionType.NONE

    val (connIcon, connAccent) = when (connType) {
        NetworkConnectionType.WIFI -> Icons.Rounded.Wifi to PulseColors.InfoBlue
        NetworkConnectionType.MOBILE -> Icons.Rounded.SignalCellularAlt to PulseColors.ChargeGreen
        NetworkConnectionType.ETHERNET -> Icons.Rounded.Router to PulseColors.InfoBlue
        NetworkConnectionType.NONE -> Icons.Rounded.SignalWifiOff to PulseColors.TextMuted
    }

    val (speedNum, speedSuffix) = NetworkMath.formatSpeedCompactParts(totalBps, unit)
    val todayStartMs = NetworkMath.dayStartMsFor(System.currentTimeMillis())

    var showClearConfirm by remember { mutableStateOf(false) }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = PulseColors.SurfaceCard,
            title = { Text("Đặt lại thống kê mạng?", color = PulseColors.TextPrimary) },
            text = {
                Text(
                    "Bạn có thể đặt lại riêng bộ đếm Hôm nay về 0 MB hoặc xóa toàn bộ thống kê đã lưu.",
                    color = PulseColors.TextSecondary
                )
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { showClearConfirm = false }) {
                        Text("Hủy", color = PulseColors.TextSecondary)
                    }
                    TextButton(onClick = {
                        showClearConfirm = false
                        onClearTodayNetworkUsage()
                    }) {
                        Text("Đặt lại hôm nay", color = PulseColors.InfoBlue)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showClearConfirm = false
                    onClearNetworkHistory()
                }) {
                    Text("Xóa tất cả", color = PulseColors.HealthBad)
                }
            }
        )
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
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = connAccent.copy(alpha = 0.16f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = connIcon,
                                contentDescription = null,
                                tint = connAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = connType.labelVi,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    color = connAccent,
                                    fontWeight = FontWeight.SemiBold
                                )
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        NetworkSpeedUnit.entries.forEach { mode ->
                            val shortLabel = if (mode == NetworkSpeedUnit.BYTES_PER_SEC) "KB/s" else "Kbps"
                            FilterChip(
                                selected = unit == mode,
                                onClick = { onUpdateSettings { it.copy(networkSpeedUnit = mode) } },
                                label = { Text(shortLabel, fontSize = 11.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = PulseColors.InfoBlueDim,
                                    selectedLabelColor = PulseColors.InfoBlue
                                )
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Tốc độ mạng hiện tại",
                        style = MaterialTheme.typography.labelMedium,
                        color = PulseColors.TextSecondary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = speedNum,
                            style = TabularTextStyle.copy(
                                fontSize = 42.sp,
                                fontWeight = FontWeight.Bold,
                                color = PulseColors.TextPrimary
                            )
                        )
                        Text(
                            text = " $speedSuffix",
                            style = MaterialTheme.typography.titleMedium.copy(
                                color = PulseColors.InfoBlue,
                                fontWeight = FontWeight.Bold
                            ),
                            modifier = Modifier.padding(bottom = 7.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TelemetryMetricTile(
                        label = "Tải xuống (↓)",
                        value = NetworkMath.formatSpeed(dlBps, unit),
                        icon = Icons.Rounded.ArrowDownward,
                        accent = PulseColors.InfoBlue,
                        modifier = Modifier.weight(1f)
                    )
                    TelemetryMetricTile(
                        label = "Tải lên (↑)",
                        value = NetworkMath.formatSpeed(ulBps, unit),
                        icon = Icons.Rounded.ArrowUpward,
                        accent = PulseColors.PurpleAccent,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = PulseColors.CardBorder)
                Spacer(modifier = Modifier.height(8.dp))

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
                            imageVector = Icons.Rounded.NotificationsActive,
                            contentDescription = null,
                            tint = PulseColors.InfoBlue
                        )
                        Column {
                            Text(
                                text = "Hiển thị tốc độ trên thanh trạng thái",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = PulseColors.TextPrimary
                            )
                            Text(
                                text = "Cập nhật liên tục tốc độ KB/s, MB/s như Internet Speed Meter",
                                style = MaterialTheme.typography.labelMedium,
                                color = PulseColors.TextSecondary
                            )
                        }
                    }
                    Switch(
                        checked = state.settings.networkSpeedNotificationEnabled,
                        onCheckedChange = { enabled ->
                            onUpdateSettings { it.copy(networkSpeedNotificationEnabled = enabled) }
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = PulseColors.Background,
                            checkedTrackColor = PulseColors.InfoBlue
                        )
                    )
                }

                if (!hasNotificationPermission && state.settings.networkSpeedNotificationEnabled) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = onRequestNotificationPermission,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PulseColors.InfoBlue,
                            contentColor = PulseColors.Background
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Cấp quyền thông báo để hiện tốc độ mạng")
                    }
                } else if (state.settings.networkSpeedNotificationEnabled &&
                    (notificationDiagnostics.networkChannelSilent || state.lastServiceError != null || !state.isServiceRunning)
                ) {
                    Spacer(modifier = Modifier.height(8.dp))
                    val issueText = when {
                        state.lastServiceError != null -> "Lỗi dịch vụ thông báo: ${state.lastServiceError}"
                        !state.isServiceRunning -> "Dịch vụ thông báo nền chưa chạy. Chạm để kiểm tra cài đặt thông báo."
                        else -> "Kênh \"Tốc độ mạng thời gian thực\" đang bị đặt Im lặng/Tắt trong cài đặt hệ thống nên icon bị ẩn khỏi thanh trạng thái."
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = PulseColors.DischargeAmber.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, PulseColors.DischargeAmber.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = issueText,
                                style = MaterialTheme.typography.labelMedium,
                                color = PulseColors.DischargeAmber
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Button(
                                onClick = {
                                    onOpenChannelSettings(BatteryNotificationHelper.CHANNEL_NETWORK_SPEED)
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = PulseColors.DischargeAmber,
                                    contentColor = PulseColors.Background
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Mở cài đặt kênh Tốc độ mạng")
                            }
                        }
                    }
                }
            }
        }

        item {
            RealtimeNetworkChart(
                points = net.chartHistory,
                unit = unit
            )
        }

        if (!net.hasUsageAccessPermission) {
            item {
                SectionCard(borderColor = PulseColors.InfoBlue.copy(alpha = 0.5f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DataUsage,
                            contentDescription = null,
                            tint = PulseColors.InfoBlue
                        )
                        Text(
                            text = "Đồng bộ dữ liệu các ngày trước",
                            style = MaterialTheme.typography.titleMedium,
                            color = PulseColors.TextPrimary
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Ứng dụng đang tự đếm lưu lượng Di động & WiFi theo thời gian thực. Để hiển thị đầy đủ lịch sử các ngày trước trong tháng từ hệ thống Android, hãy cấp quyền Truy cập sử dụng (Usage Access).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = PulseColors.TextSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PulseColors.InfoBlue,
                            contentColor = PulseColors.Background
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Cấp quyền Truy cập sử dụng")
                    }
                }
            }
        }

        item {
            val today = net.todayUsage
            SectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Thống kê dữ liệu trong ngày",
                            style = MaterialTheme.typography.titleMedium,
                            color = PulseColors.TextPrimary
                        )
                        Text(
                            text = "Hôm nay: ${NetworkMath.formatDataBytes(today?.totalBytes ?: 0L)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = PulseColors.InfoBlue
                        )
                    }
                    Row {
                        IconButton(onClick = onRefreshUsageStats) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Làm mới thống kê",
                                tint = PulseColors.TextSecondary
                            )
                        }
                        IconButton(onClick = { showClearConfirm = true }) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Xóa thống kê",
                                tint = PulseColors.TextSecondary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Table header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(PulseColors.SurfaceElevated)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TableHeaderCell("Ngày", Modifier.weight(1.35f), TextAlign.Start)
                    TableHeaderCell("Di động", Modifier.weight(1f), TextAlign.End)
                    TableHeaderCell("WiFi", Modifier.weight(1f), TextAlign.End)
                    TableHeaderCell("Tổng", Modifier.weight(1f), TextAlign.End)
                }

                Spacer(modifier = Modifier.height(4.dp))

                val rows = net.dailyHistory
                if (rows.isEmpty()) {
                    Text(
                        text = "Chưa có dữ liệu thống kê.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = PulseColors.TextMuted,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    rows.forEachIndexed { index, record ->
                        val isToday = record.dayStartMs == todayStartMs
                        DailyUsageRow(
                            record = record,
                            isToday = isToday,
                            todayStartMs = todayStartMs
                        )
                        if (index < rows.lastIndex) {
                            HorizontalDivider(
                                color = PulseColors.CardBorder.copy(alpha = 0.55f),
                                thickness = 0.7.dp
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Monthly summary footer row (like "Tháng này" in Internet Speed Meter Lite)
                val month = net.thisMonthSummary
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = PulseColors.SurfaceElevated,
                    border = BorderStroke(1.dp, PulseColors.InfoBlue.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = month.monthLabel,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.Bold,
                                color = PulseColors.InfoBlue
                            ),
                            modifier = Modifier.weight(1.35f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        TableValueCell(
                            text = NetworkMath.formatDataBytes(month.mobileBytes),
                            color = PulseColors.ChargeGreen,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        TableValueCell(
                            text = NetworkMath.formatDataBytes(month.wifiBytes),
                            color = PulseColors.InfoBlue,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        TableValueCell(
                            text = NetworkMath.formatDataBytes(month.totalBytes),
                            color = PulseColors.TextPrimary,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TableHeaderCell(
    text: String,
    modifier: Modifier,
    align: TextAlign
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium.copy(
            fontWeight = FontWeight.Bold,
            color = PulseColors.TextSecondary
        ),
        textAlign = align,
        modifier = modifier,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun TableValueCell(
    text: String,
    color: Color,
    fontWeight: FontWeight = FontWeight.Medium,
    modifier: Modifier
) {
    Text(
        text = text,
        style = TabularTextStyle.copy(
            fontSize = 12.sp,
            fontWeight = fontWeight,
            color = color
        ),
        textAlign = TextAlign.End,
        modifier = modifier,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun DailyUsageRow(
    record: DailyNetworkUsage,
    isToday: Boolean,
    todayStartMs: Long
) {
    val rowBg = if (isToday) PulseColors.InfoBlueDim.copy(alpha = 0.14f) else Color.Transparent
    val label = NetworkMath.formatDayLabel(record.dayStartMs, todayStartMs)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBg)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = TabularTextStyle.copy(
                fontSize = 13.sp,
                fontWeight = if (isToday) FontWeight.Bold else FontWeight.Medium,
                color = if (isToday) PulseColors.InfoBlue else PulseColors.TextPrimary
            ),
            modifier = Modifier.weight(1.35f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        TableValueCell(
            text = NetworkMath.formatDataBytes(record.mobileBytes),
            color = if (record.mobileBytes > 0L) PulseColors.ChargeGreen else PulseColors.TextMuted,
            fontWeight = if (isToday) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.weight(1f)
        )
        TableValueCell(
            text = NetworkMath.formatDataBytes(record.wifiBytes),
            color = if (record.wifiBytes > 0L) PulseColors.InfoBlue else PulseColors.TextMuted,
            fontWeight = if (isToday) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.weight(1f)
        )
        TableValueCell(
            text = NetworkMath.formatDataBytes(record.totalBytes),
            color = if (isToday) PulseColors.TextPrimary else PulseColors.TextSecondary,
            fontWeight = if (isToday) FontWeight.Bold else FontWeight.SemiBold,
            modifier = Modifier.weight(1f)
        )
    }
}
