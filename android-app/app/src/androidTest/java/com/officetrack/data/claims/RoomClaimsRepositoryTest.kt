package com.officetrack.data.claims

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.officetrack.data.database.OfficeTrackDatabase
import com.officetrack.data.database.entities.DailyTravelSummaryEntity
import com.officetrack.data.database.entities.EmployeeEntity
import com.officetrack.data.database.entities.ExpenseCategoryEntity
import com.officetrack.data.database.entities.ExpenseEntity
import com.officetrack.data.database.entities.SyncMetadata
import com.officetrack.data.database.entities.SyncQueueItemEntity
import com.officetrack.data.sync.ClaimApiResponse
import com.officetrack.data.sync.ClaimCreateRequest
import com.officetrack.data.sync.ClaimItemApiResponse
import com.officetrack.data.sync.ClaimPaymentApiResponse
import com.officetrack.data.sync.ClaimUpdateRequest
import com.officetrack.data.sync.ClaimsApi
import com.officetrack.data.sync.ExpenseApi
import com.officetrack.data.sync.ExpenseCategoryResponse
import com.officetrack.data.sync.ExpenseRecordResponse
import com.officetrack.data.sync.ExpenseUploadRequest
import com.officetrack.data.sync.ExpenseUploadResponse
import com.officetrack.data.sync.TravelSummaryApiResponse
import com.officetrack.domain.model.EmployeeProfile
import com.officetrack.domain.model.StoredAuthTokens
import com.officetrack.domain.model.SyncStatus
import com.officetrack.domain.repository.SessionStore
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import retrofit2.Response
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class RoomClaimsRepositoryTest {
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
    fun savesOfflineDraftAndQueuesSubmissionWithoutLosingSourceLinks() = runBlocking {
        val now = 1_800_000_000_000L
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
                id = EXPENSE_ID,
                employeeId = EMPLOYEE_ID,
                expenseDate = LocalDate.of(2026, 12, 22).toEpochDay(),
                categoryId = CATEGORY_ID,
                amountCents = 1_234,
                currency = "INR",
                description = "Parking",
                paymentMode = "UPI",
                receiptAttachmentId = null,
                status = "DRAFT",
                syncMetadata = metadata(now).copy(serverId = EXPENSE_ID),
            ),
        )
        database.expenseDao().upsert(
            ExpenseEntity(
                id = PENDING_EXPENSE_ID,
                employeeId = EMPLOYEE_ID,
                expenseDate = LocalDate.of(2026, 12, 22).toEpochDay(),
                categoryId = CATEGORY_ID,
                amountCents = 500,
                currency = "INR",
                description = "Awaiting review",
                paymentMode = "CASH",
                receiptAttachmentId = null,
                status = "DRAFT",
                syncMetadata = metadata(now).copy(serverId = PENDING_EXPENSE_ID),
            ),
        )
        database.syncQueueItemDao().upsert(
            SyncQueueItemEntity(
                id = "expense-queue",
                entityId = EXPENSE_ID,
                entityType = "EXPENSE",
                operation = "UPSERT",
                priority = 15,
                retryCount = 0,
                nextRetryAt = null,
                status = "SYNCED",
                lastError = null,
                createdAt = now,
                updatedAt = now,
            ),
        )
        database.dailyTravelSummaryDao().upsert(
            DailyTravelSummaryEntity(
                id = TRAVEL_ID,
                employeeId = EMPLOYEE_ID,
                summaryDate = LocalDate.of(2026, 12, 23).toEpochDay(),
                rawDistanceKm = 2.6,
                validatedDistanceKm = 2.5,
                approvalStatus = "APPROVED",
                approvedDistanceKm = 2.5,
                amountCents = 2_500,
                currency = "INR",
                syncMetadata = metadata(now),
            ),
        )
        val repository = RoomClaimsRepository(
            database = database,
            sessionStore = TestSessionStore(),
            claimsApi = EmptyClaimsApi(),
            expenseApi = TestExpenseApi(),
            nowProvider = { now },
        )
        val claimsData = repository.load()
        assertEquals(
            setOf("EXPENSE:$EXPENSE_ID", "TRAVEL:$TRAVEL_ID"),
            claimsData.candidates.map { it.selectionKey }.toSet(),
        )
        assertEquals(
            "APPROVED",
            database.expenseDao().getById(EXPENSE_ID)?.approvalStatus,
        )
        assertEquals(
            "PENDING",
            database.expenseDao().getById(PENDING_EXPENSE_ID)?.approvalStatus,
        )

        val claimId = repository.saveDraft(
            claimMonth = 12,
            claimYear = 2026,
            selectedItemKeys = setOf(
                "EXPENSE:$EXPENSE_ID",
                "TRAVEL:$TRAVEL_ID",
            ),
        )

        val draft = database.monthlyClaimDao().getById(claimId)
        assertEquals("DRAFT", draft?.status)
        assertEquals(3_734L, draft?.totalAmountCents)
        assertEquals(
            setOf("EXPENSE", "TRAVEL"),
            database.claimItemDao().getByClaim(claimId).map { it.itemType }.toSet(),
        )
        repository.submitClaim(claimId)

        val pending = database.monthlyClaimDao().getById(claimId)
        val queue = database.syncQueueItemDao().getByEntity(
            claimId,
            "MONTHLY_CLAIM",
            "UPSERT",
        )
        assertEquals("SUBMIT_PENDING", pending?.status)
        assertEquals("PENDING", pending?.syncMetadata?.syncStatus?.name)
        assertEquals("PENDING", queue?.status)
        assertNotNull(queue)
    }

    @Test
    fun importsServerApprovedExpenseAsClaimCandidate() = runBlocking {
        val now = 1_800_000_000_000L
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
        val remoteExpense = ExpenseRecordResponse(
            id = "expense-server-only",
            spentOn = "2026-12-22",
            categoryId = CATEGORY_ID,
            amount = JsonPrimitive("23.45"),
            currency = "INR",
            description = "Client travel",
            paymentMode = "UPI",
            submitted = false,
            approvalStatus = "APPROVED",
        )
        val alreadySubmitted = remoteExpense.copy(
            id = "expense-already-submitted",
            submitted = true,
        )
        val repository = RoomClaimsRepository(
            database = database,
            sessionStore = TestSessionStore(),
            claimsApi = EmptyClaimsApi(),
            expenseApi = TestExpenseApi(listOf(remoteExpense, alreadySubmitted)),
            nowProvider = { now },
        )

        val data = repository.load()
        val candidate = data.candidates.single()
        assertEquals("EXPENSE:expense-server-only", candidate.selectionKey)
        assertEquals("Parking · Client travel", candidate.description)
        assertEquals(2_345L, candidate.amountCents)
        assertEquals(
            "SUBMITTED",
            database.expenseDao().getById(alreadySubmitted.id)?.status,
        )

        val claimId = repository.saveDraft(
            claimMonth = 12,
            claimYear = 2026,
            selectedItemKeys = setOf(candidate.selectionKey),
        )
        assertEquals(
            "expense-server-only",
            database.claimItemDao().getByClaim(claimId).single().referenceId,
        )
    }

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

    private class EmptyClaimsApi : ClaimsApi {
        override suspend fun getApprovedTravelSummaries(): List<TravelSummaryApiResponse> =
            emptyList()
        override suspend fun getMyClaims(): List<ClaimApiResponse> = emptyList()
        override suspend fun getClaim(claimId: String): ClaimApiResponse =
            error("Not used in this repository test")
        override suspend fun getClaimItems(claimId: String): List<ClaimItemApiResponse> =
            emptyList()
        override suspend fun getClaimPayments(claimId: String): List<ClaimPaymentApiResponse> =
            emptyList()
        override suspend fun createClaim(request: ClaimCreateRequest): ClaimApiResponse =
            error("Not used in this repository test")
        override suspend fun updateClaim(
            claimId: String,
            request: ClaimUpdateRequest,
        ): ClaimApiResponse = error("Not used in this repository test")
        override suspend fun submitClaim(claimId: String): ClaimApiResponse =
            error("Not used in this repository test")
    }

    private class TestExpenseApi(
        private val expenses: List<ExpenseRecordResponse> = listOf(
            ExpenseRecordResponse(
                id = EXPENSE_ID,
                spentOn = "2026-12-22",
                categoryId = CATEGORY_ID,
                amount = JsonPrimitive("12.34"),
                currency = "INR",
                description = "Parking",
                paymentMode = "UPI",
                submitted = false,
                approvalStatus = "APPROVED",
            ),
            ExpenseRecordResponse(
                id = PENDING_EXPENSE_ID,
                spentOn = "2026-12-22",
                categoryId = CATEGORY_ID,
                amount = JsonPrimitive("5.00"),
                currency = "INR",
                description = "Awaiting review",
                paymentMode = "CASH",
                submitted = false,
                approvalStatus = "PENDING",
            ),
        ),
    ) : ExpenseApi {
        override suspend fun getMyExpenses(limit: Int): List<ExpenseRecordResponse> =
            expenses

        override suspend fun getCategories(): List<ExpenseCategoryResponse> =
            listOf(ExpenseCategoryResponse(CATEGORY_ID, "Parking"))

        override suspend fun createExpense(
            request: ExpenseUploadRequest,
        ): ExpenseUploadResponse = error("Not used in this repository test")

        override suspend fun updateExpense(
            expenseId: String,
            request: ExpenseUploadRequest,
        ): ExpenseUploadResponse = error("Not used in this repository test")

        override suspend fun deleteExpense(expenseId: String): Response<Unit> =
            Response.success(204, Unit)
    }

    companion object {
        private const val EMPLOYEE_ID = "employee-1"
        private const val CATEGORY_ID = "category-1"
        private const val PENDING_EXPENSE_ID = "expense-pending"
        private const val EXPENSE_ID = "expense-1"
        private const val TRAVEL_ID = "travel-1"
    }
}
