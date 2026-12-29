package com.example.receiver

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.CachedReminder
import com.example.data.DateHelpers
import com.example.data.ReminderItem
import java.util.Calendar

object ReminderScheduler {
    const val CHANNEL_REMINDERS = "saveping_reminders"
    const val CHANNEL_ALERTS = "saveping_alerts"
    const val KEY_DIRECT_REPLY = "key_saveping_reply"

    const val EXTRA_REMINDER_ID = "extra_reminder_id"
    const val EXTRA_TITLE = "extra_title"
    const val EXTRA_MESSAGE = "extra_message"
    const val EXTRA_HOUR = "extra_hour"
    const val EXTRA_MINUTE = "extra_minute"
    const val EXTRA_DAYS_MASK = "extra_days_mask"
    const val EXTRA_ALLOW_REPLY = "extra_allow_reply"
    const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
    const val EXTRA_IS_TEST = "extra_is_test"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            val remindersChannel = NotificationChannel(
                CHANNEL_REMINDERS,
                context.getString(R.string.channel_reminders_name),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = context.getString(R.string.channel_reminders_desc)
                enableVibration(true)
            }
            val alertsChannel = NotificationChannel(
                CHANNEL_ALERTS,
                context.getString(R.string.channel_alerts_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = context.getString(R.string.channel_alerts_desc)
            }
            manager.createNotificationChannel(remindersChannel)
            manager.createNotificationChannel(alertsChannel)
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }

    fun scheduleAll(context: Context, reminders: List<ReminderItem>) {
        reminders.forEach { item ->
            if (item.enabled) {
                schedule(
                    context = context,
                    id = item.id,
                    title = item.title,
                    message = item.message,
                    hour = item.hour.toInt(),
                    minute = item.minute.toInt(),
                    daysMask = item.daysMask,
                    allowQuickReply = item.allowQuickReply,
                )
            } else {
                cancel(context, item.id)
            }
        }
    }

    fun scheduleCached(context: Context, reminders: List<CachedReminder>) {
        reminders.forEach { item ->
            if (item.enabled) {
                schedule(
                    context = context,
                    id = item.id,
                    title = item.title,
                    message = item.message,
                    hour = item.hour,
                    minute = item.minute,
                    daysMask = item.daysMask,
                    allowQuickReply = item.allowQuickReply,
                )
            }
        }
    }

    fun schedule(
        context: Context,
        id: String,
        title: String,
        message: String,
        hour: Int,
        minute: Int,
        daysMask: Long,
        allowQuickReply: Boolean,
    ) {
        val triggerAt = nextTriggerMillis(hour, minute, daysMask)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(EXTRA_REMINDER_ID, id)
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_MESSAGE, message)
            putExtra(EXTRA_HOUR, hour)
            putExtra(EXTRA_MINUTE, minute)
            putExtra(EXTRA_DAYS_MASK, daysMask)
            putExtra(EXTRA_ALLOW_REPLY, allowQuickReply)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        runCatching {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
        }.onFailure {
            Log.w("ReminderScheduler", "Failed to schedule alarm: ${it.message}")
        }
    }

    fun cancel(context: Context, id: String) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, ReminderReceiver::class.java)
        val pi = PendingIntent.getBroadcast(
            context,
            id.hashCode(),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
        if (pi != null) {
            alarmManager.cancel(pi)
            pi.cancel()
        }
    }

    fun postReminderNotification(
        context: Context,
        reminderId: String,
        title: String,
        message: String,
        allowQuickReply: Boolean,
        isTest: Boolean = false,
    ): Boolean {
        ensureChannels(context)
        if (!hasNotificationPermission(context)) return false

        val notificationId = if (isTest) 9001 else (reminderId.hashCode() and 0x7FFF).coerceAtLeast(100)

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(
            context,
            if (isTest) CHANNEL_ALERTS else CHANNEL_REMINDERS,
        )
            .setSmallIcon(R.drawable.ic_saveping_logo_1798565706765)
            .setContentTitle(title)
            .setContentText(message.ifBlank { "Reply to write a note or log today's savings." })
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(message.ifBlank { "Reply directly here (e.g., \"200 bus saved\") to save a note and update your daily savings." })
            )
            .setPriority(if (isTest) NotificationCompat.PRIORITY_DEFAULT else NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(contentPendingIntent)
            .setAutoCancel(true)

        if (allowQuickReply) {
            val remoteInput = RemoteInput.Builder(KEY_DIRECT_REPLY)
                .setLabel("Write amount or note (e.g. 150 coffee)")
                .build()
            val replyIntent = Intent(context, ReminderReplyReceiver::class.java).apply {
                putExtra(EXTRA_REMINDER_ID, reminderId)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_MESSAGE, message)
                putExtra(EXTRA_NOTIFICATION_ID, notificationId)
                putExtra(EXTRA_IS_TEST, isTest)
            }
            val replyPendingIntent = PendingIntent.getBroadcast(
                context,
                notificationId + 5000,
                replyIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            val replyAction = NotificationCompat.Action.Builder(
                android.R.drawable.ic_menu_edit,
                "Write / Save",
                replyPendingIntent,
            )
                .addRemoteInput(remoteInput)
                .setAllowGeneratedReplies(true)
                .build()
            builder.addAction(replyAction)
        }

        return runCatching {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
            true
        }.getOrDefault(false)
    }

    private fun nextTriggerMillis(hour: Int, minute: Int, daysMask: Long): Long {
        val now = Calendar.getInstance()
        val candidate = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
            set(Calendar.MINUTE, minute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (candidate.timeInMillis <= now.timeInMillis + 1000L) {
            candidate.add(Calendar.DAY_OF_YEAR, 1)
        }
        val safeMask = daysMask.coerceIn(1L, 127L)
        repeat(7) {
            if (DateHelpers.maskIncludesCalendarDay(safeMask, candidate.get(Calendar.DAY_OF_WEEK))) {
                return candidate.timeInMillis
            }
            candidate.add(Calendar.DAY_OF_YEAR, 1)
        }
        return candidate.timeInMillis
    }
}
