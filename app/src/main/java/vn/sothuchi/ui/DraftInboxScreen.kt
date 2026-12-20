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
import vn.sothuchi.domain.AccountBalance
import vn.sothuchi.domain.DebtProjection
import vn.sothuchi.domain.Direction
import vn.sothuchi.domain.DraftRecord
import vn.sothuchi.domain.LedgerKind
import vn.sothuchi.domain.Money
import vn.sothuchi.domain.NoteNormalization
import vn.sothuchi.domain.PersonDebt
import vn.sothuchi.domain.PersonInputError
import vn.sothuchi.domain.PersonInputResolution
import vn.sothuchi.domain.PersonInputResolver
import vn.sothuchi.domain.TransactionSource

private val DraftChoiceKinds = listOf(
    LedgerKind.INCOME,
    LedgerKind.EXPENSE,
    LedgerKind.DEBT_LENDING,
    LedgerKind.DEBT_BORROWING,
    LedgerKind.DEBT_COLLECT,
    LedgerKind.DEBT_REPAY,
)

private val DraftCardStateSaver: Saver<DraftCardState, Any> = listSaver(
    save = { state -> state.toSavedList() },
    restore = { saved -> DraftCardState.fromSavedList(saved) },
)

@Composable
fun DraftInboxScreen(
    drafts: List<DraftRecord>,
    skipped: List<DraftRecord>,
    debts: List<PersonDebt>,
    balances: List<AccountBalance>,
    selectedSource: TransactionSource,
    onOpenAccountPicker: () -> Unit,
    listenerGranted: Boolean,
    pendingDraftIds: Set<Long>,
    busy: Boolean,
    onConfirm: (Long, Direction, String?) -> Unit,
    onConfirmDebt: (Long, LedgerKind, String?, Long?, String?) -> Unit,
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
        InboxBalanceCard(
            selectedSource = selectedSource,
            balances = balances,
            busy = busy,
            onClick = onOpenAccountPicker,
        )
        Spacer(modifier = Modifier.height(12.dp))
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
                        debts = debts,
                        pending = draft.id in pendingDraftIds || busy,
                        onConfirm = { direction, note -> onConfirm(draft.id, direction, note) },
                        onConfirmDebt = { kind, note, existingPersonId, newPersonName ->
                            onConfirmDebt(draft.id, kind, note, existingPersonId, newPersonName)
                        },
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
    debts: List<PersonDebt>,
    pending: Boolean,
    onConfirm: (Direction, String?) -> Unit,
    onConfirmDebt: (LedgerKind, String?, Long?, String?) -> Unit,
    onSkip: () -> Unit,
    onEdit: (Long, Direction, String?) -> Unit,
    onDelete: () -> Unit,
) {
    var savedState by rememberSaveable(draft.id, stateSaver = DraftCardStateSaver) {
        mutableStateOf(DraftCardState.forDraft(draft))
    }
    val cardState = savedState.syncFrom(draft)
    val chosenKind = cardState.kind
    val chosenDirection = cardState.direction
    val normalization = cardState.normalizedNote()
    val personResolution = if (chosenKind.isDebt) cardState.personResolution(debts) else null
    val debtValues = if (chosenKind.isDebt) cardState.debtValues(debts, draft.amountVnd) else null
    val canConfirm = !pending && normalization is NoteNormalization.Accepted &&
        if (chosenKind.isDebt) debtValues != null else true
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
                    text = stringResource(chosenKind.labelRes()),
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DraftChoiceKinds.forEach { kind ->
                    FilterChip(
                        selected = chosenKind == kind,
                        onClick = { savedState = cardState.selectKind(kind) },
                        enabled = !pending,
                        label = { Text(stringResource(kind.labelRes())) },
                    )
                }
            }
            if (chosenKind.isDebt) {
                Spacer(modifier = Modifier.height(4.dp))
                val personError = (personResolution as? PersonInputResolution.Invalid)?.error
                OutlinedTextField(
                    value = cardState.personText,
                    onValueChange = { savedState = cardState.editPersonText(it) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !pending,
                    singleLine = true,
                    isError = personError != null && personError != PersonInputError.MISSING,
                    label = { Text(stringResource(R.string.field_person)) },
                )
                val suggestions = PersonInputResolver.suggestions(chosenKind, cardState.personText, debts)
                if (suggestions.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        suggestions.forEach { person ->
                            SuggestionChip(
                                onClick = { savedState = cardState.editPersonText(person.name) },
                                enabled = !pending,
                                label = { Text(person.name) },
                            )
                        }
                    }
                }
                if (personResolution != null) {
                    DraftPersonFeedback(
                        kind = chosenKind,
                        resolution = personResolution,
                        amountVnd = draft.amountVnd,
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
                        if (chosenKind.isDebt) {
                            cardState.debtValues(debts, draft.amountVnd)?.let { values ->
                                onConfirmDebt(
                                    values.kind,
                                    values.note,
                                    values.existingPersonId,
                                    values.newPersonName,
                                )
                            }
                        } else {
                            cardState.confirmValues()?.let { values ->
                                onConfirm(values.direction, values.note)
                            }
                        }
                    },
                    enabled = canConfirm,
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

@Composable
private fun DraftPersonFeedback(
    kind: LedgerKind,
    resolution: PersonInputResolution,
    amountVnd: Long,
) {
    when (resolution) {
        is PersonInputResolution.Existing -> {
            val person = resolution.person
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(
                    R.string.debt_person_remaining,
                    person.name,
                    Money.formatVnd(person.receivableVnd),
                    Money.formatVnd(person.payableVnd),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (DebtProjection.exceeds(kind, person, amountVnd)) {
                val exceedsMessageRes = if (kind == LedgerKind.DEBT_COLLECT) {
                    R.string.error_debt_exceeds_receivable
                } else {
                    R.string.error_debt_exceeds_payable
                }
                val remaining = if (kind == LedgerKind.DEBT_COLLECT) {
                    person.receivableVnd
                } else {
                    person.payableVnd
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(exceedsMessageRes, Money.formatVnd(remaining)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            } else {
                DebtProjection.remainingAfter(kind, person, amountVnd)?.let { remainingAfter ->
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.debt_remaining_after, Money.formatVnd(remainingAfter)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        is PersonInputResolution.New -> {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.person_new_hint_confirm),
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
            val errorColor = if (resolution.error == PersonInputError.MISSING) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.error
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(messageRes),
                style = MaterialTheme.typography.bodySmall,
                color = errorColor,
            )
        }
    }
}
