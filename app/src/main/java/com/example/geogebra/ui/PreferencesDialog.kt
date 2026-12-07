package com.example.geogebra.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.geogebra.engine.GeometryMath
import com.example.geogebra.model.*
import com.example.geogebra.ui.canvas.InlineLatexMath
import com.example.geogebra.ui.canvas.LatexPreviewBox
import com.example.geogebra.ui.canvas.MathLatexFormatter
import com.example.geogebra.ui.keyboard.ComputerKeyboardDialogWindow
import com.example.geogebra.viewmodel.GeoGebraUiState
import com.example.geogebra.viewmodel.GeoGebraViewModel
import com.example.ui.theme.*
import kotlin.math.roundToInt

/**
 * Authentic GeoGebra Classic 5 Multi-Section Preferences & Object Properties Dialog:
 * Tab 0: Object Properties (Classic 5 split dialog: Left collapsible Objects tree + Right segmented inspector + Delete / Apply Defaults / Close footer)
 * Tab 1: Graphics (Basic, xAxis, yAxis, Grid)
 * Tab 2: Defaults (All 14 Object Categories)
 * Tab 3: Layout (Input Bar, Toolbar, Style Bar, Sidebar)
 * Tab 4: Advanced (Angle Unit, Right Angle Style, Coordinates, Continuity, Path Params, Checkbox Size, Inverse Trig, Ignore Doc Layout)
 */
@Composable
fun ClassicPreferencesDialog(
    state: GeoGebraUiState,
    vm: GeoGebraViewModel,
    initialTab: Int = 0,
    initialObjectId: String? = null,
    onDismiss: () -> Unit
) {
    var mainTab by remember(initialTab) { mutableStateOf(initialTab.coerceIn(0, 4)) }
    val tabLabels = listOf("Object Properties", "Graphics", "Defaults", "Layout", "Advanced")

    // Hoisted selected object ID so the Classic 5 bottom footer (Delete / Apply Defaults) stays synced
    var selectedObjectId by remember(initialObjectId) {
        mutableStateOf(initialObjectId ?: state.objects.firstOrNull()?.id)
    }
    val selectedObj = remember(state.objects, selectedObjectId) {
        state.objects.find { it.id == selectedObjectId } ?: state.objects.firstOrNull()
    }
    LaunchedEffect(selectedObj?.id) {
        if (selectedObj != null && selectedObj.id != selectedObjectId) {
            selectedObjectId = selectedObj.id
        }
    }

    ComputerKeyboardDialogWindow(
        hostId = "dialog_preferences",
        onDismissRequest = onDismiss
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .fillMaxHeight(0.92f)
                .border(1.dp, Color(0xFF969DA6), RoundedCornerShape(7.dp))
                .testTag("preferences_dialog"),
            shape = RoundedCornerShape(7.dp),
            color = Color(0xFFEFEFEF),
            shadowElevation = 12.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Authentic Classic 5 Brushed Silver Title Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color(0xFFF1F3F6), Color(0xFFD5D9DF))))
                        .border(0.5.dp, Color(0xFFA9B0B9))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (mainTab == 0) Icons.Default.Tune else Icons.Default.Settings,
                        contentDescription = null,
                        tint = ClassicActiveBorder,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = if (mainTab == 0) "Object Properties" else "Preferences — ${tabLabels[mainTab]}",
                        fontFamily = InterFontFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ClassicTextPrimary,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(26.dp)) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close Preferences",
                            modifier = Modifier.size(16.dp),
                            tint = ClassicTextPrimary
                        )
                    }
                }

                // Compact Classic 5 Section Strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFFE5E8EC))
                        .border(0.5.dp, Color(0xFFC2C7CE))
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    tabLabels.forEachIndexed { idx, label ->
                        val active = mainTab == idx
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(3.dp))
                                .background(
                                    if (active) {
                                        Brush.verticalGradient(listOf(Color.White, Color(0xFFEBF2FA)))
                                    } else {
                                        Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent))
                                    }
                                )
                                .border(
                                    width = if (active) 1.dp else 0.dp,
                                    color = if (active) ClassicActiveBorder else Color.Transparent,
                                    shape = RoundedCornerShape(3.dp)
                                )
                                .clickable { mainTab = idx }
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                                .testTag("prefs_tab_${label.lowercase().replace(' ', '_')}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                fontFamily = InterFontFamily,
                                fontSize = 11.5.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (active) ClassicActiveBorder else ClassicTextPrimary,
                                maxLines = 1
                            )
                        }
                    }
                }

                // Tab Body
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(if (mainTab == 0) Color(0xFFEFEFEF) else Color.White)
                ) {
                    when (mainTab) {
                        0 -> ObjectPropertiesTab(
                            state = state,
                            vm = vm,
                            selectedObj = selectedObj,
                            onSelectObject = { selectedObjectId = it }
                        )
                        1 -> GraphicsPreferencesTab(state = state, vm = vm)
                        2 -> DefaultStylesTab(state = state, vm = vm)
                        3 -> LayoutPreferencesTab(state = state, vm = vm)
                        4 -> AdvancedPreferencesTab(state = state, vm = vm)
                    }
                }

                // Classic 5 Bottom Action Bar
                HorizontalDivider(color = Color(0xFFB4BAC2), thickness = 1.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color(0xFFEDEDEF), Color(0xFFDFDFE3))))
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (mainTab == 0) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ClassicDesktopButton(
                                label = "Delete",
                                icon = Icons.Default.DeleteOutline,
                                enabled = selectedObj != null,
                                onClick = {
                                    val obj = selectedObj ?: return@ClassicDesktopButton
                                    val idx = state.objects.indexOfFirst { it.id == obj.id }
                                    val nextCandidate = state.objects.getOrNull(idx + 1)?.id
                                        ?: state.objects.getOrNull((idx - 1).coerceAtLeast(0))?.id
                                    vm.deleteObjectCascade(obj.id)
                                    selectedObjectId = if (nextCandidate == obj.id) null else nextCandidate
                                },
                                modifier = Modifier.testTag("prop_delete_button")
                            )
                            ClassicDesktopButton(
                                label = "Apply Defaults",
                                enabled = selectedObj != null,
                                onClick = {
                                    val obj = selectedObj ?: return@ClassicDesktopButton
                                    vm.applyDefaultStyleToObject(obj.id)
                                },
                                modifier = Modifier.testTag("prop_apply_defaults_button")
                            )
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ClassicDesktopButton(
                                label = "Save Settings",
                                onClick = { vm.saveSettingsPersistent() }
                            )
                            ClassicDesktopButton(
                                label = "Restore Defaults",
                                onClick = { vm.restoreDefaultSettings() }
                            )
                        }
                    }

                    ClassicDesktopButton(
                        label = "Close",
                        emphasized = true,
                        onClick = onDismiss,
                        modifier = Modifier.testTag("prop_close_button")
                    )
                }
            }
        }
    }
}

// ============================================================================
// TAB 1: AUTHENTIC GEOGEBRA CLASSIC 5 OBJECT PROPERTIES (SPLIT DIALOG)
// ============================================================================

@Composable
private fun ObjectPropertiesTab(
    state: GeoGebraUiState,
    vm: GeoGebraViewModel,
    selectedObj: GeoObject?,
    onSelectObject: (String) -> Unit
) {
    if (state.objects.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "No objects in construction yet. Construct points, lines, circles, or functions to inspect and customize their properties.",
                style = MaterialTheme.typography.bodySmall,
                color = ClassicTextSecondary
            )
        }
        return
    }

    val grouped = remember(state.objects) {
        state.objects.groupBy { it.type.groupLabel }
    }
    val collapsedGroups = remember { mutableStateMapOf<String, Boolean>() }

    val isSlider = selectedObj?.definition is GeoDefinition.SliderDef
    val isText = selectedObj?.definition is GeoDefinition.TextDef
    val isControl = selectedObj?.definition is GeoDefinition.ButtonDef ||
        selectedObj?.definition is GeoDefinition.CheckBoxDef ||
        selectedObj?.definition is GeoDefinition.InputBoxDef

    // Exact GeoGebra Classic 5 tab ordering: Basic | Color | Style | Algebra | Advanced | Scripting
    val subTabs = remember(isSlider, isText, isControl) {
        when {
            isSlider -> listOf("Basic", "Slider", "Color", "Style", "Algebra", "Advanced", "Scripting")
            isText -> listOf("Basic", "Text", "Color", "Advanced", "Scripting")
            isControl -> listOf("Basic", "Control", "Color", "Advanced", "Scripting")
            else -> listOf("Basic", "Color", "Style", "Algebra", "Advanced", "Scripting")
        }
    }
    var activeSubTabName by remember { mutableStateOf("Basic") }
    val resolvedSubTabIdx = remember(subTabs, activeSubTabName) {
        subTabs.indexOf(activeSubTabName).let { if (it >= 0) it else 0 }
    }
    val effectiveSubTab = subTabs[resolvedSubTabIdx]

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isSplitLayout = maxWidth >= 500.dp

        if (isSplitLayout) {
            val treeWidth = (maxWidth * 0.25f).coerceIn(138.dp, 198.dp)
            Row(modifier = Modifier.fillMaxSize()) {
                // Left Pane: Authentic Classic 5 Collapsible Objects Tree
                ObjectsTreeSidebar(
                    grouped = grouped,
                    selectedId = selectedObj?.id,
                    collapsedGroups = collapsedGroups,
                    onSelectObject = onSelectObject,
                    onToggleVisibility = vm::toggleObjectVisibility,
                    modifier = Modifier
                        .width(treeWidth)
                        .fillMaxHeight()
                )

                // Crisp vertical split divider
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(Color(0xFFB5BBC3))
                )

                // Right Pane: Segmented Tabs + Recessed Inspector Body
                if (selectedObj != null) {
                    ObjectPropertiesInspectorPane(
                        state = state,
                        vm = vm,
                        selectedObj = selectedObj,
                        subTabs = subTabs,
                        selectedSubTabIdx = resolvedSubTabIdx,
                        activeSubTabName = effectiveSubTab,
                        onSelectSubTab = { idx -> activeSubTabName = subTabs[idx] },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }
            }
        } else {
            // Narrow Portrait Adaptive Layout: Collapsible top Objects drawer + full-width inspector
            var objectsExpanded by remember { mutableStateOf(false) }
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.White)
                        .border(0.5.dp, Color(0xFFB8BEC6))
                        .clickable { objectsExpanded = !objectsExpanded }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Objects",
                        fontFamily = InterFontFamily,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ClassicTextSecondary
                    )
                    Spacer(Modifier.width(8.dp))
                    if (selectedObj != null) {
                        ClassicVisibilityMarble(
                            visible = selectedObj.style.showObject,
                            color = selectedObj.resolvedColorArgb.toComposeColor(),
                            onClick = { vm.toggleObjectVisibility(selectedObj.id) },
                            marbleSize = 11.dp,
                            touchSize = 20.dp
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "${selectedObj.type.groupLabel}:",
                            fontFamily = InterFontFamily,
                            fontSize = 11.5.sp,
                            color = ClassicTextSecondary
                        )
                        Spacer(Modifier.width(4.dp))
                        InlineLatexMath(
                            latex = MathLatexFormatter.formatNameLatex(selectedObj.name),
                            fontSizeSp = 12.5f,
                            color = ClassicTextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    Icon(
                        imageVector = if (objectsExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = "Toggle Objects list",
                        tint = ClassicTextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                AnimatedVisibility(
                    visible = objectsExpanded,
                    enter = fadeIn(tween(120)) + expandVertically(tween(150)),
                    exit = fadeOut(tween(100)) + shrinkVertically(tween(130))
                ) {
                    ObjectsTreeSidebar(
                        grouped = grouped,
                        selectedId = selectedObj?.id,
                        collapsedGroups = collapsedGroups,
                        onSelectObject = { id ->
                            onSelectObject(id)
                            objectsExpanded = false
                        },
                        onToggleVisibility = vm::toggleObjectVisibility,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 170.dp)
                            .border(0.5.dp, Color(0xFFB8BEC6))
                    )
                }

                if (selectedObj != null) {
                    ObjectPropertiesInspectorPane(
                        state = state,
                        vm = vm,
                        selectedObj = selectedObj,
                        subTabs = subTabs,
                        selectedSubTabIdx = resolvedSubTabIdx,
                        activeSubTabName = effectiveSubTab,
                        onSelectSubTab = { idx -> activeSubTabName = subTabs[idx] },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun ObjectsTreeSidebar(
    grouped: Map<String, List<GeoObject>>,
    selectedId: String?,
    collapsedGroups: MutableMap<String, Boolean>,
    onSelectObject: (String) -> Unit,
    onToggleVisibility: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(Color.White)
            .testTag("prop_objects_tree")
    ) {
        Text(
            text = "Objects",
            fontFamily = InterFontFamily,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color(0xFF454D57),
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFFF6F7F9))
                .padding(horizontal = 8.dp, vertical = 4.dp)
        )
        HorizontalDivider(color = Color(0xFFDADEE3), thickness = 0.75.dp)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(vertical = 3.dp)
        ) {
            grouped.forEach { (groupName, objs) ->
                val isCollapsed = collapsedGroups[groupName] == true
                item(key = "prop_grp_$groupName") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { collapsedGroups[groupName] = !isCollapsed }
                            .padding(horizontal = 6.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isCollapsed) "▶" else "▼",
                            fontSize = 9.sp,
                            color = ClassicTextSecondary,
                            modifier = Modifier.width(14.dp)
                        )
                        Text(
                            text = groupName,
                            fontFamily = InterFontFamily,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = ClassicTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (!isCollapsed) {
                    items(objs, key = { "prop_obj_${it.id}" }) { obj ->
                        val isSel = obj.id == selectedId
                        val nameLatex = remember(obj.name) { MathLatexFormatter.formatNameLatex(obj.name) }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (isSel) Color(0xFFC8DCF0) else Color.Transparent)
                                .clickable { onSelectObject(obj.id) }
                                .padding(start = 18.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ClassicVisibilityMarble(
                                visible = obj.style.showObject,
                                color = obj.resolvedColorArgb.toComposeColor(),
                                onClick = { onToggleVisibility(obj.id) },
                                marbleSize = 11.dp,
                                touchSize = 19.dp
                            )
                            Spacer(Modifier.width(4.dp))
                            InlineLatexMath(
                                latex = nameLatex,
                                fontSizeSp = 12.5f,
                                color = if (obj.style.showObject) ClassicTextPrimary else ClassicTextSecondary,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ObjectPropertiesInspectorPane(
    state: GeoGebraUiState,
    vm: GeoGebraViewModel,
    selectedObj: GeoObject,
    subTabs: List<String>,
    selectedSubTabIdx: Int,
    activeSubTabName: String,
    onSelectSubTab: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(Color(0xFFEFEFEF))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Centered Classic 5 Silver Segmented Tab Bar
        ClassicSegmentedTabBar(
            tabs = subTabs,
            selectedIndex = selectedSubTabIdx,
            onSelect = onSelectSubTab
        )

        Spacer(Modifier.height(7.dp))

        // Recessed Classic 5 Tab Body Frame
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(4.dp))
                .background(Color(0xFFF5F6F8))
                .border(1.dp, Color(0xFFC7CCD3), RoundedCornerShape(4.dp))
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            when (activeSubTabName) {
                "Basic" -> ObjectBasicSubTab(state = state, vm = vm, selectedObj = selectedObj)
                "Text" -> ObjectTextSubTab(state = state, vm = vm, selectedObj = selectedObj)
                "Control" -> ObjectControlSubTab(state = state, vm = vm, selectedObj = selectedObj)
                "Slider" -> ObjectSliderSubTab(vm = vm, selectedObj = selectedObj)
                "Color" -> ObjectColorSubTab(state = state, vm = vm, selectedObj = selectedObj)
                "Style" -> ObjectStyleSubTab(vm = vm, selectedObj = selectedObj)
                "Algebra" -> ObjectAlgebraSubTab(state = state, vm = vm, selectedObj = selectedObj)
                "Advanced" -> ObjectAdvancedSubTab(vm = vm, selectedObj = selectedObj)
                "Scripting" -> ObjectScriptingSubTab(vm = vm, selectedObj = selectedObj)
            }
        }
    }
}

@Composable
private fun ObjectBasicSubTab(
    state: GeoGebraUiState,
    vm: GeoGebraViewModel,
    selectedObj: GeoObject
) {
    var nameTxt by remember(selectedObj.id, selectedObj.name) { mutableStateOf(selectedObj.name) }
    var capTxt by remember(selectedObj.id) { mutableStateOf(selectedObj.caption) }
    val initialDefStr = remember(selectedObj.id, selectedObj.commandText, selectedObj.definition) {
        when (val d = selectedObj.definition) {
            is GeoDefinition.TextDef -> d.template
            is GeoDefinition.ButtonDef -> d.script
            is GeoDefinition.FunctionDef -> d.expression
            is GeoDefinition.FreePoint -> "(${GeometryMath.formatNumber(d.x, state.preferences)}, ${GeometryMath.formatNumber(d.y, state.preferences)})"
            is GeoDefinition.SliderDef -> "Slider(${d.min}, ${d.max}, ${d.increment})"
            else -> selectedObj.commandText.ifBlank { GeometryMath.formatValueOnly(selectedObj, state.preferences) }
        }
    }
    var defTxt by remember(selectedObj.id, initialDefStr) { mutableStateOf(initialDefStr) }

    val nameDirty = nameTxt.trim().isNotBlank() && nameTxt.trim() != selectedObj.name
    ClassicDesktopLabeledField(
        label = "Name:",
        value = nameTxt,
        onValueChange = { nameTxt = it },
        actionLabel = if (nameDirty) "Apply" else null,
        actionEnabled = nameDirty,
        onAction = { vm.renameObject(selectedObj.id, nameTxt, dismissAfter = false) },
        testTagName = "prop_name_input"
    )

    val defDirty = defTxt.trim().isNotBlank() && defTxt.trim() != initialDefStr.trim()
    ClassicDesktopLabeledField(
        label = "Definition:",
        value = defTxt,
        onValueChange = { defTxt = it },
        actionLabel = if (defDirty) "Apply" else null,
        actionEnabled = defDirty,
        onAction = { vm.redefineObject(selectedObj.id, defTxt, dismissAfter = false) },
        testTagName = "prop_definition_input"
    )

    ClassicDesktopLabeledField(
        label = "Caption:",
        value = capTxt,
        onValueChange = {
            capTxt = it
            vm.updateObject(selectedObj.copy(caption = it))
        },
        testTagName = "prop_caption_input"
    )

    Spacer(Modifier.height(2.dp))

    // Stacked Classic 5 desktop checkboxes aligned beneath the input column
    Column(
        modifier = Modifier.padding(start = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        ClassicDesktopCheckbox(
            label = "Show Object",
            checked = selectedObj.style.showObject,
            onCheckedChange = {
                vm.updateObject(selectedObj.copy(style = selectedObj.style.copy(showObject = it)))
            }
        )

        val supportsLabel = selectedObj.type !in setOf(
            GeoType.TEXT, GeoType.IMAGE, GeoType.PEN_STROKE,
            GeoType.BUTTON, GeoType.BOOLEAN, GeoType.INPUT_BOX
        )
        if (supportsLabel) {
            ClassicDesktopCheckbox(
                label = "Show Label:",
                checked = selectedObj.style.showLabel,
                onCheckedChange = {
                    vm.updateObject(selectedObj.copy(style = selectedObj.style.copy(showLabel = it)))
                },
                trailingContent = {
                    ClassicDesktopDropdown(
                        popupId = "prop_label_mode_${selectedObj.id}",
                        items = LabelMode.entries,
                        selected = selectedObj.style.labelMode,
                        labelOf = { it.label },
                        enabled = selectedObj.style.showLabel,
                        onSelect = { mode ->
                            vm.updateObject(selectedObj.copy(style = selectedObj.style.copy(labelMode = mode)))
                        }
                    )
                }
            )
        }

        val supportsTrace = selectedObj.type !in setOf(
            GeoType.SLIDER, GeoType.BUTTON, GeoType.BOOLEAN, GeoType.INPUT_BOX,
            GeoType.NUMBER, GeoType.TEXT, GeoType.LIST
        )
        if (supportsTrace) {
            ClassicDesktopCheckbox(
                label = "Show Trace",
                checked = selectedObj.style.showTrace,
                onCheckedChange = {
                    vm.updateObject(selectedObj.copy(style = selectedObj.style.copy(showTrace = it)))
                }
            )
        }

        ClassicDesktopCheckbox(
            label = "Fix Object",
            checked = selectedObj.style.fixed,
            onCheckedChange = {
                vm.updateObject(selectedObj.copy(style = selectedObj.style.copy(fixed = it)))
            }
        )

        ClassicDesktopCheckbox(
            label = "Auxiliary Object",
            checked = selectedObj.style.auxiliary,
            onCheckedChange = {
                vm.updateObject(selectedObj.copy(style = selectedObj.style.copy(auxiliary = it)))
            }
        )
    }
}

@Composable
private fun ObjectColorSubTab(
    state: GeoGebraUiState,
    vm: GeoGebraViewModel,
    selectedObj: GeoObject
) {
    ClassicSpectrumColorPicker(
        currentArgb = selectedObj.style.colorArgb,
        recentColorsArgb = state.recentColorsArgb,
        onPickColor = { argb ->
            vm.updateObject(selectedObj.copy(style = selectedObj.style.copy(colorArgb = argb)))
            vm.recordRecentColor(argb)
        }
    )

    val supportsFillOpacity = selectedObj.type in setOf(
        GeoType.POLYGON, GeoType.CIRCLE, GeoType.CONIC, GeoType.SECTOR,
        GeoType.ANGLE, GeoType.SLOPE, GeoType.INEQUALITY, GeoType.INTEGRAL, GeoType.IMAGE
    )
    if (supportsFillOpacity) {
        HorizontalDivider(color = Color(0xFFD5DAE0), thickness = 0.75.dp)
        LabeledSliderRow(
            label = "Opacity: ${(selectedObj.style.fillOpacity * 100).roundToInt()}%",
            value = selectedObj.style.fillOpacity,
            range = 0f..1f
        ) {
            vm.updateObject(selectedObj.copy(style = selectedObj.style.copy(fillOpacity = it)))
        }
    }

    HorizontalDivider(color = Color(0xFFD5DAE0), thickness = 0.75.dp)
    Text(
        text = "Dynamic Colors (0 to 1 expressions)",
        fontFamily = InterFontFamily,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.SemiBold,
        color = ClassicActiveBorder
    )
    var dr by remember(selectedObj.id) { mutableStateOf(selectedObj.style.dynamicRedExpr) }
    var dg by remember(selectedObj.id) { mutableStateOf(selectedObj.style.dynamicGreenExpr) }
    var db by remember(selectedObj.id) { mutableStateOf(selectedObj.style.dynamicBlueExpr) }
    ClassicDesktopLabeledField(
        label = "Red:",
        labelWidth = 54.dp,
        value = dr,
        placeholder = "e.g. abs(sin(a))",
        onValueChange = {
            dr = it
            vm.updateObject(selectedObj.copy(style = selectedObj.style.copy(dynamicRedExpr = it)))
        }
    )
    ClassicDesktopLabeledField(
        label = "Green:",
        labelWidth = 54.dp,
        value = dg,
        onValueChange = {
            dg = it
            vm.updateObject(selectedObj.copy(style = selectedObj.style.copy(dynamicGreenExpr = it)))
        }
    )
    ClassicDesktopLabeledField(
        label = "Blue:",
        labelWidth = 54.dp,
        value = db,
        onValueChange = {
            db = it
            vm.updateObject(selectedObj.copy(style = selectedObj.style.copy(dynamicBlueExpr = it)))
        }
    )
}

@Composable
private fun ObjectTextSubTab(
    state: GeoGebraUiState,
    vm: GeoGebraViewModel,
    selectedObj: GeoObject
) {
    val td = selectedObj.definition as? GeoDefinition.TextDef ?: return
    var tmpl by remember(selectedObj.id) { mutableStateOf(td.template) }
    val preview = remember(tmpl, state.objects) {
        val byName = state.objects.associateBy { it.name }
        Regex("\\$([A-Za-z_αβγδεθ][A-Za-z0-9_'αβγδεθ]*)\\$").replace(tmpl) { m ->
            byName[m.groupValues[1]]?.let { GeometryMath.formatValueOnly(it, state.preferences) } ?: m.value
        }
    }
    Text("Edit (use \$Name\$ for dynamic values):", fontFamily = InterFontFamily, fontSize = 11.5.sp, color = ClassicTextPrimary)
    ClassicDesktopTextField(
        value = tmpl,
        onValueChange = {
            tmpl = it
            vm.updateObject(selectedObj.copy(definition = td.copy(template = it)))
        },
        singleLine = false,
        minLines = 3,
        modifier = Modifier.fillMaxWidth()
    )
    val refObjs = remember(state.objects, selectedObj.id) {
        state.objects.filter { it.id != selectedObj.id }.take(16)
    }
    if (refObjs.isNotEmpty()) {
        Text("Insert Object:", fontFamily = InterFontFamily, fontSize = 11.sp, color = ClassicTextSecondary)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            refObjs.forEach { o ->
                ClassicDesktopButton(
                    label = o.name,
                    onClick = {
                        tmpl += "$${o.name}$"
                        vm.updateObject(selectedObj.copy(definition = td.copy(template = tmpl)))
                    }
                )
            }
        }
    }
    ClassicDesktopCheckbox("LaTeX Formula", td.isLatex) {
        vm.updateObject(selectedObj.copy(definition = td.copy(isLatex = it)))
    }
    Surface(
        color = Color.White,
        shape = RoundedCornerShape(3.dp),
        modifier = Modifier.fillMaxWidth().border(1.dp, ClassicBorder, RoundedCornerShape(3.dp))
    ) {
        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Preview", fontFamily = InterFontFamily, fontSize = 11.sp, color = ClassicTextSecondary)
            if (td.isLatex && preview.isNotBlank()) {
                LatexPreviewBox(latex = preview)
            } else {
                Text(
                    text = preview.ifBlank { "(empty)" },
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontFamily = if (td.isLatex) MathSerifFontFamily else InterFontFamily,
                        fontStyle = if (td.isLatex) FontStyle.Italic else FontStyle.Normal
                    )
                )
            }
        }
    }
}

@Composable
private fun ObjectControlSubTab(
    state: GeoGebraUiState,
    vm: GeoGebraViewModel,
    selectedObj: GeoObject
) {
    when (val cd = selectedObj.definition) {
        is GeoDefinition.ButtonDef -> {
            var cap by remember(selectedObj.id) { mutableStateOf(cd.caption) }
            var scr by remember(selectedObj.id) { mutableStateOf(cd.script) }
            ClassicDesktopLabeledField(
                label = "Caption:",
                value = cap,
                onValueChange = {
                    cap = it
                    vm.updateObject(selectedObj.copy(definition = cd.copy(caption = it), caption = it))
                }
            )
            Text("GeoGebra Script (On Click):", fontFamily = InterFontFamily, fontSize = 11.5.sp, color = ClassicTextPrimary)
            ClassicDesktopTextField(
                value = scr,
                onValueChange = {
                    scr = it
                    vm.updateObject(selectedObj.copy(definition = cd.copy(script = it)))
                },
                singleLine = false,
                minLines = 3,
                modifier = Modifier.fillMaxWidth()
            )
        }
        is GeoDefinition.CheckBoxDef -> {
            var cap by remember(selectedObj.id) { mutableStateOf(cd.caption) }
            ClassicDesktopLabeledField(
                label = "Caption:",
                value = cap,
                onValueChange = {
                    cap = it
                    vm.updateObject(selectedObj.copy(definition = cd.copy(caption = it), caption = it))
                }
            )
            ClassicDesktopCheckbox("Checked (Show Bound Objects)", cd.checked) {
                vm.updateObject(selectedObj.copy(definition = cd.copy(checked = it)))
            }
            Text("Bound Objects to Show/Hide:", fontFamily = InterFontFamily, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = ClassicActiveBorder)
            state.objects.filter { it.id != selectedObj.id }.forEach { o ->
                val bound = o.id in cd.boundObjectIds
                ClassicDesktopCheckbox("${o.name} (${o.type.groupLabel})", bound) { isChecked ->
                    val nextIds = if (isChecked) (cd.boundObjectIds + o.id).distinct() else cd.boundObjectIds - o.id
                    vm.updateObject(selectedObj.copy(definition = cd.copy(boundObjectIds = nextIds)))
                }
            }
        }
        is GeoDefinition.InputBoxDef -> {
            var cap by remember(selectedObj.id) { mutableStateOf(cd.caption) }
            ClassicDesktopLabeledField(
                label = "Caption:",
                value = cap,
                onValueChange = {
                    cap = it
                    vm.updateObject(selectedObj.copy(definition = cd.copy(caption = it), caption = it))
                }
            )
            Text("Linked Object:", fontFamily = InterFontFamily, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = ClassicActiveBorder)
            val linkable = state.objects.filter {
                it.id != selectedObj.id &&
                    it.type in setOf(GeoType.SLIDER, GeoType.NUMBER, GeoType.FUNCTION, GeoType.POINT, GeoType.BOOLEAN)
            }
            linkable.forEach { o ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            vm.updateObject(selectedObj.copy(definition = cd.copy(linkedObjectId = o.id)))
                        }
                        .padding(vertical = 2.dp)
                ) {
                    RadioButton(
                        selected = cd.linkedObjectId == o.id,
                        onClick = { vm.updateObject(selectedObj.copy(definition = cd.copy(linkedObjectId = o.id))) },
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("${o.name} (${o.type.groupLabel})", fontFamily = InterFontFamily, fontSize = 12.sp)
                }
            }
        }
        else -> {}
    }
}

@Composable
private fun ObjectSliderSubTab(
    vm: GeoGebraViewModel,
    selectedObj: GeoObject
) {
    val sd = selectedObj.definition as? GeoDefinition.SliderDef ?: return
    val factor = if (sd.isAngle) 180.0 / kotlin.math.PI else 1.0
    var minS by remember(selectedObj.id) { mutableStateOf("%.4g".format(sd.min * factor)) }
    var maxS by remember(selectedObj.id) { mutableStateOf("%.4g".format(sd.max * factor)) }
    var incS by remember(selectedObj.id) { mutableStateOf("%.4g".format(sd.increment * factor)) }
    var widthS by remember(selectedObj.id) { mutableStateOf("${sd.widthPx.roundToInt()}") }
    var speedS by remember(selectedObj.id) { mutableStateOf("${sd.speed}") }

    Text("Interval", fontFamily = InterFontFamily, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = ClassicActiveBorder)
    if (!sd.isAngle) {
        ClassicDesktopCheckbox("Integer Slider", sd.isInteger) { isInt ->
            val nextInc = if (isInt) kotlin.math.max(1.0, sd.increment.roundToInt().toDouble()) else sd.increment
            val nextVal = if (isInt) sd.value.roundToInt().toDouble().coerceIn(sd.min, sd.max) else sd.value
            incS = "%.4g".format(nextInc)
            vm.updateObject(selectedObj.copy(definition = sd.copy(isInteger = isInt, increment = nextInc, value = nextVal)))
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(if (sd.isAngle) "Min (°)" else "Min", fontSize = 10.5.sp, color = ClassicTextSecondary)
            ClassicDesktopTextField(
                value = minS,
                onValueChange = {
                    minS = it
                    it.toDoubleOrNull()?.let { v ->
                        val nv = if (sd.isAngle) Math.toRadians(v) else if (sd.isInteger) v.roundToInt().toDouble() else v
                        if (nv < sd.max) vm.updateObject(selectedObj.copy(definition = sd.copy(min = nv, value = sd.value.coerceIn(nv, sd.max))))
                    }
                }
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(if (sd.isAngle) "Max (°)" else "Max", fontSize = 10.5.sp, color = ClassicTextSecondary)
            ClassicDesktopTextField(
                value = maxS,
                onValueChange = {
                    maxS = it
                    it.toDoubleOrNull()?.let { v ->
                        val nv = if (sd.isAngle) Math.toRadians(v) else if (sd.isInteger) v.roundToInt().toDouble() else v
                        if (nv > sd.min) vm.updateObject(selectedObj.copy(definition = sd.copy(max = nv, value = sd.value.coerceIn(sd.min, nv))))
                    }
                }
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Increment", fontSize = 10.5.sp, color = ClassicTextSecondary)
            ClassicDesktopTextField(
                value = incS,
                onValueChange = {
                    incS = it
                    it.toDoubleOrNull()?.let { v ->
                        if (v > 0) {
                            val nv = if (sd.isAngle) Math.toRadians(v) else if (sd.isInteger) kotlin.math.max(1.0, v.roundToInt().toDouble()) else v
                            vm.updateObject(selectedObj.copy(definition = sd.copy(increment = nv)))
                        }
                    }
                }
            )
        }
    }

    Text("Slider Appearance", fontFamily = InterFontFamily, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = ClassicActiveBorder)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        ClassicDesktopDropdown(
            popupId = "slider_orient_${selectedObj.id}",
            items = listOf(true, false),
            selected = sd.horizontal,
            labelOf = { if (it) "Horizontal" else "Vertical" },
            onSelect = { horiz -> vm.updateObject(selectedObj.copy(definition = sd.copy(horizontal = horiz))) }
        )
        Text("Width:", fontSize = 11.5.sp, color = ClassicTextPrimary)
        ClassicDesktopTextField(
            value = widthS,
            onValueChange = {
                widthS = it
                it.toFloatOrNull()?.let { wpx ->
                    vm.updateObject(selectedObj.copy(definition = sd.copy(widthPx = wpx.coerceIn(80f, 340f))))
                }
            },
            modifier = Modifier.width(68.dp)
        )
        Text("px", fontSize = 11.sp, color = ClassicTextSecondary)
    }

    Text("Animation", fontFamily = InterFontFamily, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = ClassicActiveBorder)
    ClassicDesktopCheckbox("Animation On", sd.animating) {
        vm.updateObject(selectedObj.copy(definition = sd.copy(animating = it)))
    }
    ClassicDesktopLabeledField(
        label = "Speed:",
        labelWidth = 58.dp,
        value = speedS,
        onValueChange = {
            speedS = it
            it.toDoubleOrNull()?.let { sp ->
                vm.updateObject(selectedObj.copy(definition = sd.copy(speed = sp.coerceIn(0.05, 20.0))))
            }
        }
    )
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Repeat:", fontSize = 11.5.sp, color = ClassicTextPrimary)
        ClassicDesktopDropdown(
            popupId = "slider_repeat_${selectedObj.id}",
            items = SliderRepeatMode.entries,
            selected = sd.repeatMode,
            labelOf = { it.label },
            onSelect = { mode -> vm.updateObject(selectedObj.copy(definition = sd.copy(repeatMode = mode))) }
        )
    }
}

@Composable
private fun ObjectStyleSubTab(
    vm: GeoGebraViewModel,
    selectedObj: GeoObject
) {
    if (selectedObj.type == GeoType.POINT) {
        LabeledSliderRow("Point Size (${selectedObj.style.pointSize})", selectedObj.style.pointSize.toFloat(), 1f..9f) {
            vm.updateObject(selectedObj.copy(style = selectedObj.style.copy(pointSize = it.roundToInt())))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Point Style:", fontFamily = InterFontFamily, fontSize = 11.5.sp, color = ClassicTextPrimary)
            ClassicDesktopDropdown(
                popupId = "prop_pt_style_${selectedObj.id}",
                items = PointStyle.entries,
                selected = selectedObj.style.pointStyle,
                labelOf = { "${it.symbol} ${it.label}" },
                onSelect = { vm.updateObject(selectedObj.copy(style = selectedObj.style.copy(pointStyle = it))) }
            )
        }
    }
    if (selectedObj.type == GeoType.SLIDER) {
        LabeledSliderRow("Knob Size (${selectedObj.style.pointSize})", selectedObj.style.pointSize.toFloat(), 2f..9f) {
            vm.updateObject(selectedObj.copy(style = selectedObj.style.copy(pointSize = it.roundToInt())))
        }
    }
    val supportsStroke = selectedObj.type !in setOf(
        GeoType.POINT, GeoType.TEXT, GeoType.IMAGE,
        GeoType.BUTTON, GeoType.BOOLEAN, GeoType.INPUT_BOX,
        GeoType.NUMBER, GeoType.LIST
    )
    if (supportsStroke) {
        LabeledSliderRow("Line Thickness (${selectedObj.style.lineThickness})", selectedObj.style.lineThickness.toFloat(), 1f..13f) {
            vm.updateObject(selectedObj.copy(style = selectedObj.style.copy(lineThickness = it.roundToInt())))
        }
        LabeledSliderRow("Line Opacity (${(selectedObj.style.lineOpacity * 100).roundToInt()}%)", selectedObj.style.lineOpacity, 0.1f..1f) {
            vm.updateObject(selectedObj.copy(style = selectedObj.style.copy(lineOpacity = it)))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Line Style:", fontFamily = InterFontFamily, fontSize = 11.5.sp, color = ClassicTextPrimary)
            ClassicDesktopDropdown(
                popupId = "prop_line_style_${selectedObj.id}",
                items = LineStyle.entries,
                selected = selectedObj.style.lineStyle,
                labelOf = { it.label },
                onSelect = { vm.updateObject(selectedObj.copy(style = selectedObj.style.copy(lineStyle = it))) }
            )
        }
    }
    val supportsFill = selectedObj.type in setOf(
        GeoType.POLYGON, GeoType.CIRCLE, GeoType.CONIC, GeoType.SECTOR,
        GeoType.ANGLE, GeoType.SLOPE, GeoType.INEQUALITY, GeoType.INTEGRAL
    )
    if (supportsFill) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Filling:", fontFamily = InterFontFamily, fontSize = 11.5.sp, color = ClassicTextPrimary)
            ClassicDesktopDropdown(
                popupId = "prop_fill_style_${selectedObj.id}",
                items = FillStyle.entries,
                selected = selectedObj.style.fillStyle,
                labelOf = { it.label },
                onSelect = { vm.updateObject(selectedObj.copy(style = selectedObj.style.copy(fillStyle = it))) }
            )
        }
        if (selectedObj.style.fillStyle != FillStyle.STANDARD) {
            LabeledSliderRow("Hatch Angle (${selectedObj.style.hatchAngleDeg}°)", selectedObj.style.hatchAngleDeg.toFloat(), 0f..180f) {
                vm.updateObject(selectedObj.copy(style = selectedObj.style.copy(hatchAngleDeg = it.roundToInt())))
            }
            LabeledSliderRow("Spacing (${selectedObj.style.hatchSpacingPx}px)", selectedObj.style.hatchSpacingPx.toFloat(), 5f..30f) {
                vm.updateObject(selectedObj.copy(style = selectedObj.style.copy(hatchSpacingPx = it.roundToInt())))
            }
        }
    }
    if (selectedObj.type == GeoType.ANGLE) {
        LabeledSliderRow("Angle Size (${selectedObj.style.angleSizePx}px)", selectedObj.style.angleSizePx.toFloat(), 10f..100f) {
            vm.updateObject(selectedObj.copy(style = selectedObj.style.copy(angleSizePx = it.roundToInt())))
        }
        ClassicDesktopCheckbox("Emphasize Right Angle", selectedObj.style.emphasizeRightAngle) {
            vm.updateObject(selectedObj.copy(style = selectedObj.style.copy(emphasizeRightAngle = it)))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Angle Range:", fontFamily = InterFontFamily, fontSize = 11.5.sp, color = ClassicTextPrimary)
            ClassicDesktopDropdown(
                popupId = "prop_angle_range_${selectedObj.id}",
                items = AngleRange.entries,
                selected = selectedObj.style.angleRange,
                labelOf = { it.label },
                onSelect = { range -> vm.setObjectAngleRange(selectedObj.id, range) }
            )
        }
    }
}

@Composable
private fun ObjectAlgebraSubTab(
    state: GeoGebraUiState,
    vm: GeoGebraViewModel,
    selectedObj: GeoObject
) {
    var shownAny = false
    if (selectedObj.type in setOf(GeoType.POINT, GeoType.VECTOR)) {
        shownAny = true
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Coordinates:", fontFamily = InterFontFamily, fontSize = 11.5.sp, color = ClassicTextPrimary)
            ClassicDesktopDropdown(
                popupId = "prop_coord_fmt_${selectedObj.id}",
                items = CoordFormat.entries,
                selected = selectedObj.style.coordFormat,
                labelOf = { it.label },
                onSelect = { vm.updateObject(selectedObj.copy(style = selectedObj.style.copy(coordFormat = it))) }
            )
        }
    }
    if (selectedObj.type in setOf(GeoType.LINE, GeoType.SEGMENT, GeoType.RAY)) {
        shownAny = true
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Equation:", fontFamily = InterFontFamily, fontSize = 11.5.sp, color = ClassicTextPrimary)
            ClassicDesktopDropdown(
                popupId = "prop_eq_fmt_${selectedObj.id}",
                items = EquationFormat.entries,
                selected = selectedObj.style.equationFormat,
                labelOf = { it.label },
                onSelect = { vm.updateObject(selectedObj.copy(style = selectedObj.style.copy(equationFormat = it))) }
            )
        }
    }
    if (selectedObj.type == GeoType.ANGLE) {
        shownAny = true
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Angle Range:", fontFamily = InterFontFamily, fontSize = 11.5.sp, color = ClassicTextPrimary)
            ClassicDesktopDropdown(
                popupId = "prop_alg_angle_${selectedObj.id}",
                items = AngleRange.entries,
                selected = selectedObj.style.angleRange,
                labelOf = { it.label },
                onSelect = { range -> vm.setObjectAngleRange(selectedObj.id, range) }
            )
        }
    }
    val po = selectedObj.definition as? GeoDefinition.PointOnObject
    if (po != null) {
        shownAny = true
        HorizontalDivider(color = Color(0xFFD5DAE0), thickness = 0.75.dp)
        Text("Path Animation", fontFamily = InterFontFamily, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = ClassicActiveBorder)
        ClassicDesktopCheckbox("Animation On", po.animating) {
            vm.updateObject(selectedObj.copy(definition = po.copy(animating = it)))
        }
        var pSpeedS by remember(selectedObj.id) { mutableStateOf("${po.animSpeed}") }
        ClassicDesktopLabeledField(
            label = "Speed:",
            labelWidth = 58.dp,
            value = pSpeedS,
            onValueChange = {
                pSpeedS = it
                it.toDoubleOrNull()?.let { sp ->
                    vm.updateObject(selectedObj.copy(definition = po.copy(animSpeed = sp.coerceIn(0.05, 20.0))))
                }
            }
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Repeat:", fontFamily = InterFontFamily, fontSize = 11.5.sp, color = ClassicTextPrimary)
            ClassicDesktopDropdown(
                popupId = "prop_path_repeat_${selectedObj.id}",
                items = SliderRepeatMode.entries,
                selected = po.repeatMode,
                labelOf = { it.label },
                onSelect = { mode -> vm.updateObject(selectedObj.copy(definition = po.copy(repeatMode = mode))) }
            )
        }
    }
    if (!shownAny) {
        Text("Algebraic Representation", fontFamily = InterFontFamily, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = ClassicActiveBorder)
        InlineLatexMath(
            latex = MathLatexFormatter.formatObjectAlgebraLatex(selectedObj, state.preferences),
            fontSizeSp = 13.5f,
            color = ClassicTextPrimary
        )
        Text(
            text = "Definition: ${selectedObj.commandText.ifBlank { selectedObj.type.groupLabel }}",
            fontFamily = InterFontFamily,
            fontSize = 11.5.sp,
            color = ClassicTextSecondary
        )
    }
}

@Composable
private fun ObjectAdvancedSubTab(
    vm: GeoGebraViewModel,
    selectedObj: GeoObject
) {
    var cond by remember(selectedObj.id) { mutableStateOf(selectedObj.style.conditionToShow) }
    Text("Condition to Show Object:", fontFamily = InterFontFamily, fontSize = 11.5.sp, color = ClassicTextPrimary)
    ClassicDesktopTextField(
        value = cond,
        placeholder = "e.g. a > 0",
        onValueChange = {
            cond = it
            vm.updateObject(selectedObj.copy(style = selectedObj.style.copy(conditionToShow = it)))
        },
        modifier = Modifier.fillMaxWidth()
    )
    LabeledSliderRow("Layer (${selectedObj.style.layer})", selectedObj.style.layer.toFloat(), 0f..9f) {
        vm.updateObject(selectedObj.copy(style = selectedObj.style.copy(layer = it.roundToInt())))
    }
    ClassicDesktopCheckbox("Selection Allowed", selectedObj.style.selectionAllowed) {
        vm.updateObject(selectedObj.copy(style = selectedObj.style.copy(selectionAllowed = it)))
    }
}

@Composable
private fun ObjectScriptingSubTab(
    vm: GeoGebraViewModel,
    selectedObj: GeoObject
) {
    var onClick by remember(selectedObj.id) { mutableStateOf(selectedObj.style.onClickScript) }
    var onUpdate by remember(selectedObj.id) { mutableStateOf(selectedObj.style.onUpdateScript) }
    Text("On Click Script (e.g. SetValue(a, 1)):", fontFamily = InterFontFamily, fontSize = 11.5.sp, color = ClassicTextPrimary)
    ClassicDesktopTextField(
        value = onClick,
        onValueChange = {
            onClick = it
            vm.updateObject(selectedObj.copy(style = selectedObj.style.copy(onClickScript = it)))
        },
        singleLine = false,
        minLines = 3,
        modifier = Modifier.fillMaxWidth()
    )
    Text("On Update Script:", fontFamily = InterFontFamily, fontSize = 11.5.sp, color = ClassicTextPrimary)
    ClassicDesktopTextField(
        value = onUpdate,
        onValueChange = {
            onUpdate = it
            vm.updateObject(selectedObj.copy(style = selectedObj.style.copy(onUpdateScript = it)))
        },
        singleLine = false,
        minLines = 3,
        modifier = Modifier.fillMaxWidth()
    )
}

// ============================================================================
// TAB 2: GRAPHICS VIEW PREFERENCES
// ============================================================================

@Composable
private fun GraphicsPreferencesTab(state: GeoGebraUiState, vm: GeoGebraViewModel) {
    var subTab by remember { mutableStateOf(0) }
    val subTabs = listOf("Basic", "xAxis", "yAxis", "Grid")
    val gx = state.preferences.graphics

    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = subTab) {
            subTabs.forEachIndexed { idx, lbl ->
                Tab(selected = subTab == idx, onClick = { subTab = idx }, text = { Text(lbl, fontSize = 12.sp) })
            }
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (subTab) {
                0 -> { // Basic
                    var xMinS by remember { mutableStateOf("%.2f".format(gx.xMin)) }
                    var xMaxS by remember { mutableStateOf("%.2f".format(gx.xMax)) }
                    var yMinS by remember { mutableStateOf("%.2f".format(gx.yMin)) }
                    var yMaxS by remember { mutableStateOf("%.2f".format(gx.yMax)) }
                    Text("Dimensions", style = MaterialTheme.typography.labelMedium, color = ClassicActiveBorder)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(value = xMinS, onValueChange = { xMinS = it }, label = { Text("xMin") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = xMaxS, onValueChange = { xMaxS = it }, label = { Text("xMax") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(value = yMinS, onValueChange = { yMinS = it }, label = { Text("yMin") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = yMaxS, onValueChange = { yMaxS = it }, label = { Text("yMax") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Button(
                        onClick = {
                            val a = xMinS.toDoubleOrNull(); val b = xMaxS.toDoubleOrNull()
                            val c = yMinS.toDoubleOrNull(); val d = yMaxS.toDoubleOrNull()
                            if (a != null && b != null && c != null && d != null) vm.applyGraphicsBounds(a, b, c, d)
                        }
                    ) { Text("Apply Dimensions") }
                    PrefCheckRow("Lock xAxis : yAxis Ratio (1:1)", gx.lockAxisRatio) {
                        vm.updatePreferences { p -> p.copy(graphics = p.graphics.copy(lockAxisRatio = it)) }
                    }
                    PrefCheckRow("Show Axes", gx.showAxes) {
                        vm.updatePreferences { p -> p.copy(graphics = p.graphics.copy(showAxes = it)) }
                    }
                    PrefCheckRow("Bold Axes", gx.boldAxes) {
                        vm.updatePreferences { p -> p.copy(graphics = p.graphics.copy(boldAxes = it)) }
                    }
                    Text("Axes Line Style", style = MaterialTheme.typography.labelSmall)
                    ChipSelectorRow(LineStyle.entries, gx.axesLineStyle, { it.label }) {
                        vm.updatePreferences { p -> p.copy(graphics = p.graphics.copy(axesLineStyle = it)) }
                    }
                    Text("Axes Color", style = MaterialTheme.typography.labelSmall)
                    ColorSwatchPicker(gx.axesColorArgb) { col ->
                        vm.updatePreferences { p -> p.copy(graphics = p.graphics.copy(axesColorArgb = col)) }
                    }
                    Text("Background Color", style = MaterialTheme.typography.labelSmall)
                    ColorSwatchPicker(gx.backgroundColorArgb, listOf(0xFFFFFFFF, 0xFFF7F9FC, 0xFFFFFDE7, 0xFFE8F5E9, 0xFFE3F2FD, 0xFF1C2128)) { col ->
                        vm.updatePreferences { p -> p.copy(graphics = p.graphics.copy(backgroundColorArgb = col)) }
                    }
                    Text("Tooltips", style = MaterialTheme.typography.labelSmall)
                    ChipSelectorRow(TooltipMode.entries, gx.tooltips, { it.label }) {
                        vm.updatePreferences { p -> p.copy(graphics = p.graphics.copy(tooltips = it)) }
                    }
                    PrefCheckRow("Show Mouse/Cursor Coordinates", gx.showCursorCoordinates) {
                        vm.updatePreferences { p -> p.copy(graphics = p.graphics.copy(showCursorCoordinates = it)) }
                    }
                    Text("Point Capturing", style = MaterialTheme.typography.labelSmall)
                    ChipSelectorRow(PointCapturingMode.entries, gx.pointCapturing, { it.label }) {
                        vm.updatePreferences { p -> p.copy(graphics = p.graphics.copy(pointCapturing = it)) }
                    }
                }

                1 -> AxisSettingsEditor("xAxis", gx.xAxis) { updated ->
                    vm.updatePreferences { p -> p.copy(graphics = p.graphics.copy(xAxis = updated)) }
                }

                2 -> AxisSettingsEditor("yAxis", gx.yAxis) { updated ->
                    vm.updatePreferences { p -> p.copy(graphics = p.graphics.copy(yAxis = updated)) }
                }

                3 -> { // Grid
                    val grid = gx.grid
                    PrefCheckRow("Show Grid", grid.showGrid) {
                        vm.updatePreferences { p -> p.copy(graphics = p.graphics.copy(grid = grid.copy(showGrid = it))) }
                    }
                    Text("Grid Type", style = MaterialTheme.typography.labelSmall)
                    ChipSelectorRow(GridType.entries, grid.gridType, { it.label }) {
                        vm.updatePreferences { p -> p.copy(graphics = p.graphics.copy(grid = grid.copy(gridType = it))) }
                    }
                    PrefCheckRow("Manual Grid Distance", grid.manualDistance) {
                        vm.updatePreferences { p -> p.copy(graphics = p.graphics.copy(grid = grid.copy(manualDistance = it))) }
                    }
                    if (grid.manualDistance) {
                        var dxS by remember { mutableStateOf(grid.distanceX.toString()) }
                        var dyS by remember { mutableStateOf(grid.distanceY.toString()) }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = dxS,
                                onValueChange = { dxS = it; it.toDoubleOrNull()?.let { v -> vm.updatePreferences { p -> p.copy(graphics = p.graphics.copy(grid = grid.copy(distanceX = v))) } } },
                                label = { Text(if (grid.gridType == GridType.POLAR) "r step" else "x step") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = dyS,
                                onValueChange = { dyS = it; it.toDoubleOrNull()?.let { v -> vm.updatePreferences { p -> p.copy(graphics = p.graphics.copy(grid = grid.copy(distanceY = v))) } } },
                                label = { Text("y step") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    if (grid.gridType == GridType.POLAR) {
                        Text("Polar Angle Step (θ)", style = MaterialTheme.typography.labelSmall)
                        ChipSelectorRow(listOf(15.0, 30.0, 45.0, 60.0), grid.polarAngleStepDeg, { "${it.roundToInt()}°" }) {
                            vm.updatePreferences { p -> p.copy(graphics = p.graphics.copy(grid = grid.copy(polarAngleStepDeg = it))) }
                        }
                    }
                    Text("Grid Line Style", style = MaterialTheme.typography.labelSmall)
                    ChipSelectorRow(listOf(LineStyle.SOLID, LineStyle.SHORT_DASH, LineStyle.DOTTED), grid.lineStyle, { it.label }) {
                        vm.updatePreferences { p -> p.copy(graphics = p.graphics.copy(grid = grid.copy(lineStyle = it))) }
                    }
                    PrefCheckRow("Bold Grid", grid.boldGrid) {
                        vm.updatePreferences { p -> p.copy(graphics = p.graphics.copy(grid = grid.copy(boldGrid = it))) }
                    }
                    Text("Grid Color", style = MaterialTheme.typography.labelSmall)
                    ColorSwatchPicker(grid.gridColorArgb, listOf(0xFFCCCCCC, 0xFF9E9E9E, 0xFFB0BEC5, 0xFF90CAF9, 0xFFA5D6A7, 0xFFFFCC80)) { col ->
                        vm.updatePreferences { p -> p.copy(graphics = p.graphics.copy(grid = grid.copy(gridColorArgb = col))) }
                    }
                }
            }
        }
    }
}

@Composable
private fun AxisSettingsEditor(name: String, axis: AxisSettings, onChange: (AxisSettings) -> Unit) {
    PrefCheckRow("Show $name", axis.showAxis) { onChange(axis.copy(showAxis = it)) }
    PrefCheckRow("Show Numbers", axis.showNumbers) { onChange(axis.copy(showNumbers = it)) }
    PrefCheckRow("Positive Direction Only", axis.positiveOnly) { onChange(axis.copy(positiveOnly = it)) }
    PrefCheckRow("Stick to Edge", axis.stickToEdge) { onChange(axis.copy(stickToEdge = it)) }

    Text("Tick Distance Preset", style = MaterialTheme.typography.labelSmall)
    ChipSelectorRow(listOf("Auto", "1", "π", "π/2"), axis.distancePreset, { it }) { preset ->
        onChange(axis.copy(distancePreset = preset, manualDistance = preset == "1", distanceStep = if (preset == "1") 1.0 else axis.distanceStep))
    }

    Text("Ticks", style = MaterialTheme.typography.labelSmall)
    ChipSelectorRow(TickStyle.entries, axis.tickStyle, { it.label }) { onChange(axis.copy(tickStyle = it)) }

    var lbl by remember(axis.label) { mutableStateOf(axis.label) }
    OutlinedTextField(value = lbl, onValueChange = { lbl = it; onChange(axis.copy(label = it)) }, label = { Text("Axis Label") }, singleLine = true, modifier = Modifier.fillMaxWidth())

    Text("Unit", style = MaterialTheme.typography.labelSmall)
    ChipSelectorRow(listOf("", "°", "π", "cm", "m"), axis.unit, { it.ifBlank { "None" } }) { onChange(axis.copy(unit = it)) }

    var crossS by remember { mutableStateOf(axis.crossAt.toString()) }
    OutlinedTextField(
        value = crossS,
        onValueChange = { crossS = it; it.toDoubleOrNull()?.let { v -> onChange(axis.copy(crossAt = v)) } },
        label = { Text("Cross at") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
}

// ============================================================================
// TAB 3: DEFAULT OBJECT STYLES
// ============================================================================

@Composable
private fun DefaultStylesTab(state: GeoGebraUiState, vm: GeoGebraViewModel) {
    var selectedCat by remember { mutableStateOf(ObjectCategory.FREE_POINT) }
    val style = state.preferences.defaultStyles[selectedCat] ?: DefaultObjectStyle(0xFF000000)

    fun updateStyle(newStyle: DefaultObjectStyle) {
        vm.updatePreferences { p -> p.copy(defaultStyles = p.defaultStyles + (selectedCat to newStyle)) }
    }

    Row(modifier = Modifier.fillMaxSize()) {
        // Left Category List (all 14 categories)
        LazyColumn(
            modifier = Modifier
                .width(128.dp)
                .fillMaxHeight()
                .background(Color(0xFFF3F5F8))
                .border(0.5.dp, ClassicBorder)
        ) {
            items(ObjectCategory.entries) { cat ->
                val active = cat == selectedCat
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (active) ClassicActiveFill else Color.Transparent)
                        .clickable { selectedCat = cat }
                        .padding(horizontal = 8.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background((state.preferences.defaultStyles[cat]?.colorArgb ?: 0xFF000000).toComposeColor())
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = cat.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                        color = if (active) ClassicActiveBorder else ClassicTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                HorizontalDivider(thickness = 0.5.dp, color = Color(0xFFE0E4E8))
            }
        }

        // Right Style Editor
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Default Style: ${selectedCat.label}", style = MaterialTheme.typography.titleSmall, color = ClassicActiveBorder)
            ColorSwatchPicker(style.colorArgb) { col -> updateStyle(style.copy(colorArgb = col)) }
            LabeledSliderRow("Line Thickness (${style.lineThickness})", style.lineThickness.toFloat(), 1f..13f) {
                updateStyle(style.copy(lineThickness = it.roundToInt()))
            }
            LabeledSliderRow("Point Size (${style.pointSize})", style.pointSize.toFloat(), 1f..9f) {
                updateStyle(style.copy(pointSize = it.roundToInt()))
            }
            Text("Point Style", style = MaterialTheme.typography.labelSmall)
            ChipSelectorRow(PointStyle.entries, style.pointStyle, { "${it.symbol} ${it.label}" }) {
                updateStyle(style.copy(pointStyle = it))
            }
            LabeledSliderRow("Fill Opacity (${(style.fillOpacity * 100).roundToInt()}%)", style.fillOpacity, 0f..1f) {
                updateStyle(style.copy(fillOpacity = it))
            }
            Text("Default Label Mode", style = MaterialTheme.typography.labelSmall)
            ChipSelectorRow(LabelMode.entries, style.labelMode, { it.label }) {
                updateStyle(style.copy(labelMode = it))
            }
        }
    }
}

// ============================================================================
// TAB 4: LAYOUT
// ============================================================================

@Composable
private fun LayoutPreferencesTab(state: GeoGebraUiState, vm: GeoGebraViewModel) {
    val layout = state.preferences.layout
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Input Bar", style = MaterialTheme.typography.titleSmall, color = ClassicActiveBorder)
        PrefCheckRow("Show Input Bar", layout.showInputBar) {
            vm.updatePreferences { p -> p.copy(layout = layout.copy(showInputBar = it)) }
        }
        ChipSelectorRow(BarPosition.entries, layout.inputBarPosition, { "Input Bar: ${it.label}" }) {
            vm.updatePreferences { p -> p.copy(layout = layout.copy(inputBarPosition = it)) }
        }
        HorizontalDivider()
        Text("Toolbar & Style Bar", style = MaterialTheme.typography.titleSmall, color = ClassicActiveBorder)
        ChipSelectorRow(BarPosition.entries, layout.toolbarPosition, { "Toolbar: ${it.label}" }) {
            vm.updatePreferences { p -> p.copy(layout = layout.copy(toolbarPosition = it)) }
        }
        PrefCheckRow("Show Style Bar", layout.showStyleBar) {
            vm.updatePreferences { p -> p.copy(layout = layout.copy(showStyleBar = it)) }
        }
        HorizontalDivider()
        Text("Views & Sidebar", style = MaterialTheme.typography.titleSmall, color = ClassicActiveBorder)
        PrefCheckRow("Show Algebra Sidebar", layout.showAlgebraView) {
            vm.updatePreferences { p -> p.copy(layout = layout.copy(showAlgebraView = it)) }
        }
        PrefCheckRow("Show Graphics View", layout.showGraphicsView) {
            vm.updatePreferences { p -> p.copy(layout = layout.copy(showGraphicsView = it)) }
        }
        PrefCheckRow("Show Navigation Bar for Construction Steps", layout.showNavigationBar) {
            vm.updatePreferences { p -> p.copy(layout = p.layout.copy(showNavigationBar = it)) }
        }
        HorizontalDivider()
        Text("Workspace Mode & Landscape Layout", style = MaterialTheme.typography.titleSmall, color = ClassicActiveBorder)
        ChipSelectorRow(
            listOf(WorkspaceViewMode.COMPUTER_VIEW, WorkspaceViewMode.MOBILE_VIEW),
            if (state.workspaceViewMode == WorkspaceViewMode.COMPUTER_VIEW) WorkspaceViewMode.COMPUTER_VIEW else WorkspaceViewMode.MOBILE_VIEW,
            { if (it == WorkspaceViewMode.COMPUTER_VIEW) "Computer View (Lock Landscape)" else "Mobile View (Auto-Rotate)" }
        ) {
            vm.selectWorkspaceViewMode(it)
        }
        PrefCheckRow("Landscape Desktop Workstation Layout (16:10 + Keyboard + Trackpad)", layout.landscapeDesktopSplit) {
            vm.setLandscapeDesktopSplit(it)
        }
        Text(
            text = "In landscape, splits the screen into a 16:10 GeoGebra Classic 5 desktop window on the left with a docked PC keyboard and virtual mouse trackpad on the right.",
            style = MaterialTheme.typography.bodySmall,
            color = ClassicTextSecondary,
            modifier = Modifier.padding(start = 12.dp, bottom = 4.dp)
        )
        HorizontalDivider()
        Text("Keyboard & PC Input Mode", style = MaterialTheme.typography.titleSmall, color = ClassicActiveBorder)
        PrefCheckRow("Computer-Style Keyboard (disable Android keyboard)", layout.computerStyleKeyboard) {
            vm.setComputerStyleKeyboard(it)
        }
        Text(
            text = "Enabled by default to simulate a PC desktop keyboard with Shift, Caps Lock, Ctrl shortcuts, Fn math layer, animations, and tactile sounds. Uncheck to use the standard Android soft keyboard.",
            style = MaterialTheme.typography.bodySmall,
            color = ClassicTextSecondary,
            modifier = Modifier.padding(start = 12.dp, bottom = 4.dp)
        )
        if (layout.computerStyleKeyboard) {
            PrefCheckRow("Mechanical Keypress Sounds", layout.computerKeyboardSound) {
                vm.setComputerKeyboardSound(it)
            }
        }
    }
}

// ============================================================================
// TAB 5: ADVANCED GLOBAL SETTINGS
// ============================================================================

@Composable
private fun AdvancedPreferencesTab(state: GeoGebraUiState, vm: GeoGebraViewModel) {
    val adv = state.preferences.advanced
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Angle Unit", style = MaterialTheme.typography.labelMedium, color = ClassicActiveBorder)
        ChipSelectorRow(AngleUnit.entries, adv.angleUnit, { it.label }) {
            vm.updatePreferences { p -> p.copy(advanced = adv.copy(angleUnit = it)) }
        }

        Text("Right Angle Style", style = MaterialTheme.typography.labelMedium, color = ClassicActiveBorder)
        ChipSelectorRow(RightAngleStyle.entries, adv.rightAngleStyle, { "${it.symbol} ${it.label}" }) {
            vm.updatePreferences { p -> p.copy(advanced = adv.copy(rightAngleStyle = it)) }
        }

        Text("Coordinates Display", style = MaterialTheme.typography.labelMedium, color = ClassicActiveBorder)
        ChipSelectorRow(CoordinateDisplayStyle.entries, adv.coordinateDisplayStyle, { it.label }) {
            vm.updatePreferences { p -> p.copy(advanced = adv.copy(coordinateDisplayStyle = it)) }
        }

        HorizontalDivider()
        PrefCheckRow("Continuity (keep intersection order continuous while dragging)", adv.continuity) {
            vm.updatePreferences { p -> p.copy(advanced = adv.copy(continuity = it)) }
        }
        PrefCheckRow("Use Path and Region Parameters", adv.usePathAndRegionParameters) {
            vm.updatePreferences { p -> p.copy(advanced = adv.copy(usePathAndRegionParameters = it)) }
        }

        Text("Checkbox Size", style = MaterialTheme.typography.labelMedium, color = ClassicActiveBorder)
        ChipSelectorRow(CheckboxSize.entries, adv.checkboxSize, { it.label }) {
            vm.updatePreferences { p -> p.copy(advanced = adv.copy(checkboxSize = it)) }
        }

        HorizontalDivider()
        Text("Miscellaneous", style = MaterialTheme.typography.titleSmall, color = ClassicActiveBorder)
        Text("Return angle from inverse trigonometric functions:", style = MaterialTheme.typography.labelSmall)
        ChipSelectorRow(InverseTrigRange.entries, adv.inverseTrigRange, { it.label }) {
            vm.updatePreferences { p -> p.copy(advanced = adv.copy(inverseTrigRange = it)) }
        }
        PrefCheckRow("Ignore Document Layout", adv.ignoreDocumentLayout) {
            vm.updatePreferences { p -> p.copy(advanced = adv.copy(ignoreDocumentLayout = it)) }
        }
    }
}

// ---- Reusable Preference Building Blocks ----

@Composable
private fun PrefCheckRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun LabeledSliderRow(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = ClassicTextPrimary)
        Slider(value = value.coerceIn(range.start, range.endInclusive), onValueChange = onChange, valueRange = range, modifier = Modifier.height(28.dp))
    }
}

@Composable
private fun <T> ChipSelectorRow(
    items: List<T>,
    selected: T,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items.forEach { item ->
            FilterChip(
                selected = item == selected,
                onClick = { onSelect(item) },
                label = { Text(labelOf(item), style = MaterialTheme.typography.labelSmall) }
            )
        }
    }
}

@Composable
private fun ColorSwatchPicker(
    currentArgb: Long,
    palette: List<Long> = GgbColorSwatches.map { it.toArgbLong() },
    onPick: (Long) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        palette.forEach { argb ->
            val selected = (argb and 0xFFFFFF) == (currentArgb and 0xFFFFFF)
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(argb.toComposeColor())
                    .border(if (selected) 2.5.dp else 1.dp, if (selected) ClassicActiveBorder else Color.Gray, CircleShape)
                    .clickable { onPick(argb) }
            )
        }
    }
}
