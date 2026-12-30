package com.sza.deviceinfo.ui.systeminfo.model

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes

/**
 * Items displayed in the System Information list.
 */
sealed interface SystemInfoListItem {
    /**
     * [stateKey] identifies the group independently of the localized [title]; [iconRes] is null for a
     * group without a known icon. [summaryRes] is an optional short read-only subtitle shown only while
     * the group is collapsed (COLLAPSIBLE-GROUP 1.4 section 9 item E). [isFiltered] marks headers whose
     * visible row [count] is a strict subset narrowed by an active search (DEVINF-0235).
     */
    data class SectionHeader(
        val title: String,
        val stateKey: String,
        val count: Int,
        val isExpanded: Boolean,
        @DrawableRes val iconRes: Int?,
        @StringRes val summaryRes: Int? = null,
        val isFiltered: Boolean = false,
    ) : SystemInfoListItem

    /** [isShaded] marks every second row of a group so adjacent rows do not read as one block. */
    data class Field(
        val sectionKey: String,
        val label: String,
        val value: String,
        val isShaded: Boolean,
    ) : SystemInfoListItem

    data class EmptyState(
        val message: String,
    ) : SystemInfoListItem
}
