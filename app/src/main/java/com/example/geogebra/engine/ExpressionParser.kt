package com.example.geogebra.engine

import kotlin.math.*

/**
 * Recursive-descent mathematical expression evaluator supporting:
 * - arithmetic (+, -, *, /, ^, unary +/-) and implicit multiplication (2x, 3sin(x), (x+1)(x-1))
 * - comparisons (<, <=, >, >=, ==, !=) and boolean ops (&&, ||, !, ∧, ∨)
 * - constants (pi, π, e, deg/°)
 * - standard math functions (sin, cos, tan, asin, acos, atan, sinh, cosh, tanh, sqrt, abs, ln, log, exp, floor, ceil, round, min, max, sign, if)
 * - variable and function resolution from the GeoGebra Kernel symbol table
 */
object ExpressionParser {

    fun evaluate(
        expr: String,
        variables: Map<String, Double> = emptyMap(),
        objectLookup: (String, String) -> Double? = { _, _ -> null },
        useDegreesForTrig: Boolean = false
    ): Double {
        val cleaned = preprocess(expr)
        if (cleaned.isBlank()) return Double.NaN
        return try {
            val tokens = tokenize(cleaned)
            if (tokens.isEmpty()) return Double.NaN
            val parser = Parser(tokens, variables, objectLookup, useDegreesForTrig)
            val result = parser.parseOr()
            result
        } catch (_: Exception) {
            Double.NaN
        }
    }

    fun evaluateBoolean(
        expr: String,
        variables: Map<String, Double> = emptyMap(),
        objectLookup: (String, String) -> Double? = { _, _ -> null }
    ): Boolean {
        val trimmed = expr.trim()
        if (trimmed.isBlank()) return true
        if (trimmed.equals("true", ignoreCase = true)) return true
        if (trimmed.equals("false", ignoreCase = true)) return false
        val v = evaluate(trimmed, variables, objectLookup)
        return v.isFinite() && abs(v) > 1e-9
    }

    private fun preprocess(raw: String): String {
        return raw.trim()
            .replace("−", "-")
            .replace("×", "*")
            .replace("·", "*")
            .replace("÷", "/")
            .replace("²", "^2")
            .replace("³", "^3")
            .replace("√", "sqrt")
            .replace("π", "pi")
            .replace("≤", "<=")
            .replace("≥", ">=")
            .replace("≠", "!=")
            .replace("∧", "&&")
            .replace("∨", "||")
            .replace("°", "*(pi/180)")
    }

    private enum class TokType { NUM, ID, OP, LPAREN, RPAREN, COMMA }
    private data class Token(val type: TokType, val text: String)

    private fun tokenize(s: String): List<Token> {
        val raw = mutableListOf<Token>()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            when {
                c.isWhitespace() -> i++
                c.isDigit() || (c == '.' && i + 1 < s.length && s[i + 1].isDigit()) -> {
                    val start = i
                    while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
                    if (i < s.length && (s[i] == 'E' || s[i] == 'e') &&
                        i + 1 < s.length && (s[i + 1].isDigit() || s[i + 1] == '+' || s[i + 1] == '-')
                    ) {
                        i++
                        if (i < s.length && (s[i] == '+' || s[i] == '-')) i++
                        while (i < s.length && s[i].isDigit()) i++
                    }
                    raw.add(Token(TokType.NUM, s.substring(start, i)))
                }
                c.isLetter() || c == '_' || c in "αβγδεθλμσφω" -> {
                    val start = i
                    while (i < s.length && (s[i].isLetterOrDigit() || s[i] == '_' || s[i] == '\'' || s[i] in "αβγδεθλμσφω")) i++
                    raw.add(Token(TokType.ID, s.substring(start, i)))
                }
                c == '(' -> { raw.add(Token(TokType.LPAREN, "(")); i++ }
                c == ')' -> { raw.add(Token(TokType.RPAREN, ")")); i++ }
                c == ',' -> { raw.add(Token(TokType.COMMA, ",")); i++ }
                i + 1 < s.length && s.substring(i, i + 2) in setOf("<=", ">=", "==", "!=", "&&", "||") -> {
                    raw.add(Token(TokType.OP, s.substring(i, i + 2)))
                    i += 2
                }
                c in "+-*/^<>!=" -> {
                    raw.add(Token(TokType.OP, c.toString()))
                    i++
                }
                else -> i++
            }
        }
        // Insert implicit multiplication where appropriate: NUM ID, NUM (, ) (, ) ID, ) NUM, and non-function ID followed by ID
        val knownFuncs = setOf(
            "sin", "cos", "tan", "sec", "csc", "cot",
            "asin", "arcsin", "acos", "arccos", "atan", "arctan", "acot", "atan2",
            "sinh", "cosh", "tanh", "asinh", "acosh", "atanh",
            "sqrt", "cbrt", "nroot", "abs", "ln", "log", "log10", "lg", "log2", "ld", "exp",
            "floor", "ceil", "round", "sign", "sgn", "min", "max", "if",
            "mod", "gcd", "lcm", "ncr", "npr", "factorial", "isprime", "random", "randbetween"
        )
        val result = mutableListOf<Token>()
        for (idx in raw.indices) {
            val cur = raw[idx]
            if (idx > 0) {
                val prev = raw[idx - 1]
                val needsMul =
                    (prev.type == TokType.NUM && (cur.type == TokType.ID || cur.type == TokType.LPAREN)) ||
                    (prev.type == TokType.RPAREN && (cur.type == TokType.LPAREN || cur.type == TokType.ID || cur.type == TokType.NUM)) ||
                    (prev.type == TokType.ID && cur.type == TokType.ID && prev.text.lowercase() !in knownFuncs)
                if (needsMul) {
                    result.add(Token(TokType.OP, "*"))
                }
            }
            result.add(cur)
        }
        return result
    }

    private class Parser(
        private val tokens: List<Token>,
        private val variables: Map<String, Double>,
        private val objectLookup: (String, String) -> Double?,
        private val useDegreesForTrig: Boolean
    ) {
        private var pos = 0

        private fun peek(): Token? = tokens.getOrNull(pos)
        private fun consume(): Token = tokens[pos++]
        private fun matchOp(op: String): Boolean {
            if (peek()?.type == TokType.OP && peek()?.text == op) {
                pos++
                return true
            }
            return false
        }

        fun parseOr(): Double {
            var left = parseAnd()
            while (matchOp("||")) {
                val right = parseAnd()
                left = if (left != 0.0 || right != 0.0) 1.0 else 0.0
            }
            return left
        }

        private fun parseAnd(): Double {
            var left = parseComparison()
            while (matchOp("&&")) {
                val right = parseComparison()
                left = if (left != 0.0 && right != 0.0) 1.0 else 0.0
            }
            return left
        }

        private fun parseComparison(): Double {
            var left = parseAddSub()
            while (true) {
                val t = peek()
                if (t?.type == TokType.OP && t.text in setOf("<", "<=", ">", ">=", "==", "=", "!=")) {
                    consume()
                    val right = parseAddSub()
                    left = when (t.text) {
                        "<" -> if (left < right) 1.0 else 0.0
                        "<=" -> if (left <= right) 1.0 else 0.0
                        ">" -> if (left > right) 1.0 else 0.0
                        ">=" -> if (left >= right) 1.0 else 0.0
                        "==", "=" -> if (abs(left - right) < 1e-9) 1.0 else 0.0
                        "!=" -> if (abs(left - right) >= 1e-9) 1.0 else 0.0
                        else -> 0.0
                    }
                } else break
            }
            return left
        }

        private fun parseAddSub(): Double {
            var left = parseMulDiv()
            while (true) {
                when {
                    matchOp("+") -> left += parseMulDiv()
                    matchOp("-") -> left -= parseMulDiv()
                    else -> return left
                }
            }
        }

        private fun parseMulDiv(): Double {
            var left = parseUnary()
            while (true) {
                when {
                    matchOp("*") -> left *= parseUnary()
                    matchOp("/") -> left /= parseUnary()
                    else -> return left
                }
            }
        }

        private fun parseUnary(): Double {
            if (matchOp("+")) return parseUnary()
            if (matchOp("-")) return -parseUnary()
            if (matchOp("!")) return if (parseUnary() == 0.0) 1.0 else 0.0
            return parsePower()
        }

        private fun parsePower(): Double {
            val base = parsePostfix()
            return if (matchOp("^")) {
                val exp = parseUnary()
                base.pow(exp)
            } else base
        }

        private fun parsePostfix(): Double {
            var v = parsePrimary()
            while (matchOp("!")) {
                v = computeFactorial(v)
            }
            return v
        }

        private fun parsePrimary(): Double {
            val t = peek() ?: return Double.NaN
            return when (t.type) {
                TokType.NUM -> {
                    consume()
                    t.text.toDoubleOrNull() ?: Double.NaN
                }
                TokType.LPAREN -> {
                    consume()
                    val v = parseOr()
                    if (peek()?.type == TokType.RPAREN) consume()
                    v
                }
                TokType.ID -> {
                    consume()
                    val name = t.text
                    if (peek()?.type == TokType.LPAREN) {
                        consume() // '('
                        // Special case for object functions like x(A), y(A), Length(s), Area(p), Radius(c), Slope(l)
                        val lower = name.lowercase()
                        if (lower in setOf("x", "y", "length", "area", "radius", "slope", "perimeter") &&
                            peek()?.type == TokType.ID &&
                            tokens.getOrNull(pos + 1)?.type == TokType.RPAREN
                        ) {
                            val objName = consume().text
                            consume() // ')'
                            objectLookup(lower, objName)?.let { return it }
                            // Fallback if x(var) wasn't an object: treat x as variable * (objName)
                            if (lower == "x" && variables.containsKey("x")) {
                                return (variables["x"] ?: Double.NaN) * (variables[objName] ?: Double.NaN)
                            }
                            return Double.NaN
                        }
                        // Special case for internal __deriv(fname, order, x) or __integ(fname, x)
                        if ((lower == "__deriv" || lower == "__integ") && peek()?.type == TokType.ID) {
                            val fnName = consume().text
                            val restArgs = mutableListOf<Double>()
                            while (peek()?.type == TokType.COMMA) {
                                consume()
                                restArgs.add(parseOr())
                            }
                            if (peek()?.type == TokType.RPAREN) consume()
                            return if (lower == "__deriv") {
                                val order = restArgs.getOrNull(0)?.roundToInt()?.coerceIn(1, 4) ?: 1
                                val xArg = restArgs.getOrNull(1) ?: (variables["x"] ?: Double.NaN)
                                objectLookup("deriv:$order:$fnName", xArg.toString()) ?: Double.NaN
                            } else {
                                val xArg = restArgs.getOrNull(0) ?: (variables["x"] ?: Double.NaN)
                                objectLookup("integ:$fnName", xArg.toString()) ?: Double.NaN
                            }
                        }
                        val args = mutableListOf<Double>()
                        if (peek()?.type != TokType.RPAREN) {
                            args.add(parseOr())
                            while (peek()?.type == TokType.COMMA) {
                                consume()
                                args.add(parseOr())
                            }
                        }
                        if (peek()?.type == TokType.RPAREN) consume()
                        evalFunction(name, args)
                    } else {
                        resolveVariable(name)
                    }
                }
                else -> {
                    consume()
                    Double.NaN
                }
            }
        }

        private fun resolveVariable(name: String): Double {
            variables[name]?.let { return it }
            return when (name.lowercase()) {
                "pi" -> PI
                "e" -> E
                "deg" -> PI / 180.0
                "true" -> 1.0
                "false" -> 0.0
                else -> variables[name.lowercase()] ?: Double.NaN
            }
        }

        private fun evalFunction(name: String, args: List<Double>): Double {
            val a0 = args.getOrNull(0) ?: Double.NaN
            val a1 = args.getOrNull(1) ?: Double.NaN
            val a2 = args.getOrNull(2) ?: Double.NaN
            val rad = if (useDegreesForTrig) Math.toRadians(a0) else a0
            return when (name.lowercase()) {
                "sin" -> sin(rad)
                "cos" -> cos(rad)
                "tan" -> tan(rad)
                "sec" -> 1.0 / cos(rad)
                "csc", "cosec" -> 1.0 / sin(rad)
                "cot" -> 1.0 / tan(rad)
                "asin", "arcsin" -> asin(a0)
                "acos", "arccos" -> acos(a0)
                "atan", "arctan" -> atan(a0)
                "acot", "arccot" -> PI / 2.0 - atan(a0)
                "atan2" -> atan2(a0, a1)
                "sinh" -> sinh(a0)
                "cosh" -> cosh(a0)
                "tanh" -> tanh(a0)
                "asinh", "arcsinh" -> asinh(a0)
                "acosh", "arccosh" -> acosh(a0)
                "atanh", "arctanh" -> atanh(a0)
                "sqrt" -> sqrt(a0)
                "cbrt" -> cbrt(a0)
                "nroot" -> if (a1 != 0.0) a0.pow(1.0 / a1) else Double.NaN
                "abs" -> abs(a0)
                "ln" -> ln(a0)
                "log", "log10", "lg" -> log10(a0)
                "log2", "ld" -> log2(a0)
                "exp" -> exp(a0)
                "floor" -> floor(a0)
                "ceil" -> ceil(a0)
                "round" -> round(a0)
                "sign", "sgn" -> sign(a0)
                "min" -> if (args.isEmpty()) Double.NaN else args.min()
                "max" -> if (args.isEmpty()) Double.NaN else args.max()
                "mod" -> if (a1 != 0.0) ((a0 % a1) + a1) % a1 else Double.NaN
                "gcd" -> computeGcd(a0.roundToLong(), a1.roundToLong()).toDouble()
                "lcm" -> {
                    val x = abs(a0.roundToLong()); val y = abs(a1.roundToLong())
                    val g = computeGcd(x, y)
                    if (g == 0L) 0.0 else (x / g * y).toDouble()
                }
                "ncr", "binomialcoefficient" -> computeNcr(a0.roundToInt(), a1.roundToInt())
                "npr" -> computeNpr(a0.roundToInt(), a1.roundToInt())
                "factorial" -> computeFactorial(a0)
                "isprime" -> if (isPrimeNumber(a0.roundToLong())) 1.0 else 0.0
                "random" -> Math.random()
                "randbetween", "randombetween" -> {
                    val lo = min(a0, a1).roundToInt()
                    val hi = max(a0, a1).roundToInt()
                    (lo + floor(Math.random() * (hi - lo + 1))).coerceIn(lo.toDouble(), hi.toDouble())
                }
                "if" -> if (a0 != 0.0 && a0.isFinite()) a1 else a2
                else -> {
                    if (name.endsWith("'")) {
                        val primes = name.takeLastWhile { it == '\'' }.length
                        val base = name.dropLast(primes)
                        objectLookup("deriv:$primes:$base", a0.toString()) ?: Double.NaN
                    } else {
                        // Check if name is a user-defined function f(x) via objectLookup
                        objectLookup("eval:$name", a0.toString()) ?: Double.NaN
                    }
                }
            }
        }
    }

    private fun computeFactorial(v: Double): Double {
        if (!v.isFinite() || v < 0.0) return Double.NaN
        val n = v.roundToInt()
        if (n > 170) return Double.POSITIVE_INFINITY
        var res = 1.0
        for (i in 2..n) res *= i
        return res
    }

    private fun computeGcd(a: Long, b: Long): Long {
        var x = abs(a)
        var y = abs(b)
        while (y != 0L) {
            val t = x % y
            x = y
            y = t
        }
        return x
    }

    private fun computeNcr(n: Int, k: Int): Double {
        if (k < 0 || n < 0 || k > n) return 0.0
        val kk = min(k, n - k)
        var res = 1.0
        for (i in 1..kk) res = res * (n - kk + i) / i
        return round(res)
    }

    private fun computeNpr(n: Int, k: Int): Double {
        if (k < 0 || n < 0 || k > n) return 0.0
        var res = 1.0
        for (i in 0 until k) res *= (n - i)
        return round(res)
    }

    private fun isPrimeNumber(n: Long): Boolean {
        if (n < 2L) return false
        if (n == 2L || n == 3L) return true
        if (n % 2L == 0L || n % 3L == 0L) return false
        var i = 5L
        while (i * i <= n) {
            if (n % i == 0L || n % (i + 2L) == 0L) return false
            i += 6L
        }
        return true
    }

    /** Numerical derivative f'(x) via central difference */
    fun derivative(
        expr: String,
        x: Double,
        variables: Map<String, Double>,
        objectLookup: (String, String) -> Double? = { _, _ -> null }
    ): Double {
        val h = 1e-5
        val f1 = evaluate(expr, variables + ("x" to (x + h)), objectLookup)
        val f0 = evaluate(expr, variables + ("x" to (x - h)), objectLookup)
        return (f1 - f0) / (2 * h)
    }

    /** Composite Simpson's rule numerical integral over [a, b] */
    fun integrate(
        expr: String,
        a: Double,
        b: Double,
        variables: Map<String, Double>,
        n: Int = 200,
        objectLookup: (String, String) -> Double? = { _, _ -> null }
    ): Double {
        if (!a.isFinite() || !b.isFinite()) return Double.NaN
        if (abs(b - a) < 1e-12) return 0.0
        val steps = if (n % 2 == 0) n else n + 1
        val h = (b - a) / steps
        var sum = evaluate(expr, variables + ("x" to a), objectLookup) +
            evaluate(expr, variables + ("x" to b), objectLookup)
        for (i in 1 until steps) {
            val x = a + i * h
            val y = evaluate(expr, variables + ("x" to x), objectLookup)
            if (y.isFinite()) {
                sum += if (i % 2 == 0) 2.0 * y else 4.0 * y
            }
        }
        return sum * h / 3.0
    }

    /** Find real roots of f(x) in [xMin, xMax] via sign-change scanning + Brent/bisection refinement */
    fun findRoots(
        expr: String,
        xMin: Double,
        xMax: Double,
        variables: Map<String, Double>,
        samples: Int = 400,
        objectLookup: (String, String) -> Double? = { _, _ -> null }
    ): List<Double> {
        val roots = mutableListOf<Double>()
        if (xMax <= xMin) return roots
        val step = (xMax - xMin) / samples
        val xs = DoubleArray(samples + 1) { i -> xMin + i * step }
        val ys = DoubleArray(samples + 1) { i -> evaluate(expr, variables + ("x" to xs[i]), objectLookup) }
        if (ys[0].isFinite() && abs(ys[0]) < 1e-9) {
            addUnique(roots, xs[0])
        }
        for (i in 1..samples) {
            val prevX = xs[i - 1]
            val prevY = ys[i - 1]
            val curX = xs[i]
            val curY = ys[i]
            if (prevY.isFinite() && curY.isFinite()) {
                if (abs(curY) < 1e-9) {
                    addUnique(roots, curX)
                } else if (prevY * curY < 0.0) {
                    var lo = prevX
                    var hi = curX
                    var yLo = prevY
                    repeat(42) {
                        val mid = 0.5 * (lo + hi)
                        val yMid = evaluate(expr, variables + ("x" to mid), objectLookup)
                        if (!yMid.isFinite()) return@repeat
                        if (yLo * yMid <= 0.0) {
                            hi = mid
                        } else {
                            lo = mid
                            yLo = yMid
                        }
                    }
                    val r = 0.5 * (lo + hi)
                    val yr = evaluate(expr, variables + ("x" to r), objectLookup)
                    if (yr.isFinite() && abs(yr) < 1e-2) {
                        addUnique(roots, r)
                    }
                }
            }
            // Detect even-multiplicity / tangent roots where |f(x)| has a local minimum touching 0
            if (i in 1 until samples) {
                val yL = ys[i - 1]; val yM = ys[i]; val yR = ys[i + 1]
                if (yL.isFinite() && yM.isFinite() && yR.isFinite() &&
                    abs(yM) <= abs(yL) && abs(yM) <= abs(yR) &&
                    yL * yR > 0.0 && abs(yM) < max(0.35, step * step * 4.0)
                ) {
                    var lo = xs[i - 1]
                    var hi = xs[i + 1]
                    val phi = 0.6180339887498949
                    repeat(40) {
                        val c = hi - (hi - lo) * phi
                        val d = lo + (hi - lo) * phi
                        val fc = abs(evaluate(expr, variables + ("x" to c), objectLookup))
                        val fd = abs(evaluate(expr, variables + ("x" to d), objectLookup))
                        if (!fc.isFinite() || !fd.isFinite()) return@repeat
                        if (fc < fd) hi = d else lo = c
                    }
                    val r = 0.5 * (lo + hi)
                    val yr = evaluate(expr, variables + ("x" to r), objectLookup)
                    if (yr.isFinite() && abs(yr) < 1e-4) {
                        addUnique(roots, r)
                    }
                }
            }
        }
        return roots.sorted()
    }

    /** Find local extrema of f(x) in [xMin, xMax] by finding sign changes in f'(x) */
    fun findExtrema(
        expr: String,
        xMin: Double,
        xMax: Double,
        variables: Map<String, Double>,
        samples: Int = 360,
        objectLookup: (String, String) -> Double? = { _, _ -> null }
    ): List<Pair<Double, Double>> {
        val extrema = mutableListOf<Double>()
        val step = (xMax - xMin) / samples
        var prevX = xMin
        var prevD = derivative(expr, prevX, variables, objectLookup)
        for (i in 1..samples) {
            val curX = xMin + i * step
            val curD = derivative(expr, curX, variables, objectLookup)
            if (prevD.isFinite() && curD.isFinite()) {
                if (abs(curD) < 1e-6) {
                    val yOpt = evaluate(expr, variables + ("x" to curX), objectLookup)
                    if (yOpt.isFinite()) addUnique(extrema, curX)
                } else if (prevD * curD < 0.0) {
                    var lo = prevX
                    var hi = curX
                    var dLo = prevD
                    repeat(35) {
                        val mid = 0.5 * (lo + hi)
                        val dMid = derivative(expr, mid, variables, objectLookup)
                        if (!dMid.isFinite()) return@repeat
                        if (dLo * dMid <= 0.0) hi = mid else { lo = mid; dLo = dMid }
                    }
                    val xOpt = 0.5 * (lo + hi)
                    val yOpt = evaluate(expr, variables + ("x" to xOpt), objectLookup)
                    if (yOpt.isFinite()) addUnique(extrema, xOpt)
                }
            }
            prevX = curX
            prevD = curD
        }
        return extrema.map { x -> x to evaluate(expr, variables + ("x" to x), objectLookup) }.filter { it.second.isFinite() }
    }

    private fun addUnique(list: MutableList<Double>, v: Double) {
        if (list.none { abs(it - v) < 1e-3 }) list.add(v)
    }
}
