package com.sza.deviceinfo.ui.systeminfo.helpers

import com.sza.deviceinfo.core.systeminfo.SystemInfoReport
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SystemInfoReportSessionTest {

    private var reads = 0

    private fun report() = SystemInfoReport(
        sections = emptyList(),
        maskedText = "read ${++reads}",
        fullText = "",
        hasSensitive = false,
    )

    @Test
    fun aRunningReadIsJoinedAndAFinishedOneIsKept() = runTest {
        val session = SystemInfoReportSession({ report() }, { report() }, StandardTestDispatcher(testScheduler))

        val first = async { session.load("en") }
        val second = async { session.load("en") }

        assertEquals(first.await(), second.await())
        assertEquals("read 1", session.load("en").maskedText)
        assertEquals(1, reads)
    }

    @Test
    fun anotherLanguageReadsAgainAndARefreshReplacesTheReport() = runTest {
        val session = SystemInfoReportSession({ report() }, { report() }, StandardTestDispatcher(testScheduler))
        session.load("en")

        assertNull(session.retained("ru"))
        assertEquals("read 2", session.load("ru").maskedText)
        session.refresh(emptySet())

        assertEquals("read 3", session.retained("ru")?.maskedText)
    }
}
