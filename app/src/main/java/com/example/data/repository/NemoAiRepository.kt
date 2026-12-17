package com.example.data.repository

import android.graphics.Bitmap
import android.util.Log
import com.example.data.model.BudgetItem
import com.example.data.model.ChatMessage
import com.example.data.model.ExtractedOnboardingDraft
import com.example.data.model.ExtractedTransactionDraft
import com.example.data.model.FinanceCatalog
import com.example.data.model.InsightKind
import com.example.data.model.InsightPriority
import com.example.data.model.NemoPersonality
import com.example.data.model.RiskTolerance
import com.example.data.model.SavingsGoal
import com.example.data.model.TransactionItem
import com.example.data.model.TransactionType
import com.example.data.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale

private const val TAG = "NemoAiRepository"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class GeneratedInsightDraft(
    val title: String,
    val message: String,
    val kind: InsightKind,
    val priority: InsightPriority,
    val dueDateLabel: String?
)

data class StatementExtractionResult(
    val summary: String,
    val drafts: List<ExtractedTransactionDraft>
)

class NemoAiRepository {

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase(Locale.US)
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    // --- 1. Conversational Chat Models ---
    private fun createChatModel(
        modelName: String,
        level: ThinkingLevel,
        systemPrompt: String
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
            maxOutputTokens = 2048
        },
        systemInstruction = content { text(systemPrompt) }
    )

    // --- 2. Statement Extraction Schema & Models ---
    private val statementSchema = Schema.obj(
        properties = mapOf(
            "summary" to Schema.string(description = "One-sentence summary of the extracted statement"),
            "transactions" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string(description = "Clean merchant or payee name"),
                        "amount" to Schema.double(description = "Positive numeric amount"),
                        "type" to Schema.enumeration(
                            values = listOf("EXPENSE", "INCOME"),
                            description = "EXPENSE for debits/purchases, INCOME for credits/deposits"
                        ),
                        "category" to Schema.string(
                            description = "One of Food, Housing, Transport, Bills, Shopping, Entertainment, Health, Travel, Education, Salary, Freelance, Investments, Bonus, Other"
                        ),
                        "note" to Schema.string(description = "Short detail or card/account hint"),
                        "dateIso" to Schema.string(description = "Transaction date in yyyy-MM-dd format if present, else empty")
                    ),
                    optionalProperties = listOf("note", "dateIso")
                ),
                description = "Extracted bank statement transactions"
            )
        )
    )

    private fun statementConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = statementSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryStatementModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = statementConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackStatementModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = statementConfig(ThinkingLevel.MINIMAL)
        )
    }

    // --- 3. Onboarding / Voice Extraction Schema & Models ---
    private val onboardingSchema = Schema.obj(
        properties = mapOf(
            "monthlyIncome" to Schema.double(description = "Monthly income numeric value", nullable = true),
            "monthlySavingsTarget" to Schema.double(description = "Monthly savings target numeric value", nullable = true),
            "currencyCode" to Schema.string(description = "3-letter ISO currency code like USD, INR, EUR, GBP", nullable = true),
            "riskTolerance" to Schema.enumeration(
                values = listOf("CONSERVATIVE", "BALANCED", "GROWTH"),
                description = "Inferred financial risk appetite"
            ),
            "financialGoalSummary" to Schema.string(description = "Concise summary of user's main financial goal", nullable = true),
            "initialExpenseTitle" to Schema.string(description = "Optional expense title if mentioned", nullable = true),
            "initialExpenseAmount" to Schema.double(description = "Optional expense amount if mentioned", nullable = true),
            "initialExpenseCategory" to Schema.string(description = "Optional expense category", nullable = true)
        ),
        optionalProperties = listOf(
            "monthlyIncome", "monthlySavingsTarget", "currencyCode",
            "riskTolerance", "financialGoalSummary",
            "initialExpenseTitle", "initialExpenseAmount", "initialExpenseCategory"
        )
    )

    private fun onboardingConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = onboardingSchema
        maxOutputTokens = 2048
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryOnboardingModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = onboardingConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackOnboardingModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = onboardingConfig(ThinkingLevel.MINIMAL)
        )
    }

    // --- 4. Insights & Reminders Schema & Models ---
    private val insightsSchema = Schema.obj(
        properties = mapOf(
            "items" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string(description = "Short punchy title under 60 chars"),
                        "message" to Schema.string(description = "Actionable, specific financial insight or reminder under 220 chars"),
                        "kind" to Schema.enumeration(values = listOf("INSIGHT", "REMINDER", "BUDGET_ALERT")),
                        "priority" to Schema.enumeration(values = listOf("LOW", "MEDIUM", "HIGH")),
                        "dueDateLabel" to Schema.string(description = "Short label like 'Due Dec 20' or 'This week'", nullable = true)
                    ),
                    optionalProperties = listOf("dueDateLabel")
                ),
                description = "3 personalized insights or reminders"
            )
        )
    )

    private fun insightsConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = insightsSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryInsightsModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = insightsConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackInsightsModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = insightsConfig(ThinkingLevel.MINIMAL)
        )
    }

    // --- Public Operations ---

    suspend fun streamNemoReply(
        userMessage: String,
        historyMessages: List<ChatMessage>,
        profile: UserProfile?,
        transactions: List<TransactionItem>,
        budgets: List<BudgetItem>,
        goals: List<SavingsGoal>,
        onDelta: (String) -> Unit
    ): String {
        val systemPrompt = buildNemoSystemInstruction(profile, transactions, budgets, goals)
        val primary = createChatModel(PRIMARY_MODEL, ThinkingLevel.LOW, systemPrompt)
        val fallback = createChatModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, systemPrompt)

        val sdkHistory: List<Content> = historyMessages.takeLast(14).map { msg ->
            val role = if (msg.role == "NEMO") "model" else "user"
            content(role) { text(msg.text) }
        }

        return runWithFallback(primary, fallback) { model ->
            val chat = model.startChat(history = sdkHistory)
            val accumulated = StringBuilder()
            chat.sendMessageStream(userMessage).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    onDelta(accumulated.toString())
                }
            }
            accumulated.toString().trim()
        }
    }

    suspend fun extractTransactionsFromText(
        rawText: String,
        currencyCode: String
    ): StatementExtractionResult {
        val prompt = """
            Extract all financial transactions from the following bank statement, CSV, or receipt text.
            User's default currency is $currencyCode.
            Normalize category to one of: Food, Housing, Transport, Bills, Shopping, Entertainment, Health, Travel, Education, Salary, Freelance, Investments, Bonus, Other.
            Return positive numeric amounts and set type to EXPENSE or INCOME.
            Statement content:
            $rawText
        """.trimIndent()

        val jsonString = runWithFallback(primaryStatementModel, fallbackStatementModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }
        return parseStatementJson(jsonString)
    }

    suspend fun extractTransactionsFromImage(
        bitmap: Bitmap,
        currencyCode: String
    ): StatementExtractionResult {
        val prompt = content {
            image(bitmap)
            text(
                """
                Read this bank statement screenshot or receipt image carefully.
                Extract every line item / transaction with merchant title, positive amount, EXPENSE or INCOME, category, optional note, and yyyy-MM-dd date if visible.
                User currency is $currencyCode.
                """.trimIndent()
            )
        }

        val jsonString = runWithFallback(primaryStatementModel, fallbackStatementModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }
        return parseStatementJson(jsonString)
    }

    suspend fun extractTransactionsFromPdf(
        pdfBytes: ByteArray,
        currencyCode: String
    ): StatementExtractionResult {
        val prompt = content {
            inlineData(pdfBytes, "application/pdf")
            text(
                """
                Extract all debit and credit transactions from this PDF bank statement.
                User currency is $currencyCode.
                Return clean merchant titles, positive amounts, EXPENSE or INCOME, category, note, and yyyy-MM-dd date if present.
                """.trimIndent()
            )
        }

        val jsonString = runWithFallback(primaryStatementModel, fallbackStatementModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }
        return parseStatementJson(jsonString)
    }

    suspend fun parseVoiceOnboarding(spokenInput: String): ExtractedOnboardingDraft {
        val prompt = """
            Parse this user's spoken or typed financial onboarding description into structured profile fields.
            Extract monthlyIncome, monthlySavingsTarget, currencyCode (3-letter ISO if stated), riskTolerance (CONSERVATIVE, BALANCED, or GROWTH), financialGoalSummary, and if they mentioned an initial expense or bill, extract it too.
            User input: "$spokenInput"
        """.trimIndent()

        val jsonString = runWithFallback(primaryOnboardingModel, fallbackOnboardingModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        val obj = JSONObject(jsonString)
        return ExtractedOnboardingDraft(
            monthlyIncome = if (obj.has("monthlyIncome") && !obj.isNull("monthlyIncome")) obj.optDouble("monthlyIncome").takeIf { !it.isNaN() } else null,
            monthlySavingsTarget = if (obj.has("monthlySavingsTarget") && !obj.isNull("monthlySavingsTarget")) obj.optDouble("monthlySavingsTarget").takeIf { !it.isNaN() } else null,
            currencyCode = obj.optString("currencyCode", "").takeIf { it.isNotBlank() && it != "null" },
            riskTolerance = obj.optString("riskTolerance", "").takeIf { it.isNotBlank() && it != "null" }?.let { RiskTolerance.fromRaw(it) },
            financialGoalSummary = obj.optString("financialGoalSummary", "").takeIf { it.isNotBlank() && it != "null" },
            initialExpenseTitle = obj.optString("initialExpenseTitle", "").takeIf { it.isNotBlank() && it != "null" },
            initialExpenseAmount = if (obj.has("initialExpenseAmount") && !obj.isNull("initialExpenseAmount")) obj.optDouble("initialExpenseAmount").takeIf { !it.isNaN() && it > 0.0 } else null,
            initialExpenseCategory = obj.optString("initialExpenseCategory", "").takeIf { it.isNotBlank() && it != "null" }
        )
    }

    suspend fun parseQuickVoiceTransaction(spokenInput: String, currencyCode: String): ExtractedTransactionDraft? {
        val prompt = """
            Parse this single spoken or typed transaction into JSON. Default currency: $currencyCode.
            Input: "$spokenInput"
        """.trimIndent()
        val jsonString = runWithFallback(primaryStatementModel, fallbackStatementModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }
        return parseStatementJson(jsonString).drafts.firstOrNull()
    }

    suspend fun generatePersonalizedInsights(
        profile: UserProfile?,
        transactions: List<TransactionItem>,
        budgets: List<BudgetItem>,
        goals: List<SavingsGoal>
    ): List<GeneratedInsightDraft> {
        val contextSummary = buildFinancialSummaryText(profile, transactions, budgets, goals)
        val prompt = """
            Based on this user's live financial snapshot, generate 3 personalized, concrete insights, budget alerts, or reminders.
            Reference real numbers, categories, or goals from their snapshot when available. Keep advice practical and encouraging.
            Snapshot:
            $contextSummary
        """.trimIndent()

        val jsonString = runWithFallback(primaryInsightsModel, fallbackInsightsModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        val root = JSONObject(jsonString)
        val arr = root.optJSONArray("items") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val title = item.optString("title").trim()
                val message = item.optString("message").trim()
                if (title.isNotEmpty() && message.isNotEmpty()) {
                    add(
                        GeneratedInsightDraft(
                            title = title.take(120),
                            message = message.take(600),
                            kind = InsightKind.fromRaw(item.optString("kind")),
                            priority = InsightPriority.fromRaw(item.optString("priority")),
                            dueDateLabel = item.optString("dueDateLabel", "").takeIf { it.isNotBlank() && it != "null" }?.take(40)
                        )
                    )
                }
            }
        }
    }

    private fun parseStatementJson(jsonString: String): StatementExtractionResult {
        val root = JSONObject(jsonString)
        val summary = root.optString("summary", "Extracted transactions ready to review.")
        val arr = root.optJSONArray("transactions")
        val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val drafts = buildList {
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val title = obj.optString("title").trim()
                    val amount = obj.optDouble("amount", 0.0)
                    if (title.isNotEmpty() && !amount.isNaN() && amount > 0.0) {
                        val dateStr = obj.optString("dateIso", "").trim()
                        val epoch = if (dateStr.isNotEmpty()) {
                            runCatching { dateFormat.parse(dateStr)?.time }.getOrNull() ?: System.currentTimeMillis()
                        } else {
                            System.currentTimeMillis()
                        }
                        add(
                            ExtractedTransactionDraft(
                                title = title.take(100),
                                amount = amount,
                                type = TransactionType.fromRaw(obj.optString("type")),
                                category = obj.optString("category", "Other").ifBlank { "Other" }.take(40),
                                note = obj.optString("note", "").takeIf { it != "null" }.orEmpty().take(300),
                                dateEpochMillis = epoch
                            )
                        )
                    }
                }
            }
        }
        return StatementExtractionResult(summary = summary, drafts = drafts)
    }

    private fun buildNemoSystemInstruction(
        profile: UserProfile?,
        transactions: List<TransactionItem>,
        budgets: List<BudgetItem>,
        goals: List<SavingsGoal>
    ): String {
        val personality = NemoPersonality.fromRaw(profile?.nemoPersonality)
        val toneGuide = when (personality) {
            NemoPersonality.CHEERFUL -> "Warm, playful, ocean-themed buddy who celebrates wins and gently nudges overspending."
            NemoPersonality.COACH -> "Crisp, direct, action-oriented money coach who gives clear next steps and accountability."
            NemoPersonality.ANALYST -> "Calm, analytical financial strategist who highlights ratios, trends, and trade-offs."
        }
        val snapshot = buildFinancialSummaryText(profile, transactions, budgets, goals)
        return """
            You are Nemo, an intelligent, friendly clownfish AI personal finance companion inside the Nemo AI mobile app.
            Tone style: $toneGuide
            Keep responses concise (2-5 short sentences or clean bullet points) and grounded in the user's actual numbers below. Never invent transactions that aren't in the snapshot.
            Live Financial Context:
            $snapshot
        """.trimIndent()
    }

    private fun buildFinancialSummaryText(
        profile: UserProfile?,
        transactions: List<TransactionItem>,
        budgets: List<BudgetItem>,
        goals: List<SavingsGoal>
    ): String {
        val currency = profile?.currencyCode ?: "USD"
        val totalIncome = transactions.filter { it.type == TransactionType.INCOME.name }.sumOf { it.amount }
        val totalExpenses = transactions.filter { it.type == TransactionType.EXPENSE.name }.sumOf { it.amount }
        val byCategory = transactions
            .filter { it.type == TransactionType.EXPENSE.name }
            .groupBy { it.category }
            .mapValues { (_, list) -> list.sumOf { it.amount } }
            .entries
            .sortedByDescending { it.value }
            .take(5)
            .joinToString(", ") { "${it.key}: ${FinanceCatalog.formatMoney(it.value, currency)}" }

        val budgetText = budgets.joinToString("; ") { b ->
            val spent = transactions.filter { it.type == TransactionType.EXPENSE.name && it.category.equals(b.category, ignoreCase = true) }.sumOf { it.amount }
            "${b.category}: ${FinanceCatalog.formatMoney(spent, currency)}/${FinanceCatalog.formatMoney(b.monthlyLimit, currency)}"
        }.ifBlank { "No budgets set yet" }

        val goalText = goals.joinToString("; ") { g ->
            "${g.name}: ${FinanceCatalog.formatMoney(g.savedAmount, currency)}/${FinanceCatalog.formatMoney(g.targetAmount, currency)}"
        }.ifBlank { "No savings goals set yet" }

        val recentTx = transactions.take(8).joinToString("; ") { tx ->
            "${tx.title} (${tx.type}, ${tx.category}, ${FinanceCatalog.formatMoney(tx.amount, currency)})"
        }.ifBlank { "No transactions logged yet" }

        return """
            User: ${profile?.displayName ?: "Explorer"}, Currency: $currency
            Profile Monthly Income Target: ${FinanceCatalog.formatMoney(profile?.monthlyIncome ?: 0.0, currency)}, Savings Target: ${FinanceCatalog.formatMoney(profile?.monthlySavingsTarget ?: 0.0, currency)}, Risk: ${profile?.riskTolerance ?: "BALANCED"}
            Goal Focus: ${profile?.financialGoalSummary ?: "General wealth building"}
            Logged Income: ${FinanceCatalog.formatMoney(totalIncome, currency)}, Logged Expenses: ${FinanceCatalog.formatMoney(totalExpenses, currency)}, Net: ${FinanceCatalog.formatMoney(totalIncome - totalExpenses, currency)}
            Top Expense Categories: ${byCategory.ifBlank { "None" }}
            Budgets: $budgetText
            Savings Goals: $goalText
            Recent Transactions: $recentTx
        """.trimIndent()
    }
}
