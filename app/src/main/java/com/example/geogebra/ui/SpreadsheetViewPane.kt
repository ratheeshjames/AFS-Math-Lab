package com.example.geogebra.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.geogebra.engine.ExpressionParser
import com.example.geogebra.model.Vec2
import java.util.Locale
import kotlin.math.*

/**
 * Pure Kotlin Spreadsheet formula evaluator supporting cell references (A1),
 * arithmetic formulas (=A1*2+B1), aggregate functions (=Sum(A1:A5), =Mean(...),
 * =SD(...), =Min(...), =Max(...)), and coordinate pairs (=(A1, B1)).
 */
object SpreadsheetEngine {
    val COLUMNS = listOf('A', 'B', 'C', 'D', 'E', 'F', 'G', 'H')
    const val ROW_COUNT = 30

    sealed class CellValue {
        data object Empty : CellValue()
        data class Num(val value: Double) : CellValue()
        data class Point(val pos: Vec2) : CellValue()
        data class Text(val text: String) : CellValue()
        data class Error(val msg: String) : CellValue()
    }

    private val CELL_REF_REGEX = Regex("\\b([A-H])([1-9]|[12][0-9]|30)\\b")
    private val RANGE_FN_REGEX = Regex("(?i)\\b(Sum|Mean|Average|SD|Min|Max|Count)\\s*\\(\\s*([A-H]\\d+)\\s*:\\s*([A-H]\\d+)\\s*\\)")

    fun evaluateAll(rawCells: Map<String, String>): Map<String, CellValue> {
        val cache = HashMap<String, CellValue>()
        val visiting = HashSet<String>()

        fun evalCell(ref: String): CellValue {
            cache[ref]?.let { return it }
            val raw = rawCells[ref]?.trim().orEmpty()
            if (raw.isEmpty()) return CellValue.Empty
            if (ref in visiting) return CellValue.Error("#CYCLE")
            visiting.add(ref)
            val result = evaluateRaw(raw, ::evalCell)
            visiting.remove(ref)
            cache[ref] = result
            return result
        }

        for (k in rawCells.keys) evalCell(k)
        return cache
    }

    private fun evaluateRaw(raw: String, lookup: (String) -> CellValue): CellValue {
        // Direct numeric literal
        raw.toDoubleOrNull()?.let { return CellValue.Num(it) }

        val isFormula = raw.startsWith("=")
        val expr = if (isFormula) raw.substring(1).trim() else raw

        // Coordinate pair: (xExpr, yExpr)
        if (expr.startsWith("(") && expr.endsWith(")")) {
            val inner = expr.substring(1, expr.length - 1)
            val comma = inner.indexOf(',')
            if (comma > 0) {
                val xPart = expandRefsAndRanges(inner.substring(0, comma).trim(), lookup)
                val yPart = expandRefsAndRanges(inner.substring(comma + 1).trim(), lookup)
                val xv = ExpressionParser.evaluate(xPart)
                val yv = ExpressionParser.evaluate(yPart)
                if (xv.isFinite() && yv.isFinite()) return CellValue.Point(Vec2(xv, yv))
            }
        }

        if (!isFormula) return CellValue.Text(raw)

        val expanded = expandRefsAndRanges(expr, lookup)
        val v = ExpressionParser.evaluate(expanded)
        return if (v.isFinite()) CellValue.Num(v) else CellValue.Error("#ERR")
    }

    private fun expandRefsAndRanges(expr: String, lookup: (String) -> CellValue): String {
        // 1. Expand range aggregate functions like Sum(A1:A5)
        var s = RANGE_FN_REGEX.replace(expr) { m ->
            val fn = m.groupValues[1].lowercase()
            val refs = expandRange(m.groupValues[2].uppercase(), m.groupValues[3].uppercase())
            val nums = refs.mapNotNull { r -> (lookup(r) as? CellValue.Num)?.value }
            val ans = when {
                nums.isEmpty() -> Double.NaN
                fn == "sum" -> nums.sum()
                fn == "mean" || fn == "average" -> nums.average()
                fn == "min" -> nums.min()
                fn == "max" -> nums.max()
                fn == "count" -> nums.size.toDouble()
                fn == "sd" -> {
                    val mu = nums.average()
                    sqrt(nums.map { (it - mu) * (it - mu) }.average())
                }
                else -> Double.NaN
            }
            if (ans.isFinite()) "($ans)" else "NaN"
        }

        // 2. Expand single cell references (e.g. A1 -> numeric value)
        s = CELL_REF_REGEX.replace(s) { m ->
            val ref = m.groupValues[1].uppercase() + m.groupValues[2]
            when (val cv = lookup(ref)) {
                is CellValue.Num -> "(${cv.value})"
                is CellValue.Empty -> "(0)"
                else -> "NaN"
            }
        }
        return s
    }

    fun expandRange(startRef: String, endRef: String): List<String> {
        val (c1, r1) = parseRef(startRef) ?: return emptyList()
        val (c2, r2) = parseRef(endRef) ?: return emptyList()
        val out = mutableListOf<String>()
        for (c in min(c1, c2)..max(c1, c2)) {
            for (r in min(r1, r2)..max(r1, r2)) {
                out.add("${COLUMNS[c]}$r")
            }
        }
        return out
    }

    fun parseRef(ref: String): Pair<Int, Int>? {
        if (ref.length < 2) return null
        val colIdx = COLUMNS.indexOf(ref[0].uppercaseChar())
        val rowNum = ref.substring(1).toIntOrNull() ?: return null
        if (colIdx < 0 || rowNum !in 1..ROW_COUNT) return null
        return colIdx to rowNum
    }

    fun formatCell(cv: CellValue?): String = when (cv) {
        null, is CellValue.Empty -> ""
        is CellValue.Num -> {
            if (abs(cv.value - cv.value.roundToInt()) < 1e-7) cv.value.roundToInt().toString()
            else String.format(Locale.US, "%.3f", cv.value).trimEnd('0').trimEnd('.')
        }
        is CellValue.Point -> "(${String.format(Locale.US, "%.2f", cv.pos.x)}, ${String.format(Locale.US, "%.2f", cv.pos.y)})"
        is CellValue.Text -> cv.text
        is CellValue.Error -> cv.msg
    }
}

@Composable
fun SpreadsheetViewPane(
    cells: Map<String, String>,
    onUpdateCell: (String, String) -> Unit,
    onCreateList: (List<Double>) -> Unit,
    onCreatePoints: (List<Vec2>) -> Unit,
    onCreatePolyline: (List<Vec2>) -> Unit,
    onCreateBestFitLine: (List<Vec2>) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val evaluated = remember(cells) { SpreadsheetEngine.evaluateAll(cells) }
    var activeCell by remember { mutableStateOf("A1") }
    var rangeAnchor by remember { mutableStateOf("A1") }
    var rangeEnd by remember { mutableStateOf("A1") }
    var formulaText by remember(activeCell, cells[activeCell]) { mutableStateOf(cells[activeCell].orEmpty()) }
    var extendingRange by remember { mutableStateOf(false) }

    val selectedRefs = remember(rangeAnchor, rangeEnd) {
        SpreadsheetEngine.expandRange(rangeAnchor, rangeEnd).toSet()
    }

    fun extractSelectedPoints(): List<Vec2> {
        val (c1, r1) = SpreadsheetEngine.parseRef(rangeAnchor) ?: return emptyList()
        val (c2, r2) = SpreadsheetEngine.parseRef(rangeEnd) ?: return emptyList()
        val cMin = min(c1, c2); val cMax = max(c1, c2)
        val rMin = min(r1, r2); val rMax = max(r1, r2)
        val pts = mutableListOf<Vec2>()
        // If 2 columns selected, pair (col1, col2) row-by-row
        if (cMax - cMin == 1) {
            for (r in rMin..rMax) {
                val xv = (evaluated["${SpreadsheetEngine.COLUMNS[cMin]}$r"] as? SpreadsheetEngine.CellValue.Num)?.value
                val yv = (evaluated["${SpreadsheetEngine.COLUMNS[cMax]}$r"] as? SpreadsheetEngine.CellValue.Num)?.value
                if (xv != null && yv != null) pts.add(Vec2(xv, yv))
            }
        }
        // Also collect explicit point cells in selection
        if (pts.isEmpty()) {
            for (ref in selectedRefs) {
                (evaluated[ref] as? SpreadsheetEngine.CellValue.Point)?.let { pts.add(it.pos) }
            }
        }
        return pts
    }

    fun extractSelectedNumbers(): List<Double> =
        SpreadsheetEngine.expandRange(rangeAnchor, rangeEnd).mapNotNull { ref ->
            (evaluated[ref] as? SpreadsheetEngine.CellValue.Num)?.value
        }

    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(Color.White)
            .border(1.dp, Color(0xFFBDBDBD))
            .testTag("spreadsheet_view_pane")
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
                "Spreadsheet",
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
                    .testTag("close_spreadsheet_pane")
            ) {
                Icon(Icons.Default.Close, contentDescription = "Close Spreadsheet", tint = Color(0xFF444444), modifier = Modifier.size(14.dp))
            }
        }
        HorizontalDivider(color = Color(0xFFBDBDBD))

        // Quick Create Actions Bar (Classic 5 Spreadsheet tools)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFFF7F7F7))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SheetActionChip(
                label = if (extendingRange) "Range: ON" else "Select Range",
                active = extendingRange,
                tag = "sheet_range_toggle"
            ) { extendingRange = !extendingRange }
            SheetActionChip("List", false, "sheet_create_list") {
                val nums = extractSelectedNumbers()
                if (nums.isNotEmpty()) onCreateList(nums)
            }
            SheetActionChip("Points", false, "sheet_create_points") {
                val pts = extractSelectedPoints()
                if (pts.isNotEmpty()) onCreatePoints(pts)
            }
            SheetActionChip("Polyline", false, "sheet_create_polyline") {
                val pts = extractSelectedPoints()
                if (pts.size >= 2) onCreatePolyline(pts)
            }
            SheetActionChip("Best Fit", false, "sheet_create_bestfit") {
                val pts = extractSelectedPoints()
                if (pts.size >= 2) onCreateBestFitLine(pts)
            }
        }
        HorizontalDivider(color = Color(0xFFD0D0D0))

        // Formula Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .background(Color(0xFFFAFAFA))
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(40.dp)
                    .height(24.dp)
                    .background(Color(0xFFEAEAEA), RoundedCornerShape(2.dp))
                    .border(1.dp, Color(0xFFBDBDBD), RoundedCornerShape(2.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    if (rangeAnchor == rangeEnd) activeCell else "$rangeAnchor:$rangeEnd",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF1A1A1A),
                    maxLines = 1
                )
            }
            BasicTextField(
                value = formulaText,
                onValueChange = { formulaText = it },
                singleLine = true,
                textStyle = TextStyle(fontSize = 12.sp, color = Color(0xFF111111), fontFeatureSettings = "tnum"),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = {
                    onUpdateCell(activeCell, formulaText)
                    // Move down one row like desktop spreadsheet
                    val parsed = SpreadsheetEngine.parseRef(activeCell)
                    if (parsed != null && parsed.second < SpreadsheetEngine.ROW_COUNT) {
                        val nextRef = "${SpreadsheetEngine.COLUMNS[parsed.first]}${parsed.second + 1}"
                        activeCell = nextRef; rangeAnchor = nextRef; rangeEnd = nextRef
                    }
                }),
                decorationBox = { inner ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(24.dp)
                            .background(Color.White, RoundedCornerShape(2.dp))
                            .border(1.dp, Color(0xFFB0B0B0), RoundedCornerShape(2.dp))
                            .padding(horizontal = 6.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (formulaText.isEmpty()) {
                            Text("Value or =Sum(A1:A5) or =(A1,B1)", fontSize = 10.sp, color = Color(0xFF999999), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        inner()
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("sheet_formula_input")
            )
            IconButton(
                onClick = { onUpdateCell(activeCell, formulaText) },
                modifier = Modifier
                    .size(26.dp)
                    .testTag("sheet_formula_apply")
            ) {
                Icon(Icons.Default.Check, contentDescription = "Apply Cell Value", tint = Color(0xFF1565C0), modifier = Modifier.size(16.dp))
            }
        }
        HorizontalDivider(color = Color(0xFFBDBDBD))

        // Scrollable Grid (A..H x 1..30)
        val hScroll = rememberScrollState()
        val vScroll = rememberScrollState()
        val cellWidth = 64.dp
        val rowHeaderWidth = 30.dp
        val cellHeight = 25.dp

        Column(modifier = Modifier.fillMaxSize()) {
            // Sticky Column Header Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFFEBEBEB))
            ) {
                Box(
                    modifier = Modifier
                        .width(rowHeaderWidth)
                        .height(22.dp)
                        .border(0.5.dp, Color(0xFFBDBDBD))
                )
                Row(modifier = Modifier.horizontalScroll(hScroll)) {
                    SpreadsheetEngine.COLUMNS.forEach { col ->
                        Box(
                            modifier = Modifier
                                .width(cellWidth)
                                .height(22.dp)
                                .border(0.5.dp, Color(0xFFBDBDBD)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(col.toString(), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF333333))
                        }
                    }
                }
            }

            // Rows 1..30
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(vScroll)
            ) {
                for (row in 1..SpreadsheetEngine.ROW_COUNT) {
                    Row {
                        // Row index header
                        Box(
                            modifier = Modifier
                                .width(rowHeaderWidth)
                                .height(cellHeight)
                                .background(Color(0xFFEBEBEB))
                                .border(0.5.dp, Color(0xFFBDBDBD)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                row.toString(),
                                fontSize = 10.sp,
                                color = Color(0xFF444444),
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                        }
                        Row(modifier = Modifier.horizontalScroll(hScroll)) {
                            SpreadsheetEngine.COLUMNS.forEach { col ->
                                val ref = "$col$row"
                                val isActive = ref == activeCell
                                val inSel = ref in selectedRefs
                                val display = SpreadsheetEngine.formatCell(evaluated[ref])
                                val bg = when {
                                    isActive -> Color(0xFFD6E4F0)
                                    inSel -> Color(0xFFEBF3FA)
                                    else -> Color.White
                                }
                                Box(
                                    modifier = Modifier
                                        .width(cellWidth)
                                        .height(cellHeight)
                                        .background(bg)
                                        .border(if (isActive) 1.5.dp else 0.5.dp, if (isActive) Color(0xFF1565C0) else Color(0xFFD0D0D0))
                                        .clickable {
                                            if (extendingRange) {
                                                rangeEnd = ref
                                            } else {
                                                if (formulaText != cells[activeCell].orEmpty()) {
                                                    onUpdateCell(activeCell, formulaText)
                                                }
                                                activeCell = ref
                                                rangeAnchor = ref
                                                rangeEnd = ref
                                            }
                                        }
                                        .padding(horizontal = 4.dp)
                                        .testTag("sheet_cell_$ref"),
                                    contentAlignment = Alignment.CenterEnd
                                ) {
                                    Text(
                                        display,
                                        fontSize = 11.sp,
                                        color = if (evaluated[ref] is SpreadsheetEngine.CellValue.Error) Color(0xFFD32F2F) else Color(0xFF111111),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.End,
                                        style = TextStyle(fontFeatureSettings = "tnum")
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetActionChip(
    label: String,
    active: Boolean,
    tag: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .height(24.dp)
            .background(if (active) Color(0xFFD6E4F0) else Color.White, RoundedCornerShape(3.dp))
            .border(1.dp, if (active) Color(0xFF336699) else Color(0xFFBDBDBD), RoundedCornerShape(3.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 7.dp)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            fontSize = 10.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            color = if (active) Color(0xFF0D47A1) else Color(0xFF222222),
            maxLines = 1
        )
    }
}
