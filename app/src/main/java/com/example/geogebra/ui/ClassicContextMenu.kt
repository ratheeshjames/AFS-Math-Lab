package com.example.geogebra.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.geogebra.model.*
import com.example.geogebra.ui.icons.*
import com.example.geogebra.ui.keyboard.LocalWorkstationModeActive
import com.example.geogebra.viewmodel.ActiveDialog
import com.example.geogebra.viewmodel.ContextMenuState
import com.example.geogebra.viewmodel.GeoGebraUiState
import com.example.geogebra.viewmodel.GeoGebraViewModel
import com.example.ui.theme.*

private val ClassicMenuBlueHighlight = Color(0xFF0A78F0)
private val ClassicMenuDividerColor = Color(0xFFD8D8D8)

/**
 * Authentic GeoGebra Classic 5 Context Menu triggered via Right-Click or Long-Press
 * on Canvas Objects, Empty Graphics View, and Algebra View.
 */
@Composable
fun ClassicContextMenuHost(
    state: GeoGebraUiState,
    vm: GeoGebraViewModel
) {
    val menu = state.contextMenu
    if (menu is ContextMenuState.None) return
    val inWorkstation = LocalWorkstationModeActive.current

    val menuCard: @Composable () -> Unit = {
        Surface(
            modifier = Modifier
                .widthIn(min = 216.dp, max = 258.dp)
                .heightIn(max = 520.dp)
                .border(1.dp, Color(0xFFB5B5B5), RoundedCornerShape(3.dp))
                .testTag("classic_context_menu"),
            shape = RoundedCornerShape(3.dp),
            color = Color.White,
            shadowElevation = 9.dp
        ) {
            when (menu) {
                is ContextMenuState.ObjectMenu -> {
                    val obj = state.objects.find { it.id == menu.objectId }
                    if (obj == null) {
                        LaunchedEffect(Unit) { vm.dismissContextMenu() }
                    } else {
                        ObjectContextMenuContent(
                            obj = obj,
                            candidateObjects = menu.candidateIds.mapNotNull { cid -> state.objects.find { it.id == cid } },
                            state = state,
                            vm = vm
                        )
                    }
                }
                is ContextMenuState.GraphicsMenu -> {
                    GraphicsContextMenuContent(
                        menu = menu,
                        state = state,
                        vm = vm
                    )
                }
                is ContextMenuState.AlgebraViewMenu -> {
                    AlgebraViewContextMenuContent(
                        state = state,
                        vm = vm
                    )
                }
                ContextMenuState.None -> {}
            }
        }
    }

    if (inWorkstation) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = vm::dismissContextMenu
                ),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
            ) {
                menuCard()
            }
        }
    } else {
        Dialog(
            onDismissRequest = vm::dismissContextMenu,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            menuCard()
        }
    }
}

@Composable
private fun ObjectContextMenuContent(
    obj: GeoObject,
    candidateObjects: List<GeoObject>,
    state: GeoGebraUiState,
    vm: GeoGebraViewModel
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 5.dp)
    ) {
        // 1. Exact Classic 5 Bold Object Title (e.g. "Point B", "Conic c", "Triangle t1")
        Text(
            text = "${obj.classicContextTitle()} ${obj.name}",
            fontFamily = InterFontFamily,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF111111),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 42.dp, end = 12.dp, top = 3.dp, bottom = 4.dp)
                .testTag("context_menu_title")
        )

        // Overlapping object switcher when multiple objects sit directly under the click
        if (candidateObjects.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFFF4F5F7))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                candidateObjects.forEach { cand ->
                    val active = cand.id == obj.id
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(3.dp))
                            .background(if (active) ClassicMenuBlueHighlight else Color.White)
                            .border(0.75.dp, if (active) ClassicMenuBlueHighlight else Color(0xFFC4C4C4), RoundedCornerShape(3.dp))
                            .clickable { vm.switchContextMenuObject(cand.id) }
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (active) Color.White else cand.resolvedColorArgb.toComposeColor())
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "${cand.classicContextTitle()} ${cand.name}",
                            fontFamily = InterFontFamily,
                            fontSize = 11.sp,
                            color = if (active) Color.White else Color(0xFF222222),
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // 2. Authentic Classic 5 Type-Specific Quick Display Toggles (e.g. "Polar Coordinates")
        when (obj.type) {
            GeoType.POINT -> {
                if (obj.style.coordFormat != CoordFormat.POLAR) {
                    ClassicContextTextOnlyRow("Polar Coordinates") {
                        vm.setObjectCoordFormat(obj.id, CoordFormat.POLAR)
                        vm.dismissContextMenu()
                    }
                } else {
                    ClassicContextTextOnlyRow("Cartesian Coordinates") {
                        vm.setObjectCoordFormat(obj.id, CoordFormat.CARTESIAN)
                        vm.dismissContextMenu()
                    }
                }
            }

            GeoType.LINE, GeoType.SEGMENT, GeoType.RAY -> {
                if (obj.style.equationFormat != EquationFormat.SLOPE_INTERCEPT) {
                    ClassicContextTextOnlyRow("Equation y = mx + b") {
                        vm.setObjectEquationFormat(obj.id, EquationFormat.SLOPE_INTERCEPT)
                        vm.dismissContextMenu()
                    }
                }
                if (obj.style.equationFormat != EquationFormat.STANDARD) {
                    ClassicContextTextOnlyRow("Equation ax + by = c") {
                        vm.setObjectEquationFormat(obj.id, EquationFormat.STANDARD)
                        vm.dismissContextMenu()
                    }
                }
                if (obj.style.equationFormat != EquationFormat.PARAMETRIC) {
                    ClassicContextTextOnlyRow("Parametric Form") {
                        vm.setObjectEquationFormat(obj.id, EquationFormat.PARAMETRIC)
                        vm.dismissContextMenu()
                    }
                }
            }

            GeoType.FUNCTION -> {
                ClassicContextTextOnlyRow("Function Inspector...") {
                    vm.dismissContextMenu()
                    vm.openDialog(ActiveDialog.FunctionInspector(obj.id))
                }
                ClassicContextTextOnlyRow("Derivative (${obj.name}')") {
                    vm.dismissContextMenu()
                    vm.submitInputBarCommand("Derivative(${obj.name})")
                }
                ClassicContextTextOnlyRow("Roots") {
                    vm.dismissContextMenu()
                    vm.submitInputBarCommand("Roots(${obj.name})")
                }
                ClassicContextTextOnlyRow("Extremum") {
                    vm.dismissContextMenu()
                    vm.submitInputBarCommand("Extremum(${obj.name})")
                }
            }

            GeoType.ANGLE -> {
                ClassicContextRow(
                    label = "Emphasize Right Angle",
                    checked = obj.style.emphasizeRightAngle,
                    icon = null
                ) {
                    vm.updateObject(obj.copy(style = obj.style.copy(emphasizeRightAngle = !obj.style.emphasizeRightAngle)))
                    vm.dismissContextMenu()
                }
            }

            else -> {}
        }

        // 3. Core Toggle Group: Show Object, Show Label, Trace On (+ Animation On when applicable)
        ClassicContextRow(
            label = "Show Object",
            checked = obj.style.showObject,
            icon = { ClassicShowObjectIcon(size = 16.dp) },
            testTagName = "context_show_object"
        ) {
            vm.toggleObjectVisibility(obj.id)
            vm.dismissContextMenu()
        }

        ClassicContextRow(
            label = "Show Label",
            checked = obj.style.showLabel,
            icon = { ClassicLabelAAIcon(size = 16.dp) },
            testTagName = "context_show_label"
        ) {
            vm.toggleObjectLabel(obj.id)
            vm.dismissContextMenu()
        }

        if (obj.type !in setOf(GeoType.SLIDER, GeoType.BUTTON, GeoType.BOOLEAN, GeoType.INPUT_BOX, GeoType.NUMBER)) {
            ClassicContextRow(
                label = "Trace On",
                checked = obj.style.showTrace,
                icon = { ClassicTraceOnIcon(size = 16.dp) },
                testTagName = "context_trace_on"
            ) {
                vm.toggleObjectTrace(obj.id)
                vm.dismissContextMenu()
            }
            if (obj.tracePoints.isNotEmpty()) {
                ClassicContextTextOnlyRow("Clear Trace") {
                    vm.clearObjectTrace(obj.id)
                    vm.dismissContextMenu()
                }
            }
        }

        val po = obj.definition as? GeoDefinition.PointOnObject
        val sd = obj.definition as? GeoDefinition.SliderDef
        if (po != null) {
            ClassicContextRow(
                label = "Animation On",
                checked = po.animating,
                icon = { highlighted ->
                    Icon(
                        imageVector = if (po.animating) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                        tint = if (highlighted) Color.White else Color(0xFF444444)
                    )
                }
            ) {
                vm.togglePointAnimation(obj.id)
                vm.dismissContextMenu()
            }
        } else if (sd != null) {
            ClassicContextRow(
                label = "Animation On",
                checked = sd.animating,
                icon = { highlighted ->
                    Icon(
                        imageVector = if (sd.animating) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                        tint = if (highlighted) Color.White else Color(0xFF444444)
                    )
                }
            ) {
                vm.toggleSliderAnimation(obj.id)
                vm.dismissContextMenu()
            }
        }

        if (obj.style.labelOffsetX != 0f || obj.style.labelOffsetY != 0f) {
            ClassicContextTextOnlyRow("Reset Label Position") {
                vm.resetObjectLabelOffset(obj.id)
                vm.dismissContextMenu()
            }
        }

        HorizontalDivider(
            color = ClassicMenuDividerColor,
            thickness = 0.75.dp,
            modifier = Modifier.padding(vertical = 4.dp)
        )

        // 4. Edit Group: Rename, (Edit Text for text objects), Delete
        ClassicContextRow(
            label = "Rename",
            checked = false,
            icon = { ClassicRenameIcon(size = 16.dp) },
            testTagName = "context_rename"
        ) {
            vm.dismissContextMenu()
            vm.openDialog(ActiveDialog.RenameObject(obj.id))
        }

        if (obj.type == GeoType.TEXT) {
            ClassicContextRow(
                label = "Edit",
                checked = false,
                icon = { highlighted ->
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                        tint = if (highlighted) Color.White else Color(0xFF555555)
                    )
                }
            ) {
                vm.dismissContextMenu()
                vm.openDialog(ActiveDialog.RedefineObject(obj.id))
            }
        }

        ClassicContextRow(
            label = "Delete",
            checked = false,
            icon = { ClassicDeleteEraserIcon(size = 16.dp) },
            testTagName = "context_delete"
        ) {
            vm.deleteObjectCascade(obj.id)
            vm.dismissContextMenu()
        }

        HorizontalDivider(
            color = ClassicMenuDividerColor,
            thickness = 0.75.dp,
            modifier = Modifier.padding(vertical = 4.dp)
        )

        // 5. Object Properties ...
        ClassicContextRow(
            label = "Object Properties ...",
            checked = false,
            icon = { ClassicGearIcon(size = 16.dp) },
            testTagName = "context_object_properties"
        ) {
            vm.dismissContextMenu()
            vm.openPreferencesDialog(0, obj.id)
        }
    }
}

@Composable
private fun GraphicsContextMenuContent(
    menu: ContextMenuState.GraphicsMenu,
    state: GeoGebraUiState,
    vm: GeoGebraViewModel
) {
    val gx = state.preferences.graphics
    var expandedSection by remember { mutableStateOf<String?>(null) }
    val hasAnyTraces = remember(state.objects) { state.objects.any { it.tracePoints.isNotEmpty() } }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 5.dp)
    ) {
        Text(
            text = "Graphics",
            fontFamily = InterFontFamily,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF111111),
            modifier = Modifier.padding(start = 42.dp, end = 12.dp, top = 3.dp, bottom = 4.dp)
        )

        ClassicContextRow(
            label = "Axes",
            checked = gx.showAxes,
            icon = { ClassicAxesIcon(size = 16.dp) }
        ) {
            vm.updatePreferences { p -> p.copy(graphics = p.graphics.copy(showAxes = !p.graphics.showAxes)) }
            vm.dismissContextMenu()
        }

        ClassicContextRow(
            label = "Grid",
            checked = gx.grid.showGrid,
            icon = { ClassicGridIcon(size = 16.dp) }
        ) {
            vm.updatePreferences { p -> p.copy(graphics = p.graphics.copy(grid = p.graphics.grid.copy(showGrid = !p.graphics.grid.showGrid))) }
            vm.dismissContextMenu()
        }

        ClassicContextSubmenuHeader(
            label = "Grid Type",
            expanded = expandedSection == "grid_type",
            icon = { ClassicGridIcon(size = 15.dp) }
        ) { expandedSection = if (expandedSection == "grid_type") null else "grid_type" }
        AnimatedVisibility(visible = expandedSection == "grid_type") {
            Column(modifier = Modifier.background(Color(0xFFF5F6F8))) {
                GridType.entries.forEach { gt ->
                    ClassicContextSubItem(
                        label = gt.label,
                        selected = gx.grid.showGrid && gx.grid.gridType == gt
                    ) {
                        vm.updatePreferences { p ->
                            p.copy(graphics = p.graphics.copy(grid = p.graphics.grid.copy(showGrid = true, gridType = gt)))
                        }
                        vm.dismissContextMenu()
                    }
                }
            }
        }

        HorizontalDivider(color = ClassicMenuDividerColor, thickness = 0.75.dp, modifier = Modifier.padding(vertical = 4.dp))

        ClassicContextRow(
            label = "Show All Objects",
            checked = false,
            icon = { highlighted ->
                Icon(Icons.Default.FitScreen, contentDescription = null, modifier = Modifier.size(15.dp), tint = if (highlighted) Color.White else Color(0xFF5A5A5A))
            }
        ) {
            vm.showAllObjects()
            vm.dismissContextMenu()
        }

        ClassicContextRow(
            label = "Standard View",
            checked = false,
            icon = { ClassicHomeViewIcon(size = 16.dp) }
        ) {
            vm.resetStandardView()
            vm.dismissContextMenu()
        }

        ClassicContextSubmenuHeader(
            label = "Zoom",
            expanded = expandedSection == "zoom",
            icon = { highlighted ->
                Icon(Icons.Default.ZoomIn, contentDescription = null, modifier = Modifier.size(15.dp), tint = if (highlighted) Color.White else Color(0xFF5A5A5A))
            }
        ) { expandedSection = if (expandedSection == "zoom") null else "zoom" }
        AnimatedVisibility(visible = expandedSection == "zoom") {
            Column(modifier = Modifier.background(Color(0xFFF5F6F8))) {
                ClassicContextSubItem("Zoom In (125%)", selected = false) {
                    vm.zoomAt(menu.anchorScreenX, menu.anchorScreenY, 1.25)
                    vm.dismissContextMenu()
                }
                ClassicContextSubItem("Zoom Out (80%)", selected = false) {
                    vm.zoomAt(menu.anchorScreenX, menu.anchorScreenY, 0.8)
                    vm.dismissContextMenu()
                }
                listOf(25, 50, 100, 150, 200, 400).forEach { pct ->
                    ClassicContextSubItem("$pct%", selected = false) {
                        vm.setZoomPercent(pct, menu.anchorScreenX, menu.anchorScreenY)
                        vm.dismissContextMenu()
                    }
                }
            }
        }

        ClassicContextSubmenuHeader(
            label = "xAxis : yAxis",
            expanded = expandedSection == "ratio",
            icon = { highlighted ->
                Icon(Icons.Default.AspectRatio, contentDescription = null, modifier = Modifier.size(15.dp), tint = if (highlighted) Color.White else Color(0xFF5A5A5A))
            }
        ) { expandedSection = if (expandedSection == "ratio") null else "ratio" }
        AnimatedVisibility(visible = expandedSection == "ratio") {
            Column(modifier = Modifier.background(Color(0xFFF5F6F8))) {
                val ratios = listOf(1.0 to 1.0, 1.0 to 2.0, 1.0 to 5.0, 1.0 to 10.0, 2.0 to 1.0, 5.0 to 1.0, 10.0 to 1.0)
                ratios.forEach { (xr, yr) ->
                    val isMatch = kotlin.math.abs((state.scaleY / state.scaleX.coerceAtLeast(1.0)) - (xr / yr)) < 0.03
                    ClassicContextSubItem("${xr.toInt()} : ${yr.toInt()}", selected = isMatch) {
                        vm.setAxisRatio(xr, yr)
                        vm.dismissContextMenu()
                    }
                }
            }
        }

        ClassicContextSubmenuHeader(
            label = "Point Capturing",
            expanded = expandedSection == "capture",
            icon = { ClassicMagnetIcon(size = 15.dp) }
        ) { expandedSection = if (expandedSection == "capture") null else "capture" }
        AnimatedVisibility(visible = expandedSection == "capture") {
            Column(modifier = Modifier.background(Color(0xFFF5F6F8))) {
                PointCapturingMode.entries.forEach { mode ->
                    ClassicContextSubItem(mode.label, selected = gx.pointCapturing == mode) {
                        vm.updatePreferences { p -> p.copy(graphics = p.graphics.copy(pointCapturing = mode)) }
                        vm.dismissContextMenu()
                    }
                }
            }
        }

        if (hasAnyTraces) {
            HorizontalDivider(color = ClassicMenuDividerColor, thickness = 0.75.dp, modifier = Modifier.padding(vertical = 4.dp))
            ClassicContextTextOnlyRow("Clear All Traces") {
                vm.clearAllTraces()
                vm.dismissContextMenu()
            }
        }

        HorizontalDivider(color = ClassicMenuDividerColor, thickness = 0.75.dp, modifier = Modifier.padding(vertical = 4.dp))

        ClassicContextRow(
            label = "Graphics...",
            checked = false,
            icon = { ClassicGearIcon(size = 16.dp) }
        ) {
            vm.dismissContextMenu()
            vm.openPreferencesDialog(1)
        }
    }
}

@Composable
private fun AlgebraViewContextMenuContent(
    state: GeoGebraUiState,
    vm: GeoGebraViewModel
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp)
    ) {
        Text(
            text = "Algebra",
            fontFamily = InterFontFamily,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF111111),
            modifier = Modifier.padding(start = 42.dp, end = 12.dp, top = 3.dp, bottom = 4.dp)
        )

        ClassicContextRow(
            label = "Sort By: Object Type",
            checked = state.algebraGroupByType,
            icon = { ClassicSortByIcon(size = 15.dp) }
        ) {
            vm.setAlgebraGroupByType(true)
            vm.dismissContextMenu()
        }

        ClassicContextRow(
            label = "Sort By: Dependency",
            checked = !state.algebraGroupByType,
            icon = { ClassicSortByIcon(size = 15.dp) }
        ) {
            vm.setAlgebraGroupByType(false)
            vm.dismissContextMenu()
        }

        HorizontalDivider(color = ClassicMenuDividerColor, thickness = 0.75.dp, modifier = Modifier.padding(vertical = 4.dp))

        ClassicContextRow(
            label = "Auxiliary Objects",
            checked = state.algebraShowAuxiliary,
            icon = { ClassicShowObjectIcon(size = 15.dp) }
        ) {
            vm.toggleAlgebraShowAuxiliary()
            vm.dismissContextMenu()
        }

        HorizontalDivider(color = ClassicMenuDividerColor, thickness = 0.75.dp, modifier = Modifier.padding(vertical = 4.dp))

        ClassicContextRow(
            label = "Object Properties ...",
            checked = false,
            icon = { ClassicGearIcon(size = 16.dp) }
        ) {
            vm.dismissContextMenu()
            vm.openPreferencesDialog(0)
        }
    }
}

/**
 * Exact GeoGebra Classic 5 3-column menu row:
 * [Checkmark col 18dp] [Classic 5 Vector Icon col 22dp] [Crisp Label]
 * With vivid royal-blue (#0A78F0) hover/press highlight matching Classic 5 desktop.
 */
@Composable
private fun ClassicContextRow(
    label: String,
    checked: Boolean,
    icon: (@Composable (highlighted: Boolean) -> Unit)?,
    testTagName: String? = null,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val pressed by interactionSource.collectIsPressedAsState()
    val highlighted = hovered || pressed

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (highlighted) ClassicMenuBlueHighlight else Color.Transparent)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(start = 6.dp, end = 12.dp, top = 4.5.dp, bottom = 4.5.dp)
            .let { if (testTagName != null) it.testTag(testTagName) else it },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.width(16.dp),
            contentAlignment = Alignment.Center
        ) {
            if (checked) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = "Checked",
                    modifier = Modifier.size(13.dp),
                    tint = if (highlighted) Color.White else Color(0xFF222222)
                )
            }
        }
        Spacer(Modifier.width(2.dp))
        Box(
            modifier = Modifier.width(20.dp),
            contentAlignment = Alignment.Center
        ) {
            if (icon != null) icon(highlighted)
        }
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            fontFamily = InterFontFamily,
            fontSize = 13.sp,
            fontWeight = FontWeight.Normal,
            color = if (highlighted) Color.White else Color(0xFF141414),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

/** Exact Classic 5 text-only option row (e.g., "Polar Coordinates") aligned with the menu text column. */
@Composable
private fun ClassicContextTextOnlyRow(
    label: String,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val pressed by interactionSource.collectIsPressedAsState()
    val highlighted = hovered || pressed

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (highlighted) ClassicMenuBlueHighlight else Color.Transparent)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(start = 24.dp, end = 12.dp, top = 4.5.dp, bottom = 4.5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontFamily = InterFontFamily,
            fontSize = 13.sp,
            fontWeight = FontWeight.Normal,
            color = if (highlighted) Color.White else Color(0xFF141414),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun ClassicContextSubmenuHeader(
    label: String,
    expanded: Boolean,
    icon: (@Composable (highlighted: Boolean) -> Unit)?,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val pressed by interactionSource.collectIsPressedAsState()
    val highlighted = hovered || pressed

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                when {
                    highlighted -> ClassicMenuBlueHighlight
                    expanded -> Color(0xFFEDF3FA)
                    else -> Color.Transparent
                }
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(start = 24.dp, end = 10.dp, top = 4.5.dp, bottom = 4.5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.width(20.dp), contentAlignment = Alignment.Center) {
            if (icon != null) icon(highlighted)
        }
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            fontFamily = InterFontFamily,
            fontSize = 13.sp,
            color = if (highlighted) Color.White else Color(0xFF141414),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Icon(
            imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ChevronRight,
            contentDescription = null,
            modifier = Modifier.size(15.dp),
            tint = if (highlighted) Color.White else Color(0xFF666666)
        )
    }
}

@Composable
private fun ClassicContextSubItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val pressed by interactionSource.collectIsPressedAsState()
    val highlighted = hovered || pressed

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (highlighted) ClassicMenuBlueHighlight else Color.Transparent)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(start = 34.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.width(15.dp), contentAlignment = Alignment.Center) {
            if (selected) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    modifier = Modifier.size(12.dp),
                    tint = if (highlighted) Color.White else Color(0xFF222222)
                )
            }
        }
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            fontFamily = InterFontFamily,
            fontSize = 12.5.sp,
            color = if (highlighted) Color.White else Color(0xFF1E1E1E),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

/** Authentic GeoGebra Classic 5 singular type name used in Context Menu headers & Algebra Object Type groups. */
internal fun GeoObject.classicContextTitle(): String = when (type) {
    GeoType.POLYGON -> {
        val verts = (evaluated as? EvaluatedValue.PolygonVal)?.vertices?.size
            ?: (definition as? GeoDefinition.PolygonDef)?.vertexIds?.size
            ?: (definition as? GeoDefinition.VectorPolygonDef)?.vertexIds?.size
            ?: 0
        when (verts) {
            3 -> "Triangle"
            4 -> "Quadrilateral"
            5 -> "Pentagon"
            6 -> "Hexagon"
            else -> "Polygon"
        }
    }
    GeoType.CIRCLE -> "Conic"
    GeoType.POINT -> "Point"
    GeoType.LINE -> "Line"
    GeoType.SEGMENT -> "Segment"
    GeoType.RAY -> "Ray"
    GeoType.POLYLINE -> "Polyline"
    GeoType.VECTOR -> "Vector"
    GeoType.ARC -> "Arc"
    GeoType.SECTOR -> "Sector"
    GeoType.CONIC -> "Conic"
    GeoType.FUNCTION -> "Function"
    GeoType.ANGLE -> "Angle"
    GeoType.SLIDER -> "Number"
    GeoType.NUMBER -> "Number"
    GeoType.BOOLEAN -> "Check Box"
    GeoType.TEXT -> "Text"
    GeoType.IMAGE -> "Image"
    GeoType.BUTTON -> "Button"
    GeoType.INPUT_BOX -> "Input Box"
    GeoType.LIST -> "List"
    GeoType.LOCUS -> "Locus"
    GeoType.PEN_STROKE -> "Pen Stroke"
    GeoType.SLOPE -> "Number"
    GeoType.PARAMETRIC_CURVE -> "Curve"
    GeoType.INEQUALITY -> "Inequality"
    GeoType.INTEGRAL -> "Number"
}
