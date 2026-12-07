package com.example.geogebra.ui.icons

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.geogebra.model.LineStyle
import com.example.geogebra.model.PointStyle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private fun DrawScope.drawTinyGlyph(
    text: String,
    centerX: Float,
    baselineY: Float,
    sizePx: Float,
    color: Color,
    bold: Boolean = true
) {
    drawIntoCanvas { canvas ->
        val paint = Paint().apply {
            isAntiAlias = true
            this.color = color.toArgb()
            textSize = sizePx
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
        }
        canvas.nativeCanvas.drawText(text, centerX, baselineY, paint)
    }
}

/** Authentic GeoGebra Classic 5 Style Bar: Show/Hide Axes L-axis icon with ticks. */
@Composable
fun ClassicAxesIcon(
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
    tint: Color = Color(0xFF6B6B6B)
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = (w * 0.08f).coerceAtLeast(1.1f)
        val axisX = w * 0.24f
        val axisY = h * 0.78f
        // Vertical y-axis
        drawLine(tint, Offset(axisX, h * 0.12f), Offset(axisX, h * 0.90f), strokeWidth = sw)
        // Horizontal x-axis
        drawLine(tint, Offset(w * 0.10f, axisY), Offset(w * 0.90f, axisY), strokeWidth = sw)
        // Subtle tick marks along y-axis & x-axis
        val tick = w * 0.09f
        listOf(0.28f, 0.52f).forEach { frac ->
            drawLine(tint, Offset(axisX - tick, h * frac), Offset(axisX, h * frac), strokeWidth = sw * 0.85f)
        }
        listOf(0.50f, 0.74f).forEach { frac ->
            drawLine(tint, Offset(w * frac, axisY), Offset(w * frac, axisY + tick), strokeWidth = sw * 0.85f)
        }
    }
}

/** Authentic GeoGebra Classic 5 Style Bar: Show/Hide Grid fine 4x4 mesh icon. */
@Composable
fun ClassicGridIcon(
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
    tint: Color = Color(0xFF9E9E9E)
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = (w * 0.055f).coerceAtLeast(0.9f)
        val pad = w * 0.12f
        val span = w - pad * 2f
        val steps = 4
        for (i in 0..steps) {
            val pos = pad + span * (i / steps.toFloat())
            drawLine(tint, Offset(pos, pad), Offset(pos, h - pad), strokeWidth = sw)
            drawLine(tint, Offset(pad, pos), Offset(w - pad, pos), strokeWidth = sw)
        }
    }
}

/** Authentic GeoGebra Classic 5 Style Bar: Standard View gray house icon. */
@Composable
fun ClassicHomeViewIcon(
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
    tint: Color = Color(0xFF888888)
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val roof = Path().apply {
            moveTo(w * 0.50f, h * 0.14f)
            lineTo(w * 0.88f, h * 0.50f)
            lineTo(w * 0.76f, h * 0.50f)
            lineTo(w * 0.76f, h * 0.86f)
            lineTo(w * 0.58f, h * 0.86f)
            lineTo(w * 0.58f, h * 0.62f)
            lineTo(w * 0.42f, h * 0.62f)
            lineTo(w * 0.42f, h * 0.86f)
            lineTo(w * 0.24f, h * 0.86f)
            lineTo(w * 0.24f, h * 0.50f)
            lineTo(w * 0.12f, h * 0.50f)
            close()
        }
        drawPath(roof, color = tint)
    }
}

/** Authentic GeoGebra Classic 5 Style Bar: Horizontal gray U-magnet `C:` icon. */
@Composable
fun ClassicMagnetIcon(
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
    tint: Color = Color(0xFF7D7D7D)
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = (w * 0.17f).coerceAtLeast(2.2f)
        // U-magnet body facing right
        val magnet = Path().apply {
            moveTo(w * 0.62f, h * 0.24f)
            lineTo(w * 0.42f, h * 0.24f)
            cubicTo(w * 0.16f, h * 0.24f, w * 0.16f, h * 0.76f, w * 0.42f, h * 0.76f)
            lineTo(w * 0.62f, h * 0.76f)
        }
        drawPath(magnet, color = tint, style = Stroke(width = sw, cap = StrokeCap.Butt, join = StrokeJoin.Round))
        // Two separated metallic pole tips on the right (forming the iconic `C:` look)
        val tipW = w * 0.16f
        val tipH = sw * 0.96f
        drawRect(tint.copy(alpha = 0.72f), topLeft = Offset(w * 0.72f, h * 0.24f - tipH / 2f), size = Size(tipW, tipH))
        drawRect(tint.copy(alpha = 0.72f), topLeft = Offset(w * 0.72f, h * 0.76f - tipH / 2f), size = Size(tipW, tipH))
    }
}

/** Authentic GeoGebra Classic 5 crisp white `AA` badge (Style Bar & Context Menu Show Label). */
@Composable
fun ClassicLabelAAIcon(
    modifier: Modifier = Modifier,
    size: Dp = 16.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val pad = w * 0.06f
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(pad, pad),
            size = Size(w - pad * 2f, h - pad * 2f),
            cornerRadius = CornerRadius(w * 0.12f, w * 0.12f)
        )
        drawRoundRect(
            color = Color(0xFFB4B4B4),
            topLeft = Offset(pad, pad),
            size = Size(w - pad * 2f, h - pad * 2f),
            cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
            style = Stroke(width = (w * 0.06f).coerceAtLeast(0.8f))
        )
        drawTinyGlyph("A", w * 0.34f, h * 0.74f, h * 0.56f, Color(0xFF424242), bold = true)
        drawTinyGlyph("A", w * 0.67f, h * 0.74f, h * 0.56f, Color(0xFF8C8C8C), bold = true)
    }
}

/** Authentic GeoGebra Classic 5 Context Menu: Show Object (pale blue dot + hollow circle). */
@Composable
fun ClassicShowObjectIcon(
    modifier: Modifier = Modifier,
    size: Dp = 16.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val r = w * 0.21f
        // Top-left filled light-blue dot
        drawCircle(
            color = Color(0xFF8FB4E8),
            radius = r,
            center = Offset(w * 0.34f, h * 0.34f)
        )
        drawCircle(
            color = Color(0xFF5A7FB5),
            radius = r,
            center = Offset(w * 0.34f, h * 0.34f),
            style = Stroke(width = (w * 0.06f).coerceAtLeast(0.8f))
        )
        // Bottom-right hollow white circle
        drawCircle(
            color = Color.White,
            radius = r,
            center = Offset(w * 0.66f, h * 0.66f)
        )
        drawCircle(
            color = Color(0xFF7A7A7A),
            radius = r,
            center = Offset(w * 0.66f, h * 0.66f),
            style = Stroke(width = (w * 0.07f).coerceAtLeast(0.9f))
        )
    }
}

/** Authentic GeoGebra Classic 5 Context Menu: Trace On (diagonal trail of royal-blue dots). */
@Composable
fun ClassicTraceOnIcon(
    modifier: Modifier = Modifier,
    size: Dp = 16.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val r = w * 0.145f
        val pts = listOf(
            Offset(w * 0.22f, h * 0.78f),
            Offset(w * 0.41f, h * 0.59f),
            Offset(w * 0.60f, h * 0.40f),
            Offset(w * 0.79f, h * 0.21f)
        )
        pts.forEachIndexed { i, c ->
            val alpha = 0.55f + 0.15f * i
            drawCircle(color = Color(0xFF1A23DF).copy(alpha = alpha), radius = r, center = c)
            drawCircle(
                color = Color(0xFF0B106E).copy(alpha = alpha),
                radius = r,
                center = c,
                style = Stroke(width = (w * 0.055f).coerceAtLeast(0.75f))
            )
        }
    }
}

/** Authentic GeoGebra Classic 5 Context Menu: Rename (crisp white box with `a` top-left, `b` bottom-right). */
@Composable
fun ClassicRenameIcon(
    modifier: Modifier = Modifier,
    size: Dp = 16.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val pad = w * 0.08f
        drawRect(
            color = Color.White,
            topLeft = Offset(pad, pad),
            size = Size(w - pad * 2f, h - pad * 2f)
        )
        drawRect(
            color = Color(0xFF5A5A5A),
            topLeft = Offset(pad, pad),
            size = Size(w - pad * 2f, h - pad * 2f),
            style = Stroke(width = (w * 0.065f).coerceAtLeast(0.9f))
        )
        drawTinyGlyph("a", w * 0.34f, h * 0.52f, h * 0.46f, Color(0xFF333333), bold = false)
        drawTinyGlyph("b", w * 0.67f, h * 0.84f, h * 0.52f, Color(0xFF111111), bold = true)
    }
}

/** Authentic GeoGebra Classic 5 Context Menu: Delete (diagonal cream/gray rectangular eraser). */
@Composable
fun ClassicDeleteEraserIcon(
    modifier: Modifier = Modifier,
    size: Dp = 16.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = (w * 0.06f).coerceAtLeast(0.85f)
        // Upper warm cream sleeve of eraser
        val body = Path().apply {
            moveTo(w * 0.46f, h * 0.14f)
            lineTo(w * 0.78f, h * 0.24f)
            lineTo(w * 0.58f, h * 0.74f)
            lineTo(w * 0.26f, h * 0.64f)
            close()
        }
        drawPath(body, color = Color(0xFFF3F0DC))
        drawPath(body, color = Color(0xFF7B7664), style = Stroke(width = sw, join = StrokeJoin.Round))
        // Lower gray rubber tip
        val tip = Path().apply {
            moveTo(w * 0.26f, h * 0.64f)
            lineTo(w * 0.58f, h * 0.74f)
            lineTo(w * 0.50f, h * 0.88f)
            lineTo(w * 0.18f, h * 0.78f)
            close()
        }
        drawPath(tip, color = Color(0xFFCFD3D8))
        drawPath(tip, color = Color(0xFF666B72), style = Stroke(width = sw, join = StrokeJoin.Round))
        // Subtle floor shadow line
        drawLine(Color(0xFFB5B5B5), Offset(w * 0.18f, h * 0.90f), Offset(w * 0.72f, h * 0.90f), strokeWidth = sw)
    }
}

/** Authentic GeoGebra Classic 5 8-tooth metallic silver gear (Properties / Preferences). */
@Composable
fun ClassicGearIcon(
    modifier: Modifier = Modifier,
    size: Dp = 16.dp,
    tint: Color = Color(0xFF8C8C8C)
) {
    Canvas(modifier = modifier.size(size)) {
        drawClassicGear(
            center = Offset(this.size.width / 2f, this.size.height / 2f),
            outerR = this.size.minDimension * 0.45f,
            innerR = this.size.minDimension * 0.32f,
            holeR = this.size.minDimension * 0.15f,
            fill = tint,
            stroke = Color(0xFF5D5D5D)
        )
    }
}

private fun DrawScope.drawClassicGear(
    center: Offset,
    outerR: Float,
    innerR: Float,
    holeR: Float,
    fill: Color,
    stroke: Color,
    teeth: Int = 8
) {
    val path = Path()
    val step = (2.0 * PI) / teeth
    for (i in 0 until teeth) {
        val a0 = i * step
        val a1 = a0 + step * 0.22
        val a2 = a0 + step * 0.52
        val a3 = a0 + step * 0.74
        val p0 = Offset(center.x + (innerR * cos(a0)).toFloat(), center.y + (innerR * sin(a0)).toFloat())
        val p1 = Offset(center.x + (outerR * cos(a1)).toFloat(), center.y + (outerR * sin(a1)).toFloat())
        val p2 = Offset(center.x + (outerR * cos(a2)).toFloat(), center.y + (outerR * sin(a2)).toFloat())
        val p3 = Offset(center.x + (innerR * cos(a3)).toFloat(), center.y + (innerR * sin(a3)).toFloat())
        if (i == 0) path.moveTo(p0.x, p0.y) else path.lineTo(p0.x, p0.y)
        path.lineTo(p1.x, p1.y)
        path.lineTo(p2.x, p2.y)
        path.lineTo(p3.x, p3.y)
    }
    path.close()
    drawPath(path, color = fill)
    drawPath(path, color = stroke, style = Stroke(width = (outerR * 0.12f).coerceAtLeast(0.8f), join = StrokeJoin.Round))
    drawCircle(color = Color.White, radius = holeR, center = center)
    drawCircle(color = stroke, radius = holeR, center = center, style = Stroke(width = (outerR * 0.11f).coerceAtLeast(0.75f)))
}

/** Authentic Classic 5 Preferences Popup: Graphics icon (green circle + blue triangle). */
@Composable
fun ClassicPrefsGraphicsIcon(modifier: Modifier = Modifier, size: Dp = 18.dp) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        // Green circle bottom-left
        drawCircle(
            color = Color(0xFF4CAF50).copy(alpha = 0.55f),
            radius = w * 0.28f,
            center = Offset(w * 0.38f, h * 0.62f)
        )
        drawCircle(
            color = Color(0xFF2E7D32),
            radius = w * 0.28f,
            center = Offset(w * 0.38f, h * 0.62f),
            style = Stroke(width = 1.1f)
        )
        // Blue triangle overlapping top-right
        val tri = Path().apply {
            moveTo(w * 0.56f, h * 0.14f)
            lineTo(w * 0.88f, h * 0.78f)
            lineTo(w * 0.26f, h * 0.78f)
            close()
        }
        drawPath(tri, color = Color(0xFF2962FF).copy(alpha = 0.75f))
        drawPath(tri, color = Color(0xFF1232A8), style = Stroke(width = 1.1f, join = StrokeJoin.Round))
    }
}

/** Authentic Classic 5 Preferences Popup: Layout icon (mini window split panes). */
@Composable
fun ClassicPrefsLayoutIcon(modifier: Modifier = Modifier, size: Dp = 18.dp) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val pad = w * 0.10f
        drawRect(Color(0xFFF5F5F5), Offset(pad, pad), Size(w - pad * 2f, h - pad * 2f))
        drawRect(Color(0xFF8C8C8C), Offset(pad, pad), Size(w - pad * 2f, h - pad * 2f), style = Stroke(1.1f))
        // Top header bar
        drawRect(Color(0xFFD6D9DE), Offset(pad, pad), Size(w - pad * 2f, h * 0.22f))
        drawLine(Color(0xFF8C8C8C), Offset(pad, pad + h * 0.22f), Offset(w - pad, pad + h * 0.22f), 1f)
        // Left/Right pane split
        drawLine(Color(0xFF8C8C8C), Offset(w * 0.44f, pad + h * 0.22f), Offset(w * 0.44f, h - pad), 1f)
        // Right horizontal split
        drawLine(Color(0xFF8C8C8C), Offset(w * 0.44f, h * 0.58f), Offset(w - pad, h * 0.58f), 1f)
    }
}

/** Authentic Classic 5 Preferences Popup: Defaults icon (gear inside corner-boxed square). */
@Composable
fun ClassicPrefsDefaultsIcon(modifier: Modifier = Modifier, size: Dp = 18.dp) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val pad = w * 0.14f
        drawRect(
            color = Color(0xFF7A8BA0),
            topLeft = Offset(pad, pad),
            size = Size(w - pad * 2f, h - pad * 2f),
            style = Stroke(1f)
        )
        // Four tiny corner handles
        val boxS = w * 0.14f
        listOf(
            Offset(pad - boxS / 2f, pad - boxS / 2f),
            Offset(w - pad - boxS / 2f, pad - boxS / 2f),
            Offset(pad - boxS / 2f, h - pad - boxS / 2f),
            Offset(w - pad - boxS / 2f, h - pad - boxS / 2f)
        ).forEach { pt ->
            drawRect(Color(0xFF5D87C6), topLeft = pt, size = Size(boxS, boxS))
        }
        drawClassicGear(
            center = Offset(w * 0.50f, h * 0.50f),
            outerR = w * 0.26f,
            innerR = w * 0.18f,
            holeR = w * 0.08f,
            fill = Color(0xFF8C8C8C),
            stroke = Color(0xFF555555)
        )
    }
}

/** Authentic Classic 5 Preferences Popup: Algebra icon (3 stacked marbles: blue, white, blue). */
@Composable
fun ClassicPrefsAlgebraIcon(modifier: Modifier = Modifier, size: Dp = 18.dp) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val r = w * 0.14f
        val cx = w * 0.50f
        listOf(0.22f to true, 0.50f to false, 0.78f to true).forEach { (yf, filled) ->
            val c = Offset(cx, h * yf)
            drawCircle(if (filled) Color(0xFF5B63F6) else Color.White, r, c)
            drawCircle(Color(0xFF454BC0), r, c, style = Stroke(1f))
        }
    }
}

/** Authentic Classic 5 Preferences Popup: Advanced icon (two interlocking blue/silver gears). */
@Composable
fun ClassicPrefsAdvancedIcon(modifier: Modifier = Modifier, size: Dp = 18.dp) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        drawClassicGear(
            center = Offset(w * 0.36f, h * 0.38f),
            outerR = w * 0.27f,
            innerR = w * 0.19f,
            holeR = w * 0.09f,
            fill = Color(0xFF5694D8),
            stroke = Color(0xFF285C96),
            teeth = 7
        )
        drawClassicGear(
            center = Offset(w * 0.66f, h * 0.66f),
            outerR = w * 0.25f,
            innerR = w * 0.17f,
            holeR = w * 0.08f,
            fill = Color(0xFF9EA6B0),
            stroke = Color(0xFF5A626C),
            teeth = 7
        )
    }
}

/** Authentic Classic 5 Style Bar: Line Style & Thickness preview glyph. */
@Composable
fun ClassicLineStyleIcon(
    lineStyle: LineStyle,
    thickness: Int,
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
    tint: Color = Color(0xFF222222)
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = (thickness.coerceIn(1, 7) * 0.55f + 1f).dp.toPx().coerceAtMost(4.5.dp.toPx())
        val pe = when (lineStyle) {
            LineStyle.SOLID -> null
            LineStyle.LONG_DASH -> PathEffect.dashPathEffect(floatArrayOf(w * 0.32f, w * 0.16f))
            LineStyle.SHORT_DASH -> PathEffect.dashPathEffect(floatArrayOf(w * 0.16f, w * 0.12f))
            LineStyle.DOTTED -> PathEffect.dashPathEffect(floatArrayOf(w * 0.07f, w * 0.11f))
            LineStyle.DASH_DOT -> PathEffect.dashPathEffect(floatArrayOf(w * 0.24f, w * 0.10f, w * 0.07f, w * 0.10f))
        }
        drawLine(
            color = tint,
            start = Offset(w * 0.10f, h * 0.50f),
            end = Offset(w * 0.90f, h * 0.50f),
            strokeWidth = sw,
            pathEffect = pe,
            cap = StrokeCap.Butt
        )
    }
}

/** Authentic Classic 5 Style Bar: Point Style preview glyph. */
@Composable
fun ClassicPointStyleIcon(
    pointStyle: PointStyle,
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 16.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val c = Offset(w / 2f, h / 2f)
        val r = w * 0.30f
        when (pointStyle) {
            PointStyle.FULL_DOT -> {
                drawCircle(color, r, c)
                drawCircle(Color(0xFF1A1A1A), r, c, style = Stroke(1.1f))
            }
            PointStyle.EMPTY_DOT -> {
                drawCircle(Color.White, r, c)
                drawCircle(color, r, c, style = Stroke(1.8f))
            }
            PointStyle.CROSS -> {
                drawLine(color, Offset(c.x - r, c.y - r), Offset(c.x + r, c.y + r), strokeWidth = 2f)
                drawLine(color, Offset(c.x - r, c.y + r), Offset(c.x + r, c.y - r), strokeWidth = 2f)
            }
            PointStyle.PLUS -> {
                drawLine(color, Offset(c.x - r, c.y), Offset(c.x + r, c.y), strokeWidth = 2f)
                drawLine(color, Offset(c.x, c.y - r), Offset(c.x, c.y + r), strokeWidth = 2f)
            }
            PointStyle.DIAMOND -> {
                val p = Path().apply {
                    moveTo(c.x, c.y - r)
                    lineTo(c.x + r, c.y)
                    lineTo(c.x, c.y + r)
                    lineTo(c.x - r, c.y)
                    close()
                }
                drawPath(p, color)
                drawPath(p, Color(0xFF1A1A1A), style = Stroke(1f))
            }
            PointStyle.TRIANGLE_UP -> {
                val p = Path().apply {
                    moveTo(c.x, c.y - r)
                    lineTo(c.x + r, c.y + r * 0.85f)
                    lineTo(c.x - r, c.y + r * 0.85f)
                    close()
                }
                drawPath(p, color)
                drawPath(p, Color(0xFF1A1A1A), style = Stroke(1f))
            }
            PointStyle.TRIANGLE_DOWN -> {
                val p = Path().apply {
                    moveTo(c.x - r, c.y - r * 0.85f)
                    lineTo(c.x + r, c.y - r * 0.85f)
                    lineTo(c.x, c.y + r)
                    close()
                }
                drawPath(p, color)
                drawPath(p, Color(0xFF1A1A1A), style = Stroke(1f))
            }
        }
    }
}

/** Crisp Classic 5 small disclosure triangle (`▸` or `▾`). */
@Composable
fun ClassicDisclosureTriangle(
    expanded: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 10.dp,
    tint: Color = Color(0xFF6A6A6A)
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val path = if (expanded) {
            Path().apply {
                moveTo(w * 0.14f, h * 0.28f)
                lineTo(w * 0.86f, h * 0.28f)
                lineTo(w * 0.50f, h * 0.78f)
                close()
            }
        } else {
            Path().apply {
                moveTo(w * 0.28f, h * 0.14f)
                lineTo(w * 0.78f, h * 0.50f)
                lineTo(w * 0.28f, h * 0.86f)
                close()
            }
        }
        drawPath(path, color = tint)
    }
}

/** Authentic Classic 5 square bordered close button `[×]` for Algebra & Graphics pane headers. */
@Composable
fun ClassicPaneCloseIcon(
    modifier: Modifier = Modifier,
    size: Dp = 16.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        drawRect(Color(0xFFF6F6F6), Offset(0.5f, 0.5f), Size(w - 1f, h - 1f))
        drawRect(Color(0xFFB5B5B5), Offset(0.5f, 0.5f), Size(w - 1f, h - 1f), style = Stroke(1f))
        val p = w * 0.28f
        val sw = (w * 0.09f).coerceAtLeast(1.2f)
        drawLine(Color(0xFF666666), Offset(p, p), Offset(w - p, h - p), strokeWidth = sw, cap = StrokeCap.Square)
        drawLine(Color(0xFF666666), Offset(w - p, p), Offset(p, h - p), strokeWidth = sw, cap = StrokeCap.Square)
    }
}

/** Authentic Classic 5 Algebra Style Bar: Sort By icon (hierarchical lines). */
@Composable
fun ClassicSortByIcon(
    modifier: Modifier = Modifier,
    size: Dp = 16.dp,
    tint: Color = Color(0xFF555555)
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = (w * 0.09f).coerceAtLeast(1.2f)
        drawLine(tint, Offset(w * 0.14f, h * 0.26f), Offset(w * 0.86f, h * 0.26f), strokeWidth = sw)
        drawLine(tint, Offset(w * 0.28f, h * 0.50f), Offset(w * 0.86f, h * 0.50f), strokeWidth = sw)
        drawLine(tint, Offset(w * 0.28f, h * 0.74f), Offset(w * 0.74f, h * 0.74f), strokeWidth = sw)
        drawCircle(Color(0xFF5B63F6), w * 0.08f, Offset(w * 0.16f, h * 0.50f))
        drawCircle(Color(0xFF5B63F6), w * 0.08f, Offset(w * 0.16f, h * 0.74f))
    }
}
