package com.example.geogebra.engine

import kotlin.math.*

/**
 * Pure Kotlin statistical distributions engine for the GeoGebra Classic 5
 * Probability Calculator (Normal, Student-t, Chi-Square, F, Binomial, Poisson).
 */
enum class DistributionType(
    val displayName: String,
    val isDiscrete: Boolean,
    val param1Label: String,
    val param2Label: String?
) {
    NORMAL("Normal", false, "μ", "σ"),
    STUDENT_T("Student (t)", false, "df", null),
    CHI_SQUARE("Chi-Square (χ²)", false, "df", null),
    F_DIST("F-Distribution", false, "d₁", "d₂"),
    BINOMIAL("Binomial", true, "n", "p"),
    POISSON("Poisson", true, "λ", null)
}

enum class TailMode(val label: String) {
    LEFT("Left"),
    INTERVAL("Interval"),
    RIGHT("Right")
}

object ProbabilityMath {

    private const val SQRT_2PI = 2.5066282746310002

    fun defaultParams(type: DistributionType): Pair<Double, Double> = when (type) {
        DistributionType.NORMAL -> 0.0 to 1.0
        DistributionType.STUDENT_T -> 10.0 to 0.0
        DistributionType.CHI_SQUARE -> 5.0 to 0.0
        DistributionType.F_DIST -> 5.0 to 10.0
        DistributionType.BINOMIAL -> 20.0 to 0.5
        DistributionType.POISSON -> 4.0 to 0.0
    }

    fun defaultBounds(type: DistributionType, p1: Double, p2: Double): Pair<Double, Double> = when (type) {
        DistributionType.NORMAL -> (p1 - p2) to (p1 + p2)
        DistributionType.STUDENT_T -> -1.5 to 1.5
        DistributionType.CHI_SQUARE -> max(0.0, p1 * 0.4) to (p1 * 1.6)
        DistributionType.F_DIST -> 0.5 to 2.5
        DistributionType.BINOMIAL -> floor(p1 * p2 * 0.7) to ceil(p1 * p2 * 1.3).coerceAtMost(p1)
        DistributionType.POISSON -> max(0.0, floor(p1 * 0.5)) to ceil(p1 * 1.5)
    }

    fun plotRange(type: DistributionType, p1: Double, p2: Double): Pair<Double, Double> = when (type) {
        DistributionType.NORMAL -> {
            val s = p2.coerceAtLeast(1e-4)
            (p1 - 4.0 * s) to (p1 + 4.0 * s)
        }
        DistributionType.STUDENT_T -> -5.0 to 5.0
        DistributionType.CHI_SQUARE -> {
            val df = p1.coerceAtLeast(1.0)
            0.0 to max(12.0, df + 4.5 * sqrt(2.0 * df))
        }
        DistributionType.F_DIST -> 0.0 to 6.0
        DistributionType.BINOMIAL -> 0.0 to p1.roundToInt().coerceIn(1, 200).toDouble()
        DistributionType.POISSON -> {
            val lam = p1.coerceAtLeast(0.1)
            0.0 to max(12.0, ceil(lam + 4.0 * sqrt(lam)))
        }
    }

    fun meanAndSd(type: DistributionType, p1: Double, p2: Double): Pair<Double, Double> = when (type) {
        DistributionType.NORMAL -> p1 to p2.coerceAtLeast(1e-4)
        DistributionType.STUDENT_T -> {
            val df = p1.coerceAtLeast(1.0)
            0.0 to if (df > 2.0) sqrt(df / (df - 2.0)) else Double.NaN
        }
        DistributionType.CHI_SQUARE -> {
            val df = p1.coerceAtLeast(1.0)
            df to sqrt(2.0 * df)
        }
        DistributionType.F_DIST -> {
            val d1 = p1.coerceAtLeast(1.0); val d2 = p2.coerceAtLeast(1.0)
            val mean = if (d2 > 2.0) d2 / (d2 - 2.0) else Double.NaN
            val sd = if (d2 > 4.0) sqrt((2.0 * d2 * d2 * (d1 + d2 - 2.0)) / (d1 * (d2 - 2.0).pow(2) * (d2 - 4.0))) else Double.NaN
            mean to sd
        }
        DistributionType.BINOMIAL -> {
            val n = p1.roundToInt().coerceAtLeast(1).toDouble()
            val p = p2.coerceIn(0.0, 1.0)
            (n * p) to sqrt(n * p * (1.0 - p))
        }
        DistributionType.POISSON -> {
            val lam = p1.coerceAtLeast(1e-4)
            lam to sqrt(lam)
        }
    }

    fun pdfOrPmf(type: DistributionType, x: Double, p1: Double, p2: Double): Double = when (type) {
        DistributionType.NORMAL -> {
            val s = p2.coerceAtLeast(1e-6)
            val z = (x - p1) / s
            exp(-0.5 * z * z) / (s * SQRT_2PI)
        }
        DistributionType.STUDENT_T -> {
            val df = p1.coerceAtLeast(1.0)
            val logC = logGamma((df + 1.0) * 0.5) - logGamma(df * 0.5) - 0.5 * ln(df * PI)
            exp(logC - ((df + 1.0) * 0.5) * ln(1.0 + (x * x) / df))
        }
        DistributionType.CHI_SQUARE -> {
            val df = p1.coerceAtLeast(1.0)
            if (x <= 0.0) 0.0 else {
                val k2 = df * 0.5
                exp((k2 - 1.0) * ln(x) - 0.5 * x - k2 * ln(2.0) - logGamma(k2))
            }
        }
        DistributionType.F_DIST -> {
            val d1 = p1.coerceAtLeast(1.0); val d2 = p2.coerceAtLeast(1.0)
            if (x <= 0.0) 0.0 else {
                val logNum = (d1 * 0.5) * ln(d1) + (d2 * 0.5) * ln(d2) + (d1 * 0.5 - 1.0) * ln(x)
                val logDen = logBeta(d1 * 0.5, d2 * 0.5) + ((d1 + d2) * 0.5) * ln(d1 * x + d2)
                exp(logNum - logDen)
            }
        }
        DistributionType.BINOMIAL -> {
            val n = p1.roundToInt().coerceAtLeast(1)
            val p = p2.coerceIn(0.0, 1.0)
            val k = x.roundToInt()
            if (k < 0 || k > n) 0.0
            else if (p == 0.0) if (k == 0) 1.0 else 0.0
            else if (p == 1.0) if (k == n) 1.0 else 0.0
            else exp(logComb(n, k) + k * ln(p) + (n - k) * ln(1.0 - p))
        }
        DistributionType.POISSON -> {
            val lam = p1.coerceAtLeast(1e-6)
            val k = x.roundToInt()
            if (k < 0) 0.0 else exp(k * ln(lam) - lam - logGamma(k + 1.0))
        }
    }

    fun cdf(type: DistributionType, x: Double, p1: Double, p2: Double): Double = when (type) {
        DistributionType.NORMAL -> {
            val s = p2.coerceAtLeast(1e-6)
            0.5 * (1.0 + erf((x - p1) / (s * sqrt(2.0))))
        }
        DistributionType.STUDENT_T -> {
            val df = p1.coerceAtLeast(1.0)
            val t2 = x * x
            val ib = regularizedIncompleteBeta(df / (df + t2), df * 0.5, 0.5)
            if (x >= 0.0) 1.0 - 0.5 * ib else 0.5 * ib
        }
        DistributionType.CHI_SQUARE -> {
            val df = p1.coerceAtLeast(1.0)
            if (x <= 0.0) 0.0 else regularizedGammaP(df * 0.5, x * 0.5)
        }
        DistributionType.F_DIST -> {
            val d1 = p1.coerceAtLeast(1.0); val d2 = p2.coerceAtLeast(1.0)
            if (x <= 0.0) 0.0 else regularizedIncompleteBeta((d1 * x) / (d1 * x + d2), d1 * 0.5, d2 * 0.5)
        }
        DistributionType.BINOMIAL -> {
            val n = p1.roundToInt().coerceAtLeast(1)
            val kMax = floor(x).toInt().coerceAtMost(n)
            if (kMax < 0) 0.0 else (0..kMax).sumOf { pdfOrPmf(type, it.toDouble(), p1, p2) }.coerceIn(0.0, 1.0)
        }
        DistributionType.POISSON -> {
            val kMax = floor(x).toInt().coerceAtMost(500)
            if (kMax < 0) 0.0 else (0..kMax).sumOf { pdfOrPmf(type, it.toDouble(), p1, p2) }.coerceIn(0.0, 1.0)
        }
    }

    fun intervalProbability(
        type: DistributionType,
        mode: TailMode,
        a: Double,
        b: Double,
        p1: Double,
        p2: Double
    ): Double {
        return when (mode) {
            TailMode.LEFT -> cdf(type, b, p1, p2).coerceIn(0.0, 1.0)
            TailMode.RIGHT -> {
                if (type.isDiscrete) {
                    val kMin = ceil(a).toInt()
                    (1.0 - cdf(type, (kMin - 1).toDouble(), p1, p2)).coerceIn(0.0, 1.0)
                } else {
                    (1.0 - cdf(type, a, p1, p2)).coerceIn(0.0, 1.0)
                }
            }
            TailMode.INTERVAL -> {
                val lo = min(a, b); val hi = max(a, b)
                if (type.isDiscrete) {
                    val kLo = ceil(lo).toInt()
                    val kHi = floor(hi).toInt()
                    if (kHi < kLo) 0.0
                    else (cdf(type, kHi.toDouble(), p1, p2) - cdf(type, (kLo - 1).toDouble(), p1, p2)).coerceIn(0.0, 1.0)
                } else {
                    (cdf(type, hi, p1, p2) - cdf(type, lo, p1, p2)).coerceIn(0.0, 1.0)
                }
            }
        }
    }

    /** Numerical inverse CDF (quantile) via bisection for continuous & discrete distributions. */
    fun inverseCdf(type: DistributionType, targetProb: Double, p1: Double, p2: Double): Double {
        val q = targetProb.coerceIn(1e-6, 1.0 - 1e-6)
        val (rMin, rMax) = plotRange(type, p1, p2)
        var lo = if (type == DistributionType.NORMAL || type == DistributionType.STUDENT_T) rMin - (rMax - rMin) * 2.0 else 0.0
        var hi = rMax + (rMax - rMin) * 2.0
        if (type.isDiscrete) {
            val kMax = if (type == DistributionType.BINOMIAL) p1.roundToInt().coerceAtLeast(1) else max(200, (p1 * 6).toInt())
            var acc = 0.0
            for (k in 0..kMax) {
                acc += pdfOrPmf(type, k.toDouble(), p1, p2)
                if (acc >= q) return k.toDouble()
            }
            return kMax.toDouble()
        }
        repeat(64) {
            val mid = (lo + hi) * 0.5
            if (cdf(type, mid, p1, p2) < q) lo = mid else hi = mid
        }
        return (lo + hi) * 0.5
    }

    // ---- Special Mathematical Functions ----

    /** Abramowitz & Stegun 7.1.26 error function approximation (max error < 1.5e-7). */
    private fun erf(x: Double): Double {
        val sign = if (x < 0) -1.0 else 1.0
        val ax = abs(x)
        val t = 1.0 / (1.0 + 0.3275911 * ax)
        val poly = (((((1.061405429 * t - 1.453152027) * t) + 1.421413741) * t - 0.284496736) * t + 0.254829592) * t
        return sign * (1.0 - poly * exp(-ax * ax))
    }

    /** Lanczos approximation of ln(Gamma(z)). */
    private fun logGamma(z: Double): Double {
        val g = 7.0
        val c = doubleArrayOf(
            0.99999999999980993, 676.5203681218851, -1259.1392167224028,
            771.32342877765313, -176.61502916214059, 12.507343278686905,
            -0.13857109526572012, 9.9843695780195716e-6, 1.5056327351493116e-7
        )
        if (z < 0.5) return ln(PI / sin(PI * z)) - logGamma(1.0 - z)
        val zm = z - 1.0
        var x = c[0]
        for (i in 1 until c.size) x += c[i] / (zm + i)
        val t = zm + g + 0.5
        return 0.5 * ln(2.0 * PI) + (zm + 0.5) * ln(t) - t + ln(x)
    }

    private fun logBeta(a: Double, b: Double): Double = logGamma(a) + logGamma(b) - logGamma(a + b)

    private fun logComb(n: Int, k: Int): Double = logGamma(n + 1.0) - logGamma(k + 1.0) - logGamma(n - k + 1.0)

    /** Regularized lower incomplete gamma P(a, x) using series or Lentz continued fraction. */
    private fun regularizedGammaP(a: Double, x: Double): Double {
        if (x <= 0.0) return 0.0
        if (x < a + 1.0) {
            var ap = a
            var sum = 1.0 / a
            var del = sum
            for (n in 1..200) {
                ap += 1.0
                del *= x / ap
                sum += del
                if (abs(del) < abs(sum) * 1e-12) break
            }
            return (sum * exp(-x + a * ln(x) - logGamma(a))).coerceIn(0.0, 1.0)
        } else {
            var b = x + 1.0 - a
            var c = 1.0 / 1e-30
            var d = 1.0 / b
            var h = d
            for (i in 1..200) {
                val an = -i * (i - a)
                b += 2.0
                d = an * d + b
                if (abs(d) < 1e-30) d = 1e-30
                c = b + an / c
                if (abs(c) < 1e-30) c = 1e-30
                d = 1.0 / d
                val del = d * c
                h *= del
                if (abs(del - 1.0) < 1e-12) break
            }
            return (1.0 - exp(-x + a * ln(x) - logGamma(a)) * h).coerceIn(0.0, 1.0)
        }
    }

    /** Regularized incomplete beta I_x(a, b) via Lentz continued fraction. */
    private fun regularizedIncompleteBeta(x: Double, a: Double, b: Double): Double {
        if (x <= 0.0) return 0.0
        if (x >= 1.0) return 1.0
        val bt = exp(logGamma(a + b) - logGamma(a) - logGamma(b) + a * ln(x) + b * ln(1.0 - x))
        return if (x < (a + 1.0) / (a + b + 2.0)) {
            (bt * betacf(a, b, x) / a).coerceIn(0.0, 1.0)
        } else {
            (1.0 - bt * betacf(b, a, 1.0 - x) / b).coerceIn(0.0, 1.0)
        }
    }

    private fun betacf(a: Double, b: Double, x: Double): Double {
        val qab = a + b; val qap = a + 1.0; val qam = a - 1.0
        var c = 1.0
        var d = 1.0 - qab * x / qap
        if (abs(d) < 1e-30) d = 1e-30
        d = 1.0 / d
        var h = d
        for (m in 1..200) {
            val m2 = 2 * m
            var aa = m * (b - m) * x / ((qam + m2) * (a + m2))
            d = 1.0 + aa * d; if (abs(d) < 1e-30) d = 1e-30
            c = 1.0 + aa / c; if (abs(c) < 1e-30) c = 1e-30
            d = 1.0 / d
            h *= d * c
            aa = -(a + m) * (qab + m) * x / ((a + m2) * (qap + m2))
            d = 1.0 + aa * d; if (abs(d) < 1e-30) d = 1e-30
            c = 1.0 + aa / c; if (abs(c) < 1e-30) c = 1e-30
            d = 1.0 / d
            val del = d * c
            h *= del
            if (abs(del - 1.0) < 1e-12) break
        }
        return h
    }
}
