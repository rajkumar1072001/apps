package com.example.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val reminderId = intent.getStringExtra(ReminderScheduler.EXTRA_REMINDER_ID) ?: return
        val title = intent.getStringExtra(ReminderScheduler.EXTRA_TITLE) ?: "Daily Savings Check-in"
        val message = intent.getStringExtra(ReminderScheduler.EXTRA_MESSAGE).orEmpty()
        val hour = intent.getIntExtra(ReminderScheduler.EXTRA_HOUR, 21)
        val minute = intent.getIntExtra(ReminderScheduler.EXTRA_MINUTE, 0)
        val daysMask = intent.getLongExtra(ReminderScheduler.EXTRA_DAYS_MASK, 127L)
        val allowQuickReply = intent.getBooleanExtra(ReminderScheduler.EXTRA_ALLOW_REPLY, true)

        ReminderScheduler.postReminderNotification(
            context = context,
            reminderId = reminderId,
            title = title,
            message = message,
            allowQuickReply = allowQuickReply,
        )

        // Schedule next repeating day
        ReminderScheduler.schedule(
            context = context,
            id = reminderId,
            title = title,
            message = message,
            hour = hour,
            minute = minute,
            daysMask = daysMask,
            allowQuickReply = allowQuickReply,
        )
    }
}
