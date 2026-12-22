package com.gmh.app.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.QuestionAnswer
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.TextFieldValue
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
import com.gmh.app.data.remote.ModelCatalog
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
import com.sakana.liquidglass.primitives.AppleSecondaryButton
import com.sakana.liquidglass.primitives.AppleSectionCard
import com.sakana.liquidglass.primitives.LiquidPulseOrb
import com.sakana.liquidglass.surface.LiquidGlassCircleButton
import com.sakana.liquidglass.surface.LiquidGlassSurface
import com.sakana.liquidglass.theme.LiquidGlassTheme
import com.sakana.liquidglass.theme.LocalStableStatusBarTop
import com.sakana.liquidglass.theme.rememberLiquidGlassBackdrop
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
    val (selectedBaseModel, selectedTier) = remember(selectedModel) {
        ModelCatalog.parseSlug(selectedModel)
    }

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

    val clipboardManager = LocalClipboardManager.current
    var selectedMessageForAction by remember { mutableStateOf<ChatMessage?>(null) }
    var historyAnchor by remember { mutableStateOf<AnchorBoundsPx?>(null) }
    var usageAnchor by remember { mutableStateOf<AnchorBoundsPx?>(null) }
    var modelAnchor by remember { mutableStateOf<AnchorBoundsPx?>(null) }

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
                                "本地 Bridge 已连接 · ${
                                    when {
                                        authStatus.authenticated -> authStatus.email ?: authStatus.mode
                                        authStatus.checking -> "正在恢复登录状态..."
                                        else -> "未登录"
                                    }
                                }"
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
            } else if (authStatus.checking) {
                AppleSectionCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "正在恢复已保存的 Google 登录状态，请稍候...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.labelSecondary,
                        modifier = Modifier.padding(14.dp)
                    )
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
                                            .onSuccess { onShowToast("授权完成后请直接粘贴授权码提交，切勿再点登录（误点请重启服务）") }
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
                                                .onFailure { onShowToast("提交失败（若误点了登录，请先去设置重启服务）：${it.message}") }
                                        }
                                    }
                                }
                            )
                        }
                        Text(
                            text = "提示：复制授权码后请直接点「提交」，不要再点「登录 Google」；如果误点了，请前往「设置 → 重启服务」后再重新登录。",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.secondaryAccent
                        )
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
                    val isActiveStreaming = isGenerating && msg.id == messages.lastOrNull()?.id && !msg.isUser
                    ChatMessageCard(
                        message = msg,
                        isActiveStreaming = isActiveStreaming,
                        onCopyFull = {
                            clipboardManager.setText(AnnotatedString(msg.text))
                            onShowToast("已复制全文")
                        },
                        onQuoteAsk = {
                            val snippet = msg.text.trim().take(240)
                            val quoted = snippet.lines().joinToString("\n") { "> $it" }
                            inputText = "$quoted\n\n"
                            onShowToast("已引用到输入框")
                        },
                        onOpenSelectAction = { selectedMessageForAction = msg }
                    )
                }
                if (isGenerating && (messages.isEmpty() || messages.last().isUser)) {
                    item(key = "pending_thinking_indicator") {
                        AppleSectionCard(
                            cornerRadius = 20.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                LiquidPulseOrb(size = 18.dp)
                                Text(
                                    text = "Gemini 正在思考...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.labelSecondary
                                )
                            }
                        }
                    }
                }
            }
        }

        // Sibling Floating Liquid Glass Composer with Inline Model + Tier Switcher Pill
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
                // Compact Model + Effort Tier Switcher Bar inside the composer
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
                            text = ModelCatalog.formatCompactBadge(selectedModel),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.labelPrimary,
                            maxLines = 1
                        )
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "切换模型与思考档位",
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

        // 3) Anchored Liquid Glass Morph Popover: Composer Model + Effort Tier Switcher
        LiquidGlassAnchoredMorphPopover(
            visible = showModelPicker,
            anchorBounds = modelAnchor,
            backdrop = chatBackdrop,
            expandedWidth = 318.dp,
            expandedHeight = 456.dp,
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
                    text = "模型与思考档位",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = colors.labelPrimary,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                )
                ModelCatalog.families.forEach { family ->
                    val isFamilySelected = selectedBaseModel == family.baseId
                    AppleGlassRow(
                        onClick = {
                            val nextSlug = ModelCatalog.buildSlug(family.baseId, family.defaultTier)
                            showModelPicker = false
                            scope.launch {
                                policyStore.setSelectedModel(nextSlug)
                                if (isConnected) BridgeClient.updateModel(nextSlug)
                                onShowToast("已切换：${ModelCatalog.formatCompactBadge(nextSlug)}")
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (isFamilySelected) colors.accentSoftBg.copy(alpha = 0.45f) else Color.Transparent)
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = family.displayName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (isFamilySelected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isFamilySelected) colors.accent else colors.labelPrimary
                                    )
                                    Text(
                                        text = family.subtitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.labelSecondary
                                    )
                                }
                                if (isFamilySelected && family.tiers.isEmpty()) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = "已选中",
                                        tint = colors.accent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            if (family.tiers.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    family.tiers.forEach { tier ->
                                        val isTierSelected = isFamilySelected &&
                                            (selectedTier == tier.suffix || (selectedTier == null && family.defaultTier == tier.suffix))
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(
                                                    if (isTierSelected) colors.accent
                                                    else if (colors.isDark) Color.White.copy(alpha = 0.08f)
                                                    else Color.Black.copy(alpha = 0.06f)
                                                )
                                                .clickable {
                                                    val nextSlug = ModelCatalog.buildSlug(family.baseId, tier.suffix)
                                                    showModelPicker = false
                                                    scope.launch {
                                                        policyStore.setSelectedModel(nextSlug)
                                                        if (isConnected) BridgeClient.updateModel(nextSlug)
                                                        onShowToast("已切换：${ModelCatalog.formatCompactBadge(nextSlug)}")
                                                    }
                                                }
                                                .padding(vertical = 5.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = tier.label,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = if (isTierSelected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (isTierSelected) Color.White else colors.labelPrimary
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

        // 4) Free-selection & Follow-up Action Overlay for Gemini replies
        selectedMessageForAction?.let { targetMsg ->
            TextSelectionActionOverlay(
                backdrop = chatBackdrop,
                fullText = targetMsg.text,
                onCopy = { selected ->
                    clipboardManager.setText(AnnotatedString(selected))
                    selectedMessageForAction = null
                    onShowToast("已复制选中内容")
                },
                onAskAbout = { selected ->
                    val quoted = selected.trim().lines().joinToString("\n") { "> $it" }
                    inputText = "关于以下内容：\n$quoted\n\n"
                    selectedMessageForAction = null
                    onShowToast("已填入追问内容")
                },
                onExplain = { selected ->
                    val quoted = selected.trim().lines().joinToString("\n") { "> $it" }
                    selectedMessageForAction = null
                    if (isConnected) {
                        BridgeClient.sendPrompt("请详细解释以下内容：\n$quoted")
                    } else {
                        inputText = "请详细解释以下内容：\n$quoted"
                        onShowToast("服务未连接，已填入输入框")
                    }
                },
                onDismiss = { selectedMessageForAction = null }
            )
        }
    }
}

@Composable
private fun ChatMessageCard(
    message: ChatMessage,
    isActiveStreaming: Boolean = false,
    onCopyFull: () -> Unit = {},
    onQuoteAsk: () -> Unit = {},
    onOpenSelectAction: () -> Unit = {}
) {
    val colors = LiquidGlassTheme.colors
    val isThinkingLive = isActiveStreaming && message.thought.isNotBlank() && message.text.isBlank()
    var userToggledThought by remember(message.id) { mutableStateOf<Boolean?>(null) }
    val expandThought = userToggledThought ?: isThinkingLive
    var liveElapsedMs by remember(message.id) { mutableStateOf(message.thoughtDurationMs) }
    var expandTools by remember { mutableStateOf(false) }
    val thoughtScrollState = rememberScrollState()

    LaunchedEffect(isThinkingLive, message.thoughtDurationMs) {
        if (isThinkingLive) {
            val baseStart = System.currentTimeMillis() - message.thoughtDurationMs
            while (true) {
                liveElapsedMs = (System.currentTimeMillis() - baseStart).coerceAtLeast(message.thoughtDurationMs)
                delay(200)
            }
        } else {
            liveElapsedMs = message.thoughtDurationMs
        }
    }

    LaunchedEffect(message.thought.length, expandThought, isThinkingLive) {
        if (expandThought && isThinkingLive) {
            thoughtScrollState.scrollTo(thoughtScrollState.maxValue)
        }
    }

    val durationSecText = remember(liveElapsedMs) {
        if (liveElapsedMs >= 500L) String.format("%.1fs", liveElapsedMs / 1000f) else ""
    }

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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = if (message.isUser) "你" else "Gemini",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (message.isUser) colors.secondaryAccent else colors.accent
                )
                if (isThinkingLive) {
                    LiquidPulseOrb(size = 12.dp)
                }
            }

            if (message.thought.isNotBlank()) {
                val headerLabel = when {
                    isThinkingLive && durationSecText.isNotEmpty() -> "思考中 · $durationSecText"
                    isThinkingLive -> "正在思考..."
                    durationSecText.isNotEmpty() && !expandThought -> "已思考 $durationSecText（点击展开）"
                    durationSecText.isNotEmpty() -> "已思考 $durationSecText"
                    expandThought -> "思考过程"
                    else -> "思考过程（点击展开）"
                }
                AppleGlassRow(
                    onClick = { userToggledThought = !expandThought },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = if (expandThought) "▼" else "▶",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isThinkingLive) colors.accent else colors.labelSecondary
                            )
                            Text(
                                text = headerLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (isThinkingLive) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (isThinkingLive) colors.accent else colors.labelSecondary
                            )
                        }
                        AnimatedVisibility(
                            visible = expandThought,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp)
                                    .height(IntrinsicSize.Min),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(2.dp)
                                        .fillMaxHeight()
                                        .background(
                                            if (isThinkingLive) colors.accent.copy(alpha = 0.75f)
                                            else colors.labelTertiary.copy(alpha = 0.45f),
                                            RoundedCornerShape(999.dp)
                                        )
                                )
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(max = 260.dp)
                                        .verticalScroll(thoughtScrollState)
                                ) {
                                    Text(
                                        text = message.thought.trim(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.labelSecondary
                                    )
                                }
                            }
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
                    SelectionContainer {
                        Text(text = message.text, style = MaterialTheme.typography.bodyMedium, color = colors.labelPrimary)
                    }
                } else {
                    MarkdownMessageView(text = message.text)
                }
            }

            if (!message.isUser && message.text.isNotBlank() && !isActiveStreaming) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AppleSecondaryButton(
                        text = "复制",
                        icon = Icons.Rounded.ContentCopy,
                        verticalPadding = 6.dp,
                        cornerRadius = 10.dp,
                        onClick = onCopyFull
                    )
                    AppleSecondaryButton(
                        text = "引用提问",
                        icon = Icons.Rounded.FormatQuote,
                        verticalPadding = 6.dp,
                        cornerRadius = 10.dp,
                        onClick = onQuoteAsk
                    )
                    AppleSecondaryButton(
                        text = "自由选词",
                        icon = Icons.Rounded.QuestionAnswer,
                        textColor = colors.accent,
                        verticalPadding = 6.dp,
                        cornerRadius = 10.dp,
                        onClick = onOpenSelectAction
                    )
                }
            }
        }
    }
}

@Composable
private fun TextSelectionActionOverlay(
    backdrop: com.kyant.backdrop.Backdrop,
    fullText: String,
    onCopy: (String) -> Unit,
    onAskAbout: (String) -> Unit,
    onExplain: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LiquidGlassTheme.colors
    var fieldValue by remember(fullText) { mutableStateOf(TextFieldValue(fullText)) }
    val selectedText = remember(fieldValue) {
        val sel = fieldValue.selection
        if (!sel.collapsed) {
            fieldValue.text.substring(sel.min.coerceIn(0, fieldValue.text.length), sel.max.coerceIn(0, fieldValue.text.length))
        } else {
            ""
        }
    }
    val effectiveText = selectedText.ifBlank { fullText }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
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
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (selectedText.isNotBlank()) "已选中 ${selectedText.length} 字" else "长按拖动选择文字",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.labelPrimary
                    )
                    AppleSecondaryButton(
                        text = "关闭",
                        verticalPadding = 6.dp,
                        cornerRadius = 10.dp,
                        onClick = onDismiss
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(min = 120.dp, max = 340.dp)
                        .background(
                            if (colors.isDark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.04f),
                            RoundedCornerShape(16.dp)
                        )
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp)
                ) {
                    BasicTextField(
                        value = fieldValue,
                        onValueChange = { fieldValue = it.copy(text = fullText) },
                        readOnly = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.labelPrimary),
                        cursorBrush = SolidColor(colors.accent),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AppleSecondaryButton(
                        text = if (selectedText.isNotBlank()) "复制选中" else "复制全文",
                        icon = Icons.Rounded.ContentCopy,
                        verticalPadding = 10.dp,
                        onClick = { onCopy(effectiveText) },
                        modifier = Modifier.weight(1f)
                    )
                    AppleSecondaryButton(
                        text = "解释这段",
                        verticalPadding = 10.dp,
                        onClick = { onExplain(effectiveText) },
                        modifier = Modifier.weight(1f)
                    )
                }
                ApplePrimaryButton(
                    text = if (selectedText.isNotBlank()) "针对选中内容提问" else "引用全文提问",
                    icon = Icons.Rounded.QuestionAnswer,
                    verticalPadding = 10.dp,
                    onClick = { onAskAbout(effectiveText) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
