package com.gmh.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gmh.app.data.remote.ContextWindowStats
import com.gmh.app.data.remote.UsageResponse
import com.sakana.liquidglass.theme.LiquidGlassTheme
import java.util.Locale

@Composable
fun UsageQuotaPanel(
    contextWindow: ContextWindowStats,
    usageState: UsageResponse?,
    isConnected: Boolean,
    isLoadingUsage: Boolean,
    onRefreshUsage: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LiquidGlassTheme.colors
    val isDark = colors.isDark
    val trackColor = if (isDark) Color.White.copy(alpha = 0.13f) else Color.Black.copy(alpha = 0.10f)
    val instDotColor = if (isDark) Color(0xFFD5D5DC) else Color(0xFF3A3A40)
    val convDotColor = if (isDark) Color(0xFF7B7B84) else Color(0xFF8A8A94)
    val freeRingColor = if (isDark) Color(0xFF5A5A62) else Color(0xFFB4B4BE)

    val spinTransition = rememberInfiniteTransition(label = "usage_refresh_spin")
    val spinAngle by spinTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "usage_refresh_angle"
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // --- Section 1: Context Window ---
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Context Window",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.labelSecondary
                )
                if (contextWindow.isEstimated) {
                    Text(
                        text = "实时估算",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.labelTertiary
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Text(
                    text = "${contextWindow.usedPercent}% used",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.labelPrimary
                )
                Text(
                    text = "${formatTokenCount(contextWindow.usedTokens)} of ${formatTokenCount(contextWindow.totalLimit)} tokens",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.labelSecondary
                )
            }

            // Multi-segment horizontal bar
            val totalF = contextWindow.totalLimit.coerceAtLeast(1).toFloat()
            val instFrac = (contextWindow.instructionsTokens / totalF).coerceIn(0f, 1f)
            val convFrac = (contextWindow.conversationTokens / totalF).coerceIn(0f, 1f - instFrac)
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape(999.dp))
            ) {
                val r = CornerRadius(size.height / 2f, size.height / 2f)
                drawRoundRect(color = trackColor, size = size, cornerRadius = r)
                val instW = (size.width * instFrac).coerceAtLeast(if (contextWindow.instructionsTokens > 0) 6.dp.toPx() else 0f)
                val convW = (size.width * convFrac).coerceAtLeast(if (contextWindow.conversationTokens > 0) 4.dp.toPx() else 0f)
                if (convW > 0f) {
                    drawRoundRect(
                        color = convDotColor,
                        topLeft = Offset(0f, 0f),
                        size = Size((instW + convW).coerceAtMost(size.width), size.height),
                        cornerRadius = r
                    )
                }
                if (instW > 0f) {
                    drawRoundRect(
                        color = instDotColor,
                        topLeft = Offset(0f, 0f),
                        size = Size(instW.coerceAtMost(size.width), size.height),
                        cornerRadius = r
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            ContextLegendRow(
                label = "Instructions and tools",
                value = formatTokenCount(contextWindow.instructionsTokens),
                dotColor = instDotColor,
                hollow = false
            )
            ContextLegendRow(
                label = "Conversation",
                value = formatTokenCount(contextWindow.conversationTokens),
                dotColor = convDotColor,
                hollow = false
            )
            ContextLegendRow(
                label = "Free",
                value = formatTokenCount(contextWindow.freeTokens),
                dotColor = freeRingColor,
                hollow = true
            )
        }

        HorizontalDivider(
            thickness = 0.7.dp,
            color = if (isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.08f)
        )

        // --- Section 2: Usage (Grouped Model Quotas + Circular Rings) ---
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Usage",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.labelSecondary
                )
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable(
                            enabled = isConnected && !isLoadingUsage,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onRefreshUsage
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "刷新剩余额度",
                        tint = if (isConnected) colors.labelSecondary else colors.labelTertiary,
                        modifier = Modifier
                            .size(18.dp)
                            .graphicsLayer {
                                rotationZ = if (isLoadingUsage) spinAngle else 0f
                            }
                    )
                }
            }

            when {
                usageState == null -> {
                    Text(
                        text = when {
                            isLoadingUsage -> "正在查询账号额度..."
                            isConnected -> "点击右侧刷新按钮查询剩余额度"
                            else -> "请先启动本地 Bridge 服务。"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.labelSecondary
                    )
                }
                !usageState.ok -> {
                    Text(
                        text = usageState.error ?: usageState.raw.ifBlank { "暂无法获取额度（API Key 模式请前往 Google AI Studio 查看）" },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.destructive
                    )
                }
                usageState.groups.isNotEmpty() -> {
                    usageState.groups.forEach { group ->
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = group.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.labelPrimary
                            )
                            group.limits.forEach { limit ->
                                QuotaLimitRow(
                                    label = limit.label,
                                    resetText = limit.resetText,
                                    remainingPercent = limit.remainingPercent,
                                    trackColor = trackColor
                                )
                            }
                        }
                    }
                }
                usageState.lines.isNotEmpty() -> {
                    usageState.lines.forEach { line ->
                        QuotaLimitRow(
                            label = line.label,
                            resetText = "",
                            remainingPercent = line.remainingPercent,
                            trackColor = trackColor,
                            rawFallback = if (line.remainingPercent == null) line.raw else null
                        )
                    }
                }
                else -> {
                    Text(
                        text = usageState.raw.ifBlank { "未返回额度条目" },
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.labelSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun ContextLegendRow(
    label: String,
    value: String,
    dotColor: Color,
    hollow: Boolean
) {
    val colors = LiquidGlassTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Canvas(modifier = Modifier.size(9.dp)) {
                val r = size.minDimension / 2f
                if (hollow) {
                    drawCircle(
                        color = dotColor,
                        radius = r - 0.8.dp.toPx(),
                        style = Stroke(width = 1.4.dp.toPx())
                    )
                } else {
                    drawCircle(color = dotColor, radius = r)
                }
            }
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.labelPrimary
            )
        }
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = colors.labelPrimary
        )
    }
}

@Composable
private fun QuotaLimitRow(
    label: String,
    resetText: String,
    remainingPercent: Float?,
    trackColor: Color,
    rawFallback: String? = null
) {
    val colors = LiquidGlassTheme.colors
    val pct = remainingPercent?.toInt()?.coerceIn(0, 100)
    val ringColor = when {
        pct == null -> colors.accent
        pct <= 10 -> Color(0xFFFF453A)
        pct <= 25 -> Color(0xFFF5A623)
        else -> Color(0xFF4CAF50)
    }
    val pctTextColor = when {
        pct == null -> colors.labelSecondary
        pct <= 10 -> Color(0xFFFF453A)
        pct <= 25 -> Color(0xFFF5C242)
        else -> colors.labelSecondary
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = rawFallback ?: label,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.labelSecondary
            )
            if (resetText.isNotBlank()) {
                Text(
                    text = resetText,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.labelTertiary,
                    fontSize = 12.sp
                )
            }
        }
        if (pct != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "${pct}% left",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (pct <= 25) FontWeight.SemiBold else FontWeight.Medium,
                    color = pctTextColor
                )
                Canvas(modifier = Modifier.size(22.dp)) {
                    val strokePx = 2.6.dp.toPx()
                    val inset = strokePx / 2f
                    val arcSize = Size(size.width - strokePx, size.height - strokePx)
                    drawArc(
                        color = trackColor,
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = Stroke(width = strokePx)
                    )
                    if (pct > 0) {
                        drawArc(
                            color = ringColor,
                            startAngle = -90f,
                            sweepAngle = 360f * (pct / 100f),
                            useCenter = false,
                            topLeft = Offset(inset, inset),
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round)
                        )
                    }
                }
            }
        }
    }
}

fun formatTokenCount(tokens: Int): String {
    return when {
        tokens >= 1_000_000 -> String.format(Locale.US, "%.1fM", tokens / 1_000_000f)
        tokens >= 10_000 -> String.format(Locale.US, "%.1fK", tokens / 1_000f)
        tokens >= 1_000 -> String.format(Locale.US, "%.1fK", tokens / 1_000f)
        else -> tokens.toString()
    }
}
