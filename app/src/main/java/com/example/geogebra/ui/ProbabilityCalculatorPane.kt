package com.example.geogebra.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.geogebra.engine.DistributionType
import com.example.geogebra.engine.ProbabilityMath
import com.example.geogebra.engine.TailMode
import com.example.geogebra.ui.keyboard.LocalWorkstationModeActive
import com.example.geogebra.ui.workstation.ClassicAdaptiveDropdown
import com.example.ui.theme.*
import java.util.Locale
import kotlin.math.*

/**
 * Classic 5 Probability Calculator pane:
 * Interactive PDF/PMF chart with shaded tail regions, draggable vertical bound handles,
 * parameter controls, Left/Interval/Right tail selectors, and inverse quantile readout.
 */
@Composable
fun ProbabilityCalculatorPane(
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var distType by remember { mutableStateOf(DistributionType.NORMAL) }
    var distDropdownOpen by remember { mutableStateOf(false) }

    val initParams = remember(distType) { ProbabilityMath.defaultParams(distType) }
    var p1Text by remember(distType) { mutableStateOf(fmtParam(initParams.first)) }
    var p2Text by remember(distType) { mutableStateOf(fmtParam(initParams.second)) }

    val p1 = p1Text.toDoubleOrNull()?.let { v ->
        when (distType) {
            DistributionType.NORMAL -> v
            DistributionType.BINOMIAL -> v.coerceIn(1.0, 200.0)
            else -> v.coerceAtLeast(0.1)
        }
    } ?: initParams.first

    val p2 = p2Text.toDoubleOrNull()?.let { v ->
        when (distType) {
            DistributionType.BINOMIAL -> v.coerceIn(0.01, 0.99)
            else -> v.coerceAtLeast(0.05)
        }
    } ?: initParams.second

    var tailMode by remember { mutableStateOf(TailMode.INTERVAL) }
    val defBounds = remember(distType) { ProbabilityMath.defaultBounds(distType, initParams.first, initParams.second) }
    var boundA by remember(distType) { mutableStateOf(defBounds.first) }
    var boundB by remember(distType) { mutableStateOf(defBounds.second) }
    var boundAText by remember(distType) { mutableStateOf(fmt4(defBounds.first)) }
    var boundBText by remember(distType) { mutableStateOf(fmt4(defBounds.second)) }

    val prob = remember(distType, tailMode, boundA, boundB, p1, p2) {
        ProbabilityMath.intervalProbability(distType, tailMode, boundA, boundB, p1, p2)
    }
    var probInputText by remember(prob) { mutableStateOf(fmt4(prob)) }
    val (mean, sd) = remember(distType, p1, p2) { ProbabilityMath.meanAndSd(distType, p1, p2) }
    val (xMin, xMax) = remember(distType, p1, p2) { ProbabilityMath.plotRange(distType, p1, p2) }

    var draggingHandle by remember { mutableStateOf(0) } // 1 = A, 2 = B

    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(Color.White)
            .border(1.dp, Color(0xFFBDBDBD))
            .testTag("probability_calculator_pane")
    ) {
        // Classic 5 Pane Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .background(Brush.verticalGradient(listOf(Color(0xFFF3F3F3), Color(0xFFDEDEDE))))
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Probability Calculator",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF222222),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .size(24.dp)
                    .testTag("close_probability_pane")
            ) {
                Icon(Icons.Default.Close, contentDescription = "Close Probability Calculator", tint = Color(0xFF444444), modifier = Modifier.size(14.dp))
            }
        }
        HorizontalDivider(color = Color(0xFFBDBDBD))

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Distribution selector + Parameters
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val inWorkstation = LocalWorkstationModeActive.current
                var distAnchorLeftPx by remember { mutableFloatStateOf(0f) }
                var distAnchorBottomPx by remember { mutableFloatStateOf(0f) }
                Box(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(30.dp)
                            .onGloballyPositioned { coords ->
                                val b = coords.boundsInRoot()
                                distAnchorLeftPx = b.left
                                distAnchorBottomPx = b.bottom
                            }
                            .background(Color(0xFFF8F8F8), RoundedCornerShape(3.dp))
                            .border(1.dp, Color(0xFFB0B0B0), RoundedCornerShape(3.dp))
                            .clickable { distDropdownOpen = true }
                            .padding(horizontal = 6.dp)
                            .testTag("prob_dist_dropdown"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            distType.displayName,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFF1A1A1A),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(Icons.Default.ArrowDropDown, contentDescription = "Select Distribution", modifier = Modifier.size(16.dp), tint = Color(0xFF333333))
                    }
                    ClassicAdaptiveDropdown(
                        popupId = "prob_dist",
                        expanded = distDropdownOpen,
                        onDismissRequest = { distDropdownOpen = false },
                        anchorLeftInRootPx = distAnchorLeftPx,
                        anchorBottomInRootPx = distAnchorBottomPx,
                        desktopWidth = 188.dp
                    ) {
                        DistributionType.entries.forEach { dt ->
                            if (inWorkstation) {
                                val selected = distType == dt
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(if (selected) ClassicActiveFill else Color.Transparent)
                                        .clickable {
                                            distType = dt
                                            distDropdownOpen = false
                                        }
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = dt.displayName,
                                        fontFamily = InterFontFamily,
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (selected) ClassicActiveBorder else ClassicTextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            } else {
                                DropdownMenuItem(
                                    text = { Text(dt.displayName, fontSize = 13.sp) },
                                    onClick = {
                                        distType = dt
                                        distDropdownOpen = false
                                    }
                                )
                            }
                        }
                    }
                }
                CompactNumericChip(
                    label = distType.param1Label,
                    value = p1Text,
                    onValueChange = { p1Text = it },
                    tag = "prob_param1"
                )
                if (distType.param2Label != null) {
                    CompactNumericChip(
                        label = distType.param2Label!!,
                        value = p2Text,
                        onValueChange = { p2Text = it },
                        tag = "prob_param2"
                    )
                }
            }

            // Summary stats bar (Mean & SD)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFFF4F6F9), RoundedCornerShape(3.dp))
                    .border(1.dp, Color(0xFFD6DEE8), RoundedCornerShape(3.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "μ = ${if (mean.isFinite()) fmt4(mean) else "—"}",
                    fontSize = 11.sp,
                    color = Color(0xFF334155),
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
                Text(
                    "σ = ${if (sd.isFinite()) fmt4(sd) else "—"}",
                    fontSize = 11.sp,
                    color = Color(0xFF334155),
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
            }

            // Interactive PDF/PMF Canvas with shaded region and draggable handles
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(175.dp)
                    .background(Color.White, RoundedCornerShape(3.dp))
                    .border(1.dp, Color(0xFFBDBDBD), RoundedCornerShape(3.dp))
                    .testTag("prob_distribution_canvas")
                    .pointerInput(distType, tailMode, xMin, xMax, p1, p2) {
                        val padL = 22f; val padR = 14f
                        fun xToPx(x: Double): Float {
                            val t = ((x - xMin) / (xMax - xMin).coerceAtLeast(1e-6)).toFloat()
                            return padL + t * (size.width - padL - padR)
                        }
                        fun pxToX(px: Float): Double {
                            val t = ((px - padL) / (size.width - padL - padR).coerceAtLeast(1f)).coerceIn(0f, 1f)
                            val raw = xMin + t * (xMax - xMin)
                            return if (distType.isDiscrete) raw.roundToInt().toDouble() else (raw * 100.0).roundToInt() / 100.0
                        }
                        detectDragGestures(
                            onDragStart = { pos ->
                                draggingHandle = when (tailMode) {
                                    TailMode.LEFT -> 2
                                    TailMode.RIGHT -> 1
                                    TailMode.INTERVAL -> {
                                        val dA = abs(pos.x - xToPx(boundA))
                                        val dB = abs(pos.x - xToPx(boundB))
                                        if (dA <= dB) 1 else 2
                                    }
                                }
                                val nx = pxToX(pos.x)
                                if (draggingHandle == 1) {
                                    boundA = nx; boundAText = fmt4(nx)
                                } else if (draggingHandle == 2) {
                                    boundB = nx; boundBText = fmt4(nx)
                                }
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                val nx = pxToX(change.position.x)
                                if (draggingHandle == 1) {
                                    boundA = nx; boundAText = fmt4(nx)
                                } else if (draggingHandle == 2) {
                                    boundB = nx; boundBText = fmt4(nx)
                                }
                            },
                            onDragEnd = { draggingHandle = 0 }
                        )
                    }
            ) {
                val padL = 22f; val padR = 14f; val padT = 16f; val padB = 26f
                val plotW = (size.width - padL - padR).coerceAtLeast(10f)
                val plotH = (size.height - padT - padB).coerceAtLeast(10f)
                val baseY = padT + plotH

                fun xToPx(x: Double): Float = padL + (((x - xMin) / (xMax - xMin).coerceAtLeast(1e-6)).toFloat() * plotW)

                // Find peak density for vertical scaling
                val yPeak = if (distType.isDiscrete) {
                    val kMax = xMax.roundToInt().coerceAtLeast(1)
                    (0..kMax).maxOf { k -> ProbabilityMath.pdfOrPmf(distType, k.toDouble(), p1, p2) }.coerceAtLeast(0.05)
                } else {
                    (0..120).maxOf { i ->
                        val xv = xMin + (xMax - xMin) * (i / 120.0)
                        ProbabilityMath.pdfOrPmf(distType, xv, p1, p2).takeIf { it.isFinite() } ?: 0.0
                    }.coerceAtLeast(0.05)
                }
                fun yToPx(y: Double): Float = baseY - ((y / (yPeak * 1.12)).toFloat().coerceIn(0f, 1f) * plotH)

                val shadeLo = when (tailMode) {
                    TailMode.LEFT -> xMin
                    TailMode.RIGHT -> boundA
                    TailMode.INTERVAL -> min(boundA, boundB)
                }
                val shadeHi = when (tailMode) {
                    TailMode.LEFT -> boundB
                    TailMode.RIGHT -> xMax
                    TailMode.INTERVAL -> max(boundA, boundB)
                }

                // Draw axis line & grid ticks
                drawLine(Color(0xFF444444), Offset(padL, baseY), Offset(padL + plotW, baseY), strokeWidth = 1.4f)
                val tickPaint = Paint().apply {
                    isAntiAlias = true
                    color = 0xFF444444.toInt()
                    textSize = 9.sp.toPx()
                    typeface = Typeface.SANS_SERIF
                    textAlign = Paint.Align.CENTER
                }
                val tickCount = 5
                for (i in 0..tickCount) {
                    val xv = xMin + (xMax - xMin) * (i.toDouble() / tickCount)
                    val px = xToPx(xv)
                    drawLine(Color(0xFFE6E6E6), Offset(px, padT), Offset(px, baseY), strokeWidth = 1f)
                    drawLine(Color(0xFF444444), Offset(px, baseY), Offset(px, baseY + 4f), strokeWidth = 1.2f)
                    drawIntoCanvas { c ->
                        c.nativeCanvas.drawText(fmtTick(xv), px, baseY + 15f, tickPaint)
                    }
                }

                val accent = Color(0xFF1565C0)
                if (distType.isDiscrete) {
                    val kMax = xMax.roundToInt().coerceAtLeast(1)
                    val barW = (plotW / (kMax + 1).toFloat() * 0.72f).coerceIn(3f, 22f)
                    for (k in 0..kMax) {
                        val pmf = ProbabilityMath.pdfOrPmf(distType, k.toDouble(), p1, p2)
                        val cx = xToPx(k.toDouble())
                        val topY = yToPx(pmf)
                        val inTail = k >= ceil(shadeLo).toInt() && k <= floor(shadeHi).toInt()
                        val fill = if (inTail) accent.copy(alpha = 0.42f) else Color(0xFFE3EAF2)
                        val stroke = if (inTail) accent else Color(0xFF78909C)
                        drawRect(fill, Offset(cx - barW * 0.5f, topY), Size(barW, baseY - topY))
                        drawRect(stroke, Offset(cx - barW * 0.5f, topY), Size(barW, baseY - topY), style = Stroke(1.2f))
                    }
                } else {
                    // Shaded continuous area under PDF
                    val shadePath = Path()
                    val steps = 120
                    val sLo = shadeLo.coerceIn(xMin, xMax)
                    val sHi = shadeHi.coerceIn(xMin, xMax)
                    if (sHi > sLo) {
                        shadePath.moveTo(xToPx(sLo), baseY)
                        for (i in 0..steps) {
                            val xv = sLo + (sHi - sLo) * (i.toDouble() / steps)
                            val yv = ProbabilityMath.pdfOrPmf(distType, xv, p1, p2).takeIf { it.isFinite() } ?: 0.0
                            shadePath.lineTo(xToPx(xv), yToPx(yv))
                        }
                        shadePath.lineTo(xToPx(sHi), baseY)
                        shadePath.close()
                        drawPath(shadePath, accent.copy(alpha = 0.28f))
                    }

                    // Full PDF curve stroke
                    val curvePath = Path()
                    var started = false
                    for (i in 0..160) {
                        val xv = xMin + (xMax - xMin) * (i / 160.0)
                        val yv = ProbabilityMath.pdfOrPmf(distType, xv, p1, p2)
                        if (yv.isFinite()) {
                            val px = xToPx(xv); val py = yToPx(yv)
                            if (!started) { curvePath.moveTo(px, py); started = true } else curvePath.lineTo(px, py)
                        }
                    }
                    drawPath(curvePath, Color(0xFF1E293B), style = Stroke(2.2f, cap = StrokeCap.Round))
                }

                // Draw draggable vertical bound handle(s)
                fun drawHandle(xv: Double, active: Boolean) {
                    val px = xToPx(xv.coerceIn(xMin, xMax))
                    val c = if (active) Color(0xFFD32F2F) else accent
                    drawLine(c, Offset(px, padT), Offset(px, baseY), strokeWidth = if (active) 2.6f else 1.8f)
                    val tri = Path().apply {
                        moveTo(px, baseY - 1f)
                        lineTo(px - 6f, baseY + 8f)
                        lineTo(px + 6f, baseY + 8f)
                        close()
                    }
                    drawPath(tri, c)
                }
                when (tailMode) {
                    TailMode.LEFT -> drawHandle(boundB, draggingHandle == 2)
                    TailMode.RIGHT -> drawHandle(boundA, draggingHandle == 1)
                    TailMode.INTERVAL -> {
                        drawHandle(boundA, draggingHandle == 1)
                        drawHandle(boundB, draggingHandle == 2)
                    }
                }
            }

            // Tail Mode Selector (Classic 5 segmented buttons)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TailMode.entries.forEach { mode ->
                    val selected = tailMode == mode
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(28.dp)
                            .background(if (selected) Color(0xFFD6E4F0) else Color(0xFFF3F3F3), RoundedCornerShape(3.dp))
                            .border(1.dp, if (selected) Color(0xFF336699) else Color(0xFFBDBDBD), RoundedCornerShape(3.dp))
                            .clickable { tailMode = mode }
                            .testTag("prob_tail_${mode.name.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            mode.label,
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (selected) Color(0xFF0D47A1) else Color(0xFF333333)
                        )
                    }
                }
            }

            // Bound inputs & inverse probability input
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFFFAFAFA), RoundedCornerShape(3.dp))
                    .border(1.dp, Color(0xFFD0D0D0), RoundedCornerShape(3.dp))
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("P(", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF1A1A1A))
                if (tailMode == TailMode.INTERVAL || tailMode == TailMode.RIGHT) {
                    InlineBoundField(
                        value = boundAText,
                        onValueChange = { s ->
                            boundAText = s
                            s.toDoubleOrNull()?.let { boundA = it }
                        },
                        tag = "prob_bound_a"
                    )
                    Text("≤", fontSize = 12.sp, color = Color(0xFF333333))
                }
                Text("X", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF1565C0))
                if (tailMode == TailMode.INTERVAL || tailMode == TailMode.LEFT) {
                    Text("≤", fontSize = 12.sp, color = Color(0xFF333333))
                    InlineBoundField(
                        value = boundBText,
                        onValueChange = { s ->
                            boundBText = s
                            s.toDoubleOrNull()?.let { boundB = it }
                        },
                        tag = "prob_bound_b"
                    )
                }
                Text(") =", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF1A1A1A))
                // Inverse probability field: entering P updates the active quantile bound!
                BasicTextField(
                    value = probInputText,
                    onValueChange = { s -> probInputText = s },
                    singleLine = true,
                    textStyle = TextStyle(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF0D47A1),
                        fontFeatureSettings = "tnum"
                    ),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        val targetP = probInputText.toDoubleOrNull()
                        if (targetP != null && targetP > 0.0 && targetP < 1.0) {
                            when (tailMode) {
                                TailMode.LEFT -> {
                                    val q = ProbabilityMath.inverseCdf(distType, targetP, p1, p2)
                                    boundB = q; boundBText = fmt4(q)
                                }
                                TailMode.RIGHT -> {
                                    val q = ProbabilityMath.inverseCdf(distType, 1.0 - targetP, p1, p2)
                                    boundA = q; boundAText = fmt4(q)
                                }
                                TailMode.INTERVAL -> {
                                    val alpha = (1.0 - targetP) * 0.5
                                    val lo = ProbabilityMath.inverseCdf(distType, alpha, p1, p2)
                                    val hi = ProbabilityMath.inverseCdf(distType, 1.0 - alpha, p1, p2)
                                    boundA = lo; boundAText = fmt4(lo)
                                    boundB = hi; boundBText = fmt4(hi)
                                }
                            }
                        }
                    }),
                    modifier = Modifier
                        .weight(1f)
                        .background(Color.White, RoundedCornerShape(2.dp))
                        .border(1.dp, Color(0xFF90CAF9), RoundedCornerShape(2.dp))
                        .padding(horizontal = 5.dp, vertical = 4.dp)
                        .testTag("prob_result_input")
                )
            }
            Text(
                "Tip: Drag the blue triangles on the curve or type P to compute inverse quantiles.",
                fontSize = 10.sp,
                color = Color(0xFF666666)
            )
        }
    }
}

@Composable
private fun CompactNumericChip(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    tag: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .height(30.dp)
            .background(Color.White, RoundedCornerShape(3.dp))
            .border(1.dp, Color(0xFFBDBDBD), RoundedCornerShape(3.dp))
            .padding(horizontal = 5.dp)
    ) {
        Text("$label=", fontSize = 11.sp, color = Color(0xFF444444))
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(fontSize = 11.sp, color = Color(0xFF111111), fontFeatureSettings = "tnum"),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier
                .width(42.dp)
                .testTag(tag)
        )
    }
}

@Composable
private fun InlineBoundField(
    value: String,
    onValueChange: (String) -> Unit,
    tag: String
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = TextStyle(fontSize = 11.sp, color = Color(0xFF111111), fontFeatureSettings = "tnum"),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier
            .width(50.dp)
            .background(Color.White, RoundedCornerShape(2.dp))
            .border(1.dp, Color(0xFFBDBDBD), RoundedCornerShape(2.dp))
            .padding(horizontal = 4.dp, vertical = 3.dp)
            .testTag(tag)
    )
}

private fun fmtParam(v: Double): String = if (abs(v - v.roundToInt()) < 1e-6) v.roundToInt().toString() else String.format(Locale.US, "%.2f", v)
private fun fmt4(v: Double): String = String.format(Locale.US, "%.4f", v)
private fun fmtTick(v: Double): String = if (abs(v - v.roundToInt()) < 0.05) v.roundToInt().toString() else String.format(Locale.US, "%.1f", v)
