package com.sza.deviceinfo.wear.ui.apps.systeminfo

import com.sza.deviceinfo.wear.R
import com.sza.deviceinfo.wear.domain.model.WearSystemInfoSection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** DEVINF-0206: send-outcome visibility, leading-item index math, and monotonic auto-scroll gating. */
class WearSendOutcomeLayoutTest {

    @Test
    fun `send outcome is visible only after loading and sending finish with a message`() {
        assertFalse(hasVisibleSendOutcome(SystemInfoUiState(loading = true, sending = false, sendOutcomeRes = R.string.system_info_send_sent)))
        assertFalse(hasVisibleSendOutcome(SystemInfoUiState(loading = false, sending = true, sendOutcomeRes = R.string.system_info_send_sent)))
        assertFalse(hasVisibleSendOutcome(SystemInfoUiState(loading = false, sending = false, sendOutcomeRes = null)))
        assertTrue(hasVisibleSendOutcome(SystemInfoUiState(loading = false, sending = false, sendOutcomeRes = R.string.system_info_send_sent)))
    }

    @Test
    fun `leading item count matches presence of the standalone outcome item`() {
        assertEquals(2, SEND_OUTCOME_ITEM_INDEX)
        assertEquals(2, leadingItemCount(hasSendOutcome = false))
        assertEquals(3, leadingItemCount(hasSendOutcome = true))
    }

    @Test
    fun `auto scroll fires only for newly completed outcomes`() {
        assertFalse(shouldAutoScrollSendOutcome(hasSendOutcome = false, currentSeq = 0L, lastScrolledSeq = 0L))
        assertTrue(shouldAutoScrollSendOutcome(hasSendOutcome = true, currentSeq = 1L, lastScrolledSeq = 0L))
        assertFalse(shouldAutoScrollSendOutcome(hasSendOutcome = true, currentSeq = 1L, lastScrolledSeq = 1L))
        assertFalse(shouldAutoScrollSendOutcome(hasSendOutcome = false, currentSeq = 2L, lastScrolledSeq = 1L))
        assertTrue(shouldAutoScrollSendOutcome(hasSendOutcome = true, currentSeq = 2L, lastScrolledSeq = 1L))
    }

    @Test
    fun `withSendOutcome clears sending, stores outcome, increments seq, and preserves other state`() {
        val section = WearSystemInfoSection(
            titleRes = R.string.system_info_section_device,
            fields = emptyList(),
            emptyReasonRes = R.string.system_info_empty_unreadable
        )
        val initial = SystemInfoUiState(
            loading = false,
            refreshing = true,
            live = true,
            sending = true,
            sendOutcomeRes = null,
            sendOutcomeSeq = 0L,
            sections = listOf(section)
        )

        val first = initial.withSendOutcome(R.string.system_info_send_no_answer)
        assertFalse(first.loading)
        assertTrue(first.refreshing)
        assertTrue(first.live)
        assertFalse(first.sending)
        assertEquals(R.string.system_info_send_no_answer, first.sendOutcomeRes)
        assertEquals(1L, first.sendOutcomeSeq)
        assertEquals(listOf(section), first.sections)

        val repeated = first.copy(sending = true, sendOutcomeRes = null)
            .withSendOutcome(R.string.system_info_send_no_answer)
        assertFalse(repeated.sending)
        assertEquals(R.string.system_info_send_no_answer, repeated.sendOutcomeRes)
        assertEquals(2L, repeated.sendOutcomeSeq)

        val refused = repeated.withSendOutcome(R.string.system_info_send_notifications_off)
        assertEquals(R.string.system_info_send_notifications_off, refused.sendOutcomeRes)
        assertEquals(3L, refused.sendOutcomeSeq)
    }
}
