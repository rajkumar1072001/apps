package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.AmountParser
import com.example.data.DateHelpers
import com.example.data.NotificationLog
import com.example.data.ReminderCategory
import com.example.data.ReminderItem
import com.example.data.SavingsCategory
import com.example.data.SavingsEntry
import com.example.data.SpeechLocaleOption
import com.example.data.UserSettings
import com.example.service.NotificationReplyCache

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavingEntrySheet(
    editing: SavingsEntry?,
    currencySymbol: String,
    onDismiss: () -> Unit,
    onConfirm: (amount: Long, category: SavingsCategory, note: String, dateKey: String) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var amountText by remember { mutableStateOf(if (editing != null) editing.amount.toString() else "") }
    var category by remember { mutableStateOf(editing?.categoryEnum ?: SavingsCategory.DAILY_JAR) }
    var note by remember { mutableStateOf(editing?.note.orEmpty()) }
    var errorText by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = if (editing == null) "Log daily saving" else "Edit saving",
                style = MaterialTheme.typography.headlineSmall,
            )
            OutlinedTextField(
                value = amountText,
                onValueChange = {
                    amountText = it.filter { ch -> ch.isDigit() }.take(7)
                    errorText = null
                },
                label = { Text("Amount ($currencySymbol)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                isError = errorText != null,
                supportingText = errorText?.let { { Text(it) } },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("saving_amount_input"),
            )
            Text("Category", style = MaterialTheme.typography.labelLarge)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SavingsCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = category == cat,
                        onClick = { category = cat },
                        label = { Text(cat.label) },
                    )
                }
            }
            OutlinedTextField(
                value = note,
                onValueChange = { note = it.take(200) },
                label = { Text("Note (optional)") },
                placeholder = { Text("e.g., Skipped evening snack") },
                maxLines = 2,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("saving_note_input"),
            )
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f),
                ) { Text("Cancel") }
                Button(
                    onClick = {
                        val parsed = amountText.toLongOrNull() ?: 0L
                        if (parsed !in 1L..10_000_000L) {
                            errorText = "Enter an amount of at least 1."
                            return@Button
                        }
                        onConfirm(parsed, category, note, editing?.dateKey ?: DateHelpers.todayKey())
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("saving_submit_button"),
                ) { Text("Save") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReminderEditorSheet(
    editing: ReminderItem?,
    onDismiss: () -> Unit,
    onConfirm: (
        title: String,
        message: String,
        category: ReminderCategory,
        hour: Int,
        minute: Int,
        enabled: Boolean,
        allowQuickReply: Boolean,
        daysMask: Long,
    ) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var title by remember { mutableStateOf(editing?.title.orEmpty()) }
    var message by remember { mutableStateOf(editing?.message.orEmpty()) }
    var category by remember { mutableStateOf(editing?.categoryEnum ?: ReminderCategory.SAVINGS) }
    var allowReply by remember { mutableStateOf(editing?.allowQuickReply ?: true) }
    var daysMask by remember { mutableLongStateOf(editing?.daysMask ?: 127L) }
    var errorText by remember { mutableStateOf<String?>(null) }

    val timeState = rememberTimePickerState(
        initialHour = editing?.hour?.toInt() ?: 21,
        initialMinute = editing?.minute?.toInt() ?: 0,
        is24Hour = false,
    )
    val dayLabels = listOf("M", "T", "W", "T", "F", "S", "S")

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = if (editing == null) "New daily reminder" else "Edit reminder",
                style = MaterialTheme.typography.headlineSmall,
            )
            OutlinedTextField(
                value = title,
                onValueChange = {
                    title = it.take(80)
                    errorText = null
                },
                label = { Text("Title") },
                placeholder = { Text("e.g., Nightly Savings Check") },
                singleLine = true,
                isError = errorText != null,
                supportingText = errorText?.let { { Text(it) } },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("reminder_title_input"),
            )
            OutlinedTextField(
                value = message,
                onValueChange = { message = it.take(200) },
                label = { Text("Notification message") },
                placeholder = { Text("Reply here with today's saved amount") },
                maxLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
            Text("Category", style = MaterialTheme.typography.labelLarge)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ReminderCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = category == cat,
                        onClick = { category = cat },
                        label = { Text(cat.label) },
                    )
                }
            }
            Text("Time", style = MaterialTheme.typography.labelLarge)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
            ) {
                TimePicker(state = timeState)
            }
            Text("Repeat days", style = MaterialTheme.typography.labelLarge)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                dayLabels.forEachIndexed { index, label ->
                    val bit = 1L shl index
                    val selected = (daysMask and bit) != 0L
                    FilterChip(
                        selected = selected,
                        onClick = {
                            val updated = daysMask xor bit
                            daysMask = if (updated == 0L) bit else updated
                        },
                        label = { Text(label) },
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Quick reply in notification", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Write amounts or notes directly from the notification shade",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = allowReply, onCheckedChange = { allowReply = it })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f),
                ) { Text("Cancel") }
                Button(
                    onClick = {
                        if (title.trim().isEmpty()) {
                            errorText = "Please enter a title."
                            return@Button
                        }
                        onConfirm(
                            title.trim(),
                            message.trim(),
                            category,
                            timeState.hour,
                            timeState.minute,
                            editing?.enabled ?: true,
                            allowReply,
                            daysMask.coerceIn(1L, 127L),
                        )
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("reminder_submit_button"),
                ) { Text("Save") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlertNoteSheet(
    alert: NotificationLog?,
    onDismiss: () -> Unit,
    onSaveExisting: (alert: NotificationLog, note: String, sendReply: Boolean) -> Unit,
    onCreateManual: (title: String, note: String, detectedAmount: Long) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var titleText by remember { mutableStateOf(alert?.title.orEmpty()) }
    var noteText by remember { mutableStateOf(alert?.userNote.orEmpty()) }
    val canDirectReply = remember(alert) {
        alert != null && NotificationReplyCache.canReply(alert.packageName, alert.title)
    }
    var sendBack by remember { mutableStateOf(canDirectReply) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = if (alert == null) "Write quick note" else if (canDirectReply) "Reply & save note" else "Write note on alert",
                style = MaterialTheme.typography.headlineSmall,
            )
            if (alert == null) {
                OutlinedTextField(
                    value = titleText,
                    onValueChange = { titleText = it.take(120) },
                    label = { Text("Title") },
                    placeholder = { Text("e.g., Grocery bill paid") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Text(
                    text = "${alert.appName}: ${alert.body.ifBlank { alert.title }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OutlinedTextField(
                value = noteText,
                onValueChange = { noteText = it.take(500) },
                label = { Text(if (canDirectReply) "Reply message / note" else "Your note") },
                placeholder = { Text("Write a reply or savings memo (e.g., 200 saved)") },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("alert_note_input"),
            )
            if (canDirectReply) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Send reply directly to ${alert?.appName}", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = sendBack, onCheckedChange = { sendBack = it })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f),
                ) { Text("Cancel") }
                Button(
                    onClick = {
                        if (alert != null) {
                            onSaveExisting(alert, noteText.trim(), sendBack && canDirectReply)
                        } else {
                            val parsedAmt = AmountParser.extractReplyAmount("$titleText $noteText")
                            onCreateManual(titleText.trim(), noteText.trim(), parsedAmt)
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("alert_note_submit"),
                ) { Text(if (sendBack && canDirectReply) "Send & Save" else "Save") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    settings: UserSettings,
    userEmail: String?,
    onDismiss: () -> Unit,
    onSave: (
        displayName: String,
        dailyTarget: Long,
        monthlyGoal: Long,
        currencySymbol: String,
        speechLanguage: String,
        autoReadAlerts: Boolean,
        captureUpiOnly: Boolean,
    ) -> Unit,
    onSignOut: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var displayName by remember { mutableStateOf(settings.displayName) }
    var dailyTarget by remember { mutableStateOf(settings.dailyTarget.toString()) }
    var monthlyGoal by remember { mutableStateOf(settings.monthlyGoal.toString()) }
    var currencySymbol by remember { mutableStateOf(settings.currencySymbol) }
    var speechLocale by remember { mutableStateOf(SpeechLocaleOption.fromTag(settings.speechLanguage)) }
    var autoRead by remember { mutableStateOf(settings.autoReadAlerts) }
    var upiOnly by remember { mutableStateOf(settings.captureUpiOnly) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Settings & Account", style = MaterialTheme.typography.headlineSmall)
            if (!userEmail.isNullOrBlank()) {
                Text(
                    text = "Signed in as $userEmail",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OutlinedTextField(
                value = displayName,
                onValueChange = { displayName = it.take(80) },
                label = { Text("Display name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = dailyTarget,
                    onValueChange = { dailyTarget = it.filter(Char::isDigit).take(7) },
                    label = { Text("Daily target") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = monthlyGoal,
                    onValueChange = { monthlyGoal = it.filter(Char::isDigit).take(9) },
                    label = { Text("Monthly goal") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }
            Text("Currency", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("₹", "$", "€", "£").forEach { sym ->
                    FilterChip(
                        selected = currencySymbol == sym,
                        onClick = { currencySymbol = sym },
                        label = { Text(sym) },
                    )
                }
            }
            Text("Read-aloud voice language", style = MaterialTheme.typography.labelLarge)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SpeechLocaleOption.entries.forEach { opt ->
                    FilterChip(
                        selected = speechLocale == opt,
                        onClick = { speechLocale = opt },
                        label = { Text(opt.label) },
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Auto-read incoming alerts", style = MaterialTheme.typography.bodyMedium)
                Switch(checked = autoRead, onCheckedChange = { autoRead = it })
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Capture UPI / bank alerts only", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Skip chat/social notifications in the Alerts reader",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = upiOnly, onCheckedChange = { upiOnly = it })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f),
                ) { Text("Cancel") }
                Button(
                    onClick = {
                        onSave(
                            displayName.trim(),
                            dailyTarget.toLongOrNull()?.coerceAtLeast(1L) ?: 200L,
                            monthlyGoal.toLongOrNull()?.coerceAtLeast(1L) ?: 6000L,
                            currencySymbol,
                            speechLocale.tag,
                            autoRead,
                            upiOnly,
                        )
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("settings_save_button"),
                ) { Text("Save") }
            }
            HorizontalDivider()
            TextButton(
                onClick = onSignOut,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sign_out_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Logout,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
                Spacer(Modifier.width(8.dp))
                Text("Sign out", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}
