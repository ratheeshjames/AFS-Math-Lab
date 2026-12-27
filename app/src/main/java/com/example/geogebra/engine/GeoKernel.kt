package com.example.geogebra.engine

import com.example.geogebra.model.*
import kotlin.math.*

/**
 * 60fps Directed Acyclic Graph (DAG) Kernel for GeoGebra Classic 5.
 * Performs topological evaluation, persistent continuity for intersections,
 * Locus parameter sweeping, dynamic colors, conditional visibility,
 * Input Bar command parsing, and GeoGebra script execution.
 */
object GeoKernel {

    /**
     * Evaluate all geometric objects in topological order.
     */
    fun evaluateAll(
        objects: List<GeoObject>,
        prefs: AppPreferences,
        xMin: Double,
        xMax: Double,
        recordTraces: Boolean = false
    ): List<GeoObject> {
        if (objects.isEmpty()) return emptyList()
        val byId = objects.associateBy { it.id }
        val order = topologicalSort(objects, byId)

        // Pre-pass variables from sliders/numbers/booleans/angles
        val evaluatedMap = HashMap<String, GeoObject>(objects.size)
        val variables = HashMap<String, Double>()
        val nameToObj = HashMap<String, GeoObject>()

        fun registerEvaluated(o: GeoObject) {
            evaluatedMap[o.id] = o
            nameToObj[o.name] = o
            when (val ev = o.evaluated) {
                is EvaluatedValue.NumberVal -> variables[o.name] = ev.value
                is EvaluatedValue.BooleanVal -> variables[o.name] = if (ev.value) 1.0 else 0.0
                is EvaluatedValue.SegmentVal -> variables[o.name] = ev.length
                is EvaluatedValue.PolygonVal -> variables[o.name] = ev.area
                is EvaluatedValue.AngleVal -> variables[o.name] = ev.sweepAngleRad
                is EvaluatedValue.SlopeVal -> variables[o.name] = ev.slope
                is EvaluatedValue.IntegralVal -> variables[o.name] = ev.area
                else -> {}
            }
        }

        val objLookup = buildObjectLookup(nameToObj, variables)

        // Track checkboxes controlling visibility of bound objects
        val checkboxHiddenIds = HashSet<String>()
        for (o in objects) {
            val def = o.definition
            if (def is GeoDefinition.CheckBoxDef && !def.checked) {
                checkboxHiddenIds.addAll(def.boundObjectIds)
            }
        }

        for (id in order) {
            val orig = byId[id] ?: continue
            val newVal = evaluateSingle(orig, evaluatedMap, variables, objLookup, prefs, xMin, xMax, objects)

            // Condition to show object
            val condVisible = if (orig.style.conditionToShow.isBlank()) true
            else ExpressionParser.evaluateBoolean(orig.style.conditionToShow, variables, objLookup)
            val isVisible = orig.style.showObject && condVisible && (orig.id !in checkboxHiddenIds)

            // Dynamic RGB color (0..1 expressions)
            val resolvedColor = resolveDynamicColor(orig.style, variables, objLookup)

            // Trace accumulation
            val nextTrace = if (recordTraces && orig.style.showTrace && isVisible) {
                val tracePt = when (newVal) {
                    is EvaluatedValue.PointVal -> newVal.pos
                    else -> null
                }
                if (tracePt != null && (orig.tracePoints.lastOrNull()?.let { (it - tracePt).length() > 1e-3 } != false)) {
                    (orig.tracePoints + tracePt).takeLast(300)
                } else orig.tracePoints
            } else if (!orig.style.showTrace) {
                emptyList()
            } else {
                orig.tracePoints
            }

            registerEvaluated(
                orig.copy(
                    evaluated = newVal,
                    isVisibleEvaluated = isVisible,
                    resolvedColorArgb = resolvedColor,
                    tracePoints = nextTrace
                )
            )
        }

        // Preserve original list order (construction order)
        return objects.map { evaluatedMap[it.id] ?: it }
    }

    private fun resolveDynamicColor(
        style: GeoStyle,
        variables: Map<String, Double>,
        objLookup: (String, String) -> Double?
    ): Long {
        if (style.dynamicRedExpr.isBlank() && style.dynamicGreenExpr.isBlank() && style.dynamicBlueExpr.isBlank()) {
            return style.colorArgb
        }
        val origR = ((style.colorArgb shr 16) and 0xFF) / 255.0
        val origG = ((style.colorArgb shr 8) and 0xFF) / 255.0
        val origB = (style.colorArgb and 0xFF) / 255.0
        val r = if (style.dynamicRedExpr.isNotBlank()) ExpressionParser.evaluate(style.dynamicRedExpr, variables, objLookup).takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: origR else origR
        val g = if (style.dynamicGreenExpr.isNotBlank()) ExpressionParser.evaluate(style.dynamicGreenExpr, variables, objLookup).takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: origG else origG
        val b = if (style.dynamicBlueExpr.isNotBlank()) ExpressionParser.evaluate(style.dynamicBlueExpr, variables, objLookup).takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: origB else origB
        val ri = (r * 255).roundToInt().coerceIn(0, 255)
        val gi = (g * 255).roundToInt().coerceIn(0, 255)
        val bi = (b * 255).roundToInt().coerceIn(0, 255)
        return (0xFFL shl 24) or (ri.toLong() shl 16) or (gi.toLong() shl 8) or bi.toLong()
    }

    private fun topologicalSort(objects: List<GeoObject>, byId: Map<String, GeoObject>): List<String> {
        val visited = HashSet<String>()
        val visiting = HashSet<String>()
        val out = ArrayList<String>(objects.size)

        fun dfs(id: String) {
            if (id in visited || id in visiting) return
            visiting.add(id)
            val obj = byId[id]
            if (obj != null) {
                for (pid in obj.definition.parentIds()) {
                    if (pid in byId) dfs(pid)
                }
            }
            visiting.remove(id)
            visited.add(id)
            out.add(id)
        }
        for (o in objects) dfs(o.id)
        return out
    }

    private fun evaluateSingle(
        obj: GeoObject,
        map: Map<String, GeoObject>,
        vars: Map<String, Double>,
        objLookup: (String, String) -> Double?,
        prefs: AppPreferences,
        xMin: Double,
        xMax: Double,
        allObjects: List<GeoObject>
    ): EvaluatedValue {
        fun pt(id: String): Vec2? = (map[id]?.evaluated as? EvaluatedValue.PointVal)?.pos
        fun valOf(id: String): EvaluatedValue =
            map[id]?.evaluated ?: BuiltinAxes.resolveObject(id)?.evaluated ?: EvaluatedValue.Undefined

        return when (val def = obj.definition) {
            is GeoDefinition.FreePoint -> EvaluatedValue.PointVal(Vec2(def.x, def.y), def.isComplex)
            is GeoDefinition.ExpressionPoint -> {
                val x = ExpressionParser.evaluate(def.xExpr, vars, objLookup)
                val y = ExpressionParser.evaluate(def.yExpr, vars, objLookup)
                if (x.isFinite() && y.isFinite()) EvaluatedValue.PointVal(Vec2(x, y), def.isComplex)
                else EvaluatedValue.Undefined
            }
            is GeoDefinition.PointOnObject -> {
                val host = valOf(def.hostId)
                val pos = if (def.interiorOffset != null) {
                    GeometryMath.pointInRegionAtOffset(host, def.interiorOffset)
                } else {
                    GeometryMath.pointOnObjectAtParam(host, def.param, vars, objLookup)
                }
                if (pos != null && pos.isFinite()) EvaluatedValue.PointVal(pos) else EvaluatedValue.Undefined
            }
            is GeoDefinition.IntersectPoint -> {
                val v1 = valOf(def.obj1Id)
                val v2 = valOf(def.obj2Id)
                val pts = GeometryMath.intersectObjects(v1, v2, vars, xMin, xMax, objLookup)
                if (pts.isEmpty()) return EvaluatedValue.Undefined
                // Continuity: choose intersection closest to previous evaluated position if enabled
                val prevPos = (obj.evaluated as? EvaluatedValue.PointVal)?.pos ?: def.nearHint
                val chosen = if (prefs.advanced.continuity && prevPos != null && pts.size > 1) {
                    pts.minByOrNull { (it - prevPos).lengthSq() } ?: pts[0]
                } else {
                    pts.getOrNull(def.index) ?: return EvaluatedValue.Undefined
                }
                EvaluatedValue.PointVal(chosen)
            }
            is GeoDefinition.MidpointTwoPoints -> {
                val p1 = pt(def.p1Id) ?: return EvaluatedValue.Undefined
                val p2 = pt(def.p2Id) ?: return EvaluatedValue.Undefined
                EvaluatedValue.PointVal((p1 + p2) * 0.5)
            }
            is GeoDefinition.CenterOfObject -> {
                when (val v = valOf(def.objId)) {
                    is EvaluatedValue.SegmentVal -> EvaluatedValue.PointVal((v.p1 + v.p2) * 0.5)
                    is EvaluatedValue.CircleVal -> EvaluatedValue.PointVal(v.center)
                    is EvaluatedValue.ArcVal -> EvaluatedValue.PointVal(v.center)
                    is EvaluatedValue.ConicVal -> v.center?.let { EvaluatedValue.PointVal(it) } ?: EvaluatedValue.Undefined
                    is EvaluatedValue.PolygonVal -> {
                        if (v.vertices.isEmpty()) EvaluatedValue.Undefined
                        else EvaluatedValue.PointVal(
                            Vec2(v.vertices.map { it.x }.average(), v.vertices.map { it.y }.average())
                        )
                    }
                    else -> EvaluatedValue.Undefined
                }
            }
            is GeoDefinition.ExtremumPoint -> {
                val f = valOf(def.funcId) as? EvaluatedValue.FunctionVal ?: return EvaluatedValue.Undefined
                val extrema = ExpressionParser.findExtrema(f.expression, xMin, xMax, vars, objectLookup = objLookup)
                val pair = extrema.getOrNull(def.index) ?: return EvaluatedValue.Undefined
                EvaluatedValue.PointVal(Vec2(pair.first, pair.second))
            }
            is GeoDefinition.RootPoint -> {
                val f = valOf(def.funcId) as? EvaluatedValue.FunctionVal ?: return EvaluatedValue.Undefined
                val roots = ExpressionParser.findRoots(f.expression, xMin, xMax, vars, objectLookup = objLookup)
                val rx = roots.getOrNull(def.index) ?: return EvaluatedValue.Undefined
                EvaluatedValue.PointVal(Vec2(rx, 0.0))
            }
            is GeoDefinition.LineTwoPoints -> {
                val p1 = pt(def.p1Id) ?: return EvaluatedValue.Undefined
                val p2 = pt(def.p2Id) ?: return EvaluatedValue.Undefined
                GeometryMath.lineFromPoints(p1, p2) ?: EvaluatedValue.Undefined
            }
            is GeoDefinition.LineEquation -> GeometryMath.lineFromEquation(def.a, def.b, def.c) ?: EvaluatedValue.Undefined
            is GeoDefinition.SegmentTwoPoints -> {
                val p1 = pt(def.p1Id) ?: return EvaluatedValue.Undefined
                val p2 = pt(def.p2Id) ?: return EvaluatedValue.Undefined
                EvaluatedValue.SegmentVal(p1, p2, (p2 - p1).length())
            }
            is GeoDefinition.FixedLengthEndpoint -> {
                val start = pt(def.startPointId) ?: return EvaluatedValue.Undefined
                val len = ExpressionParser.evaluate(def.lengthExpr, vars, objLookup)
                if (!len.isFinite() || len < 0) return EvaluatedValue.Undefined
                EvaluatedValue.PointVal(Vec2(start.x + len * cos(def.angleRad), start.y + len * sin(def.angleRad)))
            }
            is GeoDefinition.RayTwoPoints -> {
                val p1 = pt(def.startId) ?: return EvaluatedValue.Undefined
                val p2 = pt(def.throughId) ?: return EvaluatedValue.Undefined
                val d = p2 - p1
                if (d.length() < GeometryMath.EPS) EvaluatedValue.Undefined
                else EvaluatedValue.RayVal(p1, d.normalized())
            }
            is GeoDefinition.PolylineDef -> {
                val pts = def.vertexIds.mapNotNull { pt(it) }
                if (pts.size < 2) EvaluatedValue.Undefined
                else {
                    val len = (0 until pts.lastIndex).sumOf { (pts[it + 1] - pts[it]).length() }
                    EvaluatedValue.PolylineVal(pts, len)
                }
            }
            is GeoDefinition.VectorTwoPoints -> {
                val p1 = pt(def.startId) ?: return EvaluatedValue.Undefined
                val p2 = pt(def.endId) ?: return EvaluatedValue.Undefined
                EvaluatedValue.VectorVal(p1, p2, p2.x - p1.x, p2.y - p1.y)
            }
            is GeoDefinition.VectorFromPoint -> {
                val origin = pt(def.originId) ?: return EvaluatedValue.Undefined
                val src = valOf(def.sourceVectorId) as? EvaluatedValue.VectorVal ?: return EvaluatedValue.Undefined
                val end = Vec2(origin.x + src.dx, origin.y + src.dy)
                EvaluatedValue.VectorVal(origin, end, src.dx, src.dy)
            }
            is GeoDefinition.PerpendicularLine -> {
                val p = pt(def.pointId) ?: return EvaluatedValue.Undefined
                val line = GeometryMath.asInfiniteLine(valOf(def.lineLikeId)) ?: return EvaluatedValue.Undefined
                val dir = Vec2(line.a, line.b) // normal of line is perpendicular direction!
                GeometryMath.lineFromPoints(p, p + dir) ?: EvaluatedValue.Undefined
            }
            is GeoDefinition.ParallelLine -> {
                val p = pt(def.pointId) ?: return EvaluatedValue.Undefined
                val line = GeometryMath.asInfiniteLine(valOf(def.lineLikeId)) ?: return EvaluatedValue.Undefined
                val dir = Vec2(-line.b, line.a)
                GeometryMath.lineFromPoints(p, p + dir) ?: EvaluatedValue.Undefined
            }
            is GeoDefinition.PerpendicularBisectorPoints -> {
                val p1 = pt(def.p1Id) ?: return EvaluatedValue.Undefined
                val p2 = pt(def.p2Id) ?: return EvaluatedValue.Undefined
                val mid = (p1 + p2) * 0.5
                val dir = (p2 - p1).perp()
                GeometryMath.lineFromPoints(mid, mid + dir) ?: EvaluatedValue.Undefined
            }
            is GeoDefinition.PerpendicularBisectorSegment -> {
                val seg = valOf(def.segId) as? EvaluatedValue.SegmentVal ?: return EvaluatedValue.Undefined
                val mid = (seg.p1 + seg.p2) * 0.5
                val dir = (seg.p2 - seg.p1).perp()
                GeometryMath.lineFromPoints(mid, mid + dir) ?: EvaluatedValue.Undefined
            }
            is GeoDefinition.AngleBisectorPoints -> {
                val a = pt(def.p1Id) ?: return EvaluatedValue.Undefined
                val b = pt(def.vertexId) ?: return EvaluatedValue.Undefined
                val c = pt(def.p2Id) ?: return EvaluatedValue.Undefined
                val u1 = (a - b).normalized()
                val u2 = (c - b).normalized()
                var bis = u1 + u2
                if (bis.length() < 1e-6) bis = u1.perp()
                GeometryMath.lineFromPoints(b, b + bis) ?: EvaluatedValue.Undefined
            }
            is GeoDefinition.AngleBisectorLines -> {
                val l1 = GeometryMath.asInfiniteLine(valOf(def.line1Id)) ?: return EvaluatedValue.Undefined
                val l2 = GeometryMath.asInfiniteLine(valOf(def.line2Id)) ?: return EvaluatedValue.Undefined
                val sign = if (def.index == 0) 1.0 else -1.0
                GeometryMath.lineFromEquation(l1.a + sign * l2.a, l1.b + sign * l2.b, l1.c + sign * l2.c) ?: EvaluatedValue.Undefined
            }
            is GeoDefinition.TangentPointConic -> {
                val p = pt(def.pointId) ?: return EvaluatedValue.Undefined
                val target = valOf(def.conicOrFuncId)
                val lines = when (target) {
                    is EvaluatedValue.CircleVal -> GeometryMath.tangentsPointToCircle(p, target)
                    is EvaluatedValue.ConicVal -> GeometryMath.tangentsPointToConic(p, target)
                    is EvaluatedValue.FunctionVal -> {
                        val y0 = ExpressionParser.evaluate(target.expression, vars + ("x" to p.x), objLookup)
                        val m = ExpressionParser.derivative(target.expression, p.x, vars, objLookup)
                        if (y0.isFinite() && m.isFinite()) {
                            listOfNotNull(GeometryMath.lineFromPoints(Vec2(p.x, y0), Vec2(p.x + 1.0, y0 + m)))
                        } else emptyList()
                    }
                    else -> emptyList()
                }
                lines.getOrNull(def.index) ?: EvaluatedValue.Undefined
            }
            is GeoDefinition.TangentTwoCircles -> {
                val c1 = valOf(def.c1Id) as? EvaluatedValue.CircleVal ?: return EvaluatedValue.Undefined
                val c2 = valOf(def.c2Id) as? EvaluatedValue.CircleVal ?: return EvaluatedValue.Undefined
                GeometryMath.commonTangentsTwoCircles(c1, c2).getOrNull(def.index) ?: EvaluatedValue.Undefined
            }
            is GeoDefinition.TangentLineConic -> {
                val line = GeometryMath.asInfiniteLine(valOf(def.lineLikeId)) ?: return EvaluatedValue.Undefined
                val lines = when (val c = valOf(def.conicId)) {
                    is EvaluatedValue.CircleVal -> GeometryMath.tangentsParallelToLineCircle(line, c)
                    is EvaluatedValue.ConicVal -> GeometryMath.tangentsParallelToLineConic(line, c)
                    else -> emptyList()
                }
                lines.getOrNull(def.index) ?: EvaluatedValue.Undefined
            }
            is GeoDefinition.PolarLine -> {
                val p = pt(def.pointId) ?: return EvaluatedValue.Undefined
                val conic = when (val c = valOf(def.conicId)) {
                    is EvaluatedValue.CircleVal -> GeometryMath.conicFromCircle(c)
                    is EvaluatedValue.ConicVal -> c
                    else -> return EvaluatedValue.Undefined
                }
                GeometryMath.polarLineOfConic(p, conic) ?: EvaluatedValue.Undefined
            }
            is GeoDefinition.DiameterLine -> {
                val line = GeometryMath.asInfiniteLine(valOf(def.lineOrVecId)) ?: return EvaluatedValue.Undefined
                val conic = when (val c = valOf(def.conicId)) {
                    is EvaluatedValue.CircleVal -> GeometryMath.conicFromCircle(c)
                    is EvaluatedValue.ConicVal -> c
                    else -> return EvaluatedValue.Undefined
                }
                val dir = Vec2(-line.b, line.a)
                GeometryMath.diameterLineOfConic(dir, conic) ?: EvaluatedValue.Undefined
            }
            is GeoDefinition.BestFitLineDef -> {
                val pts = def.pointIds.mapNotNull { pt(it) }
                GeometryMath.bestFitLine(pts) ?: EvaluatedValue.Undefined
            }
            is GeoDefinition.LocusDef -> {
                evaluateLocus(def, allObjects, prefs, xMin, xMax)
            }
            is GeoDefinition.PolygonDef -> {
                val verts = def.vertexIds.mapNotNull { pt(it) }
                if (verts.size < 3) EvaluatedValue.Undefined
                else EvaluatedValue.PolygonVal(verts, GeometryMath.polygonArea(verts), GeometryMath.polygonPerimeter(verts))
            }
            is GeoDefinition.RegularPolygonVertex -> {
                val p1 = pt(def.p1Id) ?: return EvaluatedValue.Undefined
                val p2 = pt(def.p2Id) ?: return EvaluatedValue.Undefined
                val n = def.sides.coerceAtLeast(3)
                val extAngle = 2.0 * PI / n
                var cur = p2
                var edge = p2 - p1
                for (k in 2..def.vertexIndex) {
                    val cosA = cos(extAngle); val sinA = sin(extAngle)
                    edge = Vec2(edge.x * cosA - edge.y * sinA, edge.x * sinA + edge.y * cosA)
                    cur = cur + edge
                }
                EvaluatedValue.PointVal(cur)
            }
            is GeoDefinition.RigidPolygonVertex -> {
                val a1 = pt(def.anchor1Id) ?: return EvaluatedValue.Undefined
                val a2 = pt(def.anchor2Id) ?: return EvaluatedValue.Undefined
                val uAxis = (a2 - a1).normalized()
                val vAxis = uAxis.perp()
                EvaluatedValue.PointVal(a1 + uAxis * def.localU + vAxis * def.localV)
            }
            is GeoDefinition.VectorPolygonDef -> {
                val verts = def.vertexIds.mapNotNull { pt(it) }
                if (verts.size < 3) EvaluatedValue.Undefined
                else EvaluatedValue.PolygonVal(verts, GeometryMath.polygonArea(verts), GeometryMath.polygonPerimeter(verts))
            }
            is GeoDefinition.DynamicRegularPolygonDef -> {
                val p1 = pt(def.p1Id) ?: return EvaluatedValue.Undefined
                val p2 = pt(def.p2Id) ?: return EvaluatedValue.Undefined
                val rawN = ExpressionParser.evaluate(def.sidesExpr, vars, objLookup)
                if (!rawN.isFinite()) return EvaluatedValue.Undefined
                val n = rawN.roundToInt().coerceIn(3, 64)
                val verts = ArrayList<Vec2>(n)
                verts.add(p1)
                verts.add(p2)
                val extAngle = 2.0 * PI / n
                val cosA = cos(extAngle); val sinA = sin(extAngle)
                var cur = p2
                var edge = p2 - p1
                for (k in 2 until n) {
                    edge = Vec2(edge.x * cosA - edge.y * sinA, edge.x * sinA + edge.y * cosA)
                    cur = cur + edge
                    verts.add(cur)
                }
                EvaluatedValue.PolygonVal(verts, GeometryMath.polygonArea(verts), GeometryMath.polygonPerimeter(verts))
            }
            is GeoDefinition.CircleCenterPoint -> {
                val c = pt(def.centerId) ?: return EvaluatedValue.Undefined
                val t = pt(def.throughId) ?: return EvaluatedValue.Undefined
                val r = (t - c).length()
                if (r < GeometryMath.EPS) EvaluatedValue.Undefined else EvaluatedValue.CircleVal(c, r)
            }
            is GeoDefinition.CircleCenterRadius -> {
                val c = pt(def.centerId) ?: return EvaluatedValue.Undefined
                val r = ExpressionParser.evaluate(def.radiusExpr, vars, objLookup)
                if (!r.isFinite() || r <= 0) EvaluatedValue.Undefined else EvaluatedValue.CircleVal(c, r)
            }
            is GeoDefinition.CompassCircle -> {
                val center = pt(def.centerId) ?: return EvaluatedValue.Undefined
                val r = when {
                    def.segmentId != null -> when (val sv = valOf(def.segmentId)) {
                        is EvaluatedValue.SegmentVal -> sv.length
                        is EvaluatedValue.CircleVal -> sv.radius
                        else -> null
                    }
                    def.p2Id != null -> {
                        val a = pt(def.p1Id); val b = pt(def.p2Id)
                        if (a != null && b != null) (b - a).length() else null
                    }
                    else -> null
                } ?: return EvaluatedValue.Undefined
                if (r < GeometryMath.EPS) EvaluatedValue.Undefined else EvaluatedValue.CircleVal(center, r)
            }
            is GeoDefinition.CircleThreePoints -> {
                val p1 = pt(def.p1Id) ?: return EvaluatedValue.Undefined
                val p2 = pt(def.p2Id) ?: return EvaluatedValue.Undefined
                val p3 = pt(def.p3Id) ?: return EvaluatedValue.Undefined
                GeometryMath.circumcircle(p1, p2, p3) ?: EvaluatedValue.Undefined
            }
            is GeoDefinition.SemicircleDef -> {
                val p1 = pt(def.p1Id) ?: return EvaluatedValue.Undefined
                val p2 = pt(def.p2Id) ?: return EvaluatedValue.Undefined
                val mid = (p1 + p2) * 0.5
                val r = (p2 - p1).length() * 0.5
                if (r < GeometryMath.EPS) return EvaluatedValue.Undefined
                val startAng = atan2(p1.y - mid.y, p1.x - mid.x)
                EvaluatedValue.ArcVal(mid, r, startAng, -PI, false, PI * r, 0.5 * PI * r * r)
            }
            is GeoDefinition.CircularArcDef -> {
                val c = pt(def.centerId) ?: return EvaluatedValue.Undefined
                val s = pt(def.startId) ?: return EvaluatedValue.Undefined
                val e = pt(def.endId) ?: return EvaluatedValue.Undefined
                val r = (s - c).length()
                if (r < GeometryMath.EPS) return EvaluatedValue.Undefined
                val a1 = atan2(s.y - c.y, s.x - c.x)
                val a2 = atan2(e.y - c.y, e.x - c.x)
                var sweep = ((a2 - a1) % (2 * PI) + 2 * PI) % (2 * PI)
                if (sweep < 1e-6) sweep = 2 * PI
                EvaluatedValue.ArcVal(c, r, a1, sweep, def.isSector, r * sweep, 0.5 * r * r * sweep)
            }
            is GeoDefinition.CircumcircularArcDef -> {
                val p1 = pt(def.p1Id) ?: return EvaluatedValue.Undefined
                val p2 = pt(def.p2Id) ?: return EvaluatedValue.Undefined
                val p3 = pt(def.p3Id) ?: return EvaluatedValue.Undefined
                val circle = GeometryMath.circumcircle(p1, p2, p3) ?: return EvaluatedValue.Undefined
                val c = circle.center; val r = circle.radius
                val a1 = atan2(p1.y - c.y, p1.x - c.x)
                val a2 = atan2(p2.y - c.y, p2.x - c.x)
                val a3 = atan2(p3.y - c.y, p3.x - c.x)
                val ccw12 = ((a2 - a1) % (2 * PI) + 2 * PI) % (2 * PI)
                val ccw13 = ((a3 - a1) % (2 * PI) + 2 * PI) % (2 * PI)
                val sweep = if (ccw12 <= ccw13) ccw13 else ccw13 - 2 * PI
                val absSweep = abs(sweep)
                EvaluatedValue.ArcVal(c, r, a1, sweep, def.isSector, r * absSweep, 0.5 * r * r * absSweep)
            }
            is GeoDefinition.EllipseDef -> {
                val f1 = pt(def.f1Id) ?: return EvaluatedValue.Undefined
                val f2 = pt(def.f2Id) ?: return EvaluatedValue.Undefined
                val p = pt(def.pointId) ?: return EvaluatedValue.Undefined
                GeometryMath.buildEllipse(f1, f2, p) ?: EvaluatedValue.Undefined
            }
            is GeoDefinition.HyperbolaDef -> {
                val f1 = pt(def.f1Id) ?: return EvaluatedValue.Undefined
                val f2 = pt(def.f2Id) ?: return EvaluatedValue.Undefined
                val p = pt(def.pointId) ?: return EvaluatedValue.Undefined
                GeometryMath.buildHyperbola(f1, f2, p) ?: EvaluatedValue.Undefined
            }
            is GeoDefinition.ParabolaDef -> {
                val f = pt(def.focusId) ?: return EvaluatedValue.Undefined
                val l = GeometryMath.asInfiniteLine(valOf(def.directrixId)) ?: return EvaluatedValue.Undefined
                GeometryMath.buildParabola(f, l) ?: EvaluatedValue.Undefined
            }
            is GeoDefinition.ConicFivePointsDef -> {
                val pts = def.pointIds.mapNotNull { pt(it) }
                GeometryMath.buildConicFivePoints(pts) ?: EvaluatedValue.Undefined
            }
            is GeoDefinition.ConicEquationDef -> {
                GeometryMath.buildConicFromEquation(def.a, def.b, def.c, def.d, def.e, def.f) ?: EvaluatedValue.Undefined
            }
            is GeoDefinition.FunctionDef -> EvaluatedValue.FunctionVal(def.expression)
            is GeoDefinition.ParametricCurveDef -> {
                val tMin = ExpressionParser.evaluate(def.tMinExpr, vars, objLookup)
                val tMax = ExpressionParser.evaluate(def.tMaxExpr, vars, objLookup)
                if (!tMin.isFinite() || !tMax.isFinite() || abs(tMax - tMin) < 1e-12) {
                    EvaluatedValue.Undefined
                } else {
                    val steps = 180
                    val pts = ArrayList<Vec2>(steps + 1)
                    for (i in 0..steps) {
                        val t = tMin + (tMax - tMin) * (i.toDouble() / steps)
                        val pVars = vars + (def.paramVar to t)
                        val px = ExpressionParser.evaluate(def.xExpr, pVars, objLookup)
                        val py = ExpressionParser.evaluate(def.yExpr, pVars, objLookup)
                        if (px.isFinite() && py.isFinite() && abs(px) < 1e6 && abs(py) < 1e6) {
                            pts.add(Vec2(px, py))
                        }
                    }
                    if (pts.size < 2) EvaluatedValue.Undefined
                    else EvaluatedValue.ParametricCurveVal(pts, tMin, tMax, def.xExpr, def.yExpr, def.paramVar)
                }
            }
            is GeoDefinition.InequalityDef -> {
                if (def.is1DX) {
                    val low = def.xLowExpr?.let { ExpressionParser.evaluate(it, vars, objLookup).takeIf { v -> v.isFinite() } }
                    val high = def.xHighExpr?.let { ExpressionParser.evaluate(it, vars, objLookup).takeIf { v -> v.isFinite() } }
                    if (low == null && high == null) EvaluatedValue.Undefined
                    else EvaluatedValue.InequalityVal(
                        rawExpr = def.rawExpr,
                        lhsExpr = def.lhsExpr,
                        rhsExpr = def.rhsExpr,
                        op = def.op,
                        is1DX = true,
                        xLow = low,
                        xHigh = high,
                        lowStrict = def.lowStrict,
                        highStrict = def.highStrict
                    )
                } else {
                    val lhsT = def.lhsExpr.trim()
                    val rhsT = def.rhsExpr.trim()
                    val hasYInRhs = Regex("\\by\\b", RegexOption.IGNORE_CASE).containsMatchIn(rhsT)
                    val hasYInLhs = Regex("\\by\\b", RegexOption.IGNORE_CASE).containsMatchIn(lhsT)
                    val (normLhs, normRhs, normOp, yBound) = when {
                        lhsT.equals("y", ignoreCase = true) && !hasYInRhs ->
                            listOf(lhsT, rhsT, def.op, rhsT)
                        rhsT.equals("y", ignoreCase = true) && !hasYInLhs -> {
                            val flipped = when (def.op) {
                                InequalityOp.LT -> InequalityOp.GT
                                InequalityOp.LE -> InequalityOp.GE
                                InequalityOp.GT -> InequalityOp.LT
                                InequalityOp.GE -> InequalityOp.LE
                            }
                            listOf("y", lhsT, flipped, lhsT)
                        }
                        else -> listOf(lhsT, rhsT, def.op, null)
                    }
                    EvaluatedValue.InequalityVal(
                        rawExpr = def.rawExpr,
                        lhsExpr = normLhs as String,
                        rhsExpr = normRhs as String,
                        op = normOp as InequalityOp,
                        is1DX = false,
                        yBoundaryExpr = yBound as String?
                    )
                }
            }
            is GeoDefinition.IntegralRegionDef -> {
                val f1Expr = def.func1Id?.let {
                    (map[it]?.evaluated as? EvaluatedValue.FunctionVal)?.expression
                        ?: (map[it]?.definition as? GeoDefinition.FunctionDef)?.expression
                } ?: def.func1Expr
                val f2Expr = def.func2Id?.let {
                    (map[it]?.evaluated as? EvaluatedValue.FunctionVal)?.expression
                        ?: (map[it]?.definition as? GeoDefinition.FunctionDef)?.expression
                } ?: def.func2Expr
                val a = ExpressionParser.evaluate(def.aExpr, vars, objLookup)
                val b = ExpressionParser.evaluate(def.bExpr, vars, objLookup)
                if (!a.isFinite() || !b.isFinite()) {
                    EvaluatedValue.Undefined
                } else {
                    val diffExpr = if (f2Expr != null) "($f1Expr) - ($f2Expr)" else f1Expr
                    val area = integrateWithLookup(diffExpr, a, b, vars, objLookup, n = 96)
                    if (!area.isFinite()) {
                        EvaluatedValue.Undefined
                    } else {
                        val lo = min(a, b)
                        val hi = max(a, b)
                        val samples = 110
                        val poly = ArrayList<Vec2>(samples * 2 + 2)
                        for (i in 0..samples) {
                            val x = lo + (hi - lo) * (i.toDouble() / samples)
                            val y1 = ExpressionParser.evaluate(f1Expr, vars + ("x" to x), objLookup)
                            if (y1.isFinite() && abs(y1) < 1e5) poly.add(Vec2(x, y1))
                        }
                        for (i in samples downTo 0) {
                            val x = lo + (hi - lo) * (i.toDouble() / samples)
                            val y2 = if (f2Expr != null) ExpressionParser.evaluate(f2Expr, vars + ("x" to x), objLookup) else 0.0
                            if (y2.isFinite() && abs(y2) < 1e5) poly.add(Vec2(x, y2))
                        }
                        val midX = (lo + hi) * 0.5
                        val midY1 = ExpressionParser.evaluate(f1Expr, vars + ("x" to midX), objLookup).takeIf { it.isFinite() } ?: 0.0
                        val midY2 = if (f2Expr != null) {
                            ExpressionParser.evaluate(f2Expr, vars + ("x" to midX), objLookup).takeIf { it.isFinite() } ?: 0.0
                        } else 0.0
                        EvaluatedValue.IntegralVal(area, a, b, poly, Vec2(midX, (midY1 + midY2) * 0.5))
                    }
                }
            }
            is GeoDefinition.AngleThreePoints -> {
                val a = pt(def.p1Id) ?: return EvaluatedValue.Undefined
                val b = pt(def.vertexId) ?: return EvaluatedValue.Undefined
                val c = pt(def.p2Id) ?: return EvaluatedValue.Undefined
                val a1 = atan2(a.y - b.y, a.x - b.x)
                val a2 = atan2(c.y - b.y, c.x - b.x)
                var sweep = ((a2 - a1) % (2 * PI) + 2 * PI) % (2 * PI)
                var startA = a1
                when (obj.style.angleRange) {
                    AngleRange.ZERO_TO_180 -> {
                        if (sweep > PI) {
                            startA = a2
                            sweep = 2 * PI - sweep
                        }
                    }
                    AngleRange.ONE_EIGHTY_TO_360 -> {
                        if (sweep < PI) {
                            startA = a2
                            sweep = 2 * PI - sweep
                        }
                    }
                    AngleRange.ZERO_TO_360 -> {}
                }
                val isRight = abs(sweep - PI / 2) < 0.015 || abs(sweep - 3 * PI / 2) < 0.015
                EvaluatedValue.AngleVal(b, startA, sweep, isRight)
            }
            is GeoDefinition.AngleTwoLines -> {
                val l1 = GeometryMath.asInfiniteLine(valOf(def.line1Id)) ?: return EvaluatedValue.Undefined
                val l2 = GeometryMath.asInfiniteLine(valOf(def.line2Id)) ?: return EvaluatedValue.Undefined
                val inter = GeometryMath.intersectLineLine(l1, l2) ?: return EvaluatedValue.Undefined
                val d1 = Vec2(-l1.b, l1.a)
                val d2 = Vec2(-l2.b, l2.a)
                val a1 = atan2(d1.y, d1.x)
                val a2 = atan2(d2.y, d2.x)
                var sweep = ((a2 - a1) % (2 * PI) + 2 * PI) % (2 * PI)
                var startA = a1
                when (obj.style.angleRange) {
                    AngleRange.ZERO_TO_180 -> {
                        if (sweep > PI) {
                            startA = a2
                            sweep = 2 * PI - sweep
                        }
                    }
                    AngleRange.ONE_EIGHTY_TO_360 -> {
                        if (sweep < PI) {
                            startA = a2
                            sweep = 2 * PI - sweep
                        }
                    }
                    AngleRange.ZERO_TO_360 -> {}
                }
                val isRight = abs(sweep - PI / 2) < 0.015 || abs(sweep - 3 * PI / 2) < 0.015
                EvaluatedValue.AngleVal(inter, startA, sweep, isRight)
            }
            is GeoDefinition.AngleGivenSizePoint -> {
                val leg = pt(def.legPointId) ?: return EvaluatedValue.Undefined
                val vertex = pt(def.vertexId) ?: return EvaluatedValue.Undefined
                val rawAngle = ExpressionParser.evaluate(def.angleExpr, vars, objLookup)
                if (!rawAngle.isFinite()) return EvaluatedValue.Undefined
                val rad = if (prefs.advanced.angleUnit == AngleUnit.DEGREES && !def.angleExpr.contains("°") && !def.angleExpr.contains("pi") && !def.angleExpr.contains("π")) {
                    Math.toRadians(rawAngle)
                } else rawAngle
                val signed = if (def.counterClockwise) rad else -rad
                EvaluatedValue.PointVal(GeometryMath.rotatePoint(leg, vertex, signed))
            }
            is GeoDefinition.DistanceMeasure -> {
                val dist = if (def.obj2Id != null) {
                    val v1 = valOf(def.obj1Id); val v2 = valOf(def.obj2Id)
                    val l1 = GeometryMath.asInfiniteLine(v1)
                    val l2 = GeometryMath.asInfiniteLine(v2)
                    when {
                        v1 is EvaluatedValue.PointVal && v2 is EvaluatedValue.PointVal -> (v2.pos - v1.pos).length()
                        v1 is EvaluatedValue.PointVal && l2 != null -> GeometryMath.distancePointToLine(v1.pos, l2)
                        v2 is EvaluatedValue.PointVal && l1 != null -> GeometryMath.distancePointToLine(v2.pos, l1)
                        v1 is EvaluatedValue.PointVal && v2 is EvaluatedValue.CircleVal -> abs((v1.pos - v2.center).length() - v2.radius)
                        v2 is EvaluatedValue.PointVal && v1 is EvaluatedValue.CircleVal -> abs((v2.pos - v1.center).length() - v1.radius)
                        l1 != null && l2 != null -> {
                            val cross = abs(l1.a * l2.b - l2.a * l1.b)
                            if (cross < 1e-4) GeometryMath.distancePointToLine(l1.p1, l2) else 0.0
                        }
                        else -> Double.NaN
                    }
                } else {
                    when (val v1 = valOf(def.obj1Id)) {
                        is EvaluatedValue.SegmentVal -> v1.length
                        is EvaluatedValue.PolygonVal -> v1.perimeter
                        is EvaluatedValue.CircleVal -> 2 * PI * v1.radius
                        is EvaluatedValue.ArcVal -> v1.arcLength
                        is EvaluatedValue.PolylineVal -> v1.totalLength
                        else -> Double.NaN
                    }
                }
                if (!dist.isFinite()) EvaluatedValue.Undefined
                else {
                    val label1 = map[def.obj1Id]?.name ?: BuiltinAxes.axisName(def.obj1Id) ?: ""
                    val label2 = def.obj2Id?.let { map[it]?.name ?: BuiltinAxes.axisName(it) }
                    val prefix = if (label2 != null) "$label1$label2 = " else when (valOf(def.obj1Id)) {
                        is EvaluatedValue.PolygonVal -> "Perimeter($label1) = "
                        is EvaluatedValue.CircleVal -> "Circumference($label1) = "
                        else -> "$label1 = "
                    }
                    val unit = prefs.graphics.xAxis.unit.trim()
                    val suffix = if (unit.isNotEmpty()) " $unit" else ""
                    EvaluatedValue.TextVal("$prefix${GeometryMath.formatNumber(dist, prefs)}$suffix", def.worldPos)
                }
            }
            is GeoDefinition.AreaMeasure -> {
                val area = when (val v = valOf(def.objId)) {
                    is EvaluatedValue.PolygonVal -> v.area
                    is EvaluatedValue.CircleVal -> PI * v.radius * v.radius
                    is EvaluatedValue.ConicVal -> v.area ?: Double.NaN
                    is EvaluatedValue.ArcVal -> v.sectorArea
                    else -> Double.NaN
                }
                if (!area.isFinite()) EvaluatedValue.Undefined
                else {
                    val name1 = map[def.objId]?.name ?: ""
                    val unit = prefs.graphics.xAxis.unit.trim()
                    val suffix = if (unit.isNotEmpty()) " ${unit}²" else ""
                    EvaluatedValue.TextVal("Area of $name1 = ${GeometryMath.formatNumber(area, prefs)}$suffix", def.worldPos)
                }
            }
            is GeoDefinition.SlopeDef -> {
                val line = GeometryMath.asInfiniteLine(valOf(def.lineLikeId)) ?: return EvaluatedValue.Undefined
                if (abs(line.b) < GeometryMath.EPS) return EvaluatedValue.Undefined
                val slope = -line.a / line.b
                val origin = when (val v = valOf(def.lineLikeId)) {
                    is EvaluatedValue.SegmentVal -> (v.p1 + v.p2) * 0.5
                    is EvaluatedValue.RayVal -> v.start
                    is EvaluatedValue.LineVal -> v.p1
                    else -> line.p1
                }
                EvaluatedValue.SlopeVal(origin, slope)
            }
            is GeoDefinition.ObjectListDef -> {
                val names = def.itemIds.mapNotNull { map[it]?.name }
                EvaluatedValue.ListVal(def.itemIds, "{${names.joinToString(", ")}}")
            }
            is GeoDefinition.ReflectAboutLine -> {
                val src = valOf(def.sourceId)
                val line = GeometryMath.asInfiniteLine(valOf(def.mirrorLineId)) ?: return EvaluatedValue.Undefined
                GeometryMath.transformValue(src) { p -> GeometryMath.reflectPointLine(p, line) }
            }
            is GeoDefinition.ReflectAboutPoint -> {
                val src = valOf(def.sourceId)
                val center = pt(def.centerId) ?: return EvaluatedValue.Undefined
                GeometryMath.transformValue(src) { p -> GeometryMath.reflectPointPoint(p, center) }
            }
            is GeoDefinition.ReflectAboutCircle -> {
                val src = valOf(def.sourceId)
                val circle = valOf(def.circleId) as? EvaluatedValue.CircleVal ?: return EvaluatedValue.Undefined
                GeometryMath.invertValueCircle(src, circle)
            }
            is GeoDefinition.RotateAroundPoint -> {
                val src = valOf(def.sourceId)
                val center = pt(def.centerId) ?: return EvaluatedValue.Undefined
                val raw = ExpressionParser.evaluate(def.angleExpr, vars, objLookup)
                if (!raw.isFinite()) return EvaluatedValue.Undefined
                val rad = if (prefs.advanced.angleUnit == AngleUnit.DEGREES && !def.angleExpr.contains("°") && !def.angleExpr.contains("pi") && !def.angleExpr.contains("π")) {
                    Math.toRadians(raw)
                } else raw
                val signed = if (def.counterClockwise) rad else -rad
                GeometryMath.transformValue(src) { p -> GeometryMath.rotatePoint(p, center, signed) }
            }
            is GeoDefinition.TranslateByVector -> {
                val src = valOf(def.sourceId)
                val vec = valOf(def.vectorId) as? EvaluatedValue.VectorVal ?: return EvaluatedValue.Undefined
                GeometryMath.transformValue(src) { p -> Vec2(p.x + vec.dx, p.y + vec.dy) }
            }
            is GeoDefinition.DilateFromPoint -> {
                val src = valOf(def.sourceId)
                val center = pt(def.centerId) ?: return EvaluatedValue.Undefined
                val factor = ExpressionParser.evaluate(def.factorExpr, vars, objLookup)
                if (!factor.isFinite()) return EvaluatedValue.Undefined
                GeometryMath.transformValue(src) { p -> GeometryMath.dilatePoint(p, center, factor) }
            }
            is GeoDefinition.SliderDef -> EvaluatedValue.NumberVal(def.value, def.isAngle)
            is GeoDefinition.NumberDef -> {
                val v = ExpressionParser.evaluate(def.expression, vars, objLookup)
                if (v.isFinite()) EvaluatedValue.NumberVal(v) else EvaluatedValue.Undefined
            }
            is GeoDefinition.TextDef -> {
                val rendered = expandTextTemplate(def.template, map, prefs)
                EvaluatedValue.TextVal(rendered, def.worldPos, def.isLatex)
            }
            is GeoDefinition.ImageDef -> {
                val c1 = pt(def.corner1Id) ?: return EvaluatedValue.Undefined
                val c2 = pt(def.corner2Id) ?: return EvaluatedValue.Undefined
                val c4 = def.corner4Id?.let { pt(it) } ?: run {
                    val edge = c2 - c1
                    c1 + Vec2(-edge.y, edge.x) * 0.75
                }
                EvaluatedValue.ImageVal(def.uriString, c1, c2, c4)
            }
            is GeoDefinition.ButtonDef -> EvaluatedValue.ButtonVal(def.caption, def.script, def.screenFracX, def.screenFracY)
            is GeoDefinition.CheckBoxDef -> EvaluatedValue.BooleanVal(def.checked)
            is GeoDefinition.InputBoxDef -> EvaluatedValue.InputBoxVal(def.caption, def.linkedObjectId, def.screenFracX, def.screenFracY)
            is GeoDefinition.PenStrokeDef -> EvaluatedValue.PenStrokeVal(def.points)
        }
    }

    private fun evaluateLocus(
        def: GeoDefinition.LocusDef,
        allObjects: List<GeoObject>,
        prefs: AppPreferences,
        xMin: Double,
        xMax: Double
    ): EvaluatedValue {
        val driver = allObjects.find { it.id == def.driverPointId } ?: return EvaluatedValue.Undefined
        val noLocusObjects = allObjects.filter { it.definition !is GeoDefinition.LocusDef }
        val steps = def.samples.coerceIn(24, 160)
        val locusPts = mutableListOf<Vec2>()

        when (val driverDef = driver.definition) {
            is GeoDefinition.PointOnObject -> {
                val host = allObjects.find { it.id == driverDef.hostId } ?: return EvaluatedValue.Undefined
                val (tStart, tEnd) = when (host.type) {
                    GeoType.LINE -> -8.0 to 8.0
                    GeoType.RAY -> 0.0 to 12.0
                    GeoType.FUNCTION -> xMin to xMax
                    else -> 0.0 to 1.0
                }
                for (i in 0..steps) {
                    val t = tStart + (tEnd - tStart) * (i.toDouble() / steps)
                    val patched = noLocusObjects.map { o ->
                        if (o.id == driver.id) o.copy(definition = driverDef.copy(param = t, interiorOffset = null)) else o
                    }
                    val res = evaluateAll(patched, prefs, xMin, xMax, recordTraces = false)
                    val dep = res.find { it.id == def.dependentPointId }?.evaluated as? EvaluatedValue.PointVal
                    if (dep != null && dep.pos.isFinite()) locusPts.add(dep.pos)
                }
            }
            is GeoDefinition.SliderDef -> {
                for (i in 0..steps) {
                    val v = driverDef.min + (driverDef.max - driverDef.min) * (i.toDouble() / steps)
                    val patched = noLocusObjects.map { o ->
                        if (o.id == driver.id) o.copy(definition = driverDef.copy(value = v)) else o
                    }
                    val res = evaluateAll(patched, prefs, xMin, xMax, recordTraces = false)
                    val dep = res.find { it.id == def.dependentPointId }?.evaluated as? EvaluatedValue.PointVal
                    if (dep != null && dep.pos.isFinite()) locusPts.add(dep.pos)
                }
            }
            else -> return EvaluatedValue.Undefined
        }
        return if (locusPts.size >= 2) EvaluatedValue.LocusVal(locusPts) else EvaluatedValue.Undefined
    }

    private fun expandTextTemplate(template: String, map: Map<String, GeoObject>, prefs: AppPreferences): String {
        val byName = map.values.associateBy { it.name }
        val regex = Regex("\\$([A-Za-z_αβγδεθ][A-Za-z0-9_'αβγδεθ]*)\\$")
        return regex.replace(template) { m ->
            val obj = byName[m.groupValues[1]]
            if (obj != null) GeometryMath.formatValueOnly(obj, prefs) else m.value
        }
    }

    // ---- Unique Auto-Naming (Classic 5 Conventions) ----

    fun nextAutoName(type: GeoType, existingNames: Set<String>, isComplex: Boolean = false): String {
        val pool: List<String> = when {
            type == GeoType.POINT && isComplex -> (1..99).map { "z_$it" }
            type == GeoType.POINT -> ('A'..'Z').map { it.toString() }
            type == GeoType.ANGLE -> listOf("α", "β", "γ", "δ", "ε", "ζ", "η", "θ", "λ", "μ", "φ", "ω")
            type == GeoType.FUNCTION -> listOf("f", "g", "h", "p", "q", "r", "s", "t")
            type == GeoType.LINE || type == GeoType.SEGMENT || type == GeoType.RAY ->
                listOf("f", "g", "h", "i", "j", "k", "l", "m", "n", "p", "q", "r", "s", "t")
            type == GeoType.VECTOR -> listOf("u", "v", "w", "a", "b", "c")
            type == GeoType.CIRCLE || type == GeoType.CONIC || type == GeoType.ARC || type == GeoType.SECTOR ->
                listOf("c", "d", "e", "k", "p", "q")
            type == GeoType.POLYGON -> (1..99).map { "poly$it" }
            type == GeoType.POLYLINE -> (1..99).map { "pl$it" }
            type == GeoType.SLIDER || type == GeoType.NUMBER || type == GeoType.SLOPE ->
                listOf("a", "b", "c", "d", "k", "m", "n", "t", "r", "s")
            type == GeoType.BOOLEAN -> listOf("a", "b", "c", "d", "e", "f", "g")
            type == GeoType.TEXT -> (1..99).map { "text$it" }
            type == GeoType.IMAGE -> (1..99).map { "pic$it" }
            type == GeoType.BUTTON -> (1..99).map { "button$it" }
            type == GeoType.INPUT_BOX -> (1..99).map { "InputBox$it" }
            type == GeoType.LIST -> (1..99).map { "l$it" }
            type == GeoType.LOCUS -> (1..99).map { "loc$it" }
            type == GeoType.PEN_STROKE -> (1..99).map { "stroke$it" }
            type == GeoType.PARAMETRIC_CURVE -> listOf("a", "b", "c", "d", "e", "k", "p", "q")
            type == GeoType.INEQUALITY -> listOf("a", "b", "c", "d", "e", "f")
            type == GeoType.INTEGRAL -> listOf("a", "b", "c", "d", "e", "k")
            else -> ('a'..'z').map { it.toString() }
        }
        for (candidate in pool) {
            if (candidate !in existingNames) return candidate
        }
        var suffix = 1
        while (true) {
            val base = pool.first()
            val cand = "${base}_$suffix"
            if (cand !in existingNames) return cand
            suffix++
        }
    }

    fun categoryFor(type: GeoType, def: GeoDefinition): ObjectCategory = when (type) {
        GeoType.POINT -> when (def) {
            is GeoDefinition.FreePoint, is GeoDefinition.ExpressionPoint -> ObjectCategory.FREE_POINT
            is GeoDefinition.PointOnObject -> ObjectCategory.POINT_ON_OBJECT
            else -> ObjectCategory.DEPENDENT_POINT
        }
        GeoType.LINE -> ObjectCategory.LINE
        GeoType.SEGMENT, GeoType.POLYLINE -> ObjectCategory.SEGMENT
        GeoType.RAY -> ObjectCategory.RAY
        GeoType.VECTOR -> ObjectCategory.VECTOR
        GeoType.POLYGON -> ObjectCategory.POLYGON
        GeoType.CIRCLE, GeoType.CONIC, GeoType.ARC, GeoType.SECTOR -> ObjectCategory.CONIC_CIRCLE
        GeoType.ANGLE -> ObjectCategory.ANGLE
        GeoType.FUNCTION, GeoType.PARAMETRIC_CURVE -> ObjectCategory.FUNCTION
        GeoType.INEQUALITY -> ObjectCategory.CONIC_CIRCLE
        GeoType.INTEGRAL -> ObjectCategory.POLYGON
        GeoType.SLIDER -> ObjectCategory.SLIDER
        GeoType.TEXT -> ObjectCategory.TEXT
        GeoType.LOCUS -> ObjectCategory.LOCUS
        else -> ObjectCategory.LINE
    }

    fun defaultStyleFor(type: GeoType, def: GeoDefinition, prefs: AppPreferences): GeoStyle {
        val cat = categoryFor(type, def)
        val ds = prefs.defaultStyles[cat] ?: DefaultObjectStyle(0xFF000000)
        val showLabel = when (prefs.labelingMode) {
            LabelingMode.ALL_NEW -> true
            LabelingMode.NO_NEW -> false
            LabelingMode.NEW_POINTS_ONLY -> type == GeoType.POINT
            LabelingMode.AUTOMATIC -> type == GeoType.POINT || type == GeoType.ANGLE || type == GeoType.FUNCTION ||
                type == GeoType.SLIDER || type == GeoType.TEXT || type == GeoType.SLOPE || type == GeoType.INTEGRAL
        }
        val color = when (type) {
            GeoType.INEQUALITY -> 0xFF1565C0
            GeoType.INTEGRAL -> 0xFF993300
            GeoType.PARAMETRIC_CURVE -> 0xFF00695C
            else -> ds.colorArgb
        }
        val fillOp = when (type) {
            GeoType.POLYGON, GeoType.SECTOR, GeoType.ANGLE -> ds.fillOpacity.coerceAtLeast(0.15f)
            GeoType.INEQUALITY -> 0.22f
            GeoType.INTEGRAL -> 0.24f
            else -> ds.fillOpacity
        }
        val lMode = when (type) {
            GeoType.INTEGRAL -> LabelMode.NAME_AND_VALUE
            else -> ds.labelMode
        }
        return GeoStyle(
            colorArgb = color,
            pointSize = ds.pointSize,
            pointStyle = ds.pointStyle,
            lineThickness = ds.lineThickness,
            lineStyle = ds.lineStyle,
            fillOpacity = fillOp,
            showLabel = showLabel,
            labelMode = lMode,
            coordFormat = if ((def as? GeoDefinition.FreePoint)?.isComplex == true) CoordFormat.COMPLEX else CoordFormat.CARTESIAN
        )
    }

    fun buildObjectLookup(
        nameToObj: Map<String, GeoObject>,
        variables: Map<String, Double>,
        depth: Int = 0
    ): (String, String) -> Double? = lookup@{ fn, arg ->
        if (depth > 4) return@lookup null
        val nestedLookup = buildObjectLookup(nameToObj, variables, depth + 1)
        when {
            fn.startsWith("eval:") -> {
                val fName = fn.removePrefix("eval:")
                val fObj = nameToObj[fName]
                val xVal = arg.toDoubleOrNull()
                val expr = (fObj?.evaluated as? EvaluatedValue.FunctionVal)?.expression
                    ?: (fObj?.definition as? GeoDefinition.FunctionDef)?.expression
                if (expr != null && xVal != null) {
                    ExpressionParser.evaluate(expr, variables + ("x" to xVal), nestedLookup)
                } else null
            }
            fn.startsWith("deriv:") -> {
                val parts = fn.split(":")
                val order = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(1, 4) ?: 1
                val fName = parts.getOrNull(2) ?: return@lookup null
                val fObj = nameToObj[fName]
                val xVal = arg.toDoubleOrNull() ?: return@lookup null
                val expr = (fObj?.evaluated as? EvaluatedValue.FunctionVal)?.expression
                    ?: (fObj?.definition as? GeoDefinition.FunctionDef)?.expression
                    ?: return@lookup null
                nthDerivative(expr, xVal, order, variables, nestedLookup)
            }
            fn.startsWith("integ:") -> {
                val fName = fn.removePrefix("integ:")
                val fObj = nameToObj[fName]
                val xVal = arg.toDoubleOrNull() ?: return@lookup null
                val expr = (fObj?.evaluated as? EvaluatedValue.FunctionVal)?.expression
                    ?: (fObj?.definition as? GeoDefinition.FunctionDef)?.expression
                    ?: return@lookup null
                integrateWithLookup(expr, 0.0, xVal, variables, nestedLookup, n = 48)
            }
            else -> {
                val target = nameToObj[arg]
                when (fn) {
                    "x" -> (target?.evaluated as? EvaluatedValue.PointVal)?.pos?.x
                    "y" -> (target?.evaluated as? EvaluatedValue.PointVal)?.pos?.y
                    "length" -> when (val ev = target?.evaluated) {
                        is EvaluatedValue.SegmentVal -> ev.length
                        is EvaluatedValue.VectorVal -> hypot(ev.dx, ev.dy)
                        is EvaluatedValue.PolylineVal -> ev.totalLength
                        is EvaluatedValue.ArcVal -> ev.arcLength
                        is EvaluatedValue.ListVal -> ev.itemIds.size.toDouble()
                        else -> null
                    }
                    "perimeter" -> when (val ev = target?.evaluated) {
                        is EvaluatedValue.PolygonVal -> ev.perimeter
                        is EvaluatedValue.CircleVal -> 2.0 * PI * ev.radius
                        is EvaluatedValue.SegmentVal -> ev.length
                        else -> null
                    }
                    "area" -> when (val ev = target?.evaluated) {
                        is EvaluatedValue.PolygonVal -> ev.area
                        is EvaluatedValue.CircleVal -> PI * ev.radius * ev.radius
                        is EvaluatedValue.ConicVal -> ev.area
                        is EvaluatedValue.ArcVal -> ev.sectorArea
                        is EvaluatedValue.IntegralVal -> ev.area
                        else -> null
                    }
                    "radius" -> (target?.evaluated as? EvaluatedValue.CircleVal)?.radius
                    "slope" -> when (val ev = target?.evaluated) {
                        is EvaluatedValue.SlopeVal -> ev.slope
                        is EvaluatedValue.LineVal -> if (abs(ev.b) > GeometryMath.EPS) -ev.a / ev.b else Double.NaN
                        is EvaluatedValue.SegmentVal -> {
                            val dx = ev.p2.x - ev.p1.x
                            if (abs(dx) > GeometryMath.EPS) (ev.p2.y - ev.p1.y) / dx else Double.NaN
                        }
                        else -> null
                    }
                    else -> null
                }
            }
        }
    }

    private fun nthDerivative(
        expr: String,
        x: Double,
        order: Int,
        variables: Map<String, Double>,
        lookup: (String, String) -> Double?
    ): Double {
        if (order <= 1) {
            val h = 1e-4
            val f1 = ExpressionParser.evaluate(expr, variables + ("x" to (x + h)), lookup)
            val f0 = ExpressionParser.evaluate(expr, variables + ("x" to (x - h)), lookup)
            return (f1 - f0) / (2.0 * h)
        }
        val h = 1e-3
        val d1 = nthDerivative(expr, x + h, order - 1, variables, lookup)
        val d0 = nthDerivative(expr, x - h, order - 1, variables, lookup)
        return (d1 - d0) / (2.0 * h)
    }

    private fun integrateWithLookup(
        expr: String,
        a: Double,
        b: Double,
        variables: Map<String, Double>,
        lookup: (String, String) -> Double?,
        n: Int = 48
    ): Double {
        if (!a.isFinite() || !b.isFinite()) return Double.NaN
        if (abs(b - a) < 1e-12) return 0.0
        val steps = if (n % 2 == 0) n else n + 1
        val h = (b - a) / steps
        var sum = ExpressionParser.evaluate(expr, variables + ("x" to a), lookup) +
            ExpressionParser.evaluate(expr, variables + ("x" to b), lookup)
        for (i in 1 until steps) {
            val xi = a + i * h
            val yi = ExpressionParser.evaluate(expr, variables + ("x" to xi), lookup)
            if (yi.isFinite()) sum += if (i % 2 == 0) 2.0 * yi else 4.0 * yi
        }
        return sum * h / 3.0
    }
}
