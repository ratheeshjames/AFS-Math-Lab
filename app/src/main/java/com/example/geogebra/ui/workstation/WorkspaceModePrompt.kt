package com.example.geogebra.ui.workstation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.geogebra.model.WorkspaceViewMode
import com.example.ui.theme.*

/**
 * Shown once on every cold app open so the user can pick:
 * - Computer View: locks landscape orientation into the full Desktop Workstation split layout.
 * - Mobile View: stays flexible in portrait and switches seamlessly to Landscape Workstation on rotation.
 */
@Composable
fun WorkspaceLaunchModePrompt(
    onSelectMode: (WorkspaceViewMode) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF141B24).copy(alpha = 0.68f))
            .systemBarsPadding()
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        val enterProgress = remember { Animatable(0f) }
        LaunchedEffect(Unit) {
            enterProgress.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }
        val cardScale = 0.93f + 0.07f * enterProgress.value

        BoxWithConstraints(contentAlignment = Alignment.Center) {
            val isWide = maxWidth >= 560.dp
            Surface(
                modifier = Modifier
                    .widthIn(min = 290.dp, max = if (isWide) 680.dp else 440.dp)
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = enterProgress.value.coerceIn(0f, 1f)
                        scaleX = cardScale
                        scaleY = cardScale
                    }
                    .border(1.dp, ClassicBorderDark, RoundedCornerShape(10.dp))
                    .testTag("workspace_launch_prompt"),
                shape = RoundedCornerShape(10.dp),
                color = Color(0xFFF7F9FC),
                shadowElevation = 18.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                ) {
                    // Classic 5 Desktop Title Header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(ClassicToolbarTop, ClassicToolbarBottom)))
                            .border(0.5.dp, ClassicBorder)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(ClassicActiveBorder),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "AFS",
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = Color.White
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "AFS Math Lab — Choose Workspace",
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                                color = ClassicTextPrimary
                            )
                            Text(
                                text = "You can switch anytime in Options or Preferences without losing work.",
                                fontFamily = InterFontFamily,
                                fontSize = 11.sp,
                                color = ClassicTextSecondary
                            )
                        }
                    }

                    // Mode Cards (side-by-side in wide/landscape, stacked in portrait)
                    if (isWide) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            ModeOptionCard(
                                title = "Computer View",
                                badge = "Locks Landscape",
                                description = "16:10 Classic 5 desktop monitor on the left with docked PC keyboard & virtual mouse trackpad on the right.",
                                isComputer = true,
                                onClick = { onSelectMode(WorkspaceViewMode.COMPUTER_VIEW) },
                                modifier = Modifier.weight(1f).testTag("launch_choose_computer_view")
                            )
                            ModeOptionCard(
                                title = "Mobile View",
                                badge = "Auto-Rotate",
                                description = "Full touch workspace in portrait; automatically switches to Desktop Workstation when rotated to landscape.",
                                isComputer = false,
                                onClick = { onSelectMode(WorkspaceViewMode.MOBILE_VIEW) },
                                modifier = Modifier.weight(1f).testTag("launch_choose_mobile_view")
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            ModeOptionCard(
                                title = "Computer View",
                                badge = "Locks Landscape",
                                description = "16:10 Classic 5 desktop monitor on the left with docked PC keyboard & virtual mouse trackpad on the right.",
                                isComputer = true,
                                onClick = { onSelectMode(WorkspaceViewMode.COMPUTER_VIEW) },
                                modifier = Modifier.fillMaxWidth().testTag("launch_choose_computer_view")
                            )
                            ModeOptionCard(
                                title = "Mobile View",
                                badge = "Auto-Rotate",
                                description = "Full touch workspace in portrait; automatically switches to Desktop Workstation when rotated to landscape.",
                                isComputer = false,
                                onClick = { onSelectMode(WorkspaceViewMode.MOBILE_VIEW) },
                                modifier = Modifier.fillMaxWidth().testTag("launch_choose_mobile_view")
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeOptionCard(
    title: String,
    badge: String,
    description: String,
    isComputer: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.975f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "mode_card_press"
    )
    Surface(
        modifier = modifier
            .scale(pressScale)
            .clip(RoundedCornerShape(8.dp))
            .border(1.2.dp, if (isComputer) ClassicActiveBorder else ClassicBorderDark, RoundedCornerShape(8.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                onClick = onClick
            ),
        shape = RoundedCornerShape(8.dp),
        color = Color.White,
        shadowElevation = if (pressed) 1.dp else 3.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Miniature schematic preview
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(74.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFFEDF2F7))
                    .border(0.75.dp, Color(0xFFD0D8E2), RoundedCornerShape(6.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (isComputer) {
                    ComputerSplitMiniature()
                } else {
                    MobileRotateMiniature()
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = if (isComputer) Icons.Default.Computer else Icons.Default.Smartphone,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = ClassicActiveBorder
                )
                Text(
                    text = title,
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = ClassicTextPrimary
                )
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (isComputer) ClassicActiveFill else Color(0xFFEAEFF4))
                    .border(0.75.dp, if (isComputer) ClassicActiveBorder else ClassicBorder, RoundedCornerShape(4.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(
                    text = badge,
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 10.sp,
                    color = if (isComputer) ClassicActiveBorder else ClassicTextSecondary
                )
            }

            Text(
                text = description,
                fontFamily = InterFontFamily,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                color = ClassicTextSecondary,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun ComputerSplitMiniature() {
    Canvas(modifier = Modifier.width(128.dp).height(56.dp)) {
        val w = size.width
        val h = size.height
        // Outer landscape device frame
        drawRoundRect(Color(0xFF2B3542), Offset.Zero, Size(w, h), CornerRadius(6f, 6f))
        // Left 16:10 GeoGebra Desktop frame
        val leftW = w * 0.56f
        val leftTop = 5f
        val leftH = h - 10f
        drawRoundRect(Color.White, Offset(5f, leftTop), Size(leftW, leftH), CornerRadius(3f, 3f))
        // Desktop menu/toolbar strip
        drawRect(Color(0xFFE3E8EF), Offset(5f, leftTop), Size(leftW, 7f))
        // Algebra pane divider
        drawLine(Color(0xFFB5BFC9), Offset(5f + leftW * 0.28f, leftTop + 7f), Offset(5f + leftW * 0.28f, leftTop + leftH), 1.2f)
        // Mini coordinate axes inside graphics view
        val gx = 5f + leftW * 0.64f
        val gy = leftTop + 7f + (leftH - 7f) * 0.5f
        drawLine(Color(0xFF336699), Offset(5f + leftW * 0.30f, gy), Offset(5f + leftW - 3f, gy), 1.2f)
        drawLine(Color(0xFF336699), Offset(gx, leftTop + 9f), Offset(gx, leftTop + leftH - 3f), 1.2f)
        drawCircle(GgbFreePointBlue, 2.5f, Offset(gx + 8f, gy - 6f))

        // Right deck: Keyboard on top + Trackpad below
        val rx = 5f + leftW + 4f
        val rw = w - rx - 5f
        val kbH = (h - 13f) * 0.54f
        drawRoundRect(Color(0xFFDCE2EA), Offset(rx, leftTop), Size(rw, kbH), CornerRadius(3f, 3f))
        // Tiny keycaps
        for (r in 0..3) {
            for (c in 0..5) {
                drawRect(
                    Color.White,
                    Offset(rx + 2.5f + c * ((rw - 5f) / 6f), leftTop + 2.5f + r * ((kbH - 5f) / 4f)),
                    Size(((rw - 5f) / 6f) - 1.5f, ((kbH - 5f) / 4f) - 1.5f)
                )
            }
        }
        val tpTop = leftTop + kbH + 3f
        val tpH = h - tpTop - 5f
        drawRoundRect(Color(0xFFE8EDF3), Offset(rx, tpTop), Size(rw, tpH), CornerRadius(3f, 3f))
        drawLine(Color(0xFF9AA5B2), Offset(rx + rw / 2f, tpTop + tpH - 6f), Offset(rx + rw / 2f, tpTop + tpH), 1f)
    }
}

@Composable
private fun MobileRotateMiniature() {
    Canvas(modifier = Modifier.width(148.dp).height(58.dp)) {
        val w = size.width
        val h = size.height

        // Left: Crisp Portrait Phone
        val pw = h * 0.56f
        val ph = h * 0.92f
        val px = w * 0.04f
        val py = (h - ph) / 2f
        val pPad = pw * 0.11f
        drawRoundRect(Color(0xFF2B3542), Offset(px, py), Size(pw, ph), CornerRadius(pw * 0.18f, pw * 0.18f))
        drawRoundRect(Color.White, Offset(px + pPad, py + pPad * 1.3f), Size(pw - pPad * 2f, ph - pPad * 2.6f), CornerRadius(pw * 0.08f, pw * 0.08f))
        // Mini top bar + coordinate axes + bottom keyboard inside portrait phone
        val pScreenX = px + pPad
        val pScreenY = py + pPad * 1.3f
        val pScreenW = pw - pPad * 2f
        val pScreenH = ph - pPad * 2.6f
        drawRect(Color(0xFFE3E8EF), Offset(pScreenX, pScreenY), Size(pScreenW, pScreenH * 0.14f))
        val pAxY = pScreenY + pScreenH * 0.40f
        val pAxX = pScreenX + pScreenW * 0.50f
        drawLine(Color(0xFF336699), Offset(pScreenX + 2f, pAxY), Offset(pScreenX + pScreenW - 2f, pAxY), 1.4f)
        drawLine(Color(0xFF336699), Offset(pAxX, pScreenY + pScreenH * 0.17f), Offset(pAxX, pScreenY + pScreenH * 0.62f), 1.4f)
        drawCircle(GgbFreePointBlue, pScreenW * 0.08f, Offset(pAxX + pScreenW * 0.18f, pAxY - pScreenH * 0.10f))
        drawRect(Color(0xFFDCE2EA), Offset(pScreenX, pScreenY + pScreenH * 0.66f), Size(pScreenW, pScreenH * 0.34f))

        // Center: Clear Rotation Arc + Arrowhead
        val arcSize = h * 0.42f
        val arcLeft = px + pw + w * 0.045f
        val arcTop = (h - arcSize) / 2f
        val strokeW = (h * 0.055f).coerceAtLeast(2.2f)
        drawArc(
            color = ClassicActiveBorder,
            startAngle = -145f,
            sweepAngle = 125f,
            useCenter = false,
            topLeft = Offset(arcLeft, arcTop),
            size = Size(arcSize, arcSize),
            style = Stroke(width = strokeW)
        )
        // Arrowhead at end of arc (-20 deg, pointing down-right toward landscape phone)
        val tipX = arcLeft + arcSize * 0.97f
        val tipY = arcTop + arcSize * 0.33f
        val headLen = arcSize * 0.25f
        drawLine(ClassicActiveBorder, Offset(tipX, tipY), Offset(tipX - headLen * 0.95f, tipY - headLen * 0.25f), strokeW)
        drawLine(ClassicActiveBorder, Offset(tipX, tipY), Offset(tipX + headLen * 0.15f, tipY - headLen * 0.95f), strokeW)

        // Right: Landscape Workstation Phone (matching Computer View scale)
        val lw = w * 0.44f
        val lh = h * 0.68f
        val lx = w - lw - w * 0.04f
        val ly = (h - lh) / 2f
        val lPad = lh * 0.09f
        drawRoundRect(Color(0xFF2B3542), Offset(lx, ly), Size(lw, lh), CornerRadius(lh * 0.14f, lh * 0.14f))
        val innerX = lx + lPad
        val innerY = ly + lPad
        val innerW = lw - lPad * 2f
        val innerH = lh - lPad * 2f
        val leftDeskW = innerW * 0.56f
        drawRoundRect(Color.White, Offset(innerX, innerY), Size(leftDeskW, innerH), CornerRadius(3f, 3f))
        drawRect(Color(0xFFE3E8EF), Offset(innerX, innerY), Size(leftDeskW, innerH * 0.16f))
        drawLine(Color(0xFF336699), Offset(innerX + leftDeskW * 0.32f, innerY + innerH * 0.56f), Offset(innerX + leftDeskW - 2f, innerY + innerH * 0.56f), 1.2f)
        drawLine(Color(0xFF336699), Offset(innerX + leftDeskW * 0.66f, innerY + innerH * 0.20f), Offset(innerX + leftDeskW * 0.66f, innerY + innerH - 2f), 1.2f)

        val rightDeckX = innerX + leftDeskW + lPad * 0.7f
        val rightDeckW = innerW - leftDeskW - lPad * 0.7f
        val kbH = innerH * 0.54f
        drawRoundRect(Color(0xFFDCE2EA), Offset(rightDeckX, innerY), Size(rightDeckW, kbH), CornerRadius(2.5f, 2.5f))
        drawRoundRect(Color(0xFFE8EDF3), Offset(rightDeckX, innerY + kbH + lPad * 0.6f), Size(rightDeckW, innerH - kbH - lPad * 0.6f), CornerRadius(2.5f, 2.5f))
    }
}
