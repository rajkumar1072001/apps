package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Reply
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.DateHelpers
import com.example.data.NotificationKind
import com.example.data.NotificationLog
import com.example.data.SpeechLocaleOption
import com.example.data.UserSettings
import com.example.service.NotificationReplyCache
import com.example.ui.components.EmptyStateBlock
import com.example.ui.components.PermissionCalloutCard
import com.example.ui.theme.MintSuccess

@Composable
fun AlertsScreen(
    settings: UserSettings,
    alerts: List<NotificationLog>,
    listenerGranted: Boolean,
    speakingId: String?,
    onOpenListenerSettings: () -> Unit,
    onToggleAutoRead: (Boolean) -> Unit,
    onSendTestNotification: () -> Unit,
    onReadAloud: (NotificationLog) -> Unit,
    onWriteNote: (NotificationLog) -> Unit,
    onLogToSavings: (NotificationLog) -> Unit,
    onDeleteAlert: (String) -> Unit,
    onAddManualNote: () -> Unit,
) {
    var selectedKind by remember { mutableStateOf<NotificationKind?>(null) }
    val filtered = remember(alerts, selectedKind) {
        if (selectedKind == null) alerts else alerts.filter { it.kindEnum == selectedKind }
    }
    val symbol = settings.currencySymbol
    val voiceLabel = SpeechLocaleOption.fromTag(settings.speechLanguage).label

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Notification Access Banner
        item {
            PermissionCalloutCard(
                icon = Icons.Rounded.NotificationsActive,
                title = if (listenerGranted) "Notification reader active" else "Enable Notification Access",
                description = if (listenerGranted) {
                    "SavePing reads incoming mobile alerts, detects amounts, and lets you reply or write notes."
                } else {
                    "Grant access in Android Settings so SavePing can read incoming alerts aloud and capture payment amounts."
                },
                actionText = "Enable",
                onAction = onOpenListenerSettings,
                granted = listenerGranted,
            )
        }

        // Voice Auto-Read & Interactive Test Card
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.VolumeUp,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Auto read alerts aloud",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "Voice language: $voiceLabel (change in Settings)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = settings.autoReadAlerts,
                            onCheckedChange = onToggleAutoRead,
                            modifier = Modifier.testTag("toggle_auto_read"),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = onSendTestNotification,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("send_test_alert_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Send,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Test shade reply", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onAddManualNote,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("add_manual_note_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.EditNote,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Write note", maxLines = 1)
                        }
                    }
                }
            }
        }

        // Kind Filter Chips
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = selectedKind == null,
                    onClick = { selectedKind = null },
                    label = { Text("All (${alerts.size})") },
                )
                NotificationKind.entries.forEach { kind ->
                    FilterChip(
                        selected = selectedKind == kind,
                        onClick = { selectedKind = if (selectedKind == kind) null else kind },
                        label = { Text(kind.label) },
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    EmptyStateBlock(
                        title = "No alerts captured yet",
                        subtitle = "Tap \"Test shade reply\" to post an interactive notification you can reply to directly, or enable Notification Access above.",
                        illustrationResId = R.drawable.img_empty_alerts_1798565706030,
                        actionText = "Send test alert",
                        onAction = onSendTestNotification,
                    )
                }
            }
        } else {
            items(filtered, key = { it.id }) { alert ->
                AlertLogCard(
                    alert = alert,
                    symbol = symbol,
                    isSpeaking = speakingId == alert.id,
                    canDirectReply = NotificationReplyCache.canReply(alert.packageName, alert.title),
                    onReadAloud = { onReadAloud(alert) },
                    onWriteNote = { onWriteNote(alert) },
                    onLogToSavings = { onLogToSavings(alert) },
                    onDelete = { onDeleteAlert(alert.id) },
                )
            }
        }

        item { Spacer(Modifier.height(76.dp)) }
    }
}

@Composable
private fun AlertLogCard(
    alert: NotificationLog,
    symbol: String,
    isSpeaking: Boolean,
    canDirectReply: Boolean,
    onReadAloud: () -> Unit,
    onWriteNote: () -> Unit,
    onLogToSavings: () -> Unit,
    onDelete: () -> Unit,
) {
    val icon = when (alert.kindEnum) {
        NotificationKind.TRANSACTION -> Icons.Rounded.AccountBalanceWallet
        NotificationKind.REMINDER_REPLY -> Icons.Rounded.Reply
        NotificationKind.MANUAL_NOTE -> Icons.Rounded.EditNote
        NotificationKind.MESSAGE -> Icons.Rounded.ChatBubbleOutline
    }
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (alert.kindEnum == NotificationKind.TRANSACTION) MaterialTheme.colorScheme.tertiaryContainer
                            else MaterialTheme.colorScheme.secondaryContainer
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (alert.kindEnum == NotificationKind.TRANSACTION) MaterialTheme.colorScheme.onTertiaryContainer
                        else MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = alert.appName,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = alert.kindEnum.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = DateHelpers.formatRelativeTime(alert.receivedAtMillis),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (alert.detectedAmount > 0L) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (alert.loggedToSavings) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.tertiaryContainer,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (alert.loggedToSavings) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = "Logged to savings",
                                    tint = MintSuccess,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                            Text(
                                text = DateHelpers.formatCurrency(alert.detectedAmount, symbol),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete alert",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            if (alert.title.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = alert.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            if (alert.body.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = alert.body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (alert.userNote.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Your note: ${alert.userNote}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = onReadAloud,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = if (isSpeaking) Icons.Rounded.Stop else Icons.Rounded.RecordVoiceOver,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (isSpeaking) "Stop" else "Read", maxLines = 1)
                }
                OutlinedButton(
                    onClick = onWriteNote,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = if (canDirectReply) Icons.Rounded.Reply else Icons.Rounded.EditNote,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (canDirectReply) "Reply" else "Write", maxLines = 1)
                }
                if (alert.detectedAmount > 0L && !alert.loggedToSavings) {
                    Button(
                        onClick = onLogToSavings,
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.TrendingUp,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Save", maxLines = 1)
                    }
                }
            }
        }
    }
}
