package com.officetrack.data.expense

import androidx.room.withTransaction
import com.officetrack.data.database.OfficeTrackDatabase
import com.officetrack.data.database.entities.AttachmentEntity
import com.officetrack.data.database.entities.ExpenseEntity
import com.officetrack.data.database.entities.SyncMetadata
import com.officetrack.data.database.entities.SyncQueueItemEntity
import com.officetrack.data.sync.ExpenseApi
import com.officetrack.domain.model.ExpenseDraft
import com.officetrack.domain.model.ExpenseItem
import com.officetrack.domain.model.ExpenseCategoryOption
import com.officetrack.domain.model.ExpensesData
import com.officetrack.domain.model.SyncStatus
import com.officetrack.domain.repository.ExpensesRepository
import com.officetrack.domain.repository.PhotoStorage
import com.officetrack.domain.repository.SessionStore
import java.io.File
import java.net.URI
import java.time.LocalDate
import java.util.UUID

class RoomExpensesRepository(
    private val database: OfficeTrackDatabase,
    private val sessionStore: SessionStore,
    private val expenseApi: ExpenseApi,
    private val receiptStorage: PhotoStorage,
    private val onQueueChanged: () -> Unit = {},
    private val nowProvider: () -> Long = System::currentTimeMillis,
) : ExpensesRepository {
    override suspend fun load(): ExpensesData {
        val employeeId = requireEmployeeId()
        val now = nowProvider()
        val categories = refreshExpenseCategories(database, expenseApi, now)
        refreshExpenseApprovalStatuses(database, expenseApi, employeeId, now)
        val categoryNames = database.expenseCategoryDao()
            .getAll()
            .associate { it.id to it.name }
        val expenses = database.expenseDao().getByEmployee(employeeId)
            .filter { it.status != STATUS_DELETE_PENDING }
            .map { expense ->
                ExpenseItem(
                    id = expense.id,
                    spentOn = LocalDate.ofEpochDay(expense.expenseDate),
                    categoryId = expense.categoryId,
                    categoryName = categoryNames[expense.categoryId]
                        ?: throw IllegalStateException(
                            "Expense category ${expense.categoryId} is unavailable",
                        ),
                    amountCents = expense.amountCents,
                    currency = expense.currency,
                    description = expense.description,
                    paymentMode = expense.paymentMode,
                    receiptAttachmentId = expense.receiptAttachmentId,
                    status = expense.status,
                    approvalStatus = expense.approvalStatus,
                    rejectionComment = expense.rejectionComment,
                    syncStatus = expense.syncMetadata.syncStatus,
                    syncError = expense.syncMetadata.syncError,
                )
            }
        val currencies = expenses.map { it.currency }.distinct()
        if (currencies.size > 1) {
            throw IllegalStateException("Expenses with different currencies cannot be totaled")
        }
        return ExpensesData(
            totalCents = expenses
                .filter { it.status == STATUS_DRAFT }
                .fold(0L) { total, expense -> Math.addExact(total, expense.amountCents) },
            currency = currencies.firstOrNull() ?: DEFAULT_CURRENCY,
            categories = categories.map { ExpenseCategoryOption(it.id, it.name) },
            items = expenses,
        )
    }

    override suspend fun saveDraft(draft: ExpenseDraft): String {
        require(draft.amountCents > 0) { "Expense amount must be greater than zero" }
        require(CURRENCY_PATTERN.matches(draft.currency)) {
            "Currency must be a three-letter code"
        }
        require(draft.description.length <= MAX_DESCRIPTION_LENGTH) {
            "Expense description is too long"
        }
        require(draft.paymentMode.isNotBlank() && draft.paymentMode.length <= MAX_PAYMENT_MODE_LENGTH) {
            "Select a valid payment mode"
        }

        val employeeId = requireEmployeeId()
        val now = nowProvider()
        val expenseId = draft.id ?: UUID.randomUUID().toString()
        val previous = database.expenseDao().getById(expenseId)
        if (previous != null) {
            require(previous.employeeId == employeeId) { "Expense does not belong to this employee" }
            require(previous.status == STATUS_DRAFT) { "Only draft expenses can be edited" }
            require(!database.claimItemDao().referencesExpense(expenseId)) {
                "Remove this expense from its claim before editing it"
            }
            require(
                previous.receiptAttachmentId == null || draft.receiptFile == null,
            ) {
                "Delete this draft and create a new one to replace its receipt"
            }
            require(
                database.syncQueueItemDao()
                    .getByEntityAndType(expenseId, ENTITY_EXPENSE)
                    ?.status != STATUS_UPLOADING,
            ) {
                "Wait for expense synchronization to finish before editing"
            }
        }

        val category = database.expenseCategoryDao().getById(draft.categoryId)
            ?.takeIf { it.active }
            ?: throw IllegalArgumentException("Select an active expense category")

        val receiptId = when {
            draft.receiptFile != null -> UUID.randomUUID().toString()
            draft.receiptAttachmentId != null -> {
                require(database.attachmentDao().getById(draft.receiptAttachmentId) != null) {
                    "Selected receipt is unavailable"
                }
                draft.receiptAttachmentId
            }
            else -> null
        }
        val attachment = draft.receiptFile?.let { file ->
            require(file.isFile && file.length() > 0L) { "Receipt image is empty or unavailable" }
            AttachmentEntity(
                id = requireNotNull(receiptId),
                fileUri = file.toURI().toString(),
                mimeType = MIME_JPEG,
                checksum = receiptStorage.checksum(file),
                sizeBytes = file.length(),
                syncMetadata = SyncMetadata(
                    createdAt = now,
                    updatedAt = now,
                    syncStatus = SyncStatus.PENDING,
                ),
            )
        }
        val expense = ExpenseEntity(
            id = expenseId,
            employeeId = employeeId,
            expenseDate = draft.spentOn.toEpochDay(),
            categoryId = category.id,
            amountCents = draft.amountCents,
            currency = draft.currency,
            description = draft.description.trim(),
            paymentMode = draft.paymentMode,
            receiptAttachmentId = receiptId,
            status = STATUS_DRAFT,
            approvalStatus = STATUS_APPROVAL_PENDING,
            rejectionComment = null,
            syncMetadata = SyncMetadata(
                createdAt = previous?.syncMetadata?.createdAt ?: now,
                updatedAt = now,
                syncStatus = SyncStatus.PENDING,
                serverId = previous?.syncMetadata?.serverId,
            ),
        )

        database.withTransaction {
            attachment?.let {
                database.attachmentDao().upsert(it)
                upsertQueueItem(it.id, ENTITY_ATTACHMENT, OPERATION_UPSERT, 30, now)
            }
            database.expenseDao().upsert(expense)
            upsertQueueItem(expense.id, ENTITY_EXPENSE, OPERATION_UPSERT, 15, now)
        }
        onQueueChanged()
        return expenseId
    }

    override suspend fun deleteDraft(expenseId: String) {
        val employeeId = requireEmployeeId()
        val expense = database.expenseDao().getById(expenseId)
            ?: throw IllegalArgumentException("Expense not found")
        require(expense.employeeId == employeeId) { "Expense does not belong to this employee" }
        require(expense.status == STATUS_DRAFT) { "Only draft expenses can be deleted" }
        val queueItem = database.syncQueueItemDao()
            .getByEntityAndType(expenseId, ENTITY_EXPENSE)
        val receiptAttachment = expense.receiptAttachmentId?.let {
            database.attachmentDao().getById(it)
        }
        val receiptQueueItem = expense.receiptAttachmentId?.let {
            database.syncQueueItemDao().getByEntityAndType(it, ENTITY_ATTACHMENT)
        }
        require(queueItem?.status != STATUS_UPLOADING) {
            "Wait for expense synchronization to finish before deleting"
        }
        require(receiptQueueItem?.status != STATUS_UPLOADING) {
            "Wait for receipt synchronization to finish before deleting"
        }
        require(!database.claimItemDao().referencesExpense(expenseId)) {
            "Remove this expense from its claim before deleting it"
        }

        val now = nowProvider()
        if (
            expense.syncMetadata.serverId == null &&
            expense.syncMetadata.lastSyncAttempt == null &&
            receiptAttachment?.syncMetadata?.serverId == null &&
            receiptAttachment?.syncMetadata?.lastSyncAttempt == null
        ) {
            database.withTransaction {
                database.syncQueueItemDao().deleteByEntityAndType(expenseId, ENTITY_EXPENSE)
                database.expenseDao().deleteById(expenseId)
                expense.receiptAttachmentId?.let { attachmentId ->
                    database.syncQueueItemDao().deleteByEntityAndType(
                        attachmentId,
                        ENTITY_ATTACHMENT,
                    )
                    database.attachmentDao().deleteById(attachmentId)
                }
            }
            receiptAttachment?.let { receiptStorage.delete(File(URI(it.fileUri))) }
        } else {
            database.withTransaction {
                database.expenseDao().upsert(
                    expense.copy(
                        status = STATUS_DELETE_PENDING,
                        syncMetadata = expense.syncMetadata.copy(
                            updatedAt = now,
                            syncStatus = SyncStatus.PENDING,
                            syncError = null,
                        ),
                    ),
                )
                upsertQueueItem(expenseId, ENTITY_EXPENSE, OPERATION_DELETE, 15, now)
            }
        }
        onQueueChanged()
    }

    private suspend fun upsertQueueItem(
        entityId: String,
        entityType: String,
        operation: String,
        priority: Int,
        now: Long,
    ) {
        val existing = database.syncQueueItemDao().getByEntityAndType(entityId, entityType)
        database.syncQueueItemDao().upsert(
            SyncQueueItemEntity(
                id = existing?.id ?: UUID.randomUUID().toString(),
                entityId = entityId,
                entityType = entityType,
                operation = operation,
                priority = priority,
                retryCount = 0,
                nextRetryAt = null,
                status = "PENDING",
                lastError = null,
                createdAt = existing?.createdAt ?: now,
                updatedAt = now,
            ),
        )
    }

    private fun requireEmployeeId(): String =
        sessionStore.getProfile()?.id
            ?: throw IllegalStateException("Sign in before managing expenses")

    companion object {
        private const val DEFAULT_CURRENCY = "INR"
        private const val ENTITY_ATTACHMENT = "ATTACHMENT"
        private const val ENTITY_EXPENSE = "EXPENSE"
        private const val OPERATION_UPSERT = "UPSERT"
        private const val OPERATION_DELETE = "DELETE"
        private const val STATUS_DRAFT = "DRAFT"
        private const val STATUS_DELETE_PENDING = "DELETE_PENDING"
        private const val STATUS_UPLOADING = "UPLOADING"
        private const val STATUS_APPROVAL_PENDING = "PENDING"
        private const val MIME_JPEG = "image/jpeg"
        private const val MAX_DESCRIPTION_LENGTH = 500
        private const val MAX_PAYMENT_MODE_LENGTH = 40
        private val CURRENCY_PATTERN = Regex("[A-Z]{3}")
    }
}
