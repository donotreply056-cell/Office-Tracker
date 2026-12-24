package com.officetrack.ui.screens

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.officetrack.domain.model.AttendanceEventType
import com.officetrack.ui.theme.OfficeTrackTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AttendanceCameraScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun deniedCameraPermissionShowsUsableError() {
        composeRule.setContent {
            OfficeTrackTheme {
                AttendanceCameraScreen(
                    eventType = AttendanceEventType.SIGN_IN,
                    cameraPermissionGranted = false,
                    locationPermissionGranted = true,
                    cameraPreviewEnabled = false,
                    isCapturing = false,
                    errorMessage = null,
                    onRequestPermissions = {},
                    onImageCaptureReady = {},
                    onCameraError = {},
                    onCapture = {},
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithText("Camera permission is required")
            .assertExists()
        composeRule.onNodeWithText("Grant permissions").assertExists()
    }

    @Test
    fun clockOutCameraClearlyIdentifiesTheAction() {
        composeRule.setContent {
            OfficeTrackTheme {
                AttendanceCameraScreen(
                    eventType = AttendanceEventType.SIGN_OUT,
                    cameraPermissionGranted = true,
                    locationPermissionGranted = true,
                    cameraPreviewEnabled = false,
                    isCapturing = false,
                    errorMessage = null,
                    onRequestPermissions = {},
                    onImageCaptureReady = {},
                    onCameraError = {},
                    onCapture = {},
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithText("Clock-out selfie").assertExists()
        composeRule.onNodeWithContentDescription("Capture clock-out photo").assertExists()
    }
}
