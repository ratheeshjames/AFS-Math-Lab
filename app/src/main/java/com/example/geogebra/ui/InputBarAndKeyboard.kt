package com.example.geogebra.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.geogebra.engine.CommandParser
import com.example.geogebra.ui.keyboard.ComputerKeyboardDialogWindow
import com.example.geogebra.ui.keyboard.LocalComputerKeyboardController
import com.example.geogebra.ui.workstation.ClassicAdaptiveDropdown
import com.example.ui.theme.*

/**
 * Full GeoGebra Classic 5 Input Bar:
 * - Cursor-aware TextFieldValue editing (commands insert with cursor inside parens!)
 * - Live syntax hint bar for the active enclosing Classic 5 command
 * - Smart command autocomplete anywhere in the expression
 * - Up/Down command history recall
 * - Classic 5 Input Help (?) categorized command browser
 * - Coordinated compact 3-tab Math Symbol Keypad (hides system IME so keyboards never stack)
 * - Keeps text intact on syntax error so users can edit and re-submit
 */
@Composable
fun ClassicInputBarWithKeypad(
    inputError: String?,
    onSubmit: (String) -> Boolean,
    onClearError: () -> Unit,
    draftText: String = "",
    draftCursor: Int = 0,
    savedHistory: List<String> = emptyList(),
    onDraftChange: ((String, Int) -> Unit)? = null,
    onHistoryAppend: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var fieldValue by remember {
        mutableStateOf(TextFieldValue(draftText, TextRange(draftCursor.coerceIn(0, draftText.length))))
    }
    LaunchedEffect(draftText, draftCursor) {
        if (fieldValue.text != draftText) {
            val c = draftCursor.coerceIn(0, draftText.length)
            fieldValue = TextFieldValue(draftText, TextRange(c))
        }
    }

    fun setField(next: TextFieldValue) {
        fieldValue = next
        onDraftChange?.invoke(next.text, next.selection.end)
    }

    var isFocused by remember { mutableStateOf(false) }
    var showKeypad by remember { mutableStateOf(false) }
    var showAlphaPopup by remember { mutableStateOf(false) }
    var alphaLeftPx by remember { mutableFloatStateOf(0f) }
    var alphaTopPx by remember { mutableFloatStateOf(0f) }
    var showCommandHelp by remember { mutableStateOf(false) }
    val localHistory = remember { mutableStateListOf<String>() }
    val history = if (onHistoryAppend != null) savedHistory else localHistory
    var historyIndex by remember { mutableIntStateOf(-1) }
    val keyboardController = LocalSoftwareKeyboardController.current
    val pcKeyboard = LocalComputerKeyboardController.current
    val density = LocalDensity.current

    fun insertAtCursor(insertText: String, cursorOffsetFromEnd: Int = 0) {
        val txt = fieldValue.text
        val start = fieldValue.selection.min.coerceIn(0, txt.length)
        val end = fieldValue.selection.max.coerceIn(0, txt.length)
        val updated = txt.substring(0, start) + insertText + txt.substring(end)
        val newCursor = (start + insertText.length + cursorOffsetFromEnd).coerceIn(0, updated.length)
        setField(TextFieldValue(updated, TextRange(newCursor)))
        if (inputError != null) onClearError()
    }

    fun backspaceAtCursor() {
        val txt = fieldValue.text
        val start = fieldValue.selection.min.coerceIn(0, txt.length)
        val end = fieldValue.selection.max.coerceIn(0, txt.length)
        if (start != end) {
            val updated = txt.substring(0, start) + txt.substring(end)
            setField(TextFieldValue(updated, TextRange(start)))
        } else if (start > 0) {
            val updated = txt.substring(0, start - 1) + txt.substring(start)
            setField(TextFieldValue(updated, TextRange(start - 1)))
        }
        if (inputError != null) onClearError()
    }

    fun executeCurrent() {
        val raw = fieldValue.text.trim()
        if (raw.isEmpty()) return
        val ok = onSubmit(raw)
        if (ok) {
            if (onHistoryAppend != null) {
                onHistoryAppend(raw)
            } else if (localHistory.lastOrNull() != raw) {
                localHistory.add(raw)
            }
            historyIndex = -1
            setField(TextFieldValue(""))
        }
    }

    // Extract current word right before cursor for smart autocomplete (works anywhere in expression!)
    val currentWordRange = remember(fieldValue) {
        val txt = fieldValue.text
        val cursor = fieldValue.selection.end.coerceIn(0, txt.length)
        var start = cursor
        while (start > 0 && (txt[start - 1].isLetter() || txt[start - 1] == '_')) {
            start--
        }
        start to cursor
    }
    val currentWord = remember(fieldValue, currentWordRange) {
        fieldValue.text.substring(currentWordRange.first, currentWordRange.second)
    }

    val suggestions = remember(currentWord) {
        if (currentWord.length >= 2) {
            CommandParser.COMMAND_CATALOG.filter {
                it.name.startsWith(currentWord, ignoreCase = true)
            }.take(8)
        } else emptyList()
    }

    // Active enclosing command syntax hint when cursor is inside Cmd(...)
    val activeSyntaxHint = remember(fieldValue) {
        findEnclosingCommandSyntax(fieldValue.text, fieldValue.selection.end)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(ClassicMenuBarBg)
            .border(width = 0.75.dp, color = ClassicBorder)
    ) {
        // 1. Error banner if invalid command (preserves user text for quick fix)
        if (inputError != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFFFFEBEE))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = inputError,
                    style = MaterialTheme.typography.labelSmall,
                    color = GgbHighlightRed,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                TextButton(onClick = onClearError, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)) {
                    Text("Dismiss", fontSize = 11.sp)
                }
            }
        }

        // 2. Live Parameter Syntax Hint when typing inside Command(...)
        AnimatedVisibility(visible = activeSyntaxHint != null && suggestions.isEmpty()) {
            activeSyntaxHint?.let { hint ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFFEAF2FA))
                        .border(0.5.dp, ClassicBorder)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = hint,
                        style = MaterialTheme.typography.labelSmall,
                        color = ClassicActiveBorder,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 3. Smart Command Autocomplete Strip
        AnimatedVisibility(visible = suggestions.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFFF7FAFD))
                    .border(0.5.dp, ClassicBorder)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                suggestions.forEach { spec ->
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = ClassicActiveFill,
                        modifier = Modifier
                            .border(0.75.dp, ClassicActiveBorder.copy(alpha = 0.4f), RoundedCornerShape(4.dp))
                            .clickable {
                                val txt = fieldValue.text
                                val before = txt.substring(0, currentWordRange.first)
                                val after = txt.substring(currentWordRange.second)
                                val inserted = "${spec.name}()"
                                val nextTxt = before + inserted + after
                                // Place cursor right inside parentheses: Cmd(|)
                                setField(TextFieldValue(nextTxt, TextRange(before.length + spec.name.length + 1)))
                                if (inputError != null) onClearError()
                            }
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)) {
                            Text(spec.name, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = ClassicActiveBorder)
                            Text(spec.syntax, style = MaterialTheme.typography.labelSmall, fontSize = 9.sp, color = ClassicTextSecondary, maxLines = 1)
                        }
                    }
                }
            }
        }

        // 4. Main Classic 5 Input Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Input:",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = ClassicTextPrimary
            )
            Spacer(Modifier.width(5.dp))

            // Crisp Classic 5 Input Field
            Row(
                modifier = Modifier
                    .weight(1f)
                    .background(Color.White, RoundedCornerShape(4.dp))
                    .border(
                        width = if (isFocused) 1.5.dp else 1.dp,
                        color = if (isFocused) ClassicActiveBorder else ClassicBorder,
                        shape = RoundedCornerShape(4.dp)
                    )
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    if (fieldValue.text.isEmpty()) {
                        Text(
                            text = "e.g. f(x)=sin(x), Circle((0,0),3), 2x+y=4...",
                            style = MaterialTheme.typography.bodySmall,
                            color = ClassicTextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = fieldValue,
                        onValueChange = {
                            setField(it)
                            historyIndex = -1
                            if (inputError != null) onClearError()
                        },
                        singleLine = true,
                        cursorBrush = SolidColor(ClassicActiveBorder),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = ClassicTextPrimary,
                            fontFeatureSettings = "tnum"
                        ),
                        keyboardOptions = KeyboardOptions(
                            autoCorrectEnabled = false,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = { executeCurrent() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { focusState ->
                                isFocused = focusState.isFocused
                                if (focusState.isFocused && showKeypad) {
                                    // Avoid stacking system soft keyboard on top of custom keypad
                                    showKeypad = false
                                }
                            }
                            .testTag("input_bar_field")
                    )
                }

                // Clear button when text is non-empty
                if (fieldValue.text.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Clear Input",
                        tint = ClassicTextSecondary,
                        modifier = Modifier
                            .size(18.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .clickable {
                                setField(TextFieldValue(""))
                                onClearError()
                            }
                    )
                    Spacer(Modifier.width(4.dp))
                }

                // Authentic Classic 5 quick α Greek & math symbol popup button
                val alphaWidthPx = with(density) { 224.dp.toPx() }
                val alphaHeightPx = with(density) { 164.dp.toPx() }
                Box(
                    modifier = Modifier.onGloballyPositioned { coords ->
                        val b = coords.boundsInRoot()
                        alphaLeftPx = (b.right - alphaWidthPx).coerceAtLeast(8f)
                        alphaTopPx = (b.top - alphaHeightPx).coerceAtLeast(8f)
                    }
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 24.dp, height = 22.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(if (showAlphaPopup) ClassicActiveFill else Color(0xFFF3F5F8))
                            .border(
                                width = 1.dp,
                                color = if (showAlphaPopup) ClassicActiveBorder else Color(0xFFAAB2BC),
                                shape = RoundedCornerShape(3.dp)
                            )
                            .clickable { showAlphaPopup = !showAlphaPopup }
                            .testTag("input_alpha_symbol_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "α",
                            fontFamily = MathSerifFontFamily,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (showAlphaPopup) ClassicActiveBorder else ClassicTextPrimary
                        )
                    }

                    ClassicAdaptiveDropdown(
                        popupId = "input_bar_alpha_symbols",
                        expanded = showAlphaPopup,
                        onDismissRequest = { showAlphaPopup = false },
                        anchorLeftInRootPx = alphaLeftPx,
                        anchorBottomInRootPx = alphaTopPx,
                        mobileOffset = DpOffset((-170).dp, 0.dp),
                        desktopWidth = 224.dp
                    ) {
                        val symbolRows = remember {
                            listOf(
                                listOf("α", "β", "γ", "δ", "ε", "θ"),
                                listOf("λ", "μ", "π", "σ", "φ", "ω"),
                                listOf("°", "√", "∞", "≤", "≥", "≠"),
                                listOf("±", "×", "·", "²", "³", "ℯ")
                            )
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Greek & Math Symbols",
                                fontFamily = InterFontFamily,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = ClassicActiveBorder
                            )
                            symbolRows.forEach { rowSyms ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    rowSyms.forEach { sym ->
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(28.dp)
                                                .clip(RoundedCornerShape(3.dp))
                                                .background(Color(0xFFF6F8FA))
                                                .border(0.75.dp, Color(0xFFC5CCD4), RoundedCornerShape(3.dp))
                                                .clickable {
                                                    showAlphaPopup = false
                                                    val insert = if (sym == "√") "sqrt()" else sym
                                                    val shift = if (sym == "√") -1 else 0
                                                    insertAtCursor(insert, cursorOffsetFromEnd = shift)
                                                }
                                                .testTag("alpha_sym_$sym"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = sym,
                                                fontFamily = MathSerifFontFamily,
                                                fontSize = 14.sp,
                                                color = ClassicTextPrimary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Up/Down Command History Recall (when history exists)
            if (history.isNotEmpty()) {
                IconButton(
                    onClick = {
                        val nextIdx = if (historyIndex == -1) history.lastIndex else (historyIndex - 1).coerceAtLeast(0)
                        historyIndex = nextIdx
                        val cmd = history[nextIdx]
                        setField(TextFieldValue(cmd, TextRange(cmd.length)))
                    },
                    modifier = Modifier.size(30.dp).testTag("input_history_prev")
                ) {
                    Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Previous Command", tint = ClassicTextPrimary, modifier = Modifier.size(18.dp))
                }
            }

            // Classic 5 Math Symbol Keypad Toggle (hides system IME or PC keyboard so both never stack!)
            IconButton(
                onClick = {
                    val nextShow = !showKeypad
                    if (nextShow) {
                        keyboardController?.hide()
                        pcKeyboard?.hide()
                    }
                    showKeypad = nextShow
                },
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (showKeypad) ClassicActiveFill else Color.Transparent)
                    .testTag("toggle_math_keyboard")
            ) {
                Icon(Icons.Default.Keyboard, contentDescription = "Toggle GeoGebra Math Keypad", tint = ClassicActiveBorder, modifier = Modifier.size(19.dp))
            }

            // Classic 5 Input Help (?) Command Browser
            IconButton(
                onClick = {
                    keyboardController?.hide()
                    showCommandHelp = true
                },
                modifier = Modifier.size(34.dp).testTag("input_help_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.HelpOutline, contentDescription = "Command Help", tint = ClassicActiveBorder, modifier = Modifier.size(19.dp))
            }

            // Submit / Enter Button
            IconButton(
                onClick = { executeCurrent() },
                modifier = Modifier.size(34.dp).testTag("submit_input_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Execute Input", tint = ClassicActiveBorder, modifier = Modifier.size(19.dp))
            }
        }

        // 5. Compact 3-Tab GeoGebra Math Keypad
        AnimatedVisibility(visible = showKeypad) {
            GeoGebraMathKeypad(
                onInsert = { sym, cursorShift -> insertAtCursor(sym, cursorShift) },
                onBackspace = { backspaceAtCursor() },
                onEnter = { executeCurrent() }
            )
        }
    }

    // Classic 5 Input Help Categorized Command Browser Dialog
    if (showCommandHelp) {
        InputHelpDialog(
            history = history,
            onSelectCommand = { cmdName ->
                showCommandHelp = false
                insertAtCursor("$cmdName()", cursorOffsetFromEnd = -1)
            },
            onSelectHistory = { prevCmd ->
                showCommandHelp = false
                setField(TextFieldValue(prevCmd, TextRange(prevCmd.length)))
            },
            onDismiss = { showCommandHelp = false }
        )
    }
}

private fun findEnclosingCommandSyntax(text: String, rawCursor: Int): String? {
    val cursor = rawCursor.coerceIn(0, text.length)
    var depth = 0
    for (i in (cursor - 1) downTo 0) {
        when (text[i]) {
            ')' -> depth++
            '(' -> {
                if (depth == 0) {
                    var start = i
                    while (start > 0 && (text[start - 1].isLetter() || text[start - 1] == '_')) {
                        start--
                    }
                    val cmdName = text.substring(start, i)
                    if (cmdName.isNotEmpty()) {
                        return CommandParser.findCommandSyntax(cmdName)
                    }
                    return null
                } else {
                    depth--
                }
            }
        }
    }
    return null
}

@Composable
private fun GeoGebraMathKeypad(
    onInsert: (String, Int) -> Unit,
    onBackspace: () -> Unit,
    onEnter: () -> Unit
) {
    var activeTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("123 / f(x)", "αβγ / Sym", "Commands")

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFFE5E9EE))
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // Tab switcher + Backspace + Enter bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEachIndexed { idx, lbl ->
                val sel = activeTab == idx
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (sel) ClassicActiveFill else Color.White)
                        .border(1.dp, if (sel) ClassicActiveBorder else ClassicBorder, RoundedCornerShape(4.dp))
                        .clickable { activeTab = idx }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = lbl,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                        color = if (sel) ClassicActiveBorder else ClassicTextPrimary
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = Color(0xFFFFEBEE),
                modifier = Modifier
                    .height(28.dp)
                    .border(1.dp, ClassicBorder, RoundedCornerShape(4.dp))
                    .clickable(onClick = onBackspace)
            ) {
                Box(modifier = Modifier.padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Filled.Backspace, contentDescription = "Backspace", modifier = Modifier.size(15.dp), tint = GgbHighlightRed)
                }
            }
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = ClassicActiveBorder,
                modifier = Modifier
                    .height(28.dp)
                    .clickable(onClick = onEnter)
            ) {
                Box(modifier = Modifier.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                    Text("Enter", style = MaterialTheme.typography.labelSmall, color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }

        when (activeTab) {
            0 -> {
                val fnRow = listOf("x" to 0, "y" to 0, "=" to 0, "(" to 0, ")" to 0, "," to 0, "^" to 0, "√()" to -1, "sin()" to -1, "cos()" to -1, "tan()" to -1, "ln()" to -1, "abs()" to -1)
                val numRow = listOf("7", "8", "9", "/", "+", "4", "5", "6", "*", "-", "1", "2", "3", "0", ".", "!")
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    fnRow.forEach { (s, shift) ->
                        KeypadKey(label = s.removeSuffix(")"), isAccent = shift != 0) { onInsert(s, shift) }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    numRow.forEach { s ->
                        KeypadKey(label = s, isAccent = false) { onInsert(s, 0) }
                    }
                }
            }

            1 -> {
                val greekRow = listOf("α", "β", "γ", "δ", "ε", "θ", "λ", "π", "φ", "ω", "e", "i")
                val logicRow = listOf("°", "²", "³", "∞", "≤", "≥", "≠", "∧", "∨", "∈", "{", "}", "\"")
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    greekRow.forEach { s ->
                        KeypadKey(label = s, isAccent = true) { onInsert(s, 0) }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    logicRow.forEach { s ->
                        KeypadKey(label = s, isAccent = false) { onInsert(s, 0) }
                    }
                }
            }

            2 -> {
                val geoCmds = listOf("Point", "Line", "Segment", "Circle", "Polygon", "Intersect", "Midpoint", "PerpendicularLine", "Parallel", "Tangent")
                val calcCmds = listOf("Derivative", "Integral", "Roots", "Extremum", "Function", "If", "Sequence", "FitLine", "Solve", "Slider")
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    geoCmds.forEach { c ->
                        KeypadKey(label = "$c()", isAccent = true) { onInsert("$c()", -1) }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    calcCmds.forEach { c ->
                        KeypadKey(label = "$c()", isAccent = false) { onInsert("$c()", -1) }
                    }
                }
            }
        }
    }
}

@Composable
private fun KeypadKey(label: String, isAccent: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(4.dp),
        color = if (isAccent) ClassicActiveFill else Color.White,
        modifier = Modifier
            .height(32.dp)
            .widthIn(min = 32.dp)
            .border(1.dp, ClassicBorder, RoundedCornerShape(4.dp))
            .clickable(onClick = onClick)
    ) {
        Box(modifier = Modifier.padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = if (isAccent) ClassicActiveBorder else ClassicTextPrimary
            )
        }
    }
}

@Composable
private fun InputHelpDialog(
    history: List<String>,
    onSelectCommand: (String) -> Unit,
    onSelectHistory: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    val categories = remember { listOf("All") + CommandParser.COMMAND_CATALOG.map { it.category }.distinct() }

    val filtered = remember(query, selectedCategory) {
        CommandParser.COMMAND_CATALOG.filter { spec ->
            (selectedCategory == "All" || spec.category == selectedCategory) &&
                (query.isBlank() || spec.name.contains(query, ignoreCase = true) || spec.syntax.contains(query, ignoreCase = true))
        }
    }

    ComputerKeyboardDialogWindow(
        hostId = "dialog_input_help",
        onDismissRequest = onDismiss
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.88f),
            shape = RoundedCornerShape(8.dp),
            color = Color.White,
            shadowElevation = 8.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ClassicHeaderBg)
                        .border(0.5.dp, ClassicBorder)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Input Help — AFS Math Lab Commands",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close Input Help")
                    }
                }

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search commands (e.g. Circle, Integral, FitLine...)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    categories.forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                if (history.isNotEmpty() && query.isBlank() && selectedCategory == "All") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFFF3F5F8))
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(16.dp), tint = ClassicTextSecondary)
                        history.reversed().take(6).forEach { cmd ->
                            AssistChip(
                                onClick = { onSelectHistory(cmd) },
                                label = { Text(cmd, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            )
                        }
                    }
                }

                HorizontalDivider()
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(vertical = 4.dp)
                ) {
                    items(filtered, key = { it.name }) { spec ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectCommand(spec.name) }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = spec.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = ClassicActiveBorder,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = spec.category,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ClassicTextSecondary
                                )
                            }
                            Text(
                                text = spec.syntax,
                                style = MaterialTheme.typography.bodySmall,
                                color = ClassicTextPrimary
                            )
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = Color(0xFFE5E8EC))
                    }
                }
            }
        }
    }
}
