package com.sza.deviceinfo.wear.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

private val ROW_GAP = 4.dp

/**
 * CompositionLocal providing whether the current grid cell is at an even
 * checkerboard position `(rowIndex + colIndex) % 2 == 0`.
 */
val LocalWearTileEven = compositionLocalOf<Boolean?> { null }

/**
 * CompositionLocal providing the known pixel width of a single cell inside a bounded
 * multi-column [WearSettingsRow], or `null` for single-item or unbounded rows.
 */
internal val LocalWearCellWidthPx = compositionLocalOf<Int?> { null }

/** Computes one equal cell width in pixels after subtracting inter-column gaps. */
internal fun multiColumnCellWidthPx(rowWidthPx: Int, gapPx: Int, columns: Int): Int {
    if (rowWidthPx <= 0 || columns <= 0) return 0
    val totalGap = gapPx.coerceAtLeast(0) * (columns - 1)
    return (rowWidthPx - totalGap).coerceAtLeast(0) / columns
}

/**
 * Splits settings controls into rows of at most [columns].
 *
 * A full-width item always forms its own row. Runs of narrow items pack into rows of [columns], and
 * a trailing partial row keeps only the items it has - the row composable divides the width among
 * whatever a row actually holds.
 *
 * Pure on purpose: no Compose types in the signature, so the packing rule is testable without a
 * device or a composition.
 */
fun packSettingsRows(
    items: List<WearSettingsItem>,
    columns: Int
): List<List<WearSettingsItem>> {
    if (columns <= 1) {
        return items.map { listOf(it) }
    }

    val rows = mutableListOf<List<WearSettingsItem>>()
    val run = mutableListOf<WearSettingsItem>()

    fun flushRun() {
        if (run.isEmpty()) return
        rows += run.chunked(columns)
        run.clear()
    }

    for (item in items) {
        if (item.fullWidth) {
            flushRun()
            rows += listOf(item)
        } else {
            run += item
        }
    }
    flushRun()
    return rows
}

/**
 * Renders one packed row. The cells share the available width equally, so a row holding a single
 * item is a full-width control without the caller having to say so twice.
 *
 * DEVINF-0267 deliberate difference from upstream: bounded multi-column rows (`row.size > 1`)
 * apply `IntrinsicSize.Max` + `fillMaxHeight()` so paired cards match height, and publish
 * [LocalWearCellWidthPx] so cells avoid nested `BoxWithConstraints` / `SubcomposeLayout`.
 * Single-item rows never use `IntrinsicSize.Max`. Multi-column items must not nest
 * `SubcomposeLayout` (including `BoxWithConstraints`).
 */
@Composable
fun WearSettingsRow(
    row: List<WearSettingsItem>,
    modifier: Modifier = Modifier,
    rowIndex: Int = 0
) {
    if (row.size <= 1) {
        Row(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(ROW_GAP)
        ) {
            row.forEachIndexed { colIndex, item ->
                val isEven = (rowIndex + colIndex) % 2 == 0
                CompositionLocalProvider(
                    LocalWearTileEven provides isEven,
                    LocalWearCellWidthPx provides null
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        item.content(false)
                    }
                }
            }
        }
        return
    }

    val gapPx = with(LocalDensity.current) { ROW_GAP.roundToPx() }
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val bounded = constraints.hasBoundedWidth
        val cellWidthPx = if (bounded) {
            multiColumnCellWidthPx(constraints.maxWidth, gapPx, row.size)
        } else {
            null
        }
        val rowModifier = if (bounded) {
            Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Max)
        } else {
            Modifier.fillMaxWidth()
        }
        Row(
            modifier = rowModifier,
            horizontalArrangement = Arrangement.spacedBy(ROW_GAP)
        ) {
            row.forEachIndexed { colIndex, item ->
                val isEven = (rowIndex + colIndex) % 2 == 0
                val cellModifier = if (bounded) {
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                } else {
                    Modifier.weight(1f)
                }
                CompositionLocalProvider(
                    LocalWearTileEven provides isEven,
                    LocalWearCellWidthPx provides cellWidthPx
                ) {
                    Box(modifier = cellModifier) {
                        item.content(true)
                    }
                }
            }
        }
    }
}
