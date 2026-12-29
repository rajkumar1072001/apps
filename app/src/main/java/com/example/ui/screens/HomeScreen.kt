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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.DailyBarPoint
import com.example.data.DateHelpers
import com.example.data.NotificationLog
import com.example.data.ReminderItem
import com.example.data.SavingsEntry
import com.example.data.UserSettings
import com.example.ui.components.EmptyStateBlock
import com.example.ui.components.LocalArtworkImage
import com.example.ui.components.MetricPill
import com.example.ui.components.SavingsProgressRing
import com.example.ui.components.SectionHeader
import com.example.ui.components.WeeklySavingsBarChart
import com.example.ui.theme.CoinGold
import com.example.ui.theme.DeepForest
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MintSuccess

@Composable
fun HomeScreen(
    settings: UserSettings,
    savings: List<SavingsEntry>,
    reminders: List<ReminderItem>,
    alerts: List<NotificationLog>,
    sevenDayBars: List<DailyBarPoint>,
    speakingId: String?,
    onQuickSave: (Long) -> Unit,
    onOpenAddSaving: () -> Unit,
    onNavigateTab: (Int) -> Unit,
    onReadAloud: (NotificationLog) -> Unit,
    onWriteNote: (NotificationLog) -> Unit,
    onLogAlertAmount: (NotificationLog) -> Unit,
    onMarkReminderDone: (ReminderItem) -> Unit,
) {
    val todayKey = DateHelpers.todayKey()
    val monthPrefix = DateHelpers.monthPrefix()
    val todayTotal = savings.filter { it.dateKey == todayKey }.sumOf { it.amount }
    val monthTotal = savings.filter { it.dateKey.startsWith(monthPrefix) }.sumOf { it.amount }
    val streak = DateHelpers.computeStreak(savings)
    val dailyTarget = settings.dailyTarget.coerceAtLeast(1L)
    val monthlyGoal = settings.monthlyGoal.coerceAtLeast(1L)
    val todayProgress = (todayTotal.toFloat() / dailyTarget.toFloat()).coerceIn(0f, 1f)
    val monthProgress = (monthTotal.toFloat() / monthlyGoal.toFloat()).coerceIn(0f, 1f)
    val symbol = settings.currencySymbol
    val greetingName = settings.displayName.trim().substringBefore(" ").ifEmpty { "there" }
    val nextReminder = reminders.firstOrNull { it.enabled && !it.isDoneToday } ?: reminders.firstOrNull { it.enabled }
    val latestAlert = alerts.firstOrNull()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Editorial Hero Card
        item {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = EmeraldPrimary,
                shadowElevation = 4.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    LocalArtworkImage(
                        resId = R.drawable.img_savings_hero_1798565705929,
                        contentDescription = stringResource(R.string.cd_hero_banner),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .matchParentSize()
                            .clip(RoundedCornerShape(28.dp)),
                    )
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        DeepForest.copy(alpha = 0.92f),
                                        EmeraldPrimary.copy(alpha = 0.80f),
                                        EmeraldPrimary.copy(alpha = 0.45f),
                                    )
                                )
                            )
                    )
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text(
                            text = "Hi, $greetingName",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White.copy(alpha = 0.85f),
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Saved today",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.78f),
                                )
                                Text(
                                    text = DateHelpers.formatCurrency(todayTotal, symbol),
                                    style = MaterialTheme.typography.displayMedium,
                                    color = Color.White,
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = if (todayTotal >= dailyTarget) {
                                        "Daily goal hit (${DateHelpers.formatCurrency(dailyTarget, symbol)})"
                                    } else {
                                        "${DateHelpers.formatCurrency(dailyTarget - todayTotal, symbol)} left to hit ${DateHelpers.formatCurrency(dailyTarget, symbol)}"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.9f),
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            SavingsProgressRing(
                                progress = todayProgress,
                                size = 84.dp,
                                strokeWidth = 9.dp,
                            ) {
                                Text(
                                    text = "${(todayProgress * 100).toInt()}%",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Monthly goal: ${DateHelpers.formatCurrency(monthTotal, symbol)} / ${DateHelpers.formatCurrency(monthlyGoal, symbol)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.88f),
                            )
                            Text(
                                text = "${(monthProgress * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = CoinGold,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { monthProgress },
                            color = CoinGold,
                            trackColor = Color.White.copy(alpha = 0.22f),
                            strokeCap = StrokeCap.Round,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp)),
                        )
                    }
                }
            }
        }

        // Quick-Add Savings Strip
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Quick deposit",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(50L, 100L, 200L, 500L).forEach { amt ->
                        AssistChip(
                            onClick = { onQuickSave(amt) },
                            label = {
                                Text(
                                    text = "+${DateHelpers.formatCurrency(amt, symbol)}",
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                labelColor = MaterialTheme.colorScheme.primary,
                                leadingIconContentColor = MaterialTheme.colorScheme.primary,
                            ),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.testTag("quick_save_$amt"),
                        )
                    }
                    AssistChip(
                        onClick = onOpenAddSaving,
                        label = {
                            Text("Custom", style = MaterialTheme.typography.labelLarge)
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Savings,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.testTag("quick_save_custom"),
                    )
                }
            }
        }

        // Streak & Alerts KPI Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MetricPill(
                    label = "Day streak",
                    value = "$streak ${if (streak == 1) "day" else "days"}",
                    icon = Icons.Rounded.LocalFireDepartment,
                    tint = CoinGold,
                    modifier = Modifier.weight(1f),
                )
                MetricPill(
                    label = "Alerts saved",
                    value = "${alerts.size}",
                    icon = Icons.Rounded.NotificationsActive,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // 7-Day Rhythm Card
        item {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    SectionHeader(
                        title = "7-day savings rhythm",
                        actionLabel = "See all",
                        onAction = { onNavigateTab(1) },
                    )
                    Spacer(Modifier.height(10.dp))
                    WeeklySavingsBarChart(
                        bars = sevenDayBars,
                        dailyTarget = dailyTarget,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(CoinGold),
                        )
                        Text(
                            text = "Daily target ${DateHelpers.formatCurrency(dailyTarget, symbol)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // Next Reminder Card
        item {
            SectionHeader(
                title = "Next daily reminder",
                actionLabel = "Manage",
                onAction = { onNavigateTab(3) },
            )
            Spacer(Modifier.height(8.dp))
            if (nextReminder != null) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (nextReminder.isDoneToday) Icons.Rounded.CheckCircle
                                else Icons.Rounded.NotificationsActive,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = DateHelpers.formatTime(nextReminder.hour.toInt(), nextReminder.minute.toInt()),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = nextReminder.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (nextReminder.message.isNotBlank()) {
                                Text(
                                    text = nextReminder.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (!nextReminder.isDoneToday) {
                            FilledTonalIconButton(
                                onClick = { onMarkReminderDone(nextReminder) },
                                modifier = Modifier.testTag("home_mark_reminder_done"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = "Mark reminder done",
                                    tint = MintSuccess,
                                )
                            }
                        }
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    EmptyStateBlock(
                        title = "No active reminders",
                        subtitle = "Schedule a daily reminder so you can reply with savings straight from your notifications.",
                        icon = Icons.Rounded.NotificationsNone,
                        actionText = "Set reminder",
                        onAction = { onNavigateTab(3) },
                    )
                }
            }
        }

        // Latest Captured Notification Card
        item {
            SectionHeader(
                title = "Latest notification alert",
                actionLabel = "Open reader",
                onAction = { onNavigateTab(2) },
            )
            Spacer(Modifier.height(8.dp))
            if (latestAlert != null) {
                val isSpeaking = speakingId == latestAlert.id
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = latestAlert.appName,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = DateHelpers.formatRelativeTime(latestAlert.receivedAtMillis),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (latestAlert.title.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = latestAlert.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (latestAlert.body.isNotBlank()) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = latestAlert.body,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (latestAlert.userNote.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = "Note: ${latestAlert.userNote}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = { onReadAloud(latestAlert) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = if (isSpeaking) Icons.Rounded.Stop else Icons.Rounded.RecordVoiceOver,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(if (isSpeaking) "Stop" else "Read", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { onWriteNote(latestAlert) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.EditNote,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Write", maxLines = 1)
                            }
                            if (latestAlert.detectedAmount > 0L && !latestAlert.loggedToSavings) {
                                Button(
                                    onClick = { onLogAlertAmount(latestAlert) },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.TrendingUp,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(DateHelpers.formatCurrency(latestAlert.detectedAmount, symbol), maxLines = 1)
                                }
                            }
                        }
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    EmptyStateBlock(
                        title = "Your alert reader is ready",
                        subtitle = "Enable Notification Access or send a test alert to hear notifications read aloud and write quick notes.",
                        illustrationResId = R.drawable.img_empty_alerts_1798565706030,
                        actionText = "Open Alerts",
                        onAction = { onNavigateTab(2) },
                    )
                }
            }
        }

        item { Spacer(Modifier.height(72.dp)) }
    }
}
