package com.example.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class CachedReminder(
    val id: String,
    val title: String,
    val message: String,
    val hour: Int,
    val minute: Int,
    val enabled: Boolean,
    val allowQuickReply: Boolean,
    val daysMask: Long,
)

data class PendingAlertRecord(
    val appName: String,
    val packageName: String,
    val title: String,
    val body: String,
    val userNote: String,
    val detectedAmount: Long,
    val kind: String,
    val receivedAtMillis: Long,
    val logAmountToSavings: Boolean,
)

/**
 * Lightweight local preferences used by background BroadcastReceivers and NotificationListenerService
 * (e.g., reboot rescheduling, auto-read toggle, and buffering alerts when signed out/offline).
 */
class LocalPrefs(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var autoReadAlerts: Boolean
        get() = prefs.getBoolean(KEY_AUTO_READ, false)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_READ, value).apply()

    var captureUpiOnly: Boolean
        get() = prefs.getBoolean(KEY_CAPTURE_UPI_ONLY, false)
        set(value) = prefs.edit().putBoolean(KEY_CAPTURE_UPI_ONLY, value).apply()

    var speechLanguage: String
        get() = prefs.getString(KEY_SPEECH_LANG, SpeechLocaleOption.EN_IN.tag) ?: SpeechLocaleOption.EN_IN.tag
        set(value) = prefs.edit().putString(KEY_SPEECH_LANG, value).apply()

    var currencySymbol: String
        get() = prefs.getString(KEY_CURRENCY, "₹") ?: "₹"
        set(value) = prefs.edit().putString(KEY_CURRENCY, value).apply()

    var listenerCaptureEnabled: Boolean
        get() = prefs.getBoolean(KEY_LISTENER_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_LISTENER_ENABLED, value).apply()

    fun saveCachedReminders(reminders: List<ReminderItem>) {
        val arr = JSONArray()
        reminders.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("title", item.title)
                    put("message", item.message)
                    put("hour", item.hour.toInt())
                    put("minute", item.minute.toInt())
                    put("enabled", item.enabled)
                    put("allowQuickReply", item.allowQuickReply)
                    put("daysMask", item.daysMask)
                }
            )
        }
        prefs.edit().putString(KEY_CACHED_REMINDERS, arr.toString()).apply()
    }

    fun getCachedReminders(): List<CachedReminder> {
        val raw = prefs.getString(KEY_CACHED_REMINDERS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                CachedReminder(
                    id = obj.getString("id"),
                    title = obj.optString("title", "Daily reminder"),
                    message = obj.optString("message", ""),
                    hour = obj.optInt("hour", 21),
                    minute = obj.optInt("minute", 0),
                    enabled = obj.optBoolean("enabled", true),
                    allowQuickReply = obj.optBoolean("allowQuickReply", true),
                    daysMask = obj.optLong("daysMask", 127L),
                )
            }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun enqueuePendingAlert(record: PendingAlertRecord) {
        val arr = runCatching {
            JSONArray(prefs.getString(KEY_PENDING_ALERTS, "[]"))
        }.getOrDefault(JSONArray())
        // Keep queue bounded at 40 items
        val startIdx = if (arr.length() >= 40) arr.length() - 39 else 0
        val next = JSONArray()
        for (i in startIdx until arr.length()) {
            next.put(arr.getJSONObject(i))
        }
        next.put(
            JSONObject().apply {
                put("appName", record.appName)
                put("packageName", record.packageName)
                put("title", record.title)
                put("body", record.body)
                put("userNote", record.userNote)
                put("detectedAmount", record.detectedAmount)
                put("kind", record.kind)
                put("receivedAtMillis", record.receivedAtMillis)
                put("logAmountToSavings", record.logAmountToSavings)
            }
        )
        prefs.edit().putString(KEY_PENDING_ALERTS, next.toString()).apply()
    }

    @Synchronized
    fun drainPendingAlerts(): List<PendingAlertRecord> {
        val raw = prefs.getString(KEY_PENDING_ALERTS, null) ?: return emptyList()
        prefs.edit().remove(KEY_PENDING_ALERTS).apply()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                PendingAlertRecord(
                    appName = obj.optString("appName", "Mobile"),
                    packageName = obj.optString("packageName", "com.android.system"),
                    title = obj.optString("title", ""),
                    body = obj.optString("body", ""),
                    userNote = obj.optString("userNote", ""),
                    detectedAmount = obj.optLong("detectedAmount", 0L),
                    kind = obj.optString("kind", NotificationKind.MESSAGE.name),
                    receivedAtMillis = obj.optLong("receivedAtMillis", System.currentTimeMillis()),
                    logAmountToSavings = obj.optBoolean("logAmountToSavings", false),
                )
            }
        }.getOrDefault(emptyList())
    }

    private companion object {
        const val PREFS_NAME = "saveping_local_prefs"
        const val KEY_AUTO_READ = "auto_read_alerts"
        const val KEY_CAPTURE_UPI_ONLY = "capture_upi_only"
        const val KEY_SPEECH_LANG = "speech_language"
        const val KEY_CURRENCY = "currency_symbol"
        const val KEY_LISTENER_ENABLED = "listener_enabled"
        const val KEY_CACHED_REMINDERS = "cached_reminders"
        const val KEY_PENDING_ALERTS = "pending_alerts"
    }
}
