package com.example.geogebra.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.geogebra.model.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONObject

private val Context.ggbDataStore: DataStore<Preferences> by preferencesDataStore(name = "geogebra_classic5_prefs")

class PreferencesRepository(private val context: Context) {

    private val KEY_PREFS_JSON = stringPreferencesKey("app_preferences_json")

    val preferencesFlow: Flow<AppPreferences> = context.ggbDataStore.data.map { prefs ->
        val raw = prefs[KEY_PREFS_JSON]
        if (raw.isNullOrBlank()) AppPreferences() else deserialize(raw)
    }

    suspend fun savePreferences(prefs: AppPreferences) {
        context.ggbDataStore.edit { store ->
            store[KEY_PREFS_JSON] = serialize(prefs)
        }
    }

    suspend fun restoreDefaults() {
        context.ggbDataStore.edit { store ->
            store.remove(KEY_PREFS_JSON)
        }
    }

    private fun serialize(p: AppPreferences): String {
        val root = JSONObject()
        root.put("roundingMode", p.roundingMode.name)
        root.put("labelingMode", p.labelingMode.name)
        root.put("fontSizePt", p.fontSizePt)
        root.put("language", p.language)

        // Graphics
        val g = JSONObject()
        g.put("xMin", p.graphics.xMin)
        g.put("xMax", p.graphics.xMax)
        g.put("yMin", p.graphics.yMin)
        g.put("yMax", p.graphics.yMax)
        g.put("lockAxisRatio", p.graphics.lockAxisRatio)
        g.put("xAxisToYAxisRatio", p.graphics.xAxisToYAxisRatio)
        g.put("showAxes", p.graphics.showAxes)
        g.put("boldAxes", p.graphics.boldAxes)
        g.put("axesColorArgb", p.graphics.axesColorArgb)
        g.put("axesLineStyle", p.graphics.axesLineStyle.name)
        g.put("backgroundColorArgb", p.graphics.backgroundColorArgb)
        g.put("tooltips", p.graphics.tooltips.name)
        g.put("showCursorCoordinates", p.graphics.showCursorCoordinates)
        g.put("pointCapturing", p.graphics.pointCapturing.name)
        g.put("xAxis", serializeAxis(p.graphics.xAxis))
        g.put("yAxis", serializeAxis(p.graphics.yAxis))
        g.put("grid", JSONObject().apply {
            put("showGrid", p.graphics.grid.showGrid)
            put("gridType", p.graphics.grid.gridType.name)
            put("manualDistance", p.graphics.grid.manualDistance)
            put("distanceX", p.graphics.grid.distanceX)
            put("distanceY", p.graphics.grid.distanceY)
            put("polarAngleStepDeg", p.graphics.grid.polarAngleStepDeg)
            put("lineStyle", p.graphics.grid.lineStyle.name)
            put("gridColorArgb", p.graphics.grid.gridColorArgb)
            put("boldGrid", p.graphics.grid.boldGrid)
        })
        root.put("graphics", g)

        // Layout
        root.put("layout", JSONObject().apply {
            put("showAlgebraView", p.layout.showAlgebraView)
            put("showGraphicsView", p.layout.showGraphicsView)
            put("showInputBar", p.layout.showInputBar)
            put("inputBarPosition", p.layout.inputBarPosition.name)
            put("toolbarPosition", p.layout.toolbarPosition.name)
            put("showStyleBar", p.layout.showStyleBar)
            put("showNavigationBar", p.layout.showNavigationBar)
            put("showConstructionProtocol", p.layout.showConstructionProtocol)
            put("showSpreadsheetView", p.layout.showSpreadsheetView)
            put("showProbabilityCalculator", p.layout.showProbabilityCalculator)
            put("computerStyleKeyboard", p.layout.computerStyleKeyboard)
            put("computerKeyboardSound", p.layout.computerKeyboardSound)
            put("landscapeDesktopSplit", p.layout.landscapeDesktopSplit)
            put("landscapeSplitFraction", p.layout.landscapeSplitFraction.toDouble())
        })

        // Advanced
        root.put("advanced", JSONObject().apply {
            put("angleUnit", p.advanced.angleUnit.name)
            put("rightAngleStyle", p.advanced.rightAngleStyle.name)
            put("coordinateDisplayStyle", p.advanced.coordinateDisplayStyle.name)
            put("continuity", p.advanced.continuity)
            put("usePathAndRegionParameters", p.advanced.usePathAndRegionParameters)
            put("checkboxSize", p.advanced.checkboxSize.name)
            put("inverseTrigRange", p.advanced.inverseTrigRange.name)
            put("ignoreDocumentLayout", p.advanced.ignoreDocumentLayout)
        })

        // Default styles
        val stylesJson = JSONObject()
        p.defaultStyles.forEach { (cat, ds) ->
            stylesJson.put(cat.name, JSONObject().apply {
                put("colorArgb", ds.colorArgb)
                put("lineThickness", ds.lineThickness)
                put("pointSize", ds.pointSize)
                put("pointStyle", ds.pointStyle.name)
                put("lineStyle", ds.lineStyle.name)
                put("fillOpacity", ds.fillOpacity.toDouble())
                put("labelMode", ds.labelMode.name)
            })
        }
        root.put("defaultStyles", stylesJson)
        return root.toString()
    }

    private fun serializeAxis(a: AxisSettings) = JSONObject().apply {
        put("showAxis", a.showAxis)
        put("showNumbers", a.showNumbers)
        put("positiveOnly", a.positiveOnly)
        put("manualDistance", a.manualDistance)
        put("distanceStep", a.distanceStep)
        put("distancePreset", a.distancePreset)
        put("tickStyle", a.tickStyle.name)
        put("label", a.label)
        put("unit", a.unit)
        put("stickToEdge", a.stickToEdge)
        put("crossAt", a.crossAt)
    }

    private fun deserialize(raw: String): AppPreferences {
        return try {
            val root = JSONObject(raw)
            val g = root.optJSONObject("graphics") ?: JSONObject()
            val gr = g.optJSONObject("grid") ?: JSONObject()
            val l = root.optJSONObject("layout") ?: JSONObject()
            val adv = root.optJSONObject("advanced") ?: JSONObject()
            val stylesObj = root.optJSONObject("defaultStyles")
            val defaults = defaultStylesMap().toMutableMap()
            if (stylesObj != null) {
                ObjectCategory.entries.forEach { cat ->
                    stylesObj.optJSONObject(cat.name)?.let { sj ->
                        defaults[cat] = DefaultObjectStyle(
                            colorArgb = sj.optLong("colorArgb", defaults[cat]!!.colorArgb),
                            lineThickness = sj.optInt("lineThickness", defaults[cat]!!.lineThickness),
                            pointSize = sj.optInt("pointSize", defaults[cat]!!.pointSize),
                            pointStyle = enumOrDefault(sj.optString("pointStyle"), defaults[cat]!!.pointStyle),
                            lineStyle = enumOrDefault(sj.optString("lineStyle"), defaults[cat]!!.lineStyle),
                            fillOpacity = sj.optDouble("fillOpacity", defaults[cat]!!.fillOpacity.toDouble()).toFloat(),
                            labelMode = enumOrDefault(sj.optString("labelMode"), defaults[cat]!!.labelMode)
                        )
                    }
                }
            }
            AppPreferences(
                roundingMode = enumOrDefault(root.optString("roundingMode"), RoundingMode.DEC_2),
                labelingMode = enumOrDefault(root.optString("labelingMode"), LabelingMode.AUTOMATIC),
                fontSizePt = root.optInt("fontSizePt", 16),
                language = root.optString("language", "English"),
                graphics = GraphicsSettings(
                    xMin = g.optDouble("xMin", -6.0),
                    xMax = g.optDouble("xMax", 6.0),
                    yMin = g.optDouble("yMin", -8.0),
                    yMax = g.optDouble("yMax", 8.0),
                    lockAxisRatio = g.optBoolean("lockAxisRatio", true),
                    xAxisToYAxisRatio = g.optDouble("xAxisToYAxisRatio", 1.0),
                    showAxes = g.optBoolean("showAxes", true),
                    boldAxes = g.optBoolean("boldAxes", false),
                    axesColorArgb = g.optLong("axesColorArgb", 0xFF222222),
                    axesLineStyle = enumOrDefault(g.optString("axesLineStyle"), LineStyle.SOLID),
                    backgroundColorArgb = g.optLong("backgroundColorArgb", 0xFFFFFFFF),
                    tooltips = enumOrDefault(g.optString("tooltips"), TooltipMode.AUTOMATIC),
                    showCursorCoordinates = g.optBoolean("showCursorCoordinates", false),
                    pointCapturing = enumOrDefault(g.optString("pointCapturing"), PointCapturingMode.AUTOMATIC),
                    xAxis = deserializeAxis(g.optJSONObject("xAxis"), "x"),
                    yAxis = deserializeAxis(g.optJSONObject("yAxis"), "y"),
                    grid = GridSettings(
                        showGrid = gr.optBoolean("showGrid", false),
                        gridType = enumOrDefault(gr.optString("gridType"), GridType.CARTESIAN),
                        manualDistance = gr.optBoolean("manualDistance", false),
                        distanceX = gr.optDouble("distanceX", 1.0),
                        distanceY = gr.optDouble("distanceY", 1.0),
                        polarAngleStepDeg = gr.optDouble("polarAngleStepDeg", 30.0),
                        lineStyle = enumOrDefault(gr.optString("lineStyle"), LineStyle.SOLID),
                        gridColorArgb = gr.optLong("gridColorArgb", 0xFFCCCCCC),
                        boldGrid = gr.optBoolean("boldGrid", false)
                    )
                ),
                layout = LayoutSettings(
                    showAlgebraView = l.optBoolean("showAlgebraView", true),
                    showGraphicsView = l.optBoolean("showGraphicsView", true),
                    showInputBar = l.optBoolean("showInputBar", true),
                    inputBarPosition = enumOrDefault(l.optString("inputBarPosition"), BarPosition.BOTTOM),
                    toolbarPosition = enumOrDefault(l.optString("toolbarPosition"), BarPosition.TOP),
                    showStyleBar = l.optBoolean("showStyleBar", false),
                    showNavigationBar = l.optBoolean("showNavigationBar", false),
                    showConstructionProtocol = l.optBoolean("showConstructionProtocol", false),
                    showSpreadsheetView = l.optBoolean("showSpreadsheetView", false),
                    showProbabilityCalculator = l.optBoolean("showProbabilityCalculator", false),
                    computerStyleKeyboard = l.optBoolean("computerStyleKeyboard", true),
                    computerKeyboardSound = l.optBoolean("computerKeyboardSound", true),
                    landscapeDesktopSplit = l.optBoolean("landscapeDesktopSplit", true),
                    landscapeSplitFraction = l.optDouble("landscapeSplitFraction", 0.60).toFloat().coerceIn(0.45f, 0.72f)
                ),
                advanced = AdvancedSettings(
                    angleUnit = enumOrDefault(adv.optString("angleUnit"), AngleUnit.DEGREES),
                    rightAngleStyle = enumOrDefault(adv.optString("rightAngleStyle"), RightAngleStyle.SQUARE),
                    coordinateDisplayStyle = enumOrDefault(adv.optString("coordinateDisplayStyle"), CoordinateDisplayStyle.EQUALS),
                    continuity = adv.optBoolean("continuity", true),
                    usePathAndRegionParameters = adv.optBoolean("usePathAndRegionParameters", true),
                    checkboxSize = enumOrDefault(adv.optString("checkboxSize"), CheckboxSize.REGULAR),
                    inverseTrigRange = enumOrDefault(adv.optString("inverseTrigRange"), InverseTrigRange.MINUS_180_TO_180),
                    ignoreDocumentLayout = adv.optBoolean("ignoreDocumentLayout", false)
                ),
                defaultStyles = defaults
            )
        } catch (_: Exception) {
            AppPreferences()
        }
    }

    private fun deserializeAxis(a: JSONObject?, defaultLabel: String): AxisSettings {
        if (a == null) return AxisSettings(label = defaultLabel)
        return AxisSettings(
            showAxis = a.optBoolean("showAxis", true),
            showNumbers = a.optBoolean("showNumbers", true),
            positiveOnly = a.optBoolean("positiveOnly", false),
            manualDistance = a.optBoolean("manualDistance", false),
            distanceStep = a.optDouble("distanceStep", 1.0),
            distancePreset = a.optString("distancePreset", "Auto"),
            tickStyle = enumOrDefault(a.optString("tickStyle"), TickStyle.MAJOR_AND_MINOR),
            label = a.optString("label", defaultLabel),
            unit = a.optString("unit", ""),
            stickToEdge = a.optBoolean("stickToEdge", false),
            crossAt = a.optDouble("crossAt", 0.0)
        )
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(name: String?, default: T): T {
        if (name.isNullOrBlank()) return default
        return runCatching { enumValueOf<T>(name) }.getOrDefault(default)
    }
}
