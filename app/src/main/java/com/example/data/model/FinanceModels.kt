package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Currency
import java.util.Date
import java.util.Locale

enum class RiskTolerance(val label: String, val subtitle: String) {
    CONSERVATIVE("Steady Saver", "Prioritize cash cushion & low-risk stability"),
    BALANCED("Balanced Reef", "Mix safety buffers with steady wealth growth"),
    GROWTH("Bold Explorer", "Maximize investments & aggressive targets");

    companion object {
        fun fromRaw(raw: String?): RiskTolerance =
            entries.firstOrNull { it.name == raw } ?: BALANCED
    }
}

enum class NemoPersonality(val label: String, val description: String) {
    CHEERFUL("Cheerful Buddy", "Warm, upbeat encouragement & gentle nudges"),
    COACH("Strict Coach", "Direct accountability & crisp budget guardrails"),
    ANALYST("Calm Analyst", "Data-rich breakdowns & optimization ratios");

    companion object {
        fun fromRaw(raw: String?): NemoPersonality =
            entries.firstOrNull { it.name == raw } ?: CHEERFUL
    }
}

enum class TransactionType(val label: String) {
    EXPENSE("Expense"),
    INCOME("Income");

    companion object {
        fun fromRaw(raw: String?): TransactionType =
            entries.firstOrNull { it.name == raw } ?: EXPENSE
    }
}

enum class TransactionSource(val label: String) {
    MANUAL("Manual"),
    VOICE("Voice"),
    STATEMENT("Statement");

    companion object {
        fun fromRaw(raw: String?): TransactionSource =
            entries.firstOrNull { it.name == raw } ?: MANUAL
    }
}

enum class InsightKind(val label: String) {
    INSIGHT("Insight"),
    REMINDER("Reminder"),
    BUDGET_ALERT("Budget Alert");

    companion object {
        fun fromRaw(raw: String?): InsightKind =
            entries.firstOrNull { it.name == raw } ?: INSIGHT
    }
}

enum class InsightPriority {
    LOW, MEDIUM, HIGH;

    companion object {
        fun fromRaw(raw: String?): InsightPriority =
            entries.firstOrNull { it.name == raw } ?: MEDIUM
    }
}

enum class NemoMood {
    HAPPY, THINKING, CELEBRATING, ALERT, WAVING;

    companion object {
        fun fromRaw(raw: String?): NemoMood =
            entries.firstOrNull { it.name == raw?.uppercase(Locale.US) } ?: HAPPY
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String? = null,
    val currencyCode: String = "USD",
    val monthlyIncome: Double = 0.0,
    val monthlySavingsTarget: Double = 0.0,
    val riskTolerance: String = RiskTolerance.BALANCED.name,
    val financialGoalSummary: String? = null,
    val onboardingCompleted: Boolean = false,
    val notificationsEnabled: Boolean = true,
    val dailyReminderHour: Long = 9L,
    val nemoPersonality: String = NemoPersonality.CHEERFUL.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class TransactionItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val amount: Double = 0.0,
    val type: String = TransactionType.EXPENSE.name,
    val category: String = "Food",
    val note: String? = null,
    val dateEpochMillis: Long = System.currentTimeMillis(),
    val source: String = TransactionSource.MANUAL.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class BudgetItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val category: String = "Food",
    val monthlyLimit: Double = 500.0,
    val alertThresholdPercent: Long = 80L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SavingsGoal(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val targetAmount: Double = 1000.0,
    val savedAmount: Double = 0.0,
    val targetDateLabel: String? = null,
    val iconKey: String = "savings",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val role: String = "USER",
    val text: String = "",
    val moodTag: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class InsightItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val message: String = "",
    val kind: String = InsightKind.INSIGHT.name,
    val priority: String = InsightPriority.MEDIUM.name,
    val acknowledged: Boolean = false,
    val dueDateLabel: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class ExtractedTransactionDraft(
    val title: String,
    val amount: Double,
    val type: TransactionType,
    val category: String,
    val note: String,
    val dateEpochMillis: Long,
    val selected: Boolean = true
)

data class ExtractedOnboardingDraft(
    val monthlyIncome: Double?,
    val monthlySavingsTarget: Double?,
    val currencyCode: String?,
    val riskTolerance: RiskTolerance?,
    val financialGoalSummary: String?,
    val initialExpenseTitle: String?,
    val initialExpenseAmount: Double?,
    val initialExpenseCategory: String?
)

object FinanceCatalog {
    val expenseCategories = listOf(
        "Food", "Housing", "Transport", "Bills", "Shopping",
        "Entertainment", "Health", "Travel", "Education", "Other"
    )
    val incomeCategories = listOf("Salary", "Freelance", "Investments", "Bonus", "Other")
    val currencies = listOf("USD", "INR", "EUR", "GBP", "CAD", "AUD")
    val goalIconKeys = listOf("savings", "flight", "home", "emergency", "laptop", "education")

    fun formatMoney(amount: Double, currencyCode: String): String {
        return try {
            val format = NumberFormat.getCurrencyInstance(Locale.US)
            format.currency = Currency.getInstance(currencyCode.ifBlank { "USD" })
            format.maximumFractionDigits = if (amount % 1.0 == 0.0) 0 else 2
            format.format(amount)
        } catch (_: Exception) {
            val symbol = when (currencyCode) {
                "INR" -> "₹"
                "EUR" -> "€"
                "GBP" -> "£"
                else -> "$"
            }
            "$symbol${String.format(Locale.US, "%.2f", amount)}"
        }
    }

    fun formatShortDate(epochMillis: Long): String {
        val formatter = SimpleDateFormat("MMM d", Locale.US)
        return formatter.format(Date(epochMillis))
    }

    fun formatFullDate(epochMillis: Long): String {
        val formatter = SimpleDateFormat("MMM d, yyyy", Locale.US)
        return formatter.format(Date(epochMillis))
    }
}
