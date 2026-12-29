package com.example.service

import android.app.Notification
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Bundle
import java.util.concurrent.ConcurrentHashMap

data class CachedReplyAction(
    val key: String,
    val action: Notification.Action,
    val remoteInput: RemoteInput,
    val cachedAtMillis: Long,
)

/**
 * In-memory registry of live Notification.Action RemoteInputs so SavePing can send real direct
 * replies back to supported messaging apps (e.g. WhatsApp, Messages) right from the Alerts tab.
 */
object NotificationReplyCache {
    private val cache = ConcurrentHashMap<String, CachedReplyAction>()

    fun keyFor(packageName: String, title: String): String =
        "${packageName.trim()}|${title.trim().take(80)}"

    fun store(packageName: String, title: String, notification: Notification) {
        val actions = notification.actions ?: return
        for (action in actions) {
            val inputs = action.remoteInputs ?: continue
            val textInput = inputs.firstOrNull { it.allowFreeFormInput } ?: continue
            val key = keyFor(packageName, title)
            cache[key] = CachedReplyAction(
                key = key,
                action = action,
                remoteInput = textInput,
                cachedAtMillis = System.currentTimeMillis(),
            )
            // Keep memory bounded
            if (cache.size > 60) {
                val oldestKey = cache.entries.minByOrNull { it.value.cachedAtMillis }?.key
                if (oldestKey != null) cache.remove(oldestKey)
            }
            break
        }
    }

    fun canReply(packageName: String, title: String): Boolean =
        cache.containsKey(keyFor(packageName, title))

    fun sendReply(context: Context, packageName: String, title: String, replyText: String): Boolean {
        val entry = cache[keyFor(packageName, title)] ?: return false
        val intent = Intent()
        val bundle = Bundle().apply {
            putCharSequence(entry.remoteInput.resultKey, replyText)
        }
        RemoteInput.addResultsToIntent(arrayOf(entry.remoteInput), intent, bundle)
        return runCatching {
            entry.action.actionIntent.send(context, 0, intent)
            true
        }.getOrDefault(false)
    }
}
