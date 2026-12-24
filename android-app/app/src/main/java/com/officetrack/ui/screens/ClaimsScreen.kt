package com.officetrack.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.officetrack.domain.model.ClaimCandidate
import com.officetrack.domain.model.ClaimSummary
import com.officetrack.domain.model.ClaimsData
import com.officetrack.ui.components.OfficeTrackCard
import com.officetrack.ui.components.OfficeTrackPrimaryButton
import com.officetrack.ui.components.OfficeTrackSecondaryButton
import com.officetrack.ui.components.OfficeTrackStateContent
import com.officetrack.ui.viewmodel.ClaimsUiState
import com.officetrack.ui.viewmodel.ClaimsViewModel
import com.officetrack.ui.viewmodel.OfficeTrackViewModelFactory
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

@Composable
fun ClaimsRoute(factory: OfficeTrackViewModelFactory) {
    val viewModel = viewModel<ClaimsViewModel>(factory = factory)
    val uiState by viewModel.uiState.collectAsState()

    OfficeTrackStateContent(
        state = uiState.state,
        emptyTitle = "No claims",
        emptyDescription = "Select eligible expenses or approved travel to prepare a claim.",
        isEmpty = { false },
        onRetry = viewModel::load,
    ) { data ->
        ClaimsScreen(
            data = data,
            uiState = uiState,
            onPreviousMonth = { viewModel.movePeriod(-1) },
            onNextMonth = { viewModel.movePeriod(1) },
            onToggleItem = viewModel::toggleItem,
            onSaveDraft = viewModel::saveDraft,
            onSubmit = viewModel::submitClaim,
        )
    }
}

@Composable
private fun ClaimsScreen(
    data: ClaimsData,
    uiState: ClaimsUiState,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onToggleItem: (String) -> Unit,
    onSaveDraft: () -> Unit,
    onSubmit: (String) -> Unit,
) {
    val period = YearMonth.of(uiState.selectedYear, uiState.selectedMonth)
    val periodText = period.format(DateTimeFormatter.ofPattern("MMMM yyyy"))
    val periodCandidates = data.candidates.filter { candidate ->
        val date = LocalDate.parse(candidate.date)
        date.monthValue == uiState.selectedMonth && date.year == uiState.selectedYear
    }
    val selectedCandidates = periodCandidates.filter {
        it.selectionKey in uiState.selectedItemKeys
    }
    val selectedCurrencies = selectedCandidates.map { it.currency }.distinct()
    val selectedTotalCents = selectedCandidates.fold(0L) { total, candidate ->
        Math.addExact(total, candidate.amountCents)
    }
    val currentClaim = data.claims.firstOrNull {
        it.claimMonth == uiState.selectedMonth && it.claimYear == uiState.selectedYear
    }
    val editable = currentClaim == null || currentClaim.status in EDITABLE_STATUSES

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        OfficeTrackCard {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Monthly reimbursement claim")
                Text("Save a local draft first. Submission is not complete until the server acknowledges it.")
                if (data.isShowingCachedData) {
                    Text("Offline: showing cached claims and eligible items.")
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    TextButton(onClick = onPreviousMonth) { Text("Previous") }
                    Text(periodText)
                    TextButton(onClick = onNextMonth) { Text("Next") }
                }
            }
        }

        if (uiState.actionError != null) {
            Text(
                uiState.actionError,
                color = MaterialTheme.colorScheme.error,
            )
        }

        OfficeTrackCard {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Eligible items")
                if (periodCandidates.isEmpty()) {
                    Text("No approved expenses or approved travel are available for this month.")
                } else {
                    periodCandidates.forEach { candidate ->
                        ClaimCandidateRow(
                            candidate = candidate,
                            checked = candidate.selectionKey in uiState.selectedItemKeys,
                            enabled = editable && uiState.submittingClaimId == null,
                            onToggle = { onToggleItem(candidate.selectionKey) },
                        )
                    }
                }
                if (selectedCandidates.isNotEmpty()) {
                    Text(
                        if (selectedCurrencies.size == 1) {
                            "Draft total: ${money(selectedTotalCents, selectedCurrencies.single())}"
                        } else {
                            "A claim cannot combine different currencies."
                        },
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OfficeTrackSecondaryButton(
                        text = "Save draft",
                        onClick = onSaveDraft,
                        enabled = editable &&
                            selectedCandidates.isNotEmpty() &&
                            selectedCurrencies.size == 1 &&
                            !uiState.isSavingDraft &&
                            uiState.submittingClaimId == null,
                    )
                    currentClaim?.takeIf { it.status == "DRAFT" }?.let { claim ->
                        OfficeTrackPrimaryButton(
                            text = if (uiState.submittingClaimId == claim.id) {
                                "Queueing…"
                            } else {
                                "Submit claim"
                            },
                            onClick = { onSubmit(claim.id) },
                            enabled = uiState.submittingClaimId == null &&
                                !uiState.isSavingDraft,
                        )
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Claim history")
            if (data.claims.isEmpty()) {
                Text("No claims have been saved.")
            } else {
                data.claims.forEach { claim ->
                    ClaimHistoryCard(
                        claim = claim,
                        isSubmitting = uiState.submittingClaimId == claim.id,
                        onSubmit = { onSubmit(claim.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ClaimCandidateRow(
    candidate: ClaimCandidate,
    checked: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
) {
    OfficeTrackCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(
                checked = checked,
                enabled = enabled,
                onCheckedChange = { onToggle() },
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(candidate.description)
                Text("${candidate.sourceType} · ${candidate.date}")
            }
            Text(money(candidate.amountCents, candidate.currency))
        }
    }
}

@Composable
private fun ClaimHistoryCard(
    claim: ClaimSummary,
    isSubmitting: Boolean,
    onSubmit: () -> Unit,
) {
    OfficeTrackCard {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "${YearMonth.of(claim.claimYear, claim.claimMonth).format(DateTimeFormatter.ofPattern("MMMM yyyy"))} · ${claim.status}",
            )
            Text("Total: ${money(claim.totalAmountCents, claim.currency ?: "INR")}")
            when (claim.status) {
                "SUBMIT_PENDING" -> Text(
                    "Queued on this device · waiting for server acknowledgement",
                )
                "SUBMITTED" -> Text("Submission acknowledged by the server")
            }
            claim.syncError?.let { Text("Sync issue: $it") }
            claim.rejectionComment?.let { Text("Rejection reason: $it") }
            claim.items.forEach { item ->
                Text(
                    "${item.sourceType}: ${item.description} · " +
                        money(item.amountCents, item.currency),
                )
            }
            claim.payments.forEach { payment ->
                Text(
                    "Paid ${payment.paidOn}: ${money(payment.amountCents, payment.currency)} " +
                        "· ${payment.reference}",
                )
            }
            if (claim.status == "DRAFT") {
                OfficeTrackPrimaryButton(
                    text = if (isSubmitting) "Queueing…" else "Submit claim",
                    onClick = onSubmit,
                    enabled = !isSubmitting,
                )
            }
        }
    }
}

private fun money(amountCents: Long, currency: String): String =
    "$currency ${BigDecimal.valueOf(amountCents, 2).toPlainString()}"

private val EDITABLE_STATUSES = setOf("DRAFT")
