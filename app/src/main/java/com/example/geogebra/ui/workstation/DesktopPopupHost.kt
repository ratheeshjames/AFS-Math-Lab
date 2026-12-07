package com.example.geogebra.ui.workstation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.geogebra.ui.keyboard.LocalWorkstationModeActive
import com.example.ui.theme.ClassicBorderDark
import kotlin.math.roundToInt

/**
 * In-frame desktop dropdown entry rendered directly inside the left desktop ComposeView
 * (underneath [DesktopVirtualCursorOverlay]) so that:
 * 1. The virtual mouse cursor ALWAYS stays visible on top of expanded menus.
 * 2. Synthetic mouse clicks from the virtual trackpad select menu & toolbar items cleanly.
 * 3. Dropdowns automatically inherit the scaled desktop [LocalDensity] and authentic
 *    GeoGebra Classic 5 desktop proportions instead of spawning oversized native mobile Popups.
 */
class DesktopPopupEntry(
    val id: String,
    val anchorLeftPx: Float,
    val anchorBottomPx: Float,
    val widthDp: Dp?,
    val minWidthDp: Dp,
    val maxWidthDp: Dp,
    val onDismiss: () -> Unit,
    val content: @Composable ColumnScope.() -> Unit
)

@Stable
class DesktopPopupController {
    var activePopup by mutableStateOf<DesktopPopupEntry?>(null)
        private set

    fun showOrUpdate(entry: DesktopPopupEntry) {
        activePopup = entry
    }

    fun dismiss(id: String? = null) {
        val current = activePopup ?: return
        if (id == null || current.id == id) {
            activePopup = null
        }
    }

    fun dismissActiveWithCallback(): Boolean {
        val current = activePopup ?: return false
        activePopup = null
        current.onDismiss()
        return true
    }
}

val LocalDesktopPopupController = staticCompositionLocalOf<DesktopPopupController?> { null }

/**
 * Renders the active in-frame desktop dropdown strictly inside the desktop viewport,
 * clamped to viewport edges with authentic GeoGebra Classic 5 desktop window styling.
 */
@Composable
fun DesktopPopupLayer(
    controller: DesktopPopupController,
    modifier: Modifier = Modifier
) {
    val entry = controller.activePopup ?: return
    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {
                    val dismissCb = entry.onDismiss
                    controller.dismiss(entry.id)
                    dismissCb()
                }
            )
            .testTag("desktop_popup_scrim")
    ) {
        val containerW = constraints.maxWidth.coerceAtLeast(1)
        val containerH = constraints.maxHeight.coerceAtLeast(1)
        val padPx = with(density) { 4.dp.roundToPx() }
        val estW = with(density) { (entry.widthDp ?: entry.minWidthDp).roundToPx() }

        var panelSize by remember(entry.id) { mutableStateOf(IntSize.Zero) }

        val effectiveW = if (panelSize.width > 0) panelSize.width else estW
        val clampedX = entry.anchorLeftPx
            .roundToInt()
            .coerceIn(padPx, (containerW - effectiveW - padPx).coerceAtLeast(padPx))

        val rawAnchorY = entry.anchorBottomPx.roundToInt()
        val availableBelowPx = (containerH - rawAnchorY - padPx * 2).coerceAtLeast(0)
        val minComfortBelowPx = with(density) { 148.dp.roundToPx() }
        val flipUp = (panelSize.height > 0 && panelSize.height > availableBelowPx && rawAnchorY > containerH / 2) ||
            (panelSize.height == 0 && availableBelowPx < minComfortBelowPx && rawAnchorY > containerH / 2)

        val clampedY = if (flipUp) {
            val approxH = if (panelSize.height > 0) panelSize.height else minComfortBelowPx
            (rawAnchorY - approxH - with(density) { 26.dp.roundToPx() })
                .coerceIn(padPx, (containerH - approxH - padPx).coerceAtLeast(padPx))
        } else {
            val maxY = if (panelSize.height > 0) (containerH - panelSize.height - padPx).coerceAtLeast(padPx) else (containerH - 64).coerceAtLeast(padPx)
            rawAnchorY.coerceIn(padPx, maxY)
        }
        val maxMenuHeightPx = (containerH - padPx * 2).coerceAtLeast(96)
        val maxMenuHeightDp = with(density) { maxMenuHeightPx.toDp() }

        val widthMod = if (entry.widthDp != null) {
            Modifier.width(entry.widthDp)
        } else {
            Modifier.widthIn(min = entry.minWidthDp, max = entry.maxWidthDp)
        }

        val enterProgress = remember(entry.id) { Animatable(0f) }
        LaunchedEffect(entry.id) {
            enterProgress.snapTo(0f)
            enterProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 120, easing = FastOutSlowInEasing)
            )
        }
        val animScale = 0.94f + 0.06f * enterProgress.value

        Surface(
            modifier = Modifier
                .offset { IntOffset(clampedX, clampedY) }
                .graphicsLayer {
                    alpha = enterProgress.value
                    scaleX = animScale
                    scaleY = animScale
                    transformOrigin = if (flipUp) TransformOrigin(0f, 1f) else TransformOrigin(0f, 0f)
                }
                .then(widthMod)
                .heightIn(max = maxMenuHeightDp)
                .onSizeChanged { panelSize = it }
                .border(1.dp, ClassicBorderDark, RoundedCornerShape(3.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .testTag("desktop_popup_panel_${entry.id}"),
            shape = RoundedCornerShape(3.dp),
            color = Color(0xFFFFFFFF),
            shadowElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 3.dp),
                content = entry.content
            )
        }
    }
}

/**
 * Adaptive dropdown menu:
 * - In Landscape Desktop Workstation mode: renders inside [DesktopPopupLayer] at the exact
 *   in-frame desktop anchor position so the desktop mouse cursor remains visible on top and
 *   every menu/toolbar item is selectable via trackpad click or touch.
 * - In Portrait/Mobile mode: delegates to standard Material 3 [DropdownMenu].
 */
@Composable
fun ClassicAdaptiveDropdown(
    popupId: String,
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    anchorLeftInRootPx: Float,
    anchorBottomInRootPx: Float,
    mobileOffset: DpOffset = DpOffset.Zero,
    desktopWidth: Dp? = 212.dp,
    minWidth: Dp = 176.dp,
    maxWidth: Dp = 252.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val inWorkstation = LocalWorkstationModeActive.current
    val popupController = LocalDesktopPopupController.current

    if (inWorkstation && popupController != null) {
        SideEffect {
            if (expanded) {
                popupController.showOrUpdate(
                    DesktopPopupEntry(
                        id = popupId,
                        anchorLeftPx = anchorLeftInRootPx,
                        anchorBottomPx = anchorBottomInRootPx,
                        widthDp = desktopWidth,
                        minWidthDp = minWidth,
                        maxWidthDp = maxWidth,
                        onDismiss = onDismissRequest,
                        content = content
                    )
                )
            } else if (popupController.activePopup?.id == popupId) {
                popupController.dismiss(popupId)
            }
        }
        DisposableEffect(popupController, popupId) {
            onDispose {
                popupController.dismiss(popupId)
            }
        }
    } else {
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = onDismissRequest,
            offset = mobileOffset,
            content = content
        )
    }
}
