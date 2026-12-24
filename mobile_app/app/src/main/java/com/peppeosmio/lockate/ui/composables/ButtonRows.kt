package com.peppeosmio.lockate.ui.composables

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp

/**
 * The widths of buttons that need [widths], row by row. A row is always full: its buttons are equal
 * when they all fit so, otherwise each has the room it needs and an equal part of what is left. The
 * ones that don't fit go to a new row.
 */
fun buttonRows(widths: List<Int>, gap: Int, available: Int): List<List<Int>> {
    val rows = mutableListOf<MutableList<Int>>()
    for (width in widths.map { it.coerceAtMost(available) }) {
        val row = rows.lastOrNull()
        if (row != null && row.sum() + width + gap * row.size <= available) row += width
        else rows += mutableListOf(width)
    }
    return rows.map { row ->
        val room = available - gap * (row.size - 1)
        val share = room / row.size
        if (row.all { it <= share }) row.map { share }
        else row.map { it + (room - row.sum()) / row.size }
    }
}

/** Buttons laid out by [buttonRows], so large text or a narrow screen never cuts their labels */
@Composable
fun ButtonRows(gap: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier) { measurables, constraints ->
        val gapPx = gap.roundToPx()
        val widths = measurables.map { it.maxIntrinsicWidth(Constraints.Infinity) }
        val remaining = measurables.iterator()
        val rows =
            buttonRows(widths, gapPx, constraints.maxWidth).map { row ->
                row.map { remaining.next().measure(Constraints.fixedWidth(it)) }
            }
        layout(constraints.maxWidth, rows.sumOf { row -> row.maxOf { it.height } }) {
            var y = 0
            for (row in rows) {
                var x = 0
                for (button in row) {
                    button.placeRelative(x, y)
                    x += button.width + gapPx
                }
                y += row.maxOf { it.height }
            }
        }
    }
}
