package com.officetrack.data.expense

import androidx.room.withTransaction
import com.officetrack.data.database.OfficeTrackDatabase
import com.officetrack.data.database.entities.ExpenseCategoryEntity
import com.officetrack.data.database.entities.ExpenseEntity
import com.officetrack.data.database.entities.SyncMetadata
import com.officetrack.data.sync.ExpenseApi
import com.officetrack.data.sync.ExpenseCategoryResponse
import com.officetrack.data.sync.ExpenseRecordResponse
import com.officetrack.domain.model.SyncStatus
import java.io.IOException
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

internal suspend fun refreshExpenseCategories(
    database: OfficeTrackDatabase,
    expenseApi: ExpenseApi,
    now: Long,
): List<ExpenseCategoryEntity> {
    val cached = database.expenseCategoryDao().getActive()
    val response = try {
        expenseApi.getCategories()
    } catch (exception: IOException) {
        if (cached.isEmpty()) throw exception
        return cached
    }

    database.withTransaction {
        database.expenseCategoryDao().deactivateAll()
        response.forEach { category ->
            database.expenseCategoryDao().upsert(category.toEntity(now))
        }
    }
    return database.expenseCategoryDao().getActive()
}

internal suspend fun refreshExpenseApprovalStatuses(
    database: OfficeTrackDatabase,
    expenseApi: ExpenseApi,
    employeeId: String,
    now: Long,
): Boolean {
    val remoteExpenses = try {
        expenseApi.getMyExpenses()
    } catch (exception: IOException) {
        return false
    }
    database.withTransaction {
        val localExpenses = database.expenseDao()
            .getByEmployee(employeeId)
            .associateBy { it.id }
        val knownCategories = database.expenseCategoryDao()
            .getAll()
            .mapTo(mutableSetOf()) { it.id }

        remoteExpenses.forEach { remote ->
            val local = localExpenses[remote.id]
            if (local == null) {
                if (knownCategories.add(remote.categoryId)) {
                    database.expenseCategoryDao().upsert(
                        ExpenseCategoryEntity(
                            id = remote.categoryId,
                            name = DEFAULT_CATEGORY_NAME,
                            active = false,
                            syncMetadata = SyncMetadata(
                                createdAt = now,
                                updatedAt = now,
                                syncStatus = SyncStatus.SYNCED,
                                serverId = remote.categoryId,
                            ),
                        ),
                    )
                }
                database.expenseDao().upsert(remote.toEntity(employeeId, now))
            } else if (
                local.syncMetadata.syncStatus == SyncStatus.SYNCED &&
                local.syncMetadata.serverId != null
            ) {
                database.expenseDao().updateServerState(
                    expenseId = remote.id,
                    status = if (remote.submitted) STATUS_SUBMITTED else STATUS_DRAFT,
                    approvalStatus = remote.approvalStatus,
                    rejectionComment = remote.rejectionComment,
                )
            }
        }
    }
    return true
}

private fun ExpenseCategoryResponse.toEntity(now: Long) =
    ExpenseCategoryEntity(
        id = id,
        name = name,
        active = true,
        syncMetadata = SyncMetadata(
            createdAt = now,
            updatedAt = now,
            syncStatus = SyncStatus.SYNCED,
            serverId = id,
        ),
    )

private fun ExpenseRecordResponse.toEntity(
    employeeId: String,
    now: Long,
) = ExpenseEntity(
    id = id,
    employeeId = employeeId,
    expenseDate = LocalDate.parse(spentOn).toEpochDay(),
    categoryId = categoryId,
    amountCents = BigDecimal(amount.content)
        .movePointRight(2)
        .setScale(0, RoundingMode.UNNECESSARY)
        .longValueExact(),
    currency = currency,
    description = description,
    paymentMode = paymentMode,
    // The local attachment table requires a private file; a server-only ID is not a local file.
    receiptAttachmentId = null,
    status = if (submitted) STATUS_SUBMITTED else STATUS_DRAFT,
    approvalStatus = approvalStatus,
    rejectionComment = rejectionComment,
    syncMetadata = SyncMetadata(
        createdAt = now,
        updatedAt = now,
        lastSyncAttempt = now,
        syncStatus = SyncStatus.SYNCED,
        serverId = id,
    ),
)

private const val DEFAULT_CATEGORY_NAME = "Expense"
private const val STATUS_DRAFT = "DRAFT"
private const val STATUS_SUBMITTED = "SUBMITTED"
