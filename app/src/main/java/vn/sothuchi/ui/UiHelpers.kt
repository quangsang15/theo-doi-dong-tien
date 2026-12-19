package vn.sothuchi.ui

import androidx.annotation.StringRes
import vn.sothuchi.R
import vn.sothuchi.domain.NoteNormalization

@StringRes
internal fun noteErrorRes(reason: NoteNormalization.RejectionReason): Int = when (reason) {
    NoteNormalization.RejectionReason.TOO_LONG -> R.string.note_error_too_long
    NoteNormalization.RejectionReason.INVALID_CHARACTER -> R.string.note_error_invalid
}
