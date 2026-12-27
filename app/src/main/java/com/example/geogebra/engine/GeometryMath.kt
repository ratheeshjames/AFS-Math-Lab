package com.example.geogebra.engine

import com.example.geogebra.model.*
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode as JavaRoundingMode
import kotlin.math.*

/**
 * Pure 2D analytic geometry library powering GeoGebra Classic 5 constructions,
 * intersections, conics, transformations, freehand recognition, relations, and formatting.
 */
object GeometryMath {

    const val EPS = 1e-9

    fun lineFromPoints(p1: Vec2, p2: Vec2): EvaluatedValue.LineVal? {
        val d = p2 - p1
        val len = d.length()
        if (len < EPS) return null
        // Normal (a, b) with hypot(a, b) = 1: a*x + b*y = c
        val a = -d.y / len
        val b = d.x / len
        val c = a * p1.x + b * p1.y
        return EvaluatedValue.LineVal(p1, p2, a, b, c)
    }

    fun lineFromEquation(aRaw: Double, bRaw: Double, cRaw: Double): EvaluatedValue.LineVal? {
        val len = hypot(aRaw, bRaw)
        if (len < EPS) return null
        val a = aRaw / len
        val b = bRaw / len
        val c = cRaw / len
        val p1 = Vec2(a * c, b * c)
        val p2 = Vec2(p1.x - b, p1.y + a)
        return EvaluatedValue.LineVal(p1, p2, a, b, c)
    }

    fun asInfiniteLine(v: EvaluatedValue): EvaluatedValue.LineVal? = when (v) {
        is EvaluatedValue.LineVal -> v
        is EvaluatedValue.SegmentVal -> lineFromPoints(v.p1, v.p2)
        is EvaluatedValue.RayVal -> lineFromPoints(v.start, v.start + v.dir)
        is EvaluatedValue.VectorVal -> lineFromPoints(v.start, v.end)
        else -> null
    }

    fun distancePointToLine(p: Vec2, l: EvaluatedValue.LineVal): Double =
        abs(l.a * p.x + l.b * p.y - l.c)

    fun projectPointOnLine(p: Vec2, l: EvaluatedValue.LineVal): Pair<Vec2, Double> {
        val dist = l.a * p.x + l.b * p.y - l.c
        val proj = Vec2(p.x - l.a * dist, p.y - l.b * dist)
        val dir = (l.p2 - l.p1).normalized()
        val t = (proj - l.p1).dot(dir)
        return proj to t
    }

    fun projectPointOnSegment(p: Vec2, p1: Vec2, p2: Vec2): Pair<Vec2, Double> {
        val d = p2 - p1
        val lenSq = d.lengthSq()
        if (lenSq < EPS) return p1 to 0.0
        val t = ((p - p1).dot(d) / lenSq).coerceIn(0.0, 1.0)
        return (p1 + d * t) to t
    }

    fun projectPointOnRay(p: Vec2, start: Vec2, dir: Vec2): Pair<Vec2, Double> {
        val u = dir.normalized()
        val t = max(0.0, (p - start).dot(u))
        return (start + u * t) to t
    }

    fun projectPointOnCircle(p: Vec2, center: Vec2, radius: Double): Pair<Vec2, Double> {
        val angle = atan2(p.y - center.y, p.x - center.x)
        val normParam = ((angle / (2 * PI)) % 1.0 + 1.0) % 1.0
        return Vec2(center.x + radius * cos(angle), center.y + radius * sin(angle)) to normParam
    }

    fun pointOnObjectAtParam(
        host: EvaluatedValue,
        param: Double,
        variables: Map<String, Double> = emptyMap(),
        objectLookup: (String, String) -> Double? = { _, _ -> null }
    ): Vec2? = when (host) {
        is EvaluatedValue.LineVal -> {
            val dir = (host.p2 - host.p1).normalized()
            host.p1 + dir * param
        }
        is EvaluatedValue.SegmentVal -> {
            val t = param.coerceIn(0.0, 1.0)
            host.p1 + (host.p2 - host.p1) * t
        }
        is EvaluatedValue.RayVal -> {
            val t = max(0.0, param)
            host.start + host.dir.normalized() * t
        }
        is EvaluatedValue.CircleVal -> {
            val a = param * 2.0 * PI
            Vec2(host.center.x + host.radius * cos(a), host.center.y + host.radius * sin(a))
        }
        is EvaluatedValue.ArcVal -> {
            val t = param.coerceIn(0.0, 1.0)
            val a = host.startAngleRad + t * host.sweepAngleRad
            Vec2(host.center.x + host.radius * cos(a), host.center.y + host.radius * sin(a))
        }
        is EvaluatedValue.PolygonVal -> {
            if (host.vertices.size < 2) null else {
                val n = host.vertices.size
                val scaled = ((param % 1.0 + 1.0) % 1.0) * n
                val idx = floor(scaled).toInt().coerceIn(0, n - 1)
                val frac = scaled - idx
                val p1 = host.vertices[idx]
                val p2 = host.vertices[(idx + 1) % n]
                p1 + (p2 - p1) * frac
            }
        }
        is EvaluatedValue.PolylineVal -> {
            if (host.points.size < 2) null else {
                val segs = host.points.size - 1
                val scaled = param.coerceIn(0.0, 1.0) * segs
                val idx = floor(scaled).toInt().coerceIn(0, segs - 1)
                val frac = (scaled - idx).coerceIn(0.0, 1.0)
                host.points[idx] + (host.points[idx + 1] - host.points[idx]) * frac
            }
        }
        is EvaluatedValue.ConicVal -> {
            val allPts = host.branches.flatten()
            if (allPts.isEmpty()) null else {
                val idx = (param.coerceIn(0.0, 0.9999) * allPts.size).toInt().coerceIn(0, allPts.lastIndex)
                allPts[idx]
            }
        }
        is EvaluatedValue.FunctionVal -> {
            val y = ExpressionParser.evaluate(host.expression, variables + ("x" to param), objectLookup)
            if (y.isFinite()) Vec2(param, y) else null
        }
        is EvaluatedValue.LocusVal -> {
            if (host.points.isEmpty()) null else {
                val idx = (param.coerceIn(0.0, 0.9999) * host.points.size).toInt().coerceIn(0, host.points.lastIndex)
                host.points[idx]
            }
        }
        is EvaluatedValue.ParametricCurveVal -> {
            if (host.points.size < 2) null else {
                val segs = host.points.size - 1
                val scaled = param.coerceIn(0.0, 1.0) * segs
                val idx = floor(scaled).toInt().coerceIn(0, segs - 1)
                val frac = (scaled - idx).coerceIn(0.0, 1.0)
                host.points[idx] + (host.points[idx + 1] - host.points[idx]) * frac
            }
        }
        else -> null
    }

    fun projectPointToHostParam(
        p: Vec2,
        host: EvaluatedValue,
        variables: Map<String, Double> = emptyMap(),
        objectLookup: (String, String) -> Double? = { _, _ -> null }
    ): Pair<Vec2, Double>? = when (host) {
        is EvaluatedValue.LineVal -> projectPointOnLine(p, host)
        is EvaluatedValue.SegmentVal -> projectPointOnSegment(p, host.p1, host.p2)
        is EvaluatedValue.RayVal -> projectPointOnRay(p, host.start, host.dir)
        is EvaluatedValue.CircleVal -> projectPointOnCircle(p, host.center, host.radius)
        is EvaluatedValue.ArcVal -> {
            val ang = atan2(p.y - host.center.y, p.x - host.center.x)
            var rel = ((ang - host.startAngleRad) % (2 * PI) + 2 * PI) % (2 * PI)
            if (host.sweepAngleRad < 0) rel -= 2 * PI
            val t = if (abs(host.sweepAngleRad) > EPS) (rel / host.sweepAngleRad).coerceIn(0.0, 1.0) else 0.0
            val a = host.startAngleRad + t * host.sweepAngleRad
            Vec2(host.center.x + host.radius * cos(a), host.center.y + host.radius * sin(a)) to t
        }
        is EvaluatedValue.PolygonVal -> {
            val verts = host.vertices
            if (verts.size < 2) null else {
                var bestDist = Double.MAX_VALUE
                var bestPt = verts[0]
                var bestParam = 0.0
                for (i in verts.indices) {
                    val (proj, localT) = projectPointOnSegment(p, verts[i], verts[(i + 1) % verts.size])
                    val d = (p - proj).length()
                    if (d < bestDist) {
                        bestDist = d
                        bestPt = proj
                        bestParam = (i + localT) / verts.size
                    }
                }
                bestPt to bestParam
            }
        }
        is EvaluatedValue.PolylineVal -> {
            val pts = host.points
            if (pts.size < 2) null else {
                var bestDist = Double.MAX_VALUE
                var bestPt = pts[0]
                var bestParam = 0.0
                val segs = pts.size - 1
                for (i in 0 until segs) {
                    val (proj, localT) = projectPointOnSegment(p, pts[i], pts[i + 1])
                    val d = (p - proj).length()
                    if (d < bestDist) {
                        bestDist = d
                        bestPt = proj
                        bestParam = (i + localT) / segs
                    }
                }
                bestPt to bestParam
            }
        }
        is EvaluatedValue.ConicVal -> {
            val allPts = host.branches.flatten()
            if (allPts.isEmpty()) null else {
                var bestIdx = 0
                var bestDist = Double.MAX_VALUE
                for (i in allPts.indices) {
                    val d = (p - allPts[i]).lengthSq()
                    if (d < bestDist) { bestDist = d; bestIdx = i }
                }
                allPts[bestIdx] to (bestIdx.toDouble() / max(1, allPts.size))
            }
        }
        is EvaluatedValue.FunctionVal -> {
            val y = ExpressionParser.evaluate(host.expression, variables + ("x" to p.x), objectLookup)
            if (y.isFinite()) Vec2(p.x, y) to p.x else null
        }
        is EvaluatedValue.LocusVal -> {
            if (host.points.isEmpty()) null else {
                var bestIdx = 0
                var bestDist = Double.MAX_VALUE
                for (i in host.points.indices) {
                    val d = (p - host.points[i]).lengthSq()
                    if (d < bestDist) { bestDist = d; bestIdx = i }
                }
                host.points[bestIdx] to (bestIdx.toDouble() / max(1, host.points.size))
            }
        }
        is EvaluatedValue.ParametricCurveVal -> {
            val pts = host.points
            if (pts.size < 2) null else {
                var bestDist = Double.MAX_VALUE
                var bestPt = pts[0]
                var bestParam = 0.0
                val segs = pts.size - 1
                for (i in 0 until segs) {
                    val (proj, localT) = projectPointOnSegment(p, pts[i], pts[i + 1])
                    val d = (p - proj).length()
                    if (d < bestDist) {
                        bestDist = d
                        bestPt = proj
                        bestParam = (i + localT) / segs
                    }
                }
                bestPt to bestParam
            }
        }
        else -> null
    }

    // ---- Point-in-Region Helpers (Classic 5 Point in Region for Polygon, Circle, Sector, Ellipse) ----

    fun isPointInsideRegion(p: Vec2, host: EvaluatedValue): Boolean = when (host) {
        is EvaluatedValue.PolygonVal -> host.vertices.size >= 3 && pointInPolygon(p, host.vertices)
        is EvaluatedValue.CircleVal -> (p - host.center).length() <= host.radius + 1e-6
        is EvaluatedValue.ArcVal -> if (!host.isSector) false else {
            val d = (p - host.center).length()
            if (d > host.radius + 1e-6) false
            else {
                val ang = atan2(p.y - host.center.y, p.x - host.center.x)
                val rel = ((ang - host.startAngleRad) % (2 * PI) + 2 * PI) % (2 * PI)
                if (host.sweepAngleRad >= 0) rel <= host.sweepAngleRad + 1e-3
                else rel >= 2 * PI + host.sweepAngleRad - 1e-3
            }
        }
        is EvaluatedValue.ConicVal -> if (host.kind == ConicKind.ELLIPSE || host.kind == ConicKind.CIRCLE) {
            val poly = host.branches.firstOrNull()
            poly != null && poly.size >= 3 && pointInPolygon(p, poly)
        } else false
        else -> false
    }

    fun regionAnchorOf(host: EvaluatedValue): Vec2? = when (host) {
        is EvaluatedValue.PolygonVal -> if (host.vertices.isEmpty()) null else Vec2(
            host.vertices.map { it.x }.average(),
            host.vertices.map { it.y }.average()
        )
        is EvaluatedValue.CircleVal -> host.center
        is EvaluatedValue.ArcVal -> if (host.isSector) host.center else null
        is EvaluatedValue.ConicVal -> if (host.kind == ConicKind.ELLIPSE || host.kind == ConicKind.CIRCLE) host.center else null
        else -> null
    }

    fun clampPointToRegion(p: Vec2, host: EvaluatedValue): Vec2? {
        if (isPointInsideRegion(p, host)) return p
        return projectPointToHostParam(p, host)?.first
    }

    fun pointInRegionAtOffset(host: EvaluatedValue, offset: Vec2): Vec2? {
        val anchor = regionAnchorOf(host) ?: return null
        val target = anchor + offset
        return clampPointToRegion(target, host)
    }

    // ---- Intersections ----

    fun intersectLineLine(l1: EvaluatedValue.LineVal, l2: EvaluatedValue.LineVal): Vec2? {
        val det = l1.a * l2.b - l2.a * l1.b
        if (abs(det) < EPS) return null
        val x = (l1.c * l2.b - l2.c * l1.b) / det
        val y = (l1.a * l2.c - l2.a * l1.c) / det
        return Vec2(x, y)
    }

    fun intersectLineCircle(l: EvaluatedValue.LineVal, c: EvaluatedValue.CircleVal): List<Vec2> {
        // Signed distance from center to line
        val d = l.a * c.center.x + l.b * c.center.y - l.c
        if (abs(d) > c.radius + 1e-6) return emptyList()
        val foot = Vec2(c.center.x - l.a * d, c.center.y - l.b * d)
        val hSq = c.radius * c.radius - d * d
        if (hSq <= 1e-9) return listOf(foot)
        val h = sqrt(hSq)
        val dir = Vec2(-l.b, l.a)
        return listOf(foot - dir * h, foot + dir * h)
    }

    fun intersectCircleCircle(c1: EvaluatedValue.CircleVal, c2: EvaluatedValue.CircleVal): List<Vec2> {
        val dVec = c2.center - c1.center
        val d = dVec.length()
        if (d < EPS || d > c1.radius + c2.radius + 1e-6 || d < abs(c1.radius - c2.radius) - 1e-6) {
            return emptyList()
        }
        val a = (c1.radius * c1.radius - c2.radius * c2.radius + d * d) / (2.0 * d)
        val hSq = c1.radius * c1.radius - a * a
        val mid = c1.center + dVec * (a / d)
        if (hSq <= 1e-9) return listOf(mid)
        val h = sqrt(hSq)
        val perp = Vec2(-dVec.y / d, dVec.x / d)
        return listOf(mid + perp * h, mid - perp * h)
    }

    fun intersectLineConic(l: EvaluatedValue.LineVal, conic: EvaluatedValue.ConicVal): List<Vec2> {
        // Parametrize line: P(t) = p0 + t * dir
        val p0 = Vec2(l.a * l.c, l.b * l.c)
        val dir = Vec2(-l.b, l.a)
        val A = conic.a * dir.x * dir.x + conic.b * dir.x * dir.y + conic.c * dir.y * dir.y
        val B = 2 * conic.a * p0.x * dir.x + conic.b * (p0.x * dir.y + p0.y * dir.x) +
                2 * conic.c * p0.y * dir.y + conic.d * dir.x + conic.e * dir.y
        val C = conic.a * p0.x * p0.x + conic.b * p0.x * p0.y + conic.c * p0.y * p0.y +
                conic.d * p0.x + conic.e * p0.y + conic.f
        val roots = solveQuadratic(A, B, C)
        return roots.map { t -> p0 + dir * t }
    }

    fun intersectObjects(
        v1: EvaluatedValue,
        v2: EvaluatedValue,
        variables: Map<String, Double> = emptyMap(),
        xMin: Double = -20.0,
        xMax: Double = 20.0,
        objectLookup: (String, String) -> Double? = { _, _ -> null }
    ): List<Vec2> {
        val rawPts = mutableListOf<Vec2>()
        val l1 = asInfiniteLine(v1)
        val l2 = asInfiniteLine(v2)
        val c1 = asCircleOrArcCircle(v1)
        val c2 = asCircleOrArcCircle(v2)

        when {
            l1 != null && l2 != null -> intersectLineLine(l1, l2)?.let { rawPts.add(it) }
            l1 != null && c2 != null -> rawPts.addAll(intersectLineCircle(l1, c2))
            c1 != null && l2 != null -> rawPts.addAll(intersectLineCircle(l2, c1))
            c1 != null && c2 != null -> rawPts.addAll(intersectCircleCircle(c1, c2))
            l1 != null && v2 is EvaluatedValue.ConicVal -> rawPts.addAll(intersectLineConic(l1, v2))
            v1 is EvaluatedValue.ConicVal && l2 != null -> rawPts.addAll(intersectLineConic(l2, v1))
            v1 is EvaluatedValue.FunctionVal && v2 is EvaluatedValue.FunctionVal -> {
                val diffExpr = "(${v1.expression}) - (${v2.expression})"
                ExpressionParser.findRoots(diffExpr, xMin, xMax, variables, objectLookup = objectLookup).forEach { rx ->
                    val ry = ExpressionParser.evaluate(v1.expression, variables + ("x" to rx), objectLookup)
                    if (ry.isFinite()) rawPts.add(Vec2(rx, ry))
                }
            }
            v1 is EvaluatedValue.FunctionVal && l2 != null -> {
                if (abs(l2.b) > EPS) {
                    val lineExpr = "(${l2.c} - (${l2.a})*x)/(${l2.b})"
                    val diffExpr = "(${v1.expression}) - ($lineExpr)"
                    ExpressionParser.findRoots(diffExpr, xMin, xMax, variables, objectLookup = objectLookup).forEach { rx ->
                        val ry = ExpressionParser.evaluate(v1.expression, variables + ("x" to rx), objectLookup)
                        if (ry.isFinite()) rawPts.add(Vec2(rx, ry))
                    }
                } else {
                    val vx = l2.c / l2.a
                    val vy = ExpressionParser.evaluate(v1.expression, variables + ("x" to vx), objectLookup)
                    if (vy.isFinite()) rawPts.add(Vec2(vx, vy))
                }
            }
            l1 != null && v2 is EvaluatedValue.FunctionVal -> {
                return intersectObjects(v2, v1, variables, xMin, xMax, objectLookup)
            }
            v1 is EvaluatedValue.PolygonVal -> {
                for (i in v1.vertices.indices) {
                    val seg = EvaluatedValue.SegmentVal(v1.vertices[i], v1.vertices[(i + 1) % v1.vertices.size], 0.0)
                    rawPts.addAll(intersectObjects(seg, v2, variables, xMin, xMax, objectLookup))
                }
            }
            v2 is EvaluatedValue.PolygonVal -> {
                return intersectObjects(v2, v1, variables, xMin, xMax, objectLookup)
            }
            v1 is EvaluatedValue.PolylineVal -> {
                for (i in 0 until v1.points.lastIndex) {
                    val seg = EvaluatedValue.SegmentVal(v1.points[i], v1.points[i + 1], 0.0)
                    rawPts.addAll(intersectObjects(seg, v2, variables, xMin, xMax, objectLookup))
                }
            }
            v2 is EvaluatedValue.PolylineVal -> {
                return intersectObjects(v2, v1, variables, xMin, xMax, objectLookup)
            }
            v1 is EvaluatedValue.FunctionVal && (c2 != null || v2 is EvaluatedValue.ConicVal) -> {
                val fBranch = sampleFunction(v1.expression, variables, xMin, xMax, objectLookup)
                val b2 = if (v2 is EvaluatedValue.ConicVal) v2.branches else sampleCircle(c2!!)
                rawPts.addAll(intersectPolylines(fBranch, b2))
            }
            (c1 != null || v1 is EvaluatedValue.ConicVal) && v2 is EvaluatedValue.FunctionVal -> {
                return intersectObjects(v2, v1, variables, xMin, xMax, objectLookup)
            }
            v1 is EvaluatedValue.ConicVal && (c2 != null || v2 is EvaluatedValue.ConicVal) -> {
                // Sampled branch intersection for conic-conic / conic-circle
                val branches1 = v1.branches
                val branches2 = if (v2 is EvaluatedValue.ConicVal) v2.branches else sampleCircle(c2!!)
                rawPts.addAll(intersectPolylines(branches1, branches2))
            }
            c1 != null && v2 is EvaluatedValue.ConicVal -> {
                return intersectObjects(v2, v1, variables, xMin, xMax, objectLookup)
            }
            v1 is EvaluatedValue.ParametricCurveVal -> {
                for (i in 0 until v1.points.lastIndex) {
                    val seg = EvaluatedValue.SegmentVal(v1.points[i], v1.points[i + 1], 0.0)
                    rawPts.addAll(intersectObjects(seg, v2, variables, xMin, xMax, objectLookup))
                }
            }
            v2 is EvaluatedValue.ParametricCurveVal -> {
                return intersectObjects(v2, v1, variables, xMin, xMax, objectLookup)
            }
            v1 is EvaluatedValue.LocusVal -> {
                for (i in 0 until v1.points.lastIndex) {
                    val seg = EvaluatedValue.SegmentVal(v1.points[i], v1.points[i + 1], 0.0)
                    rawPts.addAll(intersectObjects(seg, v2, variables, xMin, xMax, objectLookup))
                }
            }
            v2 is EvaluatedValue.LocusVal -> {
                return intersectObjects(v2, v1, variables, xMin, xMax, objectLookup)
            }
        }
        // Filter points that must lie on bounded objects (segments, rays, vectors, arcs)
        return rawPts.filter { pt ->
            pt.isFinite() && isWithinBounds(pt, v1) && isWithinBounds(pt, v2)
        }.fold(mutableListOf()) { acc, pt ->
            if (acc.none { (it - pt).length() < 1e-4 }) acc.add(pt)
            acc
        }
    }

    private fun asCircleOrArcCircle(v: EvaluatedValue): EvaluatedValue.CircleVal? = when (v) {
        is EvaluatedValue.CircleVal -> v
        is EvaluatedValue.ArcVal -> EvaluatedValue.CircleVal(v.center, v.radius)
        else -> null
    }

    private fun isWithinBounds(pt: Vec2, v: EvaluatedValue): Boolean = when (v) {
        is EvaluatedValue.SegmentVal -> {
            val d = v.p2 - v.p1
            val lenSq = d.lengthSq()
            if (lenSq < EPS) false else {
                val t = (pt - v.p1).dot(d) / lenSq
                t in -1e-5..(1.0 + 1e-5)
            }
        }
        is EvaluatedValue.VectorVal -> {
            val d = v.end - v.start
            val lenSq = d.lengthSq()
            if (lenSq < EPS) false else {
                val t = (pt - v.start).dot(d) / lenSq
                t in -1e-5..(1.0 + 1e-5)
            }
        }
        is EvaluatedValue.RayVal -> (pt - v.start).dot(v.dir) >= -1e-5
        is EvaluatedValue.ArcVal -> {
            val ang = atan2(pt.y - v.center.y, pt.x - v.center.x)
            val rel = ((ang - v.startAngleRad) % (2 * PI) + 2 * PI) % (2 * PI)
            if (v.sweepAngleRad >= 0) rel <= v.sweepAngleRad + 1e-3
            else rel >= 2 * PI + v.sweepAngleRad - 1e-3
        }
        else -> true
    }

    private fun sampleCircle(c: EvaluatedValue.CircleVal): List<List<Vec2>> {
        val pts = (0..120).map { i ->
            val a = i * 2 * PI / 120.0
            Vec2(c.center.x + c.radius * cos(a), c.center.y + c.radius * sin(a))
        }
        return listOf(pts)
    }

    private fun sampleFunction(
        expr: String,
        vars: Map<String, Double>,
        xMin: Double,
        xMax: Double,
        objectLookup: (String, String) -> Double? = { _, _ -> null }
    ): List<List<Vec2>> {
        val steps = 200
        val branches = mutableListOf<MutableList<Vec2>>()
        var cur = mutableListOf<Vec2>()
        for (i in 0..steps) {
            val x = xMin + (xMax - xMin) * (i.toDouble() / steps)
            val y = ExpressionParser.evaluate(expr, vars + ("x" to x), objectLookup)
            if (y.isFinite() && abs(y) < 1e4) {
                if (cur.isNotEmpty() && abs(y - cur.last().y) > 40.0) {
                    if (cur.size >= 2) branches.add(cur)
                    cur = mutableListOf()
                }
                cur.add(Vec2(x, y))
            } else {
                if (cur.size >= 2) branches.add(cur)
                cur = mutableListOf()
            }
        }
        if (cur.size >= 2) branches.add(cur)
        return branches
    }

    private fun intersectPolylines(b1: List<List<Vec2>>, b2: List<List<Vec2>>): List<Vec2> {
        val out = mutableListOf<Vec2>()
        for (p1 in b1) for (i in 0 until p1.lastIndex) {
            val a1 = p1[i]; val a2 = p1[i + 1]
            for (p2 in b2) for (j in 0 until p2.lastIndex) {
                val b1p = p2[j]; val b2p = p2[j + 1]
                intersectSegments(a1, a2, b1p, b2p)?.let { out.add(it) }
            }
        }
        return out
    }

    private fun intersectSegments(a1: Vec2, a2: Vec2, b1: Vec2, b2: Vec2): Vec2? {
        val r = a2 - a1
        val s = b2 - b1
        val denom = r.cross(s)
        if (abs(denom) < EPS) return null
        val qp = b1 - a1
        val t = qp.cross(s) / denom
        val u = qp.cross(r) / denom
        return if (t in 0.0..1.0 && u in 0.0..1.0) a1 + r * t else null
    }

    fun solveQuadratic(a: Double, b: Double, c: Double): List<Double> {
        if (abs(a) < EPS) {
            return if (abs(b) < EPS) emptyList() else listOf(-c / b)
        }
        val disc = b * b - 4 * a * c
        if (disc < -1e-7) return emptyList()
        if (disc <= 1e-9) return listOf(-b / (2 * a))
        val s = sqrt(disc)
        return listOf((-b - s) / (2 * a), (-b + s) / (2 * a))
    }

    // ---- Circumcircle & Circles ----

    fun circumcircle(p1: Vec2, p2: Vec2, p3: Vec2): EvaluatedValue.CircleVal? {
        val d = 2.0 * (p1.x * (p2.y - p3.y) + p2.x * (p3.y - p1.y) + p3.x * (p1.y - p2.y))
        if (abs(d) < EPS) return null
        val p1Sq = p1.lengthSq()
        val p2Sq = p2.lengthSq()
        val p3Sq = p3.lengthSq()
        val ux = (p1Sq * (p2.y - p3.y) + p2Sq * (p3.y - p1.y) + p3Sq * (p1.y - p2.y)) / d
        val uy = (p1Sq * (p3.x - p2.x) + p2Sq * (p1.x - p3.x) + p3Sq * (p2.x - p1.x)) / d
        val center = Vec2(ux, uy)
        return EvaluatedValue.CircleVal(center, (p1 - center).length())
    }

    // ---- Tangents, Polar & Diameter ----

    fun tangentsPointToCircle(p: Vec2, c: EvaluatedValue.CircleVal): List<EvaluatedValue.LineVal> {
        val v = p - c.center
        val d = v.length()
        if (d < c.radius - 1e-5) return emptyList()
        if (abs(d - c.radius) <= 1e-5) {
            val dir = v.perp()
            return listOfNotNull(lineFromPoints(p, p + dir))
        }
        val baseAngle = atan2(v.y, v.x)
        val alpha = acos((c.radius / d).coerceIn(-1.0, 1.0))
        val t1 = Vec2(c.center.x + c.radius * cos(baseAngle + alpha), c.center.y + c.radius * sin(baseAngle + alpha))
        val t2 = Vec2(c.center.x + c.radius * cos(baseAngle - alpha), c.center.y + c.radius * sin(baseAngle - alpha))
        return listOfNotNull(lineFromPoints(p, t1), lineFromPoints(p, t2))
    }

    fun commonTangentsTwoCircles(c1: EvaluatedValue.CircleVal, c2: EvaluatedValue.CircleVal): List<EvaluatedValue.LineVal> {
        val out = mutableListOf<EvaluatedValue.LineVal>()
        val dVec = c2.center - c1.center
        val d = dVec.length()
        if (d < EPS) return emptyList()
        val base = atan2(dVec.y, dVec.x)
        // External tangents
        if (d >= abs(c1.radius - c2.radius)) {
            val cosA = ((c1.radius - c2.radius) / d).coerceIn(-1.0, 1.0)
            val alpha = acos(cosA)
            for (sign in listOf(1.0, -1.0)) {
                val theta = base + sign * alpha
                val p1 = Vec2(c1.center.x + c1.radius * cos(theta), c1.center.y + c1.radius * sin(theta))
                val p2 = Vec2(c2.center.x + c2.radius * cos(theta), c2.center.y + c2.radius * sin(theta))
                lineFromPoints(p1, p2)?.let { out.add(it) }
            }
        }
        // Internal tangents
        if (d >= c1.radius + c2.radius) {
            val cosA = ((c1.radius + c2.radius) / d).coerceIn(-1.0, 1.0)
            val alpha = acos(cosA)
            for (sign in listOf(1.0, -1.0)) {
                val theta = base + sign * alpha
                val p1 = Vec2(c1.center.x + c1.radius * cos(theta), c1.center.y + c1.radius * sin(theta))
                val p2 = Vec2(c2.center.x - c2.radius * cos(theta), c2.center.y - c2.radius * sin(theta))
                lineFromPoints(p1, p2)?.let { out.add(it) }
            }
        }
        return out
    }

    fun polarLineOfConic(p: Vec2, conic: EvaluatedValue.ConicVal): EvaluatedValue.LineVal? {
        // Polar of (x0, y0) wrt A x^2 + B x y + C y^2 + D x + E y + F = 0:
        // (2A x0 + B y0 + D) x + (B x0 + 2C y0 + E) y + (D x0 + E y0 + 2F) = 0
        val la = 2 * conic.a * p.x + conic.b * p.y + conic.d
        val lb = conic.b * p.x + 2 * conic.c * p.y + conic.e
        val lc = -(conic.d * p.x + conic.e * p.y + 2 * conic.f)
        return lineFromEquation(la, lb, lc)
    }

    fun conicFromCircle(c: EvaluatedValue.CircleVal): EvaluatedValue.ConicVal {
        // (x - cx)^2 + (y - cy)^2 - r^2 = 0
        return EvaluatedValue.ConicVal(
            a = 1.0, b = 0.0, c = 1.0,
            d = -2 * c.center.x, e = -2 * c.center.y,
            f = c.center.x * c.center.x + c.center.y * c.center.y - c.radius * c.radius,
            kind = ConicKind.CIRCLE,
            center = c.center,
            branches = sampleCircle(c),
            area = PI * c.radius * c.radius
        )
    }

    fun diameterLineOfConic(dir: Vec2, conic: EvaluatedValue.ConicVal): EvaluatedValue.LineVal? {
        // Conjugate diameter of direction (dx, dy):
        // (2A dx + B dy) x + (B dx + 2C dy) y + (D dx + E dy) = 0
        val la = 2 * conic.a * dir.x + conic.b * dir.y
        val lb = conic.b * dir.x + 2 * conic.c * dir.y
        val lc = -(conic.d * dir.x + conic.e * dir.y)
        return lineFromEquation(la, lb, lc)
    }

    fun tangentsPointToConic(p: Vec2, conic: EvaluatedValue.ConicVal): List<EvaluatedValue.LineVal> {
        val polar = polarLineOfConic(p, conic) ?: return emptyList()
        val contacts = intersectLineConic(polar, conic)
        if (contacts.isEmpty()) {
            // Check if p is on the conic itself -> polar IS the tangent!
            val valAtP = conic.a * p.x * p.x + conic.b * p.x * p.y + conic.c * p.y * p.y + conic.d * p.x + conic.e * p.y + conic.f
            return if (abs(valAtP) < 1e-2) listOf(polar) else emptyList()
        }
        return contacts.mapNotNull { q -> lineFromPoints(p, q) }
    }

    /** Tangents to a circle or general conic parallel to direction dir (a*x + b*y = c with normal (-dir.y, dir.x)) */
    fun tangentsParallelToLineConic(line: EvaluatedValue.LineVal, conic: EvaluatedValue.ConicVal): List<EvaluatedValue.LineVal> {
        val dir = Vec2(-line.b, line.a).normalized()
        val diameter = diameterLineOfConic(dir, conic) ?: return emptyList()
        val contacts = intersectLineConic(diameter, conic)
        return contacts.mapNotNull { q -> lineFromPoints(q, q + dir) }
    }

    fun tangentsParallelToLineCircle(line: EvaluatedValue.LineVal, circle: EvaluatedValue.CircleVal): List<EvaluatedValue.LineVal> {
        val normal = Vec2(line.a, line.b).normalized()
        val dir = Vec2(-normal.y, normal.x)
        val p1 = circle.center + normal * circle.radius
        val p2 = circle.center - normal * circle.radius
        return listOfNotNull(lineFromPoints(p1, p1 + dir), lineFromPoints(p2, p2 + dir))
    }

    // ---- Conic Builders & 5-Point Conic Solver ----

    fun buildEllipse(f1: Vec2, f2: Vec2, pt: Vec2): EvaluatedValue.ConicVal? {
        val center = (f1 + f2) * 0.5
        val cDist = (f2 - f1).length() * 0.5
        val aAxis = ((pt - f1).length() + (pt - f2).length()) * 0.5
        if (aAxis <= cDist + 1e-5) return null
        val bAxis = sqrt(aAxis * aAxis - cDist * cDist)
        val angle = atan2(f2.y - f1.y, f2.x - f1.x)
        val cosA = cos(angle); val sinA = sin(angle)
        val pts = (0..144).map { i ->
            val t = i * 2 * PI / 144.0
            val lx = aAxis * cos(t)
            val ly = bAxis * sin(t)
            Vec2(center.x + lx * cosA - ly * sinA, center.y + lx * sinA + ly * cosA)
        }
        // Implicit coefficients
        val invA2 = 1.0 / (aAxis * aAxis)
        val invB2 = 1.0 / (bAxis * bAxis)
        val A = cosA * cosA * invA2 + sinA * sinA * invB2
        val B = 2 * cosA * sinA * (invA2 - invB2)
        val C = sinA * sinA * invA2 + cosA * cosA * invB2
        val D = -2 * A * center.x - B * center.y
        val E = -B * center.x - 2 * C * center.y
        val F = A * center.x * center.x + B * center.x * center.y + C * center.y * center.y - 1.0
        return EvaluatedValue.ConicVal(A, B, C, D, E, F, ConicKind.ELLIPSE, center, listOf(pts), area = PI * aAxis * bAxis)
    }

    fun buildHyperbola(f1: Vec2, f2: Vec2, pt: Vec2): EvaluatedValue.ConicVal? {
        val center = (f1 + f2) * 0.5
        val cDist = (f2 - f1).length() * 0.5
        val aAxis = abs((pt - f1).length() - (pt - f2).length()) * 0.5
        if (aAxis < 1e-4 || aAxis >= cDist - 1e-4) return null
        val bAxis = sqrt(cDist * cDist - aAxis * aAxis)
        val angle = atan2(f2.y - f1.y, f2.x - f1.x)
        val cosA = cos(angle); val sinA = sin(angle)
        val branch1 = mutableListOf<Vec2>()
        val branch2 = mutableListOf<Vec2>()
        val steps = 80
        val maxT = 3.2
        for (i in -steps..steps) {
            val t = i * maxT / steps
            val lx = aAxis * cosh(t)
            val ly = bAxis * sinh(t)
            branch1.add(Vec2(center.x + lx * cosA - ly * sinA, center.y + lx * sinA + ly * cosA))
            branch2.add(Vec2(center.x - lx * cosA - ly * sinA, center.y - lx * sinA + ly * cosA))
        }
        val invA2 = 1.0 / (aAxis * aAxis)
        val invB2 = 1.0 / (bAxis * bAxis)
        val A = cosA * cosA * invA2 - sinA * sinA * invB2
        val B = 2 * cosA * sinA * (invA2 + invB2)
        val C = sinA * sinA * invA2 - cosA * cosA * invB2
        val D = -2 * A * center.x - B * center.y
        val E = -B * center.x - 2 * C * center.y
        val F = A * center.x * center.x + B * center.x * center.y + C * center.y * center.y - 1.0
        return EvaluatedValue.ConicVal(A, B, C, D, E, F, ConicKind.HYPERBOLA, center, listOf(branch1, branch2))
    }

    fun buildParabola(focus: Vec2, directrix: EvaluatedValue.LineVal): EvaluatedValue.ConicVal? {
        val signedDist = directrix.a * focus.x + directrix.b * focus.y - directrix.c
        if (abs(signedDist) < 1e-5) return null
        val foot = Vec2(focus.x - directrix.a * signedDist, focus.y - directrix.b * signedDist)
        val vertex = (focus + foot) * 0.5
        val p = abs(signedDist) * 0.5 // focal distance
        val axisDir = (focus - foot).normalized()
        val perpDir = axisDir.perp()
        val pts = (-90..90).map { i ->
            val u = i * 0.45
            val v = (u * u) / (4.0 * p)
            vertex + perpDir * u + axisDir * v
        }
        // Implicit: (x - fx)^2 + (y - fy)^2 - (ax + by - c)^2 = 0
        val la = directrix.a; val lb = directrix.b; val lc = directrix.c
        val A = 1.0 - la * la
        val B = -2.0 * la * lb
        val C = 1.0 - lb * lb
        val D = -2.0 * focus.x + 2.0 * la * lc
        val E = -2.0 * focus.y + 2.0 * lb * lc
        val F = focus.x * focus.x + focus.y * focus.y - lc * lc
        return EvaluatedValue.ConicVal(A, B, C, D, E, F, ConicKind.PARABOLA, vertex, listOf(pts))
    }

    /** Solve general conic A x^2 + B x y + C y^2 + D x + E y + F = 0 through 5 points */
    fun buildConicFivePoints(pts: List<Vec2>): EvaluatedValue.ConicVal? {
        if (pts.size < 5) return null
        // 5x6 homogeneous system M * [A,B,C,D,E,F]^T = 0 -> Gaussian elimination to find nullspace
        val m = Array(5) { i ->
            val p = pts[i]
            doubleArrayOf(p.x * p.x, p.x * p.y, p.y * p.y, p.x, p.y, 1.0)
        }
        val pivotCols = IntArray(5) { -1 }
        var row = 0
        for (col in 0 until 6) {
            if (row >= 5) break
            var best = row
            for (r in row until 5) {
                if (abs(m[r][col]) > abs(m[best][col])) best = r
            }
            if (abs(m[best][col]) < 1e-10) continue
            val tmp = m[row]; m[row] = m[best]; m[best] = tmp
            val pv = m[row][col]
            for (c in col until 6) m[row][c] /= pv
            for (r in 0 until 5) {
                if (r != row && abs(m[r][col]) > 1e-12) {
                    val factor = m[r][col]
                    for (c in col until 6) m[r][c] -= factor * m[row][c]
                }
            }
            pivotCols[row] = col
            row++
        }
        // Find free column
        val pivotSet = pivotCols.filter { it >= 0 }.toSet()
        val freeCol = (0 until 6).lastOrNull { it !in pivotSet } ?: return null
        val coeffs = DoubleArray(6)
        coeffs[freeCol] = 1.0
        for (r in 0 until 5) {
            val pc = pivotCols[r]
            if (pc >= 0) coeffs[pc] = -m[r][freeCol]
        }
        return buildConicFromEquation(coeffs[0], coeffs[1], coeffs[2], coeffs[3], coeffs[4], coeffs[5])
    }

    fun buildConicFromEquation(a: Double, b: Double, c: Double, d: Double, e: Double, f: Double): EvaluatedValue.ConicVal? {
        if (abs(a) + abs(b) + abs(c) < EPS) return null
        val disc = b * b - 4 * a * c
        val theta = 0.5 * atan2(b, a - c)
        val cosT = cos(theta); val sinT = sin(theta)
        // Rotated coefficients A' u^2 + C' v^2 + D' u + E' v + F = 0
        val ap = a * cosT * cosT + b * cosT * sinT + c * sinT * sinT
        val cp = a * sinT * sinT - b * cosT * sinT + c * cosT * cosT
        val dp = d * cosT + e * sinT
        val ep = -d * sinT + e * cosT

        fun toWorld(u: Double, v: Double) = Vec2(u * cosT - v * sinT, u * sinT + v * cosT)

        if (abs(ap) > 1e-7 && abs(cp) > 1e-7) {
            val u0 = -dp / (2 * ap)
            val v0 = -ep / (2 * cp)
            val rhs = ap * u0 * u0 + cp * v0 * v0 - f
            val center = toWorld(u0, v0)
            if (abs(rhs) < 1e-7) {
                return EvaluatedValue.ConicVal(a, b, c, d, e, f, ConicKind.DEGENERATE, center, emptyList())
            }
            val s1 = rhs / ap
            val s2 = rhs / cp
            return when {
                s1 > 0 && s2 > 0 -> {
                    val rx = sqrt(s1); val ry = sqrt(s2)
                    val pts = (0..144).map { i ->
                        val t = i * 2 * PI / 144.0
                        toWorld(u0 + rx * cos(t), v0 + ry * sin(t))
                    }
                    val kind = if (abs(rx - ry) < 1e-4) ConicKind.CIRCLE else ConicKind.ELLIPSE
                    EvaluatedValue.ConicVal(a, b, c, d, e, f, kind, center, listOf(pts), area = PI * rx * ry)
                }
                s1 > 0 && s2 < 0 -> {
                    val rx = sqrt(s1); val ry = sqrt(-s2)
                    val b1 = (-70..70).map { i -> val t = i * 0.045; toWorld(u0 + rx * cosh(t), v0 + ry * sinh(t)) }
                    val b2 = (-70..70).map { i -> val t = i * 0.045; toWorld(u0 - rx * cosh(t), v0 + ry * sinh(t)) }
                    EvaluatedValue.ConicVal(a, b, c, d, e, f, ConicKind.HYPERBOLA, center, listOf(b1, b2))
                }
                s1 < 0 && s2 > 0 -> {
                    val rx = sqrt(-s1); val ry = sqrt(s2)
                    val b1 = (-70..70).map { i -> val t = i * 0.045; toWorld(u0 + rx * sinh(t), v0 + ry * cosh(t)) }
                    val b2 = (-70..70).map { i -> val t = i * 0.045; toWorld(u0 + rx * sinh(t), v0 - ry * cosh(t)) }
                    EvaluatedValue.ConicVal(a, b, c, d, e, f, ConicKind.HYPERBOLA, center, listOf(b1, b2))
                }
                else -> null
            }
        } else {
            // Parabola case: one of ap or cp is ~0
            val pts = if (abs(ap) > 1e-7 && abs(ep) > 1e-7) {
                val u0 = -dp / (2 * ap)
                (-90..90).map { i ->
                    val u = u0 + i * 0.35
                    val v = -(ap * u * u + dp * u + f) / ep
                    toWorld(u, v)
                }
            } else if (abs(cp) > 1e-7 && abs(dp) > 1e-7) {
                val v0 = -ep / (2 * cp)
                (-90..90).map { i ->
                    val v = v0 + i * 0.35
                    val u = -(cp * v * v + ep * v + f) / dp
                    toWorld(u, v)
                }
            } else emptyList()
            val kind = if (abs(disc) < 1e-4) ConicKind.PARABOLA else ConicKind.DEGENERATE
            return EvaluatedValue.ConicVal(a, b, c, d, e, f, kind, pts.getOrNull(pts.size / 2), if (pts.isEmpty()) emptyList() else listOf(pts))
        }
    }

    // ---- Best Fit Line (Ordinary Least Squares) ----

    fun bestFitLine(points: List<Vec2>): EvaluatedValue.LineVal? {
        if (points.size < 2) return null
        val n = points.size.toDouble()
        val meanX = points.sumOf { it.x } / n
        val meanY = points.sumOf { it.y } / n
        var sxx = 0.0
        var sxy = 0.0
        for (p in points) {
            val dx = p.x - meanX
            val dy = p.y - meanY
            sxx += dx * dx
            sxy += dx * dy
        }
        return if (sxx < EPS) {
            lineFromPoints(Vec2(meanX, meanY), Vec2(meanX, meanY + 1.0))
        } else {
            val m = sxy / sxx
            val b = meanY - m * meanX
            lineFromPoints(Vec2(meanX, meanY), Vec2(meanX + 1.0, m * (meanX + 1.0) + b))
        }
    }

    // ---- Polygon Area & Point-in-Polygon ----

    fun signedPolygonArea(verts: List<Vec2>): Double {
        if (verts.size < 3) return 0.0
        var sum = 0.0
        for (i in verts.indices) {
            val a = verts[i]
            val b = verts[(i + 1) % verts.size]
            sum += a.x * b.y - b.x * a.y
        }
        return sum * 0.5
    }

    fun polygonArea(verts: List<Vec2>): Double = abs(signedPolygonArea(verts))

    fun polygonPerimeter(verts: List<Vec2>): Double {
        if (verts.size < 2) return 0.0
        var sum = 0.0
        for (i in verts.indices) {
            sum += (verts[(i + 1) % verts.size] - verts[i]).length()
        }
        return sum
    }

    fun pointInPolygon(p: Vec2, verts: List<Vec2>): Boolean {
        var inside = false
        var j = verts.lastIndex
        for (i in verts.indices) {
            val xi = verts[i].x; val yi = verts[i].y
            val xj = verts[j].x; val yj = verts[j].y
            val intersect = ((yi > p.y) != (yj > p.y)) &&
                    (p.x < (xj - xi) * (p.y - yi) / ((yj - yi) + 1e-12) + xi)
            if (intersect) inside = !inside
            j = i
        }
        return inside
    }

    // ---- Geometric Transformations ----

    fun reflectPointLine(p: Vec2, l: EvaluatedValue.LineVal): Vec2 {
        val d = l.a * p.x + l.b * p.y - l.c
        return Vec2(p.x - 2 * l.a * d, p.y - 2 * l.b * d)
    }

    fun reflectPointPoint(p: Vec2, c: Vec2): Vec2 = Vec2(2 * c.x - p.x, 2 * c.y - p.y)

    fun invertPointCircle(p: Vec2, c: EvaluatedValue.CircleVal): Vec2? {
        val v = p - c.center
        val dSq = v.lengthSq()
        if (dSq < 1e-10) return null
        val scale = (c.radius * c.radius) / dSq
        return c.center + v * scale
    }

    fun rotatePoint(p: Vec2, c: Vec2, angleRad: Double): Vec2 {
        val v = p - c
        val cosA = cos(angleRad); val sinA = sin(angleRad)
        return Vec2(c.x + v.x * cosA - v.y * sinA, c.y + v.x * sinA + v.y * cosA)
    }

    fun dilatePoint(p: Vec2, c: Vec2, factor: Double): Vec2 = c + (p - c) * factor

    fun transformValue(value: EvaluatedValue, ptTransform: (Vec2) -> Vec2?): EvaluatedValue {
        return when (value) {
            is EvaluatedValue.PointVal -> ptTransform(value.pos)?.let { EvaluatedValue.PointVal(it, value.isComplex) } ?: EvaluatedValue.Undefined
            is EvaluatedValue.SegmentVal -> {
                val a = ptTransform(value.p1) ?: return EvaluatedValue.Undefined
                val b = ptTransform(value.p2) ?: return EvaluatedValue.Undefined
                EvaluatedValue.SegmentVal(a, b, (b - a).length())
            }
            is EvaluatedValue.LineVal -> {
                val a = ptTransform(value.p1) ?: return EvaluatedValue.Undefined
                val b = ptTransform(value.p2) ?: return EvaluatedValue.Undefined
                lineFromPoints(a, b) ?: EvaluatedValue.Undefined
            }
            is EvaluatedValue.RayVal -> {
                val a = ptTransform(value.start) ?: return EvaluatedValue.Undefined
                val b = ptTransform(value.start + value.dir) ?: return EvaluatedValue.Undefined
                EvaluatedValue.RayVal(a, (b - a).normalized())
            }
            is EvaluatedValue.VectorVal -> {
                val a = ptTransform(value.start) ?: return EvaluatedValue.Undefined
                val b = ptTransform(value.end) ?: return EvaluatedValue.Undefined
                EvaluatedValue.VectorVal(a, b, b.x - a.x, b.y - a.y)
            }
            is EvaluatedValue.PolygonVal -> {
                val vs = value.vertices.mapNotNull(ptTransform)
                if (vs.size < 3) EvaluatedValue.Undefined
                else EvaluatedValue.PolygonVal(vs, polygonArea(vs), polygonPerimeter(vs))
            }
            is EvaluatedValue.CircleVal -> {
                // Transform 3 points on circle so inversion & reflection & dilation all work accurately!
                val p1 = ptTransform(Vec2(value.center.x + value.radius, value.center.y))
                val p2 = ptTransform(Vec2(value.center.x, value.center.y + value.radius))
                val p3 = ptTransform(Vec2(value.center.x - value.radius, value.center.y))
                if (p1 == null || p2 == null || p3 == null) EvaluatedValue.Undefined
                else circumcircle(p1, p2, p3) ?: lineFromPoints(p1, p2) ?: EvaluatedValue.Undefined
            }
            is EvaluatedValue.ArcVal -> {
                val pStart = Vec2(value.center.x + value.radius * cos(value.startAngleRad), value.center.y + value.radius * sin(value.startAngleRad))
                val midAng = value.startAngleRad + value.sweepAngleRad * 0.5
                val pMid = Vec2(value.center.x + value.radius * cos(midAng), value.center.y + value.radius * sin(midAng))
                val endAng = value.startAngleRad + value.sweepAngleRad
                val pEnd = Vec2(value.center.x + value.radius * cos(endAng), value.center.y + value.radius * sin(endAng))
                val t1 = ptTransform(pStart) ?: return EvaluatedValue.Undefined
                val t2 = ptTransform(pMid) ?: return EvaluatedValue.Undefined
                val t3 = ptTransform(pEnd) ?: return EvaluatedValue.Undefined
                val circ = circumcircle(t1, t2, t3) ?: return EvaluatedValue.Undefined
                val a1 = atan2(t1.y - circ.center.y, t1.x - circ.center.x)
                val a2 = atan2(t2.y - circ.center.y, t2.x - circ.center.x)
                val a3 = atan2(t3.y - circ.center.y, t3.x - circ.center.x)
                val ccw12 = ((a2 - a1) % (2 * PI) + 2 * PI) % (2 * PI)
                val ccw13 = ((a3 - a1) % (2 * PI) + 2 * PI) % (2 * PI)
                val sweep = if (ccw12 <= ccw13) ccw13 else ccw13 - 2 * PI
                val absSweep = abs(sweep)
                EvaluatedValue.ArcVal(circ.center, circ.radius, a1, sweep, value.isSector, circ.radius * absSweep, 0.5 * circ.radius * circ.radius * absSweep)
            }
            is EvaluatedValue.ConicVal -> {
                val branches = value.branches.map { br -> br.mapNotNull(ptTransform) }.filter { it.size >= 2 }
                val c = value.center?.let(ptTransform)
                val newArea = if (value.area != null && branches.isNotEmpty() && branches[0].size >= 3) {
                    polygonArea(branches[0])
                } else value.area
                value.copy(center = c, branches = branches, area = newArea)
            }
            is EvaluatedValue.PolylineVal -> {
                val pts = value.points.mapNotNull(ptTransform)
                if (pts.size < 2) EvaluatedValue.Undefined
                else EvaluatedValue.PolylineVal(pts, (0 until pts.lastIndex).sumOf { (pts[it + 1] - pts[it]).length() })
            }
            else -> EvaluatedValue.Undefined
        }
    }

    /** Exact circle inversion (Reflect about Circle) where lines not through center map to circles through center */
    fun invertValueCircle(value: EvaluatedValue, circle: EvaluatedValue.CircleVal): EvaluatedValue {
        if (value is EvaluatedValue.LineVal) {
            val d = distancePointToLine(circle.center, value)
            if (d < 1e-6) return value // Line passing through inversion center maps to itself!
            val foot = projectPointOnLine(circle.center, value).first
            val invFoot = invertPointCircle(foot, circle) ?: return EvaluatedValue.Undefined
            val imgCenter = (circle.center + invFoot) * 0.5
            val imgRadius = (invFoot - circle.center).length() * 0.5
            return EvaluatedValue.CircleVal(imgCenter, imgRadius)
        }
        return transformValue(value) { p -> invertPointCircle(p, circle) }
    }

    // ---- Freehand Shape Recognition ----

    sealed class RecognizedShape {
        data class PointShape(val p: Vec2) : RecognizedShape()
        data class SegmentShape(val p1: Vec2, val p2: Vec2) : RecognizedShape()
        data class CircleShape(val center: Vec2, val radius: Double) : RecognizedShape()
        data class PolygonShape(val vertices: List<Vec2>) : RecognizedShape()
    }

    fun recognizeFreehandShape(points: List<Vec2>, worldScaleTolerance: Double): RecognizedShape {
        if (points.size < 3) return RecognizedShape.PointShape(points.firstOrNull() ?: Vec2(0.0, 0.0))
        val minX = points.minOf { it.x }; val maxX = points.maxOf { it.x }
        val minY = points.minOf { it.y }; val maxY = points.maxOf { it.y }
        val diag = hypot(maxX - minX, maxY - minY)
        if (diag < worldScaleTolerance * 0.8) {
            val avg = Vec2(points.sumOf { it.x } / points.size, points.sumOf { it.y } / points.size)
            return RecognizedShape.PointShape(avg)
        }
        // Check straight line / segment
        val line = lineFromPoints(points.first(), points.last())
        if (line != null) {
            val maxDev = points.maxOf { distancePointToLine(it, line) }
            if (maxDev < diag * 0.11) {
                return RecognizedShape.SegmentShape(points.first(), points.last())
            }
        }
        // Check closed shape (circle vs polygon)
        val closedDist = (points.first() - points.last()).length()
        val isClosed = closedDist < diag * 0.35
        if (isClosed) {
            val center = Vec2((minX + maxX) * 0.5, (minY + maxY) * 0.5)
            val radii = points.map { (it - center).length() }
            val avgR = radii.average()
            val rmsErr = sqrt(radii.map { (it - avgR) * (it - avgR) }.average())
            if (avgR > EPS && rmsErr / avgR < 0.16) {
                return RecognizedShape.CircleShape(center, avgR)
            }
            // Simplify to polygon via Ramer-Douglas-Peucker
            val simplified = rdpSimplify(points, diag * 0.08).toMutableList()
            if (simplified.size > 3 && (simplified.first() - simplified.last()).length() < diag * 0.25) {
                simplified.removeAt(simplified.lastIndex)
            }
            if (simplified.size >= 3) {
                return RecognizedShape.PolygonShape(simplified.take(8))
            }
        }
        return RecognizedShape.SegmentShape(points.first(), points.last())
    }

    private fun rdpSimplify(pts: List<Vec2>, epsilon: Double): List<Vec2> {
        if (pts.size < 3) return pts
        val line = lineFromPoints(pts.first(), pts.last()) ?: return listOf(pts.first(), pts.last())
        var maxDist = 0.0
        var index = 0
        for (i in 1 until pts.lastIndex) {
            val d = distancePointToLine(pts[i], line)
            if (d > maxDist) { maxDist = d; index = i }
        }
        return if (maxDist > epsilon) {
            val left = rdpSimplify(pts.subList(0, index + 1), epsilon)
            val right = rdpSimplify(pts.subList(index, pts.size), epsilon)
            left.dropLast(1) + right
        } else {
            listOf(pts.first(), pts.last())
        }
    }

    // ---- Geometric Relation Inspector ----

    fun analyzeRelation(o1: GeoObject, o2: GeoObject, prefs: AppPreferences): List<String> {
        val findings = mutableListOf<String>()
        val v1 = o1.evaluated
        val v2 = o2.evaluated
        if (v1 is EvaluatedValue.Undefined || v2 is EvaluatedValue.Undefined) {
            return listOf("One or both objects are undefined.")
        }
        val l1 = asInfiniteLine(v1)
        val l2 = asInfiniteLine(v2)
        if (l1 != null && l2 != null) {
            val cross = abs(l1.a * l2.b - l2.a * l1.b)
            val dot = abs(l1.a * l2.a + l1.b * l2.b)
            if (cross < 1e-4) {
                val dist = distancePointToLine(l1.p1, l2)
                if (dist < 1e-4) findings.add("${o1.name} and ${o2.name} are coincident (equal lines).")
                else findings.add("${o1.name} and ${o2.name} are parallel (distance = ${formatNumber(dist, prefs)}).")
            } else {
                if (dot < 1e-4) findings.add("${o1.name} and ${o2.name} are perpendicular (90°).")
                val inter = intersectLineLine(l1, l2)
                if (inter != null) {
                    findings.add("${o1.name} and ${o2.name} intersect at (${formatNumber(inter.x, prefs)}, ${formatNumber(inter.y, prefs)}).")
                }
            }
        }
        if (v1 is EvaluatedValue.SegmentVal && v2 is EvaluatedValue.SegmentVal) {
            if (abs(v1.length - v2.length) < 1e-4) {
                findings.add("${o1.name} and ${o2.name} have equal length (${formatNumber(v1.length, prefs)}).")
            } else {
                findings.add("Length(${o1.name}) = ${formatNumber(v1.length, prefs)}, Length(${o2.name}) = ${formatNumber(v2.length, prefs)}.")
            }
        }
        if (v1 is EvaluatedValue.PolygonVal && v2 is EvaluatedValue.PolygonVal) {
            if (abs(v1.area - v2.area) < 1e-4) {
                findings.add("${o1.name} and ${o2.name} have equal area (${formatNumber(v1.area, prefs)}).")
            } else {
                findings.add("Area(${o1.name}) = ${formatNumber(v1.area, prefs)}, Area(${o2.name}) = ${formatNumber(v2.area, prefs)}.")
            }
        }
        if (v1 is EvaluatedValue.PointVal && v2 is EvaluatedValue.PointVal) {
            val d = (v1.pos - v2.pos).length()
            if (d < 1e-4) findings.add("${o1.name} and ${o2.name} are equal.")
            else findings.add("Distance(${o1.name}, ${o2.name}) = ${formatNumber(d, prefs)}.")
        }
        if (v1 is EvaluatedValue.PointVal && l2 != null) {
            val d = distancePointToLine(v1.pos, l2)
            if (d < 1e-3) findings.add("${o1.name} lies on ${o2.name}.")
            else findings.add("${o1.name} does not lie on ${o2.name} (distance = ${formatNumber(d, prefs)}).")
        }
        if (v2 is EvaluatedValue.PointVal && l1 != null) {
            val d = distancePointToLine(v2.pos, l1)
            if (d < 1e-3) findings.add("${o2.name} lies on ${o1.name}.")
            else findings.add("${o2.name} does not lie on ${o1.name} (distance = ${formatNumber(d, prefs)}).")
        }
        if (v1 is EvaluatedValue.CircleVal && v2 is EvaluatedValue.CircleVal) {
            val d = (v1.center - v2.center).length()
            if (abs(v1.radius - v2.radius) < 1e-4) findings.add("${o1.name} and ${o2.name} have equal radius (${formatNumber(v1.radius, prefs)}).")
            when {
                d < 1e-4 && abs(v1.radius - v2.radius) < 1e-4 -> findings.add("${o1.name} and ${o2.name} are identical.")
                abs(d - (v1.radius + v2.radius)) < 1e-3 || abs(d - abs(v1.radius - v2.radius)) < 1e-3 -> findings.add("${o1.name} and ${o2.name} are tangent.")
                d < v1.radius + v2.radius && d > abs(v1.radius - v2.radius) -> findings.add("${o1.name} and ${o2.name} intersect in 2 points.")
                else -> findings.add("${o1.name} and ${o2.name} do not intersect.")
            }
        }
        if (v1 is EvaluatedValue.PointVal && v2 is EvaluatedValue.CircleVal) {
            val d = (v1.pos - v2.center).length()
            when {
                abs(d - v2.radius) < 1e-3 -> findings.add("${o1.name} lies on ${o2.name}.")
                d < v2.radius -> findings.add("${o1.name} lies inside ${o2.name} (distance to center = ${formatNumber(d, prefs)}).")
                else -> findings.add("${o1.name} lies outside ${o2.name} (distance to circle = ${formatNumber(d - v2.radius, prefs)}).")
            }
        }
        if (v2 is EvaluatedValue.PointVal && v1 is EvaluatedValue.CircleVal) {
            val d = (v2.pos - v1.center).length()
            when {
                abs(d - v1.radius) < 1e-3 -> findings.add("${o2.name} lies on ${o1.name}.")
                d < v1.radius -> findings.add("${o2.name} lies inside ${o1.name} (distance to center = ${formatNumber(d, prefs)}).")
                else -> findings.add("${o2.name} lies outside ${o1.name} (distance to circle = ${formatNumber(d - v1.radius, prefs)}).")
            }
        }
        if (l1 != null && v2 is EvaluatedValue.CircleVal) {
            val d = distancePointToLine(v2.center, l1)
            when {
                abs(d - v2.radius) < 1e-3 -> findings.add("${o1.name} is tangent to ${o2.name}.")
                d < v2.radius -> findings.add("${o1.name} intersects ${o2.name} in 2 points.")
                else -> findings.add("${o1.name} and ${o2.name} do not intersect (distance = ${formatNumber(d - v2.radius, prefs)}).")
            }
        }
        if (l2 != null && v1 is EvaluatedValue.CircleVal) {
            val d = distancePointToLine(v1.center, l2)
            when {
                abs(d - v1.radius) < 1e-3 -> findings.add("${o2.name} is tangent to ${o1.name}.")
                d < v1.radius -> findings.add("${o2.name} intersects ${o1.name} in 2 points.")
                else -> findings.add("${o2.name} and ${o1.name} do not intersect (distance = ${formatNumber(d - v1.radius, prefs)}).")
            }
        }
        if (findings.isEmpty()) {
            val pts = intersectObjects(v1, v2)
            if (pts.isNotEmpty()) findings.add("${o1.name} and ${o2.name} intersect at ${pts.size} point(s).")
            else findings.add("No special geometric relation found between ${o1.name} and ${o2.name}.")
        }
        return findings
    }

    // ---- Formatting Engine honoring all Options/Preferences ----

    fun formatNumber(value: Double, prefs: AppPreferences): String {
        if (!value.isFinite()) return "?"
        val clean = if (abs(value) < 1e-11) 0.0 else value
        val mode = prefs.roundingMode
        return try {
            if (mode.isSigFigs) {
                val bd = BigDecimal(clean, MathContext(mode.places, JavaRoundingMode.HALF_UP))
                bd.stripTrailingZeros().toPlainString()
            } else {
                val bd = BigDecimal.valueOf(clean).setScale(mode.places, JavaRoundingMode.HALF_UP)
                val s = bd.stripTrailingZeros().toPlainString()
                if (s == "-0") "0" else s
            }
        } catch (_: Exception) {
            "%.2f".format(clean)
        }
    }

    fun formatAngle(rad: Double, prefs: AppPreferences): String {
        return when (prefs.advanced.angleUnit) {
            AngleUnit.DEGREES -> "${formatNumber(Math.toDegrees(rad), prefs)}°"
            AngleUnit.RADIANS -> "${formatNumber(rad, prefs)} rad"
        }
    }

    fun formatAlgebraDisplay(obj: GeoObject, prefs: AppPreferences): String {
        val v = obj.evaluated
        if (v is EvaluatedValue.Undefined) return "${obj.name} = ?"
        return when (v) {
            is EvaluatedValue.PointVal -> {
                val coordStr = when {
                    v.isComplex || obj.style.coordFormat == CoordFormat.COMPLEX -> {
                        val re = formatNumber(v.pos.x, prefs)
                        val im = formatNumber(abs(v.pos.y), prefs)
                        val sign = if (v.pos.y >= 0) "+" else "-"
                        "$re $sign ${im}i"
                    }
                    obj.style.coordFormat == CoordFormat.POLAR -> {
                        val r = formatNumber(v.pos.length(), prefs)
                        val ang = atan2(v.pos.y, v.pos.x).let { if (it < 0) it + 2 * PI else it }
                        "($r; ${formatAngle(ang, prefs)})"
                    }
                    else -> "(${formatNumber(v.pos.x, prefs)}, ${formatNumber(v.pos.y, prefs)})"
                }
                if (prefs.advanced.coordinateDisplayStyle == CoordinateDisplayStyle.PARENTHESES && !v.isComplex) {
                    "${obj.name}$coordStr"
                } else {
                    "${obj.name} = $coordStr"
                }
            }
            is EvaluatedValue.LineVal -> {
                val eq = when (obj.style.equationFormat) {
                    EquationFormat.SLOPE_INTERCEPT -> {
                        if (abs(v.b) < 1e-6) {
                            "x = ${formatNumber(v.c / v.a, prefs)}"
                        } else {
                            val m = -v.a / v.b
                            val bInt = v.c / v.b
                            val bSign = if (bInt >= 0) "+" else "-"
                            "y = ${formatNumber(m, prefs)}x $bSign ${formatNumber(abs(bInt), prefs)}"
                        }
                    }
                    EquationFormat.STANDARD -> {
                        val bSign = if (v.b >= 0) "+" else "-"
                        "${formatNumber(v.a, prefs)}x $bSign ${formatNumber(abs(v.b), prefs)}y = ${formatNumber(v.c, prefs)}"
                    }
                    EquationFormat.PARAMETRIC -> {
                        val d = (v.p2 - v.p1).normalized()
                        "X = (${formatNumber(v.p1.x, prefs)}, ${formatNumber(v.p1.y, prefs)}) + t(${formatNumber(d.x, prefs)}, ${formatNumber(d.y, prefs)})"
                    }
                }
                "${obj.name}: $eq"
            }
            is EvaluatedValue.SegmentVal -> "${obj.name} = ${formatNumber(v.length, prefs)}"
            is EvaluatedValue.RayVal -> "${obj.name}: Ray"
            is EvaluatedValue.VectorVal -> "${obj.name} = (${formatNumber(v.dx, prefs)}, ${formatNumber(v.dy, prefs)})"
            is EvaluatedValue.PolylineVal -> "${obj.name} = ${formatNumber(v.totalLength, prefs)}"
            is EvaluatedValue.PolygonVal -> "${obj.name} = ${formatNumber(v.area, prefs)}"
            is EvaluatedValue.CircleVal -> {
                val h = v.center.x; val k = v.center.y
                val xPart = if (abs(h) < 1e-6) "x²" else "(x ${if (h > 0) "-" else "+"} ${formatNumber(abs(h), prefs)})²"
                val yPart = if (abs(k) < 1e-6) "y²" else "(y ${if (k > 0) "-" else "+"} ${formatNumber(abs(k), prefs)})²"
                "${obj.name}: $xPart + $yPart = ${formatNumber(v.radius * v.radius, prefs)}"
            }
            is EvaluatedValue.ArcVal -> "${obj.name} = ${formatNumber(if (v.isSector) v.sectorArea else v.arcLength, prefs)}"
            is EvaluatedValue.ConicVal -> "${obj.name}: ${v.kind.name.lowercase().replaceFirstChar { it.uppercase() }}"
            is EvaluatedValue.FunctionVal -> "${obj.name}(x) = ${v.expression}"
            is EvaluatedValue.AngleVal -> "${obj.name} = ${formatAngle(v.sweepAngleRad, prefs)}"
            is EvaluatedValue.NumberVal -> if (v.isAngle) "${obj.name} = ${formatAngle(v.value, prefs)}" else "${obj.name} = ${formatNumber(v.value, prefs)}"
            is EvaluatedValue.BooleanVal -> "${obj.name} = ${v.value}"
            is EvaluatedValue.TextVal -> "${obj.name} = \"${v.renderedText}\""
            is EvaluatedValue.ImageVal -> "${obj.name}: Image"
            is EvaluatedValue.ButtonVal -> "${obj.name}: Button(\"${v.caption}\")"
            is EvaluatedValue.InputBoxVal -> "${obj.name}: InputBox"
            is EvaluatedValue.ListVal -> "${obj.name} = ${v.summary}"
            is EvaluatedValue.LocusVal -> "${obj.name}: Locus"
            is EvaluatedValue.PenStrokeVal -> "${obj.name}: PenStroke"
            is EvaluatedValue.SlopeVal -> "${obj.name} = ${formatNumber(v.slope, prefs)}"
            is EvaluatedValue.ParametricCurveVal -> "${obj.name}(${v.paramVar}) = (${v.xExpr}, ${v.yExpr})"
            is EvaluatedValue.InequalityVal -> "${obj.name}: ${v.rawExpr}"
            is EvaluatedValue.IntegralVal -> "${obj.name} = ${formatNumber(v.area, prefs)}"
        }
    }

    fun formatValueOnly(obj: GeoObject, prefs: AppPreferences): String {
        val full = formatAlgebraDisplay(obj, prefs)
        val idx = full.indexOf('=').takeIf { it >= 0 } ?: full.indexOf(':').takeIf { it >= 0 } ?: return full
        return full.substring(idx + 1).trim()
    }

    fun formatCanvasLabel(obj: GeoObject, prefs: AppPreferences): String {
        val cap = obj.caption.ifBlank { obj.name }
        return when (obj.style.labelMode) {
            LabelMode.NAME -> obj.name
            LabelMode.VALUE -> formatValueOnly(obj, prefs)
            LabelMode.NAME_AND_VALUE -> formatAlgebraDisplay(obj, prefs)
            LabelMode.CAPTION -> cap
            LabelMode.CAPTION_AND_VALUE -> "$cap = ${formatValueOnly(obj, prefs)}"
        }
    }

    /** GeoGebra Classic 5 nice tick / major grid step matching rendered axes & grid. */
    fun niceStep(scalePxPerUnit: Double): Double {
        val raw = 75.0 / scalePxPerUnit.coerceAtLeast(1.0)
        val mag = 10.0.pow(floor(log10(raw)))
        val norm = raw / mag
        val step = when {
            norm < 1.5 -> 1.0
            norm < 3.5 -> 2.0
            norm < 7.5 -> 5.0
            else -> 10.0
        }
        return step * mag
    }

    fun resolveAxisStep(axis: AxisSettings, scale: Double): Double = when {
        axis.distancePreset == "π" -> PI
        axis.distancePreset == "π/2" -> PI / 2.0
        axis.manualDistance -> axis.distanceStep.coerceAtLeast(0.05)
        else -> niceStep(scale)
    }

    fun resolveGridSteps(grid: GridSettings, scaleX: Double, scaleY: Double): Pair<Double, Double> {
        val sx = if (grid.manualDistance) grid.distanceX.coerceAtLeast(0.05) else niceStep(scaleX)
        val sy = if (grid.manualDistance) grid.distanceY.coerceAtLeast(0.05) else niceStep(scaleY)
        return sx to sy
    }
}
