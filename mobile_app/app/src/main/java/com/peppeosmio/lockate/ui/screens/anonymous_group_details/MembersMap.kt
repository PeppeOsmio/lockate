package com.peppeosmio.lockate.ui.screens.anonymous_group_details

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.peppeosmio.lockate.domain.Coordinates
import com.peppeosmio.lockate.domain.UserActivity
import com.peppeosmio.lockate.domain.anonymous_group.Place
import com.peppeosmio.lockate.ui.composables.MemberAvatar
import com.peppeosmio.lockate.ui.composables.aboveSheet
import com.peppeosmio.lockate.ui.composables.badgeIcon
import com.peppeosmio.lockate.ui.theme.memberColor
import com.peppeosmio.lockate.utils.UiText
import kotlin.math.atan2
import kotlin.math.sqrt
import kotlinx.coroutines.launch
import org.maplibre.compose.camera.CameraFit
import org.maplibre.compose.camera.CameraUpdate
import org.maplibre.compose.map.MapState
import org.maplibre.compose.map.MaplibreMap
import org.maplibre.compose.material3.AttributionLinks
import org.maplibre.compose.material3.DisappearingCompassButton
import org.maplibre.compose.material3.ExpandingAttributionButton
import org.maplibre.compose.util.DpPadding
import org.maplibre.spatialk.geojson.Position

data class MembersCluster(
    val center: DpOffset,
    val members: List<MapPoint>,
)

fun clusterPoints(
    points: List<Pair<MapPoint, DpOffset>>,
    maxDistance: Dp = 60.dp, // threshold in screen pixels
): List<MembersCluster> {

    if (points.isEmpty()) return emptyList()

    val clusters = mutableListOf<MutableList<Pair<MapPoint, DpOffset>>>()
    val maxDistPx = maxDistance.value

    fun distance(a: DpOffset, b: DpOffset): Float {
        val dx = a.x.value - b.x.value
        val dy = a.y.value - b.y.value
        return sqrt(dx * dx + dy * dy)
    }

    for ((point, screenPos) in points) {
        var added = false

        // Try to assign point to an existing cluster
        for (cluster in clusters) {
            // current center of cluster
            val centerX = cluster.map { it.second.x.value }.average().toFloat()
            val centerY = cluster.map { it.second.y.value }.average().toFloat()
            val center = DpOffset(centerX.dp, centerY.dp)

            if (distance(screenPos, center) <= maxDistPx) {
                cluster += (point to screenPos)
                added = true
                break
            }
        }

        // Otherwise create a new cluster
        if (!added) {
            clusters += mutableListOf(point to screenPos)
        }
    }

    return clusters.map { cluster ->
        val centerX = cluster.map { it.second.x.value }.average().toFloat()
        val centerY = cluster.map { it.second.y.value }.average().toFloat()

        MembersCluster(
            center = DpOffset(centerX.dp, centerY.dp),
            members = cluster.map { it.first },
        )
    }
}

private val BALLOON_PADDING = 4.dp
private val BALLOON_TAIL = 10.dp
private val TAIL_HALF_WIDTH = 6.dp
private val AVATAR_SIZE = 36.dp
private val HALO_WIDTH = 4.dp
// how far the second disc of a group's balloon covers the first
private val GROUP_OVERLAP = 10.dp

/** A balloon's white body, with a soft shadow so it stands out on light maps */
private fun DrawScope.drawBalloon(balloon: Path) {
    drawIntoCanvas {
        it.nativeCanvas.drawPath(
            balloon.asAndroidPath(),
            android.graphics.Paint().apply {
                isAntiAlias = true
                color = android.graphics.Color.WHITE
                setShadowLayer(
                    2.dp.toPx(),
                    0f,
                    1.dp.toPx(),
                    Color.Black.copy(alpha = 0.35f).toArgb(),
                )
            },
        )
    }
}

/**
 * The ring of the selected or followed member, around a disc of [radius]. Lighter than their
 * colour, so it stands out on dark maps too.
 */
private fun DrawScope.drawHalo(memberColor: Color, radius: Float, center: Offset) {
    val width = HALO_WIDTH.toPx()
    drawCircle(
        lerp(memberColor, Color.White, 0.2f).copy(alpha = 0.6f),
        radius = radius + width / 2,
        center = center,
        style = Stroke(width = width),
    )
}

/** The name under a balloon's tip, with the [age] of the position when it isn't recent */
@Composable
private fun MarkerLabel(tip: DpOffset, text: String, age: UiText?, onClick: () -> Unit) {
    val labelWidth = 160.dp
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    Box(
        modifier =
            Modifier.offset(x = tip.x - labelWidth / 2, y = tip.y + 2.dp)
                .width(labelWidth)
                .clickable(interactionSource = null, indication = null, onClick = onClick),
        contentAlignment = Alignment.TopCenter,
    ) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color.White,
            shadowElevation = 1.dp,
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (age != null) {
                    Text(
                        text = age.asString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

/**
 * A member as a white balloon holding their avatar, like Life360: the tip of the balloon is the
 * exact position. The selected member's balloon has a halo in their colour; the name sits under the
 * tip unless [showName] is false, with the age of a position that isn't recent.
 */
@Composable
fun MemberMarker(
    tip: DpOffset,
    member: MapPoint,
    onClick: () -> Unit,
    showName: Boolean = true,
) {
    val diameter = AVATAR_SIZE + BALLOON_PADDING * 2
    val height = diameter + BALLOON_TAIL
    val memberColor = memberColor(member.id, member.isMe).color
    Box(
        modifier =
            Modifier.offset(x = tip.x - diameter / 2, y = tip.y - height)
                .size(width = diameter, height = height)
                .clickable(interactionSource = null, indication = null, onClick = onClick)
    ) {
        Canvas(Modifier.matchParentSize()) {
            val radius = size.width / 2
            drawBalloon(balloonPath(radius, size.height, TAIL_HALF_WIDTH.toPx()))
            if (member.isSelected) {
                drawHalo(memberColor, radius, Offset(radius, radius))
            }
        }
        Box(Modifier.offset(BALLOON_PADDING, BALLOON_PADDING)) {
            MemberAvatar(
                name = member.name,
                memberId = member.id,
                isMe = member.isMe,
                isFaded = member.isFaded,
                size = AVATAR_SIZE,
            )
            if (!member.isFaded) {
                ActivityBadge(
                    activity = member.activity,
                    color = memberColor,
                    size = 18.dp,
                    modifier = Modifier.align(Alignment.BottomEnd).offset(x = 8.dp, y = 6.dp),
                )
            }
        }
    }
    if (showName) MarkerLabel(tip, member.name, member.age, onClick)
}

/**
 * Members too close to tell apart, as one balloon: the first member's avatar and either the
 * second's or "+N", like the dots of a place. [members] come in [groupOrder], so the followed
 * member is the first, with their halo. Their positions differ in age, so the label has none.
 */
@Composable
fun GroupMarker(
    tip: DpOffset,
    members: List<MapPoint>,
    followedId: String?,
    onClick: () -> Unit,
) {
    val width = BALLOON_PADDING * 2 + AVATAR_SIZE * 2 - GROUP_OVERLAP
    val bodyHeight = AVATAR_SIZE + BALLOON_PADDING * 2
    val height = bodyHeight + BALLOON_TAIL
    val first = members.first()
    val firstColor = memberColor(first.id).color
    Box(
        modifier =
            Modifier.offset(x = tip.x - width / 2, y = tip.y - height)
                .size(width = width, height = height)
                .clickable(interactionSource = null, indication = null, onClick = onClick)
    ) {
        Canvas(Modifier.matchParentSize()) {
            drawBalloon(
                groupBalloonPath(size.width, bodyHeight.toPx(), size.height, TAIL_HALF_WIDTH.toPx())
            )
            val avatarRadius = (AVATAR_SIZE / 2).toPx()
            val firstCenter = Offset(BALLOON_PADDING.toPx() + avatarRadius, bodyHeight.toPx() / 2)
            val secondCenter = firstCenter + Offset((AVATAR_SIZE - GROUP_OVERLAP).toPx(), 0f)
            // white rims, so the overlapping discs stay apart
            drawCircle(Color.White, avatarRadius + 2.dp.toPx(), secondCenter)
            drawCircle(Color.White, avatarRadius + 2.dp.toPx(), firstCenter)
            if (first.id == followedId) {
                drawHalo(firstColor, avatarRadius + 2.dp.toPx(), firstCenter)
            }
        }
        val secondOffset = BALLOON_PADDING + AVATAR_SIZE - GROUP_OVERLAP
        if (members.size == 2) {
            MemberAvatar(
                modifier = Modifier.offset(secondOffset, BALLOON_PADDING),
                name = members[1].name,
                memberId = members[1].id,
                isFaded = members[1].isFaded,
                size = AVATAR_SIZE,
            )
        } else {
            Box(
                modifier =
                    Modifier.offset(secondOffset, BALLOON_PADDING)
                        .size(AVATAR_SIZE)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "+${members.size - 1}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        MemberAvatar(
            // a faded one is see-through, and the disc behind it must not show
            modifier =
                Modifier.offset(BALLOON_PADDING, BALLOON_PADDING)
                    .background(Color.White, CircleShape),
            name = first.name,
            memberId = first.id,
            isFaded = first.isFaded,
            size = AVATAR_SIZE,
        )
    }
    MarkerLabel(
        tip,
        groupLabel(members.map { it.name }).asString(),
        age = null,
        onClick = onClick,
    )
}

/** How a member is moving, on the map: their colour on a white disc at the avatar's corner */
@Composable
private fun ActivityBadge(
    activity: UserActivity,
    color: Color,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val icon = activity.badgeIcon() ?: return
    Box(
        modifier =
            modifier
                .shadow(elevation = 1.dp, shape = CircleShape)
                .size(size)
                .background(Color.White, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(size * 0.7f),
        )
    }
}

/** A place of [radius] with a tail down to the tip at [height], [halfTail] wide on each side */
private fun balloonPath(radius: Float, height: Float, halfTail: Float): Path {
    val joinY = radius + sqrt(radius * radius - halfTail * halfTail)
    return Path().apply {
        moveTo(radius, height)
        lineTo(radius - halfTail, joinY)
        arcTo(
            rect = Rect(0f, 0f, radius * 2, radius * 2),
            startAngleDegrees =
                Math.toDegrees(atan2(joinY - radius, -halfTail).toDouble()).toFloat(),
            sweepAngleDegrees =
                360f - 2 * Math.toDegrees(atan2(halfTail, joinY - radius).toDouble()).toFloat(),
            forceMoveTo = false,
        )
        close()
    }
}

/** A pill [width] wide and [bodyHeight] tall, with a tail down to the tip at [height] */
private fun groupBalloonPath(
    width: Float,
    bodyHeight: Float,
    height: Float,
    halfTail: Float,
): Path {
    val radius = bodyHeight / 2
    return Path().apply {
        addRoundRect(RoundRect(0f, 0f, width, bodyHeight, CornerRadius(radius)))
        moveTo(width / 2 - halfTail, bodyHeight - 1f)
        lineTo(width / 2, height)
        lineTo(width / 2 + halfTail, bodyHeight - 1f)
        close()
    }
}

/**
 * The user's own position, drawn like Google Maps' blue dot: a white-ringed dot with a soft pulse
 * and a beam fading out in the heading direction.
 */
@Composable
fun MyMarker(center: DpOffset, orientation: Float?, isOld: Boolean) {
    val color = MaterialTheme.colorScheme.primary.let { if (isOld) it.copy(alpha = 0.5f) else it }
    val dotSize = 18.dp
    val haloRadius = 20.dp
    val ringWidth = 3.dp
    val beamRadius = 56.dp
    val markerSize = beamRadius * 2

    val pulse =
        rememberInfiniteTransition(label = "myMarkerPulse")
            .animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec =
                    infiniteRepeatable(tween(durationMillis = 2200, easing = LinearEasing)),
                label = "myMarkerPulseProgress",
            )

    Box(
        modifier =
            Modifier.offset(x = center.x - markerSize / 2, y = center.y - markerSize / 2)
                .size(markerSize)
    ) {
        Canvas(Modifier.matchParentSize()) {
            val c = Offset(size.width / 2f, size.height / 2f)

            orientation?.let { heading ->
                val radius = beamRadius.toPx()
                drawArc(
                    brush =
                        Brush.radialGradient(
                            colors =
                                listOf(
                                    color.copy(alpha = if (isOld) 0.3f else 0.55f),
                                    Color.Transparent,
                                ),
                            center = c,
                            radius = radius,
                        ),
                    startAngle = beamStartAngle(heading, BEAM_SPREAD_DEGREES),
                    sweepAngle = BEAM_SPREAD_DEGREES,
                    useCenter = true,
                    topLeft = Offset(c.x - radius, c.y - radius),
                    size = Size(radius * 2, radius * 2),
                )
            }

            if (!isOld) {
                drawCircle(
                    color = color.copy(alpha = 0.18f),
                    radius = haloRadius.toPx(),
                    center = c,
                )
                val minRadius = (dotSize / 2).toPx()
                val maxRadius = haloRadius.toPx()
                drawCircle(
                    color = color.copy(alpha = 0.3f * (1f - pulse.value)),
                    radius = minRadius + (maxRadius - minRadius) * pulse.value,
                    center = c,
                )
            }
        }

        Box(
            modifier =
                Modifier.align(Alignment.Center)
                    .shadow(elevation = 3.dp, shape = CircleShape)
                    .size(dotSize)
                    .background(Color.White, CircleShape)
                    .padding(ringWidth)
                    .background(color, CircleShape)
        )
    }
}

private const val BEAM_SPREAD_DEGREES = 70f

// around the members of a tapped group: their balloons above their positions, their labels and the
// my-location button below
private val GROUP_TOP_MARGIN = 64.dp
private val GROUP_BOTTOM_MARGIN = 112.dp
private val GROUP_SIDE_MARGIN = 56.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MembersMap(
    modifier: Modifier = Modifier,
    mapState: MapState,
    membersPoints: List<MapPoint>?,
    places: List<Place>,
    selectedPlaceId: String?,
    onTapPlace: (placeId: String) -> Unit,
    myPoint: MapPoint?,
    myDeviceOrientation: Float?,
    compassTopPadding: Dp,
    bottomPadding: Dp,
    sheetState: SheetState,
    // the bottom of the top bar and of the notice under it, read when a group is tapped
    topBarsBottom: () -> Dp,
    followedMemberId: String?,
    onTapMember: (memberId: String) -> Unit,
    onTapSpot: (memberIds: List<String>) -> Unit,
    onFitGroup: () -> Unit,
) {
    val coroutineScope = rememberCoroutineScope()

    val animatedMembersPoints = membersPoints?.map { point ->
        key(point.id) {
            val coordinates by animateCoordinatesAsState(point.coordinates)
            point.copy(coordinates = coordinates)
        }
    }
    val animatedMyPoint = myPoint?.let { point ->
        key(point.id) {
            val coordinates by animateCoordinatesAsState(point.coordinates)
            point.copy(coordinates = coordinates)
        }
    }

    val pointsClusters by
        remember(mapState.cameraPosition, animatedMembersPoints, followedMemberId) {
            derivedStateOf {
                // null until the map is laid out
                val onScreen =
                    (animatedMembersPoints ?: emptyList()).mapNotNull { point ->
                        val screen =
                            mapState.screenLocationFromPosition(
                                point.coordinates.toMapLibreComposePosition()
                            ) ?: return@mapNotNull null
                        point to screen
                    }
                // the selected member keeps their own balloon, drawn last so it's on top; a
                // followed one stays in their group, first and with their halo
                val (alone, grouped) =
                    onScreen.partition { (point, _) ->
                        point.isSelected && point.id != followedMemberId
                    }
                clusterPoints(grouped) +
                    alone.map { (point, screen) ->
                        MembersCluster(screen, listOf(point))
                    }
            }
        }

    val myPointProjection by
        remember(mapState.cameraPosition, animatedMyPoint) {
            derivedStateOf {
                animatedMyPoint?.let {
                    mapState.screenLocationFromPosition(it.coordinates.toMapLibreComposePosition())
                }
            }
        }

    Box(modifier = modifier.clipToBounds()) {
        MaplibreMap(modifier = Modifier.fillMaxSize(), state = mapState) {
            DisappearingCompassButton(
                modifier =
                    Modifier.align(Alignment.TopEnd)
                        .padding(start = 8.dp, end = 8.dp, bottom = 8.dp, top = compassTopPadding)
            )
            // The data licences require showing the attribution declared by the style's sources
            ExpandingAttributionButton(
                modifier =
                    Modifier.align(Alignment.BottomStart)
                        .aboveSheet(sheetState)
                        // leaves room for the my-location button, so the text wraps instead of
                        // going under it
                        .padding(start = 8.dp, end = 88.dp, bottom = 8.dp),
                expandedContent = { attributions, textStyle ->
                    AttributionLinks(
                        attributions,
                        textStyle = textStyle,
                        breakWithinAttribution = true,
                    )
                },
            )
        }

        // TODO consider returning to rendering via maplibre native layers

        places.firstOrNull { it.id == selectedPlaceId }?.let { PlaceOverlay(mapState, it) }
        places.forEach { place ->
            key(place.id) {
                PlacePin(mapState, place, place.id == selectedPlaceId) {
                    onTapPlace(place.id)
                }
            }
        }

        // from the bottom: place pins, this phone's dot, the members, so a member's balloon is
        // never hidden by a pin
        myPointProjection?.let {
            MyMarker(
                center = DpOffset(x = it.x, y = it.y),
                orientation = myDeviceOrientation,
                isOld = myPoint!!.isFaded,
            )
        }
        val selectedTip =
            pointsClusters.firstOrNull { it.members.singleOrNull()?.isSelected == true }?.center
        pointsClusters.forEach { cluster ->
            if (cluster.members.size == 1) {
                val member = cluster.members.first()
                MemberMarker(
                    tip = cluster.center,
                    member = member,
                    onClick = { onTapMember(member.id) },
                    showName = member.isSelected || !isLabelCovered(cluster.center, selectedTip),
                )
            } else {
                val members = groupOrder(cluster.members, followedMemberId)
                GroupMarker(
                    tip = cluster.center,
                    members = members,
                    followedId = followedMemberId,
                    onClick = {
                        val camera = mapState.cameraPosition
                        if (
                            isSameSpot(members.map { it.coordinates }) ||
                                camera.zoom >= MAX_GROUP_ZOOM
                        ) {
                            onTapSpot(members.map { it.id })
                            return@GroupMarker
                        }
                        onFitGroup()
                        coroutineScope.launch {
                            val fitted =
                                mapState.cameraForCoordinates(
                                    members.map { it.coordinates.toMapLibreComposePosition() },
                                    CameraFit(
                                        bearing = camera.bearing,
                                        pitch = camera.pitch,
                                        fitPadding =
                                            DpPadding(
                                                left = GROUP_SIDE_MARGIN,
                                                top = topBarsBottom() + GROUP_TOP_MARGIN,
                                                right = GROUP_SIDE_MARGIN,
                                                bottom = bottomPadding + GROUP_BOTTOM_MARGIN,
                                            ),
                                    ),
                                )
                            mapState.animateCamera(
                                if (isGroupFitUseful(camera.zoom, fitted.zoom)) {
                                    CameraUpdate(
                                        center = fitted.center,
                                        zoom = fitted.zoom.coerceAtMost(MAX_GROUP_ZOOM),
                                    )
                                } else {
                                    CameraUpdate(
                                        center =
                                            Position(
                                                longitude =
                                                    members
                                                        .map { it.coordinates.longitude }
                                                        .average(),
                                                latitude =
                                                    members
                                                        .map { it.coordinates.latitude }
                                                        .average(),
                                            ),
                                        zoom = groupZoomStep(camera.zoom),
                                    )
                                }
                            )
                        }
                    },
                )
            }
            //          This is a debug yellow dot positioned exactly on the coordinates.
            //          Box(
            //              modifier = Modifier
            //                  .size(4.dp)
            //                  .offset(cluster.center.x, cluster.center.y)
            //                      // anchor = center of the place (16.dp)
            //                      translationX = -2.dp.toPx()
            //                      translationY = -2.dp.toPx()
            //                  }
            //                  .background(
            //                      Color.Yellow, CircleShape
            //                  ))
        }
    }
}

/** [content] at the screen point of [coordinates], following the camera */
@Composable
fun ProjectedAt(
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
