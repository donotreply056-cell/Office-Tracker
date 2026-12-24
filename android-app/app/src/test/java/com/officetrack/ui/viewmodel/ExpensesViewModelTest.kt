package com.officetrack.ui.viewmodel

import com.officetrack.data.FakeExpensesRepository
import com.officetrack.data.attendance.FakePhotoStorage
import com.officetrack.testutil.MainDispatcherRule
import com.officetrack.ui.state.UiState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ExpensesViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun savesExpenseAmountAsExactMinorUnits() =
        runTest(mainDispatcherRule.dispatcher) {
            val viewModel = ExpensesViewModel(
                repository = FakeExpensesRepository(),
                receiptStorage = FakePhotoStorage(),
            )
            advanceUntilIdle()

            viewModel.setAdding(true)
            viewModel.updateForm(
                viewModel.uiState.value.form.copy(
                    amount = "12.34",
                    spentOn = "2026-12-22",
                ),
            )
            viewModel.saveDraft()
            advanceUntilIdle()

            val data = (viewModel.uiState.value.state as UiState.Success).data
            assertEquals(1_234L, data.items.last().amountCents)
            assertEquals(48_234L, data.totalCents)
        }

    @Test
    fun rejectsAmountsWithMoreThanTwoDecimalPlaces() =
        runTest(mainDispatcherRule.dispatcher) {
            val repository = FakeExpensesRepository()
            val viewModel = ExpensesViewModel(repository, FakePhotoStorage())
            advanceUntilIdle()

            viewModel.setAdding(true)
            viewModel.updateForm(viewModel.uiState.value.form.copy(amount = "1.001"))
            viewModel.saveDraft()
            advanceUntilIdle()

            assertEquals(
                "Amount must use no more than two decimal places",
                viewModel.uiState.value.errorMessage,
            )
            val data = (viewModel.uiState.value.state as UiState.Success).data
            assertEquals(2, data.items.size)
            assertNotNull(viewModel.uiState.value.errorMessage)
            assertTrue(viewModel.uiState.value.isAdding)
        }
}
