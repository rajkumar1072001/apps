package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.regex.Pattern

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class SavingsCategory(val label: String) {
    DAILY_JAR("Daily Jar"),
    UPI_SAVE("UPI Save"),
    CASH("Cash"),
    ROUND_UP("Round-up"),
    BONUS("Bonus"),
    BILL_SAVED("Bill Saved");

    companion object {
        fun fromRaw(raw: String): SavingsCategory =
            entries.firstOrNull { it.name == raw } ?: DAILY_JAR
    }
}

enum class SavingsSource(val label: String) {
    MANUAL("Manual"),
    NOTIFICATION("From Alert"),
    REMINDER_REPLY("Reply");

    companion object {
        fun fromRaw(raw: String): SavingsSource =
            entries.firstOrNull { it.name == raw } ?: MANUAL
    }
}

enum class ReminderCategory(val label: String) {
    SAVINGS("Savings"),
    BILL("Bill"),
    HABIT("Habit"),
    PERSONAL("Personal");

    companion object {
        fun fromRaw(raw: String): ReminderCategory =
            entries.firstOrNull { it.name == raw } ?: SAVINGS
    }
}

enum class NotificationKind(val label: String) {
    TRANSACTION("Payment"),
    MESSAGE("Message"),
    REMINDER_REPLY("Reply"),
    MANUAL_NOTE("Note");

    companion object {
        fun fromRaw(raw: String): NotificationKind =
            entries.firstOrNull { it.name == raw } ?: MESSAGE
    }
}

enum class SpeechLocaleOption(val tag: String, val label: String) {
    EN_IN("en-IN", "English (IN)"),
    EN_US("en-US", "English (US)"),
    TA_IN("ta-IN", "தமிழ் (Tamil)");

    companion object {
        fun fromTag(tag: String): SpeechLocaleOption =
            entries.firstOrNull { it.tag == tag } ?: EN_IN
    }
}

@Keep
@IgnoreExtraProperties
data class UserSettings(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val dailyTarget: Long = 200L,
    val monthlyGoal: Long = 6000L,
    val currencySymbol: String = "₹",
    val speechLanguage: String = SpeechLocaleOption.EN_IN.tag,
    val autoReadAlerts: Boolean = false,
    val captureUpiOnly: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class SavingsEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val amount: Long = 0L,
    val category: String = SavingsCategory.DAILY_JAR.name,
    val note: String = "",
    val dateKey: String = DateHelpers.todayKey(),
    val source: String = SavingsSource.MANUAL.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val categoryEnum: SavingsCategory get() = SavingsCategory.fromRaw(category)
    val sourceEnum: SavingsSource get() = SavingsSource.fromRaw(source)
}

@Keep
@IgnoreExtraProperties
data class ReminderItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val message: String = "",
    val category: String = ReminderCategory.SAVINGS.name,
    val hour: Long = 21L,
    val minute: Long = 0L,
    val enabled: Boolean = true,
    val allowQuickReply: Boolean = true,
    val daysMask: Long = 127L,
    val lastCompletedDate: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val categoryEnum: ReminderCategory get() = ReminderCategory.fromRaw(category)
    val isDoneToday: Boolean get() = lastCompletedDate == DateHelpers.todayKey()
}

@Keep
@IgnoreExtraProperties
data class NotificationLog(
    @DocumentId val id: String = "",
    val userId: String = "",
    val appName: String = "",
    val packageName: String = "",
    val title: String = "",
    val body: String = "",
    val userNote: String = "",
    val detectedAmount: Long = 0L,
    val loggedToSavings: Boolean = false,
    val readAloudCount: Long = 0L,
    val kind: String = NotificationKind.MESSAGE.name,
    val receivedAtMillis: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val kindEnum: NotificationKind get() = NotificationKind.fromRaw(kind)
}

data class DailyBarPoint(
    val dateKey: String,
    val shortDay: String,
    val total: Long,
    val isToday: Boolean,
)

object DateHelpers {
    private val keyFormat: SimpleDateFormat
        get() = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    private val displayDayFormat: SimpleDateFormat
        get() = SimpleDateFormat("EEE, dd MMM", Locale.getDefault())

    private val shortWeekdayFormat: SimpleDateFormat
        get() = SimpleDateFormat("EEE", Locale.getDefault())

    private val timeDisplayFormat: SimpleDateFormat
        get() = SimpleDateFormat("h:mm a", Locale.getDefault())

    fun todayKey(): String = keyFormat.format(Date())

    fun monthPrefix(): String = todayKey().take(7)

    fun lastNDaysKeys(n: Int): List<Pair<String, String>> {
        val cal = Calendar.getInstance()
        cal.add(Calendar.DAY_OF_YEAR, -(n - 1))
        return (0 until n).map {
            val key = keyFormat.format(cal.time)
            val label = shortWeekdayFormat.format(cal.time).take(3)
            cal.add(Calendar.DAY_OF_YEAR, 1)
            key to label
        }
    }

    fun formatDateKey(dateKey: String): String {
        val today = todayKey()
        if (dateKey == today) return "Today"
        val cal = Calendar.getInstance()
        cal.add(Calendar.DAY_OF_YEAR, -1)
        if (dateKey == keyFormat.format(cal.time)) return "Yesterday"
        return runCatching {
            val parsed = keyFormat.parse(dateKey) ?: return dateKey
            displayDayFormat.format(parsed)
        }.getOrDefault(dateKey)
    }

    fun formatTime(hour: Int, minute: Int): String {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
            set(Calendar.MINUTE, minute.coerceIn(0, 59))
        }
        return timeDisplayFormat.format(cal.time)
    }

    fun formatRelativeTime(epochMillis: Long): String {
        if (epochMillis <= 0L) return "Just now"
        val diffMin = ((System.currentTimeMillis() - epochMillis) / 60_000L).coerceAtLeast(0L)
        return when {
            diffMin < 1L -> "Just now"
            diffMin < 60L -> "${diffMin}m ago"
            diffMin < 1440L -> "${diffMin / 60L}h ago"
            else -> SimpleDateFormat("dd MMM", Locale.getDefault()).format(Date(epochMillis))
        }
    }

    fun formatCurrency(amount: Long, symbol: String): String {
        val formatter = NumberFormat.getIntegerInstance(Locale("en", "IN"))
        return "$symbol${formatter.format(amount)}"
    }

    fun formatDaysMask(mask: Long): String {
        if (mask == 127L) return "Every day"
        if (mask == 31L) return "Weekdays"
        if (mask == 96L) return "Weekends"
        val names = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
        return names.mapIndexedNotNull { idx, name ->
            if ((mask and (1L shl idx)) != 0L) name else null
        }.joinToString(", ").ifEmpty { "Every day" }
    }

    /** Returns true if the given day mask includes the Calendar day of week (Mon=1 .. Sun=64). */
    fun maskIncludesCalendarDay(mask: Long, calendarDayOfWeek: Int): Boolean {
        val bit = when (calendarDayOfWeek) {
            Calendar.MONDAY -> 0
            Calendar.TUESDAY -> 1
            Calendar.WEDNESDAY -> 2
            Calendar.THURSDAY -> 3
            Calendar.FRIDAY -> 4
            Calendar.SATURDAY -> 5
            Calendar.SUNDAY -> 6
            else -> 0
        }
        return (mask and (1L shl bit)) != 0L
    }

    fun computeStreak(entries: List<SavingsEntry>): Int {
        val savedDays = entries.filter { it.amount > 0L }.map { it.dateKey }.toSet()
        if (savedDays.isEmpty()) return 0
        val cal = Calendar.getInstance()
        var streak = 0
        // If today has no saving yet, start checking from yesterday so active streaks stay visible
        if (!savedDays.contains(keyFormat.format(cal.time))) {
            cal.add(Calendar.DAY_OF_YEAR, -1)
        }
        while (savedDays.contains(keyFormat.format(cal.time))) {
            streak++
            cal.add(Calendar.DAY_OF_YEAR, -1)
        }
        return streak
    }
}

object AmountParser {
    private val currencyPattern: Pattern = Pattern.compile(
        "(?:₹|rs\\.?|inr|\\$|usd)\\s*([0-9][0-9,]*(?:\\.[0-9]{1,2})?)",
        Pattern.CASE_INSENSITIVE,
    )
    private val leadingNumberPattern: Pattern = Pattern.compile("^\\s*([0-9][0-9,]*(?:\\.[0-9]{1,2})?)\\b")
    private val anyNumberPattern: Pattern = Pattern.compile("\\b([0-9]{1,7})\\b")

    private val paymentPackages = setOf(
        "com.google.android.apps.nbu.paisa.user",
        "com.phonepe.app",
        "net.one97.paytm",
        "in.org.npci.upiapp",
        "in.amazon.mShop.android.shopping",
        "com.dreamplug.androidapp",
        "com.mobikwik_new",
    )

    private val paymentKeywords = listOf(
        "credited", "debited", "received", "paid", "sent", "upi",
        "₹", "inr", "rs.", "bank", "txn", "transaction", "saved",
    )

    fun extractAmount(text: String): Long {
        if (text.isBlank()) return 0L
        val m1 = currencyPattern.matcher(text)
        if (m1.find()) {
            return parseRounded(m1.group(1))
        }
        val m2 = leadingNumberPattern.matcher(text)
        if (m2.find()) {
            return parseRounded(m2.group(1))
        }
        return 0L
    }

    /** Used for direct reminder replies like "Saved 250 today" or "150". */
    fun extractReplyAmount(text: String): Long {
        val strict = extractAmount(text)
        if (strict > 0L) return strict
        val m = anyNumberPattern.matcher(text)
        return if (m.find()) parseRounded(m.group(1)) else 0L
    }

    fun isLikelyTransaction(packageName: String, title: String, body: String): Boolean {
        if (packageName in paymentPackages) return true
        val lower = "$title $body".lowercase(Locale.getDefault())
        return paymentKeywords.any { lower.contains(it) }
    }

    private fun parseRounded(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0L
        val cleaned = raw.replace(",", "")
        return cleaned.toDoubleOrNull()?.toLong()?.coerceIn(0L, 10_000_000L) ?: 0L
    }
}
