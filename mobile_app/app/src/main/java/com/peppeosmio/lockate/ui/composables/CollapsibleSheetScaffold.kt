package com.peppeosmio.lockate.ui.composables

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.BottomSheetScaffoldState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetState
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * A [BottomSheetScaffold] that collapses down to its drag handle and [peekContent]: collapsed, only
 * those show, above the gesture bar, and dragging up reveals [sheetContent] under them. [content]
 * receives the collapsed height, e.g. to keep a floating button above the sheet. [sheetMaxHeight]
 * caps [peekContent] and [sheetContent], not the handle above them. The handle is Material's, whose
 * 22 dp under it keep it clear of the gesture bar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollapsibleSheetScaffold(
    sheetContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    scaffoldState: BottomSheetScaffoldState = rememberBottomSheetScaffoldState(),
    sheetMaxHeight: Dp = Dp.Unspecified,
    peekContent: @Composable () -> Unit = {},
    snackbarHost: @Composable (SnackbarHostState) -> Unit = { SnackbarHost(it) },
    content: @Composable (sheetPeekHeight: Dp) -> Unit,
) {
    val density = LocalDensity.current
    var dragHandleHeightPx by remember { mutableIntStateOf(0) }
    var peekHeightPx by remember { mutableIntStateOf(0) }
    var layoutHeightPx by remember { mutableIntStateOf(0) }
    val sheetPeekHeight =
        with(density) {
            (dragHandleHeightPx + peekHeightPx).toDp() +
                WindowInsets.navigationBars.getBottom(density).toDp()
        }

    // Collapsed, the gesture bar's strip under the peek would show the top of the content: it
    // fades in over the first stretch of the drag instead
    val fadePx = with(density) { CONTENT_FADE_DISTANCE.toPx() }
    val collapsedOffsetPx = { layoutHeightPx - with(density) { sheetPeekHeight.toPx() } }
    val sheetState = scaffoldState.bottomSheetState

    BottomSheetScaffold(
        modifier = modifier.onSizeChanged { layoutHeightPx = it.height },
        scaffoldState = scaffoldState,
        sheetPeekHeight = sheetPeekHeight,
        sheetDragHandle = {
            Box(modifier = Modifier.onSizeChanged { dragHandleHeightPx = it.height }) {
                BottomSheetDefaults.DragHandle()
            }
        },
        snackbarHost = snackbarHost,
        sheetContent = {
            Column(
                modifier =
                    Modifier.heightIn(max = sheetMaxHeight)
                        .navigationBarsPadding()
                        .animateContentSize(
                            spring(
                                stiffness = Spring.StiffnessHigh,
                                visibilityThreshold = IntSize.VisibilityThreshold,
                            )
                        )
            ) {
                Column(modifier = Modifier.onSizeChanged { peekHeightPx = it.height }) {
                    peekContent()
                }
                Column(
                    modifier =
                        Modifier.graphicsLayer {
                            val offset =
                                runCatching { sheetState.requireOffset() }.getOrNull()
                                    ?: return@graphicsLayer
                            alpha = ((collapsedOffsetPx() - offset) / fadePx).coerceIn(0f, 1f)
                        }
                ) {
                    sheetContent()
                }
            }
        },
    ) {
        content(sheetPeekHeight)
    }
}

/**
 * Keeps what is aligned to the bottom of the scaffold's content right above the sheet, also while
 * the sheet is open or dragged. The parent must fill the content.
 */
@OptIn(ExperimentalMaterial3Api::class)
fun Modifier.aboveSheet(sheetState: SheetState): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(placeable.width, placeable.height) {
        // the sheet has no offset before its first layout
        val sheetTopPx = runCatching { sheetState.requireOffset() }.getOrNull() ?: return@layout
        placeable.place(0, sheetTopPx.roundToInt() - constraints.maxHeight)
    }
}

private val CONTENT_FADE_DISTANCE = 48.dp

/** How tall the sheet's drag handle is: Material's 4 dp bar with 22 dp above and below */
val SHEET_DRAG_HANDLE_HEIGHT = 48.dp
