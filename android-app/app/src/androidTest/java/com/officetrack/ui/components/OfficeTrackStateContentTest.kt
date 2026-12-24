package com.officetrack.ui.components

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.officetrack.ui.state.UiState
import com.officetrack.ui.theme.OfficeTrackTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OfficeTrackStateContentTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun errorStateShowsMessageAndRetry() {
        composeRule.setContent {
            OfficeTrackTheme {
                OfficeTrackStateContent(
                    state = UiState.Error("Demo error"),
                    emptyTitle = "Empty",
                    emptyDescription = "No data",
                    onRetry = {},
                ) {
                    // No success content is needed for this test.
                }
            }
        }

        composeRule.onNodeWithText("Demo error").assertExists()
        composeRule.onNodeWithText("Retry").assertExists()
    }
}
