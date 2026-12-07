package com.example.geogebra.ui.canvas

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.geogebra.engine.GeometryMath
import com.example.geogebra.model.*
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min

/**
 * Pure Kotlin + Jetpack Compose Canvas LaTeX math typesetting engine.
 * Supports fractions (\frac), roots (\sqrt, \sqrt[n]), super/subscripts (^, _),
 * big operators (\int, \sum, \prod, \lim), Greek letters & math symbols,
 * auto-sized delimiters (\left(...\right)), matrices (\begin{pmatrix}...\end{pmatrix}),
 * \text{...}, LRU AST caching, and crisp Classic 5 white halo outlines over grid lines.
 */
sealed class LatexNode {
    data class Seq(val items: List<LatexNode>) : LatexNode()
    data class Atom(val text: String, val italic: Boolean = true, val bold: Boolean = false) : LatexNode()
    data class Frac(val num: LatexNode, val den: LatexNode) : LatexNode()
    data class Sqrt(val body: LatexNode, val index: LatexNode? = null) : LatexNode()
    data class Script(val base: LatexNode, val sup: LatexNode? = null, val sub: LatexNode? = null) : LatexNode()
    data class BigOp(val symbol: String, val lower: LatexNode? = null, val upper: LatexNode? = null) : LatexNode()
    data class Delim(val left: String, val body: LatexNode, val right: String) : LatexNode()
    data class Matrix(val left: String, val right: String, val rows: List<List<LatexNode>>) : LatexNode()
    data class Space(val em: Float) : LatexNode()
}

data class LatexMetrics(val width: Float, val ascent: Float, val descent: Float) {
    val height: Float get() = ascent + descent
}

object LatexParser {

    private const val MAX_CACHE_SIZE = 256
    private val astCache = object : LinkedHashMap<String, LatexNode>(MAX_CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, LatexNode>?): Boolean {
            return size > MAX_CACHE_SIZE
        }
    }

    private val SYMBOL_MAP = mapOf(
        "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ",
        "epsilon" to "ε", "varepsilon" to "ε", "zeta" to "ζ", "eta" to "η",
        "theta" to "θ", "vartheta" to "ϑ", "iota" to "ι", "kappa" to "κ",
        "lambda" to "λ", "mu" to "μ", "nu" to "ν", "xi" to "ξ",
        "pi" to "π", "varpi" to "ϖ", "rho" to "ρ", "sigma" to "σ",
        "tau" to "τ", "upsilon" to "υ", "phi" to "φ", "varphi" to "ϕ",
        "chi" to "χ", "psi" to "ψ", "omega" to "ω",
        "Gamma" to "Γ", "Delta" to "Δ", "Theta" to "Θ", "Lambda" to "Λ",
        "Xi" to "Ξ", "Pi" to "Π", "Sigma" to "Σ", "Upsilon" to "Υ",
        "Phi" to "Φ", "Psi" to "Ψ", "Omega" to "Ω",
        "pm" to "±", "mp" to "∓", "times" to "×", "cdot" to "·", "div" to "÷",
        "le" to "≤", "leq" to "≤", "ge" to "≥", "geq" to "≥", "neq" to "≠", "ne" to "≠",
        "approx" to "≈", "equiv" to "≡", "sim" to "∼", "propto" to "∝",
        "infty" to "∞", "to" to "→", "rightarrow" to "→", "leftarrow" to "←",
        "leftrightarrow" to "↔", "Rightarrow" to "⇒", "Leftarrow" to "⇐", "Leftrightarrow" to "⇔",
        "in" to "∈", "notin" to "∉", "subset" to "⊂", "subseteq" to "⊆",
        "supset" to "⊃", "supseteq" to "⊇", "cup" to "∪", "cap" to "∩",
        "emptyset" to "∅", "forall" to "∀", "exists" to "∃", "neg" to "¬",
        "land" to "∧", "lor" to "∨", "partial" to "∂", "nabla" to "∇",
        "angle" to "∠", "perp" to "⊥", "parallel" to "∥", "triangle" to "△",
        "degree" to "°", "circ" to "°", "ldots" to "…", "cdots" to "⋯",
        "mathbbR" to "ℝ", "mathbbN" to "ℕ", "mathbbZ" to "ℤ", "mathbbQ" to "ℚ", "mathbbC" to "ℂ"
    )

    private val BINARY_RELATION_COMMANDS = setOf(
        "pm", "mp", "times", "cdot", "div", "le", "leq", "ge", "geq", "neq", "ne",
        "approx", "equiv", "sim", "propto", "to", "rightarrow", "leftarrow", "leftrightarrow",
        "Rightarrow", "Leftarrow", "Leftrightarrow", "in", "notin", "subset", "subseteq",
        "supset", "supseteq", "cup", "cap", "land", "lor"
    )

    private val OPERATOR_FUNCTIONS = setOf(
        "sin", "cos", "tan", "csc", "sec", "cot", "arcsin", "arccos", "arctan",
        "sinh", "cosh", "tanh", "ln", "log", "exp", "det", "gcd", "min", "max", "mod", "deg"
    )

    /** Cached parse used by Canvas 60fps rendering and LazyColumn rows. */
    fun parseCached(input: String): LatexNode {
        synchronized(astCache) {
            astCache[input]?.let { return it }
        }
        val parsed = parse(input)
        synchronized(astCache) {
            astCache[input] = parsed
        }
        return parsed
    }

    fun parse(input: String): LatexNode {
        val cleaned = input.trim().removeSurrounding("$$").removeSurrounding("$")
        val p = ParserState(cleaned)
        return p.parseSequence(stopTokens = emptySet())
    }

    private class ParserState(val src: String) {
        var pos = 0

        fun peek(): Char? = if (pos < src.length) src[pos] else null
        fun skipSpaces() { while (pos < src.length && src[pos].isWhitespace()) pos++ }

        fun parseSequence(stopTokens: Set<String>): LatexNode {
            val items = mutableListOf<LatexNode>()
            var prevWasOperand = false
            while (pos < src.length) {
                skipSpaces()
                if (pos >= src.length) break
                val ch = src[pos]
                if (ch == '}' || (ch.toString() in stopTokens)) break
                if (stopTokens.isNotEmpty() && stopTokens.any { src.startsWith(it, pos) }) break
                if (ch == '\\' && (src.startsWith("\\right", pos) || src.startsWith("\\end", pos) || src.startsWith("\\\\", pos))) {
                    break
                }
                val (base, isOperandAfter) = parsePrimary(prevWasOperand) ?: break
                val withScripts = parseScripts(base)
                items.add(withScripts)
                prevWasOperand = isOperandAfter || withScripts is LatexNode.Script
            }
            return when (items.size) {
                0 -> LatexNode.Atom("", italic = false)
                1 -> items[0]
                else -> LatexNode.Seq(items)
            }
        }

        private fun parseScripts(initial: LatexNode): LatexNode {
            var sup: LatexNode? = null
            var sub: LatexNode? = null
            while (true) {
                skipSpaces()
                val ch = peek() ?: break
                if (ch == '^') {
                    pos++
                    sup = parseGroupOrAtom()
                } else if (ch == '_') {
                    pos++
                    sub = parseGroupOrAtom()
                } else break
            }
            if (sup == null && sub == null) return initial
            return if (initial is LatexNode.BigOp && initial.lower == null && initial.upper == null) {
                initial.copy(lower = sub, upper = sup)
            } else {
                LatexNode.Script(initial, sup = sup, sub = sub)
            }
        }

        private fun parseGroupOrAtom(): LatexNode {
            skipSpaces()
            val ch = peek() ?: return LatexNode.Atom("", italic = false)
            if (ch == '{') {
                pos++
                val node = parseSequence(setOf("}"))
                if (peek() == '}') pos++
                return node
            }
            // Handle unbraced negative/positive exponents like x^-2 or x^+3
            if (ch == '-' || ch == '+') {
                pos++
                val signStr = if (ch == '-') "−" else "+"
                val signNode = LatexNode.Atom(signStr, italic = false)
                val target = parsePrimary(prevWasOperand = false)?.first
                return if (target != null) LatexNode.Seq(listOf(signNode, target)) else signNode
            }
            return parsePrimary(prevWasOperand = false)?.first ?: LatexNode.Atom("", italic = false)
        }

        private fun parseBracketOptional(): LatexNode? {
            skipSpaces()
            if (peek() != '[') return null
            pos++
            val start = pos
            var depth = 1
            while (pos < src.length && depth > 0) {
                when (src[pos]) {
                    '[' -> depth++
                    ']' -> depth--
                }
                if (depth > 0) pos++
            }
            val inner = src.substring(start, pos)
            if (peek() == ']') pos++
            return LatexParser.parse(inner)
        }

        private fun parsePrimary(prevWasOperand: Boolean): Pair<LatexNode, Boolean>? {
            skipSpaces()
            val ch = peek() ?: return null
            if (ch == '{') {
                pos++
                val inner = parseSequence(setOf("}"))
                if (peek() == '}') pos++
                return inner to true
            }
            if (ch == '\\') {
                pos++
                val next = peek() ?: return LatexNode.Atom("\\", italic = false) to false
                if (!next.isLetter()) {
                    pos++
                    val node = when (next) {
                        ',' -> LatexNode.Space(0.20f)
                        ';' -> LatexNode.Space(0.30f)
                        ':' -> LatexNode.Space(0.25f)
                        ' ' -> LatexNode.Space(0.32f)
                        '!' -> LatexNode.Space(-0.12f)
                        '{', '}', '%', '$', '&', '_', '#', '|' -> LatexNode.Atom(next.toString(), italic = false)
                        else -> LatexNode.Atom(next.toString(), italic = false)
                    }
                    return node to (next in setOf('}', '%', '|'))
                }
                val start = pos
                while (pos < src.length && src[pos].isLetter()) pos++
                val cmd = src.substring(start, pos)
                return when (cmd) {
                    "frac", "dfrac", "tfrac" -> {
                        val num = parseGroupOrAtom()
                        val den = parseGroupOrAtom()
                        LatexNode.Frac(num, den) to true
                    }
                    "sqrt" -> {
                        val idx = parseBracketOptional()
                        val body = parseGroupOrAtom()
                        LatexNode.Sqrt(body, idx) to true
                    }
                    "int" -> LatexNode.BigOp("∫") to false
                    "iint" -> LatexNode.BigOp("∬") to false
                    "oint" -> LatexNode.BigOp("∮") to false
                    "sum" -> LatexNode.BigOp("∑") to false
                    "prod" -> LatexNode.BigOp("∏") to false
                    "lim" -> LatexNode.BigOp("lim") to false
                    "quad" -> LatexNode.Space(1.0f) to false
                    "qquad" -> LatexNode.Space(2.0f) to false
                    "text", "mathrm", "operatorname" -> {
                        val raw = readRawGroup()
                        LatexNode.Atom(raw, italic = false) to true
                    }
                    "mathit" -> {
                        val raw = readRawGroup()
                        LatexNode.Atom(raw, italic = true) to true
                    }
                    "mathbf", "textbf", "boldsymbol" -> {
                        val raw = readRawGroup()
                        LatexNode.Atom(raw, italic = false, bold = true) to true
                    }
                    "mathbb" -> {
                        val raw = readRawGroup().trim()
                        val mapped = SYMBOL_MAP["mathbb$raw"] ?: raw
                        LatexNode.Atom(mapped, italic = false, bold = true) to true
                    }
                    "left" -> {
                        val leftDelim = readDelimiter()
                        val body = parseSequence(emptySet())
                        var rightDelim = ""
                        if (src.startsWith("\\right", pos)) {
                            pos += 6
                            rightDelim = readDelimiter()
                        }
                        LatexNode.Delim(leftDelim, body, rightDelim) to true
                    }
                    "begin" -> parseEnvironment() to true
                    "overline", "bar", "vec", "hat" -> {
                        val body = parseGroupOrAtom()
                        val suffix = when (cmd) {
                            "vec" -> "\u20D7"
                            "hat" -> "\u0302"
                            else -> "\u0304"
                        }
                        val out = if (body is LatexNode.Atom) body.copy(text = body.text + suffix) else body
                        out to true
                    }
                    in OPERATOR_FUNCTIONS -> LatexNode.Atom(cmd, italic = false) to false
                    in BINARY_RELATION_COMMANDS -> {
                        val sym = SYMBOL_MAP[cmd] ?: cmd
                        val text = if (!prevWasOperand && (cmd == "pm" || cmd == "mp")) sym else " $sym "
                        LatexNode.Atom(text, italic = false) to false
                    }
                    else -> {
                        val sym = SYMBOL_MAP[cmd]
                        if (sym != null) LatexNode.Atom(sym, italic = false) to true
                        else LatexNode.Atom(cmd, italic = false) to true
                    }
                }
            }
            // Consecutive digits and decimal points
            if (ch.isDigit() || (ch == '.' && pos + 1 < src.length && src[pos + 1].isDigit())) {
                val start = pos
                while (pos < src.length && (src[pos].isDigit() || src[pos] == '.')) pos++
                return LatexNode.Atom(src.substring(start, pos), italic = false) to true
            }
            if (ch.isLetter()) {
                pos++
                val isGreek = ch in '\u0370'..'\u03FF'
                return LatexNode.Atom(ch.toString(), italic = !isGreek) to true
            }
            pos++
            return when (ch) {
                '+' -> {
                    val txt = if (prevWasOperand) " + " else "+"
                    LatexNode.Atom(txt, italic = false) to false
                }
                '-', '−' -> {
                    val txt = if (prevWasOperand) " − " else "−"
                    LatexNode.Atom(txt, italic = false) to false
                }
                '=', '<', '>', '≤', '≥', '≠', '≈' -> LatexNode.Atom(" $ch ", italic = false) to false
                ':' -> LatexNode.Atom(": ", italic = false) to false
                ',' -> LatexNode.Atom(", ", italic = false) to false
                ';' -> LatexNode.Atom("; ", italic = false) to false
                '\'' -> LatexNode.Atom("′", italic = false) to true
                '(', '[' -> LatexNode.Atom(ch.toString(), italic = false) to false
                ')', ']', '°', '!', '%' -> LatexNode.Atom(ch.toString(), italic = false) to true
                else -> LatexNode.Atom(ch.toString(), italic = false) to false
            }
        }

        private fun readRawGroup(): String {
            skipSpaces()
            if (peek() != '{') return ""
            pos++
            val start = pos
            var depth = 1
            while (pos < src.length && depth > 0) {
                when (src[pos]) {
                    '{' -> depth++
                    '}' -> depth--
                }
                if (depth > 0) pos++
            }
            val text = src.substring(start, pos)
            if (peek() == '}') pos++
            return text
        }

        private fun readDelimiter(): String {
            skipSpaces()
            val ch = peek() ?: return ""
            if (ch == '.') { pos++; return "" }
            if (ch == '\\') {
                pos++
                val next = peek() ?: return ""
                if (next == '{' || next == '}' || next == '|') { pos++; return next.toString() }
                val start = pos
                while (pos < src.length && src[pos].isLetter()) pos++
                return when (src.substring(start, pos)) {
                    "langle" -> "⟨"
                    "rangle" -> "⟩"
                    "lfloor" -> "⌊"
                    "rfloor" -> "⌋"
                    "lceil" -> "⌈"
                    "rceil" -> "⌉"
                    "Vert" -> "‖"
                    else -> ""
                }
            }
            pos++
            return ch.toString()
        }

        private fun parseEnvironment(): LatexNode {
            val env = readRawGroup().trim()
            val (left, right) = when (env) {
                "pmatrix" -> "(" to ")"
                "bmatrix" -> "[" to "]"
                "Bmatrix" -> "{" to "}"
                "vmatrix" -> "|" to "|"
                "Vmatrix" -> "‖" to "‖"
                "cases" -> "{" to ""
                else -> "" to ""
            }
            val rows = mutableListOf<List<LatexNode>>()
            var currentRow = mutableListOf<LatexNode>()
            while (pos < src.length) {
                skipSpaces()
                if (src.startsWith("\\end", pos)) {
                    pos += 4
                    readRawGroup()
                    break
                }
                val cell = parseSequence(setOf("&"))
                currentRow.add(cell)
                skipSpaces()
                when {
                    peek() == '&' -> pos++
                    src.startsWith("\\\\", pos) -> {
                        pos += 2
                        rows.add(currentRow)
                        currentRow = mutableListOf()
                    }
                    src.startsWith("\\end", pos) -> {
                        pos += 4
                        readRawGroup()
                        break
                    }
                    else -> break
                }
            }
            if (currentRow.isNotEmpty()) rows.add(currentRow)
            return LatexNode.Matrix(left, right, rows)
        }
    }
}

/**
 * Converts GeoGebra Classic 5 math expressions, object values, labels, and construction protocol
 * definitions into clean LaTeX strings for rendering via [LatexRenderer] and [InlineLatexMath].
 */
object MathLatexFormatter {

    private val LATEX_DETECT_REGEX = Regex(
        """(\\(?:frac|dfrac|tfrac|sqrt|int|iint|oint|sum|prod|lim|left|right|begin|text|mathrm|mathbf|mathbb|alpha|beta|gamma|delta|theta|lambda|pi|sigma|omega|infty|pm|cdot|times|le|leq|ge|geq|neq|approx|to|rightarrow|vec|overline|hat|circ|degree)\b|\$|\^[\{\(\-\+0-9a-zA-Z]|_[\{0-9a-zA-Z])"""
    )

    private val FUNC_WORDS = listOf(
        "arcsin", "arccos", "arctan", "asin", "acos", "atan",
        "sinh", "cosh", "tanh", "sin", "cos", "tan", "csc", "sec", "cot",
        "ln", "log", "exp", "gcd", "det", "min", "max"
    )

    private val GREEK_WORDS = listOf(
        "alpha", "beta", "gamma", "delta", "epsilon", "theta",
        "lambda", "sigma", "omega", "phi", "pi", "infinity"
    )

    private val COMMAND_NAME_REGEX = Regex("""\b([A-Z][A-Za-z0-9]{1,24})\s*\(""")
    private val FUNC_WORD_REGEX = Regex("""(?<!\\)\b(${FUNC_WORDS.joinToString("|")})\b""")
    private val GREEK_WORD_REGEX = Regex("""(?<!\\)\b(${GREEK_WORDS.joinToString("|")})\b""")

    fun containsLatexSyntax(raw: String): Boolean = LATEX_DETECT_REGEX.containsMatchIn(raw)

    /** Formats a GeoGebra object name (e.g. A_1 -> A_{1}, poly1 -> \text{poly1}, f -> f). */
    fun formatNameLatex(name: String): String {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return ""
        val subIdx = trimmed.indexOf('_')
        if (subIdx > 0 && subIdx < trimmed.lastIndex) {
            val base = trimmed.substring(0, subIdx)
            val sub = trimmed.substring(subIdx + 1).removeSurrounding("{", "}")
            val baseLatex = if (base.length > 2 && base.all { it.isLetter() }) "\\text{$base}" else base
            return "${baseLatex}_{$sub}"
        }
        if (trimmed.length >= 3 && trimmed.all { it.isLetterOrDigit() } && trimmed.first().isLetter()) {
            val digitsStart = trimmed.indexOfFirst { it.isDigit() }
            if (digitsStart > 1) {
                val word = trimmed.substring(0, digitsStart)
                val num = trimmed.substring(digitsStart)
                return "\\mathit{$word}_{$num}"
            }
            return "\\mathit{$trimmed}"
        }
        return trimmed
    }

    /**
     * Converts a GeoGebra expression (e.g. `x^2 - 3*x + sqrt(x+1)/(x-1)`) into valid LaTeX.
     * Existing LaTeX commands (`\frac`, `\sqrt`, `\int`, `\begin`, `\text`, etc.) are preserved intact.
     */
    fun expressionToLatex(rawExpr: String): String {
        val trimmed = rawExpr.trim()
        if (trimmed.isEmpty()) return ""

        // If already rich LaTeX (contains structural commands), normalize unicode exponents & return
        if (trimmed.contains("\\frac") || trimmed.contains("\\begin") ||
            trimmed.contains("\\text{") || trimmed.contains("\\left") ||
            trimmed.contains("\\int") || trimmed.contains("\\sum")
        ) {
            return normalizeUnicodeExponents(trimmed.removeSurrounding("$$").removeSurrounding("$"))
        }

        var s = normalizeUnicodeExponents(trimmed)

        // Normalize comparison / arrow operators
        s = s.replace("<=", " \\le ")
            .replace(">=", " \\ge ")
            .replace("!=", " \\neq ")
            .replace("->", " \\to ")
            .replace("∞", "\\infty ")

        // Expand named grouping functions: sqrt(...), cbrt(...), abs(...)
        s = replaceBalancedFunc(s, "sqrt") { inner -> "\\sqrt{${expressionToLatex(inner)}}" }
        s = replaceBalancedFunc(s, "cbrt") { inner -> "\\sqrt[3]{${expressionToLatex(inner)}}" }
        s = replaceBalancedFunc(s, "abs") { inner -> "\\left|${expressionToLatex(inner)}\\right|" }

        // Normalize exponentiation: ^(expr) -> ^{expr}, ^-2 -> ^{-2}, ^12 -> ^{12}
        s = normalizePowersAndSubscripts(s)

        // Convert divisions a/b or (a)/(b) into \frac{a}{b}
        s = convertDivisionsToFrac(s)

        // Convert multiplication '*' cleanly (digit*digit -> \cdot, otherwise thin space)
        s = convertMultiplications(s)

        // Convert known math functions & Greek words (not already backslash-escaped)
        s = FUNC_WORD_REGEX.replace(s) { m ->
            when (val w = m.groupValues[1]) {
                "asin" -> "\\arcsin"
                "acos" -> "\\arccos"
                "atan" -> "\\arctan"
                else -> "\\$w"
            }
        }
        s = GREEK_WORD_REGEX.replace(s) { m ->
            when (val w = m.groupValues[1]) {
                "infinity" -> "\\infty"
                else -> "\\$w"
            }
        }

        return s.replace(Regex("\\s{2,}"), " ").trim()
    }

    /** Formats a Construction Protocol command/definition into clean typeset LaTeX. */
    fun formatCommandLatex(commandText: String, fallbackType: String): String {
        val raw = commandText.trim()
        if (raw.isEmpty()) return "\\text{$fallbackType}"
        if (containsLatexSyntax(raw) && raw.contains("\\")) {
            return normalizeUnicodeExponents(raw)
        }
        // Quoted text command e.g. Text("...")
        if (raw.startsWith("Text(", ignoreCase = true)) {
            return "\\text{${escapeTextBraces(raw)}}"
        }
        // Convert algebraic equations like f(x) = x^2 + 1 directly
        val eqIdx = raw.indexOf('=')
        if (eqIdx > 0 && !COMMAND_NAME_REGEX.containsMatchIn(raw.substring(0, eqIdx))) {
            val lhs = raw.substring(0, eqIdx).trim()
            val rhs = raw.substring(eqIdx + 1).trim()
            return "${expressionToLatex(lhs)} = ${expressionToLatex(rhs)}"
        }
        // Built-in GeoGebra commands like Circle(A, B), Intersect(f, xAxis), Midpoint(A, B)
        if (COMMAND_NAME_REGEX.containsMatchIn(raw)) {
            var formatted = raw
                .replace("xAxis", "\\text{xAxis}")
                .replace("yAxis", "\\text{yAxis}")
            formatted = COMMAND_NAME_REGEX.replace(formatted) { m ->
                "\\text{${m.groupValues[1]}}("
            }
            return normalizePowersAndSubscripts(normalizeUnicodeExponents(formatted))
        }
        return expressionToLatex(raw)
    }

    /** Produces authentic GeoGebra Classic 5 LaTeX for the Algebra View row. */
    fun formatObjectAlgebraLatex(obj: GeoObject, prefs: AppPreferences): String {
        val nameL = formatNameLatex(obj.name)
        val v = obj.evaluated
        if (v is EvaluatedValue.Undefined) return "$nameL = ?"
        return when (v) {
            is EvaluatedValue.PointVal -> {
                val coordLatex = formatPointCoordsLatex(v, obj.style.coordFormat, prefs)
                if (prefs.advanced.coordinateDisplayStyle == CoordinateDisplayStyle.PARENTHESES && !v.isComplex) {
                    "$nameL$coordLatex"
                } else {
                    "$nameL = $coordLatex"
                }
            }
            is EvaluatedValue.LineVal -> "$nameL: ${formatLineEquationLatex(v, obj.style.equationFormat, prefs)}"
            is EvaluatedValue.SegmentVal -> "$nameL = ${GeometryMath.formatNumber(v.length, prefs)}"
            is EvaluatedValue.RayVal -> "$nameL: \\text{Ray}"
            is EvaluatedValue.VectorVal -> "$nameL = (${GeometryMath.formatNumber(v.dx, prefs)}, ${GeometryMath.formatNumber(v.dy, prefs)})"
            is EvaluatedValue.PolylineVal -> "$nameL = ${GeometryMath.formatNumber(v.totalLength, prefs)}"
            is EvaluatedValue.PolygonVal -> "$nameL = ${GeometryMath.formatNumber(v.area, prefs)}"
            is EvaluatedValue.CircleVal -> "$nameL: ${formatCircleEquationLatex(v, prefs)}"
            is EvaluatedValue.ArcVal -> "$nameL = ${GeometryMath.formatNumber(if (v.isSector) v.sectorArea else v.arcLength, prefs)}"
            is EvaluatedValue.ConicVal -> "$nameL: \\text{${v.kind.name.lowercase().replaceFirstChar { it.uppercase() }}}"
            is EvaluatedValue.FunctionVal -> "$nameL(x) = ${expressionToLatex(v.expression)}"
            is EvaluatedValue.AngleVal -> "$nameL = ${formatAngleLatex(v.sweepAngleRad, prefs)}"
            is EvaluatedValue.NumberVal -> if (v.isAngle) {
                "$nameL = ${formatAngleLatex(v.value, prefs)}"
            } else {
                "$nameL = ${GeometryMath.formatNumber(v.value, prefs)}"
            }
            is EvaluatedValue.BooleanVal -> "$nameL = \\text{${v.value}}"
            is EvaluatedValue.TextVal -> {
                val content = if (v.isLatex) {
                    v.renderedText.trim()
                } else if (containsLatexSyntax(v.renderedText)) {
                    expressionToLatex(v.renderedText)
                } else {
                    "\\text{\"${escapeTextBraces(v.renderedText)}\"}"
                }
                "$nameL = $content"
            }
            is EvaluatedValue.ImageVal -> "$nameL: \\text{Image}"
            is EvaluatedValue.ButtonVal -> "$nameL: \\text{Button(\"${escapeTextBraces(v.caption)}\")}"
            is EvaluatedValue.InputBoxVal -> "$nameL: \\text{InputBox}"
            is EvaluatedValue.ListVal -> "$nameL = ${expressionToLatex(v.summary)}"
            is EvaluatedValue.LocusVal -> "$nameL: \\text{Locus}"
            is EvaluatedValue.PenStrokeVal -> "$nameL: \\text{PenStroke}"
            is EvaluatedValue.SlopeVal -> "$nameL = ${GeometryMath.formatNumber(v.slope, prefs)}"
            is EvaluatedValue.ParametricCurveVal -> "$nameL(${v.paramVar}) = (${expressionToLatex(v.xExpr)}, ${expressionToLatex(v.yExpr)})"
            is EvaluatedValue.InequalityVal -> "$nameL: ${expressionToLatex(v.rawExpr)}"
            is EvaluatedValue.IntegralVal -> "$nameL = ${GeometryMath.formatNumber(v.area, prefs)}"
        }
    }

    /** Produces the value-only LaTeX (used in Construction Protocol Value column and VALUE labels). */
    fun formatObjectValueLatex(obj: GeoObject, prefs: AppPreferences): String {
        val v = obj.evaluated
        if (v is EvaluatedValue.Undefined) return "?"
        return when (v) {
            is EvaluatedValue.PointVal -> formatPointCoordsLatex(v, obj.style.coordFormat, prefs)
            is EvaluatedValue.LineVal -> formatLineEquationLatex(v, obj.style.equationFormat, prefs)
            is EvaluatedValue.SegmentVal -> GeometryMath.formatNumber(v.length, prefs)
            is EvaluatedValue.RayVal -> "\\text{Ray}"
            is EvaluatedValue.VectorVal -> "(${GeometryMath.formatNumber(v.dx, prefs)}, ${GeometryMath.formatNumber(v.dy, prefs)})"
            is EvaluatedValue.PolylineVal -> GeometryMath.formatNumber(v.totalLength, prefs)
            is EvaluatedValue.PolygonVal -> GeometryMath.formatNumber(v.area, prefs)
            is EvaluatedValue.CircleVal -> formatCircleEquationLatex(v, prefs)
            is EvaluatedValue.ArcVal -> GeometryMath.formatNumber(if (v.isSector) v.sectorArea else v.arcLength, prefs)
            is EvaluatedValue.ConicVal -> "\\text{${v.kind.name.lowercase().replaceFirstChar { it.uppercase() }}}"
            is EvaluatedValue.FunctionVal -> expressionToLatex(v.expression)
            is EvaluatedValue.AngleVal -> formatAngleLatex(v.sweepAngleRad, prefs)
            is EvaluatedValue.NumberVal -> if (v.isAngle) formatAngleLatex(v.value, prefs) else GeometryMath.formatNumber(v.value, prefs)
            is EvaluatedValue.BooleanVal -> "\\text{${v.value}}"
            is EvaluatedValue.TextVal -> if (v.isLatex) {
                v.renderedText.trim()
            } else if (containsLatexSyntax(v.renderedText)) {
                expressionToLatex(v.renderedText)
            } else {
                "\\text{\"${escapeTextBraces(v.renderedText)}\"}"
            }
            is EvaluatedValue.ImageVal -> "\\text{Image}"
            is EvaluatedValue.ButtonVal -> "\\text{Button(\"${escapeTextBraces(v.caption)}\")}"
            is EvaluatedValue.InputBoxVal -> "\\text{InputBox}"
            is EvaluatedValue.ListVal -> expressionToLatex(v.summary)
            is EvaluatedValue.LocusVal -> "\\text{Locus}"
            is EvaluatedValue.PenStrokeVal -> "\\text{PenStroke}"
            is EvaluatedValue.SlopeVal -> GeometryMath.formatNumber(v.slope, prefs)
            is EvaluatedValue.ParametricCurveVal -> "(${expressionToLatex(v.xExpr)}, ${expressionToLatex(v.yExpr)})"
            is EvaluatedValue.InequalityVal -> expressionToLatex(v.rawExpr)
            is EvaluatedValue.IntegralVal -> GeometryMath.formatNumber(v.area, prefs)
        }
    }

    /** Produces the LaTeX label rendered directly on the Graphics Viewport. */
    fun formatObjectCanvasLabelLatex(obj: GeoObject, prefs: AppPreferences): String {
        val cap = obj.caption.trim()
        val capLatex = when {
            cap.isEmpty() -> formatNameLatex(obj.name)
            containsLatexSyntax(cap) -> expressionToLatex(cap)
            else -> "\\text{${escapeTextBraces(cap)}}"
        }
        return when (obj.style.labelMode) {
            LabelMode.NAME -> formatNameLatex(obj.name)
            LabelMode.VALUE -> formatObjectValueLatex(obj, prefs)
            LabelMode.NAME_AND_VALUE -> formatObjectAlgebraLatex(obj, prefs)
            LabelMode.CAPTION -> capLatex
            LabelMode.CAPTION_AND_VALUE -> "$capLatex = ${formatObjectValueLatex(obj, prefs)}"
        }
    }

    private fun formatAngleLatex(rad: Double, prefs: AppPreferences): String = when (prefs.advanced.angleUnit) {
        AngleUnit.DEGREES -> "${GeometryMath.formatNumber(Math.toDegrees(rad), prefs)}^{\\circ}"
        AngleUnit.RADIANS -> "${GeometryMath.formatNumber(rad, prefs)}\\,\\text{rad}"
    }

    private fun formatPointCoordsLatex(v: EvaluatedValue.PointVal, coordFormat: CoordFormat, prefs: AppPreferences): String {
        return when {
            v.isComplex || coordFormat == CoordFormat.COMPLEX -> {
                val re = GeometryMath.formatNumber(v.pos.x, prefs)
                val im = GeometryMath.formatNumber(abs(v.pos.y), prefs)
                val sign = if (v.pos.y >= 0) "+" else "-"
                "$re $sign ${im}i"
            }
            coordFormat == CoordFormat.POLAR -> {
                val r = GeometryMath.formatNumber(v.pos.length(), prefs)
                val ang = atan2(v.pos.y, v.pos.x).let { if (it < 0) it + 2 * PI else it }
                "($r; ${formatAngleLatex(ang, prefs)})"
            }
            else -> "(${GeometryMath.formatNumber(v.pos.x, prefs)}, ${GeometryMath.formatNumber(v.pos.y, prefs)})"
        }
    }

    private fun formatLineEquationLatex(v: EvaluatedValue.LineVal, format: EquationFormat, prefs: AppPreferences): String {
        return when (format) {
            EquationFormat.SLOPE_INTERCEPT -> {
                if (abs(v.b) < 1e-6) {
                    "x = ${GeometryMath.formatNumber(v.c / v.a, prefs)}"
                } else {
                    val m = -v.a / v.b
                    val bInt = v.c / v.b
                    val bSign = if (bInt >= 0) "+" else "-"
                    "y = ${GeometryMath.formatNumber(m, prefs)}x $bSign ${GeometryMath.formatNumber(abs(bInt), prefs)}"
                }
            }
            EquationFormat.STANDARD -> {
                val bSign = if (v.b >= 0) "+" else "-"
                "${GeometryMath.formatNumber(v.a, prefs)}x $bSign ${GeometryMath.formatNumber(abs(v.b), prefs)}y = ${GeometryMath.formatNumber(v.c, prefs)}"
            }
            EquationFormat.PARAMETRIC -> {
                val d = (v.p2 - v.p1).normalized()
                "X = (${GeometryMath.formatNumber(v.p1.x, prefs)}, ${GeometryMath.formatNumber(v.p1.y, prefs)}) + t(${GeometryMath.formatNumber(d.x, prefs)}, ${GeometryMath.formatNumber(d.y, prefs)})"
            }
        }
    }

    private fun formatCircleEquationLatex(v: EvaluatedValue.CircleVal, prefs: AppPreferences): String {
        val h = v.center.x
        val k = v.center.y
        val xPart = if (abs(h) < 1e-6) "x^{2}" else "(x ${if (h > 0) "-" else "+"} ${GeometryMath.formatNumber(abs(h), prefs)})^{2}"
        val yPart = if (abs(k) < 1e-6) "y^{2}" else "(y ${if (k > 0) "-" else "+"} ${GeometryMath.formatNumber(abs(k), prefs)})^{2}"
        return "$xPart + $yPart = ${GeometryMath.formatNumber(v.radius * v.radius, prefs)}"
    }

    private fun escapeTextBraces(raw: String): String = raw.replace("{", "(").replace("}", ")")

    private fun normalizeUnicodeExponents(s: String): String = s
        .replace("²", "^{2}")
        .replace("³", "^{3}")
        .replace("⁴", "^{4}")
        .replace("°", "^{\\circ}")

    private fun replaceBalancedFunc(input: String, funcName: String, transform: (String) -> String): String {
        val sb = StringBuilder()
        var i = 0
        val len = input.length
        val fnLen = funcName.length
        while (i < len) {
            val matches = i + fnLen < len &&
                input.regionMatches(i, funcName, 0, fnLen, ignoreCase = false) &&
                (i == 0 || (!input[i - 1].isLetterOrDigit() && input[i - 1] != '\\')) &&
                input[i + fnLen] == '('
            if (matches) {
                val openIdx = i + fnLen
                val closeIdx = findMatchingClose(input, openIdx, '(', ')')
                if (closeIdx > openIdx) {
                    val inner = input.substring(openIdx + 1, closeIdx)
                    sb.append(transform(inner))
                    i = closeIdx + 1
                    continue
                }
            }
            sb.append(input[i])
            i++
        }
        return sb.toString()
    }

    private fun normalizePowersAndSubscripts(input: String): String {
        val sb = StringBuilder()
        var i = 0
        val len = input.length
        while (i < len) {
            val ch = input[i]
            if (ch == '^' || ch == '_') {
                sb.append(ch)
                i++
                while (i < len && input[i] == ' ') i++
                if (i >= len) break
                when (input[i]) {
                    '{' -> {
                        val close = findMatchingClose(input, i, '{', '}')
                        if (close > i) {
                            val inner = input.substring(i + 1, close)
                            sb.append('{').append(normalizePowersAndSubscripts(inner)).append('}')
                            i = close + 1
                        } else {
                            sb.append(input[i]); i++
                        }
                    }
                    '(' -> {
                        val close = findMatchingClose(input, i, '(', ')')
                        if (close > i) {
                            val inner = input.substring(i + 1, close)
                            sb.append('{').append(normalizePowersAndSubscripts(inner)).append('}')
                            i = close + 1
                        } else {
                            sb.append(input[i]); i++
                        }
                    }
                    else -> {
                        val start = i
                        if (input[i] == '-' || input[i] == '+') i++
                        if (i < len && input[i] == '(') {
                            val close = findMatchingClose(input, i, '(', ')')
                            if (close > i) {
                                val sign = input.substring(start, i)
                                val inner = input.substring(i + 1, close)
                                sb.append('{').append(sign).append(normalizePowersAndSubscripts(inner)).append('}')
                                i = close + 1
                                continue
                            }
                        }
                        if (i < len && input[i].isDigit()) {
                            while (i < len && (input[i].isDigit() || input[i] == '.')) i++
                        } else if (i < len && input[i].isLetter()) {
                            while (i < len && input[i].isLetterOrDigit()) i++
                        } else if (i < len) {
                            i++
                        }
                        val token = input.substring(start, i)
                        sb.append('{').append(token).append('}')
                    }
                }
            } else {
                sb.append(ch)
                i++
            }
        }
        return sb.toString()
    }

    /** Converts inline divisions `a/b` and `(a+1)/(b-1)` into `\frac{a}{b}` respecting nesting. */
    private fun convertDivisionsToFrac(input: String): String {
        var cur = input
        var guard = 0
        while (guard < 16) {
            guard++
            val slashIdx = findTopOrNestedSlash(cur)
            if (slashIdx < 0) break
            val numRange = findNumeratorRange(cur, slashIdx)
            val denRange = findDenominatorRange(cur, slashIdx)
            if (numRange == null || denRange == null) break
            val rawNum = cur.substring(numRange.first, numRange.last + 1).trim()
            val rawDen = cur.substring(denRange.first, denRange.last + 1).trim()
            if (rawNum.isEmpty() || rawDen.isEmpty()) break
            val cleanNum = stripOuterMatchingParens(rawNum)
            val cleanDen = stripOuterMatchingParens(rawDen)
            cur = cur.substring(0, numRange.first) +
                "\\frac{$cleanNum}{$cleanDen}" +
                cur.substring(denRange.last + 1)
        }
        return cur
    }

    private fun findTopOrNestedSlash(s: String): Int {
        for (i in s.indices) {
            if (s[i] == '/') return i
        }
        return -1
    }

    private fun findNumeratorRange(s: String, slashIdx: Int): IntRange? {
        var end = slashIdx - 1
        while (end >= 0 && s[end] == ' ') end--
        if (end < 0) return null
        var i = end
        var parenDepth = 0
        var braceDepth = 0
        while (i >= 0) {
            val ch = s[i]
            when (ch) {
                ')' -> parenDepth++
                '(' -> {
                    if (parenDepth == 0) break
                    parenDepth--
                }
                '}' -> braceDepth++
                '{' -> {
                    if (braceDepth == 0) break
                    braceDepth--
                }
                else -> {
                    if (parenDepth == 0 && braceDepth == 0) {
                        if (ch in setOf('+', '-', '=', ',', ';', ':', '<', '>')) break
                        // Allow backslash commands & function calls attached to parens, stop at whitespace unless attached to ^ or _
                        if (ch == ' ') {
                            // peek left to see if operator precedes space
                            var k = i - 1
                            while (k >= 0 && s[k] == ' ') k--
                            if (k < 0 || s[k] in setOf('+', '-', '=', ',', ';', ':', '<', '>', '(', '{')) break
                            // also break on bare space separating terms like `\le x/2`
                            break
                        }
                    }
                }
            }
            i--
        }
        val start = i + 1
        return if (start <= end) start..end else null
    }

    private fun findDenominatorRange(s: String, slashIdx: Int): IntRange? {
        var start = slashIdx + 1
        while (start < s.length && s[start] == ' ') start++
        if (start >= s.length) return null
        var i = start
        var parenDepth = 0
        var braceDepth = 0
        while (i < s.length) {
            val ch = s[i]
            when (ch) {
                '(' -> parenDepth++
                ')' -> {
                    if (parenDepth == 0) break
                    parenDepth--
                }
                '{' -> braceDepth++
                '}' -> {
                    if (braceDepth == 0) break
                    braceDepth--
                }
                else -> {
                    if (parenDepth == 0 && braceDepth == 0) {
                        if (ch in setOf('+', '-', '=', ',', ';', ':', '<', '>', '/')) {
                            // Allow unary minus only at the very first char of denominator
                            if (!(i == start && (ch == '-' || ch == '+'))) break
                        }
                        if (ch == ' ') break
                    }
                }
            }
            i++
        }
        val end = i - 1
        return if (start <= end) start..end else null
    }

    private fun stripOuterMatchingParens(s: String): String {
        val t = s.trim()
        if (t.length >= 2 && t.first() == '(' && t.last() == ')') {
            if (findMatchingClose(t, 0, '(', ')') == t.lastIndex) {
                return t.substring(1, t.lastIndex).trim()
            }
        }
        return t
    }

    private fun convertMultiplications(s: String): String {
        if (!s.contains('*')) return s
        val sb = StringBuilder()
        var i = 0
        while (i < s.length) {
            if (s[i] == '*') {
                var l = i - 1
                while (l >= 0 && s[l] == ' ') l--
                var r = i + 1
                while (r < s.length && s[r] == ' ') r++
                val leftDigit = l >= 0 && s[l].isDigit()
                val rightDigit = r < s.length && s[r].isDigit()
                if (leftDigit && rightDigit) {
                    sb.append(" \\cdot ")
                } else {
                    sb.append("\\,")
                }
            } else {
                sb.append(s[i])
            }
            i++
        }
        return sb.toString()
    }

    private fun findMatchingClose(s: String, openIdx: Int, openCh: Char, closeCh: Char): Int {
        var depth = 0
        for (i in openIdx until s.length) {
            when (s[i]) {
                openCh -> depth++
                closeCh -> {
                    depth--
                    if (depth == 0) return i
                }
            }
        }
        return -1
    }
}

object LatexRenderer {

    private val serifNormal: Typeface by lazy { Typeface.create(Typeface.SERIF, Typeface.NORMAL) }
    private val serifItalic: Typeface by lazy { Typeface.create(Typeface.SERIF, Typeface.ITALIC) }
    private val serifBold: Typeface by lazy { Typeface.create(Typeface.SERIF, Typeface.BOLD) }
    private val serifBoldItalic: Typeface by lazy { Typeface.create(Typeface.SERIF, Typeface.BOLD_ITALIC) }
    private val sansNormal: Typeface by lazy { Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL) }
    private val sansBold: Typeface by lazy { Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD) }

    private fun makePaint(
        fontSizePx: Float,
        colorArgb: Int,
        italic: Boolean,
        bold: Boolean,
        sansSerif: Boolean = false,
        forceBold: Boolean = false
    ): Paint {
        val effBold = bold || forceBold
        return Paint().apply {
            isAntiAlias = true
            color = colorArgb
            textSize = fontSizePx
            typeface = if (sansSerif) {
                if (effBold) sansBold else sansNormal
            } else {
                when {
                    effBold && italic -> serifBoldItalic
                    effBold -> serifBold
                    italic -> serifItalic
                    else -> serifNormal
                }
            }
        }
    }

    fun measure(
        node: LatexNode,
        fontSizePx: Float,
        sansSerif: Boolean = false,
        forceBold: Boolean = false
    ): LatexMetrics {
        val baseAscent = fontSizePx * 0.78f
        val baseDescent = fontSizePx * 0.24f
        return when (node) {
            is LatexNode.Space -> LatexMetrics(node.em * fontSizePx, 0f, 0f)
            is LatexNode.Atom -> {
                if (node.text.isEmpty()) return LatexMetrics(0f, baseAscent, baseDescent)
                val p = makePaint(fontSizePx, 0xFF000000.toInt(), node.italic, node.bold, sansSerif, forceBold)
                val w = p.measureText(node.text)
                val fm = p.fontMetrics
                LatexMetrics(w, -fm.ascent, fm.descent)
            }
            is LatexNode.Seq -> {
                var w = 0f; var asc = baseAscent * 0.6f; var desc = baseDescent * 0.6f
                for (item in node.items) {
                    val m = measure(item, fontSizePx, sansSerif, forceBold)
                    w += m.width
                    asc = max(asc, m.ascent)
                    desc = max(desc, m.descent)
                }
                LatexMetrics(w, asc, desc)
            }
            is LatexNode.Frac -> {
                val childSize = fontSizePx * 0.78f
                val nm = measure(node.num, childSize, sansSerif, forceBold)
                val dm = measure(node.den, childSize, sansSerif, forceBold)
                val padX = fontSizePx * 0.20f
                val gap = fontSizePx * 0.12f
                val axis = fontSizePx * 0.28f
                val w = max(nm.width, dm.width) + padX * 2
                val asc = axis + gap + nm.height
                val desc = max(baseDescent, dm.height + gap - axis)
                LatexMetrics(w, asc, desc)
            }
            is LatexNode.Sqrt -> {
                val bm = measure(node.body, fontSizePx, sansSerif, forceBold)
                val idxW = node.index?.let { measure(it, fontSizePx * 0.58f, sansSerif, forceBold).width + fontSizePx * 0.08f } ?: 0f
                val hookW = fontSizePx * 0.55f
                val padTop = fontSizePx * 0.18f
                LatexMetrics(idxW + hookW + bm.width + fontSizePx * 0.12f, bm.ascent + padTop, bm.descent)
            }
            is LatexNode.Script -> {
                val bm = measure(node.base, fontSizePx, sansSerif, forceBold)
                val sSize = fontSizePx * 0.66f
                val supM = node.sup?.let { measure(it, sSize, sansSerif, forceBold) }
                val subM = node.sub?.let { measure(it, sSize, sansSerif, forceBold) }
                val sW = max(supM?.width ?: 0f, subM?.width ?: 0f)
                val supShift = max(bm.ascent * 0.44f, fontSizePx * 0.36f)
                val asc = max(bm.ascent, (supM?.let { supShift + it.ascent } ?: 0f))
                val desc = max(bm.descent, (subM?.let { fontSizePx * 0.22f + it.descent } ?: 0f))
                LatexMetrics(bm.width + sW + fontSizePx * 0.04f, asc, desc)
            }
            is LatexNode.BigOp -> {
                val opSize = if (node.symbol == "lim") fontSizePx else fontSizePx * 1.45f
                val opM = measure(LatexNode.Atom(node.symbol, italic = false), opSize, sansSerif, forceBold)
                val limSize = fontSizePx * 0.62f
                val loM = node.lower?.let { measure(it, limSize, sansSerif, forceBold) }
                val upM = node.upper?.let { measure(it, limSize, sansSerif, forceBold) }
                val w = max(opM.width, max(loM?.width ?: 0f, upM?.width ?: 0f)) + fontSizePx * 0.16f
                val asc = opM.ascent + (upM?.let { it.height + fontSizePx * 0.06f } ?: 0f)
                val desc = opM.descent + (loM?.let { it.height + fontSizePx * 0.06f } ?: 0f)
                LatexMetrics(w, asc, desc)
            }
            is LatexNode.Delim -> {
                val bm = measure(node.body, fontSizePx, sansSerif, forceBold)
                val dW = (if (node.left.isNotEmpty()) fontSizePx * 0.36f else 0f) +
                    (if (node.right.isNotEmpty()) fontSizePx * 0.36f else 0f)
                LatexMetrics(bm.width + dW, bm.ascent + fontSizePx * 0.08f, bm.descent + fontSizePx * 0.08f)
            }
            is LatexNode.Matrix -> {
                val cellSize = fontSizePx * 0.85f
                val colCount = node.rows.maxOfOrNull { it.size } ?: 0
                val colWidths = FloatArray(colCount)
                val rowHeights = FloatArray(node.rows.size)
                node.rows.forEachIndexed { r, row ->
                    var maxH = cellSize * 1.15f
                    row.forEachIndexed { c, cell ->
                        val cm = measure(cell, cellSize, sansSerif, forceBold)
                        colWidths[c] = max(colWidths[c], cm.width)
                        maxH = max(maxH, cm.height)
                    }
                    rowHeights[r] = maxH
                }
                val colGap = fontSizePx * 0.55f
                val rowGap = fontSizePx * 0.25f
                val totalW = colWidths.sum() + max(0, colCount - 1) * colGap + fontSizePx * 0.9f
                val totalH = rowHeights.sum() + max(0, node.rows.size - 1) * rowGap
                LatexMetrics(totalW, totalH * 0.5f + fontSizePx * 0.26f, max(baseDescent, totalH * 0.5f - fontSizePx * 0.26f))
            }
        }
    }

    fun DrawScope.drawLatex(
        latex: String,
        origin: Offset,
        fontSizePx: Float,
        color: Color,
        haloColor: Color? = Color.White,
        sansSerif: Boolean = false,
        forceBold: Boolean = false
    ): LatexMetrics {
        val ast = LatexParser.parseCached(latex)
        return drawAst(ast, origin, fontSizePx, color, haloColor, sansSerif, forceBold)
    }

    fun DrawScope.drawAst(
        ast: LatexNode,
        origin: Offset,
        fontSizePx: Float,
        color: Color,
        haloColor: Color? = Color.White,
        sansSerif: Boolean = false,
        forceBold: Boolean = false
    ): LatexMetrics {
        val metrics = measure(ast, fontSizePx, sansSerif, forceBold)
        drawNode(ast, origin.x, origin.y, fontSizePx, color, haloColor, sansSerif, forceBold)
        return metrics
    }

    private fun DrawScope.drawNode(
        node: LatexNode,
        x: Float,
        baselineY: Float,
        fontSizePx: Float,
        color: Color,
        haloColor: Color?,
        sansSerif: Boolean = false,
        forceBold: Boolean = false
    ): Float {
        val strokeW = max(1.1f, fontSizePx * 0.062f)
        when (node) {
            is LatexNode.Space -> return node.em * fontSizePx
            is LatexNode.Atom -> {
                if (node.text.isEmpty()) return 0f
                val p = makePaint(fontSizePx, color.toArgb(), node.italic, node.bold, sansSerif, forceBold)
                drawIntoCanvas { canvas ->
                    if (haloColor != null) {
                        val halo = Paint(p).apply {
                            this.color = haloColor.copy(alpha = 0.88f).toArgb()
                            style = Paint.Style.STROKE
                            strokeWidth = max(2.8f, fontSizePx * 0.16f)
                            strokeJoin = Paint.Join.ROUND
                        }
                        canvas.nativeCanvas.drawText(node.text, x, baselineY, halo)
                    }
                    canvas.nativeCanvas.drawText(node.text, x, baselineY, p)
                }
                return p.measureText(node.text)
            }
            is LatexNode.Seq -> {
                var cx = x
                for (item in node.items) {
                    cx += drawNode(item, cx, baselineY, fontSizePx, color, haloColor, sansSerif, forceBold)
                }
                return cx - x
            }
            is LatexNode.Frac -> {
                val childSize = fontSizePx * 0.78f
                val nm = measure(node.num, childSize, sansSerif, forceBold)
                val dm = measure(node.den, childSize, sansSerif, forceBold)
                val padX = fontSizePx * 0.20f
                val gap = fontSizePx * 0.12f
                val axisY = baselineY - fontSizePx * 0.28f
                val totalW = max(nm.width, dm.width) + padX * 2

                val numX = x + (totalW - nm.width) * 0.5f
                val numBaseY = axisY - gap - nm.descent
                drawNode(node.num, numX, numBaseY, childSize, color, haloColor, sansSerif, forceBold)

                if (haloColor != null) {
                    drawLine(
                        haloColor.copy(alpha = 0.85f),
                        Offset(x + padX * 0.3f, axisY),
                        Offset(x + totalW - padX * 0.3f, axisY),
                        strokeWidth = strokeW + 2.5f,
                        cap = StrokeCap.Round
                    )
                }
                drawLine(
                    color,
                    Offset(x + padX * 0.4f, axisY),
                    Offset(x + totalW - padX * 0.4f, axisY),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round
                )

                val denX = x + (totalW - dm.width) * 0.5f
                val denBaseY = axisY + gap + dm.ascent
                drawNode(node.den, denX, denBaseY, childSize, color, haloColor, sansSerif, forceBold)
                return totalW
            }
            is LatexNode.Sqrt -> {
                val bm = measure(node.body, fontSizePx, sansSerif, forceBold)
                val idxSize = fontSizePx * 0.58f
                val idxW = node.index?.let { measure(it, idxSize, sansSerif, forceBold).width + fontSizePx * 0.08f } ?: 0f
                val hookW = fontSizePx * 0.55f
                val topY = baselineY - bm.ascent - fontSizePx * 0.14f
                val botY = baselineY + bm.descent * 0.5f

                node.index?.let { idxNode ->
                    drawNode(idxNode, x, topY + (botY - topY) * 0.45f, idxSize, color, haloColor, sansSerif, forceBold)
                }

                val rx = x + idxW
                val pts = listOf(
                    Offset(rx + hookW * 0.05f, baselineY - bm.ascent * 0.35f),
                    Offset(rx + hookW * 0.26f, baselineY - bm.ascent * 0.42f),
                    Offset(rx + hookW * 0.52f, botY),
                    Offset(rx + hookW * 0.92f, topY),
                    Offset(rx + hookW + bm.width + fontSizePx * 0.08f, topY)
                )
                for (i in 0 until pts.lastIndex) {
                    if (haloColor != null) {
                        drawLine(haloColor.copy(alpha = 0.85f), pts[i], pts[i + 1], strokeWidth = strokeW + 2.4f, cap = StrokeCap.Round)
                    }
                    drawLine(color, pts[i], pts[i + 1], strokeWidth = strokeW, cap = StrokeCap.Round)
                }
                drawNode(node.body, rx + hookW, baselineY, fontSizePx, color, haloColor, sansSerif, forceBold)
                return idxW + hookW + bm.width + fontSizePx * 0.12f
            }
            is LatexNode.Script -> {
                val bm = measure(node.base, fontSizePx, sansSerif, forceBold)
                val bw = drawNode(node.base, x, baselineY, fontSizePx, color, haloColor, sansSerif, forceBold)
                val sSize = fontSizePx * 0.66f
                val supShift = max(bm.ascent * 0.44f, fontSizePx * 0.36f)
                var maxSw = 0f
                node.sup?.let { supNode ->
                    val w = drawNode(supNode, x + bw + fontSizePx * 0.03f, baselineY - supShift, sSize, color, haloColor, sansSerif, forceBold)
                    maxSw = max(maxSw, w)
                }
                node.sub?.let { subNode ->
                    val w = drawNode(subNode, x + bw + fontSizePx * 0.03f, baselineY + fontSizePx * 0.22f, sSize, color, haloColor, sansSerif, forceBold)
                    maxSw = max(maxSw, w)
                }
                return bw + maxSw + fontSizePx * 0.04f
            }
            is LatexNode.BigOp -> {
                val opSize = if (node.symbol == "lim") fontSizePx else fontSizePx * 1.45f
                val opM = measure(LatexNode.Atom(node.symbol, italic = false), opSize, sansSerif, forceBold)
                val limSize = fontSizePx * 0.62f
                val loM = node.lower?.let { measure(it, limSize, sansSerif, forceBold) }
                val upM = node.upper?.let { measure(it, limSize, sansSerif, forceBold) }
                val totalW = max(opM.width, max(loM?.width ?: 0f, upM?.width ?: 0f)) + fontSizePx * 0.16f
                val opX = x + (totalW - opM.width) * 0.5f
                val opBaseline = baselineY + (opSize - fontSizePx) * 0.18f
                drawNode(LatexNode.Atom(node.symbol, italic = false), opX, opBaseline, opSize, color, haloColor, sansSerif, forceBold)
                node.upper?.let { up ->
                    val um = upM!!
                    drawNode(up, x + (totalW - um.width) * 0.5f, opBaseline - opM.ascent - um.descent - fontSizePx * 0.02f, limSize, color, haloColor, sansSerif, forceBold)
                }
                node.lower?.let { lo ->
                    val lm = loM!!
                    drawNode(lo, x + (totalW - lm.width) * 0.5f, opBaseline + opM.descent + lm.ascent + fontSizePx * 0.04f, limSize, color, haloColor, sansSerif, forceBold)
                }
                return totalW
            }
            is LatexNode.Delim -> {
                val bm = measure(node.body, fontSizePx, sansSerif, forceBold)
                val topY = baselineY - bm.ascent - fontSizePx * 0.05f
                val botY = baselineY + bm.descent + fontSizePx * 0.05f
                var cx = x
                if (node.left.isNotEmpty()) {
                    drawTallDelimiter(node.left, cx, topY, botY, fontSizePx * 0.32f, color, strokeW)
                    cx += fontSizePx * 0.36f
                }
                cx += drawNode(node.body, cx, baselineY, fontSizePx, color, haloColor, sansSerif, forceBold)
                if (node.right.isNotEmpty()) {
                    drawTallDelimiter(node.right, cx, topY, botY, fontSizePx * 0.32f, color, strokeW)
                    cx += fontSizePx * 0.36f
                }
                return cx - x
            }
            is LatexNode.Matrix -> {
                val cellSize = fontSizePx * 0.85f
                val colCount = node.rows.maxOfOrNull { it.size } ?: 0
                val colWidths = FloatArray(colCount)
                val rowHeights = FloatArray(node.rows.size)
                val rowAscents = FloatArray(node.rows.size)
                node.rows.forEachIndexed { r, row ->
                    var maxH = cellSize * 1.15f
                    var maxA = cellSize * 0.78f
                    row.forEachIndexed { c, cell ->
                        val cm = measure(cell, cellSize, sansSerif, forceBold)
                        colWidths[c] = max(colWidths[c], cm.width)
                        maxH = max(maxH, cm.height)
                        maxA = max(maxA, cm.ascent)
                    }
                    rowHeights[r] = maxH
                    rowAscents[r] = maxA
                }
                val colGap = fontSizePx * 0.55f
                val rowGap = fontSizePx * 0.25f
                val contentW = colWidths.sum() + max(0, colCount - 1) * colGap
                val totalH = rowHeights.sum() + max(0, node.rows.size - 1) * rowGap
                val centerY = baselineY - fontSizePx * 0.28f
                val topY = centerY - totalH * 0.5f
                val botY = centerY + totalH * 0.5f

                var cx = x
                if (node.left.isNotEmpty()) {
                    drawTallDelimiter(node.left, cx, topY - 4f, botY + 4f, fontSizePx * 0.38f, color, strokeW)
                }
                cx += fontSizePx * 0.45f
                var cy = topY
                node.rows.forEachIndexed { r, row ->
                    var colX = cx
                    row.forEachIndexed { c, cell ->
                        val cm = measure(cell, cellSize, sansSerif, forceBold)
                        val offsetX = (colWidths[c] - cm.width) * 0.5f
                        drawNode(cell, colX + offsetX, cy + rowAscents[r], cellSize, color, haloColor, sansSerif, forceBold)
                        colX += colWidths[c] + colGap
                    }
                    cy += rowHeights[r] + rowGap
                }
                val endX = cx + contentW + fontSizePx * 0.08f
                if (node.right.isNotEmpty()) {
                    drawTallDelimiter(node.right, endX, topY - 4f, botY + 4f, fontSizePx * 0.38f, color, strokeW)
                }
                return contentW + fontSizePx * 0.9f
            }
        }
    }

    private fun DrawScope.drawTallDelimiter(
        delim: String,
        x: Float,
        topY: Float,
        botY: Float,
        width: Float,
        color: Color,
        strokeW: Float
    ) {
        val h = (botY - topY).coerceAtLeast(12f)
        val path = androidx.compose.ui.graphics.Path()
        when (delim) {
            "(" -> {
                path.moveTo(x + width * 0.85f, topY)
                path.quadraticTo(x - width * 0.1f, (topY + botY) * 0.5f, x + width * 0.85f, botY)
                drawPath(path, color, style = androidx.compose.ui.graphics.drawscope.Stroke(strokeW, cap = StrokeCap.Round))
            }
            ")" -> {
                path.moveTo(x + width * 0.15f, topY)
                path.quadraticTo(x + width * 1.1f, (topY + botY) * 0.5f, x + width * 0.15f, botY)
                drawPath(path, color, style = androidx.compose.ui.graphics.drawscope.Stroke(strokeW, cap = StrokeCap.Round))
            }
            "[" -> {
                path.moveTo(x + width * 0.85f, topY)
                path.lineTo(x + width * 0.25f, topY)
                path.lineTo(x + width * 0.25f, botY)
                path.lineTo(x + width * 0.85f, botY)
                drawPath(path, color, style = androidx.compose.ui.graphics.drawscope.Stroke(strokeW, cap = StrokeCap.Square, join = StrokeJoin.Miter))
            }
            "]" -> {
                path.moveTo(x + width * 0.15f, topY)
                path.lineTo(x + width * 0.75f, topY)
                path.lineTo(x + width * 0.75f, botY)
                path.lineTo(x + width * 0.15f, botY)
                drawPath(path, color, style = androidx.compose.ui.graphics.drawscope.Stroke(strokeW, cap = StrokeCap.Square, join = StrokeJoin.Miter))
            }
            "{" -> {
                val midY = (topY + botY) * 0.5f
                path.moveTo(x + width * 0.85f, topY)
                path.quadraticTo(x + width * 0.35f, topY, x + width * 0.45f, midY - h * 0.08f)
                path.lineTo(x + width * 0.1f, midY)
                path.lineTo(x + width * 0.45f, midY + h * 0.08f)
                path.quadraticTo(x + width * 0.35f, botY, x + width * 0.85f, botY)
                drawPath(path, color, style = androidx.compose.ui.graphics.drawscope.Stroke(strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            "}" -> {
                val midY = (topY + botY) * 0.5f
                path.moveTo(x + width * 0.15f, topY)
                path.quadraticTo(x + width * 0.65f, topY, x + width * 0.55f, midY - h * 0.08f)
                path.lineTo(x + width * 0.9f, midY)
                path.lineTo(x + width * 0.55f, midY + h * 0.08f)
                path.quadraticTo(x + width * 0.65f, botY, x + width * 0.15f, botY)
                drawPath(path, color, style = androidx.compose.ui.graphics.drawscope.Stroke(strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            "|" -> {
                drawLine(color, Offset(x + width * 0.5f, topY), Offset(x + width * 0.5f, botY), strokeWidth = strokeW)
            }
            "‖" -> {
                drawLine(color, Offset(x + width * 0.32f, topY), Offset(x + width * 0.32f, botY), strokeWidth = strokeW)
                drawLine(color, Offset(x + width * 0.68f, topY), Offset(x + width * 0.68f, botY), strokeWidth = strokeW)
            }
            else -> {
                val p = makePaint(min(h * 0.85f, 44f), color.toArgb(), italic = false, bold = false)
                drawIntoCanvas { it.nativeCanvas.drawText(delim, x, botY - h * 0.15f, p) }
            }
        }
    }
}

/**
 * Lightweight Compose inline LaTeX renderer for Algebra View rows, Construction Protocol (timeline),
 * and dialogs. Uses cached AST parsing and smoothly scales down only when an expression exceeds
 * its available horizontal container width so formulas never clip awkwardly.
 */
@Composable
fun InlineLatexMath(
    latex: String,
    modifier: Modifier = Modifier,
    fontSizeSp: Float = 13f,
    color: Color = Color(0xFF1A1A1A),
    singleLineFit: Boolean = true,
    sansSerif: Boolean = false,
    forceBold: Boolean = false
) {
    val density = LocalDensity.current
    val baseFontPx = with(density) { fontSizeSp.sp.toPx() }
    val ast = remember(latex) { LatexParser.parseCached(latex) }
    val rawMetrics = remember(ast, baseFontPx, sansSerif, forceBold) {
        LatexRenderer.measure(ast, baseFontPx, sansSerif = sansSerif, forceBold = forceBold)
    }

    BoxWithConstraints(
        modifier = modifier
            .clipToBounds()
            .semantics { contentDescription = latex }
    ) {
        val maxWpx = if (constraints.hasBoundedWidth) constraints.maxWidth.toFloat() else Float.POSITIVE_INFINITY
        val fitScale = if (singleLineFit && maxWpx.isFinite() && rawMetrics.width > maxWpx && rawMetrics.width > 1f) {
            ((maxWpx - 4f) / rawMetrics.width).coerceIn(0.84f, 1f)
        } else {
            1f
        }
        val effFontPx = baseFontPx * fitScale
        val effMetrics = remember(ast, effFontPx, sansSerif, forceBold) {
            if (fitScale == 1f) rawMetrics else LatexRenderer.measure(ast, effFontPx, sansSerif = sansSerif, forceBold = forceBold)
        }
        val fullContentWpx = (effMetrics.width + 8f).coerceAtLeast(4f)
        val needsHScroll = maxWpx.isFinite() && fullContentWpx > maxWpx
        val canvasWdp = with(density) { fullContentWpx.toDp() }
        val canvasHdp = with(density) {
            (effMetrics.height + 4f).coerceAtLeast(baseFontPx * 1.24f).toDp()
        }

        Box(
            modifier = if (needsHScroll) {
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
            } else {
                Modifier
            }
        ) {
            Canvas(modifier = Modifier.size(width = canvasWdp, height = canvasHdp)) {
                val baseY = (size.height + effMetrics.ascent - effMetrics.descent) * 0.5f
                with(LatexRenderer) {
                    drawAst(
                        ast = ast,
                        origin = Offset(1f, baseY),
                        fontSizePx = effFontPx,
                        color = color,
                        haloColor = null,
                        sansSerif = sansSerif,
                        forceBold = forceBold
                    )
                }
            }
        }
    }
}

@Composable
fun LatexPreviewBox(
    latex: String,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
            .background(Color.White, RoundedCornerShape(3.dp))
            .border(1.dp, Color(0xFFBDBDBD), RoundedCornerShape(3.dp))
    ) {
        val trimmed = latex.trim()
        if (trimmed.isNotEmpty()) {
            val fontSize = 18.dp.toPx()
            val ast = LatexParser.parseCached(trimmed)
            val m = LatexRenderer.measure(ast, fontSize)
            val scale = if (m.width > size.width - 16f && m.width > 1f) {
                ((size.width - 16f) / m.width).coerceIn(0.55f, 1f)
            } else 1f
            val effSize = fontSize * scale
            val effM = if (scale == 1f) m else LatexRenderer.measure(ast, effSize)
            val startX = ((size.width - effM.width) * 0.5f).coerceAtLeast(8f)
            val baseY = (size.height + effM.ascent - effM.descent) * 0.5f
            with(LatexRenderer) {
                drawAst(ast, Offset(startX, baseY), effSize, Color(0xFF111111), haloColor = null)
            }
        }
    }
}
