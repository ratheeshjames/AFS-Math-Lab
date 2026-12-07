package com.example.geogebra.model

import androidx.compose.ui.graphics.Color
import com.example.ui.theme.*

enum class RoundingMode(val label: String, val places: Int, val isSigFigs: Boolean) {
    DEC_0("0 Decimal Places", 0, false),
    DEC_1("1 Decimal Place", 1, false),
    DEC_2("2 Decimal Places", 2, false),
    DEC_3("3 Decimal Places", 3, false),
    DEC_4("4 Decimal Places", 4, false),
    DEC_5("5 Decimal Places", 5, false),
    DEC_10("10 Decimal Places", 10, false),
    DEC_15("15 Decimal Places", 15, false),
    SIG_3("3 Significant Figures", 3, true),
    SIG_5("5 Significant Figures", 5, true),
    SIG_10("10 Significant Figures", 10, true),
    SIG_15("15 Significant Figures", 15, true)
}

enum class LabelingMode(val label: String) {
    AUTOMATIC("Automatic"),
    ALL_NEW("All New Objects"),
    NO_NEW("No New Objects"),
    NEW_POINTS_ONLY("New Points Only")
}

enum class LabelMode(val label: String) {
    NAME("Name"),
    NAME_AND_VALUE("Name & Value"),
    VALUE("Value"),
    CAPTION("Caption"),
    CAPTION_AND_VALUE("Caption & Value")
}

enum class PointStyle(val label: String, val symbol: String) {
    FULL_DOT("Filled Circle", "●"),
    EMPTY_DOT("Open Circle", "○"),
    CROSS("Cross", "✕"),
    PLUS("Plus", "+"),
    DIAMOND("Diamond", "◆"),
    TRIANGLE_UP("Triangle Up", "▲"),
    TRIANGLE_DOWN("Triangle Down", "▼")
}

enum class LineStyle(val label: String) {
    SOLID("Solid"),
    LONG_DASH("Long Dash"),
    SHORT_DASH("Short Dash"),
    DOTTED("Dotted"),
    DASH_DOT("Dash-Dot")
}

enum class FillStyle(val label: String) {
    STANDARD("Standard"),
    HATCH("Hatch"),
    CROSSHATCH("Crosshatch"),
    CHESSBOARD("Chessboard"),
    DOTTED("Dotted")
}

enum class CoordFormat(val label: String) {
    CARTESIAN("Cartesian (x, y)"),
    POLAR("Polar (r; θ)"),
    COMPLEX("Complex a + bi")
}

enum class EquationFormat(val label: String) {
    SLOPE_INTERCEPT("y = mx + b"),
    STANDARD("ax + by = c"),
    PARAMETRIC("Parametric")
}

enum class GridType(val label: String) {
    CARTESIAN("Cartesian"),
    MAJOR_ONLY("Major Gridlines"),
    POLAR("Polar"),
    ISOMETRIC("Isometric")
}

enum class TickStyle(val label: String) {
    MAJOR_AND_MINOR("Major and Minor"),
    MAJOR("Major"),
    NONE("None")
}

enum class PointCapturingMode(val label: String) {
    AUTOMATIC("Automatic"),
    SNAP_TO_GRID("Snap to Grid"),
    FIXED_TO_GRID("Fixed to Grid"),
    OFF("Off")
}

enum class TooltipMode(val label: String) {
    AUTOMATIC("Automatic"),
    ON("On"),
    OFF("Off")
}

enum class AngleUnit(val label: String) {
    DEGREES("Degree (°)"),
    RADIANS("Radians (rad)")
}

enum class AngleRange(val label: String) {
    ZERO_TO_360("0° – 360°"),
    ZERO_TO_180("0° – 180°"),
    ONE_EIGHTY_TO_360("180° – 360°")
}

enum class RightAngleStyle(val label: String, val symbol: String) {
    SQUARE("Square", "□"),
    DOT("Dot", "•"),
    L_BRACKET("L-Bracket", "∟"),
    OFF("Off", "—")
}

enum class CoordinateDisplayStyle(val label: String) {
    EQUALS("A = (x, y)"),
    PARENTHESES("A(x, y)")
}

enum class CheckboxSize(val label: String) {
    REGULAR("Regular"),
    LARGE("Large")
}

enum class InverseTrigRange(val label: String) {
    ZERO_TO_360("0° to 360°"),
    MINUS_180_TO_180("-180° to 180°")
}

enum class BarPosition(val label: String) {
    TOP("Top"),
    BOTTOM("Bottom")
}

enum class Perspective(val label: String) {
    ALGEBRA_AND_GRAPHICS("Algebra & Graphics"),
    GEOMETRY("Geometry"),
    GRAPHING("Graphing"),
    SPREADSHEET_AND_GRAPHICS("Spreadsheet & Graphics"),
    PROBABILITY("Probability")
}

enum class ObjectCategory(val label: String) {
    FREE_POINT("Point"),
    POINT_ON_OBJECT("Point on Object"),
    DEPENDENT_POINT("Dependent Point"),
    LINE("Line"),
    SEGMENT("Segment"),
    RAY("Ray"),
    VECTOR("Vector"),
    POLYGON("Polygon"),
    CONIC_CIRCLE("Conic / Circle"),
    ANGLE("Angle"),
    FUNCTION("Function"),
    SLIDER("Slider"),
    TEXT("Text"),
    LOCUS("Locus")
}

data class AxisSettings(
    val showAxis: Boolean = true,
    val showNumbers: Boolean = true,
    val positiveOnly: Boolean = false,
    val manualDistance: Boolean = false,
    val distanceStep: Double = 1.0,
    val distancePreset: String = "Auto", // Auto, 1, pi, pi/2
    val tickStyle: TickStyle = TickStyle.MAJOR_AND_MINOR,
    val label: String = "",
    val unit: String = "", // "", "°", "π", "cm", "m"
    val stickToEdge: Boolean = false,
    val crossAt: Double = 0.0
)

data class GridSettings(
    val showGrid: Boolean = false,
    val gridType: GridType = GridType.CARTESIAN,
    val manualDistance: Boolean = false,
    val distanceX: Double = 1.0,
    val distanceY: Double = 1.0,
    val polarAngleStepDeg: Double = 30.0,
    val lineStyle: LineStyle = LineStyle.SOLID,
    val gridColorArgb: Long = 0xFFCCCCCC,
    val boldGrid: Boolean = false
)

data class GraphicsSettings(
    val xMin: Double = -6.0,
    val xMax: Double = 6.0,
    val yMin: Double = -8.0,
    val yMax: Double = 8.0,
    val lockAxisRatio: Boolean = true,
    val xAxisToYAxisRatio: Double = 1.0,
    val showAxes: Boolean = true,
    val boldAxes: Boolean = false,
    val axesColorArgb: Long = 0xFF222222,
    val axesLineStyle: LineStyle = LineStyle.SOLID,
    val backgroundColorArgb: Long = 0xFFFFFFFF,
    val tooltips: TooltipMode = TooltipMode.AUTOMATIC,
    val showCursorCoordinates: Boolean = false,
    val pointCapturing: PointCapturingMode = PointCapturingMode.AUTOMATIC,
    val xAxis: AxisSettings = AxisSettings(label = "x"),
    val yAxis: AxisSettings = AxisSettings(label = "y"),
    val grid: GridSettings = GridSettings()
)

enum class WorkspaceViewMode(val label: String) {
    UNSELECTED("Choose Mode"),
    COMPUTER_VIEW("Computer View"),
    MOBILE_VIEW("Mobile View")
}

data class LayoutSettings(
    val showAlgebraView: Boolean = true,
    val showGraphicsView: Boolean = true,
    val showInputBar: Boolean = true,
    val inputBarPosition: BarPosition = BarPosition.BOTTOM,
    val toolbarPosition: BarPosition = BarPosition.TOP,
    val showStyleBar: Boolean = false,
    val showNavigationBar: Boolean = false,
    val showConstructionProtocol: Boolean = false,
    val showSpreadsheetView: Boolean = false,
    val showProbabilityCalculator: Boolean = false,
    val computerStyleKeyboard: Boolean = true,
    val computerKeyboardSound: Boolean = true,
    val landscapeDesktopSplit: Boolean = true,
    val landscapeSplitFraction: Float = 0.60f
)

data class AdvancedSettings(
    val angleUnit: AngleUnit = AngleUnit.DEGREES,
    val rightAngleStyle: RightAngleStyle = RightAngleStyle.SQUARE,
    val coordinateDisplayStyle: CoordinateDisplayStyle = CoordinateDisplayStyle.EQUALS,
    val continuity: Boolean = true,
    val usePathAndRegionParameters: Boolean = true,
    val checkboxSize: CheckboxSize = CheckboxSize.REGULAR,
    val inverseTrigRange: InverseTrigRange = InverseTrigRange.MINUS_180_TO_180,
    val ignoreDocumentLayout: Boolean = false
)

data class DefaultObjectStyle(
    val colorArgb: Long,
    val lineThickness: Int = 3,
    val pointSize: Int = 5,
    val pointStyle: PointStyle = PointStyle.FULL_DOT,
    val lineStyle: LineStyle = LineStyle.SOLID,
    val fillOpacity: Float = 0.15f,
    val labelMode: LabelMode = LabelMode.NAME
)

fun defaultStylesMap(): Map<ObjectCategory, DefaultObjectStyle> = mapOf(
    ObjectCategory.FREE_POINT to DefaultObjectStyle(0xFF1565C0, pointSize = 5, pointStyle = PointStyle.FULL_DOT, labelMode = LabelMode.NAME),
    ObjectCategory.POINT_ON_OBJECT to DefaultObjectStyle(0xFF00897B, pointSize = 5, pointStyle = PointStyle.FULL_DOT, labelMode = LabelMode.NAME),
    ObjectCategory.DEPENDENT_POINT to DefaultObjectStyle(0xFF424242, pointSize = 4, pointStyle = PointStyle.FULL_DOT, labelMode = LabelMode.NAME),
    ObjectCategory.LINE to DefaultObjectStyle(0xFF000000, lineThickness = 3, labelMode = LabelMode.NAME),
    ObjectCategory.SEGMENT to DefaultObjectStyle(0xFF000000, lineThickness = 3, labelMode = LabelMode.NAME),
    ObjectCategory.RAY to DefaultObjectStyle(0xFF000000, lineThickness = 3, labelMode = LabelMode.NAME),
    ObjectCategory.VECTOR to DefaultObjectStyle(0xFF000000, lineThickness = 3, labelMode = LabelMode.NAME),
    ObjectCategory.POLYGON to DefaultObjectStyle(0xFF993300, lineThickness = 3, fillOpacity = 0.15f, labelMode = LabelMode.NAME),
    ObjectCategory.CONIC_CIRCLE to DefaultObjectStyle(0xFF000000, lineThickness = 3, fillOpacity = 0.0f, labelMode = LabelMode.NAME),
    ObjectCategory.ANGLE to DefaultObjectStyle(0xFF006400, lineThickness = 2, fillOpacity = 0.15f, labelMode = LabelMode.NAME_AND_VALUE),
    ObjectCategory.FUNCTION to DefaultObjectStyle(0xFF222222, lineThickness = 3, labelMode = LabelMode.NAME),
    ObjectCategory.SLIDER to DefaultObjectStyle(0xFF000000, lineThickness = 3, labelMode = LabelMode.NAME_AND_VALUE),
    ObjectCategory.TEXT to DefaultObjectStyle(0xFF000000, lineThickness = 2, labelMode = LabelMode.CAPTION),
    ObjectCategory.LOCUS to DefaultObjectStyle(0xFF6A1B9A, lineThickness = 3, labelMode = LabelMode.NAME)
)

data class AppPreferences(
    val roundingMode: RoundingMode = RoundingMode.DEC_2,
    val labelingMode: LabelingMode = LabelingMode.AUTOMATIC,
    val fontSizePt: Int = 16,
    val language: String = "English",
    val graphics: GraphicsSettings = GraphicsSettings(),
    val layout: LayoutSettings = LayoutSettings(),
    val advanced: AdvancedSettings = AdvancedSettings(),
    val defaultStyles: Map<ObjectCategory, DefaultObjectStyle> = defaultStylesMap()
)

fun Long.toComposeColor(): Color = Color(this.toULong() shl 32)
fun Color.toArgbLong(): Long = (this.value shr 32).toLong() and 0xFFFFFFFFL
