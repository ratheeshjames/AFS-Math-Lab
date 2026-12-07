package com.example.geogebra.data

import com.example.geogebra.engine.CommandParser
import com.example.geogebra.engine.GeoKernel
import com.example.geogebra.model.*
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.StringReader
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.xml.parsers.SAXParserFactory

/**
 * Full bidirectional GeoGebra Classic 5 (.ggb) ZIP archive codec.
 * Exports desktop-compatible geogebra.xml + geogebra_thumbnail.png and imports
 * desktop .ggb files safely with zip-size guards and XXE-safe XmlPullParser.
 */
object GgbArchiveCodec {

    private const val MAX_XML_BYTES = 4 * 1024 * 1024 // 4 MB zip-bomb safety cap

    data class GgbImportResult(
        val objects: List<GeoObject>,
        val viewCenter: Vec2,
        val scaleX: Double,
        val scaleY: Double,
        val importedCount: Int,
        val skippedCount: Int
    )

    fun isZipArchive(bytes: ByteArray): Boolean =
        bytes.size >= 4 &&
            bytes[0] == 0x50.toByte() &&
            bytes[1] == 0x4B.toByte() &&
            bytes[2] == 0x03.toByte() &&
            bytes[3] == 0x04.toByte()

    fun exportGgbBytes(
        objects: List<GeoObject>,
        prefs: AppPreferences,
        viewCenter: Vec2,
        scaleX: Double,
        scaleY: Double
    ): ByteArray {
        val xml = buildGeogebraXml(objects, prefs, viewCenter, scaleX, scaleY)
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            zos.putNextEntry(ZipEntry("geogebra.xml"))
            zos.write(xml.toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            val thumbBytes = runCatching {
                ConstructionSerializer.exportPngBytes(objects, prefs, viewCenter, scaleX, scaleY, scaleMultiplier = 1)
            }.getOrNull()
            if (thumbBytes != null && thumbBytes.isNotEmpty()) {
                zos.putNextEntry(ZipEntry("geogebra_thumbnail.png"))
                zos.write(thumbBytes)
                zos.closeEntry()
            }
        }
        return out.toByteArray()
    }

    fun buildGeogebraXml(
        objects: List<GeoObject>,
        prefs: AppPreferences,
        viewCenter: Vec2,
        scaleX: Double,
        scaleY: Double
    ): String {
        val byId = objects.associateBy { it.id }
        fun nameOf(id: String): String = byId[id]?.name ?: ""
        val sb = StringBuilder()
        sb.appendLine("""<?xml version="1.0" encoding="utf-8"?>""")
        sb.appendLine("""<geogebra format="5.0" version="5.0.800.0" app="classic">""")

        // Euclidian View viewport & grid/axes state
        val xZero = 400.0 - viewCenter.x * scaleX
        val yZero = 300.0 + viewCenter.y * scaleY
        val bg = prefs.graphics.backgroundColorArgb
        val bgR = (bg shr 16) and 0xFF
        val bgG = (bg shr 8) and 0xFF
        val bgB = bg and 0xFF
        sb.appendLine("""<euclidianView>""")
        sb.appendLine("""  <size width="800" height="600"/>""")
        sb.appendLine("""  <coordSystem xZero="$xZero" yZero="$yZero" scale="$scaleX" yscale="$scaleY"/>""")
        sb.appendLine("""  <evSettings axes="${prefs.graphics.showAxes}" grid="${prefs.graphics.grid.showGrid}" gridIsBold="false" pointCapturing="3"/>""")
        sb.appendLine("""  <bgColor r="$bgR" g="$bgG" b="$bgB"/>""")
        sb.appendLine("""</euclidianView>""")

        sb.appendLine("""<construction title="GeoGebra Classic 5 Construction" author="" date="">""")

        for (obj in objects) {
            val nm = xmlEsc(obj.name)
            when (val d = obj.definition) {
                is GeoDefinition.FreePoint -> {
                    sb.appendLine("""<element type="point" label="$nm">""")
                    sb.appendLine("""  <coords x="${d.x}" y="${d.y}" z="1.0"/>""")
                    appendStyleTags(sb, obj)
                    sb.appendLine("""</element>""")
                }
                is GeoDefinition.ExpressionPoint -> {
                    sb.appendLine("""<expression label="$nm" exp="(${xmlEsc(d.xExpr)}, ${xmlEsc(d.yExpr)})" type="point"/>""")
                    appendElementBlock(sb, "point", nm, obj)
                }
                is GeoDefinition.PointOnObject -> {
                    val h = xmlEsc(nameOf(d.hostId))
                    if (h.isNotEmpty()) {
                        sb.appendLine("""<command name="Point"><input a0="$h"/><output a0="$nm"/></command>""")
                        sb.appendLine("""<element type="point" label="$nm">""")
                        (obj.evaluated as? EvaluatedValue.PointVal)?.let { pv ->
                            sb.appendLine("""  <coords x="${pv.pos.x}" y="${pv.pos.y}" z="1.0"/>""")
                        }
                        sb.appendLine("""  <animation step="${d.animSpeed}" speed="${d.animSpeed}" type="0" playing="${d.animating}"/>""")
                        appendStyleTags(sb, obj)
                        sb.appendLine("""</element>""")
                    }
                }
                is GeoDefinition.MidpointTwoPoints -> {
                    emitCmd(sb, "Midpoint", listOf(nameOf(d.p1Id), nameOf(d.p2Id)), listOf(obj.name))
                    appendElementBlock(sb, "point", nm, obj)
                }
                is GeoDefinition.CenterOfObject -> {
                    emitCmd(sb, "Center", listOf(nameOf(d.objId)), listOf(obj.name))
                    appendElementBlock(sb, "point", nm, obj)
                }
                is GeoDefinition.IntersectPoint -> {
                    emitCmd(sb, "Intersect", listOf(nameOf(d.obj1Id), nameOf(d.obj2Id), "${d.index + 1}"), listOf(obj.name))
                    appendElementBlock(sb, "point", nm, obj)
                }
                is GeoDefinition.LineTwoPoints -> {
                    emitCmd(sb, "Line", listOf(nameOf(d.p1Id), nameOf(d.p2Id)), listOf(obj.name))
                    appendElementBlock(sb, "line", nm, obj)
                }
                is GeoDefinition.LineEquation -> {
                    sb.appendLine("""<expression label="$nm" exp="${d.a}*x + ${d.b}*y = ${d.c}" type="line"/>""")
                    appendElementBlock(sb, "line", nm, obj)
                }
                is GeoDefinition.SegmentTwoPoints -> {
                    emitCmd(sb, "Segment", listOf(nameOf(d.p1Id), nameOf(d.p2Id)), listOf(obj.name))
                    appendElementBlock(sb, "segment", nm, obj)
                }
                is GeoDefinition.RayTwoPoints -> {
                    emitCmd(sb, "Ray", listOf(nameOf(d.startId), nameOf(d.throughId)), listOf(obj.name))
                    appendElementBlock(sb, "ray", nm, obj)
                }
                is GeoDefinition.VectorTwoPoints -> {
                    emitCmd(sb, "Vector", listOf(nameOf(d.startId), nameOf(d.endId)), listOf(obj.name))
                    appendElementBlock(sb, "vector", nm, obj)
                }
                is GeoDefinition.PerpendicularLine -> {
                    emitCmd(sb, "OrthogonalLine", listOf(nameOf(d.pointId), nameOf(d.lineLikeId)), listOf(obj.name))
                    appendElementBlock(sb, "line", nm, obj)
                }
                is GeoDefinition.ParallelLine -> {
                    emitCmd(sb, "Line", listOf(nameOf(d.pointId), nameOf(d.lineLikeId)), listOf(obj.name))
                    appendElementBlock(sb, "line", nm, obj)
                }
                is GeoDefinition.PerpendicularBisectorPoints -> {
                    emitCmd(sb, "LineBisector", listOf(nameOf(d.p1Id), nameOf(d.p2Id)), listOf(obj.name))
                    appendElementBlock(sb, "line", nm, obj)
                }
                is GeoDefinition.PerpendicularBisectorSegment -> {
                    emitCmd(sb, "LineBisector", listOf(nameOf(d.segId)), listOf(obj.name))
                    appendElementBlock(sb, "line", nm, obj)
                }
                is GeoDefinition.AngleBisectorPoints -> {
                    emitCmd(sb, "AngularBisector", listOf(nameOf(d.p1Id), nameOf(d.vertexId), nameOf(d.p2Id)), listOf(obj.name))
                    appendElementBlock(sb, "line", nm, obj)
                }
                is GeoDefinition.PolygonDef -> {
                    emitCmd(sb, "Polygon", d.vertexIds.map(::nameOf), listOf(obj.name))
                    appendElementBlock(sb, "polygon", nm, obj)
                }
                is GeoDefinition.PolylineDef -> {
                    emitCmd(sb, "PolyLine", d.vertexIds.map(::nameOf), listOf(obj.name))
                    appendElementBlock(sb, "polyline", nm, obj)
                }
                is GeoDefinition.CircleCenterPoint -> {
                    emitCmd(sb, "Circle", listOf(nameOf(d.centerId), nameOf(d.throughId)), listOf(obj.name))
                    appendElementBlock(sb, "conic", nm, obj)
                }
                is GeoDefinition.CircleCenterRadius -> {
                    emitCmd(sb, "Circle", listOf(nameOf(d.centerId), d.radiusExpr), listOf(obj.name))
                    appendElementBlock(sb, "conic", nm, obj)
                }
                is GeoDefinition.CircleThreePoints -> {
                    emitCmd(sb, "Circle", listOf(nameOf(d.p1Id), nameOf(d.p2Id), nameOf(d.p3Id)), listOf(obj.name))
                    appendElementBlock(sb, "conic", nm, obj)
                }
                is GeoDefinition.EllipseDef -> {
                    emitCmd(sb, "Ellipse", listOf(nameOf(d.f1Id), nameOf(d.f2Id), nameOf(d.pointId)), listOf(obj.name))
                    appendElementBlock(sb, "conic", nm, obj)
                }
                is GeoDefinition.HyperbolaDef -> {
                    emitCmd(sb, "Hyperbola", listOf(nameOf(d.f1Id), nameOf(d.f2Id), nameOf(d.pointId)), listOf(obj.name))
                    appendElementBlock(sb, "conic", nm, obj)
                }
                is GeoDefinition.ParabolaDef -> {
                    emitCmd(sb, "Parabola", listOf(nameOf(d.focusId), nameOf(d.directrixId)), listOf(obj.name))
                    appendElementBlock(sb, "conic", nm, obj)
                }
                is GeoDefinition.FunctionDef -> {
                    sb.appendLine("""<expression label="$nm" exp="$nm(x) = ${xmlEsc(d.expression)}"/>""")
                    appendElementBlock(sb, "function", nm, obj)
                }
                is GeoDefinition.ParametricCurveDef -> {
                    emitCmd(sb, "Curve", listOf(d.xExpr, d.yExpr, d.paramVar, d.tMinExpr, d.tMaxExpr), listOf(obj.name))
                    appendElementBlock(sb, "curvecartesian", nm, obj)
                }
                is GeoDefinition.InequalityDef -> {
                    sb.appendLine("""<expression label="$nm" exp="${xmlEsc(d.rawExpr)}"/>""")
                    appendElementBlock(sb, "inequality", nm, obj)
                }
                is GeoDefinition.IntegralRegionDef -> {
                    val f1Arg = d.func1Id?.let(::nameOf)?.ifBlank { null } ?: d.func1Expr
                    val f2Arg = d.func2Id?.let(::nameOf)?.ifBlank { null } ?: d.func2Expr
                    if (f2Arg != null) {
                        emitCmd(sb, "IntegralBetween", listOf(f1Arg, f2Arg, d.aExpr, d.bExpr), listOf(obj.name))
                    } else {
                        emitCmd(sb, "Integral", listOf(f1Arg, d.aExpr, d.bExpr), listOf(obj.name))
                    }
                    appendElementBlock(sb, "numeric", nm, obj)
                }
                is GeoDefinition.AngleThreePoints -> {
                    emitCmd(sb, "Angle", listOf(nameOf(d.p1Id), nameOf(d.vertexId), nameOf(d.p2Id)), listOf(obj.name))
                    appendElementBlock(sb, "angle", nm, obj)
                }
                is GeoDefinition.SliderDef -> {
                    sb.appendLine("""<element type="numeric" label="$nm">""")
                    sb.appendLine("""  <value val="${d.value}"/>""")
                    sb.appendLine("""  <slider min="${d.min}" max="${d.max}" absoluteScreenLocation="true" width="${d.widthPx}" x="${d.screenFracX * 800f}" y="${d.screenFracY * 600f}" fixed="false" horizontal="${d.horizontal}"/>""")
                    sb.appendLine("""  <animation step="${d.increment}" speed="${d.speed}" type="0" playing="${d.animating}"/>""")
                    appendStyleTags(sb, obj)
                    sb.appendLine("""</element>""")
                }
                is GeoDefinition.NumberDef -> {
                    sb.appendLine("""<expression label="$nm" exp="${xmlEsc(d.expression)}"/>""")
                    appendElementBlock(sb, "numeric", nm, obj)
                }
                is GeoDefinition.TextDef -> {
                    sb.appendLine("""<element type="text" label="$nm">""")
                    sb.appendLine("""  <value val="${xmlEsc(d.template)}"/>""")
                    sb.appendLine("""  <startPoint x="${d.worldPos.x}" y="${d.worldPos.y}" z="1.0"/>""")
                    sb.appendLine("""  <isLaTeX val="${d.isLatex}"/>""")
                    appendStyleTags(sb, obj)
                    sb.appendLine("""</element>""")
                }
                is GeoDefinition.CheckBoxDef -> {
                    sb.appendLine("""<element type="boolean" label="$nm">""")
                    sb.appendLine("""  <value val="${d.checked}"/>""")
                    appendStyleTags(sb, obj)
                    sb.appendLine("""</element>""")
                }
                is GeoDefinition.ReflectAboutLine -> {
                    emitCmd(sb, "Mirror", listOf(nameOf(d.sourceId), nameOf(d.mirrorLineId)), listOf(obj.name))
                    appendElementBlock(sb, "point", nm, obj)
                }
                is GeoDefinition.ReflectAboutPoint -> {
                    emitCmd(sb, "Mirror", listOf(nameOf(d.sourceId), nameOf(d.centerId)), listOf(obj.name))
                    appendElementBlock(sb, "point", nm, obj)
                }
                is GeoDefinition.RotateAroundPoint -> {
                    emitCmd(sb, "Rotate", listOf(nameOf(d.sourceId), d.angleExpr, nameOf(d.centerId)), listOf(obj.name))
                    appendElementBlock(sb, "point", nm, obj)
                }
                is GeoDefinition.TranslateByVector -> {
                    emitCmd(sb, "Translate", listOf(nameOf(d.sourceId), nameOf(d.vectorId)), listOf(obj.name))
                    appendElementBlock(sb, "point", nm, obj)
                }
                is GeoDefinition.DilateFromPoint -> {
                    emitCmd(sb, "Dilate", listOf(nameOf(d.sourceId), d.factorExpr, nameOf(d.centerId)), listOf(obj.name))
                    appendElementBlock(sb, "point", nm, obj)
                }
                else -> {
                    if (obj.commandText.isNotBlank()) {
                        sb.appendLine("""<expression label="$nm" exp="${xmlEsc(obj.commandText)}"/>""")
                        appendElementBlock(sb, "numeric", nm, obj)
                    }
                }
            }
        }

        sb.appendLine("""</construction>""")
        sb.appendLine("""</geogebra>""")
        return sb.toString()
    }

    private fun emitCmd(sb: StringBuilder, name: String, inputs: List<String>, outputs: List<String>) {
        val ins = inputs.mapIndexed { i, v -> """a$i="${xmlEsc(v)}"""" }.joinToString(" ")
        val outs = outputs.mapIndexed { i, v -> """a$i="${xmlEsc(v)}"""" }.joinToString(" ")
        sb.appendLine("""<command name="$name"><input $ins/><output $outs/></command>""")
    }

    private fun appendElementBlock(sb: StringBuilder, type: String, label: String, obj: GeoObject) {
        sb.appendLine("""<element type="$type" label="$label">""")
        appendStyleTags(sb, obj)
        sb.appendLine("""</element>""")
    }

    private fun appendStyleTags(sb: StringBuilder, obj: GeoObject) {
        val st = obj.style
        val r = (st.colorArgb shr 16) and 0xFF
        val g = (st.colorArgb shr 8) and 0xFF
        val b = st.colorArgb and 0xFF
        sb.appendLine("""  <show object="${st.showObject}" label="${st.showLabel}"/>""")
        sb.appendLine("""  <objColor r="$r" g="$g" b="$b" alpha="${st.fillOpacity}"/>""")
        sb.appendLine("""  <lineStyle thickness="${st.lineThickness}" type="0"/>""")
        sb.appendLine("""  <pointSize val="${st.pointSize}"/>""")
        if (st.labelOffsetX != 0f || st.labelOffsetY != 0f) {
            sb.appendLine("""  <labelOffset x="${st.labelOffsetX.toInt()}" y="${st.labelOffsetY.toInt()}"/>""")
        }
        if (obj.caption.isNotBlank()) {
            sb.appendLine("""  <caption val="${xmlEsc(obj.caption)}"/>""")
        }
    }

    private fun xmlEsc(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")

    // ---- Import (.ggb ZIP -> GeoObjects) ----

    fun importGgbBytes(bytes: ByteArray, prefs: AppPreferences): GgbImportResult {
        val xmlText = extractGeogebraXml(bytes)
            ?: throw IllegalArgumentException("Invalid .ggb archive: geogebra.xml not found")
        return parseGeogebraXml(xmlText, prefs)
    }

    private fun extractGeogebraXml(bytes: ByteArray): String? {
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                val name = entry.name
                // Guard against path traversal
                if (name.contains("..")) {
                    zis.closeEntry()
                    continue
                }
                if (name.equals("geogebra.xml", ignoreCase = true) || name.endsWith("/geogebra.xml", ignoreCase = true)) {
                    val buf = ByteArrayOutputStream()
                    val chunk = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val read = zis.read(chunk)
                        if (read <= 0) break
                        total += read
                        if (total > MAX_XML_BYTES) {
                            throw IllegalArgumentException("geogebra.xml exceeds maximum safe size (4 MB)")
                        }
                        buf.write(chunk, 0, read)
                    }
                    return buf.toString("UTF-8")
                }
                zis.closeEntry()
            }
        }
        return null
    }

    private data class StylePatch(
        var showObject: Boolean? = null,
        var showLabel: Boolean? = null,
        var colorArgb: Long? = null,
        var fillOpacity: Float? = null,
        var lineThickness: Int? = null,
        var pointSize: Int? = null,
        var labelOffsetX: Float? = null,
        var labelOffsetY: Float? = null,
        var caption: String? = null,
        var animating: Boolean? = null
    )

    fun parseGeogebraXml(xmlText: String, prefs: AppPreferences): GgbImportResult {
        val factory = SAXParserFactory.newInstance().apply {
            isNamespaceAware = false
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }
        val saxParser = factory.newSAXParser()

        var evWidth = 800.0
        var evHeight = 600.0
        var xZero = 400.0
        var yZero = 300.0
        var scaleX = 56.0
        var scaleY = 56.0
        var inEuclidianView = false

        val objects = mutableListOf<GeoObject>()
        val stylePatches = HashMap<String, StylePatch>()
        var stepCounter = 1
        var skipped = 0

        // Current element/command parsing state
        var inCommand = false
        var cmdName = ""
        val cmdInputs = mutableListOf<String>()
        val cmdOutputs = mutableListOf<String>()

        var inElement = false
        var elemType = ""
        var elemLabel = ""
        var elemX: Double? = null
        var elemY: Double? = null
        var elemZ = 1.0
        var elemValStr: String? = null
        var elemIsLatex = false
        var elemSliderMin: Double? = null
        var elemSliderMax: Double? = null
        var elemSliderHoriz = true
        var elemSliderX: Float? = null
        var elemSliderY: Float? = null
        var elemStep = 0.1
        var elemSpeed = 1.0
        var elemPlaying = false
        var elemPatch = StylePatch()

        fun ensureEvaluated() {
            val evaluated = GeoKernel.evaluateAll(objects, prefs, -15.0, 15.0)
            objects.clear()
            objects.addAll(evaluated)
        }

        val handler = object : DefaultHandler() {
            override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes) {
                val tag = qName ?: localName ?: return
                fun attr(name: String): String? = attributes.getValue(name)

                when (tag) {
                    "euclidianView" -> inEuclidianView = true
                    "size" -> if (inEuclidianView) {
                        evWidth = attr("width")?.toDoubleOrNull() ?: evWidth
                        evHeight = attr("height")?.toDoubleOrNull() ?: evHeight
                    }
                    "coordSystem" -> if (inEuclidianView) {
                        xZero = attr("xZero")?.toDoubleOrNull() ?: xZero
                        yZero = attr("yZero")?.toDoubleOrNull() ?: yZero
                        scaleX = attr("scale")?.toDoubleOrNull()?.coerceIn(10.0, 300.0) ?: scaleX
                        scaleY = attr("yscale")?.toDoubleOrNull()?.coerceIn(10.0, 300.0) ?: scaleX
                    }
                    "expression" -> {
                        val label = attr("label")?.trim().orEmpty()
                        val exp = attr("exp")?.trim().orEmpty()
                        if (exp.isNotEmpty()) {
                            val cmdLine = when {
                                label.isEmpty() -> exp
                                exp.startsWith("$label(") || exp.startsWith("$label ") || exp.startsWith("$label=") || exp.startsWith("$label:") -> exp
                                exp.contains("=") && !exp.contains("<=") && !exp.contains(">=") -> "$label: $exp"
                                else -> "$label = $exp"
                            }
                            ensureEvaluated()
                            val res = CommandParser.executeInput(cmdLine, objects, prefs, stepCounter++, Vec2(0.0, 0.0), -15.0, 15.0)
                            if (res.error == null && (res.newObjects.isNotEmpty() || res.updatedObjects != null)) {
                                if (res.updatedObjects != null) { objects.clear(); objects.addAll(res.updatedObjects) }
                                objects.addAll(res.newObjects)
                            } else skipped++
                        }
                    }
                    "command" -> {
                        inCommand = true
                        cmdName = attr("name")?.trim().orEmpty()
                        cmdInputs.clear()
                        cmdOutputs.clear()
                    }
                    "input" -> if (inCommand) {
                        for (i in 0 until attributes.length) {
                            cmdInputs.add(attributes.getValue(i))
                        }
                    }
                    "output" -> if (inCommand) {
                        for (i in 0 until attributes.length) {
                            cmdOutputs.add(attributes.getValue(i))
                        }
                    }
                    "element" -> {
                        inElement = true
                        elemType = attr("type")?.trim().orEmpty()
                        elemLabel = attr("label")?.trim().orEmpty()
                        elemX = null; elemY = null; elemZ = 1.0
                        elemValStr = null; elemIsLatex = false
                        elemSliderMin = null; elemSliderMax = null
                        elemSliderHoriz = true; elemSliderX = null; elemSliderY = null
                        elemStep = 0.1; elemSpeed = 1.0; elemPlaying = false
                        elemPatch = StylePatch()
                    }
                    "coords" -> if (inElement) {
                        elemX = attr("x")?.toDoubleOrNull()
                        elemY = attr("y")?.toDoubleOrNull()
                        elemZ = attr("z")?.toDoubleOrNull() ?: 1.0
                    }
                    "startPoint" -> if (inElement) {
                        elemX = attr("x")?.toDoubleOrNull()
                        elemY = attr("y")?.toDoubleOrNull()
                    }
                    "value" -> if (inElement) {
                        elemValStr = attr("val")
                    }
                    "isLaTeX" -> if (inElement) {
                        elemIsLatex = attr("val").equals("true", true)
                    }
                    "slider" -> if (inElement) {
                        elemSliderMin = attr("min")?.toDoubleOrNull()
                        elemSliderMax = attr("max")?.toDoubleOrNull()
                        elemSliderHoriz = attr("horizontal")?.equals("false", true) != true
                        elemSliderX = attr("x")?.toFloatOrNull()?.div(evWidth.toFloat().coerceAtLeast(100f))
                        elemSliderY = attr("y")?.toFloatOrNull()?.div(evHeight.toFloat().coerceAtLeast(100f))
                    }
                    "animation" -> if (inElement) {
                        elemStep = attr("step")?.toDoubleOrNull() ?: 0.1
                        elemSpeed = attr("speed")?.toDoubleOrNull() ?: 1.0
                        elemPlaying = attr("playing").equals("true", true)
                        elemPatch.animating = elemPlaying
                    }
                    "show" -> if (inElement) {
                        elemPatch.showObject = attr("object")?.equals("true", true)
                        elemPatch.showLabel = attr("label")?.equals("true", true)
                    }
                    "objColor" -> if (inElement) {
                        val r = attr("r")?.toIntOrNull()?.coerceIn(0, 255)
                        val g = attr("g")?.toIntOrNull()?.coerceIn(0, 255)
                        val b = attr("b")?.toIntOrNull()?.coerceIn(0, 255)
                        if (r != null && g != null && b != null) {
                            elemPatch.colorArgb = (0xFFL shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
                        }
                        elemPatch.fillOpacity = attr("alpha")?.toFloatOrNull()?.coerceIn(0f, 1f)
                    }
                    "lineStyle" -> if (inElement) {
                        elemPatch.lineThickness = attr("thickness")?.toIntOrNull()?.coerceIn(1, 13)
                    }
                    "pointSize" -> if (inElement) {
                        elemPatch.pointSize = attr("val")?.toIntOrNull()?.coerceIn(1, 9)
                    }
                    "labelOffset" -> if (inElement) {
                        elemPatch.labelOffsetX = attr("x")?.toFloatOrNull()
                        elemPatch.labelOffsetY = attr("y")?.toFloatOrNull()
                    }
                    "caption" -> if (inElement) {
                        elemPatch.caption = attr("val")
                    }
                }
            }

            override fun endElement(uri: String?, localName: String?, qName: String?) {
                val tag = qName ?: localName ?: return
                when (tag) {
                    "euclidianView" -> inEuclidianView = false
                    "command" -> {
                        inCommand = false
                        val mappedCmd = mapGgbCommandName(cmdName)
                        val outLabel = cmdOutputs.firstOrNull()?.takeIf { it.isNotBlank() }
                        val argsStr = cmdInputs.joinToString(", ")
                        val fullCmd = if (outLabel != null) "$outLabel = $mappedCmd($argsStr)" else "$mappedCmd($argsStr)"
                        ensureEvaluated()
                        val res = CommandParser.executeInput(fullCmd, objects, prefs, stepCounter++, Vec2(0.0, 0.0), -15.0, 15.0)
                        if (res.error == null && (res.newObjects.isNotEmpty() || res.updatedObjects != null)) {
                            if (res.updatedObjects != null) { objects.clear(); objects.addAll(res.updatedObjects) }
                            objects.addAll(res.newObjects)
                        } else skipped++
                    }
                    "element" -> {
                        inElement = false
                        if (elemLabel.isNotBlank()) {
                            stylePatches[elemLabel] = elemPatch
                            val alreadyExists = objects.any { it.name == elemLabel }
                            if (!alreadyExists) {
                                when (elemType.lowercase()) {
                                    "point" -> {
                                        val x = elemX; val y = elemY
                                        if (x != null && y != null && kotlin.math.abs(elemZ) > 1e-9) {
                                            val def = GeoDefinition.FreePoint(x / elemZ, y / elemZ)
                                            objects.add(
                                                GeoObject(
                                                    id = UUID.randomUUID().toString(),
                                                    name = elemLabel,
                                                    type = GeoType.POINT,
                                                    definition = def,
                                                    style = GeoKernel.defaultStyleFor(GeoType.POINT, def, prefs),
                                                    constructionStep = stepCounter++,
                                                    commandText = "($x, $y)"
                                                )
                                            )
                                        }
                                    }
                                    "numeric" -> {
                                        val v = elemValStr?.toDoubleOrNull()
                                        val sMin = elemSliderMin
                                        val sMax = elemSliderMax
                                        if (v != null) {
                                            val def = if (sMin != null && sMax != null) {
                                                GeoDefinition.SliderDef(
                                                    value = v,
                                                    min = sMin,
                                                    max = sMax,
                                                    increment = elemStep,
                                                    horizontal = elemSliderHoriz,
                                                    speed = elemSpeed,
                                                    animating = elemPlaying,
                                                    screenFracX = (elemSliderX ?: 0.08f).coerceIn(0.03f, 0.72f),
                                                    screenFracY = (elemSliderY ?: 0.16f).coerceIn(0.05f, 0.80f)
                                                )
                                            } else GeoDefinition.NumberDef(v.toString())
                                            val t = if (def is GeoDefinition.SliderDef) GeoType.SLIDER else GeoType.NUMBER
                                            objects.add(
                                                GeoObject(
                                                    id = UUID.randomUUID().toString(),
                                                    name = elemLabel,
                                                    type = t,
                                                    definition = def,
                                                    style = GeoKernel.defaultStyleFor(t, def, prefs),
                                                    constructionStep = stepCounter++,
                                                    commandText = "$elemLabel = $v"
                                                )
                                            )
                                        }
                                    }
                                    "text" -> {
                                        val txt = elemValStr ?: ""
                                        val def = GeoDefinition.TextDef(txt, Vec2(elemX ?: 0.0, elemY ?: 0.0), elemIsLatex)
                                        objects.add(
                                            GeoObject(
                                                id = UUID.randomUUID().toString(),
                                                name = elemLabel,
                                                type = GeoType.TEXT,
                                                definition = def,
                                                style = GeoKernel.defaultStyleFor(GeoType.TEXT, def, prefs),
                                                constructionStep = stepCounter++,
                                                commandText = "Text(\"$txt\")"
                                            )
                                        )
                                    }
                                    "boolean" -> {
                                        val checked = elemValStr.equals("true", true)
                                        val def = GeoDefinition.CheckBoxDef(elemLabel, checked = checked)
                                        objects.add(
                                            GeoObject(
                                                id = UUID.randomUUID().toString(),
                                                name = elemLabel,
                                                type = GeoType.BOOLEAN,
                                                definition = def,
                                                style = GeoKernel.defaultStyleFor(GeoType.BOOLEAN, def, prefs),
                                                constructionStep = stepCounter++,
                                                commandText = "$elemLabel = $checked"
                                            )
                                        )
                                    }
                                    else -> skipped++
                                }
                            }
                        }
                    }
                }
            }
        }

        saxParser.parse(InputSource(StringReader(xmlText)), handler)

        // Apply captured styles & label offsets from <element> tags
        val styled = objects.map { o ->
            val p = stylePatches[o.name] ?: return@map o
            val nextDef = if (p.animating == true && o.definition is GeoDefinition.PointOnObject) {
                o.definition.copy(animating = true)
            } else o.definition
            o.copy(
                caption = p.caption ?: o.caption,
                definition = nextDef,
                style = o.style.copy(
                    showObject = p.showObject ?: o.style.showObject,
                    showLabel = p.showLabel ?: o.style.showLabel,
                    colorArgb = p.colorArgb ?: o.style.colorArgb,
                    fillOpacity = p.fillOpacity ?: o.style.fillOpacity,
                    lineThickness = p.lineThickness ?: o.style.lineThickness,
                    pointSize = p.pointSize ?: o.style.pointSize,
                    labelOffsetX = p.labelOffsetX ?: o.style.labelOffsetX,
                    labelOffsetY = p.labelOffsetY ?: o.style.labelOffsetY
                )
            )
        }

        val viewCenter = Vec2(
            (evWidth * 0.5 - xZero) / scaleX,
            (yZero - evHeight * 0.5) / scaleY
        )
        val finalEvaluated = GeoKernel.evaluateAll(styled, prefs, viewCenter.x - 15.0, viewCenter.x + 15.0)
        return GgbImportResult(
            objects = finalEvaluated,
            viewCenter = if (viewCenter.isFinite()) viewCenter else Vec2(0.0, 0.0),
            scaleX = scaleX,
            scaleY = scaleY,
            importedCount = finalEvaluated.size,
            skippedCount = skipped
        )
    }

    private fun mapGgbCommandName(ggbName: String): String = when (ggbName.lowercase()) {
        "orthogonalline" -> "PerpendicularLine"
        "linebisector" -> "PerpendicularBisector"
        "angularbisector" -> "AngleBisector"
        "mirror" -> "Reflect"
        "circle" -> "Circle"
        "polyline" -> "Polyline"
        else -> ggbName
    }
}
