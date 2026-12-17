package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.model.BudgetItem
import com.example.data.model.ChatMessage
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
import com.example.data.remote.OperationType
import com.example.data.remote.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class FinanceRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(expectedUserId: String? = null): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
        if (expectedUserId != null) {
            check(uid == expectedUserId) { "Signed-in user changed; refusing cross-user access." }
        }
        return uid
    }

    private fun userDoc(uid: String) = db.collection("users").document(uid)

    fun observeProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId(userId)
        val docRef = userDoc(uid)
        emitAll(
            docRef.snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) null
                    else snapshot.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(ex, OperationType.GET, docRef.path)
                    }
                    throw error
                }
        )
    }

    fun observeTransactions(userId: String): Flow<List<TransactionItem>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/transactions"
        emitAll(
            userDoc(uid).collection("transactions")
                .orderBy("dateEpochMillis", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(TransactionItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(ex, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeBudgets(userId: String): Flow<List<BudgetItem>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/budgets"
        emitAll(
            userDoc(uid).collection("budgets")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(BudgetItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(ex, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeGoals(userId: String): Flow<List<SavingsGoal>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/goals"
        emitAll(
            userDoc(uid).collection("goals")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(SavingsGoal::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(ex, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeChatMessages(userId: String): Flow<List<ChatMessage>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/chatMessages"
        emitAll(
            userDoc(uid).collection("chatMessages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(ex, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeInsights(userId: String): Flow<List<InsightItem>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/insights"
        emitAll(
            userDoc(uid).collection("insights")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(InsightItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(ex, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveOnboardingProfile(
        userId: String,
        displayName: String,
        email: String?,
        currencyCode: String,
        monthlyIncome: Double,
        monthlySavingsTarget: Double,
        riskTolerance: RiskTolerance,
        financialGoalSummary: String?,
        personality: NemoPersonality = NemoPersonality.CHEERFUL
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            val safeName = displayName.trim().ifBlank { "Explorer" }.take(80)
            val safeCurrency = currencyCode.trim().uppercase().take(5).ifBlank { "USD" }
            val safeIncome = monthlyIncome.coerceIn(0.0, 100_000_000.0)
            val safeTarget = monthlySavingsTarget.coerceIn(0.0, 100_000_000.0)
            val safeSummary = financialGoalSummary?.trim()?.take(300)?.takeIf { it.isNotEmpty() }
            val safeEmail = email?.trim()?.take(120)?.takeIf { it.isNotEmpty() }

            val docRef = userDoc(uid)
            val existingSnap = docRef.get().await()
            if (existingSnap.exists()) {
                val updates = buildMap<String, Any> {
                    put("displayName", safeName)
                    if (safeEmail != null) put("email", safeEmail)
                    put("currencyCode", safeCurrency)
                    put("monthlyIncome", safeIncome)
                    put("monthlySavingsTarget", safeTarget)
                    put("riskTolerance", riskTolerance.name)
                    if (safeSummary != null) put("financialGoalSummary", safeSummary)
                    put("onboardingCompleted", true)
                    put("nemoPersonality", personality.name)
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                docRef.update(updates).await()
            } else {
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to safeName,
                    "email" to safeEmail,
                    "currencyCode" to safeCurrency,
                    "monthlyIncome" to safeIncome,
                    "monthlySavingsTarget" to safeTarget,
                    "riskTolerance" to riskTolerance.name,
                    "financialGoalSummary" to safeSummary,
                    "onboardingCompleted" to true,
                    "notificationsEnabled" to true,
                    "dailyReminderHour" to 9L,
                    "nemoPersonality" to personality.name,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateProfileSettings(
        userId: String,
        displayName: String,
        currencyCode: String,
        monthlyIncome: Double,
        monthlySavingsTarget: Double,
        riskTolerance: RiskTolerance,
        notificationsEnabled: Boolean,
        dailyReminderHour: Long,
        nemoPersonality: NemoPersonality
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            val safeName = displayName.trim().ifBlank { "Explorer" }.take(80)
            val safeCurrency = currencyCode.trim().uppercase().take(5).ifBlank { "USD" }
            val safeHour = dailyReminderHour.coerceIn(0L, 23L)
            userDoc(uid).update(
                mapOf(
                    "displayName" to safeName,
                    "currencyCode" to safeCurrency,
                    "monthlyIncome" to monthlyIncome.coerceIn(0.0, 100_000_000.0),
                    "monthlySavingsTarget" to monthlySavingsTarget.coerceIn(0.0, 100_000_000.0),
                    "riskTolerance" to riskTolerance.name,
                    "notificationsEnabled" to notificationsEnabled,
                    "dailyReminderHour" to safeHour,
                    "nemoPersonality" to nemoPersonality.name,
                    "updatedAt" to FieldValue.serverTimestamp()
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

    suspend fun addTransaction(
        userId: String,
        title: String,
        amount: Double,
        type: TransactionType,
        category: String,
        note: String? = null,
        dateEpochMillis: Long = System.currentTimeMillis(),
        source: TransactionSource = TransactionSource.MANUAL
    ): Result<Unit> {
        val path = "users/$userId/transactions"
        return try {
            val uid = requireUserId(userId)
            val cleanTitle = title.trim().take(100)
            require(cleanTitle.isNotEmpty()) { "Title cannot be blank." }
            require(amount > 0.0 && amount <= 100_000_000.0) { "Amount must be greater than zero." }
            val cleanCategory = category.trim().ifBlank { "Other" }.take(40)
            val cleanNote = note?.trim()?.take(300)?.takeIf { it.isNotEmpty() }
            val safeDate = if (dateEpochMillis > 0L) dateEpochMillis else System.currentTimeMillis()

            val docRef = userDoc(uid).collection("transactions").document()
            val payload = mapOf(
                "userId" to uid,
                "title" to cleanTitle,
                "amount" to amount,
                "type" to type.name,
                "category" to cleanCategory,
                "note" to cleanNote,
                "dateEpochMillis" to safeDate,
                "source" to source.name,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun addTransactionsBatch(
        userId: String,
        items: List<TransactionItem>
    ): Result<Int> {
        val path = "users/$userId/transactions"
        return try {
            val uid = requireUserId(userId)
            val validItems = items.filter { it.title.isNotBlank() && it.amount > 0.0 }
            if (validItems.isEmpty()) return Result.success(0)

            val batch = db.batch()
            validItems.forEach { item ->
                val docRef = userDoc(uid).collection("transactions").document()
                val cleanNote = item.note?.trim()?.take(300)?.takeIf { it.isNotEmpty() }
                val payload = mapOf(
                    "userId" to uid,
                    "title" to item.title.trim().take(100),
                    "amount" to item.amount.coerceIn(0.01, 100_000_000.0),
                    "type" to TransactionType.fromRaw(item.type).name,
                    "category" to item.category.trim().ifBlank { "Other" }.take(40),
                    "note" to cleanNote,
                    "dateEpochMillis" to if (item.dateEpochMillis > 0L) item.dateEpochMillis else System.currentTimeMillis(),
                    "source" to TransactionSource.fromRaw(item.source).name,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                batch.set(docRef, payload)
            }
            batch.commit().await()
            Result.success(validItems.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteTransaction(userId: String, transactionId: String): Result<Unit> {
        val path = "users/$userId/transactions/$transactionId"
        return try {
            val uid = requireUserId(userId)
            require(transactionId.isNotBlank()) { "Transaction ID required" }
            userDoc(uid).collection("transactions").document(transactionId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun upsertBudget(
        userId: String,
        budgetId: String?,
        category: String,
        monthlyLimit: Double,
        alertThresholdPercent: Long = 80L
    ): Result<Unit> {
        val path = "users/$userId/budgets"
        return try {
            val uid = requireUserId(userId)
            val cleanCategory = category.trim().ifBlank { "Other" }.take(40)
            require(monthlyLimit > 0.0 && monthlyLimit <= 100_000_000.0) { "Limit must be positive." }
            val safeAlert = alertThresholdPercent.coerceIn(1L, 100L)

            if (!budgetId.isNullOrBlank()) {
                userDoc(uid).collection("budgets").document(budgetId).update(
                    mapOf(
                        "category" to cleanCategory,
                        "monthlyLimit" to monthlyLimit,
                        "alertThresholdPercent" to safeAlert,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                val docRef = userDoc(uid).collection("budgets").document()
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "category" to cleanCategory,
                        "monthlyLimit" to monthlyLimit,
                        "alertThresholdPercent" to safeAlert,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteBudget(userId: String, budgetId: String): Result<Unit> {
        val path = "users/$userId/budgets/$budgetId"
        return try {
            val uid = requireUserId(userId)
            require(budgetId.isNotBlank())
            userDoc(uid).collection("budgets").document(budgetId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun addGoal(
        userId: String,
        name: String,
        targetAmount: Double,
        savedAmount: Double,
        targetDateLabel: String?,
        iconKey: String
    ): Result<Unit> {
        val path = "users/$userId/goals"
        return try {
            val uid = requireUserId(userId)
            val cleanName = name.trim().take(80)
            require(cleanName.isNotEmpty()) { "Goal name cannot be blank." }
            require(targetAmount > 0.0 && targetAmount <= 100_000_000.0) { "Target must be positive." }
            val safeSaved = savedAmount.coerceIn(0.0, 100_000_000.0)
            val cleanDate = targetDateLabel?.trim()?.take(40)?.takeIf { it.isNotEmpty() }
            val cleanIcon = iconKey.trim().ifBlank { "savings" }.take(30)

            val docRef = userDoc(uid).collection("goals").document()
            val payload = mapOf(
                "userId" to uid,
                "name" to cleanName,
                "targetAmount" to targetAmount,
                "savedAmount" to safeSaved,
                "targetDateLabel" to cleanDate,
                "iconKey" to cleanIcon,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun contributeToGoal(
        userId: String,
        goalId: String,
        newSavedAmount: Double
    ): Result<Unit> {
        val path = "users/$userId/goals/$goalId"
        return try {
            val uid = requireUserId(userId)
            require(goalId.isNotBlank())
            userDoc(uid).collection("goals").document(goalId).update(
                mapOf(
                    "savedAmount" to newSavedAmount.coerceIn(0.0, 100_000_000.0),
                    "updatedAt" to FieldValue.serverTimestamp()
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

    suspend fun deleteGoal(userId: String, goalId: String): Result<Unit> {
        val path = "users/$userId/goals/$goalId"
        return try {
            val uid = requireUserId(userId)
            require(goalId.isNotBlank())
            userDoc(uid).collection("goals").document(goalId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun addChatMessage(
        userId: String,
        role: String,
        text: String,
        moodTag: NemoMood? = null
    ): Result<Unit> {
        val path = "users/$userId/chatMessages"
        return try {
            val uid = requireUserId(userId)
            val cleanText = text.trim().take(8000)
            require(cleanText.isNotEmpty()) { "Message cannot be empty." }
            val safeRole = if (role == "NEMO") "NEMO" else "USER"
            val docRef = userDoc(uid).collection("chatMessages").document()
            val payload = mapOf(
                "userId" to uid,
                "role" to safeRole,
                "text" to cleanText,
                "moodTag" to moodTag?.name,
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun clearChatHistory(userId: String): Result<Unit> {
        val path = "users/$userId/chatMessages"
        return try {
            val uid = requireUserId(userId)
            val snap = userDoc(uid).collection("chatMessages").get().await()
            if (!snap.isEmpty) {
                val batch = db.batch()
                snap.documents.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun addInsight(
        userId: String,
        title: String,
        message: String,
        kind: InsightKind,
        priority: InsightPriority,
        dueDateLabel: String? = null
    ): Result<Unit> {
        val path = "users/$userId/insights"
        return try {
            val uid = requireUserId(userId)
            val cleanTitle = title.trim().take(120)
            val cleanMessage = message.trim().take(600)
            require(cleanTitle.isNotEmpty() && cleanMessage.isNotEmpty())
            val cleanDue = dueDateLabel?.trim()?.take(40)?.takeIf { it.isNotEmpty() }

            val docRef = userDoc(uid).collection("insights").document()
            val payload = mapOf(
                "userId" to uid,
                "title" to cleanTitle,
                "message" to cleanMessage,
                "kind" to kind.name,
                "priority" to priority.name,
                "acknowledged" to false,
                "dueDateLabel" to cleanDue,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun acknowledgeInsight(
        userId: String,
        insightId: String,
        acknowledged: Boolean
    ): Result<Unit> {
        val path = "users/$userId/insights/$insightId"
        return try {
            val uid = requireUserId(userId)
            require(insightId.isNotBlank())
            userDoc(uid).collection("insights").document(insightId).update(
                mapOf(
                    "acknowledged" to acknowledged,
                    "updatedAt" to FieldValue.serverTimestamp()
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

    suspend fun deleteInsight(userId: String, insightId: String): Result<Unit> {
        val path = "users/$userId/insights/$insightId"
        return try {
            val uid = requireUserId(userId)
            require(insightId.isNotBlank())
            userDoc(uid).collection("insights").document(insightId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
