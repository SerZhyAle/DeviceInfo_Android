package com.sza.deviceinfo.wear.ui.apps.systeminfo

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sza.deviceinfo.wear.R
import com.sza.deviceinfo.wear.data.wear.WearLogReportRefusalReasons
import com.sza.deviceinfo.wear.domain.repository.WearSystemInfoReportOutcome
import com.sza.deviceinfo.wear.domain.usecase.GatherWearSystemInfoUseCase
import com.sza.deviceinfo.wear.domain.systeminfo.WearSystemInfoOrder
import com.sza.deviceinfo.wear.domain.usecase.SendWearSystemInfoReportUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

/**
 * Reads the watch's system information when the screen opens, and again whenever the user asks.
 */
@HiltViewModel
class SystemInfoViewModel @Inject constructor(
    private val gatherWearSystemInfo: GatherWearSystemInfoUseCase,
    private val sendWearSystemInfoReport: SendWearSystemInfoReportUseCase
) : ViewModel() {

    private val state = MutableStateFlow(SystemInfoUiState())
    val uiState: StateFlow<SystemInfoUiState> = state.asStateFlow()

    init {
        read()
    }

    private var liveJob: Job? = null
    private var foreground = false

    /** DEVINF-0108: the Live updates switch. Ticks run only while the screen is visible and interactive. */
    fun setLive(enabled: Boolean) {
        state.update { current -> current.copy(live = enabled) }
        syncLive()
    }

    /** Called by the screen on resume, pause and screen off/on: no tick runs in ambient or with the screen off. */
    fun setForeground(visible: Boolean) {
        foreground = visible
        syncLive()
    }

    private fun syncLive() {
        liveJob?.cancel()
        liveJob = null
        if (!state.value.live || !foreground) return
        liveJob = viewModelScope.launch {
            while (true) {
                delay(LIVE_INTERVAL_MS)
                val sections = gatherWearSystemInfo.refresh(LIVE_ORDERS)
                state.update { shown -> shown.copy(sections = sections) }
            }
        }
    }

    /** Ignored while a read is already in flight - the report cannot be more current than the read. */
    fun refresh() {
        if (state.value.refreshing) {
            return
        }
        state.update { current -> current.copy(refreshing = true) }
        read()
    }

    private companion object {
        /** The default live interval, counted from the end of one read to the start of the next. */
        const val LIVE_INTERVAL_MS = 2_000L

        /** Health, environment and memory: the readings that change while the watch is looked at. */
        val LIVE_ORDERS = setOf(
            WearSystemInfoOrder.HEALTH,
            WearSystemInfoOrder.MEMORY,
            WearSystemInfoOrder.ENVIRONMENT,
        )
    }

    /**
     * Sends the report currently on screen to the paired phone.
     *
     * Ignored while a send is in flight: a second tap would open a second round trip.
     */
    fun sendToPhone() {
        val current = state.value
        if (current.sending || current.sections.isEmpty()) {
            return
        }
        state.update { shown -> shown.copy(sending = true, sendOutcomeRes = null) }
        viewModelScope.launch {
            val outcome = sendWearSystemInfoReport(current.sections)
            Timber.i("System info report: %s", outcome::class.java.simpleName)
            state.update { shown -> shown.withSendOutcome(wording(outcome)) }
        }
    }

    /**
     * The refusal reason is matched as a literal because the phone writes it from its own copy of the
     * constant - the two modules share no code, so the string itself is the contract.
     */
    private fun wording(outcome: WearSystemInfoReportOutcome): Int = when (outcome) {
        is WearSystemInfoReportOutcome.Delivered -> R.string.system_info_send_sent
        is WearSystemInfoReportOutcome.NoConnectedPhone -> R.string.system_info_send_no_phone
        is WearSystemInfoReportOutcome.PhoneDidNotAnswer -> R.string.system_info_send_no_answer
        is WearSystemInfoReportOutcome.PhoneRefused ->
            if (outcome.reason == WearLogReportRefusalReasons.NOTIFICATIONS_DISABLED) {
                R.string.system_info_send_notifications_off
            } else {
                R.string.system_info_send_refused
            }
    }

    private fun read() {
        viewModelScope.launch {
            val sections = gatherWearSystemInfo()
            state.update { shown ->
                shown.copy(loading = false, refreshing = false, sections = sections)
            }
        }
    }
}

/**
 * Records a completed send outcome and bumps [SystemInfoUiState.sendOutcomeSeq] so the screen
 * auto-scrolls the outcome item into view even when the same outcome text repeats (DEVINF-0206).
 */
internal fun SystemInfoUiState.withSendOutcome(@StringRes outcomeRes: Int): SystemInfoUiState =
    copy(sending = false, sendOutcomeRes = outcomeRes, sendOutcomeSeq = sendOutcomeSeq + 1L)
