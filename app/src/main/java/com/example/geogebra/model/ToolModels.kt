package com.example.geogebra.model

enum class ToolGroup(val title: String) {
    MOVE("Move"),
    POINT("Points"),
    LINE("Lines"),
    SPECIAL_LINE("Special Lines"),
    POLYGON("Polygons"),
    CIRCLE_ARC("Circles & Arcs"),
    CONIC("Conics"),
    MEASURE("Measure"),
    TRANSFORM("Transform"),
    CONTROLS("Controls"),
    VIEW("View & Tools")
}

enum class GeoTool(
    val group: ToolGroup,
    val label: String,
    val helpText: String
) {
    // 1. Move Group
    MOVE(ToolGroup.MOVE, "Move", "Drag or select objects, or drag background to pan"),
    MOVE_AROUND_POINT(ToolGroup.MOVE, "Move around Point", "Select center point, then drag object to rotate around it"),
    FREEHAND_SHAPE(ToolGroup.MOVE, "Freehand Shape", "Sketch a point, line, circle, or polygon freehand"),
    PEN(ToolGroup.MOVE, "Pen", "Draw freehand ink annotations on the Graphics View"),

    // 2. Point Group
    POINT(ToolGroup.POINT, "Point", "Tap canvas for a free point, or tap an object to constrain"),
    POINT_ON_OBJECT(ToolGroup.POINT, "Point on Object", "Tap inside or on the perimeter of an object"),
    ATTACH_DETACH(ToolGroup.POINT, "Attach / Detach Point", "Tap a point and an object to attach, or tap a constrained point to detach"),
    INTERSECT(ToolGroup.POINT, "Intersect", "Select two objects or tap directly on their intersection"),
    MIDPOINT_CENTER(ToolGroup.POINT, "Midpoint or Center", "Select two points, a segment, circle, or conic"),
    COMPLEX_NUMBER(ToolGroup.POINT, "Complex Number", "Tap canvas to create a complex number point z = a + bi"),
    EXTREMUM(ToolGroup.POINT, "Extremum", "Select a function to find its local extrema"),
    ROOTS(ToolGroup.POINT, "Roots", "Select a function to find its x-axis roots"),

    // 3. Line Group
    LINE(ToolGroup.LINE, "Line", "Select two points or positions"),
    SEGMENT(ToolGroup.LINE, "Segment", "Select two points or positions"),
    SEGMENT_FIXED_LENGTH(ToolGroup.LINE, "Segment with Given Length", "Select starting point, then enter length"),
    RAY(ToolGroup.LINE, "Ray", "Select starting point, then point on ray"),
    POLYLINE(ToolGroup.LINE, "Polyline", "Select vertices, then tap the last vertex again to finish"),
    VECTOR(ToolGroup.LINE, "Vector", "Select starting point, then end point"),
    VECTOR_FROM_POINT(ToolGroup.LINE, "Vector from Point", "Select starting point, then an existing vector"),

    // 4. Special Lines Group
    PERPENDICULAR_LINE(ToolGroup.SPECIAL_LINE, "Perpendicular Line", "Select point and perpendicular line/segment/ray/vector"),
    PARALLEL_LINE(ToolGroup.SPECIAL_LINE, "Parallel Line", "Select point and parallel line/segment/ray/vector"),
    PERPENDICULAR_BISECTOR(ToolGroup.SPECIAL_LINE, "Perpendicular Bisector", "Select two points or one segment"),
    ANGLE_BISECTOR(ToolGroup.SPECIAL_LINE, "Angle Bisector", "Select three points or two lines"),
    TANGENTS(ToolGroup.SPECIAL_LINE, "Tangents", "Select a point and a circle/conic/function, or two circles"),
    POLAR_DIAMETER(ToolGroup.SPECIAL_LINE, "Polar or Diameter Line", "Select point or line, then a circle or conic"),
    BEST_FIT_LINE(ToolGroup.SPECIAL_LINE, "Best Fit Line", "Select several points or drag a selection rectangle around points"),
    LOCUS(ToolGroup.SPECIAL_LINE, "Locus", "Select dependent locus point Q, then driver point P on a path"),

    // 5. Polygon Group
    POLYGON(ToolGroup.POLYGON, "Polygon", "Select all vertices, then tap the first vertex again"),
    REGULAR_POLYGON(ToolGroup.POLYGON, "Regular Polygon", "Select two points, then enter number of vertices"),
    RIGID_POLYGON(ToolGroup.POLYGON, "Rigid Polygon", "Select vertices, then tap the first vertex again"),
    VECTOR_POLYGON(ToolGroup.POLYGON, "Vector Polygon", "Select vertices, then tap the first vertex again"),

    // 6. Circle & Arc Group
    CIRCLE_CENTER_POINT(ToolGroup.CIRCLE_ARC, "Circle with Center through Point", "Select center point, then point on circle"),
    CIRCLE_CENTER_RADIUS(ToolGroup.CIRCLE_ARC, "Circle: Center & Radius", "Select center point, then enter radius"),
    COMPASS(ToolGroup.CIRCLE_ARC, "Compass", "Select segment or two points for radius, then center point"),
    CIRCLE_THREE_POINTS(ToolGroup.CIRCLE_ARC, "Circle through 3 Points", "Select three points on circle"),
    SEMICIRCLE(ToolGroup.CIRCLE_ARC, "Semicircle", "Select two points"),
    CIRCULAR_ARC(ToolGroup.CIRCLE_ARC, "Circular Arc", "Select center and two points"),
    CIRCUMCIRCULAR_ARC(ToolGroup.CIRCLE_ARC, "Circumcircular Arc", "Select three points on arc"),
    CIRCULAR_SECTOR(ToolGroup.CIRCLE_ARC, "Circular Sector", "Select center and two points"),
    CIRCUMCIRCULAR_SECTOR(ToolGroup.CIRCLE_ARC, "Circumcircular Sector", "Select three points on sector"),

    // 7. Conic Group
    ELLIPSE(ToolGroup.CONIC, "Ellipse", "Select two foci, then a point on the ellipse"),
    HYPERBOLA(ToolGroup.CONIC, "Hyperbola", "Select two foci, then a point on the hyperbola"),
    PARABOLA(ToolGroup.CONIC, "Parabola", "Select focus point and directrix line"),
    CONIC_FIVE_POINTS(ToolGroup.CONIC, "Conic through 5 Points", "Select five points on conic"),

    // 8. Measure & Analyze Group
    ANGLE(ToolGroup.MEASURE, "Angle", "Select three points, two lines, or inside a polygon"),
    ANGLE_GIVEN_SIZE(ToolGroup.MEASURE, "Angle with Given Size", "Select leg point and vertex, then enter size"),
    DISTANCE_LENGTH(ToolGroup.MEASURE, "Distance or Length", "Select two points, a segment, polygon, or circle"),
    AREA(ToolGroup.MEASURE, "Area", "Select polygon, circle, or conic"),
    SLOPE(ToolGroup.MEASURE, "Slope", "Select a line, segment, or ray"),
    CREATE_LIST(ToolGroup.MEASURE, "List", "Drag selection box or tap objects, then confirm list"),
    RELATION(ToolGroup.MEASURE, "Relation", "Select two objects to inspect geometric relations"),
    FUNCTION_INSPECTOR(ToolGroup.MEASURE, "Function Inspector", "Select a function to inspect roots, extrema, integral, and table"),

    // 9. Transform Group
    REFLECT_ABOUT_LINE(ToolGroup.TRANSFORM, "Reflect about Line", "Select object to reflect, then line of reflection"),
    REFLECT_ABOUT_POINT(ToolGroup.TRANSFORM, "Reflect about Point", "Select object to reflect, then center point"),
    REFLECT_ABOUT_CIRCLE(ToolGroup.TRANSFORM, "Reflect about Circle", "Select object to invert, then circle"),
    ROTATE_AROUND_POINT(ToolGroup.TRANSFORM, "Rotate around Point", "Select object, center point, then enter angle"),
    TRANSLATE_BY_VECTOR(ToolGroup.TRANSFORM, "Translate by Vector", "Select object to translate, then vector"),
    DILATE_FROM_POINT(ToolGroup.TRANSFORM, "Dilate from Point", "Select object, center point, then enter factor"),

    // 10. Interactive Controls & Annotation Group
    SLIDER(ToolGroup.CONTROLS, "Slider", "Tap Graphics View to specify slider position"),
    TEXT(ToolGroup.CONTROLS, "Text", "Tap Graphics View to specify text position"),
    IMAGE(ToolGroup.CONTROLS, "Image", "Tap Graphics View to place an image anchored to points"),
    BUTTON(ToolGroup.CONTROLS, "Button", "Tap Graphics View to insert a clickable script button"),
    CHECK_BOX(ToolGroup.CONTROLS, "Check Box", "Tap Graphics View to insert a show/hide check box"),
    INPUT_BOX(ToolGroup.CONTROLS, "Input Box", "Tap Graphics View to insert a linked input box"),

    // 11. View, Style & Custom Tools Group
    MOVE_GRAPHICS_VIEW(ToolGroup.VIEW, "Move Graphics View", "Drag background to pan, or drag an axis to scale it"),
    ZOOM_IN(ToolGroup.VIEW, "Zoom In", "Tap Graphics View to zoom in"),
    ZOOM_OUT(ToolGroup.VIEW, "Zoom Out", "Tap Graphics View to zoom out"),
    SHOW_HIDE_OBJECT(ToolGroup.VIEW, "Show / Hide Object", "Select objects to hide/show, then switch tool"),
    SHOW_HIDE_LABEL(ToolGroup.VIEW, "Show / Hide Label", "Select an object to toggle its label"),
    COPY_VISUAL_STYLE(ToolGroup.VIEW, "Copy Visual Style", "Select source object, then tap target objects"),
    DELETE(ToolGroup.VIEW, "Delete", "Select object to delete"),
    CREATE_NEW_TOOL(ToolGroup.VIEW, "Create New Tool", "Define a reusable custom macro tool from existing objects")
}

data class CustomMacroTool(
    val id: String,
    val name: String,
    val commandName: String,
    val tooltip: String,
    val inputTypes: List<GeoType>,
    val inputIds: List<String>,
    val outputIds: List<String>,
    val stepDefinitions: List<MacroStepSpec>
)

data class MacroStepSpec(
    val originalId: String,
    val definition: GeoDefinition,
    val style: GeoStyle,
    val isOutput: Boolean
)

fun toolsInGroup(group: ToolGroup): List<GeoTool> =
    GeoTool.entries.filter { it.group == group && it != GeoTool.CREATE_NEW_TOOL }

/** Authentic GeoGebra Classic 5 horizontal separator lines inside each toolbar dropdown menu. */
fun hasToolbarDividerAfter(tool: GeoTool): Boolean = tool in setOf(
    GeoTool.ATTACH_DETACH,
    GeoTool.MIDPOINT_CENTER,
    GeoTool.SEGMENT_FIXED_LENGTH,
    GeoTool.POLYLINE,
    GeoTool.ANGLE_BISECTOR,
    GeoTool.POLAR_DIAMETER,
    GeoTool.BEST_FIT_LINE,
    GeoTool.RIGID_POLYGON,
    GeoTool.CIRCLE_THREE_POINTS,
    GeoTool.CIRCUMCIRCULAR_ARC,
    GeoTool.PARABOLA,
    GeoTool.ANGLE_GIVEN_SIZE,
    GeoTool.SLOPE,
    GeoTool.ZOOM_OUT,
    GeoTool.COPY_VISUAL_STYLE
)
