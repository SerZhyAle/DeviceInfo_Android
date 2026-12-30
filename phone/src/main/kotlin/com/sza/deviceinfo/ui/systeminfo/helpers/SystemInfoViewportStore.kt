package com.sza.deviceinfo.ui.systeminfo.helpers

import android.content.Context
import com.sza.deviceinfo.di.IoDispatcher
import com.sza.deviceinfo.ui.systeminfo.model.SystemInfoListItem
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/** Where the report was scrolled to: the stable id of the first visible item and its offset from the list's top. */
data class SystemInfoViewportAnchor(val key: String, val offsetPx: Int)

/**
 * The stable identity of a list item for viewport memory (COLLAPSIBLE-GROUP 1.2 section 4 rule 7): a header by its
 * group key and a field by its group key and label, never by position or by the localized group title. The empty
 * state has none, so it is never an anchor.
 */
fun SystemInfoListItem.anchorKey(): String? = when (this) {
    is SystemInfoListItem.SectionHeader -> "h:$stateKey"
    is SystemInfoListItem.Field -> "f:$sectionKey/$label"
    is SystemInfoListItem.EmptyState -> null
}

/**
 * Index of the item that answers to [anchorKey]. A field that is no longer listed falls back to its group's header,
 * and an id that is gone altogether returns -1, so a retired group or a changed translation restores nothing
 * instead of an unrelated place.
 */
fun List<SystemInfoListItem>.indexOfAnchor(anchorKey: String): Int {
    val exact = indexOfFirst { it.anchorKey() == anchorKey }
    if (exact >= 0 || !anchorKey.startsWith("f:")) return exact
    // A group key may itself contain a slash, so the owning header is found by prefix rather than by splitting.
    return indexOfFirst { it is SystemInfoListItem.SectionHeader && anchorKey.startsWith("f:${it.stateKey}/") }
}

/**
 * Remembers the report's viewport as an anchor plus an offset across launches. Restoring it is not an edit and
 * writes nothing.
 *
 * DEVINF-0236 deliberate difference from upstream: scoped as [Singleton] so one IO scope and write order are shared
 * across Activity recreations, keeps [latestAnchor] in memory for immediate recreations, and commits writes on
 * [ioDispatcher] instead of deferring `apply()` via `QueuedWork` so a force-stop shortly after scrolling keeps the
 * latest anchor on disk.
 */
@Singleton
class SystemInfoViewportStore @Inject constructor(
    @ApplicationContext private val appContext: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {

    // Opened on first IO use, so construction on the main thread never touches disk.
    private val preferences by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        appContext.getSharedPreferences("system_info_viewport", Context.MODE_PRIVATE)
    }
    private val ioScope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val writeLock = Any()
    private val latestSequence = AtomicLong(0L)
    @Volatile private var latestAnchor: SystemInfoViewportAnchor? = null

    suspend fun load(): SystemInfoViewportAnchor? = withContext(ioDispatcher) {
        latestAnchor?.let { return@withContext it }
        val key = preferences.getString(KEY_ANCHOR, null) ?: return@withContext null
        SystemInfoViewportAnchor(key, preferences.getInt(KEY_OFFSET, 0))
    }

    fun save(anchor: SystemInfoViewportAnchor) {
        latestAnchor = anchor
        val sequence = latestSequence.incrementAndGet()
        ioScope.launch {
            synchronized(writeLock) {
                if (sequence == latestSequence.get()) {
                    val committed = preferences.edit()
                        .putString(KEY_ANCHOR, anchor.key)
                        .putInt(KEY_OFFSET, anchor.offsetPx)
                        .commit()
                    if (!committed) {
                        Timber.w("SystemInfoViewportStore: failed to persist viewport anchor")
                    }
                }
            }
        }
    }

    private companion object {
        const val KEY_ANCHOR = "anchor"
        const val KEY_OFFSET = "offset"
    }
}
