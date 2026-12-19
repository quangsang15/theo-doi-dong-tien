package vn.sothuchi.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import vn.sothuchi.R
import vn.sothuchi.domain.Direction
import vn.sothuchi.domain.DraftRecord
import vn.sothuchi.domain.Money
import vn.sothuchi.domain.NoteNormalization

private val DraftCardStateSaver: Saver<DraftCardState, Any> = listSaver(
    save = { state ->
        listOf(
            state.draftId,
            state.direction.name,
            state.noteText,
            state.boundDirection.name,
            state.boundNote != null,
            state.boundNote.orEmpty(),
        )
    },
    restore = { saved ->
        val direction = directionFromName(saved[1] as String)
        val boundDirection = directionFromName(saved[3] as String)
        if (direction == null || boundDirection == null) {
            null
        } else {
            DraftCardState(
                draftId = saved[0] as Long,
                direction = direction,
                noteText = saved[2] as String,
                boundDirection = boundDirection,
                boundNote = if (saved[4] as Boolean) saved[5] as String else null,
            )
        }
    },
)

private fun directionFromName(name: String): Direction? =
    Direction.entries.firstOrNull { it.name == name }

@Composable
fun DraftInboxScreen(
    drafts: List<DraftRecord>,
    skipped: List<DraftRecord>,
    listenerGranted: Boolean,
    pendingDraftIds: Set<Long>,
    busy: Boolean,
    onConfirm: (Long, Direction, String?) -> Unit,
    onSkip: (Long) -> Unit,
    onRestoreSkipped: (Long) -> Unit,
    onDeleteDraft: (Long) -> Unit,
    onEditDraft: (Long, Long, Direction, String?) -> Unit,
    onOpenManualEntry: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(
                    if (listenerGranted) R.string.listener_enabled else R.string.listener_disabled,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Button(onClick = onOpenManualEntry, enabled = !busy) {
                Text(stringResource(R.string.action_add_manual))
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        if (drafts.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.empty_inbox),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(items = drafts, key = { it.id }) { draft ->
                    DraftCard(
                        draft = draft,
                        pending = draft.id in pendingDraftIds || busy,
                        onConfirm = { direction, note -> onConfirm(draft.id, direction, note) },
                        onSkip = { onSkip(draft.id) },
                        onEdit = { amount, direction, note -> onEditDraft(draft.id, amount, direction, note) },
                        onDelete = { onDeleteDraft(draft.id) },
                    )
                }
            }
        }
        if (skipped.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.skipped_section_title),
                style = MaterialTheme.typography.titleSmall,
            )
            Spacer(modifier = Modifier.height(4.dp))
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 200.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(items = skipped, key = { it.id }) { draft ->
                    SkippedRow(
                        draft = draft,
                        enabled = !busy && draft.id !in pendingDraftIds,
                        onRestore = { onRestoreSkipped(draft.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SkippedRow(
    draft: DraftRecord,
    enabled: Boolean,
    onRestore: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(
                        R.string.amount_with_unit,
                        Money.formatVnd(draft.amountVnd),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = stringResource(draft.source.labelRes()) + " · " +
                        DraftFormatters.formatOccurredAt(draft.occurredAtEpochMs),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OutlinedButton(onClick = onRestore, enabled = enabled) {
                Text(stringResource(R.string.action_restore))
            }
        }
    }
}

@Composable
private fun DraftCard(
    draft: DraftRecord,
    pending: Boolean,
    onConfirm: (Direction, String?) -> Unit,
    onSkip: () -> Unit,
    onEdit: (Long, Direction, String?) -> Unit,
    onDelete: () -> Unit,
) {
    var savedState by rememberSaveable(draft.id, stateSaver = DraftCardStateSaver) {
        mutableStateOf(DraftCardState.forDraft(draft))
    }
    val cardState = savedState.syncFrom(draft)
    val chosenDirection = cardState.direction
    val normalization = cardState.normalizedNote()
    val quickPicks = stringArrayResource(R.array.note_quick_picks)
    var showEdit by rememberSaveable(draft.id) { mutableStateOf(false) }
    var showDelete by rememberSaveable(draft.id) { mutableStateOf(false) }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(chosenDirection.labelRes()),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (chosenDirection == Direction.IN) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                )
                Text(
                    text = stringResource(R.string.amount_with_unit, Money.formatVnd(draft.amountVnd)),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(draft.source.labelRes()),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = DraftFormatters.formatOccurredAt(draft.occurredAtEpochMs),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            draft.balanceVnd?.let { balance ->
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.balance_with_unit, Money.formatVnd(balance)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Direction.entries.forEach { direction ->
                    FilterChip(
                        selected = chosenDirection == direction,
                        onClick = { savedState = cardState.selectDirection(direction) },
                        enabled = !pending,
                        label = { Text(stringResource(direction.labelRes())) },
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            OutlinedTextField(
                value = cardState.noteText,
                onValueChange = { savedState = cardState.editNoteText(it) },
                modifier = Modifier.fillMaxWidth(),
                enabled = !pending,
                singleLine = true,
                isError = normalization is NoteNormalization.Rejected,
                label = { Text(stringResource(R.string.note_label)) },
            )
            if (normalization is NoteNormalization.Rejected) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(noteErrorRes(normalization.reason)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.note_quick_pick_title),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                quickPicks.forEach { phrase ->
                    SuggestionChip(
                        onClick = { savedState = cardState.editNoteText(phrase) },
                        enabled = !pending,
                        label = { Text(phrase) },
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = {
                        cardState.confirmValues()?.let { values ->
                            onConfirm(values.direction, values.note)
                        }
                    },
                    enabled = !pending && normalization is NoteNormalization.Accepted,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.action_confirm))
                }
                OutlinedButton(
                    onClick = onSkip,
                    enabled = !pending,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.action_skip))
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = { showEdit = true },
                    enabled = !pending,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.action_edit))
                }
                OutlinedButton(
                    onClick = { showDelete = true },
                    enabled = !pending,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            }
        }
    }

    if (showEdit) {
        EditDraftDialog(
            draft = draft,
            busy = pending,
            onDismiss = { showEdit = false },
            onSave = { _, amount, direction, note ->
                showEdit = false
                onEdit(amount, direction, note)
            },
        )
    }
    if (showDelete) {
        AlertDialog(
            onDismissRequest = { if (!pending) showDelete = false },
            title = { Text(stringResource(R.string.delete_draft_dialog_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.delete_draft_dialog_message,
                        stringResource(R.string.amount_with_unit, Money.formatVnd(draft.amountVnd)),
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDelete = false
                        onDelete()
                    },
                    enabled = !pending,
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDelete = false }, enabled = !pending) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}
