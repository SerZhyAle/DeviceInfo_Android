package com.sza.deviceinfo.ui.watchreports

import android.content.Context
import com.sza.deviceinfo.core.logging.LoggingHelper
import java.io.File

/** The watch reports kept in the phone's log directory, newest first (DEVINF-0109). */
object WatchReportFiles {

    fun list(context: Context): List<File> =
        LoggingHelper.getLogsDirectory(context).listFiles { file ->
            file.isFile &&
                file.name.startsWith(LoggingHelper.WATCH_SYSTEM_INFO_PREFIX) &&
                file.name.endsWith(LoggingHelper.WATCH_SYSTEM_INFO_SUFFIX)
        }.orEmpty().sortedByDescending { it.name }

    /** Accepts only a name that is a watch report in the logs directory, never a path. */
    fun resolve(context: Context, name: String?): File? =
        name?.takeIf { it == File(it).name }?.let { n -> list(context).firstOrNull { it.name == n } }
}
