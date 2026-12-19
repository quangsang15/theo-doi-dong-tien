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
import vn.sothuchi.domain.NoteNormalization
import vn.sothuchi.domain.NoteNormalizer
import vn.sothuchi.domain.TransactionSource
import vn.sothuchi.domain.TransferInputError
import vn.sothuchi.domain.TransferInputValidation
import vn.sothuchi.domain.TransferInputValidator

@Composable
fun TransferDialog(
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (
        from: TransactionSource,
        to: TransactionSource,
        amountVnd: Long,
        feeVnd: Long,
        occurredAtEpochMs: Long,
        note: String?,
    ) -> Unit,
) {
    val zoneId = remember { ZoneId.systemDefault() }
    var fromKey by rememberSaveable { mutableStateOf(TransactionSource.VCB.storageKey) }
    var toKey by rememberSaveable { mutableStateOf(TransactionSource.BIDV.storageKey) }
    var amountText by rememberSaveable { mutableStateOf("") }
    var feeText by rememberSaveable { mutableStateOf("") }
    var noteText by rememberSaveable { mutableStateOf("") }
    var timeText by rememberSaveable {
        mutableStateOf(DateTimeInput.format(System.currentTimeMillis(), zoneId))
    }

    val from = TransactionSource.fromStorageKey(fromKey)
    val to = TransactionSource.fromStorageKey(toKey)
    val validation = TransferInputValidator.validate(
        from = from,
        to = to,
        rawAmount = amountText,
        rawFee = feeText,
        rawNote = noteText,
        rawTime = timeText,
        zoneId = zoneId,
    )
    val error = (validation as? TransferInputValidation.Invalid)?.error
    val validEntry = (validation as? TransferInputValidation.Valid)?.entry
    val noteNormalization = NoteNormalizer.normalize(noteText)
    val quickPicks = stringArrayResource(R.array.note_quick_picks)

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.transfer_dialog_title)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = stringResource(R.string.field_from_account),
                    style = MaterialTheme.typography.labelMedium,
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TransactionSource.entries.forEach { item ->
                        FilterChip(
                            selected = from == item,
                            onClick = { fromKey = item.storageKey },
                            enabled = !busy,
                            label = { Text(stringResource(item.labelRes())) },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.field_to_account),
                    style = MaterialTheme.typography.labelMedium,
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TransactionSource.entries.forEach { item ->
                        FilterChip(
                            selected = to == item,
                            onClick = { toKey = item.storageKey },
                            enabled = !busy,
                            label = { Text(stringResource(item.labelRes())) },
                        )
                    }
                }
                if (error == TransferInputError.SAME_ACCOUNT) {
                    FieldError(stringResource(R.string.error_same_account))
                } else if (error == TransferInputError.MISSING_ACCOUNT) {
                    FieldError(stringResource(R.string.error_account_required))
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy,
                    singleLine = true,
                    isError = error == TransferInputError.INVALID_AMOUNT,
                    label = { Text(stringResource(R.string.field_amount)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                if (error == TransferInputError.INVALID_AMOUNT) {
                    FieldError(stringResource(R.string.error_amount_invalid))
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = feeText,
                    onValueChange = { feeText = it },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy,
                    singleLine = true,
                    isError = error == TransferInputError.INVALID_FEE,
                    label = { Text(stringResource(R.string.field_fee)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                if (error == TransferInputError.INVALID_FEE) {
                    FieldError(stringResource(R.string.error_fee_invalid))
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
                    isError = error == TransferInputError.INVALID_TIME,
                    label = { Text(stringResource(R.string.field_time)) },
                )
                if (error == TransferInputError.INVALID_TIME) {
                    FieldError(stringResource(R.string.error_time_invalid))
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val entry = validEntry ?: return@TextButton
                    onSave(
                        entry.from,
                        entry.to,
                        entry.amountVnd,
                        entry.feeVnd,
                        entry.occurredAtEpochMs,
                        entry.note,
                    )
                },
                enabled = !busy && validEntry != null,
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

@Composable
private fun FieldError(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
    )
}
