package com.officetrack.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.officetrack.data.AppDependencies
import com.officetrack.data.FakeAttendanceRepository
import com.officetrack.domain.model.AttendanceEventType
import com.officetrack.navigation.OfficeTrackApp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OfficeTrackAppTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun loginAndNavigateToClaims() {
        composeRule.setContent {
            OfficeTrackApp(
                dependencies = AppDependencies(),
                cameraPreviewEnabled = false,
                permissionOverride = true,
            )
        }

        composeRule.onNodeWithTag("username").performTextInput("employee")
        composeRule.onNodeWithTag("password").performTextInput("demo")
        composeRule.onNodeWithTag("sign-in").performClick()

        composeRule.waitUntil(timeoutMillis = 3_000) {
            composeRule.onAllNodesWithText("Demo Employee")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeRule.onNodeWithText("Demo Employee").assertExists()

        composeRule.onNodeWithTag("nav-more").performClick()
        composeRule.onNodeWithText("Claims").performClick()

        composeRule.waitUntil(timeoutMillis = 3_000) {
            composeRule.onAllNodesWithText("Monthly reimbursement claim")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeRule.onNodeWithText("Monthly reimbursement claim").assertExists()
        composeRule.onNodeWithText("Eligible items").assertExists()
        composeRule.onNodeWithText("Claim history").assertExists()
    }

    @Test
    fun dashboardNavigatesToAttendanceCameraPreview() {
        composeRule.setContent {
            OfficeTrackApp(
                dependencies = AppDependencies(),
                cameraPreviewEnabled = false,
                permissionOverride = true,
            )
        }

        composeRule.onNodeWithTag("username").performTextInput("employee")
        composeRule.onNodeWithTag("password").performTextInput("demo")
        composeRule.onNodeWithTag("sign-in").performClick()

        composeRule.waitUntil(timeoutMillis = 3_000) {
            composeRule.onAllNodesWithText("Demo Employee")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeRule.onNodeWithText("Demo Employee").assertExists()
        composeRule.onNodeWithTag("nav-attendance").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000) {
            composeRule.onAllNodesWithText("Clock In")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeRule.onAllNodesWithText("Clock In")[0].performClick()

        composeRule.waitUntil(timeoutMillis = 3_000) {
            composeRule.onAllNodesWithContentDescription(
                "Position your face within the frame",
            ).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithContentDescription(
            "Position your face within the frame",
        ).assertExists()
        composeRule.onNodeWithContentDescription(
            "Capture clock-in photo",
        ).assertExists()
    }

    @Test
    fun clockOutOpensClockOutCameraFlow() {
        composeRule.setContent {
            OfficeTrackApp(
                dependencies = AppDependencies(
                    attendanceRepository = FakeAttendanceRepository(
                        initialEvent = AttendanceEventType.SIGN_IN,
                    ),
                ),
                cameraPreviewEnabled = false,
                permissionOverride = true,
            )
        }

        composeRule.onNodeWithTag("username").performTextInput("employee")
        composeRule.onNodeWithTag("password").performTextInput("demo")
        composeRule.onNodeWithTag("sign-in").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000) {
            composeRule.onAllNodesWithText("Demo Employee")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }

        composeRule.onNodeWithTag("nav-attendance").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000) {
            composeRule.onAllNodesWithText("Clock Out")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeRule.onNodeWithText("Clock Out").performClick()

        composeRule.onNodeWithText("Clock-out selfie").assertExists()
        composeRule.onNodeWithContentDescription("Capture clock-out photo").assertExists()
    }

    @Test
    fun travelShowsRouteHistory() {
        composeRule.setContent {
            OfficeTrackApp(dependencies = AppDependencies())
        }

        composeRule.onNodeWithTag("username").performTextInput("employee")
        composeRule.onNodeWithTag("password").performTextInput("demo")
        composeRule.onNodeWithTag("sign-in").performClick()

        composeRule.waitUntil(timeoutMillis = 3_000) {
            composeRule.onAllNodesWithText("Demo Employee")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeRule.onNodeWithTag("nav-travel").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000) {
            composeRule.onAllNodesWithText("View route details")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeRule.onNodeWithText("View route details").performClick()

        composeRule.waitUntil(timeoutMillis = 3_000) {
            composeRule.onAllNodesWithText("Route history")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeRule.onNodeWithText("Route history").assertExists()
        composeRule.onNodeWithText("Points: 6").assertExists()
    }
}
