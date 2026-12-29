package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class SavePingRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google before saving changes.")

    private fun userDoc(uid: String) = db.collection("users").document(uid)

    fun observeSettings(userId: String): Flow<UserSettings?> = flow {
        val path = "users/$userId"
        emitAll(
            userDoc(userId).snapshots()
                .map { snapshot ->
                    snapshot.toObject(
                        UserSettings::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    )
                }
                .catch { error ->
                    val fsError = unwrapFirestoreException(error)
                    if (fsError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == userId) {
                        handleFirestoreError(fsError ?: error, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeSavings(userId: String): Flow<List<SavingsEntry>> = flow {
        val path = "users/$userId/savings"
        emitAll(
            userDoc(userId).collection("savings").snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        SavingsEntry::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    ).sortedByDescending { it.dateKey + "_" + (it.createdAt?.seconds ?: 0L).toString().padStart(12, '0') }
                }
                .catch { error ->
                    val fsError = unwrapFirestoreException(error)
                    if (fsError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == userId) {
                        handleFirestoreError(fsError ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeReminders(userId: String): Flow<List<ReminderItem>> = flow {
        val path = "users/$userId/reminders"
        emitAll(
            userDoc(userId).collection("reminders").snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ReminderItem::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    ).sortedWith(compareBy<ReminderItem>({ it.hour }, { it.minute }, { it.title }))
                }
                .catch { error ->
                    val fsError = unwrapFirestoreException(error)
                    if (fsError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == userId) {
                        handleFirestoreError(fsError ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeNotifications(userId: String): Flow<List<NotificationLog>> = flow {
        val path = "users/$userId/notifications"
        emitAll(
            userDoc(userId).collection("notifications").snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        NotificationLog::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    ).sortedByDescending { it.receivedAtMillis }
                }
                .catch { error ->
                    val fsError = unwrapFirestoreException(error)
                    if (fsError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == userId) {
                        handleFirestoreError(fsError ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun ensureSettingsAndDefaults(displayName: String): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val docRef = userDoc(uid)
            path = docRef.path
            val snapshot = docRef.get().await()
            if (!snapshot.exists()) {
                val safeName = displayName.trim().take(80)
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "displayName" to safeName,
                        "dailyTarget" to 200L,
                        "monthlyGoal" to 6000L,
                        "currencySymbol" to "₹",
                        "speechLanguage" to SpeechLocaleOption.EN_IN.tag,
                        "autoReadAlerts" to false,
                        "captureUpiOnly" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()

                // Seed one starter daily reminder if user has zero reminders
                val existingReminders = userDoc(uid).collection("reminders").limit(1).get().await()
                if (existingReminders.isEmpty) {
                    val remRef = userDoc(uid).collection("reminders").document()
                    remRef.set(
                        mapOf(
                            "userId" to uid,
                            "title" to "Evening Savings Check-in",
                            "message" to "Reply directly in this notification with today's saved amount or note.",
                            "category" to ReminderCategory.SAVINGS.name,
                            "hour" to 20L,
                            "minute" to 30L,
                            "enabled" to true,
                            "allowQuickReply" to true,
                            "daysMask" to 127L,
                            "lastCompletedDate" to "",
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    ).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateSettings(
        displayName: String,
        dailyTarget: Long,
        monthlyGoal: Long,
        currencySymbol: String,
        speechLanguage: String,
        autoReadAlerts: Boolean,
        captureUpiOnly: Boolean,
    ): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val safeDaily = dailyTarget.coerceIn(1L, 1_000_000L)
            val safeMonthly = monthlyGoal.coerceIn(1L, 100_000_000L)
            val safeCurrency = currencySymbol.trim().ifEmpty { "₹" }.take(5)
            val safeLocale = SpeechLocaleOption.fromTag(speechLanguage).tag
            val docRef = userDoc(uid)
            path = docRef.path
            docRef.update(
                mapOf(
                    "displayName" to displayName.trim().take(80),
                    "dailyTarget" to safeDaily,
                    "monthlyGoal" to safeMonthly,
                    "currencySymbol" to safeCurrency,
                    "speechLanguage" to safeLocale,
                    "autoReadAlerts" to autoReadAlerts,
                    "captureUpiOnly" to captureUpiOnly,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun addSavingsEntry(
        amount: Long,
        category: SavingsCategory,
        note: String,
        dateKey: String = DateHelpers.todayKey(),
        source: SavingsSource = SavingsSource.MANUAL,
    ): Result<String> {
        var path = "users/savings"
        return try {
            val uid = requireUserId()
            require(amount in 1L..10_000_000L) { "Amount must be between 1 and 10,000,000." }
            val safeDate = if (dateKey.matches(Regex("^[0-9]{4}-[0-9]{2}-[0-9]{2}$"))) dateKey else DateHelpers.todayKey()
            val docRef = userDoc(uid).collection("savings").document()
            path = docRef.path
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "amount" to amount,
                    "category" to category.name,
                    "note" to note.trim().take(200),
                    "dateKey" to safeDate,
                    "source" to source.name,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateSavingsEntry(
        entryId: String,
        amount: Long,
        category: SavingsCategory,
        note: String,
        dateKey: String,
    ): Result<Unit> {
        var path = "users/savings/$entryId"
        return try {
            val uid = requireUserId()
            require(entryId.isNotBlank()) { "Entry ID cannot be blank." }
            require(amount in 1L..10_000_000L) { "Amount must be between 1 and 10,000,000." }
            val safeDate = if (dateKey.matches(Regex("^[0-9]{4}-[0-9]{2}-[0-9]{2}$"))) dateKey else DateHelpers.todayKey()
            val docRef = userDoc(uid).collection("savings").document(entryId)
            path = docRef.path
            docRef.update(
                mapOf(
                    "amount" to amount,
                    "category" to category.name,
                    "note" to note.trim().take(200),
                    "dateKey" to safeDate,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteSavingsEntry(entryId: String): Result<Unit> {
        var path = "users/savings/$entryId"
        return try {
            val uid = requireUserId()
            val docRef = userDoc(uid).collection("savings").document(entryId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun addReminder(
        title: String,
        message: String,
        category: ReminderCategory,
        hour: Int,
        minute: Int,
        enabled: Boolean,
        allowQuickReply: Boolean,
        daysMask: Long,
    ): Result<ReminderItem> {
        var path = "users/reminders"
        return try {
            val uid = requireUserId()
            val safeTitle = title.trim().take(80)
            require(safeTitle.isNotEmpty()) { "Reminder title is required." }
            val safeMask = daysMask.coerceIn(1L, 127L)
            val safeHour = hour.coerceIn(0, 23).toLong()
            val safeMinute = minute.coerceIn(0, 59).toLong()
            val docRef = userDoc(uid).collection("reminders").document()
            path = docRef.path
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "title" to safeTitle,
                    "message" to message.trim().take(200),
                    "category" to category.name,
                    "hour" to safeHour,
                    "minute" to safeMinute,
                    "enabled" to enabled,
                    "allowQuickReply" to allowQuickReply,
                    "daysMask" to safeMask,
                    "lastCompletedDate" to "",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(
                ReminderItem(
                    id = docRef.id,
                    userId = uid,
                    title = safeTitle,
                    message = message.trim().take(200),
                    category = category.name,
                    hour = safeHour,
                    minute = safeMinute,
                    enabled = enabled,
                    allowQuickReply = allowQuickReply,
                    daysMask = safeMask,
                    lastCompletedDate = "",
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateReminder(
        reminderId: String,
        title: String,
        message: String,
        category: ReminderCategory,
        hour: Int,
        minute: Int,
        enabled: Boolean,
        allowQuickReply: Boolean,
        daysMask: Long,
    ): Result<Unit> {
        var path = "users/reminders/$reminderId"
        return try {
            val uid = requireUserId()
            val safeTitle = title.trim().take(80)
            require(safeTitle.isNotEmpty()) { "Reminder title is required." }
            val docRef = userDoc(uid).collection("reminders").document(reminderId)
            path = docRef.path
            docRef.update(
                mapOf(
                    "title" to safeTitle,
                    "message" to message.trim().take(200),
                    "category" to category.name,
                    "hour" to hour.coerceIn(0, 23).toLong(),
                    "minute" to minute.coerceIn(0, 59).toLong(),
                    "enabled" to enabled,
                    "allowQuickReply" to allowQuickReply,
                    "daysMask" to daysMask.coerceIn(1L, 127L),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleReminder(reminderId: String, enabled: Boolean): Result<Unit> {
        var path = "users/reminders/$reminderId"
        return try {
            val uid = requireUserId()
            val docRef = userDoc(uid).collection("reminders").document(reminderId)
            path = docRef.path
            docRef.update(
                mapOf(
                    "enabled" to enabled,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun markReminderDoneToday(reminderId: String): Result<Unit> {
        var path = "users/reminders/$reminderId"
        return try {
            val uid = requireUserId()
            val docRef = userDoc(uid).collection("reminders").document(reminderId)
            path = docRef.path
            docRef.update(
                mapOf(
                    "lastCompletedDate" to DateHelpers.todayKey(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteReminder(reminderId: String): Result<Unit> {
        var path = "users/reminders/$reminderId"
        return try {
            val uid = requireUserId()
            val docRef = userDoc(uid).collection("reminders").document(reminderId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun addNotificationLog(
        appName: String,
        packageName: String,
        title: String,
        body: String,
        userNote: String = "",
        detectedAmount: Long = 0L,
        loggedToSavings: Boolean = false,
        kind: NotificationKind = NotificationKind.MESSAGE,
        receivedAtMillis: Long = System.currentTimeMillis(),
    ): Result<String> {
        var path = "users/notifications"
        return try {
            val uid = requireUserId()
            val docRef = userDoc(uid).collection("notifications").document()
            path = docRef.path
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "appName" to appName.trim().ifEmpty { "Mobile" }.take(60),
                    "packageName" to packageName.trim().ifEmpty { "com.android.system" }.take(120),
                    "title" to title.trim().take(120),
                    "body" to body.trim().take(1000),
                    "userNote" to userNote.trim().take(500),
                    "detectedAmount" to detectedAmount.coerceIn(0L, 10_000_000L),
                    "loggedToSavings" to loggedToSavings,
                    "readAloudCount" to 0L,
                    "kind" to kind.name,
                    "receivedAtMillis" to receivedAtMillis.coerceAtLeast(0L),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateNotificationNote(
        logId: String,
        userNote: String,
        detectedAmount: Long? = null,
        loggedToSavings: Boolean? = null,
    ): Result<Unit> {
        var path = "users/notifications/$logId"
        return try {
            val uid = requireUserId()
            val docRef = userDoc(uid).collection("notifications").document(logId)
            path = docRef.path
            val payload = mutableMapOf<String, Any>(
                "userNote" to userNote.trim().take(500),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (detectedAmount != null) {
                payload["detectedAmount"] = detectedAmount.coerceIn(0L, 10_000_000L)
            }
            if (loggedToSavings != null) {
                payload["loggedToSavings"] = loggedToSavings
            }
            docRef.update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun incrementReadAloudCount(logId: String, currentCount: Long): Result<Unit> {
        var path = "users/notifications/$logId"
        return try {
            val uid = requireUserId()
            val docRef = userDoc(uid).collection("notifications").document(logId)
            path = docRef.path
            val nextCount = (currentCount + 1L).coerceAtMost(1000L)
            docRef.update(
                mapOf(
                    "readAloudCount" to nextCount,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteNotificationLog(logId: String): Result<Unit> {
        var path = "users/notifications/$logId"
        return try {
            val uid = requireUserId()
            val docRef = userDoc(uid).collection("notifications").document(logId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun flushPendingLocalAlerts(localPrefs: LocalPrefs): Int {
        if (auth.currentUser == null) return 0
        val pending = localPrefs.drainPendingAlerts()
        var synced = 0
        pending.forEach { rec ->
            val kind = NotificationKind.fromRaw(rec.kind)
            val logRes = addNotificationLog(
                appName = rec.appName,
                packageName = rec.packageName,
                title = rec.title,
                body = rec.body,
                userNote = rec.userNote,
                detectedAmount = rec.detectedAmount,
                loggedToSavings = rec.logAmountToSavings && rec.detectedAmount > 0L,
                kind = kind,
                receivedAtMillis = rec.receivedAtMillis,
            )
            if (logRes.isSuccess) synced++
            if (rec.logAmountToSavings && rec.detectedAmount > 0L) {
                addSavingsEntry(
                    amount = rec.detectedAmount,
                    category = if (kind == NotificationKind.REMINDER_REPLY) SavingsCategory.DAILY_JAR else SavingsCategory.UPI_SAVE,
                    note = rec.userNote.ifBlank { rec.title }.take(200),
                    source = if (kind == NotificationKind.REMINDER_REPLY) SavingsSource.REMINDER_REPLY else SavingsSource.NOTIFICATION,
                )
            }
        }
        return synced
    }

    private fun unwrapFirestoreException(error: Throwable): FirebaseFirestoreException? =
        generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
}
