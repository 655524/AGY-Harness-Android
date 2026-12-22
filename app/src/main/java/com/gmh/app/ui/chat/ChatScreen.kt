package com.gmh.app.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gmh.app.core.runtime.AgentRuntimeService
import com.gmh.app.core.runtime.EnvironmentInstaller
import com.gmh.app.core.runtime.RuntimeState
import com.gmh.app.core.security.WorkspacePolicyStore
import com.gmh.app.data.remote.BridgeClient
import com.gmh.app.data.remote.ChatMessage
import com.gmh.app.ui.components.UsageQuotaPanel
import com.kyant.backdrop.backdrops.layerBackdrop
import com.sakana.liquidglass.morph.LiquidGlassAnchoredMorphPopover
import com.sakana.liquidglass.motion.AnchorBoundsPx
import com.sakana.liquidglass.motion.MorphIconMotion
import com.sakana.liquidglass.motion.MorphTriggerStyle
import com.sakana.liquidglass.motion.morphTriggerVisibility
import com.sakana.liquidglass.motion.toAnchorBoundsPx
import com.sakana.liquidglass.primitives.AppleGlassRow
import com.sakana.liquidglass.primitives.AppleGlassTextField
import com.sakana.liquidglass.primitives.ApplePrimaryButton
import com.sakana.liquidglass.primitives.AppleSectionCard
import com.sakana.liquidglass.primitives.LiquidPulseOrb
import com.sakana.liquidglass.surface.LiquidGlassCircleButton
import com.sakana.liquidglass.surface.LiquidGlassSurface
import com.sakana.liquidglass.theme.LiquidGlassTheme
import com.sakana.liquidglass.theme.LocalStableStatusBarTop
import com.sakana.liquidglass.theme.rememberLiquidGlassBackdrop
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class ModelPresetOption(
    val id: String,
    val shortLabel: String,
    val title: String,
    val subtitle: String
)

private val GEMINI_4_MODELS = listOf(
    ModelPresetOption("auto", "Auto", "Auto", "由 Antigravity 自动选择最佳模型"),
    ModelPresetOption("gemini-4-neon", "4 Neon", "Gemini 4 Neon", "Google AI Pro 默认主力模型"),
    ModelPresetOption("gemini-4-neon-xhigh", "4 Neon XHigh", "Gemini 4 Neon · XHigh", "超高深度思考档位"),
    ModelPresetOption("gemini-4-carbon", "4 Carbon", "Gemini 4 Carbon", "复杂推理与工程任务"),
    ModelPresetOption("gemini-helium", "Helium", "Gemini Helium", "超快响应轻量模型"),
    ModelPresetOption("gemini-4-hydrogen", "4 Hydrogen", "Gemini 4 Hydrogen", "均衡通用模型")
)

private fun shortModelLabel(modelId: String): String {
    return GEMINI_4_MODELS.firstOrNull { it.id == modelId }?.shortLabel
        ?: modelId.removePrefix("gemini-").ifBlank { "Auto" }
}

@Composable
fun ChatScreen(
    runtimeState: RuntimeState,
    policyStore: WorkspacePolicyStore,
    onShowToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = LiquidGlassTheme.colors
    val statusBarTop = LocalStableStatusBarTop.current
    val chatBackdrop = rememberLiquidGlassBackdrop()

    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val imeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    val isImeOpen = imeBottom > navBarBottom
    // LiquidGlassBottomNavBar height is navigationBarsPadding + 14dp*2 + 64dp = navBarBottom + 92dp
    val composerBottomPadding = if (isImeOpen) imeBottom + 10.dp else navBarBottom + 100.dp

    val installState by EnvironmentInstaller.state.collectAsState()
    val messages by BridgeClient.messages.collectAsState()
    val sessions by BridgeClient.sessions.collectAsState()
    val activeSessionId by BridgeClient.activeSessionId.collectAsState()
    val isGenerating by BridgeClient.isGenerating.collectAsState()
    val isConnected by BridgeClient.connected.collectAsState()
    val authStatus by BridgeClient.authStatus.collectAsState()
    val usageState by BridgeClient.usageState.collectAsState()
    val isLoadingUsage by BridgeClient.isLoadingUsage.collectAsState()
    val contextWindow by BridgeClient.contextWindow.collectAsState()
    val policySettings by policyStore.settingsFlow.collectAsState(initial = null)
    val selectedModel = policySettings?.selectedModel ?: "auto"

    val activeSession = remember(sessions, activeSessionId) {
        sessions.firstOrNull { it.id == activeSessionId }
    }
    val timeFormatter = remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }

    var inputText by remember { mutableStateOf("") }
    var authCodeInput by remember { mutableStateOf("") }

    // Anchored Liquid Glass Morph Popover states
    var showSessionPicker by remember { mutableStateOf(false) }
    var showUsagePopover by remember { mutableStateOf(false) }
    var showModelPicker by remember { mutableStateOf(false) }

    var historyAnchor by remember { mutableStateOf<AnchorBoundsPx?>(null) }
    var usageAnchor by remember { mutableStateOf<AnchorBoundsPx?>(null) }
    var modelAnchor by remember { mutableStateOf<AnchorBoundsPx?>(null) }

    LaunchedEffect(showUsagePopover, isConnected) {
        if (showUsagePopover && isConnected && !isLoadingUsage) {
            BridgeClient.fetchUsage()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Scrollable chat content recorded into chatBackdrop for the sibling floating composer & morph popovers
        Column(
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(chatBackdrop)
                .padding(
                    top = statusBarTop + 12.dp,
                    start = 16.dp,
                    end = 16.dp,
                    bottom = composerBottomPadding + 114.dp
                )
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    LiquidPulseOrb(size = 26.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = activeSession?.title?.takeIf { it != "新对话" } ?: "Gemini Harness",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = colors.labelPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (isConnected) {
                                "本地 Bridge 已连接 · ${if (authStatus.authenticated) authStatus.email ?: authStatus.mode else "未登录"}"
                            } else runtimeState.statusMessage,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isConnected) colors.accent else colors.labelSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    // Inside layerBackdrop(chatBackdrop): pass backdrop = null to prevent recursive layer draw
                    LiquidGlassCircleButton(
                        backdrop = null,
                        icon = Icons.Rounded.DataUsage,
                        contentDescription = "上下文与剩余额度",
                        crystalClear = true,
                        modifier = Modifier
                            .onGloballyPositioned { usageAnchor = it.toAnchorBoundsPx() }
                            .morphTriggerVisibility(showUsagePopover, MorphIconMotion.GearSpin),
                        onClick = {
                            showSessionPicker = false
                            showModelPicker = false
                            showUsagePopover = true
                        }
                    )
                    LiquidGlassCircleButton(
                        backdrop = null,
                        icon = Icons.Rounded.History,
                        contentDescription = "历史对话",
                        crystalClear = true,
                        modifier = Modifier
                            .onGloballyPositioned { historyAnchor = it.toAnchorBoundsPx() }
                            .morphTriggerVisibility(showSessionPicker, MorphIconMotion.OrbPulse),
                        onClick = {
                            showUsagePopover = false
                            showModelPicker = false
                            showSessionPicker = true
                        }
                    )
                    LiquidGlassCircleButton(
                        backdrop = null,
                        icon = Icons.Rounded.Add,
                        contentDescription = "新建会话",
                        crystalClear = true,
                        onClick = {
                            if (!isGenerating) {
                                BridgeClient.createNewSession()
                                onShowToast("已开启新会话")
                            }
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Setup / Service / Auth Status Banner
            if (!installState.isCompleted) {
                AppleSectionCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            "首次启动：初始化本地运行环境",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.labelPrimary
                        )
                        Text(
                            "自动下载并校验 Ubuntu 24.04 Base + Node.js 22 LTS + 官方 Antigravity CLI（agy，支持 Gemini 4，约 350–450 MB，存于私有目录）。",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.labelSecondary
                        )
                        if (installState.isInstalling) {
                            LinearProgressIndicator(
                                progress = { installState.progress },
                                color = colors.accent,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(installState.currentStep, style = MaterialTheme.typography.labelMedium, color = colors.accent)
                            Text(
                                text = installState.logs.takeLast(5).joinToString("\n"),
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.success
                            )
                        } else {
                            installState.error?.let { err ->
                                Text("上次失败：$err", style = MaterialTheme.typography.bodySmall, color = colors.destructive)
                            }
                            ApplePrimaryButton(
                                text = "一键初始化本地环境",
                                icon = Icons.Rounded.Download,
                                onClick = {
                                    scope.launch {
                                        EnvironmentInstaller(context.applicationContext).installOrRepair(cleanReinstall = false)
                                        if (EnvironmentInstaller.state.value.isCompleted) {
                                            AgentRuntimeService.start(context)
                                            onShowToast("环境初始化完成，正在启动服务")
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            } else if (!isConnected) {
                AppleSectionCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("本地容器已就绪", style = MaterialTheme.typography.bodyMedium, color = colors.labelPrimary)
                        ApplePrimaryButton(
                            text = "启动服务",
                            icon = Icons.Rounded.PlayArrow,
                            verticalPadding = 9.dp,
                            onClick = {
                                AgentRuntimeService.start(context)
                                onShowToast("正在启动本地 Bridge")
                            }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            } else if (!authStatus.authenticated) {
                AppleSectionCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("尚未登录 Google 账号", style = MaterialTheme.typography.bodyMedium, color = colors.labelPrimary)
                            ApplePrimaryButton(
                                text = "登录 Google",
                                icon = Icons.AutoMirrored.Rounded.Login,
                                verticalPadding = 9.dp,
                                onClick = {
                                    scope.launch {
                                        BridgeClient.triggerOAuthLogin()
                                            .onSuccess { onShowToast("授权完成后请复制页面代码粘贴到下方") }
                                            .onFailure { onShowToast("启动失败：${it.message}") }
                                    }
                                }
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppleGlassTextField(
                                value = authCodeInput,
                                onValueChange = { authCodeInput = it },
                                placeholder = "粘贴浏览器复制的授权码（4/0...）",
                                modifier = Modifier.weight(1f)
                            )
                            ApplePrimaryButton(
                                text = "提交",
                                verticalPadding = 10.dp,
                                onClick = {
                                    val code = authCodeInput.trim()
                                    if (code.isNotEmpty()) {
                                        scope.launch {
                                            BridgeClient.relayManualCallback(code)
                                                .onSuccess {
                                                    authCodeInput = ""
                                                    onShowToast("Google 登录成功！")
                                                }
                                                .onFailure { onShowToast("提交失败：${it.message}") }
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(messages, key = { it.id }) { msg ->
                    ChatMessageCard(message = msg)
                }
            }
        }

        // Sibling Floating Liquid Glass Composer with Inline Model Switcher Pill
        LiquidGlassSurface(
            backdrop = chatBackdrop,
            shape = RoundedCornerShape(26.dp),
            crystalClear = true,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 14.dp, end = 14.dp, bottom = composerBottomPadding)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Compact Model Switcher Bar inside the composer
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .onGloballyPositioned { modelAnchor = it.toAnchorBoundsPx() }
                            .morphTriggerVisibility(showModelPicker, MorphIconMotion.PillPress)
                            .clip(RoundedCornerShape(999.dp))
                            .background(colors.accentSoftBg.copy(alpha = if (colors.isDark) 0.55f else 0.72f))
                            .border(
                                width = 0.7.dp,
                                color = colors.accent.copy(alpha = 0.35f),
                                shape = RoundedCornerShape(999.dp)
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {
                                    showUsagePopover = false
                                    showSessionPicker = false
                                    showModelPicker = true
                                }
                            )
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = shortModelLabel(selectedModel),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.labelPrimary,
                            maxLines = 1
                        )
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "切换模型",
                            tint = colors.labelSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                    }

                    Text(
                        text = "${contextWindow.usedPercent}% ctx",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.labelTertiary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {
                                    showSessionPicker = false
                                    showModelPicker = false
                                    showUsagePopover = true
                                }
                            )
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }

                // Input Field + Send/Stop Button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AppleGlassTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        placeholder = "让 Gemini 在工作区读写文件或执行任务...",
                        singleLine = false,
                        maxLines = 4,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    if (isGenerating) {
                        LiquidGlassCircleButton(
                            backdrop = null,
                            icon = Icons.Rounded.Stop,
                            contentDescription = "停止",
                            iconTint = colors.destructive,
                            onClick = { BridgeClient.cancelPrompt() }
                        )
                    } else {
                        LiquidGlassCircleButton(
                            backdrop = null,
                            icon = Icons.Rounded.ArrowUpward,
                            contentDescription = "发送",
                            iconTint = if (isConnected && inputText.isNotBlank()) colors.accent else colors.labelTertiary,
                            onClick = {
                                if (isConnected && inputText.isNotBlank()) {
                                    BridgeClient.sendPrompt(inputText)
                                    inputText = ""
                                }
                            }
                        )
                    }
                }
            }
        }

        // 1) Anchored Liquid Glass Morph Popover: Context Window + Usage Quota
        LiquidGlassAnchoredMorphPopover(
            visible = showUsagePopover,
            anchorBounds = usageAnchor,
            backdrop = chatBackdrop,
            expandedWidth = 336.dp,
            expandedHeight = 450.dp,
            expandedCornerRadius = 26.dp,
            scrimAlphaBoost = true,
            triggerStyle = MorphTriggerStyle.CircleGlass,
            onDismiss = { showUsagePopover = false }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp)
            ) {
                UsageQuotaPanel(
                    contextWindow = contextWindow,
                    usageState = usageState,
                    isConnected = isConnected,
                    isLoadingUsage = isLoadingUsage,
                    onRefreshUsage = {
                        scope.launch {
                            BridgeClient.fetchUsage()
                                .onFailure { onShowToast("查询失败：${it.message}") }
                        }
                    }
                )
            }
        }

        // 2) Anchored Liquid Glass Morph Popover: Multi-Session History Switcher
        LiquidGlassAnchoredMorphPopover(
            visible = showSessionPicker,
            anchorBounds = historyAnchor,
            backdrop = chatBackdrop,
            expandedWidth = 336.dp,
            expandedHeight = 460.dp,
            expandedCornerRadius = 26.dp,
            scrimAlphaBoost = true,
            triggerStyle = MorphTriggerStyle.CircleGlass,
            onDismiss = { showSessionPicker = false }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "历史对话（${sessions.size}）",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.labelPrimary
                    )
                    ApplePrimaryButton(
                        text = "新建",
                        icon = Icons.Rounded.Add,
                        verticalPadding = 7.dp,
                        onClick = {
                            if (!isGenerating) {
                                BridgeClient.createNewSession()
                                showSessionPicker = false
                                onShowToast("已开启新会话")
                            }
                        }
                    )
                }

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(sessions, key = { it.id }) { session ->
                        val isCurrent = session.id == activeSessionId
                        AppleGlassRow(
                            onClick = {
                                if (!isGenerating) {
                                    BridgeClient.selectSession(session.id)
                                    showSessionPicker = false
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(if (isCurrent) colors.accentSoftBg.copy(alpha = 0.55f) else Color.Transparent)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = session.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isCurrent) colors.accent else colors.labelPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${session.messages.size} 条消息 · ${timeFormatter.format(Date(session.updatedAtMs))}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.labelSecondary
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        BridgeClient.deleteSession(session.id)
                                        onShowToast("已删除会话")
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "删除会话",
                                        tint = colors.destructive
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3) Anchored Liquid Glass Morph Popover: Composer Model Switcher
        LiquidGlassAnchoredMorphPopover(
            visible = showModelPicker,
            anchorBounds = modelAnchor,
            backdrop = chatBackdrop,
            expandedWidth = 286.dp,
            expandedHeight = 352.dp,
            expandedCornerRadius = 24.dp,
            scrimAlphaBoost = true,
            triggerStyle = MorphTriggerStyle.PillCapsule,
            onDismiss = { showModelPicker = false }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "切换模型（Gemini 4）",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = colors.labelPrimary,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                )
                GEMINI_4_MODELS.forEach { option ->
                    val isSelected = selectedModel == option.id
                    AppleGlassRow(
                        onClick = {
                            showModelPicker = false
                            scope.launch {
                                policyStore.setSelectedModel(option.id)
                                if (isConnected) BridgeClient.updateModel(option.id)
                                onShowToast("已切换模型：${option.title}")
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (isSelected) colors.accentSoftBg.copy(alpha = 0.55f) else Color.Transparent)
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = option.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) colors.accent else colors.labelPrimary
                                )
                                Text(
                                    text = option.subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.labelSecondary
                                )
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "已选中",
                                    tint = colors.accent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatMessageCard(message: ChatMessage) {
    val colors = LiquidGlassTheme.colors
    var expandThought by remember { mutableStateOf(false) }
    var expandTools by remember { mutableStateOf(false) }

    AppleSectionCard(
        cornerRadius = 20.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(if (message.isUser) colors.accentSoftBg.copy(alpha = 0.45f) else Color.Transparent)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = if (message.isUser) "你" else "Gemini",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (message.isUser) colors.secondaryAccent else colors.accent
            )

            if (message.thought.isNotBlank()) {
                AppleGlassRow(
                    onClick = { expandThought = !expandThought },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = if (expandThought) "▼ 思考过程" else "▶ 思考过程（点击展开）",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.labelSecondary
                        )
                        if (expandThought) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = message.thought,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.labelSecondary
                            )
                        }
                    }
                }
            }

            if (message.toolCalls.isNotEmpty()) {
                AppleGlassRow(
                    onClick = { expandTools = !expandTools },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (expandTools) "▼ 工具调用 (${message.toolCalls.size})" else "▶ 工具调用 (${message.toolCalls.size} 项)",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.accent
                        )
                        if (expandTools) {
                            message.toolCalls.forEach { tc ->
                                Text(
                                    text = "[${tc.status}] ${tc.title} ${tc.detail.take(120)}",
                                    fontFamily = FontFamily.Monospace,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.labelSecondary
                                )
                            }
                        }
                    }
                }
            }

            if (message.text.isNotBlank()) {
                if (message.isUser) {
                    Text(text = message.text, style = MaterialTheme.typography.bodyMedium, color = colors.labelPrimary)
                } else {
                    MarkdownMessageView(text = message.text)
                }
            }
        }
    }
}
