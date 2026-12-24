package com.officetrack.data.claims

import androidx.room.withTransaction
import com.officetrack.data.database.OfficeTrackDatabase
import com.officetrack.data.database.entities.ClaimItemEntity
import com.officetrack.data.database.entities.ClaimPaymentEntity
import com.officetrack.data.database.entities.DailyTravelSummaryEntity
import com.officetrack.data.database.entities.MonthlyClaimEntity
import com.officetrack.data.database.entities.SyncMetadata
import com.officetrack.data.database.entities.SyncQueueItemEntity
import com.officetrack.data.expense.refreshExpenseApprovalStatuses
import com.officetrack.data.expense.refreshExpenseCategories
import com.officetrack.data.sync.ClaimApiResponse
import com.officetrack.data.sync.ClaimCreateRequest
import com.officetrack.data.sync.ClaimItemApiResponse
import com.officetrack.data.sync.ClaimPaymentApiResponse
import com.officetrack.data.sync.ClaimsApi
import com.officetrack.data.sync.ExpenseApi
import com.officetrack.data.sync.TravelSummaryApiResponse
import com.officetrack.domain.model.ClaimCandidate
import com.officetrack.domain.model.ClaimItem
import com.officetrack.domain.model.ClaimPayment
import com.officetrack.domain.model.ClaimSummary
import com.officetrack.domain.model.ClaimsData
import com.officetrack.domain.model.SyncStatus
import com.officetrack.domain.repository.ClaimsRepository
import com.officetrack.domain.repository.SessionStore
import java.io.IOException
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.first

class RoomClaimsRepository(
    private val database: OfficeTrackDatabase,
    private val sessionStore: SessionStore,
    private val claimsApi: ClaimsApi,
    private val expenseApi: ExpenseApi,
    private val onQueueChanged: () -> Unit = {},
    private val nowProvider: () -> Long = System::currentTimeMillis,
) : ClaimsRepository {
    override suspend fun load(): ClaimsData {
        val employeeId = requireEmployeeId()
        var offline = false
        try {
            refreshTravelSummaries(employeeId)
        } catch (exception: IOException) {
            offline = true
        }
        try {
            refreshClaims(employeeId)
        } catch (exception: IOException) {
            offline = true
        }
        try {
            val now = nowProvider()
            refreshExpenseCategories(database, expenseApi, now)
            if (!refreshExpenseApprovalStatuses(database, expenseApi, employeeId, now)) {
                offline = true
            }
        } catch (exception: IOException) {
            offline = true
        }

        val data = loadLocal(employeeId)
        if (
            offline &&
            data.claims.isEmpty() &&
            data.candidates.isEmpty()
        ) {
            throw IOException("No cached claims data is available while offline")
        }
        return data.copy(isShowingCachedData = offline)
    }

    override suspend fun saveDraft(
        claimMonth: Int,
        claimYear: Int,
        selectedItemKeys: Set<String>,
    ): String {
        require(claimMonth in 1..12) { "Claim month is invalid" }
        require(claimYear in MIN_CLAIM_YEAR..MAX_CLAIM_YEAR) { "Claim year is invalid" }
        require(selectedItemKeys.isNotEmpty()) { "Select at least one eligible item" }

        val employeeId = requireEmployeeId()
        val existing = database.monthlyClaimDao()
            .getByEmployeeMonthYear(employeeId, claimMonth, claimYear)
        require(
            existing == null || existing.status in EDITABLE_STATUSES,
        ) {
            "A claim for this month has already been submitted"
        }
        val oldItems = existing?.let {
            database.claimItemDao().getByClaim(it.id)
        }.orEmpty()
        val reusableReferences = oldItems.mapTo(mutableSetOf()) {
            "${it.itemType}:${it.referenceId}"
        }
        val prepared = selectedItemKeys.map { key ->
            when {
                key.startsWith(EXPENSE_KEY_PREFIX) -> prepareExpenseItem(
                    employeeId,
                    key.removePrefix(EXPENSE_KEY_PREFIX),
                    claimMonth,
                    claimYear,
                    reusableReferences,
                )
                key.startsWith(TRAVEL_KEY_PREFIX) -> prepareTravelItem(
                    employeeId,
                    key.removePrefix(TRAVEL_KEY_PREFIX),
                    claimMonth,
                    claimYear,
                    reusableReferences,
                )
                else -> throw IllegalArgumentException("Selected claim item is invalid")
            }
        }
        require(prepared.map { it.currency }.distinct().size == 1) {
            "A claim cannot mix currencies"
        }
        val total = prepared.fold(0L) { amount, item ->
            Math.addExact(amount, item.amountCents)
        }
        require(total > 0) { "Claim total must be greater than zero" }

        val now = nowProvider()
        val claimId = existing?.id ?: UUID.randomUUID().toString()
        val claim = MonthlyClaimEntity(
            id = claimId,
            employeeId = employeeId,
            claimMonth = claimMonth,
            claimYear = claimYear,
            status = STATUS_DRAFT,
            totalAmountCents = total,
            currency = prepared.first().currency,
            submittedAt = null,
            rejectionComment = null,
            syncMetadata = SyncMetadata(
                createdAt = existing?.syncMetadata?.createdAt ?: now,
                updatedAt = now,
                syncStatus = SyncStatus.PENDING,
                serverId = existing?.syncMetadata?.serverId,
                syncError = null,
            ),
        )
        val claimItems = prepared.map { item ->
            ClaimItemEntity(
                id = item.id,
                claimId = claimId,
                itemType = item.sourceType,
                referenceId = item.referenceId,
                amountCents = item.amountCents,
                description = item.description,
                syncMetadata = SyncMetadata(
                    createdAt = now,
                    updatedAt = now,
                    syncStatus = SyncStatus.PENDING,
                ),
            )
        }
        database.withTransaction {
            database.monthlyClaimDao().upsert(claim)
            database.claimItemDao().deleteByClaim(claimId)
            database.claimItemDao().insertAll(claimItems)
        }
        return claimId
    }

    override suspend fun submitClaim(claimId: String) {
        val employeeId = requireEmployeeId()
        val claim = database.monthlyClaimDao().getById(claimId)
            ?: throw IllegalArgumentException("Claim not found")
        require(claim.employeeId == employeeId) { "Claim does not belong to this employee" }
        require(claim.status == STATUS_DRAFT) { "Only a draft claim can be submitted" }
        val items = database.claimItemDao().getByClaim(claimId)
        require(items.isNotEmpty()) { "A claim requires at least one item" }
        val now = nowProvider()
        database.withTransaction {
            database.monthlyClaimDao().upsert(
                claim.copy(
                    status = STATUS_SUBMIT_PENDING,
                    syncMetadata = claim.syncMetadata.copy(
                        updatedAt = now,
                        syncStatus = SyncStatus.PENDING,
                        syncError = null,
                    ),
                ),
            )
            val existingQueue = database.syncQueueItemDao().getByEntity(
                claimId,
                ENTITY_MONTHLY_CLAIM,
                OPERATION_UPSERT,
            )
            database.syncQueueItemDao().upsert(
                SyncQueueItemEntity(
                    id = existingQueue?.id ?: UUID.randomUUID().toString(),
                    entityId = claimId,
                    entityType = ENTITY_MONTHLY_CLAIM,
                    operation = OPERATION_UPSERT,
                    priority = CLAIM_SYNC_PRIORITY,
                    retryCount = 0,
                    nextRetryAt = null,
                    status = "PENDING",
                    lastError = null,
                    createdAt = existingQueue?.createdAt ?: now,
                    updatedAt = now,
                ),
            )
        }
        onQueueChanged()
    }

    private suspend fun refreshTravelSummaries(employeeId: String) {
        val response = claimsApi.getApprovedTravelSummaries()
        val now = nowProvider()
        database.withTransaction {
            response.forEach { summary ->
                database.dailyTravelSummaryDao().upsert(
                    summary.toEntity(employeeId, now),
                )
            }
        }
    }

    private suspend fun refreshClaims(employeeId: String) {
        val remoteClaims = claimsApi.getMyClaims()
        for (remote in remoteClaims) {
            val existing = database.monthlyClaimDao().getById(remote.id)
            val submissionQueue = database.syncQueueItemDao().getByEntityAndType(
                remote.id,
                ENTITY_MONTHLY_CLAIM,
            )
            if (
                existing?.status == STATUS_SUBMIT_PENDING &&
                submissionQueue?.status != SyncStatus.SYNCED.name
            ) {
                continue
            }
            val remoteItems = claimsApi.getClaimItems(remote.id)
            val remotePayments = claimsApi.getClaimPayments(remote.id)
            val now = nowProvider()
            val claim = remote.toEntity(employeeId, existing, now)
            val items = remoteItems.map { it.toEntity(remote.id, now) }
            val payments = remotePayments.map { it.toEntity(remote.id) }
            database.withTransaction {
                database.monthlyClaimDao().upsert(claim)
                database.claimItemDao().deleteByClaim(remote.id)
                database.claimItemDao().insertAll(items)
                database.claimPaymentDao().deleteByClaim(remote.id)
                database.claimPaymentDao().insertAll(payments)
            }
        }
    }

    private suspend fun loadLocal(employeeId: String): ClaimsData {
        val claims = database.monthlyClaimDao()
            .observeByEmployee(employeeId)
            .first()
        val lineItemsByClaim = claims.associate { claim ->
            claim.id to database.claimItemDao()
                .getByClaim(claim.id)
                .map { item ->
                    val receiptId = if (item.itemType == SOURCE_EXPENSE) {
                        database.expenseDao().getById(item.referenceId)?.receiptAttachmentId
                    } else {
                        null
                    }
                    ClaimItem(
                        id = item.referenceId,
                        sourceType = item.itemType,
                        description = item.description,
                        amountCents = item.amountCents,
                        currency = claim.currency,
                        receiptAttachmentId = receiptId,
                    )
                }
        }
        val paymentsByClaim = claims.associate { claim ->
            claim.id to database.claimPaymentDao()
                .getByClaim(claim.id)
                .map { payment ->
                    ClaimPayment(
                        id = payment.id,
                        amountCents = payment.amountCents,
                        currency = payment.currency,
                        paidOn = LocalDate.ofEpochDay(payment.paidOn).toString(),
                        reference = payment.reference,
                    )
                }
        }
        val summaries = claims.map { claim ->
            ClaimSummary(
                id = claim.id,
                claimMonth = claim.claimMonth,
                claimYear = claim.claimYear,
                status = claim.status,
                totalAmountCents = claim.totalAmountCents,
                currency = claim.currency,
                submittedAt = claim.submittedAt,
                rejectionComment = claim.rejectionComment,
                syncStatus = claim.syncMetadata.syncStatus,
                syncError = claim.syncMetadata.syncError,
                items = lineItemsByClaim[claim.id].orEmpty(),
                payments = paymentsByClaim[claim.id].orEmpty(),
            )
        }

        val editableReferences = claims
            .filter { it.status == STATUS_DRAFT }
            .flatMap { lineItemsByClaim[it.id].orEmpty() }
            .mapTo(mutableSetOf()) { it.id }
        val allReferences = claims.flatMap { lineItemsByClaim[it.id].orEmpty() }
            .mapTo(mutableSetOf()) { it.id }
        val categoryNames = database.expenseCategoryDao().getAll().associate { it.id to it.name }
        val expenses = database.expenseDao().getByEmployee(employeeId)
            .filter { expense ->
                expense.status == STATUS_DRAFT &&
                    expense.approvalStatus == STATUS_APPROVED &&
                    (expense.id !in allReferences || expense.id in editableReferences) &&
                    expense.syncMetadata.syncStatus !in setOf(
                        SyncStatus.FAILED,
                        SyncStatus.CONFLICT,
                    )
            }
            .map { expense ->
                val category = categoryNames[expense.categoryId]
                    ?: "Expense"
                val description = expense.description.takeIf { it.isNotBlank() }
                    ?.let { "$category · $it" }
                    ?: category
                ClaimCandidate(
                    selectionKey = EXPENSE_KEY_PREFIX + expense.id,
                    sourceType = SOURCE_EXPENSE,
                    referenceId = expense.id,
                    date = LocalDate.ofEpochDay(expense.expenseDate).toString(),
                    description = description,
                    amountCents = expense.amountCents,
                    currency = expense.currency,
                    receiptAttachmentId = expense.receiptAttachmentId,
                )
            }
        val travel = database.dailyTravelSummaryDao().getByEmployee(employeeId)
            .filter { summary ->
                summary.approvalStatus == STATUS_APPROVED &&
                    summary.amountCents != null &&
                    summary.currency != null &&
                    (summary.id !in allReferences || summary.id in editableReferences)
            }
            .mapNotNull { summary ->
                val amount = summary.amountCents ?: return@mapNotNull null
                val currency = summary.currency ?: return@mapNotNull null
                ClaimCandidate(
                    selectionKey = TRAVEL_KEY_PREFIX + summary.id,
                    sourceType = SOURCE_TRAVEL,
                    referenceId = summary.id,
                    date = LocalDate.ofEpochDay(summary.summaryDate).toString(),
                    description = "Approved travel · ${
                        summary.approvedDistanceKm?.toPlainDistance()
                            ?: summary.validatedDistanceKm.toPlainDistance()
                    } km",
                    amountCents = amount,
                    currency = currency,
                )
            }
        return ClaimsData(
            claims = summaries,
            candidates = (expenses + travel).sortedByDescending { it.date },
        )
    }

    private suspend fun prepareExpenseItem(
        employeeId: String,
        expenseId: String,
        claimMonth: Int,
        claimYear: Int,
        reusableReferences: Set<String>,
    ): PreparedItem {
        val expense = database.expenseDao().getById(expenseId)
            ?: throw IllegalArgumentException("Selected expense is unavailable")
        require(expense.employeeId == employeeId) { "Selected expense belongs to another employee" }
        val date = LocalDate.ofEpochDay(expense.expenseDate)
        require(date.monthValue == claimMonth && date.year == claimYear) {
            "Selected expense is outside the claim period"
        }
        require(expense.status == STATUS_DRAFT) { "Selected expense is no longer eligible" }
        require(expense.approvalStatus == STATUS_APPROVED) {
            "Selected expense has not been approved"
        }
        require(
            reusableReferences.contains("$SOURCE_EXPENSE:${expense.id}") ||
                !database.claimItemDao().referencesExpense(expense.id),
        ) {
            "Selected expense is already in another claim"
        }
        return PreparedItem(
            id = UUID.randomUUID().toString(),
            sourceType = SOURCE_EXPENSE,
            referenceId = expense.id,
            description = expense.description.ifBlank { "Expense" },
            amountCents = expense.amountCents,
            currency = expense.currency,
        )
    }

    private suspend fun prepareTravelItem(
        employeeId: String,
        summaryId: String,
        claimMonth: Int,
        claimYear: Int,
        reusableReferences: Set<String>,
    ): PreparedItem {
        val summary = database.dailyTravelSummaryDao().getById(summaryId)
            ?: throw IllegalArgumentException("Selected travel summary is unavailable")
        require(summary.employeeId == employeeId) { "Selected travel belongs to another employee" }
        val date = LocalDate.ofEpochDay(summary.summaryDate)
        require(date.monthValue == claimMonth && date.year == claimYear) {
            "Selected travel summary is outside the claim period"
        }
        require(
            summary.approvalStatus == STATUS_APPROVED &&
                summary.amountCents != null &&
                summary.currency != null,
        ) {
            "Selected travel summary is not ready to claim"
        }
        require(
            reusableReferences.contains("$SOURCE_TRAVEL:${summary.id}") ||
                !database.claimItemDao().referencesTravelSummary(summary.id),
        ) {
            "Selected travel summary is already in another claim"
        }
        return PreparedItem(
            id = UUID.randomUUID().toString(),
            sourceType = SOURCE_TRAVEL,
            referenceId = summary.id,
            description = "Approved travel",
            amountCents = requireNotNull(summary.amountCents),
            currency = requireNotNull(summary.currency),
        )
    }

    private fun requireEmployeeId(): String =
        sessionStore.getProfile()?.id
            ?: throw IllegalStateException("Sign in before managing claims")

    private data class PreparedItem(
        val id: String,
        val sourceType: String,
        val referenceId: String,
        val description: String,
        val amountCents: Long,
        val currency: String,
    )

    private fun TravelSummaryApiResponse.toEntity(
        employeeId: String,
        now: Long,
    ): DailyTravelSummaryEntity {
        val rateCents = ratePerKm?.toCents()
        return DailyTravelSummaryEntity(
            id = id,
            employeeId = employeeId,
            summaryDate = LocalDate.parse(travelDate).toEpochDay(),
            rawDistanceKm = rawDistanceKm.toDouble(),
            validatedDistanceKm = validatedDistanceKm.toDouble(),
            approvalStatus = approvalStatus,
            approvedDistanceKm = approvedDistanceKm?.toDouble(),
            ratePerKmCents = rateCents,
            amountCents = amount?.toCents(),
            currency = currency,
            approvedById = approvedById,
            approvedAt = approvedAt?.let {
                java.time.OffsetDateTime.parse(it).toInstant().toEpochMilli()
            },
            rejectionComment = rejectionComment,
            syncMetadata = SyncMetadata(
                createdAt = now,
                updatedAt = now,
                syncStatus = SyncStatus.SYNCED,
                serverId = id,
            ),
        )
    }

    private fun ClaimApiResponse.toEntity(
        employeeId: String,
        existing: MonthlyClaimEntity?,
        now: Long,
    ): MonthlyClaimEntity =
        MonthlyClaimEntity(
            id = id,
            employeeId = employeeId,
            claimMonth = claimMonth,
            claimYear = claimYear,
            status = status,
            totalAmountCents = totalAmount.toCents(),
            currency = currency ?: existing?.currency ?: DEFAULT_CURRENCY,
            submittedAt = submittedAt?.let {
                java.time.OffsetDateTime.parse(it).toInstant().toEpochMilli()
            },
            rejectionComment = rejectionComment,
            syncMetadata = SyncMetadata(
                createdAt = existing?.syncMetadata?.createdAt ?: now,
                updatedAt = now,
                syncStatus = SyncStatus.SYNCED,
                serverId = id,
            ),
        )

    private fun ClaimItemApiResponse.toEntity(
        claimId: String,
        now: Long,
    ): ClaimItemEntity {
        val (sourceType, referenceId) = when {
            expenseId != null -> SOURCE_EXPENSE to expenseId
            travelSummaryId != null -> SOURCE_TRAVEL to travelSummaryId
            else -> "OTHER" to id
        }
        return ClaimItemEntity(
            id = id,
            claimId = claimId,
            itemType = sourceType,
            referenceId = referenceId,
            amountCents = amount.toCents(),
            description = description,
            syncMetadata = SyncMetadata(
                createdAt = now,
                updatedAt = now,
                syncStatus = SyncStatus.SYNCED,
                serverId = id,
            ),
        )
    }

    private fun ClaimPaymentApiResponse.toEntity(claimId: String): ClaimPaymentEntity =
        ClaimPaymentEntity(
            id = id,
            claimId = claimId,
            amountCents = amount.toCents(),
            currency = currency,
            paidOn = LocalDate.parse(paidOn).toEpochDay(),
            reference = reference,
            paidById = null,
        )

    private fun String.toCents(): Long =
        BigDecimal(this)
            .movePointRight(2)
            .setScale(0, RoundingMode.HALF_UP)
            .longValueExact()

    private fun Double.toPlainDistance(): String =
        BigDecimal.valueOf(this).setScale(3, RoundingMode.HALF_UP).toPlainString()

    private companion object {
        const val EXPENSE_KEY_PREFIX = "EXPENSE:"
        const val TRAVEL_KEY_PREFIX = "TRAVEL:"
        const val SOURCE_EXPENSE = "EXPENSE"
        const val SOURCE_TRAVEL = "TRAVEL"
        const val STATUS_DRAFT = "DRAFT"
        const val STATUS_SUBMIT_PENDING = "SUBMIT_PENDING"
        const val STATUS_APPROVED = "APPROVED"
        const val ENTITY_MONTHLY_CLAIM = "MONTHLY_CLAIM"
        const val OPERATION_UPSERT = "UPSERT"
        const val CLAIM_SYNC_PRIORITY = -30
        const val DEFAULT_CURRENCY = "INR"
        const val MIN_CLAIM_YEAR = 2000
        const val MAX_CLAIM_YEAR = 2200
        val EDITABLE_STATUSES = setOf("DRAFT")
    }
}
