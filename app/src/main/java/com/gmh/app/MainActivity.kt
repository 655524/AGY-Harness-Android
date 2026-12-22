package com.gmh.app

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.core.content.ContextCompat
import com.gmh.app.core.runtime.AgentRuntimeService
import com.gmh.app.core.runtime.EnvironmentInstaller
import com.gmh.app.core.security.WorkspacePolicyStore
import com.gmh.app.data.remote.BridgeClient
import com.gmh.app.ui.chat.ChatScreen
import com.gmh.app.ui.chat.SafetyConfirmationDialog
import com.gmh.app.ui.settings.SettingsScreen
import com.gmh.app.ui.terminal.TerminalScreen
import com.gmh.app.ui.theme.GeminiHarnessTheme
import com.gmh.app.ui.theme.ThemeMode
import com.gmh.app.ui.workspace.WorkspaceScreen
import com.kyant.backdrop.backdrops.layerBackdrop
import com.sakana.liquidglass.navigation.GlassNavItem
import com.sakana.liquidglass.navigation.LiquidGlassBottomNavBar
import com.sakana.liquidglass.navigation.TopProgressiveBlurEdge
import com.sakana.liquidglass.surface.LiquidGlassToastHost
import com.sakana.liquidglass.theme.LiquidGlassTheme
import com.sakana.liquidglass.theme.rememberLiquidGlassBackdrop
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        EnvironmentInstaller.refreshInitialStatus(applicationContext)
        BridgeClient.init(applicationContext)
        if (EnvironmentInstaller.state.value.isCompleted && !AgentRuntimeService.state.value.isRunning) {
            runCatching { AgentRuntimeService.start(applicationContext) }
        }

        setContent {
            var themeMode by remember { mutableStateOf(ThemeMode.SYSTEM) }

            LaunchedEffect(Unit) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }

            GeminiHarnessTheme(themeMode = themeMode) {
                GmhLiquidGlassRoot(
                    themeMode = themeMode,
                    onThemeModeChange = { themeMode = it },
                    onLaunchCustomTab = { url -> openChromeCustomTab(url) }
                )
            }
        }
    }

    private fun openChromeCustomTab(url: String) {
        val customTabsIntent = CustomTabsIntent.Builder()
            .setShowTitle(true)
            .build()
        customTabsIntent.launchUrl(this, Uri.parse(url))
    }
}

@Composable
private fun GmhLiquidGlassRoot(
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit,
    onLaunchCustomTab: (String) -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val shellBackdrop = rememberLiquidGlassBackdrop()
    val runtimeState by AgentRuntimeService.state.collectAsState()
    val pendingPermission by BridgeClient.pendingPermission.collectAsState()
    val policyStore = remember { WorkspacePolicyStore(context.applicationContext) }
    val rootScope = rememberCoroutineScope()

    val imeVisible = WindowInsets.ime.getBottom(density) > WindowInsets.navigationBars.getBottom(density)

    var selectedTab by remember { mutableIntStateOf(0) }
    var toastMessage by remember { mutableStateOf<String?>(null) }

    val navItems = remember {
        listOf(
            GlassNavItem("chat", "对话", Icons.Outlined.ChatBubbleOutline, Icons.Rounded.ChatBubble),
            GlassNavItem("workspace", "工作区", Icons.Outlined.FolderOpen, Icons.Rounded.Folder),
            GlassNavItem("terminal", "终端", Icons.Outlined.Terminal, Icons.Rounded.Terminal),
            GlassNavItem("settings", "设置", Icons.Outlined.Settings, Icons.Rounded.Settings)
        )
    }

    LaunchedEffect(Unit) {
        BridgeClient.oauthOpenUrl.collect { url ->
            onLaunchCustomTab(url)
        }
    }

    LaunchedEffect(Unit) {
        BridgeClient.errorEvents.collect { msg ->
            toastMessage = msg
        }
    }

    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            delay(2600)
            toastMessage = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(LiquidGlassTheme.colors.background)
    ) {
        // 1) Main content layer captured by layerBackdrop for real-time AGSL Liquid Glass refraction.
        //    CRITICAL: Child screens must NEVER call drawBackdrop(shellBackdrop) inside this subtree!
        Box(
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(shellBackdrop)
        ) {
            when (selectedTab) {
                0 -> ChatScreen(
                    runtimeState = runtimeState,
                    policyStore = policyStore,
                    onShowToast = { toastMessage = it }
                )
                1 -> WorkspaceScreen(
                    policyStore = policyStore,
                    onShowToast = { toastMessage = it }
                )
                2 -> TerminalScreen(runtimeState = runtimeState)
                3 -> SettingsScreen(
                    runtimeState = runtimeState,
                    policyStore = policyStore,
                    themeMode = themeMode,
                    onThemeModeChange = onThemeModeChange,
                    onShowToast = { toastMessage = it }
                )
            }
        }

        // 2) Top status-bar progressive blur edge (sibling of layerBackdrop)
        TopProgressiveBlurEdge(
            backdrop = shellBackdrop,
            modifier = Modifier.align(Alignment.TopCenter)
        )

        // 3) Floating draggable Liquid Glass bottom navigation bar (auto-hides while IME keyboard is open)
        if (!imeVisible) {
            LiquidGlassBottomNavBar(
                backdrop = shellBackdrop,
                items = navItems,
                selectedIndex = selectedTab,
                onSelect = { selectedTab = it },
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }

        // 4) Top floating Liquid Glass toast capsule (sibling of layerBackdrop)
        LiquidGlassToastHost(
            message = toastMessage,
            backdrop = shellBackdrop,
            icon = Icons.Rounded.CheckCircle
        )

        // 5) Global Liquid Glass Safety Confirmation overlay for ACP destructive tool requests
        pendingPermission?.let { req ->
            SafetyConfirmationDialog(
                backdrop = shellBackdrop,
                event = req,
                onAllow = { BridgeClient.respondPermission(req.requestId, allow = true) },
                onAllowAlways = {
                    BridgeClient.respondPermission(req.requestId, allow = true, always = true)
                    rootScope.launch {
                        policyStore.setRequireSafetyConfirmation(false)
                    }
                    toastMessage = "已设为总是允许（可在设置中重新开启）"
                },
                onDeny = { BridgeClient.respondPermission(req.requestId, allow = false) }
            )
        }
    }
}
