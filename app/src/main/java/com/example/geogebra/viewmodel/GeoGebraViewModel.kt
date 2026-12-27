package com.example.geogebra.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.geogebra.data.ConstructionSerializer
import com.example.geogebra.data.GgbArchiveCodec
import com.example.geogebra.data.PreferencesRepository
import com.example.geogebra.engine.CommandParser
import com.example.geogebra.engine.ExpressionParser
import com.example.geogebra.engine.GeoKernel
import com.example.geogebra.engine.GeometryMath
import com.example.geogebra.model.*
import com.example.geogebra.ui.SpreadsheetEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import kotlin.math.*

data class TouchLoupeState(
    val active: Boolean = false,
    val fingerScreenX: Float = 0f,
    val fingerScreenY: Float = 0f,
    val targetWorldPos: Vec2 = Vec2(0.0, 0.0),
    val snapLabel: String? = null
)

data class GeoGebraUiState(
    val objects: List<GeoObject> = emptyList(),
    val preferences: AppPreferences = AppPreferences(),
    val activeTool: GeoTool = GeoTool.MOVE,
    val activeGroupTools: Map<ToolGroup, GeoTool> = ToolGroup.entries.associateWith { toolsInGroup(it).first() },
    val customMacros: List<CustomMacroTool> = emptyList(),
    val activeCustomMacroId: String? = null,
    val pendingStepIds: List<String> = emptyList(),
    val selectedObjectIds: Set<String> = emptySet(),
    val showHidePendingIds: Set<String> = emptySet(),
    val styleCopySourceId: String? = null,
    val moveAroundCenterId: String? = null,
    val viewCenter: Vec2 = Vec2(0.0, 0.0),
    val scaleX: Double = 58.0, // pixels per world unit
    val scaleY: Double = 58.0,
    val canvasWidthPx: Float = 1080f,
    val canvasHeightPx: Float = 1400f,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val currentFileName: String = "Untitled",
    val savedFiles: List<String> = emptyList(),
    val activeDialog: ActiveDialog = ActiveDialog.None,
    val statusMessage: String? = null,
    val inputError: String? = null,
    val cursorWorldPos: Vec2? = null,
    val loupe: TouchLoupeState = TouchLoupeState(),
    val selectionRect: Pair<Vec2, Vec2>? = null,
    val freehandStroke: List<Vec2> = emptyList(),
    val navStepVisible: Int = Int.MAX_VALUE,
    val navPlaying: Boolean = false,
    val pendingImagePos: Vec2? = null,
    val contextMenu: ContextMenuState = ContextMenuState.None,
    val algebraShowAuxiliary: Boolean = false,
    val algebraGroupByType: Boolean = true,
    val ghostPreviewWorld: Vec2? = null,
    val marqueeMode: Boolean = false,
    val algebraPaneFraction: Float = 0.28f,
    val companionPaneFraction: Float = 0.36f,
    val spreadsheetCells: Map<String, String> = emptyMap(),
    val spreadsheetSyncedPointIds: Map<String, String> = emptyMap(),
    val workspaceViewMode: WorkspaceViewMode = WorkspaceViewMode.UNSELECTED,
    val inputBarText: String = "",
    val inputBarCursor: Int = 0,
    val inputBarHistory: List<String> = emptyList(),
    val lastAutosavedAtMs: Long = 0L,
    val autosaveSaving: Boolean = false,
    val recentColorsArgb: List<Long> = emptyList()
) {
    val visibleObjects: List<GeoObject>
        get() = objects.filter { it.constructionStep <= navStepVisible }

    val maxConstructionStep: Int
        get() = objects.maxOfOrNull { it.constructionStep } ?: 0

    val xMinWorld: Double get() = viewCenter.x - canvasWidthPx / (2.0 * scaleX.coerceAtLeast(1.0))
    val xMaxWorld: Double get() = viewCenter.x + canvasWidthPx / (2.0 * scaleX.coerceAtLeast(1.0))
    val yMinWorld: Double get() = viewCenter.y - canvasHeightPx / (2.0 * scaleY.coerceAtLeast(1.0))
    val yMaxWorld: Double get() = viewCenter.y + canvasHeightPx / (2.0 * scaleY.coerceAtLeast(1.0))
}

class GeoGebraViewModel(application: Application) : AndroidViewModel(application) {

    private val prefsRepo = PreferencesRepository(application.applicationContext)

    private val _uiState = MutableStateFlow(GeoGebraUiState())
    val uiState: StateFlow<GeoGebraUiState> = _uiState.asStateFlow()

    private val undoStack = ArrayDeque<List<GeoObject>>()
    private val redoStack = ArrayDeque<List<GeoObject>>()
    private var stepCounter = 1
    private var draggingObjectId: String? = null
    private var dragStartWorld: Vec2? = null
    private var dragOrigPoints: Map<String, Vec2> = emptyMap()
    private var dragOrigStrokes: Map<String, List<Vec2>> = emptyMap()

    // Dedicated IO scope for lifecycle-safe autosave flushes (survives viewModelScope cancellation)
    private val ioFlushScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var autosaveJob: Job? = null
    private var viewportAnimJob: Job? = null
    @Volatile private var autosaveDirty = false
    @Volatile private var lastSavedFingerprint: Int = 0
    @Volatile private var userModifiedBeforeRestore = false

    init {
        viewModelScope.launch {
            prefsRepo.preferencesFlow.collect { saved ->
                _uiState.update { st ->
                    val evaluated = GeoKernel.evaluateAll(st.objects, saved, st.xMinWorld, st.xMaxWorld)
                    st.copy(preferences = saved, objects = evaluated)
                }
            }
        }
        restoreAutosaveSession()
        refreshSavedFiles()
        startAnimationLoop()
    }

    // ---- Debounced, Zero-Jank Atomic Autosave ----

    private fun restoreAutosaveSession() {
        viewModelScope.launch(Dispatchers.IO) {
            val raw = ConstructionSerializer.loadAutosave(getApplication()) ?: return@launch
            val session = ConstructionSerializer.deserializeAutosaveSession(raw) ?: return@launch
            if (userModifiedBeforeRestore) return@launch
            val hasContent = session.objects.isNotEmpty() ||
                session.spreadsheetCells.isNotEmpty() ||
                session.inputBarHistory.isNotEmpty()
            if (!hasContent) return@launch

            lastSavedFingerprint = raw.hashCode()
            stepCounter = (session.objects.maxOfOrNull { it.constructionStep } ?: 0) + 1
            _uiState.update { st ->
                if (userModifiedBeforeRestore || st.objects.isNotEmpty()) return@update st
                val next = st.copy(
                    viewCenter = session.viewCenter,
                    scaleX = session.scaleX,
                    scaleY = session.scaleY,
                    currentFileName = session.currentFileName,
                    spreadsheetCells = session.spreadsheetCells,
                    inputBarHistory = session.inputBarHistory,
                    algebraPaneFraction = session.algebraPaneFraction,
                    companionPaneFraction = session.companionPaneFraction,
                    navStepVisible = session.navStepVisible,
                    lastAutosavedAtMs = session.savedAtEpochMs
                )
                val evaluated = GeoKernel.evaluateAll(session.objects, next.preferences, next.xMinWorld, next.xMaxWorld)
                syncViewportState(
                    next.copy(
                        objects = evaluated,
                        statusMessage = if (evaluated.isNotEmpty()) {
                            "Resumed previous session (${evaluated.size} objects)."
                        } else st.statusMessage
                    )
                )
            }
        }
    }

    private fun buildAutosaveSession(st: GeoGebraUiState, savedAtMs: Long): ConstructionSerializer.AutosaveSession =
        ConstructionSerializer.AutosaveSession(
            objects = st.objects,
            viewCenter = st.viewCenter,
            scaleX = st.scaleX,
            scaleY = st.scaleY,
            currentFileName = st.currentFileName,
            spreadsheetCells = st.spreadsheetCells,
            inputBarHistory = st.inputBarHistory,
            algebraPaneFraction = st.algebraPaneFraction,
            companionPaneFraction = st.companionPaneFraction,
            navStepVisible = st.navStepVisible,
            savedAtEpochMs = savedAtMs
        )

    private fun scheduleAutosave(delayMs: Long = 900L) {
        userModifiedBeforeRestore = true
        autosaveDirty = true
        autosaveJob?.cancel()
        autosaveJob = viewModelScope.launch {
            delay(delayMs)
            // Never serialize mid-drag to keep touch interaction at rock-solid 60fps
            while (draggingObjectId != null) {
                delay(350L)
            }
            val st = _uiState.value
            val hasContent = st.objects.isNotEmpty() || st.spreadsheetCells.isNotEmpty() || st.inputBarHistory.isNotEmpty()
            if (!hasContent) {
                autosaveDirty = false
                return@launch
            }
            val now = System.currentTimeMillis()
            val snapshot = buildAutosaveSession(st, savedAtMs = now)
            // Compute fingerprint without timestamp so identical state skips disk write
            val payloadNoTs = buildAutosaveSession(st, savedAtMs = 0L)
            val saved = withContext(Dispatchers.IO) {
                val fp = ConstructionSerializer.serializeAutosaveSession(payloadNoTs).hashCode()
                if (fp == lastSavedFingerprint) return@withContext false
                val json = ConstructionSerializer.serializeAutosaveSession(snapshot)
                val ok = ConstructionSerializer.saveAutosaveAtomic(getApplication(), json)
                if (ok) {
                    lastSavedFingerprint = fp
                    autosaveDirty = false
                }
                ok
            }
            if (saved) {
                _uiState.update { it.copy(lastAutosavedAtMs = now, autosaveSaving = false) }
            }
        }
    }

    /**
     * Immediately flushes any pending workspace edits off the main thread on ON_PAUSE / ON_STOP
     * or ViewModel teardown so the user always resumes exactly where they left off.
     */
    fun flushAutosaveNow() {
        autosaveJob?.cancel()
        val st = _uiState.value
        val hasContent = st.objects.isNotEmpty() || st.spreadsheetCells.isNotEmpty() || st.inputBarHistory.isNotEmpty()
        if (!hasContent) return
        if (!autosaveDirty && lastSavedFingerprint != 0) return
        val now = System.currentTimeMillis()
        val snapshot = buildAutosaveSession(st, savedAtMs = now)
        val payloadNoTs = buildAutosaveSession(st, savedAtMs = 0L)
        ioFlushScope.launch {
            val fp = ConstructionSerializer.serializeAutosaveSession(payloadNoTs).hashCode()
            if (fp == lastSavedFingerprint) return@launch
            val json = ConstructionSerializer.serializeAutosaveSession(snapshot)
            if (ConstructionSerializer.saveAutosaveAtomic(getApplication(), json)) {
                lastSavedFingerprint = fp
                autosaveDirty = false
            }
        }
    }

    /**
     * Suspends briefly while atomically flushing any pending workspace state to disk.
     * Invoked by File -> Exit so the user resumes at the exact state on next launch.
     */
    suspend fun flushAutosaveAndWait(timeoutMs: Long = 800L) {
        autosaveJob?.cancel()
        val st = _uiState.value
        val hasContent = st.objects.isNotEmpty() || st.spreadsheetCells.isNotEmpty() || st.inputBarHistory.isNotEmpty()
        if (!hasContent) return
        if (!autosaveDirty && lastSavedFingerprint != 0) return
        val now = System.currentTimeMillis()
        val snapshot = buildAutosaveSession(st, savedAtMs = now)
        val payloadNoTs = buildAutosaveSession(st, savedAtMs = 0L)
        withTimeoutOrNull(timeoutMs) {
            withContext(Dispatchers.IO) {
                val fp = ConstructionSerializer.serializeAutosaveSession(payloadNoTs).hashCode()
                if (fp == lastSavedFingerprint) return@withContext
                val json = ConstructionSerializer.serializeAutosaveSession(snapshot)
                if (ConstructionSerializer.saveAutosaveAtomic(getApplication(), json)) {
                    lastSavedFingerprint = fp
                    autosaveDirty = false
                }
            }
        }
    }

    override fun onCleared() {
        flushAutosaveNow()
        super.onCleared()
    }

    private fun startAnimationLoop() {
        viewModelScope.launch {
            var lastTime = System.nanoTime()
            var navAccum = 0.0
            while (isActive) {
                delay(16L) // ~60fps
                val now = System.nanoTime()
                val dt = ((now - lastTime) / 1e9).coerceIn(0.001, 0.05)
                lastTime = now

                val st = _uiState.value
                // 1. Slider & Point-on-Object animations
                val hasAnimatingSliders = st.objects.any {
                    (it.definition as? GeoDefinition.SliderDef)?.animating == true ||
                        (it.definition as? GeoDefinition.PointOnObject)?.animating == true
                }
                if (hasAnimatingSliders) {
                    val byId = st.objects.associateBy { it.id }
                    val updated = st.objects.map { o ->
                        when (val def = o.definition) {
                            is GeoDefinition.SliderDef -> if (def.animating) {
                                val span = (def.max - def.min).coerceAtLeast(1e-4)
                                val delta = span * 0.12 * def.speed * dt * def.animDirection
                                var nextVal = def.value + delta
                                var nextDir = def.animDirection
                                var nextAnim = true
                                when (def.repeatMode) {
                                    SliderRepeatMode.OSCILLATING -> {
                                        if (nextVal >= def.max) { nextVal = def.max; nextDir = -1 }
                                        else if (nextVal <= def.min) { nextVal = def.min; nextDir = 1 }
                                    }
                                    SliderRepeatMode.INCREASING -> {
                                        if (nextVal > def.max) nextVal = def.min
                                        nextDir = 1
                                    }
                                    SliderRepeatMode.DECREASING -> {
                                        nextVal = def.value - abs(delta)
                                        if (nextVal < def.min) nextVal = def.max
                                        nextDir = -1
                                    }
                                    SliderRepeatMode.INCREASING_ONCE -> {
                                        if (nextVal >= def.max) { nextVal = def.max; nextAnim = false }
                                        nextDir = 1
                                    }
                                }
                                o.copy(definition = def.copy(value = nextVal, animDirection = nextDir, animating = nextAnim))
                            } else o
                            is GeoDefinition.PointOnObject -> if (def.animating) {
                                val hostType = byId[def.hostId]?.type
                                val (pMin, pMax, isClosedLoop) = when (hostType) {
                                    GeoType.LINE -> Triple(-8.0, 8.0, false)
                                    GeoType.RAY -> Triple(0.0, 12.0, false)
                                    GeoType.FUNCTION -> Triple(st.xMinWorld, st.xMaxWorld, false)
                                    GeoType.CIRCLE, GeoType.POLYGON -> Triple(0.0, 1.0, true)
                                    else -> Triple(0.0, 1.0, false)
                                }
                                val span = (pMax - pMin).coerceAtLeast(1e-4)
                                val delta = span * 0.14 * def.animSpeed * dt * def.animDirection
                                var nextParam = def.param + delta
                                var nextDir = def.animDirection
                                var nextAnim = true
                                if (isClosedLoop && def.repeatMode == SliderRepeatMode.INCREASING) {
                                    nextParam = ((nextParam - pMin) % span + span) % span + pMin
                                } else {
                                    when (def.repeatMode) {
                                        SliderRepeatMode.OSCILLATING -> {
                                            if (isClosedLoop) {
                                                nextParam = ((nextParam - pMin) % span + span) % span + pMin
                                            } else if (nextParam >= pMax) { nextParam = pMax; nextDir = -1 }
                                            else if (nextParam <= pMin) { nextParam = pMin; nextDir = 1 }
                                        }
                                        SliderRepeatMode.INCREASING -> {
                                            if (nextParam > pMax) nextParam = pMin
                                            nextDir = 1
                                        }
                                        SliderRepeatMode.DECREASING -> {
                                            nextParam = def.param - abs(delta)
                                            if (nextParam < pMin) nextParam = pMax
                                            nextDir = -1
                                        }
                                        SliderRepeatMode.INCREASING_ONCE -> {
                                            if (nextParam >= pMax) { nextParam = pMax; nextAnim = false }
                                            nextDir = 1
                                        }
                                    }
                                }
                                o.copy(definition = def.copy(param = nextParam, animDirection = nextDir, animating = nextAnim))
                            } else o
                            else -> o
                        }
                    }
                    val eval = GeoKernel.evaluateAll(updated, st.preferences, st.xMinWorld, st.xMaxWorld, recordTraces = true)
                    _uiState.update { it.copy(objects = eval) }
                }

                // 2. Navigation bar step playback
                if (st.navPlaying) {
                    navAccum += dt
                    if (navAccum >= 0.8) {
                        navAccum = 0.0
                        val maxS = st.maxConstructionStep
                        val cur = st.navStepVisible.coerceAtMost(maxS)
                        if (cur >= maxS) {
                            _uiState.update { it.copy(navPlaying = false, navStepVisible = maxS) }
                        } else {
                            _uiState.update { it.copy(navStepVisible = cur + 1) }
                        }
                    }
                }
            }
        }
    }

    // ---- Undo / Redo & History ----

    private fun pushUndoSnapshot() {
        undoStack.addLast(_uiState.value.objects)
        if (undoStack.size > 60) undoStack.removeFirst()
        redoStack.clear()
    }

    fun undo() {
        if (undoStack.isEmpty()) return
        redoStack.addLast(_uiState.value.objects)
        val prev = undoStack.removeLast()
        recomputeAndCommit(prev, pushUndo = false)
    }

    fun redo() {
        if (redoStack.isEmpty()) return
        undoStack.addLast(_uiState.value.objects)
        val next = redoStack.removeLast()
        recomputeAndCommit(next, pushUndo = false)
    }

    private fun recomputeAndCommit(
        newObjects: List<GeoObject>,
        pushUndo: Boolean = true,
        recordTraces: Boolean = false,
        status: String? = null
    ) {
        if (pushUndo) pushUndoSnapshot()
        _uiState.update { st ->
            val evaluated = GeoKernel.evaluateAll(newObjects, st.preferences, st.xMinWorld, st.xMaxWorld, recordTraces)
            st.copy(
                objects = evaluated,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
                statusMessage = status ?: st.statusMessage,
                navStepVisible = if (st.navStepVisible == Int.MAX_VALUE) Int.MAX_VALUE else max(st.navStepVisible, evaluated.maxOfOrNull { it.constructionStep } ?: 0)
            )
        }
        scheduleAutosave(900L)
    }

    // ---- Viewport & Canvas Size ----

    fun updateCanvasSize(w: Float, h: Float) {
        if (w <= 1f || h <= 1f) return
        _uiState.update { st ->
            if (st.canvasWidthPx == w && st.canvasHeightPx == h) return@update st
            val updated = st.copy(canvasWidthPx = w, canvasHeightPx = h)
            val gx = updated.preferences.graphics.copy(
                xMin = updated.xMinWorld, xMax = updated.xMaxWorld,
                yMin = updated.yMinWorld, yMax = updated.yMaxWorld
            )
            updated.copy(preferences = updated.preferences.copy(graphics = gx))
        }
    }

    fun panView(dxPx: Float, dyPx: Float) {
        viewportAnimJob?.cancel()
        _uiState.update { st ->
            val nextCenter = Vec2(
                st.viewCenter.x - dxPx / st.scaleX,
                st.viewCenter.y + dyPx / st.scaleY
            )
            syncViewportState(st.copy(viewCenter = nextCenter))
        }
        if (_uiState.value.objects.isNotEmpty()) scheduleAutosave(1500L)
    }

    fun zoomAt(screenX: Float, screenY: Float, factor: Double) {
        viewportAnimJob?.cancel()
        _uiState.update { st ->
            val before = screenToWorld(screenX, screenY, st)
            val newSx = (st.scaleX * factor).coerceIn(5.0, 2000.0)
            val newSy = (st.scaleY * factor).coerceIn(5.0, 2000.0)
            val nextCenter = Vec2(
                before.x - (screenX - st.canvasWidthPx * 0.5) / newSx,
                before.y + (screenY - st.canvasHeightPx * 0.5) / newSy
            )
            syncViewportState(st.copy(viewCenter = nextCenter, scaleX = newSx, scaleY = newSy))
        }
        if (_uiState.value.objects.isNotEmpty()) scheduleAutosave(1500L)
    }

    /** Smoothly animates viewport center and log-scale for discrete zoom/reset/fit commands. */
    private fun animateViewportTo(
        targetCenter: Vec2,
        targetSx: Double,
        targetSy: Double,
        durationMs: Long = 220L,
        status: String? = null,
        extraPrefUpdate: ((AppPreferences) -> AppPreferences)? = null
    ) {
        viewportAnimJob?.cancel()
        val startSt = _uiState.value
        val startCenter = startSt.viewCenter
        val startLogSx = ln(startSt.scaleX.coerceIn(5.0, 2000.0))
        val startLogSy = ln(startSt.scaleY.coerceIn(5.0, 2000.0))
        val endLogSx = ln(targetSx.coerceIn(5.0, 2000.0))
        val endLogSy = ln(targetSy.coerceIn(5.0, 2000.0))
        val steps = (durationMs / 16L).toInt().coerceIn(6, 20)
        viewportAnimJob = viewModelScope.launch {
            for (i in 1..steps) {
                val linearT = i.toDouble() / steps.toDouble()
                val eased = 1.0 - (1.0 - linearT).pow(3) // cubic ease-out
                val cx = startCenter.x + (targetCenter.x - startCenter.x) * eased
                val cy = startCenter.y + (targetCenter.y - startCenter.y) * eased
                val sx = exp(startLogSx + (endLogSx - startLogSx) * eased)
                val sy = exp(startLogSy + (endLogSy - startLogSy) * eased)
                _uiState.update { cur ->
                    val withPref = if (i == steps && extraPrefUpdate != null) {
                        cur.copy(preferences = extraPrefUpdate(cur.preferences))
                    } else cur
                    syncViewportState(
                        withPref.copy(
                            viewCenter = Vec2(cx, cy),
                            scaleX = sx,
                            scaleY = sy,
                            statusMessage = if (i == steps && status != null) status else cur.statusMessage
                        )
                    )
                }
                if (i < steps) delay(16L)
            }
            if (_uiState.value.objects.isNotEmpty()) scheduleAutosave(1200L)
        }
    }

    fun smoothZoomAt(screenX: Float, screenY: Float, factor: Double) {
        val st = _uiState.value
        val before = screenToWorld(screenX, screenY, st)
        val newSx = (st.scaleX * factor).coerceIn(5.0, 2000.0)
        val newSy = (st.scaleY * factor).coerceIn(5.0, 2000.0)
        val nextCenter = Vec2(
            before.x - (screenX - st.canvasWidthPx * 0.5) / newSx,
            before.y + (screenY - st.canvasHeightPx * 0.5) / newSy
        )
        animateViewportTo(nextCenter, newSx, newSy, durationMs = 190L)
    }

    fun scaleSingleAxis(isXAxis: Boolean, factor: Double) {
        viewportAnimJob?.cancel()
        _uiState.update { st ->
            val newSx = if (isXAxis) (st.scaleX * factor).coerceIn(5.0, 2000.0) else st.scaleX
            val newSy = if (!isXAxis) (st.scaleY * factor).coerceIn(5.0, 2000.0) else st.scaleY
            syncViewportState(
                st.copy(
                    scaleX = newSx,
                    scaleY = newSy,
                    preferences = st.preferences.copy(
                        graphics = st.preferences.graphics.copy(
                            lockAxisRatio = false,
                            xAxisToYAxisRatio = newSx / newSy
                        )
                    )
                )
            )
        }
    }

    fun applyGraphicsBounds(xMin: Double, xMax: Double, yMin: Double, yMax: Double) {
        if (xMax <= xMin || yMax <= yMin) return
        _uiState.update { st ->
            val cx = (xMin + xMax) * 0.5
            val cy = (yMin + yMax) * 0.5
            val sx = st.canvasWidthPx / (xMax - xMin)
            val sy = if (st.preferences.graphics.lockAxisRatio) sx else st.canvasHeightPx / (yMax - yMin)
            syncViewportState(st.copy(viewCenter = Vec2(cx, cy), scaleX = sx, scaleY = sy))
        }
    }

    private fun syncViewportState(st: GeoGebraUiState): GeoGebraUiState {
        val gx = st.preferences.graphics.copy(
            xMin = st.xMinWorld, xMax = st.xMaxWorld,
            yMin = st.yMinWorld, yMax = st.yMaxWorld
        )
        return st.copy(preferences = st.preferences.copy(graphics = gx))
    }

    fun screenToWorld(sx: Float, sy: Float, st: GeoGebraUiState = _uiState.value): Vec2 = Vec2(
        st.viewCenter.x + (sx - st.canvasWidthPx * 0.5) / st.scaleX,
        st.viewCenter.y - (sy - st.canvasHeightPx * 0.5) / st.scaleY
    )

    // ---- Tool Selection ----

    fun selectTool(tool: GeoTool) {
        val st = _uiState.value
        // If leaving SHOW_HIDE_OBJECT tool, apply toggled visibility cleanly
        if (st.activeTool == GeoTool.SHOW_HIDE_OBJECT && tool != GeoTool.SHOW_HIDE_OBJECT && st.showHidePendingIds.isNotEmpty()) {
            val updated = st.objects.map { o ->
                if (o.id in st.showHidePendingIds) o.copy(style = o.style.copy(showObject = !o.style.showObject)) else o
            }
            recomputeAndCommit(updated, status = "Updated visibility for ${st.showHidePendingIds.size} object(s)")
        }
        if (tool == GeoTool.CREATE_NEW_TOOL) {
            _uiState.update { it.copy(activeDialog = ActiveDialog.CreateNewTool, pendingStepIds = emptyList(), activeCustomMacroId = null) }
            return
        }
        _uiState.update { cur ->
            cur.copy(
                activeTool = tool,
                activeCustomMacroId = null,
                activeGroupTools = cur.activeGroupTools + (tool.group to tool),
                pendingStepIds = emptyList(),
                ghostPreviewWorld = null,
                selectionRect = null,
                marqueeMode = if (tool == GeoTool.MOVE) cur.marqueeMode else false,
                showHidePendingIds = emptySet(),
                styleCopySourceId = null,
                moveAroundCenterId = null,
                statusMessage = "${tool.label}: ${tool.helpText}"
            )
        }
    }

    fun selectCustomMacro(macroId: String) {
        val macro = _uiState.value.customMacros.find { it.id == macroId } ?: return
        _uiState.update {
            it.copy(
                activeCustomMacroId = macroId,
                pendingStepIds = emptyList(),
                statusMessage = "${macro.name}: ${macro.tooltip} (${macro.inputTypes.size} inputs)"
            )
        }
    }

    // ---- Canvas Touch / Tap / Drag Handling ----

    fun onCanvasTap(screenX: Float, screenY: Float) {
        val st = _uiState.value
        val rawWorld = screenToWorld(screenX, screenY, st)
        val snap = HitTestEngine.computeSnap(
            rawWorld,
            st.visibleObjects,
            st.preferences,
            st.scaleX,
            st.scaleY,
            xMin = st.xMinWorld,
            xMax = st.xMaxWorld,
            allObjects = st.objects
        )
        val world = snap.worldPos

        // Custom Macro Active?
        if (st.activeCustomMacroId != null) {
            handleCustomMacroTap(world, st)
            return
        }

        val hitFilter: (GeoObject) -> Boolean = if (
            st.activeTool == GeoTool.INTERSECT && st.pendingStepIds.isNotEmpty()
        ) {
            val firstId = st.pendingStepIds[0]
            ({ candidate: GeoObject -> candidate.id != firstId && candidate.type != GeoType.POINT })
        } else {
            ({ true })
        }
        val hit = HitTestEngine.findHitObject(
            worldPos = rawWorld,
            objects = st.visibleObjects,
            scaleX = st.scaleX,
            scaleY = st.scaleY,
            includeHidden = (st.activeTool == GeoTool.SHOW_HIDE_OBJECT),
            prefs = st.preferences,
            includeAxes = toolAcceptsAxes(st.activeTool),
            allObjects = st.objects,
            filter = hitFilter
        )

        // Execute OnClick script if tapping an object in Move mode
        if (st.activeTool == GeoTool.MOVE && hit != null && hit.style.onClickScript.isNotBlank()) {
            val scripted = CommandParser.executeScript(
                hit.style.onClickScript, st.objects, st.preferences, ++stepCounter, st.viewCenter, st.xMinWorld, st.xMaxWorld
            )
            recomputeAndCommit(scripted)
        }

        when (st.activeTool) {
            // 1. Move Group
            GeoTool.MOVE -> {
                _uiState.update {
                    it.copy(selectedObjectIds = if (hit != null) setOf(hit.id) else emptySet())
                }
            }
            GeoTool.MOVE_AROUND_POINT -> {
                val ptHit = HitTestEngine.findHitObject(rawWorld, st.visibleObjects, st.scaleX, st.scaleY) { it.type == GeoType.POINT }
                if (ptHit != null) {
                    _uiState.update { it.copy(moveAroundCenterId = ptHit.id, statusMessage = "Center set to ${ptHit.name}. Now drag any free point to rotate around ${ptHit.name}.") }
                } else {
                    val p = createFreePoint(world)
                    recomputeAndCommit(st.objects + p, status = "Center set to ${p.name}. Drag any point to rotate around it.")
                    _uiState.update { it.copy(moveAroundCenterId = p.id) }
                }
            }
            GeoTool.FREEHAND_SHAPE, GeoTool.PEN -> {
                // Single tap creates a point in freehand mode
                if (st.activeTool == GeoTool.FREEHAND_SHAPE) {
                    val p = createFreePoint(world)
                    recomputeAndCommit(st.objects + p)
                }
            }

            // 2. Point Group
            GeoTool.POINT -> {
                val vars = currentNumericVars(st.objects)
                val lookup = currentObjLookup(st.objects, vars)
                val hostId = snap.snappedObjectId ?: hit?.takeIf { it.type != GeoType.POINT }?.id
                if (snap.snappedIntersectionIds != null) {
                    val (i1, i2) = snap.snappedIntersectionIds
                    if (BuiltinAxes.isBuiltinAxisId(i1) && BuiltinAxes.isBuiltinAxisId(i2)) {
                        // Classic 5: placing a Point at the origin (0, 0) creates a movable FreePoint at (0, 0)
                        val pt = createFreePoint(Vec2(0.0, 0.0))
                        recomputeAndCommit(st.objects + pt)
                    } else {
                        val o1 = resolveObjOrAxis(i1, st.objects)
                        val o2 = resolveObjOrAxis(i2, st.objects)
                        val idx = computeIntersectIndex(o1, o2, world, st)
                        val cmd = if (o1 != null && o2 != null) "Intersect(${o1.name}, ${o2.name})" else "Intersect"
                        val pt = makeGeoObject(GeoType.POINT, GeoDefinition.IntersectPoint(i1, i2, idx, world), cmd)
                        recomputeAndCommit(st.objects + pt)
                    }
                } else if (hostId != null) {
                    val host = resolveObjOrAxis(hostId, st.objects)
                    val param = snap.snappedObjectParam ?: host?.let { GeometryMath.projectPointToHostParam(rawWorld, it.evaluated, vars, lookup)?.second } ?: 0.5
                    val pt = makeGeoObject(GeoType.POINT, GeoDefinition.PointOnObject(hostId, param), "Point(${host?.name ?: ""})")
                    recomputeAndCommit(st.objects + pt)
                } else {
                    val pt = createFreePoint(world)
                    recomputeAndCommit(st.objects + pt)
                }
            }
            GeoTool.POINT_ON_OBJECT -> {
                val vars = currentNumericVars(st.objects)
                val lookup = currentObjLookup(st.objects, vars)
                val tol = 22.0 / min(st.scaleX, st.scaleY).coerceAtLeast(1.0)
                val target = hit?.takeIf { it.type != GeoType.POINT }
                    ?: snap.snappedObjectId?.let { resolveObjOrAxis(it, st.objects) }
                    ?: findContainingRegion(rawWorld, st.visibleObjects)
                if (target != null) {
                    val proj = GeometryMath.projectPointToHostParam(rawWorld, target.evaluated, vars, lookup)
                    val rawParam = proj?.second ?: 0.5
                    val param = if (snap.snappedObjectId == target.id && snap.snappedObjectParam != null) {
                        snap.snappedObjectParam
                    } else if (BuiltinAxes.isBuiltinAxisId(target.id)) {
                        HitTestEngine.snapAxisParam(
                            rawParam = rawParam,
                            isXAxis = target.id == BuiltinAxes.X_AXIS_ID,
                            objects = st.visibleObjects,
                            prefs = st.preferences,
                            scaleX = st.scaleX,
                            scaleY = st.scaleY,
                            xMin = st.xMinWorld,
                            xMax = st.xMaxWorld,
                            allObjects = st.objects
                        )
                    } else rawParam
                    val distToEdge = proj?.let { (it.first - rawWorld).length() } ?: Double.MAX_VALUE
                    val isRegionInterior = GeometryMath.isPointInsideRegion(rawWorld, target.evaluated) && distToEdge > tol * 0.75
                    val offset = if (isRegionInterior) {
                        val anchor = GeometryMath.regionAnchorOf(target.evaluated)
                        if (anchor != null) rawWorld - anchor else null
                    } else null
                    val cmd = if (offset != null) "PointIn(${target.name})" else "Point(${target.name})"
                    val pt = makeGeoObject(GeoType.POINT, GeoDefinition.PointOnObject(target.id, param, interiorOffset = offset), cmd)
                    recomputeAndCommit(st.objects + pt)
                } else {
                    setStatus("Tap an existing line, axis, segment, circle, conic, function, or polygon.")
                }
            }
            GeoTool.ATTACH_DETACH -> {
                val vars = currentNumericVars(st.objects)
                val tol = 22.0 / min(st.scaleX, st.scaleY).coerceAtLeast(1.0)
                if (st.pendingStepIds.isEmpty()) {
                    if (hit?.type == GeoType.POINT) {
                        if (hit.definition is GeoDefinition.PointOnObject) {
                            // Detach immediately into FreePoint!
                            val pos = (hit.evaluated as? EvaluatedValue.PointVal)?.pos ?: world
                            val updated = st.objects.map { o ->
                                if (o.id == hit.id) o.copy(
                                    definition = GeoDefinition.FreePoint(pos.x, pos.y),
                                    style = o.style.copy(colorArgb = st.preferences.defaultStyles[ObjectCategory.FREE_POINT]?.colorArgb ?: 0xFF1565C0)
                                ) else o
                            }
                            recomputeAndCommit(updated, status = "Detached ${hit.name} into a free point.")
                        } else if (hit.definition is GeoDefinition.FreePoint) {
                            _uiState.update { it.copy(pendingStepIds = listOf(hit.id), statusMessage = "Now tap a line, circle, conic, or polygon to attach ${hit.name}.") }
                        } else {
                            setStatus("${hit.name} is a dependent point and cannot be attached to another object.")
                        }
                    } else setStatus("Select a point first.")
                } else {
                    val ptId = st.pendingStepIds.first()
                    val host = hit?.takeIf { it.type != GeoType.POINT }
                        ?: findContainingRegion(rawWorld, st.visibleObjects)
                    if (host != null) {
                        if (host.id == ptId || dependsOn(host.id, ptId, st.objects)) {
                            setStatus("Cannot attach ${st.objects.find { it.id == ptId }?.name ?: "point"} to ${host.name} (circular dependency).")
                            clearPending()
                            return
                        }
                        val ptObj = st.objects.find { it.id == ptId }
                        val pos = (ptObj?.evaluated as? EvaluatedValue.PointVal)?.pos ?: rawWorld
                        val lookup = currentObjLookup(st.objects, vars)
                        val proj = GeometryMath.projectPointToHostParam(pos, host.evaluated, vars, lookup)
                        val param = proj?.second ?: 0.5
                        val distToEdge = proj?.let { (it.first - pos).length() } ?: Double.MAX_VALUE
                        val offset = if (GeometryMath.isPointInsideRegion(pos, host.evaluated) && distToEdge > tol * 0.75) {
                            GeometryMath.regionAnchorOf(host.evaluated)?.let { pos - it }
                        } else null
                        val updated = st.objects.map { o ->
                            if (o.id == ptId) o.copy(
                                definition = GeoDefinition.PointOnObject(host.id, param, interiorOffset = offset),
                                style = o.style.copy(colorArgb = st.preferences.defaultStyles[ObjectCategory.POINT_ON_OBJECT]?.colorArgb ?: 0xFF00897B)
                            ) else o
                        }
                        recomputeAndCommit(updated, status = "Attached ${ptObj?.name} to ${host.name}.")
                        clearPending()
                    }
                }
            }
            GeoTool.INTERSECT -> {
                if (st.pendingStepIds.isEmpty()) {
                    val directHit = HitTestEngine.findDirectIntersection(
                        rawWorld = rawWorld,
                        objects = st.visibleObjects,
                        prefs = st.preferences,
                        scaleX = st.scaleX,
                        scaleY = st.scaleY,
                        xMin = st.xMinWorld,
                        xMax = st.xMaxWorld,
                        maxDistPx = 22.0,
                        allObjects = st.objects
                    )
                    if (directHit != null) {
                        val pt = makeGeoObject(
                            GeoType.POINT,
                            GeoDefinition.IntersectPoint(directHit.obj1.id, directHit.obj2.id, directHit.index, directHit.worldPos),
                            "Intersect(${directHit.obj1.name}, ${directHit.obj2.name})"
                        )
                        recomputeAndCommit(
                            st.objects + pt,
                            status = "Intersected ${directHit.obj1.name} and ${directHit.obj2.name}."
                        )
                    } else if (hit != null && hit.type != GeoType.POINT) {
                        _uiState.update {
                            it.copy(
                                pendingStepIds = listOf(hit.id),
                                statusMessage = "Selected ${hit.name}. Now select second object or an axis."
                            )
                        }
                    } else {
                        setStatus("Tap an intersection directly, or select two objects (including xAxis or yAxis).")
                    }
                } else {
                    val o1 = resolveObjOrAxis(st.pendingStepIds.first(), st.objects)
                    val o2 = hit?.takeIf { it.type != GeoType.POINT }
                    if (o1 != null && o2 != null && o1.id != o2.id) {
                        val vars = currentNumericVars(st.objects)
                        val lookup = currentObjLookup(st.objects, vars)
                        val pts = GeometryMath.intersectObjects(o1.evaluated, o2.evaluated, vars, st.xMinWorld, st.xMaxWorld, lookup)
                        if (pts.isEmpty()) {
                            setStatus("No intersection points between ${o1.name} and ${o2.name}.")
                        } else {
                            val existingNames = st.objects.map { it.name }.toMutableSet()
                            val created = pts.mapIndexed { idx, p ->
                                makeGeoObject(
                                    GeoType.POINT,
                                    GeoDefinition.IntersectPoint(o1.id, o2.id, idx, p),
                                    "Intersect(${o1.name}, ${o2.name})",
                                    existingNames
                                )
                            }
                            recomputeAndCommit(
                                st.objects + created,
                                status = "Found ${created.size} intersection point(s) of ${o1.name} and ${o2.name}."
                            )
                        }
                        clearPending()
                    } else if (o1 != null) {
                        setStatus("Select a second object or axis to intersect with ${o1.name}.")
                    } else {
                        clearPending()
                    }
                }
            }
            GeoTool.MIDPOINT_CENTER -> {
                if (hit != null && hit.type in setOf(GeoType.SEGMENT, GeoType.CIRCLE, GeoType.ARC, GeoType.CONIC, GeoType.POLYGON) && st.pendingStepIds.isEmpty()) {
                    val mp = makeGeoObject(GeoType.POINT, GeoDefinition.CenterOfObject(hit.id), "Midpoint(${hit.name})")
                    recomputeAndCommit(st.objects + mp)
                } else {
                    val (pt, extra) = getOrCreatePoint(hit, world, st, snap)
                    if (st.pendingStepIds.isEmpty()) {
                        if (extra != null) recomputeAndCommit(st.objects + extra)
                        _uiState.update { it.copy(pendingStepIds = listOf(pt.id), statusMessage = "Select second point.") }
                    } else {
                        val p1Id = st.pendingStepIds.first()
                        if (p1Id == pt.id) return
                        val list = if (extra != null) st.objects + extra else st.objects
                        val names = list.map { it.name }.toMutableSet()
                        val mp = makeGeoObject(GeoType.POINT, GeoDefinition.MidpointTwoPoints(p1Id, pt.id), "Midpoint", names)
                        recomputeAndCommit(list + mp)
                        clearPending()
                    }
                }
            }
            GeoTool.COMPLEX_NUMBER -> {
                val pt = makeGeoObject(GeoType.POINT, GeoDefinition.FreePoint(world.x, world.y, isComplex = true), "Complex", isComplex = true)
                recomputeAndCommit(st.objects + pt)
            }
            GeoTool.EXTREMUM -> {
                if (hit?.evaluated is EvaluatedValue.FunctionVal) {
                    val vars = currentNumericVars(st.objects)
                    val lookup = currentObjLookup(st.objects, vars)
                    val ex = ExpressionParser.findExtrema(hit.evaluated.expression, st.xMinWorld, st.xMaxWorld, vars, objectLookup = lookup)
                    if (ex.isEmpty()) setStatus("No local extrema found for ${hit.name} in current view.")
                    else {
                        val names = st.objects.map { it.name }.toMutableSet()
                        val pts = ex.indices.map { i -> makeGeoObject(GeoType.POINT, GeoDefinition.ExtremumPoint(hit.id, i), "Extremum(${hit.name})", names) }
                        recomputeAndCommit(st.objects + pts)
                    }
                } else setStatus("Tap a function graph (create one via Input bar, e.g. f(x) = x^3 - 3x).")
            }
            GeoTool.ROOTS -> {
                if (hit?.evaluated is EvaluatedValue.FunctionVal) {
                    val vars = currentNumericVars(st.objects)
                    val lookup = currentObjLookup(st.objects, vars)
                    val rs = ExpressionParser.findRoots(hit.evaluated.expression, st.xMinWorld, st.xMaxWorld, vars, objectLookup = lookup)
                    if (rs.isEmpty()) setStatus("No real roots found for ${hit.name} in current view.")
                    else {
                        val names = st.objects.map { it.name }.toMutableSet()
                        val pts = rs.indices.map { i -> makeGeoObject(GeoType.POINT, GeoDefinition.RootPoint(hit.id, i), "Root(${hit.name})", names) }
                        recomputeAndCommit(st.objects + pts)
                    }
                } else setStatus("Tap a function graph to find its x-axis roots.")
            }

            // 3. Line Group
            GeoTool.LINE -> twoPointTool(hit, world, st, GeoType.LINE, snap) { a, b -> GeoDefinition.LineTwoPoints(a, b) }
            GeoTool.SEGMENT -> twoPointTool(hit, world, st, GeoType.SEGMENT, snap) { a, b -> GeoDefinition.SegmentTwoPoints(a, b) }
            GeoTool.SEGMENT_FIXED_LENGTH -> {
                val (pt, extra) = getOrCreatePoint(hit, world, st, snap)
                if (extra != null) recomputeAndCommit(st.objects + extra)
                _uiState.update { it.copy(activeDialog = ActiveDialog.SegmentLength(pt.id)) }
            }
            GeoTool.RAY -> twoPointTool(hit, world, st, GeoType.RAY, snap) { a, b -> GeoDefinition.RayTwoPoints(a, b) }
            GeoTool.POLYLINE -> {
                val (pt, extra) = getOrCreatePoint(hit, world, st, snap)
                if (st.pendingStepIds.isNotEmpty() && (pt.id == st.pendingStepIds.last() || pt.id == st.pendingStepIds.first()) && st.pendingStepIds.size >= 2) {
                    val pl = makeGeoObject(GeoType.POLYLINE, GeoDefinition.PolylineDef(st.pendingStepIds), "Polyline")
                    recomputeAndCommit(st.objects + pl)
                    clearPending()
                } else if (st.pendingStepIds.lastOrNull() == pt.id) {
                    setStatus("Select a different next vertex for Polyline.")
                } else {
                    val base = if (extra != null) st.objects + extra else st.objects
                    if (extra != null) recomputeAndCommit(base)
                    _uiState.update { it.copy(pendingStepIds = it.pendingStepIds + pt.id, statusMessage = "Polyline: ${it.pendingStepIds.size + 1} vertices. Re-tap last vertex to finish.") }
                }
            }
            GeoTool.VECTOR -> twoPointTool(hit, world, st, GeoType.VECTOR, snap) { a, b -> GeoDefinition.VectorTwoPoints(a, b) }
            GeoTool.VECTOR_FROM_POINT -> {
                if (st.pendingStepIds.isEmpty()) {
                    if (hit?.type == GeoType.VECTOR) {
                        _uiState.update { it.copy(pendingStepIds = listOf(hit.id), statusMessage = "Vector ${hit.name} selected. Now select starting point.") }
                    } else {
                        val (pt, extra) = getOrCreatePoint(hit, world, st, snap)
                        if (extra != null) recomputeAndCommit(st.objects + extra)
                        _uiState.update { it.copy(pendingStepIds = listOf(pt.id), statusMessage = "Origin ${pt.name} selected. Now select an existing vector.") }
                    }
                } else {
                    val first = st.objects.find { it.id == st.pendingStepIds.first() } ?: run { clearPending(); return }
                    if (first.type == GeoType.VECTOR) {
                        val (origin, extra) = getOrCreatePoint(hit, world, st, snap)
                        val base = if (extra != null) st.objects + extra else st.objects
                        val names = base.map { it.name }.toMutableSet()
                        val tip = makeGeoObject(GeoType.POINT, GeoDefinition.TranslateByVector(origin.id, first.id), "Translate(${origin.name}, ${first.name})", names, explicitName = "${origin.name}'")
                        val vec = makeGeoObject(GeoType.VECTOR, GeoDefinition.VectorTwoPoints(origin.id, tip.id), "Vector(${origin.name}, ${tip.name})", names)
                        recomputeAndCommit(base + tip + vec)
                        clearPending()
                    } else if (hit?.type == GeoType.VECTOR) {
                        val names = st.objects.map { it.name }.toMutableSet()
                        val tip = makeGeoObject(GeoType.POINT, GeoDefinition.TranslateByVector(first.id, hit.id), "Translate(${first.name}, ${hit.name})", names, explicitName = "${first.name}'")
                        val vec = makeGeoObject(GeoType.VECTOR, GeoDefinition.VectorTwoPoints(first.id, tip.id), "Vector(${first.name}, ${tip.name})", names)
                        recomputeAndCommit(st.objects + tip + vec)
                        clearPending()
                    } else setStatus("Select an existing vector.")
                }
            }

            // 4. Special Lines Group
            GeoTool.PERPENDICULAR_LINE -> pointAndLineTool(hit, world, st, snap = snap) { p, l -> GeoDefinition.PerpendicularLine(p, l) }
            GeoTool.PARALLEL_LINE -> pointAndLineTool(hit, world, st, snap = snap) { p, l -> GeoDefinition.ParallelLine(p, l) }
            GeoTool.PERPENDICULAR_BISECTOR -> {
                if (hit?.type == GeoType.SEGMENT && st.pendingStepIds.isEmpty()) {
                    val line = makeGeoObject(GeoType.LINE, GeoDefinition.PerpendicularBisectorSegment(hit.id), "PerpendicularBisector(${hit.name})")
                    recomputeAndCommit(st.objects + line)
                } else {
                    twoPointTool(hit, world, st, GeoType.LINE, snap) { a, b -> GeoDefinition.PerpendicularBisectorPoints(a, b) }
                }
            }
            GeoTool.ANGLE_BISECTOR -> {
                val lineTypes = setOf(GeoType.LINE, GeoType.SEGMENT, GeoType.RAY)
                if (st.pendingStepIds.isEmpty()) {
                    if (hit != null && hit.type in lineTypes) {
                        _uiState.update { it.copy(pendingStepIds = listOf(hit.id), statusMessage = "Selected ${hit.name}. Select second line for angle bisectors.") }
                    } else {
                        threePointTool(hit, world, st, GeoType.LINE, snap) { a, b, c -> GeoDefinition.AngleBisectorPoints(a, b, c) }
                    }
                } else {
                    val first = resolveObjOrAxis(st.pendingStepIds.first(), st.objects)
                    if (first != null && first.type in lineTypes) {
                        if (hit != null && hit.type in lineTypes && hit.id != first.id) {
                            val names = st.objects.map { it.name }.toMutableSet()
                            val b1 = makeGeoObject(GeoType.LINE, GeoDefinition.AngleBisectorLines(first.id, hit.id, 0), "AngleBisector", names)
                            val b2 = makeGeoObject(GeoType.LINE, GeoDefinition.AngleBisectorLines(first.id, hit.id, 1), "AngleBisector", names)
                            recomputeAndCommit(st.objects + b1 + b2)
                            clearPending()
                        } else {
                            setStatus("Select a second line, segment, or ray.")
                        }
                    } else {
                        threePointTool(hit, world, st, GeoType.LINE, snap) { a, b, c -> GeoDefinition.AngleBisectorPoints(a, b, c) }
                    }
                }
            }
            GeoTool.TANGENTS -> {
                val lineTypes = setOf(GeoType.LINE, GeoType.SEGMENT, GeoType.RAY, GeoType.VECTOR)
                val conicTypes = setOf(GeoType.CIRCLE, GeoType.CONIC)
                if (st.pendingStepIds.isEmpty()) {
                    if (hit != null) {
                        _uiState.update { it.copy(pendingStepIds = listOf(hit.id), statusMessage = "Selected ${hit.name}. Now select a circle, conic, function, point, or parallel line.") }
                    } else {
                        val (pt, extra) = getOrCreatePoint(null, world, st, snap)
                        if (extra != null) recomputeAndCommit(st.objects + extra)
                        _uiState.update { it.copy(pendingStepIds = listOf(pt.id), statusMessage = "Selected ${pt.name}. Now select a circle, conic, or function.") }
                    }
                } else {
                    val o1 = resolveObjOrAxis(st.pendingStepIds.first(), st.objects)
                    val o2 = hit
                    if (o1 != null && o2 != null && o1.id != o2.id) {
                        val names = st.objects.map { it.name }.toMutableSet()
                        val created: List<GeoObject> = when {
                            o1.type == GeoType.CIRCLE && o2.type == GeoType.CIRCLE -> {
                                val c1 = o1.evaluated as? EvaluatedValue.CircleVal
                                val c2 = o2.evaluated as? EvaluatedValue.CircleVal
                                val count = if (c1 != null && c2 != null) GeometryMath.commonTangentsTwoCircles(c1, c2).size else 0
                                if (count == 0) {
                                    setStatus("No real common tangents between ${o1.name} and ${o2.name}.")
                                    emptyList()
                                } else {
                                    (0 until count).map { i -> makeGeoObject(GeoType.LINE, GeoDefinition.TangentTwoCircles(o1.id, o2.id, i), "Tangent(${o1.name}, ${o2.name})", names) }
                                }
                            }
                            o1.type in lineTypes && o2.type in conicTypes -> {
                                val line = GeometryMath.asInfiniteLine(o1.evaluated)
                                val count = when (val cev = o2.evaluated) {
                                    is EvaluatedValue.CircleVal -> if (line != null) GeometryMath.tangentsParallelToLineCircle(line, cev).size else 2
                                    is EvaluatedValue.ConicVal -> if (line != null) GeometryMath.tangentsParallelToLineConic(line, cev).size else 2
                                    else -> 0
                                }
                                if (count == 0) {
                                    setStatus("No real tangent to ${o2.name} parallel to ${o1.name}.")
                                    emptyList()
                                } else {
                                    (0 until count).map { i -> makeGeoObject(GeoType.LINE, GeoDefinition.TangentLineConic(o1.id, o2.id, i), "Tangent(${o1.name}, ${o2.name})", names) }
                                }
                            }
                            o2.type in lineTypes && o1.type in conicTypes -> {
                                val line = GeometryMath.asInfiniteLine(o2.evaluated)
                                val count = when (val cev = o1.evaluated) {
                                    is EvaluatedValue.CircleVal -> if (line != null) GeometryMath.tangentsParallelToLineCircle(line, cev).size else 2
                                    is EvaluatedValue.ConicVal -> if (line != null) GeometryMath.tangentsParallelToLineConic(line, cev).size else 2
                                    else -> 0
                                }
                                if (count == 0) {
                                    setStatus("No real tangent to ${o1.name} parallel to ${o2.name}.")
                                    emptyList()
                                } else {
                                    (0 until count).map { i -> makeGeoObject(GeoType.LINE, GeoDefinition.TangentLineConic(o2.id, o1.id, i), "Tangent(${o2.name}, ${o1.name})", names) }
                                }
                            }
                            o1.type == GeoType.POINT && o2.type == GeoType.FUNCTION ->
                                listOf(makeGeoObject(GeoType.LINE, GeoDefinition.TangentPointConic(o1.id, o2.id, 0), "Tangent(${o1.name}, ${o2.name})", names))
                            o2.type == GeoType.POINT && o1.type == GeoType.FUNCTION ->
                                listOf(makeGeoObject(GeoType.LINE, GeoDefinition.TangentPointConic(o2.id, o1.id, 0), "Tangent(${o2.name}, ${o1.name})", names))
                            (o1.type == GeoType.POINT && o2.type in conicTypes) || (o2.type == GeoType.POINT && o1.type in conicTypes) -> {
                                val (ptObj, conicObj) = if (o1.type == GeoType.POINT) o1 to o2 else o2 to o1
                                val pPos = (ptObj.evaluated as? EvaluatedValue.PointVal)?.pos
                                val count = if (pPos != null) {
                                    when (val cev = conicObj.evaluated) {
                                        is EvaluatedValue.CircleVal -> GeometryMath.tangentsPointToCircle(pPos, cev).size
                                        is EvaluatedValue.ConicVal -> GeometryMath.tangentsPointToConic(pPos, cev).size
                                        else -> 0
                                    }
                                } else 0
                                if (count == 0) {
                                    setStatus("${ptObj.name} lies inside ${conicObj.name} — no real tangents.")
                                    emptyList()
                                } else {
                                    (0 until count).map { i -> makeGeoObject(GeoType.LINE, GeoDefinition.TangentPointConic(ptObj.id, conicObj.id, i), "Tangent(${ptObj.name}, ${conicObj.name})", names) }
                                }
                            }
                            else -> {
                                setStatus("Select a point/line and a circle/conic/function, or two circles.")
                                emptyList()
                            }
                        }
                        if (created.isNotEmpty()) recomputeAndCommit(st.objects + created)
                        clearPending()
                    }
                }
            }
            GeoTool.POLAR_DIAMETER -> {
                val lineTypes = setOf(GeoType.LINE, GeoType.SEGMENT, GeoType.RAY, GeoType.VECTOR)
                val conicTypes = setOf(GeoType.CIRCLE, GeoType.CONIC)
                if (st.pendingStepIds.isEmpty()) {
                    val target = hit ?: createFreePoint(world).also { recomputeAndCommit(st.objects + it) }
                    _uiState.update { it.copy(pendingStepIds = listOf(target.id), statusMessage = "Selected ${target.name}. Now select a ${if (target.type in conicTypes) "point or line" else "circle or conic"}.") }
                } else {
                    val o1 = resolveObjOrAxis(st.pendingStepIds.first(), st.objects)
                    val o2 = hit
                    if (o1 != null && o2 != null && o1.id != o2.id) {
                        val conic = when {
                            o2.type in conicTypes -> o2
                            o1.type in conicTypes -> o1
                            else -> null
                        }
                        val subj = if (conic == o2) o1 else o2
                        if (conic == null || (subj.type != GeoType.POINT && subj.type !in lineTypes)) {
                            setStatus("Polar or Diameter Line requires a point or line and a circle/conic.")
                        } else {
                            val def = if (subj.type == GeoType.POINT) GeoDefinition.PolarLine(subj.id, conic.id) else GeoDefinition.DiameterLine(subj.id, conic.id)
                            val label = if (subj.type == GeoType.POINT) "Polar(${subj.name}, ${conic.name})" else "Diameter(${subj.name}, ${conic.name})"
                            val line = makeGeoObject(GeoType.LINE, def, label)
                            recomputeAndCommit(st.objects + line)
                        }
                        clearPending()
                    }
                }
            }
            GeoTool.BEST_FIT_LINE -> {
                if (hit?.type == GeoType.POINT) {
                    val next = (st.pendingStepIds + hit.id).distinct()
                    if (next.size >= 2 && hit.id in st.pendingStepIds) {
                        val line = makeGeoObject(GeoType.LINE, GeoDefinition.BestFitLineDef(next), "FitLine")
                        recomputeAndCommit(st.objects + line)
                        clearPending()
                    } else {
                        _uiState.update { it.copy(pendingStepIds = next, statusMessage = "Best Fit Line: ${next.size} points selected. Drag a box around points or re-tap a point to finish.") }
                    }
                }
            }
            GeoTool.LOCUS -> {
                if (st.pendingStepIds.isEmpty()) {
                    if (hit?.type == GeoType.POINT) {
                        _uiState.update { it.copy(pendingStepIds = listOf(hit.id), statusMessage = "Locus point ${hit.name} selected. Now tap a point on an object or a slider.") }
                    } else {
                        setStatus("Tap dependent point Q first, then driver point P on a path (or a slider).")
                    }
                } else {
                    val depId = st.pendingStepIds.first()
                    if (hit != null && hit.id != depId && (hit.definition is GeoDefinition.PointOnObject || hit.definition is GeoDefinition.SliderDef)) {
                        val loc = makeGeoObject(GeoType.LOCUS, GeoDefinition.LocusDef(depId, hit.id), "Locus")
                        recomputeAndCommit(st.objects + loc)
                        clearPending()
                    } else {
                        setStatus("Second object must be a point on a path (Point on Object) or a slider.")
                    }
                }
            }

            // 5. Polygon Group
            GeoTool.POLYGON, GeoTool.RIGID_POLYGON, GeoTool.VECTOR_POLYGON -> {
                // Classic 5: tapping an existing Polygon with Rigid/Vector Polygon creates a linked rigid/vector copy!
                if (st.pendingStepIds.isEmpty() && hit?.type == GeoType.POLYGON &&
                    (st.activeTool == GeoTool.RIGID_POLYGON || st.activeTool == GeoTool.VECTOR_POLYGON)
                ) {
                    val polyVal = hit.evaluated as? EvaluatedValue.PolygonVal
                    if (polyVal != null && polyVal.vertices.size >= 3) {
                        val shift = Vec2(1.5, 0.5)
                        val shifted = polyVal.vertices.map { it + shift }
                        val names = st.objects.map { it.name }.toMutableSet()
                        val created = mutableListOf<GeoObject>()
                        val vIds = mutableListOf<String>()
                        if (st.activeTool == GeoTool.RIGID_POLYGON) {
                            val p0 = shifted[0]; val p1 = shifted[1]
                            val v0 = makeGeoObject(GeoType.POINT, GeoDefinition.FreePoint(p0.x, p0.y), "Point", names)
                            val len = (p1 - p0).length().coerceAtLeast(1e-4)
                            val ang = atan2(p1.y - p0.y, p1.x - p0.x)
                            val v1 = makeGeoObject(GeoType.POINT, GeoDefinition.FixedLengthEndpoint(v0.id, len.toString(), ang), "RigidAnchor", names)
                            created.add(v0); created.add(v1); vIds.add(v0.id); vIds.add(v1.id)
                            val uAxis = (p1 - p0).normalized()
                            val vAxis = uAxis.perp()
                            for (i in 2 until shifted.size) {
                                val rel = shifted[i] - p0
                                val vk = makeGeoObject(GeoType.POINT, GeoDefinition.RigidPolygonVertex(v0.id, v1.id, rel.dot(uAxis), rel.dot(vAxis)), "RigidVertex", names)
                                created.add(vk); vIds.add(vk.id)
                            }
                            val poly = makeGeoObject(GeoType.POLYGON, GeoDefinition.PolygonDef(vIds), "RigidPolygon(${hit.name})", names)
                            created.add(poly)
                            for (i in vIds.indices) {
                                val s = makeGeoObject(GeoType.SEGMENT, GeoDefinition.SegmentTwoPoints(vIds[i], vIds[(i + 1) % vIds.size]), "Segment", names)
                                    .let { it.copy(style = it.style.copy(colorArgb = poly.style.colorArgb, auxiliary = true, showLabel = false)) }
                                created.add(s)
                            }
                            recomputeAndCommit(st.objects + created, status = "Created Rigid Polygon copy of ${hit.name}.")
                        } else {
                            for (p in shifted) {
                                val v = makeGeoObject(GeoType.POINT, GeoDefinition.FreePoint(p.x, p.y), "Point", names)
                                created.add(v); vIds.add(v.id)
                            }
                            val poly = makeGeoObject(GeoType.POLYGON, GeoDefinition.VectorPolygonDef(vIds), "VectorPolygon(${hit.name})", names)
                            created.add(poly)
                            for (i in vIds.indices) {
                                val s = makeGeoObject(GeoType.SEGMENT, GeoDefinition.SegmentTwoPoints(vIds[i], vIds[(i + 1) % vIds.size]), "Segment", names)
                                    .let { it.copy(style = it.style.copy(colorArgb = poly.style.colorArgb, auxiliary = true, showLabel = false)) }
                                created.add(s)
                            }
                            recomputeAndCommit(st.objects + created, status = "Created Vector Polygon copy of ${hit.name}.")
                        }
                        return
                    }
                }

                val (pt, extra) = getOrCreatePoint(hit, world, st, snap)
                if (st.pendingStepIds.size >= 3 && pt.id == st.pendingStepIds.first()) {
                    val vIds = st.pendingStepIds
                    val names = st.objects.map { it.name }.toMutableSet()
                    val created = mutableListOf<GeoObject>()
                    when (st.activeTool) {
                        GeoTool.RIGID_POLYGON -> {
                            // Convert vIds[1] to FixedLengthEndpoint (orbiting vIds[0]) and vIds[2..k] to RigidPolygonVertex!
                            val p0 = (st.objects.find { it.id == vIds[0] }?.evaluated as? EvaluatedValue.PointVal)?.pos ?: Vec2(0.0, 0.0)
                            val p1 = (st.objects.find { it.id == vIds[1] }?.evaluated as? EvaluatedValue.PointVal)?.pos ?: Vec2(1.0, 0.0)
                            val baseLen = (p1 - p0).length().coerceAtLeast(1e-4)
                            val initAng = atan2(p1.y - p0.y, p1.x - p0.x)
                            val uAxis = (p1 - p0).normalized()
                            val vAxis = uAxis.perp()
                            val updatedObjs = st.objects.map { o ->
                                val idx = vIds.indexOf(o.id)
                                when {
                                    idx == 1 -> o.copy(definition = GeoDefinition.FixedLengthEndpoint(vIds[0], baseLen.toString(), initAng))
                                    idx >= 2 -> {
                                        val pos = (o.evaluated as? EvaluatedValue.PointVal)?.pos ?: p0
                                        val rel = pos - p0
                                        o.copy(definition = GeoDefinition.RigidPolygonVertex(vIds[0], vIds[1], rel.dot(uAxis), rel.dot(vAxis)))
                                    }
                                    else -> o
                                }
                            }
                            val poly = makeGeoObject(GeoType.POLYGON, GeoDefinition.PolygonDef(vIds), "RigidPolygon", names)
                            created.add(poly)
                            for (i in vIds.indices) {
                                val s = makeGeoObject(GeoType.SEGMENT, GeoDefinition.SegmentTwoPoints(vIds[i], vIds[(i + 1) % vIds.size]), "Segment", names)
                                    .let { it.copy(style = it.style.copy(colorArgb = poly.style.colorArgb, auxiliary = true, showLabel = false)) }
                                created.add(s)
                            }
                            recomputeAndCommit(updatedObjs + created, status = "Rigid Polygon: drag ${st.objects.find { it.id == vIds[0] }?.name} to translate, ${st.objects.find { it.id == vIds[1] }?.name} to rotate.")
                        }
                        GeoTool.VECTOR_POLYGON -> {
                            val poly = makeGeoObject(GeoType.POLYGON, GeoDefinition.VectorPolygonDef(vIds), "VectorPolygon", names)
                            created.add(poly)
                            for (i in vIds.indices) {
                                val s = makeGeoObject(GeoType.SEGMENT, GeoDefinition.SegmentTwoPoints(vIds[i], vIds[(i + 1) % vIds.size]), "Segment", names)
                                    .let { it.copy(style = it.style.copy(colorArgb = poly.style.colorArgb, auxiliary = true, showLabel = false)) }
                                created.add(s)
                            }
                            recomputeAndCommit(st.objects + created, status = "Vector Polygon: drag ${st.objects.find { it.id == vIds[0] }?.name} to translate all vertices.")
                        }
                        else -> {
                            val poly = makeGeoObject(GeoType.POLYGON, GeoDefinition.PolygonDef(vIds), "Polygon", names)
                            created.add(poly)
                            for (i in vIds.indices) {
                                val s = makeGeoObject(GeoType.SEGMENT, GeoDefinition.SegmentTwoPoints(vIds[i], vIds[(i + 1) % vIds.size]), "Segment", names)
                                    .let { it.copy(style = it.style.copy(colorArgb = poly.style.colorArgb, auxiliary = true, showLabel = false)) }
                                created.add(s)
                            }
                            recomputeAndCommit(st.objects + created)
                        }
                    }
                    clearPending()
                } else if (pt.id in st.pendingStepIds) {
                    setStatus("Select a new vertex, or tap the first vertex (${st.objects.find { it.id == st.pendingStepIds.first() }?.name ?: "first"}) to close.")
                } else {
                    if (extra != null) recomputeAndCommit(st.objects + extra)
                    _uiState.update { it.copy(pendingStepIds = it.pendingStepIds + pt.id, statusMessage = "${st.activeTool.label}: ${it.pendingStepIds.size + 1} vertices. Tap first vertex to close.") }
                }
            }
            GeoTool.REGULAR_POLYGON -> {
                val (pt, extra) = getOrCreatePoint(hit, world, st, snap)
                if (extra != null) recomputeAndCommit(st.objects + extra)
                if (st.pendingStepIds.isEmpty()) {
                    _uiState.update { it.copy(pendingStepIds = listOf(pt.id), statusMessage = "Select second base vertex.") }
                } else {
                    val p1Id = st.pendingStepIds.first()
                    if (p1Id == pt.id) return
                    clearPending()
                    _uiState.update { it.copy(activeDialog = ActiveDialog.RegularPolygon(p1Id, pt.id)) }
                }
            }

            // 6. Circle & Arc Group
            GeoTool.CIRCLE_CENTER_POINT -> twoPointTool(hit, world, st, GeoType.CIRCLE, snap) { c, p -> GeoDefinition.CircleCenterPoint(c, p) }
            GeoTool.CIRCLE_CENTER_RADIUS -> {
                val (pt, extra) = getOrCreatePoint(hit, world, st, snap)
                if (extra != null) recomputeAndCommit(st.objects + extra)
                _uiState.update { it.copy(activeDialog = ActiveDialog.CircleRadius(pt.id)) }
            }
            GeoTool.COMPASS -> {
                if (st.pendingStepIds.isEmpty()) {
                    if (hit?.type == GeoType.SEGMENT || hit?.type == GeoType.CIRCLE) {
                        _uiState.update { it.copy(pendingStepIds = listOf("SEG:${hit.id}"), statusMessage = "Radius set from ${hit.name}. Now tap center point.") }
                    } else {
                        val (pt, extra) = getOrCreatePoint(hit, world, st, snap)
                        if (extra != null) recomputeAndCommit(st.objects + extra)
                        _uiState.update { it.copy(pendingStepIds = listOf(pt.id), statusMessage = "Select second radius point.") }
                    }
                } else if (st.pendingStepIds.size == 1 && st.pendingStepIds[0].startsWith("SEG:")) {
                    val refId = st.pendingStepIds[0].removePrefix("SEG:")
                    val (center, extra) = getOrCreatePoint(hit, world, st, snap)
                    val base = if (extra != null) st.objects + extra else st.objects
                    val c = makeGeoObject(GeoType.CIRCLE, GeoDefinition.CompassCircle(refId, null, refId, center.id), "Compass", base.map { it.name }.toMutableSet())
                    recomputeAndCommit(base + c)
                    clearPending()
                } else if (st.pendingStepIds.size == 1) {
                    val (pt, extra) = getOrCreatePoint(hit, world, st, snap)
                    if (pt.id == st.pendingStepIds.first()) return
                    if (extra != null) recomputeAndCommit(st.objects + extra)
                    _uiState.update { it.copy(pendingStepIds = it.pendingStepIds + pt.id, statusMessage = "Now select center point for compass circle.") }
                } else {
                    val (center, extra) = getOrCreatePoint(hit, world, st, snap)
                    val base = if (extra != null) st.objects + extra else st.objects
                    val c = makeGeoObject(GeoType.CIRCLE, GeoDefinition.CompassCircle(st.pendingStepIds[0], st.pendingStepIds[1], null, center.id), "Compass", base.map { it.name }.toMutableSet())
                    recomputeAndCommit(base + c)
                    clearPending()
                }
            }
            GeoTool.CIRCLE_THREE_POINTS -> threePointTool(hit, world, st, GeoType.CIRCLE, snap) { a, b, c -> GeoDefinition.CircleThreePoints(a, b, c) }
            GeoTool.SEMICIRCLE -> twoPointTool(hit, world, st, GeoType.ARC, snap) { a, b -> GeoDefinition.SemicircleDef(a, b) }
            GeoTool.CIRCULAR_ARC -> threePointTool(hit, world, st, GeoType.ARC, snap) { c, s, e -> GeoDefinition.CircularArcDef(c, s, e, false) }
            GeoTool.CIRCUMCIRCULAR_ARC -> threePointTool(hit, world, st, GeoType.ARC, snap) { a, b, c -> GeoDefinition.CircumcircularArcDef(a, b, c, false) }
            GeoTool.CIRCULAR_SECTOR -> threePointTool(hit, world, st, GeoType.SECTOR, snap) { c, s, e -> GeoDefinition.CircularArcDef(c, s, e, true) }
            GeoTool.CIRCUMCIRCULAR_SECTOR -> threePointTool(hit, world, st, GeoType.SECTOR, snap) { a, b, c -> GeoDefinition.CircumcircularArcDef(a, b, c, true) }

            // 7. Conic Group
            GeoTool.ELLIPSE -> threePointTool(hit, world, st, GeoType.CONIC, snap) { f1, f2, p -> GeoDefinition.EllipseDef(f1, f2, p) }
            GeoTool.HYPERBOLA -> threePointTool(hit, world, st, GeoType.CONIC, snap) { f1, f2, p -> GeoDefinition.HyperbolaDef(f1, f2, p) }
            GeoTool.PARABOLA -> pointAndLineTool(hit, world, st, GeoType.CONIC, snap) { f, d -> GeoDefinition.ParabolaDef(f, d) }
            GeoTool.CONIC_FIVE_POINTS -> {
                val (pt, extra) = getOrCreatePoint(hit, world, st, snap)
                if (pt.id in st.pendingStepIds) {
                    setStatus("Select 5 distinct points (${st.pendingStepIds.size}/5 selected).")
                    return
                }
                val base = if (extra != null) st.objects + extra else st.objects
                val next = st.pendingStepIds + pt.id
                if (next.size == 5) {
                    val conic = makeGeoObject(GeoType.CONIC, GeoDefinition.ConicFivePointsDef(next), "Conic", base.map { it.name }.toMutableSet())
                    recomputeAndCommit(base + conic)
                    clearPending()
                } else {
                    if (extra != null) recomputeAndCommit(base)
                    _uiState.update { it.copy(pendingStepIds = next, statusMessage = "Conic through 5 Points: ${next.size}/5 selected.") }
                }
            }

            // 8. Measure & Analyze Group
            GeoTool.ANGLE -> {
                val lineTypes = setOf(GeoType.LINE, GeoType.SEGMENT, GeoType.RAY)
                if (st.pendingStepIds.isEmpty()) {
                    if (hit?.type == GeoType.POLYGON) {
                        val vIds = (hit.definition as? GeoDefinition.PolygonDef)?.vertexIds
                            ?: (hit.definition as? GeoDefinition.VectorPolygonDef)?.vertexIds
                            ?: emptyList()
                        val polyVerts = (hit.evaluated as? EvaluatedValue.PolygonVal)?.vertices ?: emptyList()
                        val isCCW = GeometryMath.signedPolygonArea(polyVerts) >= 0.0
                        val names = st.objects.map { it.name }.toMutableSet()
                        val angles = vIds.indices.map { i ->
                            val prev = vIds[(i - 1 + vIds.size) % vIds.size]
                            val cur = vIds[i]
                            val next = vIds[(i + 1) % vIds.size]
                            val def = if (isCCW) GeoDefinition.AngleThreePoints(next, cur, prev) else GeoDefinition.AngleThreePoints(prev, cur, next)
                            makeGeoObject(GeoType.ANGLE, def, "Angle(${hit.name})", names)
                                .let { it.copy(style = it.style.copy(angleRange = AngleRange.ZERO_TO_180)) }
                        }
                        if (angles.isNotEmpty()) recomputeAndCommit(st.objects + angles)
                    } else if (hit != null && hit.type in lineTypes) {
                        _uiState.update { it.copy(pendingStepIds = listOf(hit.id), statusMessage = "Selected ${hit.name}. Select second line for angle.") }
                    } else {
                        threePointTool(hit, world, st, GeoType.ANGLE, snap) { a, b, c -> GeoDefinition.AngleThreePoints(a, b, c) }
                    }
                } else {
                    val first = resolveObjOrAxis(st.pendingStepIds.first(), st.objects)
                    if (first != null && first.type in lineTypes) {
                        if (hit != null && hit.type in lineTypes && hit.id != first.id) {
                            val ang = makeGeoObject(GeoType.ANGLE, GeoDefinition.AngleTwoLines(first.id, hit.id), "Angle(${first.name}, ${hit.name})")
                                .let { it.copy(style = it.style.copy(angleRange = AngleRange.ZERO_TO_180)) }
                            recomputeAndCommit(st.objects + ang)
                            clearPending()
                        } else {
                            setStatus("Select a second line, segment, or ray.")
                        }
                    } else {
                        threePointTool(hit, world, st, GeoType.ANGLE, snap) { a, b, c -> GeoDefinition.AngleThreePoints(a, b, c) }
                    }
                }
            }
            GeoTool.ANGLE_GIVEN_SIZE -> {
                val (pt, extra) = getOrCreatePoint(hit, world, st, snap)
                if (extra != null) recomputeAndCommit(st.objects + extra)
                if (st.pendingStepIds.isEmpty()) {
                    _uiState.update { it.copy(pendingStepIds = listOf(pt.id), statusMessage = "Select vertex point.") }
                } else {
                    val legId = st.pendingStepIds.first()
                    if (legId == pt.id) return
                    clearPending()
                    _uiState.update { it.copy(activeDialog = ActiveDialog.AngleGivenSize(legId, pt.id)) }
                }
            }
            GeoTool.DISTANCE_LENGTH -> {
                if (hit != null && hit.type in setOf(GeoType.SEGMENT, GeoType.POLYGON, GeoType.CIRCLE, GeoType.ARC, GeoType.POLYLINE) && st.pendingStepIds.isEmpty()) {
                    val txt = makeGeoObject(GeoType.TEXT, GeoDefinition.DistanceMeasure(hit.id, null, world), "Distance(${hit.name})")
                    recomputeAndCommit(st.objects + txt)
                } else if (hit != null) {
                    if (st.pendingStepIds.isEmpty()) {
                        _uiState.update { it.copy(pendingStepIds = listOf(hit.id), statusMessage = "Select second point, line, or circle.") }
                    } else {
                        val o1Id = st.pendingStepIds.first()
                        if (o1Id == hit.id) return
                        val txt = makeGeoObject(GeoType.TEXT, GeoDefinition.DistanceMeasure(o1Id, hit.id, world), "Distance")
                        recomputeAndCommit(st.objects + txt)
                        clearPending()
                    }
                }
            }
            GeoTool.AREA -> {
                val region = hit?.takeIf { it.type in setOf(GeoType.POLYGON, GeoType.CIRCLE, GeoType.CONIC, GeoType.SECTOR) }
                    ?: findContainingRegion(rawWorld, st.visibleObjects)
                if (region != null) {
                    val txt = makeGeoObject(GeoType.TEXT, GeoDefinition.AreaMeasure(region.id, world), "Area(${region.name})")
                    recomputeAndCommit(st.objects + txt)
                } else setStatus("Tap a polygon, circle, ellipse, or sector to measure its area.")
            }
            GeoTool.SLOPE -> {
                if (hit != null && hit.type in setOf(GeoType.LINE, GeoType.SEGMENT, GeoType.RAY)) {
                    val sl = makeGeoObject(GeoType.SLOPE, GeoDefinition.SlopeDef(hit.id), "Slope(${hit.name})")
                    recomputeAndCommit(st.objects + sl)
                } else setStatus("Tap a line, segment, or ray to display its slope triangle.")
            }
            GeoTool.CREATE_LIST -> {
                if (hit != null) {
                    val next = (st.pendingStepIds + hit.id).distinct()
                    if (hit.id in st.pendingStepIds && next.isNotEmpty()) {
                        val listObj = makeGeoObject(GeoType.LIST, GeoDefinition.ObjectListDef(next), "List")
                        recomputeAndCommit(st.objects + listObj, status = "Created list ${listObj.name}")
                        clearPending()
                    } else {
                        _uiState.update { it.copy(pendingStepIds = next, statusMessage = "Create List: ${next.size} objects selected. Drag a box or re-tap an object to finalize.") }
                    }
                }
            }
            GeoTool.RELATION -> {
                if (hit != null) {
                    if (st.pendingStepIds.isEmpty()) {
                        _uiState.update { it.copy(pendingStepIds = listOf(hit.id), statusMessage = "Relation: selected ${hit.name}. Select second object.") }
                    } else {
                        val o1 = resolveObjOrAxis(st.pendingStepIds.first(), st.objects)
                        if (o1 != null && o1.id != hit.id) {
                            val findings = GeometryMath.analyzeRelation(o1, hit, st.preferences)
                            clearPending()
                            _uiState.update { it.copy(activeDialog = ActiveDialog.RelationResult("${o1.name} and ${hit.name}", findings)) }
                        }
                    }
                }
            }
            GeoTool.FUNCTION_INSPECTOR -> {
                val func = hit?.takeIf { it.type == GeoType.FUNCTION } ?: st.objects.firstOrNull { it.type == GeoType.FUNCTION }
                if (func != null) {
                    _uiState.update { it.copy(activeDialog = ActiveDialog.FunctionInspector(func.id)) }
                } else setStatus("Create a function first (e.g. f(x) = x^2 - 2 in Input bar), then tap it.")
            }

            // 9. Transform Group
            GeoTool.REFLECT_ABOUT_LINE -> {
                if (st.pendingStepIds.isEmpty()) {
                    if (hit != null && !BuiltinAxes.isBuiltinAxisId(hit.id)) {
                        _uiState.update { it.copy(pendingStepIds = listOf(hit.id), statusMessage = "Select mirror line, segment, ray, or axis.") }
                    } else {
                        setStatus("Select an object to reflect first.")
                    }
                } else if (hit != null && hit.type in setOf(GeoType.LINE, GeoType.SEGMENT, GeoType.RAY)) {
                    val src = st.objects.find { it.id == st.pendingStepIds.first() }
                    if (src != null) {
                        val obj = makeGeoObject(src.type, GeoDefinition.ReflectAboutLine(src.id, hit.id), "Reflect(${src.name}, ${hit.name})", explicitName = "${src.name}'")
                        recomputeAndCommit(st.objects + obj)
                        clearPending()
                    }
                } else setStatus("Select a line, segment, ray, or axis as the mirror line.")
            }
            GeoTool.REFLECT_ABOUT_POINT -> {
                if (st.pendingStepIds.isEmpty()) {
                    if (hit != null) _uiState.update { it.copy(pendingStepIds = listOf(hit.id), statusMessage = "Select center point of symmetry.") }
                    else setStatus("Select an object to reflect first.")
                } else {
                    val (center, extra) = getOrCreatePoint(hit, world, st, snap)
                    val base = if (extra != null) st.objects + extra else st.objects
                    val src = base.find { it.id == st.pendingStepIds.first() }
                    if (src != null) {
                        val obj = makeGeoObject(src.type, GeoDefinition.ReflectAboutPoint(src.id, center.id), "Reflect", base.map { it.name }.toMutableSet(), explicitName = "${src.name}'")
                        recomputeAndCommit(base + obj)
                        clearPending()
                    }
                }
            }
            GeoTool.REFLECT_ABOUT_CIRCLE -> {
                if (st.pendingStepIds.isEmpty()) {
                    if (hit != null) _uiState.update { it.copy(pendingStepIds = listOf(hit.id), statusMessage = "Select inversion circle.") }
                    else setStatus("Select an object to invert first.")
                } else if (hit?.type == GeoType.CIRCLE) {
                    val src = st.objects.find { it.id == st.pendingStepIds.first() }
                    if (src != null) {
                        val outType = if (src.type == GeoType.LINE) GeoType.CIRCLE else src.type
                        val obj = makeGeoObject(outType, GeoDefinition.ReflectAboutCircle(src.id, hit.id), "Reflect(${src.name}, ${hit.name})", explicitName = "${src.name}'")
                        recomputeAndCommit(st.objects + obj)
                        clearPending()
                    }
                } else setStatus("Select a circle as the inversion mirror.")
            }
            GeoTool.ROTATE_AROUND_POINT -> {
                if (st.pendingStepIds.isEmpty()) {
                    if (hit != null) _uiState.update { it.copy(pendingStepIds = listOf(hit.id), statusMessage = "Select center of rotation.") }
                    else setStatus("Select an object to rotate first.")
                } else {
                    val (center, extra) = getOrCreatePoint(hit, world, st, snap)
                    if (extra != null) recomputeAndCommit(st.objects + extra)
                    val srcId = st.pendingStepIds.first()
                    clearPending()
                    _uiState.update { it.copy(activeDialog = ActiveDialog.RotateAroundPoint(srcId, center.id)) }
                }
            }
            GeoTool.TRANSLATE_BY_VECTOR -> {
                if (st.pendingStepIds.isEmpty()) {
                    if (hit != null) _uiState.update { it.copy(pendingStepIds = listOf(hit.id), statusMessage = "Select translation vector.") }
                    else setStatus("Select an object to translate first.")
                } else if (hit?.type == GeoType.VECTOR) {
                    val src = st.objects.find { it.id == st.pendingStepIds.first() }
                    if (src != null) {
                        val obj = makeGeoObject(src.type, GeoDefinition.TranslateByVector(src.id, hit.id), "Translate(${src.name}, ${hit.name})", explicitName = "${src.name}'")
                        recomputeAndCommit(st.objects + obj)
                        clearPending()
                    }
                } else setStatus("Select an existing vector for translation.")
            }
            GeoTool.DILATE_FROM_POINT -> {
                if (st.pendingStepIds.isEmpty()) {
                    if (hit != null) _uiState.update { it.copy(pendingStepIds = listOf(hit.id), statusMessage = "Select dilation center point.") }
                    else setStatus("Select an object to dilate first.")
                } else {
                    val (center, extra) = getOrCreatePoint(hit, world, st, snap)
                    if (extra != null) recomputeAndCommit(st.objects + extra)
                    val srcId = st.pendingStepIds.first()
                    clearPending()
                    _uiState.update { it.copy(activeDialog = ActiveDialog.DilateFromPoint(srcId, center.id)) }
                }
            }

            // 10. Interactive Controls & Annotation Group
            GeoTool.SLIDER -> _uiState.update { it.copy(activeDialog = ActiveDialog.CreateSlider((screenX / st.canvasWidthPx).coerceIn(0.05f, 0.7f), (screenY / st.canvasHeightPx).coerceIn(0.05f, 0.8f))) }
            GeoTool.TEXT -> _uiState.update { it.copy(activeDialog = ActiveDialog.CreateText(world)) }
            GeoTool.IMAGE -> _uiState.update { it.copy(pendingImagePos = world, statusMessage = "Select an image from Photo Picker...") }
            GeoTool.BUTTON -> _uiState.update { it.copy(activeDialog = ActiveDialog.CreateButton((screenX / st.canvasWidthPx).coerceIn(0.05f, 0.75f), (screenY / st.canvasHeightPx).coerceIn(0.05f, 0.85f))) }
            GeoTool.CHECK_BOX -> _uiState.update { it.copy(activeDialog = ActiveDialog.CreateCheckBox((screenX / st.canvasWidthPx).coerceIn(0.05f, 0.75f), (screenY / st.canvasHeightPx).coerceIn(0.05f, 0.85f))) }
            GeoTool.INPUT_BOX -> _uiState.update { it.copy(activeDialog = ActiveDialog.CreateInputBox((screenX / st.canvasWidthPx).coerceIn(0.05f, 0.65f), (screenY / st.canvasHeightPx).coerceIn(0.05f, 0.85f))) }

            // 11. View, Style & Custom Tools Group
            GeoTool.MOVE_GRAPHICS_VIEW -> {}
            GeoTool.ZOOM_IN -> smoothZoomAt(screenX, screenY, 1.3)
            GeoTool.ZOOM_OUT -> smoothZoomAt(screenX, screenY, 1.0 / 1.3)
            GeoTool.SHOW_HIDE_OBJECT -> {
                if (hit != null) {
                    _uiState.update { cur ->
                        val next = if (hit.id in cur.showHidePendingIds) cur.showHidePendingIds - hit.id else cur.showHidePendingIds + hit.id
                        cur.copy(showHidePendingIds = next, statusMessage = "Marked ${hit.name}. Switch tool to apply hide/show.")
                    }
                }
            }
            GeoTool.SHOW_HIDE_LABEL -> {
                if (hit != null) {
                    val updated = st.objects.map { o -> if (o.id == hit.id) o.copy(style = o.style.copy(showLabel = !o.style.showLabel)) else o }
                    recomputeAndCommit(updated, status = "Toggled label for ${hit.name}.")
                }
            }
            GeoTool.COPY_VISUAL_STYLE -> {
                if (hit != null) {
                    if (st.styleCopySourceId == null) {
                        _uiState.update { it.copy(styleCopySourceId = hit.id, statusMessage = "Copied style from ${hit.name}. Tap target objects to apply.") }
                    } else {
                        val src = st.objects.find { it.id == st.styleCopySourceId }
                        if (src != null) {
                            val updated = st.objects.map { o ->
                                if (o.id == hit.id) o.copy(
                                    style = o.style.copy(
                                        colorArgb = src.style.colorArgb,
                                        lineThickness = src.style.lineThickness,
                                        lineOpacity = src.style.lineOpacity,
                                        lineStyle = src.style.lineStyle,
                                        pointStyle = src.style.pointStyle,
                                        pointSize = src.style.pointSize,
                                        fillOpacity = src.style.fillOpacity,
                                        fillStyle = src.style.fillStyle,
                                        hatchAngleDeg = src.style.hatchAngleDeg,
                                        hatchSpacingPx = src.style.hatchSpacingPx,
                                        angleSizePx = src.style.angleSizePx,
                                        emphasizeRightAngle = src.style.emphasizeRightAngle,
                                        angleRange = src.style.angleRange
                                    )
                                ) else o
                            }
                            recomputeAndCommit(updated, status = "Applied style to ${hit.name}.")
                        }
                    }
                }
            }
            GeoTool.DELETE -> {
                if (hit != null) deleteObjectCascade(hit.id)
            }
            GeoTool.CREATE_NEW_TOOL -> _uiState.update { it.copy(activeDialog = ActiveDialog.CreateNewTool) }
        }
    }

    // ---- Dragging & Touch-Offset Magnifier Loupe ----

    fun onDragStart(screenX: Float, screenY: Float, offsetYAboveFingerPx: Float) {
        val st = _uiState.value
        val tool = st.activeTool
        val rawWorld = screenToWorld(screenX, screenY, st)

        when (tool) {
            GeoTool.FREEHAND_SHAPE, GeoTool.PEN -> {
                _uiState.update { it.copy(freehandStroke = listOf(rawWorld)) }
            }
            GeoTool.CREATE_LIST, GeoTool.BEST_FIT_LINE -> {
                _uiState.update { it.copy(selectionRect = rawWorld to rawWorld) }
            }
            GeoTool.MOVE, GeoTool.MOVE_AROUND_POINT -> {
                if (tool == GeoTool.MOVE && st.marqueeMode) {
                    draggingObjectId = null
                    dragStartWorld = rawWorld
                    _uiState.update { it.copy(selectionRect = rawWorld to rawWorld) }
                } else {
                    val hit = HitTestEngine.findHitObject(rawWorld, st.visibleObjects, st.scaleX, st.scaleY, allObjects = st.objects)
                    if (hit != null && !hit.style.fixed) {
                        draggingObjectId = hit.id
                        dragStartWorld = rawWorld
                        // Snapshot original coordinates for compound shapes, vector polygons, pen strokes, or multi-select batch translation
                        dragOrigPoints = st.objects.mapNotNull { o ->
                            (o.evaluated as? EvaluatedValue.PointVal)?.let { o.id to it.pos }
                        }.toMap()
                        dragOrigStrokes = st.objects.mapNotNull { o ->
                            (o.definition as? GeoDefinition.PenStrokeDef)?.let { o.id to it.points }
                        }.toMap()
                        pushUndoSnapshot()
                        val nextSel = if (hit.id in st.selectedObjectIds && st.selectedObjectIds.size > 1) {
                            st.selectedObjectIds
                        } else setOf(hit.id)
                        _uiState.update {
                            it.copy(
                                selectedObjectIds = nextSel,
                                loupe = if (hit.type == GeoType.POINT) TouchLoupeState(true, screenX, screenY, (hit.evaluated as? EvaluatedValue.PointVal)?.pos ?: rawWorld) else it.loupe
                            )
                        }
                    } else {
                        draggingObjectId = null
                        dragStartWorld = rawWorld
                    }
                }
            }
            GeoTool.POINT, GeoTool.POINT_ON_OBJECT, GeoTool.INTERSECT, GeoTool.COMPLEX_NUMBER -> {
                val targetWorld = screenToWorld(screenX, screenY - offsetYAboveFingerPx, st)
                val snap = computeLoupeSnap(targetWorld, st, tool)
                _uiState.update {
                    it.copy(loupe = TouchLoupeState(true, screenX, screenY, snap.worldPos, snap.snapLabel))
                }
            }
            else -> {
                dragStartWorld = rawWorld
                if (isGhostPreviewTool(tool) && st.pendingStepIds.isNotEmpty()) {
                    val targetWorld = screenToWorld(screenX, screenY - offsetYAboveFingerPx, st)
                    val snap = HitTestEngine.computeSnap(
                        targetWorld, st.visibleObjects, st.preferences, st.scaleX, st.scaleY,
                        xMin = st.xMinWorld, xMax = st.xMaxWorld, allObjects = st.objects
                    )
                    _uiState.update {
                        it.copy(
                            ghostPreviewWorld = snap.worldPos,
                            loupe = TouchLoupeState(true, screenX, screenY, snap.worldPos, snap.snapLabel)
                        )
                    }
                }
            }
        }
    }

    fun onDragMove(screenX: Float, screenY: Float, dxPx: Float, dyPx: Float, offsetYAboveFingerPx: Float) {
        val st = _uiState.value
        val world = screenToWorld(screenX, screenY, st)
        _uiState.update { it.copy(cursorWorldPos = world) }

        when (st.activeTool) {
            GeoTool.FREEHAND_SHAPE, GeoTool.PEN -> {
                _uiState.update { it.copy(freehandStroke = it.freehandStroke + world) }
            }
            GeoTool.CREATE_LIST, GeoTool.BEST_FIT_LINE -> {
                val start = st.selectionRect?.first ?: world
                _uiState.update { it.copy(selectionRect = start to world) }
            }
            GeoTool.MOVE_GRAPHICS_VIEW -> {
                // Check if dragging along X or Y axis to independently scale that axis!
                val axisPxX = st.canvasWidthPx * 0.5f + ((st.preferences.graphics.yAxis.crossAt - st.viewCenter.x) * st.scaleX).toFloat()
                val axisPxY = st.canvasHeightPx * 0.5f - ((st.preferences.graphics.xAxis.crossAt - st.viewCenter.y) * st.scaleY).toFloat()
                when {
                    abs(screenY - axisPxY) < 38f && abs(screenX - axisPxX) > 45f -> {
                        val sign = if (screenX > axisPxX) 1.0 else -1.0
                        scaleSingleAxis(true, 1.0 + sign * dxPx * 0.006)
                    }
                    abs(screenX - axisPxX) < 38f && abs(screenY - axisPxY) > 45f -> {
                        val sign = if (screenY < axisPxY) 1.0 else -1.0
                        scaleSingleAxis(false, 1.0 - sign * dyPx * 0.006)
                    }
                    else -> panView(dxPx, dyPx)
                }
            }
            GeoTool.MOVE -> {
                if (st.marqueeMode && st.selectionRect != null) {
                    val start = st.selectionRect.first
                    _uiState.update { it.copy(selectionRect = start to world) }
                } else {
                    val dragId = draggingObjectId
                    if (dragId != null) {
                        val obj = st.objects.find { it.id == dragId } ?: return
                        val targetScreenY = if (obj.type == GeoType.POINT) screenY - offsetYAboveFingerPx else screenY
                        val targetWorld = screenToWorld(screenX, targetScreenY, st)
                        val snap = HitTestEngine.computeSnap(
                            targetWorld,
                            st.visibleObjects,
                            st.preferences,
                            st.scaleX,
                            st.scaleY,
                            excludeIds = st.selectedObjectIds + dragId,
                            xMin = st.xMinWorld,
                            xMax = st.xMaxWorld,
                            allObjects = st.objects
                        )
                        val updated = moveDraggedObject(st.objects, obj, snap.worldPos, targetWorld, dragStartWorld ?: world, st.selectedObjectIds, st)
                        val eval = GeoKernel.evaluateAll(updated, st.preferences, st.xMinWorld, st.xMaxWorld, recordTraces = true)
                        val movedPtPos = (eval.find { it.id == dragId }?.evaluated as? EvaluatedValue.PointVal)?.pos ?: snap.worldPos
                        val loupeLabel = if (obj.definition is GeoDefinition.PointOnObject) {
                            val hostName = resolveObjOrAxis(obj.definition.hostId, st.objects)?.name
                            if (hostName != null) "On $hostName" else snap.snapLabel
                        } else {
                            snap.snapLabel
                        }
                        _uiState.update {
                            it.copy(
                                objects = eval,
                                loupe = if (obj.type == GeoType.POINT) TouchLoupeState(true, screenX, screenY, movedPtPos, loupeLabel) else it.loupe
                            )
                        }
                    } else {
                        // Dragging background pans canvas smoothly
                        panView(dxPx, dyPx)
                    }
                }
            }
            GeoTool.MOVE_AROUND_POINT -> {
                val dragId = draggingObjectId ?: return
                val centerId = st.moveAroundCenterId ?: return
                if (dragId == centerId) return
                val centerPos = (st.objects.find { it.id == centerId }?.evaluated as? EvaluatedValue.PointVal)?.pos ?: return
                val dragObj = st.objects.find { it.id == dragId } ?: return
                val movableIds = collectMovableFreePointIds(dragObj, st.objects) - centerId
                if (movableIds.isEmpty()) return
                val refStart = dragStartWorld ?: dragOrigPoints[dragId] ?: return
                val a0 = atan2(refStart.y - centerPos.y, refStart.x - centerPos.x)
                val a1 = atan2(world.y - centerPos.y, world.x - centerPos.x)
                val dAngle = a1 - a0
                val updated = st.objects.map { o ->
                    if (o.id in movableIds && o.definition is GeoDefinition.FreePoint) {
                        val orig = dragOrigPoints[o.id] ?: Vec2(o.definition.x, o.definition.y)
                        val rotated = GeometryMath.rotatePoint(orig, centerPos, dAngle)
                        o.copy(definition = o.definition.copy(x = rotated.x, y = rotated.y))
                    } else o
                }
                val eval = GeoKernel.evaluateAll(updated, st.preferences, st.xMinWorld, st.xMaxWorld, recordTraces = true)
                _uiState.update { it.copy(objects = eval) }
            }
            GeoTool.POINT, GeoTool.POINT_ON_OBJECT, GeoTool.INTERSECT, GeoTool.COMPLEX_NUMBER -> {
                val targetWorld = screenToWorld(screenX, screenY - offsetYAboveFingerPx, st)
                val snap = computeLoupeSnap(targetWorld, st, st.activeTool)
                _uiState.update {
                    it.copy(loupe = TouchLoupeState(true, screenX, screenY, snap.worldPos, snap.snapLabel))
                }
            }
            else -> {
                if (isGhostPreviewTool(st.activeTool) && st.pendingStepIds.isNotEmpty()) {
                    val targetWorld = screenToWorld(screenX, screenY - offsetYAboveFingerPx, st)
                    val snap = HitTestEngine.computeSnap(
                        targetWorld, st.visibleObjects, st.preferences, st.scaleX, st.scaleY,
                        xMin = st.xMinWorld, xMax = st.xMaxWorld, allObjects = st.objects
                    )
                    _uiState.update {
                        it.copy(
                            ghostPreviewWorld = snap.worldPos,
                            loupe = TouchLoupeState(true, screenX, screenY, snap.worldPos, snap.snapLabel)
                        )
                    }
                }
            }
        }
    }

    fun onDragEnd(screenX: Float, screenY: Float, offsetYAboveFingerPx: Float) {
        val st = _uiState.value
        when (st.activeTool) {
            GeoTool.FREEHAND_SHAPE -> {
                val pts = st.freehandStroke
                _uiState.update { it.copy(freehandStroke = emptyList()) }
                if (pts.size >= 2) {
                    val tol = 18.0 / min(st.scaleX, st.scaleY)
                    val names = st.objects.map { it.name }.toMutableSet()
                    val created = when (val shape = GeometryMath.recognizeFreehandShape(pts, tol)) {
                        is GeometryMath.RecognizedShape.PointShape -> listOf(makeGeoObject(GeoType.POINT, GeoDefinition.FreePoint(shape.p.x, shape.p.y), "FreehandPoint", names))
                        is GeometryMath.RecognizedShape.SegmentShape -> {
                            val a = makeGeoObject(GeoType.POINT, GeoDefinition.FreePoint(shape.p1.x, shape.p1.y), "Point", names)
                            val b = makeGeoObject(GeoType.POINT, GeoDefinition.FreePoint(shape.p2.x, shape.p2.y), "Point", names)
                            val s = makeGeoObject(GeoType.SEGMENT, GeoDefinition.SegmentTwoPoints(a.id, b.id), "FreehandSegment", names)
                            listOf(a, b, s)
                        }
                        is GeometryMath.RecognizedShape.CircleShape -> {
                            val c = makeGeoObject(GeoType.POINT, GeoDefinition.FreePoint(shape.center.x, shape.center.y), "Point", names)
                            val p = makeGeoObject(GeoType.POINT, GeoDefinition.FreePoint(shape.center.x + shape.radius, shape.center.y), "Point", names)
                            val ci = makeGeoObject(GeoType.CIRCLE, GeoDefinition.CircleCenterPoint(c.id, p.id), "FreehandCircle", names)
                            listOf(c, p, ci)
                        }
                        is GeometryMath.RecognizedShape.PolygonShape -> {
                            val vs = shape.vertices.map { v -> makeGeoObject(GeoType.POINT, GeoDefinition.FreePoint(v.x, v.y), "Point", names) }
                            val vIds = vs.map { it.id }
                            val poly = makeGeoObject(GeoType.POLYGON, GeoDefinition.PolygonDef(vIds), "FreehandPolygon", names)
                            val edges = vIds.indices.map { i ->
                                makeGeoObject(GeoType.SEGMENT, GeoDefinition.SegmentTwoPoints(vIds[i], vIds[(i + 1) % vIds.size]), "Segment", names)
                                    .let { it.copy(style = it.style.copy(colorArgb = poly.style.colorArgb, auxiliary = true, showLabel = false)) }
                            }
                            vs + poly + edges
                        }
                    }
                    recomputeAndCommit(st.objects + created, status = "Recognized geometric shape from sketch.")
                }
            }
            GeoTool.PEN -> {
                val pts = st.freehandStroke
                _uiState.update { it.copy(freehandStroke = emptyList()) }
                if (pts.size >= 2) {
                    val stroke = makeGeoObject(GeoType.PEN_STROKE, GeoDefinition.PenStrokeDef(pts), "PenStroke")
                    recomputeAndCommit(st.objects + stroke)
                }
            }
            GeoTool.BEST_FIT_LINE -> {
                val rect = st.selectionRect
                _uiState.update { it.copy(selectionRect = null) }
                if (rect != null) {
                    val inside = pointsInsideRect(rect.first, rect.second, st.visibleObjects)
                    if (inside.size >= 2) {
                        val line = makeGeoObject(GeoType.LINE, GeoDefinition.BestFitLineDef(inside.map { it.id }), "FitLine")
                        recomputeAndCommit(st.objects + line, status = "Created Best Fit Line from ${inside.size} points.")
                    }
                }
            }
            GeoTool.CREATE_LIST -> {
                val rect = st.selectionRect
                _uiState.update { it.copy(selectionRect = null) }
                if (rect != null) {
                    val inside = objectsInsideRect(rect.first, rect.second, st.visibleObjects)
                    if (inside.isNotEmpty()) {
                        val listObj = makeGeoObject(GeoType.LIST, GeoDefinition.ObjectListDef(inside.map { it.id }), "List")
                        recomputeAndCommit(st.objects + listObj, status = "Created list ${listObj.name} (${inside.size} items).")
                    }
                }
            }
            GeoTool.MOVE -> {
                val rect = st.selectionRect
                if (st.marqueeMode && rect != null) {
                    val selected = objectsInsideRect(rect.first, rect.second, st.visibleObjects).map { it.id }.toSet()
                    _uiState.update {
                        it.copy(
                            selectionRect = null,
                            selectedObjectIds = selected,
                            marqueeMode = false,
                            statusMessage = if (selected.isEmpty()) "No objects inside selection box." else "Selected ${selected.size} object(s)."
                        )
                    }
                } else {
                    val dragged = draggingObjectId?.let { id -> st.objects.find { it.id == id } }
                    if (dragged != null && dragged.style.onUpdateScript.isNotBlank()) {
                        val scripted = CommandParser.executeScript(
                            dragged.style.onUpdateScript, st.objects, st.preferences, ++stepCounter, st.viewCenter, st.xMinWorld, st.xMaxWorld
                        )
                        recomputeAndCommit(scripted, pushUndo = false)
                    }
                }
            }
            GeoTool.POINT, GeoTool.POINT_ON_OBJECT, GeoTool.INTERSECT, GeoTool.COMPLEX_NUMBER -> {
                if (st.loupe.active) {
                    _uiState.update { it.copy(loupe = TouchLoupeState(false)) }
                    onCanvasTap(screenX, screenY - offsetYAboveFingerPx)
                }
            }
            else -> {
                if (isGhostPreviewTool(st.activeTool) && st.ghostPreviewWorld != null) {
                    _uiState.update { it.copy(ghostPreviewWorld = null, loupe = TouchLoupeState(false)) }
                    onCanvasTap(screenX, screenY - offsetYAboveFingerPx)
                } else {
                    val dragged = draggingObjectId?.let { id -> st.objects.find { it.id == id } }
                    if (dragged != null && dragged.style.onUpdateScript.isNotBlank()) {
                        val scripted = CommandParser.executeScript(
                            dragged.style.onUpdateScript, st.objects, st.preferences, ++stepCounter, st.viewCenter, st.xMinWorld, st.xMaxWorld
                        )
                        recomputeAndCommit(scripted, pushUndo = false)
                    }
                }
            }
        }
        val hadDragged = draggingObjectId != null
        draggingObjectId = null
        dragStartWorld = null
        _uiState.update { it.copy(loupe = TouchLoupeState(false), ghostPreviewWorld = null, canUndo = undoStack.isNotEmpty()) }
        if (hadDragged) scheduleAutosave(700L)
    }

    private fun isGhostPreviewTool(tool: GeoTool): Boolean = tool in setOf(
        GeoTool.LINE, GeoTool.SEGMENT, GeoTool.RAY, GeoTool.VECTOR,
        GeoTool.PERPENDICULAR_BISECTOR, GeoTool.COMPASS,
        GeoTool.CIRCLE_CENTER_POINT, GeoTool.CIRCLE_THREE_POINTS, GeoTool.SEMICIRCLE,
        GeoTool.CIRCULAR_ARC, GeoTool.CIRCULAR_SECTOR, GeoTool.CIRCUMCIRCULAR_ARC, GeoTool.CIRCUMCIRCULAR_SECTOR,
        GeoTool.ELLIPSE, GeoTool.HYPERBOLA, GeoTool.PARABOLA,
        GeoTool.POLYGON, GeoTool.RIGID_POLYGON, GeoTool.VECTOR_POLYGON, GeoTool.REGULAR_POLYGON,
        GeoTool.POLYLINE, GeoTool.PERPENDICULAR_LINE, GeoTool.PARALLEL_LINE,
        GeoTool.MIDPOINT_CENTER, GeoTool.ANGLE
    )

    private fun moveDraggedObject(
        objects: List<GeoObject>,
        obj: GeoObject,
        snappedPos: Vec2,
        rawTarget: Vec2,
        startWorld: Vec2,
        selectedIds: Set<String>,
        st: GeoGebraUiState
    ): List<GeoObject> {
        val delta = rawTarget - startWorld
        val vars = currentNumericVars(objects)
        // 1. Batch drag when multiple objects are selected via Marquee!
        if (selectedIds.size > 1 && obj.id in selectedIds) {
            val allMovable = selectedIds.flatMap { sid ->
                val so = objects.find { it.id == sid }
                if (so != null && !so.style.fixed) collectMovableFreePointIds(so, objects) else emptySet()
            }.toSet()
            return objects.map { o ->
                if (o.id in allMovable && o.definition is GeoDefinition.FreePoint && !o.style.fixed) {
                    val orig = dragOrigPoints[o.id] ?: Vec2(o.definition.x, o.definition.y)
                    o.copy(definition = o.definition.copy(x = orig.x + delta.x, y = orig.y + delta.y))
                } else o
            }
        }
        // 2. Classic 5 VectorPolygon: ONLY dragging the FIRST vertex (or the polygon body) translates all vertices rigidly!
        //    Dragging vertices 2..k moves only that single vertex (deforming the polygon freely).
        val vectorPoly = objects.firstOrNull { o ->
            val def = o.definition as? GeoDefinition.VectorPolygonDef
            def != null && (o.id == obj.id || def.vertexIds.firstOrNull() == obj.id)
        }
        if (vectorPoly != null) {
            val vIds = (vectorPoly.definition as GeoDefinition.VectorPolygonDef).vertexIds.toSet()
            return objects.map { o ->
                if (o.id in vIds && o.definition is GeoDefinition.FreePoint && !o.style.fixed) {
                    val orig = dragOrigPoints[o.id] ?: Vec2(o.definition.x, o.definition.y)
                    o.copy(definition = o.definition.copy(x = orig.x + delta.x, y = orig.y + delta.y))
                } else o
            }
        }
        // 3. Single-object direct definitions (Points, FixedLengthEndpoint orbiting, PointOnObject / PointInRegion, Text/Measures, PenStroke)
        when (val def = obj.definition) {
            is GeoDefinition.FreePoint -> return objects.map { o ->
                if (o.id == obj.id) o.copy(definition = def.copy(x = snappedPos.x, y = snappedPos.y)) else o
            }
            is GeoDefinition.FixedLengthEndpoint -> {
                val startPt = (objects.find { it.id == def.startPointId }?.evaluated as? EvaluatedValue.PointVal)?.pos ?: return objects
                val nextAngle = atan2(rawTarget.y - startPt.y, rawTarget.x - startPt.x)
                return objects.map { o ->
                    if (o.id == obj.id) o.copy(definition = def.copy(angleRad = nextAngle)) else o
                }
            }
            is GeoDefinition.PointOnObject -> {
                val host = resolveObjOrAxis(def.hostId, objects)?.evaluated ?: return objects
                return objects.map { o ->
                    if (o.id != obj.id) o
                    else if (def.interiorOffset != null) {
                        val clamped = GeometryMath.clampPointToRegion(rawTarget, host)
                        val anchor = GeometryMath.regionAnchorOf(host)
                        if (clamped != null && anchor != null) o.copy(definition = def.copy(interiorOffset = clamped - anchor)) else o
                    } else {
                        val lookup = currentObjLookup(objects, vars)
                        val proj = GeometryMath.projectPointToHostParam(rawTarget, host, vars, lookup)
                        if (proj != null) {
                            val nextParam = if (BuiltinAxes.isBuiltinAxisId(def.hostId)) {
                                HitTestEngine.snapAxisParam(
                                    rawParam = proj.second,
                                    isXAxis = def.hostId == BuiltinAxes.X_AXIS_ID,
                                    objects = objects,
                                    prefs = st.preferences,
                                    scaleX = st.scaleX,
                                    scaleY = st.scaleY,
                                    xMin = st.xMinWorld,
                                    xMax = st.xMaxWorld,
                                    excludeIds = setOf(obj.id),
                                    allObjects = objects
                                )
                            } else proj.second
                            o.copy(definition = def.copy(param = nextParam))
                        } else o
                    }
                }
            }
            is GeoDefinition.TextDef -> return objects.map { o ->
                if (o.id == obj.id) o.copy(definition = def.copy(worldPos = rawTarget)) else o
            }
            is GeoDefinition.DistanceMeasure -> return objects.map { o ->
                if (o.id == obj.id) o.copy(definition = def.copy(worldPos = rawTarget)) else o
            }
            is GeoDefinition.AreaMeasure -> return objects.map { o ->
                if (o.id == obj.id) o.copy(definition = def.copy(worldPos = rawTarget)) else o
            }
            is GeoDefinition.PenStrokeDef -> {
                val origPts = dragOrigStrokes[obj.id] ?: def.points
                val moved = origPts.map { it + delta }
                return objects.map { o ->
                    if (o.id == obj.id) o.copy(definition = def.copy(points = moved)) else o
                }
            }
            else -> {
                // 4. Dragging a compound shape (Segment, Line, Ray, Vector, Circle, Polygon, Polyline, Image)
                //    translates all of its movable defining free points rigidly, just like GeoGebra Classic 5!
                val movableIds = collectMovableFreePointIds(obj, objects)
                if (movableIds.isNotEmpty()) {
                    return objects.map { o ->
                        if (o.id in movableIds && o.definition is GeoDefinition.FreePoint && !o.style.fixed) {
                            val orig = dragOrigPoints[o.id] ?: Vec2(o.definition.x, o.definition.y)
                            o.copy(definition = o.definition.copy(x = orig.x + delta.x, y = orig.y + delta.y))
                        } else o
                    }
                }
                return objects
            }
        }
    }

    private fun objectsInsideRect(a: Vec2, b: Vec2, objects: List<GeoObject>): List<GeoObject> {
        val minX = min(a.x, b.x); val maxX = max(a.x, b.x)
        val minY = min(a.y, b.y); val maxY = max(a.y, b.y)
        fun inBox(p: Vec2) = p.x in minX..maxX && p.y in minY..maxY
        return objects.filter { o ->
            if (!o.isVisibleEvaluated || !o.style.selectionAllowed) return@filter false
            when (val ev = o.evaluated) {
                is EvaluatedValue.PointVal -> inBox(ev.pos)
                is EvaluatedValue.SegmentVal -> inBox(ev.p1) || inBox(ev.p2) || inBox((ev.p1 + ev.p2) * 0.5)
                is EvaluatedValue.VectorVal -> inBox(ev.start) || inBox(ev.end)
                is EvaluatedValue.PolygonVal -> ev.vertices.any(::inBox)
                is EvaluatedValue.PolylineVal -> ev.points.any(::inBox)
                is EvaluatedValue.CircleVal -> inBox(ev.center)
                is EvaluatedValue.ArcVal -> inBox(ev.center)
                is EvaluatedValue.TextVal -> inBox(ev.worldPos)
                is EvaluatedValue.AngleVal -> inBox(ev.vertex)
                is EvaluatedValue.ParametricCurveVal -> ev.points.any(::inBox)
                is EvaluatedValue.IntegralVal -> inBox(ev.labelPos)
                else -> false
            }
        }
    }

    private fun pointsInsideRect(a: Vec2, b: Vec2, objects: List<GeoObject>): List<GeoObject> {
        val minX = min(a.x, b.x); val maxX = max(a.x, b.x)
        val minY = min(a.y, b.y); val maxY = max(a.y, b.y)
        return objects.filter { o ->
            val p = (o.evaluated as? EvaluatedValue.PointVal)?.pos ?: return@filter false
            p.x in minX..maxX && p.y in minY..maxY
        }
    }

    // ---- Dialog Completion Handlers ----

    fun dismissDialog() = _uiState.update { it.copy(activeDialog = ActiveDialog.None) }

    fun confirmSegmentLength(startPointId: String, lengthExpr: String) {
        val st = _uiState.value
        val names = st.objects.map { it.name }.toMutableSet()
        val endPt = makeGeoObject(GeoType.POINT, GeoDefinition.FixedLengthEndpoint(startPointId, lengthExpr, 0.0), "Endpoint", names)
        val seg = makeGeoObject(GeoType.SEGMENT, GeoDefinition.SegmentTwoPoints(startPointId, endPt.id), "Segment($lengthExpr)", names)
        recomputeAndCommit(st.objects + endPt + seg)
        dismissDialog()
    }

    fun confirmRegularPolygon(p1Id: String, p2Id: String, sidesExpr: String) {
        val st = _uiState.value
        val trimmed = sidesExpr.trim().ifBlank { "4" }
        val literal = trimmed.toIntOrNull()
        val names = st.objects.map { it.name }.toMutableSet()
        if (literal != null) {
            val n = literal.coerceIn(3, 64)
            val created = mutableListOf<GeoObject>()
            val vIds = mutableListOf(p1Id, p2Id)
            for (k in 2 until n) {
                val v = makeGeoObject(GeoType.POINT, GeoDefinition.RegularPolygonVertex(p1Id, p2Id, n, k), "RegularPolygon vertex", names)
                created.add(v); vIds.add(v.id)
            }
            val poly = makeGeoObject(GeoType.POLYGON, GeoDefinition.PolygonDef(vIds), "RegularPolygon($n)", names)
            created.add(poly)
            for (i in vIds.indices) {
                val s = makeGeoObject(GeoType.SEGMENT, GeoDefinition.SegmentTwoPoints(vIds[i], vIds[(i + 1) % vIds.size]), "Segment", names)
                    .let { it.copy(style = it.style.copy(colorArgb = poly.style.colorArgb, auxiliary = true, showLabel = false)) }
                created.add(s)
            }
            recomputeAndCommit(st.objects + created)
        } else {
            val poly = makeGeoObject(GeoType.POLYGON, GeoDefinition.DynamicRegularPolygonDef(p1Id, p2Id, trimmed), "RegularPolygon($trimmed)", names)
            recomputeAndCommit(st.objects + poly, status = "Created dynamic regular polygon with $trimmed sides.")
        }
        dismissDialog()
    }

    fun confirmCircleRadius(centerId: String, radiusExpr: String) {
        val st = _uiState.value
        val c = makeGeoObject(GeoType.CIRCLE, GeoDefinition.CircleCenterRadius(centerId, radiusExpr), "Circle($radiusExpr)")
        recomputeAndCommit(st.objects + c)
        dismissDialog()
    }

    fun confirmAngleGivenSize(legPointId: String, vertexId: String, angleExpr: String, ccw: Boolean) {
        val st = _uiState.value
        val names = st.objects.map { it.name }.toMutableSet()
        val legName = st.objects.find { it.id == legPointId }?.name ?: "A"
        val rotPt = makeGeoObject(GeoType.POINT, GeoDefinition.AngleGivenSizePoint(legPointId, vertexId, angleExpr, ccw), "Rotate", names, explicitName = "${legName}'")
        val ang = makeGeoObject(
            GeoType.ANGLE,
            if (ccw) GeoDefinition.AngleThreePoints(legPointId, vertexId, rotPt.id) else GeoDefinition.AngleThreePoints(rotPt.id, vertexId, legPointId),
            "Angle($angleExpr)",
            names
        )
        recomputeAndCommit(st.objects + rotPt + ang)
        dismissDialog()
    }

    fun confirmRotate(sourceId: String, centerId: String, angleExpr: String, ccw: Boolean) {
        val st = _uiState.value
        val src = st.objects.find { it.id == sourceId } ?: return
        val obj = makeGeoObject(src.type, GeoDefinition.RotateAroundPoint(sourceId, centerId, angleExpr, ccw), "Rotate(${src.name}, $angleExpr)", explicitName = "${src.name}'")
        recomputeAndCommit(st.objects + obj)
        dismissDialog()
    }

    fun confirmDilate(sourceId: String, centerId: String, factorExpr: String) {
        val st = _uiState.value
        val src = st.objects.find { it.id == sourceId } ?: return
        val obj = makeGeoObject(src.type, GeoDefinition.DilateFromPoint(sourceId, centerId, factorExpr), "Dilate(${src.name}, $factorExpr)", explicitName = "${src.name}'")
        recomputeAndCommit(st.objects + obj)
        dismissDialog()
    }

    fun confirmCreateSlider(
        name: String,
        minVal: Double,
        maxVal: Double,
        increment: Double,
        isAngle: Boolean,
        isInteger: Boolean = false,
        horizontal: Boolean,
        widthPx: Float,
        speed: Double,
        repeatMode: SliderRepeatMode,
        screenFracX: Float,
        screenFracY: Float
    ) {
        val st = _uiState.value
        val lo = min(minVal, maxVal)
        val hi = max(minVal, maxVal).let { if (it <= lo) lo + 1.0 else it }
        val finalMin = if (isAngle) Math.toRadians(lo) else if (isInteger) lo.roundToInt().toDouble() else lo
        val finalMax = if (isAngle) Math.toRadians(hi) else if (isInteger) hi.roundToInt().toDouble() else hi
        val finalInc = when {
            isAngle -> Math.toRadians(increment.coerceAtLeast(0.1))
            isInteger -> max(1.0, increment.roundToInt().toDouble())
            else -> increment.coerceAtLeast(0.001)
        }
        val initVal = when {
            isAngle -> Math.toRadians(45.0).coerceIn(finalMin, finalMax)
            isInteger -> ((finalMin + finalMax) * 0.5).roundToInt().toDouble().coerceIn(finalMin, finalMax)
            else -> ((finalMin + finalMax) * 0.5).coerceIn(finalMin, finalMax)
        }
        val def = GeoDefinition.SliderDef(
            value = initVal,
            min = finalMin,
            max = finalMax,
            increment = finalInc,
            isAngle = isAngle,
            isInteger = isInteger,
            horizontal = horizontal,
            widthPx = widthPx,
            speed = speed,
            repeatMode = repeatMode,
            screenFracX = screenFracX,
            screenFracY = screenFracY
        )
        val obj = makeGeoObject(GeoType.SLIDER, def, "Slider", explicitName = name.ifBlank { null })
        recomputeAndCommit(st.objects + obj)
        dismissDialog()
    }

    fun confirmCreateText(template: String, worldPos: Vec2, isLatex: Boolean) {
        val st = _uiState.value
        val obj = makeGeoObject(GeoType.TEXT, GeoDefinition.TextDef(template, worldPos, isLatex), "Text")
        recomputeAndCommit(st.objects + obj)
        dismissDialog()
    }

    fun confirmCreateButton(caption: String, script: String, fx: Float, fy: Float) {
        val st = _uiState.value
        val obj = makeGeoObject(GeoType.BUTTON, GeoDefinition.ButtonDef(caption, script, fx, fy), "Button")
        recomputeAndCommit(st.objects + obj)
        dismissDialog()
    }

    fun confirmCreateCheckBox(caption: String, boundIds: List<String>, fx: Float, fy: Float) {
        val st = _uiState.value
        val obj = makeGeoObject(GeoType.BOOLEAN, GeoDefinition.CheckBoxDef(caption, true, boundIds, fx, fy), "CheckBox")
        recomputeAndCommit(st.objects + obj)
        dismissDialog()
    }

    fun confirmCreateInputBox(caption: String, linkedObjectId: String, fx: Float, fy: Float) {
        val st = _uiState.value
        val obj = makeGeoObject(GeoType.INPUT_BOX, GeoDefinition.InputBoxDef(caption, linkedObjectId, fx, fy), "InputBox")
        recomputeAndCommit(st.objects + obj)
        dismissDialog()
    }

    fun onImagePicked(uri: Uri?) {
        val st = _uiState.value
        val pos = st.pendingImagePos ?: st.viewCenter
        _uiState.update { it.copy(pendingImagePos = null) }
        if (uri == null) return
        val names = st.objects.map { it.name }.toMutableSet()
        val c1 = makeGeoObject(GeoType.POINT, GeoDefinition.FreePoint(pos.x, pos.y), "Corner1", names)
        val c2 = makeGeoObject(GeoType.POINT, GeoDefinition.FreePoint(pos.x + 3.0, pos.y), "Corner2", names)
        val c4 = makeGeoObject(GeoType.POINT, GeoDefinition.FreePoint(pos.x, pos.y + 2.2), "Corner4", names)
        val img = makeGeoObject(GeoType.IMAGE, GeoDefinition.ImageDef(uri.toString(), c1.id, c2.id, c4.id), "Image", names)
        recomputeAndCommit(st.objects + c1 + c2 + c4 + img, status = "Inserted image anchored to ${c1.name}, ${c2.name}, ${c4.name}.")
    }

    fun confirmCreateCustomMacro(name: String, commandName: String, tooltip: String, inputIds: List<String>, outputIds: List<String>) {
        val st = _uiState.value
        val byId = st.objects.associateBy { it.id }
        val inputSet = inputIds.toSet()
        val neededIds = LinkedHashSet<String>()
        fun collectAncestors(id: String) {
            if (id in inputSet || id in neededIds) return
            val obj = byId[id] ?: return
            for (pid in obj.definition.parentIds()) collectAncestors(pid)
            neededIds.add(id)
        }
        outputIds.forEach { collectAncestors(it) }
        val steps = neededIds.mapNotNull { id ->
            val o = byId[id] ?: return@mapNotNull null
            MacroStepSpec(id, o.definition, o.style, id in outputIds)
        }
        val macro = CustomMacroTool(
            id = UUID.randomUUID().toString(),
            name = name.ifBlank { "CustomTool" },
            commandName = commandName.ifBlank { name.replace(" ", "") },
            tooltip = tooltip.ifBlank { "Select ${inputIds.size} input objects" },
            inputTypes = inputIds.mapNotNull { byId[it]?.type },
            inputIds = inputIds,
            outputIds = outputIds,
            stepDefinitions = steps
        )
        _uiState.update {
            it.copy(
                customMacros = it.customMacros + macro,
                activeCustomMacroId = macro.id,
                activeDialog = ActiveDialog.None,
                statusMessage = "Created custom tool '${macro.name}' (${macro.commandName})!"
            )
        }
    }

    private fun handleCustomMacroTap(world: Vec2, st: GeoGebraUiState) {
        val macro = st.customMacros.find { it.id == st.activeCustomMacroId } ?: return
        val stepIdx = st.pendingStepIds.size
        val expectedType = macro.inputTypes.getOrNull(stepIdx) ?: GeoType.POINT
        val hit = HitTestEngine.findHitObject(world, st.visibleObjects, st.scaleX, st.scaleY, allObjects = st.objects) { it.type == expectedType }
        val chosenId = if (hit != null) {
            hit.id
        } else if (expectedType == GeoType.POINT) {
            val p = createFreePoint(world)
            recomputeAndCommit(st.objects + p)
            p.id
        } else {
            setStatus("Select a ${expectedType.groupLabel} input (${stepIdx + 1}/${macro.inputTypes.size}).")
            return
        }
        val next = st.pendingStepIds + chosenId
        if (next.size >= macro.inputTypes.size) {
            val curObjs = _uiState.value.objects
            val created = CommandParser.instantiateMacro(macro, next, curObjs, st.preferences, ++stepCounter)
            recomputeAndCommit(curObjs + created, status = "Applied custom tool ${macro.name}.")
            clearPending()
        } else {
            _uiState.update { it.copy(pendingStepIds = next, statusMessage = "${macro.name}: ${next.size}/${macro.inputTypes.size} inputs selected.") }
        }
    }

    // ---- On-Canvas Interactive Control Events ----

    fun updateSliderValue(sliderId: String, newValue: Double) {
        val st = _uiState.value
        val updated = st.objects.map { o ->
            if (o.id == sliderId && o.definition is GeoDefinition.SliderDef) {
                val snapped = if (o.definition.increment > 0) {
                    val steps = ((newValue - o.definition.min) / o.definition.increment).roundToInt()
                    (o.definition.min + steps * o.definition.increment).coerceIn(o.definition.min, o.definition.max)
                } else newValue.coerceIn(o.definition.min, o.definition.max)
                o.copy(definition = o.definition.copy(value = snapped))
            } else o
        }
        val eval = GeoKernel.evaluateAll(updated, st.preferences, st.xMinWorld, st.xMaxWorld, recordTraces = true)
        _uiState.update { it.copy(objects = eval) }
        scheduleAutosave(1200L)
    }

    fun toggleSliderAnimation(sliderId: String) {
        val st = _uiState.value
        val updated = st.objects.map { o ->
            if (o.id == sliderId && o.definition is GeoDefinition.SliderDef) {
                o.copy(definition = o.definition.copy(animating = !o.definition.animating))
            } else o
        }
        recomputeAndCommit(updated, pushUndo = false)
    }

    fun togglePointAnimation(pointId: String) {
        val st = _uiState.value
        val updated = st.objects.map { o ->
            val d = o.definition as? GeoDefinition.PointOnObject
            if (o.id == pointId && d != null) o.copy(definition = d.copy(animating = !d.animating)) else o
        }
        recomputeAndCommit(updated, pushUndo = false)
    }

    fun toggleAnySliderAnimation() {
        val st = _uiState.value
        val animatables = st.visibleObjects.filter {
            it.definition is GeoDefinition.SliderDef || it.definition is GeoDefinition.PointOnObject
        }
        if (animatables.isEmpty()) return
        val anyRunning = animatables.any {
            (it.definition as? GeoDefinition.SliderDef)?.animating == true ||
                (it.definition as? GeoDefinition.PointOnObject)?.animating == true
        }
        val updated = if (anyRunning) {
            st.objects.map { o ->
                when (val d = o.definition) {
                    is GeoDefinition.SliderDef -> if (d.animating) o.copy(definition = d.copy(animating = false)) else o
                    is GeoDefinition.PointOnObject -> if (d.animating) o.copy(definition = d.copy(animating = false)) else o
                    else -> o
                }
            }
        } else {
            val targetId = animatables.firstOrNull { it.id in st.selectedObjectIds }?.id ?: animatables.first().id
            st.objects.map { o ->
                if (o.id != targetId) o else when (val d = o.definition) {
                    is GeoDefinition.SliderDef -> o.copy(definition = d.copy(animating = true))
                    is GeoDefinition.PointOnObject -> o.copy(definition = d.copy(animating = true))
                    else -> o
                }
            }
        }
        recomputeAndCommit(updated, pushUndo = false)
    }

    // ---- Draggable Object Labels ----

    fun beginLabelDrag() = pushUndoSnapshot()

    fun moveObjectLabel(objectId: String, dxPx: Float, dyPx: Float) {
        _uiState.update { st ->
            val updated = st.objects.map { o ->
                if (o.id == objectId) {
                    o.copy(
                        style = o.style.copy(
                            labelOffsetX = (o.style.labelOffsetX + dxPx).coerceIn(-220f, 220f),
                            labelOffsetY = (o.style.labelOffsetY + dyPx).coerceIn(-220f, 220f)
                        )
                    )
                } else o
            }
            st.copy(objects = updated)
        }
    }

    fun resetObjectLabelOffset(objectId: String) {
        val updated = _uiState.value.objects.map { o ->
            if (o.id == objectId) o.copy(style = o.style.copy(labelOffsetX = 0f, labelOffsetY = 0f)) else o
        }
        recomputeAndCommit(updated, status = "Reset label position.")
    }

    // ---- Marquee Multi-Select & Batch Editing ----

    fun toggleMarqueeMode() {
        _uiState.update { st ->
            val next = !st.marqueeMode
            st.copy(
                activeTool = if (next) GeoTool.MOVE else st.activeTool,
                marqueeMode = next,
                selectionRect = null,
                statusMessage = if (next) "Selection Box ON: Drag a rectangle to multi-select objects." else "Selection Box OFF."
            )
        }
    }

    fun batchUpdateSelectedColor(argb: Long) {
        val sel = _uiState.value.selectedObjectIds
        if (sel.isEmpty()) return
        val updated = _uiState.value.objects.map { o ->
            if (o.id in sel) o.copy(style = o.style.copy(colorArgb = argb)) else o
        }
        recomputeAndCommit(updated, status = "Updated color for ${sel.size} object(s).")
    }

    fun batchToggleSelectedLabels() {
        val st = _uiState.value
        val sel = st.selectedObjectIds
        if (sel.isEmpty()) return
        val anyShown = st.objects.any { it.id in sel && it.style.showLabel }
        val updated = st.objects.map { o ->
            if (o.id in sel) o.copy(style = o.style.copy(showLabel = !anyShown)) else o
        }
        recomputeAndCommit(updated, status = "${if (!anyShown) "Shown" else "Hidden"} labels for ${sel.size} object(s).")
    }

    fun batchUpdateSelectedThickness(delta: Int) {
        val sel = _uiState.value.selectedObjectIds
        if (sel.isEmpty()) return
        val updated = _uiState.value.objects.map { o ->
            if (o.id in sel) {
                o.copy(
                    style = o.style.copy(
                        lineThickness = (o.style.lineThickness + delta).coerceIn(1, 13),
                        pointSize = (o.style.pointSize + delta).coerceIn(2, 9)
                    )
                )
            } else o
        }
        recomputeAndCommit(updated)
    }

    fun batchToggleSelectedVisibility() {
        val st = _uiState.value
        val sel = st.selectedObjectIds
        if (sel.isEmpty()) return
        val anyVis = st.objects.any { it.id in sel && it.style.showObject }
        val updated = st.objects.map { o ->
            if (o.id in sel) o.copy(style = o.style.copy(showObject = !anyVis)) else o
        }
        recomputeAndCommit(updated, status = "${if (!anyVis) "Shown" else "Hidden"} ${sel.size} object(s).")
    }

    fun deleteSelectedObjectsCascade() {
        val st = _uiState.value
        val sel = st.selectedObjectIds
        if (sel.isEmpty()) return
        val toDelete = HashSet<String>(sel)
        var added = true
        while (added) {
            added = false
            for (o in st.objects) {
                if (o.id !in toDelete && o.definition.parentIds().any { it in toDelete }) {
                    toDelete.add(o.id); added = true
                }
            }
        }
        recomputeAndCommit(st.objects.filter { it.id !in toDelete }, status = "Deleted ${toDelete.size} object(s).")
        _uiState.update { it.copy(selectedObjectIds = emptySet()) }
    }

    // ---- Resizable Split-Pane Dividers ----

    fun setAlgebraPaneFraction(fraction: Float) {
        _uiState.update { it.copy(algebraPaneFraction = fraction.coerceIn(0.16f, 0.55f)) }
        if (_uiState.value.objects.isNotEmpty()) scheduleAutosave(1200L)
    }

    fun setCompanionPaneFraction(fraction: Float) {
        _uiState.update { it.copy(companionPaneFraction = fraction.coerceIn(0.20f, 0.58f)) }
        if (_uiState.value.objects.isNotEmpty()) scheduleAutosave(1200L)
    }

    // ---- Spreadsheet View Live Sync & Creation ----

    fun updateSpreadsheetCell(cellRef: String, raw: String) {
        val trimmed = raw.trim()
        val st = _uiState.value
        val nextCells = if (trimmed.isEmpty()) st.spreadsheetCells - cellRef else st.spreadsheetCells + (cellRef to trimmed)
        val evaluated = SpreadsheetEngine.evaluateAll(nextCells)
        val cv = evaluated[cellRef]
        var nextObjects = st.objects
        var nextSynced = st.spreadsheetSyncedPointIds
        if (cv is SpreadsheetEngine.CellValue.Point) {
            val existingPtId = nextSynced[cellRef]
            if (existingPtId != null && nextObjects.any { it.id == existingPtId }) {
                nextObjects = nextObjects.map { o ->
                    if (o.id == existingPtId) o.copy(definition = GeoDefinition.FreePoint(cv.pos.x, cv.pos.y)) else o
                }
            } else {
                val pt = makeGeoObject(
                    GeoType.POINT,
                    GeoDefinition.FreePoint(cv.pos.x, cv.pos.y),
                    "Spreadsheet($cellRef)",
                    explicitName = cellRef
                )
                nextObjects = nextObjects + pt
                nextSynced = nextSynced + (cellRef to pt.id)
            }
        }
        _uiState.update { it.copy(spreadsheetCells = nextCells, spreadsheetSyncedPointIds = nextSynced) }
        if (nextObjects !== st.objects) {
            recomputeAndCommit(nextObjects, status = "Synced $cellRef to Graphics View.")
        } else {
            scheduleAutosave(900L)
        }
    }

    fun createGeoListFromSpreadsheet(nums: List<Double>) {
        if (nums.isEmpty()) return
        val st = _uiState.value
        val names = st.objects.map { it.name }.toMutableSet()
        val numObjs = nums.map { v ->
            makeGeoObject(GeoType.NUMBER, GeoDefinition.NumberDef(v.toString()), v.toString(), names)
                .copy(style = GeoStyle(auxiliary = true, showObject = false, showLabel = false))
        }
        val listObj = makeGeoObject(GeoType.LIST, GeoDefinition.ObjectListDef(numObjs.map { it.id }), "List(Spreadsheet)", names)
        recomputeAndCommit(st.objects + numObjs + listObj, status = "Created list ${listObj.name} (${nums.size} numbers).")
    }

    fun createPointsFromSpreadsheet(pts: List<Vec2>) {
        if (pts.isEmpty()) return
        val st = _uiState.value
        val names = st.objects.map { it.name }.toMutableSet()
        val ptObjs = pts.map { p -> makeGeoObject(GeoType.POINT, GeoDefinition.FreePoint(p.x, p.y), "Point(Spreadsheet)", names) }
        val listObj = makeGeoObject(GeoType.LIST, GeoDefinition.ObjectListDef(ptObjs.map { it.id }), "ListOfPoints", names)
        recomputeAndCommit(st.objects + ptObjs + listObj, status = "Created ${ptObjs.size} points + list ${listObj.name}.")
    }

    fun createPolylineFromSpreadsheet(pts: List<Vec2>) {
        if (pts.size < 2) return
        val st = _uiState.value
        val names = st.objects.map { it.name }.toMutableSet()
        val ptObjs = pts.map { p -> makeGeoObject(GeoType.POINT, GeoDefinition.FreePoint(p.x, p.y), "Point(Spreadsheet)", names) }
        val poly = makeGeoObject(GeoType.POLYLINE, GeoDefinition.PolylineDef(ptObjs.map { it.id }), "Polyline(Spreadsheet)", names)
        recomputeAndCommit(st.objects + ptObjs + poly, status = "Created Polyline ${poly.name} (${ptObjs.size} vertices).")
    }

    fun createBestFitLineFromSpreadsheet(pts: List<Vec2>) {
        if (pts.size < 2) return
        val st = _uiState.value
        val names = st.objects.map { it.name }.toMutableSet()
        val ptObjs = pts.map { p -> makeGeoObject(GeoType.POINT, GeoDefinition.FreePoint(p.x, p.y), "Point(Spreadsheet)", names) }
        val line = makeGeoObject(GeoType.LINE, GeoDefinition.BestFitLineDef(ptObjs.map { it.id }), "FitLine(Spreadsheet)", names)
        recomputeAndCommit(st.objects + ptObjs + line, status = "Created Best Fit Line ${line.name} from ${ptObjs.size} points.")
    }

    fun toggleSliderOrientation(sliderId: String) {
        val st = _uiState.value
        val updated = st.objects.map { o ->
            val sd = o.definition as? GeoDefinition.SliderDef
            if (o.id == sliderId && sd != null) o.copy(definition = sd.copy(horizontal = !sd.horizontal)) else o
        }
        recomputeAndCommit(updated)
    }

    fun beginOverlayControlDrag() {
        pushUndoSnapshot()
        _uiState.update { it.copy(canUndo = undoStack.isNotEmpty()) }
    }

    fun moveOverlayControl(controlId: String, dxPx: Float, dyPx: Float) {
        val st = _uiState.value
        val w = st.canvasWidthPx.coerceAtLeast(300f)
        val h = st.canvasHeightPx.coerceAtLeast(300f)
        val dFx = dxPx / w
        val dFy = dyPx / h
        val updated = st.objects.map { o ->
            if (o.id != controlId || o.style.fixed) o else when (val def = o.definition) {
                is GeoDefinition.SliderDef -> o.copy(
                    definition = def.copy(
                        screenFracX = (def.screenFracX + dFx).coerceIn(0.01f, 0.92f),
                        screenFracY = (def.screenFracY + dFy).coerceIn(0.02f, 0.92f)
                    )
                )
                is GeoDefinition.ButtonDef -> o.copy(
                    definition = def.copy(
                        screenFracX = (def.screenFracX + dFx).coerceIn(0.01f, 0.90f),
                        screenFracY = (def.screenFracY + dFy).coerceIn(0.02f, 0.92f)
                    )
                )
                is GeoDefinition.CheckBoxDef -> o.copy(
                    definition = def.copy(
                        screenFracX = (def.screenFracX + dFx).coerceIn(0.01f, 0.90f),
                        screenFracY = (def.screenFracY + dFy).coerceIn(0.02f, 0.92f)
                    )
                )
                is GeoDefinition.InputBoxDef -> o.copy(
                    definition = def.copy(
                        screenFracX = (def.screenFracX + dFx).coerceIn(0.01f, 0.88f),
                        screenFracY = (def.screenFracY + dFy).coerceIn(0.02f, 0.92f)
                    )
                )
                else -> o
            }
        }
        _uiState.update { it.copy(objects = updated) }
    }

    fun toggleCheckBox(checkBoxId: String) {
        val st = _uiState.value
        val updated = st.objects.map { o ->
            if (o.id == checkBoxId && o.definition is GeoDefinition.CheckBoxDef) {
                o.copy(definition = o.definition.copy(checked = !o.definition.checked))
            } else o
        }
        recomputeAndCommit(updated)
    }

    fun triggerButtonScript(buttonId: String) {
        val st = _uiState.value
        val btn = st.objects.find { it.id == buttonId } ?: return
        val script = (btn.definition as? GeoDefinition.ButtonDef)?.script ?: return
        val updated = CommandParser.executeScript(script, st.objects, st.preferences, ++stepCounter, st.viewCenter, st.xMinWorld, st.xMaxWorld)
        recomputeAndCommit(updated, status = "Executed button '${btn.name}'")
    }

    fun submitInputBoxValue(linkedObjectId: String, newValueText: String) {
        val st = _uiState.value
        val target = st.objects.find { it.id == linkedObjectId } ?: return
        val cmd = if (target.type == GeoType.FUNCTION) "${target.name}(x) = $newValueText" else "SetValue(${target.name}, $newValueText)"
        submitInputBarCommand(cmd)
    }

    // ---- Long-Press Context Menus (GeoGebra Classic 5 Right-Click Equivalent) ----

    fun onCanvasLongPress(screenX: Float, screenY: Float) {
        val st = _uiState.value
        val world = screenToWorld(screenX, screenY, st)
        val hits = HitTestEngine.findAllHitObjects(
            worldPos = world,
            objects = st.visibleObjects,
            scaleX = st.scaleX,
            scaleY = st.scaleY,
            includeHidden = (st.activeTool == GeoTool.SHOW_HIDE_OBJECT),
            allObjects = st.objects
        )
        if (hits.isNotEmpty()) {
            val primary = hits.first()
            _uiState.update {
                it.copy(
                    selectedObjectIds = setOf(primary.id),
                    loupe = TouchLoupeState(false),
                    contextMenu = ContextMenuState.ObjectMenu(
                        objectId = primary.id,
                        candidateIds = hits.map { h -> h.id },
                        anchorScreenX = screenX,
                        anchorScreenY = screenY,
                        fromAlgebraView = false
                    )
                )
            }
        } else {
            _uiState.update {
                it.copy(
                    loupe = TouchLoupeState(false),
                    contextMenu = ContextMenuState.GraphicsMenu(
                        worldPos = world,
                        anchorScreenX = screenX,
                        anchorScreenY = screenY
                    )
                )
            }
        }
    }

    fun openObjectContextMenu(objectId: String, anchorX: Float = 0f, anchorY: Float = 0f, fromAlgebraView: Boolean = false) {
        _uiState.update {
            it.copy(
                selectedObjectIds = setOf(objectId),
                contextMenu = ContextMenuState.ObjectMenu(
                    objectId = objectId,
                    candidateIds = listOf(objectId),
                    anchorScreenX = anchorX,
                    anchorScreenY = anchorY,
                    fromAlgebraView = fromAlgebraView
                )
            )
        }
    }

    fun openAlgebraViewContextMenu(anchorX: Float = 0f, anchorY: Float = 0f) {
        _uiState.update {
            it.copy(contextMenu = ContextMenuState.AlgebraViewMenu(anchorX, anchorY))
        }
    }

    fun switchContextMenuObject(objectId: String) {
        _uiState.update { st ->
            val cur = st.contextMenu as? ContextMenuState.ObjectMenu ?: return@update st
            st.copy(
                selectedObjectIds = setOf(objectId),
                contextMenu = cur.copy(objectId = objectId)
            )
        }
    }

    fun dismissContextMenu() {
        _uiState.update { it.copy(contextMenu = ContextMenuState.None) }
    }

    fun toggleAlgebraShowAuxiliary() {
        _uiState.update { it.copy(algebraShowAuxiliary = !it.algebraShowAuxiliary) }
    }

    fun setAlgebraGroupByType(groupByType: Boolean) {
        _uiState.update { it.copy(algebraGroupByType = groupByType) }
    }

    fun toggleObjectLabel(id: String) {
        val updated = _uiState.value.objects.map { o ->
            if (o.id == id) o.copy(style = o.style.copy(showLabel = !o.style.showLabel)) else o
        }
        recomputeAndCommit(updated)
    }

    fun toggleObjectTrace(id: String) {
        val updated = _uiState.value.objects.map { o ->
            if (o.id == id) {
                val nextTrace = !o.style.showTrace
                o.copy(
                    style = o.style.copy(showTrace = nextTrace),
                    tracePoints = if (nextTrace) o.tracePoints else emptyList()
                )
            } else o
        }
        recomputeAndCommit(updated)
    }

    fun clearObjectTrace(id: String) {
        val updated = _uiState.value.objects.map { o ->
            if (o.id == id) o.copy(tracePoints = emptyList()) else o
        }
        recomputeAndCommit(updated, pushUndo = false, status = "Cleared trace.")
    }

    fun clearAllTraces() {
        val updated = _uiState.value.objects.map { o ->
            if (o.tracePoints.isNotEmpty()) o.copy(tracePoints = emptyList()) else o
        }
        recomputeAndCommit(updated, pushUndo = false, status = "Cleared all traces.")
    }

    fun toggleObjectFixed(id: String) {
        val updated = _uiState.value.objects.map { o ->
            if (o.id == id) o.copy(style = o.style.copy(fixed = !o.style.fixed)) else o
        }
        recomputeAndCommit(updated)
    }

    fun toggleObjectAuxiliary(id: String) {
        val updated = _uiState.value.objects.map { o ->
            if (o.id == id) o.copy(style = o.style.copy(auxiliary = !o.style.auxiliary)) else o
        }
        recomputeAndCommit(updated)
    }

    fun setObjectCoordFormat(id: String, format: CoordFormat) {
        val updated = _uiState.value.objects.map { o ->
            if (o.id == id) o.copy(style = o.style.copy(coordFormat = format)) else o
        }
        recomputeAndCommit(updated)
    }

    fun setObjectEquationFormat(id: String, format: EquationFormat) {
        val updated = _uiState.value.objects.map { o ->
            if (o.id == id) o.copy(style = o.style.copy(equationFormat = format)) else o
        }
        recomputeAndCommit(updated)
    }

    fun setObjectAngleRange(id: String, range: AngleRange) {
        val updated = _uiState.value.objects.map { o ->
            if (o.id == id) o.copy(style = o.style.copy(angleRange = range)) else o
        }
        recomputeAndCommit(updated, status = "Angle range set to ${range.label}.")
    }

    fun renameObject(id: String, rawNewName: String, dismissAfter: Boolean = true) {
        val newName = rawNewName.trim()
        if (newName.isBlank()) {
            if (dismissAfter) dismissDialog()
            return
        }
        val st = _uiState.value
        val existingCollision = st.objects.any { it.id != id && it.name == newName }
        if (existingCollision) {
            setStatus("Name '$newName' is already used by another object.")
            return
        }
        val updated = st.objects.map { o ->
            if (o.id == id) o.copy(name = newName) else o
        }
        recomputeAndCommit(updated, status = "Renamed to $newName.")
        if (dismissAfter) dismissDialog()
    }

    fun redefineObject(id: String, rawNewDef: String, dismissAfter: Boolean = true) {
        val trimmed = rawNewDef.trim()
        if (trimmed.isBlank()) {
            if (dismissAfter) dismissDialog()
            return
        }
        val st = _uiState.value
        val obj = st.objects.find { it.id == id } ?: run { if (dismissAfter) dismissDialog(); return }
        when (val def = obj.definition) {
            is GeoDefinition.TextDef -> {
                val updated = st.objects.map { o ->
                    if (o.id == id) o.copy(definition = def.copy(template = trimmed), commandText = "Text") else o
                }
                recomputeAndCommit(updated, status = "Updated text ${obj.name}.")
                if (dismissAfter) dismissDialog()
                return
            }
            is GeoDefinition.ButtonDef -> {
                val updated = st.objects.map { o ->
                    if (o.id == id) o.copy(definition = def.copy(script = trimmed)) else o
                }
                recomputeAndCommit(updated, status = "Updated script for ${obj.name}.")
                if (dismissAfter) dismissDialog()
                return
            }
            else -> {}
        }

        val cmdToRun = when {
            trimmed.startsWith("${obj.name}=") || trimmed.startsWith("${obj.name} =") ||
                trimmed.startsWith("${obj.name}:") || trimmed.startsWith("${obj.name}(x)") -> trimmed
            obj.type == GeoType.FUNCTION -> "${obj.name}(x) = $trimmed"
            trimmed.contains("=") && !trimmed.contains("==") && !trimmed.contains("<=") && !trimmed.contains(">=") && !trimmed.contains("!=") ->
                "${obj.name}: $trimmed"
            else -> "${obj.name} = $trimmed"
        }
        val ok = submitInputBarCommand(cmdToRun)
        if (ok && dismissAfter) dismissDialog()
    }

    fun duplicateObject(id: String) {
        val st = _uiState.value
        val obj = st.objects.find { it.id == id } ?: return
        val names = st.objects.map { it.name }.toMutableSet()
        val newDef: GeoDefinition = when (val def = obj.definition) {
            is GeoDefinition.FreePoint -> def.copy(x = def.x + 0.5, y = def.y + 0.5)
            is GeoDefinition.SliderDef -> def.copy(screenFracY = (def.screenFracY + 0.10f).coerceAtMost(0.88f), animating = false)
            is GeoDefinition.TextDef -> def.copy(worldPos = Vec2(def.worldPos.x + 0.5, def.worldPos.y - 0.5))
            is GeoDefinition.ButtonDef -> def.copy(screenFracY = (def.screenFracY + 0.09f).coerceAtMost(0.88f))
            is GeoDefinition.CheckBoxDef -> def.copy(screenFracY = (def.screenFracY + 0.08f).coerceAtMost(0.88f))
            is GeoDefinition.InputBoxDef -> def.copy(screenFracY = (def.screenFracY + 0.09f).coerceAtMost(0.88f))
            else -> def
        }
        val dup = makeGeoObject(
            type = obj.type,
            def = newDef,
            cmdText = obj.commandText,
            existingNames = names,
            isComplex = (newDef as? GeoDefinition.FreePoint)?.isComplex == true
        ).copy(style = obj.style.copy(fixed = false))
        recomputeAndCommit(st.objects + dup, status = "Duplicated ${obj.name} as ${dup.name}.")
    }

    fun resetStandardView() {
        animateViewportTo(
            targetCenter = Vec2(0.0, 0.0),
            targetSx = 58.0,
            targetSy = 58.0,
            durationMs = 230L,
            status = "Standard View restored.",
            extraPrefUpdate = { p -> p.copy(graphics = p.graphics.copy(lockAxisRatio = true, xAxisToYAxisRatio = 1.0)) }
        )
    }

    fun showAllObjects() {
        val st = _uiState.value
        val pts = mutableListOf<Vec2>()
        st.visibleObjects.filter { it.isVisibleEvaluated }.forEach { o ->
            when (val ev = o.evaluated) {
                is EvaluatedValue.PointVal -> pts.add(ev.pos)
                is EvaluatedValue.SegmentVal -> { pts.add(ev.p1); pts.add(ev.p2) }
                is EvaluatedValue.VectorVal -> { pts.add(ev.start); pts.add(ev.end) }
                is EvaluatedValue.PolygonVal -> pts.addAll(ev.vertices)
                is EvaluatedValue.PolylineVal -> pts.addAll(ev.points)
                is EvaluatedValue.CircleVal -> {
                    pts.add(Vec2(ev.center.x - ev.radius, ev.center.y - ev.radius))
                    pts.add(Vec2(ev.center.x + ev.radius, ev.center.y + ev.radius))
                }
                is EvaluatedValue.ArcVal -> {
                    pts.add(Vec2(ev.center.x - ev.radius, ev.center.y - ev.radius))
                    pts.add(Vec2(ev.center.x + ev.radius, ev.center.y + ev.radius))
                }
                is EvaluatedValue.ConicVal -> ev.branches.forEach { br -> pts.addAll(br.filter { it.isFinite() }) }
                is EvaluatedValue.LocusVal -> pts.addAll(ev.points)
                is EvaluatedValue.PenStrokeVal -> pts.addAll(ev.points)
                is EvaluatedValue.TextVal -> pts.add(ev.worldPos)
                is EvaluatedValue.AngleVal -> pts.add(ev.vertex)
                is EvaluatedValue.ImageVal -> { pts.add(ev.c1); pts.add(ev.c2); pts.add(ev.c4) }
                is EvaluatedValue.ParametricCurveVal -> pts.addAll(ev.points)
                is EvaluatedValue.IntegralVal -> pts.addAll(ev.polygonPoints)
                else -> {}
            }
        }
        val finite = pts.filter { it.isFinite() }
        if (finite.isEmpty()) {
            resetStandardView()
            return
        }
        val minX = finite.minOf { it.x }
        val maxX = finite.maxOf { it.x }
        val minY = finite.minOf { it.y }
        val maxY = finite.maxOf { it.y }
        val spanX = (maxX - minX).coerceAtLeast(2.0)
        val spanY = (maxY - minY).coerceAtLeast(2.0)
        val padX = spanX * 0.22
        val padY = spanY * 0.22
        val w = st.canvasWidthPx.coerceAtLeast(300f).toDouble()
        val h = st.canvasHeightPx.coerceAtLeast(300f).toDouble()
        val sx = (w / (spanX + 2.0 * padX)).coerceIn(8.0, 400.0)
        val sy = (h / (spanY + 2.0 * padY)).coerceIn(8.0, 400.0)
        val finalSx = if (st.preferences.graphics.lockAxisRatio) min(sx, sy) else sx
        val finalSy = if (st.preferences.graphics.lockAxisRatio) min(sx, sy) else sy
        val center = Vec2((minX + maxX) * 0.5, (minY + maxY) * 0.5)
        animateViewportTo(
            targetCenter = center,
            targetSx = finalSx,
            targetSy = finalSy,
            durationMs = 250L,
            status = "Showing all objects."
        )
    }

    fun setZoomPercent(percent: Int, screenX: Float, screenY: Float) {
        val st = _uiState.value
        val targetScale = (58.0 * (percent / 100.0)).coerceIn(5.0, 2000.0)
        val factor = targetScale / st.scaleX.coerceAtLeast(1.0)
        smoothZoomAt(screenX, screenY, factor)
    }

    fun setAxisRatio(xUnits: Double, yUnits: Double) {
        _uiState.update { st ->
            val newSy = (st.scaleX * (xUnits / yUnits)).coerceIn(5.0, 2000.0)
            val gx = st.preferences.graphics.copy(
                lockAxisRatio = (xUnits == yUnits),
                xAxisToYAxisRatio = st.scaleX / newSy
            )
            syncViewportState(
                st.copy(
                    scaleY = newSy,
                    preferences = st.preferences.copy(graphics = gx),
                    statusMessage = "Axis ratio set to ${xUnits.toInt()} : ${yUnits.toInt()}."
                )
            )
        }
    }

    // ---- Input Bar Execution ----

    fun submitInputBarCommand(raw: String): Boolean {
        val st = _uiState.value
        val res = CommandParser.executeInput(
            rawInput = raw,
            existingObjects = st.objects,
            prefs = st.preferences,
            nextStep = ++stepCounter,
            viewCenter = st.viewCenter,
            xMin = st.xMinWorld,
            xMax = st.xMaxWorld,
            customMacros = st.customMacros
        )
        if (res.error != null) {
            _uiState.update { it.copy(inputError = res.error) }
            return false
        }
        var next = res.updatedObjects ?: st.objects
        if (res.deletedIds.isNotEmpty()) next = next.filter { it.id !in res.deletedIds }
        if (res.newObjects.isNotEmpty()) next = next + res.newObjects
        recomputeAndCommit(next, status = res.message ?: "Executed: $raw")
        _uiState.update { it.copy(inputError = null) }
        return true
    }

    fun clearInputError() = _uiState.update { it.copy(inputError = null) }

    // ---- Object Properties, Style Bar, Delete, Select All ----

    fun toggleObjectVisibility(id: String) {
        val updated = _uiState.value.objects.map { o ->
            if (o.id == id) o.copy(style = o.style.copy(showObject = !o.style.showObject)) else o
        }
        recomputeAndCommit(updated)
    }

    fun updateObject(updatedObj: GeoObject) {
        val updated = _uiState.value.objects.map { if (it.id == updatedObj.id) updatedObj else it }
        recomputeAndCommit(updated)
    }

    fun recordRecentColor(argb: Long) {
        val opaque = argb or 0xFF000000L
        _uiState.update { st ->
            val filtered = st.recentColorsArgb.filterNot { (it and 0xFFFFFFL) == (opaque and 0xFFFFFFL) }
            st.copy(recentColorsArgb = (listOf(opaque) + filtered).take(24))
        }
    }

    fun applyDefaultStyleToObject(id: String) {
        val st = _uiState.value
        val target = st.objects.find { it.id == id } ?: return
        val defaults = GeoKernel.defaultStyleFor(target.type, target.definition, st.preferences)
        val resetStyle = target.style.copy(
            colorArgb = defaults.colorArgb,
            pointSize = defaults.pointSize,
            pointStyle = defaults.pointStyle,
            lineThickness = defaults.lineThickness,
            lineStyle = defaults.lineStyle,
            lineOpacity = defaults.lineOpacity,
            fillOpacity = defaults.fillOpacity,
            fillStyle = defaults.fillStyle,
            labelMode = defaults.labelMode,
            dynamicRedExpr = "",
            dynamicGreenExpr = "",
            dynamicBlueExpr = ""
        )
        val updated = st.objects.map { if (it.id == id) target.copy(style = resetStyle) else it }
        recomputeAndCommit(updated, status = "Applied Classic 5 default style to ${target.name}.")
    }

    fun selectObject(id: String?) {
        val st = _uiState.value
        // Classic 5: tapping a Slider while Locus tool is waiting for the driver completes Locus(Q, slider)!
        if (id != null && st.activeTool == GeoTool.LOCUS && st.pendingStepIds.size == 1) {
            val sliderObj = st.objects.find { it.id == id }
            if (sliderObj?.definition is GeoDefinition.SliderDef) {
                val depId = st.pendingStepIds.first()
                val loc = makeGeoObject(GeoType.LOCUS, GeoDefinition.LocusDef(depId, sliderObj.id), "Locus")
                recomputeAndCommit(st.objects + loc, status = "Created Locus driven by slider ${sliderObj.name}.")
                clearPending()
                return
            }
        }
        _uiState.update { it.copy(selectedObjectIds = if (id != null) setOf(id) else emptySet()) }
    }

    fun selectAllObjects() {
        _uiState.update { it.copy(selectedObjectIds = it.visibleObjects.map { o -> o.id }.toSet()) }
    }

    fun deleteObjectCascade(id: String) {
        val st = _uiState.value
        val toDelete = HashSet<String>().apply { add(id) }
        var added = true
        while (added) {
            added = false
            for (o in st.objects) {
                if (o.id !in toDelete && o.definition.parentIds().any { it in toDelete }) {
                    toDelete.add(o.id)
                    added = true
                }
            }
        }
        val remaining = st.objects.filter { it.id !in toDelete }
        recomputeAndCommit(remaining, status = "Deleted ${toDelete.size} object(s).")
        _uiState.update { it.copy(selectedObjectIds = it.selectedObjectIds - toDelete) }
    }

    fun openPreferencesDialog(tab: Int = 0, selectedObjId: String? = null) {
        _uiState.update {
            it.copy(activeDialog = ActiveDialog.Preferences(tab, selectedObjId ?: it.selectedObjectIds.firstOrNull()))
        }
    }

    // ---- Preferences, Perspectives, Menus & Persistence ----

    fun updatePreferences(transform: (AppPreferences) -> AppPreferences) {
        _uiState.update { st ->
            val nextPrefs = transform(st.preferences)
            val eval = GeoKernel.evaluateAll(st.objects, nextPrefs, st.xMinWorld, st.xMaxWorld)
            st.copy(preferences = nextPrefs, objects = eval)
        }
    }

    fun setComputerStyleKeyboard(enabled: Boolean) {
        updatePreferences { p -> p.copy(layout = p.layout.copy(computerStyleKeyboard = enabled)) }
        viewModelScope.launch {
            prefsRepo.savePreferences(_uiState.value.preferences)
        }
    }

    fun setComputerKeyboardSound(enabled: Boolean) {
        updatePreferences { p -> p.copy(layout = p.layout.copy(computerKeyboardSound = enabled)) }
        viewModelScope.launch {
            prefsRepo.savePreferences(_uiState.value.preferences)
        }
    }

    fun selectWorkspaceViewMode(mode: WorkspaceViewMode) {
        _uiState.update { it.copy(workspaceViewMode = mode) }
    }

    fun setLandscapeDesktopSplit(enabled: Boolean) {
        updatePreferences { p -> p.copy(layout = p.layout.copy(landscapeDesktopSplit = enabled)) }
        viewModelScope.launch {
            prefsRepo.savePreferences(_uiState.value.preferences)
        }
    }

    fun setLandscapeSplitFraction(frac: Float) {
        val clamped = frac.coerceIn(0.45f, 0.72f)
        updatePreferences { p -> p.copy(layout = p.layout.copy(landscapeSplitFraction = clamped)) }
    }

    fun updateInputBarDraft(text: String, cursor: Int) {
        _uiState.update {
            it.copy(
                inputBarText = text,
                inputBarCursor = cursor.coerceIn(0, text.length)
            )
        }
    }

    fun appendInputBarHistory(command: String) {
        _uiState.update { st ->
            val nextHist = if (st.inputBarHistory.lastOrNull() == command) st.inputBarHistory else st.inputBarHistory + command
            st.copy(inputBarHistory = nextHist, inputBarText = "", inputBarCursor = 0)
        }
    }

    fun applyPerspective(perspective: Perspective) {
        updatePreferences { p ->
            when (perspective) {
                Perspective.ALGEBRA_AND_GRAPHICS -> p.copy(
                    graphics = p.graphics.copy(showAxes = true, grid = p.graphics.grid.copy(showGrid = false)),
                    layout = p.layout.copy(showAlgebraView = true, showGraphicsView = true, showInputBar = true, showSpreadsheetView = false, showProbabilityCalculator = false)
                )
                Perspective.GEOMETRY -> p.copy(
                    graphics = p.graphics.copy(showAxes = false, grid = p.graphics.grid.copy(showGrid = false)),
                    layout = p.layout.copy(showAlgebraView = false, showGraphicsView = true, showInputBar = false, showSpreadsheetView = false, showProbabilityCalculator = false)
                )
                Perspective.GRAPHING -> p.copy(
                    graphics = p.graphics.copy(showAxes = true, grid = p.graphics.grid.copy(showGrid = true, gridType = GridType.CARTESIAN)),
                    layout = p.layout.copy(showAlgebraView = true, showGraphicsView = true, showInputBar = true, showSpreadsheetView = false, showProbabilityCalculator = false)
                )
                Perspective.SPREADSHEET_AND_GRAPHICS -> p.copy(
                    graphics = p.graphics.copy(showAxes = true, grid = p.graphics.grid.copy(showGrid = true)),
                    layout = p.layout.copy(showAlgebraView = false, showGraphicsView = true, showInputBar = true, showSpreadsheetView = true, showProbabilityCalculator = false)
                )
                Perspective.PROBABILITY -> p.copy(
                    graphics = p.graphics.copy(showAxes = true, grid = p.graphics.grid.copy(showGrid = false)),
                    layout = p.layout.copy(showAlgebraView = false, showGraphicsView = true, showInputBar = false, showSpreadsheetView = false, showProbabilityCalculator = true)
                )
            }
        }
        setStatus("Switched to ${perspective.label} perspective.")
    }

    fun saveSettingsPersistent() {
        viewModelScope.launch {
            prefsRepo.savePreferences(_uiState.value.preferences)
            setStatus("Settings saved.")
        }
    }

    fun restoreDefaultSettings() {
        viewModelScope.launch {
            prefsRepo.restoreDefaults()
            updatePreferences { AppPreferences() }
            setStatus("Restored Classic 5 default settings.")
        }
    }

    // ---- File New / Save / Open / Export ----

    fun requestNewConstruction() {
        if (_uiState.value.objects.isNotEmpty()) {
            _uiState.update { it.copy(activeDialog = ActiveDialog.NewConfirm) }
        } else {
            clearConstruction()
        }
    }

    fun clearConstruction() {
        autosaveJob?.cancel()
        viewportAnimJob?.cancel()
        userModifiedBeforeRestore = true
        autosaveDirty = false
        lastSavedFingerprint = 0
        ioFlushScope.launch { ConstructionSerializer.clearAutosave(getApplication()) }
        undoStack.clear(); redoStack.clear(); stepCounter = 1
        _uiState.update {
            it.copy(
                objects = emptyList(),
                selectedObjectIds = emptySet(),
                pendingStepIds = emptyList(),
                viewCenter = Vec2(0.0, 0.0),
                scaleX = 58.0,
                scaleY = 58.0,
                currentFileName = "Untitled",
                spreadsheetCells = emptyMap(),
                spreadsheetSyncedPointIds = emptyMap(),
                canUndo = false,
                canRedo = false,
                navStepVisible = Int.MAX_VALUE,
                activeDialog = ActiveDialog.None,
                lastAutosavedAtMs = 0L,
                statusMessage = "New construction created."
            )
        }
    }

    fun saveCurrentConstruction(fileName: String? = null) {
        val st = _uiState.value
        val targetName = fileName?.takeIf { it.isNotBlank() } ?: st.currentFileName.takeIf { it != "Untitled" }
        if (targetName == null) {
            _uiState.update { it.copy(activeDialog = ActiveDialog.SaveAs) }
            return
        }
        val json = ConstructionSerializer.serializeConstruction(st.objects, st.viewCenter, st.scaleX, st.scaleY)
        val file = ConstructionSerializer.saveConstructionLocal(getApplication(), targetName, json)
        refreshSavedFiles()
        _uiState.update { it.copy(currentFileName = file.name, activeDialog = ActiveDialog.None, statusMessage = "Saved '${file.name}'.") }
    }

    fun openLocalConstruction(fileName: String) {
        val json = ConstructionSerializer.loadConstructionLocal(getApplication(), fileName) ?: return
        loadConstructionJson(json, fileName)
    }

    fun exportGgbArchiveBytes(): ByteArray {
        val st = _uiState.value
        return GgbArchiveCodec.exportGgbBytes(st.objects, st.preferences, st.viewCenter, st.scaleX, st.scaleY)
    }

    fun loadConstructionBytes(bytes: ByteArray, displayName: String) {
        if (GgbArchiveCodec.isZipArchive(bytes)) {
            val result = runCatching {
                GgbArchiveCodec.importGgbBytes(bytes, _uiState.value.preferences)
            }.getOrElse { err ->
                setStatus("Failed to open .ggb: ${err.message ?: "invalid archive"}")
                return
            }
            undoStack.clear(); redoStack.clear()
            stepCounter = (result.objects.maxOfOrNull { it.constructionStep } ?: 0) + 1
            _uiState.update { st ->
                val next = st.copy(
                    viewCenter = result.viewCenter,
                    scaleX = result.scaleX,
                    scaleY = result.scaleY,
                    currentFileName = displayName,
                    activeDialog = ActiveDialog.None,
                    navStepVisible = Int.MAX_VALUE
                )
                val skipMsg = if (result.skippedCount > 0) " (${result.skippedCount} unsupported skipped)" else ""
                next.copy(
                    objects = result.objects,
                    statusMessage = "Imported '$displayName': ${result.importedCount} objects$skipMsg."
                )
            }
            scheduleAutosave(500L)
        } else {
            loadConstructionJson(bytes.toString(Charsets.UTF_8), displayName)
        }
    }

    fun loadConstructionJson(json: String, displayName: String) {
        val loaded = ConstructionSerializer.deserializeConstruction(json)
        if (loaded == null) {
            setStatus("Failed to parse construction file.")
            return
        }
        undoStack.clear(); redoStack.clear()
        stepCounter = (loaded.objects.maxOfOrNull { it.constructionStep } ?: 0) + 1
        _uiState.update { st ->
            val next = st.copy(
                viewCenter = loaded.viewCenter,
                scaleX = loaded.scaleX,
                scaleY = loaded.scaleY,
                currentFileName = displayName,
                activeDialog = ActiveDialog.None,
                navStepVisible = Int.MAX_VALUE
            )
            val eval = GeoKernel.evaluateAll(loaded.objects, next.preferences, next.xMinWorld, next.xMaxWorld)
            next.copy(objects = eval, statusMessage = "Opened '$displayName' (${eval.size} objects).")
        }
        scheduleAutosave(500L)
    }

    fun refreshSavedFiles() {
        val files = ConstructionSerializer.listSavedFiles(getApplication())
        _uiState.update { it.copy(savedFiles = files) }
    }

    fun openDialog(dialog: ActiveDialog) = _uiState.update { it.copy(activeDialog = dialog) }

    // ---- Navigation Bar for Construction Steps ----

    fun navFirst() = _uiState.update { it.copy(navPlaying = false, navStepVisible = 0) }
    fun navPrev() = _uiState.update { st ->
        val cur = st.navStepVisible.coerceAtMost(st.maxConstructionStep)
        st.copy(navPlaying = false, navStepVisible = (cur - 1).coerceAtLeast(0))
    }
    fun navNext() = _uiState.update { st ->
        val maxS = st.maxConstructionStep
        val cur = st.navStepVisible.coerceAtMost(maxS)
        st.copy(navPlaying = false, navStepVisible = (cur + 1).coerceAtMost(maxS))
    }
    fun navLast() = _uiState.update { it.copy(navPlaying = false, navStepVisible = Int.MAX_VALUE) }
    fun navTogglePlay() = _uiState.update { st ->
        val maxS = st.maxConstructionStep
        val startFrom = if (st.navStepVisible >= maxS) 0 else st.navStepVisible
        st.copy(navPlaying = !st.navPlaying, navStepVisible = if (!st.navPlaying) startFrom else st.navStepVisible)
    }

    // ---- Helpers ----

    private fun twoPointTool(
        hit: GeoObject?,
        world: Vec2,
        st: GeoGebraUiState,
        outType: GeoType,
        snap: SnapResult? = null,
        defBuilder: (String, String) -> GeoDefinition
    ) {
        val (pt, extra) = getOrCreatePoint(hit, world, st, snap)
        val base = if (extra != null) st.objects + extra else st.objects
        if (st.pendingStepIds.isEmpty()) {
            if (extra != null) recomputeAndCommit(base)
            _uiState.update { it.copy(pendingStepIds = listOf(pt.id), statusMessage = "Select second point.") }
        } else {
            val p1 = st.pendingStepIds.first()
            if (p1 == pt.id) return
            val obj = makeGeoObject(outType, defBuilder(p1, pt.id), st.activeTool.label, base.map { it.name }.toMutableSet())
            recomputeAndCommit(base + obj)
            clearPending()
        }
    }

    private fun threePointTool(
        hit: GeoObject?,
        world: Vec2,
        st: GeoGebraUiState,
        outType: GeoType,
        snap: SnapResult? = null,
        defBuilder: (String, String, String) -> GeoDefinition
    ) {
        val (pt, extra) = getOrCreatePoint(hit, world, st, snap)
        if (pt.id in st.pendingStepIds) {
            setStatus("${st.activeTool.label}: select a distinct point.")
            return
        }
        val base = if (extra != null) st.objects + extra else st.objects
        val next = st.pendingStepIds + pt.id
        if (next.size < 3) {
            if (extra != null) recomputeAndCommit(base)
            _uiState.update { it.copy(pendingStepIds = next, statusMessage = "${st.activeTool.label}: ${next.size}/3 points selected.") }
        } else {
            val obj = makeGeoObject(outType, defBuilder(next[0], next[1], next[2]), st.activeTool.label, base.map { it.name }.toMutableSet())
            recomputeAndCommit(base + obj)
            clearPending()
        }
    }

    private fun pointAndLineTool(
        hit: GeoObject?,
        world: Vec2,
        st: GeoGebraUiState,
        outType: GeoType = GeoType.LINE,
        snap: SnapResult? = null,
        defBuilder: (String, String) -> GeoDefinition
    ) {
        if (st.pendingStepIds.isEmpty()) {
            if (hit != null && hit.type in setOf(GeoType.POINT, GeoType.LINE, GeoType.SEGMENT, GeoType.RAY, GeoType.VECTOR)) {
                _uiState.update { it.copy(pendingStepIds = listOf(hit.id), statusMessage = "Selected ${hit.name}. Select the ${if (hit.type == GeoType.POINT) "line/segment" else "point"}.") }
            } else {
                val (pt, extra) = getOrCreatePoint(null, world, st, snap)
                if (extra != null) recomputeAndCommit(st.objects + extra)
                _uiState.update { it.copy(pendingStepIds = listOf(pt.id), statusMessage = "Selected ${pt.name}. Now select a line, segment, or ray.") }
            }
        } else {
            val first = resolveObjOrAxis(st.pendingStepIds.first(), st.objects) ?: run { clearPending(); return }
            if (first.type == GeoType.POINT && hit != null && hit.type in setOf(GeoType.LINE, GeoType.SEGMENT, GeoType.RAY, GeoType.VECTOR)) {
                val obj = makeGeoObject(outType, defBuilder(first.id, hit.id), st.activeTool.label)
                recomputeAndCommit(st.objects + obj)
                clearPending()
            } else if (first.type != GeoType.POINT) {
                val (pt, extra) = getOrCreatePoint(hit, world, st, snap)
                val base = if (extra != null) st.objects + extra else st.objects
                val obj = makeGeoObject(outType, defBuilder(pt.id, first.id), st.activeTool.label, base.map { it.name }.toMutableSet())
                recomputeAndCommit(base + obj)
                clearPending()
            } else {
                setStatus("Select a line, segment, ray, vector, or axis.")
            }
        }
    }

    private fun resolveObjOrAxis(id: String, objects: List<GeoObject>): GeoObject? =
        objects.find { it.id == id } ?: BuiltinAxes.resolveObject(id)

    private fun toolAcceptsAxes(tool: GeoTool): Boolean = tool in setOf(
        GeoTool.INTERSECT,
        GeoTool.POINT_ON_OBJECT,
        GeoTool.ATTACH_DETACH,
        GeoTool.PERPENDICULAR_LINE,
        GeoTool.PARALLEL_LINE,
        GeoTool.ANGLE_BISECTOR,
        GeoTool.TANGENTS,
        GeoTool.POLAR_DIAMETER,
        GeoTool.PARABOLA,
        GeoTool.ANGLE,
        GeoTool.DISTANCE_LENGTH,
        GeoTool.REFLECT_ABOUT_LINE,
        GeoTool.RELATION
    )

    private fun computeIntersectIndex(
        o1: GeoObject?,
        o2: GeoObject?,
        near: Vec2,
        st: GeoGebraUiState
    ): Int {
        if (o1 == null || o2 == null) return 0
        val vars = currentNumericVars(st.objects)
        val lookup = currentObjLookup(st.objects, vars)
        val pts = GeometryMath.intersectObjects(o1.evaluated, o2.evaluated, vars, st.xMinWorld, st.xMaxWorld, lookup)
        if (pts.isEmpty()) return 0
        return pts.indices.minByOrNull { i -> (pts[i] - near).lengthSq() } ?: 0
    }

    private fun computeLoupeSnap(targetWorld: Vec2, st: GeoGebraUiState, tool: GeoTool): SnapResult {
        if (tool == GeoTool.INTERSECT && st.pendingStepIds.isEmpty()) {
            val direct = HitTestEngine.findDirectIntersection(
                rawWorld = targetWorld,
                objects = st.visibleObjects,
                prefs = st.preferences,
                scaleX = st.scaleX,
                scaleY = st.scaleY,
                xMin = st.xMinWorld,
                xMax = st.xMaxWorld,
                maxDistPx = 22.0,
                allObjects = st.objects
            )
            if (direct != null) {
                return SnapResult(
                    worldPos = direct.worldPos,
                    snapLabel = "Intersect ${direct.obj1.name} ∩ ${direct.obj2.name}",
                    snappedIntersectionIds = direct.obj1.id to direct.obj2.id
                )
            }
        }
        return HitTestEngine.computeSnap(
            rawWorld = targetWorld,
            objects = st.visibleObjects,
            prefs = st.preferences,
            scaleX = st.scaleX,
            scaleY = st.scaleY,
            xMin = st.xMinWorld,
            xMax = st.xMaxWorld,
            allObjects = st.objects
        )
    }

    private fun getOrCreatePoint(
        hit: GeoObject?,
        world: Vec2,
        st: GeoGebraUiState,
        snap: SnapResult? = null
    ): Pair<GeoObject, GeoObject?> {
        if (hit?.type == GeoType.POINT) return hit to null
        if (snap?.snappedIntersectionIds != null) {
            val (i1, i2) = snap.snappedIntersectionIds
            if (BuiltinAxes.isBuiltinAxisId(i1) && BuiltinAxes.isBuiltinAxisId(i2)) {
                val p = createFreePoint(Vec2(0.0, 0.0))
                return p to p
            }
            val o1 = resolveObjOrAxis(i1, st.objects)
            val o2 = resolveObjOrAxis(i2, st.objects)
            val idx = computeIntersectIndex(o1, o2, world, st)
            val cmd = if (o1 != null && o2 != null) "Intersect(${o1.name}, ${o2.name})" else "Intersect"
            val pt = makeGeoObject(GeoType.POINT, GeoDefinition.IntersectPoint(i1, i2, idx, world), cmd)
            return pt to pt
        }
        if (snap?.snappedObjectId != null && snap.snappedObjectParam != null) {
            val host = resolveObjOrAxis(snap.snappedObjectId, st.objects)
            val pt = makeGeoObject(GeoType.POINT, GeoDefinition.PointOnObject(snap.snappedObjectId, snap.snappedObjectParam), "Point(${host?.name ?: ""})")
            return pt to pt
        }
        val p = createFreePoint(world)
        return p to p
    }

    /** Returns true if candidateId transitively depends on targetId in the construction DAG. */
    private fun dependsOn(candidateId: String, targetId: String, objects: List<GeoObject>): Boolean {
        val byId = objects.associateBy { it.id }
        val visited = HashSet<String>()
        val queue = ArrayDeque<String>()
        queue.add(candidateId)
        while (queue.isNotEmpty()) {
            val cur = queue.removeFirst()
            if (!visited.add(cur)) continue
            val parents = byId[cur]?.definition?.parentIds() ?: continue
            for (p in parents) {
                if (p == targetId) return true
                queue.add(p)
            }
        }
        return false
    }

    /** Finds a visible closed region (Polygon, Circle, Sector, Ellipse) whose interior contains rawWorld. */
    private fun findContainingRegion(rawWorld: Vec2, objects: List<GeoObject>): GeoObject? =
        objects.asReversed().firstOrNull { o ->
            o.isVisibleEvaluated && o.style.selectionAllowed &&
                o.type in setOf(GeoType.POLYGON, GeoType.CIRCLE, GeoType.SECTOR, GeoType.CONIC) &&
                GeometryMath.isPointInsideRegion(rawWorld, o.evaluated)
        }

    /** Collects movable FreePoint IDs that directly define a geometric shape for whole-object dragging & rotation. */
    private fun collectMovableFreePointIds(obj: GeoObject, objects: List<GeoObject>): Set<String> {
        val byId = objects.associateBy { it.id }
        val out = LinkedHashSet<String>()
        fun addIfFree(id: String) {
            val o = byId[id]
            if (o != null && o.definition is GeoDefinition.FreePoint && !o.style.fixed) out.add(id)
        }
        when (val def = obj.definition) {
            is GeoDefinition.FreePoint -> if (!obj.style.fixed) out.add(obj.id)
            is GeoDefinition.LineTwoPoints -> { addIfFree(def.p1Id); addIfFree(def.p2Id) }
            is GeoDefinition.SegmentTwoPoints -> { addIfFree(def.p1Id); addIfFree(def.p2Id) }
            is GeoDefinition.RayTwoPoints -> { addIfFree(def.startId); addIfFree(def.throughId) }
            is GeoDefinition.VectorTwoPoints -> { addIfFree(def.startId); addIfFree(def.endId) }
            is GeoDefinition.CircleCenterPoint -> { addIfFree(def.centerId); addIfFree(def.throughId) }
            is GeoDefinition.CircleCenterRadius -> addIfFree(def.centerId)
            is GeoDefinition.CircleThreePoints -> { addIfFree(def.p1Id); addIfFree(def.p2Id); addIfFree(def.p3Id) }
            is GeoDefinition.CompassCircle -> addIfFree(def.centerId)
            is GeoDefinition.SemicircleDef -> { addIfFree(def.p1Id); addIfFree(def.p2Id) }
            is GeoDefinition.CircularArcDef -> { addIfFree(def.centerId); addIfFree(def.startId); addIfFree(def.endId) }
            is GeoDefinition.CircumcircularArcDef -> { addIfFree(def.p1Id); addIfFree(def.p2Id); addIfFree(def.p3Id) }
            is GeoDefinition.PolygonDef -> def.vertexIds.forEach(::addIfFree)
            is GeoDefinition.VectorPolygonDef -> def.vertexIds.forEach(::addIfFree)
            is GeoDefinition.DynamicRegularPolygonDef -> { addIfFree(def.p1Id); addIfFree(def.p2Id) }
            is GeoDefinition.PolylineDef -> def.vertexIds.forEach(::addIfFree)
            is GeoDefinition.EllipseDef -> { addIfFree(def.f1Id); addIfFree(def.f2Id); addIfFree(def.pointId) }
            is GeoDefinition.HyperbolaDef -> { addIfFree(def.f1Id); addIfFree(def.f2Id); addIfFree(def.pointId) }
            is GeoDefinition.ImageDef -> { addIfFree(def.corner1Id); addIfFree(def.corner2Id); def.corner4Id?.let(::addIfFree) }
            else -> {}
        }
        return out
    }

    private fun createFreePoint(world: Vec2): GeoObject =
        makeGeoObject(GeoType.POINT, GeoDefinition.FreePoint(world.x, world.y), "Point")

    private fun makeGeoObject(
        type: GeoType,
        def: GeoDefinition,
        cmdText: String,
        existingNames: MutableSet<String> = _uiState.value.objects.map { it.name }.toMutableSet(),
        explicitName: String? = null,
        isComplex: Boolean = false
    ): GeoObject {
        val prefs = _uiState.value.preferences
        var name = explicitName?.takeIf { it.isNotBlank() } ?: GeoKernel.nextAutoName(type, existingNames, isComplex)
        while (name in existingNames) name = "${name}_1"
        existingNames.add(name)
        return GeoObject(
            id = UUID.randomUUID().toString(),
            name = name,
            type = type,
            definition = def,
            style = GeoKernel.defaultStyleFor(type, def, prefs),
            constructionStep = ++stepCounter,
            commandText = cmdText
        )
    }

    private fun currentNumericVars(objects: List<GeoObject>): Map<String, Double> =
        objects.mapNotNull { o -> (o.evaluated as? EvaluatedValue.NumberVal)?.let { o.name to it.value } }.toMap()

    private fun currentObjLookup(
        objects: List<GeoObject>,
        vars: Map<String, Double> = currentNumericVars(objects)
    ): (String, String) -> Double? =
        GeoKernel.buildObjectLookup(objects.associateBy { it.name }, vars)

    private fun clearPending() = _uiState.update { it.copy(pendingStepIds = emptyList()) }
    private fun setStatus(msg: String) = _uiState.update { it.copy(statusMessage = msg) }
}
