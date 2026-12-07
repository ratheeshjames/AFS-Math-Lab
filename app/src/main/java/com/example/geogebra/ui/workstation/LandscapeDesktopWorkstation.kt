package com.example.geogebra.ui.workstation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.geogebra.ui.keyboard.ComputerKeyboardController
import com.example.geogebra.ui.keyboard.ComputerKeyboardInterceptScope
import com.example.geogebra.ui.keyboard.ComputerStyleKeyboardView
import com.example.geogebra.ui.keyboard.LocalWorkstationModeActive
import com.example.geogebra.ui.keyboard.MechanicalSoundEngine
import com.example.ui.theme.*

/**
 * Full-bleed Landscape Mobile Desktop Workstation Split View:
 * - Left pane (resizable, default ~62%): Full-height, edge-to-edge GeoGebra Classic 5 desktop
 *   running inside an isolated child [ComposeView] with scaled virtual desktop [Density],
 *   hosting [DesktopPopupLayer] in-frame so all menus & toolbars scale authentically, stay
 *   underneath the virtual mouse pointer, and accept synthetic trackpad clicks seamlessly.
 * - Right pane (~38%): Permanently docked Classic 5 5-row PC Keyboard on top + Virtual Trackpad
 *   with physical Left/Right mouse buttons below.
 */
@Composable
fun LandscapeDesktopWorkstation(
    splitFraction: Float,
    onSplitFractionChange: (Float) -> Unit,
    keyboardController: ComputerKeyboardController,
    soundEngine: MechanicalSoundEngine,
    cursorController: VirtualCursorController,
    popupController: DesktopPopupController,
    desktopContent: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    val baseDensity = LocalDensity.current
    val parentCompositionContext = rememberCompositionContext()
    val latestDesktopContent = remember { mutableStateOf(desktopContent) }
    latestDesktopContent.value = desktopContent

    val latestSplit by rememberUpdatedState(splitFraction)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(ClassicMenuBarBg)
            .testTag("landscape_desktop_workstation")
    ) {
        val totalWidthPx = with(baseDensity) { maxWidth.toPx() }.coerceAtLeast(1f)
        val clampedSplit = splitFraction.coerceIn(0.45f, 0.74f)
        val minLeft = minOf(240.dp, maxWidth * 0.45f)
        val maxLeft = maxOf(minLeft, maxWidth - minOf(200.dp, maxWidth * 0.34f))
        val leftWidth = (maxWidth * clampedSplit).coerceIn(minLeft, maxLeft)
        val frameH = maxHeight.coerceAtLeast(1.dp)

        // Compute authentic desktop virtual density (~840x500 logical desktop space) so the
        // complete Classic 5 chrome (Menu Bar, 11-icon Toolbar, Algebra, Graphics, Input Bar)
        // fills 100% of the left pane with zero dead letterboxing or wasted header bars.
        val virtualDesktopScale = minOf(leftWidth.value / 840f, frameH.value / 500f)
            .coerceIn(0.45f, 0.96f)
        val desktopDensityState = remember {
            mutableStateOf(
                Density(
                    density = baseDensity.density * virtualDesktopScale,
                    fontScale = 1f
                )
            )
        }
        desktopDensityState.value = Density(
            density = baseDensity.density * virtualDesktopScale,
            fontScale = 1f
        )

        Row(modifier = Modifier.fillMaxSize()) {
            // =====================================================================
            // LEFT PANE: Full-Bleed GeoGebra Classic 5 Desktop + Virtual Cursor
            // =====================================================================
            Box(
                modifier = Modifier
                    .width(leftWidth)
                    .fillMaxHeight()
                    .background(ClassicMenuBarBg)
                    .onSizeChanged { sz ->
                        cursorController.updateDesktopSize(sz.width.toFloat(), sz.height.toFloat())
                    }
                    .testTag("desktop_16_10_frame")
            ) {
                // Isolated child ComposeView so trackpad synthetic MotionEvents NEVER conflict with right-pane gestures
                AndroidView(
                    factory = { ctx ->
                        ComposeView(ctx).apply {
                            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                            setParentCompositionContext(parentCompositionContext)
                            setContent {
                                CompositionLocalProvider(
                                    LocalDensity provides desktopDensityState.value,
                                    LocalWorkstationModeActive provides true,
                                    LocalDesktopPopupController provides popupController
                                ) {
                                    ComputerKeyboardInterceptScope(
                                        hostId = "main",
                                        controller = keyboardController
                                    ) {
                                        Box(modifier = Modifier.fillMaxSize()) {
                                            latestDesktopContent.value()
                                            // In-frame Classic 5 menu & toolbar dropdowns (below mouse pointer!)
                                            DesktopPopupLayer(
                                                controller = popupController,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                    }
                                }
                            }
                            cursorController.attachDesktopView(this)
                        }
                    },
                    update = { view ->
                        cursorController.attachDesktopView(view)
                    },
                    onRelease = { view ->
                        cursorController.detachDesktopView(view)
                    },
                    modifier = Modifier.fillMaxSize()
                )

                // Crisp Desktop Arrow Mouse Cursor rendered ABOVE the entire desktop, menus & dialogs
                DesktopVirtualCursorOverlay(
                    controller = cursorController,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // =====================================================================
            // SLIM RESIZABLE SPLIT DIVIDER (Drag to resize desktop vs keyboard/trackpad)
            // =====================================================================
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(6.dp)
                    .background(Color(0xFFCFD6DF))
                    .border(0.5.dp, Color(0xFF9AA5B2))
                    .pointerInput(Unit) {
                        detectTapGestures(onDoubleTap = { onSplitFractionChange(0.62f) })
                    }
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            onSplitFractionChange(latestSplit + dragAmount.x / totalWidthPx)
                        }
                    }
                    .testTag("workstation_split_divider"),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(2.5.dp)
                        .height(32.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(ClassicActiveBorder.copy(alpha = 0.65f))
                )
            }

            // =====================================================================
            // RIGHT PANE: Permanently Docked PC Keyboard (Top) + Virtual Trackpad (Bottom)
            // =====================================================================
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(Color(0xFFDCE2EA))
            ) {
                // Upper Half: Compact 5-Row Classic 5 PC Keyboard
                ComputerStyleKeyboardView(
                    controller = keyboardController,
                    soundEngine = soundEngine,
                    permanentlyDocked = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // Lower Half: Virtual Trackpad + Physical Left/Right Mouse Buttons
                VirtualTrackpadDeck(
                    cursorController = cursorController,
                    soundEngine = soundEngine,
                    soundEnabled = keyboardController.soundEnabled,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )
            }
        }
    }
}
