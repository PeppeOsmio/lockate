package com.peppeosmio.lockate.ui.screens.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.domain.Coordinates
import com.peppeosmio.lockate.domain.UserActivity
import com.peppeosmio.lockate.domain.anonymous_group.Place
import com.peppeosmio.lockate.ui.screens.anonymous_group_details.MapPoint
import com.peppeosmio.lockate.ui.screens.anonymous_group_details.MemberMarker
import com.peppeosmio.lockate.ui.screens.anonymous_group_details.PlacePin
import com.peppeosmio.lockate.ui.screens.map.resolveMapStyleUrl
import com.peppeosmio.lockate.ui.theme.LockateTheme
import org.maplibre.compose.camera.CameraPosition
import org.maplibre.compose.interaction.MapInteractions
import org.maplibre.compose.map.MapState
import org.maplibre.compose.map.MaplibreMap
import org.maplibre.compose.map.rememberMapState
import org.maplibre.compose.material3.AttributionLinks
import org.maplibre.compose.material3.ExpandingAttributionButton
import org.maplibre.compose.style.BaseStyle
import org.maplibre.compose.util.toDpPadding

private val CENTER = Coordinates.NAPOLI

// made up, near the centre: one member walking, one who hasn't moved for a while, and a place
private val DEMO_MEMBERS =
    listOf(
        MapPoint(
            id = "demo-marco",
            name = "Marco",
            coordinates = Coordinates(CENTER.latitude + 0.0012, CENTER.longitude - 0.0045),
            isOld = false,
            isSelected = false,
            activity = UserActivity.OnFoot,
        ),
        MapPoint(
            id = "demo-sara",
            name = "Sara",
            coordinates = Coordinates(CENTER.latitude + 0.0034, CENTER.longitude + 0.0036),
            isOld = true,
            isSelected = false,
        ),
    )

/**
 * A still map of a made-up group, behind the welcome. [bottomPadding]: about what covers the bottom
 * of the map, so the group sits in what stays visible; [coveredHeight]: exactly what covers it, so
 * the attribution sits just above it.
 */
@Composable
fun WelcomeMap(modifier: Modifier = Modifier, bottomPadding: Dp, coveredHeight: Dp) {
    val place =
        Place(
            id = "demo-home",
            name = stringResource(R.string.onboarding_demo_place),
            center = Coordinates(CENTER.latitude - 0.0026, CENTER.longitude + 0.0026),
            radiusMeters = 120.0,
        )
    val mapState =
        rememberMapState(
            baseStyle =
                BaseStyle.Uri(
                    resolveMapStyleUrl(LockateTheme.isDark, customLight = null, customDark = null)
                ),
            initialCameraPosition =
                CameraPosition(
                    center = CENTER.toMapLibreComposePosition(),
                    zoom = 14.5,
                    padding =
                        PaddingValues(bottom = bottomPadding).toDpPadding(LayoutDirection.Ltr),
                ),
        )
    Box(modifier) {
        MaplibreMap(state = mapState, interactions = MapInteractions.None) {
            // The data licences require showing the attribution declared by the style's sources.
            // It collapses only on a gesture, so on this still map it stays open: under the group
            ExpandingAttributionButton(
                modifier =
                    Modifier.align(Alignment.BottomStart)
                        .padding(start = 8.dp, end = 8.dp, bottom = coveredHeight + 8.dp),
                expandedContent = { attributions, textStyle ->
                    AttributionLinks(
                        attributions,
                        textStyle = textStyle,
                        breakWithinAttribution = true,
                    )
                },
            )
        }
        PlacePin(mapState, place, isSelected = false, onClick = {})
        DEMO_MEMBERS.forEach { member ->
            DemoMarker(mapState, member.coordinates) { tip ->
                MemberMarker(tip = tip, member = member, onClick = {})
            }
        }
    }
}

@Composable
private fun DemoMarker(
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

/** The launcher icon's mark on its disc */
@Composable
fun AppMark() {
    Box(
        modifier =
            Modifier.size(56.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
        contentAlignment = Alignment.Center,
    ) {
        // a launcher shows the middle 72 dp of the 108 dp adaptive foreground: 84 dp on a 56 dp
        // disc
        Icon(
            painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.requiredSize(84.dp),
        )
    }
}
