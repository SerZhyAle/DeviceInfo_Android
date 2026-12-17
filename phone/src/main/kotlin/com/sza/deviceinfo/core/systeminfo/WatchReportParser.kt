package com.sza.deviceinfo.core.systeminfo

/** One stored watch report split for display; [sections] is empty when the body is not in the known layout. */
data class WatchReport(
    val device: String?,
    val watchApp: String?,
    val captured: String?,
    val body: String,
    val sections: List<WatchReportSection>
)

data class WatchReportSection(val title: String, val lines: List<String>)

/**
 * Reads the text [com.sza.deviceinfo.service.WearSystemInfoReportReceiver] stores: a header of `device:`,
 * `watch app:` and `captured:` lines, a blank line, then sections made of a title line and field lines, separated by
 * blank lines (DEVINF-0109). Anything else - an older watch, another layout - yields no sections and the caller shows
 * [WatchReport.body] as plain text.
 */
object WatchReportParser {

    private val blockSeparator = Regex("\n\\s*\n")

    fun parse(text: String): WatchReport {
        val lines = text.replace("\r\n", "\n").split('\n')
        var device: String? = null
        var app: String? = null
        var captured: String? = null
        var index = 0
        while (index < lines.size && lines[index].isNotBlank()) {
            val line = lines[index]
            when {
                line.startsWith("device: ") -> device = line.removePrefix("device: ")
                line.startsWith("watch app: ") -> app = line.removePrefix("watch app: ")
                line.startsWith("captured: ") -> captured = line.removePrefix("captured: ")
                else -> return plain(text)
            }
            index++
        }
        if (device == null && app == null && captured == null) return plain(text)
        val body = lines.drop(index + 1).joinToString("\n").trim('\n')
        val blocks = body.split(blockSeparator)
            .map { block -> block.lines().filter { it.isNotBlank() } }
            .filter { it.isNotEmpty() }
        // A block without field lines means the layout is not the known one: show everything as plain text.
        val sections = if (blocks.all { it.size >= 2 }) {
            blocks.map { WatchReportSection(it.first().trim(), it.drop(1)) }
        } else {
            emptyList()
        }
        return WatchReport(device, app, captured, body, sections)
    }

    private fun plain(text: String) = WatchReport(null, null, null, text.trim('\n'), emptyList())
}
