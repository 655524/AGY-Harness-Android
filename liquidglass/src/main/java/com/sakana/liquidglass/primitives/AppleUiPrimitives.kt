package com.sakana.liquidglass.primitives

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sakana.liquidglass.motion.rememberApplePressScaleState
import com.sakana.liquidglass.shape.SquircleShape
import com.sakana.liquidglass.theme.LiquidGlassTheme

/**
 * Clean Apple-style elevated G2-continuous [SquircleShape] section card container
 * with optional spring press feedback.
 */
@Composable
fun AppleSectionCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 22.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = LiquidGlassTheme.colors
    val cardBg = if (colors.isDark) Color(0xFF141518) else Color(0xFFFFFFFF)
    val cardBorder = if (colors.isDark) Color.White.copy(alpha = 0.068f) else Color.Black.copy(alpha = 0.055f)
    val shape = remember(cornerRadius) { SquircleShape(cornerRadius) }

    val interactionSource = if (onClick != null) remember { MutableInteractionSource() } else null
    val scaleState = interactionSource?.let { rememberApplePressScaleState(it, pressedScale = 0.975f) }

    Box(
        modifier = modifier
            .then(
                if (scaleState != null) {
                    Modifier.graphicsLayer {
                        val s = scaleState.value
                        scaleX = s
                        scaleY = s
                    }
                } else {
                    Modifier
                }
            )
            .clip(shape)
            .background(cardBg)
            .border(0.75.dp, cardBorder, shape)
            .then(
                if (onClick != null && interactionSource != null) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onClick,
                    )
                } else {
                    Modifier
                }
            ),
        content = content,
    )
}

/**
 * Translucent popover sub-row card matching iOS 26 Liquid Glass popover inner cells.
 */
@Composable
fun AppleGlassRow(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 13.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = LiquidGlassTheme.colors
    val glassChipBg = if (colors.isDark) Color.White.copy(alpha = 0.095f) else Color.White.copy(alpha = 0.62f)
    val glassChipBorder = if (colors.isDark) Color.White.copy(alpha = 0.085f) else Color.Black.copy(alpha = 0.06f)
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val interactionSource = if (onClick != null) remember { MutableInteractionSource() } else null
    val scaleState = interactionSource?.let { rememberApplePressScaleState(it, pressedScale = 0.97f) }

    Box(
        modifier = modifier
            .then(
                if (scaleState != null) {
                    Modifier.graphicsLayer {
                        val s = scaleState.value
                        scaleX = s
                        scaleY = s
                    }
                } else {
                    Modifier
                }
            )
            .clip(shape)
            .background(glassChipBg)
            .border(0.7.dp, glassChipBorder, shape)
            .then(
                if (onClick != null && interactionSource != null) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onClick,
                    )
                } else {
                    Modifier
                }
            ),
        content = content,
    )
}

/**
 * Apple-style tactile solid CTA pill button with spring press scale.
 */
@Composable
fun ApplePrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = LiquidGlassTheme.colors.accent,
    contentColor: Color = Color.White,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    cornerRadius: Dp = 14.dp,
    verticalPadding: Dp = 13.dp,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val scale by rememberApplePressScaleState(interactionSource, pressedScale = 0.965f)
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }

    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.52f
            }
            .clip(shape)
            .background(containerColor)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp, vertical = verticalPadding),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = contentColor, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = text,
            color = contentColor,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Apple-style translucent glass secondary button.
 */
@Composable
fun AppleSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    textColor: Color = LiquidGlassTheme.colors.labelPrimary,
    icon: ImageVector? = null,
    cornerRadius: Dp = 14.dp,
    verticalPadding: Dp = 13.dp,
) {
    val colors = LiquidGlassTheme.colors
    val bg = if (colors.isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.055f)
    val border = if (colors.isDark) Color.White.copy(alpha = 0.09f) else Color.Black.copy(alpha = 0.065f)
    val interactionSource = remember { MutableInteractionSource() }
    val scale by rememberApplePressScaleState(interactionSource, pressedScale = 0.965f)
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }

    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(bg)
            .border(0.7.dp, border, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp, vertical = verticalPadding),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = textColor, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = text,
            color = textColor,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Sleek Apple-style translucent text field built on `BasicTextField`.
 */
@Composable
fun AppleGlassTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    label: String? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else 6,
    monospace: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = LiquidGlassTheme.colors
    val bg = if (colors.isDark) Color.White.copy(alpha = 0.085f) else Color.Black.copy(alpha = 0.048f)
    val border = if (colors.isDark) Color.White.copy(alpha = 0.095f) else Color.Black.copy(alpha = 0.08f)
    val shape = RoundedCornerShape(13.dp)

    Column(modifier = modifier) {
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                color = colors.labelSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(start = 2.dp, bottom = 5.dp),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(bg)
                .border(0.7.dp, border, shape)
                .padding(horizontal = 12.dp, vertical = if (singleLine) 11.dp else 10.dp),
            verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
        ) {
            Box(modifier = Modifier.weight(1f)) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        color = colors.labelTertiary,
                        fontSize = if (monospace) 12.5.sp else 14.sp,
                        fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default,
                        maxLines = if (singleLine) 1 else 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = singleLine,
                    minLines = minLines,
                    maxLines = maxLines,
                    keyboardOptions = keyboardOptions,
                    visualTransformation = visualTransformation,
                    textStyle = TextStyle(
                        color = colors.labelPrimary,
                        fontSize = if (monospace) 12.5.sp else 14.sp,
                        fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default,
                        lineHeight = if (monospace) 18.sp else 20.sp,
                    ),
                    cursorBrush = SolidColor(colors.accent),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (trailing != null) {
                Spacer(Modifier.width(6.dp))
                trailing()
            }
        }
    }
}

/**
 * Navigation / action row inside glass popovers or settings sections.
 */
@Composable
fun AppleActionNavRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    trailingText: String? = null,
    iconTint: Color = LiquidGlassTheme.colors.accent,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LiquidGlassTheme.colors
    AppleGlassRow(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 13.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(icon, null, tint = iconTint, modifier = Modifier.size(19.dp))
                Column {
                    Text(title, color = colors.labelPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            color = colors.labelSecondary,
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!trailingText.isNullOrBlank()) {
                    Text(trailingText, color = colors.labelSecondary, fontSize = 12.5.sp)
                    Spacer(Modifier.width(4.dp))
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = colors.labelTertiary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/**
 * Toggle switch row inside a translucent [AppleGlassRow].
 */
@Composable
fun AppleSwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    accentColor: Color = LiquidGlassTheme.colors.accent,
    modifier: Modifier = Modifier,
) {
    val colors = LiquidGlassTheme.colors
    AppleGlassRow(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 13.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(title, color = colors.labelPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                if (!subtitle.isNullOrBlank()) {
                    Text(subtitle, color = colors.labelSecondary, fontSize = 11.sp, lineHeight = 15.sp)
                }
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = accentColor,
                ),
            )
        }
    }
}

/**
 * Tactile selectable capsule chip pill.
 */
@Composable
fun AppleSelectablePill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    accentColor: Color = LiquidGlassTheme.colors.accent,
    modifier: Modifier = Modifier,
) {
    val colors = LiquidGlassTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val scale by rememberApplePressScaleState(interactionSource, pressedScale = 0.94f)
    val bg = if (selected) accentColor else if (colors.isDark) Color.White.copy(alpha = 0.09f) else Color.Black.copy(alpha = 0.055f)
    val fg = if (selected) Color.White else colors.labelPrimary

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(bg)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = fg,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

/**
 * Vertical rolling odometer counter text animation.
 */
@Composable
fun AnimatedCounterText(
    count: Int,
    modifier: Modifier = Modifier,
    prefix: String = "",
    suffix: String = "",
    style: TextStyle = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Bold),
    color: Color = LiquidGlassTheme.colors.labelPrimary,
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        if (prefix.isNotEmpty()) {
            Text(text = prefix, style = style, color = color)
        }
        AnimatedContent(
            targetState = count,
            transitionSpec = {
                if (targetState > initialState) {
                    (slideInVertically { it / 2 } + fadeIn()) togetherWith
                        (slideOutVertically { -it / 2 } + fadeOut())
                } else {
                    (slideInVertically { -it / 2 } + fadeIn()) togetherWith
                        (slideOutVertically { it / 2 } + fadeOut())
                }.using(SizeTransform(clip = false))
            },
            label = "rolling_number",
        ) { target ->
            Text(text = target.toString(), style = style, color = color)
        }
        if (suffix.isNotEmpty()) {
            Text(text = suffix, style = style, color = color)
        }
    }
}

/**
 * Rotating & breathing dual-tone luminous orb indicator (generalized from AI-Timetable's `AiThinkingOrb`).
 */
@Composable
fun LiquidPulseOrb(
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    primaryColor: Color = LiquidGlassTheme.colors.accent,
    secondaryColor: Color = LiquidGlassTheme.colors.secondaryAccent,
    highlightColor: Color = Color(0xFF83D0DA),
) {
    val infinite = rememberInfiniteTransition(label = "liquid_pulse_orb")
    val angle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1600, easing = LinearEasing)),
        label = "orb_rot",
    )
    val pulse by infinite.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "orb_pulse",
    )

    Canvas(modifier = modifier.size(size)) {
        val r = (this.size.minDimension / 2f) * pulse
        rotate(angle) {
            drawCircle(
                brush = Brush.sweepGradient(listOf(primaryColor, secondaryColor, highlightColor, primaryColor)),
                radius = r * 0.90f,
                style = Stroke(width = this.size.minDimension * 0.15f),
            )
            drawCircle(
                brush = Brush.radialGradient(listOf(secondaryColor.copy(alpha = 0.5f), Color.Transparent)),
                radius = r * 0.65f,
            )
        }
    }
}
