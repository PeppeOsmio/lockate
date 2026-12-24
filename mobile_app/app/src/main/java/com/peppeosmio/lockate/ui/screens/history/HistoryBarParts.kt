package com.peppeosmio.lockate.ui.screens.history

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The hatching of the time without data, on the bars of a day and in their legends */
internal fun DrawScope.drawNoData(
    background: Color,
    stripe: Color,
    topLeft: Offset = Offset.Zero,
    area: Size = size,
    stripeSpacing: Dp = 6.dp,
) {
    val right = topLeft.x + area.width
    val bottom = topLeft.y + area.height
    drawRect(background, topLeft, area)
    clipRect(topLeft.x, topLeft.y, right, bottom) {
        var x = topLeft.x - area.height
        while (x < right) {
            drawLine(
                stripe,
                Offset(x, bottom),
                Offset(x + area.height, topLeft.y),
                2.dp.toPx(),
            )
            x += stripeSpacing.toPx()
        }
    }
}
