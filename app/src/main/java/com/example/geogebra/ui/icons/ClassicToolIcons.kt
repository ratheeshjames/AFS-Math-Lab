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
import com.example.geogebra.model.GeoTool
import kotlin.math.*

private val DotBlue = Color(0xFF0000CC)
private val DotRed = Color(0xFFD31C1C)
private val DotDark = Color(0xFF222222)
private val StrokeBlack = Color(0xFF151515)
private val PolyFill = Color(0x45D47A42)
private val PolyStroke = Color(0xFF8C3B14)
private val SectorFill = Color(0x387A90A8)
private val AngleRedFill = Color(0x48E53935)
private val AngleRedStroke = Color(0xFFC62828)
private val ListGreen = Color(0xFF1E8E3E)
private val GreyLine = Color(0xFF7A8088)
private val LightGrey = Color(0xFFAAB0B8)
private val WedgeGrey = Color(0x66B0B6BE)

/**
 * Exact 32x32 GeoGebra Classic 5 vector toolbar icons faithfully reproducing all 11 desktop
 * tool groups and every individual tool icon (royal blue free points, crimson dependent objects,
 * terracotta polygons, crisp black curves, and authentic Classic 5 glyphs: A, z, a, α, cm, cm²,
 * {1,2}, ?/a=b, k, a=2, ABC, OK, a=[1], AA, brush, eraser).
 */
@Composable
fun ClassicToolIcon(
    tool: GeoTool,
    modifier: Modifier = Modifier,
    size: Dp = 26.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val s = min(w, h) / 32f
        val sw = 1.55f * s
        val dotR = 2.65f * s
        val smallDotR = 2.15f * s

        fun pt(x: Float, y: Float) = Offset(x * s, y * s)

        fun drawDot(x: Float, y: Float, color: Color = DotBlue, r: Float = dotR) {
            drawCircle(color = color, radius = r, center = pt(x, y))
            drawCircle(
                color = StrokeBlack,
                radius = r,
                center = pt(x, y),
                style = Stroke(width = 0.75f * s)
            )
        }

        fun drawArrowHead(
            tip: Offset,
            from: Offset,
            color: Color = StrokeBlack,
            headLen: Float = 5.6f * s,
            spread: Float = 0.44f
        ) {
            val ang = atan2(tip.y - from.y, tip.x - from.x)
            val p1 = Offset(tip.x - headLen * cos(ang - spread), tip.y - headLen * sin(ang - spread))
            val p2 = Offset(tip.x - headLen * cos(ang + spread), tip.y - headLen * sin(ang + spread))
            val path = Path().apply {
                moveTo(tip.x, tip.y)
                lineTo(p1.x, p1.y)
                lineTo(p2.x, p2.y)
                close()
            }
            drawPath(path, color)
        }

        fun drawLineSeg(
            x1: Float, y1: Float,
            x2: Float, y2: Float,
            color: Color = StrokeBlack,
            width: Float = sw,
            dashed: Boolean = false
        ) {
            drawLine(
                color = color,
                start = pt(x1, y1),
                end = pt(x2, y2),
                strokeWidth = width,
                cap = StrokeCap.Round,
                pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(2.6f * s, 2.2f * s)) else null
            )
        }

        fun drawGlyph(
            text: String,
            x: Float,
            y: Float,
            sizeUnits: Float,
            color: Color = StrokeBlack,
            bold: Boolean = false,
            serif: Boolean = false,
            italic: Boolean = false,
            alignCenter: Boolean = false
        ) {
            val style = when {
                bold && italic -> Typeface.BOLD_ITALIC
                bold -> Typeface.BOLD
                italic -> Typeface.ITALIC
                else -> Typeface.NORMAL
            }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color.toArgb()
                this.textSize = sizeUnits * s
                this.typeface = Typeface.create(if (serif) Typeface.SERIF else Typeface.SANS_SERIF, style)
                this.textAlign = if (alignCenter) Paint.Align.CENTER else Paint.Align.LEFT
            }
            drawIntoCanvas { c ->
                c.nativeCanvas.drawText(text, x * s, y * s, paint)
            }
        }

        when (tool) {
            // =========================================================================
            // 1. MOVE GROUP
            // =========================================================================
            GeoTool.MOVE -> {
                val p = Path().apply {
                    moveTo(9.5f * s, 4f * s)
                    lineTo(9.5f * s, 24.5f * s)
                    lineTo(14.5f * s, 19.5f * s)
                    lineTo(18.5f * s, 27.5f * s)
                    lineTo(21.8f * s, 25.8f * s)
                    lineTo(17.8f * s, 18.2f * s)
                    lineTo(24.5f * s, 18.2f * s)
                    close()
                }
                drawPath(p, Color.White)
                drawPath(p, StrokeBlack, style = Stroke(1.45f * s, join = StrokeJoin.Round))
            }

            GeoTool.MOVE_AROUND_POINT -> {
                // Classic 5: rotation cone from bottom-left blue dot toward white cursor arrow
                val wedge = Path().apply {
                    moveTo(6.5f * s, 25f * s)
                    lineTo(11f * s, 13f * s)
                    lineTo(19f * s, 19.5f * s)
                    close()
                }
                drawPath(wedge, Color(0x66C5B880))
                drawPath(wedge, GreyLine, style = Stroke(0.9f * s))
                drawDot(6.5f, 25f, DotBlue, smallDotR)
                val arrow = Path().apply {
                    moveTo(15f * s, 4.5f * s)
                    lineTo(15f * s, 20f * s)
                    lineTo(19f * s, 16.5f * s)
                    lineTo(22.2f * s, 22.5f * s)
                    lineTo(24.8f * s, 21.2f * s)
                    lineTo(21.5f * s, 15.2f * s)
                    lineTo(26.5f * s, 15.2f * s)
                    close()
                }
                drawPath(arrow, Color.White)
                drawPath(arrow, StrokeBlack, style = Stroke(1.3f * s, join = StrokeJoin.Round))
            }

            GeoTool.FREEHAND_SHAPE -> {
                // Classic 5: red freehand sine-like curve + angled stylus/pencil on right
                val curve = Path().apply {
                    moveTo(4f * s, 23f * s)
                    cubicTo(7.5f * s, 6f * s, 14.5f * s, 6f * s, 17f * s, 22f * s)
                    cubicTo(19f * s, 28f * s, 22.5f * s, 20f * s, 24f * s, 15f * s)
                }
                drawPath(curve, DotRed, style = Stroke(1.5f * s, cap = StrokeCap.Round))
                val pencil = Path().apply {
                    moveTo(16.5f * s, 24.5f * s)
                    lineTo(18.5f * s, 19.5f * s)
                    lineTo(26.5f * s, 5.5f * s)
                    lineTo(29f * s, 7f * s)
                    lineTo(21f * s, 21f * s)
                    close()
                }
                drawPath(pencil, Color(0xFF5D4037))
                drawPath(pencil, StrokeBlack, style = Stroke(1.0f * s, join = StrokeJoin.Round))
            }

            GeoTool.PEN -> {
                // Classic 5: bold angled black marker pen
                val body = Path().apply {
                    moveTo(8f * s, 24f * s)
                    lineTo(22.5f * s, 5.5f * s)
                    lineTo(27.2f * s, 9.2f * s)
                    lineTo(12.5f * s, 27.2f * s)
                    close()
                }
                drawPath(body, StrokeBlack)
                val tip = Path().apply {
                    moveTo(5.5f * s, 27.5f * s)
                    lineTo(8f * s, 24f * s)
                    lineTo(12.5f * s, 27.2f * s)
                    close()
                }
                drawPath(tip, Color(0xFF333333))
                drawLineSeg(19.5f, 9f, 24.2f, 12.7f, Color.White, 1.2f * s)
            }

            // =========================================================================
            // 2. POINT GROUP
            // =========================================================================
            GeoTool.POINT -> {
                drawDot(10.5f, 21.5f, DotBlue, 3.1f * s)
                drawGlyph("A", 16.5f, 15.5f, 13.5f, DotBlue, bold = true)
            }

            GeoTool.POINT_ON_OBJECT -> {
                val tri = Path().apply {
                    moveTo(6f * s, 26f * s)
                    lineTo(11f * s, 6f * s)
                    lineTo(27.5f * s, 20f * s)
                    close()
                }
                drawPath(tri, PolyFill)
                drawPath(tri, PolyStroke, style = Stroke(1.4f * s, join = StrokeJoin.Round))
                drawDot(8.5f, 16f, DotBlue, 2.5f * s)
                drawGlyph("A", 12.5f, 20f, 11f, DotBlue, bold = true)
            }

            GeoTool.ATTACH_DETACH -> {
                drawLineSeg(6f, 26f, 26f, 6f, StrokeBlack, 1.55f * s)
                drawDot(7f, 25f, DotBlue, smallDotR)
                drawDot(15f, 17f, DotBlue, smallDotR)
                drawDot(24.5f, 7.5f, DotRed, smallDotR)
            }

            GeoTool.INTERSECT -> {
                val c1 = Path().apply {
                    moveTo(4.5f * s, 8.5f * s)
                    quadraticTo(16f * s, 14f * s, 27f * s, 26.5f * s)
                }
                val c2 = Path().apply {
                    moveTo(5.5f * s, 23f * s)
                    quadraticTo(17f * s, 16f * s, 27.5f * s, 11.5f * s)
                }
                drawPath(c1, StrokeBlack, style = Stroke(1.5f * s, cap = StrokeCap.Round))
                drawPath(c2, StrokeBlack, style = Stroke(1.5f * s, cap = StrokeCap.Round))
                drawDot(16.8f, 16.4f, DotRed, 2.8f * s)
            }

            GeoTool.MIDPOINT_CENTER -> {
                drawDot(7.5f, 24.5f, DotBlue, 2.6f * s)
                drawDot(16f, 16f, DotRed, 2.7f * s)
                drawDot(24.5f, 7.5f, DotBlue, 2.6f * s)
            }

            GeoTool.COMPLEX_NUMBER -> {
                drawDot(10.5f, 22f, DotBlue, 3.1f * s)
                drawGlyph("z", 17f, 15.5f, 14f, DotBlue, bold = true)
            }

            GeoTool.EXTREMUM -> {
                val p = Path().apply {
                    moveTo(4f * s, 27.5f * s)
                    cubicTo(8f * s, 4f * s, 13f * s, 4f * s, 16f * s, 16f * s)
                    cubicTo(19f * s, 28f * s, 24f * s, 28f * s, 28f * s, 5f * s)
                }
                drawPath(p, StrokeBlack, style = Stroke(1.5f * s, cap = StrokeCap.Round))
                drawDot(10.8f, 10f, DotRed, 2.4f * s)
                drawDot(21.2f, 22f, DotRed, 2.4f * s)
            }

            GeoTool.ROOTS -> {
                drawLineSeg(3f, 16.5f, 29f, 16.5f, StrokeBlack, 1.15f * s)
                val p = Path().apply {
                    moveTo(5.5f * s, 27f * s)
                    cubicTo(8f * s, 4f * s, 13.5f * s, 4f * s, 16f * s, 16.5f * s)
                    cubicTo(18.5f * s, 28f * s, 24f * s, 28f * s, 26.5f * s, 5.5f * s)
                }
                drawPath(p, StrokeBlack, style = Stroke(1.4f * s, cap = StrokeCap.Round))
                drawDot(7f, 16.5f, DotRed, 2.3f * s)
                drawDot(16f, 16.5f, DotRed, 2.3f * s)
                drawDot(25f, 16.5f, DotRed, 2.3f * s)
            }

            // =========================================================================
            // 3. LINE GROUP
            // =========================================================================
            GeoTool.LINE -> {
                drawLineSeg(4f, 26.5f, 28f, 5.5f, StrokeBlack, 1.55f * s)
                drawDot(10.5f, 20.8f, DotBlue, 2.7f * s)
                drawDot(21.5f, 11.2f, DotBlue, 2.7f * s)
            }

            GeoTool.SEGMENT -> {
                drawLineSeg(7.5f, 24f, 24.5f, 8f, StrokeBlack, 1.6f * s)
                drawDot(7.5f, 24f, DotBlue, 2.7f * s)
                drawDot(24.5f, 8f, DotBlue, 2.7f * s)
            }

            GeoTool.SEGMENT_FIXED_LENGTH -> {
                drawLineSeg(7.5f, 24f, 24.5f, 11.5f, DotRed, 1.6f * s)
                drawDot(7.5f, 24f, DotBlue, 2.6f * s)
                drawDot(24.5f, 11.5f, DotRed, 2.6f * s)
                drawGlyph("a", 12.5f, 13.5f, 10.5f, GreyLine, italic = true)
            }

            GeoTool.RAY -> {
                drawLineSeg(7.5f, 24.5f, 28f, 6.5f, StrokeBlack, 1.55f * s)
                drawDot(7.5f, 24.5f, DotBlue, 2.7f * s)
                drawDot(19f, 14.3f, DotBlue, 2.7f * s)
            }

            GeoTool.POLYLINE -> {
                drawLineSeg(7f, 25.5f, 25f, 23f, StrokeBlack, 1.35f * s)
                drawLineSeg(25f, 23f, 8.5f, 10f, DotRed, 1.35f * s)
                drawLineSeg(8.5f, 10f, 24.5f, 7f, StrokeBlack, 1.35f * s)
                drawDot(7f, 25.5f, DotBlue, smallDotR)
                drawDot(25f, 23f, DotRed, smallDotR)
                drawDot(8.5f, 10f, DotBlue, smallDotR)
                drawDot(24.5f, 7f, DotBlue, smallDotR)
            }

            GeoTool.VECTOR -> {
                drawLineSeg(7f, 24.5f, 23f, 10.5f, StrokeBlack, 1.55f * s)
                drawArrowHead(pt(23.5f, 10f), pt(7f, 24.5f), StrokeBlack, 6.2f * s)
                drawDot(7f, 24.5f, DotBlue, 2.6f * s)
                drawDot(24.5f, 9f, DotBlue, 2.3f * s)
            }

            GeoTool.VECTOR_FROM_POINT -> {
                // Lower black reference vector
                drawLineSeg(7f, 27f, 21f, 19.5f, StrokeBlack, 1.4f * s)
                drawArrowHead(pt(23f, 18.4f), pt(7f, 27f), StrokeBlack, 5.2f * s)
                drawDot(7f, 27f, DotBlue, 2.0f * s)
                // Upper red translated vector
                drawLineSeg(8.5f, 18f, 22.5f, 10.5f, DotRed, 1.5f * s)
                drawArrowHead(pt(24.5f, 9.4f), pt(8.5f, 18f), DotRed, 5.4f * s)
                drawDot(8.5f, 18f, DotBlue, 2.2f * s)
                drawDot(25f, 9f, DotRed, 2.1f * s)
            }

            // =========================================================================
            // 4. SPECIAL LINES GROUP
            // =========================================================================
            GeoTool.PERPENDICULAR_LINE -> {
                drawLineSeg(4f, 22.5f, 28f, 17f, StrokeBlack, 1.5f * s)
                drawLineSeg(13.5f, 4f, 19f, 28f, DotRed, 1.55f * s)
                drawDot(15f, 10.5f, DotBlue, 2.6f * s)
            }

            GeoTool.PARALLEL_LINE -> {
                drawLineSeg(4f, 25f, 28f, 18f, StrokeBlack, 1.5f * s)
                drawLineSeg(4f, 15.5f, 28f, 8.5f, DotRed, 1.55f * s)
                drawDot(12.5f, 13f, DotBlue, 2.6f * s)
            }

            GeoTool.PERPENDICULAR_BISECTOR -> {
                drawLineSeg(10f, 4.5f, 23f, 27.5f, DotRed, 1.55f * s)
                drawDot(8.5f, 22.5f, DotBlue, 2.6f * s)
                drawDot(24f, 11.5f, DotBlue, 2.6f * s)
            }

            GeoTool.ANGLE_BISECTOR -> {
                drawLineSeg(7f, 18f, 24.5f, 7f, StrokeBlack, 1.45f * s)
                drawLineSeg(7f, 18f, 25.5f, 24f, StrokeBlack, 1.45f * s)
                drawLineSeg(4.5f, 18.3f, 27.5f, 15.5f, DotRed, 1.5f * s)
                drawDot(7f, 18f, DotBlue, smallDotR)
                drawDot(21f, 9.2f, DotBlue, smallDotR)
                drawDot(22.5f, 23f, DotBlue, smallDotR)
            }

            GeoTool.TANGENTS -> {
                drawCircle(StrokeBlack, 6.8f * s, pt(20f, 17.5f), style = Stroke(1.45f * s))
                drawLineSeg(4.5f, 26f, 21f, 5.5f, DotRed, 1.4f * s)
                drawLineSeg(4.5f, 26f, 28f, 23.2f, DotRed, 1.4f * s)
                drawDot(6.5f, 25.5f, DotBlue, 2.4f * s)
            }

            GeoTool.POLAR_DIAMETER -> {
                drawCircle(StrokeBlack, 6.8f * s, pt(20f, 17.5f), style = Stroke(1.45f * s))
                drawLineSeg(9f, 5f, 23f, 27.5f, DotRed, 1.5f * s)
                drawDot(7f, 25.5f, DotBlue, 2.5f * s)
            }

            GeoTool.BEST_FIT_LINE -> {
                drawLineSeg(4.5f, 27f, 27.5f, 5.5f, DotRed, 1.55f * s)
                drawDot(8.5f, 24.5f, DotBlue, 2.0f * s)
                drawDot(10f, 16.5f, DotBlue, 2.0f * s)
                drawDot(17.5f, 18.5f, DotBlue, 2.0f * s)
                drawDot(18.5f, 9.5f, DotBlue, 2.0f * s)
                drawDot(25.5f, 10.5f, DotBlue, 2.0f * s)
            }

            GeoTool.LOCUS -> {
                val loop = Path().apply {
                    moveTo(26f * s, 6f * s)
                    cubicTo(4f * s, 14f * s, 4f * s, 26f * s, 14f * s, 25.5f * s)
                    cubicTo(20f * s, 25f * s, 18f * s, 12f * s, 6f * s, 7f * s)
                }
                drawPath(loop, DotRed, style = Stroke(1.45f * s, cap = StrokeCap.Round))
                drawLineSeg(14f, 15.5f, 25f, 23.5f, StrokeBlack, 1.2f * s)
                drawDot(14.5f, 25.2f, DotBlue, 2.2f * s)
                drawDot(24f, 22.8f, DotDark, 2.1f * s)
            }

            // =========================================================================
            // 5. POLYGON GROUP
            // =========================================================================
            GeoTool.POLYGON -> {
                val p = Path().apply {
                    moveTo(7.5f * s, 24.5f * s)
                    lineTo(10.5f * s, 6.5f * s)
                    lineTo(26f * s, 18.5f * s)
                    close()
                }
                drawPath(p, PolyFill)
                drawPath(p, PolyStroke, style = Stroke(1.55f * s, join = StrokeJoin.Round))
                drawDot(7.5f, 24.5f, DotBlue, 2.5f * s)
                drawDot(10.5f, 6.5f, DotBlue, 2.5f * s)
                drawDot(26f, 18.5f, DotBlue, 2.5f * s)
            }

            GeoTool.REGULAR_POLYGON -> {
                val pts = List(5) { i ->
                    val a = -PI / 2.0 + i * 2.0 * PI / 5.0
                    Offset((16.0 + 10.2 * cos(a)).toFloat(), (16.5 + 10.2 * sin(a)).toFloat())
                }
                val p = Path().apply {
                    pts.forEachIndexed { idx, v ->
                        if (idx == 0) moveTo(v.x * s, v.y * s) else lineTo(v.x * s, v.y * s)
                    }
                    close()
                }
                drawPath(p, PolyFill)
                drawPath(p, PolyStroke, style = Stroke(1.5f * s, join = StrokeJoin.Round))
                // Bottom two vertices blue, top three red (exact Classic 5!)
                drawDot(pts[0].x, pts[0].y, DotRed, smallDotR)
                drawDot(pts[1].x, pts[1].y, DotRed, smallDotR)
                drawDot(pts[2].x, pts[2].y, DotBlue, smallDotR)
                drawDot(pts[3].x, pts[3].y, DotBlue, smallDotR)
                drawDot(pts[4].x, pts[4].y, DotRed, smallDotR)
            }

            GeoTool.RIGID_POLYGON -> {
                val p = Path().apply {
                    moveTo(7.5f * s, 25f * s)
                    lineTo(10.5f * s, 6.5f * s)
                    lineTo(26f * s, 18.5f * s)
                    close()
                }
                drawPath(p, PolyFill)
                drawPath(p, PolyStroke, style = Stroke(1.5f * s, join = StrokeJoin.Round))
                drawDot(7.5f, 25f, DotBlue, 2.4f * s)
                drawDot(10.5f, 6.5f, DotBlue, 2.4f * s)
                drawDot(26f, 18.5f, DotBlue, 2.4f * s)
                // Small black rotation arrow indicators on top-right edge (exact Classic 5 cue)
                drawArrowHead(pt(21.5f, 13.5f), pt(15f, 8.5f), StrokeBlack, 4.6f * s)
                drawArrowHead(pt(16f, 8.5f), pt(22f, 13.5f), StrokeBlack, 4.6f * s)
            }

            GeoTool.VECTOR_POLYGON -> {
                val p = Path().apply {
                    moveTo(7.5f * s, 25f * s)
                    lineTo(10.5f * s, 6.5f * s)
                    lineTo(26f * s, 18.5f * s)
                    close()
                }
                drawPath(p, PolyFill)
                drawPath(p, PolyStroke, style = Stroke(1.5f * s, join = StrokeJoin.Round))
                drawDot(7.5f, 25f, DotBlue, 2.4f * s)
                drawDot(10.5f, 6.5f, DotBlue, 2.4f * s)
                drawDot(26f, 18.5f, DotBlue, 2.4f * s)
                // Two small vector arrows along left & bottom edges (exact Classic 5 cue)
                drawArrowHead(pt(9.3f, 13.5f), pt(7.8f, 22f), StrokeBlack, 4.8f * s)
                drawArrowHead(pt(19.5f, 20.8f), pt(10f, 24f), StrokeBlack, 4.8f * s)
            }

            // =========================================================================
            // 6. CIRCLE & ARC GROUP
            // =========================================================================
            GeoTool.CIRCLE_CENTER_POINT -> {
                drawCircle(StrokeBlack, 10.5f * s, pt(16f, 16f), style = Stroke(1.55f * s))
                drawDot(16f, 16f, DotBlue, 2.5f * s)
                drawDot(23.5f, 8.8f, DotBlue, 2.5f * s)
            }

            GeoTool.CIRCLE_CENTER_RADIUS -> {
                drawCircle(StrokeBlack, 10.5f * s, pt(16f, 16f), style = Stroke(1.55f * s))
                drawLineSeg(16f, 16f, 23.8f, 8.8f, GreyLine, 1.35f * s)
                drawDot(16f, 16f, DotBlue, 2.5f * s)
            }

            GeoTool.COMPASS -> {
                drawCircle(DotRed, 8.2f * s, pt(16.5f, 14f), style = Stroke(1.5f * s))
                drawDot(16.5f, 14f, DotBlue, smallDotR)
                drawLineSeg(15.5f, 26f, 26f, 26f, StrokeBlack, 1.45f * s)
                drawDot(15.5f, 26f, DotBlue, smallDotR)
                drawDot(26f, 26f, DotBlue, smallDotR)
            }

            GeoTool.CIRCLE_THREE_POINTS -> {
                drawCircle(StrokeBlack, 10.5f * s, pt(16f, 16f), style = Stroke(1.55f * s))
                drawDot(16f, 5.5f, DotBlue, 2.4f * s)
                drawDot(6.5f, 20.5f, DotBlue, 2.4f * s)
                drawDot(25.5f, 20.5f, DotBlue, 2.4f * s)
            }

            GeoTool.SEMICIRCLE -> {
                drawArc(
                    color = StrokeBlack,
                    startAngle = 195f,
                    sweepAngle = 175f,
                    useCenter = false,
                    topLeft = pt(6f, 7f),
                    size = Size(20f * s, 20f * s),
                    style = Stroke(1.6f * s, cap = StrokeCap.Round)
                )
                drawDot(6.5f, 19.5f, DotBlue, 2.5f * s)
                drawDot(25.8f, 15.2f, DotBlue, 2.5f * s)
            }

            GeoTool.CIRCULAR_ARC -> {
                drawArc(
                    color = StrokeBlack,
                    startAngle = -85f,
                    sweepAngle = 105f,
                    useCenter = false,
                    topLeft = pt(3.5f, 7f),
                    size = Size(23f * s, 23f * s),
                    style = Stroke(1.6f * s, cap = StrokeCap.Round)
                )
                drawDot(12.5f, 21f, DotBlue, 2.4f * s)
                drawDot(16.5f, 7.2f, DotBlue, 2.4f * s)
                drawDot(26f, 22f, DotBlue, 2.4f * s)
            }

            GeoTool.CIRCUMCIRCULAR_ARC -> {
                drawArc(
                    color = StrokeBlack,
                    startAngle = 170f,
                    sweepAngle = 195f,
                    useCenter = false,
                    topLeft = pt(5.5f, 7.5f),
                    size = Size(21f * s, 21f * s),
                    style = Stroke(1.6f * s, cap = StrokeCap.Round)
                )
                drawDot(6.5f, 20.5f, DotBlue, 2.4f * s)
                drawDot(16f, 7.5f, DotBlue, 2.4f * s)
                drawDot(26f, 19.5f, DotBlue, 2.4f * s)
            }

            GeoTool.CIRCULAR_SECTOR -> {
                drawArc(
                    color = SectorFill,
                    startAngle = -80f,
                    sweepAngle = 92f,
                    useCenter = true,
                    topLeft = pt(3.5f, 6.5f),
                    size = Size(23f * s, 23f * s)
                )
                drawArc(
                    color = StrokeBlack,
                    startAngle = -80f,
                    sweepAngle = 92f,
                    useCenter = true,
                    topLeft = pt(3.5f, 6.5f),
                    size = Size(23f * s, 23f * s),
                    style = Stroke(1.5f * s, join = StrokeJoin.Round)
                )
                drawDot(15f, 18f, DotBlue, 2.3f * s)
                drawDot(17f, 6.7f, DotBlue, 2.3f * s)
                drawDot(26.2f, 20.5f, DotBlue, 2.3f * s)
            }

            GeoTool.CIRCUMCIRCULAR_SECTOR -> {
                drawArc(
                    color = SectorFill,
                    startAngle = 175f,
                    sweepAngle = 195f,
                    useCenter = true,
                    topLeft = pt(5.5f, 7.5f),
                    size = Size(21f * s, 21f * s)
                )
                drawArc(
                    color = StrokeBlack,
                    startAngle = 175f,
                    sweepAngle = 195f,
                    useCenter = true,
                    topLeft = pt(5.5f, 7.5f),
                    size = Size(21f * s, 21f * s),
                    style = Stroke(1.5f * s, join = StrokeJoin.Round)
                )
                drawDot(6.5f, 19.5f, DotBlue, 2.3f * s)
                drawDot(16f, 7.5f, DotBlue, 2.3f * s)
                drawDot(26f, 19.5f, DotBlue, 2.3f * s)
            }

            // =========================================================================
            // 7. CONIC GROUP
            // =========================================================================
            GeoTool.ELLIPSE -> {
                // Tilted ellipse matching Classic 5 screenshot
                val oval = Path().apply {
                    val cx = 16f; val cy = 16f; val rx = 11.5f; val ry = 8.2f; val rot = -0.55f
                    for (i in 0..36) {
                        val t = (i / 36.0) * 2.0 * PI
                        val lx = rx * cos(t).toFloat()
                        val ly = ry * sin(t).toFloat()
                        val x = cx + lx * cos(rot) - ly * sin(rot)
                        val y = cy + lx * sin(rot) + ly * cos(rot)
                        if (i == 0) moveTo(x * s, y * s) else lineTo(x * s, y * s)
                    }
                    close()
                }
                drawPath(oval, StrokeBlack, style = Stroke(1.5f * s))
                drawDot(11.5f, 19f, DotBlue, smallDotR)
                drawDot(20.5f, 13f, DotBlue, smallDotR)
                drawDot(8.5f, 11.5f, DotBlue, smallDotR)
            }

            GeoTool.HYPERBOLA -> {
                val b1 = Path().apply {
                    moveTo(11f * s, 4.5f * s)
                    quadraticTo(14.5f * s, 14.5f * s, 4.5f * s, 16.5f * s)
                }
                val b2 = Path().apply {
                    moveTo(27.5f * s, 15.5f * s)
                    quadraticTo(17.5f * s, 17.5f * s, 21f * s, 27.5f * s)
                }
                drawPath(b1, DotRed, style = Stroke(1.5f * s, cap = StrokeCap.Round))
                drawPath(b2, DotRed, style = Stroke(1.5f * s, cap = StrokeCap.Round))
                drawDot(18.5f, 10.5f, DotBlue, smallDotR)
                drawDot(10.5f, 21f, DotBlue, smallDotR)
                drawDot(23.5f, 23f, DotBlue, smallDotR)
            }

            GeoTool.PARABOLA -> {
                drawLineSeg(5f, 16f, 27f, 27.5f, StrokeBlack, 1.45f * s)
                val parab = Path().apply {
                    moveTo(11f * s, 4.5f * s)
                    quadraticTo(13.5f * s, 21f * s, 28f * s, 20.5f * s)
                }
                drawPath(parab, DotRed, style = Stroke(1.5f * s, cap = StrokeCap.Round))
                drawDot(19.5f, 13f, DotBlue, 2.4f * s)
            }

            GeoTool.CONIC_FIVE_POINTS -> {
                drawOval(StrokeBlack, topLeft = pt(5f, 7f), size = Size(22f * s, 18f * s), style = Stroke(1.5f * s))
                drawDot(12f, 7.5f, DotBlue, smallDotR)
                drawDot(24.5f, 10.5f, DotBlue, smallDotR)
                drawDot(25.5f, 20.5f, DotBlue, smallDotR)
                drawDot(14.5f, 25f, DotBlue, smallDotR)
                drawDot(5.5f, 16.5f, DotBlue, smallDotR)
            }

            // =========================================================================
            // 8. MEASURE & ANALYZE GROUP
            // =========================================================================
            GeoTool.ANGLE -> {
                drawArc(AngleRedFill, -52f, 76f, true, pt(-2f, 7f), Size(20f * s, 20f * s))
                drawArc(AngleRedStroke, -52f, 76f, false, pt(-2f, 7f), Size(20f * s, 20f * s), style = Stroke(1.35f * s))
                drawLineSeg(8f, 17f, 22f, 6.5f, StrokeBlack, 1.45f * s)
                drawLineSeg(8f, 17f, 25f, 24f, StrokeBlack, 1.45f * s)
                drawDot(8f, 17f, DotBlue, smallDotR)
                drawDot(22f, 6.5f, DotBlue, smallDotR)
                drawDot(25f, 24f, DotBlue, smallDotR)
                drawGlyph("α", 19.5f, 18.5f, 10.5f, AngleRedStroke, italic = true)
            }

            GeoTool.ANGLE_GIVEN_SIZE -> {
                drawArc(AngleRedFill, -52f, 76f, true, pt(-2f, 7f), Size(20f * s, 20f * s))
                drawArc(AngleRedStroke, -52f, 76f, false, pt(-2f, 7f), Size(20f * s, 20f * s), style = Stroke(1.35f * s))
                drawLineSeg(8f, 17f, 22f, 6.5f, StrokeBlack, 1.45f * s)
                drawLineSeg(8f, 17f, 25f, 24f, StrokeBlack, 1.45f * s)
                drawDot(8f, 17f, DotBlue, smallDotR)
                drawDot(22f, 6.5f, DotRed, smallDotR)
                drawDot(25f, 24f, DotBlue, smallDotR)
                drawGlyph("α", 19.5f, 18.5f, 10.5f, AngleRedStroke, italic = true)
            }

            GeoTool.DISTANCE_LENGTH -> {
                drawLineSeg(6.5f, 26f, 25.5f, 7f, StrokeBlack, 1.55f * s)
                drawArrowHead(pt(5.5f, 27f), pt(16f, 16.5f), StrokeBlack, 5.2f * s)
                drawArrowHead(pt(26.5f, 6f), pt(16f, 16.5f), StrokeBlack, 5.2f * s)
                drawGlyph("cm", 3.5f, 12f, 9.2f, StrokeBlack, bold = true)
            }

            GeoTool.AREA -> {
                val region = Path().apply {
                    moveTo(11f * s, 26f * s)
                    lineTo(11f * s, 19.5f * s)
                    quadraticTo(19f * s, 19.5f * s, 26.5f * s, 11.5f * s)
                    lineTo(26.5f * s, 26f * s)
                    close()
                }
                drawPath(region, Color(0x669E9E9E))
                drawPath(region, StrokeBlack, style = Stroke(1.35f * s, join = StrokeJoin.Round))
                drawGlyph("cm²", 3f, 12.5f, 9.2f, StrokeBlack, bold = true)
            }

            GeoTool.SLOPE -> {
                val tri = Path().apply {
                    moveTo(11f * s, 22f * s)
                    lineTo(23f * s, 22f * s)
                    lineTo(23f * s, 10.5f * s)
                    close()
                }
                drawPath(tri, Color(0x55E57373))
                drawPath(tri, AngleRedStroke, style = Stroke(1.3f * s))
                drawLineSeg(4f, 28f, 28f, 5.5f, StrokeBlack, 1.55f * s)
            }

            GeoTool.CREATE_LIST -> {
                drawGlyph("{1,2}", 16f, 20.5f, 12.2f, ListGreen, bold = true, alignCenter = true)
            }

            GeoTool.RELATION -> {
                drawGlyph("?", 16f, 14f, 12.5f, DotRed, bold = true, alignCenter = true)
                drawGlyph("a = b", 16f, 26f, 10.5f, StrokeBlack, bold = true, alignCenter = true)
            }

            GeoTool.FUNCTION_INSPECTOR -> {
                // Mini table icon at top-left
                drawRect(Color.White, pt(4.5f, 5f), Size(11f * s, 10f * s))
                drawRect(Color(0xFF3F51B5), pt(4.5f, 5f), Size(11f * s, 2.8f * s))
                drawRect(GreyLine, pt(4.5f, 5f), Size(11f * s, 10f * s), style = Stroke(0.9f * s))
                drawLineSeg(4.5f, 10f, 15.5f, 10f, LightGrey, 0.8f * s)
                drawLineSeg(10f, 7.8f, 10f, 15f, LightGrey, 0.8f * s)
                // Red parabola curve across bottom & right
                val p = Path().apply {
                    moveTo(5f * s, 22f * s)
                    quadraticTo(14.5f * s, 32f * s, 26.5f * s, 6f * s)
                }
                drawPath(p, DotRed, style = Stroke(1.55f * s, cap = StrokeCap.Round))
                drawLineSeg(17f, 24.5f, 26f, 8.5f, StrokeBlack, 1.1f * s)
            }

            // =========================================================================
            // 9. TRANSFORM GROUP
            // =========================================================================
            GeoTool.REFLECT_ABOUT_LINE -> {
                drawLineSeg(6f, 4.5f, 26f, 27.5f, StrokeBlack, 1.55f * s)
                drawDot(9f, 21f, DotBlue, 2.7f * s)
                drawDot(23f, 11f, DotRed, 2.7f * s)
            }

            GeoTool.REFLECT_ABOUT_POINT -> {
                drawDot(8f, 24f, DotBlue, 2.6f * s)
                drawDot(16f, 16f, DotBlue, 2.4f * s)
                drawDot(24f, 8f, DotRed, 2.6f * s)
            }

            GeoTool.REFLECT_ABOUT_CIRCLE -> {
                drawArc(
                    color = StrokeBlack,
                    startAngle = 95f,
                    sweepAngle = 100f,
                    useCenter = false,
                    topLeft = pt(9f, -6f),
                    size = Size(30f * s, 30f * s),
                    style = Stroke(1.55f * s)
                )
                drawDot(9.5f, 22.5f, DotBlue, 2.6f * s)
                drawDot(21.5f, 11.5f, DotRed, 2.6f * s)
            }

            GeoTool.ROTATE_AROUND_POINT -> {
                val wedge = Path().apply {
                    moveTo(9f * s, 24f * s)
                    lineTo(13.5f * s, 8.5f * s)
                    lineTo(24.5f * s, 19.5f * s)
                    close()
                }
                drawPath(wedge, WedgeGrey)
                drawPath(wedge, GreyLine, style = Stroke(0.95f * s))
                drawDot(9f, 24f, DotBlue, smallDotR)
                drawDot(24.5f, 19.5f, DotBlue, smallDotR)
                drawDot(13.5f, 8.5f, DotRed, 2.5f * s)
            }

            GeoTool.TRANSLATE_BY_VECTOR -> {
                drawLineSeg(6.5f, 26.5f, 19f, 19f, StrokeBlack, 1.5f * s)
                drawArrowHead(pt(21f, 17.8f), pt(6.5f, 26.5f), StrokeBlack, 5.2f * s)
                drawLineSeg(8.5f, 16.5f, 21f, 9f, GreyLine, 1.2f * s)
                drawArrowHead(pt(22.5f, 8.1f), pt(8.5f, 16.5f), GreyLine, 4.5f * s)
                drawDot(8.5f, 16.5f, DotBlue, 2.4f * s)
                drawDot(24f, 7.5f, DotRed, 2.5f * s)
            }

            GeoTool.DILATE_FROM_POINT -> {
                drawLineSeg(7f, 25f, 25f, 7f, LightGrey, 1.25f * s, dashed = true)
                drawDot(7f, 25f, DotBlue, smallDotR)
                drawDot(14.5f, 17.5f, DotBlue, 2.4f * s)
                drawDot(24.5f, 7.5f, DotRed, 2.6f * s)
                drawGlyph("k", 11.5f, 12.5f, 9.5f, GreyLine, italic = true)
            }

            // =========================================================================
            // 10. INTERACTIVE CONTROLS & MEDIA GROUP
            // =========================================================================
            GeoTool.SLIDER -> {
                drawGlyph("a = 2", 16f, 13.5f, 10.2f, StrokeBlack, serif = false, alignCenter = true)
                drawLineSeg(4.5f, 22f, 27.5f, 22f, StrokeBlack, 1.75f * s)
                drawDot(15f, 22f, DotDark, 2.6f * s)
            }

            GeoTool.TEXT -> {
                drawGlyph("ABC", 16f, 21f, 12f, StrokeBlack, bold = true, alignCenter = true)
            }

            GeoTool.IMAGE -> {
                // Classic 5 solid black photo card with white mountains & sun
                drawRoundRect(
                    color = StrokeBlack,
                    topLeft = pt(4.5f, 6.5f),
                    size = Size(23f * s, 19f * s),
                    cornerRadius = CornerRadius(2.2f * s, 2.2f * s)
                )
                val mtn = Path().apply {
                    moveTo(6.5f * s, 23.5f * s)
                    lineTo(13f * s, 13.5f * s)
                    lineTo(18f * s, 20f * s)
                    lineTo(21.5f * s, 15.5f * s)
                    lineTo(25.5f * s, 23.5f * s)
                    close()
                }
                drawPath(mtn, Color.White)
                drawCircle(Color.White, 2.3f * s, pt(21.5f, 11f))
            }

            GeoTool.BUTTON -> {
                drawRoundRect(
                    color = Color.White,
                    topLeft = pt(3.5f, 7.5f),
                    size = Size(25f * s, 17f * s),
                    cornerRadius = CornerRadius(2.5f * s, 2.5f * s)
                )
                drawRoundRect(
                    color = StrokeBlack,
                    topLeft = pt(3.5f, 7.5f),
                    size = Size(25f * s, 17f * s),
                    cornerRadius = CornerRadius(2.5f * s, 2.5f * s),
                    style = Stroke(1.35f * s)
                )
                drawGlyph("OK", 16f, 20f, 10.5f, StrokeBlack, bold = true, alignCenter = true)
            }

            GeoTool.CHECK_BOX -> {
                // Small checkbox left + filled blue dot top-right + hollow circle bottom-right
                drawRect(Color.White, pt(4f, 10.5f), Size(11.5f * s, 11.5f * s))
                drawRect(GreyLine, pt(4f, 10.5f), Size(11.5f * s, 11.5f * s), style = Stroke(1.2f * s))
                drawLineSeg(6.3f, 16.5f, 9f, 19.5f, StrokeBlack, 1.7f * s)
                drawLineSeg(9f, 19.5f, 13.5f, 12.8f, StrokeBlack, 1.7f * s)
                drawCircle(Color(0xFF536DFE), 3.7f * s, pt(23.5f, 10.5f))
                drawCircle(Color.White, 3.5f * s, pt(23.5f, 21.5f))
                drawCircle(LightGrey, 3.5f * s, pt(23.5f, 21.5f), style = Stroke(1.2f * s))
            }

            GeoTool.INPUT_BOX -> {
                drawGlyph("a=", 3.5f, 20f, 10.2f, StrokeBlack, bold = false)
                drawRect(Color.White, pt(16.5f, 9f), Size(11.5f * s, 14f * s))
                drawRect(GreyLine, pt(16.5f, 9f), Size(11.5f * s, 14f * s), style = Stroke(1.15f * s))
                drawGlyph("1", 22.2f, 20f, 10.5f, StrokeBlack, bold = true, alignCenter = true)
            }

            // =========================================================================
            // 11. VIEW & CANVAS UTILITIES GROUP
            // =========================================================================
            GeoTool.MOVE_GRAPHICS_VIEW -> {
                drawLineSeg(16f, 5.5f, 16f, 26.5f, StrokeBlack, 1.7f * s)
                drawLineSeg(5.5f, 16f, 26.5f, 16f, StrokeBlack, 1.7f * s)
                drawArrowHead(pt(16f, 3.5f), pt(16f, 12f), StrokeBlack, 5.4f * s)
                drawArrowHead(pt(16f, 28.5f), pt(16f, 20f), StrokeBlack, 5.4f * s)
                drawArrowHead(pt(3.5f, 16f), pt(12f, 16f), StrokeBlack, 5.4f * s)
                drawArrowHead(pt(28.5f, 16f), pt(20f, 16f), StrokeBlack, 5.4f * s)
            }

            GeoTool.ZOOM_IN -> {
                drawCircle(Color.White, 7.8f * s, pt(13.5f, 13.5f))
                drawCircle(StrokeBlack, 7.8f * s, pt(13.5f, 13.5f), style = Stroke(1.8f * s))
                drawLineSeg(19.2f, 19.2f, 27f, 27f, StrokeBlack, 2.8f * s)
                drawLineSeg(9.8f, 13.5f, 17.2f, 13.5f, StrokeBlack, 1.6f * s)
                drawLineSeg(13.5f, 9.8f, 13.5f, 17.2f, StrokeBlack, 1.6f * s)
            }

            GeoTool.ZOOM_OUT -> {
                drawCircle(Color.White, 7.8f * s, pt(13.5f, 13.5f))
                drawCircle(StrokeBlack, 7.8f * s, pt(13.5f, 13.5f), style = Stroke(1.8f * s))
                drawLineSeg(19.2f, 19.2f, 27f, 27f, StrokeBlack, 2.8f * s)
                drawLineSeg(9.8f, 13.5f, 17.2f, 13.5f, StrokeBlack, 1.6f * s)
            }

            GeoTool.SHOW_HIDE_OBJECT -> {
                drawCircle(Color(0xFF536DFE), 4.6f * s, pt(11.5f, 11.5f))
                drawCircle(Color.White, 4.4f * s, pt(21f, 21f))
                drawCircle(LightGrey, 4.4f * s, pt(21f, 21f), style = Stroke(1.3f * s))
            }

            GeoTool.SHOW_HIDE_LABEL -> {
                drawGlyph("A", 4.5f, 23f, 15.5f, StrokeBlack, bold = false)
                drawGlyph("A", 16.5f, 23f, 15.5f, LightGrey, bold = false)
            }

            GeoTool.COPY_VISUAL_STYLE -> {
                // Classic 5 upright angled paintbrush with dark handle & bright blue bristles
                drawLineSeg(20f, 5.5f, 17.5f, 16f, StrokeBlack, 3.2f * s)
                drawRect(GreyLine, pt(13.5f, 15.5f), Size(7f * s, 2.6f * s))
                val bristles = Path().apply {
                    moveTo(13.5f * s, 18f * s)
                    lineTo(20.5f * s, 18f * s)
                    lineTo(22.5f * s, 26.5f * s)
                    lineTo(10.5f * s, 26.5f * s)
                    close()
                }
                drawPath(bristles, Color(0xFF2962FF))
                drawPath(bristles, StrokeBlack, style = Stroke(1.0f * s, join = StrokeJoin.Round))
            }

            GeoTool.DELETE -> {
                // Classic 5 diagonal black-and-white eraser + baseline
                val darkHalf = Path().apply {
                    moveTo(6.5f * s, 21f * s)
                    lineTo(18f * s, 8.5f * s)
                    lineTo(26f * s, 15.5f * s)
                    lineTo(14.5f * s, 27f * s)
                    lineTo(9.5f * s, 27f * s)
                    close()
                }
                drawPath(darkHalf, StrokeBlack)
                val whiteTip = Path().apply {
                    moveTo(12f * s, 15f * s)
                    lineTo(18f * s, 8.5f * s)
                    lineTo(26f * s, 15.5f * s)
                    lineTo(20f * s, 22f * s)
                    close()
                }
                drawPath(whiteTip, Color.White)
                drawPath(darkHalf, StrokeBlack, style = Stroke(1.3f * s, join = StrokeJoin.Round))
                drawLineSeg(14.5f, 27f, 27.5f, 27f, StrokeBlack, 1.6f * s)
            }

            GeoTool.CREATE_NEW_TOOL -> {
                drawLineSeg(7f, 24f, 21f, 10f, GreyLine, 2.8f * s)
                drawCircle(DotBlue, 5.2f * s, pt(22f, 10f), style = Stroke(2.0f * s))
                drawDot(10f, 10f, DotRed, smallDotR)
            }
        }
    }
}
