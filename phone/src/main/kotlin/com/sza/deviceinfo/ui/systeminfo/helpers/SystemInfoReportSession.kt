package com.sza.deviceinfo.ui.systeminfo.helpers

import com.sza.deviceinfo.core.systeminfo.SystemInfoGroup
import com.sza.deviceinfo.core.systeminfo.SystemInfoReport
import com.sza.deviceinfo.di.IoDispatcher
import com.sza.deviceinfo.domain.usecase.GatherSystemInfoUseCase
import dagger.hilt.android.ActivityRetainedLifecycle
import dagger.hilt.android.scopes.ActivityRetainedScoped
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runInterruptible
import javax.inject.Inject

/**
 * DEVINF-0171, a deliberate difference from upstream: the screen's report outlives an Activity recreation (density,
 * rotation, theme), so the list comes back without reading everything, benchmarks included, a second time. A read
 * still running at the recreation is joined, not started again. It ends with the screen itself.
 *
 * Section and field labels are part of a report, so a report is kept only for the languages it was read in.
 * [load] and [retained] are called from the main thread.
 */
@ActivityRetainedScoped
class SystemInfoReportSession internal constructor(
    private val read: () -> SystemInfoReport,
    private val reread: (Set<SystemInfoGroup>) -> SystemInfoReport,
    dispatcher: CoroutineDispatcher,
) {

    @Inject constructor(
        useCase: GatherSystemInfoUseCase,
        @IoDispatcher dispatcher: CoroutineDispatcher,
        lifecycle: ActivityRetainedLifecycle,
    ) : this(useCase::invoke, useCase::refresh, dispatcher) {
        lifecycle.addOnClearedListener { scope.cancel() }
    }

    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private var pending: Deferred<SystemInfoReport>? = null
    private var loadedLanguages: String? = null

    @Volatile private var latest: SystemInfoReport? = null

    /** The last report read in [languages], or null when there is none yet. */
    fun retained(languages: String): SystemInfoReport? = latest?.takeIf { loadedLanguages == languages }

    /** Returns the report for [languages], starting the full read only when none is held or running. */
    suspend fun load(languages: String): SystemInfoReport {
        retained(languages)?.let { return it }
        val running = pending?.takeIf { loadedLanguages == languages && !it.isCancelled }
        val request = running ?: run {
            latest = null
            loadedLanguages = languages
            scope.async { runInterruptible { read() }.also { latest = it } }.also { pending = it }
        }
        return request.await()
    }

    /** Re-reads [groups] only; the result is kept even when the caller is gone before it arrives. */
    suspend fun refresh(groups: Set<SystemInfoGroup>): SystemInfoReport =
        scope.async { runInterruptible { reread(groups) }.also { latest = it } }.await()
}
