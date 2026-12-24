package com.officetrack.ui.viewmodel

import com.officetrack.data.FakeDashboardRepository
import com.officetrack.testutil.MainDispatcherRule
import com.officetrack.ui.state.UiState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DashboardViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun loadReturnsDashboardData() =
        runTest(mainDispatcherRule.dispatcher) {
            val viewModel = DashboardViewModel(FakeDashboardRepository())

            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertTrue(state is UiState.Success)
            assertEquals(
                "Demo Employee",
                (state as UiState.Success).data.employeeName,
            )
        }
}
