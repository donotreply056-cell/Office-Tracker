package com.officetrack.ui.screens

import android.Manifest
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.officetrack.domain.model.AttendanceEventType
import com.officetrack.ui.viewmodel.AttendanceViewModel
import com.officetrack.ui.viewmodel.OfficeTrackViewModelFactory
import com.officetrack.ui.components.OfficeTrackCameraPreview
import java.io.File

@Composable
fun AttendanceCameraRoute(
    factory: OfficeTrackViewModelFactory,
    eventType: AttendanceEventType,
    cameraPreviewEnabled: Boolean,
    permissionOverride: Boolean?,
    onCompleted: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val viewModel = viewModel<AttendanceViewModel>(factory = factory)
    val uiState by viewModel.uiState.collectAsState()
    var cameraPermissionGranted by remember {
        mutableStateOf(
            permissionOverride ?: hasPermission(context, Manifest.permission.CAMERA),
        )
    }
    var locationPermissionGranted by remember {
        mutableStateOf(
            permissionOverride ?: hasLocationPermission(context),
        )
    }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var cameraError by remember { mutableStateOf<String?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        cameraPermissionGranted =
            result[Manifest.permission.CAMERA] == true
        locationPermissionGranted =
            result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
    }

    LaunchedEffect(permissionOverride) {
        if (
            permissionOverride == null &&
            (!cameraPermissionGranted || !locationPermissionGranted)
        ) {
            permissionLauncher.launch(attendancePermissions)
        }
    }

    LaunchedEffect(uiState.completed) {
        if (uiState.completed) {
            viewModel.resetCompleted()
            onCompleted()
        }
    }

    AttendanceCameraScreen(
        eventType = eventType,
        cameraPermissionGranted = cameraPermissionGranted,
        locationPermissionGranted = locationPermissionGranted,
        cameraPreviewEnabled = cameraPreviewEnabled,
        isCapturing = uiState.isCapturing,
        errorMessage = uiState.errorMessage ?: cameraError,
        onRequestPermissions = {
            permissionLauncher.launch(attendancePermissions)
        },
        onImageCaptureReady = {
            imageCapture = it
        },
        onCameraError = { exception ->
            cameraError = exception.message ?: "Camera unavailable"
        },
        onCapture = {
            val capture = imageCapture
            if (capture == null) {
                cameraError = "Camera is not ready"
            } else {
                val file = viewModel.createPhotoFile()
                capture.takePicture(
                    ImageCapture.OutputFileOptions.Builder(file).build(),
                    ContextCompat.getMainExecutor(context),
                    object : ImageCapture.OnImageSavedCallback {
                        override fun onImageSaved(
                            outputFileResults: ImageCapture.OutputFileResults,
                        ) {
                            viewModel.recordCapturedPhoto(eventType, file)
                        }

                        override fun onError(exception: ImageCaptureException) {
                            viewModel.captureFailed(
                                message = exception.message
                                    ?: "Unable to capture attendance photo",
                                file = file,
                            )
                        }
                    },
                )
            }
        },
        onBack = onBack,
    )
}

@Composable
fun AttendanceCameraScreen(
    eventType: AttendanceEventType,
    cameraPermissionGranted: Boolean,
    locationPermissionGranted: Boolean,
    cameraPreviewEnabled: Boolean,
    isCapturing: Boolean,
    errorMessage: String?,
    onRequestPermissions: () -> Unit,
    onImageCaptureReady: (ImageCapture) -> Unit,
    onCameraError: (Throwable) -> Unit,
    onCapture: () -> Unit,
    onBack: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF101512)),
    ) {
        if (cameraPreviewEnabled && cameraPermissionGranted) {
            OfficeTrackCameraPreview(
                onReady = onImageCaptureReady,
                onError = onCameraError,
            )
        } else {
            CameraPlaceholder()
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.36f),
                            Color.Transparent,
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.38f),
                        ),
                    ),
                ),
        )

        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CameraControl(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    description = "Back",
                    onClick = onBack,
                )
                Spacer(Modifier.size(44.dp))
                CameraControl(
                    icon = Icons.Filled.Delete,
                    description = "Cancel",
                    onClick = onBack,
                )
            }

            if (!cameraPermissionGranted) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    PermissionMessage(
                        message = "Camera permission is required",
                        onRequestPermissions = onRequestPermissions,
                    )
                }
            } else if (!locationPermissionGranted) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    PermissionMessage(
                        message = "Location permission is required",
                        onRequestPermissions = onRequestPermissions,
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    CameraGuidance(eventType)
                }
                Surface(
                    onClick = onCapture,
                    enabled = !isCapturing,
                    shape = CircleShape,
                    color = Color(0xFF08A879),
                    modifier = Modifier
                        .navigationBarsPadding()
                        .padding(bottom = 28.dp)
                        .size(72.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (isCapturing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(28.dp),
                                color = Color.White,
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.CameraAlt,
                                contentDescription = if (
                                    eventType == AttendanceEventType.SIGN_IN
                                ) {
                                    "Capture clock-in photo"
                                } else {
                                    "Capture clock-out photo"
                                },
                                tint = Color.White,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    }
                }
            }

            errorMessage?.let { message ->
                Surface(
                    modifier = Modifier
                        .padding(horizontal = 20.dp, vertical = 8.dp)
                        .navigationBarsPadding(),
                    shape = RoundedCornerShape(12.dp),
                    color = Color.Black.copy(alpha = 0.7f),
                ) {
                    Text(
                        text = message,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        color = Color.White,
                        fontSize = 13.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun CameraControl(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = Color.Black.copy(alpha = 0.28f),
        modifier = Modifier.size(44.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = description,
                tint = Color.White,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun PermissionMessage(
    message: String,
    onRequestPermissions: () -> Unit,
) {
    Column(
        modifier = Modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = message,
            color = Color.White,
            style = MaterialTheme.typography.titleMedium,
        )
        Surface(
            onClick = onRequestPermissions,
            shape = RoundedCornerShape(20.dp),
            color = Color(0xFF0D7C68),
            modifier = Modifier.padding(top = 16.dp),
        ) {
            Text(
                text = "Grant permissions",
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                color = Color.White,
            )
        }
    }
}

@Composable
private fun CameraGuidance(eventType: AttendanceEventType) {
    Box(
        modifier = Modifier
            .size(width = 292.dp, height = 368.dp)
            .semantics {
                contentDescription = "Position your face within the frame"
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val lineLength = 38.dp.toPx()
            val strokeWidth = 3.dp.toPx()
            val inset = strokeWidth / 2
            val color = Color(0xFF49D2A3)
            val right = size.width - inset
            val bottom = size.height - inset

            drawLine(color, Offset(inset, inset), Offset(inset + lineLength, inset), strokeWidth)
            drawLine(color, Offset(inset, inset), Offset(inset, inset + lineLength), strokeWidth)
            drawLine(color, Offset(right, inset), Offset(right - lineLength, inset), strokeWidth)
            drawLine(color, Offset(right, inset), Offset(right, inset + lineLength), strokeWidth)
            drawLine(color, Offset(inset, bottom), Offset(inset + lineLength, bottom), strokeWidth)
            drawLine(color, Offset(inset, bottom), Offset(inset, bottom - lineLength), strokeWidth)
            drawLine(color, Offset(right, bottom), Offset(right - lineLength, bottom), strokeWidth)
            drawLine(color, Offset(right, bottom), Offset(right, bottom - lineLength), strokeWidth)
        }
        Text(
            text = if (eventType == AttendanceEventType.SIGN_IN) {
                "Clock-in selfie"
            } else {
                "Clock-out selfie"
            },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 14.dp),
            color = Color.White,
            style = MaterialTheme.typography.titleMedium,
        )

    }
}

private fun hasPermission(context: Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(context, permission) ==
        android.content.pm.PackageManager.PERMISSION_GRANTED

private fun hasLocationPermission(context: Context): Boolean =
    hasPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ||
        hasPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION)

private val attendancePermissions = arrayOf(
    Manifest.permission.CAMERA,
    Manifest.permission.ACCESS_FINE_LOCATION,
    Manifest.permission.ACCESS_COARSE_LOCATION,
    Manifest.permission.POST_NOTIFICATIONS,
)

@Composable
private fun CameraPlaceholder() {
    Canvas(modifier = Modifier.fillMaxSize()) {
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF7A6B29),
                    Color(0xFF1C2A27),
                    Color(0xFF0B1110),
                ),
            ),
        )

        val faceCenter = Offset(size.width * 0.50f, size.height * 0.42f)
        val faceRadius = size.width * 0.22f
        drawCircle(
            color = Color(0xFFE8C5A9),
            radius = faceRadius,
            center = faceCenter,
        )
        drawRoundRect(
            color = Color(0xFF2A1C17),
            topLeft = Offset(
                faceCenter.x - faceRadius,
                faceCenter.y - faceRadius * 1.15f,
            ),
            size = Size(faceRadius * 2f, faceRadius * 1.25f),
            cornerRadius = CornerRadius(faceRadius),
        )
        drawCircle(
            color = Color(0xFF5B392D),
            radius = faceRadius * 0.08f,
            center = Offset(faceCenter.x - faceRadius * 0.38f, faceCenter.y),
        )
        drawCircle(
            color = Color(0xFF5B392D),
            radius = faceRadius * 0.08f,
            center = Offset(faceCenter.x + faceRadius * 0.38f, faceCenter.y),
        )
        drawLine(
            color = Color(0xFFB96E6E),
            start = Offset(
                faceCenter.x - faceRadius * 0.22f,
                faceCenter.y + faceRadius * 0.50f,
            ),
            end = Offset(
                faceCenter.x + faceRadius * 0.22f,
                faceCenter.y + faceRadius * 0.50f,
            ),
            strokeWidth = 3.dp.toPx(),
        )

    }
}
