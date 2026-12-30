package com.sza.deviceinfo.wear.ui.apps.systeminfo

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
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
import com.sza.deviceinfo.wear.ui.common.LocalWearCellWidthPx
import com.sza.deviceinfo.wear.ui.common.LocalWearInterfaceScale
import com.sza.deviceinfo.wear.ui.common.LocalWearSectionExpansion
import com.sza.deviceinfo.wear.ui.common.LocalWearTileEven
import com.sza.deviceinfo.wear.ui.common.WearActionButton
import com.sza.deviceinfo.wear.ui.common.WearInformationRow
import com.sza.deviceinfo.wear.ui.common.WearInformationRowGestures
import com.sza.deviceinfo.wear.ui.common.WearReportDivider
import com.sza.deviceinfo.wear.ui.common.WearInterfaceScaleStore
import com.sza.deviceinfo.wear.ui.common.WearSectionExpansionStore
import com.sza.deviceinfo.wear.ui.common.WearSettingsItem
import com.sza.deviceinfo.wear.ui.common.WearSettingsRow
import com.sza.deviceinfo.wear.ui.common.WearViewportAnchor
import com.sza.deviceinfo.wear.ui.common.WearViewportStore
import com.sza.deviceinfo.wear.ui.common.WEAR_TEXT_SHRINK_MARGIN
import com.sza.deviceinfo.wear.ui.common.findAnchorRow
import com.sza.deviceinfo.wear.ui.common.fitTextStyleToWidth
import com.sza.deviceinfo.wear.ui.common.longestWordWidth
import com.sza.deviceinfo.wear.ui.common.packSettingsRows
import com.sza.deviceinfo.wear.ui.common.rememberTitleClearOfClock
import com.sza.deviceinfo.wear.ui.common.resolveLeadingTextFit
import com.sza.deviceinfo.wear.ui.common.rowAnchorKeys
import com.sza.deviceinfo.wear.ui.common.scaleStyleToFitWord as commonScaleStyleToFitWord
import com.sza.deviceinfo.wear.ui.common.wearClockClearance
import com.sza.deviceinfo.wear.ui.theme.LocalWearColorScheme
import com.sza.deviceinfo.wear.ui.theme.WearColorSchemeStore
import com.sza.ui.wear.WEAR_LIST_NO_ANCHOR
import com.sza.ui.wear.WearListColumn
import com.sza.ui.wear.WearScreenScaffold
import com.sza.ui.wear.rememberWearListState
import com.sza.ui.wear.wearRingInset
import com.sza.ui.wear.wearScreenInsets
import com.sza.deviceinfo.wear.util.dottedBuildNumber
import com.sza.deviceinfo.wear.util.ltrIsolate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import timber.log.Timber

private const val SYSTEM_INFO_SCREEN_KEY = "apps/systeminfo"
private const val SYSTEM_INFO_FIELDS_KEY = "apps/systeminfo/fields"

/** List items always present before the report rows: the title, then the loading indicator or the actions. */
private const val BASE_LEADING_ITEMS = 2

/** Index of the standalone send-outcome item when present, right after the title and actions (DEVINF-0206). */
internal const val SEND_OUTCOME_ITEM_INDEX = BASE_LEADING_ITEMS
private const val SEND_OUTCOME_ITEM_KEY = "system_info_send_outcome"

internal const val ANCHOR_LEADING_TITLE = "leading:title"
internal const val ANCHOR_LEADING_ACTIONS = "leading:actions"
internal const val ANCHOR_LEADING_SEND_OUTCOME = "leading:send_outcome"
internal const val ANCHOR_TRAILING_INTERFACE_SCALE = "trailing:interface_scale"
internal const val ANCHOR_TRAILING_COLOR_SCHEME = "trailing:color_scheme"
internal const val ANCHOR_TRAILING_DISPLAY_CHECK = "trailing:display_check"
internal const val ANCHOR_TRAILING_HELP = "trailing:help"
internal const val ANCHOR_TRAILING_ABOUT = "trailing:about"

/** Extra side inset for the send-outcome notice so multi-line text stays clear of the round bezel (DEVINF-0206). */
private val SEND_OUTCOME_HORIZONTAL_INSET = 8.dp

private const val TWO_COLUMN_MIN_SCREEN_WIDTH_DP = 225

private val TITLE_BOTTOM_PADDING = 8.dp

/** Inset on each side of the main title, so its wrapped lines stay inside the round screen (S0043). */
private val TITLE_HORIZONTAL_INSET = 12.dp
private val HEADER_MARKER_SIZE = 16.dp
private val HEADER_MARKER_GAP = 8.dp
private val ROW_VERTICAL_PADDING = 4.dp
private val ROW_CARD_HORIZONTAL_PADDING = 6.dp
private val ROW_CARD_VERTICAL_PADDING = 4.dp
private val ENTRY_GAP = 6.dp
private val ENTRY_CORNER = 8.dp
private val ENTRY_HORIZONTAL_PADDING = 6.dp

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

/** Keeps a shrunk header word clear of rounding in the text layout. */
private const val HEADER_SHRINK_MARGIN = WEAR_TEXT_SHRINK_MARGIN

/**
 * What the watch can say about itself, in the same shape the phone's report uses: a section title, then
 * name-value pairs.
 *
 * DEVINF-0230: adopts com.sza.ui:wear-kit-core WearScreenScaffold and WearListColumn while retaining
 * DEVINF-0269 title-clearance clock hiding.
 */
@Composable
fun SystemInfoScreen(
    viewModel: SystemInfoViewModel = hiltViewModel(),
    // DEVINF-0269, a deliberate difference from upstream's WEAR_LIST_ANCHOR: this list starts with its title and
    // actions, so it opens at the top, with the title whole under the clock.
    listState: ScalingLazyListState = rememberWearListState(
        initialCenterItemIndex = WEAR_LIST_NO_ANCHOR,
        positionKey = SYSTEM_INFO_SCREEN_KEY,
        restored = rememberHasSavedViewport(SYSTEM_INFO_SCREEN_KEY)
    )
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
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
    val hasSendOutcome = hasVisibleSendOutcome(uiState)
    val leadingItems = leadingItemCount(hasSendOutcome)
    val viewportKeys = viewportAnchorKeys(
        hasSendOutcome = hasSendOutcome,
        rowKeys = rowKeys,
        hasInterfaceScale = interfaceScale != null,
        hasColorScheme = colorScheme != null,
    )
    val currentViewportKeys by rememberUpdatedState(viewportKeys)
    var lastKnownPosition by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var lastScrolledSendOutcomeSeq by remember { mutableLongStateOf(uiState.sendOutcomeSeq) }

    // DEVINF-0108, DEVINF-0222: live ticks run only while this screen is resumed and the watch is interactive.
    // Always-on keeps the activity resumed in ambient mode, so pause alone does not stop them.
    // DEVINF-0223: flush a changed viewport position on pause so pressing Home mid-fling persists it.
    LifecycleResumeEffect(viewModel, context) {
        val screenReceiver = object : BroadcastReceiver() {
            override fun onReceive(receiverContext: Context, intent: Intent) {
                viewModel.setForeground(intent.action == Intent.ACTION_SCREEN_ON)
            }
        }
        val screenFilter = IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_SCREEN_ON) }
        context.registerReceiver(screenReceiver, screenFilter)
        var receiverRegistered = true
        viewModel.setForeground(context.getSystemService(PowerManager::class.java).isInteractive)
        onPauseOrDispose {
            // DEVINF-0277: this block runs on pause and again when a paused screen is disposed.
            if (receiverRegistered) {
                receiverRegistered = false
                context.unregisterReceiver(screenReceiver)
            }
            viewModel.setForeground(false)
            if (viewportRestored) {
                val currentPosition = listState.centerItemIndex to listState.centerItemScrollOffset
                if (currentPosition != lastKnownPosition) {
                    val anchor = viewportAnchorFor(currentViewportKeys, currentPosition.first, currentPosition.second)
                    if (anchor != null) {
                        viewportStore.save(SYSTEM_INFO_SCREEN_KEY, anchor)
                        lastKnownPosition = currentPosition
                    }
                }
            }
        }
    }

    // The activated header stays the anchor (COLLAPSIBLE-GROUP 1.2 section 4 rule 2): after its group opens or
    // closes, the row that now holds it is brought to the middle of the list so it cannot drift out of view.
    LaunchedEffect(activatedKey, rowKeys, leadingItems) {
        val key = activatedKey ?: return@LaunchedEffect
        val index = findAnchorRow(rowKeys, key)
        if (index >= 0) {
            listState.scrollToItem(index + leadingItems)
        }
        activatedKey = null
    }

    // Rule 7: the viewport comes back as an anchor plus an offset once the report is on screen, and a missing
    // anchor restores nothing. Restoring is not an edit and writes nothing.
    LaunchedEffect(uiState.loading, rowKeys.isNotEmpty()) {
        if (viewportRestored || uiState.loading || rowKeys.isEmpty()) return@LaunchedEffect
        try {
            val anchor = viewportStore.load(SYSTEM_INFO_SCREEN_KEY) ?: return@LaunchedEffect
            val index = findAnchorRow(currentViewportKeys, anchor.key)
            if (index >= 0) {
                withFrameNanos {}
                snapshotFlow { listState.layoutInfo.totalItemsCount }
                    .first { it >= currentViewportKeys.size && it > index }
                listState.scrollToItem(index, anchor.offset)
            }
        } finally {
            lastKnownPosition = listState.centerItemIndex to listState.centerItemScrollOffset
            viewportRestored = true
        }
    }

    // The anchor is the row at the center of the list once scrolling settles, including leading and trailing items.
    LaunchedEffect(listState, viewportRestored) {
        if (!viewportRestored) return@LaunchedEffect
        snapshotFlow {
            if (listState.isScrollInProgress) {
                null
            } else {
                listState.centerItemIndex to listState.centerItemScrollOffset
            }
        }
            .filterNotNull()
            .distinctUntilChanged()
            .drop(1)
            .collect { (centerIndex, centerOffset) ->
                val anchor = viewportAnchorFor(currentViewportKeys, centerIndex, centerOffset)
                if (anchor != null) {
                    viewportStore.save(SYSTEM_INFO_SCREEN_KEY, anchor)
                    lastKnownPosition = centerIndex to centerOffset
                }
            }
    }

    // DEVINF-0206: scroll each newly completed send outcome to the middle of the round viewport so the full
    // multi-line sentence stays clear of the curved bottom bezel.
    LaunchedEffect(uiState.sendOutcomeSeq, hasSendOutcome) {
        if (!shouldAutoScrollSendOutcome(hasSendOutcome, uiState.sendOutcomeSeq, lastScrolledSendOutcomeSeq)) {
            return@LaunchedEffect
        }
        lastScrolledSendOutcomeSeq = uiState.sendOutcomeSeq
        withFrameNanos {}
        snapshotFlow { listState.layoutInfo.totalItemsCount }.first { it > SEND_OUTCOME_ITEM_INDEX }
        listState.animateScrollToItem(SEND_OUTCOME_ITEM_INDEX)
    }

    LaunchedEffect(uiState.sections) {
        val formattedCount = uiState.sections.sumOf { section -> section.fields.count { it.value is WearSystemInfoValue.Formatted } }
    }

    val showClock = rememberTitleClearOfClock(listState)
    WearScreenScaffold(
        contentPadding = PaddingValues(0.dp),
        scrollState = null,
        showTimeText = showClock,
        hierarchicalFocus = true,
        positionIndicator = { PositionIndicator(listState) }
    ) {
        val clockClearance = wearClockClearance()
        WearListColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            item {
                ScreenTitle(
                    text = stringResource(R.string.system_info_title),
                    clockClearance = clockClearance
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
                        val loadingText = stringResource(R.string.system_info_loading)
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = ROW_VERTICAL_PADDING)
                        ) {
                            val baseStyle = MaterialTheme.typography.caption1
                            val style = if (constraints.hasBoundedWidth) {
                                fitTextStyleToWidth(loadingText, baseStyle, constraints.maxWidth)
                            } else {
                                baseStyle
                            }
                            Text(
                                text = loadingText,
                                style = style,
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = TextAlign.Center
                            )
                        }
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
                        onSend = viewModel::sendToPhone
                    )
                }
                val outcomeRes = uiState.sendOutcomeRes
                if (hasSendOutcome && outcomeRes != null) {
                    item(key = SEND_OUTCOME_ITEM_KEY) {
                        SendOutcomeNotice(text = stringResource(outcomeRes))
                    }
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
 * DEVINF-0251: prints the shared product site URL once when the companion URL equals it and adds readable wrap points to URLs.
 * DEVINF-0274: wraps version and dotted build tokens in Unicode LTR isolates so hyphenated versions stay unscrambled in RTL locales.
 */
private data class AboutPanelLine(
    val displayText: String,
    val spokenText: String = displayText,
)

private fun aboutUrlLine(label: String, url: String): AboutPanelLine {
    val cleanLabel = label.trim()
    return AboutPanelLine(
        displayText = "$cleanLabel\n${WearAboutLinks.wrappableUrl(url)}",
        spokenText = "$cleanLabel\n$url",
    )
}

@Composable
private fun WearAboutEntry() {
    var open by remember { mutableStateOf(false) }
    val context = LocalContext.current.applicationContext
    val language = LocalConfiguration.current.locales[0]?.language
    val isPlayInstall = remember(context) { WearAboutLinks.isGooglePlayInstall(context) }
    val distinctCompanionUrl = WearAboutLinks.distinctCompanionUrl(isPlayInstall, language)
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
            val authorSiteUrl = stringResource(R.string.system_info_about_author_site)
            val phoneAppDescription = stringResource(R.string.system_info_about_phone_app, "").trim()
            val lines = listOf(
                AboutPanelLine(stringResource(R.string.system_info_about_description)),
                AboutPanelLine(
                    stringResource(
                        R.string.system_info_about_version,
                        ltrIsolate(BuildConfig.VERSION_NAME),
                        ltrIsolate(dottedBuildNumber(BuildConfig.VERSION_CODE.toLong())),
                    )
                ),
                AboutPanelLine(
                    stringResource(
                        R.string.system_info_about_author,
                        stringResource(R.string.system_info_about_author_name),
                    )
                ),
                AboutPanelLine(
                    displayText = WearAboutLinks.wrappableUrl(authorSiteUrl),
                    spokenText = authorSiteUrl,
                ),
                if (distinctCompanionUrl != null) {
                    aboutUrlLine(phoneAppDescription, distinctCompanionUrl)
                } else {
                    AboutPanelLine(phoneAppDescription)
                },
                aboutUrlLine(stringResource(R.string.system_info_about_product_page, ""), productSiteUrl),
                aboutUrlLine(stringResource(R.string.system_info_about_help, ""), helpUrl),
                aboutUrlLine(stringResource(R.string.system_info_about_privacy, ""), privacyUrl),
            )
            lines.forEach { line ->
                val textModifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = ROW_VERTICAL_PADDING)
                    .let { base ->
                        if (line.spokenText != line.displayText) {
                            base.semantics { contentDescription = line.spokenText }
                        } else {
                            base
                        }
                    }
                Text(
                    text = line.displayText,
                    style = MaterialTheme.typography.caption2,
                    color = MaterialTheme.colors.onSurfaceVariant,
                    modifier = textModifier,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/**
 * The screen actions in one content-sized flow (S0023, exception E2): they share a row when the screen is wide
 * enough for both captions and wrap to separate rows when it is not or when the text is enlarged.
 *
 * DEVINF-0206 deliberate difference from upstream: the send outcome message renders in its own [SendOutcomeNotice]
 * list item beneath this flow rather than inside it, so it centers cleanly in the round viewport instead of
 * clipping on the bottom curved bezel.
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
    onSend: () -> Unit
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val flowWidth = constraints.maxWidth
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(CHIP_GAP, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(CHIP_GAP)
        ) {
            WearActionButton(
                label = stringResource(R.string.system_info_refresh),
                icon = Icons.Default.Refresh,
                enabled = refreshEnabled,
                onClick = onRefresh,
                availableWidthPx = flowWidth
            )
            WearActionButton(
                label = stringResource(if (live) R.string.system_info_live_updates_on else R.string.system_info_live_updates),
                icon = if (live) Icons.Default.Check else Icons.Default.PlayArrow,
                enabled = true,
                onClick = onToggleLive,
                availableWidthPx = flowWidth
            )
            WearActionButton(
                label = stringResource(
                    if (sending) R.string.system_info_send_sending else R.string.system_info_send_to_phone
                ),
                icon = Icons.AutoMirrored.Filled.Send,
                enabled = sendEnabled,
                onClick = onSend,
                availableWidthPx = flowWidth
            )
        }
    }
}

/** Whether the standalone send-outcome item is emitted directly below [ActionButtons] (DEVINF-0206). */
internal fun hasVisibleSendOutcome(uiState: SystemInfoUiState): Boolean =
    !uiState.loading && !uiState.sending && uiState.sendOutcomeRes != null

/** Number of list items placed ahead of the report rows (DEVINF-0206). */
internal fun leadingItemCount(hasSendOutcome: Boolean): Int =
    if (hasSendOutcome) BASE_LEADING_ITEMS + 1 else BASE_LEADING_ITEMS

/** Whether a newly completed send outcome should auto-scroll into view (DEVINF-0206). */
internal fun shouldAutoScrollSendOutcome(
    hasSendOutcome: Boolean,
    currentSeq: Long,
    lastScrolledSeq: Long
): Boolean = hasSendOutcome && currentSeq > lastScrolledSeq

/**
 * DEVINF-0223 deliberate difference from upstream: builds the full-list viewport anchor key map (leading
 * title/actions/send outcome, report rows, and trailing utility entries) so WearViewportStore remembers the
 * top and bottom of the watch screen as well as report section/field rows.
 */
internal fun viewportAnchorKeys(
    hasSendOutcome: Boolean,
    rowKeys: List<List<String>>,
    hasInterfaceScale: Boolean,
    hasColorScheme: Boolean,
): List<List<String>> = buildList {
    add(listOf(ANCHOR_LEADING_TITLE))
    if (hasSendOutcome) {
        add(listOf(ANCHOR_LEADING_ACTIONS))
        add(listOf(ANCHOR_LEADING_SEND_OUTCOME))
    } else {
        add(listOf(ANCHOR_LEADING_ACTIONS, ANCHOR_LEADING_SEND_OUTCOME))
    }
    addAll(rowKeys)
    if (hasInterfaceScale) {
        add(listOf(ANCHOR_TRAILING_INTERFACE_SCALE))
    }
    if (hasColorScheme) {
        add(listOf(ANCHOR_TRAILING_COLOR_SCHEME))
    }
    add(listOf(ANCHOR_TRAILING_DISPLAY_CHECK))
    add(listOf(ANCHOR_TRAILING_HELP))
    add(listOf(ANCHOR_TRAILING_ABOUT))
}

/** Resolves the [WearViewportAnchor] for [centerItemIndex] in [viewportKeys], or `null` for unkeyed/out-of-range rows. */
internal fun viewportAnchorFor(
    viewportKeys: List<List<String>>,
    centerItemIndex: Int,
    centerItemScrollOffset: Int,
): WearViewportAnchor? =
    viewportKeys.getOrNull(centerItemIndex)?.firstOrNull()?.let { WearViewportAnchor(it, centerItemScrollOffset) }

/**
 * Standalone send-outcome notice item (DEVINF-0206): rendered with extra side inset padding and a polite
 * live region so TalkBack announces it and the round list centers the full sentence clear of the bezel.
 */
@Composable
private fun SendOutcomeNotice(text: String) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SEND_OUTCOME_HORIZONTAL_INSET, vertical = ROW_VERTICAL_PADDING)
            .semantics { liveRegion = LiveRegionMode.Polite }
    ) {
        val baseStyle = MaterialTheme.typography.caption3
        val style = if (constraints.hasBoundedWidth) {
            fitTextStyleToWidth(text, baseStyle, constraints.maxWidth)
        } else {
            baseStyle
        }
        Text(
            text = text,
            style = style,
            color = MaterialTheme.colors.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center
        )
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

/**
 * True when [text] is a whitespace-free dotted identifier (such as a version or build string) long
 * enough to break mid-segment inside a half-width watch card (DEVINF-0267).
 */
internal fun isLongDottedValue(text: String): Boolean {
    val trimmed = text.trim()
    return trimmed.isNotEmpty() &&
        trimmed.none(Char::isWhitespace) &&
        trimmed.count { it == '.' } >= 2 &&
        trimmed.length >= 10
}

/**
 * DEVINF-0267 deliberate difference from upstream: Version, Build, enumerated rows, and long
 * dotted text values claim a full-width row so they read intact without mid-segment breaks.
 */
internal fun fieldNeedsFullWidth(field: WearSystemInfoField): Boolean = when {
    field.value is WearSystemInfoValue.Enumerated -> true
    field.labelRes == R.string.system_info_app_version -> true
    field.labelRes == R.string.system_info_build_number -> true
    field.value is WearSystemInfoValue.Text && isLongDottedValue(field.value.text) -> true
    else -> false
}

/** Omits `(0)` on collapsed empty sections that explain why no fields are shown (DEVINF-0267). */
internal fun collapsedSectionCount(section: WearSystemInfoSection): Int? =
    section.fields.size.takeIf { it > 0 }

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
            val fullWidth = fieldNeedsFullWidth(field)
            add(
                WearSettingsItem(fullWidth = fullWidth, keys = fieldKeys) { narrow ->
                    SystemInfoRow(field = field, narrow = narrow, keepValueUnbroken = fullWidth)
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

/**
 * DEVINF-0266 deliberate difference from upstream: the row carries the section headers' disclosure
 * marker, so a sighted user can see that it opens.
 */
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
            ),
            leadingMarker = { GroupStateMarker(open = open, color = MaterialTheme.colors.onSurfaceVariant) }
        )
        if (open) {
            EnumeratedEntries(entries)
        }
    }
}

/**
 * DEVINF-0265 deliberate difference from upstream: each entry is its own card, inset to the width of the
 * largest square the round screen holds, so long lines stay clear of the bezel and entries read apart.
 */
@Composable
private fun EnumeratedEntries(entries: List<String>) {
    val listInset = wearScreenInsets().calculateStartPadding(LocalLayoutDirection.current)
    val sideInset = (wearRingInset() - listInset).coerceAtLeast(0.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = sideInset, end = sideInset, top = ENTRY_GAP),
        verticalArrangement = Arrangement.spacedBy(ENTRY_GAP)
    ) {
        entries.forEach { entry ->
            Text(
                text = entry,
                style = MaterialTheme.typography.caption3,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(ENTRY_CORNER))
                    .background(MaterialTheme.colors.surface)
                    .padding(horizontal = ENTRY_HORIZONTAL_PADDING, vertical = ROW_VERTICAL_PADDING),
                textAlign = TextAlign.Center
            )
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
    // Measured around the flow, not per chip: a chip stays content-sized and needs no subcomposition of its own.
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val cloudWidth = constraints.maxWidth
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(CHIP_GAP, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(CHIP_GAP)
        ) {
            sections.forEach { section ->
                SectionChip(
                    titleRes = section.titleRes,
                    hiddenCount = collapsedSectionCount(section),
                    availableWidth = cloudWidth,
                    onToggle = { onToggle(section.titleRes) }
                )
            }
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
private fun SectionChip(titleRes: Int, hiddenCount: Int?, availableWidth: Int, onToggle: () -> Unit) {
    val title = stringResource(titleRes)
    val state = stringResource(R.string.sysinfo_group_collapsed)
    val minimumTarget = dimensionResource(R.dimen.system_info_touch_target_min)
    val color = MaterialTheme.colors.primary
    val glyphRes = WearSectionIcons.iconFor(titleRes)
    val textWidth = with(LocalDensity.current) { availableWidth - (CHIP_HORIZONTAL_PADDING * 2).roundToPx() }
    val fit = headerFit(title, MaterialTheme.typography.caption2, textWidth, glyphRes != null)
    val caption = groupCaption(title, hiddenCount)
    val chipModifier = Modifier
        .sizeIn(minWidth = minimumTarget, minHeight = minimumTarget)
        .clip(RoundedCornerShape(CHIP_CORNER))
        .background(MaterialTheme.colors.surface)
        .clickable(role = Role.Button, onClick = onToggle)
        .padding(horizontal = CHIP_HORIZONTAL_PADDING, vertical = CHIP_VERTICAL_PADDING)
        .semantics { stateDescription = state }
    if (fit.stacked) {
        Column(modifier = chipModifier, horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                HeaderLead(open = false, color = color, glyphRes = glyphRes)
            }
            Text(text = caption, style = fit.style, color = color, textAlign = TextAlign.Center)
        }
    } else {
        Row(modifier = chipModifier, verticalAlignment = Alignment.CenterVertically) {
            HeaderLead(open = false, color = color, glyphRes = glyphRes)
            Spacer(Modifier.width(if (glyphRes != null) SECTION_GLYPH_GAP else HEADER_MARKER_GAP))
            Text(text = caption, style = fit.style, color = color, textAlign = TextAlign.Start)
        }
    }
}

/** The state marker and, when the group has one, its glyph. */
@Composable
private fun HeaderLead(open: Boolean, color: Color, @DrawableRes glyphRes: Int?) {
    GroupStateMarker(open = open, color = color)
    if (glyphRes != null) {
        Spacer(Modifier.width(HEADER_MARKER_GAP))
        Icon(
            painter = painterResource(glyphRes),
            contentDescription = null,
            modifier = Modifier.size(SECTION_GLYPH_SIZE),
            tint = color
        )
    }
}

/**
 * DEVINF-0252: keeps the screen title inside [TITLE_HORIZONTAL_INSET] and below [clockClearance] while
 * ensuring no word breaks mid-word at any interface scale (100-150%), system fontScale, or UI language.
 */
@Composable
private fun ScreenTitle(text: String, clockClearance: Dp) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = TITLE_HORIZONTAL_INSET)
            .padding(top = clockClearance, bottom = TITLE_BOTTOM_PADDING)
    ) {
        val baseStyle = MaterialTheme.typography.title2
        val style = if (constraints.hasBoundedWidth) {
            fitTextStyleToWidth(text, baseStyle, constraints.maxWidth)
        } else {
            baseStyle
        }
        Text(
            text = text,
            style = style,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center
        )
    }
}

/**
 * Scales [style] down so a word measured at [wordWidthPx] fits inside [availableWidthPx] with [shrinkMargin]
 * headroom, scaling `lineHeight` proportionally and dropping positive `letterSpacing`. Returns [style] unchanged
 * when the word already fits or inputs are non-finite / non-positive / unspecified.
 */
internal fun scaleStyleToFitWord(
    style: TextStyle,
    wordWidthPx: Float,
    availableWidthPx: Int,
    shrinkMargin: Float = HEADER_SHRINK_MARGIN,
): TextStyle = commonScaleStyleToFitWord(style, wordWidthPx, availableWidthPx, shrinkMargin)

/** How a header caption is laid out: beside its marker and glyph or under them, and at which text size. */
private data class HeaderFit(val stacked: Boolean, val style: TextStyle)

/**
 * DEVINF-0169 / DEVINF-0225: a header never breaks a word in the middle. When the longest word of [title] does not
 * fit beside the marker and glyph, the caption moves under them and gets the whole [width] in pixels; when it is
 * wider than that too (interface size 150 percent with enlarged text), the text shrinks proportionally (including
 * `lineHeight`, with a one-step hinting re-measure guard) just enough for the word to fit.
 */
@Composable
private fun headerFit(title: String, style: TextStyle, width: Int, hasGlyph: Boolean): HeaderFit {
    val boldStyle = style.copy(fontWeight = FontWeight.Bold)
    val wordWidth = longestWordWidth(title, boldStyle)
    val leadWidth = with(LocalDensity.current) {
        val glyph = if (hasGlyph) HEADER_MARKER_GAP.roundToPx() + SECTION_GLYPH_SIZE.roundToPx() else 0
        val gap = if (hasGlyph) SECTION_GLYPH_GAP else HEADER_MARKER_GAP
        HEADER_MARKER_SIZE.roundToPx() + glyph + gap.roundToPx()
    }
    val firstPass = resolveLeadingTextFit(boldStyle, wordWidth, width, leadWidth)
    val finalStyle = if (firstPass.style != boldStyle) {
        val shrunkWidth = longestWordWidth(title, firstPass.style)
        val fittedBold = if (shrunkWidth > width) {
            commonScaleStyleToFitWord(firstPass.style, shrunkWidth, width)
        } else {
            firstPass.style
        }
        style.copy(
            fontSize = fittedBold.fontSize,
            lineHeight = fittedBold.lineHeight,
            letterSpacing = fittedBold.letterSpacing,
        )
    } else {
        style
    }
    return HeaderFit(stacked = firstPass.stacked, style = finalStyle)
}

/** A bold caption with the row count in the body weight (COLLAPSIBLE-GROUP section 10 item J). */
internal fun groupCaption(title: String, count: Int?): AnnotatedString = buildAnnotatedString {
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
    val caption = groupCaption(title, hiddenCount)
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .sizeIn(minWidth = minimumTarget, minHeight = minimumTarget)
            .clickable(role = Role.Button, onClick = onToggle)
            .padding(vertical = ROW_VERTICAL_PADDING)
            .semantics { stateDescription = state },
        contentAlignment = Alignment.CenterStart
    ) {
        val fit = headerFit(title, MaterialTheme.typography.title3, constraints.maxWidth, glyphRes != null)
        if (fit.stacked) {
            Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HeaderLead(open = open, color = color, glyphRes = glyphRes)
                }
                Text(text = caption, style = fit.style, color = color, textAlign = TextAlign.Center)
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                HeaderLead(open = open, color = color, glyphRes = glyphRes)
                Spacer(Modifier.width(if (glyphRes != null) SECTION_GLYPH_GAP else HEADER_MARKER_GAP))
                Text(
                    text = caption,
                    style = fit.style,
                    color = color,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Start
                )
            }
        }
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

/**
 * DEVINF-0267 deliberate difference from upstream: stretches cards in bounded multi-column rows to
 * equal height via [LocalWearCellWidthPx] and forwards pre-measured width (plus [keepValueUnbroken]
 * for full-width dotted values) into [WearInformationRow].
 */
@Composable
private fun SystemInfoRow(
    field: WearSystemInfoField,
    narrow: Boolean = false,
    keepValueUnbroken: Boolean = false
) {
    val isEven = LocalWearTileEven.current ?: true
    val cellWidthPx = LocalWearCellWidthPx.current
    val horizontalPaddingPx = with(LocalDensity.current) { (ROW_CARD_HORIZONTAL_PADDING * 2).roundToPx() }
    val contentWidthPx = cellWidthPx?.let { (it - horizontalPaddingPx).coerceAtLeast(0) }
    val matchRowHeight = narrow && cellWidthPx != null
    val backgroundColor = if (isEven) {
        MaterialTheme.colors.surface
    } else {
        MaterialTheme.colors.onSurface.copy(alpha = 0.08f)
    }
    WearInformationRow(
        labelRes = field.labelRes,
        value = valueOf(field),
        modifier = if (matchRowHeight) Modifier.fillMaxHeight() else Modifier,
        accentColor = accentColor(field),
        narrow = narrow,
        availableWidthPx = contentWidthPx,
        keepValueUnbroken = keepValueUnbroken,
        cardColor = backgroundColor,
        cardPadding = PaddingValues(horizontal = ROW_CARD_HORIZONTAL_PADDING, vertical = ROW_CARD_VERTICAL_PADDING)
    )
}
