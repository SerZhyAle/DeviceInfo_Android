package com.sza.deviceinfo.core.clipboard

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import android.widget.Toast
import androidx.core.content.getSystemService
import com.sza.deviceinfo.R

/**
 * Puts text on the system clipboard.
 *
 * [label] reaches the user - the system clipboard chooser shows it beside the entry.
 *
 * DEVINF-0140: On Android 13+ (API 33+) the OS shows its own clipboard confirmation pill, so no app Toast is shown to
 * avoid double-notifying. On API 32 and below, shows one Toast resolved against the receiver [Context] (call on an
 * Activity context so per-app locale applies).
 * DEVINF-0235: Callers that display an in-app Snackbar confirmation may pass `showToast = false` so API 32 and below
 * do not emit a duplicate Toast.
 */
internal fun Context.copyTextToClipboard(
    label: String,
    text: String,
    sensitive: Boolean = false,
    toastMessage: CharSequence? = null,
    sdkInt: Int = Build.VERSION.SDK_INT,
    showToast: Boolean = shouldShowCopyToast(sdkInt),
) {
    val clipboard = getSystemService<ClipboardManager>() ?: return
    val clip = ClipData.newPlainText(label, text)
    if (sensitive && sdkInt >= Build.VERSION_CODES.TIRAMISU) {
        clip.description.extras = PersistableBundle().apply {
            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
    }
    clipboard.setPrimaryClip(clip)
    if (showToast) {
        val message = toastMessage ?: getString(R.string.copied_to_clipboard)
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}

/** Android 13+ (API 33+) displays a system clipboard confirmation pill; only older APIs need an app Toast. */
internal fun shouldShowCopyToast(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
    sdkInt < Build.VERSION_CODES.TIRAMISU
