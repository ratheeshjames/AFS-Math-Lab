package com.example.geogebra.engine

import com.example.geogebra.model.*
import java.util.UUID
import kotlin.math.*

/**
 * Full GeoGebra Classic 5 Input Bar Command, Equation & Script Parser.
 * Supports inline point literals, nested command arguments, universal degree <= 2
 * implicit equations, in-place redefinition, calculus, statistics, sequences, and scripting.
 */
object CommandParser {

    data class CommandResult(
        val newObjects: List<GeoObject> = emptyList(),
        val updatedObjects: List<GeoObject>? = null,
        val deletedIds: Set<String> = emptySet(),
        val message: String? = null,
        val error: String? = null
    )

    data class CommandSpec(
        val name: String,
        val syntax: String,
        val category: String
    )

    val COMMAND_CATALOG: List<CommandSpec> = listOf(
        // Points & Vectors
        CommandSpec("Point", "Point( <Object> ) | Point( <x>, <y> )", "Points & Vectors"),
        CommandSpec("PointIn", "PointIn( <Region> )", "Points & Vectors"),
        CommandSpec("Intersect", "Intersect( <Object>, <Object> ) | Intersect( <Object>, <Object>, <Index> )", "Points & Vectors"),
        CommandSpec("Midpoint", "Midpoint( <Point>, <Point> ) | Midpoint( <Segment> )", "Points & Vectors"),
        CommandSpec("Center", "Center( <Conic/Circle> )", "Points & Vectors"),
        CommandSpec("Centroid", "Centroid( <Polygon> )", "Points & Vectors"),
        CommandSpec("Vector", "Vector( <Start>, <End> ) | Vector( <Point> )", "Points & Vectors"),
        CommandSpec("UnitVector", "UnitVector( <Vector/Line/Segment> )", "Points & Vectors"),
        CommandSpec("PerpendicularVector", "PerpendicularVector( <Vector/Line> )", "Points & Vectors"),
        CommandSpec("UnitPerpendicularVector", "UnitPerpendicularVector( <Vector/Line> )", "Points & Vectors"),
        CommandSpec("Direction", "Direction( <Line> )", "Points & Vectors"),
        CommandSpec("Vertex", "Vertex( <Conic/Polygon> )", "Points & Vectors"),
        CommandSpec("Focus", "Focus( <Conic> )", "Points & Vectors"),

        // Lines & Polygons
        CommandSpec("Line", "Line( <Point>, <Point> ) | Line( <Point>, <Parallel Line/Vector> )", "Lines & Polygons"),
        CommandSpec("Segment", "Segment( <Point>, <Point> ) | Segment( <Point>, <Length> )", "Lines & Polygons"),
        CommandSpec("Ray", "Ray( <Start Point>, <Point> ) | Ray( <Start Point>, <Vector> )", "Lines & Polygons"),
        CommandSpec("Polyline", "Polyline( <Point>, <Point>, ... )", "Lines & Polygons"),
        CommandSpec("PerpendicularLine", "PerpendicularLine( <Point>, <Line/Segment> )", "Lines & Polygons"),
        CommandSpec("Parallel", "Parallel( <Point>, <Line/Segment> )", "Lines & Polygons"),
        CommandSpec("ParallelLine", "ParallelLine( <Point>, <Line/Segment> )", "Lines & Polygons"),
        CommandSpec("PerpendicularBisector", "PerpendicularBisector( <Point>, <Point> ) | PerpendicularBisector( <Segment> )", "Lines & Polygons"),
        CommandSpec("AngleBisector", "AngleBisector( <Point>, <Vertex>, <Point> ) | AngleBisector( <Line>, <Line> )", "Lines & Polygons"),
        CommandSpec("Tangent", "Tangent( <Point>, <Conic/Function> ) | Tangent( <x-Value>, <Function> ) | Tangent( <Circle>, <Circle> )", "Lines & Polygons"),
        CommandSpec("Polar", "Polar( <Point>, <Conic> )", "Lines & Polygons"),
        CommandSpec("Diameter", "Diameter( <Line/Vector>, <Conic> )", "Lines & Polygons"),
        CommandSpec("Locus", "Locus( <Dependent Point>, <Driver Point> )", "Lines & Polygons"),
        CommandSpec("Polygon", "Polygon( <Point>, <Point>, <Point>, ... ) | Polygon( <Point>, <Point>, <Vertices> )", "Lines & Polygons"),
        CommandSpec("RegularPolygon", "RegularPolygon( <Point>, <Point>, <Vertices> )", "Lines & Polygons"),

        // Circles & Conics
        CommandSpec("Circle", "Circle( <Center>, <Radius> ) | Circle( <Center>, <Point> ) | Circle( <Point>, <Point>, <Point> )", "Circles & Conics"),
        CommandSpec("Incircle", "Incircle( <Point>, <Point>, <Point> )", "Circles & Conics"),
        CommandSpec("Semicircle", "Semicircle( <Point>, <Point> )", "Circles & Conics"),
        CommandSpec("CircularArc", "CircularArc( <Center>, <Start Point>, <End Point> )", "Circles & Conics"),
        CommandSpec("Arc", "Arc( <Center>, <Start Point>, <End Point> )", "Circles & Conics"),
        CommandSpec("CircumcircularArc", "CircumcircularArc( <Point>, <Point>, <Point> )", "Circles & Conics"),
        CommandSpec("CircularSector", "CircularSector( <Center>, <Start Point>, <End Point> )", "Circles & Conics"),
        CommandSpec("Sector", "Sector( <Center>, <Start Point>, <End Point> )", "Circles & Conics"),
        CommandSpec("CircumcircularSector", "CircumcircularSector( <Point>, <Point>, <Point> )", "Circles & Conics"),
        CommandSpec("Ellipse", "Ellipse( <Focus>, <Focus>, <Point> ) | Ellipse( <Focus>, <Focus>, <Semimajor Axis> )", "Circles & Conics"),
        CommandSpec("Hyperbola", "Hyperbola( <Focus>, <Focus>, <Point> )", "Circles & Conics"),
        CommandSpec("Parabola", "Parabola( <Focus>, <Directrix Line> )", "Circles & Conics"),
        CommandSpec("Conic", "Conic( <Pt1>, <Pt2>, <Pt3>, <Pt4>, <Pt5> ) | Conic( <a>, <b>, <c>, <d>, <e>, <f> )", "Circles & Conics"),

        // Functions & Calculus
        CommandSpec("Function", "Function( <Expression>, <Start x>, <End x> )", "Functions & Calculus"),
        CommandSpec("Curve", "Curve( <x(t)>, <y(t)>, <Var>, <Start>, <End> )", "Functions & Calculus"),
        CommandSpec("Derivative", "Derivative( <Function> ) | Derivative( <Function>, <Order> )", "Functions & Calculus"),
        CommandSpec("NDerivative", "NDerivative( <Function> )", "Functions & Calculus"),
        CommandSpec("Integral", "Integral( <Function>, <Start x>, <End x> ) | Integral( <Function> )", "Functions & Calculus"),
        CommandSpec("IntegralBetween", "IntegralBetween( <Function>, <Function>, <Start x>, <End x> )", "Functions & Calculus"),
        CommandSpec("NIntegral", "NIntegral( <Function>, <Start x>, <End x> )", "Functions & Calculus"),
        CommandSpec("Extremum", "Extremum( <Function> )", "Functions & Calculus"),
        CommandSpec("Roots", "Roots( <Function> ) | Roots( <Function>, <Start x>, <End x> )", "Functions & Calculus"),
        CommandSpec("Root", "Root( <Function> )", "Functions & Calculus"),
        CommandSpec("Polynomial", "Polynomial( <Point>, <Point>, ... )", "Functions & Calculus"),
        CommandSpec("FitLine", "FitLine( <Point>, <Point>, ... ) | FitLine( <List of Points> )", "Functions & Calculus"),
        CommandSpec("FitPoly", "FitPoly( <List of Points>, <Degree> )", "Functions & Calculus"),
        CommandSpec("Solve", "Solve( <Equation in x> )", "Functions & Calculus"),
        CommandSpec("NSolve", "NSolve( <Equation in x> )", "Functions & Calculus"),
        CommandSpec("If", "If( <Condition>, <Then>, <Else> )", "Functions & Calculus"),

        // Measure & Transformations
        CommandSpec("Angle", "Angle( <Point>, <Vertex>, <Point> ) | Angle( <Line>, <Line> ) | Angle( <Polygon> )", "Measure & Transforms"),
        CommandSpec("Distance", "Distance( <Object>, <Object> )", "Measure & Transforms"),
        CommandSpec("Length", "Length( <Segment/Vector/Arc/List> )", "Measure & Transforms"),
        CommandSpec("Area", "Area( <Polygon/Circle/Conic> ) | Area( <Point>, <Point>, <Point>, ... )", "Measure & Transforms"),
        CommandSpec("Perimeter", "Perimeter( <Polygon/Circle> )", "Measure & Transforms"),
        CommandSpec("Circumference", "Circumference( <Circle> )", "Measure & Transforms"),
        CommandSpec("Radius", "Radius( <Circle> )", "Measure & Transforms"),
        CommandSpec("Slope", "Slope( <Line/Segment> )", "Measure & Transforms"),
        CommandSpec("Relation", "Relation( <Object>, <Object> )", "Measure & Transforms"),
        CommandSpec("Reflect", "Reflect( <Object>, <Line/Point/Circle> )", "Measure & Transforms"),
        CommandSpec("Rotate", "Rotate( <Object>, <Angle> ) | Rotate( <Object>, <Angle>, <Center Point> )", "Measure & Transforms"),
        CommandSpec("Translate", "Translate( <Object>, <Vector> )", "Measure & Transforms"),
        CommandSpec("Dilate", "Dilate( <Object>, <Factor> ) | Dilate( <Object>, <Factor>, <Center Point> )", "Measure & Transforms"),

        // Lists, Stats & Number Theory
        CommandSpec("Sequence", "Sequence( <Expression>, <Var>, <Start>, <End> [, <Step>] )", "Lists & Stats"),
        CommandSpec("Sum", "Sum( <List / Numbers...> )", "Lists & Stats"),
        CommandSpec("Mean", "Mean( <List / Numbers...> )", "Lists & Stats"),
        CommandSpec("Median", "Median( <List / Numbers...> )", "Lists & Stats"),
        CommandSpec("SD", "SD( <List / Numbers...> )", "Lists & Stats"),
        CommandSpec("Variance", "Variance( <List / Numbers...> )", "Lists & Stats"),
        CommandSpec("Product", "Product( <List / Numbers...> )", "Lists & Stats"),
        CommandSpec("Min", "Min( <List / Numbers...> )", "Lists & Stats"),
        CommandSpec("Max", "Max( <List / Numbers...> )", "Lists & Stats"),
        CommandSpec("Element", "Element( <List>, <Position> )", "Lists & Stats"),
        CommandSpec("First", "First( <List> )", "Lists & Stats"),
        CommandSpec("Last", "Last( <List> )", "Lists & Stats"),
        CommandSpec("GCD", "GCD( <Number>, <Number> )", "Lists & Stats"),
        CommandSpec("LCM", "LCM( <Number>, <Number> )", "Lists & Stats"),
        CommandSpec("Mod", "Mod( <Dividend>, <Divisor> )", "Lists & Stats"),
        CommandSpec("nCr", "nCr( <n>, <r> )", "Lists & Stats"),
        CommandSpec("nPr", "nPr( <n>, <r> )", "Lists & Stats"),
        CommandSpec("Factorial", "Factorial( <n> )", "Lists & Stats"),
        CommandSpec("IsPrime", "IsPrime( <Number> )", "Lists & Stats"),
        CommandSpec("RandomBetween", "RandomBetween( <Min>, <Max> )", "Lists & Stats"),

        // Controls & Scripting
        CommandSpec("Slider", "Slider( <Min>, <Max> [, <Increment>] )", "Controls & Scripting"),
        CommandSpec("Text", "Text( \"<Text>\" [, <Point>] )", "Controls & Scripting"),
        CommandSpec("FormulaText", "FormulaText( <Object> [, <Point>] )", "Controls & Scripting"),
        CommandSpec("Checkbox", "Checkbox( \"<Caption>\" [, {Objects}] )", "Controls & Scripting"),
        CommandSpec("Button", "Button( \"<Caption>\" )", "Controls & Scripting"),
        CommandSpec("InputBox", "InputBox( <Linked Object> )", "Controls & Scripting"),
        CommandSpec("SetValue", "SetValue( <Object>, <Value> )", "Controls & Scripting"),
        CommandSpec("SetColor", "SetColor( <Object>, \"<Color>\" ) | SetColor( <Object>, <R>, <G>, <B> )", "Controls & Scripting"),
        CommandSpec("SetCaption", "SetCaption( <Object>, \"<Caption>\" )", "Controls & Scripting"),
        CommandSpec("SetPointSize", "SetPointSize( <Point>, <Size 1..9> )", "Controls & Scripting"),
        CommandSpec("SetLineThickness", "SetLineThickness( <Object>, <Thickness 1..13> )", "Controls & Scripting"),
        CommandSpec("SetFilling", "SetFilling( <Object>, <Opacity 0..1> )", "Controls & Scripting"),
        CommandSpec("ShowLabel", "ShowLabel( <Object>, <Boolean> )", "Controls & Scripting"),
        CommandSpec("SetVisibleInView", "SetVisibleInView( <Object>, <Boolean> )", "Controls & Scripting"),
        CommandSpec("StartAnimation", "StartAnimation( [<Slider>,] <Boolean> )", "Controls & Scripting"),
        CommandSpec("Rename", "Rename( <Object>, \"<NewName>\" )", "Controls & Scripting"),
        CommandSpec("Delete", "Delete( <Object> )", "Controls & Scripting")
    )

    val AUTOCOMPLETE_COMMANDS: List<Pair<String, String>> = COMMAND_CATALOG.map { it.name to it.syntax }

    fun findCommandSyntax(cmdName: String): String? =
        COMMAND_CATALOG.firstOrNull { it.name.equals(cmdName, ignoreCase = true) }?.syntax

    fun executeInput(
        rawInput: String,
        existingObjects: List<GeoObject>,
        prefs: AppPreferences,
        nextStep: Int,
        viewCenter: Vec2,
        xMin: Double,
        xMax: Double,
        customMacros: List<CustomMacroTool> = emptyList()
    ): CommandResult {
        val input = rawInput.trim()
        if (input.isBlank()) return CommandResult()

        val workingObjects = existingObjects.toMutableList()
        val auxCreated = mutableListOf<GeoObject>()

        fun currentByName(): Map<String, GeoObject> = workingObjects.associateBy { it.name }
        fun existingNames(): MutableSet<String> = workingObjects.map { it.name }.toMutableSet()
        fun currentVars(): Map<String, Double> = workingObjects.mapNotNull { o ->
            when (val ev = o.evaluated) {
                is EvaluatedValue.NumberVal -> o.name to ev.value
                is EvaluatedValue.BooleanVal -> o.name to (if (ev.value) 1.0 else 0.0)
                is EvaluatedValue.SegmentVal -> o.name to ev.length
                is EvaluatedValue.PolygonVal -> o.name to ev.area
                is EvaluatedValue.AngleVal -> o.name to ev.sweepAngleRad
                is EvaluatedValue.SlopeVal -> o.name to ev.slope
                is EvaluatedValue.IntegralVal -> o.name to ev.area
                else -> null
            }
        }.toMap()

        fun currentLookup(): (String, String) -> Double? =
            GeoKernel.buildObjectLookup(currentByName(), currentVars())

        fun makeObj(
            type: GeoType,
            def: GeoDefinition,
            explicitName: String? = null,
            cmdText: String = input,
            isComplex: Boolean = false,
            auxiliary: Boolean = false
        ): GeoObject {
            val names = existingNames()
            val name = explicitName?.takeIf { it.isNotBlank() } ?: GeoKernel.nextAutoName(type, names, isComplex)
            val baseStyle = GeoKernel.defaultStyleFor(type, def, prefs)
            return GeoObject(
                id = UUID.randomUUID().toString(),
                name = name,
                type = type,
                definition = def,
                style = if (auxiliary) baseStyle.copy(auxiliary = true, showLabel = false) else baseStyle,
                constructionStep = nextStep,
                commandText = cmdText
            )
        }

        /**
         * If explicitName already exists in existingObjects, redefine it in-place (preserving ID so dependents update!)
         * just like GeoGebra Classic 5.
         */
        fun commitSingleOrRedefine(
            type: GeoType,
            def: GeoDefinition,
            explicitName: String? = null,
            cmdText: String = input,
            isComplex: Boolean = false,
            message: String? = null
        ): CommandResult {
            val existing = explicitName?.let { name -> existingObjects.find { it.name == name } }
            if (existing != null && existing.type == type) {
                val updated = (existingObjects.map { o ->
                    if (o.id == existing.id) o.copy(definition = def, commandText = cmdText) else o
                }) + auxCreated
                return CommandResult(updatedObjects = updated, message = message ?: "Redefined ${existing.name}")
            }
            val created = makeObj(type, def, explicitName, cmdText, isComplex)
            return CommandResult(newObjects = auxCreated + created, message = message)
        }

        // Resolve an argument token into a GeoObject (supports existing name, inline (x, y) literal, or nested Command(...))
        fun resolveArgObject(argText: String): GeoObject? {
            val t = argText.trim()
            if (t.isEmpty()) return null
            currentByName()[t]?.let { return it }

            // Inline point literal: (xExpr, yExpr)
            if (t.startsWith("(") && t.endsWith(")")) {
                val inner = t.substring(1, t.length - 1)
                val parts = splitArgs(inner)
                if (parts.size == 2) {
                    val vars = currentVars()
                    val lookup = currentLookup()
                    val xv = ExpressionParser.evaluate(parts[0], vars, lookup)
                    val yv = ExpressionParser.evaluate(parts[1], vars, lookup)
                    val isConst = parts[0].trim().toDoubleOrNull() != null && parts[1].trim().toDoubleOrNull() != null
                    val def = if (isConst && xv.isFinite() && yv.isFinite()) {
                        GeoDefinition.FreePoint(xv, yv)
                    } else if (xv.isFinite() && yv.isFinite()) {
                        GeoDefinition.ExpressionPoint(parts[0].trim(), parts[1].trim())
                    } else null
                    if (def != null) {
                        val pt = makeObj(GeoType.POINT, def, null, t, auxiliary = true)
                        val evalList = GeoKernel.evaluateAll(workingObjects + pt, prefs, xMin, xMax)
                        val evaluatedPt = evalList.last()
                        workingObjects.add(evaluatedPt)
                        auxCreated.add(evaluatedPt)
                        return evaluatedPt
                    }
                }
            }

            // Nested command call or equation (e.g., Midpoint(A, B), Line((0,0),(1,1)), y = 2x + 1)
            if (t.contains("(") && t.endsWith(")") || t.contains("=")) {
                val subRes = executeInput(t, workingObjects, prefs, nextStep, viewCenter, xMin, xMax, customMacros)
                if (subRes.error == null && subRes.newObjects.isNotEmpty()) {
                    val evalAll = GeoKernel.evaluateAll(workingObjects + subRes.newObjects, prefs, xMin, xMax)
                    val added = evalAll.takeLast(subRes.newObjects.size).map {
                        it.copy(style = it.style.copy(auxiliary = true))
                    }
                    workingObjects.addAll(added)
                    auxCreated.addAll(added)
                    return added.lastOrNull()
                }
            }

            // Auto-resolve bare derivative reference like f' or f'' when f is an existing function
            Regex("^([A-Za-z_][A-Za-z0-9_]*)('+)$").matchEntire(t)?.let { m ->
                val baseName = m.groupValues[1]
                val baseObj = currentByName()[baseName]
                if (baseObj?.evaluated is EvaluatedValue.FunctionVal) {
                    val derivObj = makeObj(GeoType.FUNCTION, GeoDefinition.FunctionDef("$t(x)"), t, "$t(x)", auxiliary = true)
                    val evalAll = GeoKernel.evaluateAll(workingObjects + derivObj, prefs, xMin, xMax)
                    val evaluatedDeriv = evalAll.last()
                    workingObjects.add(evaluatedDeriv)
                    auxCreated.add(evaluatedDeriv)
                    return evaluatedDeriv
                }
            }

            BuiltinAxes.resolveByName(t)?.let { return it }

            return null
        }

        // 1. Check function definition: f(x) = expr
        val funcDefRegex = Regex("^([A-Za-z_][A-Za-z0-9_]*)\\s*\\(\\s*x\\s*\\)\\s*=\\s*(.+)$")
        funcDefRegex.matchEntire(input)?.let { m ->
            val fname = m.groupValues[1]
            val expr = m.groupValues[2].trim()
            return commitSingleOrRedefine(GeoType.FUNCTION, GeoDefinition.FunctionDef(expr), explicitName = fname)
        }

        // 2. Check explicit y = f(x) when RHS does NOT contain y (so y = sin(x) or y = 2x+1 becomes a Function)
        val yEqRegex = Regex("^y\\s*=\\s*(.+)$", RegexOption.IGNORE_CASE)
        yEqRegex.matchEntire(input)?.let { m ->
            val expr = m.groupValues[1].trim()
            if (!Regex("\\by\\b", RegexOption.IGNORE_CASE).containsMatchIn(expr)) {
                return commitSingleOrRedefine(GeoType.FUNCTION, GeoDefinition.FunctionDef(expr))
            }
        }

        // 3. Check named assignment: Name = RHS or Name: RHS (careful not to steal x = 3 or x^2+y^2 = 9 or equations)
        var assignedName: String? = null
        var rhs = input
        val assignRegex = Regex("^([A-Za-z_αβγδεθ][A-Za-z0-9_'αβγδεθ]*)\\s*(:|=(?!=))\\s*(.+)$")
        val assignMatch = assignRegex.matchEntire(input)
        if (assignMatch != null) {
            val lhs = assignMatch.groupValues[1]
            val op = assignMatch.groupValues[2]
            val candidateRhs = assignMatch.groupValues[3].trim()
            val isAxisVar = lhs.equals("x", ignoreCase = true) || lhs.equals("y", ignoreCase = true)
            val hasTopLevelEqInRhs = findTopLevelEquals(candidateRhs) > 0
            val isLabeledEquation = op == ":" && hasTopLevelEqInRhs
            if (!isAxisVar && (isLabeledEquation || !hasTopLevelEqInRhs)) {
                assignedName = lhs
                rhs = candidateRhs
            }
        }

        // 4. Check list syntax: {A, B, C} or {1, 2, 3}
        if (rhs.startsWith("{") && rhs.endsWith("}")) {
            val items = splitArgs(rhs.substring(1, rhs.length - 1))
            val ids = items.mapNotNull { token ->
                resolveArgObject(token)?.id ?: run {
                    val v = ExpressionParser.evaluate(token, currentVars(), currentLookup())
                    if (v.isFinite()) {
                        val numObj = makeObj(GeoType.NUMBER, GeoDefinition.NumberDef(token), null, token, auxiliary = true)
                        val evaluated = GeoKernel.evaluateAll(workingObjects + numObj, prefs, xMin, xMax).last()
                        workingObjects.add(evaluated)
                        auxCreated.add(evaluated)
                        evaluated.id
                    } else null
                }
            }
            return commitSingleOrRedefine(GeoType.LIST, GeoDefinition.ObjectListDef(ids), explicitName = assignedName)
        }

        // 5. Check complex number: a + bi, a - bi, bi, -bi, i, -i
        val compactRhs = rhs.replace(" ", "")
        val complexFullRegex = Regex("^([+-]?\\d*\\.?\\d+)([+-])(\\d*\\.?\\d*)i$")
        complexFullRegex.matchEntire(compactRhs)?.let { m ->
            val re = m.groupValues[1].toDoubleOrNull() ?: 0.0
            val sign = if (m.groupValues[2] == "-") -1.0 else 1.0
            val imStr = m.groupValues[3]
            val im = (if (imStr.isEmpty()) 1.0 else imStr.toDoubleOrNull() ?: 1.0) * sign
            return commitSingleOrRedefine(GeoType.POINT, GeoDefinition.FreePoint(re, im, isComplex = true), explicitName = assignedName, isComplex = true)
        }
        val pureImagRegex = Regex("^([+-]?\\d*\\.?\\d*)i$")
        pureImagRegex.matchEntire(compactRhs)?.let { m ->
            val im = parseCoeff(m.groupValues[1]) ?: 1.0
            return commitSingleOrRedefine(GeoType.POINT, GeoDefinition.FreePoint(0.0, im, isComplex = true), explicitName = assignedName, isComplex = true)
        }

        // 6. Check point literal: (xExpr, yExpr)
        if (rhs.startsWith("(") && rhs.endsWith(")") && splitArgs(rhs.substring(1, rhs.length - 1)).size == 2) {
            val parts = splitArgs(rhs.substring(1, rhs.length - 1))
            val vars = currentVars()
            val lookup = currentLookup()
            val xVal = ExpressionParser.evaluate(parts[0], vars, lookup)
            val yVal = ExpressionParser.evaluate(parts[1], vars, lookup)
            val isConstant = parts[0].trim().toDoubleOrNull() != null && parts[1].trim().toDoubleOrNull() != null
            val def = if (isConstant && xVal.isFinite() && yVal.isFinite()) {
                GeoDefinition.FreePoint(xVal, yVal)
            } else {
                GeoDefinition.ExpressionPoint(parts[0].trim(), parts[1].trim())
            }
            return commitSingleOrRedefine(GeoType.POINT, def, explicitName = assignedName)
        }

        // 6b. Shaded inequalities: e.g. y > x^2 - 1, x^2 + y^2 <= 9, 2x + y < 4, -2 <= x <= 3
        parseInequality(rhs)?.let { ineqDef ->
            return commitSingleOrRedefine(GeoType.INEQUALITY, ineqDef, explicitName = assignedName)
        }

        // 7. Universal implicit degree <= 2 equation parser: LHS = RHS
        // Handles x = 3, 2x + 3y = 6, (x - 2)^2 + (y + 1)^2 = 9, x^2/9 + y^2/4 = 1, x^2 - y^2 = 1, y^2 = 4x, xy = 2, etc.
        if (findTopLevelEquals(rhs) > 0) {
            parseImplicitDegree2Equation(rhs, currentVars(), currentLookup())?.let { (eqType, eqDef) ->
                return commitSingleOrRedefine(eqType, eqDef, explicitName = assignedName)
            }
        }

        // 8. Check Command syntax: CmdName(arg1, arg2, ...)
        val cmdRegex = Regex("^([A-Za-z_][A-Za-z0-9_']*)\\s*\\((.*)\\)$")
        cmdRegex.matchEntire(rhs)?.let { m ->
            val cmd = m.groupValues[1]
            val args = splitArgs(m.groupValues[2])
            val res = dispatchCommand(
                cmd = cmd,
                args = args,
                assignedName = assignedName,
                existingObjects = workingObjects,
                auxCreated = auxCreated,
                resolveObj = ::resolveArgObject,
                varsProvider = ::currentVars,
                lookupProvider = ::currentLookup,
                prefs = prefs,
                nextStep = nextStep,
                viewCenter = viewCenter,
                xMin = xMin,
                xMax = xMax,
                customMacros = customMacros,
                makeObj = { type, def, name, ct, cplx -> makeObj(type, def, name, ct, cplx, false) },
                commitSingle = ::commitSingleOrRedefine
            )
            if (res != null) return res
        }

        // 9. Check expression containing 'x' -> Function f(x) (e.g. "sin(x)", "x^2 - 4", "f'(x)")
        if (Regex("\\bx\\b").containsMatchIn(rhs) && findTopLevelEquals(rhs) < 0) {
            val vars = currentVars()
            val lookup = currentLookup()
            val test1 = ExpressionParser.evaluate(rhs, vars + ("x" to 1.0), lookup)
            val test2 = ExpressionParser.evaluate(rhs, vars + ("x" to 2.0), lookup)
            val test3 = ExpressionParser.evaluate(rhs, vars + ("x" to -1.5), lookup)
            if (test1.isFinite() || test2.isFinite() || test3.isFinite()) {
                val bareDerivMatch = Regex("^([A-Za-z_][A-Za-z0-9_]*)('+)\\s*\\(\\s*x\\s*\\)$").matchEntire(rhs)
                val autoDerivName = if (assignedName == null && bareDerivMatch != null) {
                    val base = bareDerivMatch.groupValues[1]
                    val primes = bareDerivMatch.groupValues[2]
                    if (currentByName()[base]?.evaluated is EvaluatedValue.FunctionVal) "$base$primes" else null
                } else null
                return commitSingleOrRedefine(GeoType.FUNCTION, GeoDefinition.FunctionDef(rhs), explicitName = assignedName ?: autoDerivName)
            }
        }

        // 10. Numeric expression or slider creation (e.g., "a = 2.5", "2 + 3", "f(2)", "x(A) + y(B)", "5!")
        val vars = currentVars()
        val lookup = currentLookup()
        val numVal = ExpressionParser.evaluate(rhs, vars, lookup)
        if (numVal.isFinite()) {
            val existing = assignedName?.let { currentByName()[it] }
            if (existing != null && existing.definition is GeoDefinition.SliderDef) {
                val updated = existingObjects.map { o ->
                    if (o.id == existing.id) {
                        val sd = o.definition as GeoDefinition.SliderDef
                        o.copy(definition = sd.copy(
                            value = numVal,
                            min = min(sd.min, floor(numVal - 2.0)),
                            max = max(sd.max, ceil(numVal + 2.0))
                        ))
                    } else o
                }
                return CommandResult(updatedObjects = updated, message = "${existing.name} = $numVal")
            }
            val isLiteralNumber = rhs.toDoubleOrNull() != null
            val def = if (isLiteralNumber) {
                GeoDefinition.SliderDef(
                    value = numVal,
                    min = min(-5.0, floor(numVal - 5.0)),
                    max = max(5.0, ceil(numVal + 5.0)),
                    increment = 0.1
                )
            } else {
                GeoDefinition.NumberDef(rhs)
            }
            return commitSingleOrRedefine(if (isLiteralNumber) GeoType.SLIDER else GeoType.NUMBER, def, explicitName = assignedName)
        }

        // 11. Boolean literal: a = true / false
        if (rhs.equals("true", ignoreCase = true) || rhs.equals("false", ignoreCase = true)) {
            val bVal = rhs.equals("true", ignoreCase = true)
            return commitSingleOrRedefine(
                GeoType.BOOLEAN,
                GeoDefinition.CheckBoxDef(assignedName ?: "flag", checked = bVal),
                explicitName = assignedName
            )
        }

        return CommandResult(error = "Unknown command or expression: $input")
    }

    /**
     * Universal degree <= 2 implicit equation parser using 6-point polynomial interpolation
     * with 2-point verification: P(x,y) = LHS(x,y) - RHS(x,y) = Ax^2 + Bxy + Cy^2 + Dx + Ey + F = 0.
     */
    private fun parseImplicitDegree2Equation(
        eq: String,
        vars: Map<String, Double>,
        lookup: (String, String) -> Double?
    ): Pair<GeoType, GeoDefinition>? {
        val eqIdx = findTopLevelEquals(eq)
        if (eqIdx <= 0 || eqIdx >= eq.lastIndex) return null
        val lhs = eq.substring(0, eqIdx).trim()
        val rhs = eq.substring(eqIdx + 1).trim()
        if (lhs.isEmpty() || rhs.isEmpty()) return null
        val diffExpr = "($lhs) - ($rhs)"

        fun p(x: Double, y: Double): Double =
            ExpressionParser.evaluate(diffExpr, vars + ("x" to x) + ("y" to y), lookup)

        val f = p(0.0, 0.0)
        val p10 = p(1.0, 0.0)
        val pm10 = p(-1.0, 0.0)
        val p01 = p(0.0, 1.0)
        val p0m1 = p(0.0, -1.0)
        val p11 = p(1.0, 1.0)
        if (listOf(f, p10, pm10, p01, p0m1, p11).any { !it.isFinite() }) return null

        val a = 0.5 * (p10 + pm10) - f
        val d = 0.5 * (p10 - pm10)
        val c = 0.5 * (p01 + p0m1) - f
        val e = 0.5 * (p01 - p0m1)
        val b = p11 - a - c - d - e - f

        // Verify polynomial identity at 2 independent test points
        fun poly(x: Double, y: Double) = a * x * x + b * x * y + c * y * y + d * x + e * y + f
        val err1 = abs(p(2.0, 3.0) - poly(2.0, 3.0))
        val err2 = abs(p(-1.5, 2.5) - poly(-1.5, 2.5))
        if (!err1.isFinite() || !err2.isFinite() || err1 > 1e-4 || err2 > 1e-4) return null

        val isLinear = abs(a) < 1e-7 && abs(b) < 1e-7 && abs(c) < 1e-7
        return if (isLinear) {
            if (hypot(d, e) < 1e-9) null
            else GeoType.LINE to GeoDefinition.LineEquation(d, e, -f)
        } else {
            GeoType.CONIC to GeoDefinition.ConicEquationDef(a, b, c, d, e, f)
        }
    }

    private fun findTopLevelEquals(s: String): Int {
        var depth = 0
        var inQuotes = false
        for (i in s.indices) {
            when (val ch = s[i]) {
                '"' -> inQuotes = !inQuotes
                '(', '[', '{' -> if (!inQuotes) depth++
                ')', ']', '}' -> if (!inQuotes) depth--
                '=' -> if (!inQuotes && depth == 0) {
                    val prev = if (i > 0) s[i - 1] else ' '
                    val next = if (i + 1 < s.length) s[i + 1] else ' '
                    if (prev !in "<>!=" && next != '=') return i
                }
            }
        }
        return -1
    }

    private data class TopLevelIneqMatch(val startIdx: Int, val endIdx: Int, val op: InequalityOp)

    private fun findTopLevelInequalities(s: String): List<TopLevelIneqMatch> {
        val matches = mutableListOf<TopLevelIneqMatch>()
        var depth = 0
        var inQuotes = false
        var i = 0
        while (i < s.length) {
            val ch = s[i]
            when {
                ch == '"' -> inQuotes = !inQuotes
                !inQuotes && (ch == '(' || ch == '[' || ch == '{') -> depth++
                !inQuotes && (ch == ')' || ch == ']' || ch == '}') -> depth--
                !inQuotes && depth == 0 -> {
                    val next = if (i + 1 < s.length) s[i + 1] else ' '
                    when {
                        ch == '<' && next == '=' -> {
                            matches.add(TopLevelIneqMatch(i, i + 2, InequalityOp.LE)); i += 2; continue
                        }
                        ch == '>' && next == '=' -> {
                            matches.add(TopLevelIneqMatch(i, i + 2, InequalityOp.GE)); i += 2; continue
                        }
                        ch == '≤' -> {
                            matches.add(TopLevelIneqMatch(i, i + 1, InequalityOp.LE)); i++; continue
                        }
                        ch == '≥' -> {
                            matches.add(TopLevelIneqMatch(i, i + 1, InequalityOp.GE)); i++; continue
                        }
                        ch == '<' -> {
                            matches.add(TopLevelIneqMatch(i, i + 1, InequalityOp.LT)); i++; continue
                        }
                        ch == '>' -> {
                            matches.add(TopLevelIneqMatch(i, i + 1, InequalityOp.GT)); i++; continue
                        }
                    }
                }
            }
            i++
        }
        return matches
    }

    private fun parseInequality(expr: String): GeoDefinition.InequalityDef? {
        val ops = findTopLevelInequalities(expr)
        if (ops.isEmpty()) return null
        // Compound 1D inequality: a <= x <= b or b >= x >= a
        if (ops.size == 2) {
            val left = expr.substring(0, ops[0].startIdx).trim()
            val mid = expr.substring(ops[0].endIdx, ops[1].startIdx).trim()
            val right = expr.substring(ops[1].endIdx).trim()
            if (mid.equals("x", ignoreCase = true) && left.isNotEmpty() && right.isNotEmpty()) {
                val ascending = (ops[0].op == InequalityOp.LT || ops[0].op == InequalityOp.LE) &&
                    (ops[1].op == InequalityOp.LT || ops[1].op == InequalityOp.LE)
                val descending = (ops[0].op == InequalityOp.GT || ops[0].op == InequalityOp.GE) &&
                    (ops[1].op == InequalityOp.GT || ops[1].op == InequalityOp.GE)
                if (ascending) {
                    return GeoDefinition.InequalityDef(
                        rawExpr = expr,
                        lhsExpr = left,
                        rhsExpr = right,
                        op = ops[0].op,
                        is1DX = true,
                        xLowExpr = left,
                        xHighExpr = right,
                        lowStrict = ops[0].op.isStrict,
                        highStrict = ops[1].op.isStrict
                    )
                }
                if (descending) {
                    return GeoDefinition.InequalityDef(
                        rawExpr = expr,
                        lhsExpr = right,
                        rhsExpr = left,
                        op = ops[1].op,
                        is1DX = true,
                        xLowExpr = right,
                        xHighExpr = left,
                        lowStrict = ops[1].op.isStrict,
                        highStrict = ops[0].op.isStrict
                    )
                }
            }
            return null
        }
        if (ops.size == 1) {
            val m = ops[0]
            val lhs = expr.substring(0, m.startIdx).trim()
            val rhs = expr.substring(m.endIdx).trim()
            if (lhs.isEmpty() || rhs.isEmpty()) return null
            val hasX = Regex("\\bx\\b", RegexOption.IGNORE_CASE).containsMatchIn(expr)
            val hasY = Regex("\\by\\b", RegexOption.IGNORE_CASE).containsMatchIn(expr)
            if (!hasX && !hasY) return null
            // Single 1D inequality in x only (e.g. x >= 2 or x < -1 or 3 > x)
            if (lhs.equals("x", ignoreCase = true) && !hasY && !Regex("\\bx\\b", RegexOption.IGNORE_CASE).containsMatchIn(rhs)) {
                val isLower = m.op == InequalityOp.GT || m.op == InequalityOp.GE
                return GeoDefinition.InequalityDef(
                    rawExpr = expr,
                    lhsExpr = lhs,
                    rhsExpr = rhs,
                    op = m.op,
                    is1DX = true,
                    xLowExpr = if (isLower) rhs else null,
                    xHighExpr = if (!isLower) rhs else null,
                    lowStrict = if (isLower) m.op.isStrict else false,
                    highStrict = if (!isLower) m.op.isStrict else false
                )
            }
            if (rhs.equals("x", ignoreCase = true) && !hasY && !Regex("\\bx\\b", RegexOption.IGNORE_CASE).containsMatchIn(lhs)) {
                val isLower = m.op == InequalityOp.LT || m.op == InequalityOp.LE
                return GeoDefinition.InequalityDef(
                    rawExpr = expr,
                    lhsExpr = lhs,
                    rhsExpr = rhs,
                    op = m.op,
                    is1DX = true,
                    xLowExpr = if (isLower) lhs else null,
                    xHighExpr = if (!isLower) lhs else null,
                    lowStrict = if (isLower) m.op.isStrict else false,
                    highStrict = if (!isLower) m.op.isStrict else false
                )
            }
            return GeoDefinition.InequalityDef(
                rawExpr = expr,
                lhsExpr = lhs,
                rhsExpr = rhs,
                op = m.op,
                is1DX = false
            )
        }
        return null
    }

    /** Execute semicolon or newline separated GeoGebra script commands */
    fun executeScript(
        script: String,
        existingObjects: List<GeoObject>,
        prefs: AppPreferences,
        nextStep: Int,
        viewCenter: Vec2,
        xMin: Double,
        xMax: Double
    ): List<GeoObject> {
        var current = existingObjects
        val lines = script.split(';', '\n').map { it.trim() }.filter { it.isNotBlank() }
        for (line in lines) {
            val res = executeInput(line, current, prefs, nextStep, viewCenter, xMin, xMax)
            if (res.updatedObjects != null) {
                current = res.updatedObjects
            }
            if (res.deletedIds.isNotEmpty()) {
                current = current.filter { it.id !in res.deletedIds }
            }
            if (res.newObjects.isNotEmpty()) {
                current = current + res.newObjects
            }
            current = GeoKernel.evaluateAll(current, prefs, xMin, xMax)
        }
        return current
    }

    private fun dispatchCommand(
        cmd: String,
        args: List<String>,
        assignedName: String?,
        existingObjects: MutableList<GeoObject>,
        auxCreated: MutableList<GeoObject>,
        resolveObj: (String) -> GeoObject?,
        varsProvider: () -> Map<String, Double>,
        lookupProvider: () -> (String, String) -> Double?,
        prefs: AppPreferences,
        nextStep: Int,
        viewCenter: Vec2,
        xMin: Double,
        xMax: Double,
        customMacros: List<CustomMacroTool>,
        makeObj: (GeoType, GeoDefinition, String?, String, Boolean) -> GeoObject,
        commitSingle: (GeoType, GeoDefinition, String?, String, Boolean, String?) -> CommandResult
    ): CommandResult? {
        fun obj(i: Int) = args.getOrNull(i)?.let { resolveObj(it) }
        fun num(i: Int) = args.getOrNull(i)?.let { ExpressionParser.evaluate(it, varsProvider(), lookupProvider()) }?.takeIf { it.isFinite() }
        fun cmdTxt() = "$cmd(${args.joinToString(", ")})"
        fun withAux(objs: List<GeoObject>, msg: String? = null) = CommandResult(newObjects = auxCreated + objs, message = msg)

        fun collectNumericList(): List<Double> {
            val out = mutableListOf<Double>()
            val byId = existingObjects.associateBy { it.id }
            for (arg in args) {
                val t = arg.trim()
                if (t.startsWith("{") && t.endsWith("}")) {
                    splitArgs(t.substring(1, t.length - 1)).forEach { elem ->
                        val v = ExpressionParser.evaluate(elem, varsProvider(), lookupProvider())
                        if (v.isFinite()) out.add(v)
                    }
                } else {
                    val o = existingObjects.find { it.name == t }
                    if (o?.evaluated is EvaluatedValue.ListVal) {
                        (o.evaluated as EvaluatedValue.ListVal).itemIds.forEach { id ->
                            when (val ev = byId[id]?.evaluated) {
                                is EvaluatedValue.NumberVal -> if (ev.value.isFinite()) out.add(ev.value)
                                is EvaluatedValue.SegmentVal -> out.add(ev.length)
                                is EvaluatedValue.PolygonVal -> out.add(ev.area)
                                else -> {}
                            }
                        }
                    } else {
                        val v = ExpressionParser.evaluate(t, varsProvider(), lookupProvider())
                        if (v.isFinite()) out.add(v)
                    }
                }
            }
            return out
        }

        fun collectPointArgs(): List<GeoObject> {
            val out = mutableListOf<GeoObject>()
            val byId = existingObjects.associateBy { it.id }
            for (arg in args) {
                val t = arg.trim()
                if (t.startsWith("{") && t.endsWith("}")) {
                    splitArgs(t.substring(1, t.length - 1)).forEach { item ->
                        resolveObj(item)?.takeIf { it.type == GeoType.POINT }?.let(out::add)
                    }
                } else {
                    val o = resolveObj(t)
                    if (o?.evaluated is EvaluatedValue.ListVal) {
                        (o.evaluated as EvaluatedValue.ListVal).itemIds.mapNotNull { byId[it] }
                            .filter { it.type == GeoType.POINT }
                            .forEach(out::add)
                    } else if (o?.type == GeoType.POINT) {
                        out.add(o)
                    }
                }
            }
            return out
        }

        return when (cmd.lowercase()) {
            // ---- Points & Vectors ----
            "point", "pointin" -> {
                if (args.size == 1) {
                    val host = obj(0) ?: return CommandResult(error = "Object not found: ${args[0]}")
                    commitSingle(GeoType.POINT, GeoDefinition.PointOnObject(host.id, 0.5), assignedName, cmdTxt(), false, null)
                } else if (args.size >= 2) {
                    commitSingle(GeoType.POINT, GeoDefinition.ExpressionPoint(args[0].trim(), args[1].trim()), assignedName, cmdTxt(), false, null)
                } else CommandResult(error = "Point requires 1 or 2 arguments")
            }

            "midpoint", "center" -> {
                val o1 = obj(0); val o2 = obj(1)
                when {
                    o1 != null && o2 != null -> commitSingle(GeoType.POINT, GeoDefinition.MidpointTwoPoints(o1.id, o2.id), assignedName, cmdTxt(), false, null)
                    o1 != null -> commitSingle(GeoType.POINT, GeoDefinition.CenterOfObject(o1.id), assignedName, cmdTxt(), false, null)
                    else -> CommandResult(error = "$cmd requires 2 points or 1 object")
                }
            }

            "centroid" -> {
                val poly = obj(0)
                val verts = (poly?.evaluated as? EvaluatedValue.PolygonVal)?.vertices
                if (verts != null && verts.isNotEmpty()) {
                    val cx = verts.sumOf { it.x } / verts.size
                    val cy = verts.sumOf { it.y } / verts.size
                    commitSingle(GeoType.POINT, GeoDefinition.FreePoint(cx, cy), assignedName, cmdTxt(), false, null)
                } else CommandResult(error = "Centroid requires a polygon")
            }

            "vertex" -> {
                val target = obj(0) ?: return CommandResult(error = "Vertex requires a polygon or conic")
                when (val ev = target.evaluated) {
                    is EvaluatedValue.PolygonVal -> {
                        val pts = ev.vertices.mapIndexed { idx, v ->
                            makeObj(GeoType.POINT, GeoDefinition.FreePoint(v.x, v.y), if (idx == 0) assignedName else null, cmdTxt(), false)
                        }
                        withAux(pts)
                    }
                    is EvaluatedValue.ConicVal -> {
                        val c = ev.center ?: return CommandResult(error = "Conic has no finite center")
                        val allBranchPts = ev.branches.flatten()
                        val farthest = allBranchPts.maxByOrNull { (it - c).lengthSq() }
                        val r = if (farthest != null) (farthest - c).length() else 1.0
                        val dir = if (farthest != null) (farthest - c).normalized() else Vec2(1.0, 0.0)
                        val pts = listOf(c + dir * r, c - dir * r).mapIndexed { idx, v ->
                            makeObj(GeoType.POINT, GeoDefinition.FreePoint(v.x, v.y), if (idx == 0) assignedName else null, cmdTxt(), false)
                        }
                        withAux(pts)
                    }
                    else -> CommandResult(error = "Vertex requires a polygon or conic")
                }
            }

            "focus" -> {
                val target = obj(0)
                val def = target?.definition
                when (def) {
                    is GeoDefinition.EllipseDef -> {
                        val f1 = existingObjects.find { it.id == def.f1Id }
                        val f2 = existingObjects.find { it.id == def.f2Id }
                        val pts = listOfNotNull(f1, f2).mapNotNull { (it.evaluated as? EvaluatedValue.PointVal)?.pos }
                        withAux(pts.mapIndexed { idx, p -> makeObj(GeoType.POINT, GeoDefinition.FreePoint(p.x, p.y), if (idx == 0) assignedName else null, cmdTxt(), false) })
                    }
                    is GeoDefinition.HyperbolaDef -> {
                        val f1 = existingObjects.find { it.id == def.f1Id }
                        val f2 = existingObjects.find { it.id == def.f2Id }
                        val pts = listOfNotNull(f1, f2).mapNotNull { (it.evaluated as? EvaluatedValue.PointVal)?.pos }
                        withAux(pts.mapIndexed { idx, p -> makeObj(GeoType.POINT, GeoDefinition.FreePoint(p.x, p.y), if (idx == 0) assignedName else null, cmdTxt(), false) })
                    }
                    is GeoDefinition.ParabolaDef -> {
                        val f = existingObjects.find { it.id == def.focusId }
                        val p = (f?.evaluated as? EvaluatedValue.PointVal)?.pos ?: return CommandResult(error = "Focus undefined")
                        commitSingle(GeoType.POINT, GeoDefinition.FreePoint(p.x, p.y), assignedName, cmdTxt(), false, null)
                    }
                    else -> {
                        val c = (target?.evaluated as? EvaluatedValue.CircleVal)?.center
                            ?: (target?.evaluated as? EvaluatedValue.ConicVal)?.center
                        if (c != null) commitSingle(GeoType.POINT, GeoDefinition.FreePoint(c.x, c.y), assignedName, cmdTxt(), false, null)
                        else CommandResult(error = "Focus requires a conic")
                    }
                }
            }

            "vector" -> {
                if (args.size == 1) {
                    val endPt = obj(0) ?: return CommandResult(error = "Vector requires point(s)")
                    val origin = makeObj(GeoType.POINT, GeoDefinition.FreePoint(0.0, 0.0), null, "(0, 0)", false)
                        .let { it.copy(style = it.style.copy(auxiliary = true, showObject = false)) }
                    auxCreated.add(origin)
                    commitSingle(GeoType.VECTOR, GeoDefinition.VectorTwoPoints(origin.id, endPt.id), assignedName, cmdTxt(), false, null)
                } else {
                    val p1 = obj(0); val p2 = obj(1)
                    if (p1 != null && p2 != null) {
                        commitSingle(GeoType.VECTOR, GeoDefinition.VectorTwoPoints(p1.id, p2.id), assignedName, cmdTxt(), false, null)
                    } else CommandResult(error = "Vector requires 1 or 2 points")
                }
            }

            "unitvector", "perpendicularvector", "unitperpendicularvector", "direction" -> {
                val target = obj(0) ?: return CommandResult(error = "$cmd requires a vector, line, or segment")
                val rawDir = when (val ev = target.evaluated) {
                    is EvaluatedValue.VectorVal -> Vec2(ev.dx, ev.dy)
                    is EvaluatedValue.LineVal -> ev.p2 - ev.p1
                    is EvaluatedValue.SegmentVal -> ev.p2 - ev.p1
                    is EvaluatedValue.RayVal -> ev.dir
                    else -> return CommandResult(error = "$cmd requires a vector, line, or segment")
                }
                val outVec = when (cmd.lowercase()) {
                    "unitvector" -> rawDir.normalized()
                    "perpendicularvector" -> rawDir.perp()
                    "unitperpendicularvector" -> rawDir.perp().normalized()
                    else -> rawDir
                }
                val origin = makeObj(GeoType.POINT, GeoDefinition.FreePoint(0.0, 0.0), null, "(0, 0)", false)
                    .let { it.copy(style = it.style.copy(auxiliary = true, showObject = false)) }
                val tip = makeObj(GeoType.POINT, GeoDefinition.FreePoint(outVec.x, outVec.y), null, "($cmd)", false)
                    .let { it.copy(style = it.style.copy(auxiliary = true, showObject = false)) }
                auxCreated.add(origin); auxCreated.add(tip)
                commitSingle(GeoType.VECTOR, GeoDefinition.VectorTwoPoints(origin.id, tip.id), assignedName, cmdTxt(), false, null)
            }

            // ---- Lines & Polygons ----
            "line" -> {
                val p1 = obj(0); val p2 = obj(1)
                if (p1 != null && p2 != null) {
                    val def = if (p2.type in setOf(GeoType.LINE, GeoType.SEGMENT, GeoType.RAY, GeoType.VECTOR)) {
                        GeoDefinition.ParallelLine(p1.id, p2.id)
                    } else {
                        GeoDefinition.LineTwoPoints(p1.id, p2.id)
                    }
                    commitSingle(GeoType.LINE, def, assignedName, cmdTxt(), false, null)
                } else CommandResult(error = "Line requires two points, or a point and a line/vector")
            }

            "segment" -> {
                val p1 = obj(0); val p2 = obj(1)
                if (p1 != null && p2 != null && p2.type == GeoType.POINT) {
                    commitSingle(GeoType.SEGMENT, GeoDefinition.SegmentTwoPoints(p1.id, p2.id), assignedName, cmdTxt(), false, null)
                } else if (p1 != null && args.size >= 2) {
                    val endPt = makeObj(GeoType.POINT, GeoDefinition.FixedLengthEndpoint(p1.id, args[1].trim()), null, "Endpoint", false)
                    val seg = makeObj(GeoType.SEGMENT, GeoDefinition.SegmentTwoPoints(p1.id, endPt.id), assignedName, cmdTxt(), false)
                    withAux(listOf(endPt, seg))
                } else CommandResult(error = "Segment requires two points or a point and length")
            }

            "ray" -> {
                val p1 = obj(0); val p2 = obj(1)
                if (p1 != null && p2 != null) {
                    if (p2.type == GeoType.VECTOR && p1.evaluated is EvaluatedValue.PointVal && p2.evaluated is EvaluatedValue.VectorVal) {
                        val s = (p1.evaluated as EvaluatedValue.PointVal).pos
                        val v = p2.evaluated as EvaluatedValue.VectorVal
                        val thru = makeObj(GeoType.POINT, GeoDefinition.FreePoint(s.x + v.dx, s.y + v.dy), null, "RayDir", false)
                            .let { it.copy(style = it.style.copy(auxiliary = true, showObject = false)) }
                        auxCreated.add(thru)
                        commitSingle(GeoType.RAY, GeoDefinition.RayTwoPoints(p1.id, thru.id), assignedName, cmdTxt(), false, null)
                    } else {
                        commitSingle(GeoType.RAY, GeoDefinition.RayTwoPoints(p1.id, p2.id), assignedName, cmdTxt(), false, null)
                    }
                } else CommandResult(error = "Ray requires two points")
            }

            "polyline" -> {
                val pts = collectPointArgs()
                if (pts.size >= 2) commitSingle(GeoType.POLYLINE, GeoDefinition.PolylineDef(pts.map { it.id }), assignedName, cmdTxt(), false, null)
                else CommandResult(error = "Polyline requires at least 2 points")
            }

            "polygon" -> {
                // Classic 5 supports BOTH Polygon(A, B, C, ...) AND Polygon(A, B, n) for regular polygons!
                if (args.size == 3) {
                    val p1 = obj(0); val p2 = obj(1)
                    val p3Obj = obj(2)
                    val isLiteralInt = args[2].trim().toIntOrNull()
                    if (p1 != null && p2 != null && p3Obj == null) {
                        if (isLiteralInt != null && isLiteralInt >= 3) {
                            return createRegularPolygon(p1, p2, isLiteralInt, assignedName, cmdTxt(), auxCreated, makeObj)
                        } else if (num(2) != null) {
                            return commitSingle(GeoType.POLYGON, GeoDefinition.DynamicRegularPolygonDef(p1.id, p2.id, args[2].trim()), assignedName, cmdTxt(), false, null)
                        }
                    } else if (p1 != null && p2 != null && p3Obj?.type in setOf(GeoType.SLIDER, GeoType.NUMBER)) {
                        return commitSingle(GeoType.POLYGON, GeoDefinition.DynamicRegularPolygonDef(p1.id, p2.id, args[2].trim()), assignedName, cmdTxt(), false, null)
                    }
                }
                val pts = collectPointArgs()
                if (pts.size >= 3) commitSingle(GeoType.POLYGON, GeoDefinition.PolygonDef(pts.map { it.id }), assignedName, cmdTxt(), false, null)
                else CommandResult(error = "Polygon requires at least 3 points, or Polygon(A, B, n)")
            }

            "regularpolygon" -> {
                val p1 = obj(0); val p2 = obj(1)
                val rawN = args.getOrNull(2)?.trim() ?: "4"
                val literalInt = rawN.toIntOrNull()
                if (p1 != null && p2 != null) {
                    if (literalInt != null && literalInt >= 3) {
                        createRegularPolygon(p1, p2, literalInt, assignedName, cmdTxt(), auxCreated, makeObj)
                    } else if (num(2) != null) {
                        commitSingle(GeoType.POLYGON, GeoDefinition.DynamicRegularPolygonDef(p1.id, p2.id, rawN), assignedName, cmdTxt(), false, null)
                    } else CommandResult(error = "RegularPolygon(A, B, n) requires 2 points and n >= 3")
                } else CommandResult(error = "RegularPolygon(A, B, n) requires 2 points and n >= 3")
            }

            // ---- Circles & Conics ----
            "circle" -> {
                val o0 = obj(0); val o1 = obj(1); val o2 = obj(2)
                when {
                    o0 != null && o1 != null && o2 != null -> commitSingle(GeoType.CIRCLE, GeoDefinition.CircleThreePoints(o0.id, o1.id, o2.id), assignedName, cmdTxt(), false, null)
                    o0 != null && o1 != null && o1.type == GeoType.POINT -> commitSingle(GeoType.CIRCLE, GeoDefinition.CircleCenterPoint(o0.id, o1.id), assignedName, cmdTxt(), false, null)
                    o0 != null && args.size >= 2 -> commitSingle(GeoType.CIRCLE, GeoDefinition.CircleCenterRadius(o0.id, args[1].trim()), assignedName, cmdTxt(), false, null)
                    else -> CommandResult(error = "Circle requires Center & Radius, Center & Point, or 3 Points")
                }
            }

            "incircle" -> {
                val p1 = (obj(0)?.evaluated as? EvaluatedValue.PointVal)?.pos
                val p2 = (obj(1)?.evaluated as? EvaluatedValue.PointVal)?.pos
                val p3 = (obj(2)?.evaluated as? EvaluatedValue.PointVal)?.pos
                if (p1 != null && p2 != null && p3 != null) {
                    val a = (p2 - p3).length()
                    val b = (p1 - p3).length()
                    val c = (p1 - p2).length()
                    val perim = a + b + c
                    if (perim < 1e-9) return CommandResult(error = "Degenerate triangle for Incircle")
                    val center = Vec2((a * p1.x + b * p2.x + c * p3.x) / perim, (a * p1.y + b * p2.y + c * p3.y) / perim)
                    val s = perim * 0.5
                    val area = sqrt(max(0.0, s * (s - a) * (s - b) * (s - c)))
                    val r = area / s
                    val cPt = makeObj(GeoType.POINT, GeoDefinition.FreePoint(center.x, center.y), null, "Incenter", false)
                        .let { it.copy(style = it.style.copy(auxiliary = true)) }
                    auxCreated.add(cPt)
                    commitSingle(GeoType.CIRCLE, GeoDefinition.CircleCenterRadius(cPt.id, r.toString()), assignedName, cmdTxt(), false, null)
                } else CommandResult(error = "Incircle requires 3 points")
            }

            "semicircle" -> {
                val p1 = obj(0); val p2 = obj(1)
                if (p1 != null && p2 != null) commitSingle(GeoType.ARC, GeoDefinition.SemicircleDef(p1.id, p2.id), assignedName, cmdTxt(), false, null)
                else CommandResult(error = "Semicircle requires 2 points")
            }

            "arc", "circulararc" -> {
                val c = obj(0); val s = obj(1); val e = obj(2)
                if (c != null && s != null && e != null) commitSingle(GeoType.ARC, GeoDefinition.CircularArcDef(c.id, s.id, e.id, false), assignedName, cmdTxt(), false, null)
                else CommandResult(error = "CircularArc requires Center, Start, End points")
            }

            "circumcirculararc" -> {
                val p1 = obj(0); val p2 = obj(1); val p3 = obj(2)
                if (p1 != null && p2 != null && p3 != null) commitSingle(GeoType.ARC, GeoDefinition.CircumcircularArcDef(p1.id, p2.id, p3.id, false), assignedName, cmdTxt(), false, null)
                else CommandResult(error = "CircumcircularArc requires 3 points")
            }

            "sector", "circularsector" -> {
                val c = obj(0); val s = obj(1); val e = obj(2)
                if (c != null && s != null && e != null) commitSingle(GeoType.SECTOR, GeoDefinition.CircularArcDef(c.id, s.id, e.id, true), assignedName, cmdTxt(), false, null)
                else CommandResult(error = "CircularSector requires Center, Start, End points")
            }

            "circumcircularsector" -> {
                val p1 = obj(0); val p2 = obj(1); val p3 = obj(2)
                if (p1 != null && p2 != null && p3 != null) commitSingle(GeoType.SECTOR, GeoDefinition.CircumcircularArcDef(p1.id, p2.id, p3.id, true), assignedName, cmdTxt(), false, null)
                else CommandResult(error = "CircumcircularSector requires 3 points")
            }

            "ellipse" -> {
                val f1 = obj(0); val f2 = obj(1); val p = obj(2)
                if (f1 != null && f2 != null && p != null && p.type == GeoType.POINT) {
                    commitSingle(GeoType.CONIC, GeoDefinition.EllipseDef(f1.id, f2.id, p.id), assignedName, cmdTxt(), false, null)
                } else if (f1 != null && f2 != null && num(2) != null) {
                    val f1p = (f1.evaluated as? EvaluatedValue.PointVal)?.pos
                    val f2p = (f2.evaluated as? EvaluatedValue.PointVal)?.pos
                    val aAxis = num(2)!!
                    if (f1p != null && f2p != null) {
                        val mid = (f1p + f2p) * 0.5
                        val dir = (f2p - f1p).normalized()
                        val ptOn = makeObj(GeoType.POINT, GeoDefinition.FreePoint(mid.x + dir.x * aAxis, mid.y + dir.y * aAxis), null, "EllipseVertex", false)
                            .let { it.copy(style = it.style.copy(auxiliary = true, showObject = false)) }
                        auxCreated.add(ptOn)
                        commitSingle(GeoType.CONIC, GeoDefinition.EllipseDef(f1.id, f2.id, ptOn.id), assignedName, cmdTxt(), false, null)
                    } else CommandResult(error = "Ellipse foci undefined")
                } else CommandResult(error = "Ellipse requires 2 foci and a point or semimajor axis length")
            }

            "hyperbola" -> {
                val f1 = obj(0); val f2 = obj(1); val p = obj(2)
                if (f1 != null && f2 != null && p != null) commitSingle(GeoType.CONIC, GeoDefinition.HyperbolaDef(f1.id, f2.id, p.id), assignedName, cmdTxt(), false, null)
                else CommandResult(error = "Hyperbola requires 2 foci and 1 point")
            }

            "parabola" -> {
                val f = obj(0); val d = obj(1)
                if (f != null && d != null) commitSingle(GeoType.CONIC, GeoDefinition.ParabolaDef(f.id, d.id), assignedName, cmdTxt(), false, null)
                else CommandResult(error = "Parabola requires focus point and directrix line")
            }

            "conic" -> {
                if (args.size == 6 && args.all { ExpressionParser.evaluate(it, varsProvider(), lookupProvider()).isFinite() }) {
                    val c = (0..5).map { num(it)!! }
                    commitSingle(GeoType.CONIC, GeoDefinition.ConicEquationDef(c[0], c[1], c[2], c[3], c[4], c[5]), assignedName, cmdTxt(), false, null)
                } else {
                    val pts = collectPointArgs()
                    if (pts.size == 5) commitSingle(GeoType.CONIC, GeoDefinition.ConicFivePointsDef(pts.map { it.id }), assignedName, cmdTxt(), false, null)
                    else CommandResult(error = "Conic requires 5 points or 6 coefficients")
                }
            }

            // ---- Special Lines & Intersections ----
            "intersect" -> {
                val o1 = obj(0); val o2 = obj(1)
                val requestedIdx = num(2)?.roundToInt()?.minus(1)
                if (o1 != null && o2 != null) {
                    val pts = GeometryMath.intersectObjects(o1.evaluated, o2.evaluated, varsProvider(), xMin, xMax, lookupProvider())
                    if (requestedIdx != null && requestedIdx >= 0) {
                        commitSingle(GeoType.POINT, GeoDefinition.IntersectPoint(o1.id, o2.id, requestedIdx, pts.getOrNull(requestedIdx)), assignedName, cmdTxt(), false, null)
                    } else {
                        val count = max(1, pts.size)
                        val created = (0 until count).map { idx ->
                            makeObj(GeoType.POINT, GeoDefinition.IntersectPoint(o1.id, o2.id, idx, pts.getOrNull(idx)), if (idx == 0) assignedName else null, cmdTxt(), false)
                        }
                        withAux(created)
                    }
                } else CommandResult(error = "Intersect requires 2 objects")
            }

            "perpendicularline", "perpendicular" -> {
                val p = obj(0); val l = obj(1)
                if (p != null && l != null) commitSingle(GeoType.LINE, GeoDefinition.PerpendicularLine(p.id, l.id), assignedName, cmdTxt(), false, null)
                else CommandResult(error = "PerpendicularLine requires point and line")
            }

            "parallel", "parallelline" -> {
                val p = obj(0); val l = obj(1)
                if (p != null && l != null) commitSingle(GeoType.LINE, GeoDefinition.ParallelLine(p.id, l.id), assignedName, cmdTxt(), false, null)
                else CommandResult(error = "Parallel requires point and line")
            }

            "perpendicularbisector" -> {
                val o1 = obj(0); val o2 = obj(1)
                when {
                    o1 != null && o2 != null -> commitSingle(GeoType.LINE, GeoDefinition.PerpendicularBisectorPoints(o1.id, o2.id), assignedName, cmdTxt(), false, null)
                    o1 != null -> commitSingle(GeoType.LINE, GeoDefinition.PerpendicularBisectorSegment(o1.id), assignedName, cmdTxt(), false, null)
                    else -> CommandResult(error = "PerpendicularBisector requires 2 points or segment")
                }
            }

            "anglebisector" -> {
                val o1 = obj(0); val o2 = obj(1); val o3 = obj(2)
                when {
                    o1 != null && o2 != null && o3 != null -> commitSingle(GeoType.LINE, GeoDefinition.AngleBisectorPoints(o1.id, o2.id, o3.id), assignedName, cmdTxt(), false, null)
                    o1 != null && o2 != null -> withAux(listOf(
                        makeObj(GeoType.LINE, GeoDefinition.AngleBisectorLines(o1.id, o2.id, 0), assignedName, cmdTxt(), false),
                        makeObj(GeoType.LINE, GeoDefinition.AngleBisectorLines(o1.id, o2.id, 1), null, cmdTxt(), false)
                    ))
                    else -> CommandResult(error = "AngleBisector requires 3 points or 2 lines")
                }
            }

            "tangent" -> {
                val o1 = obj(0); val o2 = obj(1)
                val x0Num = if (o1 == null) num(0) else null
                val lineTypes = setOf(GeoType.LINE, GeoType.SEGMENT, GeoType.RAY, GeoType.VECTOR)
                val conicTypes = setOf(GeoType.CIRCLE, GeoType.CONIC)
                if (x0Num != null && o2?.evaluated is EvaluatedValue.FunctionVal) {
                    // Tangent(x-value, Function) — classic GeoGebra syntax!
                    val expr = (o2.evaluated as EvaluatedValue.FunctionVal).expression
                    val y0 = ExpressionParser.evaluate(expr, varsProvider() + ("x" to x0Num), lookupProvider())
                    val pt = makeObj(GeoType.POINT, GeoDefinition.FreePoint(x0Num, y0), null, "($x0Num, f($x0Num))", false)
                        .let { it.copy(style = it.style.copy(auxiliary = true)) }
                    auxCreated.add(pt)
                    commitSingle(GeoType.LINE, GeoDefinition.TangentPointConic(pt.id, o2.id, 0), assignedName, cmdTxt(), false, null)
                } else if (o1 != null && o2 != null) {
                    when {
                        o1.type == GeoType.CIRCLE && o2.type == GeoType.CIRCLE -> {
                            val c1 = o1.evaluated as? EvaluatedValue.CircleVal
                            val c2 = o2.evaluated as? EvaluatedValue.CircleVal
                            val count = if (c1 != null && c2 != null) GeometryMath.commonTangentsTwoCircles(c1, c2).size else 4
                            if (count == 0) CommandResult(message = "No real common tangents between ${o1.name} and ${o2.name}")
                            else withAux((0 until count).map { i -> makeObj(GeoType.LINE, GeoDefinition.TangentTwoCircles(o1.id, o2.id, i), if (i == 0) assignedName else null, cmdTxt(), false) })
                        }
                        o1.type in lineTypes && o2.type in conicTypes -> {
                            val line = GeometryMath.asInfiniteLine(o1.evaluated)
                            val count = when (val cev = o2.evaluated) {
                                is EvaluatedValue.CircleVal -> if (line != null) GeometryMath.tangentsParallelToLineCircle(line, cev).size else 2
                                is EvaluatedValue.ConicVal -> if (line != null) GeometryMath.tangentsParallelToLineConic(line, cev).size else 2
                                else -> 2
                            }.coerceAtLeast(1)
                            withAux((0 until count).map { i -> makeObj(GeoType.LINE, GeoDefinition.TangentLineConic(o1.id, o2.id, i), if (i == 0) assignedName else null, cmdTxt(), false) })
                        }
                        o2.type in lineTypes && o1.type in conicTypes -> {
                            val line = GeometryMath.asInfiniteLine(o2.evaluated)
                            val count = when (val cev = o1.evaluated) {
                                is EvaluatedValue.CircleVal -> if (line != null) GeometryMath.tangentsParallelToLineCircle(line, cev).size else 2
                                is EvaluatedValue.ConicVal -> if (line != null) GeometryMath.tangentsParallelToLineConic(line, cev).size else 2
                                else -> 2
                            }.coerceAtLeast(1)
                            withAux((0 until count).map { i -> makeObj(GeoType.LINE, GeoDefinition.TangentLineConic(o2.id, o1.id, i), if (i == 0) assignedName else null, cmdTxt(), false) })
                        }
                        o1.type == GeoType.POINT && o2.type == GeoType.FUNCTION -> {
                            commitSingle(GeoType.LINE, GeoDefinition.TangentPointConic(o1.id, o2.id, 0), assignedName, cmdTxt(), false, null)
                        }
                        o2.type == GeoType.POINT && o1.type == GeoType.FUNCTION -> {
                            commitSingle(GeoType.LINE, GeoDefinition.TangentPointConic(o2.id, o1.id, 0), assignedName, cmdTxt(), false, null)
                        }
                        else -> {
                            val (ptObj, conicObj) = if (o1.type == GeoType.POINT) o1 to o2 else o2 to o1
                            val pPos = (ptObj.evaluated as? EvaluatedValue.PointVal)?.pos
                            val count = if (pPos != null) {
                                when (val cev = conicObj.evaluated) {
                                    is EvaluatedValue.CircleVal -> GeometryMath.tangentsPointToCircle(pPos, cev).size
                                    is EvaluatedValue.ConicVal -> GeometryMath.tangentsPointToConic(pPos, cev).size
                                    else -> 2
                                }
                            } else 2
                            if (count == 0) CommandResult(message = "No real tangents from ${ptObj.name} to ${conicObj.name}")
                            else withAux((0 until count).map { i -> makeObj(GeoType.LINE, GeoDefinition.TangentPointConic(ptObj.id, conicObj.id, i), if (i == 0) assignedName else null, cmdTxt(), false) })
                        }
                    }
                } else CommandResult(error = "Tangent requires (Point/Line, Conic/Function), (x-Value, Function), or (Circle, Circle)")
            }

            "polar", "diameter" -> {
                val o1 = obj(0); val o2 = obj(1)
                if (o1 != null && o2 != null) {
                    val def = if (o1.type == GeoType.POINT && cmd.lowercase() == "polar") {
                        GeoDefinition.PolarLine(o1.id, o2.id)
                    } else GeoDefinition.DiameterLine(o1.id, o2.id)
                    commitSingle(GeoType.LINE, def, assignedName, cmdTxt(), false, null)
                } else CommandResult(error = "$cmd requires point/line and conic")
            }

            "fitline" -> {
                val pts = collectPointArgs()
                if (pts.size >= 2) commitSingle(GeoType.LINE, GeoDefinition.BestFitLineDef(pts.map { it.id }), assignedName, cmdTxt(), false, null)
                else CommandResult(error = "FitLine requires at least 2 points")
            }

            "fitpoly" -> {
                val pts = collectPointArgs().mapNotNull { (it.evaluated as? EvaluatedValue.PointVal)?.pos }
                val deg = num(args.lastIndex)?.roundToInt()?.coerceIn(1, 6) ?: 2
                if (pts.size > deg) {
                    val polyExpr = fitPolynomialExpression(pts, deg)
                        ?: return CommandResult(error = "Could not fit degree $deg polynomial")
                    commitSingle(GeoType.FUNCTION, GeoDefinition.FunctionDef(polyExpr), assignedName, cmdTxt(), false, null)
                } else CommandResult(error = "FitPoly({Points}, degree) requires more points than degree")
            }

            "polynomial" -> {
                val pts = collectPointArgs().mapNotNull { (it.evaluated as? EvaluatedValue.PointVal)?.pos }
                if (pts.size >= 2) {
                    val expr = lagrangePolynomialExpression(pts)
                    commitSingle(GeoType.FUNCTION, GeoDefinition.FunctionDef(expr), assignedName, cmdTxt(), false, null)
                } else if (args.size == 1 && obj(0)?.evaluated is EvaluatedValue.FunctionVal) {
                    val expr = (obj(0)!!.evaluated as EvaluatedValue.FunctionVal).expression
                    commitSingle(GeoType.FUNCTION, GeoDefinition.FunctionDef(expr), assignedName, cmdTxt(), false, null)
                } else CommandResult(error = "Polynomial requires at least 2 points or a function")
            }

            "locus" -> {
                val dep = obj(0); val drv = obj(1)
                if (dep != null && drv != null) commitSingle(GeoType.LOCUS, GeoDefinition.LocusDef(dep.id, drv.id), assignedName, cmdTxt(), false, null)
                else CommandResult(error = "Locus requires dependent point and driver point")
            }

            // ---- Functions & Calculus ----
            "function" -> {
                if (args.size >= 3) {
                    val expr = args[0].trim()
                    val startX = args[1].trim()
                    val endX = args[2].trim()
                    val boundedExpr = "if(x >= ($startX) && x <= ($endX), ($expr), 0/0)"
                    commitSingle(GeoType.FUNCTION, GeoDefinition.FunctionDef(boundedExpr), assignedName, cmdTxt(), false, null)
                } else CommandResult(error = "Function(expr, startX, endX) requires 3 arguments")
            }

            "derivative", "nderivative" -> {
                val target = obj(0)
                val order = num(1)?.roundToInt()?.coerceIn(1, 4) ?: 1
                if (target?.evaluated is EvaluatedValue.FunctionVal) {
                    val defName = assignedName ?: "${target.name}${"'".repeat(order)}"
                    val derivExpr = "__deriv(${target.name}, $order, x)"
                    commitSingle(GeoType.FUNCTION, GeoDefinition.FunctionDef(derivExpr), defName, cmdTxt(), false, null)
                } else if (args.isNotEmpty() && Regex("\\bx\\b").containsMatchIn(args[0])) {
                    val h = 1e-4
                    val expr = args[0].trim()
                    val plus = expr.replace(Regex("\\bx\\b"), "(x+$h)")
                    val minus = expr.replace(Regex("\\bx\\b"), "(x-$h)")
                    commitSingle(GeoType.FUNCTION, GeoDefinition.FunctionDef("(($plus)-($minus))/(2*$h)"), assignedName, cmdTxt(), false, null)
                } else CommandResult(error = "Derivative requires a function or expression in x")
            }

            "curve" -> {
                if (args.size >= 5) {
                    val xExpr = args[0].trim()
                    val yExpr = args[1].trim()
                    val paramVar = args[2].trim().ifBlank { "t" }
                    val tMinExpr = args[3].trim()
                    val tMaxExpr = args[4].trim()
                    commitSingle(
                        GeoType.PARAMETRIC_CURVE,
                        GeoDefinition.ParametricCurveDef(xExpr, yExpr, paramVar, tMinExpr, tMaxExpr),
                        assignedName,
                        cmdTxt(),
                        false,
                        null
                    )
                } else CommandResult(error = "Curve(x(t), y(t), t, tMin, tMax) requires 5 arguments")
            }

            "integral", "nintegral" -> {
                val target = obj(0)
                val fExpr = (target?.evaluated as? EvaluatedValue.FunctionVal)?.expression
                    ?: args.getOrNull(0)?.takeIf { Regex("\\bx\\b").containsMatchIn(it) }
                if (fExpr == null) return CommandResult(error = "Integral requires a function")
                if (args.size >= 3) {
                    val a = num(1); val b = num(2)
                    if (a != null && b != null) {
                        val areaVal = ExpressionParser.integrate(fExpr, a, b, varsProvider(), objectLookup = lookupProvider())
                        commitSingle(
                            GeoType.INTEGRAL,
                            GeoDefinition.IntegralRegionDef(
                                func1Id = target?.id,
                                func1Expr = fExpr,
                                aExpr = args[1].trim(),
                                bExpr = args[2].trim()
                            ),
                            assignedName,
                            cmdTxt(),
                            false,
                            "Integral = ${GeometryMath.formatNumber(areaVal, prefs)}"
                        )
                    } else CommandResult(error = "Integral(f, a, b) requires numeric bounds")
                } else if (target != null) {
                    commitSingle(GeoType.FUNCTION, GeoDefinition.FunctionDef("__integ(${target.name}, x)"), assignedName, cmdTxt(), false, null)
                } else CommandResult(error = "Integral(f) or Integral(f, a, b)")
            }

            "integralbetween" -> {
                if (args.size < 4) return CommandResult(error = "IntegralBetween(f, g, a, b) requires 4 arguments")
                val f1Obj = obj(0)
                val f2Obj = obj(1)
                val f1Expr = (f1Obj?.evaluated as? EvaluatedValue.FunctionVal)?.expression
                    ?: args[0].trim().takeIf { Regex("\\bx\\b").containsMatchIn(it) }
                val f2Expr = (f2Obj?.evaluated as? EvaluatedValue.FunctionVal)?.expression
                    ?: args[1].trim().takeIf { Regex("\\bx\\b").containsMatchIn(it) }
                if (f1Expr == null || f2Expr == null) return CommandResult(error = "IntegralBetween requires two functions")
                val a = num(2); val b = num(3)
                if (a != null && b != null) {
                    commitSingle(
                        GeoType.INTEGRAL,
                        GeoDefinition.IntegralRegionDef(
                            func1Id = f1Obj?.id,
                            func1Expr = f1Expr,
                            func2Id = f2Obj?.id,
                            func2Expr = f2Expr,
                            aExpr = args[2].trim(),
                            bExpr = args[3].trim()
                        ),
                        assignedName,
                        cmdTxt(),
                        false,
                        null
                    )
                } else CommandResult(error = "IntegralBetween(f, g, a, b) requires numeric bounds")
            }

            "extremum" -> {
                val f = obj(0)
                if (f?.evaluated is EvaluatedValue.FunctionVal) {
                    val ex = ExpressionParser.findExtrema((f.evaluated as EvaluatedValue.FunctionVal).expression, xMin, xMax, varsProvider(), objectLookup = lookupProvider())
                    if (ex.isEmpty()) CommandResult(message = "No local extrema found in view")
                    else withAux(ex.indices.map { i -> makeObj(GeoType.POINT, GeoDefinition.ExtremumPoint(f.id, i), if (i == 0) assignedName else null, cmdTxt(), false) })
                } else CommandResult(error = "Extremum requires a function")
            }

            "roots", "root", "zero" -> {
                val f = obj(0)
                if (f?.evaluated is EvaluatedValue.FunctionVal) {
                    val lo = num(1) ?: xMin
                    val hi = num(2) ?: xMax
                    val rs = ExpressionParser.findRoots((f.evaluated as EvaluatedValue.FunctionVal).expression, min(lo, hi), max(lo, hi), varsProvider(), objectLookup = lookupProvider())
                    if (rs.isEmpty()) CommandResult(message = "No roots found in [${GeometryMath.formatNumber(lo, prefs)}, ${GeometryMath.formatNumber(hi, prefs)}]")
                    else withAux(rs.indices.map { i -> makeObj(GeoType.POINT, GeoDefinition.RootPoint(f.id, i), if (i == 0) assignedName else null, cmdTxt(), false) })
                } else CommandResult(error = "Roots requires a function")
            }

            "solve", "nsolve" -> {
                val eq = args.getOrNull(0)?.trim() ?: return CommandResult(error = "Solve requires an equation in x")
                val diff = if (eq.contains("=")) {
                    val idx = findTopLevelEquals(eq)
                    "(${eq.substring(0, idx)}) - (${eq.substring(idx + 1)})"
                } else eq
                val roots = ExpressionParser.findRoots(diff, min(-20.0, xMin), max(20.0, xMax), varsProvider(), samples = 800, objectLookup = lookupProvider())
                if (roots.isEmpty()) {
                    CommandResult(message = "No real solutions found in view")
                } else if (roots.size == 1) {
                    commitSingle(GeoType.NUMBER, GeoDefinition.NumberDef(roots[0].toString()), assignedName, cmdTxt(), false, "x = ${GeometryMath.formatNumber(roots[0], prefs)}")
                } else {
                    val numObjs = roots.mapIndexed { idx, r ->
                        makeObj(GeoType.NUMBER, GeoDefinition.NumberDef(r.toString()), if (idx == 0) assignedName else null, "x = ${GeometryMath.formatNumber(r, prefs)}", false)
                    }
                    withAux(numObjs, "Solutions: ${roots.joinToString { GeometryMath.formatNumber(it, prefs) }}")
                }
            }

            "if" -> {
                val expr = "if(${args.joinToString(",")})"
                if (Regex("\\bx\\b").containsMatchIn(expr)) {
                    commitSingle(GeoType.FUNCTION, GeoDefinition.FunctionDef(expr), assignedName, cmdTxt(), false, null)
                } else {
                    val v = ExpressionParser.evaluate(expr, varsProvider(), lookupProvider())
                    if (v.isFinite()) commitSingle(GeoType.NUMBER, GeoDefinition.NumberDef(expr), assignedName, cmdTxt(), false, null)
                    else CommandResult(error = "Invalid If expression")
                }
            }

            // ---- Measure & Relations ----
            "angle" -> {
                val o1 = obj(0); val o2 = obj(1); val o3 = obj(2)
                when {
                    o1 != null && o2 != null && o3 != null -> commitSingle(GeoType.ANGLE, GeoDefinition.AngleThreePoints(o1.id, o2.id, o3.id), assignedName, cmdTxt(), false, null)
                    o1 != null && o2 != null -> commitSingle(GeoType.ANGLE, GeoDefinition.AngleTwoLines(o1.id, o2.id), assignedName, cmdTxt(), false, null)
                    o1 != null && o1.type == GeoType.POLYGON -> {
                        val vIds = (o1.definition as? GeoDefinition.PolygonDef)?.vertexIds
                            ?: (o1.definition as? GeoDefinition.VectorPolygonDef)?.vertexIds
                            ?: emptyList()
                        if (vIds.size >= 3) {
                            val angles = vIds.indices.map { i ->
                                val prev = vIds[(i - 1 + vIds.size) % vIds.size]
                                val cur = vIds[i]
                                val next = vIds[(i + 1) % vIds.size]
                                makeObj(GeoType.ANGLE, GeoDefinition.AngleThreePoints(next, cur, prev), if (i == 0) assignedName else null, cmdTxt(), false)
                            }
                            withAux(angles)
                        } else CommandResult(error = "Polygon has fewer than 3 vertices")
                    }
                    else -> CommandResult(error = "Angle requires 3 points, 2 lines, or a polygon")
                }
            }

            "distance" -> {
                val o1 = obj(0); val o2 = obj(1)
                if (o1 != null) commitSingle(GeoType.TEXT, GeoDefinition.DistanceMeasure(o1.id, o2?.id, viewCenter), assignedName, cmdTxt(), false, null)
                else CommandResult(error = "Distance requires object(s)")
            }

            "length" -> {
                val o1 = obj(0) ?: return CommandResult(error = "Length requires a segment, vector, arc, or list")
                val v = lookupProvider()("length", o1.name)
                    ?: return CommandResult(error = "Length not defined for ${o1.name}")
                commitSingle(GeoType.NUMBER, GeoDefinition.NumberDef("Length(${o1.name})"), assignedName, cmdTxt(), false, "Length = ${GeometryMath.formatNumber(v, prefs)}")
            }

            "perimeter", "circumference" -> {
                val o1 = obj(0) ?: return CommandResult(error = "$cmd requires a polygon or circle")
                val v = lookupProvider()("perimeter", o1.name)
                    ?: return CommandResult(error = "$cmd not defined for ${o1.name}")
                commitSingle(GeoType.NUMBER, GeoDefinition.NumberDef("Perimeter(${o1.name})"), assignedName, cmdTxt(), false, "$cmd = ${GeometryMath.formatNumber(v, prefs)}")
            }

            "radius" -> {
                val o1 = obj(0) ?: return CommandResult(error = "Radius requires a circle")
                val v = lookupProvider()("radius", o1.name)
                    ?: return CommandResult(error = "Radius not defined for ${o1.name}")
                commitSingle(GeoType.NUMBER, GeoDefinition.NumberDef("Radius(${o1.name})"), assignedName, cmdTxt(), false, "Radius = ${GeometryMath.formatNumber(v, prefs)}")
            }

            "area" -> {
                if (args.size >= 3) {
                    val pts = collectPointArgs().mapNotNull { (it.evaluated as? EvaluatedValue.PointVal)?.pos }
                    if (pts.size >= 3) {
                        var sum = 0.0
                        for (i in pts.indices) {
                            val a = pts[i]; val b = pts[(i + 1) % pts.size]
                            sum += a.x * b.y - b.x * a.y
                        }
                        val area = abs(sum) * 0.5
                        return commitSingle(GeoType.NUMBER, GeoDefinition.NumberDef(area.toString()), assignedName, cmdTxt(), false, "Area = ${GeometryMath.formatNumber(area, prefs)}")
                    }
                }
                val o1 = obj(0)
                if (o1 != null) commitSingle(GeoType.TEXT, GeoDefinition.AreaMeasure(o1.id, viewCenter), assignedName, cmdTxt(), false, null)
                else CommandResult(error = "Area requires polygon, circle, conic, or 3+ points")
            }

            "slope" -> {
                val o1 = obj(0)
                if (o1 != null) commitSingle(GeoType.SLOPE, GeoDefinition.SlopeDef(o1.id), assignedName, cmdTxt(), false, null)
                else CommandResult(error = "Slope requires line, segment, or ray")
            }

            "relation" -> {
                val o1 = obj(0); val o2 = obj(1)
                if (o1 != null && o2 != null) {
                    val findings = GeometryMath.analyzeRelation(o1, o2, prefs)
                    CommandResult(message = findings.joinToString(" • "))
                } else CommandResult(error = "Relation requires 2 objects")
            }

            // ---- Transformations ----
            "reflect" -> {
                val src = obj(0); val ref = obj(1)
                if (src != null && ref != null) {
                    val def = when (ref.type) {
                        GeoType.POINT -> GeoDefinition.ReflectAboutPoint(src.id, ref.id)
                        GeoType.CIRCLE -> GeoDefinition.ReflectAboutCircle(src.id, ref.id)
                        else -> GeoDefinition.ReflectAboutLine(src.id, ref.id)
                    }
                    commitSingle(src.type, def, assignedName ?: "${src.name}'", cmdTxt(), false, null)
                } else CommandResult(error = "Reflect requires source and mirror object")
            }

            "rotate" -> {
                val src = obj(0); val angleExpr = args.getOrNull(1)?.trim() ?: "45°"
                val center = if (args.size >= 3) obj(2) else {
                    val orig = makeObj(GeoType.POINT, GeoDefinition.FreePoint(0.0, 0.0), null, "(0, 0)", false)
                        .let { it.copy(style = it.style.copy(auxiliary = true, showObject = false)) }
                    auxCreated.add(orig)
                    orig
                }
                if (src != null && center != null) {
                    commitSingle(src.type, GeoDefinition.RotateAroundPoint(src.id, center.id, angleExpr, true), assignedName ?: "${src.name}'", cmdTxt(), false, null)
                } else CommandResult(error = "Rotate(Object, Angle [, Center])")
            }

            "translate" -> {
                val src = obj(0); val vec = obj(1)
                if (src != null && vec != null) {
                    commitSingle(src.type, GeoDefinition.TranslateByVector(src.id, vec.id), assignedName ?: "${src.name}'", cmdTxt(), false, null)
                } else CommandResult(error = "Translate requires object and vector")
            }

            "dilate" -> {
                val src = obj(0); val factor = args.getOrNull(1)?.trim() ?: "2"
                val center = if (args.size >= 3) obj(2) else {
                    val orig = makeObj(GeoType.POINT, GeoDefinition.FreePoint(0.0, 0.0), null, "(0, 0)", false)
                        .let { it.copy(style = it.style.copy(auxiliary = true, showObject = false)) }
                    auxCreated.add(orig)
                    orig
                }
                if (src != null && center != null) {
                    commitSingle(src.type, GeoDefinition.DilateFromPoint(src.id, center.id, factor), assignedName ?: "${src.name}'", cmdTxt(), false, null)
                } else CommandResult(error = "Dilate(Object, Factor [, Center])")
            }

            // ---- Sequences, Lists & Statistics ----
            "sequence" -> {
                if (args.size < 4) return CommandResult(error = "Sequence(expr, var, start, end [, step])")
                val exprTemplate = args[0].trim()
                val varName = args[1].trim()
                val startV = num(2) ?: return CommandResult(error = "Sequence start must be numeric")
                val endV = num(3) ?: return CommandResult(error = "Sequence end must be numeric")
                val stepV = (num(4) ?: if (endV >= startV) 1.0 else -1.0)
                if (abs(stepV) < 1e-9) return CommandResult(error = "Sequence step cannot be zero")

                val createdIds = mutableListOf<String>()
                var k = startV
                var count = 0
                val forward = stepV > 0
                while (count < 40 && ((forward && k <= endV + 1e-9) || (!forward && k >= endV - 1e-9))) {
                    val kText = if (abs(k - k.roundToInt()) < 1e-9) k.roundToInt().toString() else k.toString()
                    val substituted = exprTemplate.replace(Regex("\\b${Regex.escape(varName)}\\b"), "($kText)")
                    val subRes = executeInput(substituted, existingObjects, prefs, nextStep, viewCenter, xMin, xMax, customMacros)
                    if (subRes.error == null && subRes.newObjects.isNotEmpty()) {
                        val evalAll = GeoKernel.evaluateAll(existingObjects + subRes.newObjects, prefs, xMin, xMax)
                        val added = evalAll.takeLast(subRes.newObjects.size)
                        existingObjects.addAll(added)
                        auxCreated.addAll(added)
                        createdIds.add(added.last().id)
                    }
                    k += stepV
                    count++
                }
                commitSingle(GeoType.LIST, GeoDefinition.ObjectListDef(createdIds), assignedName, cmdTxt(), false, "Sequence created ${createdIds.size} items")
            }

            "sum" -> {
                val vals = collectNumericList()
                if (vals.isEmpty()) CommandResult(error = "Sum requires numbers or a list")
                else commitSingle(GeoType.NUMBER, GeoDefinition.NumberDef(vals.sum().toString()), assignedName, cmdTxt(), false, null)
            }
            "product" -> {
                val vals = collectNumericList()
                if (vals.isEmpty()) CommandResult(error = "Product requires numbers or a list")
                else commitSingle(GeoType.NUMBER, GeoDefinition.NumberDef(vals.fold(1.0) { acc, v -> acc * v }.toString()), assignedName, cmdTxt(), false, null)
            }
            "mean" -> {
                val vals = collectNumericList()
                if (vals.isEmpty()) CommandResult(error = "Mean requires numbers or a list")
                else commitSingle(GeoType.NUMBER, GeoDefinition.NumberDef((vals.sum() / vals.size).toString()), assignedName, cmdTxt(), false, null)
            }
            "median" -> {
                val vals = collectNumericList().sorted()
                if (vals.isEmpty()) CommandResult(error = "Median requires numbers or a list")
                else {
                    val m = if (vals.size % 2 == 1) vals[vals.size / 2] else 0.5 * (vals[vals.size / 2 - 1] + vals[vals.size / 2])
                    commitSingle(GeoType.NUMBER, GeoDefinition.NumberDef(m.toString()), assignedName, cmdTxt(), false, null)
                }
            }
            "variance", "sd" -> {
                val vals = collectNumericList()
                if (vals.isEmpty()) CommandResult(error = "$cmd requires numbers or a list")
                else {
                    val mean = vals.sum() / vals.size
                    val variance = vals.sumOf { (it - mean).pow(2) } / vals.size
                    val out = if (cmd.equals("sd", ignoreCase = true)) sqrt(variance) else variance
                    commitSingle(GeoType.NUMBER, GeoDefinition.NumberDef(out.toString()), assignedName, cmdTxt(), false, null)
                }
            }
            "min", "max" -> {
                val vals = collectNumericList()
                if (vals.isEmpty()) CommandResult(error = "$cmd requires numbers or a list")
                else {
                    val out = if (cmd.equals("min", ignoreCase = true)) vals.min() else vals.max()
                    commitSingle(GeoType.NUMBER, GeoDefinition.NumberDef(out.toString()), assignedName, cmdTxt(), false, null)
                }
            }
            "element", "first", "last" -> {
                val listObj = obj(0)
                val ids = (listObj?.evaluated as? EvaluatedValue.ListVal)?.itemIds
                    ?: return CommandResult(error = "$cmd requires a list")
                val targetId = when (cmd.lowercase()) {
                    "first" -> ids.firstOrNull()
                    "last" -> ids.lastOrNull()
                    else -> {
                        val pos = (num(1)?.roundToInt() ?: 1) - 1
                        ids.getOrNull(pos)
                    }
                } ?: return CommandResult(error = "List index out of bounds")
                val item = existingObjects.find { it.id == targetId } ?: return CommandResult(error = "Item not found")
                when (val ev = item.evaluated) {
                    is EvaluatedValue.PointVal -> commitSingle(GeoType.POINT, GeoDefinition.FreePoint(ev.pos.x, ev.pos.y), assignedName, cmdTxt(), false, null)
                    is EvaluatedValue.NumberVal -> commitSingle(GeoType.NUMBER, GeoDefinition.NumberDef(ev.value.toString()), assignedName, cmdTxt(), false, null)
                    else -> CommandResult(message = "${cmd}(${listObj.name}) = ${item.name}")
                }
            }

            // ---- Number Theory (also available directly in ExpressionParser) ----
            "gcd", "lcm", "mod", "ncr", "binomialcoefficient", "npr", "factorial", "isprime", "randombetween" -> {
                val expr = "$cmd(${args.joinToString(",")})"
                val v = ExpressionParser.evaluate(expr, varsProvider(), lookupProvider())
                if (v.isFinite()) commitSingle(GeoType.NUMBER, GeoDefinition.NumberDef(expr), assignedName, cmdTxt(), false, null)
                else CommandResult(error = "Invalid arguments for $cmd")
            }

            // ---- Controls & Scripting ----
            "slider" -> {
                val minV = num(0) ?: -5.0; val maxV = num(1) ?: 5.0; val inc = num(2) ?: 0.1
                val initVal = ((minV + maxV) * 0.5).coerceIn(minV, maxV)
                commitSingle(GeoType.SLIDER, GeoDefinition.SliderDef(initVal, minV, maxV, inc), assignedName, cmdTxt(), false, null)
            }

            "text", "formulatext" -> {
                val rawArg = args.getOrNull(0)?.trim() ?: ""
                val isLatex = cmd.equals("formulatext", ignoreCase = true)
                val targetObj = existingObjects.find { it.name == rawArg }
                val template = if (targetObj != null) "$${targetObj.name}$" else rawArg.removeSurrounding("\"")
                val anchor = (obj(1)?.evaluated as? EvaluatedValue.PointVal)?.pos ?: viewCenter
                commitSingle(GeoType.TEXT, GeoDefinition.TextDef(template, anchor, isLatex = isLatex), assignedName, cmdTxt(), false, null)
            }

            "checkbox" -> {
                val caption = args.getOrNull(0)?.trim()?.removeSurrounding("\"") ?: "Show"
                val bound = if (args.size >= 2) {
                    val second = args[1].trim().removeSurrounding("{", "}")
                    splitArgs(second).mapNotNull { existingObjects.find { o -> o.name == it.trim() }?.id }
                } else emptyList()
                commitSingle(GeoType.BOOLEAN, GeoDefinition.CheckBoxDef(caption, true, bound), assignedName, cmdTxt(), false, null)
            }

            "button" -> {
                val caption = args.getOrNull(0)?.trim()?.removeSurrounding("\"") ?: "Button"
                commitSingle(GeoType.BUTTON, GeoDefinition.ButtonDef(caption, ""), assignedName, cmdTxt(), false, null)
            }

            "inputbox" -> {
                val linked = obj(0) ?: return CommandResult(error = "InputBox requires a linked object")
                commitSingle(GeoType.INPUT_BOX, GeoDefinition.InputBoxDef(linked.name, linked.id), assignedName, cmdTxt(), false, null)
            }

            "setvalue" -> {
                val target = obj(0) ?: return CommandResult(error = "SetValue: object not found")
                val valStr = args.getOrNull(1)?.trim() ?: return CommandResult(error = "SetValue: missing value")
                val vNum = ExpressionParser.evaluate(valStr, varsProvider(), lookupProvider())
                val updated = existingObjects.map { o ->
                    if (o.id != target.id) o else when (val d = o.definition) {
                        is GeoDefinition.SliderDef -> if (vNum.isFinite()) o.copy(definition = d.copy(value = vNum.coerceIn(d.min, d.max))) else o
                        is GeoDefinition.CheckBoxDef -> o.copy(definition = d.copy(checked = valStr.equals("true", true) || vNum == 1.0))
                        is GeoDefinition.NumberDef -> o.copy(definition = d.copy(expression = valStr))
                        is GeoDefinition.FunctionDef -> o.copy(definition = d.copy(expression = valStr))
                        else -> o
                    }
                }
                CommandResult(updatedObjects = updated, message = "Updated ${target.name}")
            }

            "setcolor" -> {
                val target = obj(0) ?: return CommandResult(error = "SetColor: object not found")
                val argb = if (args.size >= 4) {
                    val r = ((num(1) ?: 0.0).coerceIn(0.0, 1.0) * 255).roundToInt()
                    val g = ((num(2) ?: 0.0).coerceIn(0.0, 1.0) * 255).roundToInt()
                    val b = ((num(3) ?: 0.0).coerceIn(0.0, 1.0) * 255).roundToInt()
                    (0xFFL shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
                } else {
                    namedColorArgb(args.getOrNull(1)?.trim()?.removeSurrounding("\"") ?: "")
                        ?: return CommandResult(error = "Unknown color name")
                }
                val updated = existingObjects.map { if (it.id == target.id) it.copy(style = it.style.copy(colorArgb = argb)) else it }
                CommandResult(updatedObjects = updated, message = "Changed color of ${target.name}")
            }

            "setcaption" -> {
                val target = obj(0) ?: return CommandResult(error = "SetCaption: object not found")
                val cap = args.getOrNull(1)?.trim()?.removeSurrounding("\"") ?: ""
                val updated = existingObjects.map { if (it.id == target.id) it.copy(caption = cap, style = it.style.copy(labelMode = LabelMode.CAPTION, showLabel = true)) else it }
                CommandResult(updatedObjects = updated, message = "Updated caption of ${target.name}")
            }

            "setpointsize" -> {
                val target = obj(0) ?: return CommandResult(error = "SetPointSize: object not found")
                val sz = (num(1)?.roundToInt() ?: 5).coerceIn(1, 9)
                val updated = existingObjects.map { if (it.id == target.id) it.copy(style = it.style.copy(pointSize = sz)) else it }
                CommandResult(updatedObjects = updated)
            }

            "setlinethickness" -> {
                val target = obj(0) ?: return CommandResult(error = "SetLineThickness: object not found")
                val th = (num(1)?.roundToInt() ?: 3).coerceIn(1, 13)
                val updated = existingObjects.map { if (it.id == target.id) it.copy(style = it.style.copy(lineThickness = th)) else it }
                CommandResult(updatedObjects = updated)
            }

            "setfilling" -> {
                val target = obj(0) ?: return CommandResult(error = "SetFilling: object not found")
                val op = (num(1) ?: 0.15).coerceIn(0.0, 1.0).toFloat()
                val updated = existingObjects.map { if (it.id == target.id) it.copy(style = it.style.copy(fillOpacity = op)) else it }
                CommandResult(updatedObjects = updated)
            }

            "showlabel" -> {
                val target = obj(0) ?: return CommandResult(error = "ShowLabel: object not found")
                val show = args.getOrNull(1)?.trim()?.equals("false", true) != true
                val updated = existingObjects.map { if (it.id == target.id) it.copy(style = it.style.copy(showLabel = show)) else it }
                CommandResult(updatedObjects = updated)
            }

            "setvisibleinview" -> {
                val target = obj(0) ?: return CommandResult(error = "SetVisibleInView: object not found")
                val vis = args.lastOrNull()?.trim()?.equals("true", true) ?: true
                val updated = existingObjects.map { if (it.id == target.id) it.copy(style = it.style.copy(showObject = vis)) else it }
                CommandResult(updatedObjects = updated)
            }

            "startanimation" -> {
                val target = obj(0)
                val run = args.lastOrNull()?.trim()?.equals("false", true) != true
                val updated = existingObjects.map { o ->
                    if (target == null || o.id == target.id) {
                        when (val d = o.definition) {
                            is GeoDefinition.SliderDef -> o.copy(definition = d.copy(animating = run))
                            is GeoDefinition.PointOnObject -> o.copy(definition = d.copy(animating = run))
                            else -> o
                        }
                    } else o
                }
                CommandResult(updatedObjects = updated)
            }

            "rename" -> {
                val target = obj(0) ?: return CommandResult(error = "Rename: object not found")
                val newName = args.getOrNull(1)?.trim()?.removeSurrounding("\"") ?: return CommandResult(error = "Rename: missing new name")
                val updated = existingObjects.map { if (it.id == target.id) it.copy(name = newName) else it }
                CommandResult(updatedObjects = updated, message = "Renamed ${target.name} to $newName")
            }

            "delete" -> {
                val target = obj(0) ?: return CommandResult(error = "Delete: object not found")
                CommandResult(deletedIds = setOf(target.id), message = "Deleted ${target.name}")
            }

            else -> {
                // Check custom user macros!
                val macro = customMacros.find { it.commandName.equals(cmd, ignoreCase = true) }
                if (macro != null) {
                    val inObjs = args.mapNotNull { resolveObj(it) }
                    if (inObjs.size == macro.inputIds.size) {
                        val created = instantiateMacro(macro, inObjs.map { it.id }, existingObjects, prefs, nextStep)
                        withAux(created)
                    } else CommandResult(error = "${macro.commandName} requires ${macro.inputIds.size} inputs")
                } else null
            }
        }
    }

    private fun createRegularPolygon(
        p1: GeoObject,
        p2: GeoObject,
        n: Int,
        assignedName: String?,
        cmdText: String,
        auxCreated: MutableList<GeoObject>,
        makeObj: (GeoType, GeoDefinition, String?, String, Boolean) -> GeoObject
    ): CommandResult {
        val created = mutableListOf<GeoObject>()
        val vIds = mutableListOf(p1.id, p2.id)
        for (k in 2 until n) {
            val v = makeObj(GeoType.POINT, GeoDefinition.RegularPolygonVertex(p1.id, p2.id, n, k), null, "RegularPolygon vertex", false)
            created.add(v); vIds.add(v.id)
        }
        created.add(makeObj(GeoType.POLYGON, GeoDefinition.PolygonDef(vIds), assignedName, cmdText, false))
        return CommandResult(newObjects = auxCreated + created)
    }

    private fun lagrangePolynomialExpression(pts: List<Vec2>): String {
        val n = pts.size
        val coeffs = DoubleArray(n)
        for (i in 0 until n) {
            var basis = doubleArrayOf(1.0)
            var denom = 1.0
            for (j in 0 until n) {
                if (i == j) continue
                denom *= (pts[i].x - pts[j].x)
                val next = DoubleArray(basis.size + 1)
                for (k in basis.indices) {
                    next[k] -= basis[k] * pts[j].x
                    next[k + 1] += basis[k]
                }
                basis = next
            }
            if (abs(denom) > 1e-12) {
                val scale = pts[i].y / denom
                for (k in basis.indices) coeffs[k] += basis[k] * scale
            }
        }
        return polynomialCoeffsToExpr(coeffs)
    }

    private fun fitPolynomialExpression(pts: List<Vec2>, degree: Int): String? {
        val m = degree + 1
        val a = Array(m) { DoubleArray(m) }
        val b = DoubleArray(m)
        for (p in pts) {
            val xp = DoubleArray(2 * degree + 1) { k -> p.x.pow(k) }
            for (r in 0 until m) {
                b[r] += p.y * xp[r]
                for (c in 0 until m) a[r][c] += xp[r + c]
            }
        }
        val coeffs = solveLinearSystem(a, b) ?: return null
        return polynomialCoeffsToExpr(coeffs)
    }

    private fun solveLinearSystem(a: Array<DoubleArray>, b: DoubleArray): DoubleArray? {
        val n = b.size
        val aug = Array(n) { r -> DoubleArray(n + 1) { c -> if (c < n) a[r][c] else b[r] } }
        for (col in 0 until n) {
            var pivot = col
            for (r in col + 1 until n) if (abs(aug[r][col]) > abs(aug[pivot][col])) pivot = r
            if (abs(aug[pivot][col]) < 1e-12) return null
            val tmp = aug[col]; aug[col] = aug[pivot]; aug[pivot] = tmp
            val div = aug[col][col]
            for (c in col..n) aug[col][c] /= div
            for (r in 0 until n) {
                if (r == col) continue
                val f = aug[r][col]
                for (c in col..n) aug[r][c] -= f * aug[col][c]
            }
        }
        return DoubleArray(n) { aug[it][n] }
    }

    private fun polynomialCoeffsToExpr(coeffs: DoubleArray): String {
        val terms = mutableListOf<String>()
        for (p in coeffs.indices.reversed()) {
            val c = coeffs[p]
            if (abs(c) < 1e-8) continue
            val cStr = "%.6f".format(c).trimEnd('0').trimEnd('.')
            val term = when (p) {
                0 -> cStr
                1 -> "${cStr}*x"
                else -> "${cStr}*x^$p"
            }
            terms.add(term)
        }
        return if (terms.isEmpty()) "0" else terms.joinToString(" + ").replace("+ -", "- ")
    }

    private fun namedColorArgb(name: String): Long? = when (name.lowercase()) {
        "red" -> 0xFFD32F2F
        "blue" -> 0xFF1565C0
        "green" -> 0xFF2E7D32
        "black" -> 0xFF000000
        "white" -> 0xFFFFFFFF
        "orange" -> 0xFFEF6C00
        "purple", "violet" -> 0xFF6A1B9A
        "teal", "cyan" -> 0xFF00897B
        "brown" -> 0xFF993300
        "gray", "grey" -> 0xFF616161
        "pink", "magenta" -> 0xFFC2185B
        "yellow", "gold" -> 0xFFF9A825
        else -> null
    }

    fun instantiateMacro(
        macro: CustomMacroTool,
        providedInputIds: List<String>,
        existingObjects: List<GeoObject>,
        prefs: AppPreferences,
        nextStep: Int
    ): List<GeoObject> {
        val idMap = HashMap<String, String>()
        macro.inputIds.zip(providedInputIds).forEach { (orig, provided) -> idMap[orig] = provided }
        val names = existingObjects.map { it.name }.toMutableSet()
        val created = mutableListOf<GeoObject>()
        for (step in macro.stepDefinitions) {
            val newId = UUID.randomUUID().toString()
            idMap[step.originalId] = newId
            val remappedDef = remapDefinitionIds(step.definition, idMap)
            val inferredType = inferTypeFromDefinition(remappedDef)
            val name = GeoKernel.nextAutoName(inferredType, names)
            names.add(name)
            created.add(
                GeoObject(
                    id = newId,
                    name = name,
                    type = inferredType,
                    definition = remappedDef,
                    style = step.style.copy(showObject = step.isOutput, auxiliary = !step.isOutput),
                    constructionStep = nextStep,
                    commandText = "${macro.commandName}(...)"
                )
            )
        }
        return created
    }

    private fun remapDefinitionIds(def: GeoDefinition, map: Map<String, String>): GeoDefinition {
        fun r(id: String) = map[id] ?: id
        return when (def) {
            is GeoDefinition.MidpointTwoPoints -> def.copy(p1Id = r(def.p1Id), p2Id = r(def.p2Id))
            is GeoDefinition.CenterOfObject -> def.copy(objId = r(def.objId))
            is GeoDefinition.LineTwoPoints -> def.copy(p1Id = r(def.p1Id), p2Id = r(def.p2Id))
            is GeoDefinition.SegmentTwoPoints -> def.copy(p1Id = r(def.p1Id), p2Id = r(def.p2Id))
            is GeoDefinition.RayTwoPoints -> def.copy(startId = r(def.startId), throughId = r(def.throughId))
            is GeoDefinition.VectorTwoPoints -> def.copy(startId = r(def.startId), endId = r(def.endId))
            is GeoDefinition.PerpendicularLine -> def.copy(pointId = r(def.pointId), lineLikeId = r(def.lineLikeId))
            is GeoDefinition.ParallelLine -> def.copy(pointId = r(def.pointId), lineLikeId = r(def.lineLikeId))
            is GeoDefinition.PerpendicularBisectorPoints -> def.copy(p1Id = r(def.p1Id), p2Id = r(def.p2Id))
            is GeoDefinition.PerpendicularBisectorSegment -> def.copy(segId = r(def.segId))
            is GeoDefinition.AngleBisectorPoints -> def.copy(p1Id = r(def.p1Id), vertexId = r(def.vertexId), p2Id = r(def.p2Id))
            is GeoDefinition.CircleCenterPoint -> def.copy(centerId = r(def.centerId), throughId = r(def.throughId))
            is GeoDefinition.CircleThreePoints -> def.copy(p1Id = r(def.p1Id), p2Id = r(def.p2Id), p3Id = r(def.p3Id))
            is GeoDefinition.PolygonDef -> def.copy(vertexIds = def.vertexIds.map(::r))
            is GeoDefinition.IntersectPoint -> def.copy(obj1Id = r(def.obj1Id), obj2Id = r(def.obj2Id))
            is GeoDefinition.ReflectAboutLine -> def.copy(sourceId = r(def.sourceId), mirrorLineId = r(def.mirrorLineId))
            is GeoDefinition.ReflectAboutPoint -> def.copy(sourceId = r(def.sourceId), centerId = r(def.centerId))
            is GeoDefinition.RotateAroundPoint -> def.copy(sourceId = r(def.sourceId), centerId = r(def.centerId))
            is GeoDefinition.TranslateByVector -> def.copy(sourceId = r(def.sourceId), vectorId = r(def.vectorId))
            is GeoDefinition.DilateFromPoint -> def.copy(sourceId = r(def.sourceId), centerId = r(def.centerId))
            else -> def
        }
    }

    private fun inferTypeFromDefinition(def: GeoDefinition): GeoType = when (def) {
        is GeoDefinition.MidpointTwoPoints, is GeoDefinition.CenterOfObject, is GeoDefinition.IntersectPoint,
        is GeoDefinition.FreePoint, is GeoDefinition.PointOnObject -> GeoType.POINT
        is GeoDefinition.LineTwoPoints, is GeoDefinition.PerpendicularLine, is GeoDefinition.ParallelLine,
        is GeoDefinition.PerpendicularBisectorPoints, is GeoDefinition.PerpendicularBisectorSegment,
        is GeoDefinition.AngleBisectorPoints -> GeoType.LINE
        is GeoDefinition.SegmentTwoPoints -> GeoType.SEGMENT
        is GeoDefinition.RayTwoPoints -> GeoType.RAY
        is GeoDefinition.VectorTwoPoints -> GeoType.VECTOR
        is GeoDefinition.CircleCenterPoint, is GeoDefinition.CircleThreePoints -> GeoType.CIRCLE
        is GeoDefinition.PolygonDef -> GeoType.POLYGON
        else -> GeoType.LINE
    }

    private fun parseCoeff(s: String): Double? = when (s) {
        "", "+" -> 1.0
        "-" -> -1.0
        else -> s.toDoubleOrNull()
    }

    private fun splitArgs(str: String): List<String> {
        if (str.isBlank()) return emptyList()
        val out = mutableListOf<String>()
        var depth = 0
        var inQuotes = false
        val sb = StringBuilder()
        for (c in str) {
            when {
                c == '"' -> { inQuotes = !inQuotes; sb.append(c) }
                !inQuotes && (c == '(' || c == '{' || c == '[') -> { depth++; sb.append(c) }
                !inQuotes && (c == ')' || c == '}' || c == ']') -> { depth--; sb.append(c) }
                !inQuotes && c == ',' && depth == 0 -> { out.add(sb.toString().trim()); sb.clear() }
                else -> sb.append(c)
            }
        }
        if (sb.isNotBlank()) out.add(sb.toString().trim())
        return out
    }
}
