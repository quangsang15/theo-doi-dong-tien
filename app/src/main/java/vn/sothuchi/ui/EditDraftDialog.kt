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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import vn.sothuchi.R
import vn.sothuchi.domain.Direction
import vn.sothuchi.domain.DraftEditInput
import vn.sothuchi.domain.DraftEditValidation
import vn.sothuchi.domain.DraftRecord
import vn.sothuchi.domain.EntryInputError
import vn.sothuchi.domain.NoteNormalization
import vn.sothuchi.domain.NoteNormalizer

@Composable
fun EditDraftDialog(
    draft: DraftRecord,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (Long, Long, Direction, String?) -> Unit,
) {
    var directionName by rememberSaveable(draft.id) { mutableStateOf(draft.direction.name) }
    var amountText by rememberSaveable(draft.id) { mutableStateOf(draft.amountVnd.toString()) }
    var noteText by rememberSaveable(draft.id) { mutableStateOf(draft.note.orEmpty()) }

    val direction = Direction.entries.firstOrNull { it.name == directionName }
    val validation = DraftEditInput.validate(direction, amountText, noteText)
    val error = (validation as? DraftEditValidation.Invalid)?.error
    val noteNormalization = NoteNormalizer.normalize(noteText)
    val quickPicks = stringArrayResource(R.array.note_quick_picks)

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.edit_draft_dialog_title)) },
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
                    DraftFieldError(stringResource(R.string.error_direction_required))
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
                    DraftFieldError(stringResource(R.string.error_amount_invalid))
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
                    DraftFieldError(stringResource(noteErrorRes(noteNormalization.reason)))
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
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    (validation as? DraftEditValidation.Valid)?.let { valid ->
                        val edit = valid.edit
                        onSave(draft.id, edit.amountVnd, edit.direction, edit.note)
                    }
                },
                enabled = !busy && validation is DraftEditValidation.Valid,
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
private fun DraftFieldError(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
    )
}
