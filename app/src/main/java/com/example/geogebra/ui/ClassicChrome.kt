package com.example.geogebra.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.geogebra.model.*
import com.example.geogebra.ui.icons.*
import com.example.geogebra.ui.keyboard.ComputerAwareAlertDialog
import com.example.geogebra.ui.keyboard.LocalWorkstationModeActive
import com.example.geogebra.ui.workstation.ClassicAdaptiveDropdown
import com.example.geogebra.viewmodel.ActiveDialog
import com.example.geogebra.viewmodel.GeoGebraUiState
import com.example.geogebra.viewmodel.GeoGebraViewModel
import com.example.ui.theme.*
import kotlin.math.roundToInt

private enum class OptionsSubPicker(val title: String) {
    ROUNDING("Rounding"),
    LABELING("Labeling"),
    FONT_SIZE("Font Size"),
    LANGUAGE("Language")
}

/**
 * Exact GeoGebra Classic 5 Top Menu Bar: File, Edit, View, Perspectives, Options, Tools, Help
 */
@Composable
fun ClassicMenuBar(
    state: GeoGebraUiState,
    vm: GeoGebraViewModel,
    onExportPngClick: () -> Unit,
    onExportSvgClick: () -> Unit,
    onExportGgbClick: () -> Unit = {},
    onExitApp: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var isMenuOpen by remember { mutableStateOf(false) }
    var displayedMenu by remember { mutableStateOf("File") }
    var activeOptionsPicker by remember { mutableStateOf<OptionsSubPicker?>(null) }
    var barWindowX by remember { mutableFloatStateOf(0f) }
    var barBottomInRootPx by remember { mutableFloatStateOf(0f) }
    var menuAnchorXPx by remember { mutableFloatStateOf(0f) }
    var menuAnchorRootXPx by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current

    val menuTitles = remember { listOf("File", "Edit", "View", "Perspectives", "Options", "Tools", "Help") }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .onGloballyPositioned { coords ->
                barWindowX = coords.positionInWindow().x
                barBottomInRootPx = coords.boundsInRoot().bottom
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ClassicMenuBarBg)
                .border(width = 0.5.dp, color = ClassicBorder)
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically
            ) {
                menuTitles.forEach { title ->
                    MenuBarButton(
                        title = title,
                        active = isMenuOpen && displayedMenu == title,
                        onClickWithPosition = { itemWinX, itemRootX ->
                            if (isMenuOpen && displayedMenu == title) {
                                isMenuOpen = false
                            } else {
                                menuAnchorXPx = (itemWinX - barWindowX).coerceAtLeast(0f)
                                menuAnchorRootXPx = itemRootX.coerceAtLeast(0f)
                                displayedMenu = title
                                isMenuOpen = true
                            }
                        }
                    )
                }
            }

            // Subtle autosave indicator pill (fades in once session is saved)
            AnimatedVisibility(
                visible = state.lastAutosavedAtMs > 0L && state.objects.isNotEmpty(),
                enter = fadeIn(tween(220)),
                exit = fadeOut(tween(180))
            ) {
                Row(
                    modifier = Modifier
                        .padding(end = 4.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFFE7F2EC))
                        .border(0.5.dp, Color(0xFFB7DEC6), RoundedCornerShape(10.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircleOutline,
                        contentDescription = "Session autosaved",
                        modifier = Modifier.size(12.dp),
                        tint = Color(0xFF1F7A47)
                    )
                    Text(
                        text = "Saved",
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 10.sp,
                        color = Color(0xFF1F7A47),
                        maxLines = 1
                    )
                }
            }

            // Right-side quick Undo/Redo & Classic 5 Preferences Gear Popup
            IconButton(
                onClick = { vm.undo() },
                enabled = state.canUndo,
                modifier = Modifier.size(32.dp).testTag("undo_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo", modifier = Modifier.size(17.dp))
            }
            IconButton(
                onClick = { vm.redo() },
                enabled = state.canRedo,
                modifier = Modifier.size(32.dp).testTag("redo_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo", modifier = Modifier.size(17.dp))
            }
            ClassicPreferencesGearMenuButton(
                popupId = "menubar_prefs_gear",
                state = state,
                vm = vm,
                buttonSize = 30.dp,
                iconSize = 17.dp,
                modifier = Modifier.testTag("preferences_button")
            )
        }

        // Anchored desktop menu (in-frame in Workstation mode so cursor stays visible & clickable)
        val anchorXDp = with(density) { menuAnchorXPx.toDp() }
        val desktopMenuWidth = when (displayedMenu) {
            "File" -> 212.dp
            "Edit" -> 196.dp
            "View" -> 236.dp
            "Perspectives" -> 186.dp
            "Options" -> 236.dp
            "Tools" -> 204.dp
            else -> 244.dp
        }
        ClassicAdaptiveDropdown(
            popupId = "classic_menubar",
            expanded = isMenuOpen,
            onDismissRequest = { isMenuOpen = false },
            anchorLeftInRootPx = menuAnchorRootXPx,
            anchorBottomInRootPx = barBottomInRootPx,
            mobileOffset = DpOffset(x = anchorXDp, y = 0.dp),
            desktopWidth = desktopMenuWidth
        ) {
            when (displayedMenu) {
                "File" -> {
                    ClassicMenuEntry("New Window / New", Icons.Default.NoteAdd) { isMenuOpen = false; vm.requestNewConstruction() }
                    ClassicMenuEntry("Open (.ggb / .json)...", Icons.Default.FolderOpen) { isMenuOpen = false; vm.refreshSavedFiles(); vm.openDialog(ActiveDialog.OpenFile) }
                    HorizontalDivider()
                    ClassicMenuEntry("Save", Icons.Default.Save) { isMenuOpen = false; vm.saveCurrentConstruction() }
                    ClassicMenuEntry("Save As...", Icons.Default.SaveAs) { isMenuOpen = false; vm.openDialog(ActiveDialog.SaveAs) }
                    HorizontalDivider()
                    ClassicMenuEntry("Export Classic 5 (.ggb)...", Icons.Default.Archive) { isMenuOpen = false; onExportGgbClick() }
                    ClassicMenuEntry("Export Image (PNG)...", Icons.Default.Image) { isMenuOpen = false; onExportPngClick() }
                    ClassicMenuEntry("Export SVG...", Icons.Default.Polyline) { isMenuOpen = false; onExportSvgClick() }
                    HorizontalDivider()
                    ClassicMenuEntry("Exit", Icons.AutoMirrored.Filled.ExitToApp) { isMenuOpen = false; onExitApp() }
                }

                "Edit" -> {
                    ClassicMenuEntry("Undo (Ctrl+Z)", Icons.AutoMirrored.Filled.Undo, enabled = state.canUndo) { isMenuOpen = false; vm.undo() }
                    ClassicMenuEntry("Redo (Ctrl+Y)", Icons.AutoMirrored.Filled.Redo, enabled = state.canRedo) { isMenuOpen = false; vm.redo() }
                    HorizontalDivider()
                    ClassicMenuEntry("Copy Visual Style", Icons.Default.FormatPaint) { isMenuOpen = false; vm.selectTool(GeoTool.COPY_VISUAL_STYLE) }
                    ClassicMenuEntry("Object Properties...", Icons.Default.Tune) { isMenuOpen = false; vm.openPreferencesDialog(0) }
                    ClassicMenuEntry("Select All", Icons.Default.SelectAll) { isMenuOpen = false; vm.selectAllObjects() }
                }

                "View" -> {
                    val layout = state.preferences.layout
                    ClassicCheckMenuEntry("Algebra", layout.showAlgebraView) {
                        vm.updatePreferences { it.copy(layout = it.layout.copy(showAlgebraView = !it.layout.showAlgebraView)) }
                    }
                    ClassicCheckMenuEntry("Graphics", layout.showGraphicsView) {
                        vm.updatePreferences { it.copy(layout = it.layout.copy(showGraphicsView = !it.layout.showGraphicsView)) }
                    }
                    ClassicCheckMenuEntry("Spreadsheet", layout.showSpreadsheetView) {
                        vm.updatePreferences { it.copy(layout = it.layout.copy(showSpreadsheetView = !it.layout.showSpreadsheetView)) }
                    }
                    ClassicCheckMenuEntry("Probability Calculator", layout.showProbabilityCalculator) {
                        vm.updatePreferences { it.copy(layout = it.layout.copy(showProbabilityCalculator = !it.layout.showProbabilityCalculator)) }
                    }
                    HorizontalDivider()
                    ClassicCheckMenuEntry("Input Bar", layout.showInputBar) {
                        vm.updatePreferences { it.copy(layout = it.layout.copy(showInputBar = !it.layout.showInputBar)) }
                    }
                    ClassicCheckMenuEntry("Style Bar", layout.showStyleBar) {
                        vm.updatePreferences { it.copy(layout = it.layout.copy(showStyleBar = !it.layout.showStyleBar)) }
                    }
                    HorizontalDivider()
                    ClassicCheckMenuEntry("Navigation Bar for Construction Steps", layout.showNavigationBar) {
                        vm.updatePreferences { it.copy(layout = it.layout.copy(showNavigationBar = !it.layout.showNavigationBar)) }
                    }
                    ClassicCheckMenuEntry("Construction Protocol", layout.showConstructionProtocol) {
                        isMenuOpen = false
                        vm.updatePreferences { it.copy(layout = it.layout.copy(showConstructionProtocol = !it.layout.showConstructionProtocol)) }
                    }
                }

                "Perspectives" -> {
                    Perspective.entries.forEach { persp ->
                        ClassicMenuEntry(persp.label, Icons.Default.Dashboard) {
                            isMenuOpen = false
                            vm.applyPerspective(persp)
                        }
                    }
                }

                "Options" -> {
                    ClassicSubMenuTrigger("Rounding", state.preferences.roundingMode.label) {
                        isMenuOpen = false
                        activeOptionsPicker = OptionsSubPicker.ROUNDING
                    }
                    ClassicSubMenuTrigger("Labeling", state.preferences.labelingMode.label) {
                        isMenuOpen = false
                        activeOptionsPicker = OptionsSubPicker.LABELING
                    }
                    ClassicSubMenuTrigger("Font Size", "${state.preferences.fontSizePt} pt") {
                        isMenuOpen = false
                        activeOptionsPicker = OptionsSubPicker.FONT_SIZE
                    }
                    ClassicSubMenuTrigger("Language", state.preferences.language) {
                        isMenuOpen = false
                        activeOptionsPicker = OptionsSubPicker.LANGUAGE
                    }
                    HorizontalDivider()
                    ClassicCheckMenuEntry("Computer-Style Keyboard", state.preferences.layout.computerStyleKeyboard) {
                        isMenuOpen = false
                        vm.setComputerStyleKeyboard(!state.preferences.layout.computerStyleKeyboard)
                    }
                    ClassicCheckMenuEntry("Landscape Desktop Layout", state.preferences.layout.landscapeDesktopSplit) {
                        isMenuOpen = false
                        vm.setLandscapeDesktopSplit(!state.preferences.layout.landscapeDesktopSplit)
                    }
                    ClassicCheckMenuEntry(
                        "Computer View (Lock Landscape)",
                        state.workspaceViewMode == WorkspaceViewMode.COMPUTER_VIEW
                    ) {
                        isMenuOpen = false
                        val next = if (state.workspaceViewMode == WorkspaceViewMode.COMPUTER_VIEW) {
                            WorkspaceViewMode.MOBILE_VIEW
                        } else {
                            WorkspaceViewMode.COMPUTER_VIEW
                        }
                        vm.selectWorkspaceViewMode(next)
                    }
                    ClassicMenuEntry("Advanced...", Icons.Default.Settings) {
                        isMenuOpen = false
                        vm.openPreferencesDialog(4)
                    }
                    HorizontalDivider()
                    ClassicMenuEntry("Save Settings", Icons.Default.Save) {
                        isMenuOpen = false
                        vm.saveSettingsPersistent()
                    }
                    ClassicMenuEntry("Restore Default Settings", Icons.Default.Restore) {
                        isMenuOpen = false
                        vm.restoreDefaultSettings()
                    }
                }

                "Tools" -> {
                    ClassicMenuEntry("Create New Tool...", Icons.Default.Build) {
                        isMenuOpen = false
                        vm.openDialog(ActiveDialog.CreateNewTool)
                    }
                    if (state.customMacros.isNotEmpty()) {
                        HorizontalDivider()
                        state.customMacros.forEach { macro ->
                            ClassicMenuEntry("Use: ${macro.name}", Icons.Default.Extension) {
                                isMenuOpen = false
                                vm.selectCustomMacro(macro.id)
                            }
                        }
                    }
                    HorizontalDivider()
                    ClassicMenuEntry("Preferences...", Icons.Default.Settings) {
                        isMenuOpen = false
                        vm.openPreferencesDialog(2)
                    }
                }

                "Help" -> {
                    ClassicMenuEntry("AFS Math Lab Reference & Shortcuts", Icons.Default.HelpOutline) {
                        isMenuOpen = false
                        vm.openDialog(ActiveDialog.HelpAbout)
                    }
                }
            }
        }
    }

    // Scrollable Classic 5 Options Submenu Picker Dialogs (Rounding, Labeling, Font Size, Language)
    activeOptionsPicker?.let { picker ->
        OptionsSubPickerDialog(
            picker = picker,
            state = state,
            vm = vm,
            onDismiss = { activeOptionsPicker = null }
        )
    }
}

@Composable
private fun OptionsSubPickerDialog(
    picker: OptionsSubPicker,
    state: GeoGebraUiState,
    vm: GeoGebraViewModel,
    onDismiss: () -> Unit
) {
    ComputerAwareAlertDialog(
        hostId = "options_subpicker",
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Options — ${picker.title}",
                style = MaterialTheme.typography.titleMedium
            )
        },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                when (picker) {
                    OptionsSubPicker.ROUNDING -> {
                        items(RoundingMode.entries) { mode ->
                            OptionsPickerRow(
                                label = mode.label,
                                selected = state.preferences.roundingMode == mode,
                                onClick = {
                                    vm.updatePreferences { it.copy(roundingMode = mode) }
                                    onDismiss()
                                }
                            )
                        }
                    }

                    OptionsSubPicker.LABELING -> {
                        items(LabelingMode.entries) { mode ->
                            OptionsPickerRow(
                                label = mode.label,
                                selected = state.preferences.labelingMode == mode,
                                onClick = {
                                    vm.updatePreferences { it.copy(labelingMode = mode) }
                                    onDismiss()
                                }
                            )
                        }
                    }

                    OptionsSubPicker.FONT_SIZE -> {
                        items(listOf(12, 14, 16, 18, 20, 24, 28, 32)) { pt ->
                            OptionsPickerRow(
                                label = "$pt pt",
                                selected = state.preferences.fontSizePt == pt,
                                onClick = {
                                    vm.updatePreferences { it.copy(fontSizePt = pt) }
                                    onDismiss()
                                }
                            )
                        }
                    }

                    OptionsSubPicker.LANGUAGE -> {
                        items(listOf("English", "English (UK)", "Deutsch", "Español", "Français")) { lang ->
                            OptionsPickerRow(
                                label = lang,
                                selected = state.preferences.language == lang,
                                onClick = {
                                    vm.updatePreferences { it.copy(language = lang) }
                                    onDismiss()
                                }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun OptionsPickerRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(4.dp))
            .background(if (selected) ClassicActiveFill else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = "Selected",
                tint = ClassicActiveBorder,
                modifier = Modifier.size(18.dp)
            )
        } else {
            Spacer(Modifier.size(18.dp))
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) ClassicActiveBorder else ClassicTextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun MenuBarButton(
    title: String,
    active: Boolean,
    onClickWithPosition: (windowX: Float, rootX: Float) -> Unit
) {
    var itemWindowX by remember { mutableFloatStateOf(0f) }
    var itemRootX by remember { mutableFloatStateOf(0f) }
    Box(
        modifier = Modifier
            .onGloballyPositioned { coords ->
                itemWindowX = coords.positionInWindow().x
                itemRootX = coords.positionInRoot().x
            }
            .clip(RoundedCornerShape(3.dp))
            .background(if (active) ClassicActiveFill else Color.Transparent)
            .border(
                width = if (active) 0.75.dp else 0.dp,
                color = if (active) ClassicActiveBorder else Color.Transparent,
                shape = RoundedCornerShape(3.dp)
            )
            .clickable { onClickWithPosition(itemWindowX, itemRootX) }
            .padding(horizontal = 7.dp, vertical = 5.dp)
            .testTag("menu_${title.lowercase()}")
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = if (active) ClassicActiveBorder else ClassicTextPrimary
        )
    }
}

@Composable
private fun ClassicMenuEntry(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    if (LocalWorkstationModeActive.current) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = enabled, onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(15.dp),
                tint = if (enabled) Color(0xFF3E4A59) else ClassicTextSecondary.copy(alpha = 0.45f)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                fontFamily = InterFontFamily,
                fontSize = 12.sp,
                color = if (enabled) ClassicTextPrimary else ClassicTextSecondary.copy(alpha = 0.45f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
    } else {
        DropdownMenuItem(
            text = { Text(label, style = MaterialTheme.typography.bodyMedium) },
            leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) },
            enabled = enabled,
            onClick = onClick
        )
    }
}

@Composable
private fun ClassicCheckMenuEntry(label: String, checked: Boolean, onClick: () -> Unit) {
    if (LocalWorkstationModeActive.current) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(if (checked) ClassicActiveFill.copy(alpha = 0.55f) else Color.Transparent)
                .clickable(onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (checked) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = ClassicActiveBorder
                )
            } else {
                Spacer(Modifier.size(15.dp))
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                fontFamily = InterFontFamily,
                fontSize = 12.sp,
                fontWeight = if (checked) FontWeight.Medium else FontWeight.Normal,
                color = if (checked) ClassicActiveBorder else ClassicTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
    } else {
        DropdownMenuItem(
            text = { Text(label, style = MaterialTheme.typography.bodyMedium) },
            leadingIcon = {
                if (checked) Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp), tint = ClassicActiveBorder)
                else Spacer(Modifier.size(18.dp))
            },
            onClick = onClick
        )
    }
}

@Composable
private fun ClassicSubMenuTrigger(label: String, value: String, onClick: () -> Unit) {
    if (LocalWorkstationModeActive.current) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                fontFamily = InterFontFamily,
                fontSize = 12.sp,
                color = ClassicTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = value,
                fontFamily = InterFontFamily,
                fontSize = 10.5.sp,
                color = ClassicTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = ClassicTextSecondary
            )
        }
    } else {
        DropdownMenuItem(
            text = {
                Column {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = ClassicTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = value,
                        style = MaterialTheme.typography.labelSmall,
                        color = ClassicTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            },
            trailingIcon = { Icon(Icons.Default.ChevronRight, contentDescription = null, modifier = Modifier.size(18.dp)) },
            onClick = onClick
        )
    }
}

/**
 * Exact GeoGebra Classic 5 11-Category 2D Toolbar with silver desktop gradient,
 * 1.dp #BDBDBD borders, active #336699 / #D6E4F0 highlight, and dropdown tool menus.
 */
@Composable
fun ClassicToolbar(
    state: GeoGebraUiState,
    vm: GeoGebraViewModel,
    modifier: Modifier = Modifier
) {
    var isGroupMenuOpen by remember { mutableStateOf(false) }
    var displayedGroup by remember { mutableStateOf(ToolGroup.MOVE) }
    var expandedCustomMenu by remember { mutableStateOf(false) }
    var toolbarWindowX by remember { mutableFloatStateOf(0f) }
    var toolbarBottomInRootPx by remember { mutableFloatStateOf(0f) }
    var toolbarAnchorXPx by remember { mutableFloatStateOf(0f) }
    var toolbarAnchorRootXPx by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current
    val inWorkstation = LocalWorkstationModeActive.current

    val activeToolTitle = state.activeCustomMacroId?.let { id ->
        state.customMacros.find { it.id == id }?.name
    } ?: state.activeTool.label
    val activeToolSubtext = state.activeCustomMacroId?.let { id ->
        state.customMacros.find { it.id == id }?.tooltip
    } ?: state.statusMessage ?: state.activeTool.helpText
    val showTooltips = state.preferences.graphics.tooltips != TooltipMode.OFF

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val toolCount = ToolGroup.entries.size + (if (state.customMacros.isNotEmpty()) 1 else 0)
        val gapDp = if (inWorkstation) 3.dp else 4.dp
        val hPadDp = if (inWorkstation) 5.dp else 6.dp
        val idealBtnSize = if (inWorkstation) 36.dp else 42.dp
        val idealIconsTotalW = idealBtnSize * toolCount + gapDp * (toolCount - 1) + hPadDp * 2
        val rightClusterReserve = 62.dp
        val showToolbarRightCluster = maxWidth >= idealIconsTotalW + rightClusterReserve + 8.dp
        val effectiveRightReserve = if (showToolbarRightCluster) rightClusterReserve else 0.dp
        // Only place inline help beside the 11 icons when there is genuine leftover room (>= 150.dp)
        // so ALL 11 Classic 5 toolbar buttons stay 100% visible with zero horizontal clipping!
        val showInlineHelp = showTooltips && (maxWidth - idealIconsTotalW - effectiveRightReserve >= 150.dp)

        // When inline help sits below (or tooltips are off), fit all 11 icons cleanly into maxWidth
        val availForIcons = (maxWidth - effectiveRightReserve - hPadDp * 2 - gapDp * (toolCount - 1)).coerceAtLeast(1.dp)
        val fitBtnSize = (availForIcons / toolCount).coerceIn(28.dp, idealBtnSize)
        val iconBtnSize = if (showInlineHelp || showToolbarRightCluster) idealBtnSize else fitBtnSize
        val iconGraphicSize = (iconBtnSize * 0.68f).coerceIn(19.dp, 28.dp)
        val needsIconsScroll = !showInlineHelp && !showToolbarRightCluster && (iconBtnSize * toolCount + gapDp * (toolCount - 1) + hPadDp * 2 > maxWidth + 1.dp)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(ClassicToolbarTop, ClassicToolbarBottom)))
                .border(width = 0.75.dp, color = ClassicBorder)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { coords ->
                        toolbarWindowX = coords.positionInWindow().x
                        toolbarBottomInRootPx = coords.boundsInRoot().bottom
                    }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = hPadDp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = if (needsIconsScroll) {
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                        } else {
                            Modifier
                        },
                        horizontalArrangement = Arrangement.spacedBy(gapDp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                ToolGroup.entries.forEach { group ->
                    val groupTool = state.activeGroupTools[group] ?: toolsInGroup(group).first()
                    val isActive = state.activeCustomMacroId == null && state.activeTool.group == group
                    var buttonWindowX by remember { mutableFloatStateOf(0f) }
                    var buttonRootX by remember { mutableFloatStateOf(0f) }
                    val btnBg by animateColorAsState(
                        targetValue = if (isActive) ClassicActiveFill else Color.White.copy(alpha = 0.85f),
                        animationSpec = tween(140),
                        label = "tool_btn_bg"
                    )
                    val btnBorder by animateColorAsState(
                        targetValue = if (isActive) ClassicActiveBorder else ClassicBorder,
                        animationSpec = tween(140),
                        label = "tool_btn_border"
                    )
                    val btnScale by animateFloatAsState(
                        targetValue = if (isActive) 1.03f else 1f,
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "tool_btn_scale"
                    )
                    Box(
                        modifier = Modifier
                            .onGloballyPositioned { coords ->
                                buttonWindowX = coords.positionInWindow().x
                                buttonRootX = coords.positionInRoot().x
                            }
                            .size(iconBtnSize)
                            .scale(btnScale)
                            .clip(RoundedCornerShape(4.dp))
                            .background(btnBg)
                            .border(
                                width = if (isActive) 1.5.dp else 1.dp,
                                color = btnBorder,
                                shape = RoundedCornerShape(4.dp)
                            )
                            .clickable {
                                if (!isActive) {
                                    vm.selectTool(groupTool)
                                }
                                if (isGroupMenuOpen && displayedGroup == group) {
                                    isGroupMenuOpen = false
                                } else {
                                    toolbarAnchorXPx = (buttonWindowX - toolbarWindowX).coerceAtLeast(0f)
                                    toolbarAnchorRootXPx = buttonRootX.coerceAtLeast(0f)
                                    displayedGroup = group
                                    isGroupMenuOpen = true
                                }
                            }
                            .testTag("toolbar_group_${group.name.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        ClassicToolIcon(tool = groupTool, size = iconGraphicSize)
                        // Classic 5 bottom-right tiny dropdown triangle indicator
                        Icon(
                            imageVector = Icons.Default.ArrowDropDown,
                            contentDescription = "Expand ${group.title}",
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .size(11.dp),
                            tint = if (isActive) ClassicActiveBorder else ClassicTextSecondary
                        )
                    }
                }

                // Custom Macro Tools Button (appears once user creates any custom tool)
                if (state.customMacros.isNotEmpty()) {
                    val activeCustom = state.activeCustomMacroId != null
                    var customWinX by remember { mutableFloatStateOf(0f) }
                    var customRootX by remember { mutableFloatStateOf(0f) }
                    Box(
                        modifier = Modifier
                            .onGloballyPositioned { coords ->
                                customWinX = coords.positionInWindow().x
                                customRootX = coords.positionInRoot().x
                            }
                            .size(iconBtnSize)
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (activeCustom) ClassicActiveFill else Color.White.copy(alpha = 0.85f))
                            .border(if (activeCustom) 1.5.dp else 1.dp, if (activeCustom) ClassicActiveBorder else ClassicBorder, RoundedCornerShape(4.dp))
                            .clickable {
                                toolbarAnchorXPx = (customWinX - toolbarWindowX).coerceAtLeast(0f)
                                toolbarAnchorRootXPx = customRootX.coerceAtLeast(0f)
                                expandedCustomMenu = true
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Extension, contentDescription = "Custom Tools", tint = ClassicActiveBorder, modifier = Modifier.size(19.dp))
                    }
                }
            }

                    // Authentic Classic 5 inline active tool title + 1-line help beside the 11 tool icons
                    if (showInlineHelp) {
                        Spacer(Modifier.width(10.dp))
                        AnimatedContent(
                            targetState = activeToolTitle to activeToolSubtext,
                            transitionSpec = {
                                fadeIn(tween(130)) togetherWith fadeOut(tween(100))
                            },
                            label = "inline_toolbar_help",
                            modifier = Modifier
                                .weight(1f)
                                .testTag("toolbar_inline_help")
                        ) { (titleTxt, helpTxt) ->
                            Column(verticalArrangement = Arrangement.Center) {
                                Text(
                                    text = titleTxt,
                                    fontFamily = InterFontFamily,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = ClassicTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = helpTxt,
                                    fontFamily = InterFontFamily,
                                    fontSize = 10.sp,
                                    color = ClassicTextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    } else if (showToolbarRightCluster) {
                        Spacer(Modifier.weight(1f))
                    }

                    // Authentic Classic 5 right-corner 2x2 utility cluster: Undo / Redo on top, Help / Preferences Gear below
                    if (showToolbarRightCluster) {
                        Spacer(Modifier.width(6.dp))
                        Column(
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            horizontalAlignment = Alignment.End
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                Box(
                                    modifier = Modifier
                                        .size(width = 24.dp, height = 17.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(Color.White.copy(alpha = if (state.canUndo) 0.92f else 0.55f))
                                        .border(0.75.dp, Color(0xFFC2C6CC), RoundedCornerShape(3.dp))
                                        .clickable(enabled = state.canUndo) { vm.undo() },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Undo,
                                        contentDescription = "Undo",
                                        modifier = Modifier.size(12.dp),
                                        tint = if (state.canUndo) Color(0xFF4C5560) else Color(0xFFB5BCC4)
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(width = 24.dp, height = 17.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(Color.White.copy(alpha = if (state.canRedo) 0.92f else 0.55f))
                                        .border(0.75.dp, Color(0xFFC2C6CC), RoundedCornerShape(3.dp))
                                        .clickable(enabled = state.canRedo) { vm.redo() },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Redo,
                                        contentDescription = "Redo",
                                        modifier = Modifier.size(12.dp),
                                        tint = if (state.canRedo) Color(0xFF4C5560) else Color(0xFFB5BCC4)
                                    )
                                }
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .clickable { vm.openDialog(ActiveDialog.HelpAbout) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Help,
                                        contentDescription = "Toolbar Help",
                                        modifier = Modifier.size(14.dp),
                                        tint = Color(0xFF9B9FA6)
                                    )
                                }
                                ClassicPreferencesGearMenuButton(
                                    popupId = "toolbar_prefs_gear",
                                    state = state,
                                    vm = vm,
                                    buttonSize = 18.dp,
                                    iconSize = 14.dp
                                )
                            }
                        }
                    }
                }

            val toolAnchorXDp = with(density) { toolbarAnchorXPx.toDp() }
            ClassicAdaptiveDropdown(
                popupId = "classic_toolbar_group",
                expanded = isGroupMenuOpen,
                onDismissRequest = { isGroupMenuOpen = false },
                anchorLeftInRootPx = toolbarAnchorRootXPx,
                anchorBottomInRootPx = toolbarBottomInRootPx,
                mobileOffset = DpOffset(x = toolAnchorXDp, y = 0.dp),
                desktopWidth = 228.dp
            ) {
                val group = displayedGroup
                val groupTools = toolsInGroup(group)
                if (inWorkstation) {
                    // Authentic GeoGebra Classic 5 compact desktop tool palette dropdown
                    groupTools.forEachIndexed { idx, tool ->
                        val selected = state.activeTool == tool && state.activeCustomMacroId == null
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (selected) Color(0xFF90CAF9).copy(alpha = 0.55f) else Color.Transparent)
                                .clickable {
                                    isGroupMenuOpen = false
                                    vm.selectTool(tool)
                                }
                                .padding(horizontal = 7.dp, vertical = 4.dp)
                                .testTag("tool_${tool.name.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(Color.White)
                                    .border(
                                        width = if (selected) 1.dp else 0.6.dp,
                                        color = if (selected) ClassicActiveBorder else Color(0xFFD6DCE4),
                                        shape = RoundedCornerShape(3.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                ClassicToolIcon(tool = tool, size = 22.dp)
                            }
                            Spacer(Modifier.width(9.dp))
                            Text(
                                text = tool.label,
                                fontFamily = InterFontFamily,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = ClassicTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (hasToolbarDividerAfter(tool) && idx < groupTools.lastIndex) {
                            HorizontalDivider(
                                color = Color(0xFFDCDFE5),
                                thickness = 0.75.dp,
                                modifier = Modifier.padding(vertical = 2.dp)
                            )
                        }
                    }
                } else {
                    Text(
                        text = group.title,
                        style = MaterialTheme.typography.labelSmall,
                        color = ClassicActiveBorder,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                    HorizontalDivider()
                    groupTools.forEachIndexed { idx, tool ->
                        val selected = state.activeTool == tool && state.activeCustomMacroId == null
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(
                                        tool.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (selected) ClassicActiveBorder else ClassicTextPrimary
                                    )
                                    Text(
                                        tool.helpText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ClassicTextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            },
                            leadingIcon = { ClassicToolIcon(tool = tool, size = 24.dp) },
                            modifier = Modifier
                                .background(if (selected) ClassicActiveFill else Color.Transparent)
                                .testTag("tool_${tool.name.lowercase()}"),
                            onClick = {
                                isGroupMenuOpen = false
                                vm.selectTool(tool)
                            }
                        )
                        if (hasToolbarDividerAfter(tool) && idx < groupTools.lastIndex) {
                            HorizontalDivider(color = Color(0xFFE0E3E8), thickness = 0.75.dp)
                        }
                    }
                }
            }

            ClassicAdaptiveDropdown(
                popupId = "classic_toolbar_custom",
                expanded = expandedCustomMenu,
                onDismissRequest = { expandedCustomMenu = false },
                anchorLeftInRootPx = toolbarAnchorRootXPx,
                anchorBottomInRootPx = toolbarBottomInRootPx,
                mobileOffset = DpOffset(x = toolAnchorXDp, y = 0.dp),
                desktopWidth = 210.dp
            ) {
                state.customMacros.forEach { macro ->
                    if (inWorkstation) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    expandedCustomMenu = false
                                    vm.selectCustomMacro(macro.id)
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Extension, contentDescription = null, modifier = Modifier.size(15.dp), tint = ClassicActiveBorder)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "${macro.name} (${macro.commandName})",
                                fontFamily = InterFontFamily,
                                fontSize = 12.sp,
                                color = ClassicTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        DropdownMenuItem(
                            text = { Text("${macro.name} (${macro.commandName})") },
                            onClick = { expandedCustomMenu = false; vm.selectCustomMacro(macro.id) }
                        )
                    }
                }
            }
        }

            // Narrow portrait fallback: Classic 5 Tool Help / Status Strip underneath toolbar
            if (showTooltips && !showInlineHelp) {
                val activeLabel = "$activeToolTitle: $activeToolSubtext"
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFFEDF1F5))
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AnimatedContent(
                        targetState = activeLabel,
                        transitionSpec = {
                            (fadeIn(tween(140)) + slideInVertically(tween(140)) { it / 4 }) togetherWith
                                (fadeOut(tween(100)) + slideOutVertically(tween(100)) { -it / 4 })
                        },
                        label = "status_strip_text",
                        modifier = Modifier.weight(1f)
                    ) { labelText ->
                        Text(
                            text = labelText,
                            style = MaterialTheme.typography.bodySmall,
                            color = ClassicTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/**
 * Authentic GeoGebra Classic 5 Preferences Gear Popup Button:
 * Opens the exact 6-item Classic 5 popup: Objects, Graphics, Layout, Defaults, Algebra, Advanced.
 */
@Composable
fun ClassicPreferencesGearMenuButton(
    popupId: String,
    state: GeoGebraUiState,
    vm: GeoGebraViewModel,
    buttonSize: Dp = 24.dp,
    iconSize: Dp = 15.dp,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    var anchorLeftPx by remember { mutableFloatStateOf(0f) }
    var anchorBottomPx by remember { mutableFloatStateOf(0f) }
    val hasObjects = state.objects.isNotEmpty()

    Box(
        modifier = modifier
            .onGloballyPositioned { coords ->
                val b = coords.boundsInRoot()
                anchorLeftPx = b.left
                anchorBottomPx = b.bottom
            }
    ) {
        Box(
            modifier = Modifier
                .size(buttonSize)
                .clip(RoundedCornerShape(3.dp))
                .background(if (expanded) Color(0xFFDCDCDC) else Color.Transparent)
                .clickable { expanded = !expanded },
            contentAlignment = Alignment.Center
        ) {
            ClassicGearIcon(size = iconSize, tint = if (expanded) Color(0xFF5A5A5A) else Color(0xFF8C8C8C))
        }

        ClassicAdaptiveDropdown(
            popupId = popupId,
            expanded = expanded,
            onDismissRequest = { expanded = false },
            anchorLeftInRootPx = anchorLeftPx,
            anchorBottomInRootPx = anchorBottomPx,
            desktopWidth = 176.dp,
            minWidth = 166.dp,
            maxWidth = 196.dp
        ) {
            ClassicPrefsPopupRow(
                label = "Objects",
                enabled = hasObjects,
                icon = null,
                onClick = {
                    expanded = false
                    vm.openPreferencesDialog(0)
                }
            )
            ClassicPrefsPopupRow(
                label = "Graphics",
                enabled = true,
                icon = { ClassicPrefsGraphicsIcon(size = 17.dp) },
                onClick = {
                    expanded = false
                    vm.openPreferencesDialog(1)
                }
            )
            ClassicPrefsPopupRow(
                label = "Layout",
                enabled = true,
                icon = { ClassicPrefsLayoutIcon(size = 17.dp) },
                onClick = {
                    expanded = false
                    vm.openPreferencesDialog(3)
                }
            )
            ClassicPrefsPopupRow(
                label = "Defaults",
                enabled = true,
                icon = { ClassicPrefsDefaultsIcon(size = 17.dp) },
                onClick = {
                    expanded = false
                    vm.openPreferencesDialog(2)
                }
            )
            ClassicPrefsPopupRow(
                label = "Algebra",
                enabled = true,
                icon = { ClassicPrefsAlgebraIcon(size = 17.dp) },
                onClick = {
                    expanded = false
                    vm.updatePreferences { p ->
                        p.copy(layout = p.layout.copy(showAlgebraView = true))
                    }
                    vm.openAlgebraViewContextMenu()
                }
            )
            ClassicPrefsPopupRow(
                label = "Advanced",
                enabled = true,
                icon = { ClassicPrefsAdvancedIcon(size = 17.dp) },
                onClick = {
                    expanded = false
                    vm.openPreferencesDialog(4)
                }
            )
        }
    }
}

@Composable
private fun ClassicPrefsPopupRow(
    label: String,
    enabled: Boolean,
    icon: (@Composable () -> Unit)?,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val pressed by interactionSource.collectIsPressedAsState()
    val highlighted = enabled && (hovered || pressed)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (highlighted) Color(0xFF0A78F0) else Color.Transparent)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.width(22.dp),
            contentAlignment = Alignment.Center
        ) {
            if (icon != null) icon()
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            fontFamily = InterFontFamily,
            fontSize = 13.sp,
            color = when {
                !enabled -> Color(0xFF9E9E9E)
                highlighted -> Color.White
                else -> Color(0xFF1A1A1A)
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Authentic GeoGebra Classic 5 Graphics Style Bar:
 * Left icons: [Axes][Grid] [Home Standard View] [Magnet Point Capturing ▾]
 * Contextual object icons (when selected): [Color/Opacity ▾] [Point/Line Style ▾] [AA Label ▾] [Lock]
 * Right icons: [Marquee Select] [Preferences Gear Popup ⚙]
 */
@Composable
fun ClassicStyleBar(
    state: GeoGebraUiState,
    vm: GeoGebraViewModel,
    modifier: Modifier = Modifier
) {
    val selectedObjects = state.objects.filter { it.id in state.selectedObjectIds }
    val selectedObj = if (selectedObjects.size == 1) selectedObjects.first() else null
    val isBatchSelection = selectedObjects.size > 1
    var showCaptureMenu by remember { mutableStateOf(false) }
    var showColorMenu by remember { mutableStateOf(false) }
    var showStyleMenu by remember { mutableStateOf(false) }
    var showLabelMenu by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color(0xFFF3F3F3), Color(0xFFE7E7E7))))
            .border(width = 0.75.dp, color = Color(0xFFBEBEBE))
            .padding(horizontal = 6.dp, vertical = 3.dp)
            .testTag("classic_style_bar"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 1. Joined Axes & Grid toggle buttons (exact Classic 5 bevelled pair)
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(2.dp))
                    .border(0.75.dp, Color(0xFFAEAEAE), RoundedCornerShape(2.dp)),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val axesOn = state.preferences.graphics.showAxes
                val gridOn = state.preferences.graphics.grid.showGrid
                Box(
                    modifier = Modifier
                        .size(width = 28.dp, height = 24.dp)
                        .background(
                            if (axesOn) {
                                Brush.verticalGradient(listOf(Color(0xFFD9D9D9), Color(0xFFE8E8E8)))
                            } else {
                                Brush.verticalGradient(listOf(Color(0xFFFCFCFC), Color(0xFFECECEC)))
                            }
                        )
                        .clickable {
                            vm.updatePreferences { it.copy(graphics = it.graphics.copy(showAxes = !it.graphics.showAxes)) }
                        }
                        .testTag("stylebar_axes"),
                    contentAlignment = Alignment.Center
                ) {
                    ClassicAxesIcon(
                        size = 17.dp,
                        tint = if (axesOn) Color(0xFF3E3E3E) else Color(0xFF9A9A9A)
                    )
                }
                Box(
                    modifier = Modifier
                        .width(0.75.dp)
                        .height(24.dp)
                        .background(Color(0xFFAEAEAE))
                )
                Box(
                    modifier = Modifier
                        .size(width = 28.dp, height = 24.dp)
                        .background(
                            if (gridOn) {
                                Brush.verticalGradient(listOf(Color(0xFFD9D9D9), Color(0xFFE8E8E8)))
                            } else {
                                Brush.verticalGradient(listOf(Color(0xFFFCFCFC), Color(0xFFECECEC)))
                            }
                        )
                        .clickable {
                            vm.updatePreferences {
                                it.copy(graphics = it.graphics.copy(grid = it.graphics.grid.copy(showGrid = !it.graphics.grid.showGrid)))
                            }
                        }
                        .testTag("stylebar_grid"),
                    contentAlignment = Alignment.Center
                ) {
                    ClassicGridIcon(
                        size = 17.dp,
                        tint = if (gridOn) Color(0xFF4E4E4E) else Color(0xFFA6A6A6)
                    )
                }
            }

            // 2. Standard View (Home) icon button
            Box(
                modifier = Modifier
                    .size(width = 26.dp, height = 24.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .clickable { vm.resetStandardView() }
                    .testTag("stylebar_home"),
                contentAlignment = Alignment.Center
            ) {
                ClassicHomeViewIcon(size = 17.dp, tint = Color(0xFF7D7D7D))
            }

            // 3. Point Capturing (Magnet C: ▾) bevelled dropdown button
            var captureLeftPx by remember { mutableFloatStateOf(0f) }
            var captureBottomPx by remember { mutableFloatStateOf(0f) }
            Box(
                modifier = Modifier.onGloballyPositioned { coords ->
                    val b = coords.boundsInRoot()
                    captureLeftPx = b.left
                    captureBottomPx = b.bottom
                }
            ) {
                StyleBarDropdownButton(
                    active = showCaptureMenu,
                    onClick = { showCaptureMenu = !showCaptureMenu },
                    modifier = Modifier.testTag("stylebar_magnet")
                ) {
                    ClassicMagnetIcon(
                        size = 16.dp,
                        tint = if (state.preferences.graphics.pointCapturing != PointCapturingMode.OFF) {
                            Color(0xFF6B6B6B)
                        } else {
                            Color(0xFFA8A8A8)
                        }
                    )
                }
                ClassicAdaptiveDropdown(
                    popupId = "stylebar_capture",
                    expanded = showCaptureMenu,
                    onDismissRequest = { showCaptureMenu = false },
                    anchorLeftInRootPx = captureLeftPx,
                    anchorBottomInRootPx = captureBottomPx,
                    desktopWidth = 168.dp
                ) {
                    PointCapturingMode.entries.forEach { m ->
                        ClassicCheckMenuEntry(m.label, state.preferences.graphics.pointCapturing == m) {
                            showCaptureMenu = false
                            vm.updatePreferences { it.copy(graphics = it.graphics.copy(pointCapturing = m)) }
                        }
                    }
                }
            }

            // 4. Contextual Object Styling Icons (when 1 or more objects are selected)
            if (isBatchSelection) {
                Box(modifier = Modifier.padding(horizontal = 2.dp).width(1.dp).height(18.dp).background(Color(0xFFC5C5C5)))

                var batchColorLeftPx by remember { mutableFloatStateOf(0f) }
                var batchColorBottomPx by remember { mutableFloatStateOf(0f) }
                Box(
                    modifier = Modifier.onGloballyPositioned { coords ->
                        val b = coords.boundsInRoot()
                        batchColorLeftPx = b.left
                        batchColorBottomPx = b.bottom
                    }
                ) {
                    StyleBarDropdownButton(
                        active = showColorMenu,
                        onClick = { showColorMenu = !showColorMenu }
                    ) {
                        Box(
                            modifier = Modifier
                                .size(13.dp)
                                .background(selectedObjects.first().resolvedColorArgb.toComposeColor())
                                .border(0.75.dp, Color(0xFF555555))
                        )
                    }
                    ClassicAdaptiveDropdown(
                        popupId = "stylebar_batch_color",
                        expanded = showColorMenu,
                        onDismissRequest = { showColorMenu = false },
                        anchorLeftInRootPx = batchColorLeftPx,
                        anchorBottomInRootPx = batchColorBottomPx,
                        desktopWidth = 224.dp
                    ) {
                        StyleBarColorGrid(
                            selectedArgb = selectedObjects.first().resolvedColorArgb,
                            onPick = { argb ->
                                showColorMenu = false
                                vm.batchUpdateSelectedColor(argb)
                            }
                        )
                    }
                }

                StyleBarIconToggle(
                    active = false,
                    onClick = vm::batchToggleSelectedLabels,
                    contentDescription = "Toggle Labels"
                ) {
                    ClassicLabelAAIcon(size = 15.dp)
                }
                StyleBarIconToggle(
                    active = false,
                    onClick = vm::batchToggleSelectedVisibility,
                    contentDescription = "Toggle Visibility"
                ) {
                    ClassicShowObjectIcon(size = 15.dp)
                }
                StyleBarIconToggle(
                    active = false,
                    onClick = vm::deleteSelectedObjectsCascade,
                    contentDescription = "Delete Selected"
                ) {
                    ClassicDeleteEraserIcon(size = 15.dp)
                }
                Text(
                    text = "${selectedObjects.size}",
                    fontFamily = InterFontFamily,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = ClassicTextSecondary,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
            } else if (selectedObj != null) {
                Box(modifier = Modifier.padding(horizontal = 2.dp).width(1.dp).height(18.dp).background(Color(0xFFC5C5C5)))

                // Color + Opacity dropdown
                var singleColorLeftPx by remember { mutableFloatStateOf(0f) }
                var singleColorBottomPx by remember { mutableFloatStateOf(0f) }
                Box(
                    modifier = Modifier.onGloballyPositioned { coords ->
                        val b = coords.boundsInRoot()
                        singleColorLeftPx = b.left
                        singleColorBottomPx = b.bottom
                    }
                ) {
                    StyleBarDropdownButton(
                        active = showColorMenu,
                        onClick = { showColorMenu = !showColorMenu },
                        modifier = Modifier.testTag("stylebar_color")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(13.dp)
                                .background(selectedObj.resolvedColorArgb.toComposeColor())
                                .border(0.75.dp, Color(0xFF4D4D4D))
                        )
                    }
                    ClassicAdaptiveDropdown(
                        popupId = "stylebar_obj_color",
                        expanded = showColorMenu,
                        onDismissRequest = { showColorMenu = false },
                        anchorLeftInRootPx = singleColorLeftPx,
                        anchorBottomInRootPx = singleColorBottomPx,
                        desktopWidth = 228.dp
                    ) {
                        StyleBarColorGrid(
                            selectedArgb = selectedObj.resolvedColorArgb,
                            onPick = { argb ->
                                vm.updateObject(selectedObj.copy(style = selectedObj.style.copy(colorArgb = argb)))
                            }
                        )
                        if (selectedObj.type in setOf(GeoType.POLYGON, GeoType.CIRCLE, GeoType.CONIC, GeoType.SECTOR, GeoType.ANGLE, GeoType.INEQUALITY, GeoType.INTEGRAL)) {
                            HorizontalDivider(color = Color(0xFFE0E0E0), modifier = Modifier.padding(vertical = 3.dp))
                            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)) {
                                Text(
                                    text = "Opacity: ${(selectedObj.style.fillOpacity * 100).roundToInt()}%",
                                    fontFamily = InterFontFamily,
                                    fontSize = 11.sp,
                                    color = ClassicTextPrimary
                                )
                                Slider(
                                    value = selectedObj.style.fillOpacity,
                                    onValueChange = { op ->
                                        vm.updateObject(selectedObj.copy(style = selectedObj.style.copy(fillOpacity = op)))
                                    },
                                    valueRange = 0f..1f,
                                    modifier = Modifier.height(26.dp)
                                )
                            }
                        }
                    }
                }

                // Point Style / Line Style dropdown
                var styleLeftPx by remember { mutableFloatStateOf(0f) }
                var styleBottomPx by remember { mutableFloatStateOf(0f) }
                Box(
                    modifier = Modifier.onGloballyPositioned { coords ->
                        val b = coords.boundsInRoot()
                        styleLeftPx = b.left
                        styleBottomPx = b.bottom
                    }
                ) {
                    StyleBarDropdownButton(
                        active = showStyleMenu,
                        onClick = { showStyleMenu = !showStyleMenu },
                        modifier = Modifier.testTag("stylebar_geom_style")
                    ) {
                        if (selectedObj.type == GeoType.POINT) {
                            ClassicPointStyleIcon(
                                pointStyle = selectedObj.style.pointStyle,
                                color = selectedObj.resolvedColorArgb.toComposeColor(),
                                size = 15.dp
                            )
                        } else {
                            ClassicLineStyleIcon(
                                lineStyle = selectedObj.style.lineStyle,
                                thickness = selectedObj.style.lineThickness,
                                size = 16.dp
                            )
                        }
                    }
                    ClassicAdaptiveDropdown(
                        popupId = "stylebar_obj_geom_style",
                        expanded = showStyleMenu,
                        onDismissRequest = { showStyleMenu = false },
                        anchorLeftInRootPx = styleLeftPx,
                        anchorBottomInRootPx = styleBottomPx,
                        desktopWidth = 216.dp
                    ) {
                        if (selectedObj.type == GeoType.POINT) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                PointStyle.entries.forEach { ps ->
                                    val sel = selectedObj.style.pointStyle == ps
                                    Box(
                                        modifier = Modifier
                                            .size(25.dp)
                                            .clip(RoundedCornerShape(3.dp))
                                            .background(if (sel) ClassicActiveFill else Color.White)
                                            .border(0.75.dp, if (sel) ClassicActiveBorder else Color(0xFFC4C4C4), RoundedCornerShape(3.dp))
                                            .clickable {
                                                vm.updateObject(selectedObj.copy(style = selectedObj.style.copy(pointStyle = ps)))
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        ClassicPointStyleIcon(
                                            pointStyle = ps,
                                            color = selectedObj.resolvedColorArgb.toComposeColor(),
                                            size = 15.dp
                                        )
                                    }
                                }
                            }
                            HorizontalDivider(color = Color(0xFFE0E0E0))
                            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)) {
                                Text(
                                    text = "Point Size: ${selectedObj.style.pointSize}",
                                    fontFamily = InterFontFamily,
                                    fontSize = 11.sp,
                                    color = ClassicTextPrimary
                                )
                                Slider(
                                    value = selectedObj.style.pointSize.toFloat(),
                                    onValueChange = { sz ->
                                        vm.updateObject(selectedObj.copy(style = selectedObj.style.copy(pointSize = sz.roundToInt().coerceIn(1, 9))))
                                    },
                                    valueRange = 1f..9f,
                                    steps = 7,
                                    modifier = Modifier.height(26.dp)
                                )
                            }
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                LineStyle.entries.forEach { ls ->
                                    val sel = selectedObj.style.lineStyle == ls
                                    Box(
                                        modifier = Modifier
                                            .size(width = 36.dp, height = 24.dp)
                                            .clip(RoundedCornerShape(3.dp))
                                            .background(if (sel) ClassicActiveFill else Color.White)
                                            .border(0.75.dp, if (sel) ClassicActiveBorder else Color(0xFFC4C4C4), RoundedCornerShape(3.dp))
                                            .clickable {
                                                vm.updateObject(selectedObj.copy(style = selectedObj.style.copy(lineStyle = ls)))
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        ClassicLineStyleIcon(lineStyle = ls, thickness = 3, size = 24.dp)
                                    }
                                }
                            }
                            HorizontalDivider(color = Color(0xFFE0E0E0))
                            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)) {
                                Text(
                                    text = "Line Thickness: ${selectedObj.style.lineThickness}",
                                    fontFamily = InterFontFamily,
                                    fontSize = 11.sp,
                                    color = ClassicTextPrimary
                                )
                                Slider(
                                    value = selectedObj.style.lineThickness.toFloat(),
                                    onValueChange = { th ->
                                        vm.updateObject(selectedObj.copy(style = selectedObj.style.copy(lineThickness = th.roundToInt().coerceIn(1, 13))))
                                    },
                                    valueRange = 1f..13f,
                                    steps = 11,
                                    modifier = Modifier.height(26.dp)
                                )
                            }
                        }
                    }
                }

                // Label Mode (`AA ▾`) dropdown
                var labelLeftPx by remember { mutableFloatStateOf(0f) }
                var labelBottomPx by remember { mutableFloatStateOf(0f) }
                Box(
                    modifier = Modifier.onGloballyPositioned { coords ->
                        val b = coords.boundsInRoot()
                        labelLeftPx = b.left
                        labelBottomPx = b.bottom
                    }
                ) {
                    StyleBarDropdownButton(
                        active = showLabelMenu || selectedObj.style.showLabel,
                        onClick = { showLabelMenu = !showLabelMenu },
                        modifier = Modifier.testTag("stylebar_label")
                    ) {
                        ClassicLabelAAIcon(size = 15.dp)
                    }
                    ClassicAdaptiveDropdown(
                        popupId = "stylebar_obj_label",
                        expanded = showLabelMenu,
                        onDismissRequest = { showLabelMenu = false },
                        anchorLeftInRootPx = labelLeftPx,
                        anchorBottomInRootPx = labelBottomPx,
                        desktopWidth = 166.dp
                    ) {
                        ClassicCheckMenuEntry("Hidden", !selectedObj.style.showLabel) {
                            showLabelMenu = false
                            vm.updateObject(selectedObj.copy(style = selectedObj.style.copy(showLabel = false)))
                        }
                        LabelMode.entries.forEach { lm ->
                            ClassicCheckMenuEntry(lm.label, selectedObj.style.showLabel && selectedObj.style.labelMode == lm) {
                                showLabelMenu = false
                                vm.updateObject(selectedObj.copy(style = selectedObj.style.copy(showLabel = true, labelMode = lm)))
                            }
                        }
                    }
                }

                // Fix Object Lock toggle
                StyleBarIconToggle(
                    active = selectedObj.style.fixed,
                    onClick = { vm.toggleObjectFixed(selectedObj.id) },
                    contentDescription = if (selectedObj.style.fixed) "Unfix Object" else "Fix Object"
                ) {
                    Icon(
                        imageVector = if (selectedObj.style.fixed) Icons.Default.Lock else Icons.Default.LockOpen,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = if (selectedObj.style.fixed) Color(0xFF333333) else Color(0xFF7D7D7D)
                    )
                }
            }
        }

        // Right-side Style Bar Icons: Marquee Select toggle + Classic 5 Preferences Gear Popup
        Row(
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StyleBarIconToggle(
                active = state.marqueeMode,
                onClick = vm::toggleMarqueeMode,
                contentDescription = "Selection Box"
            ) {
                Icon(
                    imageVector = Icons.Default.SelectAll,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = if (state.marqueeMode) ClassicActiveBorder else Color(0xFF757575)
                )
            }
            ClassicPreferencesGearMenuButton(
                popupId = "stylebar_prefs_gear",
                state = state,
                vm = vm,
                buttonSize = 24.dp,
                iconSize = 15.dp,
                modifier = Modifier.testTag("stylebar_settings_gear")
            )
        }
    }
}

@Composable
private fun StyleBarDropdownButton(
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconContent: @Composable () -> Unit
) {
    Row(
        modifier = modifier
            .height(24.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(
                if (active) {
                    Brush.verticalGradient(listOf(Color(0xFFDDDDDD), Color(0xFFEBEBEB)))
                } else {
                    Brush.verticalGradient(listOf(Color(0xFFFCFCFC), Color(0xFFECECEC)))
                }
            )
            .border(0.75.dp, Color(0xFFAEAEAE), RoundedCornerShape(2.dp))
            .clickable(onClick = onClick)
            .padding(start = 5.dp, end = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        iconContent()
        ClassicDisclosureTriangle(expanded = true, size = 8.dp, tint = Color(0xFF6B6B6B))
    }
}

@Composable
private fun StyleBarIconToggle(
    active: Boolean,
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .size(width = 25.dp, height = 24.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(
                if (active) {
                    Brush.verticalGradient(listOf(Color(0xFFD9D9D9), Color(0xFFEAEAEA)))
                } else {
                    Brush.verticalGradient(listOf(Color(0xFFFCFCFC), Color(0xFFECECEC)))
                }
            )
            .border(0.75.dp, if (active) Color(0xFF8E8E8E) else Color(0xFFB5B5B5), RoundedCornerShape(2.dp))
            .clickable(onClick = onClick, onClickLabel = contentDescription),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
private fun StyleBarColorGrid(
    selectedArgb: Long,
    onPick: (Long) -> Unit
) {
    val classicSwatches = remember {
        listOf(
            0xFF000000L, 0xFF444444L, 0xFF888888L, 0xFF1565C0L, 0xFF0000CCL, 0xFF6A1B9AL, 0xFF006400L, 0xFF993300L,
            0xFFD32F2FL, 0xFFE65100L, 0xFFB8860BL, 0xFF2E7D32L, 0xFF00838FL, 0xFF3949ABL, 0xFFAD1457L, 0xFFFFFFFFL
        )
    }
    Column(
        modifier = Modifier.padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        classicSwatches.chunked(8).forEach { rowColors ->
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                rowColors.forEach { argb ->
                    val isSel = (argb and 0xFFFFFFL) == (selectedArgb and 0xFFFFFFL)
                    Box(
                        modifier = Modifier
                            .size(21.dp)
                            .background(argb.toComposeColor())
                            .border(
                                width = if (isSel) 2.dp else 0.75.dp,
                                color = if (isSel) Color(0xFF0A78F0) else Color(0xFF707070)
                            )
                            .clickable { onPick(argb) }
                    )
                }
            }
        }
    }
}

