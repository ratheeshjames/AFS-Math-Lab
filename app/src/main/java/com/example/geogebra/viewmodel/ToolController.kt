package com.example.geogebra.viewmodel

import com.example.geogebra.engine.ExpressionParser
import com.example.geogebra.engine.GeoKernel
import com.example.geogebra.engine.GeometryMath
import com.example.geogebra.model.*
import kotlin.math.*

/**
 * Hit testing, magnetic snapping, and dialog request models for all 62+ tools.
 */
data class SnapResult(
    val worldPos: Vec2,
    val snapLabel: String? = null,
    val snappedObjectId: String? = null,
    val snappedObjectParam: Double? = null,
    val snappedIntersectionIds: Pair<String, String>? = null
)

sealed class ActiveDialog {
    data object None : ActiveDialog()
    data class SegmentLength(val startPointId: String) : ActiveDialog()
    data class RegularPolygon(val p1Id: String, val p2Id: String) : ActiveDialog()
    data class CircleRadius(val centerId: String) : ActiveDialog()
    data class AngleGivenSize(val legPointId: String, val vertexId: String) : ActiveDialog()
    data class RotateAroundPoint(val sourceId: String, val centerId: String) : ActiveDialog()
    data class DilateFromPoint(val sourceId: String, val centerId: String) : ActiveDialog()
    data class CreateSlider(val screenFracX: Float, val screenFracY: Float) : ActiveDialog()
    data class CreateText(val worldPos: Vec2) : ActiveDialog()
    data class CreateButton(val screenFracX: Float, val screenFracY: Float) : ActiveDialog()
    data class CreateCheckBox(val screenFracX: Float, val screenFracY: Float) : ActiveDialog()
    data class CreateInputBox(val screenFracX: Float, val screenFracY: Float) : ActiveDialog()
    data class RelationResult(val title: String, val findings: List<String>) : ActiveDialog()
    data class FunctionInspector(val funcObjId: String) : ActiveDialog()
    data object CreateNewTool : ActiveDialog()
    data class Preferences(val initialTab: Int = 0, val selectedObjectId: String? = null) : ActiveDialog()
    data object NewConfirm : ActiveDialog()
    data object OpenFile : ActiveDialog()
    data object SaveAs : ActiveDialog()
    data class ExportGraphic(val isSvg: Boolean) : ActiveDialog()
    data object HelpAbout : ActiveDialog()
    data class RenameObject(val objectId: String) : ActiveDialog()
    data class RedefineObject(val objectId: String) : ActiveDialog()
}

sealed class ContextMenuState {
    data object None : ContextMenuState()
    data class ObjectMenu(
        val objectId: String,
        val candidateIds: List<String>,
        val anchorScreenX: Float,
        val anchorScreenY: Float,
        val fromAlgebraView: Boolean = false
    ) : ContextMenuState()
    data class GraphicsMenu(
        val worldPos: Vec2,
        val anchorScreenX: Float,
        val anchorScreenY: Float
    ) : ContextMenuState()
    data class AlgebraViewMenu(
        val anchorScreenX: Float,
        val anchorScreenY: Float
    ) : ContextMenuState()
}

data class DirectIntersectionHit(
    val obj1: GeoObject,
    val obj2: GeoObject,
    val worldPos: Vec2,
    val index: Int
)

object HitTestEngine {

    private val INTERSECTABLE_TYPES = setOf(
        GeoType.LINE, GeoType.SEGMENT, GeoType.RAY, GeoType.VECTOR,
        GeoType.CIRCLE, GeoType.ARC, GeoType.CONIC, GeoType.FUNCTION,
        GeoType.POLYGON, GeoType.POLYLINE, GeoType.PARAMETRIC_CURVE, GeoType.LOCUS
    )

    private fun screenDistPx(a: Vec2, b: Vec2, scaleX: Double, scaleY: Double): Double =
        hypot((a.x - b.x) * scaleX, (a.y - b.y) * scaleY)

    private fun cleanZero(v: Double): Double = if (abs(v) < 1e-11) 0.0 else v

    private fun formatShortCoord(v: Double): String {
        val c = cleanZero(v)
        val r = c.roundToLong()
        return if (abs(c - r) < 1e-6) r.toString() else "%.2f".format(c).trimEnd('0').trimEnd('.')
    }

    private fun buildVarsAndLookup(
        objects: List<GeoObject>
    ): Pair<Map<String, Double>, (String, String) -> Double?> {
        val vars = objects.mapNotNull { o ->
            (o.evaluated as? EvaluatedValue.NumberVal)?.let { o.name to it.value }
        }.toMap()
        val lookup = GeoKernel.buildObjectLookup(objects.associateBy { it.name }, vars)
        return vars to lookup
    }

    fun findHitObject(
        worldPos: Vec2,
        objects: List<GeoObject>,
        scaleX: Double,
        scaleY: Double,
        includeHidden: Boolean = false,
        prefs: AppPreferences? = null,
        includeAxes: Boolean = false,
        allObjects: List<GeoObject> = objects,
        filter: (GeoObject) -> Boolean = { true }
    ): GeoObject? {
        val tol = 22.0 / min(scaleX, scaleY).coerceAtLeast(1.0)
        val (vars, lookup) = buildVarsAndLookup(allObjects)
        val candidates = objects.filter {
            (includeHidden || it.isVisibleEvaluated) && it.style.selectionAllowed && filter(it)
        }
        // Priority 1: Points (pixel distance honors asymmetric axis ratios)
        val hitPt = candidates.filter { it.type == GeoType.POINT }.minByOrNull { o ->
            val p = (o.evaluated as? EvaluatedValue.PointVal)?.pos ?: return@minByOrNull Double.MAX_VALUE
            screenDistPx(p, worldPos, scaleX, scaleY)
        }
        if (hitPt != null) {
            val p = (hitPt.evaluated as? EvaluatedValue.PointVal)?.pos
            if (p != null && screenDistPx(p, worldPos, scaleX, scaleY) <= 27.5) return hitPt
        }

        // Priority 2: Curves, Lines, Segments, Circles, Conics, Functions, Texts
        var best: GeoObject? = null
        var bestDist = tol
        for (o in candidates) {
            if (o.type == GeoType.POINT || o.type == GeoType.POLYGON) continue
            val d = distanceToObject(worldPos, o.evaluated, vars, lookup)
            if (d < bestDist) {
                bestDist = d
                best = o
            }
        }
        if (best != null) return best

        // Priority 2.5: Built-in coordinate axes (xAxis / yAxis) when requested by tools
        if (includeAxes && prefs != null) {
            val axisCandidates = BuiltinAxes.visibleAxes(prefs).filter(filter)
            var bestAxis: GeoObject? = null
            var bestAxisPx = 20.0
            for (ax in axisCandidates) {
                val distPx = when (ax.id) {
                    BuiltinAxes.X_AXIS_ID -> abs(worldPos.y) * scaleY
                    BuiltinAxes.Y_AXIS_ID -> abs(worldPos.x) * scaleX
                    else -> Double.MAX_VALUE
                }
                if (distPx < bestAxisPx) {
                    bestAxisPx = distPx
                    bestAxis = ax
                }
            }
            if (bestAxis != null) return bestAxis
        }

        // Priority 3: Polygons & Circular Sectors (perimeter or interior)
        for (o in candidates.filter { it.type == GeoType.POLYGON || it.type == GeoType.SECTOR }) {
            val d = distanceToObject(worldPos, o.evaluated, vars, lookup)
            if (d < tol || GeometryMath.isPointInsideRegion(worldPos, o.evaluated)) {
                return o
            }
        }
        return null
    }

    /** Returns all hit objects at worldPos sorted by Classic 5 hit priority (Points -> Curves/Lines -> Polygons/Sectors). */
    fun findAllHitObjects(
        worldPos: Vec2,
        objects: List<GeoObject>,
        scaleX: Double,
        scaleY: Double,
        includeHidden: Boolean = false,
        allObjects: List<GeoObject> = objects
    ): List<GeoObject> {
        val tol = 24.0 / min(scaleX, scaleY).coerceAtLeast(1.0)
        val (vars, lookup) = buildVarsAndLookup(allObjects)
        val candidates = objects.filter {
            (includeHidden || it.isVisibleEvaluated) && it.style.selectionAllowed
        }
        val hits = mutableListOf<Pair<Double, GeoObject>>()

        // 1. Points
        candidates.filter { it.type == GeoType.POINT }.forEach { o ->
            val p = (o.evaluated as? EvaluatedValue.PointVal)?.pos ?: return@forEach
            val d = screenDistPx(p, worldPos, scaleX, scaleY)
            if (d <= 30.0) hits.add(d to o)
        }
        val sortedPts = hits.sortedBy { it.first }.map { it.second }

        // 2. Curves, Lines, Segments, Circles, Conics, Functions, Texts, Angles
        val curveHits = mutableListOf<Pair<Double, GeoObject>>()
        for (o in candidates) {
            if (o.type == GeoType.POINT || o.type == GeoType.POLYGON) continue
            val d = distanceToObject(worldPos, o.evaluated, vars, lookup)
            if (d <= tol * 1.15) curveHits.add(d to o)
        }
        val sortedCurves = curveHits.sortedBy { it.first }.map { it.second }

        // 3. Polygons & Sectors
        val polyHits = candidates.filter { it.type == GeoType.POLYGON || it.type == GeoType.SECTOR }.filter { o ->
            distanceToObject(worldPos, o.evaluated, vars, lookup) <= tol || GeometryMath.isPointInsideRegion(worldPos, o.evaluated)
        }

        return (sortedPts + sortedCurves + polyHits).distinctBy { it.id }
    }

    /**
     * Finds the closest direct intersection of any two intersectable objects (including visible xAxis/yAxis)
     * within [maxDistPx] screen pixels of [rawWorld]. Prefers user-curve intersections over (xAxis ∩ yAxis)
     * when both coincide at the origin.
     */
    fun findDirectIntersection(
        rawWorld: Vec2,
        objects: List<GeoObject>,
        prefs: AppPreferences,
        scaleX: Double,
        scaleY: Double,
        xMin: Double = -20.0,
        xMax: Double = 20.0,
        maxDistPx: Double = 20.0,
        excludeIds: Set<String> = emptySet(),
        allObjects: List<GeoObject> = objects
    ): DirectIntersectionHit? {
        val (vars, lookup) = buildVarsAndLookup(allObjects)
        val curves = objects.filter {
            it.isVisibleEvaluated && it.id !in excludeIds && it.type in INTERSECTABLE_TYPES
        }.take(28)
        val axes = BuiltinAxes.visibleAxes(prefs).filter { it.id !in excludeIds }
        val pool = curves + axes

        var bestHit: DirectIntersectionHit? = null
        var bestDistPx = maxDistPx
        var bestIsAxesOnly = true

        for (i in pool.indices) {
            for (j in i + 1 until pool.size) {
                val o1 = pool[i]
                val o2 = pool[j]
                val isAxesOnly = BuiltinAxes.isBuiltinAxisId(o1.id) && BuiltinAxes.isBuiltinAxisId(o2.id)
                val pts = GeometryMath.intersectObjects(o1.evaluated, o2.evaluated, vars, xMin, xMax, lookup)
                pts.forEachIndexed { idx, ip ->
                    val dPx = screenDistPx(ip, rawWorld, scaleX, scaleY)
                    if (dPx <= maxDistPx) {
                        val preferOverBest = when {
                            bestHit == null -> true
                            !isAxesOnly && bestIsAxesOnly && dPx <= bestDistPx + 3.0 -> true
                            isAxesOnly && !bestIsAxesOnly && bestDistPx <= dPx + 3.0 -> false
                            else -> dPx < bestDistPx
                        }
                        if (preferOverBest) {
                            bestHit = DirectIntersectionHit(o1, o2, ip, idx)
                            bestDistPx = dPx
                            bestIsAxesOnly = isAxesOnly
                        }
                    }
                }
            }
        }
        return bestHit
    }

    fun distanceToObject(
        p: Vec2,
        ev: EvaluatedValue,
        vars: Map<String, Double>,
        objectLookup: (String, String) -> Double? = { _, _ -> null }
    ): Double = when (ev) {
        is EvaluatedValue.PointVal -> (ev.pos - p).length()
        is EvaluatedValue.LineVal -> GeometryMath.distancePointToLine(p, ev)
        is EvaluatedValue.SegmentVal -> (p - GeometryMath.projectPointOnSegment(p, ev.p1, ev.p2).first).length()
        is EvaluatedValue.RayVal -> (p - GeometryMath.projectPointOnRay(p, ev.start, ev.dir).first).length()
        is EvaluatedValue.VectorVal -> (p - GeometryMath.projectPointOnSegment(p, ev.start, ev.end).first).length()
        is EvaluatedValue.CircleVal -> abs((p - ev.center).length() - ev.radius)
        is EvaluatedValue.ArcVal -> {
            val proj = GeometryMath.projectPointToHostParam(p, ev, vars, objectLookup)?.first ?: return Double.MAX_VALUE
            (p - proj).length()
        }
        is EvaluatedValue.PolygonVal -> {
            if (ev.vertices.size < 2) Double.MAX_VALUE
            else ev.vertices.indices.minOf { i ->
                val a = ev.vertices[i]; val b = ev.vertices[(i + 1) % ev.vertices.size]
                (p - GeometryMath.projectPointOnSegment(p, a, b).first).length()
            }
        }
        is EvaluatedValue.PolylineVal -> {
            if (ev.points.size < 2) Double.MAX_VALUE
            else (0 until ev.points.lastIndex).minOf { i ->
                (p - GeometryMath.projectPointOnSegment(p, ev.points[i], ev.points[i + 1]).first).length()
            }
        }
        is EvaluatedValue.ConicVal -> {
            val pts = ev.branches.flatten()
            if (pts.isEmpty()) Double.MAX_VALUE else pts.minOf { (it - p).length() }
        }
        is EvaluatedValue.FunctionVal -> {
            val y = ExpressionParser.evaluate(ev.expression, vars + ("x" to p.x), objectLookup)
            if (y.isFinite()) {
                val dy = abs(y - p.y)
                val h = 1e-3
                val yPlus = ExpressionParser.evaluate(ev.expression, vars + ("x" to (p.x + h)), objectLookup)
                val yMinus = ExpressionParser.evaluate(ev.expression, vars + ("x" to (p.x - h)), objectLookup)
                if (yPlus.isFinite() && yMinus.isFinite()) {
                    val slope = (yPlus - yMinus) / (2.0 * h)
                    if (slope.isFinite()) dy / hypot(1.0, slope) else dy
                } else dy
            } else Double.MAX_VALUE
        }
        is EvaluatedValue.TextVal -> (ev.worldPos - p).length()
        is EvaluatedValue.AngleVal -> (ev.vertex - p).length()
        is EvaluatedValue.SlopeVal -> (ev.origin - p).length()
        is EvaluatedValue.LocusVal -> if (ev.points.isEmpty()) Double.MAX_VALUE else ev.points.minOf { (it - p).length() }
        is EvaluatedValue.PenStrokeVal -> if (ev.points.isEmpty()) Double.MAX_VALUE else ev.points.minOf { (it - p).length() }
        is EvaluatedValue.ImageVal -> {
            val c3 = ev.c2 + (ev.c4 - ev.c1)
            val poly = listOf(ev.c1, ev.c2, c3, ev.c4)
            if (GeometryMath.pointInPolygon(p, poly)) 0.0 else Double.MAX_VALUE
        }
        is EvaluatedValue.ParametricCurveVal -> {
            if (ev.points.size < 2) Double.MAX_VALUE
            else (0 until ev.points.lastIndex).minOf { i ->
                (p - GeometryMath.projectPointOnSegment(p, ev.points[i], ev.points[i + 1]).first).length()
            }
        }
        is EvaluatedValue.IntegralVal -> {
            if (ev.polygonPoints.size >= 3 && GeometryMath.pointInPolygon(p, ev.polygonPoints)) 0.0
            else (ev.labelPos - p).length()
        }
        is EvaluatedValue.InequalityVal -> {
            if (ev.is1DX) {
                val dLow = ev.xLow?.let { abs(p.x - it) } ?: Double.MAX_VALUE
                val dHigh = ev.xHigh?.let { abs(p.x - it) } ?: Double.MAX_VALUE
                min(dLow, dHigh)
            } else if (ev.yBoundaryExpr != null) {
                val y = ExpressionParser.evaluate(ev.yBoundaryExpr, vars + ("x" to p.x), objectLookup)
                if (y.isFinite()) abs(y - p.y) else Double.MAX_VALUE
            } else Double.MAX_VALUE
        }
        else -> Double.MAX_VALUE
    }

    /**
     * Snaps a scalar coordinate along xAxis or yAxis to curve-axis intersections, origin,
     * and visible axis tick marks (used when dragging a PointOnObject constrained to an axis).
     */
    fun snapAxisParam(
        rawParam: Double,
        isXAxis: Boolean,
        objects: List<GeoObject>,
        prefs: AppPreferences,
        scaleX: Double,
        scaleY: Double,
        xMin: Double,
        xMax: Double,
        excludeIds: Set<String> = emptySet(),
        allObjects: List<GeoObject> = objects
    ): Double {
        val mode = prefs.graphics.pointCapturing
        if (mode == PointCapturingMode.OFF) return rawParam

        val axisSettings = if (isXAxis) prefs.graphics.xAxis else prefs.graphics.yAxis
        val axisScale = if (isXAxis) scaleX else scaleY
        val step = GeometryMath.resolveAxisStep(axisSettings, axisScale)

        if (mode == PointCapturingMode.FIXED_TO_GRID) {
            return cleanZero((rawParam / step).roundToInt() * step)
        }

        // 1. Snap to curve intersections on this axis
        val axisLine = if (isXAxis) BuiltinAxes.xAxisLine() else BuiltinAxes.yAxisLine()
        val (vars, lookup) = buildVarsAndLookup(allObjects)
        var bestCoord: Double? = null
        var bestDistPx = 14.0
        for (o in objects) {
            if (!o.isVisibleEvaluated || o.id in excludeIds || o.type !in INTERSECTABLE_TYPES) continue
            val pts = GeometryMath.intersectObjects(o.evaluated, axisLine, vars, xMin, xMax, lookup)
            for (ip in pts) {
                val coord = if (isXAxis) ip.x else ip.y
                val dPx = abs(coord - rawParam) * axisScale
                if (dPx < bestDistPx) {
                    bestDistPx = dPx
                    bestCoord = cleanZero(coord)
                }
            }
        }
        if (bestCoord != null) return bestCoord

        // 2. Snap to origin (0)
        if (abs(rawParam) * axisScale <= 14.0) return 0.0

        // 3. Snap to visible major tick marks (and half-ticks when ticks are widely spaced)
        val tickTolPx = if (mode == PointCapturingMode.SNAP_TO_GRID) 20.0 else 13.0
        val majorTick = cleanZero((rawParam / step).roundToInt() * step)
        if (abs(rawParam - majorTick) * axisScale <= tickTolPx) return majorTick

        if (step * axisScale >= 95.0) {
            val halfStep = step * 0.5
            val halfTick = cleanZero((rawParam / halfStep).roundToInt() * halfStep)
            if (abs(rawParam - halfTick) * axisScale <= 8.5) return halfTick
        }
        return rawParam
    }

    /** Magnetic snapping honoring GeoGebra Classic 5 PointCapturingMode (Automatic, Snap to Grid, Fixed to Grid, Off) */
    fun computeSnap(
        rawWorld: Vec2,
        objects: List<GeoObject>,
        prefs: AppPreferences,
        scaleX: Double,
        scaleY: Double,
        excludeIds: Set<String> = emptySet(),
        xMin: Double = -20.0,
        xMax: Double = 20.0,
        allObjects: List<GeoObject> = objects
    ): SnapResult {
        val mode = prefs.graphics.pointCapturing
        if (mode == PointCapturingMode.OFF) return SnapResult(rawWorld)

        val (gx, gy) = GeometryMath.resolveGridSteps(prefs.graphics.grid, scaleX, scaleY)
        val gridPt = Vec2(
            cleanZero((rawWorld.x / gx).roundToInt() * gx),
            cleanZero((rawWorld.y / gy).roundToInt() * gy)
        )

        if (mode == PointCapturingMode.FIXED_TO_GRID) {
            return SnapResult(gridPt, "Grid")
        }

        val (vars, lookup) = buildVarsAndLookup(allObjects)
        val visible = objects.filter { it.isVisibleEvaluated && it.id !in excludeIds }

        // 1. Snap to closest intersection of curves/lines with each other AND with visible xAxis / yAxis
        val directInter = findDirectIntersection(
            rawWorld = rawWorld,
            objects = visible,
            prefs = prefs,
            scaleX = scaleX,
            scaleY = scaleY,
            xMin = xMin,
            xMax = xMax,
            maxDistPx = 17.0,
            excludeIds = excludeIds,
            allObjects = allObjects
        )
        if (directInter != null) {
            val isOrigin = BuiltinAxes.isBuiltinAxisId(directInter.obj1.id) &&
                BuiltinAxes.isBuiltinAxisId(directInter.obj2.id)
            val label = if (isOrigin) {
                "Origin (0, 0)"
            } else {
                "Intersect ${directInter.obj1.name} ∩ ${directInter.obj2.name}"
            }
            return SnapResult(
                worldPos = Vec2(cleanZero(directInter.worldPos.x), cleanZero(directInter.worldPos.y)),
                snapLabel = label,
                snappedIntersectionIds = directInter.obj1.id to directInter.obj2.id
            )
        }

        // 2. Snap to segment midpoint
        var bestMid: Pair<Vec2, String>? = null
        var bestMidPx = 13.0
        for (o in visible) {
            val seg = o.evaluated as? EvaluatedValue.SegmentVal ?: continue
            val mid = (seg.p1 + seg.p2) * 0.5
            val dPx = screenDistPx(mid, rawWorld, scaleX, scaleY)
            if (dPx < bestMidPx) {
                bestMidPx = dPx
                bestMid = mid to "Midpoint(${o.name})"
            }
        }
        if (bestMid != null) {
            return SnapResult(bestMid.first, bestMid.second)
        }

        // 3. Snap to closest visible user object path
        var bestPathObj: GeoObject? = null
        var bestPathPt: Vec2? = null
        var bestPathParam = 0.0
        var bestPathPx = 13.0
        for (o in visible) {
            if (o.type in INTERSECTABLE_TYPES) {
                val proj = GeometryMath.projectPointToHostParam(rawWorld, o.evaluated, vars, lookup) ?: continue
                val dPx = screenDistPx(proj.first, rawWorld, scaleX, scaleY)
                if (dPx < bestPathPx) {
                    bestPathPx = dPx
                    bestPathObj = o
                    bestPathPt = proj.first
                    bestPathParam = proj.second
                }
            }
        }
        if (bestPathObj != null && bestPathPt != null) {
            return SnapResult(
                worldPos = bestPathPt,
                snapLabel = "On ${bestPathObj.name}",
                snappedObjectId = bestPathObj.id,
                snappedObjectParam = bestPathParam
            )
        }

        // 4. Snap to visible X/Y axis and axis tick points (GeoGebra Classic 5 always snaps to axis ticks when axes are shown)
        if (prefs.graphics.showAxes) {
            val showX = prefs.graphics.xAxis.showAxis
            val showY = prefs.graphics.yAxis.showAxis
            val distToXPx = if (showX) abs(rawWorld.y) * scaleY else Double.MAX_VALUE
            val distToYPx = if (showY) abs(rawWorld.x) * scaleX else Double.MAX_VALUE
            val axisTolPx = if (mode == PointCapturingMode.SNAP_TO_GRID) 18.0 else 14.0
            val tickTolPx = if (mode == PointCapturingMode.SNAP_TO_GRID) 22.0 else 15.0

            if (min(distToXPx, distToYPx) <= axisTolPx) {
                if (distToXPx <= distToYPx) {
                    val xStep = GeometryMath.resolveAxisStep(prefs.graphics.xAxis, scaleX)
                    val tickX = cleanZero((rawWorld.x / xStep).roundToInt() * xStep)
                    if (abs(rawWorld.x - tickX) * scaleX <= tickTolPx) {
                        val lbl = if (tickX == 0.0) "Origin (0, 0)" else "xAxis (${formatShortCoord(tickX)}, 0)"
                        return SnapResult(Vec2(tickX, 0.0), lbl, snappedObjectId = BuiltinAxes.X_AXIS_ID, snappedObjectParam = tickX)
                    }
                    if (xStep * scaleX >= 95.0) {
                        val halfStep = xStep * 0.5
                        val halfX = cleanZero((rawWorld.x / halfStep).roundToInt() * halfStep)
                        if (abs(rawWorld.x - halfX) * scaleX <= 9.0) {
                            return SnapResult(Vec2(halfX, 0.0), "xAxis (${formatShortCoord(halfX)}, 0)", snappedObjectId = BuiltinAxes.X_AXIS_ID, snappedObjectParam = halfX)
                        }
                    }
                    return SnapResult(Vec2(rawWorld.x, 0.0), "xAxis", snappedObjectId = BuiltinAxes.X_AXIS_ID, snappedObjectParam = rawWorld.x)
                } else {
                    val yStep = GeometryMath.resolveAxisStep(prefs.graphics.yAxis, scaleY)
                    val tickY = cleanZero((rawWorld.y / yStep).roundToInt() * yStep)
                    if (abs(rawWorld.y - tickY) * scaleY <= tickTolPx) {
                        val lbl = if (tickY == 0.0) "Origin (0, 0)" else "yAxis (0, ${formatShortCoord(tickY)})"
                        return SnapResult(Vec2(0.0, tickY), lbl, snappedObjectId = BuiltinAxes.Y_AXIS_ID, snappedObjectParam = tickY)
                    }
                    if (yStep * scaleY >= 95.0) {
                        val halfStep = yStep * 0.5
                        val halfY = cleanZero((rawWorld.y / halfStep).roundToInt() * halfStep)
                        if (abs(rawWorld.y - halfY) * scaleY <= 9.0) {
                            return SnapResult(Vec2(0.0, halfY), "yAxis (0, ${formatShortCoord(halfY)})", snappedObjectId = BuiltinAxes.Y_AXIS_ID, snappedObjectParam = halfY)
                        }
                    }
                    return SnapResult(Vec2(0.0, rawWorld.y), "yAxis", snappedObjectId = BuiltinAxes.Y_AXIS_ID, snappedObjectParam = rawWorld.y)
                }
            }
        }

        // 5. Snap to grid intersections (major grid lines, plus minor grid lines in SNAP_TO_GRID mode)
        if (prefs.graphics.grid.showGrid || mode == PointCapturingMode.SNAP_TO_GRID) {
            val gridTolPx = if (mode == PointCapturingMode.SNAP_TO_GRID) 22.0 else 13.0
            if (screenDistPx(gridPt, rawWorld, scaleX, scaleY) <= gridTolPx) {
                return SnapResult(gridPt, "Grid")
            }
            if (prefs.graphics.grid.gridType == GridType.CARTESIAN && mode == PointCapturingMode.SNAP_TO_GRID) {
                val subX = gx / 5.0
                val subY = gy / 5.0
                val minorPt = Vec2(
                    cleanZero((rawWorld.x / subX).roundToInt() * subX),
                    cleanZero((rawWorld.y / subY).roundToInt() * subY)
                )
                if (screenDistPx(minorPt, rawWorld, scaleX, scaleY) <= 8.0) {
                    return SnapResult(minorPt, "Grid")
                }
            }
        }

        return SnapResult(rawWorld)
    }
}
