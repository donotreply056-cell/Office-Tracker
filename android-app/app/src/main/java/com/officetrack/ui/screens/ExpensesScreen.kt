package com.officetrack.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.officetrack.domain.model.ExpenseCategoryOption
import com.officetrack.domain.model.ExpenseItem
import com.officetrack.domain.model.ExpensesData
import com.officetrack.ui.components.OfficeTrackCameraPreview
import com.officetrack.ui.components.OfficeTrackCard
import com.officetrack.ui.components.OfficeTrackPrimaryButton
import com.officetrack.ui.components.OfficeTrackSecondaryButton
import com.officetrack.ui.components.OfficeTrackStateContent
import com.officetrack.ui.viewmodel.ExpenseFormState
import com.officetrack.ui.viewmodel.ExpensesUiState
import com.officetrack.ui.viewmodel.ExpensesViewModel
import com.officetrack.ui.viewmodel.OfficeTrackViewModelFactory
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Currency
import java.util.Locale

@Composable
fun ExpensesRoute(
    factory: OfficeTrackViewModelFactory,
    cameraPreviewEnabled: Boolean = true,
    permissionOverride: Boolean? = null,
) {
    val viewModel = viewModel<ExpensesViewModel>(factory = factory)
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    var cameraPermissionGranted by remember(permissionOverride) {
        mutableStateOf(
            permissionOverride ?: hasCameraPermission(context),
        )
    }
    var showCamera by remember { mutableStateOf(false) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var isCapturing by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        cameraPermissionGranted = granted
        if (granted) {
            showCamera = true
            cameraError = null
        } else {
            cameraError = "Camera permission is required to capture a receipt"
        }
    }

    val requestReceiptCamera = {
        when {
            permissionOverride == false -> {
                cameraError = "Camera permission is required to capture a receipt"
            }
            cameraPermissionGranted -> {
                showCamera = true
                cameraError = null
            }
            else -> permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    OfficeTrackStateContent(
        state = uiState.state,
        emptyTitle = "No expenses",
        emptyDescription = "Add an expense draft to begin.",
        isEmpty = { false },
        onRetry = viewModel::load,
    ) { data ->
        ExpensesScreen(
            data = data,
            uiState = uiState,
            onAdd = { viewModel.setAdding(true) },
            onCancel = { viewModel.setAdding(false) },
            onSave = viewModel::saveDraft,
            onEdit = viewModel::editExpense,
            onDelete = viewModel::deleteDraft,
            onFormChanged = viewModel::updateForm,
            onSelectMonth = viewModel::selectMonth,
            onCaptureReceipt = requestReceiptCamera,
        )
    }

    if (showCamera) {
        Dialog(
            onDismissRequest = {
                showCamera = false
                imageCapture = null
            },
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Capture receipt", style = MaterialTheme.typography.titleLarge)
                    if (cameraPreviewEnabled && cameraPermissionGranted) {
                        OfficeTrackCameraPreview(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(320.dp),
                            cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA,
                            onReady = { imageCapture = it },
                            onError = {
                                cameraError = it.message ?: "Camera unavailable"
                            },
                        )
                    } else {
                        Text("Camera preview is unavailable.")
                    }
                    cameraError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OfficeTrackSecondaryButton(
                            text = "Cancel",
                            onClick = {
                                showCamera = false
                                imageCapture = null
                            },
                        )
                        Button(
                            enabled = imageCapture != null &&
                                cameraPreviewEnabled &&
                                !isCapturing,
                            onClick = {
                                val capture = imageCapture ?: return@Button
                                val file = viewModel.createReceiptFile()
                                isCapturing = true
                                capture.takePicture(
                                    ImageCapture.OutputFileOptions.Builder(file).build(),
                                    ContextCompat.getMainExecutor(context),
                                    object : ImageCapture.OnImageSavedCallback {
                                        override fun onImageSaved(
                                            outputFileResults: ImageCapture.OutputFileResults,
                                        ) {
                                            viewModel.receiptCaptured(file)
                                            showCamera = false
                                            imageCapture = null
                                            isCapturing = false
                                        }

                                        override fun onError(exception: ImageCaptureException) {
                                            viewModel.receiptCaptureFailed(
                                                file,
                                                exception.message
                                                    ?: "Unable to capture receipt",
                                            )
                                            isCapturing = false
                                        }
                                    },
                                )
                            },
                        ) {
                            Text(if (isCapturing) "Capturing…" else "Capture")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpensesScreen(
    data: ExpensesData,
    uiState: ExpensesUiState,
    onAdd: () -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit,
    onEdit: (ExpenseItem) -> Unit,
    onDelete: (String) -> Unit,
    onFormChanged: (ExpenseFormState) -> Unit,
    onSelectMonth: (String) -> Unit,
    onCaptureReceipt: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            "Draft total: ${formatCurrency(uiState.visibleTotalCents, data.currency)}",
            style = MaterialTheme.typography.titleLarge,
        )
        MonthSelector(
            months = uiState.availableMonths,
            selectedMonth = uiState.selectedMonth,
            onSelect = onSelectMonth,
        )

        if (uiState.visibleItems.isEmpty()) {
            Text("No expenses for this month.")
        }

        uiState.visibleItems.forEach { item ->
            OfficeTrackCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(item.categoryName, style = MaterialTheme.typography.titleMedium)
                    Text("${item.spentOn} · ${formatCurrency(item.amountCents, item.currency)}")
                    if (item.description.isNotBlank()) Text(item.description)
                    Text("${item.paymentMode} · ${item.status} · ${item.approvalStatus} · ${item.syncStatus.name}")
                    if (item.approvalStatus == "REJECTED" && item.rejectionComment != null) {
                        Text(
                            "Rejected: ${item.rejectionComment}",
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    item.syncError?.let {
                        Text(it, color = MaterialTheme.colorScheme.error)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = { onEdit(item) },
                            enabled = item.status == "DRAFT",
                        ) {
                            Text("Edit")
                        }
                        TextButton(
                            onClick = { onDelete(item.id) },
                            enabled = item.status == "DRAFT",
                        ) {
                            Text("Delete")
                        }
                    }
                }
            }
        }

        if (uiState.isAdding) {
            ExpenseDraftForm(
                categories = data.categories,
                form = uiState.form,
                isSaving = uiState.isSaving,
                errorMessage = uiState.errorMessage,
                onFormChanged = onFormChanged,
                onCaptureReceipt = onCaptureReceipt,
                onSave = onSave,
                onCancel = onCancel,
            )
        } else {
            uiState.errorMessage?.let {
                Text(it, color = MaterialTheme.colorScheme.error)
            }
            OfficeTrackPrimaryButton(
                text = "Add expense",
                onClick = onAdd,
                enabled = data.categories.isNotEmpty(),
            )
            if (data.categories.isEmpty()) {
                Text("Expense categories are unavailable. Sync when online and try again.")
            }
        }
    }
}

@Composable
private fun ExpenseDraftForm(
    categories: List<ExpenseCategoryOption>,
    form: ExpenseFormState,
    isSaving: Boolean,
    errorMessage: String?,
    onFormChanged: (ExpenseFormState) -> Unit,
    onCaptureReceipt: () -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
) {
    OfficeTrackCard {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                if (form.receiptAttachmentId == null && form.receiptFile == null) {
                    "Expense draft"
                } else {
                    "Expense draft with receipt"
                },
                style = MaterialTheme.typography.titleMedium,
            )
            OutlinedTextField(
                value = form.spentOn,
                onValueChange = { onFormChanged(form.copy(spentOn = it)) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Date (YYYY-MM-DD)") },
                singleLine = true,
            )
            SelectField(
                label = "Category",
                selected = categories.firstOrNull { it.id == form.categoryId }?.name
                    ?: "Select category",
                options = categories.map { it.id to it.name },
                onSelect = { onFormChanged(form.copy(categoryId = it)) },
            )
            OutlinedTextField(
                value = form.amount,
                onValueChange = { onFormChanged(form.copy(amount = it)) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Amount (INR)") },
                singleLine = true,
            )
            SelectField(
                label = "Payment mode",
                selected = form.paymentMode,
                options = PAYMENT_MODES.map { it to it },
                onSelect = { onFormChanged(form.copy(paymentMode = it)) },
            )
            OutlinedTextField(
                value = form.description,
                onValueChange = { onFormChanged(form.copy(description = it)) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Description") },
                minLines = 2,
            )
            if (form.receiptFile != null) {
                Text("Receipt attached: ${form.receiptFile.name}")
            } else if (form.receiptAttachmentId != null) {
                Text("Receipt attached")
            }
            OfficeTrackSecondaryButton(
                text = "Capture receipt",
                onClick = onCaptureReceipt,
                enabled = form.receiptAttachmentId == null && form.receiptFile == null,
            )
            if (form.receiptFile != null || form.receiptAttachmentId != null) {
                Text("To change the receipt, cancel and create the draft again.")
            }
            errorMessage?.let {
                Text(it, color = MaterialTheme.colorScheme.error)
            }
            OfficeTrackPrimaryButton(
                text = if (isSaving) "Saving…" else "Save draft",
                onClick = onSave,
                enabled = !isSaving,
            )
            OfficeTrackSecondaryButton(
                text = "Cancel",
                onClick = onCancel,
            )
        }
    }
}

@Composable
private fun SelectField(
    label: String,
    selected: String,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium)
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth(),
            enabled = options.isNotEmpty(),
        ) {
            Text(selected)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            options.forEach { (id, name) ->
                DropdownMenuItem(
                    text = { Text(name) },
                    onClick = {
                        onSelect(id)
                        expanded = false
                    },
                )
            }
        }
    }
}

@Composable
private fun MonthSelector(
    months: List<String>,
    selectedMonth: String,
    onSelect: (String) -> Unit,
) {
    val options = listOf("ALL" to "All months") + months.map { month ->
        month to YearMonth.parse(month).format(
            DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault()),
        )
    }
    SelectField(
        label = "Month",
        selected = options.firstOrNull { it.first == selectedMonth }?.second
            ?: options.first().second,
        options = options,
        onSelect = onSelect,
    )
}

private fun formatCurrency(amountCents: Long, currencyCode: String): String {
    val formatter = NumberFormat.getCurrencyInstance()
    formatter.currency = Currency.getInstance(currencyCode)
    return formatter.format(BigDecimal.valueOf(amountCents, 2))
}

private fun hasCameraPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED

private val PAYMENT_MODES = listOf("CASH", "UPI", "CARD", "BANK_TRANSFER", "OTHER")
