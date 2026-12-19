package vn.sothuchi.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import vn.sothuchi.R

@Composable
fun ImportPreviewDialog(
    preview: ImportPreviewState,
    busy: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val counts = preview.validated.counts
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.import_preview_title)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                val sourceSnapshot = preview.sourceSnapshotName
                if (sourceSnapshot == null) {
                    Text(
                        text = stringResource(R.string.import_preview_source_file),
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else {
                    Text(
                        text = stringResource(R.string.import_preview_source_snapshot, sourceSnapshot),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Text(
                    text = stringResource(
                        R.string.import_preview_format,
                        preview.format,
                        preview.version.toInt(),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    text = stringResource(
                        R.string.import_preview_backup,
                        counts.accounts,
                        counts.persons,
                        counts.draftsTotal,
                        counts.draftsDraft,
                        counts.draftsConfirmed,
                        counts.draftsSkipped,
                        counts.ledgerEntries,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                val local = preview.localCounts
                if (local != null) {
                    Text(
                        text = stringResource(
                            R.string.import_preview_local,
                            local.persons,
                            local.draftsTotal,
                            local.draftsDraft,
                            local.draftsConfirmed,
                            local.draftsSkipped,
                            local.ledgerEntries,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else {
                    Text(
                        text = stringResource(R.string.backup_counts_local_unavailable),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Text(
                    text = stringResource(R.string.import_preview_warning),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = !busy) {
                Text(stringResource(R.string.action_import_replace))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
