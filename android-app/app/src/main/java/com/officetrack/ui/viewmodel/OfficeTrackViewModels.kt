package com.officetrack.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.officetrack.domain.model.AttendanceData
import com.officetrack.domain.model.AttendanceEventType
import com.officetrack.domain.model.ClaimsData
import com.officetrack.domain.model.DashboardData
import com.officetrack.domain.model.ExpenseDraft
import com.officetrack.domain.model.ExpenseItem
import com.officetrack.domain.model.ExpensesData
import com.officetrack.domain.model.ProfileData
import com.officetrack.domain.model.SettingsData
import com.officetrack.domain.model.SyncStatusData
import com.officetrack.domain.model.TravelData
import com.officetrack.domain.model.GpsPointData
import com.officetrack.domain.model.TrackingSessionData
import com.officetrack.domain.repository.AttendanceRepository
import com.officetrack.domain.repository.ClaimsRepository
import com.officetrack.domain.repository.DashboardRepository
import com.officetrack.domain.repository.ExpensesRepository
import com.officetrack.domain.repository.LoginRepository
import com.officetrack.domain.repository.ProfileRepository
import com.officetrack.domain.repository.SettingsRepository
import com.officetrack.domain.repository.SyncRepository
import com.officetrack.domain.repository.TravelRepository
import com.officetrack.domain.repository.LocationProvider
import com.officetrack.domain.repository.PhotoStorage
import com.officetrack.ui.state.UiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.io.File
import java.time.YearMonth

data class LoginUiState(
    val username: String = "",
    val password: String = "",
    val isSubmitting: Boolean = false,
    val isRestoring: Boolean = true,
    val errorMessage: String? = null,
    val isAuthenticated: Boolean = false,
    val logoutCompleted: Boolean = false,
)

class LoginViewModel(
    private val repository: LoginRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(LoginUiState())
    val uiState: StateFlow<LoginUiState> = _uiState.asStateFlow()

    init {
        restoreSession()
    }

    fun onUsernameChanged(value: String) {
        _uiState.update { it.copy(username = value, errorMessage = null) }
    }

    fun onPasswordChanged(value: String) {
        _uiState.update { it.copy(password = value, errorMessage = null) }
    }

    fun submit() {
        val current = _uiState.value
        if (current.username.isBlank() || current.password.isBlank()) {
            _uiState.update {
                it.copy(errorMessage = "Enter both username and password")
            }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(isSubmitting = true, errorMessage = null)
            }
            val result = repository.signIn(current.username, current.password)
            _uiState.update {
                it.copy(
                    isSubmitting = false,
                    isAuthenticated = result.isSuccess,
                    errorMessage = result.exceptionOrNull()?.message,
                    password = "",
                )
            }
        }
    }

    fun restoreSession() {
        viewModelScope.launch {
            _uiState.update {
                it.copy(isRestoring = true, errorMessage = null)
            }
            val restored = repository.restoreSession()
            _uiState.update {
                it.copy(
                    isRestoring = false,
                    isAuthenticated = restored,
                )
            }
        }
    }

    fun logout() {
        viewModelScope.launch {
            _uiState.update {
                it.copy(isSubmitting = true, errorMessage = null)
            }
            val result = repository.logout()
            _uiState.update {
                it.copy(
                    isSubmitting = false,
                    isAuthenticated = false,
                    logoutCompleted = true,
                    errorMessage = result.exceptionOrNull()?.message,
                )
            }
        }
    }

    fun revokeDevice() {
        viewModelScope.launch {
            _uiState.update {
                it.copy(isSubmitting = true, errorMessage = null)
            }
            val result = repository.revokeDevice()
            _uiState.update {
                it.copy(
                    isSubmitting = false,
                    isAuthenticated = false,
                    logoutCompleted = true,
                    errorMessage = result.exceptionOrNull()?.message,
                )
            }
        }
    }
}

class DashboardViewModel(
    private val repository: DashboardRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow<UiState<DashboardData>>(UiState.Loading)
    val uiState: StateFlow<UiState<DashboardData>> = _uiState.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _uiState.value = UiState.Loading
            _uiState.value = try {
                UiState.Success(repository.load())
            } catch (exception: Exception) {
                UiState.Error(exception.message ?: "Unable to load dashboard")
            }
        }
    }
}

data class AttendanceUiState(
    val state: UiState<AttendanceData> = UiState.Loading,
    val isOnDuty: Boolean = false,
    val isCapturing: Boolean = false,
    val errorMessage: String? = null,
    val completed: Boolean = false,
    val accuracyMeters: Float? = null,
)

class AttendanceViewModel(
    private val repository: AttendanceRepository,
    private val locationProvider: LocationProvider,
    private val photoStorage: PhotoStorage,
) : ViewModel() {
    private val _uiState = MutableStateFlow(AttendanceUiState())
    val uiState: StateFlow<AttendanceUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _uiState.update { it.copy(state = UiState.Loading) }
            _uiState.update { current ->
                try {
                    val data = repository.load()
                    current.copy(
                        state = UiState.Success(data),
                        isOnDuty = data.status == "On duty",
                    )
                } catch (exception: Exception) {
                    current.copy(
                        state = UiState.Error(
                            exception.message ?: "Unable to load attendance",
                        ),
                    )
                }
            }
        }
    }

    fun createPhotoFile(): File = photoStorage.createPhotoFile()

    fun recordCapturedPhoto(
        eventType: AttendanceEventType,
        file: File,
    ) {
        if (_uiState.value.isCapturing) return
        _uiState.update {
            it.copy(isCapturing = true, errorMessage = null)
        }
        viewModelScope.launch {
            try {
                val location = locationProvider.getCurrentLocation()
                    ?: throw IllegalStateException(
                        "Current location is unavailable",
                    )
                val result = repository.recordAttendance(
                    eventType = eventType,
                    location = location,
                    photoFile = file,
                )
                if (result.isFailure) {
                    photoStorage.delete(file)
                    _uiState.update {
                        it.copy(
                            isCapturing = false,
                            errorMessage = result.exceptionOrNull()?.message
                                ?: "Attendance save failed",
                        )
                    }
                    return@launch
                }
                val data = try {
                    repository.load()
                } catch (exception: Exception) {
                    AttendanceData(
                        status = if (eventType == AttendanceEventType.SIGN_IN) {
                            "On duty"
                        } else {
                            "Off duty"
                        },
                        lastEvent = "Attendance saved locally",
                    )
                }
                _uiState.update {
                    it.copy(
                        state = UiState.Success(data),
                        isOnDuty = eventType == AttendanceEventType.SIGN_IN,
                        isCapturing = false,
                        completed = true,
                        accuracyMeters = location.accuracyMeters,
                    )
                }
            } catch (exception: Exception) {
                photoStorage.delete(file)
                _uiState.update {
                    it.copy(
                        isCapturing = false,
                        errorMessage = exception.message
                            ?: "Unable to save attendance",
                    )
                }
            }
        }
    }

    fun captureFailed(message: String, file: File) {
        photoStorage.delete(file)
        _uiState.update {
            it.copy(
                isCapturing = false,
                errorMessage = message,
            )
        }
    }

    fun cancelPhoto(file: File) {
        photoStorage.delete(file)
    }

    fun resetCompleted() {
        _uiState.update { it.copy(completed = false) }
    }
}

data class TravelUiState(
    val state: UiState<TravelData> = UiState.Loading,
    val showRouteDetails: Boolean = false,
    val sessions: List<TrackingSessionData> = emptyList(),
    val points: List<GpsPointData> = emptyList(),
    val selectedSessionId: String? = null,
)

class TravelViewModel(
    private val repository: TravelRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(TravelUiState())
    val uiState: StateFlow<TravelUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _uiState.update { it.copy(state = UiState.Loading) }
            _uiState.update { current ->
                try {
                    val data = repository.load()
                    val sessions = repository.loadSessions()
                    val selected = sessions.firstOrNull()?.id
                    val points = selected?.let {
                        repository.loadPoints(it)
                    } ?: emptyList()
                    current.copy(
                        state = UiState.Success(data),
                        sessions = sessions,
                        points = points,
                        selectedSessionId = selected,
                    )
                } catch (exception: Exception) {
                    current.copy(
                        state = UiState.Error(
                            exception.message ?: "Unable to load travel",
                        ),
                    )
                }
            }
        }
    }

    fun selectSession(sessionId: String) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    selectedSessionId = sessionId,
                    points = try {
                        repository.loadPoints(sessionId)
                    } catch (exception: Exception) {
                        emptyList()
                    },
                )
            }
        }
    }

    fun toggleRouteDetails() {
        _uiState.update { it.copy(showRouteDetails = !it.showRouteDetails) }
    }
}

data class ExpensesUiState(
    val state: UiState<ExpensesData> = UiState.Loading,
    val isAdding: Boolean = false,
    val editingExpenseId: String? = null,
    val form: ExpenseFormState = ExpenseFormState(),
    val isSaving: Boolean = false,
    val errorMessage: String? = null,
    val selectedMonth: String = YearMonth.now().toString(),
    val visibleItems: List<ExpenseItem> = emptyList(),
    val visibleTotalCents: Long = 0,
    val availableMonths: List<String> = emptyList(),
)

data class ExpenseFormState(
    val spentOn: String = LocalDate.now().toString(),
    val categoryId: String? = null,
    val amount: String = "",
    val currency: String = "INR",
    val description: String = "",
    val paymentMode: String = "UPI",
    val receiptAttachmentId: String? = null,
    val receiptFile: File? = null,
)

class ExpensesViewModel(
    private val repository: ExpensesRepository,
    private val receiptStorage: PhotoStorage,
) : ViewModel() {
    private val _uiState = MutableStateFlow(ExpensesUiState())
    val uiState: StateFlow<ExpensesUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _uiState.update { it.copy(state = UiState.Loading) }
            _uiState.update {
                it.copy(
                    state = try {
                        val data = repository.load()
                        refreshMonthView(data, _uiState.value.selectedMonth)
                        UiState.Success(data)
                    } catch (exception: Exception) {
                        UiState.Error(exception.message ?: "Unable to load expenses")
                    },
                )
            }
        }
    }

    fun setAdding(value: Boolean) {
        if (value) {
            val categories = (_uiState.value.state as? UiState.Success)?.data?.categories
                .orEmpty()
            _uiState.update {
                it.copy(
                    isAdding = true,
                    editingExpenseId = null,
                    form = ExpenseFormState(categoryId = categories.firstOrNull()?.id),
                    errorMessage = null,
                )
            }
        } else {
            val capturedReceipt = _uiState.value.form.receiptFile
            if (capturedReceipt != null) {
                try {
                    receiptStorage.delete(capturedReceipt)
                } catch (exception: Exception) {
                    _uiState.update {
                        it.copy(
                            errorMessage = exception.message
                                ?: "Unable to remove the unsaved receipt",
                        )
                    }
                    return
                }
            }
            _uiState.update {
                it.copy(
                    isAdding = false,
                    editingExpenseId = null,
                    form = ExpenseFormState(),
                    errorMessage = null,
                )
            }
        }
    }

    fun editExpense(expense: ExpenseItem) {
        if (expense.status != "DRAFT") return
        _uiState.update {
            it.copy(
                isAdding = true,
                editingExpenseId = expense.id,
                form = ExpenseFormState(
                    spentOn = expense.spentOn.toString(),
                    categoryId = expense.categoryId,
                    amount = BigDecimal.valueOf(expense.amountCents, 2).toPlainString(),
                    currency = expense.currency,
                    description = expense.description,
                    paymentMode = expense.paymentMode,
                    receiptAttachmentId = expense.receiptAttachmentId,
                ),
                errorMessage = null,
            )
        }
    }

    fun updateForm(form: ExpenseFormState) {
        _uiState.update { it.copy(form = form, errorMessage = null) }
    }

    fun selectMonth(month: String) {
        val data = (_uiState.value.state as? UiState.Success)?.data ?: return
        refreshMonthView(data, month)
    }

    fun createReceiptFile(): File = receiptStorage.createPhotoFile()

    fun receiptCaptured(file: File) {
        _uiState.update { current ->
            current.copy(
                form = current.form.copy(receiptFile = file),
                errorMessage = null,
            )
        }
    }

    fun receiptCaptureFailed(file: File, message: String) {
        try {
            receiptStorage.delete(file)
            _uiState.update { it.copy(errorMessage = message) }
        } catch (exception: Exception) {
            _uiState.update {
                it.copy(
                    errorMessage = exception.message
                        ?: "Unable to clean up the failed receipt capture",
                )
            }
        }
    }

    fun saveDraft() {
        val current = _uiState.value
        val form = current.form
        val spentOn = try {
            LocalDate.parse(form.spentOn)
        } catch (_: DateTimeParseException) {
            _uiState.update { it.copy(errorMessage = "Enter a valid expense date") }
            return
        }
        val categoryId = form.categoryId
            ?: run {
                _uiState.update { it.copy(errorMessage = "Select an expense category") }
                return
            }
        val amountCents = try {
            BigDecimal(form.amount.trim())
                .setScale(2, RoundingMode.UNNECESSARY)
                .movePointRight(2)
                .longValueExact()
        } catch (_: NumberFormatException) {
            _uiState.update { it.copy(errorMessage = "Enter a valid expense amount") }
            return
        } catch (_: ArithmeticException) {
            _uiState.update { it.copy(errorMessage = "Amount must use no more than two decimal places") }
            return
        }
        if (amountCents <= 0L) {
            _uiState.update { it.copy(errorMessage = "Amount must be greater than zero") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true, errorMessage = null) }
            try {
                repository.saveDraft(
                    ExpenseDraft(
                        id = current.editingExpenseId,
                        spentOn = spentOn,
                        categoryId = categoryId,
                        amountCents = amountCents,
                        currency = form.currency,
                        description = form.description,
                        paymentMode = form.paymentMode,
                        receiptAttachmentId = form.receiptAttachmentId,
                        receiptFile = form.receiptFile,
                    ),
                )
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        isAdding = false,
                        editingExpenseId = null,
                        form = ExpenseFormState(),
                    )
                }
                load()
            } catch (exception: Exception) {
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        errorMessage = exception.message ?: "Unable to save expense",
                    )
                }
            }
        }
    }

    fun deleteDraft(expenseId: String) {
        viewModelScope.launch {
            try {
                repository.deleteDraft(expenseId)
                load()
            } catch (exception: Exception) {
                _uiState.update {
                    it.copy(errorMessage = exception.message ?: "Unable to delete expense")
                }
            }
        }
    }

    private fun refreshMonthView(data: ExpensesData, selectedMonth: String) {
        val months = data.items
            .map { YearMonth.from(it.spentOn).toString() }
            .distinct()
            .sortedDescending()
        val resolvedMonth = if (
            selectedMonth != ALL_MONTHS &&
            selectedMonth !in months &&
            selectedMonth != YearMonth.now().toString()
        ) {
            YearMonth.now().toString()
        } else {
            selectedMonth
        }
        val visible = if (resolvedMonth == ALL_MONTHS) {
            data.items
        } else {
            data.items.filter { YearMonth.from(it.spentOn).toString() == resolvedMonth }
        }
        val total = visible
            .filter { it.status == "DRAFT" }
            .fold(0L) { sum, item -> Math.addExact(sum, item.amountCents) }
        _uiState.update {
            it.copy(
                selectedMonth = resolvedMonth,
                visibleItems = visible,
                visibleTotalCents = total,
                availableMonths = months,
            )
        }
    }

    companion object {
        const val ALL_MONTHS = "ALL"
    }
}

data class ClaimsUiState(
    val state: UiState<ClaimsData> = UiState.Loading,
    val selectedMonth: Int = YearMonth.now().monthValue,
    val selectedYear: Int = YearMonth.now().year,
    val selectedItemKeys: Set<String> = emptySet(),
    val isSavingDraft: Boolean = false,
    val submittingClaimId: String? = null,
    val actionError: String? = null,
)

class ClaimsViewModel(
    private val repository: ClaimsRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(ClaimsUiState())
    val uiState: StateFlow<ClaimsUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _uiState.update { it.copy(state = UiState.Loading) }
            try {
                val data = repository.load()
                val current = _uiState.value
                val draft = data.claims.firstOrNull {
                    it.claimMonth == current.selectedMonth &&
                        it.claimYear == current.selectedYear &&
                        it.status in EDITABLE_CLAIM_STATUSES
                }
                _uiState.update {
                    it.copy(
                        state = UiState.Success(data),
                        selectedItemKeys = draft?.items.orEmpty().mapTo(mutableSetOf()) {
                            selectionKey(it.sourceType, it.id)
                        },
                        actionError = null,
                    )
                }
            } catch (exception: Exception) {
                _uiState.update {
                    it.copy(
                        state = UiState.Error(exception.message ?: "Unable to load claims"),
                    )
                }
            }
        }
    }

    fun movePeriod(months: Long) {
        val next = YearMonth.of(
            _uiState.value.selectedYear,
            _uiState.value.selectedMonth,
        ).plusMonths(months)
        val data = (_uiState.value.state as? UiState.Success)?.data
        val existingDraft = data?.claims?.firstOrNull {
            it.claimMonth == next.monthValue &&
                it.claimYear == next.year &&
                it.status in EDITABLE_CLAIM_STATUSES
        }
        _uiState.update {
            it.copy(
                selectedMonth = next.monthValue,
                selectedYear = next.year,
                selectedItemKeys = existingDraft?.items.orEmpty().mapTo(mutableSetOf()) {
                    selectionKey(it.sourceType, it.id)
                },
                actionError = null,
            )
        }
    }

    fun toggleItem(selectionKey: String) {
        _uiState.update { current ->
            if (current.isSavingDraft || current.submittingClaimId != null) {
                current
            } else {
                val selected = current.selectedItemKeys.toMutableSet()
                if (!selected.add(selectionKey)) selected.remove(selectionKey)
                current.copy(selectedItemKeys = selected, actionError = null)
            }
        }
    }

    fun saveDraft() {
        val current = _uiState.value
        if (current.isSavingDraft || current.selectedItemKeys.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSavingDraft = true, actionError = null) }
            try {
                repository.saveDraft(
                    claimMonth = current.selectedMonth,
                    claimYear = current.selectedYear,
                    selectedItemKeys = current.selectedItemKeys,
                )
                val data = repository.load()
                _uiState.update { it.copy(state = UiState.Success(data), isSavingDraft = false) }
            } catch (exception: Exception) {
                _uiState.update {
                    it.copy(
                        isSavingDraft = false,
                        actionError = exception.message ?: "Unable to save claim draft",
                    )
                }
            }
        }
    }

    fun submitClaim(claimId: String) {
        if (_uiState.value.submittingClaimId != null) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(submittingClaimId = claimId, actionError = null)
            }
            try {
                repository.submitClaim(claimId)
                val data = repository.load()
                _uiState.update {
                    it.copy(
                        state = UiState.Success(data),
                        submittingClaimId = null,
                    )
                }
            } catch (exception: Exception) {
                _uiState.update {
                    it.copy(
                        submittingClaimId = null,
                        actionError = exception.message ?: "Unable to queue claim submission",
                    )
                }
            }
        }
    }

    private fun selectionKey(sourceType: String, referenceId: String): String =
        "$sourceType:$referenceId"

    private companion object {
        val EDITABLE_CLAIM_STATUSES = setOf("DRAFT")
    }
}

data class ProfileUiState(
    val state: UiState<ProfileData> = UiState.Loading,
    val isEditing: Boolean = false,
)

class ProfileViewModel(
    private val repository: ProfileRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(ProfileUiState())
    val uiState: StateFlow<ProfileUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _uiState.update { it.copy(state = UiState.Loading) }
            _uiState.update {
                it.copy(
                    state = try {
                        UiState.Success(repository.load())
                    } catch (exception: Exception) {
                        UiState.Error(exception.message ?: "Unable to load profile")
                    },
                )
            }
        }
    }

    fun setEditing(value: Boolean) {
        _uiState.update { it.copy(isEditing = value) }
    }
}

data class SettingsUiState(
    val state: UiState<SettingsData> = UiState.Loading,
    val syncOnWifi: Boolean = true,
    val notificationsEnabled: Boolean = true,
    val locationConsent: Boolean = false,
)

class SettingsViewModel(
    private val repository: SettingsRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _uiState.update { it.copy(state = UiState.Loading) }
            _uiState.update { current ->
                try {
                    val data = repository.load()
                    current.copy(
                        state = UiState.Success(data),
                        syncOnWifi = data.syncOnWifi,
                        notificationsEnabled = data.notificationsEnabled,
                        locationConsent = data.locationConsent,
                    )
                } catch (exception: Exception) {
                    current.copy(
                        state = UiState.Error(
                            exception.message ?: "Unable to load settings",
                        ),
                    )
                }
            }
        }
    }

    fun setSyncOnWifi(value: Boolean) {
        _uiState.update { it.copy(syncOnWifi = value) }
    }

    fun setNotificationsEnabled(value: Boolean) {
        _uiState.update { it.copy(notificationsEnabled = value) }
    }

    fun setLocationConsent(value: Boolean) {
        _uiState.update { it.copy(locationConsent = value) }
    }
}

data class SyncStatusUiState(
    val state: UiState<SyncStatusData> = UiState.Loading,
    val isSyncing: Boolean = false,
)

class SyncStatusViewModel(
    private val repository: SyncRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(SyncStatusUiState())
    val uiState: StateFlow<SyncStatusUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _uiState.update { it.copy(state = UiState.Loading) }
            _uiState.update {
                it.copy(
                    state = try {
                        UiState.Success(repository.load())
                    } catch (exception: Exception) {
                        UiState.Error(exception.message ?: "Unable to load sync status")
                    },
                )
            }
        }
    }

    fun syncNow() {
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncing = true) }
            _uiState.update {
                it.copy(
                    state = try {
                        UiState.Success(repository.syncNow())
                    } catch (exception: Exception) {
                        UiState.Error(exception.message ?: "Unable to sync")
                    },
                    isSyncing = false,
                )
            }
        }
    }
}
