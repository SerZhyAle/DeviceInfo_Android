package com.sza.deviceinfo.ui.systeminfo.helpers

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.sza.deviceinfo.R
import com.sza.deviceinfo.core.clipboard.copyTextToClipboard
import com.sza.deviceinfo.core.systeminfo.SystemInfoReport
import com.sza.deviceinfo.domain.usecase.GatherSystemInfoUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject

/**
 * Coordinates gathering the system-information report off the main thread and confirming the
 * unmasked full-report copy when sensitive extended-diagnostics fields are present.
 *
 * Deliberate differences from the FastMediaSorter original: DeviceInfo has no capture screen, so
 * [gather] omits CameraX app-view reporting; [confirmAndCopyFullReport] guards finishing/destroyed
 * [Activity] hosts and dismisses on [LifecycleOwner] `ON_DESTROY` locally instead of porting the
 * wider `LifecycleDialogExt` utility.
 */
class SystemInfoDialogManager @Inject constructor(
    private val gatherSystemInfoUseCase: GatherSystemInfoUseCase,
) {

    /** Collects the report off the main thread. The use case reads disk and binders and never throws. */
    suspend fun gather(context: Context): SystemInfoReport {
        return withContext(Dispatchers.IO) {
            gatherSystemInfoUseCase()
        }
    }

    /** Confirms with the user before copying unmasked sensitive fields to the clipboard. */
    fun confirmAndCopyFullReport(context: Context, fullText: String) {
        val hostActivity = context.findActivity()
        if (hostActivity != null && (hostActivity.isFinishing || hostActivity.isDestroyed)) {
            Timber.d("DEVINF-0083: confirmAndCopyFullReport skipped for finishing/destroyed host")
            return
        }
        val owner = context.findLifecycleOwner()
        if (owner?.lifecycle?.currentState == Lifecycle.State.DESTROYED) {
            Timber.d("DEVINF-0083: confirmAndCopyFullReport skipped for destroyed LifecycleOwner")
            return
        }

        Timber.d("DEVINF-0083: confirmAndCopyFullReport showing confirmation dialog")
        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(R.string.system_info_reveal_confirm_title)
            .setMessage(R.string.system_info_reveal_confirm_message)
            .setPositiveButton(R.string.system_info_copy_full_report) { _, _ ->
                context.copyTextToClipboard("System info", fullText)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()

        if (owner == null) {
            Timber.w("confirmAndCopyFullReport: no LifecycleOwner behind ${context.javaClass.simpleName}, dialog stays unbound")
            return
        }
        owner.lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onDestroy(owner: LifecycleOwner) {
                    if (dialog.isShowing) dialog.dismiss()
                    owner.lifecycle.removeObserver(this)
                }
            }
        )
    }

    private fun Context.findActivity(): Activity? {
        var current: Context? = this
        while (current != null) {
            if (current is Activity) return current
            current = (current as? ContextWrapper)?.baseContext
        }
        return null
    }

    private fun Context.findLifecycleOwner(): LifecycleOwner? {
        var current: Context? = this
        while (current != null) {
            if (current is LifecycleOwner) return current
            current = (current as? ContextWrapper)?.baseContext
        }
        return null
    }
}
