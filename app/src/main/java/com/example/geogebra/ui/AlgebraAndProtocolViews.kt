package com.example.geogebra.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.geogebra.model.*
import com.example.geogebra.ui.canvas.InlineLatexMath
import com.example.geogebra.ui.canvas.MathLatexFormatter
import com.example.geogebra.ui.icons.ClassicDisclosureTriangle
import com.example.geogebra.ui.icons.ClassicPaneCloseIcon
import com.example.geogebra.ui.icons.ClassicShowObjectIcon
import com.example.geogebra.ui.icons.ClassicSortByIcon
import com.example.geogebra.ui.keyboard.ComputerKeyboardDialogWindow
import com.example.geogebra.ui.workstation.ClassicAdaptiveDropdown
import com.example.geogebra.viewmodel.GeoGebraUiState
import com.example.geogebra.viewmodel.GeoGebraViewModel
import com.example.ui.theme.*

private val ClassicAlgebraMarbleBlue = Color(0xFF5A62F6)

private enum class AlgebraSortMode(val label: String) {
    OBJECT_TYPE("Object Type"),
    DEPENDENCY("Dependency"),
    CONSTRUCTION_ORDER("Construction Order"),
    LAYER("Layer")
}

/**
 * Authentic GeoGebra Classic 5 Algebra View pane:
 * - Brushed silver header `[▸/▾] Algebra` with collapsible Algebra Style Bar & `[×]` close box
 * - Pure white tree with crisp `[-]` / `[+]` group boxes (`Conic`, `Point`, `Segment`, `Triangle`, ...)
 * - Signature glossy indigo-blue visibility marbles + bold object-colored formulas
 * - Tap to select, double-tap for Object Properties, right-click/long-press for Classic 5 Context Menu.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AlgebraViewPane(
    state: GeoGebraUiState,
    vm: GeoGebraViewModel,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val showAuxiliary = state.algebraShowAuxiliary
    val groupByType = state.algebraGroupByType
    var showAlgebraStyleBar by remember { mutableStateOf(false) }
    var extraSortMode by remember { mutableStateOf<AlgebraSortMode?>(null) }
    var showSortDropdown by remember { mutableStateOf(false) }

    val activeSortMode = extraSortMode ?: if (groupByType) AlgebraSortMode.OBJECT_TYPE else AlgebraSortMode.DEPENDENCY
    val list = state.visibleObjects.filter { showAuxiliary || !it.style.auxiliary }
    val layout = state.preferences.layout
    val canCloseAlgebra = layout.showGraphicsView || layout.showSpreadsheetView || layout.showProbabilityCalculator

    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(Color.White)
            .border(width = 0.75.dp, color = Color(0xFFC0C0C0))
            .combinedClickable(
                onClick = {},
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    vm.openAlgebraViewContextMenu()
                }
            )
            .testTag("algebra_view_pane")
    ) {
        // Authentic Classic 5 Pane Header: `[▸/▾] Algebra` + right `[×]`
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(27.dp)
                .background(Brush.verticalGradient(listOf(Color(0xFFF1F1F1), Color(0xFFE3E3E3))))
                .border(width = 0.75.dp, color = Color(0xFFC0C0C0))
                .combinedClickable(
                    onClick = { showAlgebraStyleBar = !showAlgebraStyleBar },
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        vm.openAlgebraViewContextMenu()
                    }
                )
                .padding(horizontal = 7.dp)
                .testTag("algebra_pane_header"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ClassicDisclosureTriangle(
                expanded = showAlgebraStyleBar,
                size = 9.dp,
                tint = Color(0xFF666666)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "Algebra",
                fontFamily = InterFontFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.Normal,
                color = Color(0xFF333333),
                modifier = Modifier.weight(1f),
                maxLines = 1
            )
            if (canCloseAlgebra) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clickable {
                            vm.updatePreferences { it.copy(layout = it.layout.copy(showAlgebraView = false)) }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    ClassicPaneCloseIcon(size = 15.dp)
                }
            }
        }

        // Collapsible Classic 5 Algebra Style Bar (Auxiliary Objects toggle + Sort By selector)
        AnimatedVisibility(
            visible = showAlgebraStyleBar,
            enter = fadeIn(tween(140)) + expandVertically(tween(160)),
            exit = fadeOut(tween(110)) + shrinkVertically(tween(140))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color(0xFFF3F3F3), Color(0xFFE7E7E7))))
                    .border(width = 0.75.dp, color = Color(0xFFBEBEBE))
                    .padding(horizontal = 6.dp, vertical = 3.dp)
                    .testTag("algebra_style_bar"),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Toggle Auxiliary Objects
                Box(
                    modifier = Modifier
                        .size(width = 26.dp, height = 24.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(
                            if (showAuxiliary) {
                                Brush.verticalGradient(listOf(Color(0xFFD9D9D9), Color(0xFFEAEAEA)))
                            } else {
                                Brush.verticalGradient(listOf(Color(0xFFFCFCFC), Color(0xFFECECEC)))
                            }
                        )
                        .border(0.75.dp, Color(0xFFAEAEAE), RoundedCornerShape(2.dp))
                        .clickable { vm.toggleAlgebraShowAuxiliary() },
                    contentAlignment = Alignment.Center
                ) {
                    ClassicShowObjectIcon(size = 15.dp)
                }

                // Sort By dropdown
                var sortLeftPx by remember { mutableFloatStateOf(0f) }
                var sortBottomPx by remember { mutableFloatStateOf(0f) }
                Box(
                    modifier = Modifier.onGloballyPositioned { coords ->
                        val b = coords.boundsInRoot()
                        sortLeftPx = b.left
                        sortBottomPx = b.bottom
                    }
                ) {
                    Row(
                        modifier = Modifier
                            .height(24.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(
                                if (showSortDropdown) {
                                    Brush.verticalGradient(listOf(Color(0xFFDDDDDD), Color(0xFFEBEBEB)))
                                } else {
                                    Brush.verticalGradient(listOf(Color(0xFFFCFCFC), Color(0xFFECECEC)))
                                }
                            )
                            .border(0.75.dp, Color(0xFFAEAEAE), RoundedCornerShape(2.dp))
                            .clickable { showSortDropdown = !showSortDropdown }
                            .padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ClassicSortByIcon(size = 14.dp)
                        ClassicDisclosureTriangle(expanded = true, size = 8.dp, tint = Color(0xFF6B6B6B))
                    }
                    ClassicAdaptiveDropdown(
                        popupId = "algebra_sort_by",
                        expanded = showSortDropdown,
                        onDismissRequest = { showSortDropdown = false },
                        anchorLeftInRootPx = sortLeftPx,
                        anchorBottomInRootPx = sortBottomPx,
                        desktopWidth = 172.dp
                    ) {
                        AlgebraSortMode.entries.forEach { mode ->
                            val selected = activeSortMode == mode
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(if (selected) Color(0xFFE7F0FA) else Color.Transparent)
                                    .clickable {
                                        showSortDropdown = false
                                        when (mode) {
                                            AlgebraSortMode.OBJECT_TYPE -> {
                                                extraSortMode = null
                                                vm.setAlgebraGroupByType(true)
                                            }
                                            AlgebraSortMode.DEPENDENCY -> {
                                                extraSortMode = null
                                                vm.setAlgebraGroupByType(false)
                                            }
                                            else -> extraSortMode = mode
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(modifier = Modifier.width(16.dp), contentAlignment = Alignment.Center) {
                                    if (selected) {
                                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(13.dp), tint = Color(0xFF222222))
                                    }
                                }
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = mode.label,
                                    fontFamily = InterFontFamily,
                                    fontSize = 12.sp,
                                    color = Color(0xFF1A1A1A),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        if (list.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.White)
                    .combinedClickable(
                        onClick = {},
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            vm.openAlgebraViewContextMenu()
                        }
                    )
                    .padding(12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Construct objects on the canvas or enter equations in the Input Bar below.",
                    fontFamily = InterFontFamily,
                    fontSize = 12.sp,
                    color = Color(0xFF8C8C8C)
                )
            }
        } else {
            val grouped: Map<String, List<GeoObject>> = remember(list, activeSortMode) {
                when (activeSortMode) {
                    AlgebraSortMode.OBJECT_TYPE -> {
                        list.groupBy { it.classicContextTitle() }
                            .toSortedMap(compareBy { it })
                    }
                    AlgebraSortMode.DEPENDENCY -> {
                        linkedMapOf(
                            "Free Objects" to list.filter { it.isFree() },
                            "Dependent Objects" to list.filter { !it.isFree() }
                        ).filterValues { it.isNotEmpty() }
                    }
                    AlgebraSortMode.CONSTRUCTION_ORDER -> {
                        linkedMapOf("Construction Order" to list.sortedBy { it.constructionStep })
                    }
                    AlgebraSortMode.LAYER -> {
                        list.groupBy { "Layer ${it.style.layer}" }
                            .toSortedMap()
                    }
                }
            }

            val collapsedSections = remember { mutableStateMapOf<String, Boolean>() }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.White),
                contentPadding = PaddingValues(top = 4.dp, bottom = 8.dp)
            ) {
                grouped.forEach { (sectionTitle, objs) ->
                    val isCollapsed = collapsedSections[sectionTitle] == true
                    val showGroupHeader = activeSortMode != AlgebraSortMode.CONSTRUCTION_ORDER
                    if (showGroupHeader) {
                        item(key = "hdr_$sectionTitle") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color.White)
                                    .clickable { collapsedSections[sectionTitle] = !isCollapsed }
                                    .padding(start = 6.dp, end = 6.dp, top = 3.dp, bottom = 2.dp)
                                    .testTag("algebra_group_${sectionTitle.lowercase().replace(' ', '_')}"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Crisp Classic 5 white square `[-]` / `[+]` tree box
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .background(Color.White, RoundedCornerShape(1.5.dp))
                                        .border(0.75.dp, Color(0xFFC8C8C8), RoundedCornerShape(1.5.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (isCollapsed) "+" else "−",
                                        fontFamily = InterFontFamily,
                                        fontSize = 9.5.sp,
                                        lineHeight = 9.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = Color(0xFF7A7A7A)
                                    )
                                }
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    text = sectionTitle,
                                    fontFamily = InterFontFamily,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Normal,
                                    color = Color(0xFF1A1A1A),
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    if (!isCollapsed || !showGroupHeader) {
                        items(objs, key = { it.id }) { obj ->
                            val selected = obj.id in state.selectedObjectIds
                            val sliderDef = obj.definition as? GeoDefinition.SliderDef
                            val pointOnObj = obj.definition as? GeoDefinition.PointOnObject
                            val objColor = obj.resolvedColorArgb.toComposeColor()
                            val rowBg by animateColorAsState(
                                targetValue = if (selected) Color(0xFFD8E9FC) else Color.White,
                                animationSpec = tween(130),
                                label = "algebra_row_bg"
                            )
                            val algebraLatex = remember(obj, state.preferences.roundingMode, state.preferences.advanced) {
                                MathLatexFormatter.formatObjectAlgebraLatex(obj, state.preferences)
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .animateItem()
                                    .background(rowBg)
                                    .combinedClickable(
                                        onClick = { vm.selectObject(obj.id) },
                                        onDoubleClick = { vm.openPreferencesDialog(0, obj.id) },
                                        onLongClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            vm.openObjectContextMenu(obj.id, fromAlgebraView = true)
                                        }
                                    )
                                    .padding(
                                        start = if (showGroupHeader) 18.dp else 8.dp,
                                        end = 6.dp,
                                        top = 2.dp,
                                        bottom = 2.dp
                                    ),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Authentic Classic 5 glossy indigo-blue visibility marble
                                ClassicVisibilityMarble(
                                    visible = obj.style.showObject,
                                    color = ClassicAlgebraMarbleBlue,
                                    onClick = { vm.toggleObjectVisibility(obj.id) },
                                    marbleSize = 11.dp,
                                    touchSize = 20.dp
                                )
                                Spacer(Modifier.width(5.dp))
                                // Authentic Classic 5 bold object-colored sans-serif equation/value
                                InlineLatexMath(
                                    latex = algebraLatex,
                                    fontSizeSp = 13.5f,
                                    color = if (obj.style.showObject) objColor else objColor.copy(alpha = 0.50f),
                                    sansSerif = true,
                                    forceBold = true,
                                    modifier = Modifier.weight(1f)
                                )
                                if (sliderDef != null) {
                                    IconButton(
                                        onClick = { vm.toggleSliderAnimation(obj.id) },
                                        modifier = Modifier.size(22.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (sliderDef.animating) Icons.Default.Pause else Icons.Default.PlayArrow,
                                            contentDescription = "Animate ${obj.name}",
                                            modifier = Modifier.size(13.dp),
                                            tint = if (sliderDef.animating) ClassicActiveBorder else Color(0xFF7A7A7A)
                                        )
                                    }
                                } else if (pointOnObj != null) {
                                    IconButton(
                                        onClick = { vm.togglePointAnimation(obj.id) },
                                        modifier = Modifier.size(22.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (pointOnObj.animating) Icons.Default.Pause else Icons.Default.PlayArrow,
                                            contentDescription = "Animate ${obj.name} on path",
                                            modifier = Modifier.size(13.dp),
                                            tint = if (pointOnObj.animating) ClassicActiveBorder else Color(0xFF7A7A7A)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Classic 5 Navigation Bar for Construction Steps (Timeline): |<  <  3 / 12  >  >|  Play
 * Includes a sleek animated timeline progress bar across the top edge.
 */
@Composable
fun ConstructionNavigationBar(
    state: GeoGebraUiState,
    vm: GeoGebraViewModel,
    modifier: Modifier = Modifier
) {
    val maxS = state.maxConstructionStep
    val cur = state.navStepVisible.coerceAtMost(maxS)
    val progress by animateFloatAsState(
        targetValue = if (maxS > 0) (cur.toFloat() / maxS.toFloat()).coerceIn(0f, 1f) else 0f,
        animationSpec = tween(220),
        label = "nav_timeline_progress"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(ClassicToolbarTop, ClassicToolbarBottom)))
            .border(width = 0.5.dp, color = ClassicBorder)
            .testTag("construction_nav_bar")
    ) {
        // Subtle animated timeline progress bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.5.dp)
                .background(Color(0xFFDDE3EC))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress)
                    .fillMaxHeight()
                    .background(ClassicActiveBorder)
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { vm.navFirst() }, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Default.SkipPrevious, contentDescription = "First step", modifier = Modifier.size(20.dp))
            }
            IconButton(onClick = { vm.navPrev() }, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Default.ChevronLeft, contentDescription = "Previous step", modifier = Modifier.size(20.dp))
            }
            Text(
                text = "$cur / $maxS",
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = ClassicTextPrimary,
                modifier = Modifier.padding(horizontal = 10.dp)
            )
            IconButton(onClick = { vm.navNext() }, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Default.ChevronRight, contentDescription = "Next step", modifier = Modifier.size(20.dp))
            }
            IconButton(onClick = { vm.navLast() }, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Default.SkipNext, contentDescription = "Last step", modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(8.dp))
            FilledTonalButton(
                onClick = { vm.navTogglePlay() },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                modifier = Modifier.height(30.dp)
            ) {
                Icon(
                    imageVector = if (state.navPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = "Play construction",
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(if (state.navPlaying) "Pause" else "Play", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

/**
 * Classic 5 Construction Protocol (Timeline View) Modal with full LaTeX-typeset
 * Name, Definition, and Value columns plus active timeline step highlighting.
 */
@Composable
fun ConstructionProtocolDialog(
    state: GeoGebraUiState,
    onJumpToStep: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val maxS = state.maxConstructionStep
    val curStep = state.navStepVisible.coerceAtMost(maxS)
    val sortedObjs = remember(state.objects) { state.objects.sortedBy { it.constructionStep } }

    ComputerKeyboardDialogWindow(
        hostId = "dialog_protocol",
        onDismissRequest = onDismiss
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.84f),
            shape = RoundedCornerShape(8.dp),
            color = Color.White,
            shadowElevation = 8.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ClassicHeaderBg)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Timeline,
                        contentDescription = null,
                        tint = ClassicActiveBorder,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Construction Protocol",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        color = ClassicActiveFill,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = "Step $curStep / $maxS",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = ClassicActiveBorder,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close Construction Protocol")
                    }
                }
                HorizontalDivider()
                // Table Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFFF3F5F8))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("No.", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, modifier = Modifier.width(38.dp))
                    Text("Name", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, modifier = Modifier.width(64.dp))
                    Text("Definition", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(6.dp))
                    Text("Value", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                }
                HorizontalDivider()
                if (sortedObjs.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No construction steps yet. Draw or enter an expression to populate the timeline.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ClassicTextSecondary
                        )
                    }
                } else {
                    LazyColumn(modifier = Modifier.weight(1f)) {
                        items(sortedObjs, key = { it.id }) { obj ->
                            val isCurrent = obj.constructionStep == curStep
                            val isFuture = obj.constructionStep > curStep
                            val rowBg by animateColorAsState(
                                targetValue = when {
                                    isCurrent -> ClassicActiveFill
                                    else -> Color.Transparent
                                },
                                animationSpec = tween(160),
                                label = "protocol_row_bg"
                            )
                            val nameLatex = remember(obj.name) {
                                MathLatexFormatter.formatNameLatex(obj.name)
                            }
                            val defLatex = remember(obj.commandText, obj.type) {
                                MathLatexFormatter.formatCommandLatex(obj.commandText, obj.type.name)
                            }
                            val valLatex = remember(obj, state.preferences.roundingMode, state.preferences.advanced) {
                                MathLatexFormatter.formatObjectValueLatex(obj, state.preferences)
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(rowBg)
                                    .alpha(if (isFuture) 0.45f else 1f)
                                    .clickable { onJumpToStep(obj.constructionStep) }
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier.width(38.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    Surface(
                                        color = if (isCurrent) ClassicActiveBorder else Color(0xFFEFF2F7),
                                        shape = RoundedCornerShape(4.dp)
                                    ) {
                                        Text(
                                            text = "${obj.constructionStep}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                            color = if (isCurrent) Color.White else ClassicTextPrimary,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                InlineLatexMath(
                                    latex = nameLatex,
                                    fontSizeSp = 13f,
                                    color = obj.resolvedColorArgb.toComposeColor(),
                                    modifier = Modifier.width(64.dp)
                                )
                                InlineLatexMath(
                                    latex = defLatex,
                                    fontSizeSp = 12.5f,
                                    color = ClassicTextPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(6.dp))
                                InlineLatexMath(
                                    latex = valLatex,
                                    fontSizeSp = 12.5f,
                                    color = ClassicTextPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            HorizontalDivider(color = Color(0xFFECEFF3), thickness = 0.5.dp)
                        }
                    }
                }
            }
        }
    }
}
