package com.officetrack.ui.viewmodel

import com.officetrack.data.FakeTravelRepository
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
class TravelViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun loadReturnsRouteHistory() =
        runTest(mainDispatcherRule.dispatcher) {
            val viewModel = TravelViewModel(FakeTravelRepository())

            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.state is UiState.Success)
            assertEquals(1, viewModel.uiState.value.sessions.size)
            assertEquals("demo-session", viewModel.uiState.value.selectedSessionId)
        }
}
