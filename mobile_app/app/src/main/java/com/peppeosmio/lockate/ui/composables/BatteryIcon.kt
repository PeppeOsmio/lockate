package com.peppeosmio.lockate.ui.composables

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.domain.Battery

/**
 * A battery outline filled up to [level] (0 to 100), drawn on a 24-unit grid. The fill overlaps the
 * outline's stroke, so no gap shows between them.
 */
@Composable
fun BatteryIcon(level: Int, color: Color, modifier: Modifier = Modifier, size: Dp = 16.dp) {
    // the battery takes the middle 12 units across, so the canvas is half as wide as it is tall
    Canvas(modifier.size(width = size / 2, height = size)) {
        val unit = this.size.height / 24f
        translate(left = -6 * unit) { drawBattery(level, color, unit) }
    }
}

private fun DrawScope.drawBattery(level: Int, color: Color, unit: Float) {
    drawRect(color, topLeft = Offset(10 * unit, 2 * unit), size = Size(4 * unit, 2 * unit))
    // the stroke is centred on the outline, so its outer edge starts at y = 4, under the cap
    drawRoundRect(
        color,
        topLeft = Offset(8 * unit, 5 * unit),
        size = Size(8 * unit, 16 * unit),
        cornerRadius = CornerRadius(1.5f * unit),
        style = Stroke(width = 2 * unit),
    )
    val fillTop = 20 - 14 * level.coerceIn(0, 100) / 100f
    drawRect(
        color,
        topLeft = Offset(8 * unit, fillTop * unit),
        size = Size(8 * unit, (21 - fillTop) * unit),
    )
}

/** A lightning bolt, next to the battery while it charges */
@Composable
private fun ChargingBolt(color: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        val unit = this.size.width / 24f
        val bolt =
            Path().apply {
                moveTo(13 * unit, 2 * unit)
                lineTo(5 * unit, 14 * unit)
                lineTo(11 * unit, 14 * unit)
                lineTo(10 * unit, 22 * unit)
                lineTo(19 * unit, 9 * unit)
                lineTo(13 * unit, 9 * unit)
                close()
            }
        drawPath(bolt, color)
    }
}

/**
 * A member's battery at the end of a status line: the icon, a bolt while charging and the level, in
 * the line's colour, or in the error colour when it is low
 */
@Composable
fun BatteryLevel(battery: Battery, modifier: Modifier = Modifier) {
    val color = if (battery.isLow) MaterialTheme.colorScheme.error else LocalContentColor.current
    val description =
        stringResource(
            if (battery.isCharging) R.string.map_battery_charging else R.string.map_battery,
            battery.level,
        )
    Row(
        modifier = modifier.clearAndSetSemantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BatteryIcon(battery.level, color, size = 16.dp)
        if (battery.isCharging) ChargingBolt(color, size = 12.dp)
        Spacer(Modifier.width(2.dp))
        Text("${battery.level}%", color = color, maxLines = 1)
    }
}
