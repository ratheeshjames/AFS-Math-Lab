package com.example.geogebra.model

enum class GeoType(val groupLabel: String) {
    POINT("Points"),
    LINE("Lines"),
    SEGMENT("Segments"),
    RAY("Rays"),
    POLYLINE("Polylines"),
    VECTOR("Vectors"),
    POLYGON("Polygons"),
    CIRCLE("Circles"),
    ARC("Arcs"),
    SECTOR("Sectors"),
    CONIC("Conics"),
    FUNCTION("Functions"),
    ANGLE("Angles"),
    SLIDER("Sliders"),
    NUMBER("Numbers"),
    BOOLEAN("Booleans"),
    TEXT("Texts"),
    IMAGE("Images"),
    BUTTON("Buttons"),
    INPUT_BOX("Input Boxes"),
    LIST("Lists"),
    LOCUS("Locus"),
    PEN_STROKE("Pen Strokes"),
    SLOPE("Slopes"),
    PARAMETRIC_CURVE("Curves"),
    INEQUALITY("Inequalities"),
    INTEGRAL("Integrals")
}

enum class SliderRepeatMode(val label: String) {
    OSCILLATING("Oscillating"),
    INCREASING("Increasing"),
    DECREASING("Decreasing"),
    INCREASING_ONCE("Increasing (Once)")
}

data class Vec2(val x: Double, val y: Double) {
    operator fun plus(o: Vec2) = Vec2(x + o.x, y + o.y)
    operator fun minus(o: Vec2) = Vec2(x - o.x, y - o.y)
    operator fun times(s: Double) = Vec2(x * s, y * s)
    operator fun div(s: Double) = Vec2(x / s, y / s)
    fun dot(o: Vec2) = x * o.x + y * o.y
    fun cross(o: Vec2) = x * o.y - y * o.x
    fun lengthSq() = x * x + y * y
    fun length() = kotlin.math.hypot(x, y)
    fun normalized(): Vec2 {
        val len = length()
        return if (len > 1e-12) Vec2(x / len, y / len) else Vec2(1.0, 0.0)
    }
    fun perp() = Vec2(-y, x)
    fun isFinite() = x.isFinite() && y.isFinite()
}

data class GeoStyle(
    val colorArgb: Long = 0xFF1565C0,
    val pointSize: Int = 5,
    val pointStyle: PointStyle = PointStyle.FULL_DOT,
    val lineThickness: Int = 3,
    val lineOpacity: Float = 1f,
    val lineStyle: LineStyle = LineStyle.SOLID,
    val fillOpacity: Float = 0.15f,
    val fillStyle: FillStyle = FillStyle.STANDARD,
    val hatchAngleDeg: Int = 45,
    val hatchSpacingPx: Int = 10,
    val angleSizePx: Int = 32,
    val emphasizeRightAngle: Boolean = true,
    val angleRange: AngleRange = AngleRange.ZERO_TO_360,
    val showObject: Boolean = true,
    val showLabel: Boolean = true,
    val labelMode: LabelMode = LabelMode.NAME,
    val showTrace: Boolean = false,
    val fixed: Boolean = false,
    val auxiliary: Boolean = false,
    val coordFormat: CoordFormat = CoordFormat.CARTESIAN,
    val equationFormat: EquationFormat = EquationFormat.SLOPE_INTERCEPT,
    val layer: Int = 0,
    val selectionAllowed: Boolean = true,
    val conditionToShow: String = "",
    val dynamicRedExpr: String = "",
    val dynamicGreenExpr: String = "",
    val dynamicBlueExpr: String = "",
    val onClickScript: String = "",
    val onUpdateScript: String = "",
    val labelOffsetX: Float = 0f,
    val labelOffsetY: Float = 0f
)

enum class InequalityOp(val symbol: String, val isStrict: Boolean) {
    LT("<", true),
    LE("≤", false),
    GT(">", true),
    GE("≥", false)
}

sealed class GeoDefinition {
    abstract fun parentIds(): List<String>

    // Points
    data class FreePoint(val x: Double, val y: Double, val isComplex: Boolean = false) : GeoDefinition() {
        override fun parentIds() = emptyList<String>()
    }
    data class ExpressionPoint(val xExpr: String, val yExpr: String, val isComplex: Boolean = false) : GeoDefinition() {
        override fun parentIds() = emptyList<String>()
    }
    data class PointOnObject(
        val hostId: String,
        val param: Double,
        val interiorOffset: Vec2? = null,
        val animating: Boolean = false,
        val animSpeed: Double = 1.0,
        val animDirection: Int = 1,
        val repeatMode: SliderRepeatMode = SliderRepeatMode.OSCILLATING
    ) : GeoDefinition() {
        override fun parentIds() = listOf(hostId)
    }
    data class IntersectPoint(val obj1Id: String, val obj2Id: String, val index: Int = 0, val nearHint: Vec2? = null) : GeoDefinition() {
        override fun parentIds() = listOf(obj1Id, obj2Id)
    }
    data class MidpointTwoPoints(val p1Id: String, val p2Id: String) : GeoDefinition() {
        override fun parentIds() = listOf(p1Id, p2Id)
    }
    data class CenterOfObject(val objId: String) : GeoDefinition() {
        override fun parentIds() = listOf(objId)
    }
    data class ExtremumPoint(val funcId: String, val index: Int) : GeoDefinition() {
        override fun parentIds() = listOf(funcId)
    }
    data class RootPoint(val funcId: String, val index: Int) : GeoDefinition() {
        override fun parentIds() = listOf(funcId)
    }

    // Lines, Segments, Rays, Vectors, Polylines
    data class LineTwoPoints(val p1Id: String, val p2Id: String) : GeoDefinition() {
        override fun parentIds() = listOf(p1Id, p2Id)
    }
    data class LineEquation(val a: Double, val b: Double, val c: Double) : GeoDefinition() {
        override fun parentIds() = emptyList<String>()
    }
    data class SegmentTwoPoints(val p1Id: String, val p2Id: String) : GeoDefinition() {
        override fun parentIds() = listOf(p1Id, p2Id)
    }
    data class FixedLengthEndpoint(val startPointId: String, val lengthExpr: String, val angleRad: Double = 0.0) : GeoDefinition() {
        override fun parentIds() = listOf(startPointId)
    }
    data class RayTwoPoints(val startId: String, val throughId: String) : GeoDefinition() {
        override fun parentIds() = listOf(startId, throughId)
    }
    data class PolylineDef(val vertexIds: List<String>) : GeoDefinition() {
        override fun parentIds() = vertexIds
    }
    data class VectorTwoPoints(val startId: String, val endId: String) : GeoDefinition() {
        override fun parentIds() = listOf(startId, endId)
    }
    data class VectorFromPoint(val originId: String, val sourceVectorId: String) : GeoDefinition() {
        override fun parentIds() = listOf(originId, sourceVectorId)
    }

    // Special Lines
    data class PerpendicularLine(val pointId: String, val lineLikeId: String) : GeoDefinition() {
        override fun parentIds() = listOf(pointId, lineLikeId)
    }
    data class ParallelLine(val pointId: String, val lineLikeId: String) : GeoDefinition() {
        override fun parentIds() = listOf(pointId, lineLikeId)
    }
    data class PerpendicularBisectorPoints(val p1Id: String, val p2Id: String) : GeoDefinition() {
        override fun parentIds() = listOf(p1Id, p2Id)
    }
    data class PerpendicularBisectorSegment(val segId: String) : GeoDefinition() {
        override fun parentIds() = listOf(segId)
    }
    data class AngleBisectorPoints(val p1Id: String, val vertexId: String, val p2Id: String) : GeoDefinition() {
        override fun parentIds() = listOf(p1Id, vertexId, p2Id)
    }
    data class AngleBisectorLines(val line1Id: String, val line2Id: String, val index: Int = 0) : GeoDefinition() {
        override fun parentIds() = listOf(line1Id, line2Id)
    }
    data class TangentPointConic(val pointId: String, val conicOrFuncId: String, val index: Int = 0) : GeoDefinition() {
        override fun parentIds() = listOf(pointId, conicOrFuncId)
    }
    data class TangentTwoCircles(val c1Id: String, val c2Id: String, val index: Int = 0) : GeoDefinition() {
        override fun parentIds() = listOf(c1Id, c2Id)
    }
    data class TangentLineConic(val lineLikeId: String, val conicId: String, val index: Int = 0) : GeoDefinition() {
        override fun parentIds() = listOf(lineLikeId, conicId)
    }
    data class PolarLine(val pointId: String, val conicId: String) : GeoDefinition() {
        override fun parentIds() = listOf(pointId, conicId)
    }
    data class DiameterLine(val lineOrVecId: String, val conicId: String) : GeoDefinition() {
        override fun parentIds() = listOf(lineOrVecId, conicId)
    }
    data class BestFitLineDef(val pointIds: List<String>) : GeoDefinition() {
        override fun parentIds() = pointIds
    }
    data class LocusDef(val dependentPointId: String, val driverPointId: String, val samples: Int = 96) : GeoDefinition() {
        override fun parentIds() = listOf(dependentPointId, driverPointId)
    }

    // Polygons
    data class PolygonDef(val vertexIds: List<String>) : GeoDefinition() {
        override fun parentIds() = vertexIds
    }
    data class RegularPolygonVertex(val p1Id: String, val p2Id: String, val sides: Int, val vertexIndex: Int) : GeoDefinition() {
        override fun parentIds() = listOf(p1Id, p2Id)
    }
    data class RigidPolygonVertex(val anchor1Id: String, val anchor2Id: String, val localU: Double, val localV: Double) : GeoDefinition() {
        override fun parentIds() = listOf(anchor1Id, anchor2Id)
    }
    data class VectorPolygonDef(val vertexIds: List<String>) : GeoDefinition() {
        override fun parentIds() = vertexIds
    }
    data class DynamicRegularPolygonDef(val p1Id: String, val p2Id: String, val sidesExpr: String) : GeoDefinition() {
        override fun parentIds() = listOf(p1Id, p2Id)
    }

    // Circles & Arcs
    data class CircleCenterPoint(val centerId: String, val throughId: String) : GeoDefinition() {
        override fun parentIds() = listOf(centerId, throughId)
    }
    data class CircleCenterRadius(val centerId: String, val radiusExpr: String) : GeoDefinition() {
        override fun parentIds() = listOf(centerId)
    }
    data class CompassCircle(val p1Id: String, val p2Id: String?, val segmentId: String?, val centerId: String) : GeoDefinition() {
        override fun parentIds() = listOfNotNull(p1Id, p2Id, segmentId, centerId)
    }
    data class CircleThreePoints(val p1Id: String, val p2Id: String, val p3Id: String) : GeoDefinition() {
        override fun parentIds() = listOf(p1Id, p2Id, p3Id)
    }
    data class SemicircleDef(val p1Id: String, val p2Id: String) : GeoDefinition() {
        override fun parentIds() = listOf(p1Id, p2Id)
    }
    data class CircularArcDef(val centerId: String, val startId: String, val endId: String, val isSector: Boolean = false) : GeoDefinition() {
        override fun parentIds() = listOf(centerId, startId, endId)
    }
    data class CircumcircularArcDef(val p1Id: String, val p2Id: String, val p3Id: String, val isSector: Boolean = false) : GeoDefinition() {
        override fun parentIds() = listOf(p1Id, p2Id, p3Id)
    }

    // Conics & Functions
    data class EllipseDef(val f1Id: String, val f2Id: String, val pointId: String) : GeoDefinition() {
        override fun parentIds() = listOf(f1Id, f2Id, pointId)
    }
    data class HyperbolaDef(val f1Id: String, val f2Id: String, val pointId: String) : GeoDefinition() {
        override fun parentIds() = listOf(f1Id, f2Id, pointId)
    }
    data class ParabolaDef(val focusId: String, val directrixId: String) : GeoDefinition() {
        override fun parentIds() = listOf(focusId, directrixId)
    }
    data class ConicFivePointsDef(val pointIds: List<String>) : GeoDefinition() {
        override fun parentIds() = pointIds
    }
    data class ConicEquationDef(val a: Double, val b: Double, val c: Double, val d: Double, val e: Double, val f: Double) : GeoDefinition() {
        override fun parentIds() = emptyList<String>()
    }
    data class FunctionDef(val expression: String) : GeoDefinition() {
        override fun parentIds() = emptyList<String>()
    }
    data class ParametricCurveDef(
        val xExpr: String,
        val yExpr: String,
        val paramVar: String = "t",
        val tMinExpr: String = "0",
        val tMaxExpr: String = "2*pi"
    ) : GeoDefinition() {
        override fun parentIds() = emptyList<String>()
    }
    data class InequalityDef(
        val rawExpr: String,
        val lhsExpr: String,
        val rhsExpr: String,
        val op: InequalityOp,
        val is1DX: Boolean = false,
        val xLowExpr: String? = null,
        val xHighExpr: String? = null,
        val lowStrict: Boolean = false,
        val highStrict: Boolean = false
    ) : GeoDefinition() {
        override fun parentIds() = emptyList<String>()
    }
    data class IntegralRegionDef(
        val func1Id: String? = null,
        val func1Expr: String,
        val func2Id: String? = null,
        val func2Expr: String? = null,
        val aExpr: String,
        val bExpr: String
    ) : GeoDefinition() {
        override fun parentIds() = listOfNotNull(func1Id, func2Id)
    }

    // Measure & Analyze
    data class AngleThreePoints(val p1Id: String, val vertexId: String, val p2Id: String) : GeoDefinition() {
        override fun parentIds() = listOf(p1Id, vertexId, p2Id)
    }
    data class AngleTwoLines(val line1Id: String, val line2Id: String) : GeoDefinition() {
        override fun parentIds() = listOf(line1Id, line2Id)
    }
    data class AngleGivenSizePoint(val legPointId: String, val vertexId: String, val angleExpr: String, val counterClockwise: Boolean) : GeoDefinition() {
        override fun parentIds() = listOf(legPointId, vertexId)
    }
    data class DistanceMeasure(val obj1Id: String, val obj2Id: String?, val worldPos: Vec2) : GeoDefinition() {
        override fun parentIds() = listOfNotNull(obj1Id, obj2Id)
    }
    data class AreaMeasure(val objId: String, val worldPos: Vec2) : GeoDefinition() {
        override fun parentIds() = listOf(objId)
    }
    data class SlopeDef(val lineLikeId: String) : GeoDefinition() {
        override fun parentIds() = listOf(lineLikeId)
    }
    data class ObjectListDef(val itemIds: List<String>) : GeoDefinition() {
        override fun parentIds() = itemIds
    }

    // Transforms
    data class ReflectAboutLine(val sourceId: String, val mirrorLineId: String) : GeoDefinition() {
        override fun parentIds() = listOf(sourceId, mirrorLineId)
    }
    data class ReflectAboutPoint(val sourceId: String, val centerId: String) : GeoDefinition() {
        override fun parentIds() = listOf(sourceId, centerId)
    }
    data class ReflectAboutCircle(val sourceId: String, val circleId: String) : GeoDefinition() {
        override fun parentIds() = listOf(sourceId, circleId)
    }
    data class RotateAroundPoint(val sourceId: String, val centerId: String, val angleExpr: String, val counterClockwise: Boolean) : GeoDefinition() {
        override fun parentIds() = listOf(sourceId, centerId)
    }
    data class TranslateByVector(val sourceId: String, val vectorId: String) : GeoDefinition() {
        override fun parentIds() = listOf(sourceId, vectorId)
    }
    data class DilateFromPoint(val sourceId: String, val centerId: String, val factorExpr: String) : GeoDefinition() {
        override fun parentIds() = listOf(sourceId, centerId)
    }

    // Interactive Controls & Annotation
    data class SliderDef(
        val value: Double,
        val min: Double = -5.0,
        val max: Double = 5.0,
        val increment: Double = 0.1,
        val isAngle: Boolean = false,
        val isInteger: Boolean = false,
        val horizontal: Boolean = true,
        val widthPx: Float = 180f,
        val speed: Double = 1.0,
        val repeatMode: SliderRepeatMode = SliderRepeatMode.OSCILLATING,
        val animating: Boolean = false,
        val animDirection: Int = 1,
        val screenFracX: Float = 0.08f,
        val screenFracY: Float = 0.15f
    ) : GeoDefinition() {
        override fun parentIds() = emptyList<String>()
    }

    data class NumberDef(val expression: String) : GeoDefinition() {
        override fun parentIds() = emptyList<String>()
    }

    data class TextDef(
        val template: String, // supports $ObjName$ dynamic substitution
        val worldPos: Vec2,
        val isLatex: Boolean = false
    ) : GeoDefinition() {
        override fun parentIds() = emptyList<String>()
    }

    data class ImageDef(
        val uriString: String,
        val corner1Id: String,
        val corner2Id: String,
        val corner4Id: String? = null
    ) : GeoDefinition() {
        override fun parentIds() = listOfNotNull(corner1Id, corner2Id, corner4Id)
    }

    data class ButtonDef(
        val caption: String,
        val script: String,
        val screenFracX: Float = 0.08f,
        val screenFracY: Float = 0.28f
    ) : GeoDefinition() {
        override fun parentIds() = emptyList<String>()
    }

    data class CheckBoxDef(
        val caption: String,
        val checked: Boolean = true,
        val boundObjectIds: List<String> = emptyList(),
        val screenFracX: Float = 0.08f,
        val screenFracY: Float = 0.36f
    ) : GeoDefinition() {
        override fun parentIds() = emptyList<String>()
    }

    data class InputBoxDef(
        val caption: String,
        val linkedObjectId: String,
        val screenFracX: Float = 0.08f,
        val screenFracY: Float = 0.44f
    ) : GeoDefinition() {
        override fun parentIds() = listOf(linkedObjectId)
    }

    data class PenStrokeDef(val points: List<Vec2>) : GeoDefinition() {
        override fun parentIds() = emptyList<String>()
    }
}

sealed class EvaluatedValue {
    data object Undefined : EvaluatedValue()
    data class PointVal(val pos: Vec2, val isComplex: Boolean = false) : EvaluatedValue()
    // Infinite line: a*x + b*y = c (with hypot(a,b) == 1) and anchor point + unit direction
    data class LineVal(val p1: Vec2, val p2: Vec2, val a: Double, val b: Double, val c: Double) : EvaluatedValue()
    data class SegmentVal(val p1: Vec2, val p2: Vec2, val length: Double) : EvaluatedValue()
    data class RayVal(val start: Vec2, val dir: Vec2) : EvaluatedValue()
    data class VectorVal(val start: Vec2, val end: Vec2, val dx: Double, val dy: Double) : EvaluatedValue()
    data class PolylineVal(val points: List<Vec2>, val totalLength: Double) : EvaluatedValue()
    data class PolygonVal(val vertices: List<Vec2>, val area: Double, val perimeter: Double) : EvaluatedValue()
    data class CircleVal(val center: Vec2, val radius: Double) : EvaluatedValue()
    data class ArcVal(
        val center: Vec2,
        val radius: Double,
        val startAngleRad: Double,
        val sweepAngleRad: Double,
        val isSector: Boolean,
        val arcLength: Double,
        val sectorArea: Double
    ) : EvaluatedValue()
    // General conic A*x^2 + B*x*y + C*y^2 + D*x + E*y + F = 0 plus sampled curve branches for crisp 60fps rendering
    data class ConicVal(
        val a: Double, val b: Double, val c: Double, val d: Double, val e: Double, val f: Double,
        val kind: ConicKind,
        val center: Vec2?,
        val branches: List<List<Vec2>>,
        val area: Double? = null
    ) : EvaluatedValue()
    data class FunctionVal(val expression: String) : EvaluatedValue()
    data class AngleVal(
        val vertex: Vec2,
        val startAngleRad: Double,
        val sweepAngleRad: Double, // in [0, 2*PI)
        val isRightAngle: Boolean
    ) : EvaluatedValue()
    data class NumberVal(val value: Double, val isAngle: Boolean = false) : EvaluatedValue()
    data class BooleanVal(val value: Boolean) : EvaluatedValue()
    data class TextVal(val renderedText: String, val worldPos: Vec2, val isLatex: Boolean = false) : EvaluatedValue()
    data class ImageVal(val uriString: String, val c1: Vec2, val c2: Vec2, val c4: Vec2) : EvaluatedValue()
    data class ButtonVal(val caption: String, val script: String, val screenFracX: Float, val screenFracY: Float) : EvaluatedValue()
    data class InputBoxVal(val caption: String, val linkedObjectId: String, val screenFracX: Float, val screenFracY: Float) : EvaluatedValue()
    data class ListVal(val itemIds: List<String>, val summary: String) : EvaluatedValue()
    data class LocusVal(val points: List<Vec2>) : EvaluatedValue()
    data class PenStrokeVal(val points: List<Vec2>) : EvaluatedValue()
    data class SlopeVal(val origin: Vec2, val slope: Double) : EvaluatedValue()
    data class ParametricCurveVal(
        val points: List<Vec2>,
        val tMin: Double,
        val tMax: Double,
        val xExpr: String,
        val yExpr: String,
        val paramVar: String
    ) : EvaluatedValue()
    data class InequalityVal(
        val rawExpr: String,
        val lhsExpr: String,
        val rhsExpr: String,
        val op: InequalityOp,
        val is1DX: Boolean = false,
        val xLow: Double? = null,
        val xHigh: Double? = null,
        val lowStrict: Boolean = false,
        val highStrict: Boolean = false,
        val yBoundaryExpr: String? = null
    ) : EvaluatedValue()
    data class IntegralVal(
        val area: Double,
        val a: Double,
        val b: Double,
        val polygonPoints: List<Vec2>,
        val labelPos: Vec2
    ) : EvaluatedValue()
}

enum class ConicKind { CIRCLE, ELLIPSE, HYPERBOLA, PARABOLA, DEGENERATE }

data class GeoObject(
    val id: String,
    val name: String,
    val caption: String = "",
    val type: GeoType,
    val definition: GeoDefinition,
    val style: GeoStyle = GeoStyle(),
    val constructionStep: Int = 1,
    val commandText: String = "",
    val evaluated: EvaluatedValue = EvaluatedValue.Undefined,
    val tracePoints: List<Vec2> = emptyList(),
    val isVisibleEvaluated: Boolean = true,
    val resolvedColorArgb: Long = style.colorArgb
) {
    fun isFree(): Boolean = when (definition) {
        is GeoDefinition.FreePoint,
        is GeoDefinition.SliderDef,
        is GeoDefinition.CheckBoxDef,
        is GeoDefinition.ButtonDef,
        is GeoDefinition.PenStrokeDef,
        is GeoDefinition.FunctionDef,
        is GeoDefinition.ParametricCurveDef,
        is GeoDefinition.InequalityDef,
        is GeoDefinition.LineEquation,
        is GeoDefinition.ConicEquationDef -> true
        else -> false
    }
}

/**
 * Virtual built-in coordinate axes (GeoGebra Classic 5 `xAxis` and `yAxis`).
 * These are never added to the user's Algebra View object list, yet can be
 * referenced by IntersectPoint, PointOnObject, ReflectAboutLine, ParallelLine,
 * PerpendicularLine, DistanceMeasure, AngleTwoLines, ParabolaDef, and commands.
 */
object BuiltinAxes {
    const val X_AXIS_ID = "__builtin_xAxis__"
    const val Y_AXIS_ID = "__builtin_yAxis__"

    fun isBuiltinAxisId(id: String): Boolean = id == X_AXIS_ID || id == Y_AXIS_ID

    fun axisName(id: String): String? = when (id) {
        X_AXIS_ID -> "xAxis"
        Y_AXIS_ID -> "yAxis"
        else -> null
    }

    /** Equation 0*x + 1*y = 0 (y = 0), unit normal (0, 1), direction (+1, 0). */
    fun xAxisLine(): EvaluatedValue.LineVal =
        EvaluatedValue.LineVal(Vec2(0.0, 0.0), Vec2(1.0, 0.0), 0.0, 1.0, 0.0)

    /** Equation 1*x + 0*y = 0 (x = 0), unit normal (1, 0), direction (0, +1). */
    fun yAxisLine(): EvaluatedValue.LineVal =
        EvaluatedValue.LineVal(Vec2(0.0, 0.0), Vec2(0.0, 1.0), 1.0, 0.0, 0.0)

    fun xAxisObject(): GeoObject = GeoObject(
        id = X_AXIS_ID,
        name = "xAxis",
        type = GeoType.LINE,
        definition = GeoDefinition.LineEquation(0.0, 1.0, 0.0),
        style = GeoStyle(colorArgb = 0xFF333333, fixed = true, auxiliary = true, showLabel = false),
        constructionStep = 0,
        commandText = "xAxis",
        evaluated = xAxisLine(),
        isVisibleEvaluated = true
    )

    fun yAxisObject(): GeoObject = GeoObject(
        id = Y_AXIS_ID,
        name = "yAxis",
        type = GeoType.LINE,
        definition = GeoDefinition.LineEquation(1.0, 0.0, 0.0),
        style = GeoStyle(colorArgb = 0xFF333333, fixed = true, auxiliary = true, showLabel = false),
        constructionStep = 0,
        commandText = "yAxis",
        evaluated = yAxisLine(),
        isVisibleEvaluated = true
    )

    fun resolveObject(id: String): GeoObject? = when (id) {
        X_AXIS_ID -> xAxisObject()
        Y_AXIS_ID -> yAxisObject()
        else -> null
    }

    fun resolveByName(name: String): GeoObject? = when (name.trim().lowercase()) {
        "xaxis" -> xAxisObject()
        "yaxis" -> yAxisObject()
        else -> null
    }

    fun visibleAxes(prefs: AppPreferences): List<GeoObject> {
        if (!prefs.graphics.showAxes) return emptyList()
        val out = ArrayList<GeoObject>(2)
        if (prefs.graphics.xAxis.showAxis) out.add(xAxisObject())
        if (prefs.graphics.yAxis.showAxis) out.add(yAxisObject())
        return out
    }
}

