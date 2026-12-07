package com.example.geogebra.ui.workstation

import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Mouse
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.geogebra.ui.keyboard.KeySoundType
import com.example.geogebra.ui.keyboard.MechanicalSoundEngine
import com.example.ui.theme.*
import kotlin.math.hypot

/**
 * Precision Laptop-Style Virtual Trackpad styled in GeoGebra Classic 5 Light Silver & Steel Blue:
 * - 1-finger glide moves the desktop arrow cursor with smooth acceleration
 * - 1-finger tap clicks at the cursor; double-tap-and-hold drags smoothly
 * - 2-finger vertical slide zooms the Graphics Canvas at the cursor (or scrolls lists)
 * - 2-finger tap opens the Classic 5 right-click context menu
 * - Right-edge scroll rail lets users zoom/scroll effortlessly with 1 finger
 * - Physical Left Click & Right Click mouse buttons anchored below with tactile travel & mouse click audio
 */
@Composable
fun VirtualTrackpadDeck(
    cursorController: VirtualCursorController,
    soundEngine: MechanicalSoundEngine,
    soundEnabled: Boolean,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    var activeGestureHint by remember { mutableStateOf("Trackpad • 1f Move/Tap • 2f Scroll/R-Click") }
    var lastTapTimeMs by remember { mutableLongStateOf(0L) }

    fun playMouseClick() {
        soundEngine.play(KeySoundType.MOUSE_CLICK, soundEnabled, view)
        runCatching { view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP) }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFFE4E9EF), Color(0xFFD7DEE7))))
            .border(0.75.dp, Color(0xFF9AA5B2))
            .padding(horizontal = 4.dp, vertical = 3.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // Slim trackpad status header with Drag-Lock toggle
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Mouse,
                contentDescription = null,
                modifier = Modifier.size(12.dp),
                tint = ClassicActiveBorder
            )
            Text(
                text = if (cursorController.isDragLocked) "DRAG LOCK ACTIVE — Slide to drag, tap L to drop" else activeGestureHint,
                fontFamily = InterFontFamily,
                fontSize = 9.sp,
                fontWeight = if (cursorController.isDragLocked) FontWeight.Bold else FontWeight.Medium,
                color = if (cursorController.isDragLocked) ClassicActiveBorder else Color(0xFF475464),
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
            // Drag Lock mini pill button
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (cursorController.isDragLocked) ClassicActiveBorder else Color.White.copy(alpha = 0.85f))
                    .border(
                        0.75.dp,
                        if (cursorController.isDragLocked) Color(0xFF1A426B) else Color(0xFFB0BAC6),
                        RoundedCornerShape(4.dp)
                    )
                    .clickable {
                        playMouseClick()
                        cursorController.toggleDragLock()
                    }
                    .padding(horizontal = 5.dp, vertical = 2.dp)
                    .testTag("trackpad_drag_lock"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Icon(
                    imageVector = if (cursorController.isDragLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                    contentDescription = "Toggle Drag Lock",
                    modifier = Modifier.size(10.dp),
                    tint = if (cursorController.isDragLocked) Color.White else Color(0xFF2C3642)
                )
                Text(
                    text = "Drag",
                    fontFamily = InterFontFamily,
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (cursorController.isDragLocked) Color.White else Color(0xFF2C3642)
                )
            }
        }

        // Main Matte Anodized Trackpad Surface + Right-Edge Scroll Wheel Strip
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            // Precision Touchpad Area
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(7.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xFFEDF1F6), Color(0xFFE0E6EE))))
                    .border(
                        width = if (cursorController.isLeftButtonDown) 1.5.dp else 1.dp,
                        color = if (cursorController.isLeftButtonDown) ClassicActiveBorder else Color(0xFFA5B0BC),
                        shape = RoundedCornerShape(7.dp)
                    )
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val firstDown = awaitFirstDown(requireUnconsumed = false)
                            val downTime = System.currentTimeMillis()
                            var totalMove = 0f
                            var maxPointers = 1
                            var lastPos = firstDown.position
                            var doubleTapDragActive = false

                            // Double-tap-and-hold initiates click-and-drag just like a Mac/Windows laptop touchpad
                            if (downTime - lastTapTimeMs < 240L && !cursorController.isLeftButtonDown) {
                                doubleTapDragActive = true
                                cursorController.pressLeftDown()
                                activeGestureHint = "Dragging..."
                            }

                            while (true) {
                                val event = awaitPointerEvent()
                                val pressedPointers = event.changes.filter { it.pressed }
                                if (pressedPointers.isEmpty()) break

                                if (pressedPointers.size > maxPointers) {
                                    maxPointers = pressedPointers.size
                                }

                                if (pressedPointers.size >= 2) {
                                    // 2-finger vertical scroll wheel -> Zoom Graphics Canvas / Scroll Lists
                                    val pan = event.calculatePan()
                                    if (hypot(pan.x.toDouble(), pan.y.toDouble()) > 0.4) {
                                        totalMove += hypot(pan.x.toDouble(), pan.y.toDouble()).toFloat()
                                        cursorController.triggerScrollZoom(pan.y)
                                        activeGestureHint = "Scroll / Zoom"
                                    }
                                    pressedPointers.forEach { if (it.positionChanged()) it.consume() }
                                } else {
                                    val ch = pressedPointers.first()
                                    val delta = ch.position - lastPos
                                    lastPos = ch.position
                                    val dist = hypot(delta.x.toDouble(), delta.y.toDouble()).toFloat()
                                    if (dist > 0.25f) {
                                        totalMove += dist
                                        cursorController.moveByDelta(delta.x, delta.y)
                                    }
                                    if (ch.positionChanged()) ch.consume()
                                }
                            }

                            val elapsed = System.currentTimeMillis() - downTime
                            if (doubleTapDragActive) {
                                cursorController.releaseLeftUp()
                                activeGestureHint = "Trackpad • 1f Move/Tap • 2f Scroll/R-Click"
                            } else if (maxPointers >= 2 && totalMove < 18f && elapsed < 320L) {
                                // 2-finger tap -> Right Click (Classic 5 Context Menu)
                                playMouseClick()
                                cursorController.triggerRightClick()
                                activeGestureHint = "Right-Click Menu"
                            } else if (maxPointers == 1 && totalMove < 12f && elapsed < 260L) {
                                // 1-finger tap -> Left Click
                                lastTapTimeMs = System.currentTimeMillis()
                                playMouseClick()
                                cursorController.tapLeftClick()
                                activeGestureHint = "Trackpad • 1f Move/Tap • 2f Scroll/R-Click"
                            } else {
                                activeGestureHint = "Trackpad • 1f Move/Tap • 2f Scroll/R-Click"
                            }
                        }
                    }
                    .testTag("virtual_trackpad_surface")
            ) {
                // Subtle micro-dot tactile texture + crosshair center mark
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val step = 18.dp.toPx()
                    val dotColor = Color(0xFF9AA6B4).copy(alpha = 0.28f)
                    var x = step
                    while (x < size.width - step * 0.5f) {
                        var y = step
                        while (y < size.height - step * 0.5f) {
                            drawCircle(dotColor, radius = 1.1f, center = Offset(x, y))
                            y += step
                        }
                        x += step
                    }
                }
            }

            // Right-Edge Single-Finger Scroll / Zoom Wheel Strip
            Box(
                modifier = Modifier
                    .width(24.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(6.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xFFE1E7EE), Color(0xFFD4DCE6))))
                    .border(0.9.dp, Color(0xFFA2AEBC), RoundedCornerShape(6.dp))
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            var prevY = down.position.y
                            while (true) {
                                val ev = awaitPointerEvent()
                                val ch = ev.changes.firstOrNull { it.pressed } ?: break
                                val dy = ch.position.y - prevY
                                prevY = ch.position.y
                                if (kotlin.math.abs(dy) > 0.3f) {
                                    cursorController.triggerScrollZoom(dy * 1.4f)
                                }
                                if (ch.positionChanged()) ch.consume()
                            }
                        }
                    }
                    .testTag("trackpad_scroll_rail"),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("+", fontFamily = KeycapMonoFontFamily, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = ClassicActiveBorder)
                    repeat(5) {
                        Box(
                            modifier = Modifier
                                .width(10.dp)
                                .height(1.5.dp)
                                .clip(RoundedCornerShape(1.dp))
                                .background(Color(0xFF8C99A8))
                        )
                    }
                    Text("−", fontFamily = KeycapMonoFontFamily, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = ClassicActiveBorder)
                }
            }
        }

        // Physical Sculpted Desktop Left & Right Mouse Buttons
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            PhysicalMouseButton(
                label = if (cursorController.isLeftButtonDown) "Left (Hold)" else "Left Click",
                active = cursorController.isLeftButtonDown,
                modifier = Modifier.weight(1f).testTag("trackpad_left_button"),
                onDown = {
                    playMouseClick()
                    cursorController.pressLeftDown()
                },
                onUp = {
                    cursorController.releaseLeftUp()
                }
            )
            PhysicalMouseButton(
                label = "Right Click",
                active = false,
                isSecondary = true,
                modifier = Modifier.weight(1f).testTag("trackpad_right_button"),
                onDown = {
                    playMouseClick()
                    cursorController.triggerRightClick()
                },
                onUp = {}
            )
        }
    }
}

@Composable
private fun PhysicalMouseButton(
    label: String,
    active: Boolean,
    isSecondary: Boolean = false,
    modifier: Modifier = Modifier,
    onDown: () -> Unit,
    onUp: () -> Unit
) {
    var pressed by remember { mutableStateOf(false) }
    val latestDown by rememberUpdatedState(onDown)
    val latestUp by rememberUpdatedState(onUp)
    val engaged = pressed || active

    val scale by animateFloatAsState(
        targetValue = if (engaged) 0.97f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 1100f),
        label = "mouse_btn_scale"
    )
    val travelY by animateDpAsState(
        targetValue = if (engaged) 1.6.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 1200f),
        label = "mouse_btn_travel"
    )
    val bgTop by animateColorAsState(
        targetValue = when {
            engaged && !isSecondary -> Color(0xFF336699)
            engaged && isSecondary -> Color(0xFFC8D9EC)
            else -> Color(0xFFF6F8FB)
        },
        animationSpec = tween(70),
        label = "mouse_btn_top"
    )
    val bgBot by animateColorAsState(
        targetValue = when {
            engaged && !isSecondary -> Color(0xFF265380)
            engaged && isSecondary -> Color(0xFFB3CAE4)
            else -> Color(0xFFE3E8EF)
        },
        animationSpec = tween(70),
        label = "mouse_btn_bot"
    )

    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier = modifier
            .fillMaxHeight()
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    latestDown()
                    waitForUpOrCancellation()
                    pressed = false
                    latestUp()
                }
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 1.5.dp)
                .clip(shape)
                .background(if (engaged) Color(0xFF1A426B) else Color(0xFF8A96A4))
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .offset(y = travelY)
                .padding(bottom = if (engaged) 0.5.dp else 2.dp)
                .clip(shape)
                .background(Brush.verticalGradient(listOf(bgTop, bgBot)))
                .border(0.9.dp, if (engaged) ClassicActiveBorder else Color(0xFFA5B0BC), shape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                fontFamily = InterFontFamily,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (engaged && !isSecondary) Color.White else Color(0xFF1E2630),
                maxLines = 1
            )
        }
    }
}
