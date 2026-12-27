package com.example.geogebra.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.geogebra.engine.ExpressionParser
import com.example.geogebra.engine.GeometryMath
import com.example.geogebra.model.*
import com.example.geogebra.ui.canvas.LatexPreviewBox
import com.example.geogebra.ui.keyboard.ComputerAwareAlertDialog
import com.example.geogebra.ui.keyboard.ComputerKeyboardDialogWindow
import com.example.geogebra.viewmodel.ActiveDialog
import com.example.geogebra.viewmodel.GeoGebraUiState
import com.example.geogebra.viewmodel.GeoGebraViewModel
import com.example.ui.theme.*
import kotlin.math.*

@Composable
fun GeoGebraToolDialogsHost(
    state: GeoGebraUiState,
    vm: GeoGebraViewModel,
    onExportPng: (Int, Boolean) -> Unit,
    onExportSvg: (Boolean) -> Unit,
    onOpenExternalJson: () -> Unit
) {
    when (val dlg = state.activeDialog) {
        ActiveDialog.None -> {}

        is ActiveDialog.SegmentLength -> {
            SimpleExprDialog(
                title = "Segment with Given Length",
                label = "Length (number or variable)",
                initialValue = "3",
                onConfirm = { vm.confirmSegmentLength(dlg.startPointId, it) },
                onDismiss = vm::dismissDialog
            )
        }

        is ActiveDialog.RegularPolygon -> {
            SimpleExprDialog(
                title = "Regular Polygon",
                label = "Vertices (n ≥ 3 or slider/variable)",
                initialValue = "5",
                onConfirm = { vm.confirmRegularPolygon(dlg.p1Id, dlg.p2Id, it) },
                onDismiss = vm::dismissDialog
            )
        }

        is ActiveDialog.CircleRadius -> {
            SimpleExprDialog(
                title = "Circle: Center & Radius",
                label = "Radius (number or expression)",
                initialValue = "3",
                onConfirm = { vm.confirmCircleRadius(dlg.centerId, it) },
                onDismiss = vm::dismissDialog
            )
        }

        is ActiveDialog.AngleGivenSize -> {
            AngleDirectionDialog(
                title = "Angle with Given Size",
                initialAngle = "45°",
                onConfirm = { expr, ccw -> vm.confirmAngleGivenSize(dlg.legPointId, dlg.vertexId, expr, ccw) },
                onDismiss = vm::dismissDialog
            )
        }

        is ActiveDialog.RotateAroundPoint -> {
            AngleDirectionDialog(
                title = "Rotate around Point",
                initialAngle = "45°",
                onConfirm = { expr, ccw -> vm.confirmRotate(dlg.sourceId, dlg.centerId, expr, ccw) },
                onDismiss = vm::dismissDialog
            )
        }

        is ActiveDialog.DilateFromPoint -> {
            SimpleExprDialog(
                title = "Dilate from Point",
                label = "Factor (number or expression)",
                initialValue = "2",
                onConfirm = { vm.confirmDilate(dlg.sourceId, dlg.centerId, it) },
                onDismiss = vm::dismissDialog
            )
        }

        is ActiveDialog.CreateSlider -> {
            SliderCreationDialog(
                onConfirm = { name, minV, maxV, inc, isAngle, isInteger, horiz, width, speed, repeat ->
                    vm.confirmCreateSlider(
                        name = name,
                        minVal = minV,
                        maxVal = maxV,
                        increment = inc,
                        isAngle = isAngle,
                        isInteger = isInteger,
                        horizontal = horiz,
                        widthPx = width,
                        speed = speed,
                        repeatMode = repeat,
                        screenFracX = dlg.screenFracX,
                        screenFracY = dlg.screenFracY
                    )
                },
                onDismiss = vm::dismissDialog
            )
        }

        is ActiveDialog.CreateText -> {
            TextCreationDialog(
                objects = state.objects,
                prefs = state.preferences,
                onConfirm = { template, isLatex -> vm.confirmCreateText(template, dlg.worldPos, isLatex) },
                onDismiss = vm::dismissDialog
            )
        }

        is ActiveDialog.CreateButton -> {
            ButtonCreationDialog(
                onConfirm = { caption, script -> vm.confirmCreateButton(caption, script, dlg.screenFracX, dlg.screenFracY) },
                onDismiss = vm::dismissDialog
            )
        }

        is ActiveDialog.CreateCheckBox -> {
            CheckBoxCreationDialog(
                objects = state.objects,
                onConfirm = { caption, boundIds -> vm.confirmCreateCheckBox(caption, boundIds, dlg.screenFracX, dlg.screenFracY) },
                onDismiss = vm::dismissDialog
            )
        }

        is ActiveDialog.CreateInputBox -> {
            InputBoxCreationDialog(
                objects = state.objects,
                onConfirm = { caption, linkedId -> vm.confirmCreateInputBox(caption, linkedId, dlg.screenFracX, dlg.screenFracY) },
                onDismiss = vm::dismissDialog
            )
        }

        is ActiveDialog.RelationResult -> {
            ComputerAwareAlertDialog(
                hostId = "dialog_relation",
                onDismissRequest = vm::dismissDialog,
                title = { Text("Relation: ${dlg.title}", style = MaterialTheme.typography.titleMedium) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        dlg.findings.forEach { f ->
                            Text("• $f", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                },
                confirmButton = { TextButton(onClick = vm::dismissDialog) { Text("OK") } }
            )
        }

        is ActiveDialog.FunctionInspector -> {
            val fObj = state.objects.find { it.id == dlg.funcObjId }
            if (fObj != null) {
                FunctionInspectorDialog(funcObj = fObj, state = state, onDismiss = vm::dismissDialog)
            } else vm.dismissDialog()
        }

        ActiveDialog.CreateNewTool -> {
            CreateNewToolDialog(
                objects = state.objects,
                onConfirm = vm::confirmCreateCustomMacro,
                onDismiss = vm::dismissDialog
            )
        }

        is ActiveDialog.Preferences -> {
            ClassicPreferencesDialog(
                state = state,
                vm = vm,
                initialTab = dlg.initialTab,
                initialObjectId = dlg.selectedObjectId,
                onDismiss = vm::dismissDialog
            )
        }

        ActiveDialog.NewConfirm -> {
            ComputerAwareAlertDialog(
                hostId = "dialog_new_confirm",
                onDismissRequest = vm::dismissDialog,
                title = { Text("New Construction") },
                text = { Text("Save current construction '${state.currentFileName}' before starting a new blank window?") },
                confirmButton = {
                    TextButton(onClick = { vm.saveCurrentConstruction(); vm.clearConstruction() }) { Text("Save & New") }
                },
                dismissButton = {
                    Row {
                        TextButton(onClick = vm::clearConstruction) { Text("Don't Save") }
                        TextButton(onClick = vm::dismissDialog) { Text("Cancel") }
                    }
                }
            )
        }

        ActiveDialog.OpenFile -> {
            OpenFileDialog(
                files = state.savedFiles,
                onOpenLocal = vm::openLocalConstruction,
                onOpenExternal = { vm.dismissDialog(); onOpenExternalJson() },
                onDismiss = vm::dismissDialog
            )
        }

        ActiveDialog.SaveAs -> {
            SimpleExprDialog(
                title = "Save Construction As",
                label = "File name (.ggb.json)",
                initialValue = if (state.currentFileName == "Untitled") "construction_1" else state.currentFileName.removeSuffix(".ggb.json"),
                onConfirm = { vm.saveCurrentConstruction(it) },
                onDismiss = vm::dismissDialog
            )
        }

        is ActiveDialog.ExportGraphic -> {
            ExportGraphicDialog(
                isSvg = dlg.isSvg,
                onExport = { scale, transparent ->
                    vm.dismissDialog()
                    if (dlg.isSvg) onExportSvg(transparent) else onExportPng(scale, transparent)
                },
                onDismiss = vm::dismissDialog
            )
        }

        ActiveDialog.HelpAbout -> {
            ComputerAwareAlertDialog(
                hostId = "dialog_help_about",
                onDismissRequest = vm::dismissDialog,
                title = { Text("AFS Math Lab — Reference") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                        Text("Touch & Gestures", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
                        Text("• Long-press any object, slider, empty Graphics canvas, or Algebra row to open the Classic 5 right-click context menu.", style = MaterialTheme.typography.bodySmall)
                        Text("• Drag any object label to reposition it; double-tap a label (or use context menu) to reset its position.", style = MaterialTheme.typography.bodySmall)
                        Text("• Drag the pane divider between Algebra, Graphics, Spreadsheet, and Probability views to resize (double-tap to reset).", style = MaterialTheme.typography.bodySmall)
                        Text("• Use Select Box in the Style Bar to marquee-select multiple objects for batch drag and style edits.", style = MaterialTheme.typography.bodySmall)
                        Text("• Open and export desktop GeoGebra Classic 5 (.ggb) files directly from File menu.", style = MaterialTheme.typography.bodySmall)
                        HorizontalDivider()
                        Text("Input Bar Examples", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
                        Text("• f(x) = sin(x) + 0.5x\n• Curve(2*cos(t), sin(t), t, 0, 2*pi)\n• y > x^2 - 1  or  x^2 + y^2 <= 9\n• Integral(f, 0, pi)  or  IntegralBetween(f, g, 0, 2)\n• Circle(A, 3), RegularPolygon(A, B, 6)\n• Intersect(f, g), Extremum(f), Roots(f)\n• Slider(-5, 5, 0.1), z = 2 + 3i", style = MaterialTheme.typography.bodySmall)
                    }
                },
                confirmButton = { TextButton(onClick = vm::dismissDialog) { Text("Close") } }
            )
        }

        is ActiveDialog.RenameObject -> {
            val obj = state.objects.find { it.id == dlg.objectId }
            if (obj == null) {
                vm.dismissDialog()
            } else {
                SimpleExprDialog(
                    title = "Rename",
                    label = "New name for ${obj.name}",
                    initialValue = obj.name,
                    onConfirm = { vm.renameObject(obj.id, it) },
                    onDismiss = vm::dismissDialog
                )
            }
        }

        is ActiveDialog.RedefineObject -> {
            val obj = state.objects.find { it.id == dlg.objectId }
            if (obj == null) {
                vm.dismissDialog()
            } else {
                val initialDef = when (val d = obj.definition) {
                    is GeoDefinition.TextDef -> d.template
                    is GeoDefinition.ButtonDef -> d.script
                    is GeoDefinition.FunctionDef -> d.expression
                    is GeoDefinition.FreePoint -> "(${GeometryMath.formatNumber(d.x, state.preferences)}, ${GeometryMath.formatNumber(d.y, state.preferences)})"
                    is GeoDefinition.SliderDef -> "Slider(${d.min}, ${d.max}, ${d.increment})"
                    else -> obj.commandText.ifBlank { GeometryMath.formatValueOnly(obj, state.preferences) }
                }
                SimpleExprDialog(
                    title = if (obj.type == GeoType.TEXT) "Edit Text — ${obj.name}" else "Redefine — ${obj.name}",
                    label = if (obj.type == GeoType.TEXT) "Text content" else "Definition (e.g. (2, 3), sin(x), Circle(A, 4))",
                    initialValue = initialDef,
                    onConfirm = { vm.redefineObject(obj.id, it) },
                    onDismiss = vm::dismissDialog
                )
            }
        }
    }
}

@Composable
private fun SimpleExprDialog(
    title: String,
    label: String,
    initialValue: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var value by remember { mutableStateOf(initialValue) }
    ComputerAwareAlertDialog(
        hostId = "dialog_expr",
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleMedium) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = { Button(onClick = { onConfirm(value.trim()) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun AngleDirectionDialog(
    title: String,
    initialAngle: String,
    onConfirm: (String, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var angle by remember { mutableStateOf(initialAngle) }
    var ccw by remember { mutableStateOf(true) }
    ComputerAwareAlertDialog(
        hostId = "dialog_angle",
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = angle,
                    onValueChange = { angle = it },
                    label = { Text("Angle (e.g. 45° or pi/4)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { ccw = true }) {
                    RadioButton(selected = ccw, onClick = { ccw = true })
                    Text("Counterclockwise", style = MaterialTheme.typography.bodyMedium)
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { ccw = false }) {
                    RadioButton(selected = !ccw, onClick = { ccw = false })
                    Text("Clockwise", style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = { Button(onClick = { onConfirm(angle.trim(), ccw) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun SliderCreationDialog(
    onConfirm: (String, Double, Double, Double, Boolean, Boolean, Boolean, Float, Double, SliderRepeatMode) -> Unit,
    onDismiss: () -> Unit
) {
    // 0 = Number, 1 = Angle (°), 2 = Integer
    var sliderKind by remember { mutableStateOf(0) }
    var name by remember { mutableStateOf("") }
    var minStr by remember { mutableStateOf("-5") }
    var maxStr by remember { mutableStateOf("5") }
    var incStr by remember { mutableStateOf("0.1") }
    var horizontal by remember { mutableStateOf(true) }
    var widthStr by remember { mutableStateOf("180") }
    var speedStr by remember { mutableStateOf("1") }
    var repeatMode by remember { mutableStateOf(SliderRepeatMode.OSCILLATING) }

    ComputerAwareAlertDialog(
        hostId = "dialog_slider",
        onDismissRequest = onDismiss,
        title = { Text("Slider", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable {
                        sliderKind = 0; minStr = "-5"; maxStr = "5"; incStr = "0.1"
                    }) {
                        RadioButton(selected = sliderKind == 0, onClick = {
                            sliderKind = 0; minStr = "-5"; maxStr = "5"; incStr = "0.1"
                        })
                        Text("Number", style = MaterialTheme.typography.bodySmall)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable {
                        sliderKind = 1; minStr = "0"; maxStr = "360"; incStr = "1"
                    }) {
                        RadioButton(selected = sliderKind == 1, onClick = {
                            sliderKind = 1; minStr = "0"; maxStr = "360"; incStr = "1"
                        })
                        Text("Angle (°)", style = MaterialTheme.typography.bodySmall)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable {
                        sliderKind = 2; minStr = "1"; maxStr = "30"; incStr = "1"
                    }) {
                        RadioButton(selected = sliderKind == 2, onClick = {
                            sliderKind = 2; minStr = "1"; maxStr = "30"; incStr = "1"
                        })
                        Text("Integer", style = MaterialTheme.typography.bodySmall)
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(if (sliderKind == 2) "Name (auto n if blank)" else "Name (auto if blank)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = minStr, onValueChange = { minStr = it }, label = { Text(if (sliderKind == 1) "Min (°)" else "Min") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = maxStr, onValueChange = { maxStr = it }, label = { Text(if (sliderKind == 1) "Max (°)" else "Max") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = incStr, onValueChange = { incStr = it }, label = { Text("Increment") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(selected = horizontal, onClick = { horizontal = true }, label = { Text("Horizontal") })
                    FilterChip(selected = !horizontal, onClick = { horizontal = false }, label = { Text("Vertical") })
                    OutlinedTextField(value = widthStr, onValueChange = { widthStr = it }, label = { Text("Width px") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                OutlinedTextField(value = speedStr, onValueChange = { speedStr = it }, label = { Text("Animation Speed") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("Repeat Mode", style = MaterialTheme.typography.labelMedium)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SliderRepeatMode.entries.forEach { m ->
                        FilterChip(selected = repeatMode == m, onClick = { repeatMode = m }, label = { Text(m.label, style = MaterialTheme.typography.labelSmall) })
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val isAngle = sliderKind == 1
                val isInteger = sliderKind == 2
                val defaultMin = when (sliderKind) { 1 -> 0.0; 2 -> 1.0; else -> -5.0 }
                val defaultMax = when (sliderKind) { 1 -> 360.0; 2 -> 30.0; else -> 5.0 }
                val defaultInc = if (sliderKind == 0) 0.1 else 1.0
                onConfirm(
                    name.trim(),
                    minStr.toDoubleOrNull() ?: defaultMin,
                    maxStr.toDoubleOrNull() ?: defaultMax,
                    incStr.toDoubleOrNull() ?: defaultInc,
                    isAngle,
                    isInteger,
                    horizontal,
                    widthStr.toFloatOrNull() ?: 180f,
                    speedStr.toDoubleOrNull() ?: 1.0,
                    repeatMode
                )
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun TextCreationDialog(
    objects: List<GeoObject>,
    prefs: AppPreferences,
    onConfirm: (String, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var template by remember { mutableStateOf("") }
    var isLatex by remember { mutableStateOf(false) }

    val preview = remember(template, objects) {
        val byName = objects.associateBy { it.name }
        Regex("\\$([A-Za-z_αβγδεθ][A-Za-z0-9_'αβγδεθ]*)\\$").replace(template) { m ->
            byName[m.groupValues[1]]?.let { GeometryMath.formatValueOnly(it, prefs) } ?: m.value
        }
    }

    ComputerAwareAlertDialog(
        hostId = "dialog_text",
        onDismissRequest = onDismiss,
        title = { Text("Text", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = template,
                    onValueChange = { template = it },
                    label = { Text("Edit text (tap objects below to insert dynamic values)") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                if (objects.isNotEmpty()) {
                    Text("Objects (tap to insert reference):", style = MaterialTheme.typography.labelSmall, color = ClassicTextSecondary)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        objects.take(15).forEach { o ->
                            AssistChip(onClick = { template += "$${o.name}$" }, label = { Text(o.name) })
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = isLatex, onCheckedChange = { isLatex = it })
                    Text("LaTeX formula", style = MaterialTheme.typography.bodyMedium)
                }
                if (isLatex) {
                    val templates = listOf(
                        "a/b" to "\\frac{a}{b}",
                        "√x" to "\\sqrt{x}",
                        "x²" to "x^{2}",
                        "∫" to "\\int_{a}^{b} f(x)\\,dx",
                        "∑" to "\\sum_{i=1}^{n} i",
                        "Matrix" to "\\begin{pmatrix} a & b \\\\ c & d \\end{pmatrix}"
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        templates.forEach { (label, snippet) ->
                            AssistChip(onClick = { template += snippet }, label = { Text(label) })
                        }
                    }
                }
                Surface(
                    color = Color(0xFFF3F5F8),
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, ClassicBorder, RoundedCornerShape(4.dp))
                ) {
                    Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Preview", style = MaterialTheme.typography.labelSmall, color = ClassicTextSecondary)
                        if (isLatex && preview.isNotBlank()) {
                            LatexPreviewBox(latex = preview)
                        } else {
                            Text(
                                text = preview.ifBlank { "(empty)" },
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontFamily = if (isLatex) MathSerifFontFamily else InterFontFamily,
                                    fontStyle = if (isLatex) FontStyle.Italic else FontStyle.Normal
                                )
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { Button(onClick = { if (template.isNotBlank()) onConfirm(template, isLatex) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun ButtonCreationDialog(onConfirm: (String, String) -> Unit, onDismiss: () -> Unit) {
    var caption by remember { mutableStateOf("Reset") }
    var script by remember { mutableStateOf("SetValue(a, 1)") }
    ComputerAwareAlertDialog(
        hostId = "dialog_button",
        onDismissRequest = onDismiss,
        title = { Text("Button", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = caption, onValueChange = { caption = it }, label = { Text("Caption") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = script, onValueChange = { script = it }, label = { Text("GeoGebra Script (e.g. SetValue(a, 1))") }, minLines = 3, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { Button(onClick = { onConfirm(caption.trim(), script.trim()) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun CheckBoxCreationDialog(objects: List<GeoObject>, onConfirm: (String, List<String>) -> Unit, onDismiss: () -> Unit) {
    var caption by remember { mutableStateOf("Show Objects") }
    val selectedIds = remember { mutableStateListOf<String>() }
    ComputerAwareAlertDialog(
        hostId = "dialog_checkbox",
        onDismissRequest = onDismiss,
        title = { Text("Check Box to Show/Hide Objects", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = caption, onValueChange = { caption = it }, label = { Text("Caption") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("Select objects bound to this check box:", style = MaterialTheme.typography.labelSmall)
                LazyColumn(modifier = Modifier.heightIn(max = 180.dp)) {
                    items(objects, key = { it.id }) { o ->
                        val checked = o.id in selectedIds
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().clickable {
                                if (checked) selectedIds.remove(o.id) else selectedIds.add(o.id)
                            }
                        ) {
                            Checkbox(checked = checked, onCheckedChange = { if (it) selectedIds.add(o.id) else selectedIds.remove(o.id) })
                            Text("${o.name} (${o.type.groupLabel})", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        },
        confirmButton = { Button(onClick = { onConfirm(caption.trim(), selectedIds.toList()) }) { Text("Apply") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun InputBoxCreationDialog(objects: List<GeoObject>, onConfirm: (String, String) -> Unit, onDismiss: () -> Unit) {
    val linkable = objects.filter { it.type in setOf(GeoType.SLIDER, GeoType.NUMBER, GeoType.FUNCTION, GeoType.POINT, GeoType.BOOLEAN) }
    var caption by remember { mutableStateOf("Value") }
    var selectedId by remember { mutableStateOf(linkable.firstOrNull()?.id ?: "") }
    ComputerAwareAlertDialog(
        hostId = "dialog_inputbox",
        onDismissRequest = onDismiss,
        title = { Text("Input Box", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = caption, onValueChange = { caption = it }, label = { Text("Caption") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("Linked Object:", style = MaterialTheme.typography.labelSmall)
                if (linkable.isEmpty()) {
                    Text("Create a slider, number, point, or function first.", style = MaterialTheme.typography.bodySmall, color = GgbHighlightRed)
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 160.dp)) {
                        items(linkable, key = { it.id }) { o ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().clickable { selectedId = o.id; caption = o.name }
                            ) {
                                RadioButton(selected = selectedId == o.id, onClick = { selectedId = o.id; caption = o.name })
                                Text("${o.name} (${o.type.groupLabel})", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { Button(enabled = selectedId.isNotBlank(), onClick = { onConfirm(caption.trim(), selectedId) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun FunctionInspectorDialog(
    funcObj: GeoObject,
    state: GeoGebraUiState,
    onDismiss: () -> Unit
) {
    val expr = (funcObj.evaluated as? EvaluatedValue.FunctionVal)?.expression ?: return
    val vars = remember(state.objects) {
        state.objects.mapNotNull { o -> (o.evaluated as? EvaluatedValue.NumberVal)?.let { o.name to it.value } }.toMap()
    }
    val objLookup = remember(state.objects, vars) {
        com.example.geogebra.engine.GeoKernel.buildObjectLookup(state.objects.associateBy { it.name }, vars)
    }
    var aStr by remember { mutableStateOf("-3") }
    var bStr by remember { mutableStateOf("3") }
    var stepStr by remember { mutableStateOf("1") }

    val a = aStr.toDoubleOrNull() ?: -3.0
    val b = bStr.toDoubleOrNull() ?: 3.0
    val step = (stepStr.toDoubleOrNull() ?: 1.0).coerceAtLeast(0.1)

    val lo = min(a, b)
    val hi = max(a, b)
    val roots = remember(expr, lo, hi, vars, objLookup) { ExpressionParser.findRoots(expr, lo, hi, vars, objectLookup = objLookup) }
    val extrema = remember(expr, lo, hi, vars, objLookup) { ExpressionParser.findExtrema(expr, lo, hi, vars, objectLookup = objLookup) }
    val integral = remember(expr, a, b, vars, objLookup) { ExpressionParser.integrate(expr, a, b, vars, objectLookup = objLookup) }
    val stats = remember(expr, lo, hi, integral, vars, objLookup) {
        val samples = 200
        var minPt: Pair<Double, Double>? = null
        var maxPt: Pair<Double, Double>? = null
        for (i in 0..samples) {
            val x = lo + (hi - lo) * i / samples.toDouble()
            val y = ExpressionParser.evaluate(expr, vars + ("x" to x), objLookup)
            if (y.isFinite()) {
                if (minPt == null || y < minPt.second) minPt = x to y
                if (maxPt == null || y > maxPt.second) maxPt = x to y
            }
        }
        val mean = if (abs(hi - lo) > 1e-9 && integral.isFinite()) integral / (b - a) else Double.NaN
        Triple(minPt, maxPt, mean)
    }
    val tableRows = remember(expr, lo, hi, step, vars, objLookup) {
        val list = mutableListOf<Triple<Double, Double, Double>>()
        var x = lo
        var count = 0
        val h = 1e-5
        while (x <= hi + 1e-6 && count < 40) {
            val y = ExpressionParser.evaluate(expr, vars + ("x" to x), objLookup)
            val yPlus = ExpressionParser.evaluate(expr, vars + ("x" to (x + h)), objLookup)
            val yMinus = ExpressionParser.evaluate(expr, vars + ("x" to (x - h)), objLookup)
            val dy = if (yPlus.isFinite() && yMinus.isFinite()) (yPlus - yMinus) / (2.0 * h) else Double.NaN
            list.add(Triple(x, y, dy))
            x += step; count++
        }
        list
    }

    ComputerKeyboardDialogWindow(hostId = "dialog_inspector", onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.92f).fillMaxHeight(0.88f),
            shape = RoundedCornerShape(8.dp),
            color = Color.White
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Function Inspector — ${funcObj.name}(x) = $expr", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = aStr, onValueChange = { aStr = it }, label = { Text("a") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = bStr, onValueChange = { bStr = it }, label = { Text("b") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = stepStr, onValueChange = { stepStr = it }, label = { Text("Step") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Surface(color = Color(0xFFF3F5F8), shape = RoundedCornerShape(4.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Integral ∫[$a, $b] ${funcObj.name}(x) dx = ${GeometryMath.formatNumber(integral, state.preferences)}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        val minStr = stats.first?.let { "(${GeometryMath.formatNumber(it.first, state.preferences)}, ${GeometryMath.formatNumber(it.second, state.preferences)})" } ?: "?"
                        val maxStr = stats.second?.let { "(${GeometryMath.formatNumber(it.first, state.preferences)}, ${GeometryMath.formatNumber(it.second, state.preferences)})" } ?: "?"
                        val meanStr = if (stats.third.isFinite()) GeometryMath.formatNumber(stats.third, state.preferences) else "?"
                        Text("Min: $minStr   •   Max: $maxStr   •   Mean: $meanStr", style = MaterialTheme.typography.bodySmall)
                        Text("Roots: ${if (roots.isEmpty()) "None in [$lo, $hi]" else roots.joinToString { GeometryMath.formatNumber(it, state.preferences) }}", style = MaterialTheme.typography.bodySmall)
                        Text("Extrema: ${if (extrema.isEmpty()) "None in [$lo, $hi]" else extrema.joinToString { "(${GeometryMath.formatNumber(it.first, state.preferences)}, ${GeometryMath.formatNumber(it.second, state.preferences)})" }}", style = MaterialTheme.typography.bodySmall)
                    }
                }
                Text("Table of Values (x, ${funcObj.name}(x), ${funcObj.name}'(x))", style = MaterialTheme.typography.labelMedium)
                LazyColumn(modifier = Modifier.weight(1f).border(1.dp, ClassicBorder, RoundedCornerShape(4.dp))) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xFFEEF2F7))
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text("x", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Text("${funcObj.name}(x)", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Text("${funcObj.name}'(x)", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        }
                        HorizontalDivider(thickness = 0.8.dp)
                    }
                    items(tableRows) { (x, y, dy) ->
                        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 5.dp)) {
                            Text(GeometryMath.formatNumber(x, state.preferences), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            Text(if (y.isFinite()) GeometryMath.formatNumber(y, state.preferences) else "?", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            Text(if (dy.isFinite()) GeometryMath.formatNumber(dy, state.preferences) else "?", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        }
                        HorizontalDivider(thickness = 0.5.dp)
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Button(onClick = onDismiss) { Text("Close") }
                }
            }
        }
    }
}

@Composable
private fun CreateNewToolDialog(
    objects: List<GeoObject>,
    onConfirm: (String, String, String, List<String>, List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("MyTool") }
    var cmdName by remember { mutableStateOf("MyTool") }
    var tooltip by remember { mutableStateOf("Select input points") }
    val inputIds = remember { mutableStateListOf<String>() }
    val outputIds = remember { mutableStateListOf<String>() }

    ComputerAwareAlertDialog(
        hostId = "dialog_new_tool",
        onDismissRequest = onDismiss,
        title = { Text("Create New Tool (Custom Macro)", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Tool Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = cmdName, onValueChange = { cmdName = it }, label = { Text("Command Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = tooltip, onValueChange = { tooltip = it }, label = { Text("Tool Help / Tooltip") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("1. Select Output Objects:", style = MaterialTheme.typography.labelMedium, color = ClassicActiveBorder)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    objects.filter { !it.isFree() }.forEach { o ->
                        FilterChip(
                            selected = o.id in outputIds,
                            onClick = { if (o.id in outputIds) outputIds.remove(o.id) else outputIds.add(o.id) },
                            label = { Text(o.name) }
                        )
                    }
                }
                Text("2. Select Input Objects:", style = MaterialTheme.typography.labelMedium, color = ClassicActiveBorder)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    objects.filter { it.id !in outputIds }.forEach { o ->
                        FilterChip(
                            selected = o.id in inputIds,
                            onClick = { if (o.id in inputIds) inputIds.remove(o.id) else inputIds.add(o.id) },
                            label = { Text("${o.name} (${o.type.groupLabel.removeSuffix("s")})") }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = inputIds.isNotEmpty() && outputIds.isNotEmpty(),
                onClick = { onConfirm(name.trim(), cmdName.trim(), tooltip.trim(), inputIds.toList(), outputIds.toList()) }
            ) { Text("Finish") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun OpenFileDialog(
    files: List<String>,
    onOpenLocal: (String) -> Unit,
    onOpenExternal: () -> Unit,
    onDismiss: () -> Unit
) {
    ComputerAwareAlertDialog(
        hostId = "dialog_open_file",
        onDismissRequest = onDismiss,
        title = { Text("Open Construction", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (files.isEmpty()) {
                    Text("No locally saved constructions yet.", style = MaterialTheme.typography.bodySmall, color = ClassicTextSecondary)
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 200.dp)) {
                        items(files) { file ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenLocal(file) }
                                    .padding(vertical = 8.dp, horizontal = 4.dp)
                            ) {
                                Text(file, style = MaterialTheme.typography.bodyMedium)
                            }
                            HorizontalDivider(thickness = 0.5.dp)
                        }
                    }
                }
                OutlinedButton(onClick = onOpenExternal, modifier = Modifier.fillMaxWidth()) {
                    Text("Browse Device Storage (.ggb / .json)...")
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun ExportGraphicDialog(
    isSvg: Boolean,
    onExport: (Int, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var scale by remember { mutableStateOf(2) }
    var transparent by remember { mutableStateOf(false) }
    ComputerAwareAlertDialog(
        hostId = "dialog_export_graphic",
        onDismissRequest = onDismiss,
        title = { Text(if (isSvg) "Export SVG Vector" else "Export Image (PNG)", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!isSvg) {
                    Text("Resolution Scale (DPI multiplier):", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1 to "1x (720px)", 2 to "2x (1440px)", 3 to "3x (2160px)").forEach { (sc, lbl) ->
                            FilterChip(selected = scale == sc, onClick = { scale = sc }, label = { Text(lbl) })
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { transparent = !transparent }) {
                    Checkbox(checked = transparent, onCheckedChange = { transparent = it })
                    Text("Transparent Background", style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = { Button(onClick = { onExport(scale, transparent) }) { Text("Export...") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
