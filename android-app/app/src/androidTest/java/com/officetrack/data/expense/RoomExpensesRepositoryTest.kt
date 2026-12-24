package com.officetrack.data.expense

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.officetrack.data.attendance.FakePhotoStorage
import com.officetrack.data.database.OfficeTrackDatabase
import com.officetrack.data.database.entities.ExpenseCategoryEntity
import com.officetrack.data.database.entities.EmployeeEntity
import com.officetrack.data.database.entities.ExpenseEntity
import com.officetrack.data.database.entities.SyncMetadata
import com.officetrack.data.sync.ExpenseApi
import com.officetrack.data.sync.ExpenseCategoryResponse
import com.officetrack.data.sync.ExpenseRecordResponse
import com.officetrack.data.sync.ExpenseUploadRequest
import com.officetrack.data.sync.ExpenseUploadResponse
import com.officetrack.domain.model.EmployeeProfile
import com.officetrack.domain.model.ExpenseDraft
import com.officetrack.domain.model.StoredAuthTokens
import com.officetrack.domain.model.SyncStatus
import com.officetrack.domain.repository.SessionStore
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import retrofit2.Response
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class RoomExpensesRepositoryTest {
    private lateinit var database: OfficeTrackDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(
            context,
            OfficeTrackDatabase::class.java,
        ).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun savesExpenseWithDurableQueueAndDeletesUnsentDraftLocally() = runBlocking {
        val now = 1_700_000_000_000L
        database.employeeDao().upsert(
            EmployeeEntity(
                id = EMPLOYEE_ID,
                employeeCode = "EMP-001",
                name = "Test Employee",
                email = "employee@example.test",
                role = "EMPLOYEE",
                departmentId = null,
                syncMetadata = metadata(now),
            ),
        )
        val repository = repository(now)
        repository.load()

        val expenseId = repository.saveDraft(
            ExpenseDraft(
                id = null,
                spentOn = LocalDate.of(2026, 12, 22),
                categoryId = CATEGORY_ID,
                amountCents = 1_234,
                currency = "INR",
                description = "Parking",
                paymentMode = "UPI",
                receiptAttachmentId = null,
                receiptFile = null,
            ),
        )
        val saved = database.expenseDao().getById(expenseId)
        val queue = database.syncQueueItemDao().getByEntityAndType(expenseId, "EXPENSE")

        assertNotNull(saved)
        assertEquals(1_234L, saved?.amountCents)
        assertEquals("PENDING", saved?.syncMetadata?.syncStatus?.name)
        assertEquals("PENDING", queue?.status)
        assertEquals("UPSERT", queue?.operation)

        repository.deleteDraft(expenseId)

        assertNull(database.expenseDao().getById(expenseId))
        assertNull(database.syncQueueItemDao().getByEntityAndType(expenseId, "EXPENSE"))
    }

    @Test
    fun deletingAcknowledgedDraftQueuesServerDeletion() = runBlocking {
        val now = 1_700_000_000_000L
        database.employeeDao().upsert(
            EmployeeEntity(
                id = EMPLOYEE_ID,
                employeeCode = "EMP-001",
                name = "Test Employee",
                email = "employee@example.test",
                role = "EMPLOYEE",
                departmentId = null,
                syncMetadata = metadata(now),
            ),
        )
        val repository = repository(now)
        repository.load()
        val expenseId = repository.saveDraft(
            ExpenseDraft(
                id = null,
                spentOn = LocalDate.of(2026, 12, 22),
                categoryId = CATEGORY_ID,
                amountCents = 1_234,
                currency = "INR",
                description = "",
                paymentMode = "CASH",
                receiptAttachmentId = null,
                receiptFile = null,
            ),
        )
        database.expenseDao().updateSyncMetadata(
            id = expenseId,
            status = SyncStatus.SYNCED.name,
            serverId = expenseId,
            attemptedAt = now,
            error = null,
        )

        repository.deleteDraft(expenseId)

        val deletedDraft = database.expenseDao().getById(expenseId)
        val queue = database.syncQueueItemDao().getByEntityAndType(expenseId, "EXPENSE")
        assertEquals("DELETE_PENDING", deletedDraft?.status)
        assertEquals("DELETE", queue?.operation)
        assertEquals("PENDING", queue?.status)
    }

    @Test
    fun importsServerExpensesWithoutOverwritingLocalDrafts() = runBlocking {
        val now = 1_700_000_000_000L
        database.employeeDao().upsert(
            EmployeeEntity(
                id = EMPLOYEE_ID,
                employeeCode = "EMP-001",
                name = "Test Employee",
                email = "employee@example.test",
                role = "EMPLOYEE",
                departmentId = null,
                syncMetadata = metadata(now),
            ),
        )
        database.expenseCategoryDao().upsert(
            ExpenseCategoryEntity(
                id = CATEGORY_ID,
                name = "Parking",
                active = true,
                syncMetadata = metadata(now),
            ),
        )
        database.expenseDao().upsert(
            ExpenseEntity(
                id = "expense-local",
                employeeId = EMPLOYEE_ID,
                expenseDate = LocalDate.of(2026, 12, 21).toEpochDay(),
                categoryId = CATEGORY_ID,
                amountCents = 500,
                currency = "INR",
                description = "Local draft",
                paymentMode = "CASH",
                receiptAttachmentId = null,
                status = "DRAFT",
                syncMetadata = metadata(now).copy(syncStatus = SyncStatus.PENDING),
            ),
        )
        database.expenseDao().upsert(
            ExpenseEntity(
                id = "expense-synced",
                employeeId = EMPLOYEE_ID,
                expenseDate = LocalDate.of(2026, 12, 20).toEpochDay(),
                categoryId = CATEGORY_ID,
                amountCents = 700,
                currency = "INR",
                description = "Previously synced",
                paymentMode = "UPI",
                receiptAttachmentId = null,
                status = "DRAFT",
                syncMetadata = metadata(now).copy(serverId = "expense-synced"),
            ),
        )
        val remoteExpenses = listOf(
            ExpenseRecordResponse(
                id = "expense-remote",
                spentOn = "2026-12-22",
                categoryId = CATEGORY_ID,
                amount = JsonPrimitive("12.34"),
                currency = "INR",
                description = "Approved parking",
                paymentMode = "UPI",
                submitted = false,
                approvalStatus = "APPROVED",
            ),
            ExpenseRecordResponse(
                id = "expense-local",
                spentOn = "2026-12-22",
                categoryId = CATEGORY_ID,
                amount = JsonPrimitive("99.99"),
                currency = "INR",
                description = "Server copy",
                paymentMode = "UPI",
                submitted = false,
                approvalStatus = "APPROVED",
            ),
            ExpenseRecordResponse(
                id = "expense-synced",
                spentOn = "2026-12-20",
                categoryId = CATEGORY_ID,
                amount = JsonPrimitive("7.00"),
                currency = "INR",
                description = "Previously synced",
                paymentMode = "UPI",
                submitted = true,
                approvalStatus = "APPROVED",
            ),
        )

        val data = repository(now, TestExpenseApi(remoteExpenses)).load()
        val imported = data.items.single { it.id == "expense-remote" }
        val local = data.items.single { it.id == "expense-local" }
        val submitted = data.items.single { it.id == "expense-synced" }
        val importedEntity = database.expenseDao().getById("expense-remote")

        assertEquals(1_234L, imported.amountCents)
        assertEquals("APPROVED", imported.approvalStatus)
        assertEquals(SyncStatus.SYNCED, imported.syncStatus)
        assertEquals("expense-remote", importedEntity?.syncMetadata?.serverId)
        assertNull(imported.receiptAttachmentId)
        assertEquals("Local draft", local.description)
        assertEquals("PENDING", local.approvalStatus)
        assertEquals(SyncStatus.PENDING, local.syncStatus)
        assertEquals("SUBMITTED", submitted.status)
    }

    private fun repository(
        now: Long,
        expenseApi: ExpenseApi = TestExpenseApi(),
    ): RoomExpensesRepository =
        RoomExpensesRepository(
            database = database,
            sessionStore = TestSessionStore(),
            expenseApi = expenseApi,
            receiptStorage = FakePhotoStorage(),
            nowProvider = { now },
        )

    private fun metadata(now: Long) =
        SyncMetadata(
            createdAt = now,
            updatedAt = now,
            syncStatus = SyncStatus.SYNCED,
        )

    private class TestSessionStore : SessionStore {
        override fun getAccessToken(): String? = null
        override fun getRefreshToken(): String? = null
        override fun getDeviceId(): String = "device-1"
        override fun getProfile() = EmployeeProfile(
            id = EMPLOYEE_ID,
            name = "Test Employee",
            email = "employee@example.test",
            role = "EMPLOYEE",
        )
        override fun hasSession(): Boolean = false
        override fun isAccessTokenExpired(now: Long): Boolean = true
        override fun saveTokens(tokens: StoredAuthTokens) = Unit
        override fun saveProfile(profile: EmployeeProfile) = Unit
        override fun clearCredentials() = Unit
        override suspend fun saveServerAuthAt(timestamp: Long) = Unit
        override suspend fun isOfflineGraceValid(now: Long): Boolean = false
        override suspend fun clear() = Unit
    }

    private class TestExpenseApi(
        private val expenses: List<ExpenseRecordResponse> = emptyList(),
    ) : ExpenseApi {
        override suspend fun getMyExpenses(limit: Int): List<ExpenseRecordResponse> =
            expenses

        override suspend fun getCategories(): List<ExpenseCategoryResponse> =
            listOf(ExpenseCategoryResponse(CATEGORY_ID, "Parking"))

        override suspend fun createExpense(
            request: ExpenseUploadRequest,
        ): ExpenseUploadResponse =
            ExpenseUploadResponse(requireNotNull(request.id), submitted = false)

        override suspend fun updateExpense(
            expenseId: String,
            request: ExpenseUploadRequest,
        ): ExpenseUploadResponse =
            ExpenseUploadResponse(expenseId, submitted = false)

        override suspend fun deleteExpense(expenseId: String): Response<Unit> =
            Response.success(204, Unit)
    }

    companion object {
        private const val EMPLOYEE_ID = "employee-1"
        private const val CATEGORY_ID = "category-1"
    }
}
