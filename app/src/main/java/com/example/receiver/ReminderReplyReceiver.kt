package com.example.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import com.example.R
import com.example.data.AmountParser
import com.example.data.LocalPrefs
import com.example.data.NotificationKind
import com.example.data.PendingAlertRecord
import com.example.data.SavePingRepository
import com.example.data.SavingsCategory
import com.example.data.SavingsSource
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Handles text written directly inside the mobile notification shade ("Write / Save").
 * Parses any savings amount (e.g. "200 saved from lunch") and logs both a reply note
 * and a daily savings deposit!
 */
class ReminderReplyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val replyBundle = RemoteInput.getResultsFromIntent(intent) ?: return
        val replyText = replyBundle.getCharSequence(ReminderScheduler.KEY_DIRECT_REPLY)
            ?.toString()
            ?.trim()
            .orEmpty()
        if (replyText.isEmpty()) return

        val reminderId = intent.getStringExtra(ReminderScheduler.EXTRA_REMINDER_ID).orEmpty()
        val title = intent.getStringExtra(ReminderScheduler.EXTRA_TITLE) ?: "Reminder Reply"
        val body = intent.getStringExtra(ReminderScheduler.EXTRA_MESSAGE).orEmpty()
        val notificationId = intent.getIntExtra(ReminderScheduler.EXTRA_NOTIFICATION_ID, 9001)
        val isTest = intent.getBooleanExtra(ReminderScheduler.EXTRA_IS_TEST, false)

        val amount = AmountParser.extractReplyAmount(replyText)
        val localPrefs = LocalPrefs(context)
        val symbol = localPrefs.currencySymbol

        val confirmation = if (amount > 0L) {
            "Saved $symbol$amount & logged note: \"$replyText\""
        } else {
            "Note saved: \"$replyText\""
        }

        if (ReminderScheduler.hasNotificationPermission(context)) {
            val updatedNotification = NotificationCompat.Builder(
                context,
                if (isTest) ReminderScheduler.CHANNEL_ALERTS else ReminderScheduler.CHANNEL_REMINDERS,
            )
                .setSmallIcon(R.drawable.ic_saveping_logo_1798565706765)
                .setContentTitle("SavePing Updated")
                .setContentText(confirmation)
                .setAutoCancel(true)
                .build()
            runCatching {
                NotificationManagerCompat.from(context).notify(notificationId, updatedNotification)
            }
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val now = System.currentTimeMillis()
                val user = runCatching { Firebase.auth.currentUser }.getOrNull()
                if (user != null) {
                    val repo = SavePingRepository(context)
                    repo.addNotificationLog(
                        appName = "SavePing",
                        packageName = context.packageName,
                        title = title,
                        body = body.ifBlank { "Direct reply logged from notification." },
                        userNote = replyText,
                        detectedAmount = amount,
                        loggedToSavings = amount > 0L,
                        kind = NotificationKind.REMINDER_REPLY,
                        receivedAtMillis = now,
                    )
                    if (amount > 0L) {
                        repo.addSavingsEntry(
                            amount = amount,
                            category = SavingsCategory.DAILY_JAR,
                            note = replyText.take(200),
                            source = SavingsSource.REMINDER_REPLY,
                        )
                    }
                    if (!isTest && reminderId.isNotBlank()) {
                        repo.markReminderDoneToday(reminderId)
                    }
                } else {
                    localPrefs.enqueuePendingAlert(
                        PendingAlertRecord(
                            appName = "SavePing",
                            packageName = context.packageName,
                            title = title,
                            body = body,
                            userNote = replyText,
                            detectedAmount = amount,
                            kind = NotificationKind.REMINDER_REPLY.name,
                            receivedAtMillis = now,
                            logAmountToSavings = amount > 0L,
                        )
                    )
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
