package com.officetrack.domain.model

import java.io.File
import java.time.LocalDate

data class ExpenseCategoryOption(
    val id: String,
    val name: String,
)

data class ExpenseItem(
    val id: String,
    val spentOn: LocalDate,
    val categoryId: String,
    val categoryName: String,
    val amountCents: Long,
    val currency: String,
    val description: String,
    val paymentMode: String,
    val receiptAttachmentId: String?,
    val status: String,
    val approvalStatus: String = "PENDING",
    val rejectionComment: String? = null,
    val syncStatus: SyncStatus,
    val syncError: String?,
)

data class ExpensesData(
    val totalCents: Long,
    val currency: String,
    val categories: List<ExpenseCategoryOption>,
    val items: List<ExpenseItem>,
)

data class ExpenseDraft(
    val id: String?,
    val spentOn: LocalDate,
    val categoryId: String,
    val amountCents: Long,
    val currency: String,
    val description: String,
    val paymentMode: String,
    val receiptAttachmentId: String?,
    val receiptFile: File?,
)
