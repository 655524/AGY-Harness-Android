package com.gmh.app.ui.chat

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gmh.app.core.runtime.AgentRuntimeService
import com.gmh.app.core.runtime.EnvironmentInstaller
import com.gmh.app.core.runtime.RuntimeState
import com.gmh.app.data.remote.BridgeClient
import com.gmh.app.data.remote.ChatMessage
import com.kyant.backdrop.backdrops.layerBackdrop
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
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ChatScreen(
    runtimeState: RuntimeState,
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

    val activeSession = remember(sessions, activeSessionId) {
        sessions.firstOrNull { it.id == activeSessionId }
    }
    val timeFormatter = remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }

    var inputText by remember { mutableStateOf("") }
    var authCodeInput by remember { mutableStateOf("") }
    var showSessionPicker by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize()) {
        // Scrollable chat content recorded into chatBackdrop for the sibling floating composer & session sheet
        Column(
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(chatBackdrop)
                .padding(
                    top = statusBarTop + 12.dp,
                    start = 16.dp,
                    end = 16.dp,
                    bottom = composerBottomPadding + 78.dp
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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Inside layerBackdrop(chatBackdrop): pass backdrop = null to prevent recursive layer draw
                    LiquidGlassCircleButton(
                        backdrop = null,
                        icon = Icons.Rounded.History,
                        contentDescription = "历史对话与额度",
                        crystalClear = true,
                        onClick = { showSessionPicker = true }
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

        // Sibling Floating Liquid Glass Composer: sits cleanly above LiquidGlassBottomNavBar and rises with IME keyboard
        LiquidGlassSurface(
            backdrop = chatBackdrop,
            shape = RoundedCornerShape(26.dp),
            crystalClear = true,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 14.dp, end = 14.dp, bottom = composerBottomPadding)
                .fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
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

        // Sibling Liquid Glass Session Switcher & Quick Quota Overlay (outside layerBackdrop(chatBackdrop))
        if (showSessionPicker) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.52f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { showSessionPicker = false }
                    )
                    .padding(
                        top = statusBarTop + 20.dp,
                        start = 16.dp,
                        end = 16.dp,
                        bottom = navBarBottom + 104.dp
                    )
            ) {
                LiquidGlassSurface(
                    backdrop = chatBackdrop,
                    shape = RoundedCornerShape(28.dp),
                    crystalClear = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(0.86f)
                        .align(Alignment.TopCenter)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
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
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                                LiquidGlassCircleButton(
                                    backdrop = null,
                                    icon = Icons.Rounded.Close,
                                    contentDescription = "关闭",
                                    onClick = { showSessionPicker = false }
                                )
                            }
                        }

                        // Compact Quota Card inside Session Sheet
                        AppleSectionCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "模型剩余额度（agy usage）",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.labelPrimary
                                    )
                                    AppleSecondaryButton(
                                        text = if (isLoadingUsage) "查询中..." else "刷新额度",
                                        icon = Icons.Rounded.Refresh,
                                        verticalPadding = 6.dp,
                                        onClick = {
                                            if (isConnected && !isLoadingUsage) {
                                                scope.launch {
                                                    BridgeClient.fetchUsage()
                                                        .onFailure { onShowToast("查询失败：${it.message}") }
                                                }
                                            }
                                        }
                                    )
                                }
                                val u = usageState
                                if (u == null) {
                                    Text(
                                        text = if (isConnected) "点击「刷新额度」实时查询当前 Google AI Pro 剩余配额。" else "请先启动本地 Bridge 服务。",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.labelSecondary
                                    )
                                } else if (!u.ok) {
                                    Text(
                                        text = u.error ?: u.raw.ifBlank { "暂无法获取额度" },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.destructive
                                    )
                                } else if (u.lines.isNotEmpty()) {
                                    u.lines.take(4).forEach { line ->
                                        Text(
                                            text = line.raw,
                                            fontFamily = FontFamily.Monospace,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.labelPrimary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        line.remainingPercent?.let { pct ->
                                            LinearProgressIndicator(
                                                progress = { (pct / 100f).coerceIn(0f, 1f) },
                                                color = if (pct < 20f) colors.destructive else colors.accent,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }
                                } else {
                                    Text(
                                        text = u.raw.ifBlank { "已连接，未返回额度条目" },
                                        fontFamily = FontFamily.Monospace,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.labelSecondary
                                    )
                                }
                            }
                        }

                        // Session List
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
