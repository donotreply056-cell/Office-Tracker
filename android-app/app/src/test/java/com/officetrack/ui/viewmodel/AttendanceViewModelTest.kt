package com.officetrack.ui.viewmodel

import com.officetrack.data.attendance.FakeLocationProvider
import com.officetrack.data.attendance.FakePhotoStorage
import com.officetrack.data.FakeAttendanceRepository
import com.officetrack.domain.model.AttendanceEventType
import com.officetrack.testutil.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AttendanceViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun capturedPhotoUpdatesOnDutyState() =
        runTest(mainDispatcherRule.dispatcher) {
            val photoStorage = FakePhotoStorage()
            val repository = FakeAttendanceRepository()
            val viewModel = AttendanceViewModel(
                repository = repository,
                locationProvider = FakeLocationProvider(),
                photoStorage = photoStorage,
            )
            advanceUntilIdle()
            val photo = photoStorage.createPhotoFile()

            viewModel.recordCapturedPhoto(AttendanceEventType.SIGN_IN, photo)
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.isOnDuty)
            assertTrue(viewModel.uiState.value.completed)
            assertTrue(repository.recordedEvents == listOf(AttendanceEventType.SIGN_IN))
            photoStorage.delete(photo)
        }

    @Test
    fun explicitClockOutWorksWithFreshCameraViewModel() =
        runTest(mainDispatcherRule.dispatcher) {
            val photoStorage = FakePhotoStorage()
            val repository = FakeAttendanceRepository()
            val locationProvider = FakeLocationProvider()
            val signInViewModel = AttendanceViewModel(
                repository = repository,
                locationProvider = locationProvider,
                photoStorage = photoStorage,
            )
            advanceUntilIdle()
            val signInPhoto = photoStorage.createPhotoFile()
            signInViewModel.recordCapturedPhoto(
                AttendanceEventType.SIGN_IN,
                signInPhoto,
            )
            advanceUntilIdle()

            val cameraViewModel = AttendanceViewModel(
                repository = repository,
                locationProvider = locationProvider,
                photoStorage = photoStorage,
            )
            val signOutPhoto = photoStorage.createPhotoFile()
            cameraViewModel.recordCapturedPhoto(
                AttendanceEventType.SIGN_OUT,
                signOutPhoto,
            )
            advanceUntilIdle()

            assertTrue(
                repository.recordedEvents == listOf(
                    AttendanceEventType.SIGN_IN,
                    AttendanceEventType.SIGN_OUT,
                ),
            )
            assertTrue(!cameraViewModel.uiState.value.isOnDuty)
            assertTrue(cameraViewModel.uiState.value.completed)
            photoStorage.delete(signInPhoto)
            photoStorage.delete(signOutPhoto)
        }
}
