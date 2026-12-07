package com.example.geogebra.ui.keyboard

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.KeyboardHide
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.*
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class KeyVisualStyle {
    STANDARD,   // Crisp porcelain white keycap
    MODIFIER,   // Classic 5 brushed toolbar silver modifier keycap
    ACCENT,     // Resting Enter / primary steel-blue keycap
    ACTIVE_MOD  // Engaged Shift / Caps / Ctrl / Alt / Fn / Win deep steel-blue keycap
}

private data class DualKey(val top: String, val bottom: String, val weight: Float = 1f)

// Classic 5 Light Silver & Crisp Steel Blue Keyboard Palette
private val KbChassisTop = Color(0xFFE8ECF1)
private val KbChassisBottom = Color(0xFFDCE2EA)
private val KbChassisBorder = Color(0xFF9AA5B2)

private val KbStdFaceTop = Color(0xFFFFFFFF)
private val KbStdFaceBottom = Color(0xFFF3F6FA)
private val KbStdPressedTop = Color(0xFFDCEAF7)
private val KbStdPressedBottom = Color(0xFFC4DCF3)
private val KbStdBorder = Color(0xFFB5C0CC)
private val KbStdLip = Color(0xFF8D99A7)

private val KbModFaceTop = Color(0xFFE1E6ED)
private val KbModFaceBottom = Color(0xFFD2DAE3)
private val KbModPressedTop = Color(0xFFC9D6E4)
private val KbModPressedBottom = Color(0xFFB6C7DA)
private val KbModBorder = Color(0xFF97A3B0)
private val KbModLip = Color(0xFF798594)

private val KbAccentFaceTop = Color(0xFFCEE1F4)
private val KbAccentFaceBottom = Color(0xFFB3CFE9)
private val KbAccentPressedTop = Color(0xFF2B5E92)
private val KbAccentPressedBottom = Color(0xFF1F4A76)
private val KbAccentBorder = Color(0xFF2B5C8F)
private val KbAccentLip = Color(0xFF1D4369)

private val KbActiveModTop = Color(0xFF336699)
private val KbActiveModBottom = Color(0xFF265380)
private val KbActiveModPressedTop = Color(0xFF224B74)
private val KbActiveModPressedBottom = Color(0xFF193A5C)
private val KbActiveModBorder = Color(0xFF1A426B)
private val KbActiveModLip = Color(0xFF133150)

private val KbTextDark = Color(0xFF161C24)
private val KbTextSub = Color(0xFF536070)
private val KbTextAccentDark = Color(0xFF0B2742)

/**
 * Animated docking container for Portrait/Mobile mode.
 * Renders only for the matching [hostId] with spring slide+expand entrance and smooth closing motion.
 */
@Composable
fun ComputerKeyboardDock(
    hostId: String,
    controller: ComputerKeyboardController,
    soundEngine: MechanicalSoundEngine,
    modifier: Modifier = Modifier
) {
    val visible = controller.enabled && controller.isVisible &&
        (controller.currentHostId == null || controller.currentHostId == hostId)

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            animationSpec = spring(dampingRatio = 0.84f, stiffness = 460f),
            initialOffsetY = { it / 2 }
        ) + expandVertically(
            animationSpec = spring(dampingRatio = 0.86f, stiffness = 460f),
            expandFrom = Alignment.Bottom
        ) + fadeIn(animationSpec = tween(150)),
        exit = slideOutVertically(
            animationSpec = tween(190, easing = FastOutLinearInEasing),
            targetOffsetY = { it / 2 }
        ) + shrinkVertically(
            animationSpec = tween(190, easing = FastOutLinearInEasing),
            shrinkTowards = Alignment.Bottom
        ) + fadeOut(animationSpec = tween(140)),
        modifier = modifier.fillMaxWidth()
    ) {
        ComputerStyleKeyboardView(
            controller = controller,
            soundEngine = soundEngine,
            permanentlyDocked = false
        )
    }
}

/**
 * GeoGebra Classic 5 Light Silver & Crisp Steel Blue 5-row ANSI PC Keyboard.
 * - Uses [InterFontFamily] for alpha/modifier keys and [KeycapMonoFontFamily] (JetBrains Mono) for dual-legend numeric/symbol keys
 * - Supports both portrait pop-up dock (`permanentlyDocked = false`) and compact right-hand Landscape Workstation deck (`permanentlyDocked = true`)
 */
@Composable
fun ComputerStyleKeyboardView(
    controller: ComputerKeyboardController,
    soundEngine: MechanicalSoundEngine,
    permanentlyDocked: Boolean = false,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val shiftOn = controller.isShiftEffective
    val capsOn = controller.capsLockActive
    val ctrlOn = controller.ctrlActive
    val altOn = controller.altActive
    val fnOn = controller.fnActive
    val upperLetters = controller.isUppercaseLetters

    val row1Keys = remember {
        listOf(
            DualKey("~", "`"), DualKey("!", "1"), DualKey("@", "2"), DualKey("#", "3"),
            DualKey("$", "4"), DualKey("%", "5"), DualKey("^", "6"), DualKey("&", "7"),
            DualKey("*", "8"), DualKey("(", "9"), DualKey(")", "0"), DualKey("_", "-"),
            DualKey("+", "=")
        )
    }
    val fnRow1Keys = remember {
        listOf(
            "Esc" to { c: ComputerKeyboardController -> if (!permanentlyDocked) c.hide() else c.onFnPressed() },
            "←" to { c: ComputerKeyboardController -> c.moveCursorHorizontal(-1) },
            "→" to { c: ComputerKeyboardController -> c.moveCursorHorizontal(1) },
            "Hm" to { c: ComputerKeyboardController -> c.moveCursorHome() },
            "End" to { c: ComputerKeyboardController -> c.moveCursorEnd() },
            "π" to { c: ComputerKeyboardController -> c.insertLiteral("π") },
            "α" to { c: ComputerKeyboardController -> c.insertLiteral("α") },
            "β" to { c: ComputerKeyboardController -> c.insertLiteral("β") },
            "θ" to { c: ComputerKeyboardController -> c.insertLiteral("θ") },
            "√" to { c: ComputerKeyboardController -> c.insertLiteral("sqrt()", 1) },
            "≤" to { c: ComputerKeyboardController -> c.insertLiteral("<=") },
            "≥" to { c: ComputerKeyboardController -> c.insertLiteral(">=") },
            "°" to { c: ComputerKeyboardController -> c.insertLiteral("°") }
        )
    }
    val row2Letters = remember { listOf("Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P") }
    val row3Letters = remember { listOf("A", "S", "D", "F", "G", "H", "J", "K", "L") }
    val row4Letters = remember { listOf("Z", "X", "C", "V", "B", "N", "M") }

    val quickMathChips = remember {
        listOf(
            "f(x)=" to ("f(x) = " to 0),
            "x²" to ("^2" to 0),
            "√()" to ("sqrt()" to 1),
            "π" to ("π" to 0),
            "sin()" to ("sin()" to 1),
            "cos()" to ("cos()" to 1),
            "tan()" to ("tan()" to 1),
            "ln()" to ("ln()" to 1),
            "≤" to ("<=" to 0),
            "≥" to (">=" to 0),
            "°" to ("°" to 0),
            "α" to ("α" to 0),
            "θ" to ("θ" to 0),
            "Circle()" to ("Circle()" to 1),
            "Integral()" to ("Integral()" to 1)
        )
    }

    fun playKey(soundType: KeySoundType) {
        soundEngine.play(soundType, controller.soundEnabled, view)
        runCatching { view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP) }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(KbChassisTop, KbChassisBottom)))
            .border(width = 0.75.dp, color = KbChassisBorder)
            .testTag("computer_style_keyboard")
    ) {
        val tightDeck = permanentlyDocked && maxWidth < 400.dp
        val compact = maxWidth < 460.dp

        val keyHeight = when {
            tightDeck -> 29.dp
            permanentlyDocked -> 33.dp
            compact -> 38.dp
            else -> 44.dp
        }
        val keyGap = when {
            tightDeck -> 2.dp
            compact -> 2.5.dp
            else -> 4.dp
        }
        val rowGap = when {
            tightDeck -> 2.5.dp
            permanentlyDocked -> 3.dp
            compact -> 4.dp
            else -> 5.dp
        }
        val hPad = if (tightDeck) 3.dp else if (compact) 4.dp else 6.dp
        val vPad = if (tightDeck) 3.dp else 5.dp

        val alphaSp = when {
            tightDeck -> 11.sp
            permanentlyDocked -> 12.sp
            compact -> 13.5.sp
            else -> 15.sp
        }
        val dualTopSp = when {
            tightDeck -> 7.5.sp
            permanentlyDocked -> 8.5.sp
            compact -> 9.sp
            else -> 10.sp
        }
        val dualBotSp = when {
            tightDeck -> 9.5.sp
            permanentlyDocked -> 10.5.sp
            compact -> 11.5.sp
            else -> 13.sp
        }
        val modSp = when {
            tightDeck -> 8.sp
            permanentlyDocked -> 9.sp
            compact -> 9.5.sp
            else -> 11.sp
        }
        val keyCorner = if (tightDeck) 4.5.dp else 6.dp

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = if (permanentlyDocked) 2.dp else 5.dp)
        ) {
            // Top subtle specular highlight
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color.White.copy(alpha = 0.75f))
            )

            // Classic 5 slim desktop chrome header strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(ClassicToolbarTop, ClassicToolbarBottom)))
                    .border(width = 0.5.dp, color = ClassicBorder)
                    .padding(horizontal = if (tightDeck) 6.dp else 8.dp, vertical = if (tightDeck) 2.dp else 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = if (permanentlyDocked) "Keyboard" else "AFS Math Lab PC Keyboard",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    color = KbTextDark,
                    fontSize = if (tightDeck) 9.5.sp else 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (capsOn) ModifierStatusPill("CAPS")
                if (controller.shiftLocked) ModifierStatusPill("SHIFT LOCK")
                else if (shiftOn) ModifierStatusPill("SHIFT")
                if (ctrlOn) ModifierStatusPill("CTRL")
                if (altOn) ModifierStatusPill("ALT")
                if (fnOn) ModifierStatusPill("FN")
                Spacer(Modifier.weight(1f))

                HeaderToolChip(
                    sizeDp = if (tightDeck) 20.dp else 24.dp,
                    onClick = {
                        playKey(KeySoundType.MODIFIER)
                        controller.moveCursorHorizontal(-1)
                    }
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = "Cursor Left",
                        modifier = Modifier.size(if (tightDeck) 14.dp else 16.dp),
                        tint = KbTextDark
                    )
                }
                HeaderToolChip(
                    sizeDp = if (tightDeck) 20.dp else 24.dp,
                    onClick = {
                        playKey(KeySoundType.MODIFIER)
                        controller.moveCursorHorizontal(1)
                    }
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Cursor Right",
                        modifier = Modifier.size(if (tightDeck) 14.dp else 16.dp),
                        tint = KbTextDark
                    )
                }
                HeaderToolChip(
                    sizeDp = if (tightDeck) 20.dp else 24.dp,
                    active = controller.soundEnabled,
                    onClick = { controller.toggleSound() }
                ) {
                    Icon(
                        imageVector = if (controller.soundEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                        contentDescription = if (controller.soundEnabled) "Mute keyboard sounds" else "Enable keyboard sounds",
                        modifier = Modifier.size(if (tightDeck) 13.dp else 15.dp),
                        tint = if (controller.soundEnabled) ClassicActiveBorder else KbTextSub
                    )
                }
                if (!permanentlyDocked) {
                    HeaderToolChip(
                        sizeDp = 24.dp,
                        onClick = {
                            playKey(KeySoundType.MODIFIER)
                            controller.hide()
                        },
                        modifier = Modifier.testTag("computer_keyboard_hide")
                    ) {
                        Icon(
                            Icons.Default.KeyboardHide,
                            contentDescription = "Hide Computer Keyboard",
                            modifier = Modifier.size(15.dp),
                            tint = KbTextDark
                        )
                    }
                }
            }

            // Optional Quick GeoGebra Math & Greek strip (toggled via Win key)
            AnimatedVisibility(visible = controller.quickMathStripOpen) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFFF0F4F8))
                        .border(0.5.dp, ClassicBorder)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 6.dp, vertical = if (tightDeck) 3.dp else 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    quickMathChips.forEach { (label, pair) ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color.White)
                                .border(0.8.dp, ClassicActiveBorder.copy(alpha = 0.55f), RoundedCornerShape(4.dp))
                                .clickable {
                                    playKey(KeySoundType.STANDARD)
                                    controller.insertLiteral(pair.first, pair.second)
                                }
                                .padding(horizontal = if (tightDeck) 6.dp else 8.dp, vertical = if (tightDeck) 2.5.dp else 4.dp)
                        ) {
                            Text(
                                text = label,
                                fontFamily = KeycapMonoFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                color = ClassicActiveBorder,
                                fontSize = if (tightDeck) 9.5.sp else 11.sp
                            )
                        }
                    }
                }
            }

            // 5-Row Full ANSI PC Key Grid
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = hPad, vertical = vPad),
                verticalArrangement = Arrangement.spacedBy(rowGap)
            ) {
                // ---- ROW 1: ~1234567890-= Backspace (or Fn row) ----
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(keyGap)
                ) {
                    if (fnOn) {
                        fnRow1Keys.forEach { (lbl, action) ->
                            PhysicalKeycap(
                                modifier = Modifier.weight(1f),
                                height = keyHeight,
                                cornerRadius = keyCorner,
                                style = KeyVisualStyle.ACCENT,
                                repeatOnHold = lbl == "←" || lbl == "→",
                                onTrigger = {
                                    playKey(KeySoundType.STANDARD)
                                    action(controller)
                                }
                            ) { pressed ->
                                Text(
                                    text = lbl,
                                    fontFamily = if (lbl.length > 2) InterFontFamily else KeycapMonoFontFamily,
                                    fontSize = if (lbl.length > 2) modSp else alphaSp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (pressed) Color.White else KbTextAccentDark,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    } else {
                        row1Keys.forEach { dk ->
                            PhysicalKeycap(
                                modifier = Modifier.weight(dk.weight),
                                height = keyHeight,
                                cornerRadius = keyCorner,
                                style = KeyVisualStyle.STANDARD,
                                onTrigger = {
                                    playKey(KeySoundType.STANDARD)
                                    controller.typeCharacter(dk.bottom, dk.top, isLetter = false)
                                }
                            ) { pressed ->
                                DualLegendContent(
                                    top = dk.top,
                                    bottom = dk.bottom,
                                    shiftHighlighted = shiftOn,
                                    pressed = pressed,
                                    topSp = dualTopSp,
                                    bottomSp = dualBotSp
                                )
                            }
                        }
                    }

                    // Backspace / Del
                    PhysicalKeycap(
                        modifier = Modifier.weight(1.75f).testTag("pc_key_backspace"),
                        height = keyHeight,
                        cornerRadius = keyCorner,
                        style = if (fnOn) KeyVisualStyle.ACTIVE_MOD else KeyVisualStyle.MODIFIER,
                        repeatOnHold = true,
                        onTrigger = {
                            playKey(KeySoundType.MODIFIER)
                            controller.backspace()
                        }
                    ) { pressed ->
                        if (fnOn) {
                            Text(
                                text = "Del",
                                fontFamily = InterFontFamily,
                                fontSize = modSp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1
                            )
                        } else {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Backspace,
                                contentDescription = "Backspace",
                                modifier = Modifier.size(if (tightDeck) 13.dp else if (compact) 15.dp else 17.dp),
                                tint = if (pressed) ClassicActiveBorder else KbTextDark
                            )
                        }
                    }
                }

                // ---- ROW 2: Tab Q W E R T Y U I O P [ ] \ ----
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(keyGap)
                ) {
                    PhysicalKeycap(
                        modifier = Modifier.weight(1.50f).testTag("pc_key_tab"),
                        height = keyHeight,
                        cornerRadius = keyCorner,
                        style = KeyVisualStyle.MODIFIER,
                        onTrigger = {
                            playKey(KeySoundType.MODIFIER)
                            controller.tab()
                        }
                    ) { pressed ->
                        Text(
                            text = "Tab",
                            fontFamily = InterFontFamily,
                            fontSize = modSp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (pressed) ClassicActiveBorder else KbTextDark,
                            maxLines = 1
                        )
                    }

                    row2Letters.forEach { letter ->
                        val disp = if (upperLetters) letter else letter.lowercase()
                        PhysicalKeycap(
                            modifier = Modifier.weight(1f).testTag("pc_key_${letter.lowercase()}"),
                            height = keyHeight,
                            cornerRadius = keyCorner,
                            style = KeyVisualStyle.STANDARD,
                            onTrigger = {
                                playKey(KeySoundType.STANDARD)
                                controller.typeCharacter(letter.lowercase(), letter, isLetter = true)
                            }
                        ) { pressed ->
                            Text(
                                text = disp,
                                fontFamily = InterFontFamily,
                                fontSize = alphaSp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (pressed) ClassicActiveBorder else KbTextDark,
                                maxLines = 1
                            )
                        }
                    }

                    listOf(DualKey("{", "["), DualKey("}", "]"), DualKey("|", "\\", 1.25f)).forEach { dk ->
                        PhysicalKeycap(
                            modifier = Modifier.weight(dk.weight),
                            height = keyHeight,
                            cornerRadius = keyCorner,
                            style = KeyVisualStyle.STANDARD,
                            onTrigger = {
                                playKey(KeySoundType.STANDARD)
                                controller.typeCharacter(dk.bottom, dk.top, isLetter = false)
                            }
                        ) { pressed ->
                            DualLegendContent(
                                top = dk.top,
                                bottom = dk.bottom,
                                shiftHighlighted = shiftOn,
                                pressed = pressed,
                                topSp = dualTopSp,
                                bottomSp = dualBotSp
                            )
                        }
                    }
                }

                // ---- ROW 3: Caps Lock • A S D F G H J K L ; ' Enter ----
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(keyGap)
                ) {
                    PhysicalKeycap(
                        modifier = Modifier.weight(1.90f).testTag("pc_key_caps"),
                        height = keyHeight,
                        cornerRadius = keyCorner,
                        style = if (capsOn) KeyVisualStyle.ACTIVE_MOD else KeyVisualStyle.MODIFIER,
                        onTrigger = {
                            playKey(KeySoundType.MODIFIER)
                            controller.onCapsLockPressed()
                        }
                    ) { _ ->
                        val ledColor by animateColorAsState(
                            targetValue = if (capsOn) Color(0xFF7CC4FF) else Color(0xFF9AA5B2),
                            animationSpec = tween(180),
                            label = "caps_led"
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(horizontal = 2.dp)
                        ) {
                            Text(
                                text = if (compact || tightDeck) "Caps" else "Caps Lock",
                                fontFamily = InterFontFamily,
                                fontSize = modSp,
                                fontWeight = if (capsOn) FontWeight.Bold else FontWeight.SemiBold,
                                color = if (capsOn) Color.White else KbTextDark,
                                maxLines = 1,
                                overflow = TextOverflow.Clip
                            )
                            Spacer(Modifier.width(if (tightDeck) 2.dp else 3.dp))
                            Box(
                                modifier = Modifier
                                    .size(if (tightDeck) 4.5.dp else if (compact) 5.5.dp else 6.5.dp)
                                    .clip(CircleShape)
                                    .background(ledColor)
                                    .border(
                                        width = if (capsOn) 1.dp else 0.5.dp,
                                        color = if (capsOn) Color.White else Color(0xFF73808E),
                                        shape = CircleShape
                                    )
                            )
                        }
                    }

                    row3Letters.forEach { letter ->
                        val disp = if (upperLetters) letter else letter.lowercase()
                        PhysicalKeycap(
                            modifier = Modifier.weight(1f).testTag("pc_key_${letter.lowercase()}"),
                            height = keyHeight,
                            cornerRadius = keyCorner,
                            style = KeyVisualStyle.STANDARD,
                            onTrigger = {
                                playKey(KeySoundType.STANDARD)
                                controller.typeCharacter(letter.lowercase(), letter, isLetter = true)
                            }
                        ) { pressed ->
                            Text(
                                text = disp,
                                fontFamily = InterFontFamily,
                                fontSize = alphaSp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (pressed) ClassicActiveBorder else KbTextDark,
                                maxLines = 1
                            )
                        }
                    }

                    listOf(DualKey(":", ";"), DualKey("\"", "'")).forEach { dk ->
                        PhysicalKeycap(
                            modifier = Modifier.weight(1f),
                            height = keyHeight,
                            cornerRadius = keyCorner,
                            style = KeyVisualStyle.STANDARD,
                            onTrigger = {
                                playKey(KeySoundType.STANDARD)
                                controller.typeCharacter(dk.bottom, dk.top, isLetter = false)
                            }
                        ) { pressed ->
                            DualLegendContent(
                                top = dk.top,
                                bottom = dk.bottom,
                                shiftHighlighted = shiftOn,
                                pressed = pressed,
                                topSp = dualTopSp,
                                bottomSp = dualBotSp
                            )
                        }
                    }

                    // Enter Key (GeoGebra Classic 5 Royal Steel Blue)
                    PhysicalKeycap(
                        modifier = Modifier.weight(1.85f).testTag("pc_key_enter"),
                        height = keyHeight,
                        cornerRadius = keyCorner,
                        style = KeyVisualStyle.ACCENT,
                        onTrigger = {
                            playKey(KeySoundType.THOCK)
                            controller.enter()
                        }
                    ) { pressed ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardReturn,
                                contentDescription = "Enter",
                                modifier = Modifier.size(if (tightDeck) 10.dp else if (compact) 12.dp else 14.dp),
                                tint = if (pressed) Color.White else KbTextAccentDark
                            )
                            if (!tightDeck) {
                                Spacer(Modifier.width(2.dp))
                                Text(
                                    text = "Enter",
                                    fontFamily = InterFontFamily,
                                    fontSize = modSp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (pressed) Color.White else KbTextAccentDark,
                                    maxLines = 1
                                )
                            } else {
                                Spacer(Modifier.width(1.5.dp))
                                Text(
                                    text = "Ent",
                                    fontFamily = InterFontFamily,
                                    fontSize = modSp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (pressed) Color.White else KbTextAccentDark,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                // ---- ROW 4: Shift Z X C V B N M , . / Shift ----
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(keyGap)
                ) {
                    PhysicalKeycap(
                        modifier = Modifier.weight(2.25f).testTag("pc_key_lshift"),
                        height = keyHeight,
                        cornerRadius = keyCorner,
                        style = if (shiftOn) KeyVisualStyle.ACTIVE_MOD else KeyVisualStyle.MODIFIER,
                        onTrigger = {
                            playKey(KeySoundType.MODIFIER)
                            controller.onShiftPressed()
                        }
                    ) { _ ->
                        ShiftKeyContent(
                            active = shiftOn,
                            locked = controller.shiftLocked,
                            tight = tightDeck,
                            compact = compact,
                            fontSp = modSp
                        )
                    }

                    row4Letters.forEach { letter ->
                        val disp = if (upperLetters) letter else letter.lowercase()
                        PhysicalKeycap(
                            modifier = Modifier.weight(1f).testTag("pc_key_${letter.lowercase()}"),
                            height = keyHeight,
                            cornerRadius = keyCorner,
                            style = KeyVisualStyle.STANDARD,
                            onTrigger = {
                                playKey(KeySoundType.STANDARD)
                                controller.typeCharacter(letter.lowercase(), letter, isLetter = true)
                            }
                        ) { pressed ->
                            Text(
                                text = disp,
                                fontFamily = InterFontFamily,
                                fontSize = alphaSp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (pressed) ClassicActiveBorder else KbTextDark,
                                maxLines = 1
                            )
                        }
                    }

                    listOf(DualKey("<", ","), DualKey(">", "."), DualKey("?", "/")).forEach { dk ->
                        PhysicalKeycap(
                            modifier = Modifier.weight(1f),
                            height = keyHeight,
                            cornerRadius = keyCorner,
                            style = KeyVisualStyle.STANDARD,
                            onTrigger = {
                                playKey(KeySoundType.STANDARD)
                                controller.typeCharacter(dk.bottom, dk.top, isLetter = false)
                            }
                        ) { pressed ->
                            DualLegendContent(
                                top = dk.top,
                                bottom = dk.bottom,
                                shiftHighlighted = shiftOn,
                                pressed = pressed,
                                topSp = dualTopSp,
                                bottomSp = dualBotSp
                            )
                        }
                    }

                    PhysicalKeycap(
                        modifier = Modifier.weight(2.50f).testTag("pc_key_rshift"),
                        height = keyHeight,
                        cornerRadius = keyCorner,
                        style = if (shiftOn) KeyVisualStyle.ACTIVE_MOD else KeyVisualStyle.MODIFIER,
                        onTrigger = {
                            playKey(KeySoundType.MODIFIER)
                            controller.onShiftPressed()
                        }
                    ) { _ ->
                        ShiftKeyContent(
                            active = shiftOn,
                            locked = controller.shiftLocked,
                            tight = tightDeck,
                            compact = compact,
                            fontSp = modSp
                        )
                    }
                }

                // ---- ROW 5: Ctrl Fn Win Alt [ Space ] Alt Menu Ctrl ----
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(keyGap)
                ) {
                    PhysicalKeycap(
                        modifier = Modifier.weight(1.35f).testTag("pc_key_lctrl"),
                        height = keyHeight,
                        cornerRadius = keyCorner,
                        style = if (ctrlOn) KeyVisualStyle.ACTIVE_MOD else KeyVisualStyle.MODIFIER,
                        onTrigger = {
                            playKey(KeySoundType.MODIFIER)
                            controller.onCtrlPressed()
                        }
                    ) { _ ->
                        Text(
                            text = "Ctrl",
                            fontFamily = InterFontFamily,
                            fontSize = modSp,
                            fontWeight = if (ctrlOn) FontWeight.Bold else FontWeight.SemiBold,
                            color = if (ctrlOn) Color.White else KbTextDark,
                            maxLines = 1
                        )
                    }

                    PhysicalKeycap(
                        modifier = Modifier.weight(1.20f).testTag("pc_key_fn"),
                        height = keyHeight,
                        cornerRadius = keyCorner,
                        style = if (fnOn) KeyVisualStyle.ACTIVE_MOD else KeyVisualStyle.MODIFIER,
                        onTrigger = {
                            playKey(KeySoundType.MODIFIER)
                            controller.onFnPressed()
                        }
                    ) { _ ->
                        Text(
                            text = "Fn",
                            fontFamily = InterFontFamily,
                            fontSize = modSp,
                            fontWeight = FontWeight.Bold,
                            color = if (fnOn) Color.White else ClassicActiveBorder,
                            maxLines = 1
                        )
                    }

                    // 4-Pane Super/Win Key -> Toggles Quick GeoGebra Math & Greek Bar
                    PhysicalKeycap(
                        modifier = Modifier.weight(1.15f).testTag("pc_key_win"),
                        height = keyHeight,
                        cornerRadius = keyCorner,
                        style = if (controller.quickMathStripOpen) KeyVisualStyle.ACTIVE_MOD else KeyVisualStyle.MODIFIER,
                        onTrigger = {
                            playKey(KeySoundType.MODIFIER)
                            controller.onWinPressed()
                        }
                    ) { _ ->
                        WinFourPaneIcon(
                            color = if (controller.quickMathStripOpen) Color.White else KbTextDark,
                            size = if (tightDeck) 10.dp else if (compact) 12.dp else 14.dp
                        )
                    }

                    PhysicalKeycap(
                        modifier = Modifier.weight(1.15f).testTag("pc_key_lalt"),
                        height = keyHeight,
                        cornerRadius = keyCorner,
                        style = if (altOn) KeyVisualStyle.ACTIVE_MOD else KeyVisualStyle.MODIFIER,
                        onTrigger = {
                            playKey(KeySoundType.MODIFIER)
                            controller.onAltPressed()
                        }
                    ) { _ ->
                        Text(
                            text = "Alt",
                            fontFamily = InterFontFamily,
                            fontSize = modSp,
                            fontWeight = if (altOn) FontWeight.Bold else FontWeight.SemiBold,
                            color = if (altOn) Color.White else KbTextDark,
                            maxLines = 1
                        )
                    }

                    // Sculpted Spacebar
                    PhysicalKeycap(
                        modifier = Modifier.weight(5.90f).testTag("pc_key_space"),
                        height = keyHeight,
                        cornerRadius = keyCorner,
                        style = KeyVisualStyle.STANDARD,
                        repeatOnHold = true,
                        onTrigger = {
                            playKey(KeySoundType.THOCK)
                            controller.space()
                        }
                    ) { pressed ->
                        Box(
                            modifier = Modifier
                                .width(if (tightDeck) 28.dp else 40.dp)
                                .height(2.5.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(
                                    if (pressed) ClassicActiveBorder.copy(alpha = 0.65f)
                                    else KbStdBorder.copy(alpha = 0.85f)
                                )
                        )
                    }

                    PhysicalKeycap(
                        modifier = Modifier.weight(1.15f).testTag("pc_key_ralt"),
                        height = keyHeight,
                        cornerRadius = keyCorner,
                        style = if (altOn) KeyVisualStyle.ACTIVE_MOD else KeyVisualStyle.MODIFIER,
                        onTrigger = {
                            playKey(KeySoundType.MODIFIER)
                            controller.onAltPressed()
                        }
                    ) { _ ->
                        Text(
                            text = "Alt",
                            fontFamily = InterFontFamily,
                            fontSize = modSp,
                            fontWeight = if (altOn) FontWeight.Bold else FontWeight.SemiBold,
                            color = if (altOn) Color.White else KbTextDark,
                            maxLines = 1
                        )
                    }

                    // Menu Key (dismisses keyboard in portrait, toggles Quick Math strip in docked mode)
                    PhysicalKeycap(
                        modifier = Modifier.weight(1.25f).testTag("pc_key_menu"),
                        height = keyHeight,
                        cornerRadius = keyCorner,
                        style = KeyVisualStyle.MODIFIER,
                        onTrigger = {
                            playKey(KeySoundType.MODIFIER)
                            if (permanentlyDocked) controller.onWinPressed() else controller.hide()
                        }
                    ) { pressed ->
                        Icon(
                            imageVector = Icons.Default.Menu,
                            contentDescription = if (permanentlyDocked) "Toggle Math Bar" else "Hide Keyboard",
                            modifier = Modifier.size(if (tightDeck) 12.dp else if (compact) 14.dp else 16.dp),
                            tint = if (pressed) ClassicActiveBorder else KbTextDark
                        )
                    }

                    PhysicalKeycap(
                        modifier = Modifier.weight(1.35f).testTag("pc_key_rctrl"),
                        height = keyHeight,
                        cornerRadius = keyCorner,
                        style = if (ctrlOn) KeyVisualStyle.ACTIVE_MOD else KeyVisualStyle.MODIFIER,
                        onTrigger = {
                            playKey(KeySoundType.MODIFIER)
                            controller.onCtrlPressed()
                        }
                    ) { _ ->
                        Text(
                            text = "Ctrl",
                            fontFamily = InterFontFamily,
                            fontSize = modSp,
                            fontWeight = if (ctrlOn) FontWeight.Bold else FontWeight.SemiBold,
                            color = if (ctrlOn) Color.White else KbTextDark,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PhysicalKeycap(
    modifier: Modifier = Modifier,
    height: Dp,
    cornerRadius: Dp,
    style: KeyVisualStyle,
    repeatOnHold: Boolean = false,
    onTrigger: () -> Unit,
    content: @Composable BoxScope.(pressed: Boolean) -> Unit
) {
    var pressed by remember { mutableStateOf(false) }
    val latestOnTrigger by rememberUpdatedState(onTrigger)

    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.945f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 1150f),
        label = "key_scale"
    )
    val travelY by animateDpAsState(
        targetValue = if (pressed) 2.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 1250f),
        label = "key_travel"
    )
    val lipHeight by animateDpAsState(
        targetValue = if (pressed) 0.5.dp else 2.4.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 1250f),
        label = "key_lip"
    )

    val topFaceColor by animateColorAsState(
        targetValue = when (style) {
            KeyVisualStyle.STANDARD -> if (pressed) KbStdPressedTop else KbStdFaceTop
            KeyVisualStyle.MODIFIER -> if (pressed) KbModPressedTop else KbModFaceTop
            KeyVisualStyle.ACCENT -> if (pressed) KbAccentPressedTop else KbAccentFaceTop
            KeyVisualStyle.ACTIVE_MOD -> if (pressed) KbActiveModPressedTop else KbActiveModTop
        },
        animationSpec = tween(70),
        label = "key_face_top"
    )
    val bottomFaceColor by animateColorAsState(
        targetValue = when (style) {
            KeyVisualStyle.STANDARD -> if (pressed) KbStdPressedBottom else KbStdFaceBottom
            KeyVisualStyle.MODIFIER -> if (pressed) KbModPressedBottom else KbModFaceBottom
            KeyVisualStyle.ACCENT -> if (pressed) KbAccentPressedBottom else KbAccentFaceBottom
            KeyVisualStyle.ACTIVE_MOD -> if (pressed) KbActiveModPressedBottom else KbActiveModBottom
        },
        animationSpec = tween(70),
        label = "key_face_bottom"
    )
    val borderColor = when (style) {
        KeyVisualStyle.STANDARD -> if (pressed) ClassicActiveBorder else KbStdBorder
        KeyVisualStyle.MODIFIER -> if (pressed) ClassicActiveBorder else KbModBorder
        KeyVisualStyle.ACCENT -> KbAccentBorder
        KeyVisualStyle.ACTIVE_MOD -> KbActiveModBorder
    }
    val baseShadowColor = when (style) {
        KeyVisualStyle.STANDARD -> KbStdLip
        KeyVisualStyle.MODIFIER -> KbModLip
        KeyVisualStyle.ACCENT -> KbAccentLip
        KeyVisualStyle.ACTIVE_MOD -> KbActiveModLip
    }

    val shape = RoundedCornerShape(cornerRadius)

    Box(
        modifier = modifier
            .height(height)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .pointerInput(repeatOnHold) {
                coroutineScope {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        pressed = true
                        latestOnTrigger()
                        val repeatJob = if (repeatOnHold) {
                            launch {
                                delay(360L)
                                while (true) {
                                    latestOnTrigger()
                                    delay(55L)
                                }
                            }
                        } else null
                        waitForUpOrCancellation()
                        repeatJob?.cancel()
                        pressed = false
                    }
                }
            }
    ) {
        // 3D Keycap Bottom Bevel
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 1.8.dp)
                .clip(shape)
                .background(baseShadowColor)
        )
        // Raised Keycap Top Face
        Box(
            modifier = Modifier
                .fillMaxSize()
                .offset(y = travelY)
                .padding(bottom = lipHeight)
                .clip(shape)
                .background(Brush.verticalGradient(listOf(topFaceColor, bottomFaceColor)))
                .border(width = 0.9.dp, color = borderColor, shape = shape),
            contentAlignment = Alignment.Center
        ) {
            content(pressed)
        }
    }
}

@Composable
private fun DualLegendContent(
    top: String,
    bottom: String,
    shiftHighlighted: Boolean,
    pressed: Boolean,
    topSp: TextUnit,
    bottomSp: TextUnit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly,
        modifier = Modifier
            .fillMaxSize()
            .padding(vertical = 1.dp)
    ) {
        Text(
            text = top,
            fontFamily = KeycapMonoFontFamily,
            fontSize = topSp,
            lineHeight = topSp,
            fontWeight = if (shiftHighlighted) FontWeight.Bold else FontWeight.Medium,
            color = when {
                pressed -> ClassicActiveBorder
                shiftHighlighted -> GgbFreePointBlue
                else -> KbTextSub
            },
            textAlign = TextAlign.Center,
            maxLines = 1
        )
        Text(
            text = bottom,
            fontFamily = KeycapMonoFontFamily,
            fontSize = bottomSp,
            lineHeight = bottomSp,
            fontWeight = if (!shiftHighlighted) FontWeight.SemiBold else FontWeight.Normal,
            color = when {
                pressed -> ClassicActiveBorder
                shiftHighlighted -> KbTextSub.copy(alpha = 0.6f)
                else -> KbTextDark
            },
            textAlign = TextAlign.Center,
            maxLines = 1
        )
    }
}

@Composable
private fun ShiftKeyContent(
    active: Boolean,
    locked: Boolean,
    tight: Boolean,
    compact: Boolean,
    fontSp: TextUnit
) {
    val tint = if (active) Color.White else KbTextDark
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Default.ArrowUpward,
            contentDescription = "Shift",
            modifier = Modifier.size(if (tight) 10.dp else if (compact) 11.dp else 13.dp),
            tint = tint
        )
        Spacer(Modifier.width(if (tight) 1.dp else 2.dp))
        Text(
            text = if (locked) "SHIFT" else "Shift",
            fontFamily = InterFontFamily,
            fontSize = fontSp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
            color = tint,
            maxLines = 1
        )
    }
}

@Composable
private fun WinFourPaneIcon(color: Color, size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val gap = this.size.width * 0.13f
        val cell = (this.size.width - gap) / 2f
        val r = CornerRadius(1.2f, 1.2f)
        drawRoundRect(color, Offset(0f, 0f), Size(cell, cell), r)
        drawRoundRect(color, Offset(cell + gap, 0f), Size(cell, cell), r)
        drawRoundRect(color, Offset(0f, cell + gap), Size(cell, cell), r)
        drawRoundRect(color, Offset(cell + gap, cell + gap), Size(cell, cell), r)
    }
}

@Composable
private fun ModifierStatusPill(label: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(3.dp))
            .background(KbActiveModTop)
            .padding(horizontal = 4.dp, vertical = 1.dp)
    ) {
        Text(
            text = label,
            fontFamily = InterFontFamily,
            fontSize = 8.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
    }
}

@Composable
private fun HeaderToolChip(
    sizeDp: Dp = 24.dp,
    active: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    icon: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .size(sizeDp)
            .clip(RoundedCornerShape(4.dp))
            .background(if (active) ClassicActiveFill else Color.White.copy(alpha = 0.88f))
            .border(0.75.dp, if (active) ClassicActiveBorder else KbStdBorder, RoundedCornerShape(4.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        icon()
    }
}

val LocalMechanicalSoundEngine = staticCompositionLocalOf<MechanicalSoundEngine?> { null }

@Composable
fun rememberMechanicalSoundEngine(): MechanicalSoundEngine {
    val context = LocalContext.current
    val engine = remember(context) { MechanicalSoundEngine(context.applicationContext) }
    DisposableEffect(engine) {
        onDispose { engine.release() }
    }
    return engine
}
