package com.nanu.chat.signalpoc.ui.component

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts

/**
 * "Open document" that starts the system picker already inside the backup
 * folder, so restoring a backup never requires walking the Downloads tree.
 *
 * The system ignores [initialFolder] on releases older than API 26 and on file
 * providers that do not support `EXTRA_INITIAL_URI`; the picker then simply
 * opens at its usual last location.
 */
class OpenBackupDocument(
    private val initialFolder: Uri?
) : ActivityResultContracts.OpenDocument() {

    override fun createIntent(context: Context, input: Array<String>): Intent {
        val intent = super.createIntent(context, input)
        if (initialFolder != null) {
            intent.putExtra(EXTRA_INITIAL_URI, initialFolder)
        }
        // Keep every file visible; the backup is not a media type.
        intent.putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("*/*"))
        return intent
    }

    private companion object {
        const val EXTRA_INITIAL_URI = "android.provider.extra.INITIAL_URI"
    }
}
