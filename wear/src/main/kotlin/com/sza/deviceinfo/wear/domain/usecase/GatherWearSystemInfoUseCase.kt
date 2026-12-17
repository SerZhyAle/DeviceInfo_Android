package com.sza.deviceinfo.wear.domain.usecase

import com.sza.deviceinfo.wear.domain.model.WearSystemInfoSection
import com.sza.deviceinfo.wear.domain.systeminfo.WearSystemInfoContributor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import javax.inject.Inject

/**
 * Per-contributor collection budget (SYSTEM-INFO-REPORT 0.1 rule 2.1.3): matches the 3 s Data
 * Layer budget so a hung contributor drops only its own sections rather than holding the screen.
 */
internal const val DEFAULT_WEAR_CONTRIBUTOR_TIMEOUT_MS = 3_000L

/**
 * Assembles what the watch can say about itself by asking each contributor for its own sections.
 *
 * Runs off the main thread because the watch is stricter than the phone about battery and about a frame
 * it cannot draw. The contributors arrive as a multibound `Set`, which has no iteration order, so the
 * report is sorted by [WearSystemInfoContributor.order] - the order is observable behaviour and a test
 * asserts it.
 */
class GatherWearSystemInfoUseCase internal constructor(
    private val contributors: Set<WearSystemInfoContributor>,
    private val contributorTimeoutMs: Long
) {

    @Inject constructor(
        contributors: Set<@JvmSuppressWildcards WearSystemInfoContributor>
    ) : this(
        contributors = contributors,
        contributorTimeoutMs = DEFAULT_WEAR_CONTRIBUTOR_TIMEOUT_MS
    )

    /** What each contributor said the last time it was asked, so a partial read can keep the rest. */
    private val lastSections = HashMap<WearSystemInfoContributor, List<WearSystemInfoSection>>()

    suspend operator fun invoke(): List<WearSystemInfoSection> = gather(refreshOrders = null)

    /**
     * DEVINF-0108: asks only the contributors whose [WearSystemInfoContributor.order] is in [orders] again and
     * keeps what the others said last time; a contributor never asked before is asked now.
     */
    suspend fun refresh(orders: Set<Int>): List<WearSystemInfoSection> = gather(refreshOrders = orders)

    private suspend fun gather(refreshOrders: Set<Int>?): List<WearSystemInfoSection> =
        withContext(Dispatchers.IO) {
            contributors
                .sortedBy { contributor -> contributor.order }
                .flatMap { contributor ->
                    val kept = synchronized(lastSections) { lastSections[contributor] }
                    if (refreshOrders != null && kept != null && contributor.order !in refreshOrders) {
                        kept
                    } else {
                        sectionsOf(contributor).also { fresh ->
                            synchronized(lastSections) { lastSections[contributor] = fresh }
                        }
                    }
                }
                .filter { section -> section.fields.isNotEmpty() || section.emptyReasonRes != null }
        }

    /**
     * A contributor is expected to swallow its own failures, but the report is opened when something
     * already looks wrong - so one that throws or hangs anyway costs its own sections and not the
     * whole screen.
     */
    private suspend fun sectionsOf(contributor: WearSystemInfoContributor): List<WearSystemInfoSection> =
        try {
            val sections = withTimeoutOrNull(contributorTimeoutMs) { contributor.sections() }
            if (sections == null) {
                Timber.w(
                    "System info: %s timed out after %d ms",
                    contributor::class.java.simpleName,
                    contributorTimeoutMs
                )
            }
            sections.orEmpty()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Timber.w(error, "System info: %s failed", contributor::class.java.simpleName)
            emptyList()
        }
}
