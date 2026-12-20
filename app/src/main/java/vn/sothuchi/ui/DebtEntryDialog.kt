package vn.sothuchi.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.ZoneId
import vn.sothuchi.R
import vn.sothuchi.domain.DateTimeInput
import vn.sothuchi.domain.DebtInputError
import vn.sothuchi.domain.DebtInputValidation
import vn.sothuchi.domain.DebtInputValidator
import vn.sothuchi.domain.DebtProjection
import vn.sothuchi.domain.LedgerKind
import vn.sothuchi.domain.Money
import vn.sothuchi.domain.NoteNormalization
import vn.sothuchi.domain.NoteNormalizer
import vn.sothuchi.domain.PersonDebt
import vn.sothuchi.domain.PersonInputError
import vn.sothuchi.domain.PersonInputResolution
import vn.sothuchi.domain.PersonInputResolver
import vn.sothuchi.domain.TransactionSource
import vn.sothuchi.domain.allowsNewPerson

@Composable
fun DebtEntryDialog(
    kind: LedgerKind,
    debts: List<PersonDebt>,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (
        kind: LedgerKind,
        source: TransactionSource,
        amountVnd: Long,
        occurredAtEpochMs: Long,
        note: String?,
        existingPersonId: Long?,
        newPersonName: String?,
    ) -> Unit,
) {
    val zoneId = remember { ZoneId.systemDefault() }
    var sourceKey by rememberSaveable(kind.name) { mutableStateOf(TransactionSource.VCB.storageKey) }
    var personText by rememberSaveable(kind.name) { mutableStateOf("") }
    var amountText by rememberSaveable(kind.name) { mutableStateOf("") }
    var noteText by rememberSaveable(kind.name) { mutableStateOf("") }
    var timeText by rememberSaveable(kind.name) {
        mutableStateOf(DateTimeInput.format(System.currentTimeMillis(), zoneId))
    }

    val allowsNewPerson = kind.allowsNewPerson()
    val eligiblePersons = remember(kind, debts) { PersonInputResolver.eligibleForKind(kind, debts) }
    val suggestions = PersonInputResolver.suggestions(kind, personText, debts)
    val resolution = PersonInputResolver.resolve(personText, debts, allowsNewPerson)
    val existingPersonId = (resolution as? PersonInputResolution.Existing)?.person?.personId
    val newPersonName = (resolution as? PersonInputResolution.New)?.normalizedName
    val source = TransactionSource.fromStorageKey(sourceKey)
    val validation = DebtInputValidator.validate(
        kind = kind,
        source = source,
        rawAmount = amountText,
        rawNote = noteText,
        rawTime = timeText,
        zoneId = zoneId,
        existingPersonId = existingPersonId,
        rawNewPersonName = newPersonName,
    )
    val validationError = (validation as? DebtInputValidation.Invalid)?.error
    val fieldError = validationError?.takeUnless { it.isPersonInputError() }
    val validEntry = (validation as? DebtInputValidation.Valid)?.entry
    val noteNormalization = NoteNormalizer.normalize(noteText)
    val selectedPerson = (resolution as? PersonInputResolution.Existing)?.person
    val remainingVnd: Long? = when {
        selectedPerson == null -> null
        kind == LedgerKind.DEBT_COLLECT -> selectedPerson.receivableVnd
        kind == LedgerKind.DEBT_REPAY -> selectedPerson.payableVnd
        else -> null
    }
    val exceedsRemaining = validEntry != null && selectedPerson != null &&
        DebtProjection.exceeds(kind, selectedPerson, validEntry.amountVnd)
    val remainingText = remainingVnd?.let { Money.formatVnd(it) }
    val projectedRemaining: Long? = if (validEntry != null && selectedPerson != null && !exceedsRemaining) {
        DebtProjection.remainingAfter(kind, selectedPerson, validEntry.amountVnd)
    } else {
        null
    }
    val quickPicks = stringArrayResource(R.array.note_quick_picks)

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(kind.actionLabelRes())) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = personText,
                    onValueChange = { personText = it },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy,
                    singleLine = true,
                    isError = resolution is PersonInputResolution.Invalid &&
                        resolution.error != PersonInputError.MISSING,
                    label = { Text(stringResource(R.string.field_person)) },
                )
                if (eligiblePersons.isEmpty()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.debt_no_eligible_person),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (suggestions.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        suggestions.forEach { person ->
                            SuggestionChip(
                                onClick = { personText = person.name },
                                enabled = !busy,
                                label = { Text(person.name) },
                            )
                        }
                    }
                }
                when (resolution) {
                    is PersonInputResolution.Existing -> {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(
                                R.string.debt_person_remaining,
                                resolution.person.name,
                                Money.formatVnd(resolution.person.receivableVnd),
                                Money.formatVnd(resolution.person.payableVnd),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (!exceedsRemaining && projectedRemaining != null) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = stringResource(
                                    R.string.debt_remaining_after,
                                    Money.formatVnd(projectedRemaining),
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    is PersonInputResolution.New -> {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.person_new_hint_save),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    is PersonInputResolution.Invalid -> {
                        val messageRes = when (resolution.error) {
                            PersonInputError.MISSING -> R.string.error_person_required
                            PersonInputError.INVALID_NAME -> R.string.error_person_invalid
                            PersonInputError.NEW_PERSON_NOT_ALLOWED -> R.string.error_new_person_not_allowed
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        FieldError(stringResource(messageRes))
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.field_account),
                    style = MaterialTheme.typography.labelMedium,
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TransactionSource.entries.forEach { item ->
                        FilterChip(
                            selected = source == item,
                            onClick = { sourceKey = item.storageKey },
                            enabled = !busy,
                            label = { Text(stringResource(item.labelRes())) },
                        )
                    }
                }
                if (fieldError == DebtInputError.MISSING_ACCOUNT) {
                    FieldError(stringResource(R.string.error_account_required))
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy,
                    singleLine = true,
                    isError = fieldError == DebtInputError.INVALID_AMOUNT || exceedsRemaining,
                    label = { Text(stringResource(R.string.field_amount)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                if (fieldError == DebtInputError.INVALID_AMOUNT) {
                    FieldError(stringResource(R.string.error_amount_invalid))
                } else if (exceedsRemaining && remainingText != null) {
                    val messageRes = if (kind == LedgerKind.DEBT_COLLECT) {
                        R.string.error_debt_exceeds_receivable
                    } else {
                        R.string.error_debt_exceeds_payable
                    }
                    FieldError(stringResource(messageRes, remainingText))
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy,
                    singleLine = true,
                    isError = noteNormalization is NoteNormalization.Rejected,
                    label = { Text(stringResource(R.string.note_label)) },
                )
                if (noteNormalization is NoteNormalization.Rejected) {
                    FieldError(stringResource(noteErrorRes(noteNormalization.reason)))
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.note_quick_pick_title),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    quickPicks.forEach { phrase ->
                        SuggestionChip(
                            onClick = { noteText = phrase },
                            enabled = !busy,
                            label = { Text(phrase) },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = timeText,
                    onValueChange = { timeText = it },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy,
                    singleLine = true,
                    isError = fieldError == DebtInputError.INVALID_TIME,
                    label = { Text(stringResource(R.string.field_time)) },
                )
                if (fieldError == DebtInputError.INVALID_TIME) {
                    FieldError(stringResource(R.string.error_time_invalid))
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val entry = validEntry ?: return@TextButton
                    if (exceedsRemaining) return@TextButton
                    onSave(
                        entry.kind,
                        entry.source,
                        entry.amountVnd,
                        entry.occurredAtEpochMs,
                        entry.note,
                        entry.existingPersonId,
                        entry.newPersonName,
                    )
                },
                enabled = !busy && validEntry != null && !exceedsRemaining,
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

private fun DebtInputError.isPersonInputError(): Boolean = when (this) {
    DebtInputError.MISSING_PERSON,
    DebtInputError.INVALID_PERSON_NAME,
    DebtInputError.NEW_PERSON_NOT_ALLOWED,
    DebtInputError.AMBIGUOUS_PERSON -> true
    else -> false
}

@Composable
private fun FieldError(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
    )
}
