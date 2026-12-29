package com.example.service

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.example.data.AmountParser
import com.example.data.LocalPrefs
import com.example.data.NotificationKind
import com.example.data.PendingAlertRecord
import com.example.data.SavePingRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class SavePingNotificationListener : NotificationListenerService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var speechHelper: SpeechHelper? = null
    private lateinit var localPrefs: LocalPrefs
    private var lastSignature = ""
    private var lastTimestamp = 0L

    override fun onCreate() {
        super.onCreate()
        localPrefs = LocalPrefs(this)
        speechHelper = SpeechHelper(this)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        if (!localPrefs.listenerCaptureEnabled) return
        val pkg = sbn.packageName ?: return
        // Ignore our own notifications (reminder replies are logged directly by ReminderReplyReceiver)
        if (pkg == packageName) return
        if (sbn.isOngoing) return

        val notification = sbn.notification ?: return
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val regularText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val body = bigText.ifEmpty { regularText }

        if (title.isEmpty() && body.isEmpty()) return

        // Deduplicate rapid re-posts from the same app
        val signature = "$pkg|$title|${body.take(120)}"
        val now = System.currentTimeMillis()
        if (signature == lastSignature && (now - lastTimestamp) < 4000L) return
        lastSignature = signature
        lastTimestamp = now

        val isTxn = AmountParser.isLikelyTransaction(pkg, title, body)
        if (localPrefs.captureUpiOnly && !isTxn) return

        val appName = resolveAppLabel(pkg)
        val detectedAmount = AmountParser.extractAmount("$title $body")
        val kind = if (isTxn || detectedAmount > 0L) NotificationKind.TRANSACTION else NotificationKind.MESSAGE

        // Cache direct-reply action if source notification provides RemoteInput
        NotificationReplyCache.store(pkg, title, notification)

        // Optional automatic Read Aloud using device TTS
        if (localPrefs.autoReadAlerts) {
            val spoken = buildString {
                append(appName)
                append(". ")
                if (title.isNotEmpty()) append("$title. ")
                if (body.isNotEmpty()) append(body.take(240))
            }
            speechHelper?.speak("live_$now", spoken, localPrefs.speechLanguage)
        }

        val currentUser = runCatching { Firebase.auth.currentUser }.getOrNull()
        if (currentUser != null) {
            serviceScope.launch {
                val repo = runCatching { SavePingRepository(this@SavePingNotificationListener) }.getOrNull()
                if (repo != null) {
                    val result = repo.addNotificationLog(
                        appName = appName,
                        packageName = pkg,
                        title = title,
                        body = body,
                        detectedAmount = detectedAmount,
                        kind = kind,
                        receivedAtMillis = now,
                    )
                    if (result.isFailure) {
                        queueLocally(appName, pkg, title, body, detectedAmount, kind, now)
                    }
                } else {
                    queueLocally(appName, pkg, title, body, detectedAmount, kind, now)
                }
            }
        } else {
            queueLocally(appName, pkg, title, body, detectedAmount, kind, now)
        }
    }

    private fun queueLocally(
        appName: String,
        pkg: String,
        title: String,
        body: String,
        amount: Long,
        kind: NotificationKind,
        timestamp: Long,
    ) {
        localPrefs.enqueuePendingAlert(
            PendingAlertRecord(
                appName = appName,
                packageName = pkg,
                title = title,
                body = body,
                userNote = "",
                detectedAmount = amount,
                kind = kind.name,
                receivedAtMillis = timestamp,
                logAmountToSavings = false,
            )
        )
        Log.d(TAG, "Queued alert from $appName locally for sync.")
    }

    private fun resolveAppLabel(pkg: String): String =
        runCatching {
            val info = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(info).toString().take(60)
        }.getOrDefault(pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }.take(60))

    override fun onDestroy() {
        super.onDestroy()
        speechHelper?.release()
        speechHelper = null
        serviceScope.cancel()
    }

    companion object {
        private const val TAG = "SavePingListener"

        fun isPermissionGranted(context: Context): Boolean {
            val flat = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners",
            ) ?: return false
            val target = ComponentName(context, SavePingNotificationListener::class.java).flattenToString()
            return flat.split(':').any { it.equals(target, ignoreCase = true) || it.contains(context.packageName) }
        }
    }
}
