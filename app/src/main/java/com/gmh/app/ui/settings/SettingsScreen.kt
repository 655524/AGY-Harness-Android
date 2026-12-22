package com.gmh.app.ui.settings

import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.gmh.app.core.proxy.ProxyConfigResolver
import com.gmh.app.core.proxy.ProxySettings
import com.gmh.app.core.runtime.AgentRuntimeService
import com.gmh.app.core.runtime.EnvironmentInstaller
import com.gmh.app.core.runtime.RuntimeState
import com.gmh.app.core.security.SecureApiKeyStore
import com.gmh.app.core.security.WorkspacePolicyStore
import com.gmh.app.data.remote.BridgeClient
import com.gmh.app.ui.theme.ThemeMode
import com.sakana.liquidglass.controls.LiquidGlassSegmentedControl
import com.sakana.liquidglass.primitives.AppleGlassRow
import com.sakana.liquidglass.primitives.AppleGlassTextField
import com.sakana.liquidglass.primitives.ApplePrimaryButton
import com.sakana.liquidglass.primitives.AppleSecondaryButton
import com.sakana.liquidglass.primitives.AppleSectionCard
import com.sakana.liquidglass.primitives.AppleSwitchRow
import com.sakana.liquidglass.theme.LiquidGlassTheme
import com.sakana.liquidglass.theme.LocalStableStatusBarTop
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen(
    runtimeState: RuntimeState,
    policyStore: WorkspacePolicyStore,
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit,
    onShowToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = LiquidGlassTheme.colors
    val statusBarTop = LocalStableStatusBarTop.current

    val settings by policyStore.settingsFlow.collectAsState(initial = null)
    val authStatus by BridgeClient.authStatus.collectAsState()
    val isConnected by BridgeClient.connected.collectAsState()
    val usageState by BridgeClient.usageState.collectAsState()
    val isLoadingUsage by BridgeClient.isLoadingUsage.collectAsState()
    val apiKeyStore = remember { SecureApiKeyStore(context.applicationContext) }
    val proxyResolver = remember { ProxyConfigResolver(context) }
    val timeFormatter = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    var apiKeyInput by remember { mutableStateOf(apiKeyStore.getApiKey()) }
    var manualCallbackInput by remember { mutableStateOf("") }
    var customModelInput by remember(settings?.selectedModel) {
        mutableStateOf(settings?.selectedModel ?: "auto")
    }
    var newExtraDirInput by remember { mutableStateOf("") }
    var httpProxyInput by remember(settings?.proxySettings?.manualHttpProxy) {
        mutableStateOf(settings?.proxySettings?.manualHttpProxy ?: "")
    }
    var httpsProxyInput by remember(settings?.proxySettings?.manualHttpsProxy) {
        mutableStateOf(settings?.proxySettings?.manualHttpsProxy ?: "")
    }

    val powerManager = context.getSystemService(PowerManager::class.java)
    val isIgnoringBattery = powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true

    LaunchedEffect(isConnected, authStatus.authenticated) {
        if (isConnected && authStatus.authenticated && usageState == null && !isLoadingUsage) {
            BridgeClient.fetchUsage()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(top = statusBarTop + 12.dp, start = 16.dp, end = 16.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "设置与安全控制",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = colors.labelPrimary
        )

        // 1. Appearance (Liquid Glass Theme Mode)
        AppleSectionCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("外观主题（ALG 液态玻璃）", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = colors.labelPrimary)
                LiquidGlassSegmentedControl(
                    items = listOf("深色 OLED", "浅色", "跟随系统"),
                    selectedIndex = when (themeMode) {
                        ThemeMode.DARK -> 0
                        ThemeMode.LIGHT -> 1
                        ThemeMode.SYSTEM -> 2
                    },
                    onSelect = { idx ->
                        onThemeModeChange(
                            when (idx) {
                                0 -> ThemeMode.DARK
                                1 -> ThemeMode.LIGHT
                                else -> ThemeMode.SYSTEM
                            }
                        )
                    },
                    accentPill = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // 2. Google Account OAuth & Optional API Key
        AppleSectionCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Google 账号与认证", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = colors.labelPrimary)
                Text(
                    text = if (authStatus.authenticated) {
                        "已登录（${authStatus.mode}${authStatus.email?.let { " · $it" } ?: ""}）"
                    } else "未登录（原生运行官方 Antigravity CLI OAuth）",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.labelSecondary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ApplePrimaryButton(
                        text = "Google 登录",
                        icon = Icons.AutoMirrored.Rounded.Login,
                        enabled = isConnected,
                        verticalPadding = 10.dp,
                        onClick = {
                            scope.launch {
                                BridgeClient.triggerOAuthLogin()
                                    .onSuccess { onShowToast("正在拉起 Chrome Custom Tabs...") }
                                    .onFailure { onShowToast("登录失败：${it.message}") }
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    AppleSecondaryButton(
                        text = "退出账号",
                        icon = Icons.AutoMirrored.Rounded.Logout,
                        textColor = colors.destructive,
                        verticalPadding = 10.dp,
                        onClick = {
                            if (isConnected && authStatus.authenticated) {
                                scope.launch {
                                    BridgeClient.logout()
                                        .onSuccess { onShowToast("已退出 Google 账号") }
                                        .onFailure { onShowToast("退出失败：${it.message}") }
                                }
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                AppleGlassTextField(
                    value = manualCallbackInput,
                    onValueChange = { manualCallbackInput = it },
                    label = "Antigravity 授权码 / 回调链接",
                    placeholder = "粘贴浏览器复制的授权码（如 4/0...）或回调链接",
                    modifier = Modifier.fillMaxWidth()
                )
                AppleSecondaryButton(
                    text = "提交授权码完成登录",
                    verticalPadding = 9.dp,
                    onClick = {
                        if (isConnected && manualCallbackInput.isNotBlank()) {
                            scope.launch {
                                BridgeClient.relayManualCallback(manualCallbackInput)
                                    .onSuccess {
                                        manualCallbackInput = ""
                                        onShowToast("登录认证成功！")
                                    }
                                    .onFailure { onShowToast("回调失败：${it.message}") }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                AppleSwitchRow(
                    title = "备用 API Key 模式",
                    subtitle = "仅在无法使用个人 Google AI Pro 账号额度时开启",
                    checked = settings?.useApiKeyMode ?: false,
                    onCheckedChange = { enabled ->
                        scope.launch { policyStore.setUseApiKeyMode(enabled) }
                    }
                )
                if (settings?.useApiKeyMode == true) {
                    AppleGlassTextField(
                        value = apiKeyInput,
                        onValueChange = { apiKeyInput = it },
                        label = "GEMINI_API_KEY（EncryptedSharedPreferences 加密存储）",
                        placeholder = "AIza...",
                        modifier = Modifier.fillMaxWidth()
                    )
                    ApplePrimaryButton(
                        text = "保存 Key 并重启容器",
                        verticalPadding = 10.dp,
                        onClick = {
                            apiKeyStore.saveApiKey(apiKeyInput)
                            AgentRuntimeService.restart(context)
                            onShowToast("API Key 已加密保存并重启容器")
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // 2.5 Remaining Quota / Usage Card (agy usage)
        AppleSectionCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "模型剩余额度（agy usage）",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.labelPrimary
                    )
                    AppleSecondaryButton(
                        text = if (isLoadingUsage) "查询中..." else "刷新额度",
                        icon = Icons.Rounded.Refresh,
                        verticalPadding = 7.dp,
                        onClick = {
                            if (isConnected && !isLoadingUsage) {
                                scope.launch {
                                    BridgeClient.fetchUsage()
                                        .onSuccess {
                                            if (it.ok) onShowToast("额度已更新")
                                            else onShowToast(it.error ?: "查询失败")
                                        }
                                        .onFailure { onShowToast("查询失败：${it.message}") }
                                }
                            }
                        }
                    )
                }

                val u = usageState
                if (u == null) {
                    Text(
                        text = if (isConnected) "点击右上角「刷新额度」查询当前账号的 5 小时 / 周配额与重置时间。" else "本地 Bridge 未连接，启动服务后可查询。",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.labelSecondary
                    )
                } else if (!u.ok) {
                    Text(
                        text = u.error ?: u.raw.ifBlank { "无法获取额度（若使用 API Key 请前往 Google AI Studio 查看）" },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.destructive
                    )
                } else {
                    if (u.lines.isNotEmpty()) {
                        u.lines.forEach { line ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = line.raw,
                                    fontFamily = FontFamily.Monospace,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.labelPrimary
                                )
                                line.remainingPercent?.let { pct ->
                                    LinearProgressIndicator(
                                        progress = { (pct / 100f).coerceIn(0f, 1f) },
                                        color = if (pct < 20f) colors.destructive else colors.accent,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    } else {
                        Text(
                            text = u.raw.ifBlank { "未返回额度详情" },
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.labelSecondary
                        )
                    }
                    if (u.fetchedAtMs > 0L) {
                        Text(
                            text = "上次刷新：${timeFormatter.format(Date(u.fetchedAtMs))}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.labelTertiary
                        )
                    }
                }
            }
        }

        // 3. Gemini 4 Model Selection (Presets + Custom Model ID)
        AppleSectionCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("模型切换（Gemini 4）", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = colors.labelPrimary)
                val currentModel = settings?.selectedModel ?: "auto"
                Text(
                    text = "当前生效：$currentModel",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.accent
                )
                val presetModels = listOf("auto", "gemini-4-neon", "gemini-4-carbon", "gemini-helium")
                val selectedIdx = presetModels.indexOf(currentModel).coerceAtLeast(0)
                LiquidGlassSegmentedControl(
                    items = listOf("Auto", "4 Neon", "4 Carbon", "Helium"),
                    selectedIndex = selectedIdx,
                    onSelect = { idx ->
                        val chosen = presetModels[idx]
                        customModelInput = chosen
                        scope.launch {
                            policyStore.setSelectedModel(chosen)
                            if (isConnected) BridgeClient.updateModel(chosen)
                            onShowToast("已切换模型：$chosen")
                        }
                    },
                    accentPill = true,
                    modifier = Modifier.fillMaxWidth()
                )
                AppleGlassTextField(
                    value = customModelInput,
                    onValueChange = { customModelInput = it },
                    label = "自定义模型 ID（支持思考档位，如 gemini-4-neon-xhigh）",
                    placeholder = "gemini-4-neon / gemini-4-hydrogen / gemini-helium-xhigh",
                    modifier = Modifier.fillMaxWidth()
                )
                AppleSecondaryButton(
                    text = "应用自定义模型",
                    verticalPadding = 9.dp,
                    onClick = {
                        val trimmed = customModelInput.trim()
                        if (trimmed.isNotEmpty()) {
                            scope.launch {
                                policyStore.setSelectedModel(trimmed)
                                if (isConnected) BridgeClient.updateModel(trimmed)
                                onShowToast("已应用模型：$trimmed")
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // 4. Safety Gate & Authorized Workspace Directories
        AppleSectionCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AppleSwitchRow(
                    title = "高危操作安全确认",
                    subtitle = "删除/覆写文件或执行 Shell 命令前强制弹窗确认（默认开启）",
                    checked = settings?.requireSafetyConfirmation ?: true,
                    onCheckedChange = { enabled ->
                        scope.launch {
                            policyStore.setRequireSafetyConfirmation(enabled)
                            if (isConnected) BridgeClient.updateSafetyConfirm(enabled)
                            onShowToast(if (enabled) "已开启安全确认弹窗" else "已关闭安全确认弹窗")
                        }
                    }
                )

                Text(
                    "授权工作目录（默认仅挂载 GMH_Workspace）",
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.labelPrimary
                )
                settings?.extraAuthorizedPaths?.forEach { extra ->
                    AppleGlassRow(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(extra, style = MaterialTheme.typography.bodySmall, color = colors.labelPrimary, modifier = Modifier.weight(1f))
                            AppleSecondaryButton(
                                text = "移除",
                                textColor = colors.destructive,
                                verticalPadding = 6.dp,
                                onClick = {
                                    scope.launch {
                                        policyStore.removeAuthorizedPath(extra)
                                        AgentRuntimeService.restart(context)
                                        onShowToast("已移除授权目录并重载挂载")
                                    }
                                }
                            )
                        }
                    }
                }
                AppleGlassTextField(
                    value = newExtraDirInput,
                    onValueChange = { newExtraDirInput = it },
                    placeholder = "手动添加目录（如 /storage/emulated/0/Documents）",
                    modifier = Modifier.fillMaxWidth()
                )
                AppleSecondaryButton(
                    text = "添加并重新挂载",
                    verticalPadding = 9.dp,
                    onClick = {
                        if (newExtraDirInput.startsWith("/")) {
                            scope.launch {
                                policyStore.addAuthorizedPath(newExtraDirInput.trim())
                                newExtraDirInput = ""
                                AgentRuntimeService.restart(context)
                                onShowToast("已添加授权目录并重启容器")
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // 5. Proxy Configuration
        AppleSectionCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("网络与代理注入", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = colors.labelPrimary)
                AppleSwitchRow(
                    title = "自动读取系统/VPN 代理",
                    subtitle = "自动附加 NO_PROXY=127.0.0.1,localhost 保护本地回调",
                    checked = settings?.proxySettings?.autoDetectSystemProxy ?: true,
                    onCheckedChange = { auto ->
                        scope.launch {
                            policyStore.updateProxySettings(ProxySettings(auto, httpProxyInput, httpsProxyInput))
                        }
                    }
                )
                if (settings?.proxySettings?.autoDetectSystemProxy == true) {
                    val detected = remember { proxyResolver.detectSystemHttpProxy() }
                    Text(
                        text = if (detected.isNotEmpty()) "当前系统代理：$detected" else "未检测到系统 HTTP 代理（透明 VPN 模式无需手动填写）",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.labelSecondary
                    )
                } else {
                    AppleGlassTextField(
                        value = httpProxyInput,
                        onValueChange = { httpProxyInput = it },
                        label = "HTTP_PROXY",
                        placeholder = "http://127.0.0.1:7890",
                        modifier = Modifier.fillMaxWidth()
                    )
                    AppleGlassTextField(
                        value = httpsProxyInput,
                        onValueChange = { httpsProxyInput = it },
                        label = "HTTPS_PROXY",
                        placeholder = "http://127.0.0.1:7890",
                        modifier = Modifier.fillMaxWidth()
                    )
                    ApplePrimaryButton(
                        text = "保存代理并重启容器",
                        verticalPadding = 10.dp,
                        onClick = {
                            scope.launch {
                                policyStore.updateProxySettings(ProxySettings(false, httpProxyInput, httpsProxyInput))
                                AgentRuntimeService.restart(context)
                                onShowToast("代理环境变量已更新并重启")
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // 6. Runtime Service, Battery Keep-Alive, Repair & One-Click Uninstall
        AppleSectionCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("运行环境与后台保活", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = colors.labelPrimary)
                Text("状态：${runtimeState.statusMessage}", style = MaterialTheme.typography.bodySmall, color = colors.labelSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ApplePrimaryButton(
                        text = "重启服务",
                        icon = Icons.Rounded.RestartAlt,
                        verticalPadding = 10.dp,
                        onClick = {
                            AgentRuntimeService.restart(context)
                            onShowToast("正在重启本地容器")
                        },
                        modifier = Modifier.weight(1f)
                    )
                    AppleSecondaryButton(
                        text = "停止服务",
                        textColor = colors.destructive,
                        verticalPadding = 10.dp,
                        onClick = {
                            if (runtimeState.isRunning) {
                                AgentRuntimeService.stop(context)
                                onShowToast("服务已停止")
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppleSecondaryButton(
                        text = if (isIgnoringBattery) "已豁免省电" else "关闭省电策略",
                        icon = Icons.Rounded.BatteryChargingFull,
                        verticalPadding = 10.dp,
                        onClick = {
                            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                data = Uri.parse("package:${context.packageName}")
                            }
                            context.startActivity(intent)
                        },
                        modifier = Modifier.weight(1f)
                    )
                    AppleSecondaryButton(
                        text = "修复/重装环境",
                        icon = Icons.Rounded.Build,
                        verticalPadding = 10.dp,
                        onClick = {
                            scope.launch {
                                AgentRuntimeService.stop(context)
                                onShowToast("正在重装 Antigravity 容器环境...")
                                EnvironmentInstaller(context.applicationContext).installOrRepair(cleanReinstall = true)
                                if (EnvironmentInstaller.state.value.isCompleted) {
                                    AgentRuntimeService.start(context)
                                    onShowToast("修复完成并已启动")
                                }
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
                AppleSecondaryButton(
                    text = "一键卸载本地环境（保留设置与工作区）",
                    icon = Icons.Rounded.DeleteOutline,
                    textColor = colors.destructive,
                    verticalPadding = 10.dp,
                    onClick = {
                        scope.launch {
                            EnvironmentInstaller(context.applicationContext).uninstallEnvironment()
                            onShowToast("已彻底删除本地容器与缓存")
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
