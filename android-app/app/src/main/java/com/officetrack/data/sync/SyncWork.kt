package com.officetrack.data.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.officetrack.BuildConfig
import com.officetrack.data.auth.AuthApiFactory
import com.officetrack.data.auth.SecureSessionStore
import com.officetrack.data.database.OfficeTrackDatabaseProvider
import com.officetrack.data.database.entities.AttachmentEntity
import com.officetrack.data.database.entities.AttendanceEventEntity
import com.officetrack.data.database.entities.ExpenseEntity
import com.officetrack.data.database.entities.GpsLocationEntity
import com.officetrack.data.database.entities.SyncAttemptLogEntity
import com.officetrack.data.database.entities.SyncQueueItemEntity
import com.officetrack.data.database.entities.TrackingSessionEntity
import com.officetrack.domain.model.DeviceRegistrationRequest
import com.officetrack.domain.model.SyncStatus
import com.officetrack.data.sync.TrackingSessionCloseRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.asRequestBody
import retrofit2.HttpException
import java.io.File
import java.io.IOException
import java.net.URI
import java.net.URISyntaxException
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.concurrent.TimeUnit

object SyncWorkScheduler {
    private const val UNIQUE_WORK_NAME = "officetrack-sync"

    fun enqueue(
        context: Context,
        replaceExisting: Boolean = false,
    ) {
        val request = OneTimeWorkRequestBuilder<OfficeTrackSyncWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                java.util.concurrent.ThreadLocalRandom.current().nextLong(30, 46),
                TimeUnit.SECONDS,
            )
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            UNIQUE_WORK_NAME,
            if (replaceExisting) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
            request,
        )
    }
}

class OfficeTrackSyncWorker(
    context: Context,
    parameters: WorkerParameters,
) : CoroutineWorker(context, parameters) {
    private val database = OfficeTrackDatabaseProvider.get(context)
    private val sessionStore = SecureSessionStore(context)
    private var authorizationBlocked = false

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        if (!sessionStore.hasSession()) return@withContext Result.failure()

        val authComponents = AuthApiFactory.create(
            baseUrl = BuildConfig.OFFICETRACK_API_BASE_URL,
            sessionStore = sessionStore,
            clock = com.officetrack.domain.repository.SystemClock,
        )
        val registration = try {
            authComponents.authApi.registerDevice(
                DeviceRegistrationRequest(
                    deviceId = sessionStore.getDeviceId(),
                    appVersion = BuildConfig.VERSION_NAME,
                ),
            )
        } catch (exception: IOException) {
            return@withContext Result.retry()
        } catch (exception: HttpException) {
            return@withContext when {
                exception.code() == 401 -> {
                    sessionStore.clear()
                    Result.failure()
                }
                exception.code() == 403 -> {
                    updateDeviceStatus("REVOKED")
                    Result.failure()
                }
                exception.code() >= 500 || exception.code() == 429 -> Result.retry()
                else -> Result.failure()
            }
        } catch (exception: SerializationException) {
            return@withContext Result.failure()
        }

        if (registration.status !in setOf("ACTIVE", "PENDING")) {
            updateDeviceStatus("REVOKED")
            return@withContext Result.failure()
        }
        updateDeviceStatus(registration.status)
        if (registration.status != "ACTIVE") return@withContext Result.retry()

        val syncApi = SyncApiFactory.create(authComponents.authenticatedRetrofit)
        val expenseApi = ExpenseApiFactory.create(authComponents.authenticatedRetrofit)
        val claimsApi = ClaimsApiFactory.create(authComponents.authenticatedRetrofit)
        val queueDao = database.syncQueueItemDao()
        val now = System.currentTimeMillis()
        queueDao.recoverInterruptedUploads(now)
        var hasRetryableFailure = false
        val attempted = mutableSetOf<String>()

        while (true) {
            val pending = queueDao.getPending(
                now = System.currentTimeMillis(),
                limit = MAX_QUEUE_BATCH,
            ).filter { it.id !in attempted }
            if (pending.isEmpty()) break

            val next = pending.firstOrNull { isSupported(it.entityType) } ?: break
            when (next.entityType) {
                ENTITY_TRACKING_SESSION_CLOSE -> attempted += next.id
                ENTITY_MONTHLY_CLAIM -> {
                    val claim = database.monthlyClaimDao().getById(next.entityId)
                    attempted += next.id
                    if (claim == null) {
                        markFailure(next, SyncStatus.FAILED, "Monthly claim is missing")
                    } else {
                        hasRetryableFailure =
                            processClaim(claimsApi, next, claim) || hasRetryableFailure
                    }
                }
                ENTITY_ATTACHMENT -> {
                    attempted += next.id
                    hasRetryableFailure =
                        processAttachment(syncApi, next) || hasRetryableFailure
                }
                ENTITY_EXPENSE -> {
                    val expense = database.expenseDao().getById(next.entityId)
                    if (expense == null) {
                        markFailure(next, SyncStatus.FAILED, "Expense record is missing")
                        attempted += next.id
                    } else if (next.operation == OPERATION_DELETE) {
                        attempted += next.id
                        hasRetryableFailure =
                            processExpense(syncApi, expenseApi, next, expense) ||
                                hasRetryableFailure
                    } else if (expense.receiptAttachmentId == null) {
                        attempted += next.id
                        hasRetryableFailure =
                            processExpense(syncApi, expenseApi, next, expense) ||
                                hasRetryableFailure
                    } else {
                        when (
                            dependencyStatus(
                                expense.receiptAttachmentId,
                                ENTITY_ATTACHMENT,
                            )
                        ) {
                            DependencyStatus.READY -> {
                                attempted += next.id
                                hasRetryableFailure =
                                    processExpense(syncApi, expenseApi, next, expense) ||
                                        hasRetryableFailure
                            }
                            DependencyStatus.FAILED -> {
                                attempted += next.id
                                markFailure(
                                    next,
                                    SyncStatus.FAILED,
                                    "Required receipt failed to synchronize",
                                )
                            }
                            DependencyStatus.WAITING -> attempted += next.id
                        }
                    }
                }
                ENTITY_ATTENDANCE -> {
                    val event = database.attendanceEventDao().getById(next.entityId)
                    if (event == null) {
                        markFailure(next, SyncStatus.FAILED, "Attendance record is missing")
                        attempted += next.id
                    } else {
                        when (dependencyStatus(
                            event.photoAttachmentId,
                            ENTITY_ATTACHMENT,
                        )) {
                            DependencyStatus.READY -> {
                                attempted += next.id
                                hasRetryableFailure = processAttendance(syncApi, next, event) ||
                                    hasRetryableFailure
                            }
                            DependencyStatus.FAILED -> {
                                attempted += next.id
                                markFailure(
                                    next,
                                    SyncStatus.FAILED,
                                    "Required attendance photo failed to synchronize",
                                )
                            }
                            DependencyStatus.WAITING -> attempted += next.id
                        }
                    }
                }
                ENTITY_TRACKING_SESSION -> {
                    val session = database.trackingSessionDao().getById(next.entityId)
                    if (session == null) {
                        markFailure(next, SyncStatus.FAILED, "Tracking session is missing")
                        attempted += next.id
                    } else {
                        val signIn = database.attendanceEventDao().getLatestByEmployeeAt(
                            session.employeeId,
                            session.startedAt,
                        )
                        when (signIn?.syncMetadata?.syncStatus) {
                            SyncStatus.SYNCED -> {
                                attempted += next.id
                                hasRetryableFailure =
                                    processTrackingSession(syncApi, next, session) ||
                                        hasRetryableFailure
                            }
                            SyncStatus.FAILED, SyncStatus.CONFLICT -> {
                                attempted += next.id
                                markFailure(
                                    next,
                                    SyncStatus.FAILED,
                                    "Sign-in event failed to synchronize",
                                )
                            }
                            else -> attempted += next.id
                        }
                    }
                }
                ENTITY_GPS_LOCATION -> {
                    val row = database.gpsLocationDao().getById(next.entityId)
                    if (row == null) {
                        markFailure(next, SyncStatus.FAILED, "GPS record is missing")
                        attempted += next.id
                    } else {
                        val session = database.trackingSessionDao().getById(row.sessionId)
                        when (session?.syncMetadata?.syncStatus) {
                            SyncStatus.SYNCED -> {
                                val batchItems = pending.filter {
                                    it.entityType == ENTITY_GPS_LOCATION &&
                                        it.id !in attempted
                                }.take(MAX_GPS_BATCH)
                                val batchRows = batchItems.mapNotNull {
                                    database.gpsLocationDao().getById(it.entityId)
                                }.filter { it.sessionId == row.sessionId }
                                val batchQueue = batchRows.mapNotNull { gps ->
                                    batchItems.firstOrNull { it.entityId == gps.id }
                                }
                                attempted += batchQueue.map { it.id }
                                if (batchRows.isEmpty()) {
                                    markFailure(next, SyncStatus.FAILED, "GPS batch is empty")
                                } else {
                                    hasRetryableFailure =
                                        processGpsBatch(
                                            syncApi,
                                            row.sessionId,
                                            batchQueue,
                                            batchRows,
                                        ) || hasRetryableFailure
                                }
                            }
                            SyncStatus.FAILED, SyncStatus.CONFLICT -> {
                                attempted += next.id
                                markFailure(
                                    next,
                                    SyncStatus.FAILED,
                                    "Tracking session failed to synchronize",
                                )
                            }
                            else -> attempted += next.id
                        }
                    }
                }
            }
            if (authorizationBlocked) break
        }

        val closeItems = queueDao.getPending(
            now = System.currentTimeMillis(),
            limit = MAX_QUEUE_BATCH,
        ).filter { it.entityType == ENTITY_TRACKING_SESSION_CLOSE }
        for (item in closeItems) {
            val session = database.trackingSessionDao().getById(item.entityId)
            if (session == null || session.endedAt == null) {
                markFailure(item, SyncStatus.FAILED, "Closed tracking session is missing")
                continue
            }
            val sessionUpload = queueDao.getByEntity(
                session.id,
                ENTITY_TRACKING_SESSION,
                OPERATION_UPSERT,
            )
            if (sessionUpload?.status != SyncStatus.SYNCED.name) {
                if (sessionUpload?.status in setOf(
                        SyncStatus.FAILED.name,
                        SyncStatus.CONFLICT.name,
                    )
                ) {
                    markFailure(
                        item,
                        SyncStatus.FAILED,
                        "Tracking session failed to synchronize",
                    )
                } else {
                    hasRetryableFailure = true
                }
                continue
            }

            val locationRows = database.gpsLocationDao().getBySession(session.id)
            val locationStatuses = locationRows.map { location ->
                queueDao.getByEntity(
                    location.id,
                    ENTITY_GPS_LOCATION,
                    OPERATION_UPSERT,
                )?.status
            }
            when {
                locationStatuses.any { it == null } ||
                    locationStatuses.any {
                        it == SyncStatus.FAILED.name || it == SyncStatus.CONFLICT.name
                    } -> {
                    markFailure(
                        item,
                        SyncStatus.FAILED,
                        "A GPS record failed to synchronize; travel summary was not finalized",
                    )
                }
                locationStatuses.any { it != SyncStatus.SYNCED.name } -> {
                    hasRetryableFailure = true
                }
                else -> {
                    val outcome = execute(item) {
                        val response = syncApi.closeTrackingSession(
                            session.id,
                            TrackingSessionCloseRequest(session.endedAt.asUtcTimestamp()),
                        )
                        check(response.id == session.id) {
                            "Server acknowledged a different tracking session"
                        }
                        check(response.status == "closed") {
                            "Server did not finalize tracking session ${session.id}"
                        }
                    }
                    hasRetryableFailure =
                        applyOutcome(item, ENTITY_TRACKING_SESSION_CLOSE, outcome) ||
                            hasRetryableFailure
                }
            }
            if (authorizationBlocked) break
        }

        when {
            authorizationBlocked -> Result.failure()
            hasRetryableFailure -> Result.retry()
            else -> Result.success()
        }
    }

    private suspend fun updateDeviceStatus(status: String) {
        database.deviceDao().getByInstallationId(sessionStore.getDeviceId())?.let {
            database.deviceDao().upsert(it.copy(status = status))
        }
    }

    private suspend fun handleAuthorizationFailure(exception: HttpException) {
        when (exception.code()) {
            401 -> {
                sessionStore.clear()
                authorizationBlocked = true
            }
            403 -> {
                updateDeviceStatus("REVOKED")
                authorizationBlocked = true
            }
        }
    }

    private suspend fun processAttachment(
        api: SyncApi,
        queueItem: SyncQueueItemEntity,
    ): Boolean {
        val attachment = database.attachmentDao().getById(queueItem.entityId)
            ?: return markFailure(queueItem, SyncStatus.FAILED, "Attachment record is missing")
        val file = try {
            File(URI(attachment.fileUri))
        } catch (exception: IllegalArgumentException) {
            return markFailure(queueItem, SyncStatus.FAILED, "Attachment path is invalid")
        } catch (exception: URISyntaxException) {
            return markFailure(queueItem, SyncStatus.FAILED, "Attachment path is invalid")
        }
        if (!file.isFile || file.length() != attachment.sizeBytes) {
            return markFailure(queueItem, SyncStatus.FAILED, "Attachment file is unavailable")
        }
        val checksum = try {
            file.sha256()
        } catch (exception: IOException) {
            return markFailure(queueItem, SyncStatus.FAILED, "Unable to read attachment file")
        } catch (exception: SecurityException) {
            return markFailure(queueItem, SyncStatus.FAILED, "Attachment file is inaccessible")
        }
        if (!checksum.equals(attachment.checksum, ignoreCase = true)) {
            return markFailure(queueItem, SyncStatus.FAILED, "Attachment checksum changed")
        }
        val isAttendancePhoto =
            database.attendanceEventDao().referencesPhoto(attachment.id)
        val isExpenseReceipt =
            database.expenseDao().referencesReceipt(attachment.id)
        if (isAttendancePhoto == isExpenseReceipt) {
            return markFailure(
                queueItem,
                SyncStatus.FAILED,
                "Attachment does not have a unique supported purpose",
            )
        }
        val purpose = if (isAttendancePhoto) PURPOSE_ATTENDANCE else PURPOSE_RECEIPT

        val result = execute(queueItem) {
            val initiated = api.initiateAttachment(
                AttachmentUploadRequest(
                    id = attachment.id,
                    filename = file.name,
                    contentType = attachment.mimeType,
                    purpose = purpose,
                    sizeBytes = attachment.sizeBytes,
                    sha256 = attachment.checksum,
                ),
            )
            if (initiated.status != "complete") {
                val uploaded = api.uploadAttachment(
                    attachmentId = attachment.id,
                    contentType = attachment.mimeType,
                    content = file.asRequestBody(attachment.mimeType.toMediaType()),
                )
                if (!uploaded.isSuccessful) throw HttpException(uploaded)
            }
        }
        return applyOutcome(queueItem, ENTITY_ATTACHMENT, result)
    }

    private suspend fun processExpense(
        syncApi: SyncApi,
        api: ExpenseApi,
        queueItem: SyncQueueItemEntity,
        expense: ExpenseEntity,
    ): Boolean {
        if (queueItem.operation == OPERATION_DELETE) {
            val attachment = expense.receiptAttachmentId?.let {
                database.attachmentDao().getById(it)
            }
            val receiptFile = try {
                attachment?.let { File(URI(it.fileUri)) }
            } catch (exception: IllegalArgumentException) {
                return markFailure(queueItem, SyncStatus.FAILED, "Receipt path is invalid")
            } catch (exception: URISyntaxException) {
                return markFailure(queueItem, SyncStatus.FAILED, "Receipt path is invalid")
            }

            var outcome = execute(queueItem) {
                val response = api.deleteExpense(expense.id)
                if (!response.isSuccessful) throw HttpException(response)
                expense.receiptAttachmentId?.let { attachmentId ->
                    val attachmentResponse = syncApi.deleteAttachment(attachmentId)
                    if (!attachmentResponse.isSuccessful) {
                        throw HttpException(attachmentResponse)
                    }
                }
            }
            if (outcome == SyncOutcome.Acknowledged && receiptFile?.exists() == true) {
                val removed = try {
                    receiptFile.delete()
                } catch (_: SecurityException) {
                    false
                }
                if (!removed) {
                    outcome = SyncOutcome.Retry("Unable to remove the deleted receipt file")
                }
            }
            val retry = applyOutcome(queueItem, ENTITY_EXPENSE, outcome)
            if (outcome == SyncOutcome.Acknowledged) {
                database.expenseDao().deleteById(expense.id)
                expense.receiptAttachmentId?.let { attachmentId ->
                    database.syncQueueItemDao().deleteByEntityAndType(
                        attachmentId,
                        ENTITY_ATTACHMENT,
                    )
                    database.attachmentDao().deleteById(attachmentId)
                }
            }
            return retry
        }

        val result = execute(queueItem) {
            val request = expense.toUploadRequest(
                includeId = expense.syncMetadata.serverId == null,
            )
            val response = if (expense.syncMetadata.serverId == null) {
                api.createExpense(request)
            } else {
                api.updateExpense(expense.id, request)
            }
            check(response.id == expense.id) {
                "Server acknowledged a different expense ID"
            }
            check(!response.submitted) {
                "Server marked an expense draft as submitted"
            }
        }
        return applyOutcome(queueItem, ENTITY_EXPENSE, result)
    }

    private suspend fun processAttendance(
        api: SyncApi,
        queueItem: SyncQueueItemEntity,
        event: AttendanceEventEntity,
    ): Boolean {
        val attachmentId = event.photoAttachmentId
            ?: return markFailure(
                queueItem,
                SyncStatus.FAILED,
                "Attendance photo is missing",
            )
        val outcome = execute(queueItem) {
            val response = api.uploadAttendance(
                AttendanceUploadRequest(
                    id = event.id,
                    eventType = event.eventType,
                    deviceTimestamp = event.deviceTimestamp.asUtcTimestamp(),
                    timezone = event.timezone,
                    latitude = event.latitude,
                    longitude = event.longitude,
                    accuracyMeters = event.accuracy,
                    deviceId = event.deviceId,
                    attachmentId = attachmentId,
                ),
            )
            check(response.id == event.id) { "Server acknowledged a different attendance ID" }
            check(response.status in ACKNOWLEDGED_STATUSES) {
                "Server did not acknowledge attendance event ${event.id}"
            }
        }
        return applyOutcome(queueItem, ENTITY_ATTENDANCE, outcome)
    }

    private suspend fun processTrackingSession(
        api: SyncApi,
        queueItem: SyncQueueItemEntity,
        session: TrackingSessionEntity,
    ): Boolean {
        val outcome = execute(queueItem) {
            val response = api.createTrackingSession(
                TrackingSessionUploadRequest(
                    id = session.id,
                    startedAt = session.startedAt.asUtcTimestamp(),
                    deviceId = session.deviceId,
                ),
            )
            check(response.id == session.id) { "Server acknowledged a different session ID" }
            check(response.status in ACKNOWLEDGED_STATUSES) {
                "Server did not acknowledge tracking session ${session.id}"
            }
        }
        return applyOutcome(queueItem, ENTITY_TRACKING_SESSION, outcome)
    }

    private suspend fun processGpsBatch(
        api: SyncApi,
        sessionId: String,
        queueItems: List<SyncQueueItemEntity>,
        locations: List<GpsLocationEntity>,
    ): Boolean {
        queueItems.forEach {
            database.syncQueueItemDao().updateStatus(
                it.id,
                "UPLOADING",
                null,
                System.currentTimeMillis(),
            )
        }
        val response = try {
            api.uploadGpsBatch(
                sessionId,
                GpsBatchUploadRequest(locations.map { it.toUploadRequest() }),
            )
        } catch (exception: IOException) {
            queueItems.forEach { item ->
                applyOutcome(item, ENTITY_GPS_LOCATION, SyncOutcome.Retry(exception.message))
            }
            return true
        } catch (exception: HttpException) {
            handleAuthorizationFailure(exception)
            val outcome = exception.toOutcome()
            queueItems.forEach { applyOutcome(it, ENTITY_GPS_LOCATION, outcome) }
            return outcome is SyncOutcome.Retry
        } catch (exception: SerializationException) {
            val outcome = SyncOutcome.Failed(exception.message)
            queueItems.forEach { applyOutcome(it, ENTITY_GPS_LOCATION, outcome) }
            return false
        }

        val resultsById = response.results.associateBy { it.id }
        var retry = false
        queueItems.forEach { item ->
            val gpsId = item.entityId
            val result = resultsById[gpsId]
            val outcome = when {
                result == null -> SyncOutcome.Retry("GPS batch response omitted record $gpsId")
                result.status in ACKNOWLEDGED_STATUSES -> SyncOutcome.Acknowledged
                else -> SyncOutcome.Conflict(
                    result.excludedReason ?: "Server rejected GPS record $gpsId",
                )
            }
            retry = applyOutcome(item, ENTITY_GPS_LOCATION, outcome) || retry
        }
        return retry
    }

    private suspend fun processClaim(
        api: ClaimsApi,
        queueItem: SyncQueueItemEntity,
        claim: com.officetrack.data.database.entities.MonthlyClaimEntity,
    ): Boolean {
        if (claim.status != "SUBMIT_PENDING") {
            return markFailure(
                queueItem,
                SyncStatus.FAILED,
                "Claim is not awaiting submission",
            )
        }
        val items = database.claimItemDao().getByClaim(claim.id)
        if (items.isEmpty()) {
            return markFailure(queueItem, SyncStatus.FAILED, "Claim has no items")
        }
        val uploadItems = mutableListOf<ClaimItemUploadRequest>()
        for (item in items) {
            when (item.itemType) {
                CLAIM_SOURCE_EXPENSE -> {
                    val expense = database.expenseDao().getById(item.referenceId)
                        ?: return markFailure(
                            queueItem,
                            SyncStatus.FAILED,
                            "A claim expense is missing",
                        )
                    val dependency = database.syncQueueItemDao().getByEntity(
                        expense.id,
                        ENTITY_EXPENSE,
                        OPERATION_UPSERT,
                    )
                    when (dependency?.status ?: expense.syncMetadata.syncStatus.name) {
                        SyncStatus.SYNCED.name -> Unit
                        SyncStatus.FAILED.name, SyncStatus.CONFLICT.name ->
                            return markFailure(
                                queueItem,
                                SyncStatus.FAILED,
                                "A required expense failed to synchronize",
                            )
                        else -> return true
                    }
                    uploadItems += ClaimItemUploadRequest(
                        description = item.description.ifBlank { "Expense" },
                        amount = java.math.BigDecimal.valueOf(expense.amountCents, 2)
                            .toPlainString(),
                        currency = expense.currency,
                        expenseId = expense.id,
                    )
                }
                CLAIM_SOURCE_TRAVEL -> {
                    val summary = database.dailyTravelSummaryDao().getById(item.referenceId)
                        ?: return markFailure(
                            queueItem,
                            SyncStatus.FAILED,
                            "A claim travel summary is missing",
                        )
                    if (
                        summary.approvalStatus != "APPROVED" ||
                        summary.amountCents == null ||
                        summary.currency == null
                    ) {
                        return markFailure(
                            queueItem,
                            SyncStatus.FAILED,
                            "A claim travel summary is no longer eligible",
                        )
                    }
                    uploadItems += ClaimItemUploadRequest(
                        description = item.description.ifBlank { "Approved travel" },
                        amount = java.math.BigDecimal.valueOf(summary.amountCents, 2)
                            .toPlainString(),
                        currency = summary.currency,
                        travelSummaryId = summary.id,
                    )
                }
                else -> return markFailure(
                    queueItem,
                    SyncStatus.FAILED,
                    "Claim contains an unsupported item",
                )
            }
        }

        var acknowledgement: ClaimApiResponse? = null
        val outcome = execute(queueItem) {
            val remote = if (claim.syncMetadata.serverId == null) {
                api.createClaim(
                    ClaimCreateRequest(
                        id = claim.id,
                        claimMonth = claim.claimMonth,
                        claimYear = claim.claimYear,
                        items = uploadItems,
                    ),
                )
            } else {
                api.getClaim(claim.id)
            }
            check(remote.id == claim.id) {
                "Server acknowledged a different claim ID"
            }
            if (remote.status == "DRAFT") {
                if (claim.syncMetadata.serverId == null) {
                    database.monthlyClaimDao().updateSyncMetadata(
                        id = claim.id,
                        status = SyncStatus.PENDING.name,
                        serverId = claim.id,
                        attemptedAt = System.currentTimeMillis(),
                        error = null,
                    )
                } else {
                    api.updateClaim(
                        claim.id,
                        ClaimUpdateRequest(uploadItems),
                    )
                }
                val submitted = api.submitClaim(claim.id)
                check(submitted.id == claim.id) {
                    "Server acknowledged a different claim ID"
                }
                check(submitted.status == "SUBMITTED") {
                    "Server did not acknowledge claim submission"
                }
                acknowledgement = submitted
            } else {
                acknowledgement = remote
            }
        }
        if (outcome == SyncOutcome.Acknowledged) {
            val response = requireNotNull(acknowledgement)
            database.monthlyClaimDao().updateServerState(
                id = claim.id,
                status = response.status,
                totalAmountCents = response.totalAmount.toCents(),
                currency = response.currency,
                submittedAt = response.submittedAt?.let {
                    java.time.Instant.parse(it).toEpochMilli()
                },
                rejectionComment = response.rejectionComment,
            )
            items.filter { it.itemType == CLAIM_SOURCE_EXPENSE }.forEach { item ->
                database.expenseDao().getById(item.referenceId)?.let { expense ->
                    database.expenseDao().upsert(expense.copy(status = "CLAIMED"))
                }
            }
        }
        return applyOutcome(queueItem, ENTITY_MONTHLY_CLAIM, outcome)
    }

    private suspend fun dependencyStatus(
        entityId: String?,
        entityType: String,
    ): DependencyStatus {
        if (entityId == null) return DependencyStatus.FAILED
        val dependency = database.syncQueueItemDao().getByEntity(
            entityId,
            entityType,
            OPERATION_UPSERT,
        ) ?: return DependencyStatus.FAILED
        return when (dependency.status) {
            "SYNCED" -> DependencyStatus.READY
            "FAILED", "CONFLICT" -> DependencyStatus.FAILED
            else -> DependencyStatus.WAITING
        }
    }

    private suspend fun execute(
        item: SyncQueueItemEntity,
        request: suspend () -> Unit,
    ): SyncOutcome {
        database.syncQueueItemDao().updateStatus(
            item.id,
            "UPLOADING",
            null,
            System.currentTimeMillis(),
        )
        return try {
            request()
            SyncOutcome.Acknowledged
        } catch (exception: IOException) {
            SyncOutcome.Retry(exception.message)
        } catch (exception: HttpException) {
            handleAuthorizationFailure(exception)
            exception.toOutcome()
        } catch (exception: SerializationException) {
            SyncOutcome.Failed(exception.message)
        } catch (exception: IllegalStateException) {
            SyncOutcome.Conflict(
                exception.message ?: "Server response did not acknowledge the record",
            )
        }
    }

    private suspend fun applyOutcome(
        item: SyncQueueItemEntity,
        entityType: String,
        outcome: SyncOutcome,
    ): Boolean {
        val now = System.currentTimeMillis()
        val status = when (outcome) {
            SyncOutcome.Acknowledged -> SyncStatus.SYNCED
            is SyncOutcome.Retry -> SyncStatus.RETRY
            is SyncOutcome.Conflict -> SyncStatus.CONFLICT
            is SyncOutcome.Failed -> SyncStatus.FAILED
        }
        val message = when (outcome) {
            SyncOutcome.Acknowledged -> null
            is SyncOutcome.Retry -> outcome.message ?: "Temporary server or network failure"
            is SyncOutcome.Conflict -> outcome.message
            is SyncOutcome.Failed -> outcome.message ?: "Synchronization failed"
        }
        database.syncQueueItemDao().updateState(
            id = item.id,
            status = status.name,
            retryCount = item.retryCount + if (status == SyncStatus.RETRY) 1 else 0,
            nextRetryAt = null,
            error = message,
            updatedAt = now,
        )
        when (entityType) {
            ENTITY_ATTACHMENT -> {
                val serverId = item.entityId.takeIf { status == SyncStatus.SYNCED }
                    ?: database.attachmentDao().getById(item.entityId)?.syncMetadata?.serverId
                database.attachmentDao().updateSyncMetadata(
                    item.entityId, status.name, serverId, now, message,
                )
            }
            ENTITY_ATTENDANCE -> {
                val serverId = item.entityId.takeIf { status == SyncStatus.SYNCED }
                    ?: database.attendanceEventDao().getById(item.entityId)?.syncMetadata?.serverId
                database.attendanceEventDao().updateSyncMetadata(
                    item.entityId, status.name, serverId, now, message,
                )
            }
            ENTITY_TRACKING_SESSION -> {
                val serverId = item.entityId.takeIf { status == SyncStatus.SYNCED }
                    ?: database.trackingSessionDao().getById(item.entityId)?.syncMetadata?.serverId
                database.trackingSessionDao().updateSyncMetadata(
                    item.entityId, status.name, serverId, now, message,
                )
            }
            ENTITY_GPS_LOCATION -> {
                val serverId = item.entityId.takeIf { status == SyncStatus.SYNCED }
                    ?: database.gpsLocationDao().getById(item.entityId)?.syncMetadata?.serverId
                database.gpsLocationDao().updateSyncMetadata(
                    item.entityId, status.name, serverId, now, message,
                )
            }
            ENTITY_EXPENSE -> database.expenseDao().updateSyncMetadata(
                item.entityId,
                status.name,
                item.entityId.takeIf { status == SyncStatus.SYNCED }
                    ?: database.expenseDao().getById(item.entityId)?.syncMetadata?.serverId,
                now,
                message,
            )
            ENTITY_MONTHLY_CLAIM -> {
                val serverId = item.entityId.takeIf { status == SyncStatus.SYNCED }
                    ?: database.monthlyClaimDao().getById(item.entityId)?.syncMetadata?.serverId
                database.monthlyClaimDao().updateSyncMetadata(
                    item.entityId, status.name, serverId, now, message,
                )
            }
        }
        database.syncAttemptLogDao().insert(
            SyncAttemptLogEntity(
                id = UUID.randomUUID().toString(),
                queueItemId = item.id,
                attemptedAt = now,
                result = status.name,
                errorMessage = message,
            ),
        )
        if (
            entityType == ENTITY_MONTHLY_CLAIM &&
            status in setOf(SyncStatus.FAILED, SyncStatus.CONFLICT)
        ) {
            database.monthlyClaimDao().getById(item.entityId)?.let { claim ->
                database.monthlyClaimDao().upsert(claim.copy(status = "DRAFT"))
            }
        }
        return status == SyncStatus.RETRY
    }

    private suspend fun markFailure(
        item: SyncQueueItemEntity,
        status: SyncStatus,
        message: String,
    ): Boolean = applyOutcome(
        item,
        item.entityType,
        if (status == SyncStatus.CONFLICT) {
            SyncOutcome.Conflict(message)
        } else {
            SyncOutcome.Failed(message)
        },
    )

    private fun isSupported(entityType: String): Boolean =
        entityType in setOf(
            ENTITY_ATTACHMENT,
            ENTITY_EXPENSE,
            ENTITY_ATTENDANCE,
            ENTITY_TRACKING_SESSION,
            ENTITY_GPS_LOCATION,
            ENTITY_TRACKING_SESSION_CLOSE,
            ENTITY_MONTHLY_CLAIM,
        )

    private fun HttpException.toOutcome(): SyncOutcome {
        val detail = errorDetail()
        return when {
            code() == 401 || code() == 403 -> SyncOutcome.Retry(detail)
            code() == 408 || code() == 429 || code() >= 500 -> SyncOutcome.Retry(detail)
            code() == 409 -> SyncOutcome.Conflict(detail)
            else -> SyncOutcome.Failed(detail)
        }
    }

    private fun GpsLocationEntity.toUploadRequest(): GpsLocationUploadRequest =
        GpsLocationUploadRequest(
            id = id,
            sequenceNumber = sequenceNumber,
            recordedAt = timestamp.asUtcTimestamp(),
            latitude = latitude,
            longitude = longitude,
            accuracyMeters = accuracy,
            speedMetersPerSecond = speed,
            altitudeMeters = altitude,
        )

    private fun ExpenseEntity.toUploadRequest(includeId: Boolean): ExpenseUploadRequest =
        ExpenseUploadRequest(
            id = id.takeIf { includeId },
            spentOn = java.time.LocalDate.ofEpochDay(expenseDate).toString(),
            categoryId = categoryId,
            amount = java.math.BigDecimal.valueOf(amountCents, 2)
                .setScale(2)
                .toPlainString(),
            currency = currency,
            description = description,
            paymentMode = paymentMode,
            attachmentId = receiptAttachmentId,
        )

    private fun Long.asUtcTimestamp(): String =
        DateTimeFormatter.ISO_INSTANT.format(Instant.ofEpochMilli(this).atOffset(ZoneOffset.UTC))

    private fun String.toCents(): Long =
        java.math.BigDecimal(this)
            .movePointRight(2)
            .setScale(0, java.math.RoundingMode.HALF_UP)
            .longValueExact()

    private fun File.sha256(): String {
        val digest = MessageDigest.getInstance("SHA-256")
        inputStream().buffered().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private sealed interface SyncOutcome {
        data object Acknowledged : SyncOutcome
        data class Retry(val message: String?) : SyncOutcome
        data class Conflict(val message: String) : SyncOutcome
        data class Failed(val message: String?) : SyncOutcome
    }

    private enum class DependencyStatus {
        READY,
        WAITING,
        FAILED,
    }

    companion object {
        private const val MAX_QUEUE_BATCH = 1000
        private const val MAX_GPS_BATCH = 500
        private const val ENTITY_ATTACHMENT = "ATTACHMENT"
        private const val ENTITY_EXPENSE = "EXPENSE"
        private const val ENTITY_ATTENDANCE = "ATTENDANCE_EVENT"
        private const val ENTITY_TRACKING_SESSION = "TRACKING_SESSION"
        private const val ENTITY_TRACKING_SESSION_CLOSE = "TRACKING_SESSION_CLOSE"
        private const val ENTITY_GPS_LOCATION = "GPS_LOCATION"
        private const val ENTITY_MONTHLY_CLAIM = "MONTHLY_CLAIM"
        private const val CLAIM_SOURCE_EXPENSE = "EXPENSE"
        private const val CLAIM_SOURCE_TRAVEL = "TRAVEL"
        private const val PURPOSE_ATTENDANCE = "ATTENDANCE"
        private const val PURPOSE_RECEIPT = "RECEIPT"
        private const val OPERATION_UPSERT = "UPSERT"
        private const val OPERATION_DELETE = "DELETE"
        private const val OPERATION_CLOSE = "CLOSE"
        private val ACKNOWLEDGED_STATUSES = setOf("accepted", "acknowledged")
    }
}
