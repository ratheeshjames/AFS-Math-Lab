package com.example.geogebra.ui.workstation

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import com.example.ui.theme.ClassicActiveBorder
import com.example.ui.theme.GgbFreePointBlue
import kotlin.math.abs
import kotlin.math.pow

/**
 * Emulates a precision desktop mouse pointer over the left 16:10 GeoGebra Classic 5 viewport.
 * Dispatches real synthetic [MotionEvent] streams directly onto the isolated desktop [View]
 * so left-clicks and click-and-drag gestures operate on every Compose element (canvas points,
 * sliders, toolbar buttons, algebra rows, input bar, and in-frame dialogs) without ever
 * interfering with simultaneous finger gestures on the right-hand trackpad.
 */
@Stable
class VirtualCursorController {
    var cursorNormX by mutableFloatStateOf(0.58f)
        private set
    var cursorNormY by mutableFloatStateOf(0.48f)
        private set

    var isLeftButtonDown by mutableStateOf(false)
        private set
    var isDragLocked by mutableStateOf(false)
        private set
    var clickRippleTick by mutableIntStateOf(0)
        private set
    var lastClickWasRight by mutableStateOf(false)
        private set
    var sensitivity by mutableFloatStateOf(1.25f)

    // Isolated desktop ComposeView target for synthetic MotionEvent dispatch
    private var desktopHostView: View? = null
    // Bounds inside desktopHostView (in desktopHostView local pixels)
    private var desktopWidthPx: Float = 1f
    private var desktopHeightPx: Float = 1f
    private var canvasBoundsInDesktop: Rect = Rect.Zero

    // Direct hooks for instant desktop right-click and scroll-wheel zoom
    var onCanvasRightClick: ((canvasLocalX: Float, canvasLocalY: Float) -> Unit)? = null
    var onCanvasWheelZoom: ((canvasLocalX: Float, canvasLocalY: Float, zoomFactor: Double) -> Unit)? = null

    private var activeDownTimeMs: Long = 0L

    fun attachDesktopView(view: View) {
        desktopHostView = view
    }

    fun detachDesktopView(view: View) {
        if (desktopHostView === view) {
            releaseLeftIfNeeded()
            desktopHostView = null
        }
    }

    fun updateDesktopSize(widthPx: Float, heightPx: Float) {
        desktopWidthPx = widthPx.coerceAtLeast(1f)
        desktopHeightPx = heightPx.coerceAtLeast(1f)
    }

    fun updateCanvasBoundsInDesktop(bounds: Rect) {
        canvasBoundsInDesktop = bounds
    }

    val cursorLocalX: Float get() = cursorNormX * desktopWidthPx
    val cursorLocalY: Float get() = cursorNormY * desktopHeightPx

    fun moveByDelta(dxPx: Float, dyPx: Float) {
        val speed = kotlin.math.hypot(dxPx.toDouble(), dyPx.toDouble()).toFloat()
        // Smooth laptop-style pointer acceleration
        val accel = (1f + (speed / 28f).coerceAtMost(1.35f)) * sensitivity
        val nx = (cursorNormX + (dxPx * accel) / desktopWidthPx).coerceIn(0.005f, 0.995f)
        val ny = (cursorNormY + (dyPx * accel) / desktopHeightPx).coerceIn(0.005f, 0.995f)
        cursorNormX = nx
        cursorNormY = ny

        if (isLeftButtonDown) {
            dispatchSyntheticTouch(MotionEvent.ACTION_MOVE)
        }
    }

    fun tapLeftClick() {
        val view = desktopHostView ?: return
        if (isLeftButtonDown) {
            releaseLeftUp()
            return
        }
        val x = cursorLocalX
        val y = cursorLocalY
        val downTime = SystemClock.uptimeMillis()
        lastClickWasRight = false
        clickRippleTick++

        val down = obtainTouchEvent(downTime, downTime, MotionEvent.ACTION_DOWN, x, y)
        view.dispatchTouchEvent(down)
        down.recycle()

        val up = obtainTouchEvent(downTime, downTime + 24L, MotionEvent.ACTION_UP, x, y)
        view.dispatchTouchEvent(up)
        up.recycle()
    }

    fun pressLeftDown() {
        if (isLeftButtonDown) return
        isLeftButtonDown = true
        activeDownTimeMs = SystemClock.uptimeMillis()
        lastClickWasRight = false
        clickRippleTick++
        dispatchSyntheticTouch(MotionEvent.ACTION_DOWN)
    }

    fun releaseLeftUp() {
        if (!isLeftButtonDown) return
        dispatchSyntheticTouch(MotionEvent.ACTION_UP)
        isLeftButtonDown = false
        isDragLocked = false
    }

    fun releaseLeftIfNeeded() {
        if (isLeftButtonDown) {
            dispatchSyntheticTouch(MotionEvent.ACTION_CANCEL)
            isLeftButtonDown = false
            isDragLocked = false
        }
    }

    fun toggleDragLock() {
        if (isDragLocked || isLeftButtonDown) {
            releaseLeftUp()
        } else {
            isDragLocked = true
            pressLeftDown()
        }
    }

    fun triggerRightClick() {
        releaseLeftIfNeeded()
        lastClickWasRight = true
        clickRippleTick++
        val x = cursorLocalX
        val y = cursorLocalY
        val cb = canvasBoundsInDesktop
        if (!cb.isEmpty && cb.contains(Offset(x, y))) {
            onCanvasRightClick?.invoke(x - cb.left, y - cb.top)
        } else {
            // Fallback: trigger right-click at center of canvas or dispatch click if outside canvas
            val view = desktopHostView ?: return
            val downTime = SystemClock.uptimeMillis()
            val down = obtainTouchEvent(downTime, downTime, MotionEvent.ACTION_DOWN, x, y)
            view.dispatchTouchEvent(down)
            down.recycle()
            view.postDelayed({
                val up = obtainTouchEvent(downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y)
                view.dispatchTouchEvent(up)
                up.recycle()
            }, 460L)
        }
    }

    fun triggerScrollZoom(deltaYPx: Float) {
        if (abs(deltaYPx) < 0.5f) return
        val x = cursorLocalX
        val y = cursorLocalY
        val cb = canvasBoundsInDesktop
        if (!cb.isEmpty && cb.contains(Offset(x, y))) {
            // Natural scroll wheel zoom centered on exact desktop cursor coordinate
            val factor = 1.0045.pow((-deltaYPx).toDouble()).coerceIn(0.86, 1.16)
            onCanvasWheelZoom?.invoke(x - cb.left, y - cb.top, factor)
        } else {
            // Outside Graphics Canvas (e.g. Algebra View or Preferences): dispatch vertical scroll drag
            val view = desktopHostView ?: return
            val downTime = SystemClock.uptimeMillis()
            val d1 = obtainTouchEvent(downTime, downTime, MotionEvent.ACTION_DOWN, x, y)
            val m1 = obtainTouchEvent(downTime, downTime + 12L, MotionEvent.ACTION_MOVE, x, y + deltaYPx * 1.4f)
            val u1 = obtainTouchEvent(downTime, downTime + 24L, MotionEvent.ACTION_UP, x, y + deltaYPx * 1.4f)
            view.dispatchTouchEvent(d1)
            view.dispatchTouchEvent(m1)
            view.dispatchTouchEvent(u1)
            d1.recycle(); m1.recycle(); u1.recycle()
        }
    }

    private fun dispatchSyntheticTouch(action: Int) {
        val view = desktopHostView ?: return
        val now = SystemClock.uptimeMillis()
        if (action == MotionEvent.ACTION_DOWN) activeDownTimeMs = now
        val ev = obtainTouchEvent(activeDownTimeMs, now, action, cursorLocalX, cursorLocalY)
        view.dispatchTouchEvent(ev)
        ev.recycle()
    }

    private fun obtainTouchEvent(
        downTime: Long,
        eventTime: Long,
        action: Int,
        x: Float,
        y: Float
    ): MotionEvent {
        return MotionEvent.obtain(downTime, eventTime, action, x, y, 0).apply {
            source = InputDevice.SOURCE_TOUCHSCREEN
        }
    }
}

val LocalVirtualCursorController = staticCompositionLocalOf<VirtualCursorController?> { null }

/**
 * Crisp desktop mouse arrow cursor rendered directly over the left 16:10 desktop frame,
 * featuring white outline, dark core, drop shadow, drag indicator dot, and animated click ripple.
 */
@Composable
fun DesktopVirtualCursorOverlay(
    controller: VirtualCursorController,
    modifier: Modifier = Modifier
) {
    val rippleProgress = remember { Animatable(1f) }
    LaunchedEffect(controller.clickRippleTick) {
        if (controller.clickRippleTick > 0) {
            rippleProgress.snapTo(0f)
            rippleProgress.animateTo(1f, animationSpec = tween(260))
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val px = (controller.cursorNormX * size.width).coerceIn(0f, size.width)
        val py = (controller.cursorNormY * size.height).coerceIn(0f, size.height)

        // Click / Right-Click ripple ring
        val rp = rippleProgress.value
        if (rp < 1f) {
            val ringColor = if (controller.lastClickWasRight) Color(0xFFD32F2F) else GgbFreePointBlue
            drawCircle(
                color = ringColor.copy(alpha = (1f - rp) * 0.65f),
                radius = 5f + rp * 18f,
                center = Offset(px, py),
                style = Stroke(width = 2.2f)
            )
        }

        // Active Drag indicator halo
        if (controller.isLeftButtonDown || controller.isDragLocked) {
            drawCircle(
                color = ClassicActiveBorder.copy(alpha = 0.25f),
                radius = 11f,
                center = Offset(px, py)
            )
            drawCircle(
                color = ClassicActiveBorder,
                radius = 11f,
                center = Offset(px, py),
                style = Stroke(width = 1.6f)
            )
        }

        // Authentic classic desktop arrow cursor path (tip at exact (px, py))
        val s = 1.05f
        val arrowPath = Path().apply {
            moveTo(px, py)
            lineTo(px, py + 17.5f * s)
            lineTo(px + 4.4f * s, py + 13.6f * s)
            lineTo(px + 7.6f * s, py + 20.2f * s)
            lineTo(px + 10.4f * s, py + 18.8f * s)
            lineTo(px + 7.3f * s, py + 12.2f * s)
            lineTo(px + 12.6f * s, py + 12.2f * s)
            close()
        }
        val shadowPath = Path().apply {
            addPath(arrowPath, Offset(1.8f, 2.2f))
        }

        drawPath(shadowPath, color = Color.Black.copy(alpha = 0.28f))
        drawPath(
            arrowPath,
            color = Color.White,
            style = Stroke(width = 3.2f, join = StrokeJoin.Round, cap = StrokeCap.Round)
        )
        drawPath(
            arrowPath,
            color = if (controller.isLeftButtonDown) ClassicActiveBorder else Color(0xFF141920)
        )
    }
}
