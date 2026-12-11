package com.amperepulse.battery.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.amperepulse.battery.ui.theme.PulseColors

@Composable
fun DesignCapacityDialog(
    currentMah: Int,
    detectedMah: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int?) -> Unit
) {
    var input by remember(currentMah) { mutableStateOf(currentMah.toString()) }
    val parsed = input.trim().toIntOrNull()
    val isValid = parsed != null && parsed in 500..25_000

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PulseColors.SurfaceCard,
        title = {
            Text(
                text = "Dung lượng pin thiết kế (mAh)",
                color = PulseColors.TextPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Nhập dung lượng chuẩn theo thông số nhà sản xuất (ví dụ: 4500 hoặc 5000 mAh). Tự động phát hiện: $detectedMah mAh.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = PulseColors.TextSecondary
                )
                OutlinedTextField(
                    value = input,
                    onValueChange = { text ->
                        if (text.length <= 5 && text.all { it.isDigit() }) {
                            input = text
                        }
                    },
                    label = { Text("Dung lượng (mAh)") },
                    singleLine = true,
                    isError = input.isNotEmpty() && !isValid,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { onConfirm(null) }) {
                    Text("Tự động", color = PulseColors.InfoBlue)
                }
                TextButton(onClick = onDismiss) {
                    Text("Hủy", color = PulseColors.TextSecondary)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = isValid,
                onClick = { if (isValid) onConfirm(parsed) }
            ) {
                Text("Lưu", color = PulseColors.ChargeGreen)
            }
        }
    )
}
