package com.example.ui.viewmodel

import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.BudgetItem
import com.example.data.model.ChatMessage
import com.example.data.model.ExtractedOnboardingDraft
import com.example.data.model.ExtractedTransactionDraft
import com.example.data.model.InsightItem
import com.example.data.model.InsightKind
import com.example.data.model.InsightPriority
import com.example.data.model.NemoMood
import com.example.data.model.NemoPersonality
import com.example.data.model.RiskTolerance
import com.example.data.model.SavingsGoal
import com.example.data.model.TransactionItem
import com.example.data.model.TransactionSource
import com.example.data.model.TransactionType
import com.example.data.model.UserProfile
import com.example.data.repository.FinanceRepository
import com.example.data.repository.NemoAiRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "FinanceViewModel"
private const val STOP_TIMEOUT_MS = 5000L

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

sealed interface AiTaskState {
    data object Idle : AiTaskState
    data object Loading : AiTaskState
    data class Success(val message: String) : AiTaskState
    data class Error(val message: String) : AiTaskState
}

data class BudgetProgress(
    val budget: BudgetItem,
    val spent: Double,
    val ratio: Float,
    val isOverThreshold: Boolean,
    val isOverLimit: Boolean
)

data class DashboardSnapshot(
    val totalIncome: Double = 0.0,
    val totalExpenses: Double = 0.0,
    val netCashflow: Double = 0.0,
    val savingsRatePercent: Int = 0,
    val categoryTotals: List<Pair<String, Double>> = emptyList(),
    val budgetProgress: List<BudgetProgress> = emptyList(),
    val activeInsightCount: Int = 0
)

class FinanceViewModel(
    private val financeRepo: FinanceRepository,
    private val aiRepo: NemoAiRepository,
    val currentUserId: String,
    private val userDisplayName: String?,
    private val userEmail: String?
) : ViewModel() {

    private fun <T> unwrapFirestoreError(error: Throwable, label: String): UiState<T> {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) {
            throw error
        }
        val root = firestoreError ?: error
        Log.w(TAG, "Error observing $label", root)
        return UiState.Error(root.localizedMessage ?: "Unable to load $label")
    }

    val profileState: StateFlow<UiState<UserProfile?>> = financeRepo.observeProfile(currentUserId)
        .map<UserProfile?, UiState<UserProfile?>> { UiState.Success(it) }
        .catch { emit(unwrapFirestoreError(it, "profile")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val transactionsState: StateFlow<UiState<List<TransactionItem>>> = financeRepo.observeTransactions(currentUserId)
        .map<List<TransactionItem>, UiState<List<TransactionItem>>> { UiState.Success(it) }
        .catch { emit(unwrapFirestoreError(it, "transactions")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val budgetsState: StateFlow<UiState<List<BudgetItem>>> = financeRepo.observeBudgets(currentUserId)
        .map<List<BudgetItem>, UiState<List<BudgetItem>>> { UiState.Success(it) }
        .catch { emit(unwrapFirestoreError(it, "budgets")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val goalsState: StateFlow<UiState<List<SavingsGoal>>> = financeRepo.observeGoals(currentUserId)
        .map<List<SavingsGoal>, UiState<List<SavingsGoal>>> { UiState.Success(it) }
        .catch { emit(unwrapFirestoreError(it, "goals")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val chatState: StateFlow<UiState<List<ChatMessage>>> = financeRepo.observeChatMessages(currentUserId)
        .map<List<ChatMessage>, UiState<List<ChatMessage>>> { UiState.Success(it) }
        .catch { emit(unwrapFirestoreError(it, "chat history")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val insightsState: StateFlow<UiState<List<InsightItem>>> = financeRepo.observeInsights(currentUserId)
        .map<List<InsightItem>, UiState<List<InsightItem>>> { UiState.Success(it) }
        .catch { emit(unwrapFirestoreError(it, "insights")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val dashboardSnapshot: StateFlow<DashboardSnapshot> = combine(
        profileState,
        transactionsState,
        budgetsState,
        insightsState
    ) { profSt, txSt, budSt, insSt ->
        val profile = (profSt as? UiState.Success)?.data
        val txs = (txSt as? UiState.Success)?.data.orEmpty()
        val budgets = (budSt as? UiState.Success)?.data.orEmpty()
        val insights = (insSt as? UiState.Success)?.data.orEmpty()

        val loggedIncome = txs.filter { it.type == TransactionType.INCOME.name }.sumOf { it.amount }
        val totalIncome = if (loggedIncome > 0.0) loggedIncome else (profile?.monthlyIncome ?: 0.0)
        val totalExpenses = txs.filter { it.type == TransactionType.EXPENSE.name }.sumOf { it.amount }
        val net = totalIncome - totalExpenses
        val savingsRate = if (totalIncome > 0.0) ((net / totalIncome) * 100.0).toInt().coerceIn(-100, 100) else 0

        val catTotals = txs
            .filter { it.type == TransactionType.EXPENSE.name }
            .groupBy { it.category }
            .mapValues { (_, list) -> list.sumOf { it.amount } }
            .entries
            .sortedByDescending { it.value }
            .map { it.key to it.value }

        val budProgress = budgets.map { budget ->
            val spent = txs
                .filter { it.type == TransactionType.EXPENSE.name && it.category.equals(budget.category, ignoreCase = true) }
                .sumOf { it.amount }
            val ratio = if (budget.monthlyLimit > 0.0) (spent / budget.monthlyLimit).toFloat() else 0f
            val threshold = budget.alertThresholdPercent.toFloat() / 100f
            BudgetProgress(
                budget = budget,
                spent = spent,
                ratio = ratio,
                isOverThreshold = ratio >= threshold,
                isOverLimit = ratio >= 1.0f
            )
        }.sortedByDescending { it.ratio }

        DashboardSnapshot(
            totalIncome = totalIncome,
            totalExpenses = totalExpenses,
            netCashflow = net,
            savingsRatePercent = savingsRate,
            categoryTotals = catTotals,
            budgetProgress = budProgress,
            activeInsightCount = insights.count { !it.acknowledged }
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), DashboardSnapshot())

    // --- Transient Action & AI States ---
    private val _actionBanner = MutableStateFlow<String?>(null)
    val actionBanner: StateFlow<String?> = _actionBanner.asStateFlow()

    private val _onboardingAiState = MutableStateFlow<AiTaskState>(AiTaskState.Idle)
    val onboardingAiState: StateFlow<AiTaskState> = _onboardingAiState.asStateFlow()

    private val _parsedOnboardingDraft = MutableStateFlow<ExtractedOnboardingDraft?>(null)
    val parsedOnboardingDraft: StateFlow<ExtractedOnboardingDraft?> = _parsedOnboardingDraft.asStateFlow()

    private val _statementAiState = MutableStateFlow<AiTaskState>(AiTaskState.Idle)
    val statementAiState: StateFlow<AiTaskState> = _statementAiState.asStateFlow()

    private val _extractedDrafts = MutableStateFlow<List<ExtractedTransactionDraft>>(emptyList())
    val extractedDrafts: StateFlow<List<ExtractedTransactionDraft>> = _extractedDrafts.asStateFlow()

    private val _statementSummary = MutableStateFlow<String?>(null)
    val statementSummary: StateFlow<String?> = _statementSummary.asStateFlow()

    private val _isNemoStreaming = MutableStateFlow(false)
    val isNemoStreaming: StateFlow<Boolean> = _isNemoStreaming.asStateFlow()

    private val _streamingNemoText = MutableStateFlow("")
    val streamingNemoText: StateFlow<String> = _streamingNemoText.asStateFlow()

    private val _nemoMood = MutableStateFlow(NemoMood.WAVING)
    val nemoMood: StateFlow<NemoMood> = _nemoMood.asStateFlow()

    private val _chatError = MutableStateFlow<String?>(null)
    val chatError: StateFlow<String?> = _chatError.asStateFlow()

    private val _insightsAiState = MutableStateFlow<AiTaskState>(AiTaskState.Idle)
    val insightsAiState: StateFlow<AiTaskState> = _insightsAiState.asStateFlow()

    fun clearBanner() {
        _actionBanner.value = null
    }

    fun clearChatError() {
        _chatError.value = null
    }

    fun setNemoMood(mood: NemoMood) {
        _nemoMood.value = mood
    }

    fun currentDisplayName(): String {
        val prof = (profileState.value as? UiState.Success)?.data
        return prof?.displayName?.takeIf { it.isNotBlank() }
            ?: userDisplayName?.takeIf { it.isNotBlank() }
            ?: "Explorer"
    }

    fun currentCurrency(): String {
        val prof = (profileState.value as? UiState.Success)?.data
        return prof?.currencyCode?.ifBlank { "USD" } ?: "USD"
    }

    // --- Onboarding ---
    fun parseVoiceOnboarding(spokenText: String) {
        if (spokenText.isBlank()) return
        viewModelScope.launch {
            _onboardingAiState.value = AiTaskState.Loading
            try {
                val draft = aiRepo.parseVoiceOnboarding(spokenText)
                _parsedOnboardingDraft.value = draft
                _onboardingAiState.value = AiTaskState.Success("Nemo filled in your details! Review and confirm below.")
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Voice onboarding timed out", e)
                _onboardingAiState.value = AiTaskState.Error("Nemo took too long to process. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Voice onboarding failed", e)
                _onboardingAiState.value = AiTaskState.Error(e.localizedMessage ?: "Could not parse voice input.")
            }
        }
    }

    fun saveOnboarding(
        displayName: String,
        currencyCode: String,
        monthlyIncome: Double,
        monthlySavingsTarget: Double,
        riskTolerance: RiskTolerance,
        financialGoalSummary: String,
        personality: NemoPersonality,
        optionalExpenseTitle: String?,
        optionalExpenseAmount: Double?,
        optionalExpenseCategory: String?
    ) {
        viewModelScope.launch {
            _onboardingAiState.value = AiTaskState.Loading
            val res = financeRepo.saveOnboardingProfile(
                userId = currentUserId,
                displayName = displayName.ifBlank { currentDisplayName() },
                email = userEmail,
                currencyCode = currencyCode,
                monthlyIncome = monthlyIncome,
                monthlySavingsTarget = monthlySavingsTarget,
                riskTolerance = riskTolerance,
                financialGoalSummary = financialGoalSummary,
                personality = personality
            )
            if (res.isFailure) {
                _onboardingAiState.value = AiTaskState.Error(
                    res.exceptionOrNull()?.localizedMessage ?: "Failed to save profile."
                )
                return@launch
            }

            if (!optionalExpenseTitle.isNullOrBlank() && optionalExpenseAmount != null && optionalExpenseAmount > 0.0) {
                financeRepo.addTransaction(
                    userId = currentUserId,
                    title = optionalExpenseTitle,
                    amount = optionalExpenseAmount,
                    type = TransactionType.EXPENSE,
                    category = optionalExpenseCategory ?: "Other",
                    source = TransactionSource.VOICE
                )
            }

            // Seed Nemo's welcoming greeting in chat history
            financeRepo.addChatMessage(
                userId = currentUserId,
                role = "NEMO",
                text = "Splash! Welcome aboard, ${displayName.ifBlank { currentDisplayName() }}. I've set up your ${currencyCode.uppercase()} reef with a ${riskTolerance.label} compass. Ask me anything about your spending, or upload a bank statement to jump right in!",
                moodTag = NemoMood.CELEBRATING
            )
            _nemoMood.value = NemoMood.CELEBRATING
            _onboardingAiState.value = AiTaskState.Idle
        }
    }

    // --- Transactions & Voice Quick Add ---
    fun addManualTransaction(
        title: String,
        amount: Double,
        type: TransactionType,
        category: String,
        note: String?,
        source: TransactionSource = TransactionSource.MANUAL
    ) {
        viewModelScope.launch {
            val res = financeRepo.addTransaction(
                userId = currentUserId,
                title = title,
                amount = amount,
                type = type,
                category = category,
                note = note,
                source = source
            )
            if (res.isSuccess) {
                _nemoMood.value = if (type == TransactionType.INCOME) NemoMood.CELEBRATING else NemoMood.HAPPY
                _actionBanner.value = "Saved $title"
            } else {
                _actionBanner.value = res.exceptionOrNull()?.localizedMessage ?: "Could not save transaction."
            }
        }
    }

    fun addQuickVoiceTransaction(spokenText: String) {
        if (spokenText.isBlank()) return
        viewModelScope.launch {
            _actionBanner.value = "Nemo is listening & categorizing..."
            try {
                val draft = aiRepo.parseQuickVoiceTransaction(spokenText, currentCurrency())
                if (draft == null) {
                    _actionBanner.value = "Could not detect an amount. Try: 'Spent 14.50 on lunch'."
                    return@launch
                }
                val res = financeRepo.addTransaction(
                    userId = currentUserId,
                    title = draft.title,
                    amount = draft.amount,
                    type = draft.type,
                    category = draft.category,
                    note = draft.note,
                    dateEpochMillis = draft.dateEpochMillis,
                    source = TransactionSource.VOICE
                )
                _actionBanner.value = if (res.isSuccess) {
                    "Logged ${draft.title} (${draft.category})"
                } else {
                    res.exceptionOrNull()?.localizedMessage ?: "Save failed."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Quick voice transaction failed", e)
                _actionBanner.value = e.localizedMessage ?: "Voice parsing failed."
            }
        }
    }

    fun deleteTransaction(id: String) {
        viewModelScope.launch {
            val res = financeRepo.deleteTransaction(currentUserId, id)
            if (res.isFailure) {
                _actionBanner.value = res.exceptionOrNull()?.localizedMessage ?: "Failed to delete transaction."
            }
        }
    }

    // --- Bank Statement Upload & Extraction ---
    fun extractStatementFromText(rawText: String) {
        if (rawText.isBlank()) return
        viewModelScope.launch {
            _statementAiState.value = AiTaskState.Loading
            try {
                val result = aiRepo.extractTransactionsFromText(rawText, currentCurrency())
                _statementSummary.value = result.summary
                _extractedDrafts.value = result.drafts
                _statementAiState.value = if (result.drafts.isEmpty()) {
                    AiTaskState.Error("No transactions found in the text.")
                } else {
                    AiTaskState.Success("Found ${result.drafts.size} transactions")
                }
            } catch (e: TimeoutCancellationException) {
                _statementAiState.value = AiTaskState.Error("Extraction timed out. Try a shorter excerpt.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Text statement extraction failed", e)
                _statementAiState.value = AiTaskState.Error(e.localizedMessage ?: "Statement extraction failed.")
            }
        }
    }

    fun extractStatementFromImage(bitmap: Bitmap) {
        viewModelScope.launch {
            _statementAiState.value = AiTaskState.Loading
            try {
                val result = aiRepo.extractTransactionsFromImage(bitmap, currentCurrency())
                _statementSummary.value = result.summary
                _extractedDrafts.value = result.drafts
                _statementAiState.value = if (result.drafts.isEmpty()) {
                    AiTaskState.Error("No readable transactions found in image.")
                } else {
                    AiTaskState.Success("Extracted ${result.drafts.size} items from image")
                }
            } catch (e: TimeoutCancellationException) {
                _statementAiState.value = AiTaskState.Error("Image analysis timed out. Please retry.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Image statement extraction failed", e)
                _statementAiState.value = AiTaskState.Error(e.localizedMessage ?: "Image extraction failed.")
            }
        }
    }

    fun extractStatementFromPdf(pdfBytes: ByteArray) {
        viewModelScope.launch {
            _statementAiState.value = AiTaskState.Loading
            try {
                val result = aiRepo.extractTransactionsFromPdf(pdfBytes, currentCurrency())
                _statementSummary.value = result.summary
                _extractedDrafts.value = result.drafts
                _statementAiState.value = if (result.drafts.isEmpty()) {
                    AiTaskState.Error("No transactions extracted from PDF.")
                } else {
                    AiTaskState.Success("Extracted ${result.drafts.size} items from PDF")
                }
            } catch (e: TimeoutCancellationException) {
                _statementAiState.value = AiTaskState.Error("PDF extraction timed out. Try a smaller file.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "PDF statement extraction failed", e)
                _statementAiState.value = AiTaskState.Error(e.localizedMessage ?: "PDF extraction failed.")
            }
        }
    }

    fun toggleDraftSelection(index: Int) {
        val current = _extractedDrafts.value.toMutableList()
        if (index in current.indices) {
            current[index] = current[index].copy(selected = !current[index].selected)
            _extractedDrafts.value = current
        }
    }

    fun clearExtractedDrafts() {
        _extractedDrafts.value = emptyList()
        _statementSummary.value = null
        _statementAiState.value = AiTaskState.Idle
    }

    fun commitSelectedDrafts(onImported: (Int) -> Unit = {}) {
        val selected = _extractedDrafts.value.filter { it.selected }
        if (selected.isEmpty()) return
        viewModelScope.launch {
            val items = selected.map { draft ->
                TransactionItem(
                    userId = currentUserId,
                    title = draft.title,
                    amount = draft.amount,
                    type = draft.type.name,
                    category = draft.category,
                    note = draft.note.ifBlank { null },
                    dateEpochMillis = draft.dateEpochMillis,
                    source = TransactionSource.STATEMENT.name
                )
            }
            val res = financeRepo.addTransactionsBatch(currentUserId, items)
            if (res.isSuccess) {
                val count = res.getOrDefault(0)
                _extractedDrafts.value = emptyList()
                _statementSummary.value = null
                _statementAiState.value = AiTaskState.Idle
                _nemoMood.value = NemoMood.CELEBRATING
                _actionBanner.value = "Imported $count transactions from statement!"
                onImported(count)
            } else {
                _statementAiState.value = AiTaskState.Error(
                    res.exceptionOrNull()?.localizedMessage ?: "Import failed."
                )
            }
        }
    }

    // --- Context-Aware Nemo Chat ---
    fun sendNemoMessage(prompt: String) {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isEmpty() || _isNemoStreaming.value) return

        viewModelScope.launch {
            _chatError.value = null
            _isNemoStreaming.value = true
            _streamingNemoText.value = ""
            _nemoMood.value = NemoMood.THINKING

            val history = (chatState.value as? UiState.Success)?.data.orEmpty()
            val profile = (profileState.value as? UiState.Success)?.data
            val txs = (transactionsState.value as? UiState.Success)?.data.orEmpty()
            val budgets = (budgetsState.value as? UiState.Success)?.data.orEmpty()
            val goals = (goalsState.value as? UiState.Success)?.data.orEmpty()

            val saveUserRes = financeRepo.addChatMessage(currentUserId, "USER", cleanPrompt, null)
            if (saveUserRes.isFailure) {
                _isNemoStreaming.value = false
                _nemoMood.value = NemoMood.ALERT
                _chatError.value = saveUserRes.exceptionOrNull()?.localizedMessage ?: "Could not send message."
                return@launch
            }

            try {
                val reply = aiRepo.streamNemoReply(
                    userMessage = cleanPrompt,
                    historyMessages = history,
                    profile = profile,
                    transactions = txs,
                    budgets = budgets,
                    goals = goals,
                    onDelta = { accumulated ->
                        _streamingNemoText.value = accumulated
                    }
                )
                if (reply.isNotBlank()) {
                    val replyMood = inferMoodFromText(reply)
                    financeRepo.addChatMessage(currentUserId, "NEMO", reply, replyMood)
                    _nemoMood.value = replyMood
                } else {
                    _chatError.value = "Nemo returned an empty response."
                    _nemoMood.value = NemoMood.ALERT
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Nemo chat timed out", e)
                _chatError.value = "Nemo timed out while thinking. Please try again."
                _nemoMood.value = NemoMood.ALERT
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Nemo chat failed", e)
                _chatError.value = e.localizedMessage ?: "Nemo ran into an error."
                _nemoMood.value = NemoMood.ALERT
            } finally {
                _isNemoStreaming.value = false
                _streamingNemoText.value = ""
            }
        }
    }

    fun clearChatHistory() {
        viewModelScope.launch {
            val res = financeRepo.clearChatHistory(currentUserId)
            if (res.isFailure) {
                _chatError.value = res.exceptionOrNull()?.localizedMessage ?: "Could not clear chat."
            }
        }
    }

    private fun inferMoodFromText(text: String): NemoMood {
        val lower = text.lowercase()
        return when {
            "over budget" in lower || "careful" in lower || "warning" in lower || "exceeded" in lower -> NemoMood.ALERT
            "congrats" in lower || "great job" in lower || "milestone" in lower || "ahead" in lower -> NemoMood.CELEBRATING
            else -> NemoMood.HAPPY
        }
    }

    // --- Budgets & Goals ---
    fun saveBudget(category: String, monthlyLimit: Double, alertThresholdPercent: Long, existingId: String? = null) {
        viewModelScope.launch {
            val res = financeRepo.upsertBudget(currentUserId, existingId, category, monthlyLimit, alertThresholdPercent)
            _actionBanner.value = if (res.isSuccess) "Budget saved for $category" else res.exceptionOrNull()?.localizedMessage ?: "Failed to save budget."
        }
    }

    fun deleteBudget(id: String) {
        viewModelScope.launch {
            financeRepo.deleteBudget(currentUserId, id)
        }
    }

    fun addSavingsGoal(name: String, targetAmount: Double, savedAmount: Double, targetDateLabel: String?, iconKey: String) {
        viewModelScope.launch {
            val res = financeRepo.addGoal(currentUserId, name, targetAmount, savedAmount, targetDateLabel, iconKey)
            if (res.isSuccess) {
                _nemoMood.value = NemoMood.CELEBRATING
                _actionBanner.value = "Goal '$name' created!"
            } else {
                _actionBanner.value = res.exceptionOrNull()?.localizedMessage ?: "Could not create goal."
            }
        }
    }

    fun contributeToGoal(goal: SavingsGoal, delta: Double) {
        viewModelScope.launch {
            val nextAmount = (goal.savedAmount + delta).coerceAtLeast(0.0)
            val res = financeRepo.contributeToGoal(currentUserId, goal.id, nextAmount)
            if (res.isSuccess) {
                _nemoMood.value = if (nextAmount >= goal.targetAmount) NemoMood.CELEBRATING else NemoMood.HAPPY
                _actionBanner.value = "Added to ${goal.name}!"
            } else {
                _actionBanner.value = res.exceptionOrNull()?.localizedMessage ?: "Could not update goal."
            }
        }
    }

    fun deleteGoal(id: String) {
        viewModelScope.launch {
            financeRepo.deleteGoal(currentUserId, id)
        }
    }

    // --- Insights & Reminders ---
    fun refreshAiInsights() {
        viewModelScope.launch {
            _insightsAiState.value = AiTaskState.Loading
            _nemoMood.value = NemoMood.THINKING
            try {
                val profile = (profileState.value as? UiState.Success)?.data
                val txs = (transactionsState.value as? UiState.Success)?.data.orEmpty()
                val budgets = (budgetsState.value as? UiState.Success)?.data.orEmpty()
                val goals = (goalsState.value as? UiState.Success)?.data.orEmpty()

                val drafts = aiRepo.generatePersonalizedInsights(profile, txs, budgets, goals)
                drafts.forEach { draft ->
                    financeRepo.addInsight(
                        userId = currentUserId,
                        title = draft.title,
                        message = draft.message,
                        kind = draft.kind,
                        priority = draft.priority,
                        dueDateLabel = draft.dueDateLabel
                    )
                }
                _nemoMood.value = NemoMood.HAPPY
                _insightsAiState.value = AiTaskState.Success("Nemo generated ${drafts.size} fresh insights!")
            } catch (e: TimeoutCancellationException) {
                _nemoMood.value = NemoMood.ALERT
                _insightsAiState.value = AiTaskState.Error("Insights timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Insight generation failed", e)
                _nemoMood.value = NemoMood.ALERT
                _insightsAiState.value = AiTaskState.Error(e.localizedMessage ?: "Failed to generate insights.")
            }
        }
    }

    fun addCustomReminder(title: String, message: String, dueDateLabel: String?) {
        viewModelScope.launch {
            val res = financeRepo.addInsight(
                userId = currentUserId,
                title = title,
                message = message,
                kind = InsightKind.REMINDER,
                priority = InsightPriority.MEDIUM,
                dueDateLabel = dueDateLabel
            )
            _actionBanner.value = if (res.isSuccess) "Reminder added!" else res.exceptionOrNull()?.localizedMessage ?: "Could not add reminder."
        }
    }

    fun toggleInsightAcknowledged(item: InsightItem) {
        viewModelScope.launch {
            financeRepo.acknowledgeInsight(currentUserId, item.id, !item.acknowledged)
        }
    }

    fun deleteInsight(id: String) {
        viewModelScope.launch {
            financeRepo.deleteInsight(currentUserId, id)
        }
    }

    // --- Settings ---
    fun updateSettings(
        displayName: String,
        currencyCode: String,
        monthlyIncome: Double,
        monthlySavingsTarget: Double,
        riskTolerance: RiskTolerance,
        notificationsEnabled: Boolean,
        dailyReminderHour: Long,
        nemoPersonality: NemoPersonality
    ) {
        viewModelScope.launch {
            val res = financeRepo.updateProfileSettings(
                userId = currentUserId,
                displayName = displayName,
                currencyCode = currencyCode,
                monthlyIncome = monthlyIncome,
                monthlySavingsTarget = monthlySavingsTarget,
                riskTolerance = riskTolerance,
                notificationsEnabled = notificationsEnabled,
                dailyReminderHour = dailyReminderHour,
                nemoPersonality = nemoPersonality
            )
            _actionBanner.value = if (res.isSuccess) "Preferences saved!" else res.exceptionOrNull()?.localizedMessage ?: "Update failed."
        }
    }
}
