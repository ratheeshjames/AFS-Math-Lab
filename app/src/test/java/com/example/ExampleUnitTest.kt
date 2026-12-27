package com.example

import com.example.geogebra.data.GgbArchiveCodec
import com.example.geogebra.engine.CommandParser
import com.example.geogebra.engine.DistributionType
import com.example.geogebra.engine.ExpressionParser
import com.example.geogebra.engine.GeoKernel
import com.example.geogebra.engine.GeometryMath
import com.example.geogebra.engine.ProbabilityMath
import com.example.geogebra.engine.TailMode
import com.example.geogebra.model.*
import com.example.geogebra.ui.ClassicColorPalette
import com.example.geogebra.ui.SpreadsheetEngine
import androidx.compose.ui.geometry.Offset
import com.example.geogebra.ui.canvas.LatexNode
import com.example.geogebra.ui.canvas.LatexParser
import com.example.geogebra.ui.canvas.MathLatexFormatter
import com.example.geogebra.ui.canvas.clampLabelOriginToViewport
import com.example.geogebra.viewmodel.HitTestEngine
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class ExampleUnitTest {

    @Test
    fun expressionParserEvaluatesMathRootsAndIntegrals() {
        val v = ExpressionParser.evaluate("2x^2 - 8", mapOf("x" to 3.0))
        assertEquals(10.0, v, 1e-6)

        val roots = ExpressionParser.findRoots("x^2 - 4", -5.0, 5.0, emptyMap())
        assertEquals(2, roots.size)
        assertEquals(-2.0, roots[0], 1e-3)
        assertEquals(2.0, roots[1], 1e-3)

        val extrema = ExpressionParser.findExtrema("x^2 - 4x + 1", -5.0, 5.0, emptyMap())
        assertEquals(1, extrema.size)
        assertEquals(2.0, extrema[0].first, 1e-3)
        assertEquals(-3.0, extrema[0].second, 1e-3)

        val integral = ExpressionParser.integrate("x^2", 0.0, 3.0, emptyMap())
        assertEquals(9.0, integral, 1e-3)
    }

    @Test
    fun dagKernelEvaluatesCirclesIntersectionsAndTransforms() {
        val prefs = AppPreferences()
        val r1 = CommandParser.executeInput("A = (0, 0)", emptyList(), prefs, 1, Vec2(0.0, 0.0), -10.0, 10.0)
        val r2 = CommandParser.executeInput("B = (2, 0)", r1.newObjects, prefs, 2, Vec2(0.0, 0.0), -10.0, 10.0)
        var objs = GeoKernel.evaluateAll(r1.newObjects + r2.newObjects, prefs, -10.0, 10.0)

        val r3 = CommandParser.executeInput("Circle(A, 2)", objs, prefs, 3, Vec2(0.0, 0.0), -10.0, 10.0)
        val r4 = CommandParser.executeInput("Circle(B, 2)", objs + r3.newObjects, prefs, 4, Vec2(0.0, 0.0), -10.0, 10.0)
        objs = GeoKernel.evaluateAll(objs + r3.newObjects + r4.newObjects, prefs, -10.0, 10.0)

        val c1 = objs[2].evaluated as EvaluatedValue.CircleVal
        val c2 = objs[3].evaluated as EvaluatedValue.CircleVal
        val inters = GeometryMath.intersectCircleCircle(c1, c2)
        assertEquals(2, inters.size)
        assertEquals(1.0, inters[0].x, 1e-4)
        assertTrue(abs(abs(inters[0].y) - sqrt(3.0)) < 1e-4)
    }

    @Test
    fun conicThroughFivePointsSolvesUnitCircle() {
        val pts = (0 until 5).map { i ->
            val a = i * 2 * PI / 5.0
            Vec2(cos(a), sin(a))
        }
        val conic = GeometryMath.buildConicFivePoints(pts)
        assertNotNull(conic)
        assertEquals(ConicKind.CIRCLE, conic!!.kind)
        assertEquals(PI, conic.area!!, 1e-2)
    }

    @Test
    fun freehandShapeRecognizerDetectsSegmentAndCircle() {
        val linePts = (0..20).map { i -> Vec2(i * 0.2, i * 0.1 + 1.0) }
        assertTrue(GeometryMath.recognizeFreehandShape(linePts, 0.3) is GeometryMath.RecognizedShape.SegmentShape)

        val circlePts = (0..36).map { i ->
            val a = i * 2 * PI / 36.0
            Vec2(2.0 + 3.0 * cos(a), -1.0 + 3.0 * sin(a))
        }
        val recognized = GeometryMath.recognizeFreehandShape(circlePts, 0.3)
        assertTrue(recognized is GeometryMath.RecognizedShape.CircleShape)
        val cs = recognized as GeometryMath.RecognizedShape.CircleShape
        assertEquals(3.0, cs.radius, 0.2)
    }

    @Test
    fun classic5InputBarCommandsWorkCorrectly() {
        val prefs = AppPreferences()
        var objs = emptyList<GeoObject>()
        var step = 1

        fun run(cmd: String): CommandParser.CommandResult {
            val res = CommandParser.executeInput(cmd, objs, prefs, step++, Vec2(0.0, 0.0), -10.0, 10.0)
            assertNull("Command '$cmd' failed with error: ${res.error}", res.error)
            var next = res.updatedObjects ?: objs
            if (res.deletedIds.isNotEmpty()) next = next.filter { it.id !in res.deletedIds }
            if (res.newObjects.isNotEmpty()) next = next + res.newObjects
            objs = GeoKernel.evaluateAll(next, prefs, -10.0, 10.0)
            return res
        }

        // Inline point literals & nested commands
        run("Circle((1, 2), 3)")
        val c = objs.last { it.type == GeoType.CIRCLE }.evaluated as EvaluatedValue.CircleVal
        assertEquals(1.0, c.center.x, 1e-6)
        assertEquals(2.0, c.center.y, 1e-6)
        assertEquals(3.0, c.radius, 1e-6)

        // Vertical line and shifted ellipse equation
        run("x = 4")
        val vLine = objs.last { it.type == GeoType.LINE }.evaluated as EvaluatedValue.LineVal
        assertEquals(4.0, vLine.p1.x, 1e-5)

        run("(x - 2)^2 + (y + 1)^2 = 16")
        val conic = objs.last { it.type == GeoType.CONIC }.evaluated as EvaluatedValue.ConicVal
        assertEquals(ConicKind.CIRCLE, conic.kind)
        assertEquals(2.0, conic.center!!.x, 1e-3)
        assertEquals(-1.0, conic.center!!.y, 1e-3)

        // Function, Derivative, Shaded Integral (usable as variable too), Piecewise If
        run("f(x) = x^2")
        run("g = Derivative(f)")
        run("area1 = Integral(f, 0, 3)")
        val areaVal = (objs.find { it.name == "area1" }!!.evaluated as EvaluatedValue.IntegralVal).area
        assertEquals(9.0, areaVal, 1e-3)
        run("doubleArea = 2 * area1")
        assertEquals(18.0, (objs.find { it.name == "doubleArea" }!!.evaluated as EvaluatedValue.NumberVal).value, 1e-3)

        val lookup = GeoKernel.buildObjectLookup(objs.associateBy { it.name }, emptyMap())
        val derivAt3 = ExpressionParser.evaluate("g(3)", emptyMap(), lookup)
        assertEquals(6.0, derivAt3, 1e-2)

        run("h = If(x >= 0, x^2, -x)")
        assertEquals(GeoType.FUNCTION, objs.find { it.name == "h" }!!.type)

        // In-place redefinition preserves object ID
        run("P = (1, 1)")
        val origId = objs.find { it.name == "P" }!!.id
        run("P = (5, 7)")
        val redef = objs.find { it.name == "P" }!!
        assertEquals(origId, redef.id)
        assertEquals(5.0, (redef.evaluated as EvaluatedValue.PointVal).pos.x, 1e-6)

        // Statistics, Sequence, Number theory & factorial
        run("m = Mean({2, 4, 6, 8})")
        assertEquals(5.0, (objs.find { it.name == "m" }!!.evaluated as EvaluatedValue.NumberVal).value, 1e-6)
        run("fact5 = 5!")
        assertEquals(120.0, (objs.find { it.name == "fact5" }!!.evaluated as EvaluatedValue.NumberVal).value, 1e-6)
        run("seq = Sequence((k, k), k, 1, 3)")
        val listVal = objs.find { it.name == "seq" }!!.evaluated as EvaluatedValue.ListVal
        assertEquals(3, listVal.itemIds.size)
    }

    @Test
    fun v2ParametricCurvesInequalitiesAndIntegralBetween() {
        val prefs = AppPreferences()
        var objs = emptyList<GeoObject>()
        var step = 1

        fun run(cmd: String) {
            val res = CommandParser.executeInput(cmd, objs, prefs, step++, Vec2(0.0, 0.0), -10.0, 10.0)
            assertNull("Command '$cmd' failed: ${res.error}", res.error)
            var next = res.updatedObjects ?: objs
            if (res.newObjects.isNotEmpty()) next = next + res.newObjects
            objs = GeoKernel.evaluateAll(next, prefs, -10.0, 10.0)
        }

        // Parametric ellipse
        run("c1 = Curve(2*cos(t), sin(t), t, 0, 2*pi)")
        val curveObj = objs.find { it.name == "c1" }!!
        assertEquals(GeoType.PARAMETRIC_CURVE, curveObj.type)
        val cv = curveObj.evaluated as EvaluatedValue.ParametricCurveVal
        assertTrue(cv.points.size > 50)
        val pAtZero = GeometryMath.pointOnObjectAtParam(cv, 0.0)!!
        assertEquals(2.0, pAtZero.x, 1e-2)
        assertEquals(0.0, pAtZero.y, 1e-2)

        // Inequalities: explicit, general 2D, and 1D compound
        run("ineq1: y > x^2 - 1")
        val iq1 = objs.find { it.name == "ineq1" }!!
        assertEquals(GeoType.INEQUALITY, iq1.type)
        val iq1Val = iq1.evaluated as EvaluatedValue.InequalityVal
        assertEquals(InequalityOp.GT, iq1Val.op)
        assertEquals("x^2 - 1", iq1Val.yBoundaryExpr)

        run("ineq2: x^2 + y^2 <= 9")
        val iq2 = objs.find { it.name == "ineq2" }!!.evaluated as EvaluatedValue.InequalityVal
        assertEquals(InequalityOp.LE, iq2.op)
        assertNull(iq2.yBoundaryExpr)

        run("ineq3: -2 <= x <= 3")
        val iq3 = objs.find { it.name == "ineq3" }!!.evaluated as EvaluatedValue.InequalityVal
        assertEquals(-2.0, iq3.xLow!!, 1e-6)
        assertEquals(3.0, iq3.xHigh!!, 1e-6)

        // IntegralBetween(f, g, 0, 2) for f(x)=x+2 and g(x)=x^2 -> ∫(x+2-x^2)dx from 0..2 = 2 + 4 - 8/3 = 10/3
        run("f(x) = x + 2")
        run("g(x) = x^2")
        run("ib = IntegralBetween(f, g, 0, 2)")
        val ibVal = objs.find { it.name == "ib" }!!.evaluated as EvaluatedValue.IntegralVal
        assertEquals(10.0 / 3.0, ibVal.area, 1e-2)
    }

    @Test
    fun v2LatexParserBuildsStructuredAst() {
        val ast1 = LatexParser.parse("""\frac{x^{2} + 1}{\sqrt{x}}""")
        assertTrue("Expected Frac root, got $ast1", ast1 is LatexNode.Frac)
        val frac = ast1 as LatexNode.Frac
        assertTrue(frac.den is LatexNode.Sqrt)

        val ast2 = LatexParser.parse("""\int_{0}^{\pi} \sin(x)\,dx""")
        assertTrue(ast2 is LatexNode.Seq)
        val children2 = (ast2 as LatexNode.Seq).items
        assertTrue(children2.any { it is LatexNode.BigOp })
    }

    @Test
    fun v2GgbArchiveRoundTripPreservesObjectsAndOffsets() {
        val prefs = AppPreferences()
        var objs = emptyList<GeoObject>()
        var step = 1
        fun run(cmd: String) {
            val res = CommandParser.executeInput(cmd, objs, prefs, step++, Vec2(0.0, 0.0), -10.0, 10.0)
            assertNull(res.error)
            objs = GeoKernel.evaluateAll(objs + res.newObjects, prefs, -10.0, 10.0)
        }
        run("A = (1, 2)")
        run("B = (4, 6)")
        run("Segment(A, B)")
        run("Circle(A, 3)")
        run("f(x) = sin(x) + 1")
        // Apply custom label offset to A
        objs = objs.map { o ->
            if (o.name == "A") o.copy(style = o.style.copy(labelOffsetX = 18f, labelOffsetY = -12f)) else o
        }

        val zipBytes = GgbArchiveCodec.exportGgbBytes(objs, prefs, Vec2(1.0, -0.5), 60.0, 60.0)
        assertTrue(GgbArchiveCodec.isZipArchive(zipBytes))

        val imported = GgbArchiveCodec.importGgbBytes(zipBytes, prefs)
        val reEval = GeoKernel.evaluateAll(imported.objects, prefs, -10.0, 10.0)
        val impA = reEval.find { it.name == "A" }
        assertNotNull(impA)
        assertEquals(1.0, (impA!!.evaluated as EvaluatedValue.PointVal).pos.x, 1e-4)
        assertEquals(2.0, (impA.evaluated as EvaluatedValue.PointVal).pos.y, 1e-4)
        assertEquals(18f, impA.style.labelOffsetX, 0.5f)
        assertEquals(-12f, impA.style.labelOffsetY, 0.5f)

        val impSeg = reEval.find { it.type == GeoType.SEGMENT }
        assertNotNull(impSeg)
        assertEquals(5.0, (impSeg!!.evaluated as EvaluatedValue.SegmentVal).length, 1e-3)

        val impCircle = reEval.find { it.type == GeoType.CIRCLE }
        assertNotNull(impCircle)
        assertEquals(3.0, (impCircle!!.evaluated as EvaluatedValue.CircleVal).radius, 1e-3)

        val impFunc = reEval.find { it.type == GeoType.FUNCTION }
        assertNotNull(impFunc)
    }

    @Test
    fun v2ProbabilityMathAndSpreadsheetEngine() {
        // Standard Normal P(-1.96 <= X <= 1.96) ≈ 0.9500
        val pNorm = ProbabilityMath.intervalProbability(DistributionType.NORMAL, TailMode.INTERVAL, -1.96, 1.96, 0.0, 1.0)
        assertEquals(0.95, pNorm, 2e-3)

        // Inverse Normal at 0.975 ≈ 1.96
        val z975 = ProbabilityMath.inverseCdf(DistributionType.NORMAL, 0.975, 0.0, 1.0)
        assertEquals(1.96, z975, 5e-3)

        // Binomial(n=10, p=0.5), P(X = 5) = 252 / 1024 = 0.24609375
        val pBin5 = ProbabilityMath.intervalProbability(DistributionType.BINOMIAL, TailMode.INTERVAL, 5.0, 5.0, 10.0, 0.5)
        assertEquals(252.0 / 1024.0, pBin5, 1e-4)

        // Poisson(lambda=3), P(X <= 2) = e^-3 * (1 + 3 + 9/2) ≈ 0.42319
        val pPois = ProbabilityMath.intervalProbability(DistributionType.POISSON, TailMode.LEFT, 0.0, 2.0, 3.0, 0.0)
        assertEquals(0.42319, pPois, 1e-3)

        // Spreadsheet formula engine
        val sheet = mapOf(
            "A1" to "2",
            "A2" to "4",
            "A3" to "6",
            "B1" to "=A1*3",
            "B2" to "=Sum(A1:A3)",
            "B3" to "=Mean(A1:A3)",
            "C1" to "=(A1, B1)"
        )
        val evaluated = SpreadsheetEngine.evaluateAll(sheet)
        assertEquals(6.0, (evaluated["B1"] as SpreadsheetEngine.CellValue.Num).value, 1e-6)
        assertEquals(12.0, (evaluated["B2"] as SpreadsheetEngine.CellValue.Num).value, 1e-6)
        assertEquals(4.0, (evaluated["B3"] as SpreadsheetEngine.CellValue.Num).value, 1e-6)
        val pt = (evaluated["C1"] as SpreadsheetEngine.CellValue.Point).pos
        assertEquals(2.0, pt.x, 1e-6)
        assertEquals(6.0, pt.y, 1e-6)
    }

    @Test
    fun auditToolFixesGeometryAndKernelBehavior() {
        val prefs = AppPreferences()

        // 1. Point in Region (circle & polygon) + clamping + PointOnObject interiorOffset
        val unitCircle = EvaluatedValue.CircleVal(Vec2(0.0, 0.0), 4.0)
        assertTrue(GeometryMath.isPointInsideRegion(Vec2(1.0, 1.0), unitCircle))
        assertFalse(GeometryMath.isPointInsideRegion(Vec2(5.0, 0.0), unitCircle))
        val clamped = GeometryMath.clampPointToRegion(Vec2(10.0, 0.0), unitCircle)!!
        assertEquals(4.0, clamped.x, 1e-6)
        assertEquals(0.0, clamped.y, 1e-6)

        val square = EvaluatedValue.PolygonVal(listOf(Vec2(0.0, 0.0), Vec2(4.0, 0.0), Vec2(4.0, 4.0), Vec2(0.0, 4.0)), 16.0, 16.0)
        assertTrue(GeometryMath.signedPolygonArea(square.vertices) > 0.0)
        assertTrue(GeometryMath.signedPolygonArea(square.vertices.reversed()) < 0.0)
        assertTrue(GeometryMath.isPointInsideRegion(Vec2(2.0, 2.0), square))
        val clampedSq = GeometryMath.clampPointToRegion(Vec2(10.0, 2.0), square)!!
        assertEquals(4.0, clampedSq.x, 1e-4)
        assertEquals(2.0, clampedSq.y, 1e-4)

        // 2. Parallel tangents to Circle and Ellipse (TangentLineConic)
        val horizLine = GeometryMath.lineFromPoints(Vec2(0.0, 0.0), Vec2(1.0, 0.0))!!
        val circleTangents = GeometryMath.tangentsParallelToLineCircle(horizLine, unitCircle)
        assertEquals(2, circleTangents.size)
        val yIntercepts = circleTangents.map { it.p1.y }.sorted()
        assertEquals(-4.0, yIntercepts[0], 1e-4)
        assertEquals(4.0, yIntercepts[1], 1e-4)

        val ellipse = GeometryMath.buildEllipse(Vec2(-3.0, 0.0), Vec2(3.0, 0.0), Vec2(5.0, 0.0))!!
        val ellipseTangents = GeometryMath.tangentsParallelToLineConic(horizLine, ellipse)
        assertEquals(2, ellipseTangents.size)
        val eYs = ellipseTangents.map { it.p1.y }.sorted()
        assertEquals(-4.0, eYs[0], 1e-2)
        assertEquals(4.0, eYs[1], 1e-2)

        // 3. Circle inversion: line not through center inverts to a circle passing through center
        val invCircle = EvaluatedValue.CircleVal(Vec2(0.0, 0.0), 2.0)
        val lineAtX4 = GeometryMath.lineFromPoints(Vec2(4.0, 0.0), Vec2(4.0, 1.0))!!
        val inverted = GeometryMath.invertValueCircle(lineAtX4, invCircle)
        assertTrue("Line not through inversion center should invert to CircleVal", inverted is EvaluatedValue.CircleVal)
        val invC = inverted as EvaluatedValue.CircleVal
        assertEquals(0.5, invC.center.x, 1e-5)
        assertEquals(0.0, invC.center.y, 1e-5)
        assertEquals(0.5, invC.radius, 1e-5)

        // 4. Relation analysis: Point-Circle and Line-Circle
        val relPtOnCircle = GeometryMath.analyzeRelation(
            GeoObject(id = "p", name = "P", type = GeoType.POINT, definition = GeoDefinition.FreePoint(4.0, 0.0), evaluated = EvaluatedValue.PointVal(Vec2(4.0, 0.0))),
            GeoObject(id = "c", name = "c", type = GeoType.CIRCLE, definition = GeoDefinition.CircleCenterRadius("o", "4"), evaluated = unitCircle),
            prefs
        )
        assertTrue(relPtOnCircle.any { it.contains("lies on", ignoreCase = true) })

        val tangentLineAtY4 = GeometryMath.lineFromPoints(Vec2(0.0, 4.0), Vec2(1.0, 4.0))!!
        val relTangentLine = GeometryMath.analyzeRelation(
            GeoObject(id = "l", name = "f", type = GeoType.LINE, definition = GeoDefinition.LineEquation(0.0, 1.0, 4.0), evaluated = tangentLineAtY4),
            GeoObject(id = "c", name = "c", type = GeoType.CIRCLE, definition = GeoDefinition.CircleCenterRadius("o", "4"), evaluated = unitCircle),
            prefs
        )
        assertTrue(relTangentLine.any { it.contains("tangent", ignoreCase = true) })

        // 5. DynamicRegularPolygonDef driven by Integer Slider + Compass from Circle + AngleRange + Slider-driven Locus
        val nSlider = GeoObject(
            id = "s_n", name = "n", type = GeoType.SLIDER,
            definition = GeoDefinition.SliderDef(value = 6.0, min = 3.0, max = 12.0, increment = 1.0, isInteger = true)
        )
        val pA = GeoObject(id = "pA", name = "A", type = GeoType.POINT, definition = GeoDefinition.FreePoint(0.0, 0.0))
        val pB = GeoObject(id = "pB", name = "B", type = GeoType.POINT, definition = GeoDefinition.FreePoint(2.0, 0.0))
        val dynHex = GeoObject(
            id = "poly1", name = "poly1", type = GeoType.POLYGON,
            definition = GeoDefinition.DynamicRegularPolygonDef("pA", "pB", "n")
        )
        val baseCircle = GeoObject(
            id = "c1", name = "c", type = GeoType.CIRCLE,
            definition = GeoDefinition.CircleCenterRadius("pA", "3")
        )
        val compassFromCircle = GeoObject(
            id = "c2", name = "d", type = GeoType.CIRCLE,
            definition = GeoDefinition.CompassCircle(p1Id = "", p2Id = null, segmentId = "c1", centerId = "pB")
        )
        val pC = GeoObject(id = "pC", name = "C", type = GeoType.POINT, definition = GeoDefinition.FreePoint(0.0, -2.0))
        val angleReflex = GeoObject(
            id = "ang1", name = "α", type = GeoType.ANGLE,
            definition = GeoDefinition.AngleThreePoints("pB", "pA", "pC"),
            style = GeoStyle(angleRange = AngleRange.ZERO_TO_180)
        )
        val distObj = GeoObject(
            id = "d1", name = "distAB", type = GeoType.TEXT,
            definition = GeoDefinition.DistanceMeasure("pA", "pB", Vec2(1.0, 1.0))
        )
        val areaObj = GeoObject(
            id = "a1", name = "areaC", type = GeoType.TEXT,
            definition = GeoDefinition.AreaMeasure("c1", Vec2(1.0, -1.0))
        )
        // Slider-driven Locus: point Q = (n, n^2) as slider n varies
        val ptQ = GeoObject(
            id = "pQ", name = "Q", type = GeoType.POINT,
            definition = GeoDefinition.ExpressionPoint("n", "n^2")
        )
        val sliderLocus = GeoObject(
            id = "loc1", name = "loc1", type = GeoType.LOCUS,
            definition = GeoDefinition.LocusDef("pQ", "s_n")
        )

        val evaluated = GeoKernel.evaluateAll(
            listOf(nSlider, pA, pB, pC, dynHex, baseCircle, compassFromCircle, angleReflex, distObj, areaObj, ptQ, sliderLocus),
            prefs, -10.0, 10.0
        )

        val hexVal = evaluated.find { it.id == "poly1" }!!.evaluated as EvaluatedValue.PolygonVal
        assertEquals(6, hexVal.vertices.size)

        val compVal = evaluated.find { it.id == "c2" }!!.evaluated as EvaluatedValue.CircleVal
        assertEquals(2.0, compVal.center.x, 1e-6)
        assertEquals(3.0, compVal.radius, 1e-6)

        val angVal = evaluated.find { it.id == "ang1" }!!.evaluated as EvaluatedValue.AngleVal
        // CCW from B(2,0) to C(0,-2) around A(0,0) is 270°, clamped by ZERO_TO_180 to 90° (PI/2)
        assertEquals(PI / 2.0, angVal.sweepAngleRad, 1e-4)

        val distText = (evaluated.find { it.id == "d1" }!!.evaluated as EvaluatedValue.TextVal).renderedText
        assertFalse("Distance text should not hardcode cm units", distText.contains("cm"))
        assertTrue(distText.contains("2"))

        val areaText = (evaluated.find { it.id == "a1" }!!.evaluated as EvaluatedValue.TextVal).renderedText
        assertFalse("Area text should not hardcode cm² units", areaText.contains("cm"))

        val locVal = evaluated.find { it.id == "loc1" }!!.evaluated as EvaluatedValue.LocusVal
        assertTrue("Slider-driven locus should produce sampled curve points", locVal.points.size >= 10)

        // 6. Polyline intersection & Function-Circle intersection with slider variables
        val poly = EvaluatedValue.PolylineVal(listOf(Vec2(0.0, 0.0), Vec2(2.0, 2.0), Vec2(4.0, 0.0)), 4.0 * sqrt(2.0))
        val hLine1 = GeometryMath.lineFromPoints(Vec2(0.0, 1.0), Vec2(4.0, 1.0))!!
        val polyHits = GeometryMath.intersectObjects(poly, hLine1, emptyMap(), -10.0, 10.0)
        assertEquals(2, polyHits.size)
        assertEquals(1.0, polyHits.minOf { it.x }, 1e-4)
        assertEquals(3.0, polyHits.maxOf { it.x }, 1e-4)

        val fnSlider = EvaluatedValue.FunctionVal("k")
        val fnCircleHits = GeometryMath.intersectObjects(fnSlider, unitCircle, mapOf("k" to 0.0), -10.0, 10.0)
        assertEquals(2, fnCircleHits.size)
        assertEquals(-4.0, fnCircleHits.minOf { it.x }, 1e-2)
        assertEquals(4.0, fnCircleHits.maxOf { it.x }, 1e-2)
    }

    @Test
    fun axisIntersectionAndSnappingMatchClassic5() {
        val prefs = AppPreferences()
        var objs = emptyList<GeoObject>()
        var step = 1
        fun run(cmd: String) {
            val res = CommandParser.executeInput(cmd, objs, prefs, step++, Vec2(0.0, 0.0), -10.0, 10.0)
            assertNull("Command '$cmd' failed: ${res.error}", res.error)
            var next = res.updatedObjects ?: objs
            if (res.newObjects.isNotEmpty()) next = next + res.newObjects
            objs = GeoKernel.evaluateAll(next, prefs, -10.0, 10.0)
        }

        // 1. Intersect(f, xAxis) and Intersect(f, yAxis) via Input Bar & GeoKernel
        run("f(x) = x^2 - 4")
        run("Intersect(f, xAxis)")
        val xInterPts = objs.filter { it.definition is GeoDefinition.IntersectPoint && it.commandText.contains("xAxis") }
            .map { (it.evaluated as EvaluatedValue.PointVal).pos }
            .sortedBy { it.x }
        assertEquals(2, xInterPts.size)
        assertEquals(-2.0, xInterPts[0].x, 1e-3)
        assertEquals(0.0, xInterPts[0].y, 1e-3)
        assertEquals(2.0, xInterPts[1].x, 1e-3)
        assertEquals(0.0, xInterPts[1].y, 1e-3)

        run("Intersect(f, yAxis)")
        val yInterPts = objs.filter { it.definition is GeoDefinition.IntersectPoint && it.commandText.contains("yAxis") }
            .map { (it.evaluated as EvaluatedValue.PointVal).pos }
        assertEquals(1, yInterPts.size)
        assertEquals(0.0, yInterPts[0].x, 1e-3)
        assertEquals(-4.0, yInterPts[0].y, 1e-3)

        // 2. Even-multiplicity tangent root on xAxis: g(x) = (x - 1.5)^2
        run("g(x) = (x - 1.5)^2")
        val tangentHits = GeometryMath.intersectObjects(
            objs.find { it.name == "g" }!!.evaluated,
            BuiltinAxes.xAxisLine(),
            emptyMap(),
            -10.0,
            10.0
        )
        assertEquals(1, tangentHits.size)
        assertEquals(1.5, tangentHits[0].x, 1e-3)
        assertEquals(0.0, tangentHits[0].y, 1e-3)

        // 3. Axis hit-testing: only hit when includeAxes = true and axes visible
        val hitX = HitTestEngine.findHitObject(
            worldPos = Vec2(5.0, 0.08),
            objects = emptyList(),
            scaleX = 60.0,
            scaleY = 60.0,
            prefs = prefs,
            includeAxes = true
        )
        assertEquals(BuiltinAxes.X_AXIS_ID, hitX?.id)

        val hitXDisabled = HitTestEngine.findHitObject(
            worldPos = Vec2(5.0, 0.08),
            objects = emptyList(),
            scaleX = 60.0,
            scaleY = 60.0,
            prefs = prefs,
            includeAxes = false
        )
        assertNull(hitXDisabled)

        // 4. Direct intersection tap detects curve ∩ xAxis and prefers user curve over (xAxis ∩ yAxis) at origin
        val fnObj = objs.find { it.name == "f" }!!
        val directXRoot = HitTestEngine.findDirectIntersection(
            rawWorld = Vec2(2.05, 0.05),
            objects = listOf(fnObj),
            prefs = prefs,
            scaleX = 60.0,
            scaleY = 60.0,
            xMin = -10.0,
            xMax = 10.0
        )
        assertNotNull(directXRoot)
        assertEquals(2.0, directXRoot!!.worldPos.x, 1e-3)
        assertEquals(0.0, directXRoot.worldPos.y, 1e-3)
        assertTrue(directXRoot.obj1.id == BuiltinAxes.X_AXIS_ID || directXRoot.obj2.id == BuiltinAxes.X_AXIS_ID)

        val originLine = GeoObject(
            id = "line_origin",
            name = "h",
            type = GeoType.LINE,
            definition = GeoDefinition.LineEquation(1.0, -1.0, 0.0),
            evaluated = GeometryMath.lineFromPoints(Vec2(0.0, 0.0), Vec2(1.0, 1.0))!!,
            isVisibleEvaluated = true
        )
        val directOrigin = HitTestEngine.findDirectIntersection(
            rawWorld = Vec2(0.02, 0.02),
            objects = listOf(originLine),
            prefs = prefs,
            scaleX = 60.0,
            scaleY = 60.0,
            xMin = -10.0,
            xMax = 10.0
        )
        assertNotNull(directOrigin)
        assertFalse(
            "At origin, user curve intersection should be preferred over (xAxis ∩ yAxis)",
            BuiltinAxes.isBuiltinAxisId(directOrigin!!.obj1.id) && BuiltinAxes.isBuiltinAxisId(directOrigin.obj2.id)
        )

        // 5. Axis tick snapping even when grid is OFF, adapting to zoom & π/2 preset
        val noGridPrefs = prefs.copy(
            graphics = prefs.graphics.copy(
                showAxes = true,
                grid = prefs.graphics.grid.copy(showGrid = false)
            )
        )
        // Zoomed out (scale = 30 px/unit -> niceStep = 2.0): near (4.1, 0.1) snaps to xAxis tick (4, 0)
        val snapZoomedOut = HitTestEngine.computeSnap(
            rawWorld = Vec2(4.1, 0.1),
            objects = emptyList(),
            prefs = noGridPrefs,
            scaleX = 30.0,
            scaleY = 30.0,
            xMin = -20.0,
            xMax = 20.0
        )
        assertEquals(4.0, snapZoomedOut.worldPos.x, 1e-6)
        assertEquals(0.0, snapZoomedOut.worldPos.y, 1e-6)
        assertEquals(BuiltinAxes.X_AXIS_ID, snapZoomedOut.snappedObjectId)

        // π/2 preset on xAxis: near (1.60, 0.05) snaps to (π/2, 0)
        val piPrefs = noGridPrefs.copy(
            graphics = noGridPrefs.graphics.copy(
                xAxis = noGridPrefs.graphics.xAxis.copy(distancePreset = "π/2")
            )
        )
        val snapPi = HitTestEngine.computeSnap(
            rawWorld = Vec2(1.60, 0.05),
            objects = emptyList(),
            prefs = piPrefs,
            scaleX = 60.0,
            scaleY = 60.0
        )
        assertEquals(PI / 2.0, snapPi.worldPos.x, 1e-6)
        assertEquals(0.0, snapPi.worldPos.y, 1e-6)

        // 6. Dragging a Point(xAxis) snaps to curve roots and tick marks via snapAxisParam
        val snappedToRoot = HitTestEngine.snapAxisParam(
            rawParam = 2.08,
            isXAxis = true,
            objects = listOf(fnObj),
            prefs = noGridPrefs,
            scaleX = 60.0,
            scaleY = 60.0,
            xMin = -10.0,
            xMax = 10.0
        )
        assertEquals(2.0, snappedToRoot, 1e-3)

        val snappedToTick = HitTestEngine.snapAxisParam(
            rawParam = -3.07,
            isXAxis = true,
            objects = emptyList(),
            prefs = noGridPrefs,
            scaleX = 60.0,
            scaleY = 60.0,
            xMin = -10.0,
            xMax = 10.0
        )
        assertEquals(-3.0, snappedToTick, 1e-6)
    }

    @Test
    fun mathLatexFormatterAndParserCoverExpressionsAndObjects() {
        val prefs = AppPreferences()

        // Expression-to-LaTeX conversions
        assertEquals("x^{2}", MathLatexFormatter.expressionToLatex("x^2"))
        assertEquals("x^{-2}", MathLatexFormatter.expressionToLatex("x^-2"))
        assertEquals("x^{2n + 1}", MathLatexFormatter.expressionToLatex("x^(2n + 1)"))
        assertEquals("\\sqrt{x^{2} + 1}", MathLatexFormatter.expressionToLatex("sqrt(x^2 + 1)"))
        assertEquals("\\frac{x + 1}{x - 1}", MathLatexFormatter.expressionToLatex("(x + 1)/(x - 1)"))
        assertEquals("\\frac{\\sin(x)}{x} + \\pi", MathLatexFormatter.expressionToLatex("sin(x)/x + pi"))

        // Existing rich LaTeX stays intact
        val rawLatex = """\frac{1}{2} + \int_{0}^{\pi} x\,dx"""
        assertEquals(rawLatex, MathLatexFormatter.expressionToLatex(rawLatex))
        assertTrue(MathLatexFormatter.containsLatexSyntax(rawLatex))
        assertTrue(MathLatexFormatter.containsLatexSyntax("x^2 + 1"))
        assertFalse(MathLatexFormatter.containsLatexSyntax("Hello world"))

        // GeoObject algebra & canvas label formatting for f(x) = x^2
        val fnObj = GeoObject(
            id = "fn1",
            name = "f",
            type = GeoType.FUNCTION,
            definition = GeoDefinition.FunctionDef("x^2"),
            evaluated = EvaluatedValue.FunctionVal("x^2"),
            style = GeoStyle(labelMode = LabelMode.NAME_AND_VALUE)
        )
        assertEquals("f(x) = x^{2}", MathLatexFormatter.formatObjectAlgebraLatex(fnObj, prefs))
        assertEquals("f(x) = x^{2}", MathLatexFormatter.formatObjectCanvasLabelLatex(fnObj, prefs))
        assertEquals("x^{2}", MathLatexFormatter.formatObjectValueLatex(fnObj, prefs))

        // Construction protocol command formatting
        val cmdLatex = MathLatexFormatter.formatCommandLatex("Intersect(f, xAxis)", "POINT")
        assertTrue(cmdLatex.contains("\\text{Intersect}"))
        assertTrue(cmdLatex.contains("\\text{xAxis}"))

        // Parser handles unbraced negative exponents & unary minus without spurious whitespace
        val negExp = LatexParser.parseCached("x^-2")
        assertTrue("Expected Script node for x^-2, got $negExp", negExp is LatexNode.Script)
        val sup = (negExp as LatexNode.Script).sup
        assertTrue("Expected Seq([- , 2]) in superscript, got $sup", sup is LatexNode.Seq)

        val ptAst = LatexParser.parseCached("(-2, -3)")
        assertTrue(ptAst is LatexNode.Seq)
        val atoms = (ptAst as LatexNode.Seq).items.filterIsInstance<LatexNode.Atom>().map { it.text }
        assertTrue("Unary minus should render compactly without spaces, got $atoms", atoms.contains("−"))
        assertFalse("Unary minus must not have binary spaces, got $atoms", atoms.contains(" − "))
    }

    @Test
    fun classic5DefaultsAndSpectrumPaletteAreAuthentic() {
        val prefs = AppPreferences()
        assertFalse("Grid must be OFF by default in GeoGebra Classic 5", prefs.graphics.grid.showGrid)
        assertFalse("Style Bar starts collapsed under Graphics header by default", prefs.layout.showStyleBar)

        val fnDefault = prefs.defaultStyles[ObjectCategory.FUNCTION]
        assertNotNull(fnDefault)
        assertEquals(0xFF222222L, fnDefault!!.colorArgb)

        val fnStyle = GeoKernel.defaultStyleFor(GeoType.FUNCTION, GeoDefinition.FunctionDef("x^3 - x"), prefs)
        assertEquals(0xFF222222L, fnStyle.colorArgb)

        // Spectrum matrix has 8 rows x 18 columns with monochrome white -> black ramp on row 7
        val matrix = ClassicColorPalette.spectrumMatrix
        assertEquals(8, matrix.size)
        assertTrue(matrix.all { it.size == 18 })
        assertEquals(0xFFFFFFFFL, matrix[7].first())
        assertEquals(0xFF000000L, matrix[7].last())
        assertEquals(Triple(64, 64, 64), ClassicColorPalette.rgbTriple(0xFF404040L))
    }

    @Test
    fun functionNameAndValueLabelClampsStrictlyInsideViewport() {
        val viewportW = 480f
        val viewportH = 360f
        val labelW = 260f
        val ascent = 26f
        val descent = 8f
        val margin = 10f

        // Function anchor near right/top edge must never overflow outside visible viewport
        val rightOverflow = clampLabelOriginToViewport(
            rawOrigin = Offset(390f, 12f),
            labelWidth = labelW,
            labelAscent = ascent,
            labelDescent = descent,
            viewportWidth = viewportW,
            viewportHeight = viewportH,
            margin = margin
        )
        assertTrue("Label left must be >= margin, got ${rightOverflow.x}", rightOverflow.x >= margin)
        assertTrue("Label right edge must stay inside viewport, got ${rightOverflow.x + labelW}", rightOverflow.x + labelW <= viewportW - margin + 0.01f)
        assertTrue("Label top edge must stay inside viewport, got ${rightOverflow.y - ascent}", rightOverflow.y - ascent >= margin - 0.01f)

        // Anchor near bottom-left edge must also stay fully visible
        val bottomLeft = clampLabelOriginToViewport(
            rawOrigin = Offset(-20f, 358f),
            labelWidth = labelW,
            labelAscent = ascent,
            labelDescent = descent,
            viewportWidth = viewportW,
            viewportHeight = viewportH,
            margin = margin
        )
        assertEquals(margin, bottomLeft.x, 0.01f)
        assertTrue("Label bottom edge must stay inside viewport, got ${bottomLeft.y + descent}", bottomLeft.y + descent <= viewportH - margin + 0.01f)
    }

    @Test
    fun toolbarMatchesExactClassic5GroupsAndLabels() {
        assertEquals(11, ToolGroup.entries.size)
        assertEquals(4, toolsInGroup(ToolGroup.MOVE).size)
        assertEquals(8, toolsInGroup(ToolGroup.POINT).size)
        assertEquals(7, toolsInGroup(ToolGroup.LINE).size)
        assertEquals(8, toolsInGroup(ToolGroup.SPECIAL_LINE).size)
        assertEquals(4, toolsInGroup(ToolGroup.POLYGON).size)
        assertEquals(9, toolsInGroup(ToolGroup.CIRCLE_ARC).size)
        assertEquals(4, toolsInGroup(ToolGroup.CONIC).size)
        assertEquals(8, toolsInGroup(ToolGroup.MEASURE).size)
        assertEquals(6, toolsInGroup(ToolGroup.TRANSFORM).size)
        assertEquals(6, toolsInGroup(ToolGroup.CONTROLS).size)
        // Group 11 in GeoGebra Classic 5 has 7 tools ending with Delete (Create New Tool lives in Tools menu)
        val viewTools = toolsInGroup(ToolGroup.VIEW)
        assertEquals(7, viewTools.size)
        assertEquals(GeoTool.DELETE, viewTools.last())
        assertEquals("Semicircle", GeoTool.SEMICIRCLE.label)
        assertEquals("List", GeoTool.CREATE_LIST.label)
    }

    @Test
    fun derivativeFunctionsSupportRootsIntersectionsAndHitTesting() {
        val prefs = AppPreferences()
        var objs = emptyList<GeoObject>()
        var step = 1
        fun run(cmd: String): CommandParser.CommandResult {
            val res = CommandParser.executeInput(cmd, objs, prefs, step++, Vec2(0.0, 0.0), -10.0, 10.0)
            assertNull("Command '$cmd' failed: ${res.error}", res.error)
            var next = res.updatedObjects ?: objs
            if (res.deletedIds.isNotEmpty()) next = next.filter { it.id !in res.deletedIds }
            if (res.newObjects.isNotEmpty()) next = next + res.newObjects
            objs = GeoKernel.evaluateAll(next, prefs, -10.0, 10.0)
            return res
        }

        // 1. Typing f'(x) without an explicit LHS auto-names it f' and evaluates as 3x^2 - 3
        run("f(x) = x^3 - 3x")
        run("f'(x)")
        val fPrime = objs.find { it.name == "f'" }
        assertNotNull("Expected bare f'(x) to auto-name as \"f'\", got ${objs.map { it.name }}", fPrime)
        assertEquals(GeoType.FUNCTION, fPrime!!.type)

        val lookup = GeoKernel.buildObjectLookup(objs.associateBy { it.name }, emptyMap())
        assertEquals(-3.0, ExpressionParser.evaluate("f'(0)", emptyMap(), lookup), 1e-2)
        assertEquals(0.0, ExpressionParser.evaluate("f'(1)", emptyMap(), lookup), 1e-2)
        assertEquals(24.0, ExpressionParser.evaluate("f'(3)", emptyMap(), lookup), 1e-1)

        // 2. Root(f') and Roots(f') find roots at x = -1 and x = 1
        run("Root(f')")
        val rootPtsFromSingular = objs.filter { it.definition is GeoDefinition.RootPoint && it.commandText.contains("Root(f')") }
            .map { (it.evaluated as EvaluatedValue.PointVal).pos }
            .sortedBy { it.x }
        assertEquals(2, rootPtsFromSingular.size)
        assertEquals(-1.0, rootPtsFromSingular[0].x, 1e-2)
        assertEquals(0.0, rootPtsFromSingular[0].y, 1e-2)
        assertEquals(1.0, rootPtsFromSingular[1].x, 1e-2)
        assertEquals(0.0, rootPtsFromSingular[1].y, 1e-2)

        run("Roots(f', -5, 5)")
        val rootPtsFromPlural = objs.filter { it.definition is GeoDefinition.RootPoint && it.commandText.contains("Roots(f'") }
            .map { (it.evaluated as EvaluatedValue.PointVal).pos }
            .sortedBy { it.x }
        assertEquals(2, rootPtsFromPlural.size)
        assertEquals(-1.0, rootPtsFromPlural[0].x, 1e-2)
        assertEquals(1.0, rootPtsFromPlural[1].x, 1e-2)

        // 3. Intersect(f', xAxis) and Intersect(f', f)
        run("Intersect(f', xAxis)")
        val xInterPts = objs.filter { it.definition is GeoDefinition.IntersectPoint && it.commandText.contains("xAxis") }
            .map { (it.evaluated as EvaluatedValue.PointVal).pos }
            .sortedBy { it.x }
        assertEquals(2, xInterPts.size)
        assertEquals(-1.0, xInterPts[0].x, 1e-2)
        assertEquals(1.0, xInterPts[1].x, 1e-2)

        run("Intersect(f', f)")
        val ffInterPts = objs.filter { it.definition is GeoDefinition.IntersectPoint && it.commandText.contains("f', f") }
            .map { (it.evaluated as EvaluatedValue.PointVal).pos }
            .sortedBy { it.x }
        assertTrue("Expected intersections between f' and f, got $ffInterPts", ffInterPts.size >= 3)
        // Verify every reported intersection satisfies f'(x) == f(x)
        for (p in ffInterPts) {
            val y1 = ExpressionParser.evaluate("f'(${p.x})", emptyMap(), lookup)
            val y2 = ExpressionParser.evaluate("f(${p.x})", emptyMap(), lookup)
            assertEquals("Expected f'(${p.x}) == f(${p.x})", y1, y2, 1e-2)
        }

        // 4. Direct intersection tap detects f' ∩ xAxis
        val directXRoot = HitTestEngine.findDirectIntersection(
            rawWorld = Vec2(1.05, 0.05),
            objects = objs,
            prefs = prefs,
            scaleX = 60.0,
            scaleY = 60.0,
            xMin = -10.0,
            xMax = 10.0,
            allObjects = objs
        )
        assertNotNull("Direct intersection near (1, 0) should find f' ∩ xAxis", directXRoot)
        assertEquals(1.0, directXRoot!!.worldPos.x, 1e-2)
        assertEquals(0.0, directXRoot.worldPos.y, 1e-2)

        // 5. Right-click / hit-testing hits f' even when parent f is hidden and on steep slopes
        val objsWithHiddenF = objs.map { o ->
            if (o.name == "f") o.copy(isVisibleEvaluated = false) else o
        }
        val visibleOnly = objsWithHiddenF.filter { it.isVisibleEvaluated }
        // At x = 0, f'(0) = -3
        val hitsAtZero = HitTestEngine.findAllHitObjects(
            worldPos = Vec2(0.0, -3.05),
            objects = visibleOnly,
            scaleX = 60.0,
            scaleY = 60.0,
            allObjects = objsWithHiddenF
        )
        assertTrue("Expected right-click hit list to contain f', got ${hitsAtZero.map { it.name }}", hitsAtZero.any { it.name == "f'" })

        val hitSteep = HitTestEngine.findHitObject(
            worldPos = Vec2(3.05, 24.0),
            objects = visibleOnly,
            scaleX = 60.0,
            scaleY = 60.0,
            prefs = prefs,
            allObjects = objsWithHiddenF
        )
        assertEquals("Expected steep-slope hit on f' near (3, 24)", "f'", hitSteep?.name)

        // 6. Named derivative wrapper g(x) = f'(x) works with Roots(g) and hit-testing
        run("g(x) = f'(x)")
        run("Roots(g, -5, 5)")
        val gRoots = objs.filter { it.definition is GeoDefinition.RootPoint && it.commandText.contains("Roots(g") }
            .map { (it.evaluated as EvaluatedValue.PointVal).pos }
            .sortedBy { it.x }
        assertEquals(2, gRoots.size)
        assertEquals(-1.0, gRoots[0].x, 1e-2)
        assertEquals(1.0, gRoots[1].x, 1e-2)

        val gHits = HitTestEngine.findAllHitObjects(
            worldPos = Vec2(0.0, -3.02),
            objects = objs.filter { it.isVisibleEvaluated },
            scaleX = 60.0,
            scaleY = 60.0,
            allObjects = objs
        )
        assertTrue("Expected right-click hit list to contain g, got ${gHits.map { it.name }}", gHits.any { it.name == "g" })
    }
}
