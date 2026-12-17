package com.sza.deviceinfo.wear.ui.apps.systeminfo

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.ScalingLazyListState
import androidx.wear.compose.foundation.lazy.itemsIndexed
import androidx.wear.compose.material.CircularProgressIndicator
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Text
import com.sza.deviceinfo.wear.BuildConfig
import com.sza.deviceinfo.wear.R
import com.sza.deviceinfo.wear.domain.model.WearColorScheme
import com.sza.deviceinfo.wear.domain.model.WearSystemInfoField
import com.sza.deviceinfo.wear.domain.model.WearSystemInfoSection
import com.sza.deviceinfo.wear.domain.model.WearSystemInfoValue
import com.sza.deviceinfo.wear.ui.common.LocalWearInterfaceScale
import com.sza.deviceinfo.wear.ui.common.LocalWearSectionExpansion
import com.sza.deviceinfo.wear.ui.common.LocalWearTileEven
import com.sza.deviceinfo.wear.ui.common.WearActionButton
import com.sza.deviceinfo.wear.ui.common.WearInformationRow
import com.sza.deviceinfo.wear.ui.common.WearInformationRowGestures
import com.sza.deviceinfo.wear.ui.common.WearListColumn
import com.sza.deviceinfo.wear.ui.common.WearReportDivider
import com.sza.deviceinfo.wear.ui.common.WearScreenScaffold
import com.sza.deviceinfo.wear.ui.common.WearInterfaceScaleStore
import com.sza.deviceinfo.wear.ui.common.WearSectionExpansionStore
import com.sza.deviceinfo.wear.ui.common.WearSettingsItem
import com.sza.deviceinfo.wear.ui.common.WearSettingsRow
import com.sza.deviceinfo.wear.ui.common.WearViewportAnchor
import com.sza.deviceinfo.wear.ui.common.WearViewportStore
import com.sza.deviceinfo.wear.ui.common.findAnchorRow
import com.sza.deviceinfo.wear.ui.common.packSettingsRows
import com.sza.deviceinfo.wear.ui.common.rememberWearListState
import com.sza.deviceinfo.wear.ui.common.rowAnchorKeys
import com.sza.deviceinfo.wear.ui.theme.LocalWearColorScheme
import com.sza.deviceinfo.wear.ui.theme.WearColorSchemeStore
import com.sza.deviceinfo.wear.util.dottedBuildNumber
import kotlinx.coroutines.flow.filter
import timber.log.Timber

private const val SYSTEM_INFO_SCREEN_KEY = "apps/systeminfo"
private const val SYSTEM_INFO_FIELDS_KEY = "apps/systeminfo/fields"

/** List items before the report rows: the title, then the loading indicator or the two actions. */
private const val LEADING_ITEMS = 2

private const val TWO_COLUMN_MIN_SCREEN_WIDTH_DP = 225

private val TITLE_BOTTOM_PADDING = 8.dp

/** Inset on each side of the main title, so its wrapped lines stay inside the round screen (S0043). */
private val TITLE_HORIZONTAL_INSET = 12.dp
private val HEADER_MARKER_SIZE = 16.dp
private val HEADER_MARKER_GAP = 8.dp
private val ROW_VERTICAL_PADDING = 4.dp

// The marker's corners as fractions of its square: a triangle half as deep as it is wide, centred in the box.
private const val MARKER_NEAR = 0.25f
private const val MARKER_MID = 0.5f
private const val MARKER_FAR = 0.75f
private val CHIP_GAP = 8.dp
private val CHIP_CORNER = 4.dp
private val CHIP_HORIZONTAL_PADDING = 8.dp
private val CHIP_VERTICAL_PADDING = 6.dp
private val SECTION_GLYPH_SIZE = 16.dp
private val SECTION_GLYPH_GAP = 6.dp

/**
 * What the watch can say about itself, in the same shape the phone's report uses: a section title, then
 * name-value pairs.
 */
@Composable
fun SystemInfoScreen(
    viewModel: SystemInfoViewModel = hiltViewModel(),
    listState: ScalingLazyListState = rememberWearListState(
        positionKey = SYSTEM_INFO_SCREEN_KEY,
        restored = rememberHasSavedViewport(SYSTEM_INFO_SCREEN_KEY)
    )
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // DEVINF-0108: live ticks run only while this screen is resumed.
    LifecycleResumeEffect(viewModel) {
        viewModel.setForeground(true)
        onPauseOrDispose { viewModel.setForeground(false) }
    }
    val context = LocalContext.current.applicationContext
    val expansion = LocalWearSectionExpansion.current ?: remember(context) { WearSectionExpansionStore(context) }
    val interfaceScale = LocalWearInterfaceScale.current
    val colorScheme = LocalWearColorScheme.current
    val configuration = LocalConfiguration.current
    val columns = if (configuration.screenWidthDp >= TWO_COLUMN_MIN_SCREEN_WIDTH_DP) 2 else 1
    val entryName: (Int) -> String = remember(context) { { id -> context.resources.getResourceEntryName(id) } }
    var activatedKey by remember { mutableStateOf<String?>(null) }
    val rows = packSettingsRows(
        reportItems(uiState.sections, expansion, entryName) { key -> activatedKey = key },
        columns
    )
    val rowKeys = rows.map(::rowAnchorKeys)
    val viewportStore = remember(context) { WearViewportStore(context) }
    var viewportRestored by remember { mutableStateOf(false) }

    // The activated header stays the anchor (COLLAPSIBLE-GROUP 1.2 section 4 rule 2): after its group opens or
    // closes, the row that now holds it is brought to the middle of the list so it cannot drift out of view.
    LaunchedEffect(activatedKey, rowKeys) {
        val key = activatedKey ?: return@LaunchedEffect
        val index = findAnchorRow(rowKeys, key)
        if (index >= 0) {
            listState.scrollToItem(index + LEADING_ITEMS)
        }
        activatedKey = null
    }

    // Rule 7: the viewport comes back as an anchor plus an offset once the report is on screen, and a missing
    // anchor restores nothing. Restoring is not an edit and writes nothing.
    LaunchedEffect(rowKeys, uiState.loading) {
        if (viewportRestored || uiState.loading || rowKeys.isEmpty()) return@LaunchedEffect
        viewportRestored = true
        val anchor = viewportStore.load(SYSTEM_INFO_SCREEN_KEY) ?: return@LaunchedEffect
        val index = findAnchorRow(rowKeys, anchor.key)
        if (index >= 0) {
            listState.scrollToItem(index + LEADING_ITEMS, anchor.offset)
        }
    }

    // The anchor is the row at the center of the list once scrolling settles.
    LaunchedEffect(listState, rowKeys) {
        snapshotFlow { listState.isScrollInProgress }
            .filter { settled -> !settled }
            .collect {
                val key = rowKeys.getOrNull(listState.centerItemIndex - LEADING_ITEMS)?.firstOrNull()
                if (key != null) {
                    viewportStore.save(SYSTEM_INFO_SCREEN_KEY, WearViewportAnchor(key, listState.centerItemScrollOffset))
                }
            }
    }

    LaunchedEffect(uiState.sections) {
        val formattedCount = uiState.sections.sumOf { section -> section.fields.count { it.value is WearSystemInfoValue.Formatted } }
    }

    WearScreenScaffold(
        contentPadding = PaddingValues(0.dp),
        scrollState = listState,
        positionIndicator = { PositionIndicator(listState) }
    ) {
        WearListColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            item {
                Text(
                    text = stringResource(R.string.system_info_title),
                    style = MaterialTheme.typography.title2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = TITLE_HORIZONTAL_INSET)
                        .padding(bottom = TITLE_BOTTOM_PADDING),
                    textAlign = TextAlign.Center,
                    onTextLayout = { layout ->
                    }
                )
            }
            if (uiState.loading) {
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.dp
                        )
                        Text(
                            text = stringResource(R.string.system_info_loading),
                            style = MaterialTheme.typography.caption1,
                            modifier = Modifier.padding(top = ROW_VERTICAL_PADDING),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                item {
                    ActionButtons(
                        refreshEnabled = !uiState.refreshing,
                        onRefresh = viewModel::refresh,
                        live = uiState.live,
                        onToggleLive = { viewModel.setLive(!uiState.live) },
                        sendEnabled = !uiState.sending && uiState.sections.isNotEmpty(),
                        sending = uiState.sending,
                        outcomeRes = uiState.sendOutcomeRes,
                        onSend = viewModel::sendToPhone
                    )
                }
            }
            itemsIndexed(rows) { rowIndex, row ->
                WearSettingsRow(row = row, rowIndex = rowIndex)
            }
            if (interfaceScale != null) {
                item {
                    InterfaceScaleEntry(interfaceScale)
                }
            }
            if (colorScheme != null) {
                item {
                    ColorSchemeEntry(colorScheme)
                }
            }
            item {
                DisplayCheckEntry()
            }
            item {
                WearHelpEntry()
            }
            item {
                WearAboutEntry()
            }
        }
    }
}

/**
 * DEVINF-0080 deliberate difference from upstream: saved viewport restoration in WearViewportStore takes precedence
 * over WEAR_LIST_ANCHOR, replacing FMS_A's in-memory LocalWearListPositions lookup.
 */
@Composable
private fun rememberHasSavedViewport(screenKey: String): Boolean {
    val context = LocalContext.current.applicationContext
    return remember(context, screenKey) { WearViewportStore(context).hasSaved(screenKey) }
}

/**
 * The interface size entry (S0023, exception E1): a button at the end of the report that moves the whole app to the
 * next step of the one interface scale, 100, 115, 130, 150 percent and back to 100 (UI-SIZING 1.2 section 2). The label
 * carries the current step, so the state is in the visible and the spoken name. It sits after the report rows, like the
 * Help row, so their viewport keys keep their positions.
 */
@Composable
private fun InterfaceScaleEntry(store: WearInterfaceScaleStore) {
    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        WearActionButton(
            label = stringResource(R.string.system_info_interface_scale, store.percent),
            icon = null,
            enabled = true,
            onClick = store::cycle
        )
    }
}

/**
 * The watch colour-theme selector (DEVINF-0082): a cycling button beside [InterfaceScaleEntry] at
 * the end of the list so report `WearViewportStore` keys keep their positions, stepping through
 * the DEVINF-0058 indigo default and the eight FMS_A light and dark palettes with immediate recomposition
 * and accessible state announcement.
 *
 * DEVINF-0082 deliberate difference from upstream: exposes the theme switcher inline on
 * `SystemInfoScreen` using `WearActionButton` because DeviceInfo Wear has a single screen and no
 * separate settings screen or modal picker dialog.
 */
@Composable
private fun ColorSchemeEntry(store: WearColorSchemeStore) {
    val schemeName = stringResource(store.scheme.labelRes())
    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        WearActionButton(
            label = stringResource(R.string.system_info_color_theme, schemeName),
            icon = null,
            enabled = true,
            onClick = store::cycle,
            modifier = Modifier.semantics { stateDescription = schemeName }
        )
    }
}

@StringRes
private fun WearColorScheme.labelRes(): Int = when (this) {
    WearColorScheme.DEFAULT -> R.string.system_info_color_theme_default
    WearColorScheme.LIGHT -> R.string.system_info_color_theme_light
    WearColorScheme.DARK -> R.string.system_info_color_theme_dark
    WearColorScheme.DARK_GREEN -> R.string.system_info_color_theme_dark_green
    WearColorScheme.DARK_BLUE -> R.string.system_info_color_theme_dark_blue
    WearColorScheme.DARK_RED -> R.string.system_info_color_theme_dark_red
    WearColorScheme.LIGHT_GREEN -> R.string.system_info_color_theme_light_green
    WearColorScheme.LIGHT_BLUE -> R.string.system_info_color_theme_light_blue
    WearColorScheme.LIGHT_RED -> R.string.system_info_color_theme_light_red
}

/**
 * DEVINF-0112: the entry of the offline Display & Touch check, a button at the end of the list before Help so the
 * report rows keep their viewport positions. Opens the check activity; no permission is involved.
 */
@Composable
private fun DisplayCheckEntry() {
    val context = LocalContext.current
    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        WearActionButton(
            label = stringResource(R.string.display_check_title),
            icon = null,
            enabled = true,
            onClick = {
                context.startActivity(
                    android.content.Intent(
                        context,
                        com.sza.deviceinfo.wear.ui.displaycheck.WearDisplayCheckActivity::class.java,
                    ),
                )
            },
        )
    }
}

/**
 * The watch's own help entry: a row at the end of the list that opens a short text.
 *
 * S0024 deliberate difference from upstream: CONTEXT-HELP 0.4 item L (reading A) gives a Wear OS screen no button and
 * no key, and a watch app with no companion carries its own entry from a row at the end of its list. The app declares
 * `com.google.android.wearable.standalone`, so the row stands even with no phone; the full help is the phone's
 * `watch-system-info` page, also published on the site. The row is drawn as the group headers are, a disclosure with
 * the same state description, and it sits after the report rows so their viewport keys keep their positions.
 */
@Composable
private fun WearHelpEntry() {
    var open by remember { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        SectionTitle(
            titleRes = R.string.system_info_help_title,
            hiddenCount = null,
            open = open,
            onToggle = {
                open = !open
            }
        )
        if (open) {
            Text(
                text = stringResource(R.string.system_info_help_text),
                style = MaterialTheme.typography.caption2,
                color = MaterialTheme.colors.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = ROW_VERTICAL_PADDING),
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * The watch app's About entry (`ABOUT-PAGE` 1.1 rules 1 to 7, DEVINF-0076 / DEVINF-0077): a button at the end of the
 * scrolling list that opens an inline About panel showing the concise watch app description, the running version and
 * build number from build metadata, the author block (`Serhii Zhyhunenko` in Latin and `https://sza.od.ua` as readable
 * text), the parent phone app mention with its store listing or product page address as readable text (rules 6 and 7),
 * and the product page, help and privacy policy addresses as readable text.
 *
 * DEVINF-0077 deliberate difference from upstream: upstream watch System Info has no About entry of its own.
 * Its build number is written with dots (DEVINF-0091).
 */
@Composable
private fun WearAboutEntry() {
    var open by remember { mutableStateOf(false) }
    val context = LocalContext.current.applicationContext
    val language = LocalConfiguration.current.locales[0]?.language
    val isPlayInstall = remember(context) { WearAboutLinks.isGooglePlayInstall(context) }
    val companionUrl = WearAboutLinks.companionUrl(isPlayInstall, language)
    val productSiteUrl = WearAboutLinks.productSiteUrl(language)
    val helpUrl = WearAboutLinks.helpUrl(language)
    val privacyUrl = WearAboutLinks.privacyUrl(language)
    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        WearActionButton(
            label = stringResource(R.string.system_info_about_title),
            icon = null,
            enabled = true,
            onClick = { open = !open }
        )
        if (open) {
            val lines = listOf(
                stringResource(R.string.system_info_about_description),
                stringResource(
                    R.string.system_info_about_version,
                    BuildConfig.VERSION_NAME,
                    dottedBuildNumber(BuildConfig.VERSION_CODE.toLong()),
                ),
                stringResource(R.string.system_info_about_author, stringResource(R.string.system_info_about_author_name)),
                stringResource(R.string.system_info_about_author_site),
                stringResource(R.string.system_info_about_phone_app, companionUrl),
                stringResource(R.string.system_info_about_product_page, productSiteUrl),
                stringResource(R.string.system_info_about_help, helpUrl),
                stringResource(R.string.system_info_about_privacy, privacyUrl),
            )
            lines.forEach { line ->
                Text(
                    text = line,
                    style = MaterialTheme.typography.caption2,
                    color = MaterialTheme.colors.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = ROW_VERTICAL_PADDING),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/**
 * The two screen actions in one content-sized flow (S0023, exception E2): they share a row when the screen is wide
 * enough for both captions and wrap to separate rows when it is not or when the text is enlarged.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActionButtons(
    refreshEnabled: Boolean,
    onRefresh: () -> Unit,
    live: Boolean,
    onToggleLive: () -> Unit,
    sendEnabled: Boolean,
    sending: Boolean,
    outcomeRes: Int?,
    onSend: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(CHIP_GAP, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(CHIP_GAP)
        ) {
            WearActionButton(
                label = stringResource(R.string.system_info_refresh),
                icon = Icons.Default.Refresh,
                enabled = refreshEnabled,
                onClick = onRefresh
            )
            WearActionButton(
                label = stringResource(if (live) R.string.system_info_live_updates_on else R.string.system_info_live_updates),
                icon = if (live) Icons.Default.Check else Icons.Default.PlayArrow,
                enabled = true,
                onClick = onToggleLive
            )
            WearActionButton(
                label = stringResource(
                    if (sending) R.string.system_info_send_sending else R.string.system_info_send_to_phone
                ),
                icon = Icons.AutoMirrored.Filled.Send,
                enabled = sendEnabled,
                onClick = onSend
            )
        }
        if (outcomeRes != null && !sending) {
            Text(
                text = stringResource(outcomeRes),
                style = MaterialTheme.typography.caption3,
                color = MaterialTheme.colors.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = ROW_VERTICAL_PADDING),
                textAlign = TextAlign.Center
            )
        }
    }
}

/** The stable identity of a group header: the group's resource entry name, never its position. */
private fun sectionKey(entryName: (Int) -> String, section: WearSystemInfoSection) =
    "section:${entryName(section.titleRes)}"

/**
 * The report as list items. Every item that is worth returning to carries its stable keys, and [onActivated]
 * receives the key of the header a user activated, so the screen can keep that header in view after the group
 * opens or closes and can remember the viewport as an anchor plus an offset.
 */
private fun reportItems(
    sections: List<WearSystemInfoSection>,
    expansion: WearSectionExpansionStore,
    entryName: (Int) -> String,
    onActivated: (String) -> Unit
): List<WearSettingsItem> = buildList {
    val collapsed = mutableListOf<WearSystemInfoSection>()

    fun toggle(section: WearSystemInfoSection) {
        expansion.toggle(SYSTEM_INFO_SCREEN_KEY, section.titleRes)
        onActivated(sectionKey(entryName, section))
    }

    fun divide() {
        if (isNotEmpty()) {
            add(WearSettingsItem(fullWidth = true) { WearReportDivider() })
        }
    }

    fun flushCollapsed() {
        if (collapsed.isEmpty()) {
            return
        }
        val cloud = collapsed.toList()
        collapsed.clear()
        divide()
        add(
            WearSettingsItem(fullWidth = true, keys = cloud.map { sectionKey(entryName, it) }) {
                SectionChipCloud(
                    sections = cloud,
                    onToggle = { titleRes -> cloud.firstOrNull { it.titleRes == titleRes }?.let { toggle(it) } }
                )
            }
        )
    }

    sections.forEach { section ->
        if (!expansion.isExpanded(SYSTEM_INFO_SCREEN_KEY, section.titleRes)) {
            collapsed += section
            return@forEach
        }
        flushCollapsed()
        divide()
        add(
            WearSettingsItem(fullWidth = true, keys = listOf(sectionKey(entryName, section))) {
                SectionTitle(
                    titleRes = section.titleRes,
                    hiddenCount = null,
                    open = true,
                    onToggle = { toggle(section) }
                )
            }
        )
        addAll(sectionBody(section, expansion, entryName))
    }
    flushCollapsed()
}

private fun sectionBody(
    section: WearSystemInfoSection,
    expansion: WearSectionExpansionStore,
    entryName: (Int) -> String
): List<WearSettingsItem> = buildList {
    val sectionEntry = entryName(section.titleRes)
    val emptyReasonRes = section.emptyReasonRes
    if (section.fields.isEmpty() && emptyReasonRes != null) {
        add(WearSettingsItem(fullWidth = true, keys = listOf("empty:$sectionEntry")) { SectionEmptyReason(emptyReasonRes) })
    }
    section.fields.forEach { field ->
        val fieldKeys = listOf("field:$sectionEntry/${entryName(field.labelRes)}")
        val enumerated = field.value as? WearSystemInfoValue.Enumerated
        if (enumerated == null) {
            add(
                WearSettingsItem(fullWidth = false, keys = fieldKeys) { narrow ->
                    SystemInfoRow(field = field, narrow = narrow)
                }
            )
        } else {
            add(
                WearSettingsItem(fullWidth = true, keys = fieldKeys) { narrow ->
                    EnumeratedRow(
                        field = field,
                        entries = enumerated.entries,
                        open = expansion.isExpanded(SYSTEM_INFO_FIELDS_KEY, field.labelRes),
                        onToggle = { expansion.toggle(SYSTEM_INFO_FIELDS_KEY, field.labelRes) },
                        narrow = narrow
                    )
                }
            )
        }
    }
}

@Composable
private fun EnumeratedRow(
    field: WearSystemInfoField,
    entries: List<String>,
    open: Boolean,
    onToggle: () -> Unit,
    narrow: Boolean = false
) {
    val hint = stringResource(
        if (open) R.string.system_info_collapse_hint else R.string.system_info_expand_hint
    )
    Column(modifier = Modifier.fillMaxWidth()) {
        WearInformationRow(
            labelRes = field.labelRes,
            value = entries.size.toString(),
            accessibilitySuffix = hint,
            accessibilityState = stringResource(
                if (open) R.string.sysinfo_group_expanded else R.string.sysinfo_group_collapsed
            ),
            accentColor = accentColor(field),
            narrow = narrow,
            gestures = WearInformationRowGestures(
                onClick = onToggle,
                copyText = entries.joinToString(separator = "\n")
            )
        )
        if (open) {
            entries.forEach { entry ->
                Text(
                    text = entry,
                    style = MaterialTheme.typography.caption3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = ROW_VERTICAL_PADDING),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun SectionEmptyReason(@StringRes reasonRes: Int) {
    Text(
        text = stringResource(reasonRes),
        style = MaterialTheme.typography.caption2,
        color = MaterialTheme.colors.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = ROW_VERTICAL_PADDING),
        textAlign = TextAlign.Center
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SectionChipCloud(sections: List<WearSystemInfoSection>, onToggle: (Int) -> Unit) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(CHIP_GAP, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(CHIP_GAP)
    ) {
        sections.forEach { section ->
            SectionChip(
                titleRes = section.titleRes,
                hiddenCount = section.fields.size,
                onToggle = { onToggle(section.titleRes) }
            )
        }
    }
}

/**
 * One closed section as a compact surface chip the width of its own name, inside [SectionChipCloud].
 *
 * Restores FMS_A's visual separation from open [SectionTitle] headers while keeping DeviceInfo's
 * S0022/S0035 leading group glyph (`WearSectionIcons`), `R.dimen.system_info_touch_target_min`
 * 48 dp touch floor (scaled by `WearInterfaceScaleScope`), and accessible `stateDescription`
 * (`COLLAPSIBLE-GROUP` / `UNIFIED-UI`).
 *
 * DEVINF-0081 deliberate difference from upstream: adds the S0022/S0035 `WearSectionIcons` leading
 * glyph, reads the 48 dp touch floor from `R.dimen.system_info_touch_target_min`, and exposes
 * `stateDescription` alongside DeviceInfo's `WearActionButton`, `WearViewportStore`,
 * `InterfaceScaleEntry`, `WearHelpEntry`, and `WearAboutEntry`.
 */
@Composable
private fun SectionChip(titleRes: Int, hiddenCount: Int, onToggle: () -> Unit) {
    val title = stringResource(titleRes)
    val state = stringResource(R.string.sysinfo_group_collapsed)
    val minimumTarget = dimensionResource(R.dimen.system_info_touch_target_min)
    val color = MaterialTheme.colors.primary
    val glyphRes = WearSectionIcons.iconFor(titleRes)
    Row(
        modifier = Modifier
            .sizeIn(minWidth = minimumTarget, minHeight = minimumTarget)
            .clip(RoundedCornerShape(CHIP_CORNER))
            .background(MaterialTheme.colors.surface)
            .clickable(role = Role.Button, onClick = onToggle)
            .padding(horizontal = CHIP_HORIZONTAL_PADDING, vertical = CHIP_VERTICAL_PADDING)
            .semantics { stateDescription = state },
        verticalAlignment = Alignment.CenterVertically
    ) {
        GroupStateMarker(open = false, color = color)
        Spacer(Modifier.width(HEADER_MARKER_GAP))
        if (glyphRes != null) {
            Icon(
                painter = painterResource(glyphRes),
                contentDescription = null,
                modifier = Modifier.size(SECTION_GLYPH_SIZE),
                tint = color
            )
            Spacer(Modifier.width(SECTION_GLYPH_GAP))
        }
        Text(
            text = groupCaption(title, hiddenCount),
            style = MaterialTheme.typography.caption2,
            color = color,
            textAlign = TextAlign.Start
        )
    }
}

/** A bold caption with the row count in the body weight (COLLAPSIBLE-GROUP section 10 item J). */
private fun groupCaption(title: String, count: Int?): AnnotatedString = buildAnnotatedString {
    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(title) }
    if (count != null) {
        withStyle(SpanStyle(fontWeight = FontWeight.Normal)) { append(" ($count)") }
    }
}

/**
 * Clean full-width open section header (without the collapsed chip surface background), carrying
 * [GroupStateMarker], the S0022/S0035 leading group glyph (`WearSectionIcons`, every header in the
 * sibling set has one per ICON-RENDER 0.25 section 25 rule 1), and bold `title3` accent text.
 */
@Composable
private fun SectionTitle(titleRes: Int, hiddenCount: Int?, open: Boolean, onToggle: () -> Unit) {
    val title = stringResource(titleRes)
    val state = stringResource(if (open) R.string.sysinfo_group_expanded else R.string.sysinfo_group_collapsed)
    val minimumTarget = dimensionResource(R.dimen.system_info_touch_target_min)
    val color = MaterialTheme.colors.primary
    val glyphRes = WearSectionIcons.iconFor(titleRes)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .sizeIn(minWidth = minimumTarget, minHeight = minimumTarget)
            .clickable(role = Role.Button, onClick = onToggle)
            .padding(vertical = ROW_VERTICAL_PADDING)
            .semantics { stateDescription = state },
        verticalAlignment = Alignment.CenterVertically
    ) {
        GroupStateMarker(open = open, color = color)
        Spacer(Modifier.width(HEADER_MARKER_GAP))
        if (glyphRes != null) {
            Icon(
                painter = painterResource(glyphRes),
                contentDescription = null,
                modifier = Modifier.size(SECTION_GLYPH_SIZE),
                tint = color
            )
            Spacer(Modifier.width(SECTION_GLYPH_GAP))
        }
        Text(
            text = groupCaption(title, hiddenCount),
            style = MaterialTheme.typography.title3,
            color = color,
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.Start
        )
    }
}

/**
 * The state marker of a group header: a filled triangle, down when the group is open and toward the
 * reading end when it is closed, so left in a right-to-left layout (COLLAPSIBLE-GROUP section 3 rule 2).
 */
@Composable
private fun GroupStateMarker(open: Boolean, color: Color) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(modifier = Modifier.size(HEADER_MARKER_SIZE)) {
        drawPath(path = markerPath(open = open, rtl = rtl), color = color)
    }
}

private fun DrawScope.markerPath(open: Boolean, rtl: Boolean): Path {
    val width = size.width
    val height = size.height
    return Path().apply {
        when {
            open -> {
                moveTo(0f, height * MARKER_NEAR)
                lineTo(width, height * MARKER_NEAR)
                lineTo(width * MARKER_MID, height * MARKER_FAR)
            }
            rtl -> {
                moveTo(width * MARKER_FAR, 0f)
                lineTo(width * MARKER_FAR, height)
                lineTo(width * MARKER_NEAR, height * MARKER_MID)
            }
            else -> {
                moveTo(width * MARKER_NEAR, 0f)
                lineTo(width * MARKER_NEAR, height)
                lineTo(width * MARKER_FAR, height * MARKER_MID)
            }
        }
        close()
    }
}

@Composable
private fun valueOf(field: WearSystemInfoField): String = when (val fieldValue = field.value) {
    is WearSystemInfoValue.Text -> fieldValue.text
    is WearSystemInfoValue.Label -> stringResource(fieldValue.res)
    is WearSystemInfoValue.Formatted -> stringResource(fieldValue.res, fieldValue.value)
    is WearSystemInfoValue.Enumerated -> fieldValue.entries.size.toString()
}

@Composable
private fun accentColor(field: WearSystemInfoField): Color? =
    if (field.accentHint) MaterialTheme.colors.error else null

@Composable
private fun SystemInfoRow(field: WearSystemInfoField, narrow: Boolean = false) {
    val isEven = LocalWearTileEven.current ?: true
    val backgroundColor = if (isEven) {
        MaterialTheme.colors.surface
    } else {
        MaterialTheme.colors.onSurface.copy(alpha = 0.08f)
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(backgroundColor)
            .padding(horizontal = 6.dp, vertical = 4.dp)
    ) {
        WearInformationRow(
            labelRes = field.labelRes,
            value = valueOf(field),
            accentColor = accentColor(field),
            narrow = narrow
        )
    }
}
