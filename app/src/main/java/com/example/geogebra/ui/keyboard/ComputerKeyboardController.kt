package com.example.geogebra.ui.keyboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import androidx.compose.runtime.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import kotlinx.coroutines.awaitCancellation

/**
 * Coordinates the app-wide Computer-Style Keyboard:
 * - Intercepts Compose PlatformTextInput requests when enabled so the system IME never pops up.
 * - Routes keystrokes, Shift/Caps/Ctrl/Alt/Fn modifiers, Backspace/Delete, cursor arrows,
 *   clipboard shortcuts (Ctrl+A/C/X/V), and Enter actions directly to the active InputConnection.
 */
@Stable
class ComputerKeyboardController(
    private val context: Context,
    private val onGlobalUndo: () -> Unit = {},
    private val onGlobalRedo: () -> Unit = {},
    private val onToggleSoundSetting: (Boolean) -> Unit = {}
) {
    var enabled by mutableStateOf(true)
    var soundEnabled by mutableStateOf(true)
    var isVisible by mutableStateOf(false)
        private set

    // Modifier states
    var shiftActive by mutableStateOf(false)
    var shiftLocked by mutableStateOf(false)
    var capsLockActive by mutableStateOf(false)
    var ctrlActive by mutableStateOf(false)
    var altActive by mutableStateOf(false)
    var fnActive by mutableStateOf(false)
    var quickMathStripOpen by mutableStateOf(false)

    // Active InputConnection session from the currently focused Compose TextField
    private var activeConnection: InputConnection? = null
    private var activeEditorInfo: EditorInfo? = null
    private var activeSessionHostId: String? = null
    var currentHostId by mutableStateOf<String?>(null)
        private set

    val isShiftEffective: Boolean get() = shiftActive || shiftLocked
    val isUppercaseLetters: Boolean get() = isShiftEffective xor capsLockActive

    fun attachSession(ic: InputConnection, info: EditorInfo, hostId: String) {
        activeConnection = ic
        activeEditorInfo = info
        activeSessionHostId = hostId
        currentHostId = hostId
        isVisible = true
    }

    fun detachSession(ic: InputConnection, hostId: String) {
        if (activeConnection === ic) {
            activeConnection = null
            activeEditorInfo = null
            if (activeSessionHostId == hostId) {
                activeSessionHostId = null
                currentHostId = null
                isVisible = false
            }
        }
    }

    fun show(hostId: String = "main") {
        if (!enabled) return
        if (currentHostId == null) currentHostId = hostId
        isVisible = true
    }

    fun hide() {
        isVisible = false
        clearTransientModifiers()
    }

    fun toggleVisibility(hostId: String = "main") {
        if (!enabled) return
        if (isVisible) hide() else show(hostId)
    }

    fun toggleSound() {
        val next = !soundEnabled
        soundEnabled = next
        onToggleSoundSetting(next)
    }

    fun onShiftPressed() {
        when {
            shiftLocked -> {
                shiftLocked = false
                shiftActive = false
            }
            shiftActive -> {
                shiftLocked = true
            }
            else -> {
                shiftActive = true
            }
        }
    }

    fun onCapsLockPressed() {
        capsLockActive = !capsLockActive
    }

    fun onCtrlPressed() {
        ctrlActive = !ctrlActive
    }

    fun onAltPressed() {
        altActive = !altActive
    }

    fun onFnPressed() {
        fnActive = !fnActive
    }

    fun onWinPressed() {
        quickMathStripOpen = !quickMathStripOpen
    }

    private fun clearTransientModifiers() {
        if (!shiftLocked) shiftActive = false
        ctrlActive = false
        altActive = false
    }

    fun typeCharacter(normal: String, shifted: String, isLetter: Boolean = false) {
        val ic = activeConnection ?: return

        // Handle PC Ctrl shortcuts first
        if (ctrlActive && normal.length == 1) {
            when (normal.lowercaseCharOrNull()) {
                'a' -> selectAll(ic)
                'c' -> copySelection(ic)
                'x' -> cutSelection(ic)
                'v' -> pasteClipboard(ic)
                'z' -> onGlobalUndo()
                'y' -> onGlobalRedo()
                else -> {
                    val out = if (isLetter) {
                        if (isUppercaseLetters) shifted else normal
                    } else {
                        if (isShiftEffective) shifted else normal
                    }
                    ic.commitText(out, 1)
                }
            }
            clearTransientModifiers()
            return
        }

        val out = when {
            isLetter -> if (isUppercaseLetters) shifted else normal
            else -> if (isShiftEffective) shifted else normal
        }
        ic.commitText(out, 1)
        clearTransientModifiers()
    }

    fun insertLiteral(text: String, moveCursorLeftBy: Int = 0) {
        val ic = activeConnection ?: return
        ic.commitText(text, 1)
        if (moveCursorLeftBy > 0) {
            moveCursorHorizontal(-moveCursorLeftBy)
        }
        clearTransientModifiers()
    }

    fun backspace() {
        val ic = activeConnection ?: return
        if (fnActive) {
            forwardDelete()
            return
        }
        val selected = runCatching { ic.getSelectedText(0) }.getOrNull()
        if (!selected.isNullOrEmpty()) {
            ic.commitText("", 1)
        } else {
            ic.deleteSurroundingText(1, 0)
        }
    }

    fun forwardDelete() {
        val ic = activeConnection ?: return
        val selected = runCatching { ic.getSelectedText(0) }.getOrNull()
        if (!selected.isNullOrEmpty()) {
            ic.commitText("", 1)
        } else {
            ic.deleteSurroundingText(0, 1)
        }
    }

    fun tab() {
        val ic = activeConnection ?: return
        ic.commitText("  ", 1)
        clearTransientModifiers()
    }

    fun space() {
        val ic = activeConnection ?: return
        ic.commitText(" ", 1)
        clearTransientModifiers()
    }

    fun enter() {
        val ic = activeConnection ?: return
        val info = activeEditorInfo
        val isMultiLine = ((info?.inputType ?: 0) and InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0
        val imeAction = (info?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
        if (!isMultiLine && imeAction != EditorInfo.IME_ACTION_NONE && imeAction != EditorInfo.IME_ACTION_UNSPECIFIED) {
            ic.performEditorAction(imeAction)
        } else if (!isMultiLine) {
            val handled = ic.performEditorAction(EditorInfo.IME_ACTION_DONE)
            if (!handled) {
                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
            }
        } else {
            ic.commitText("\n", 1)
        }
        clearTransientModifiers()
    }

    fun moveCursorHorizontal(delta: Int) {
        val ic = activeConnection ?: return
        val extracted = runCatching { ic.getExtractedText(ExtractedTextRequest(), 0) }.getOrNull()
        if (extracted != null && extracted.text != null) {
            val len = extracted.text.length
            val start = extracted.selectionStart.coerceIn(0, len)
            val end = extracted.selectionEnd.coerceIn(0, len)
            if (isShiftEffective) {
                val newEnd = (end + delta).coerceIn(0, len)
                ic.setSelection(start, newEnd)
            } else {
                val base = if (start != end) (if (delta < 0) minOf(start, end) else maxOf(start, end)) else end
                val next = (base + delta).coerceIn(0, len)
                ic.setSelection(next, next)
            }
        } else {
            val code = if (delta < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        }
    }

    fun moveCursorHome() {
        val ic = activeConnection ?: return
        val extracted = runCatching { ic.getExtractedText(ExtractedTextRequest(), 0) }.getOrNull()
        if (extracted != null && extracted.text != null) {
            val end = extracted.selectionEnd.coerceIn(0, extracted.text.length)
            if (isShiftEffective) ic.setSelection(0, end) else ic.setSelection(0, 0)
        }
    }

    fun moveCursorEnd() {
        val ic = activeConnection ?: return
        val extracted = runCatching { ic.getExtractedText(ExtractedTextRequest(), 0) }.getOrNull()
        if (extracted != null && extracted.text != null) {
            val len = extracted.text.length
            val start = extracted.selectionStart.coerceIn(0, len)
            if (isShiftEffective) ic.setSelection(start, len) else ic.setSelection(len, len)
        }
    }

    private fun selectAll(ic: InputConnection) {
        val ok = runCatching { ic.performContextMenuAction(android.R.id.selectAll) }.getOrDefault(false)
        if (!ok) {
            val extracted = runCatching { ic.getExtractedText(ExtractedTextRequest(), 0) }.getOrNull()
            val len = extracted?.text?.length ?: return
            ic.setSelection(0, len)
        }
    }

    private fun copySelection(ic: InputConnection) {
        val selected = runCatching { ic.getSelectedText(0)?.toString() }.getOrNull()
        if (!selected.isNullOrEmpty()) {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("GeoGebra", selected))
        } else {
            runCatching { ic.performContextMenuAction(android.R.id.copy) }
        }
    }

    private fun cutSelection(ic: InputConnection) {
        val selected = runCatching { ic.getSelectedText(0)?.toString() }.getOrNull()
        if (!selected.isNullOrEmpty()) {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("GeoGebra", selected))
            ic.commitText("", 1)
        } else {
            runCatching { ic.performContextMenuAction(android.R.id.cut) }
        }
    }

    private fun pasteClipboard(ic: InputConnection) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val text = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
        if (!text.isNullOrEmpty()) {
            ic.commitText(text, 1)
        }
    }

    private fun String.lowercaseCharOrNull(): Char? = if (length == 1) this[0].lowercaseChar() else null
}

val LocalComputerKeyboardController = staticCompositionLocalOf<ComputerKeyboardController?> { null }

/**
 * Intercepts all Compose text input sessions inside [content] whenever the Computer-Style Keyboard
 * is enabled, completely suppressing the Android system IME and routing input directly to [controller].
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ComputerKeyboardInterceptScope(
    hostId: String,
    controller: ComputerKeyboardController?,
    content: @Composable () -> Unit
) {
    if (controller == null) {
        content()
        return
    }
    val systemKeyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(controller.enabled) {
        if (controller.enabled) {
            systemKeyboard?.hide()
        } else {
            controller.hide()
        }
    }

    DisposableEffect(controller, hostId) {
        onDispose {
            if (controller.currentHostId == hostId) {
                controller.hide()
            }
        }
    }

    val effectiveSoftwareKeyboard = remember(controller, hostId, systemKeyboard) {
        object : androidx.compose.ui.platform.SoftwareKeyboardController {
            override fun show() {
                if (controller.enabled) {
                    systemKeyboard?.hide()
                    controller.show(hostId)
                } else {
                    systemKeyboard?.show()
                }
            }

            override fun hide() {
                if (controller.enabled) {
                    controller.hide()
                } else {
                    systemKeyboard?.hide()
                }
            }
        }
    }

    CompositionLocalProvider(LocalSoftwareKeyboardController provides effectiveSoftwareKeyboard) {
        InterceptPlatformTextInput(
            interceptor = { request, nextHandler ->
                if (!controller.enabled) {
                    nextHandler.startInputMethod(request)
                } else {
                    systemKeyboard?.hide()
                    val editorInfo = EditorInfo()
                    val ic = request.createInputConnection(editorInfo)
                    controller.attachSession(ic, editorInfo, hostId)
                    try {
                        awaitCancellation()
                    } finally {
                        controller.detachSession(ic, hostId)
                    }
                }
            },
            content = content
        )
    }
}
