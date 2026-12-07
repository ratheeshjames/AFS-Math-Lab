package com.example.geogebra.ui.keyboard

import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider

/**
 * True when the app is currently displaying the Landscape Desktop Workstation split view.
 * In this mode, dialogs render cleanly inside the left 16:10 desktop frame so the right-hand
 * docked PC keyboard and virtual trackpad stay permanently visible and interactive.
 */
val LocalWorkstationModeActive = staticCompositionLocalOf { false }

/**
 * Safe dialog window host for full-size dialogs (Preferences, Input Help, Function Inspector):
 * - In Landscape Workstation mode: renders as an in-frame desktop overlay inside the left 16:10 frame,
 *   keeping the right-hand keyboard and trackpad completely unobstructed.
 * - In Portrait/Mobile mode: configures a system-bar-respecting full-bounds Dialog window
 *   (`decorFitsSystemWindows = true` + `MATCH_PARENT`) so Row 5 of the PC keyboard is NEVER clipped
 *   underneath Android's bottom navigation bar or gesture pill.
 */
@Composable
fun ComputerKeyboardDialogWindow(
    hostId: String,
    onDismissRequest: () -> Unit,
    content: @Composable BoxScope.() -> Unit
) {
    val inWorkstation = LocalWorkstationModeActive.current
    val controller = LocalComputerKeyboardController.current
    val soundEngine = LocalMechanicalSoundEngine.current

    if (inWorkstation) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.36f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismissRequest
                ),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .padding(10.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    ),
                contentAlignment = Alignment.Center,
                content = content
            )
        }
        return
    }

    Dialog(
        onDismissRequest = {
            if (controller != null && controller.enabled && controller.isVisible && controller.currentHostId == hostId) {
                controller.hide()
            } else {
                onDismissRequest()
            }
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = true
        )
    ) {
        // Ensure Android WindowManager grants full safe height/width strictly inside system bars
        val dialogWindowProvider = LocalView.current.parent as? DialogWindowProvider
        SideEffect {
            dialogWindowProvider?.window?.let { win ->
                win.setLayout(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT
                )
                win.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
                win.setGravity(Gravity.BOTTOM)
                win.setDimAmount(0.45f)
            }
        }

        ComputerKeyboardInterceptScope(hostId = hostId, controller = controller) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {
                                if (controller != null && controller.enabled && controller.isVisible && controller.currentHostId == hostId) {
                                    controller.hide()
                                } else {
                                    onDismissRequest()
                                }
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        ),
                        contentAlignment = Alignment.Center,
                        content = content
                    )
                }
                if (controller != null && soundEngine != null) {
                    ComputerKeyboardDock(
                        hostId = hostId,
                        controller = controller,
                        soundEngine = soundEngine
                    )
                }
            }
        }
    }
}

/**
 * Drop-in Material 3 AlertDialog replacement:
 * - In Landscape Workstation mode: renders inside the left desktop frame so right-hand keyboard & trackpad stay live.
 * - In Portrait mode with PC keyboard ON: renders inside [ComputerKeyboardDialogWindow] with full-width bottom keyboard safely above system nav bar.
 * - When PC keyboard is OFF: delegates directly to standard Material 3 [AlertDialog].
 */
@Composable
fun ComputerAwareAlertDialog(
    hostId: String,
    onDismissRequest: () -> Unit,
    title: @Composable () -> Unit,
    text: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null
) {
    val inWorkstation = LocalWorkstationModeActive.current
    val controller = LocalComputerKeyboardController.current

    if (!inWorkstation && (controller == null || !controller.enabled)) {
        AlertDialog(
            onDismissRequest = onDismissRequest,
            title = title,
            text = text,
            confirmButton = confirmButton,
            dismissButton = dismissButton
        )
        return
    }

    ComputerKeyboardDialogWindow(
        hostId = hostId,
        onDismissRequest = onDismissRequest
    ) {
        Surface(
            modifier = Modifier
                .widthIn(min = 280.dp, max = 520.dp)
                .fillMaxWidth(0.92f)
                .padding(vertical = 8.dp),
            shape = RoundedCornerShape(10.dp),
            color = Color.White,
            shadowElevation = 10.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                title()
                Box(modifier = Modifier.weight(1f, fill = false)) {
                    text()
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (dismissButton != null) {
                        dismissButton()
                        Spacer(Modifier.width(8.dp))
                    }
                    confirmButton()
                }
            }
        }
    }
}
