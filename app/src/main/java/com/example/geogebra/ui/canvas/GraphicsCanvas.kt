package com.example.geogebra.ui.canvas

import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.geogebra.engine.ExpressionParser
import com.example.geogebra.engine.GeoKernel
import com.example.geogebra.engine.GeometryMath
import com.example.geogebra.model.*
import com.example.geogebra.ui.workstation.LocalVirtualCursorController
import com.example.geogebra.viewmodel.GeoGebraUiState
import com.example.ui.theme.*
import kotlin.math.*

@Composable
fun GraphicsCanvas(
    state: GeoGebraUiState,
    onCanvasSizeChanged: (Float, Float) -> Unit,
    onTap: (Float, Float) -> Unit,
    onLongPress: (Float, Float) -> Unit,
    onObjectLongPress: (String, Float, Float) -> Unit,
    onSelectObject: (String) -> Unit,
    onDeleteObject: (String) -> Unit,
    onToggleObjectVisibility: (String) -> Unit,
    onToggleObjectLabel: (String) -> Unit,
    onDragStart: (Float, Float, Float) -> Unit,
    onDragMove: (Float, Float, Float, Float, Float) -> Unit,
    onDragEnd: (Float, Float, Float) -> Unit,
    onPinchZoomPan: (Float, Float, Double, Float, Float) -> Unit,
    onSliderChange: (String, Double) -> Unit,
    onSliderToggleAnim: (String) -> Unit,
    onToggleAnySliderAnim: () -> Unit,
    onMoveControlStart: () -> Unit,
    onMoveControl: (String, Float, Float) -> Unit,
    onButtonClick: (String) -> Unit,
    onCheckBoxToggle: (String) -> Unit,
    onInputBoxSubmit: (String, String) -> Unit,
    onLabelDragStart: () -> Unit = {},
    onMoveLabel: (String, Float, Float) -> Unit = { _, _, _ -> },
    onResetLabelOffset: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val fingerOffsetPx = with(density) { 48.dp.toPx() }
    val context = LocalContext.current

    val curOnTap by rememberUpdatedState(onTap)
    val curOnLongPress by rememberUpdatedState(onLongPress)
    val curOnDragStart by rememberUpdatedState(onDragStart)
    val curOnDragMove by rememberUpdatedState(onDragMove)
    val curOnDragEnd by rememberUpdatedState(onDragEnd)
    val curOnPinchZoomPan by rememberUpdatedState(onPinchZoomPan)
    val curOnLabelDragStart by rememberUpdatedState(onLabelDragStart)
    val curOnMoveLabel by rememberUpdatedState(onMoveLabel)
    val curOnResetLabelOffset by rememberUpdatedState(onResetLabelOffset)
    val curMarqueeMode by rememberUpdatedState(state.marqueeMode)
    val labelHitBoxes = remember { HashMap<String, Rect>() }
    var lastLabelTapId by remember { mutableStateOf<String?>(null) }
    var lastLabelTapTime by remember { mutableStateOf(0L) }

    // Cache decoded ImageBitmaps by URI string
    val imageCache = remember { mutableStateMapOf<String, ImageBitmap?>() }
    val imageUris = state.visibleObjects.mapNotNull { (it.evaluated as? EvaluatedValue.ImageVal)?.uriString }.distinct()
    LaunchedEffect(imageUris) {
        imageUris.forEach { uriStr ->
            if (uriStr !in imageCache) {
                imageCache[uriStr] = runCatching {
                    context.contentResolver.openInputStream(Uri.parse(uriStr))?.use { stream ->
                        BitmapFactory.decodeStream(stream)?.asImageBitmap()
                    }
                }.getOrNull()
            }
        }
    }

    val numericVars = remember(state.visibleObjects) {
        state.visibleObjects.mapNotNull { o ->
            (o.evaluated as? EvaluatedValue.NumberVal)?.let { o.name to it.value }
        }.toMap()
    }

    val visibleAnimatables = remember(state.visibleObjects) {
        state.visibleObjects.filter {
            it.isVisibleEvaluated && (it.definition is GeoDefinition.SliderDef || it.definition is GeoDefinition.PointOnObject)
        }
    }
    val anyAnimRunning = remember(visibleAnimatables) {
        visibleAnimatables.any {
            (it.definition as? GeoDefinition.SliderDef)?.animating == true ||
                (it.definition as? GeoDefinition.PointOnObject)?.animating == true
        }
    }

    val virtualCursor = LocalVirtualCursorController.current

    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .background(state.preferences.graphics.backgroundColorArgb.toComposeColor())
            .onSizeChanged { onCanvasSizeChanged(it.width.toFloat(), it.height.toFloat()) }
            .onGloballyPositioned { coords ->
                virtualCursor?.updateCanvasBoundsInDesktop(coords.boundsInRoot())
            }
            .testTag("graphics_canvas")
    ) {
        // Main 60fps Geometry Canvas (Tap, Drag, Pinch/Pan, and Classic 5 Long-Press Context Menu)
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .pointerInput(state.activeTool, state.activeCustomMacroId) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val downPos = down.position
                        var moved = false
                        var multiTouch = false
                        var longPressed = false
                        var lastPos = downPos
                        var dragStarted = false
                        var draggingLabelId: String? = null
                        val hitLabelAtDown: String? = if (state.activeTool == GeoTool.MOVE && !curMarqueeMode) {
                            labelHitBoxes.entries.firstOrNull { (_, rect) -> rect.contains(downPos) }?.key
                        } else null
                        val touchSlop = viewConfiguration.touchSlop.coerceAtLeast(12f)
                        val longPressTimeout = viewConfiguration.longPressTimeoutMillis.coerceIn(380L, 520L)
                        val downTimeMs = System.currentTimeMillis()

                        while (true) {
                            val remaining = if (!dragStarted && !multiTouch && !longPressed) {
                                (longPressTimeout - (System.currentTimeMillis() - downTimeMs)).coerceAtLeast(1L)
                            } else {
                                Long.MAX_VALUE
                            }
                            val event = if (remaining < Long.MAX_VALUE) {
                                withTimeoutOrNull(remaining) { awaitPointerEvent() }
                            } else {
                                awaitPointerEvent()
                            }

                            if (event == null) {
                                // Long-press fired while finger held still -> Classic 5 right-click menu!
                                longPressed = true
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                curOnLongPress(downPos.x, downPos.y)
                                // Drain remaining pointer events until released
                                do {
                                    val drain = awaitPointerEvent()
                                    drain.changes.forEach { it.consume() }
                                } while (drain.changes.any { it.pressed })
                                break
                            }

                            val activePointers = event.changes.filter { it.pressed }
                            if (activePointers.isEmpty()) break

                            if (activePointers.size >= 2) {
                                multiTouch = true
                                if (dragStarted && draggingLabelId == null) {
                                    curOnDragEnd(lastPos.x, lastPos.y, fingerOffsetPx)
                                    dragStarted = false
                                }
                                draggingLabelId = null
                                val zoom = event.calculateZoom()
                                val pan = event.calculatePan()
                                val centroid = event.calculateCentroid()
                                if (zoom != 1f || pan != Offset.Zero) {
                                    curOnPinchZoomPan(centroid.x, centroid.y, zoom.toDouble(), pan.x, pan.y)
                                }
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            } else if (activePointers.size == 1 && !multiTouch) {
                                val change = activePointers.first()
                                val pos = change.position
                                val dist = (pos - downPos).getDistance()
                                if (!dragStarted && dist > touchSlop) {
                                    dragStarted = true
                                    moved = true
                                    if (hitLabelAtDown != null) {
                                        draggingLabelId = hitLabelAtDown
                                        curOnLabelDragStart()
                                    } else {
                                        curOnDragStart(downPos.x, downPos.y, fingerOffsetPx)
                                    }
                                }
                                if (dragStarted) {
                                    val dx = pos.x - lastPos.x
                                    val dy = pos.y - lastPos.y
                                    val labelId = draggingLabelId
                                    if (labelId != null) {
                                        curOnMoveLabel(labelId, dx, dy)
                                    } else {
                                        curOnDragMove(pos.x, pos.y, dx, dy, fingerOffsetPx)
                                    }
                                    lastPos = pos
                                    change.consume()
                                }
                            }
                        }

                        if (!longPressed) {
                            if (dragStarted && !multiTouch) {
                                if (draggingLabelId == null) {
                                    curOnDragEnd(lastPos.x, lastPos.y, fingerOffsetPx)
                                }
                            } else if (!moved && !multiTouch) {
                                val now = System.currentTimeMillis()
                                if (hitLabelAtDown != null && hitLabelAtDown == lastLabelTapId && (now - lastLabelTapTime) < 360L) {
                                    curOnResetLabelOffset(hitLabelAtDown)
                                    lastLabelTapId = null
                                } else {
                                    lastLabelTapId = hitLabelAtDown
                                    lastLabelTapTime = now
                                    curOnTap(downPos.x, downPos.y)
                                }
                            }
                        }
                    }
                }
        ) {
            labelHitBoxes.clear()
            clipRect(left = 0f, top = 0f, right = size.width, bottom = size.height) {
                drawScene(
                    state = state,
                    viewCenter = state.viewCenter,
                    scaleX = state.scaleX,
                    scaleY = state.scaleY,
                    numericVars = numericVars,
                    imageCache = imageCache,
                    showOverlays = true,
                    labelHitBoxes = labelHitBoxes
                )
            }
        }

        // Authentic Classic 5 On-Canvas Sliders, Buttons, Check Boxes, Input Boxes (movable + long-pressable)
        OnCanvasInteractiveControls(
            state = state,
            onSliderChange = onSliderChange,
            onSliderToggleAnim = onSliderToggleAnim,
            onSelectObject = onSelectObject,
            onDeleteObject = onDeleteObject,
            onToggleObjectVisibility = onToggleObjectVisibility,
            onToggleObjectLabel = onToggleObjectLabel,
            onObjectLongPress = onObjectLongPress,
            onMoveControlStart = onMoveControlStart,
            onMoveControl = onMoveControl,
            onButtonClick = onButtonClick,
            onCheckBoxToggle = onCheckBoxToggle,
            onInputBoxSubmit = onInputBoxSubmit
        )

        // Classic 5 Bottom-Left Play/Pause Animation Button (appears whenever sliders or path points exist)
        if (visibleAnimatables.isNotEmpty()) {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 10.dp, bottom = if (state.preferences.graphics.showCursorCoordinates && state.cursorWorldPos != null) 42.dp else 10.dp)
                    .size(34.dp)
                    .testTag("canvas_animation_toggle"),
                shape = CircleShape,
                color = if (anyAnimRunning) ClassicActiveFill else Color(0xE8FFFFFF),
                shadowElevation = 2.dp,
                border = androidx.compose.foundation.BorderStroke(1.dp, if (anyAnimRunning) ClassicActiveBorder else ClassicBorderDark)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable { onToggleAnySliderAnim() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (anyAnimRunning) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (anyAnimRunning) "Pause animation" else "Play animation",
                        modifier = Modifier.size(18.dp),
                        tint = if (anyAnimRunning) ClassicActiveBorder else ClassicTextPrimary
                    )
                }
            }
        }

        // Optional Cursor Coordinates HUD (Graphics Preferences -> Show Mouse/Cursor Coordinates)
        if (state.preferences.graphics.showCursorCoordinates && state.cursorWorldPos != null) {
            val cp = state.cursorWorldPos
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp),
                color = Color(0xE8FFFFFF),
                shape = RoundedCornerShape(4.dp),
                shadowElevation = 2.dp
            ) {
                Text(
                    text = "(${GeometryMath.formatNumber(cp.x, state.preferences)}, ${GeometryMath.formatNumber(cp.y, state.preferences)})",
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        // Touch-Offset 2x Magnifier Loupe in Top-Right Corner
        AnimatedVisibility(
            visible = state.loupe.active,
            enter = fadeIn(tween(110)) + scaleIn(initialScale = 0.88f, animationSpec = tween(130)),
            exit = fadeOut(tween(90)) + scaleOut(targetScale = 0.90f, animationSpec = tween(100)),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(12.dp)
        ) {
            MagnifierLoupeOverlay(
                state = state,
                numericVars = numericVars,
                imageCache = imageCache
            )
        }
    }
}

@Composable
private fun MagnifierLoupeOverlay(
    state: GeoGebraUiState,
    numericVars: Map<String, Double>,
    imageCache: Map<String, ImageBitmap?>,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(116.dp)
                .shadow(6.dp, CircleShape)
                .clip(CircleShape)
                .background(state.preferences.graphics.backgroundColorArgb.toComposeColor())
                .border(2.5.dp, ClassicActiveBorder, CircleShape)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                // Render 2x zoomed scene centered strictly on the touch-offset world position!
                drawScene(
                    state = state,
                    viewCenter = state.loupe.targetWorldPos,
                    scaleX = state.scaleX * 2.0,
                    scaleY = state.scaleY * 2.0,
                    numericVars = numericVars,
                    imageCache = imageCache,
                    showOverlays = false
                )
                // Crisp crosshair in center of loupe
                val cx = size.width * 0.5f
                val cy = size.height * 0.5f
                drawLine(GgbHighlightRed, Offset(cx - 14f, cy), Offset(cx + 14f, cy), strokeWidth = 2f)
                drawLine(GgbHighlightRed, Offset(cx, cy - 14f), Offset(cx, cy + 14f), strokeWidth = 2f)
                drawCircle(GgbFreePointBlue, radius = 4f, center = Offset(cx, cy))
            }
        }
        Spacer(Modifier.height(4.dp))
        Surface(
            color = Color(0xEE1F2328),
            shape = RoundedCornerShape(4.dp)
        ) {
            val pos = state.loupe.targetWorldPos
            val coord = "(${GeometryMath.formatNumber(pos.x, state.preferences)}, ${GeometryMath.formatNumber(pos.y, state.preferences)})"
            val label = if (state.loupe.snapLabel != null) "${state.loupe.snapLabel} · $coord" else coord
            Text(
                text = label,
                color = Color.White,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
private fun BoxScope.OnCanvasInteractiveControls(
    state: GeoGebraUiState,
    onSliderChange: (String, Double) -> Unit,
    onSliderToggleAnim: (String) -> Unit,
    onSelectObject: (String) -> Unit,
    onDeleteObject: (String) -> Unit,
    onToggleObjectVisibility: (String) -> Unit,
    onToggleObjectLabel: (String) -> Unit,
    onObjectLongPress: (String, Float, Float) -> Unit,
    onMoveControlStart: () -> Unit,
    onMoveControl: (String, Float, Float) -> Unit,
    onButtonClick: (String) -> Unit,
    onCheckBoxToggle: (String) -> Unit,
    onInputBoxSubmit: (String, String) -> Unit
) {
    val w = state.canvasWidthPx.coerceAtLeast(300f)
    val h = state.canvasHeightPx.coerceAtLeast(300f)
    val largeCb = state.preferences.advanced.checkboxSize == CheckboxSize.LARGE
    val includeHidden = state.activeTool == GeoTool.SHOW_HIDE_OBJECT

    state.visibleObjects.filter { includeHidden || it.isVisibleEvaluated }.forEach { obj ->
        val isSelected = obj.id in state.selectedObjectIds
        val isFaded = (obj.id in state.showHidePendingIds) || (includeHidden && !obj.isVisibleEvaluated)
        when (val def = obj.definition) {
            is GeoDefinition.SliderDef -> {
                key(obj.id) {
                    ClassicSliderOverlay(
                        obj = obj,
                        def = def,
                        prefs = state.preferences,
                        activeTool = state.activeTool,
                        isSelected = isSelected,
                        isFaded = isFaded,
                        canvasWidthPx = w,
                        canvasHeightPx = h,
                        onValueChange = { onSliderChange(obj.id, it) },
                        onSelect = { onSelectObject(obj.id) },
                        onDelete = { onDeleteObject(obj.id) },
                        onToggleVisibility = { onToggleObjectVisibility(obj.id) },
                        onToggleLabel = { onToggleObjectLabel(obj.id) },
                        onLongPress = { sx, sy -> onObjectLongPress(obj.id, sx, sy) },
                        onMoveStart = onMoveControlStart,
                        onMoveDelta = { dx, dy -> onMoveControl(obj.id, dx, dy) }
                    )
                }
            }
            is GeoDefinition.ButtonDef -> {
                key(obj.id) {
                    MovableLongPressControl(
                        obj = obj,
                        fracX = def.screenFracX,
                        fracY = def.screenFracY,
                        canvasWidthPx = w,
                        canvasHeightPx = h,
                        estWidthPx = 130f,
                        estHeightPx = 56f,
                        activeTool = state.activeTool,
                        onTap = { onButtonClick(obj.id) },
                        onDelete = { onDeleteObject(obj.id) },
                        onToggleVisibility = { onToggleObjectVisibility(obj.id) },
                        onToggleLabel = { onToggleObjectLabel(obj.id) },
                        onLongPress = { sx, sy -> onObjectLongPress(obj.id, sx, sy) },
                        onMoveStart = onMoveControlStart,
                        onMoveDelta = { dx, dy -> onMoveControl(obj.id, dx, dy) }
                    ) {
                        Box(
                            modifier = Modifier
                                .background(
                                    Brush.verticalGradient(listOf(ClassicToolbarTop, ClassicToolbarBottom)),
                                    RoundedCornerShape(4.dp)
                                )
                                .border(
                                    if (isSelected) 1.5.dp else 1.dp,
                                    if (isSelected) ClassicActiveBorder else ClassicBorderDark,
                                    RoundedCornerShape(4.dp)
                                )
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = def.caption.ifBlank { obj.name },
                                style = MaterialTheme.typography.labelLarge,
                                color = ClassicTextPrimary.copy(alpha = if (isFaded) 0.35f else 1f)
                            )
                        }
                    }
                }
            }
            is GeoDefinition.CheckBoxDef -> {
                key(obj.id) {
                    MovableLongPressControl(
                        obj = obj,
                        fracX = def.screenFracX,
                        fracY = def.screenFracY,
                        canvasWidthPx = w,
                        canvasHeightPx = h,
                        estWidthPx = 150f,
                        estHeightPx = 52f,
                        activeTool = state.activeTool,
                        onTap = { onCheckBoxToggle(obj.id) },
                        onDelete = { onDeleteObject(obj.id) },
                        onToggleVisibility = { onToggleObjectVisibility(obj.id) },
                        onToggleLabel = { onToggleObjectLabel(obj.id) },
                        onLongPress = { sx, sy -> onObjectLongPress(obj.id, sx, sy) },
                        onMoveStart = onMoveControlStart,
                        onMoveDelta = { dx, dy -> onMoveControl(obj.id, dx, dy) }
                    ) {
                        Surface(
                            color = Color(0xCCFFFFFF),
                            shape = RoundedCornerShape(4.dp),
                            border = if (isSelected) androidx.compose.foundation.BorderStroke(1.dp, ClassicActiveBorder) else null
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Checkbox(
                                    checked = def.checked,
                                    onCheckedChange = null, // handled cleanly by MovableLongPressControl tap
                                    modifier = Modifier.size(if (largeCb) 34.dp else 24.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = def.caption.ifBlank { obj.name },
                                    style = if (largeCb) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium,
                                    color = ClassicTextPrimary.copy(alpha = if (isFaded) 0.35f else 1f)
                                )
                            }
                        }
                    }
                }
            }
            is GeoDefinition.InputBoxDef -> {
                key(obj.id) {
                    val linked = state.objects.find { it.id == def.linkedObjectId }
                    val currentVal = linked?.let { GeometryMath.formatValueOnly(it, state.preferences) } ?: ""
                    var text by remember(currentVal) { mutableStateOf(currentVal) }
                    MovableLongPressControl(
                        obj = obj,
                        fracX = def.screenFracX,
                        fracY = def.screenFracY,
                        canvasWidthPx = w,
                        canvasHeightPx = h,
                        estWidthPx = 190f,
                        estHeightPx = 54f,
                        activeTool = state.activeTool,
                        onTap = { onSelectObject(obj.id) },
                        onDelete = { onDeleteObject(obj.id) },
                        onToggleVisibility = { onToggleObjectVisibility(obj.id) },
                        onToggleLabel = { onToggleObjectLabel(obj.id) },
                        onLongPress = { sx, sy -> onObjectLongPress(obj.id, sx, sy) },
                        onMoveStart = onMoveControlStart,
                        onMoveDelta = { dx, dy -> onMoveControl(obj.id, dx, dy) }
                    ) {
                        Surface(
                            modifier = Modifier.border(
                                1.dp,
                                if (isSelected) ClassicActiveBorder else ClassicBorder,
                                RoundedCornerShape(4.dp)
                            ),
                            color = Color(0xF0FFFFFF),
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = "${def.caption.ifBlank { linked?.name ?: obj.name }} = ",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ClassicTextPrimary
                                )
                                BasicTextField(
                                    value = text,
                                    onValueChange = { text = it },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = ClassicTextPrimary),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                    keyboardActions = KeyboardActions(onDone = { onInputBoxSubmit(def.linkedObjectId, text) }),
                                    modifier = Modifier
                                        .width(84.dp)
                                        .background(Color.White, RoundedCornerShape(2.dp))
                                        .border(1.dp, ClassicActiveBorder, RoundedCornerShape(2.dp))
                                        .padding(horizontal = 6.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
            else -> {}
        }
    }
}

/**
 * Authentic GeoGebra Classic 5 Slider:
 * - Transparent directly on the Graphics View (no card, no box, no Material pill track)
 * - Crisp line segment + circular knob + white-halo italic serif label (e.g. a = 1)
 * - Supports both Horizontal and Vertical orientations
 * - Dragging the knob smoothly changes the slider value; tapping the track jumps to that value
 * - Dragging the label or track away from the knob (when not Fixed) smoothly moves the slider anywhere on screen
 * - Long-pressing anywhere on the slider opens the Classic 5 Object Context Menu
 */
@Composable
private fun ClassicSliderOverlay(
    obj: GeoObject,
    def: GeoDefinition.SliderDef,
    prefs: AppPreferences,
    activeTool: GeoTool,
    isSelected: Boolean,
    isFaded: Boolean,
    canvasWidthPx: Float,
    canvasHeightPx: Float,
    onValueChange: (Double) -> Unit,
    onSelect: () -> Unit,
    onDelete: () -> Unit,
    onToggleVisibility: () -> Unit,
    onToggleLabel: () -> Unit,
    onLongPress: (Float, Float) -> Unit,
    onMoveStart: () -> Unit,
    onMoveDelta: (Float, Float) -> Unit
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current

    val curDef by rememberUpdatedState(def)
    val curObj by rememberUpdatedState(obj)
    val curActiveTool by rememberUpdatedState(activeTool)
    val curOnValueChange by rememberUpdatedState(onValueChange)
    val curOnSelect by rememberUpdatedState(onSelect)
    val curOnDelete by rememberUpdatedState(onDelete)
    val curOnToggleVis by rememberUpdatedState(onToggleVisibility)
    val curOnToggleLabel by rememberUpdatedState(onToggleLabel)
    val curOnLongPress by rememberUpdatedState(onLongPress)
    val curOnMoveStart by rememberUpdatedState(onMoveStart)
    val curOnMoveDelta by rememberUpdatedState(onMoveDelta)

    val maxTrackPx = if (def.horizontal) (canvasWidthPx - 56f).coerceAtLeast(90f) else (canvasHeightPx - 80f).coerceAtLeast(90f)
    val trackLenPx = with(density) { def.widthPx.coerceIn(80f, 340f).dp.toPx() }.coerceAtMost(maxTrackPx)
    val padPx = with(density) { 18.dp.toPx() }
    val labelSpacePx = with(density) { 26.dp.toPx() }
    val vertLabelWidthPx = with(density) { 92.dp.toPx() }

    val boxWidthPx = if (def.horizontal) (trackLenPx + padPx * 2f) else (padPx * 2f + vertLabelWidthPx)
    val boxHeightPx = if (def.horizontal) (labelSpacePx + padPx * 2f) else (trackLenPx + padPx * 2f)

    val ox = (def.screenFracX * canvasWidthPx).roundToInt().coerceIn(4, (canvasWidthPx - boxWidthPx).roundToInt().coerceAtLeast(8))
    val oy = (def.screenFracY * canvasHeightPx).roundToInt().coerceIn(4, (canvasHeightPx - boxHeightPx).roundToInt().coerceAtLeast(8))

    var originInParent by remember { mutableStateOf(Offset(ox.toFloat(), oy.toFloat())) }
    var isScrubbing by remember { mutableStateOf(false) }
    var isMoving by remember { mutableStateOf(false) }

    val frac = ((def.value - def.min) / (def.max - def.min).coerceAtLeast(1e-9)).coerceIn(0.0, 1.0).toFloat()
    val knobPos = remember(def.horizontal, frac, trackLenPx, padPx, labelSpacePx) {
        if (def.horizontal) {
            Offset(padPx + frac * trackLenPx, labelSpacePx + padPx * 0.85f)
        } else {
            Offset(padPx, padPx + (1f - frac) * trackLenPx)
        }
    }
    val curKnobPos by rememberUpdatedState(knobPos)

    val labelText = remember(obj.name, obj.caption, obj.style.showLabel, obj.style.labelMode, def.value, def.isAngle, prefs.roundingMode, prefs.advanced.angleUnit) {
        if (!obj.style.showLabel) "" else when (obj.style.labelMode) {
            LabelMode.NAME -> obj.name
            LabelMode.VALUE -> GeometryMath.formatValueOnly(obj, prefs)
            LabelMode.CAPTION -> obj.caption.ifBlank { obj.name }
            LabelMode.CAPTION_AND_VALUE -> "${obj.caption.ifBlank { obj.name }} = ${GeometryMath.formatValueOnly(obj, prefs)}"
            LabelMode.NAME_AND_VALUE -> "${obj.name} = ${GeometryMath.formatValueOnly(obj, prefs)}"
        }
    }

    val knobHitRadiusPx = with(density) { 26.dp.toPx() }
    val trackTapTolPx = with(density) { 20.dp.toPx() }

    Box(
        modifier = Modifier
            .offset { IntOffset(ox, oy) }
            .onGloballyPositioned { originInParent = it.positionInParent() }
            .size(
                width = with(density) { boxWidthPx.toDp() },
                height = with(density) { boxHeightPx.toDp() }
            )
            .testTag("classic_slider_${obj.name}")
            .pointerInput(obj.id, def.horizontal, trackLenPx) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val downLocal = down.position
                    var lastScreenPos = originInParent + downLocal
                    val downScreenPos = lastScreenPos
                    val isOnLabelArea = if (curDef.horizontal) {
                        downLocal.y < (labelSpacePx - with(density) { 2.dp.toPx() })
                    } else {
                        downLocal.x > (padPx + with(density) { 20.dp.toPx() })
                    }
                    val isNearKnob = !isOnLabelArea && (downLocal - curKnobPos).getDistance() <= knobHitRadiusPx

                    var mode = 0 // 0 = undecided, 1 = scrub value, 2 = move slider, 3 = long-pressed
                    val touchSlop = viewConfiguration.touchSlop.coerceAtLeast(10f)
                    val longPressTimeout = viewConfiguration.longPressTimeoutMillis.coerceIn(380L, 520L)
                    val downTimeMs = System.currentTimeMillis()

                    fun valueFromLocal(pt: Offset): Double {
                        val d = curDef
                        val t = if (d.horizontal) {
                            ((pt.x - padPx) / trackLenPx).coerceIn(0f, 1f).toDouble()
                        } else {
                            (1f - ((pt.y - padPx) / trackLenPx)).coerceIn(0f, 1f).toDouble()
                        }
                        return d.min + t * (d.max - d.min)
                    }

                    while (true) {
                        val remaining = if (mode == 0) {
                            (longPressTimeout - (System.currentTimeMillis() - downTimeMs)).coerceAtLeast(1L)
                        } else {
                            Long.MAX_VALUE
                        }
                        val event = if (remaining < Long.MAX_VALUE) {
                            withTimeoutOrNull(remaining) { awaitPointerEvent() }
                        } else {
                            awaitPointerEvent()
                        }

                        if (event == null) {
                            // Long-press -> Classic 5 Object Context Menu for this Slider!
                            mode = 3
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            curOnLongPress(downScreenPos.x, downScreenPos.y)
                            do {
                                val drain = awaitPointerEvent()
                                drain.changes.forEach { it.consume() }
                            } while (drain.changes.any { it.pressed })
                            break
                        }

                        val active = event.changes.filter { it.pressed }
                        if (active.isEmpty()) break
                        val change = active.first()
                        val localPos = change.position
                        val screenPos = originInParent + localPos

                        if (mode == 0) {
                            val movedDist = (screenPos - downScreenPos).getDistance()
                            if (movedDist > touchSlop) {
                                curOnSelect()
                                if (isNearKnob || curObj.style.fixed) {
                                    mode = 1
                                    isScrubbing = true
                                    curOnValueChange(valueFromLocal(localPos))
                                } else {
                                    mode = 2
                                    isMoving = true
                                    curOnMoveStart()
                                    val dx = screenPos.x - lastScreenPos.x
                                    val dy = screenPos.y - lastScreenPos.y
                                    curOnMoveDelta(dx, dy)
                                }
                                lastScreenPos = screenPos
                                change.consume()
                            }
                        } else if (mode == 1) {
                            curOnValueChange(valueFromLocal(localPos))
                            lastScreenPos = screenPos
                            change.consume()
                        } else if (mode == 2) {
                            val dx = screenPos.x - lastScreenPos.x
                            val dy = screenPos.y - lastScreenPos.y
                            if (dx != 0f || dy != 0f) {
                                curOnMoveDelta(dx, dy)
                            }
                            lastScreenPos = screenPos
                            change.consume()
                        }
                    }

                    isScrubbing = false
                    isMoving = false

                    if (mode == 0) {
                        // Quick tap on slider
                        when (curActiveTool) {
                            GeoTool.DELETE -> curOnDelete()
                            GeoTool.SHOW_HIDE_OBJECT -> curOnToggleVis()
                            GeoTool.SHOW_HIDE_LABEL -> curOnToggleLabel()
                            GeoTool.LOCUS -> curOnSelect()
                            else -> {
                                curOnSelect()
                                // Clicking along the track jumps the knob to that value, just like Classic 5!
                                val nearTrack = if (curDef.horizontal) {
                                    abs(downLocal.y - (labelSpacePx + padPx * 0.85f)) <= trackTapTolPx &&
                                        downLocal.x in (padPx - 12f)..(padPx + trackLenPx + 12f)
                                } else {
                                    abs(downLocal.x - padPx) <= trackTapTolPx &&
                                        downLocal.y in (padPx - 12f)..(padPx + trackLenPx + 12f)
                                }
                                if (nearTrack) {
                                    curOnValueChange(valueFromLocal(downLocal))
                                }
                            }
                        }
                    }
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val alphaMul = if (isFaded) 0.32f else 1f
            val baseColor = obj.resolvedColorArgb.toComposeColor()
            val trackStroke = (obj.style.lineThickness.coerceIn(2, 10) * 0.9f).dp.toPx().coerceIn(2.2f, 8.5f)
            val knobRadius = (obj.style.pointSize.coerceIn(4, 9) + 2.2f).dp.toPx().coerceIn(6.5f, 13f)

            val trackStart = if (def.horizontal) {
                Offset(padPx, labelSpacePx + padPx * 0.85f)
            } else {
                Offset(padPx, padPx + trackLenPx)
            }
            val trackEnd = if (def.horizontal) {
                Offset(padPx + trackLenPx, labelSpacePx + padPx * 0.85f)
            } else {
                Offset(padPx, padPx)
            }

            // Subtle dashed selection/move frame when selected or being moved
            if (isSelected || isMoving) {
                drawRoundRect(
                    color = ClassicActiveBorder.copy(alpha = if (isMoving) 0.75f else 0.35f),
                    topLeft = Offset(2f, 2f),
                    size = Size(size.width - 4f, size.height - 4f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f, 6f),
                    style = Stroke(
                        width = if (isMoving) 1.8f else 1.2f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 4f))
                    )
                )
            }

            // Crisp white halo behind track so slider remains readable over black axes/grid
            drawLine(
                color = Color.White.copy(alpha = 0.75f * alphaMul),
                start = trackStart,
                end = trackEnd,
                strokeWidth = trackStroke + 3.2f,
                cap = StrokeCap.Round
            )
            // Classic 5 slider line segment (clean, crisp dark charcoal/object color)
            drawLine(
                color = baseColor.copy(alpha = 0.88f * alphaMul),
                start = trackStart,
                end = trackEnd,
                strokeWidth = trackStroke,
                cap = StrokeCap.Round
            )

            // Active/Selected subtle circular halo around knob
            if (isScrubbing || isSelected) {
                drawCircle(
                    color = ClassicActiveBorder.copy(alpha = if (isScrubbing) 0.28f else 0.16f),
                    radius = knobRadius + 6.dp.toPx(),
                    center = knobPos
                )
            }

            // Classic 5 circular slider knob: subtle white halo + crisp solid dot + dark outline
            drawCircle(
                color = Color.White.copy(alpha = 0.9f * alphaMul),
                radius = knobRadius + 1.5.dp.toPx(),
                center = knobPos
            )
            drawCircle(
                color = baseColor.copy(alpha = alphaMul),
                radius = knobRadius,
                center = knobPos
            )
            drawCircle(
                color = Color(0xFF111111).copy(alpha = 0.75f * alphaMul),
                radius = knobRadius,
                center = knobPos,
                style = Stroke(width = 1.2f)
            )

            // Classic 5 italic serif label with crisp white halo floating right next to the knob
            if (labelText.isNotEmpty()) {
                val fontSizePx = (prefs.fontSizePt * 0.92f * this.density).coerceIn(28f, 52f)
                val approxTextW = labelText.length * fontSizePx * 0.52f
                val labelPos = if (def.horizontal) {
                    val lx = (knobPos.x - approxTextW * 0.45f).coerceIn(4f, (size.width - approxTextW - 4f).coerceAtLeast(4f))
                    val ly = (knobPos.y - knobRadius - 6.dp.toPx()).coerceAtLeast(fontSizePx * 0.95f)
                    Offset(lx, ly)
                } else {
                    val lx = knobPos.x + knobRadius + 8.dp.toPx()
                    val ly = (knobPos.y + fontSizePx * 0.35f).coerceIn(fontSizePx, (size.height - 4f).coerceAtLeast(fontSizePx))
                    Offset(lx, ly)
                }
                drawHaloText(
                    text = labelText,
                    pos = labelPos,
                    colorArgb = baseColor.copy(alpha = alphaMul).toArgb(),
                    fontSizePx = fontSizePx,
                    italicSerif = true
                )
            }
        }
    }
}

/**
 * Wrapper for on-canvas Buttons, Check Boxes, and Input Boxes supporting:
 * - Dragging to reposition on the Graphics View (when not Fixed)
 * - Long-press to open the Classic 5 Object Context Menu
 * - Tool-aware Tap (Delete, Show/Hide, or normal control action)
 */
@Composable
private fun MovableLongPressControl(
    obj: GeoObject,
    fracX: Float,
    fracY: Float,
    canvasWidthPx: Float,
    canvasHeightPx: Float,
    estWidthPx: Float,
    estHeightPx: Float,
    activeTool: GeoTool,
    onTap: () -> Unit,
    onDelete: () -> Unit,
    onToggleVisibility: () -> Unit,
    onToggleLabel: () -> Unit,
    onLongPress: (Float, Float) -> Unit,
    onMoveStart: () -> Unit,
    onMoveDelta: (Float, Float) -> Unit,
    content: @Composable () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val curObj by rememberUpdatedState(obj)
    val curActiveTool by rememberUpdatedState(activeTool)
    val curOnTap by rememberUpdatedState(onTap)
    val curOnDelete by rememberUpdatedState(onDelete)
    val curOnToggleVis by rememberUpdatedState(onToggleVisibility)
    val curOnToggleLabel by rememberUpdatedState(onToggleLabel)
    val curOnLongPress by rememberUpdatedState(onLongPress)
    val curOnMoveStart by rememberUpdatedState(onMoveStart)
    val curOnMoveDelta by rememberUpdatedState(onMoveDelta)

    val ox = (fracX * canvasWidthPx).roundToInt().coerceIn(8, (canvasWidthPx - estWidthPx).roundToInt().coerceAtLeast(16))
    val oy = (fracY * canvasHeightPx).roundToInt().coerceIn(8, (canvasHeightPx - estHeightPx).roundToInt().coerceAtLeast(16))
    var originInParent by remember { mutableStateOf(Offset(ox.toFloat(), oy.toFloat())) }

    Box(
        modifier = Modifier
            .offset { IntOffset(ox, oy) }
            .onGloballyPositioned { originInParent = it.positionInParent() }
            .pointerInput(obj.id) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val downScreen = originInParent + down.position
                    var lastScreen = downScreen
                    var moving = false
                    var longPressed = false
                    val touchSlop = viewConfiguration.touchSlop.coerceAtLeast(12f)
                    val longPressTimeout = viewConfiguration.longPressTimeoutMillis.coerceIn(380L, 520L)
                    val downTimeMs = System.currentTimeMillis()

                    while (true) {
                        val remaining = if (!moving && !longPressed) {
                            (longPressTimeout - (System.currentTimeMillis() - downTimeMs)).coerceAtLeast(1L)
                        } else {
                            Long.MAX_VALUE
                        }
                        val event = if (remaining < Long.MAX_VALUE) {
                            withTimeoutOrNull(remaining) { awaitPointerEvent() }
                        } else {
                            awaitPointerEvent()
                        }

                        if (event == null) {
                            longPressed = true
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            curOnLongPress(downScreen.x, downScreen.y)
                            do {
                                val drain = awaitPointerEvent()
                                drain.changes.forEach { it.consume() }
                            } while (drain.changes.any { it.pressed })
                            break
                        }

                        val active = event.changes.filter { it.pressed }
                        if (active.isEmpty()) break
                        val change = active.first()
                        val screenPos = originInParent + change.position

                        if (!moving && !curObj.style.fixed && (screenPos - downScreen).getDistance() > touchSlop) {
                            moving = true
                            curOnMoveStart()
                        }
                        if (moving) {
                            val dx = screenPos.x - lastScreen.x
                            val dy = screenPos.y - lastScreen.y
                            if (dx != 0f || dy != 0f) curOnMoveDelta(dx, dy)
                            lastScreen = screenPos
                            change.consume()
                        }
                    }

                    if (!moving && !longPressed) {
                        when (curActiveTool) {
                            GeoTool.DELETE -> curOnDelete()
                            GeoTool.SHOW_HIDE_OBJECT -> curOnToggleVis()
                            GeoTool.SHOW_HIDE_LABEL -> curOnToggleLabel()
                            else -> curOnTap()
                        }
                    }
                }
            }
    ) {
        content()
    }
}

// ---- Core 60fps DrawScope Scene Renderer ----

private fun DrawScope.drawScene(
    state: GeoGebraUiState,
    viewCenter: Vec2,
    scaleX: Double,
    scaleY: Double,
    numericVars: Map<String, Double>,
    imageCache: Map<String, ImageBitmap?>,
    showOverlays: Boolean,
    labelHitBoxes: MutableMap<String, Rect>? = null
) {
    val prefs = state.preferences
    val gx = prefs.graphics
    val w = size.width
    val h = size.height

    fun toScreen(p: Vec2) = Offset(
        (w * 0.5 + (p.x - viewCenter.x) * scaleX).toFloat(),
        (h * 0.5 - (p.y - viewCenter.y) * scaleY).toFloat()
    )

    val xMin = viewCenter.x - w / (2.0 * scaleX)
    val xMax = viewCenter.x + w / (2.0 * scaleX)
    val yMin = viewCenter.y - h / (2.0 * scaleY)
    val yMax = viewCenter.y + h / (2.0 * scaleY)

    // 1. Grid
    if (gx.grid.showGrid) {
        drawGrid(gx, xMin, xMax, yMin, yMax, scaleX, scaleY, ::toScreen)
    }

    // 2. Axes
    if (gx.showAxes) {
        val selectedAxisIds = (state.pendingStepIds + state.selectedObjectIds)
            .filter { BuiltinAxes.isBuiltinAxisId(it) }
            .toSet()
        drawAxes(gx, prefs, xMin, xMax, yMin, yMax, scaleX, scaleY, selectedAxisIds, ::toScreen)
    }

    // 3. Geometric Objects sorted by Layer (0..9)
    val includeHidden = state.activeTool == GeoTool.SHOW_HIDE_OBJECT
    val sortedObjs = state.visibleObjects
        .filter { includeHidden || it.isVisibleEvaluated }
        .sortedBy { it.style.layer }

    val objLookup = GeoKernel.buildObjectLookup(state.visibleObjects.associateBy { it.name }, numericVars)
    for (obj in sortedObjs) {
        val isPendingHide = obj.id in state.showHidePendingIds
        val isHiddenPreview = includeHidden && !obj.isVisibleEvaluated
        val alphaMul = if (isPendingHide || isHiddenPreview) 0.32f else 1f
        val isSelected = obj.id in state.selectedObjectIds || obj.id in state.pendingStepIds
        drawGeoObject(obj, prefs, scaleX, scaleY, xMin, xMax, yMin, yMax, numericVars, objLookup, imageCache, alphaMul, isSelected, labelHitBoxes, ::toScreen)
    }

    // 4. Live Overlays (move-around pivot, ghost preview, selection box, freehand ink, active touch-offset crosshair)
    if (showOverlays) {
        if (state.activeTool == GeoTool.MOVE_AROUND_POINT && state.moveAroundCenterId != null) {
            val pivot = state.objects.find { it.id == state.moveAroundCenterId }?.evaluated as? EvaluatedValue.PointVal
            if (pivot != null) {
                val ps = toScreen(pivot.pos)
                drawCircle(ClassicActiveBorder.copy(alpha = 0.22f), radius = 22f, center = ps)
                drawArc(
                    color = ClassicActiveBorder,
                    startAngle = -40f,
                    sweepAngle = 260f,
                    useCenter = false,
                    topLeft = Offset(ps.x - 18f, ps.y - 18f),
                    size = Size(36f, 36f),
                    style = Stroke(2.2f, cap = StrokeCap.Round)
                )
            }
        }
        val ghost = state.ghostPreviewWorld
        if (ghost != null && state.pendingStepIds.isNotEmpty()) {
            drawGhostPreview(state, ghost, scaleX, scaleY, ::toScreen)
        }
        state.selectionRect?.let { (a, b) ->
            val p1 = toScreen(a); val p2 = toScreen(b)
            val tl = Offset(min(p1.x, p2.x), min(p1.y, p2.y))
            val sz = Size(abs(p2.x - p1.x), abs(p2.y - p1.y))
            drawRect(Color(0x22336699), tl, sz)
            drawRect(ClassicActiveBorder, tl, sz, style = Stroke(1.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))))
        }
        if (state.freehandStroke.size >= 2) {
            val path = Path().apply {
                state.freehandStroke.forEachIndexed { idx, p ->
                    val s = toScreen(p)
                    if (idx == 0) moveTo(s.x, s.y) else lineTo(s.x, s.y)
                }
            }
            drawPath(path, GgbFreePointBlue, style = Stroke(3.5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        if (state.loupe.active) {
            val targetPt = toScreen(state.loupe.targetWorldPos)
            drawLine(GgbHighlightRed.copy(alpha = 0.7f), Offset(targetPt.x - 16f, targetPt.y), Offset(targetPt.x + 16f, targetPt.y), strokeWidth = 1.6f)
            drawLine(GgbHighlightRed.copy(alpha = 0.7f), Offset(targetPt.x, targetPt.y - 16f), Offset(targetPt.x, targetPt.y + 16f), strokeWidth = 1.6f)
            drawCircle(GgbHighlightRed, 10f, targetPt, style = Stroke(1.5f))
        }
    }
}

private fun DrawScope.drawGhostPreview(
    state: GeoGebraUiState,
    ghostWorld: Vec2,
    scaleX: Double,
    scaleY: Double,
    toScreen: (Vec2) -> Offset
) {
    val byId = state.objects.associateBy { it.id }
    val pendingObjs = state.pendingStepIds.mapNotNull { raw ->
        val id = raw.removePrefix("SEG:")
        byId[id] ?: BuiltinAxes.resolveObject(id)
    }
    if (pendingObjs.isEmpty()) return
    val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 7f))
    val previewColor = Color(0xCC1565C0)
    val ghostScreen = toScreen(ghostWorld)

    fun ptPos(o: GeoObject): Vec2? = (o.evaluated as? EvaluatedValue.PointVal)?.pos

    when (state.activeTool) {
        GeoTool.LINE -> {
            val p1 = ptPos(pendingObjs[0]) ?: return
            val dir = (ghostWorld - p1).normalized()
            val s1 = toScreen(p1 - dir * 100.0); val s2 = toScreen(p1 + dir * 100.0)
            clipSegmentToViewport(s1, s2, size.width, size.height, margin = 8f)?.let { (c1, c2) ->
                drawLine(previewColor, c1, c2, strokeWidth = 2.4f, pathEffect = dash)
            }
        }
        GeoTool.SEGMENT, GeoTool.REGULAR_POLYGON -> {
            val p1 = ptPos(pendingObjs[0]) ?: return
            drawLine(previewColor, toScreen(p1), ghostScreen, strokeWidth = 2.4f, pathEffect = dash)
        }
        GeoTool.RAY -> {
            val p1 = ptPos(pendingObjs[0]) ?: return
            val dir = (ghostWorld - p1).normalized()
            clipSegmentToViewport(toScreen(p1), toScreen(p1 + dir * 100.0), size.width, size.height, margin = 8f)?.let { (c1, c2) ->
                drawLine(previewColor, c1, c2, strokeWidth = 2.4f, pathEffect = dash)
            }
        }
        GeoTool.VECTOR -> {
            val p1 = ptPos(pendingObjs[0]) ?: return
            val s1 = toScreen(p1)
            drawLine(previewColor, s1, ghostScreen, strokeWidth = 2.4f, pathEffect = dash)
            drawCircle(previewColor, 4.5f, ghostScreen)
        }
        GeoTool.PERPENDICULAR_BISECTOR -> {
            val p1 = ptPos(pendingObjs[0]) ?: return
            val mid = (p1 + ghostWorld) * 0.5
            val dir = (ghostWorld - p1).perp().normalized()
            drawLine(previewColor.copy(alpha = 0.45f), toScreen(p1), ghostScreen, strokeWidth = 1.4f, pathEffect = dash)
            clipSegmentToViewport(toScreen(mid - dir * 100.0), toScreen(mid + dir * 100.0), size.width, size.height, margin = 8f)?.let { (c1, c2) ->
                drawLine(previewColor, c1, c2, strokeWidth = 2.4f, pathEffect = dash)
            }
        }
        GeoTool.CIRCLE_CENTER_POINT -> {
            val c = ptPos(pendingObjs[0]) ?: return
            val r = (ghostWorld - c).length()
            val cs = toScreen(c)
            val rx = (r * scaleX).toFloat(); val ry = (r * scaleY).toFloat()
            drawOval(previewColor, Offset(cs.x - rx, cs.y - ry), Size(rx * 2, ry * 2), style = Stroke(2.4f, pathEffect = dash))
        }
        GeoTool.COMPASS -> {
            val radius = if (state.pendingStepIds[0].startsWith("SEG:")) {
                when (val ev = pendingObjs[0].evaluated) {
                    is EvaluatedValue.SegmentVal -> ev.length
                    is EvaluatedValue.CircleVal -> ev.radius
                    else -> null
                }
            } else if (pendingObjs.size >= 2) {
                val p1 = ptPos(pendingObjs[0]); val p2 = ptPos(pendingObjs[1])
                if (p1 != null && p2 != null) (p2 - p1).length() else null
            } else null
            if (radius != null && radius > 1e-6) {
                val rx = (radius * scaleX).toFloat(); val ry = (radius * scaleY).toFloat()
                drawOval(previewColor, Offset(ghostScreen.x - rx, ghostScreen.y - ry), Size(rx * 2, ry * 2), style = Stroke(2.4f, pathEffect = dash))
            } else {
                val p1 = ptPos(pendingObjs[0]) ?: return
                drawLine(previewColor, toScreen(p1), ghostScreen, strokeWidth = 2f, pathEffect = dash)
            }
        }
        GeoTool.CIRCLE_THREE_POINTS, GeoTool.CIRCUMCIRCULAR_ARC, GeoTool.CIRCUMCIRCULAR_SECTOR -> {
            if (pendingObjs.size >= 2) {
                val p1 = ptPos(pendingObjs[0]) ?: return
                val p2 = ptPos(pendingObjs[1]) ?: return
                val circ = GeometryMath.circumcircle(p1, p2, ghostWorld)
                if (circ != null) {
                    val cs = toScreen(circ.center)
                    val rx = (circ.radius * scaleX).toFloat(); val ry = (circ.radius * scaleY).toFloat()
                    drawOval(previewColor, Offset(cs.x - rx, cs.y - ry), Size(rx * 2, ry * 2), style = Stroke(2.2f, pathEffect = dash))
                }
            } else {
                val p1 = ptPos(pendingObjs[0]) ?: return
                drawLine(previewColor, toScreen(p1), ghostScreen, strokeWidth = 2f, pathEffect = dash)
            }
        }
        GeoTool.SEMICIRCLE -> {
            val p1 = ptPos(pendingObjs[0]) ?: return
            val mid = (p1 + ghostWorld) * 0.5
            val r = (ghostWorld - p1).length() * 0.5
            val cs = toScreen(mid)
            val rx = (r * scaleX).toFloat(); val ry = (r * scaleY).toFloat()
            val startDeg = (-Math.toDegrees(atan2(p1.y - mid.y, p1.x - mid.x))).toFloat()
            drawArc(previewColor, startDeg, 180f, false, Offset(cs.x - rx, cs.y - ry), Size(rx * 2, ry * 2), style = Stroke(2.4f, pathEffect = dash))
        }
        GeoTool.ELLIPSE, GeoTool.HYPERBOLA -> {
            if (pendingObjs.size >= 2) {
                val f1 = ptPos(pendingObjs[0]) ?: return
                val f2 = ptPos(pendingObjs[1]) ?: return
                val conic = if (state.activeTool == GeoTool.ELLIPSE) {
                    GeometryMath.buildEllipse(f1, f2, ghostWorld)
                } else {
                    GeometryMath.buildHyperbola(f1, f2, ghostWorld)
                }
                conic?.branches?.forEach { br ->
                    if (br.size >= 2) {
                        val path = Path().apply {
                            br.forEachIndexed { idx, p ->
                                val s = toScreen(p)
                                if (idx == 0) moveTo(s.x, s.y) else lineTo(s.x, s.y)
                            }
                        }
                        drawPath(path, previewColor, style = Stroke(2.2f, pathEffect = dash))
                    }
                }
            } else {
                val f1 = ptPos(pendingObjs[0]) ?: return
                drawLine(previewColor, toScreen(f1), ghostScreen, strokeWidth = 2f, pathEffect = dash)
            }
        }
        GeoTool.PARABOLA -> {
            val first = pendingObjs[0]
            val line = GeometryMath.asInfiniteLine(first.evaluated)
            if (line != null) {
                val conic = GeometryMath.buildParabola(ghostWorld, line)
                conic?.branches?.forEach { br ->
                    if (br.size >= 2) {
                        val path = Path().apply {
                            br.forEachIndexed { idx, p ->
                                val s = toScreen(p)
                                if (idx == 0) moveTo(s.x, s.y) else lineTo(s.x, s.y)
                            }
                        }
                        drawPath(path, previewColor, style = Stroke(2.2f, pathEffect = dash))
                    }
                }
            }
        }
        GeoTool.POLYGON, GeoTool.RIGID_POLYGON, GeoTool.VECTOR_POLYGON, GeoTool.POLYLINE -> {
            val pts = pendingObjs.mapNotNull(::ptPos) + ghostWorld
            val isPoly = state.activeTool != GeoTool.POLYLINE
            if (pts.size >= 2) {
                val path = Path().apply {
                    pts.forEachIndexed { idx, p ->
                        val s = toScreen(p)
                        if (idx == 0) moveTo(s.x, s.y) else lineTo(s.x, s.y)
                    }
                    if (isPoly && pts.size >= 3) close()
                }
                if (isPoly && pts.size >= 3) {
                    drawPath(path, Color(0x1E1565C0))
                }
                drawPath(path, previewColor, style = Stroke(2.4f, pathEffect = dash))
            }
        }
        GeoTool.PERPENDICULAR_LINE, GeoTool.PARALLEL_LINE -> {
            val first = pendingObjs[0]
            val refLine = GeometryMath.asInfiniteLine(first.evaluated)
            if (refLine != null) {
                val dir = if (state.activeTool == GeoTool.PERPENDICULAR_LINE) Vec2(refLine.a, refLine.b) else Vec2(-refLine.b, refLine.a)
                clipSegmentToViewport(toScreen(ghostWorld - dir * 100.0), toScreen(ghostWorld + dir * 100.0), size.width, size.height, margin = 8f)?.let { (c1, c2) ->
                    drawLine(previewColor, c1, c2, strokeWidth = 2.4f, pathEffect = dash)
                }
            }
        }
        GeoTool.MIDPOINT_CENTER -> {
            val p1 = ptPos(pendingObjs[0]) ?: return
            drawLine(previewColor.copy(alpha = 0.5f), toScreen(p1), ghostScreen, strokeWidth = 1.6f, pathEffect = dash)
            drawCircle(previewColor, 5.5f, toScreen((p1 + ghostWorld) * 0.5))
        }
        GeoTool.CIRCULAR_ARC, GeoTool.CIRCULAR_SECTOR -> {
            if (pendingObjs.size >= 2) {
                val c = ptPos(pendingObjs[0]) ?: return
                val s = ptPos(pendingObjs[1]) ?: return
                val r = (s - c).length()
                val a1 = atan2(s.y - c.y, s.x - c.x)
                val a2 = atan2(ghostWorld.y - c.y, ghostWorld.x - c.x)
                val sweep = ((a2 - a1) % (2 * PI) + 2 * PI) % (2 * PI)
                val cs = toScreen(c)
                val rx = (r * scaleX).toFloat(); val ry = (r * scaleY).toFloat()
                drawArc(previewColor, (-Math.toDegrees(a1)).toFloat(), (-Math.toDegrees(sweep)).toFloat(), state.activeTool == GeoTool.CIRCULAR_SECTOR, Offset(cs.x - rx, cs.y - ry), Size(rx * 2, ry * 2), style = Stroke(2.4f, pathEffect = dash))
            } else {
                val c = ptPos(pendingObjs[0]) ?: return
                drawLine(previewColor, toScreen(c), ghostScreen, strokeWidth = 2f, pathEffect = dash)
            }
        }
        GeoTool.ANGLE -> {
            val pts = pendingObjs.mapNotNull(::ptPos)
            if (pts.size == 1) drawLine(previewColor, toScreen(pts[0]), ghostScreen, strokeWidth = 2f, pathEffect = dash)
            else if (pts.size == 2) {
                drawLine(previewColor, toScreen(pts[0]), toScreen(pts[1]), strokeWidth = 2f, pathEffect = dash)
                drawLine(previewColor, toScreen(pts[1]), ghostScreen, strokeWidth = 2f, pathEffect = dash)
            }
        }
        else -> {}
    }
    drawCircle(previewColor, 5f, ghostScreen, style = Stroke(2f))
}

private fun linePathEffect(style: LineStyle, thickness: Float): PathEffect? = when (style) {
    LineStyle.SOLID -> null
    LineStyle.LONG_DASH -> PathEffect.dashPathEffect(floatArrayOf(thickness * 5f, thickness * 2.5f))
    LineStyle.SHORT_DASH -> PathEffect.dashPathEffect(floatArrayOf(thickness * 2.5f, thickness * 2f))
    LineStyle.DOTTED -> PathEffect.dashPathEffect(floatArrayOf(thickness, thickness * 2.2f))
    LineStyle.DASH_DOT -> PathEffect.dashPathEffect(floatArrayOf(thickness * 4.5f, thickness * 2f, thickness, thickness * 2f))
}

private fun DrawScope.drawGrid(
    gx: GraphicsSettings,
    xMin: Double, xMax: Double, yMin: Double, yMax: Double,
    scaleX: Double, scaleY: Double,
    toScreen: (Vec2) -> Offset
) {
    val grid = gx.grid
    val majorColor = grid.gridColorArgb.toComposeColor()
    val minorColor = majorColor.copy(alpha = 0.45f)
    val majorW = if (grid.boldGrid) 1.8f else 1.0f
    val minorW = 0.65f
    val effect = linePathEffect(grid.lineStyle, majorW)

    val (stepX, stepY) = GeometryMath.resolveGridSteps(grid, scaleX, scaleY)

    when (grid.gridType) {
        GridType.CARTESIAN, GridType.MAJOR_ONLY -> {
            if (grid.gridType == GridType.CARTESIAN) {
                val subX = stepX / 5.0
                val subY = stepY / 5.0
                var x = floor(xMin / subX) * subX
                while (x <= xMax) {
                    val sx = toScreen(Vec2(x, 0.0)).x
                    drawLine(minorColor, Offset(sx, 0f), Offset(sx, size.height), strokeWidth = minorW)
                    x += subX
                }
                var y = floor(yMin / subY) * subY
                while (y <= yMax) {
                    val sy = toScreen(Vec2(0.0, y)).y
                    drawLine(minorColor, Offset(0f, sy), Offset(size.width, sy), strokeWidth = minorW)
                    y += subY
                }
            }
            var x = floor(xMin / stepX) * stepX
            while (x <= xMax) {
                val sx = toScreen(Vec2(x, 0.0)).x
                drawLine(majorColor, Offset(sx, 0f), Offset(sx, size.height), strokeWidth = majorW, pathEffect = effect)
                x += stepX
            }
            var y = floor(yMin / stepY) * stepY
            while (y <= yMax) {
                val sy = toScreen(Vec2(0.0, y)).y
                drawLine(majorColor, Offset(0f, sy), Offset(size.width, sy), strokeWidth = majorW, pathEffect = effect)
                y += stepY
            }
        }
        GridType.POLAR -> {
            val origin = toScreen(Vec2(0.0, 0.0))
            val maxR = max(hypot(xMax, yMax), hypot(xMin, yMin)) + stepX
            var r = stepX
            while (r <= maxR) {
                val rx = (r * scaleX).toFloat()
                val ry = (r * scaleY).toFloat()
                drawOval(majorColor, Offset(origin.x - rx, origin.y - ry), Size(rx * 2, ry * 2), style = Stroke(majorW, pathEffect = effect))
                r += stepX
            }
            val angStep = grid.polarAngleStepDeg.coerceIn(5.0, 90.0)
            var deg = 0.0
            while (deg < 360.0) {
                val rad = Math.toRadians(deg)
                val end = toScreen(Vec2(maxR * cos(rad), maxR * sin(rad)))
                drawLine(majorColor, origin, end, strokeWidth = majorW, pathEffect = effect)
                deg += angStep
            }
        }
        GridType.ISOMETRIC -> {
            val dx = stepX
            val dy = stepX * sqrt(3.0) / 2.0
            var y = floor(yMin / dy) * dy
            while (y <= yMax) {
                val sy = toScreen(Vec2(0.0, y)).y
                drawLine(majorColor, Offset(0f, sy), Offset(size.width, sy), strokeWidth = majorW, pathEffect = effect)
                y += dy
            }
            val span = (xMax - xMin) + (yMax - yMin) * 2.0
            var x0 = floor((xMin - span) / dx) * dx
            while (x0 <= xMax + span) {
                val p1 = toScreen(Vec2(x0, yMin))
                val p2 = toScreen(Vec2(x0 + (yMax - yMin) / sqrt(3.0), yMax))
                drawLine(majorColor, p1, p2, strokeWidth = majorW, pathEffect = effect)
                val p3 = toScreen(Vec2(x0 - (yMax - yMin) / sqrt(3.0), yMax))
                drawLine(majorColor, p1, p3, strokeWidth = majorW, pathEffect = effect)
                x0 += dx
            }
        }
    }
}

private fun DrawScope.drawAxes(
    gx: GraphicsSettings,
    prefs: AppPreferences,
    xMin: Double, xMax: Double, yMin: Double, yMax: Double,
    scaleX: Double, scaleY: Double,
    selectedAxisIds: Set<String>,
    toScreen: (Vec2) -> Offset
) {
    val axisColor = gx.axesColorArgb.toComposeColor()
    val sw = if (gx.boldAxes) 2.6f else 1.5f
    val effect = linePathEffect(gx.axesLineStyle, sw)

    val numPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = gx.axesColorArgb.toInt()
        textSize = (prefs.fontSizePt * 0.78f * density).coerceIn(22f, 46f)
        typeface = Typeface.SANS_SERIF
    }
    val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = gx.axesColorArgb.toInt()
        textSize = (prefs.fontSizePt * 0.9f * density).coerceIn(26f, 52f)
        typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC)
    }

    // X-Axis
    if (gx.xAxis.showAxis) {
        val rawY = toScreen(Vec2(0.0, gx.xAxis.crossAt)).y
        val ay = if (gx.xAxis.stickToEdge) rawY.coerceIn(24f, (size.height - 28f).coerceAtLeast(24f)) else rawY
        if (ay in -10f..(size.height + 10f)) {
            val startX = if (gx.xAxis.positiveOnly) toScreen(Vec2(0.0, 0.0)).x.coerceAtLeast(0f) else 0f
            if (BuiltinAxes.X_AXIS_ID in selectedAxisIds) {
                drawLine(ClassicActiveBorder.copy(alpha = 0.38f), Offset(startX, ay), Offset(size.width, ay), strokeWidth = sw + 6f)
            }
            drawLine(axisColor, Offset(startX, ay), Offset(size.width, ay), strokeWidth = sw, pathEffect = effect)
            // Arrow head right
            val arrow = Path().apply { moveTo(size.width - 2f, ay); lineTo(size.width - 14f, ay - 6f); lineTo(size.width - 14f, ay + 6f); close() }
            drawPath(arrow, axisColor)

            val step = GeometryMath.resolveAxisStep(gx.xAxis, scaleX)
            val startTick = if (gx.xAxis.positiveOnly) 0.0 else floor(xMin / step) * step
            var xv = startTick
            while (xv <= xMax) {
                val sx = toScreen(Vec2(xv, 0.0)).x
                if (sx in 12f..(size.width - 18f)) {
                    if (gx.xAxis.tickStyle != TickStyle.NONE) {
                        drawLine(axisColor, Offset(sx, ay - 5f), Offset(sx, ay + 5f), strokeWidth = sw)
                    }
                    if (gx.xAxis.showNumbers && abs(xv) > 1e-7) {
                        val txt = formatAxisTick(xv, gx.xAxis, prefs)
                        drawIntoCanvas { c -> c.nativeCanvas.drawText(txt, sx - 10f, ay + numPaint.textSize + 6f, numPaint) }
                    }
                }
                xv += step
            }
            if (gx.xAxis.label.isNotBlank()) {
                drawIntoCanvas { c -> c.nativeCanvas.drawText(gx.xAxis.label, size.width - 28f, ay - 12f, labelPaint) }
            }
        }
    }

    // Y-Axis
    if (gx.yAxis.showAxis) {
        val rawX = toScreen(Vec2(gx.yAxis.crossAt, 0.0)).x
        val ax = if (gx.yAxis.stickToEdge) rawX.coerceIn(28f, (size.width - 24f).coerceAtLeast(28f)) else rawX
        if (ax in -10f..(size.width + 10f)) {
            val endY = if (gx.yAxis.positiveOnly) toScreen(Vec2(0.0, 0.0)).y.coerceAtMost(size.height) else size.height
            if (BuiltinAxes.Y_AXIS_ID in selectedAxisIds) {
                drawLine(ClassicActiveBorder.copy(alpha = 0.38f), Offset(ax, endY), Offset(ax, 0f), strokeWidth = sw + 6f)
            }
            drawLine(axisColor, Offset(ax, endY), Offset(ax, 0f), strokeWidth = sw, pathEffect = effect)
            // Arrow head top
            val arrow = Path().apply { moveTo(ax, 2f); lineTo(ax - 6f, 14f); lineTo(ax + 6f, 14f); close() }
            drawPath(arrow, axisColor)

            val step = GeometryMath.resolveAxisStep(gx.yAxis, scaleY)
            val startTick = if (gx.yAxis.positiveOnly) 0.0 else floor(yMin / step) * step
            var yv = startTick
            while (yv <= yMax) {
                val sy = toScreen(Vec2(0.0, yv)).y
                if (sy in 18f..(size.height - 12f)) {
                    if (gx.yAxis.tickStyle != TickStyle.NONE) {
                        drawLine(axisColor, Offset(ax - 5f, sy), Offset(ax + 5f, sy), strokeWidth = sw)
                    }
                    if (gx.yAxis.showNumbers && abs(yv) > 1e-7) {
                        val txt = formatAxisTick(yv, gx.yAxis, prefs)
                        drawIntoCanvas { c -> c.nativeCanvas.drawText(txt, ax + 8f, sy + numPaint.textSize * 0.35f, numPaint) }
                    }
                }
                yv += step
            }
            if (gx.yAxis.label.isNotBlank()) {
                drawIntoCanvas { c -> c.nativeCanvas.drawText(gx.yAxis.label, ax + 12f, 28f, labelPaint) }
            }
        }
    }
}

private fun formatAxisTick(v: Double, axis: AxisSettings, prefs: AppPreferences): String {
    if (axis.distancePreset == "π") {
        val k = (v / PI).roundToInt()
        return when (k) { 1 -> "π"; -1 -> "-π"; else -> "${k}π" }
    }
    if (axis.distancePreset == "π/2") {
        val k = (v / (PI / 2.0)).roundToInt()
        return when {
            k % 2 == 0 -> "${k / 2}π".replace("1π", "π")
            k == 1 -> "π/2"
            k == -1 -> "-π/2"
            else -> "${k}π/2"
        }
    }
    val base = if (abs(v - v.roundToInt()) < 1e-6) v.roundToInt().toString() else GeometryMath.formatNumber(v, prefs)
    return base + axis.unit
}

private fun DrawScope.drawGeoObject(
    obj: GeoObject,
    prefs: AppPreferences,
    scaleX: Double, scaleY: Double,
    xMin: Double, xMax: Double,
    yMin: Double, yMax: Double,
    numericVars: Map<String, Double>,
    objLookup: (String, String) -> Double?,
    imageCache: Map<String, ImageBitmap?>,
    alphaMul: Float,
    isSelected: Boolean,
    labelHitBoxes: MutableMap<String, Rect>?,
    toScreen: (Vec2) -> Offset
) {
    val baseColor = obj.resolvedColorArgb.toComposeColor()
    val strokeColor = baseColor.copy(alpha = (obj.style.lineOpacity * alphaMul).coerceIn(0f, 1f))
    val fillColor = baseColor.copy(alpha = (obj.style.fillOpacity * alphaMul).coerceIn(0f, 1f))
    val sw = (obj.style.lineThickness * 1.15f).coerceAtLeast(1.2f)
    val pe = linePathEffect(obj.style.lineStyle, sw)

    // Draw trace points first if enabled
    if (obj.tracePoints.isNotEmpty()) {
        for (tp in obj.tracePoints) {
            drawCircle(baseColor.copy(alpha = 0.45f * alphaMul), radius = (obj.style.pointSize * 0.9f).coerceAtLeast(2.5f), center = toScreen(tp))
        }
    }

    var labelAnchor: Offset? = null

    when (val ev = obj.evaluated) {
        is EvaluatedValue.LineVal -> {
            val dir = (ev.p2 - ev.p1).normalized()
            val span = max(abs(xMax - xMin), abs(yMax - yMin)).coerceAtLeast(50.0) * 4.0
            val raw1 = toScreen(ev.p1 - dir * span)
            val raw2 = toScreen(ev.p1 + dir * span)
            val clipped = clipSegmentToViewport(raw1, raw2, size.width, size.height, margin = 8f)
            if (clipped != null) {
                if (isSelected) drawLine(ClassicActiveBorder.copy(alpha = 0.35f), clipped.first, clipped.second, strokeWidth = sw + 8f)
                drawLine(strokeColor, clipped.first, clipped.second, strokeWidth = sw, pathEffect = pe)
            }
            labelAnchor = toScreen(ev.p1 + dir * 1.2)
        }
        is EvaluatedValue.SegmentVal -> {
            val p1 = toScreen(ev.p1); val p2 = toScreen(ev.p2)
            if (isSelected) drawLine(ClassicActiveBorder.copy(alpha = 0.35f), p1, p2, strokeWidth = sw + 8f)
            drawLine(strokeColor, p1, p2, strokeWidth = sw, cap = StrokeCap.Round, pathEffect = pe)
            labelAnchor = Offset((p1.x + p2.x) * 0.5f, (p1.y + p2.y) * 0.5f)
        }
        is EvaluatedValue.RayVal -> {
            val span = max(abs(xMax - xMin), abs(yMax - yMin)).coerceAtLeast(50.0) * 4.0
            val raw1 = toScreen(ev.start)
            val raw2 = toScreen(ev.start + ev.dir * span)
            val clipped = clipSegmentToViewport(raw1, raw2, size.width, size.height, margin = 8f)
            if (clipped != null) {
                if (isSelected) drawLine(ClassicActiveBorder.copy(alpha = 0.35f), clipped.first, clipped.second, strokeWidth = sw + 8f)
                drawLine(strokeColor, clipped.first, clipped.second, strokeWidth = sw, pathEffect = pe)
            }
            labelAnchor = toScreen(ev.start + ev.dir * 1.5)
        }
        is EvaluatedValue.VectorVal -> {
            val p1 = toScreen(ev.start); val p2 = toScreen(ev.end)
            if (isSelected) drawLine(ClassicActiveBorder.copy(alpha = 0.35f), p1, p2, strokeWidth = sw + 8f)
            drawLine(strokeColor, p1, p2, strokeWidth = sw, pathEffect = pe)
            // Arrow head
            val ang = atan2(p2.y - p1.y, p2.x - p1.x)
            val headLen = 14f + sw
            val arrow = Path().apply {
                moveTo(p2.x, p2.y)
                lineTo(p2.x - headLen * cos(ang - 0.38f), p2.y - headLen * sin(ang - 0.38f))
                lineTo(p2.x - headLen * cos(ang + 0.38f), p2.y - headLen * sin(ang + 0.38f))
                close()
            }
            drawPath(arrow, strokeColor)
            labelAnchor = Offset((p1.x + p2.x) * 0.5f, (p1.y + p2.y) * 0.5f)
        }
        is EvaluatedValue.PolylineVal -> {
            if (ev.points.size >= 2) {
                val path = Path().apply {
                    ev.points.forEachIndexed { i, p ->
                        val s = toScreen(p)
                        if (i == 0) moveTo(s.x, s.y) else lineTo(s.x, s.y)
                    }
                }
                if (isSelected) drawPath(path, ClassicActiveBorder.copy(alpha = 0.35f), style = Stroke(sw + 8f))
                drawPath(path, strokeColor, style = Stroke(sw, pathEffect = pe, join = StrokeJoin.Round))
                labelAnchor = toScreen(ev.points[ev.points.size / 2])
            }
        }
        is EvaluatedValue.PolygonVal -> {
            if (ev.vertices.size >= 3) {
                val path = Path().apply {
                    ev.vertices.forEachIndexed { i, p ->
                        val s = toScreen(p)
                        if (i == 0) moveTo(s.x, s.y) else lineTo(s.x, s.y)
                    }
                    close()
                }
                drawStyledFill(path, fillColor, strokeColor, obj.style)
                if (isSelected) drawPath(path, ClassicActiveBorder.copy(alpha = 0.35f), style = Stroke(sw + 8f))
                drawPath(path, strokeColor, style = Stroke(sw, pathEffect = pe, join = StrokeJoin.Round))
                val cx = ev.vertices.map { it.x }.average()
                val cy = ev.vertices.map { it.y }.average()
                labelAnchor = toScreen(Vec2(cx, cy))
            }
        }
        is EvaluatedValue.CircleVal -> {
            val c = toScreen(ev.center)
            val rx = (ev.radius * scaleX).toFloat()
            val ry = (ev.radius * scaleY).toFloat()
            val ovalPath = Path().apply { addOval(Rect(c.x - rx, c.y - ry, c.x + rx, c.y + ry)) }
            if (obj.style.fillOpacity > 0.01f) drawStyledFill(ovalPath, fillColor, strokeColor, obj.style)
            if (isSelected) drawPath(ovalPath, ClassicActiveBorder.copy(alpha = 0.35f), style = Stroke(sw + 8f))
            drawPath(ovalPath, strokeColor, style = Stroke(sw, pathEffect = pe))
            labelAnchor = Offset(c.x + rx * 0.72f, c.y - ry * 0.72f)
        }
        is EvaluatedValue.ArcVal -> {
            val c = toScreen(ev.center)
            val rx = (ev.radius * scaleX).toFloat()
            val ry = (ev.radius * scaleY).toFloat()
            // Convert math CCW angles to Compose screen CW degrees
            val startDeg = (-Math.toDegrees(ev.startAngleRad)).toFloat()
            val sweepDeg = (-Math.toDegrees(ev.sweepAngleRad)).toFloat()
            val tl = Offset(c.x - rx, c.y - ry)
            val sz = Size(rx * 2, ry * 2)
            if (ev.isSector) {
                drawArc(fillColor, startDeg, sweepDeg, useCenter = true, topLeft = tl, size = sz)
            }
            if (isSelected) drawArc(ClassicActiveBorder.copy(alpha = 0.35f), startDeg, sweepDeg, useCenter = ev.isSector, topLeft = tl, size = sz, style = Stroke(sw + 8f))
            drawArc(strokeColor, startDeg, sweepDeg, useCenter = ev.isSector, topLeft = tl, size = sz, style = Stroke(sw, pathEffect = pe))
            val midA = ev.startAngleRad + ev.sweepAngleRad * 0.5
            labelAnchor = toScreen(Vec2(ev.center.x + ev.radius * cos(midA), ev.center.y + ev.radius * sin(midA)))
        }
        is EvaluatedValue.ConicVal -> {
            for (br in ev.branches) {
                if (br.size >= 2) {
                    val path = Path().apply {
                        br.forEachIndexed { idx, p ->
                            val s = toScreen(p)
                            if (idx == 0) moveTo(s.x, s.y) else lineTo(s.x, s.y)
                        }
                    }
                    if (ev.kind == ConicKind.ELLIPSE && obj.style.fillOpacity > 0.01f) {
                        drawStyledFill(path, fillColor, strokeColor, obj.style)
                    }
                    if (isSelected) drawPath(path, ClassicActiveBorder.copy(alpha = 0.35f), style = Stroke(sw + 8f))
                    drawPath(path, strokeColor, style = Stroke(sw, pathEffect = pe))
                }
            }
            labelAnchor = ev.branches.firstOrNull()?.firstOrNull()?.let(toScreen)
        }
        is EvaluatedValue.FunctionVal -> {
            val path = Path()
            var started = false
            var lastY = 0f
            val stepPx = 3f
            var px = 0f
            val preferredX = size.width * 0.45f
            var bestAnchor: Offset? = null
            var bestAnchorDist = Float.POSITIVE_INFINITY
            val topSafe = 32f
            val botSafe = (size.height - 28f).coerceAtLeast(topSafe + 1f)
            val leftSafe = 16f
            val rightSafe = (size.width - 16f).coerceAtLeast(leftSafe + 1f)
            while (px <= size.width) {
                val wx = xMin + (px / size.width) * (xMax - xMin)
                val wy = ExpressionParser.evaluate(ev.expression, numericVars + ("x" to wx), objLookup)
                if (wy.isFinite() && abs(wy) < 1e5) {
                    val py = toScreen(Vec2(wx, wy)).y
                    if (!started || abs(py - lastY) > size.height * 0.9f) {
                        path.moveTo(px, py)
                        started = true
                    } else {
                        path.lineTo(px, py)
                    }
                    lastY = py
                    if (px in leftSafe..rightSafe && py in topSafe..botSafe) {
                        val d = abs(px - preferredX)
                        if (d < bestAnchorDist) {
                            bestAnchorDist = d
                            bestAnchor = Offset(px, (py - 12f).coerceIn(topSafe, botSafe))
                        }
                    }
                } else started = false
                px += stepPx
            }
            labelAnchor = bestAnchor
            if (isSelected) drawPath(path, ClassicActiveBorder.copy(alpha = 0.35f), style = Stroke(sw + 8f))
            drawPath(path, strokeColor, style = Stroke(sw, pathEffect = pe))
        }
        is EvaluatedValue.LocusVal -> {
            if (ev.points.size >= 2) {
                val path = Path().apply {
                    ev.points.forEachIndexed { idx, p ->
                        val s = toScreen(p)
                        if (idx == 0) moveTo(s.x, s.y) else lineTo(s.x, s.y)
                    }
                }
                drawPath(path, strokeColor, style = Stroke(sw, pathEffect = pe))
                labelAnchor = toScreen(ev.points[ev.points.size / 2])
            }
        }
        is EvaluatedValue.PenStrokeVal -> {
            if (ev.points.size >= 2) {
                val path = Path().apply {
                    ev.points.forEachIndexed { idx, p ->
                        val s = toScreen(p)
                        if (idx == 0) moveTo(s.x, s.y) else lineTo(s.x, s.y)
                    }
                }
                drawPath(path, strokeColor, style = Stroke(sw + 1f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
        is EvaluatedValue.AngleVal -> {
            val v = toScreen(ev.vertex)
            val r = obj.style.angleSizePx.toFloat().coerceIn(14f, 100f)
            val startDeg = (-Math.toDegrees(ev.startAngleRad)).toFloat()
            val sweepDeg = (-Math.toDegrees(ev.sweepAngleRad)).toFloat()
            if (ev.isRightAngle && obj.style.emphasizeRightAngle && prefs.advanced.rightAngleStyle != RightAngleStyle.OFF) {
                val u1 = Offset(cos(ev.startAngleRad).toFloat(), -sin(ev.startAngleRad).toFloat())
                val a2 = ev.startAngleRad + ev.sweepAngleRad
                val u2 = Offset(cos(a2).toFloat(), -sin(a2).toFloat())
                val sq = r * 0.65f
                when (prefs.advanced.rightAngleStyle) {
                    RightAngleStyle.SQUARE -> {
                        val p = Path().apply {
                            moveTo(v.x, v.y)
                            lineTo(v.x + u1.x * sq, v.y + u1.y * sq)
                            lineTo(v.x + (u1.x + u2.x) * sq, v.y + (u1.y + u2.y) * sq)
                            lineTo(v.x + u2.x * sq, v.y + u2.y * sq)
                            close()
                        }
                        drawPath(p, fillColor)
                        drawPath(p, strokeColor, style = Stroke(sw))
                    }
                    RightAngleStyle.L_BRACKET -> {
                        val p = Path().apply {
                            moveTo(v.x + u1.x * sq, v.y + u1.y * sq)
                            lineTo(v.x + (u1.x + u2.x) * sq, v.y + (u1.y + u2.y) * sq)
                            lineTo(v.x + u2.x * sq, v.y + u2.y * sq)
                        }
                        drawPath(p, strokeColor, style = Stroke(sw))
                    }
                    RightAngleStyle.DOT -> {
                        drawArc(fillColor, startDeg, sweepDeg, true, Offset(v.x - r, v.y - r), Size(r * 2, r * 2))
                        drawArc(strokeColor, startDeg, sweepDeg, true, Offset(v.x - r, v.y - r), Size(r * 2, r * 2), style = Stroke(sw))
                        drawCircle(strokeColor, 3.5f, Offset(v.x + (u1.x + u2.x) * r * 0.35f, v.y + (u1.y + u2.y) * r * 0.35f))
                    }
                    RightAngleStyle.OFF -> {}
                }
            } else {
                drawArc(fillColor, startDeg, sweepDeg, true, Offset(v.x - r, v.y - r), Size(r * 2, r * 2))
                drawArc(strokeColor, startDeg, sweepDeg, true, Offset(v.x - r, v.y - r), Size(r * 2, r * 2), style = Stroke(sw))
            }
            val midA = ev.startAngleRad + ev.sweepAngleRad * 0.5
            labelAnchor = Offset(v.x + (r + 16f) * cos(midA).toFloat(), v.y - (r + 16f) * sin(midA).toFloat())
        }
        is EvaluatedValue.SlopeVal -> {
            val p0 = toScreen(ev.origin)
            val p1 = toScreen(Vec2(ev.origin.x + 1.0, ev.origin.y))
            val p2 = toScreen(Vec2(ev.origin.x + 1.0, ev.origin.y + ev.slope))
            val tri = Path().apply { moveTo(p0.x, p0.y); lineTo(p1.x, p1.y); lineTo(p2.x, p2.y); close() }
            drawPath(tri, fillColor)
            drawPath(tri, strokeColor, style = Stroke(sw))
            if (abs(p1.x - p0.x) > 22f) {
                val runFontPx = (prefs.fontSizePt * 0.78f * density).coerceIn(22f, 38f)
                val runY = if (ev.slope >= 0.0) p0.y + runFontPx + 3f else p0.y - 6f
                drawHaloText("1", Offset((p0.x + p1.x) * 0.5f - runFontPx * 0.28f, runY), obj.resolvedColorArgb.toInt(), runFontPx, italicSerif = false)
            }
            labelAnchor = Offset(p1.x + 8f, (p1.y + p2.y) * 0.5f)
        }
        is EvaluatedValue.ImageVal -> {
            val bmp = imageCache[ev.uriString]
            val p1 = toScreen(ev.c1); val p2 = toScreen(ev.c2); val p4 = toScreen(ev.c4)
            val tl = Offset(min(p1.x, min(p2.x, p4.x)), min(p1.y, min(p2.y, p4.y)))
            val br = Offset(max(p1.x, max(p2.x, p4.x)), max(p1.y, max(p2.y, p4.y)))
            val iw = (br.x - tl.x).roundToInt().coerceAtLeast(16)
            val ih = (br.y - tl.y).roundToInt().coerceAtLeast(16)
            if (bmp != null) {
                drawImage(bmp, dstOffset = IntOffset(tl.x.roundToInt(), tl.y.roundToInt()), dstSize = IntSize(iw, ih), alpha = alphaMul)
            } else {
                drawRect(Color(0x331565C0), tl, Size(iw.toFloat(), ih.toFloat()))
                drawRect(ClassicBorderDark, tl, Size(iw.toFloat(), ih.toFloat()), style = Stroke(2f))
            }
        }
        is EvaluatedValue.ParametricCurveVal -> {
            if (ev.points.size >= 2) {
                val path = Path().apply {
                    ev.points.forEachIndexed { idx, p ->
                        val s = toScreen(p)
                        if (idx == 0) moveTo(s.x, s.y) else lineTo(s.x, s.y)
                    }
                }
                if (isSelected) drawPath(path, ClassicActiveBorder.copy(alpha = 0.35f), style = Stroke(sw + 8f))
                drawPath(path, strokeColor, style = Stroke(sw, pathEffect = pe))
                labelAnchor = toScreen(ev.points[ev.points.size / 2])
            }
        }
        is EvaluatedValue.IntegralVal -> {
            if (ev.polygonPoints.size >= 3) {
                val path = Path().apply {
                    ev.polygonPoints.forEachIndexed { idx, p ->
                        val s = toScreen(p)
                        if (idx == 0) moveTo(s.x, s.y) else lineTo(s.x, s.y)
                    }
                    close()
                }
                drawStyledFill(path, fillColor, strokeColor, obj.style)
                if (isSelected) drawPath(path, ClassicActiveBorder.copy(alpha = 0.35f), style = Stroke(sw + 6f))
                drawPath(path, strokeColor, style = Stroke(sw, pathEffect = pe))
                labelAnchor = toScreen(ev.labelPos)
            }
        }
        is EvaluatedValue.InequalityVal -> {
            val strictDash = PathEffect.dashPathEffect(floatArrayOf(12f, 8f))
            if (ev.is1DX) {
                val leftX = ev.xLow?.let { toScreen(Vec2(it, 0.0)).x } ?: 0f
                val rightX = ev.xHigh?.let { toScreen(Vec2(it, 0.0)).x } ?: size.width
                val lClamped = min(leftX, rightX).coerceIn(0f, size.width)
                val rClamped = max(leftX, rightX).coerceIn(0f, size.width)
                if (rClamped > lClamped) {
                    val bandPath = Path().apply {
                        addRect(Rect(lClamped, 0f, rClamped, size.height))
                    }
                    drawStyledFill(bandPath, fillColor, strokeColor, obj.style)
                }
                ev.xLow?.let { lx ->
                    val sx = toScreen(Vec2(lx, 0.0)).x
                    drawLine(strokeColor, Offset(sx, 0f), Offset(sx, size.height), strokeWidth = sw, pathEffect = if (ev.lowStrict) strictDash else pe)
                }
                ev.xHigh?.let { hx ->
                    val sx = toScreen(Vec2(hx, 0.0)).x
                    drawLine(strokeColor, Offset(sx, 0f), Offset(sx, size.height), strokeWidth = sw, pathEffect = if (ev.highStrict) strictDash else pe)
                }
                labelAnchor = Offset((lClamped + rClamped) * 0.5f, size.height * 0.25f)
            } else if (ev.yBoundaryExpr != null) {
                val shadeAbove = ev.op == InequalityOp.GT || ev.op == InequalityOp.GE
                val curvePts = ArrayList<Offset>()
                var px = 0f
                while (px <= size.width) {
                    val wx = xMin + (px / size.width) * (xMax - xMin)
                    val wy = ExpressionParser.evaluate(ev.yBoundaryExpr, numericVars + ("x" to wx), objLookup)
                    if (wy.isFinite() && abs(wy) < 1e5) {
                        curvePts.add(Offset(px, toScreen(Vec2(wx, wy)).y.coerceIn(-size.height, size.height * 2f)))
                    }
                    px += 4f
                }
                if (curvePts.size >= 2) {
                    val fillPath = Path().apply {
                        val edgeY = if (shadeAbove) 0f else size.height
                        moveTo(curvePts.first().x, edgeY)
                        for (pt in curvePts) lineTo(pt.x, pt.y)
                        lineTo(curvePts.last().x, edgeY)
                        close()
                    }
                    drawStyledFill(fillPath, fillColor, strokeColor, obj.style)
                    val borderPath = Path().apply {
                        curvePts.forEachIndexed { i, pt -> if (i == 0) moveTo(pt.x, pt.y) else lineTo(pt.x, pt.y) }
                    }
                    drawPath(borderPath, strokeColor, style = Stroke(sw, pathEffect = if (ev.op.isStrict) strictDash else pe))
                    val mid = curvePts[curvePts.size / 2]
                    labelAnchor = Offset(mid.x, mid.y + if (shadeAbove) -22f else 22f)
                }
            } else {
                // General 2D inequality: LHS(x,y) op RHS(x,y) via 56x56 grid shading + marching-squares boundary
                val diffExpr = "(${ev.lhsExpr}) - (${ev.rhsExpr})"
                val cols = 52; val rows = 52
                val dxW = (xMax - xMin) / cols; val dyW = (yMax - yMin) / rows
                val cellW = size.width / cols; val cellH = size.height / rows
                val grid = Array(rows + 1) { FloatArray(cols + 1) }
                for (r in 0..rows) {
                    val wy = yMax - r * dyW
                    for (c in 0..cols) {
                        val wx = xMin + c * dxW
                        val v = ExpressionParser.evaluate(diffExpr, numericVars + ("x" to wx) + ("y" to wy), objLookup)
                        grid[r][c] = if (v.isFinite()) v.toFloat() else Float.NaN
                    }
                }
                fun satisfies(v: Float): Boolean = !v.isNaN() && when (ev.op) {
                    InequalityOp.LT -> v < 0f
                    InequalityOp.LE -> v <= 0f
                    InequalityOp.GT -> v > 0f
                    InequalityOp.GE -> v >= 0f
                }
                val boundaryPe = if (ev.op.isStrict) strictDash else pe
                for (r in 0 until rows) {
                    val y0 = r * cellH; val y1 = y0 + cellH
                    for (c in 0 until cols) {
                        val x0 = c * cellW; val x1 = x0 + cellW
                        val v00 = grid[r][c]; val v10 = grid[r][c + 1]
                        val v11 = grid[r + 1][c + 1]; val v01 = grid[r + 1][c]
                        val s00 = satisfies(v00); val s10 = satisfies(v10)
                        val s11 = satisfies(v11); val s01 = satisfies(v01)
                        if (s00 && s10 && s11 && s01) {
                            drawRect(fillColor, Offset(x0, y0), Size(cellW + 0.6f, cellH + 0.6f))
                        } else if (s00 || s10 || s11 || s01) {
                            drawRect(fillColor.copy(alpha = fillColor.alpha * 0.55f), Offset(x0, y0), Size(cellW + 0.6f, cellH + 0.6f))
                            // Marching-squares zero-contour edge crossings
                            val crossings = ArrayList<Offset>(4)
                            fun checkEdge(va: Float, vb: Float, ax: Float, ay: Float, bx: Float, by: Float) {
                                if (va.isNaN() || vb.isNaN()) return
                                if ((va < 0f && vb >= 0f) || (va >= 0f && vb < 0f)) {
                                    val t = (abs(va) / (abs(va) + abs(vb)).coerceAtLeast(1e-6f)).coerceIn(0f, 1f)
                                    crossings.add(Offset(ax + (bx - ax) * t, ay + (by - ay) * t))
                                }
                            }
                            checkEdge(v00, v10, x0, y0, x1, y0)
                            checkEdge(v10, v11, x1, y0, x1, y1)
                            checkEdge(v11, v01, x1, y1, x0, y1)
                            checkEdge(v01, v00, x0, y1, x0, y0)
                            if (crossings.size >= 2) {
                                drawLine(strokeColor, crossings[0], crossings[1], strokeWidth = sw, pathEffect = boundaryPe)
                                if (labelAnchor == null) labelAnchor = crossings[0]
                            }
                        }
                    }
                }
            }
        }
        is EvaluatedValue.TextVal -> {
            val pos = toScreen(ev.worldPos) + Offset(obj.style.labelOffsetX, obj.style.labelOffsetY)
            val fontSizePx = (prefs.fontSizePt * density).coerceIn(26f, 64f)
            val useLatex = ev.isLatex || MathLatexFormatter.containsLatexSyntax(ev.renderedText)
            if (useLatex) {
                val latexStr = if (ev.isLatex) ev.renderedText else MathLatexFormatter.expressionToLatex(ev.renderedText)
                val m = with(LatexRenderer) {
                    drawLatex(
                        latex = latexStr,
                        origin = pos,
                        fontSizePx = fontSizePx,
                        color = obj.resolvedColorArgb.toComposeColor().copy(alpha = alphaMul),
                        haloColor = Color.White
                    )
                }
                labelHitBoxes?.put(obj.id, Rect(pos.x - 8f, pos.y - m.ascent - 6f, pos.x + m.width + 8f, pos.y + m.descent + 6f))
            } else {
                drawHaloText(
                    text = ev.renderedText,
                    pos = pos,
                    colorArgb = obj.resolvedColorArgb.toInt(),
                    fontSizePx = fontSizePx,
                    italicSerif = false
                )
                val approxW = (ev.renderedText.length * fontSizePx * 0.56f).coerceAtLeast(36f)
                labelHitBoxes?.put(obj.id, Rect(pos.x - 6f, pos.y - fontSizePx, pos.x + approxW + 6f, pos.y + 10f))
            }
        }
        is EvaluatedValue.PointVal -> {
            val pt = toScreen(ev.pos)
            val r = (obj.style.pointSize * 1.45f + 2f).coerceIn(4f, 18f)
            if (isSelected) drawCircle(ClassicActiveBorder.copy(alpha = 0.3f), radius = r + 7f, center = pt)
            drawStyledPoint(pt, r, baseColor.copy(alpha = alphaMul), obj.style.pointStyle)
            labelAnchor = Offset(pt.x + r + 5f, pt.y - r - 3f)
        }
        else -> {}
    }

    // Draw crisp LaTeX-typeset mathematical label with white halo, viewport clamping & draggable offset
    if (obj.style.showLabel && labelAnchor != null && obj.type !in setOf(GeoType.TEXT, GeoType.SLIDER, GeoType.BUTTON, GeoType.BOOLEAN, GeoType.INPUT_BOX, GeoType.PEN_STROKE, GeoType.IMAGE)) {
        val anchorVisible = labelAnchor.x in -48f..(size.width + 48f) && labelAnchor.y in -48f..(size.height + 48f)
        if (anchorVisible) {
            val lblLatex = MathLatexFormatter.formatObjectCanvasLabelLatex(obj, prefs)
            val baseFontSizePx = (prefs.fontSizePt * 0.98f * density).coerceIn(26f, 56f)
            val ast = LatexParser.parseCached(lblLatex)
            val rawM = LatexRenderer.measure(ast, baseFontSizePx)
            val labelMargin = 10f
            val maxAllowedW = (size.width - labelMargin * 2f).coerceAtLeast(60f)
            val fitScale = if (rawM.width > maxAllowedW && rawM.width > 1f) {
                (maxAllowedW / rawM.width).coerceIn(0.55f, 1f)
            } else 1f
            val effFontSizePx = baseFontSizePx * fitScale
            val m = if (fitScale == 1f) rawM else LatexRenderer.measure(ast, effFontSizePx)

            val rawPos = labelAnchor + Offset(obj.style.labelOffsetX, obj.style.labelOffsetY)
            val finalPos = clampLabelOriginToViewport(
                rawOrigin = rawPos,
                labelWidth = m.width,
                labelAscent = m.ascent,
                labelDescent = m.descent,
                viewportWidth = size.width,
                viewportHeight = size.height,
                margin = labelMargin
            )
            with(LatexRenderer) {
                drawAst(
                    ast = ast,
                    origin = finalPos,
                    fontSizePx = effFontSizePx,
                    color = obj.resolvedColorArgb.toComposeColor().copy(alpha = alphaMul),
                    haloColor = Color.White
                )
            }
            val boxW = m.width.coerceAtLeast(24f)
            labelHitBoxes?.put(
                obj.id,
                Rect(
                    finalPos.x - 10f,
                    finalPos.y - m.ascent - 6f,
                    finalPos.x + boxW + 10f,
                    finalPos.y + m.descent + 8f
                )
            )
        }
    }
}

internal fun clampLabelOriginToViewport(
    rawOrigin: Offset,
    labelWidth: Float,
    labelAscent: Float,
    labelDescent: Float,
    viewportWidth: Float,
    viewportHeight: Float,
    margin: Float = 10f
): Offset {
    if (viewportWidth <= 0f || viewportHeight <= 0f) return rawOrigin
    val maxX = (viewportWidth - labelWidth - margin).coerceAtLeast(margin)
    val clampedX = rawOrigin.x.coerceIn(margin, maxX)
    val minY = margin + labelAscent
    val maxY = (viewportHeight - labelDescent - margin).coerceAtLeast(minY)
    val clampedY = rawOrigin.y.coerceIn(minY, maxY)
    return Offset(clampedX, clampedY)
}

private fun DrawScope.drawStyledPoint(center: Offset, r: Float, color: Color, style: PointStyle) {
    when (style) {
        PointStyle.FULL_DOT -> {
            drawCircle(color, r, center)
            drawCircle(Color.Black.copy(alpha = 0.8f), r, center, style = Stroke(1.4f))
        }
        PointStyle.EMPTY_DOT -> {
            drawCircle(Color.White, r, center)
            drawCircle(color, r, center, style = Stroke(2.4f))
        }
        PointStyle.CROSS -> {
            drawLine(color, Offset(center.x - r, center.y - r), Offset(center.x + r, center.y + r), strokeWidth = 2.6f, cap = StrokeCap.Round)
            drawLine(color, Offset(center.x - r, center.y + r), Offset(center.x + r, center.y - r), strokeWidth = 2.6f, cap = StrokeCap.Round)
        }
        PointStyle.PLUS -> {
            drawLine(color, Offset(center.x - r, center.y), Offset(center.x + r, center.y), strokeWidth = 2.6f, cap = StrokeCap.Round)
            drawLine(color, Offset(center.x, center.y - r), Offset(center.x, center.y + r), strokeWidth = 2.6f, cap = StrokeCap.Round)
        }
        PointStyle.DIAMOND -> {
            val p = Path().apply {
                moveTo(center.x, center.y - r * 1.2f); lineTo(center.x + r * 1.2f, center.y)
                lineTo(center.x, center.y + r * 1.2f); lineTo(center.x - r * 1.2f, center.y); close()
            }
            drawPath(p, color); drawPath(p, Color.Black, style = Stroke(1.2f))
        }
        PointStyle.TRIANGLE_UP -> {
            val p = Path().apply {
                moveTo(center.x, center.y - r * 1.2f); lineTo(center.x + r * 1.2f, center.y + r)
                lineTo(center.x - r * 1.2f, center.y + r); close()
            }
            drawPath(p, color); drawPath(p, Color.Black, style = Stroke(1.2f))
        }
        PointStyle.TRIANGLE_DOWN -> {
            val p = Path().apply {
                moveTo(center.x - r * 1.2f, center.y - r); lineTo(center.x + r * 1.2f, center.y - r)
                lineTo(center.x, center.y + r * 1.2f); close()
            }
            drawPath(p, color); drawPath(p, Color.Black, style = Stroke(1.2f))
        }
    }
}

private fun DrawScope.drawStyledFill(path: Path, fillColor: Color, strokeColor: Color, style: GeoStyle) {
    drawPath(path, fillColor)
    if (style.fillStyle == FillStyle.STANDARD) return
    val bounds = path.getBounds()
    val sp = style.hatchSpacingPx.toFloat().coerceIn(5f, 40f)
    clipPath(path) {
        when (style.fillStyle) {
            FillStyle.HATCH, FillStyle.CROSSHATCH -> {
                val angles = if (style.fillStyle == FillStyle.HATCH) listOf(style.hatchAngleDeg) else listOf(style.hatchAngleDeg, style.hatchAngleDeg + 90)
                val diag = hypot(bounds.width, bounds.height)
                for (deg in angles) {
                    val rad = Math.toRadians(deg.toDouble())
                    val dx = cos(rad).toFloat(); val dy = sin(rad).toFloat()
                    val nx = -dy; val ny = dx
                    val cx = bounds.center.x; val cy = bounds.center.y
                    var d = -diag
                    while (d <= diag) {
                        val px = cx + nx * d; val py = cy + ny * d
                        drawLine(strokeColor.copy(alpha = 0.5f), Offset(px - dx * diag, py - dy * diag), Offset(px + dx * diag, py + dy * diag), strokeWidth = 1.4f)
                        d += sp
                    }
                }
            }
            FillStyle.CHESSBOARD -> {
                var y = bounds.top
                var row = 0
                while (y < bounds.bottom) {
                    var x = bounds.left
                    var col = 0
                    while (x < bounds.right) {
                        if ((row + col) % 2 == 0) drawRect(strokeColor.copy(alpha = 0.25f), Offset(x, y), Size(sp, sp))
                        x += sp; col++
                    }
                    y += sp; row++
                }
            }
            FillStyle.DOTTED -> {
                var y = bounds.top
                while (y < bounds.bottom) {
                    var x = bounds.left
                    while (x < bounds.right) {
                        drawCircle(strokeColor.copy(alpha = 0.55f), 2f, Offset(x, y))
                        x += sp
                    }
                    y += sp
                }
            }
            FillStyle.STANDARD -> {}
        }
    }
}

private fun DrawScope.drawHaloText(
    text: String,
    pos: Offset,
    colorArgb: Int,
    fontSizePx: Float,
    italicSerif: Boolean
) {
    val tf = if (italicSerif) Typeface.create(Typeface.SERIF, Typeface.ITALIC) else Typeface.SANS_SERIF
    val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        textSize = fontSizePx
        typeface = tf
        style = Paint.Style.STROKE
        strokeWidth = 6f
        strokeJoin = Paint.Join.ROUND
    }
    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = colorArgb
        textSize = fontSizePx
        typeface = tf
        style = Paint.Style.FILL
    }
    drawIntoCanvas { c ->
        c.nativeCanvas.drawText(text, pos.x, pos.y, haloPaint)
        c.nativeCanvas.drawText(text, pos.x, pos.y, fillPaint)
    }
}

/**
 * Clips a 2D line segment (p1 -> p2) to the viewport rectangle [-margin, width + margin] x [-margin, height + margin]
 * using the Liang-Barsky algorithm so infinite lines and rays never overshoot the canvas bounds or lose GPU precision.
 */
private fun clipSegmentToViewport(
    p1: Offset,
    p2: Offset,
    width: Float,
    height: Float,
    margin: Float = 0f
): Pair<Offset, Offset>? {
    if (width <= 0f || height <= 0f) return null
    val xMin = -margin
    val yMin = -margin
    val xMax = width + margin
    val yMax = height + margin

    val dx = p2.x - p1.x
    val dy = p2.y - p1.y
    var t0 = 0f
    var t1 = 1f

    fun clipEdge(p: Float, q: Float): Boolean {
        if (abs(p) < 1e-6f) return q >= 0f
        val r = q / p
        if (p < 0f) {
            if (r > t1) return false
            if (r > t0) t0 = r
        } else {
            if (r < t0) return false
            if (r < t1) t1 = r
        }
        return true
    }

    if (!clipEdge(-dx, p1.x - xMin)) return null
    if (!clipEdge(dx, xMax - p1.x)) return null
    if (!clipEdge(-dy, p1.y - yMin)) return null
    if (!clipEdge(dy, yMax - p1.y)) return null

    return Offset(p1.x + t0 * dx, p1.y + t0 * dy) to Offset(p1.x + t1 * dx, p1.y + t1 * dy)
}
