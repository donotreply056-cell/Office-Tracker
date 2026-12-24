package com.officetrack.ui.viewmodel

import com.officetrack.data.FakeLoginRepository
import com.officetrack.testutil.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LoginViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun submitWithCredentialsAuthenticatesDemoUser() =
        runTest(mainDispatcherRule.dispatcher) {
            val viewModel = LoginViewModel(FakeLoginRepository())

            viewModel.onUsernameChanged("employee")
            viewModel.onPasswordChanged("demo")
            viewModel.submit()
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.isAuthenticated)
            assertFalse(viewModel.uiState.value.isSubmitting)
        }

    @Test
    fun submitWithoutCredentialsShowsError() =
        runTest(mainDispatcherRule.dispatcher) {
            val viewModel = LoginViewModel(FakeLoginRepository())

            viewModel.submit()

            assertTrue(viewModel.uiState.value.errorMessage != null)
            assertFalse(viewModel.uiState.value.isAuthenticated)
        }
}
