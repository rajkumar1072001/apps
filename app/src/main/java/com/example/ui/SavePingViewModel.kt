package com.example.ui

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.DailyBarPoint
import com.example.data.DateHelpers
import com.example.data.LocalPrefs
import com.example.data.NotificationKind
import com.example.data.NotificationLog
import com.example.data.ReminderCategory
import com.example.data.ReminderItem
import com.example.data.SavePingRepository
import com.example.data.SavingsCategory
import com.example.data.SavingsEntry
import com.example.data.SavingsSource
import com.example.data.UiState
import com.example.data.UserSettings
import com.example.receiver.ReminderScheduler
import com.example.service.NotificationReplyCache
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SavePingViewModel(
    private val repository: SavePingRepository,
    private val currentUserId: String,
    private val displayNameFallback: String,
    private val appContext: Context,
) : ViewModel() {
    private val localPrefs = LocalPrefs(appContext)

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    val settingsState: StateFlow<UiState<UserSettings>> = repository.observeSettings(currentUserId)
        .map { loaded -> loaded ?: UserSettings(userId = currentUserId, displayName = displayNameFallback) }
        .onEach { settings ->
            localPrefs.autoReadAlerts = settings.autoReadAlerts
            localPrefs.captureUpiOnly = settings.captureUpiOnly
            localPrefs.speechLanguage = settings.speechLanguage
            localPrefs.currencySymbol = settings.currencySymbol
        }
        .map<UserSettings, UiState<UserSettings>> { UiState.Success(it) }
        .catch { error -> handleStreamError(error, "settings", ::emit) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading,
        )

    val savingsState: StateFlow<UiState<List<SavingsEntry>>> = repository.observeSavings(currentUserId)
        .map<List<SavingsEntry>, UiState<List<SavingsEntry>>> { UiState.Success(it) }
        .catch { error -> handleStreamError(error, "savings", ::emit) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading,
        )

    val remindersState: StateFlow<UiState<List<ReminderItem>>> = repository.observeReminders(currentUserId)
        .onEach { items ->
            localPrefs.saveCachedReminders(items)
            ReminderScheduler.scheduleAll(appContext, items)
        }
        .map<List<ReminderItem>, UiState<List<ReminderItem>>> { UiState.Success(it) }
        .catch { error -> handleStreamError(error, "reminders", ::emit) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading,
        )

    val notificationsState: StateFlow<UiState<List<NotificationLog>>> =
        repository.observeNotifications(currentUserId)
            .map<List<NotificationLog>, UiState<List<NotificationLog>>> { UiState.Success(it) }
            .catch { error -> handleStreamError(error, "notifications", ::emit) }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading,
            )

    init {
        viewModelScope.launch {
            repository.ensureSettingsAndDefaults(displayNameFallback)
                .onFailure { Log.w(TAG, "Failed to initialize user defaults: ${it.message}") }
            val flushed = repository.flushPendingLocalAlerts(localPrefs)
            if (flushed > 0) {
                _events.tryEmit("Synced $flushed alert(s) captured while away.")
            }
        }
    }

    fun syncPendingAlerts() {
        viewModelScope.launch {
            val flushed = repository.flushPendingLocalAlerts(localPrefs)
            if (flushed > 0) {
                _events.tryEmit("Synced $flushed new alert(s).")
            }
        }
    }

    fun quickSave(amount: Long, category: SavingsCategory = SavingsCategory.DAILY_JAR, note: String = "") {
        viewModelScope.launch {
            val res = repository.addSavingsEntry(
                amount = amount,
                category = category,
                note = note.ifBlank { "Quick deposit" },
                source = SavingsSource.MANUAL,
            )
            res.onSuccess {
                val symbol = (settingsState.value as? UiState.Success)?.data?.currencySymbol ?: "₹"
                _events.tryEmit("Saved ${DateHelpers.formatCurrency(amount, symbol)} to ${category.label}.")
            }.onFailure {
                _events.tryEmit(it.localizedMessage ?: "Couldn't save entry.")
            }
        }
    }

    fun saveEntry(
        existingId: String?,
        amount: Long,
        category: SavingsCategory,
        note: String,
        dateKey: String,
    ) {
        viewModelScope.launch {
            val res = if (existingId.isNullOrBlank()) {
                repository.addSavingsEntry(amount, category, note, dateKey, SavingsSource.MANUAL)
                    .map { Unit }
            } else {
                repository.updateSavingsEntry(existingId, amount, category, note, dateKey)
            }
            res.onSuccess {
                _events.tryEmit(if (existingId.isNullOrBlank()) "Savings entry added." else "Savings entry updated.")
            }.onFailure {
                _events.tryEmit(it.localizedMessage ?: "Couldn't update savings.")
            }
        }
    }

    fun deleteEntry(entryId: String) {
        viewModelScope.launch {
            repository.deleteSavingsEntry(entryId)
                .onSuccess { _events.tryEmit("Savings entry removed.") }
                .onFailure { _events.tryEmit(it.localizedMessage ?: "Couldn't delete entry.") }
        }
    }

    fun saveReminder(
        existingId: String?,
        title: String,
        message: String,
        category: ReminderCategory,
        hour: Int,
        minute: Int,
        enabled: Boolean,
        allowQuickReply: Boolean,
        daysMask: Long,
    ) {
        viewModelScope.launch {
            if (existingId.isNullOrBlank()) {
                repository.addReminder(title, message, category, hour, minute, enabled, allowQuickReply, daysMask)
                    .onSuccess { _events.tryEmit("Reminder scheduled for ${DateHelpers.formatTime(hour, minute)}.") }
                    .onFailure { _events.tryEmit(it.localizedMessage ?: "Couldn't create reminder.") }
            } else {
                repository.updateReminder(existingId, title, message, category, hour, minute, enabled, allowQuickReply, daysMask)
                    .onSuccess { _events.tryEmit("Reminder updated.") }
                    .onFailure { _events.tryEmit(it.localizedMessage ?: "Couldn't update reminder.") }
            }
        }
    }

    fun toggleReminder(item: ReminderItem, enabled: Boolean) {
        viewModelScope.launch {
            repository.toggleReminder(item.id, enabled)
                .onSuccess {
                    if (enabled) {
                        ReminderScheduler.schedule(
                            appContext, item.id, item.title, item.message,
                            item.hour.toInt(), item.minute.toInt(), item.daysMask, item.allowQuickReply,
                        )
                    } else {
                        ReminderScheduler.cancel(appContext, item.id)
                    }
                }
                .onFailure { _events.tryEmit(it.localizedMessage ?: "Couldn't toggle reminder.") }
        }
    }

    fun markReminderDone(item: ReminderItem) {
        viewModelScope.launch {
            repository.markReminderDoneToday(item.id)
                .onSuccess { _events.tryEmit("\"${item.title}\" marked done today.") }
                .onFailure { _events.tryEmit(it.localizedMessage ?: "Couldn't mark reminder done.") }
        }
    }

    fun deleteReminder(reminderId: String) {
        ReminderScheduler.cancel(appContext, reminderId)
        viewModelScope.launch {
            repository.deleteReminder(reminderId)
                .onSuccess { _events.tryEmit("Reminder deleted.") }
                .onFailure { _events.tryEmit(it.localizedMessage ?: "Couldn't delete reminder.") }
        }
    }

    fun updateSettings(
        displayName: String,
        dailyTarget: Long,
        monthlyGoal: Long,
        currencySymbol: String,
        speechLanguage: String,
        autoReadAlerts: Boolean,
        captureUpiOnly: Boolean,
    ) {
        viewModelScope.launch {
            repository.updateSettings(
                displayName = displayName,
                dailyTarget = dailyTarget,
                monthlyGoal = monthlyGoal,
                currencySymbol = currencySymbol,
                speechLanguage = speechLanguage,
                autoReadAlerts = autoReadAlerts,
                captureUpiOnly = captureUpiOnly,
            ).onSuccess {
                _events.tryEmit("Settings saved.")
            }.onFailure {
                _events.tryEmit(it.localizedMessage ?: "Couldn't save settings.")
            }
        }
    }

    fun toggleAutoRead(enabled: Boolean) {
        val current = (settingsState.value as? UiState.Success)?.data ?: return
        localPrefs.autoReadAlerts = enabled
        updateSettings(
            displayName = current.displayName,
            dailyTarget = current.dailyTarget,
            monthlyGoal = current.monthlyGoal,
            currencySymbol = current.currencySymbol,
            speechLanguage = current.speechLanguage,
            autoReadAlerts = enabled,
            captureUpiOnly = current.captureUpiOnly,
        )
    }

    fun logAlertToSavings(alert: NotificationLog, amountOverride: Long = alert.detectedAmount) {
        if (amountOverride <= 0L) return
        viewModelScope.launch {
            val saveRes = repository.addSavingsEntry(
                amount = amountOverride,
                category = SavingsCategory.UPI_SAVE,
                note = "${alert.appName}: ${alert.title}".take(200),
                source = SavingsSource.NOTIFICATION,
            )
            saveRes.onSuccess {
                repository.updateNotificationNote(
                    logId = alert.id,
                    userNote = alert.userNote,
                    detectedAmount = amountOverride,
                    loggedToSavings = true,
                )
                val symbol = (settingsState.value as? UiState.Success)?.data?.currencySymbol ?: "₹"
                _events.tryEmit("Logged ${DateHelpers.formatCurrency(amountOverride, symbol)} from ${alert.appName}.")
            }.onFailure {
                _events.tryEmit(it.localizedMessage ?: "Couldn't log savings.")
            }
        }
    }

    fun saveAlertNote(alert: NotificationLog, note: String, sendReplyToApp: Boolean) {
        viewModelScope.launch {
            var sentDirect = false
            if (sendReplyToApp && note.isNotBlank()) {
                sentDirect = NotificationReplyCache.sendReply(
                    context = appContext,
                    packageName = alert.packageName,
                    title = alert.title,
                    replyText = note.trim(),
                )
            }
            repository.updateNotificationNote(
                logId = alert.id,
                userNote = note,
            ).onSuccess {
                _events.tryEmit(
                    if (sentDirect) "Reply sent to ${alert.appName} & saved."
                    else "Note saved to alert."
                )
            }.onFailure {
                _events.tryEmit(it.localizedMessage ?: "Couldn't save note.")
            }
        }
    }

    fun addManualNote(title: String, note: String, detectedAmount: Long) {
        viewModelScope.launch {
            repository.addNotificationLog(
                appName = "SavePing Note",
                packageName = appContext.packageName,
                title = title.ifBlank { "Quick Note" },
                body = note,
                userNote = note,
                detectedAmount = detectedAmount,
                loggedToSavings = false,
                kind = NotificationKind.MANUAL_NOTE,
            ).onSuccess {
                _events.tryEmit("Note added to Alerts log.")
            }.onFailure {
                _events.tryEmit(it.localizedMessage ?: "Couldn't save note.")
            }
        }
    }

    fun markReadAloud(alert: NotificationLog) {
        viewModelScope.launch {
            repository.incrementReadAloudCount(alert.id, alert.readAloudCount)
        }
    }

    fun deleteAlert(alertId: String) {
        viewModelScope.launch {
            repository.deleteNotificationLog(alertId)
                .onSuccess { _events.tryEmit("Alert removed.") }
                .onFailure { _events.tryEmit(it.localizedMessage ?: "Couldn't delete alert.") }
        }
    }

    fun sendTestInteractiveNotification() {
        val posted = ReminderScheduler.postReminderNotification(
            context = appContext,
            reminderId = "test_interactive",
            title = "SavePing Interactive Alert",
            message = "Tap 'Write / Save' below to type an amount (e.g. 150) or note straight from your notification shade.",
            allowQuickReply = true,
            isTest = true,
        )
        _events.tryEmit(
            if (posted) "Test notification sent! Pull down the shade to try Write / Save."
            else "Allow notification permission first to send alerts."
        )
    }

    fun ringReminderNow(item: ReminderItem) {
        val posted = ReminderScheduler.postReminderNotification(
            context = appContext,
            reminderId = item.id,
            title = item.title,
            message = item.message,
            allowQuickReply = item.allowQuickReply,
            isTest = false,
        )
        _events.tryEmit(
            if (posted) "Sent \"${item.title}\" to your notification shade."
            else "Allow notification permission first to preview reminders."
        )
    }

    fun buildSevenDayBars(entries: List<SavingsEntry>): List<DailyBarPoint> {
        val today = DateHelpers.todayKey()
        val totals = entries.groupBy { it.dateKey }.mapValues { (_, list) -> list.sumOf { it.amount } }
        return DateHelpers.lastNDaysKeys(7).map { (key, label) ->
            DailyBarPoint(
                dateKey = key,
                shortDay = label,
                total = totals[key] ?: 0L,
                isToday = key == today,
            )
        }
    }

    private suspend fun <T> handleStreamError(
        error: Throwable,
        streamName: String,
        emit: suspend (UiState<T>) -> Unit,
    ) {
        val fsError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (fsError == null && error is CancellationException) throw error
        val root = fsError ?: error
        Log.w(TAG, "Error observing $streamName", root)
        emit(UiState.Error(root.localizedMessage ?: "Failed to load $streamName"))
    }

    private companion object {
        const val TAG = "SavePingVM"
        const val STOP_TIMEOUT_MS = 5000L
    }
}
