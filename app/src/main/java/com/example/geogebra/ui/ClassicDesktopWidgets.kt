package com.example.geogebra.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.geogebra.model.toComposeColor
import com.example.geogebra.ui.keyboard.LocalWorkstationModeActive
import com.example.geogebra.ui.workstation.ClassicAdaptiveDropdown
import com.example.ui.theme.*
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Pure-Kotlin HSV -> 0xFFRRGGBB converter (JVM-testable without android.graphics.Color).
 */
object ClassicColorPalette {
    const val SPECTRUM_COLS = 18
    const val SPECTRUM_COLOR_ROWS = 7
    const val SPECTRUM_TOTAL_ROWS = 8 // 7 hue/lightness rows + 1 greyscale row

    private val saturations = floatArrayOf(0.28f, 0.50f, 0.74f, 1.00f, 1.00f, 1.00f, 1.00f)
    private val values = floatArrayOf(1.00f, 1.00f, 0.98f, 0.94f, 0.74f, 0.54f, 0.34f)

    fun hsvToArgbLong(hueDeg: Float, saturation: Float, value: Float): Long {
        val h = ((hueDeg % 360f) + 360f) % 360f
        val s = saturation.coerceIn(0f, 1f)
        val v = value.coerceIn(0f, 1f)
        val c = v * s
        val x = c * (1f - abs((h / 60f) % 2f - 1f))
        val m = v - c
        val (rf, gf, bf) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val r = ((rf + m) * 255f).roundToInt().coerceIn(0, 255)
        val g = ((gf + m) * 255f).roundToInt().coerceIn(0, 255)
        val b = ((bf + m) * 255f).roundToInt().coerceIn(0, 255)
        return (0xFFL shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
    }

    /**
     * Generates the authentic GeoGebra Classic 5 18x8 color spectrum matrix:
     * rows 0..6 sweep hue from sky-blue -> blue -> violet -> magenta -> red -> orange -> yellow -> green -> cyan
     * across 7 pastel-to-deep-shade tiers; row 7 is an 18-step monochrome greyscale ramp from white to black.
     */
    val spectrumMatrix: List<List<Long>> by lazy {
        List(SPECTRUM_TOTAL_ROWS) { row ->
            if (row < SPECTRUM_COLOR_ROWS) {
                val s = saturations[row]
                val v = values[row]
                List(SPECTRUM_COLS) { col ->
                    val hue = (195f + col * (360f / SPECTRUM_COLS)) % 360f
                    hsvToArgbLong(hue, s, v)
                }
            } else {
                List(SPECTRUM_COLS) { col ->
                    val t = 1f - (col.toFloat() / (SPECTRUM_COLS - 1).toFloat())
                    val g = (t * 255f).roundToInt().coerceIn(0, 255)
                    (0xFFL shl 24) or (g.toLong() shl 16) or (g.toLong() shl 8) or g.toLong()
                }
            }
        }
    }

    fun rgbTriple(argb: Long): Triple<Int, Int, Int> {
        val r = ((argb shr 16) and 0xFFL).toInt()
        val g = ((argb shr 8) and 0xFFL).toInt()
        val b = (argb and 0xFFL).toInt()
        return Triple(r, g, b)
    }
}

/**
 * Authentic GeoGebra Classic 5 glossy 3D shaded visibility marble.
 * Filled radial-shaded orb when visible; crisp hollow orb when hidden.
 */
@Composable
fun ClassicVisibilityMarble(
    visible: Boolean,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    marbleSize: Dp = 12.dp,
    touchSize: Dp = 22.dp
) {
    val scale by animateFloatAsState(
        targetValue = if (visible) 1f else 0.88f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "classic_marble_scale"
    )
    Box(
        modifier = modifier
            .size(touchSize)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .size(marbleSize)
                .scale(scale)
        ) {
            val r = size.minDimension / 2f
            val center = Offset(size.width / 2f, size.height / 2f)
            if (visible) {
                // Classic 5 glossy blue/object-colored shaded sphere
                val highlight = Color(
                    red = (color.red + (1f - color.red) * 0.78f).coerceIn(0f, 1f),
                    green = (color.green + (1f - color.green) * 0.78f).coerceIn(0f, 1f),
                    blue = (color.blue + (1f - color.blue) * 0.78f).coerceIn(0f, 1f),
                    alpha = 1f
                )
                val shade = Color(
                    red = (color.red * 0.62f).coerceIn(0f, 1f),
                    green = (color.green * 0.62f).coerceIn(0f, 1f),
                    blue = (color.blue * 0.62f).coerceIn(0f, 1f),
                    alpha = 1f
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to Color.White.copy(alpha = 0.92f),
                            0.28f to highlight,
                            0.72f to color,
                            1.0f to shade
                        ),
                        center = Offset(center.x - r * 0.30f, center.y - r * 0.32f),
                        radius = r * 1.45f
                    ),
                    radius = r - 0.6f,
                    center = center
                )
                drawCircle(
                    color = shade.copy(alpha = 0.85f),
                    radius = r - 0.6f,
                    center = center,
                    style = Stroke(width = 1.1.dp.toPx())
                )
            } else {
                // Hollow recessed marble when object is hidden
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White, Color(0xFFE7EBEF)),
                        center = Offset(center.x - r * 0.2f, center.y - r * 0.2f),
                        radius = r * 1.2f
                    ),
                    radius = r - 0.7f,
                    center = center
                )
                drawCircle(
                    color = color.copy(alpha = 0.65f),
                    radius = r - 0.7f,
                    center = center,
                    style = Stroke(width = 1.25.dp.toPx())
                )
            }
        }
    }
}

/**
 * Authentic GeoGebra Classic 5 Color Spectrum Matrix + Recent 4x6 grid + live Preview RGB bar.
 */
@Composable
fun ClassicSpectrumColorPicker(
    currentArgb: Long,
    recentColorsArgb: List<Long>,
    onPickColor: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val matrix = ClassicColorPalette.spectrumMatrix
    val (r, g, b) = ClassicColorPalette.rgbTriple(currentArgb)
    val latestOnPick by rememberUpdatedState(onPickColor)

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val showRecentBeside = maxWidth >= 340.dp

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (showRecentBeside) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    SpectrumMatrixCanvas(
                        matrix = matrix,
                        currentArgb = currentArgb,
                        onPick = { latestOnPick(it) },
                        modifier = Modifier
                            .weight(1f)
                            .height(144.dp)
                    )
                    RecentColorsGrid(
                        recentColorsArgb = recentColorsArgb,
                        currentArgb = currentArgb,
                        onPick = { latestOnPick(it) },
                        modifier = Modifier.width(74.dp)
                    )
                }
            } else {
                SpectrumMatrixCanvas(
                    matrix = matrix,
                    currentArgb = currentArgb,
                    onPick = { latestOnPick(it) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(136.dp)
                )
                RecentColorsHorizontalStrip(
                    recentColorsArgb = recentColorsArgb,
                    currentArgb = currentArgb,
                    onPick = { latestOnPick(it) }
                )
            }

            // Classic 5 Preview bar + (R, G, B) tabular readout
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Preview:",
                    fontFamily = InterFontFamily,
                    fontSize = 11.5.sp,
                    color = ClassicTextPrimary
                )
                Box(
                    modifier = Modifier
                        .width(104.dp)
                        .height(22.dp)
                        .background(currentArgb.toComposeColor())
                        .border(1.dp, Color(0xFF8A919B))
                        .testTag("color_preview_swatch")
                )
                Text(
                    text = "($r, $g, $b)",
                    fontFamily = InterFontFamily,
                    fontSize = 11.5.sp,
                    color = ClassicTextPrimary,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
            }
        }
    }
}

@Composable
private fun SpectrumMatrixCanvas(
    matrix: List<List<Long>>,
    currentArgb: Long,
    onPick: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val rows = matrix.size
    val cols = matrix.firstOrNull()?.size ?: 1
    val latestOnPick by rememberUpdatedState(onPick)

    fun pickAt(pos: Offset, width: Float, height: Float) {
        if (width <= 0f || height <= 0f) return
        val col = floor((pos.x / width) * cols).toInt().coerceIn(0, cols - 1)
        val row = floor((pos.y / height) * rows).toInt().coerceIn(0, rows - 1)
        latestOnPick(matrix[row][col])
    }

    Box(
        modifier = modifier
            .background(Color(0xFF7B818A))
            .border(1.dp, Color(0xFF7B818A))
            .padding(1.dp)
            .testTag("classic_spectrum_matrix")
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(matrix) {
                    detectTapGestures { offset ->
                        pickAt(offset, size.width.toFloat(), size.height.toFloat())
                    }
                }
                .pointerInput(matrix) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        pickAt(change.position, size.width.toFloat(), size.height.toFloat())
                    }
                }
        ) {
            val cellW = size.width / cols.toFloat()
            val cellH = size.height / rows.toFloat()
            val targetRgb = currentArgb and 0xFFFFFFL
            var selectedCell: Pair<Int, Int>? = null

            for (r in 0 until rows) {
                for (c in 0 until cols) {
                    val argb = matrix[r][c]
                    val left = c * cellW
                    val top = r * cellH
                    drawRect(
                        color = argb.toComposeColor(),
                        topLeft = Offset(left, top),
                        size = Size(cellW + 0.5f, cellH + 0.5f)
                    )
                    drawRect(
                        color = Color(0x6640464E),
                        topLeft = Offset(left, top),
                        size = Size(cellW, cellH),
                        style = Stroke(width = 0.7.dp.toPx())
                    )
                    if ((argb and 0xFFFFFFL) == targetRgb) {
                        selectedCell = r to c
                    }
                }
            }

            selectedCell?.let { (sr, sc) ->
                val left = sc * cellW
                val top = sr * cellH
                drawRect(
                    color = Color.White,
                    topLeft = Offset(left + 1f, top + 1f),
                    size = Size((cellW - 2f).coerceAtLeast(1f), (cellH - 2f).coerceAtLeast(1f)),
                    style = Stroke(width = 2.dp.toPx())
                )
                drawRect(
                    color = Color.Black,
                    topLeft = Offset(left, top),
                    size = Size(cellW, cellH),
                    style = Stroke(width = 1.dp.toPx())
                )
            }
        }
    }
}

@Composable
private fun RecentColorsGrid(
    recentColorsArgb: List<Long>,
    currentArgb: Long,
    onPick: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(
            text = "Recent:",
            fontFamily = InterFontFamily,
            fontSize = 11.sp,
            color = ClassicTextPrimary
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, Color(0xFF8C929B))
                .background(Color.White)
        ) {
            for (row in 0 until 6) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    for (col in 0 until 4) {
                        val idx = row * 4 + col
                        val swatch = recentColorsArgb.getOrNull(idx)
                        val isSelected = swatch != null && (swatch and 0xFFFFFFL) == (currentArgb and 0xFFFFFFL)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(19.dp)
                                .background(swatch?.toComposeColor() ?: Color.White)
                                .border(
                                    width = if (isSelected) 1.5.dp else 0.5.dp,
                                    color = if (isSelected) ClassicActiveBorder else Color(0xFFB5BBC3)
                                )
                                .clickable(enabled = swatch != null) {
                                    if (swatch != null) onPick(swatch)
                                }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentColorsHorizontalStrip(
    recentColorsArgb: List<Long>,
    currentArgb: Long,
    onPick: (Long) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = "Recent:",
            fontFamily = InterFontFamily,
            fontSize = 11.sp,
            color = ClassicTextPrimary
        )
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            val count = maxOf(8, recentColorsArgb.size)
            for (idx in 0 until count) {
                val swatch = recentColorsArgb.getOrNull(idx)
                val isSelected = swatch != null && (swatch and 0xFFFFFFL) == (currentArgb and 0xFFFFFFL)
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .background(swatch?.toComposeColor() ?: Color.White)
                        .border(
                            width = if (isSelected) 1.5.dp else 0.75.dp,
                            color = if (isSelected) ClassicActiveBorder else Color(0xFFB5BBC3)
                        )
                        .clickable(enabled = swatch != null) {
                            if (swatch != null) onPick(swatch)
                        }
                )
            }
        }
    }
}

/**
 * Classic 5 joined silver segmented tab strip (Basic | Color | Style | Algebra | Advanced | Scripting).
 */
@Composable
fun ClassicSegmentedTabBar(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .horizontalScroll(rememberScrollState())
            .clip(RoundedCornerShape(4.dp))
            .border(1.dp, Color(0xFF9EA5AE), RoundedCornerShape(4.dp))
    ) {
        tabs.forEachIndexed { idx, label ->
            val selected = idx == selectedIndex
            Box(
                modifier = Modifier
                    .background(
                        if (selected) {
                            Brush.verticalGradient(listOf(Color(0xFF7B838E), Color(0xFF9AA2AC)))
                        } else {
                            Brush.verticalGradient(listOf(Color(0xFFFAFBFD), Color(0xFFE0E4EA)))
                        }
                    )
                    .clickable { onSelect(idx) }
                    .padding(horizontal = 11.dp, vertical = 5.dp)
                    .testTag("prop_subtab_${label.lowercase()}"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    fontFamily = InterFontFamily,
                    fontSize = 11.5.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) Color.White else ClassicTextPrimary,
                    maxLines = 1
                )
            }
            if (idx < tabs.lastIndex) {
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(25.dp)
                        .background(Color(0xFFA9B0B9))
                )
            }
        }
    }
}

/**
 * Compact desktop single-line or multi-line input field matching Classic 5 Properties.
 */
@Composable
fun ClassicDesktopTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    singleLine: Boolean = true,
    minLines: Int = 1,
    onDone: (() -> Unit)? = null,
    testTagName: String? = null
) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .background(Color.White, RoundedCornerShape(2.dp))
            .border(
                width = if (focused) 1.25.dp else 1.dp,
                color = if (focused) ClassicActiveBorder else Color(0xFFACB3BC),
                shape = RoundedCornerShape(2.dp)
            )
            .padding(horizontal = 7.dp, vertical = if (singleLine) 5.dp else 6.dp)
            .let { if (testTagName != null) it.testTag(testTagName) else it }
    ) {
        if (value.isEmpty() && placeholder.isNotEmpty()) {
            Text(
                text = placeholder,
                fontFamily = InterFontFamily,
                fontSize = 12.sp,
                color = ClassicTextSecondary.copy(alpha = 0.7f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            minLines = minLines,
            cursorBrush = SolidColor(ClassicActiveBorder),
            textStyle = TextStyle(
                fontFamily = InterFontFamily,
                fontSize = 12.sp,
                color = ClassicTextPrimary,
                fontFeatureSettings = "tnum"
            ),
            keyboardOptions = KeyboardOptions(
                autoCorrectEnabled = false,
                imeAction = if (onDone != null) ImeAction.Done else ImeAction.Default
            ),
            keyboardActions = KeyboardActions(
                onDone = { onDone?.invoke() }
            ),
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { focused = it.isFocused }
        )
    }
}

/**
 * Inline Classic 5 form row: `Name: [ text field ] [optional action button]`.
 */
@Composable
fun ClassicDesktopLabeledField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    labelWidth: Dp = 74.dp,
    placeholder: String = "",
    actionLabel: String? = null,
    actionEnabled: Boolean = false,
    onAction: (() -> Unit)? = null,
    testTagName: String? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = label,
            fontFamily = InterFontFamily,
            fontSize = 11.5.sp,
            color = ClassicTextPrimary,
            textAlign = TextAlign.End,
            maxLines = 1,
            modifier = Modifier.width(labelWidth)
        )
        ClassicDesktopTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = placeholder,
            onDone = if (actionEnabled) onAction else null,
            testTagName = testTagName,
            modifier = Modifier.weight(1f)
        )
        if (actionLabel != null && onAction != null) {
            ClassicDesktopButton(
                label = actionLabel,
                enabled = actionEnabled,
                onClick = onAction
            )
        }
    }
}

/**
 * Compact Classic 5 desktop checkbox (steel-blue check fill, tight vertical rhythm).
 */
@Composable
fun ClassicDesktopCheckbox(
    label: String,
    checked: Boolean,
    modifier: Modifier = Modifier,
    trailingContent: (@Composable () -> Unit)? = null,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = modifier
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Box(
            modifier = Modifier
                .size(16.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(
                    if (checked) {
                        Brush.verticalGradient(listOf(Color(0xFF4B84C4), Color(0xFF2D62A0)))
                    } else {
                        Brush.verticalGradient(listOf(Color.White, Color(0xFFECEFF3)))
                    }
                )
                .border(
                    width = 1.dp,
                    color = if (checked) Color(0xFF28558A) else Color(0xFF9EA5AE),
                    shape = RoundedCornerShape(3.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            if (checked) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(12.dp)
                )
            }
        }
        Text(
            text = label,
            fontFamily = InterFontFamily,
            fontSize = 12.sp,
            color = ClassicTextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (trailingContent != null) {
            Spacer(Modifier.width(4.dp))
            trailingContent()
        }
    }
}

/**
 * Authentic silver brushed desktop button (`[Delete]`, `[Apply Defaults]`, `[Close]`).
 */
@Composable
fun ClassicDesktopButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    emphasized: Boolean = false
) {
    val bgBrush = when {
        !enabled -> Brush.verticalGradient(listOf(Color(0xFFF3F4F6), Color(0xFFE7E9EC)))
        emphasized -> Brush.verticalGradient(listOf(Color(0xFFEAF3FC), Color(0xFFC8DEF4)))
        else -> Brush.verticalGradient(listOf(Color(0xFFFCFDFF), Color(0xFFDFE3E9)))
    }
    val borderColor = when {
        !enabled -> Color(0xFFC8CDD4)
        emphasized -> ClassicActiveBorder
        else -> Color(0xFF9EA5AE)
    }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(bgBrush)
            .border(1.dp, borderColor, RoundedCornerShape(4.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) ClassicTextPrimary else ClassicTextSecondary.copy(alpha = 0.5f),
                modifier = Modifier.size(14.dp)
            )
        }
        Text(
            text = label,
            fontFamily = InterFontFamily,
            fontSize = 11.5.sp,
            fontWeight = if (emphasized) FontWeight.SemiBold else FontWeight.Medium,
            color = if (enabled) ClassicTextPrimary else ClassicTextSecondary.copy(alpha = 0.5f),
            maxLines = 1
        )
    }
}

/**
 * Compact Classic 5 desktop combo-box (`[ Name  ↕ ]`), adaptive for Workstation cursor & Mobile touch.
 */
@Composable
fun <T> ClassicDesktopDropdown(
    popupId: String,
    items: List<T>,
    selected: T,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    var expanded by remember { mutableStateOf(false) }
    var anchorLeftPx by remember { mutableFloatStateOf(0f) }
    var anchorBottomPx by remember { mutableFloatStateOf(0f) }
    val inWorkstation = LocalWorkstationModeActive.current

    Box(
        modifier = modifier.onGloballyPositioned { coords ->
            val b = coords.boundsInRoot()
            anchorLeftPx = b.left
            anchorBottomPx = b.bottom
        }
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .background(
                    if (enabled) {
                        Brush.verticalGradient(listOf(Color(0xFFFCFDFF), Color(0xFFE3E7ED)))
                    } else {
                        Brush.verticalGradient(listOf(Color(0xFFF3F4F6), Color(0xFFECEEF1)))
                    }
                )
                .border(1.dp, Color(0xFF9EA5AE), RoundedCornerShape(4.dp))
                .clickable(enabled = enabled) { expanded = !expanded }
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = labelOf(selected),
                fontFamily = InterFontFamily,
                fontSize = 11.5.sp,
                color = if (enabled) ClassicTextPrimary else ClassicTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Icon(
                imageVector = Icons.Default.UnfoldMore,
                contentDescription = "Choose option",
                tint = ClassicTextSecondary,
                modifier = Modifier.size(14.dp)
            )
        }

        ClassicAdaptiveDropdown(
            popupId = popupId,
            expanded = expanded,
            onDismissRequest = { expanded = false },
            anchorLeftInRootPx = anchorLeftPx,
            anchorBottomInRootPx = anchorBottomPx,
            mobileOffset = DpOffset(0.dp, 2.dp),
            desktopWidth = 160.dp
        ) {
            items.forEach { item ->
                val isSel = item == selected
                if (inWorkstation) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (isSel) ClassicActiveFill else Color.Transparent)
                            .clickable {
                                expanded = false
                                onSelect(item)
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = labelOf(item),
                            fontFamily = InterFontFamily,
                            fontSize = 11.5.sp,
                            fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isSel) ClassicActiveBorder else ClassicTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = labelOf(item),
                                fontFamily = InterFontFamily,
                                fontSize = 12.sp,
                                fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (isSel) ClassicActiveBorder else ClassicTextPrimary
                            )
                        },
                        onClick = {
                            expanded = false
                            onSelect(item)
                        }
                    )
                }
            }
        }
    }
}
