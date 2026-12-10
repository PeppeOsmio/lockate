package com.peppeosmio.lockate.ui.screens.history

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.domain.Coordinates
import com.peppeosmio.lockate.service.MapStyleUrls
import com.peppeosmio.lockate.ui.screens.map.resolveMapStyleUrl
import com.peppeosmio.lockate.ui.screens.map.zoomToFitPlace
import com.peppeosmio.lockate.ui.theme.LockateTheme
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.maplibre.compose.camera.CameraAnimation
import org.maplibre.compose.camera.CameraPosition
import org.maplibre.compose.camera.CameraUpdate
import org.maplibre.compose.map.MapState
import org.maplibre.compose.map.rememberMapState
import org.maplibre.compose.material3.AttributionLinks
import org.maplibre.compose.material3.ExpandingAttributionButton
import org.maplibre.compose.style.BaseStyle
import org.maplibre.compose.util.toDpPadding

// the top bar and the day chips under it
private val TOP_CONTROLS_HEIGHT = 128.dp
// the smallest stretch the camera shows around a route, so a day at home isn't zoomed to a house
private const val MIN_FIT_RADIUS_METERS = 300.0
private const val ROUTE_WIDTH_FRACTION = 0.8

/** The share of a route that isn't reached yet at the selected time */
internal const val FUTURE_ALPHA = 0.35f

@Composable
internal fun rememberHistoryMapState(mapStyleUrls: MapStyleUrls, center: Coordinates?): MapState =
    rememberMapState(
        baseStyle =
            BaseStyle.Uri(
                resolveMapStyleUrl(LockateTheme.isDark, mapStyleUrls.light, mapStyleUrls.dark)
            ),
        initialCameraPosition =
            CameraPosition(
                center = (center ?: Coordinates.NAPOLI).toMapLibreComposePosition(),
                zoom = 14.0,
            ),
    )

/** The data licences require showing the attribution declared by the style's sources */
@Composable
internal fun BoxScope.HistoryAttribution(sheetHeight: Dp) {
    ExpandingAttributionButton(
        modifier =
            Modifier.align(Alignment.BottomStart)
                .padding(start = 8.dp, bottom = sheetHeight + 8.dp),
        expandedContent = { attributions, textStyle ->
            AttributionLinks(attributions, textStyle = textStyle, breakWithinAttribution = true)
        },
    )
}

/**
 * Shows all of [points] between the top controls and the sheet, again when the points or the
 * sheet's height change.
 */
@Composable
internal fun FitRouteEffect(mapState: MapState, points: List<Coordinates>, sheetHeight: Dp) {
    val density = LocalDensity.current
    val screenWidthDp = LocalConfiguration.current.screenWidthDp.toDouble()
    val statusBarTop = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
    LaunchedEffect(points, sheetHeight) {
        if (sheetHeight == 0.dp || points.isEmpty()) return@LaunchedEffect
        val center =
            Coordinates(
                latitude = (points.minOf { it.latitude } + points.maxOf { it.latitude }) / 2,
                longitude = (points.minOf { it.longitude } + points.maxOf { it.longitude }) / 2,
            )
        val radius =
            points.maxOf { it.distanceMetersTo(center) }.coerceAtLeast(MIN_FIT_RADIUS_METERS)
        // a map gesture cancels the animation by throwing
        try {
            mapState.animateCamera(
                CameraUpdate(
                    center = center.toMapLibreComposePosition(),
                    zoom =
                        zoomToFitPlace(
                            center.latitude,
                            radius,
                            screenWidthDp,
                            ROUTE_WIDTH_FRACTION,
                        ),
                    padding =
                        PaddingValues(
                                top = statusBarTop + TOP_CONTROLS_HEIGHT,
                                bottom = sheetHeight,
                            )
                            .toDpPadding(LayoutDirection.Ltr),
                ),
                CameraAnimation.Ease { duration = 400.milliseconds },
            )
        } catch (_: CancellationException) {
            currentCoroutineContext().ensureActive()
        }
    }
}

@Composable
internal fun ProjectedAt(
    mapState: MapState,
    coordinates: Coordinates,
    content: @Composable (DpOffset) -> Unit,
) {
    val projection by
        remember(mapState.cameraPosition, coordinates) {
            derivedStateOf {
                mapState.screenLocationFromPosition(coordinates.toMapLibreComposePosition())
            }
        }
    projection?.let { content(it) }
}

/**
 * Hours under a bar of the day, every 3 on a short stretch of today and every 6 on a whole day, and
 * "now" at the end of today. [width] is the bar's.
 */
@OptIn(ExperimentalTime::class)
@Composable
internal fun HourLabels(
    dayStart: Instant,
    dayEnd: Instant,
    isToday: Boolean,
    timeZone: TimeZone,
    width: Dp,
    modifier: Modifier = Modifier,
) {
    val span = dayEnd - dayStart
    val labelWidth = 32.dp
    Box(modifier.fillMaxWidth().height(16.dp)) {
        val step = if (span <= 12.hours) 3 else 6
        var hour = step
        while (true) {
            val time = dayStart + hour.hours
            if (time >= dayEnd - 1.hours) break
            val fraction = ((time - dayStart) / span).toFloat()
            val local = time.toLocalDateTime(timeZone)
            Text(
                local.hour.toString().padStart(2, '0'),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.offset(x = width * fraction - labelWidth / 2).width(labelWidth),
                textAlign = TextAlign.Center,
            )
            hour += step
        }
        Text(
            if (isToday) stringResource(R.string.history_now) else "24",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterEnd),
        )
    }
}

/** An unbroken stretch of a route, either reached by the selected time or after it */
internal data class RouteRun(val points: List<Offset>, val isReached: Boolean)

/**
 * [points] cut into [RouteRun]s at [time] and wherever [isBreak] holds between two points in a row,
 * which aren't joined. Each run is drawn as one line, so it has no seams where its points meet.
 */
@OptIn(ExperimentalTime::class)
internal fun routeRuns(
    points: List<Pair<Instant, Offset>>,
    time: Instant,
    isBreak: (Instant, Instant) -> Boolean,
): List<RouteRun> {
    val runs = mutableListOf<RouteRun>()
    val current = mutableListOf<Offset>()
    var currentReached = false
    fun close() {
        if (current.size >= 2) runs += RouteRun(current.toList(), currentReached)
        current.clear()
    }
    points.zipWithNext().forEach { (a, b) ->
        if (isBreak(a.first, b.first)) {
            close()
            return@forEach
        }
        val reached = b.first <= time
        if (current.isNotEmpty() && reached != currentReached) close()
        if (current.isEmpty()) current += a.second
        current += b.second
        currentReached = reached
    }
    close()
    return runs
}

/** A run of a route in [color]: faded after the selected time */
internal class RouteStroke(val run: RouteRun, val color: Color)

/**
 * [strokes] on a [halo] that keeps them readable on any map. Every halo goes under every line, so a
 * line's halo never cuts into the end of the one before it.
 */
internal fun DrawScope.drawRoutes(strokes: List<RouteStroke>, halo: Color, width: Dp) {
    val paths = strokes.map { stroke ->
        val path =
            Path().apply {
                stroke.run.points.forEachIndexed { i, point ->
                    if (i == 0) moveTo(point.x, point.y) else lineTo(point.x, point.y)
                }
            }
        Triple(path, stroke.color, if (stroke.run.isReached) 1f else FUTURE_ALPHA)
    }
    val haloStyle =
        Stroke(width.toPx() + 4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    val lineStyle = Stroke(width.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    paths.forEach { (path, _, alpha) ->
        drawPath(path, halo.copy(alpha = alpha), style = haloStyle)
    }
    paths.forEach { (path, color, alpha) ->
        drawPath(path, color.copy(alpha = alpha), style = lineStyle)
    }
}
