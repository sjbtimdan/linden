package org.sjbtimdan.linden.ui.entry

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDialog
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import org.sjbtimdan.linden.resources.Res
import org.sjbtimdan.linden.resources.common_ok
import org.sjbtimdan.linden.resources.entry_date_time_section
import org.sjbtimdan.linden.resources.entry_select_time
import org.sjbtimdan.linden.ui.DialogCancelButton
import kotlin.time.Instant

/** Date and time buttons with their picker dialogs, plus an optional trailing slot. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DateAndTimeButtons(
    createdAt: Instant,
    createdZone: TimeZone,
    onChange: (Instant) -> Unit,
    trailing: (@Composable FlowRowScope.() -> Unit)? = null,
) {
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }

    Text(
        text = stringResource(Res.string.entry_date_time_section),
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.padding(bottom = 8.dp),
    )
    FlowRow(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedButton(onClick = { showDatePicker = true }) {
            Text(formatDate(createdAt, createdZone))
        }
        OutlinedButton(onClick = { showTimePicker = true }) {
            Text(formatTime(createdAt, createdZone))
        }
        trailing?.invoke(this)
    }

    if (showDatePicker) {
        val local = createdAt.toLocalDateTime(createdZone)
        val initialUtcMillis = LocalDateTime(local.year, local.month.number, local.day, 0, 0)
            .toInstant(TimeZone.UTC)
            .toEpochMilliseconds()
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialUtcMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    val utcMillis = datePickerState.selectedDateMillis
                    if (utcMillis != null) {
                        onChange(combineDateAndTime(utcMillis, local.hour, local.minute, createdZone))
                    }
                    showDatePicker = false
                }) {
                    Text(stringResource(Res.string.common_ok))
                }
            },
            dismissButton = {
                DialogCancelButton(onDismiss = { showDatePicker = false })
            },
        ) {
            DatePicker(state = datePickerState)
        }
    }

    if (showTimePicker) {
        val local = createdAt.toLocalDateTime(createdZone)
        val timePickerState = rememberTimePickerState(
            initialHour = local.hour,
            initialMinute = local.minute,
            is24Hour = true,
        )
        TimePickerDialog(
            onDismissRequest = { showTimePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    val newInstant = LocalDateTime(
                        local.year,
                        local.month.number,
                        local.day,
                        timePickerState.hour,
                        timePickerState.minute,
                    ).toInstant(createdZone)
                    onChange(newInstant)
                    showTimePicker = false
                }) {
                    Text(stringResource(Res.string.common_ok))
                }
            },
            title = {
                Text(stringResource(Res.string.entry_select_time))
            },
            dismissButton = {
                DialogCancelButton(onDismiss = { showTimePicker = false })
            },
        ) {
            TimePicker(state = timePickerState)
        }
    }
}
