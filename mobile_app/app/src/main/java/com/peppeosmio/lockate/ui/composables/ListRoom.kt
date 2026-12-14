package com.peppeosmio.lockate.ui.composables

import kotlin.math.min

/**
 * How far a list that starts at [listTopPx] can extend before it meets the sheet or the keyboard.
 * [capPx] is as far as it may go when both are below that. Before the list is placed, [listTopPx]
 * or the content height is 0 and the room is 0: the cap there would measure the list through the
 * sheet for a frame.
 */
internal fun listRoomPx(
    listTopPx: Float,
    contentHeightPx: Int,
    sheetTopPx: Float?,
    imeBottomPx: Int,
    capPx: Float,
): Float {
    if (contentHeightPx <= 0 || listTopPx <= 0f) return 0f
    val keyboardTop = (contentHeightPx - imeBottomPx).toFloat()
    val stop = if (sheetTopPx != null) min(sheetTopPx, keyboardTop) else keyboardTop
    return (stop - listTopPx).coerceAtLeast(0f).coerceAtMost(capPx)
}
