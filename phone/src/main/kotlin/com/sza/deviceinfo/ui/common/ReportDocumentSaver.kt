package com.sza.deviceinfo.ui.common

import android.content.ActivityNotFoundException
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.sza.deviceinfo.R
import com.sza.deviceinfo.core.util.rethrowIfCancellation
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.io.OutputStream

/** Pure save-routing and display-name helpers kept separate from Android framework calls for JVM unit tests. */
internal object ReportSaveStrategy {
    fun shouldUseDocumentPicker(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
        sdkInt < Build.VERSION_CODES.Q

    fun resolveDisplayName(queriedName: String?, fallbackName: String): String =
        queriedName?.takeIf { it.isNotBlank() } ?: fallbackName
}

internal fun writeUtf8Text(outputStream: OutputStream, text: String) {
    outputStream.use { it.write(text.toByteArray(Charsets.UTF_8)) }
}

/** Writes [text] into the shared Downloads collection on Android 10 (API 29) and newer without storage permission. */
@RequiresApi(Build.VERSION_CODES.Q)
internal fun writeReportToDownloads(resolver: ContentResolver, name: String, text: String) {
    val values = ContentValues().apply {
        put(MediaStore.Downloads.DISPLAY_NAME, name)
        put(MediaStore.Downloads.MIME_TYPE, "text/plain")
    }
    val uri = checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)) {
        "MediaStore refused the Downloads entry"
    }
    writeUtf8Text(
        checkNotNull(resolver.openOutputStream(uri)) { "No output stream for $uri" },
        text,
    )
}

/**
 * Saves a text report through the system document creator (`ACTION_CREATE_DOCUMENT`) below Android 10 (API 29) so
 * saving needs no `WRITE_EXTERNAL_STORAGE` permission (DEVINF-0150).
 *
 * One instance serves one screen host: [bind] must run during `onCreate` before the lifecycle reaches `STARTED`.
 * When [cacheFileName] is non-null, pending text is mirrored into `cacheDir` while the picker is open so rotation
 * or low-RAM recreation does not drop large exports; it is deleted on completion, cancel, launch failure, or the
 * next fresh [bind]. Callers whose source already lives on disk pass `cacheFileName = null` and a
 * [fallbackTextProvider].
 */
internal class ReportDocumentSaver(
    private val registryKey: String,
    private val cacheFileName: String? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val fallbackTextProvider: (() -> String?)? = null,
) {
    private var activity: AppCompatActivity? = null
    private var launcher: ActivityResultLauncher<String>? = null
    private var pendingName: String? = null
    private var pendingText: String? = null
    private var cleanupJob: Job? = null
    private var launchInFlight = false

    fun bind(host: AppCompatActivity) {
        activity = host
        val restored = host.savedStateRegistry.consumeRestoredStateForKey(registryKey)
        pendingName = restored?.getString(KEY_PENDING_NAME)
        if (pendingName == null && cacheFileName != null) {
            val staleFile = File(host.applicationContext.cacheDir, cacheFileName)
            cleanupJob = host.lifecycleScope.launch(ioDispatcher) {
                deleteQuietly(staleFile)
            }
        }

        host.savedStateRegistry.registerSavedStateProvider(registryKey) {
            Bundle().apply {
                pendingName?.let { putString(KEY_PENDING_NAME, it) }
            }
        }

        launcher = host.registerForActivityResult(ActivityResultContracts.CreateDocument(TEXT_MIME_TYPE)) { uri ->
            onDocumentSelected(host, uri)
        }

        host.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                host.savedStateRegistry.unregisterSavedStateProvider(registryKey)
                launcher = null
                if (activity === host) activity = null
            }
        })
    }

    fun launch(name: String, text: String) {
        val host = activity ?: return
        if (launchInFlight) return
        launchInFlight = true
        pendingName = name
        pendingText = text
        val appContext = host.applicationContext
        val cacheFile = cacheFile(appContext)
        host.lifecycleScope.launch {
            if (cacheFile != null) {
                cleanupJob?.join()
                withContext(ioDispatcher) {
                    runCatching {
                        cacheFile.parentFile?.mkdirs()
                        cacheFile.writeText(text, Charsets.UTF_8)
                    }.onFailure {
                        Timber.w(it, "ReportDocumentSaver: could not cache pending export")
                    }
                }
            }
            val activeLauncher = launcher
            if (activeLauncher == null || host.isFinishing || host.isDestroyed) {
                clearPending(appContext)
                return@launch
            }
            try {
                activeLauncher.launch(name)
            } catch (e: ActivityNotFoundException) {
                Timber.w(e, "ReportDocumentSaver: no document creator available")
                clearPending(appContext)
                showToast(host, host.getString(R.string.system_info_save_failed_file), Toast.LENGTH_LONG)
            }
        }
    }

    private fun onDocumentSelected(host: AppCompatActivity, uri: Uri?) {
        val appContext = host.applicationContext
        val fallbackName = pendingName ?: DEFAULT_FILE_NAME
        val inMemoryText = pendingText
        pendingName = null
        pendingText = null
        launchInFlight = false
        val cacheFile = cacheFile(appContext)
        if (uri == null) {
            if (cacheFile != null) {
                cleanupJob = host.lifecycleScope.launch(ioDispatcher) {
                    deleteQuietly(cacheFile)
                }
            }
            return
        }
        host.lifecycleScope.launch {
            try {
                val savedName = withContext(ioDispatcher) {
                    try {
                        val text = inMemoryText
                            ?: cacheFile?.takeIf { it.isFile }?.runCatching { readText(Charsets.UTF_8) }?.getOrNull()
                            ?: fallbackTextProvider?.invoke()
                            ?: error("Pending report text is unavailable")
                        val resolver = appContext.contentResolver
                        val stream = checkNotNull(resolver.openOutputStream(uri)) { "No output stream for $uri" }
                        writeUtf8Text(stream, text)
                        queryDisplayName(resolver, uri, fallbackName)
                    } finally {
                        deleteQuietly(cacheFile)
                    }
                }
                showToast(host, host.getString(R.string.system_info_toast_saved, savedName), Toast.LENGTH_SHORT)
            } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
                e.rethrowIfCancellation()
                Timber.w(e, "ReportDocumentSaver: saving report document failed")
                showToast(host, host.getString(R.string.system_info_save_failed_file), Toast.LENGTH_LONG)
            }
        }
    }

    private fun clearPending(appContext: Context) {
        pendingName = null
        pendingText = null
        launchInFlight = false
        val cacheFile = cacheFile(appContext) ?: return
        val host = activity
        if (host != null && !host.isDestroyed) {
            cleanupJob = host.lifecycleScope.launch(ioDispatcher) {
                deleteQuietly(cacheFile)
            }
        }
    }

    private fun cacheFile(appContext: Context): File? =
        cacheFileName?.let { File(appContext.cacheDir, it) }

    private fun queryDisplayName(resolver: ContentResolver, uri: Uri, fallbackName: String): String {
        val queried = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
        return ReportSaveStrategy.resolveDisplayName(queried, fallbackName)
    }

    private fun deleteQuietly(file: File?) {
        if (file == null) return
        runCatching {
            if (file.exists()) file.delete()
        }
    }

    private fun showToast(host: AppCompatActivity, message: String, duration: Int) {
        if (host.isFinishing || host.isDestroyed) return
        Toast.makeText(host, message, duration).show()
    }

    private companion object {
        const val TEXT_MIME_TYPE = "text/plain"
        const val KEY_PENDING_NAME = "pending_name"
        const val DEFAULT_FILE_NAME = "device_info.txt"
    }
}
