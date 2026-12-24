package com.officetrack.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.officetrack.data.AppDependencies

class OfficeTrackViewModelFactory(
    private val dependencies: AppDependencies,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return when (modelClass) {
            LoginViewModel::class.java ->
                LoginViewModel(dependencies.loginRepository)

            DashboardViewModel::class.java ->
                DashboardViewModel(dependencies.dashboardRepository)

            AttendanceViewModel::class.java ->
                AttendanceViewModel(
                    repository = dependencies.attendanceRepository,
                    locationProvider = dependencies.locationProvider,
                    photoStorage = dependencies.photoStorage,
                )

            TravelViewModel::class.java ->
                TravelViewModel(dependencies.travelRepository)

            ExpensesViewModel::class.java ->
                ExpensesViewModel(
                    repository = dependencies.expensesRepository,
                    receiptStorage = dependencies.receiptStorage,
                )

            ClaimsViewModel::class.java ->
                ClaimsViewModel(dependencies.claimsRepository)

            ProfileViewModel::class.java ->
                ProfileViewModel(dependencies.profileRepository)

            SettingsViewModel::class.java ->
                SettingsViewModel(dependencies.settingsRepository)

            SyncStatusViewModel::class.java ->
                SyncStatusViewModel(dependencies.syncRepository)

            else -> throw IllegalArgumentException(
                "Unknown OfficeTrack ViewModel: ${modelClass.name}",
            )
        } as T
    }
}
