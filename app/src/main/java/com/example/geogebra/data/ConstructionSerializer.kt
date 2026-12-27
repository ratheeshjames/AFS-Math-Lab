package com.example.geogebra.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import com.example.geogebra.engine.ExpressionParser
import com.example.geogebra.engine.GeometryMath
import com.example.geogebra.model.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.*

/**
 * Local construction storage (.json / .ggb-schema) + PNG Bitmap & SVG vector exporter.
 */
object ConstructionSerializer {

    private const val DIR_NAME = "constructions"

    fun listSavedFiles(context: Context): List<String> {
        val dir = File(context.filesDir, DIR_NAME)
        if (!dir.exists()) return emptyList()
        return dir.listFiles()
            ?.filter { it.isFile && (it.name.endsWith(".json") || it.name.endsWith(".ggb.json")) }
            ?.sortedByDescending { it.lastModified() }
            ?.map { it.name }
            ?: emptyList()
    }

    fun saveConstructionLocal(context: Context, fileName: String, json: String): File {
        val dir = File(context.filesDir, DIR_NAME).apply { mkdirs() }
        val safeName = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            .let { if (it.endsWith(".json")) it else "$it.ggb.json" }
        val file = File(dir, safeName)
        file.writeText(json)
        return file
    }

    fun loadConstructionLocal(context: Context, fileName: String): String? {
        val file = File(File(context.filesDir, DIR_NAME), fileName)
        return if (file.exists()) file.readText() else null
    }

    fun serializeConstruction(
        objects: List<GeoObject>,
        viewCenter: Vec2,
        scaleX: Double,
        scaleY: Double
    ): String {
        val root = JSONObject()
        root.put("schema", "geogebra-classic5-android-v1")
        root.put("viewCenterX", viewCenter.x)
        root.put("viewCenterY", viewCenter.y)
        root.put("scaleX", scaleX)
        root.put("scaleY", scaleY)
        val arr = JSONArray()
        objects.forEach { o -> arr.put(serializeObject(o)) }
        root.put("objects", arr)
        return root.toString(2)
    }

    data class LoadedConstruction(
        val objects: List<GeoObject>,
        val viewCenter: Vec2,
        val scaleX: Double,
        val scaleY: Double
    )

    fun deserializeConstruction(json: String): LoadedConstruction? {
        return try {
            val root = JSONObject(json)
            val cx = root.optDouble("viewCenterX", 0.0)
            val cy = root.optDouble("viewCenterY", 0.0)
            val sx = root.optDouble("scaleX", 65.0)
            val sy = root.optDouble("scaleY", 65.0)
            val arr = root.optJSONArray("objects") ?: JSONArray()
            val list = mutableListOf<GeoObject>()
            for (i in 0 until arr.length()) {
                deserializeObject(arr.getJSONObject(i))?.let { list.add(it) }
            }
            LoadedConstruction(list, Vec2(cx, cy), sx, sy)
        } catch (_: Exception) {
            null
        }
    }

    private const val AUTOSAVE_FILE = "autosave_workspace.json"
    private const val AUTOSAVE_TMP_FILE = "autosave_workspace.json.tmp"

    data class AutosaveSession(
        val objects: List<GeoObject>,
        val viewCenter: Vec2,
        val scaleX: Double,
        val scaleY: Double,
        val currentFileName: String = "Untitled",
        val spreadsheetCells: Map<String, String> = emptyMap(),
        val inputBarHistory: List<String> = emptyList(),
        val algebraPaneFraction: Float = 0.28f,
        val companionPaneFraction: Float = 0.36f,
        val navStepVisible: Int = Int.MAX_VALUE,
        val savedAtEpochMs: Long = 0L
    )

    fun serializeAutosaveSession(session: AutosaveSession): String {
        val root = JSONObject()
        root.put("schema", "geogebra-classic5-autosave-v1")
        root.put("viewCenterX", session.viewCenter.x)
        root.put("viewCenterY", session.viewCenter.y)
        root.put("scaleX", session.scaleX)
        root.put("scaleY", session.scaleY)
        root.put("currentFileName", session.currentFileName)
        root.put("algebraPaneFraction", session.algebraPaneFraction.toDouble())
        root.put("companionPaneFraction", session.companionPaneFraction.toDouble())
        root.put("navStepVisible", session.navStepVisible)
        root.put("savedAtEpochMs", session.savedAtEpochMs)

        val cellsObj = JSONObject()
        session.spreadsheetCells.forEach { (k, v) -> cellsObj.put(k, v) }
        root.put("spreadsheetCells", cellsObj)

        val histArr = JSONArray()
        session.inputBarHistory.takeLast(40).forEach { histArr.put(it) }
        root.put("inputBarHistory", histArr)

        val arr = JSONArray()
        session.objects.forEach { o -> arr.put(serializeObject(o)) }
        root.put("objects", arr)
        return root.toString()
    }

    fun deserializeAutosaveSession(json: String): AutosaveSession? {
        return try {
            val root = JSONObject(json)
            val cx = root.optDouble("viewCenterX", 0.0).takeIf { it.isFinite() } ?: 0.0
            val cy = root.optDouble("viewCenterY", 0.0).takeIf { it.isFinite() } ?: 0.0
            val sx = root.optDouble("scaleX", 58.0).takeIf { it.isFinite() && it in 5.0..2000.0 } ?: 58.0
            val sy = root.optDouble("scaleY", 58.0).takeIf { it.isFinite() && it in 5.0..2000.0 } ?: 58.0
            val fileName = root.optString("currentFileName", "Untitled").ifBlank { "Untitled" }
            val algFrac = root.optDouble("algebraPaneFraction", 0.28).toFloat().coerceIn(0.16f, 0.55f)
            val compFrac = root.optDouble("companionPaneFraction", 0.36).toFloat().coerceIn(0.20f, 0.58f)
            val navStep = root.optInt("navStepVisible", Int.MAX_VALUE)
            val savedAt = root.optLong("savedAtEpochMs", 0L)

            val cells = linkedMapOf<String, String>()
            root.optJSONObject("spreadsheetCells")?.let { cObj ->
                val keys = cObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = cObj.optString(k, "")
                    if (v.isNotEmpty()) cells[k] = v
                }
            }

            val history = mutableListOf<String>()
            root.optJSONArray("inputBarHistory")?.let { hArr ->
                for (i in 0 until hArr.length()) {
                    val s = hArr.optString(i, "")
                    if (s.isNotEmpty()) history.add(s)
                }
            }

            val arr = root.optJSONArray("objects") ?: JSONArray()
            val list = mutableListOf<GeoObject>()
            for (i in 0 until arr.length()) {
                deserializeObject(arr.getJSONObject(i))?.let { list.add(it) }
            }

            AutosaveSession(
                objects = list,
                viewCenter = Vec2(cx, cy),
                scaleX = sx,
                scaleY = sy,
                currentFileName = fileName,
                spreadsheetCells = cells,
                inputBarHistory = history,
                algebraPaneFraction = algFrac,
                companionPaneFraction = compFrac,
                navStepVisible = navStep,
                savedAtEpochMs = savedAt
            )
        } catch (_: Exception) {
            null
        }
    }

    /** Atomically writes the autosave JSON via temp file + rename so crashes never corrupt state. */
    fun saveAutosaveAtomic(context: Context, json: String): Boolean {
        return try {
            val dir = context.filesDir
            if (!dir.exists()) dir.mkdirs()
            val tmp = File(dir, AUTOSAVE_TMP_FILE)
            val target = File(dir, AUTOSAVE_FILE)
            tmp.writeText(json, Charsets.UTF_8)
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun loadAutosave(context: Context): String? {
        return try {
            val file = File(context.filesDir, AUTOSAVE_FILE)
            if (file.exists() && file.length() > 2L) file.readText(Charsets.UTF_8) else null
        } catch (_: Exception) {
            null
        }
    }

    fun clearAutosave(context: Context) {
        runCatching {
            File(context.filesDir, AUTOSAVE_FILE).delete()
            File(context.filesDir, AUTOSAVE_TMP_FILE).delete()
        }
    }

    private fun serializeObject(o: GeoObject): JSONObject = JSONObject().apply {
        put("id", o.id)
        put("name", o.name)
        put("caption", o.caption)
        put("type", o.type.name)
        put("step", o.constructionStep)
        put("commandText", o.commandText)
        put("style", JSONObject().apply {
            put("colorArgb", o.style.colorArgb)
            put("pointSize", o.style.pointSize)
            put("pointStyle", o.style.pointStyle.name)
            put("lineThickness", o.style.lineThickness)
            put("lineOpacity", o.style.lineOpacity.toDouble())
            put("lineStyle", o.style.lineStyle.name)
            put("fillOpacity", o.style.fillOpacity.toDouble())
            put("fillStyle", o.style.fillStyle.name)
            put("hatchAngleDeg", o.style.hatchAngleDeg)
            put("hatchSpacingPx", o.style.hatchSpacingPx)
            put("angleSizePx", o.style.angleSizePx)
            put("emphasizeRightAngle", o.style.emphasizeRightAngle)
            put("angleRange", o.style.angleRange.name)
            put("showObject", o.style.showObject)
            put("showLabel", o.style.showLabel)
            put("labelMode", o.style.labelMode.name)
            put("showTrace", o.style.showTrace)
            put("fixed", o.style.fixed)
            put("auxiliary", o.style.auxiliary)
            put("coordFormat", o.style.coordFormat.name)
            put("equationFormat", o.style.equationFormat.name)
            put("layer", o.style.layer)
            put("selectionAllowed", o.style.selectionAllowed)
            put("conditionToShow", o.style.conditionToShow)
            put("dynamicRedExpr", o.style.dynamicRedExpr)
            put("dynamicGreenExpr", o.style.dynamicGreenExpr)
            put("dynamicBlueExpr", o.style.dynamicBlueExpr)
            put("onClickScript", o.style.onClickScript)
            put("onUpdateScript", o.style.onUpdateScript)
            put("labelOffsetX", o.style.labelOffsetX.toDouble())
            put("labelOffsetY", o.style.labelOffsetY.toDouble())
        })
        put("def", serializeDef(o.definition))
    }

    private fun serializeDef(d: GeoDefinition): JSONObject = JSONObject().apply {
        put("kind", d::class.simpleName)
        when (d) {
            is GeoDefinition.FreePoint -> { put("x", d.x); put("y", d.y); put("isComplex", d.isComplex) }
            is GeoDefinition.ExpressionPoint -> { put("xExpr", d.xExpr); put("yExpr", d.yExpr); put("isComplex", d.isComplex) }
            is GeoDefinition.PointOnObject -> {
                put("hostId", d.hostId); put("param", d.param)
                d.interiorOffset?.let { put("intX", it.x); put("intY", it.y) }
                put("animating", d.animating); put("animSpeed", d.animSpeed); put("repeatMode", d.repeatMode.name)
            }
            is GeoDefinition.IntersectPoint -> { put("obj1Id", d.obj1Id); put("obj2Id", d.obj2Id); put("index", d.index) }
            is GeoDefinition.MidpointTwoPoints -> { put("p1Id", d.p1Id); put("p2Id", d.p2Id) }
            is GeoDefinition.CenterOfObject -> put("objId", d.objId)
            is GeoDefinition.ExtremumPoint -> { put("funcId", d.funcId); put("index", d.index) }
            is GeoDefinition.RootPoint -> { put("funcId", d.funcId); put("index", d.index) }
            is GeoDefinition.LineTwoPoints -> { put("p1Id", d.p1Id); put("p2Id", d.p2Id) }
            is GeoDefinition.LineEquation -> { put("a", d.a); put("b", d.b); put("c", d.c) }
            is GeoDefinition.SegmentTwoPoints -> { put("p1Id", d.p1Id); put("p2Id", d.p2Id) }
            is GeoDefinition.FixedLengthEndpoint -> { put("startPointId", d.startPointId); put("lengthExpr", d.lengthExpr); put("angleRad", d.angleRad) }
            is GeoDefinition.RayTwoPoints -> { put("startId", d.startId); put("throughId", d.throughId) }
            is GeoDefinition.PolylineDef -> put("vertexIds", JSONArray(d.vertexIds))
            is GeoDefinition.VectorTwoPoints -> { put("startId", d.startId); put("endId", d.endId) }
            is GeoDefinition.VectorFromPoint -> { put("originId", d.originId); put("sourceVectorId", d.sourceVectorId) }
            is GeoDefinition.PerpendicularLine -> { put("pointId", d.pointId); put("lineLikeId", d.lineLikeId) }
            is GeoDefinition.ParallelLine -> { put("pointId", d.pointId); put("lineLikeId", d.lineLikeId) }
            is GeoDefinition.PerpendicularBisectorPoints -> { put("p1Id", d.p1Id); put("p2Id", d.p2Id) }
            is GeoDefinition.PerpendicularBisectorSegment -> put("segId", d.segId)
            is GeoDefinition.AngleBisectorPoints -> { put("p1Id", d.p1Id); put("vertexId", d.vertexId); put("p2Id", d.p2Id) }
            is GeoDefinition.AngleBisectorLines -> { put("line1Id", d.line1Id); put("line2Id", d.line2Id); put("index", d.index) }
            is GeoDefinition.TangentPointConic -> { put("pointId", d.pointId); put("conicOrFuncId", d.conicOrFuncId); put("index", d.index) }
            is GeoDefinition.TangentTwoCircles -> { put("c1Id", d.c1Id); put("c2Id", d.c2Id); put("index", d.index) }
            is GeoDefinition.TangentLineConic -> { put("lineLikeId", d.lineLikeId); put("conicId", d.conicId); put("index", d.index) }
            is GeoDefinition.PolarLine -> { put("pointId", d.pointId); put("conicId", d.conicId) }
            is GeoDefinition.DiameterLine -> { put("lineOrVecId", d.lineOrVecId); put("conicId", d.conicId) }
            is GeoDefinition.BestFitLineDef -> put("pointIds", JSONArray(d.pointIds))
            is GeoDefinition.LocusDef -> { put("dependentPointId", d.dependentPointId); put("driverPointId", d.driverPointId); put("samples", d.samples) }
            is GeoDefinition.PolygonDef -> put("vertexIds", JSONArray(d.vertexIds))
            is GeoDefinition.RegularPolygonVertex -> { put("p1Id", d.p1Id); put("p2Id", d.p2Id); put("sides", d.sides); put("vertexIndex", d.vertexIndex) }
            is GeoDefinition.RigidPolygonVertex -> { put("anchor1Id", d.anchor1Id); put("anchor2Id", d.anchor2Id); put("localU", d.localU); put("localV", d.localV) }
            is GeoDefinition.VectorPolygonDef -> put("vertexIds", JSONArray(d.vertexIds))
            is GeoDefinition.DynamicRegularPolygonDef -> { put("p1Id", d.p1Id); put("p2Id", d.p2Id); put("sidesExpr", d.sidesExpr) }
            is GeoDefinition.CircleCenterPoint -> { put("centerId", d.centerId); put("throughId", d.throughId) }
            is GeoDefinition.CircleCenterRadius -> { put("centerId", d.centerId); put("radiusExpr", d.radiusExpr) }
            is GeoDefinition.CompassCircle -> { put("p1Id", d.p1Id); put("p2Id", d.p2Id); put("segmentId", d.segmentId); put("centerId", d.centerId) }
            is GeoDefinition.CircleThreePoints -> { put("p1Id", d.p1Id); put("p2Id", d.p2Id); put("p3Id", d.p3Id) }
            is GeoDefinition.SemicircleDef -> { put("p1Id", d.p1Id); put("p2Id", d.p2Id) }
            is GeoDefinition.CircularArcDef -> { put("centerId", d.centerId); put("startId", d.startId); put("endId", d.endId); put("isSector", d.isSector) }
            is GeoDefinition.CircumcircularArcDef -> { put("p1Id", d.p1Id); put("p2Id", d.p2Id); put("p3Id", d.p3Id); put("isSector", d.isSector) }
            is GeoDefinition.EllipseDef -> { put("f1Id", d.f1Id); put("f2Id", d.f2Id); put("pointId", d.pointId) }
            is GeoDefinition.HyperbolaDef -> { put("f1Id", d.f1Id); put("f2Id", d.f2Id); put("pointId", d.pointId) }
            is GeoDefinition.ParabolaDef -> { put("focusId", d.focusId); put("directrixId", d.directrixId) }
            is GeoDefinition.ConicFivePointsDef -> put("pointIds", JSONArray(d.pointIds))
            is GeoDefinition.ConicEquationDef -> { put("a", d.a); put("b", d.b); put("c", d.c); put("d", d.d); put("e", d.e); put("f", d.f) }
            is GeoDefinition.FunctionDef -> put("expression", d.expression)
            is GeoDefinition.ParametricCurveDef -> {
                put("xExpr", d.xExpr); put("yExpr", d.yExpr); put("paramVar", d.paramVar)
                put("tMinExpr", d.tMinExpr); put("tMaxExpr", d.tMaxExpr)
            }
            is GeoDefinition.InequalityDef -> {
                put("rawExpr", d.rawExpr); put("lhsExpr", d.lhsExpr); put("rhsExpr", d.rhsExpr)
                put("op", d.op.name); put("is1DX", d.is1DX)
                put("xLowExpr", d.xLowExpr); put("xHighExpr", d.xHighExpr)
                put("lowStrict", d.lowStrict); put("highStrict", d.highStrict)
            }
            is GeoDefinition.IntegralRegionDef -> {
                put("func1Id", d.func1Id); put("func1Expr", d.func1Expr)
                put("func2Id", d.func2Id); put("func2Expr", d.func2Expr)
                put("aExpr", d.aExpr); put("bExpr", d.bExpr)
            }
            is GeoDefinition.AngleThreePoints -> { put("p1Id", d.p1Id); put("vertexId", d.vertexId); put("p2Id", d.p2Id) }
            is GeoDefinition.AngleTwoLines -> { put("line1Id", d.line1Id); put("line2Id", d.line2Id) }
            is GeoDefinition.AngleGivenSizePoint -> { put("legPointId", d.legPointId); put("vertexId", d.vertexId); put("angleExpr", d.angleExpr); put("counterClockwise", d.counterClockwise) }
            is GeoDefinition.DistanceMeasure -> { put("obj1Id", d.obj1Id); put("obj2Id", d.obj2Id); put("x", d.worldPos.x); put("y", d.worldPos.y) }
            is GeoDefinition.AreaMeasure -> { put("objId", d.objId); put("x", d.worldPos.x); put("y", d.worldPos.y) }
            is GeoDefinition.SlopeDef -> put("lineLikeId", d.lineLikeId)
            is GeoDefinition.ObjectListDef -> put("itemIds", JSONArray(d.itemIds))
            is GeoDefinition.ReflectAboutLine -> { put("sourceId", d.sourceId); put("mirrorLineId", d.mirrorLineId) }
            is GeoDefinition.ReflectAboutPoint -> { put("sourceId", d.sourceId); put("centerId", d.centerId) }
            is GeoDefinition.ReflectAboutCircle -> { put("sourceId", d.sourceId); put("circleId", d.circleId) }
            is GeoDefinition.RotateAroundPoint -> { put("sourceId", d.sourceId); put("centerId", d.centerId); put("angleExpr", d.angleExpr); put("counterClockwise", d.counterClockwise) }
            is GeoDefinition.TranslateByVector -> { put("sourceId", d.sourceId); put("vectorId", d.vectorId) }
            is GeoDefinition.DilateFromPoint -> { put("sourceId", d.sourceId); put("centerId", d.centerId); put("factorExpr", d.factorExpr) }
            is GeoDefinition.SliderDef -> {
                put("value", d.value); put("min", d.min); put("max", d.max); put("increment", d.increment)
                put("isAngle", d.isAngle); put("isInteger", d.isInteger); put("horizontal", d.horizontal); put("widthPx", d.widthPx.toDouble())
                put("speed", d.speed); put("repeatMode", d.repeatMode.name); put("screenFracX", d.screenFracX.toDouble()); put("screenFracY", d.screenFracY.toDouble())
            }
            is GeoDefinition.NumberDef -> put("expression", d.expression)
            is GeoDefinition.TextDef -> { put("template", d.template); put("x", d.worldPos.x); put("y", d.worldPos.y); put("isLatex", d.isLatex) }
            is GeoDefinition.ImageDef -> { put("uriString", d.uriString); put("corner1Id", d.corner1Id); put("corner2Id", d.corner2Id); put("corner4Id", d.corner4Id) }
            is GeoDefinition.ButtonDef -> { put("caption", d.caption); put("script", d.script); put("screenFracX", d.screenFracX.toDouble()); put("screenFracY", d.screenFracY.toDouble()) }
            is GeoDefinition.CheckBoxDef -> { put("caption", d.caption); put("checked", d.checked); put("boundObjectIds", JSONArray(d.boundObjectIds)); put("screenFracX", d.screenFracX.toDouble()); put("screenFracY", d.screenFracY.toDouble()) }
            is GeoDefinition.InputBoxDef -> { put("caption", d.caption); put("linkedObjectId", d.linkedObjectId); put("screenFracX", d.screenFracX.toDouble()); put("screenFracY", d.screenFracY.toDouble()) }
            is GeoDefinition.PenStrokeDef -> {
                val arr = JSONArray()
                d.points.forEach { p -> arr.put(JSONArray().put(p.x).put(p.y)) }
                put("points", arr)
            }
        }
    }

    private fun deserializeObject(j: JSONObject): GeoObject? {
        val defObj = j.optJSONObject("def") ?: return null
        val def = deserializeDef(defObj) ?: return null
        val s = j.optJSONObject("style") ?: JSONObject()
        val style = GeoStyle(
            colorArgb = s.optLong("colorArgb", 0xFF1565C0),
            pointSize = s.optInt("pointSize", 5),
            pointStyle = runCatching { PointStyle.valueOf(s.optString("pointStyle")) }.getOrDefault(PointStyle.FULL_DOT),
            lineThickness = s.optInt("lineThickness", 3),
            lineOpacity = s.optDouble("lineOpacity", 1.0).toFloat(),
            lineStyle = runCatching { LineStyle.valueOf(s.optString("lineStyle")) }.getOrDefault(LineStyle.SOLID),
            fillOpacity = s.optDouble("fillOpacity", 0.15).toFloat(),
            fillStyle = runCatching { FillStyle.valueOf(s.optString("fillStyle")) }.getOrDefault(FillStyle.STANDARD),
            hatchAngleDeg = s.optInt("hatchAngleDeg", 45),
            hatchSpacingPx = s.optInt("hatchSpacingPx", 10),
            angleSizePx = s.optInt("angleSizePx", 32),
            emphasizeRightAngle = s.optBoolean("emphasizeRightAngle", true),
            angleRange = runCatching { AngleRange.valueOf(s.optString("angleRange")) }.getOrDefault(AngleRange.ZERO_TO_360),
            showObject = s.optBoolean("showObject", true),
            showLabel = s.optBoolean("showLabel", true),
            labelMode = runCatching { LabelMode.valueOf(s.optString("labelMode")) }.getOrDefault(LabelMode.NAME),
            showTrace = s.optBoolean("showTrace", false),
            fixed = s.optBoolean("fixed", false),
            auxiliary = s.optBoolean("auxiliary", false),
            coordFormat = runCatching { CoordFormat.valueOf(s.optString("coordFormat")) }.getOrDefault(CoordFormat.CARTESIAN),
            equationFormat = runCatching { EquationFormat.valueOf(s.optString("equationFormat")) }.getOrDefault(EquationFormat.SLOPE_INTERCEPT),
            layer = s.optInt("layer", 0),
            selectionAllowed = s.optBoolean("selectionAllowed", true),
            conditionToShow = s.optString("conditionToShow", ""),
            dynamicRedExpr = s.optString("dynamicRedExpr", ""),
            dynamicGreenExpr = s.optString("dynamicGreenExpr", ""),
            dynamicBlueExpr = s.optString("dynamicBlueExpr", ""),
            onClickScript = s.optString("onClickScript", ""),
            onUpdateScript = s.optString("onUpdateScript", ""),
            labelOffsetX = s.optDouble("labelOffsetX", 0.0).toFloat(),
            labelOffsetY = s.optDouble("labelOffsetY", 0.0).toFloat()
        )
        return GeoObject(
            id = j.getString("id"),
            name = j.getString("name"),
            caption = j.optString("caption", ""),
            type = runCatching { GeoType.valueOf(j.getString("type")) }.getOrDefault(GeoType.POINT),
            definition = def,
            style = style,
            constructionStep = j.optInt("step", 1),
            commandText = j.optString("commandText", "")
        )
    }

    private fun jsonToStringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).map { arr.getString(it) }
    }

    private fun deserializeDef(d: JSONObject): GeoDefinition? = when (d.optString("kind")) {
        "FreePoint" -> GeoDefinition.FreePoint(d.getDouble("x"), d.getDouble("y"), d.optBoolean("isComplex", false))
        "ExpressionPoint" -> GeoDefinition.ExpressionPoint(d.getString("xExpr"), d.getString("yExpr"), d.optBoolean("isComplex", false))
        "PointOnObject" -> GeoDefinition.PointOnObject(
            hostId = d.getString("hostId"),
            param = d.getDouble("param"),
            interiorOffset = if (d.has("intX") && d.has("intY")) Vec2(d.getDouble("intX"), d.getDouble("intY")) else null,
            animating = d.optBoolean("animating", false),
            animSpeed = d.optDouble("animSpeed", 1.0),
            repeatMode = runCatching { SliderRepeatMode.valueOf(d.optString("repeatMode")) }.getOrDefault(SliderRepeatMode.OSCILLATING)
        )
        "IntersectPoint" -> GeoDefinition.IntersectPoint(d.getString("obj1Id"), d.getString("obj2Id"), d.optInt("index", 0))
        "MidpointTwoPoints" -> GeoDefinition.MidpointTwoPoints(d.getString("p1Id"), d.getString("p2Id"))
        "CenterOfObject" -> GeoDefinition.CenterOfObject(d.getString("objId"))
        "ExtremumPoint" -> GeoDefinition.ExtremumPoint(d.getString("funcId"), d.optInt("index", 0))
        "RootPoint" -> GeoDefinition.RootPoint(d.getString("funcId"), d.optInt("index", 0))
        "LineTwoPoints" -> GeoDefinition.LineTwoPoints(d.getString("p1Id"), d.getString("p2Id"))
        "LineEquation" -> GeoDefinition.LineEquation(d.getDouble("a"), d.getDouble("b"), d.getDouble("c"))
        "SegmentTwoPoints" -> GeoDefinition.SegmentTwoPoints(d.getString("p1Id"), d.getString("p2Id"))
        "FixedLengthEndpoint" -> GeoDefinition.FixedLengthEndpoint(d.getString("startPointId"), d.getString("lengthExpr"), d.optDouble("angleRad", 0.0))
        "RayTwoPoints" -> GeoDefinition.RayTwoPoints(d.getString("startId"), d.getString("throughId"))
        "PolylineDef" -> GeoDefinition.PolylineDef(jsonToStringList(d.optJSONArray("vertexIds")))
        "VectorTwoPoints" -> GeoDefinition.VectorTwoPoints(d.getString("startId"), d.getString("endId"))
        "VectorFromPoint" -> GeoDefinition.VectorFromPoint(d.getString("originId"), d.getString("sourceVectorId"))
        "PerpendicularLine" -> GeoDefinition.PerpendicularLine(d.getString("pointId"), d.getString("lineLikeId"))
        "ParallelLine" -> GeoDefinition.ParallelLine(d.getString("pointId"), d.getString("lineLikeId"))
        "PerpendicularBisectorPoints" -> GeoDefinition.PerpendicularBisectorPoints(d.getString("p1Id"), d.getString("p2Id"))
        "PerpendicularBisectorSegment" -> GeoDefinition.PerpendicularBisectorSegment(d.getString("segId"))
        "AngleBisectorPoints" -> GeoDefinition.AngleBisectorPoints(d.getString("p1Id"), d.getString("vertexId"), d.getString("p2Id"))
        "AngleBisectorLines" -> GeoDefinition.AngleBisectorLines(d.getString("line1Id"), d.getString("line2Id"), d.optInt("index", 0))
        "TangentPointConic" -> GeoDefinition.TangentPointConic(d.getString("pointId"), d.getString("conicOrFuncId"), d.optInt("index", 0))
        "TangentTwoCircles" -> GeoDefinition.TangentTwoCircles(d.getString("c1Id"), d.getString("c2Id"), d.optInt("index", 0))
        "TangentLineConic" -> GeoDefinition.TangentLineConic(d.getString("lineLikeId"), d.getString("conicId"), d.optInt("index", 0))
        "PolarLine" -> GeoDefinition.PolarLine(d.getString("pointId"), d.getString("conicId"))
        "DiameterLine" -> GeoDefinition.DiameterLine(d.getString("lineOrVecId"), d.getString("conicId"))
        "BestFitLineDef" -> GeoDefinition.BestFitLineDef(jsonToStringList(d.optJSONArray("pointIds")))
        "LocusDef" -> GeoDefinition.LocusDef(d.getString("dependentPointId"), d.getString("driverPointId"), d.optInt("samples", 96))
        "PolygonDef" -> GeoDefinition.PolygonDef(jsonToStringList(d.optJSONArray("vertexIds")))
        "RegularPolygonVertex" -> GeoDefinition.RegularPolygonVertex(d.getString("p1Id"), d.getString("p2Id"), d.getInt("sides"), d.getInt("vertexIndex"))
        "RigidPolygonVertex" -> GeoDefinition.RigidPolygonVertex(d.getString("anchor1Id"), d.getString("anchor2Id"), d.getDouble("localU"), d.getDouble("localV"))
        "VectorPolygonDef" -> GeoDefinition.VectorPolygonDef(jsonToStringList(d.optJSONArray("vertexIds")))
        "DynamicRegularPolygonDef" -> GeoDefinition.DynamicRegularPolygonDef(d.getString("p1Id"), d.getString("p2Id"), d.getString("sidesExpr"))
        "CircleCenterPoint" -> GeoDefinition.CircleCenterPoint(d.getString("centerId"), d.getString("throughId"))
        "CircleCenterRadius" -> GeoDefinition.CircleCenterRadius(d.getString("centerId"), d.getString("radiusExpr"))
        "CompassCircle" -> GeoDefinition.CompassCircle(d.getString("p1Id"), d.optString("p2Id").ifBlank { null }, d.optString("segmentId").ifBlank { null }, d.getString("centerId"))
        "CircleThreePoints" -> GeoDefinition.CircleThreePoints(d.getString("p1Id"), d.getString("p2Id"), d.getString("p3Id"))
        "SemicircleDef" -> GeoDefinition.SemicircleDef(d.getString("p1Id"), d.getString("p2Id"))
        "CircularArcDef" -> GeoDefinition.CircularArcDef(d.getString("centerId"), d.getString("startId"), d.getString("endId"), d.optBoolean("isSector", false))
        "CircumcircularArcDef" -> GeoDefinition.CircumcircularArcDef(d.getString("p1Id"), d.getString("p2Id"), d.getString("p3Id"), d.optBoolean("isSector", false))
        "EllipseDef" -> GeoDefinition.EllipseDef(d.getString("f1Id"), d.getString("f2Id"), d.getString("pointId"))
        "HyperbolaDef" -> GeoDefinition.HyperbolaDef(d.getString("f1Id"), d.getString("f2Id"), d.getString("pointId"))
        "ParabolaDef" -> GeoDefinition.ParabolaDef(d.getString("focusId"), d.getString("directrixId"))
        "ConicFivePointsDef" -> GeoDefinition.ConicFivePointsDef(jsonToStringList(d.optJSONArray("pointIds")))
        "ConicEquationDef" -> GeoDefinition.ConicEquationDef(d.getDouble("a"), d.getDouble("b"), d.getDouble("c"), d.getDouble("d"), d.getDouble("e"), d.getDouble("f"))
        "FunctionDef" -> GeoDefinition.FunctionDef(d.getString("expression"))
        "ParametricCurveDef" -> GeoDefinition.ParametricCurveDef(
            xExpr = d.getString("xExpr"), yExpr = d.getString("yExpr"),
            paramVar = d.optString("paramVar", "t"),
            tMinExpr = d.optString("tMinExpr", "0"), tMaxExpr = d.optString("tMaxExpr", "2*pi")
        )
        "InequalityDef" -> GeoDefinition.InequalityDef(
            rawExpr = d.getString("rawExpr"), lhsExpr = d.getString("lhsExpr"), rhsExpr = d.getString("rhsExpr"),
            op = runCatching { InequalityOp.valueOf(d.optString("op")) }.getOrDefault(InequalityOp.LE),
            is1DX = d.optBoolean("is1DX", false),
            xLowExpr = d.optString("xLowExpr").ifBlank { null },
            xHighExpr = d.optString("xHighExpr").ifBlank { null },
            lowStrict = d.optBoolean("lowStrict", false),
            highStrict = d.optBoolean("highStrict", false)
        )
        "IntegralRegionDef" -> GeoDefinition.IntegralRegionDef(
            func1Id = d.optString("func1Id").ifBlank { null },
            func1Expr = d.getString("func1Expr"),
            func2Id = d.optString("func2Id").ifBlank { null },
            func2Expr = d.optString("func2Expr").ifBlank { null },
            aExpr = d.getString("aExpr"),
            bExpr = d.getString("bExpr")
        )
        "AngleThreePoints" -> GeoDefinition.AngleThreePoints(d.getString("p1Id"), d.getString("vertexId"), d.getString("p2Id"))
        "AngleTwoLines" -> GeoDefinition.AngleTwoLines(d.getString("line1Id"), d.getString("line2Id"))
        "AngleGivenSizePoint" -> GeoDefinition.AngleGivenSizePoint(d.getString("legPointId"), d.getString("vertexId"), d.getString("angleExpr"), d.optBoolean("counterClockwise", true))
        "DistanceMeasure" -> GeoDefinition.DistanceMeasure(d.getString("obj1Id"), d.optString("obj2Id").ifBlank { null }, Vec2(d.optDouble("x"), d.optDouble("y")))
        "AreaMeasure" -> GeoDefinition.AreaMeasure(d.getString("objId"), Vec2(d.optDouble("x"), d.optDouble("y")))
        "SlopeDef" -> GeoDefinition.SlopeDef(d.getString("lineLikeId"))
        "ObjectListDef" -> GeoDefinition.ObjectListDef(jsonToStringList(d.optJSONArray("itemIds")))
        "ReflectAboutLine" -> GeoDefinition.ReflectAboutLine(d.getString("sourceId"), d.getString("mirrorLineId"))
        "ReflectAboutPoint" -> GeoDefinition.ReflectAboutPoint(d.getString("sourceId"), d.getString("centerId"))
        "ReflectAboutCircle" -> GeoDefinition.ReflectAboutCircle(d.getString("sourceId"), d.getString("circleId"))
        "RotateAroundPoint" -> GeoDefinition.RotateAroundPoint(d.getString("sourceId"), d.getString("centerId"), d.getString("angleExpr"), d.optBoolean("counterClockwise", true))
        "TranslateByVector" -> GeoDefinition.TranslateByVector(d.getString("sourceId"), d.getString("vectorId"))
        "DilateFromPoint" -> GeoDefinition.DilateFromPoint(d.getString("sourceId"), d.getString("centerId"), d.getString("factorExpr"))
        "SliderDef" -> GeoDefinition.SliderDef(
            value = d.getDouble("value"), min = d.optDouble("min", -5.0), max = d.optDouble("max", 5.0),
            increment = d.optDouble("increment", 0.1), isAngle = d.optBoolean("isAngle", false),
            isInteger = d.optBoolean("isInteger", false),
            horizontal = d.optBoolean("horizontal", true), widthPx = d.optDouble("widthPx", 180.0).toFloat(),
            speed = d.optDouble("speed", 1.0),
            repeatMode = runCatching { SliderRepeatMode.valueOf(d.optString("repeatMode")) }.getOrDefault(SliderRepeatMode.OSCILLATING),
            screenFracX = d.optDouble("screenFracX", 0.08).toFloat(), screenFracY = d.optDouble("screenFracY", 0.15).toFloat()
        )
        "NumberDef" -> GeoDefinition.NumberDef(d.getString("expression"))
        "TextDef" -> GeoDefinition.TextDef(d.getString("template"), Vec2(d.optDouble("x"), d.optDouble("y")), d.optBoolean("isLatex", false))
        "ImageDef" -> GeoDefinition.ImageDef(d.getString("uriString"), d.getString("corner1Id"), d.getString("corner2Id"), d.optString("corner4Id").ifBlank { null })
        "ButtonDef" -> GeoDefinition.ButtonDef(d.getString("caption"), d.getString("script"), d.optDouble("screenFracX", 0.08).toFloat(), d.optDouble("screenFracY", 0.28).toFloat())
        "CheckBoxDef" -> GeoDefinition.CheckBoxDef(d.getString("caption"), d.optBoolean("checked", true), jsonToStringList(d.optJSONArray("boundObjectIds")), d.optDouble("screenFracX", 0.08).toFloat(), d.optDouble("screenFracY", 0.36).toFloat())
        "InputBoxDef" -> GeoDefinition.InputBoxDef(d.getString("caption"), d.getString("linkedObjectId"), d.optDouble("screenFracX", 0.08).toFloat(), d.optDouble("screenFracY", 0.44).toFloat())
        "PenStrokeDef" -> {
            val arr = d.optJSONArray("points") ?: JSONArray()
            val pts = (0 until arr.length()).map { i ->
                val pair = arr.getJSONArray(i)
                Vec2(pair.getDouble(0), pair.getDouble(1))
            }
            GeoDefinition.PenStrokeDef(pts)
        }
        else -> null
    }

    // ---- PNG & SVG Export ----

    fun exportPngBytes(
        objects: List<GeoObject>,
        prefs: AppPreferences,
        viewCenter: Vec2,
        scaleX: Double,
        scaleY: Double,
        scaleMultiplier: Int = 2,
        transparentBg: Boolean = false
    ): ByteArray {
        val w = 720 * scaleMultiplier
        val h = 720 * scaleMultiplier
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val sx = scaleX * scaleMultiplier
        val sy = scaleY * scaleMultiplier
        fun toX(wx: Double) = (w * 0.5 + (wx - viewCenter.x) * sx).toFloat()
        fun toY(wy: Double) = (h * 0.5 - (wy - viewCenter.y) * sy).toFloat()

        if (!transparentBg) {
            canvas.drawColor(prefs.graphics.backgroundColorArgb.toInt())
        }

        // Grid
        if (prefs.graphics.grid.showGrid) {
            val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = prefs.graphics.grid.gridColorArgb.toInt()
                strokeWidth = (if (prefs.graphics.grid.boldGrid) 2f else 1f) * scaleMultiplier
                style = Paint.Style.STROKE
            }
            val xMin = viewCenter.x - w / (2 * sx)
            val xMax = viewCenter.x + w / (2 * sx)
            val yMin = viewCenter.y - h / (2 * sy)
            val yMax = viewCenter.y + h / (2 * sy)
            var gx = floor(xMin)
            while (gx <= xMax) {
                canvas.drawLine(toX(gx), 0f, toX(gx), h.toFloat(), gridPaint)
                gx += 1.0
            }
            var gy = floor(yMin)
            while (gy <= yMax) {
                canvas.drawLine(0f, toY(gy), w.toFloat(), toY(gy), gridPaint)
                gy += 1.0
            }
        }

        // Axes
        if (prefs.graphics.showAxes) {
            val axisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = prefs.graphics.axesColorArgb.toInt()
                strokeWidth = (if (prefs.graphics.boldAxes) 2.5f else 1.5f) * scaleMultiplier
            }
            if (prefs.graphics.xAxis.showAxis) {
                val ay = toY(prefs.graphics.xAxis.crossAt)
                canvas.drawLine(0f, ay, w.toFloat(), ay, axisPaint)
            }
            if (prefs.graphics.yAxis.showAxis) {
                val ax = toX(prefs.graphics.yAxis.crossAt)
                canvas.drawLine(ax, 0f, ax, h.toFloat(), axisPaint)
            }
        }

        // Objects sorted by layer
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = prefs.fontSizePt * scaleMultiplier * 1.1f
            typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC)
        }
        val vars = objects.mapNotNull { o ->
            (o.evaluated as? EvaluatedValue.NumberVal)?.let { o.name to it.value }
        }.toMap()
        val objLookup = com.example.geogebra.engine.GeoKernel.buildObjectLookup(
            objects.associateBy { it.name },
            vars
        )

        objects.filter { it.isVisibleEvaluated }.sortedBy { it.style.layer }.forEach { obj ->
            val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = obj.resolvedColorArgb.toInt()
                alpha = (obj.style.lineOpacity * 255).roundToInt().coerceIn(0, 255)
                strokeWidth = obj.style.lineThickness * scaleMultiplier * 0.8f
                style = Paint.Style.STROKE
                pathEffect = when (obj.style.lineStyle) {
                    LineStyle.LONG_DASH -> DashPathEffect(floatArrayOf(18f * scaleMultiplier, 8f * scaleMultiplier), 0f)
                    LineStyle.SHORT_DASH -> DashPathEffect(floatArrayOf(8f * scaleMultiplier, 6f * scaleMultiplier), 0f)
                    LineStyle.DOTTED -> DashPathEffect(floatArrayOf(3f * scaleMultiplier, 6f * scaleMultiplier), 0f)
                    LineStyle.DASH_DOT -> DashPathEffect(floatArrayOf(14f * scaleMultiplier, 6f * scaleMultiplier, 3f * scaleMultiplier, 6f * scaleMultiplier), 0f)
                    LineStyle.SOLID -> null
                }
            }
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = obj.resolvedColorArgb.toInt()
                alpha = (obj.style.fillOpacity * 255).roundToInt().coerceIn(0, 255)
                style = Paint.Style.FILL
            }
            when (val ev = obj.evaluated) {
                is EvaluatedValue.LineVal -> {
                    val dir = (ev.p2 - ev.p1).normalized()
                    val a = ev.p1 - dir * 1000.0
                    val b = ev.p1 + dir * 1000.0
                    canvas.drawLine(toX(a.x), toY(a.y), toX(b.x), toY(b.y), strokePaint)
                }
                is EvaluatedValue.SegmentVal -> canvas.drawLine(toX(ev.p1.x), toY(ev.p1.y), toX(ev.p2.x), toY(ev.p2.y), strokePaint)
                is EvaluatedValue.RayVal -> {
                    val b = ev.start + ev.dir * 1000.0
                    canvas.drawLine(toX(ev.start.x), toY(ev.start.y), toX(b.x), toY(b.y), strokePaint)
                }
                is EvaluatedValue.VectorVal -> canvas.drawLine(toX(ev.start.x), toY(ev.start.y), toX(ev.end.x), toY(ev.end.y), strokePaint)
                is EvaluatedValue.CircleVal -> {
                    if (obj.style.fillOpacity > 0.01f) canvas.drawCircle(toX(ev.center.x), toY(ev.center.y), (ev.radius * sx).toFloat(), fillPaint)
                    canvas.drawCircle(toX(ev.center.x), toY(ev.center.y), (ev.radius * sx).toFloat(), strokePaint)
                }
                is EvaluatedValue.PolygonVal -> {
                    val path = Path().apply {
                        ev.vertices.forEachIndexed { idx, p ->
                            if (idx == 0) moveTo(toX(p.x), toY(p.y)) else lineTo(toX(p.x), toY(p.y))
                        }
                        close()
                    }
                    canvas.drawPath(path, fillPaint)
                    canvas.drawPath(path, strokePaint)
                }
                is EvaluatedValue.PolylineVal -> {
                    val path = Path().apply {
                        ev.points.forEachIndexed { idx, p -> if (idx == 0) moveTo(toX(p.x), toY(p.y)) else lineTo(toX(p.x), toY(p.y)) }
                    }
                    canvas.drawPath(path, strokePaint)
                }
                is EvaluatedValue.ConicVal -> {
                    ev.branches.forEach { br ->
                        if (br.size >= 2) {
                            val path = Path().apply {
                                br.forEachIndexed { idx, p -> if (idx == 0) moveTo(toX(p.x), toY(p.y)) else lineTo(toX(p.x), toY(p.y)) }
                            }
                            canvas.drawPath(path, strokePaint)
                        }
                    }
                }
                is EvaluatedValue.FunctionVal -> {
                    val path = Path()
                    var started = false
                    for (px in 0..w step 3) {
                        val wx = viewCenter.x + (px - w * 0.5) / sx
                        val wy = ExpressionParser.evaluate(ev.expression, vars + ("x" to wx), objLookup)
                        if (wy.isFinite() && abs(wy) < 1e4) {
                            val py = toY(wy)
                            if (!started) { path.moveTo(px.toFloat(), py); started = true } else path.lineTo(px.toFloat(), py)
                        } else started = false
                    }
                    canvas.drawPath(path, strokePaint)
                }
                is EvaluatedValue.LocusVal -> {
                    if (ev.points.size >= 2) {
                        val path = Path().apply {
                            ev.points.forEachIndexed { idx, p -> if (idx == 0) moveTo(toX(p.x), toY(p.y)) else lineTo(toX(p.x), toY(p.y)) }
                        }
                        canvas.drawPath(path, strokePaint)
                    }
                }
                is EvaluatedValue.PenStrokeVal -> {
                    if (ev.points.size >= 2) {
                        val path = Path().apply {
                            ev.points.forEachIndexed { idx, p -> if (idx == 0) moveTo(toX(p.x), toY(p.y)) else lineTo(toX(p.x), toY(p.y)) }
                        }
                        canvas.drawPath(path, strokePaint)
                    }
                }
                is EvaluatedValue.PointVal -> {
                    val r = obj.style.pointSize * scaleMultiplier * 1.1f
                    val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = obj.resolvedColorArgb.toInt(); style = Paint.Style.FILL }
                    canvas.drawCircle(toX(ev.pos.x), toY(ev.pos.y), r, dotPaint)
                    if (obj.style.showLabel) {
                        labelPaint.color = obj.resolvedColorArgb.toInt()
                        canvas.drawText(GeometryMath.formatCanvasLabel(obj, prefs), toX(ev.pos.x) + r + 4f, toY(ev.pos.y) - r, labelPaint)
                    }
                }
                is EvaluatedValue.ParametricCurveVal -> {
                    if (ev.points.size >= 2) {
                        val path = Path().apply {
                            ev.points.forEachIndexed { idx, p -> if (idx == 0) moveTo(toX(p.x), toY(p.y)) else lineTo(toX(p.x), toY(p.y)) }
                        }
                        canvas.drawPath(path, strokePaint)
                    }
                }
                is EvaluatedValue.IntegralVal -> {
                    if (ev.polygonPoints.size >= 3) {
                        val path = Path().apply {
                            ev.polygonPoints.forEachIndexed { idx, p -> if (idx == 0) moveTo(toX(p.x), toY(p.y)) else lineTo(toX(p.x), toY(p.y)) }
                            close()
                        }
                        canvas.drawPath(path, fillPaint)
                        canvas.drawPath(path, strokePaint)
                    }
                }
                is EvaluatedValue.TextVal -> {
                    labelPaint.color = obj.resolvedColorArgb.toInt()
                    canvas.drawText(ev.renderedText, toX(ev.worldPos.x), toY(ev.worldPos.y), labelPaint)
                }
                else -> {}
            }
        }
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        bmp.recycle()
        return out.toByteArray()
    }

    fun exportSvgString(
        objects: List<GeoObject>,
        prefs: AppPreferences,
        viewCenter: Vec2,
        scaleX: Double,
        scaleY: Double,
        transparentBg: Boolean = false
    ): String {
        val w = 800.0; val h = 800.0
        fun toX(wx: Double) = w * 0.5 + (wx - viewCenter.x) * scaleX
        fun toY(wy: Double) = h * 0.5 - (wy - viewCenter.y) * scaleY
        fun hexColor(argb: Long) = "#%06X".format(argb and 0xFFFFFF)

        val sb = StringBuilder()
        sb.appendLine("""<svg xmlns="http://www.w3.org/2000/svg" width="800" height="800" viewBox="0 0 800 800">""")
        if (!transparentBg) {
            sb.appendLine("""  <rect width="800" height="800" fill="${hexColor(prefs.graphics.backgroundColorArgb)}" />""")
        }
        if (prefs.graphics.showAxes) {
            val ac = hexColor(prefs.graphics.axesColorArgb)
            sb.appendLine("""  <line x1="0" y1="${toY(0.0)}" x2="800" y2="${toY(0.0)}" stroke="$ac" stroke-width="1.5" />""")
            sb.appendLine("""  <line x1="${toX(0.0)}" y1="0" x2="${toX(0.0)}" y2="800" stroke="$ac" stroke-width="1.5" />""")
        }
        objects.filter { it.isVisibleEvaluated }.sortedBy { it.style.layer }.forEach { obj ->
            val col = hexColor(obj.resolvedColorArgb)
            val sw = obj.style.lineThickness * 0.8
            when (val ev = obj.evaluated) {
                is EvaluatedValue.SegmentVal -> sb.appendLine("""  <line x1="${toX(ev.p1.x)}" y1="${toY(ev.p1.y)}" x2="${toX(ev.p2.x)}" y2="${toY(ev.p2.y)}" stroke="$col" stroke-width="$sw" />""")
                is EvaluatedValue.LineVal -> {
                    val d = (ev.p2 - ev.p1).normalized()
                    val a = ev.p1 - d * 100.0; val b = ev.p1 + d * 100.0
                    sb.appendLine("""  <line x1="${toX(a.x)}" y1="${toY(a.y)}" x2="${toX(b.x)}" y2="${toY(b.y)}" stroke="$col" stroke-width="$sw" />""")
                }
                is EvaluatedValue.CircleVal -> sb.appendLine("""  <circle cx="${toX(ev.center.x)}" cy="${toY(ev.center.y)}" r="${ev.radius * scaleX}" fill="$col" fill-opacity="${obj.style.fillOpacity}" stroke="$col" stroke-width="$sw" />""")
                is EvaluatedValue.PolygonVal -> {
                    val pts = ev.vertices.joinToString(" ") { "${toX(it.x)},${toY(it.y)}" }
                    sb.appendLine("""  <polygon points="$pts" fill="$col" fill-opacity="${obj.style.fillOpacity}" stroke="$col" stroke-width="$sw" />""")
                }
                is EvaluatedValue.PointVal -> {
                    val px = toX(ev.pos.x); val py = toY(ev.pos.y)
                    sb.appendLine("""  <circle cx="$px" cy="$py" r="${obj.style.pointSize}" fill="$col" stroke="#000000" stroke-width="1" />""")
                    if (obj.style.showLabel) {
                        val lbl = GeometryMath.formatCanvasLabel(obj, prefs).replace("&", "&amp;").replace("<", "&lt;")
                        sb.appendLine("""  <text x="${px + 8}" y="${py - 6}" fill="$col" font-family="serif" font-style="italic" font-size="${prefs.fontSizePt}">$lbl</text>""")
                    }
                }
                is EvaluatedValue.ParametricCurveVal -> {
                    if (ev.points.size >= 2) {
                        val pts = ev.points.joinToString(" ") { "${toX(it.x)},${toY(it.y)}" }
                        sb.appendLine("""  <polyline points="$pts" fill="none" stroke="$col" stroke-width="$sw" />""")
                    }
                }
                is EvaluatedValue.IntegralVal -> {
                    if (ev.polygonPoints.size >= 3) {
                        val pts = ev.polygonPoints.joinToString(" ") { "${toX(it.x)},${toY(it.y)}" }
                        sb.appendLine("""  <polygon points="$pts" fill="$col" fill-opacity="${obj.style.fillOpacity}" stroke="$col" stroke-width="$sw" />""")
                    }
                }
                is EvaluatedValue.TextVal -> {
                    val txt = ev.renderedText.replace("&", "&amp;").replace("<", "&lt;")
                    sb.appendLine("""  <text x="${toX(ev.worldPos.x)}" y="${toY(ev.worldPos.y)}" fill="$col" font-family="sans-serif" font-size="${prefs.fontSizePt}">$txt</text>""")
                }
                else -> {}
            }
        }
        sb.appendLine("</svg>")
        return sb.toString()
    }
}
