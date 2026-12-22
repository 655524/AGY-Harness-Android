package com.gmh.app.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gmh.app.data.remote.PermissionRequestEvent
import com.kyant.backdrop.Backdrop
import com.sakana.liquidglass.primitives.ApplePrimaryButton
import com.sakana.liquidglass.primitives.AppleSecondaryButton
import com.sakana.liquidglass.surface.LiquidGlassSurface
import com.sakana.liquidglass.theme.LiquidGlassTheme

@Composable
fun SafetyConfirmationDialog(
    backdrop: Backdrop,
    event: PermissionRequestEvent,
    onAllow: () -> Unit,
    onAllowAlways: () -> Unit,
    onDeny: () -> Unit
) {
    val colors = LiquidGlassTheme.colors
    val shortTitle = remember(event.title) {
        val firstLine = event.title.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        if (firstLine.isBlank()) "高危操作确认" else firstLine
    }
    val hasLongTitle = event.title.contains('\n') || event.title.length > 56
    val displayCommand = when {
        event.command.isNotBlank() -> event.command
        hasLongTitle -> event.title
        else -> ""
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDeny
            )
            .padding(horizontal = 18.dp, vertical = 32.dp),
        contentAlignment = Alignment.Center
    ) {
        LiquidGlassSurface(
            backdrop = backdrop,
            shape = RoundedCornerShape(28.dp),
            strongTint = true,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = colors.destructive
                    )
                    Text(
                        text = "安全确认：$shortTitle",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.labelPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (event.targetPath.isNotBlank()) {
                        Text(
                            text = "目标路径：${event.targetPath}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.accent
                        )
                    }
                    if (displayCommand.isNotBlank()) {
                        Text(
                            text = "待执行内容",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.labelSecondary
                        )
                        Text(
                            text = displayCommand,
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFFFD580),
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xFF0A0C0F), RoundedCornerShape(12.dp))
                                .padding(12.dp)
                        )
                    }
                    if (event.diff.isNotBlank()) {
                        Text(
                            text = "变更 Diff 预览",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.labelSecondary
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xFF0A0C0F), RoundedCornerShape(12.dp))
                                .padding(12.dp)
                        ) {
                            event.diff.lines().forEach { line ->
                                val lineColor = when {
                                    line.startsWith("+") && !line.startsWith("+++") -> Color(0xFF7EE787)
                                    line.startsWith("-") && !line.startsWith("---") -> Color(0xFFFF7B72)
                                    else -> Color(0xFF9AA3AE)
                                }
                                Text(
                                    text = line,
                                    fontFamily = FontFamily.Monospace,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = lineColor
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AppleSecondaryButton(
                        text = "拒绝",
                        icon = Icons.Rounded.Close,
                        textColor = colors.destructive,
                        onClick = onDeny,
                        modifier = Modifier.weight(1f)
                    )
                    ApplePrimaryButton(
                        text = "允许本次",
                        icon = Icons.Rounded.Check,
                        onClick = onAllow,
                        modifier = Modifier.weight(1f)
                    )
                }

                AppleSecondaryButton(
                    text = "总是允许（可在设置中重新开启）",
                    icon = Icons.Rounded.DoneAll,
                    textColor = colors.accent,
                    verticalPadding = 10.dp,
                    onClick = onAllowAlways,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
