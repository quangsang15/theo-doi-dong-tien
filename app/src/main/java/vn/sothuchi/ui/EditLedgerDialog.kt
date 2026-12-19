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
import vn.sothuchi.domain.BasicCategory
import vn.sothuchi.domain.DateTimeInput
import vn.sothuchi.domain.Direction
import vn.sothuchi.domain.EntryInputError
import vn.sothuchi.domain.LedgerEditInput
import vn.sothuchi.domain.LedgerEditValidation
import vn.sothuchi.domain.LedgerEntry
import vn.sothuchi.domain.NoteNormalization
import vn.sothuchi.domain.NoteNormalizer
import vn.sothuchi.domain.TransactionSource

@Composable
fun EditLedgerDialog(
    entry: LedgerEntry,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (Long, TransactionSource, Direction, BasicCategory?, Long, String?, Long) -> Unit,
) {
    val zoneId = remember { ZoneId.systemDefault() }
    var directionName by rememberSaveable(entry.id) { mutableStateOf(entry.direction.name) }
    var sourceKey by rememberSaveable(entry.id) { mutableStateOf(entry.source.storageKey) }
    var categoryKey by rememberSaveable(entry.id) { mutableStateOf(entry.category?.storageKey) }
    var amountText by rememberSaveable(entry.id) { mutableStateOf(entry.amountVnd.toString()) }
    var noteText by rememberSaveable(entry.id) { mutableStateOf(entry.note.orEmpty()) }
    var timeText by rememberSaveable(entry.id) {
        mutableStateOf(DateTimeInput.format(entry.occurredAtEpochMs, zoneId))
    }

    val direction = Direction.entries.firstOrNull { it.name == directionName }
    val source = TransactionSource.fromStorageKey(sourceKey)
    val category = BasicCategory.fromStorageKey(categoryKey)
    val validation = LedgerEditInput.validate(
        direction = direction,
        source = source,
        category = category,
        rawAmount = amountText,
        rawNote = noteText,
        rawTime = timeText,
        zoneId = zoneId,
    )
    val error = (validation as? LedgerEditValidation.Invalid)?.error
    val noteNormalization = NoteNormalizer.normalize(noteText)
    val quickPicks = stringArrayResource(R.array.note_quick_picks)

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.edit_ledger_dialog_title)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = stringResource(R.string.field_direction),
                    style = MaterialTheme.typography.labelMedium,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Direction.entries.forEach { item ->
                        FilterChip(
                            selected = direction == item,
                            onClick = { directionName = item.name },
                            enabled = !busy,
                            label = { Text(stringResource(item.labelRes())) },
                        )
                    }
                }
                if (error == EntryInputError.MISSING_DIRECTION) {
                    EditFieldError(stringResource(R.string.error_direction_required))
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
                if (error == EntryInputError.MISSING_ACCOUNT) {
                    EditFieldError(stringResource(R.string.error_account_required))
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.field_category),
                    style = MaterialTheme.typography.labelMedium,
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BasicCategory.entries.forEach { item ->
                        FilterChip(
                            selected = category == item,
                            onClick = { categoryKey = item.storageKey },
                            enabled = !busy,
                            label = { Text(stringResource(item.labelRes())) },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy,
                    singleLine = true,
                    isError = error == EntryInputError.INVALID_AMOUNT,
                    label = { Text(stringResource(R.string.field_amount)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                if (error == EntryInputError.INVALID_AMOUNT) {
                    EditFieldError(stringResource(R.string.error_amount_invalid))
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
                    EditFieldError(stringResource(noteErrorRes(noteNormalization.reason)))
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
                    isError = error == EntryInputError.INVALID_TIME,
                    label = { Text(stringResource(R.string.field_time)) },
                )
                if (error == EntryInputError.INVALID_TIME) {
                    EditFieldError(stringResource(R.string.error_time_invalid))
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    (validation as? LedgerEditValidation.Valid)?.let { valid ->
                        val edit = valid.edit
                        onSave(
                            entry.id,
                            edit.source,
                            edit.direction,
                            edit.category,
                            edit.amountVnd,
                            edit.note,
                            edit.occurredAtEpochMs,
                        )
                    }
                },
                enabled = !busy && validation is LedgerEditValidation.Valid,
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
private fun EditFieldError(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
    )
}
