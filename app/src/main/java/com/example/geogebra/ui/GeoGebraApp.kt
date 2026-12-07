package com.example.geogebra.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.geogebra.data.ConstructionSerializer
import com.example.geogebra.model.BarPosition
import com.example.geogebra.model.WorkspaceViewMode
import com.example.geogebra.ui.canvas.GraphicsCanvas
import com.example.geogebra.ui.icons.ClassicDisclosureTriangle
import com.example.geogebra.ui.icons.ClassicPaneCloseIcon
import com.example.geogebra.ui.keyboard.ComputerKeyboardController
import com.example.geogebra.ui.keyboard.ComputerKeyboardDock
import com.example.geogebra.ui.keyboard.ComputerKeyboardInterceptScope
import com.example.geogebra.ui.keyboard.LocalComputerKeyboardController
import com.example.geogebra.ui.keyboard.LocalMechanicalSoundEngine
import com.example.geogebra.ui.keyboard.LocalWorkstationModeActive
import com.example.geogebra.ui.keyboard.rememberMechanicalSoundEngine
import com.example.geogebra.ui.workstation.DesktopPopupController
import com.example.geogebra.ui.workstation.LandscapeDesktopWorkstation
import com.example.geogebra.ui.workstation.LocalVirtualCursorController
import com.example.geogebra.ui.workstation.VirtualCursorController
import com.example.geogebra.ui.workstation.WorkspaceLaunchModePrompt
import com.example.geogebra.viewmodel.ActiveDialog
import com.example.geogebra.viewmodel.ContextMenuState
import com.example.geogebra.viewmodel.GeoGebraUiState
import com.example.geogebra.viewmodel.GeoGebraViewModel
import com.example.ui.theme.*

@Composable
fun GeoGebraApp(
    vm: GeoGebraViewModel = viewModel()
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val appScope = rememberCoroutineScope()
    val layout = state.preferences.layout

    val onExitApp: () -> Unit = remember(vm, activity, appScope) {
        {
            appScope.launch {
                vm.flushAutosaveAndWait()
                activity?.finishAndRemoveTask() ?: activity?.finish()
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current

    // Flush any pending workspace autosave immediately when the app pauses or stops
    DisposableEffect(lifecycleOwner, vm) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                vm.flushAutosaveNow()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Apply orientation lock/unlock in-place (MainActivity handles configChanges without recreation!)
    LaunchedEffect(state.workspaceViewMode, activity) {
        when (state.workspaceViewMode) {
            WorkspaceViewMode.COMPUTER_VIEW -> {
                runCatching { activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE }
            }
            WorkspaceViewMode.MOBILE_VIEW -> {
                runCatching { activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
            }
            WorkspaceViewMode.UNSELECTED -> Unit
        }
    }

    // Hoisted app-wide Computer-Style Keyboard, Mechanical Sound Engine & Desktop Virtual Cursor
    val mechanicalSoundEngine = rememberMechanicalSoundEngine()
    val computerKeyboardController = remember(context) {
        ComputerKeyboardController(
            context = context.applicationContext,
            onGlobalUndo = vm::undo,
            onGlobalRedo = vm::redo,
            onToggleSoundSetting = { soundOn ->
                vm.setComputerKeyboardSound(soundOn)
            }
        )
    }
    val virtualCursorController = remember { VirtualCursorController() }
    val desktopPopupController = remember { DesktopPopupController() }

    LaunchedEffect(layout.computerStyleKeyboard) {
        computerKeyboardController.enabled = layout.computerStyleKeyboard
        if (!layout.computerStyleKeyboard) {
            computerKeyboardController.hide()
        }
    }
    LaunchedEffect(layout.computerKeyboardSound) {
        computerKeyboardController.soundEnabled = layout.computerKeyboardSound
    }

    // Wire virtual trackpad direct right-click & cursor-centered scroll-wheel zoom
    DisposableEffect(virtualCursorController, vm) {
        virtualCursorController.onCanvasRightClick = { cx, cy -> vm.onCanvasLongPress(cx, cy) }
        virtualCursorController.onCanvasWheelZoom = { cx, cy, zoom -> vm.zoomAt(cx, cy, zoom) }
        onDispose {
            virtualCursorController.onCanvasRightClick = null
            virtualCursorController.onCanvasWheelZoom = null
        }
    }

    // Zero-permission Android Photo Picker for Image Tool
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        vm.onImagePicked(uri)
    }

    LaunchedEffect(state.pendingImagePos) {
        if (state.pendingImagePos != null) {
            photoPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
    }

    // Export PNG state + SAF CreateDocument launcher
    var pendingPngConfig by remember { mutableStateOf<Pair<Int, Boolean>?>(null) }
    val exportPngLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("image/png")
    ) { uri ->
        val cfg = pendingPngConfig
        pendingPngConfig = null
        if (uri != null && cfg != null) {
            val bytes = ConstructionSerializer.exportPngBytes(
                objects = state.visibleObjects,
                prefs = state.preferences,
                viewCenter = state.viewCenter,
                scaleX = state.scaleX,
                scaleY = state.scaleY,
                scaleMultiplier = cfg.first,
                transparentBg = cfg.second
            )
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                Toast.makeText(context, "Exported PNG successfully", Toast.LENGTH_SHORT).show()
            }.onFailure {
                Toast.makeText(context, "PNG export failed: ${it.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Export SVG state + SAF CreateDocument launcher
    var pendingSvgTransparent by remember { mutableStateOf(false) }
    val exportSvgLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("image/svg+xml")
    ) { uri ->
        if (uri != null) {
            val svg = ConstructionSerializer.exportSvgString(
                objects = state.visibleObjects,
                prefs = state.preferences,
                viewCenter = state.viewCenter,
                scaleX = state.scaleX,
                scaleY = state.scaleY,
                transparentBg = pendingSvgTransparent
            )
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(svg.toByteArray()) }
                Toast.makeText(context, "Exported SVG successfully", Toast.LENGTH_SHORT).show()
            }.onFailure {
                Toast.makeText(context, "SVG export failed: ${it.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Export Classic 5 .ggb archive via SAF CreateDocument
    val exportGgbLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/vnd.geogebra.file")
    ) { uri ->
        if (uri != null) {
            val bytes = vm.exportGgbArchiveBytes()
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                Toast.makeText(context, "Exported Classic 5 .ggb archive", Toast.LENGTH_SHORT).show()
            }.onFailure {
                Toast.makeText(context, ".ggb export failed: ${it.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // SAF OpenDocument for external .ggb or .json constructions
    val openExternalLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val displayName = runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
            }.getOrNull() ?: uri.lastPathSegment ?: "Imported.ggb"

            val bytes = runCatching {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }.getOrNull()
            if (bytes != null) {
                vm.loadConstructionBytes(bytes, displayName)
            } else {
                Toast.makeText(context, "Unable to read selected file", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Companion pane tab selection when both Spreadsheet and Probability are enabled
    var activeCompanionTab by remember { mutableStateOf(0) } // 0 = Spreadsheet, 1 = Probability
    LaunchedEffect(layout.showSpreadsheetView, layout.showProbabilityCalculator) {
        if (layout.showSpreadsheetView && !layout.showProbabilityCalculator) activeCompanionTab = 0
        else if (!layout.showSpreadsheetView && layout.showProbabilityCalculator) activeCompanionTab = 1
    }

    val hasCompanion = layout.showSpreadsheetView || layout.showProbabilityCalculator

    val onExportGgbClick = {
        val base = state.currentFileName.substringBefore('.').ifBlank { "construction" }
        exportGgbLauncher.launch("$base.ggb")
    }
    val onExportPng: (Int, Boolean) -> Unit = { scale, transparent ->
        pendingPngConfig = scale to transparent
        exportPngLauncher.launch("${state.currentFileName.substringBefore('.')}.png")
    }
    val onExportSvg: (Boolean) -> Unit = { transparent ->
        pendingSvgTransparent = transparent
        exportSvgLauncher.launch("${state.currentFileName.substringBefore('.')}.svg")
    }
    val onOpenExternalJson = {
        openExternalLauncher.launch(arrayOf("*/*"))
    }

    // Predictive Back / Hardware Back support
    BackHandler(
        enabled = desktopPopupController.activePopup != null ||
            state.contextMenu != ContextMenuState.None ||
            state.activeDialog != ActiveDialog.None ||
            computerKeyboardController.isVisible ||
            layout.showConstructionProtocol ||
            hasCompanion
    ) {
        when {
            desktopPopupController.dismissActiveWithCallback() -> Unit
            state.contextMenu != ContextMenuState.None -> vm.dismissContextMenu()
            state.activeDialog != ActiveDialog.None -> vm.dismissDialog()
            computerKeyboardController.isVisible -> computerKeyboardController.hide()
            layout.showConstructionProtocol -> vm.updatePreferences {
                it.copy(layout = it.layout.copy(showConstructionProtocol = false))
            }
            layout.showProbabilityCalculator -> vm.updatePreferences {
                it.copy(layout = it.layout.copy(showProbabilityCalculator = false))
            }
            layout.showSpreadsheetView -> vm.updatePreferences {
                it.copy(layout = it.layout.copy(showSpreadsheetView = false))
            }
        }
    }

    // Shared dialogs/context menu host (rendered in-frame in Workstation mode, or as safe Dialogs in Mobile mode)
    val modalsHost: @Composable () -> Unit = {
        if (layout.showConstructionProtocol) {
            ConstructionProtocolDialog(
                state = state,
                onJumpToStep = { step ->
                    vm.updatePreferences { it.copy(layout = it.layout.copy(showNavigationBar = true, showConstructionProtocol = false)) }
                    vm.navFirst()
                    repeat(step) { vm.navNext() }
                },
                onDismiss = {
                    vm.updatePreferences { it.copy(layout = it.layout.copy(showConstructionProtocol = false)) }
                }
            )
        }
        GeoGebraToolDialogsHost(
            state = state,
            vm = vm,
            onExportPng = onExportPng,
            onExportSvg = onExportSvg,
            onOpenExternalJson = onOpenExternalJson
        )
        ClassicContextMenuHost(
            state = state,
            vm = vm
        )
    }

    CompositionLocalProvider(
        LocalComputerKeyboardController provides computerKeyboardController,
        LocalMechanicalSoundEngine provides mechanicalSoundEngine,
        LocalVirtualCursorController provides virtualCursorController
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(ClassicMenuBarBg)
        ) {
            val isLandscape = maxWidth > maxHeight
            val useWorkstationSplit = when (state.workspaceViewMode) {
                WorkspaceViewMode.COMPUTER_VIEW -> true
                WorkspaceViewMode.MOBILE_VIEW -> isLandscape && layout.landscapeDesktopSplit
                WorkspaceViewMode.UNSELECTED -> isLandscape && layout.landscapeDesktopSplit
            }

            // Hide Android status & navigation bars in Landscape Workstation mode to maximize screen real estate
            DisposableEffect(useWorkstationSplit, activity) {
                val window = activity?.window
                if (window != null) {
                    val insetsController = WindowCompat.getInsetsController(window, window.decorView)
                    if (useWorkstationSplit) {
                        insetsController.systemBarsBehavior =
                            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                        insetsController.hide(WindowInsetsCompat.Type.systemBars())
                    } else {
                        insetsController.show(WindowInsetsCompat.Type.systemBars())
                    }
                }
                onDispose {
                    if (useWorkstationSplit && window != null) {
                        WindowCompat.getInsetsController(window, window.decorView)
                            .show(WindowInsetsCompat.Type.systemBars())
                    }
                }
            }

            if (useWorkstationSplit) {
                // Ensure Computer-Style Keyboard interception is active for the docked desktop keyboard
                LaunchedEffect(Unit) {
                    computerKeyboardController.enabled = true
                }

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = ClassicMenuBarBg,
                    contentWindowInsets = WindowInsets.displayCutout
                ) { innerPadding ->
                    LandscapeDesktopWorkstation(
                        splitFraction = layout.landscapeSplitFraction,
                        onSplitFractionChange = vm::setLandscapeSplitFraction,
                        keyboardController = computerKeyboardController,
                        soundEngine = mechanicalSoundEngine,
                        cursorController = virtualCursorController,
                        popupController = desktopPopupController,
                        desktopContent = {
                            Box(modifier = Modifier.fillMaxSize()) {
                                GeoGebraWorkspaceColumn(
                                    state = state,
                                    vm = vm,
                                    activeCompanionTab = activeCompanionTab,
                                    onActiveCompanionTabChange = { activeCompanionTab = it },
                                    onExportGgbClick = onExportGgbClick,
                                    onExitApp = onExitApp,
                                    bottomSlot = null
                                )
                                // In-frame desktop modals & context menu inside the desktop frame
                                modalsHost()
                            }
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .consumeWindowInsets(innerPadding)
                    )
                }
            } else {
                // Restore user's configured keyboard preference when returning to Mobile View
                LaunchedEffect(layout.computerStyleKeyboard) {
                    computerKeyboardController.enabled = layout.computerStyleKeyboard
                }

                CompositionLocalProvider(LocalWorkstationModeActive provides false) {
                    ComputerKeyboardInterceptScope(
                        hostId = "main",
                        controller = computerKeyboardController
                    ) {
                        Scaffold(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(ClassicMenuBarBg),
                            containerColor = ClassicMenuBarBg,
                            contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
                        ) { innerPadding ->
                            GeoGebraWorkspaceColumn(
                                state = state,
                                vm = vm,
                                activeCompanionTab = activeCompanionTab,
                                onActiveCompanionTabChange = { activeCompanionTab = it },
                                onExportGgbClick = onExportGgbClick,
                                onExitApp = onExitApp,
                                bottomSlot = {
                                    ComputerKeyboardDock(
                                        hostId = "main",
                                        controller = computerKeyboardController,
                                        soundEngine = mechanicalSoundEngine
                                    )
                                },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(innerPadding)
                                    .consumeWindowInsets(innerPadding)
                                    .imePadding()
                            )
                        }
                    }

                    // Safe full-bounds portrait dialogs & context menu
                    modalsHost()
                }
            }

            // Launch Prompt on every fresh app open (Computer View vs Mobile View)
            AnimatedVisibility(
                visible = state.workspaceViewMode == WorkspaceViewMode.UNSELECTED,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(150))
            ) {
                WorkspaceLaunchModePrompt(
                    onSelectMode = { chosen ->
                        vm.selectWorkspaceViewMode(chosen)
                    }
                )
            }
        }
    }
}

@Composable
private fun GeoGebraWorkspaceColumn(
    state: GeoGebraUiState,
    vm: GeoGebraViewModel,
    activeCompanionTab: Int,
    onActiveCompanionTabChange: (Int) -> Unit,
    onExportGgbClick: () -> Unit,
    onExitApp: () -> Unit,
    bottomSlot: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier
) {
    val layout = state.preferences.layout
    val hasCompanion = layout.showSpreadsheetView || layout.showProbabilityCalculator

    Column(modifier = modifier.fillMaxSize()) {
        // 1. Classic 5 Menu Bar (always top)
        ClassicMenuBar(
            state = state,
            vm = vm,
            onExportPngClick = { vm.openDialog(ActiveDialog.ExportGraphic(isSvg = false)) },
            onExportSvgClick = { vm.openDialog(ActiveDialog.ExportGraphic(isSvg = true)) },
            onExportGgbClick = onExportGgbClick,
            onExitApp = onExitApp
        )

        // 2. Classic 5 Toolbar (if positioned at TOP)
        if (layout.toolbarPosition == BarPosition.TOP) {
            ClassicToolbar(state = state, vm = vm)
        }

        // 3. Optional Input Bar at TOP
        AnimatedVisibility(
            visible = layout.showInputBar && layout.inputBarPosition == BarPosition.TOP,
            enter = fadeIn(tween(140)) + expandVertically(tween(170)),
            exit = fadeOut(tween(110)) + shrinkVertically(tween(140))
        ) {
            ClassicInputBarWithKeypad(
                inputError = state.inputError,
                onSubmit = vm::submitInputBarCommand,
                onClearError = vm::clearInputError,
                draftText = state.inputBarText,
                draftCursor = state.inputBarCursor,
                savedHistory = state.inputBarHistory,
                onDraftChange = vm::updateInputBarDraft,
                onHistoryAppend = vm::appendInputBarHistory
            )
        }

        // 4. Main Resizable Split-Pane Workspace: Algebra + Graphics (with Classic 5 header & collapsible Style Bar) + Companion
        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val density = LocalDensity.current
            val totalWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
            val totalHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
            val isWideForSideCompanion = maxWidth >= 680.dp

            val latestAlgebraFrac by rememberUpdatedState(state.algebraPaneFraction)
            val latestCompanionFrac by rememberUpdatedState(state.companionPaneFraction)

            val mainContent: @Composable (Modifier) -> Unit = { containerMod ->
                BoxWithConstraints(modifier = containerMod) {
                    val rowWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
                    val algFrac = state.algebraPaneFraction.coerceIn(0.16f, 0.55f)
                    val minAlg = minOf(115.dp, maxWidth * 0.45f)
                    val maxAlg = maxOf(minAlg, maxWidth * 0.60f)
                    val algebraWidth = (maxWidth * algFrac).coerceIn(minAlg, maxAlg)

                    Row(modifier = Modifier.fillMaxSize()) {
                        if (layout.showAlgebraView) {
                            AlgebraViewPane(
                                state = state,
                                vm = vm,
                                modifier = if (layout.showGraphicsView) {
                                    Modifier.width(algebraWidth).fillMaxHeight()
                                } else {
                                    Modifier.fillMaxSize()
                                }
                            )
                        }

                        if (layout.showAlgebraView && layout.showGraphicsView) {
                            ResizablePaneDivider(
                                vertical = true,
                                onDragDeltaPx = { dx ->
                                    vm.setAlgebraPaneFraction(latestAlgebraFrac + dx / rowWidthPx)
                                },
                                onDoubleTapReset = { vm.setAlgebraPaneFraction(0.28f) },
                                testTagName = "algebra_pane_divider"
                            )
                        }

                        if (layout.showGraphicsView) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            ) {
                                // Authentic GeoGebra Classic 5 Graphics Pane Header: `[▸/▾] Graphics` + right `[×]`
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(27.dp)
                                        .background(Brush.verticalGradient(listOf(Color(0xFFF1F1F1), Color(0xFFE3E3E3))))
                                        .border(width = 0.75.dp, color = Color(0xFFC0C0C0))
                                        .clickable {
                                            vm.updatePreferences { p ->
                                                p.copy(layout = p.layout.copy(showStyleBar = !p.layout.showStyleBar))
                                            }
                                        }
                                        .padding(horizontal = 7.dp)
                                        .testTag("graphics_pane_header"),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    ClassicDisclosureTriangle(
                                        expanded = layout.showStyleBar,
                                        size = 9.dp,
                                        tint = Color(0xFF666666)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "Graphics",
                                        fontFamily = InterFontFamily,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color(0xFF333333),
                                        maxLines = 1,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (layout.showAlgebraView || hasCompanion) {
                                        Box(
                                            modifier = Modifier
                                                .size(20.dp)
                                                .clickable {
                                                    vm.updatePreferences { p -> p.copy(layout = p.layout.copy(showGraphicsView = false)) }
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            ClassicPaneCloseIcon(size = 15.dp)
                                        }
                                    }
                                }

                                AnimatedVisibility(
                                    visible = layout.showStyleBar,
                                    enter = fadeIn(tween(140)) + expandVertically(tween(160)),
                                    exit = fadeOut(tween(110)) + shrinkVertically(tween(140))
                                ) {
                                    ClassicStyleBar(state = state, vm = vm)
                                }

                                GraphicsCanvas(
                                    state = state,
                                    onCanvasSizeChanged = vm::updateCanvasSize,
                                    onTap = vm::onCanvasTap,
                                    onLongPress = vm::onCanvasLongPress,
                                    onObjectLongPress = { id, sx, sy -> vm.openObjectContextMenu(id, sx, sy, fromAlgebraView = false) },
                                    onSelectObject = vm::selectObject,
                                    onDeleteObject = vm::deleteObjectCascade,
                                    onToggleObjectVisibility = vm::toggleObjectVisibility,
                                    onToggleObjectLabel = vm::toggleObjectLabel,
                                    onDragStart = vm::onDragStart,
                                    onDragMove = vm::onDragMove,
                                    onDragEnd = vm::onDragEnd,
                                    onPinchZoomPan = { cx, cy, zoom, panX, panY ->
                                        if (panX != 0f || panY != 0f) vm.panView(panX, panY)
                                        if (zoom != 1.0) vm.zoomAt(cx, cy, zoom)
                                    },
                                    onSliderChange = vm::updateSliderValue,
                                    onSliderToggleAnim = vm::toggleSliderAnimation,
                                    onToggleAnySliderAnim = vm::toggleAnySliderAnimation,
                                    onMoveControlStart = vm::beginOverlayControlDrag,
                                    onMoveControl = vm::moveOverlayControl,
                                    onLabelDragStart = vm::beginLabelDrag,
                                    onMoveLabel = vm::moveObjectLabel,
                                    onResetLabelOffset = vm::resetObjectLabelOffset,
                                    onButtonClick = vm::triggerButtonScript,
                                    onCheckBoxToggle = vm::toggleCheckBox,
                                    onInputBoxSubmit = vm::submitInputBoxValue,
                                    modifier = Modifier.weight(1f).fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }

            val companionContent: @Composable (Modifier) -> Unit = { compMod ->
                Column(modifier = compMod) {
                    if (layout.showSpreadsheetView && layout.showProbabilityCalculator) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(ClassicHeaderBg)
                                .border(0.5.dp, ClassicBorder)
                                .padding(horizontal = 6.dp, vertical = 3.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            CompanionTabChip(
                                label = "Spreadsheet",
                                selected = activeCompanionTab == 0,
                                onClick = { onActiveCompanionTabChange(0) }
                            )
                            CompanionTabChip(
                                label = "Probability Calculator",
                                selected = activeCompanionTab == 1,
                                onClick = { onActiveCompanionTabChange(1) }
                            )
                        }
                    }
                    if (layout.showSpreadsheetView && (!layout.showProbabilityCalculator || activeCompanionTab == 0)) {
                        SpreadsheetViewPane(
                            cells = state.spreadsheetCells,
                            onUpdateCell = vm::updateSpreadsheetCell,
                            onCreateList = vm::createGeoListFromSpreadsheet,
                            onCreatePoints = vm::createPointsFromSpreadsheet,
                            onCreatePolyline = vm::createPolylineFromSpreadsheet,
                            onCreateBestFitLine = vm::createBestFitLineFromSpreadsheet,
                            onClose = {
                                vm.updatePreferences { it.copy(layout = it.layout.copy(showSpreadsheetView = false)) }
                            },
                            modifier = Modifier.weight(1f).fillMaxWidth()
                        )
                    } else if (layout.showProbabilityCalculator) {
                        ProbabilityCalculatorPane(
                            onClose = {
                                vm.updatePreferences { it.copy(layout = it.layout.copy(showProbabilityCalculator = false)) }
                            },
                            modifier = Modifier.weight(1f).fillMaxWidth()
                        )
                    }
                }
            }

            val hasMainPane = layout.showAlgebraView || layout.showGraphicsView
            when {
                !hasCompanion -> mainContent(Modifier.fillMaxSize())
                !hasMainPane -> companionContent(Modifier.fillMaxSize())
                isWideForSideCompanion -> {
                    val compFrac = state.companionPaneFraction.coerceIn(0.24f, 0.62f)
                    val minCompW = minOf(220.dp, maxWidth * 0.45f)
                    val maxCompW = maxOf(minCompW, maxWidth * 0.65f)
                    val compWidth = (maxWidth * compFrac).coerceIn(minCompW, maxCompW)
                    Row(modifier = Modifier.fillMaxSize()) {
                        mainContent(Modifier.weight(1f).fillMaxHeight())
                        ResizablePaneDivider(
                            vertical = true,
                            onDragDeltaPx = { dx ->
                                vm.setCompanionPaneFraction(latestCompanionFrac - dx / totalWidthPx)
                            },
                            onDoubleTapReset = { vm.setCompanionPaneFraction(0.36f) },
                            testTagName = "companion_pane_divider"
                        )
                        companionContent(Modifier.width(compWidth).fillMaxHeight())
                    }
                }
                else -> {
                    val compFrac = state.companionPaneFraction.coerceIn(0.24f, 0.68f)
                    val minCompH = minOf(160.dp, maxHeight * 0.45f)
                    val maxCompH = maxOf(minCompH, maxHeight * 0.72f)
                    val compHeight = (maxHeight * compFrac).coerceIn(minCompH, maxCompH)
                    Column(modifier = Modifier.fillMaxSize()) {
                        mainContent(Modifier.weight(1f).fillMaxWidth())
                        ResizablePaneDivider(
                            vertical = false,
                            onDragDeltaPx = { dy ->
                                vm.setCompanionPaneFraction(latestCompanionFrac - dy / totalHeightPx)
                            },
                            onDoubleTapReset = { vm.setCompanionPaneFraction(0.42f) },
                            testTagName = "companion_pane_divider"
                        )
                        companionContent(Modifier.height(compHeight).fillMaxWidth())
                    }
                }
            }
        }

        // 6. Navigation Bar for Construction Steps
        AnimatedVisibility(
            visible = layout.showNavigationBar,
            enter = fadeIn(tween(140)) + expandVertically(tween(160)),
            exit = fadeOut(tween(110)) + shrinkVertically(tween(140))
        ) {
            ConstructionNavigationBar(state = state, vm = vm)
        }

        // 7. Classic 5 Toolbar (if positioned at BOTTOM)
        if (layout.toolbarPosition == BarPosition.BOTTOM) {
            ClassicToolbar(state = state, vm = vm)
        }

        // 8. Input Bar at BOTTOM (Classic 5 default)
        AnimatedVisibility(
            visible = layout.showInputBar && layout.inputBarPosition == BarPosition.BOTTOM,
            enter = fadeIn(tween(140)) + expandVertically(tween(170)),
            exit = fadeOut(tween(110)) + shrinkVertically(tween(140))
        ) {
            ClassicInputBarWithKeypad(
                inputError = state.inputError,
                onSubmit = vm::submitInputBarCommand,
                onClearError = vm::clearInputError,
                draftText = state.inputBarText,
                draftCursor = state.inputBarCursor,
                savedHistory = state.inputBarHistory,
                onDraftChange = vm::updateInputBarDraft,
                onHistoryAppend = vm::appendInputBarHistory
            )
        }

        // 9. Optional Bottom Keyboard Dock (Portrait / Mobile mode)
        bottomSlot?.invoke()
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun ResizablePaneDivider(
    vertical: Boolean,
    onDragDeltaPx: (Float) -> Unit,
    onDoubleTapReset: () -> Unit,
    testTagName: String
) {
    val latestOnDrag by rememberUpdatedState(onDragDeltaPx)
    val latestOnReset by rememberUpdatedState(onDoubleTapReset)

    Box(
        modifier = (if (vertical) Modifier.fillMaxHeight().width(10.dp) else Modifier.fillMaxWidth().height(10.dp))
            .background(Color(0xFFE6E9EE))
            .border(0.5.dp, ClassicBorder)
            .pointerInput(vertical) {
                detectTapGestures(onDoubleTap = { latestOnReset() })
            }
            .pointerInput(vertical) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    latestOnDrag(if (vertical) dragAmount.x else dragAmount.y)
                }
            }
            .testTag(testTagName),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = (if (vertical) Modifier.width(3.dp).height(32.dp) else Modifier.height(3.dp).width(32.dp))
                .clip(RoundedCornerShape(2.dp))
                .background(ClassicTextSecondary.copy(alpha = 0.55f))
        )
    }
}

@Composable
private fun CompanionTabChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(3.dp))
            .background(if (selected) ClassicActiveFill else Color.White)
            .border(1.dp, if (selected) ClassicActiveBorder else ClassicBorder, RoundedCornerShape(3.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) ClassicActiveBorder else ClassicTextPrimary
        )
    }
}
