package com.gmh.app.ui.workspace

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.Settings
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.gmh.app.core.runtime.AgentRuntimeService
import com.gmh.app.core.security.WorkspacePolicyStore
import com.gmh.app.data.remote.BridgeClient
import com.gmh.app.data.remote.WorkspaceEntry
import com.gmh.app.data.remote.WorkspaceReadResponse
import com.gmh.app.data.remote.WorkspaceRoot
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.sakana.liquidglass.primitives.AppleGlassRow
import com.sakana.liquidglass.primitives.ApplePrimaryButton
import com.sakana.liquidglass.primitives.AppleSecondaryButton
import com.sakana.liquidglass.primitives.AppleSectionCard
import com.sakana.liquidglass.surface.LiquidGlassSurface
import com.sakana.liquidglass.theme.LiquidGlassTheme
import com.sakana.liquidglass.theme.LocalStableStatusBarTop
import com.sakana.liquidglass.theme.rememberLiquidGlassBackdrop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private fun checkAllFilesAccess(): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else true

@Composable
fun WorkspaceScreen(
    policyStore: WorkspacePolicyStore,
    onShowToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = context as? LifecycleOwner
    val scope = rememberCoroutineScope()
    val colors = LiquidGlassTheme.colors
    val statusBarTop = LocalStableStatusBarTop.current
    val workspaceBackdrop = rememberLiquidGlassBackdrop()

    val isConnected by BridgeClient.connected.collectAsState()
    val runtimeState by AgentRuntimeService.state.collectAsState()
    var hasAllFilesAccess by remember { mutableStateOf(checkAllFilesAccess()) }

    var roots by remember { mutableStateOf<List<WorkspaceRoot>>(emptyList()) }
    var currentPath by remember { mutableStateOf("/workspace") }
    var entries by remember { mutableStateOf<List<WorkspaceEntry>>(emptyList()) }
    var isRefreshing by remember { mutableStateOf(false) }
    var autoRemountTriggered by remember { mutableStateOf(false) }
    var previewFile by remember { mutableStateOf<WorkspaceReadResponse?>(null) }
    var diffText by remember { mutableStateOf<String?>(null) }

    fun readLocalDirectory(targetDir: File): List<WorkspaceEntry> {
        policyStore.ensureDefaultWorkspaceExists()
        return targetDir.listFiles()
            ?.sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })
            ?.map {
                WorkspaceEntry(it.name, it.absolutePath, it.isDirectory, it.length(), it.lastModified())
            }
            .orEmpty()
    }

    fun loadDirectory(target: String, showFeedback: Boolean = false) {
        scope.launch {
            isRefreshing = true
            try {
                val grantedNow = checkAllFilesAccess()
                hasAllFilesAccess = grantedNow
                if (grantedNow) {
                    withContext(Dispatchers.IO) { policyStore.ensureDefaultWorkspaceExists() }
                }

                if (isConnected) {
                    BridgeClient.fetchWorkspaceRoots().onSuccess { roots = it.roots }
                    val effectiveTarget = if (target.startsWith("/storage/") || target.startsWith("/sdcard/")) {
                        "/workspace"
                    } else {
                        target
                    }
                    BridgeClient.listWorkspace(effectiveTarget)
                        .onSuccess { resp ->
                            var resolvedEntries = resp.entries
                            currentPath = resp.path

                            // Detect stale proot bind-mount (e.g., permission granted after container started)
                            if (grantedNow && resp.path == "/workspace" && resolvedEntries.isEmpty()) {
                                val hostEntries = withContext(Dispatchers.IO) {
                                    readLocalDirectory(policyStore.defaultWorkspaceDir)
                                }
                                if (hostEntries.isNotEmpty()) {
                                    resolvedEntries = hostEntries
                                    if (!autoRemountTriggered) {
                                        autoRemountTriggered = true
                                        AgentRuntimeService.restart(context)
                                        onShowToast("检测到新文件权限尚未挂载到容器，已自动重启服务重新挂载")
                                    } else if (showFeedback) {
                                        onShowToast("已读取本地目录（共 ${hostEntries.size} 项），等待容器重挂载完成")
                                    }
                                    entries = resolvedEntries
                                    return@onSuccess
                                }
                            }

                            entries = resolvedEntries
                            if (showFeedback) {
                                onShowToast(
                                    if (resolvedEntries.isEmpty()) "已刷新：当前目录为空"
                                    else "已刷新：共 ${resolvedEntries.size} 项"
                                )
                            }
                        }
                        .onFailure { err ->
                            // Fallback to direct host read if permission is granted
                            if (grantedNow) {
                                val localDir = policyStore.defaultWorkspaceDir
                                val localEntries = withContext(Dispatchers.IO) { readLocalDirectory(localDir) }
                                currentPath = localDir.absolutePath
                                entries = localEntries
                                if (showFeedback) {
                                    onShowToast("容器读取失败，已回退本地目录（共 ${localEntries.size} 项）")
                                }
                            } else {
                                onShowToast(err.message ?: "读取目录失败")
                            }
                        }
                } else if (grantedNow) {
                    val defaultRoot = policyStore.defaultWorkspaceDir
                    val targetDir = if (target.startsWith(defaultRoot.absolutePath)) {
                        File(target)
                    } else {
                        defaultRoot
                    }
                    val localEntries = withContext(Dispatchers.IO) { readLocalDirectory(targetDir) }
                    currentPath = targetDir.absolutePath
                    entries = localEntries
                    if (showFeedback) {
                        onShowToast(
                            if (localEntries.isEmpty()) "已刷新：当前目录为空"
                            else "已刷新：共 ${localEntries.size} 项"
                        )
                    }
                } else if (showFeedback) {
                    onShowToast("请先点击「授权文件权限」以访问整机存储")
                }
            } finally {
                isRefreshing = false
            }
        }
    }

    // Re-check MANAGE_EXTERNAL_STORAGE whenever returning from system Settings
    DisposableEffect(lifecycleOwner, isConnected, runtimeState.isRunning) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val prev = hasAllFilesAccess
                val now = checkAllFilesAccess()
                hasAllFilesAccess = now
                if (!prev && now) {
                    policyStore.ensureDefaultWorkspaceExists()
                    autoRemountTriggered = true
                    if (runtimeState.isRunning || isConnected) {
                        AgentRuntimeService.restart(context)
                        onShowToast("已获取文件权限，正在重启容器重新挂载工作区...")
                    } else {
                        loadDirectory(policyStore.defaultWorkspaceDir.absolutePath, showFeedback = true)
                    }
                } else if (now) {
                    loadDirectory(currentPath, showFeedback = false)
                }
            }
        }
        lifecycleOwner?.lifecycle?.addObserver(observer)
        onDispose { lifecycleOwner?.lifecycle?.removeObserver(observer) }
    }

    LaunchedEffect(isConnected, hasAllFilesAccess) {
        if (isConnected) {
            autoRemountTriggered = false
            loadDirectory("/workspace", showFeedback = false)
        } else if (hasAllFilesAccess) {
            loadDirectory(policyStore.defaultWorkspaceDir.absolutePath, showFeedback = false)
        }
    }

    val defaultHostPath = policyStore.defaultWorkspaceDir.absolutePath
    val isAtRoot = currentPath == "/workspace" ||
        currentPath == defaultHostPath ||
        roots.any { it.path == currentPath }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(workspaceBackdrop)
                .padding(top = statusBarTop + 12.dp, start = 16.dp, end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "手机工作区",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = colors.labelPrimary
            )

            AppleSectionCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "当前路径：$currentPath",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.accent
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AppleSecondaryButton(
                            text = if (isRefreshing) "刷新中..." else "刷新",
                            icon = Icons.Rounded.Refresh,
                            verticalPadding = 9.dp,
                            onClick = { loadDirectory(currentPath, showFeedback = true) }
                        )
                        if (!isAtRoot) {
                            AppleSecondaryButton(
                                text = "返回上级",
                                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                                verticalPadding = 9.dp,
                                onClick = {
                                    val parent = File(currentPath).parent ?: "/workspace"
                                    loadDirectory(parent, showFeedback = false)
                                }
                            )
                        }
                        if (hasAllFilesAccess && (runtimeState.isRunning || isConnected)) {
                            AppleSecondaryButton(
                                text = "重新挂载",
                                icon = Icons.Rounded.RestartAlt,
                                verticalPadding = 9.dp,
                                onClick = {
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            runCatching { policyStore.ensureDefaultWorkspaceExists() }
                                        }
                                        runCatching { AgentRuntimeService.restart(context) }
                                            .onSuccess { onShowToast("正在重启容器并重新挂载整机存储...") }
                                            .onFailure { onShowToast("重启服务失败：${it.message}") }
                                    }
                                }
                            )
                        }
                        if (!hasAllFilesAccess && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            ApplePrimaryButton(
                                text = "授权文件权限",
                                verticalPadding = 9.dp,
                                onClick = {
                                    val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                                        data = Uri.parse("package:${context.packageName}")
                                    }
                                    context.startActivity(intent)
                                }
                            )
                        }
                    }

                    if (roots.size > 1) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            roots.forEach { root ->
                                val selected = currentPath == root.path || currentPath.startsWith(root.path + "/")
                                if (selected) {
                                    ApplePrimaryButton(
                                        text = root.label,
                                        verticalPadding = 7.dp,
                                        onClick = { loadDirectory(root.path, showFeedback = false) }
                                    )
                                } else {
                                    AppleSecondaryButton(
                                        text = root.label,
                                        verticalPadding = 7.dp,
                                        onClick = { loadDirectory(root.path, showFeedback = false) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (entries.isEmpty()) {
                AppleSectionCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "当前目录为空（默认挂载整机存储 /storage/emulated/0 -> /workspace）。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.labelSecondary
                        )
                        Text(
                            text = if (hasAllFilesAccess) {
                                "提示：若刚授予文件夹权限或刚在手机文件管理器放入文件，点击上方「重新挂载」即可同步到容器。"
                            } else {
                                "提示：尚未授予所有文件访问权限，请先点击上方「授权文件权限」。"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.labelTertiary
                        )
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 110.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(entries, key = { it.path }) { item ->
                        AppleGlassRow(
                            onClick = {
                                if (item.isDirectory) {
                                    loadDirectory(item.path, showFeedback = false)
                                } else if (isConnected && !item.path.startsWith("/storage/")) {
                                    scope.launch {
                                        BridgeClient.readWorkspaceFile(item.path)
                                            .onSuccess { previewFile = it }
                                            .onFailure { onShowToast(it.message ?: "无法预览") }
                                    }
                                } else {
                                    onShowToast("容器正在重挂载，请稍后再点击预览")
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = if (item.isDirectory) Icons.Rounded.Folder else Icons.Rounded.Description,
                                    contentDescription = null,
                                    tint = if (item.isDirectory) colors.accent else colors.labelSecondary
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.name, style = MaterialTheme.typography.bodyLarge, color = colors.labelPrimary)
                                    Text(
                                        text = if (item.isDirectory) "文件夹" else "${item.size} bytes",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.labelSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        previewFile?.let { fileResp ->
            LiquidGlassFilePreviewOverlay(
                backdrop = workspaceBackdrop,
                file = fileResp,
                diffText = diffText,
                onLoadDiff = {
                    scope.launch {
                        BridgeClient.fetchWorkspaceDiff(fileResp.path).onSuccess { diffText = it.diff }
                    }
                },
                onDismiss = {
                    previewFile = null
                    diffText = null
                }
            )
        }
    }
}

@Composable
private fun LiquidGlassFilePreviewOverlay(
    backdrop: Backdrop,
    file: WorkspaceReadResponse,
    diffText: String?,
    onLoadDiff: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val colors = LiquidGlassTheme.colors
    val decodedBitmap: Bitmap? = remember(file.contentBase64, file.mime) {
        val b64 = file.contentBase64 ?: return@remember null
        val bytes = Base64.decode(b64, Base64.DEFAULT)
        when {
            file.mime.startsWith("image/") -> BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            file.mime == "application/pdf" -> runCatching {
                val tmp = File(context.cacheDir, "preview_temp.pdf").apply { writeBytes(bytes) }
                ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        if (renderer.pageCount > 0) {
                            renderer.openPage(0).use { page ->
                                Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888).also { bmp ->
                                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                }
                            }
                        } else null
                    }
                }
            }.getOrNull()
            else -> null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .padding(18.dp),
        contentAlignment = Alignment.Center
    ) {
        LiquidGlassSurface(
            backdrop = backdrop,
            shape = RoundedCornerShape(28.dp),
            strongTint = true,
            modifier = Modifier
                .fillMaxWidth()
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
                Text(
                    text = File(file.path).name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.labelPrimary
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 400.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (diffText != null) {
                        Text("变更 Diff", style = MaterialTheme.typography.labelMedium, color = colors.accent)
                        Text(
                            text = diffText,
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.labelPrimary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xFF0A0C0F), RoundedCornerShape(10.dp))
                                .padding(10.dp)
                        )
                    } else if (decodedBitmap != null) {
                        Image(
                            bitmap = decodedBitmap.asImageBitmap(),
                            contentDescription = file.path,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Text(
                            text = file.content ?: "(无可预览内容)",
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.labelPrimary
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (file.mime == "text/plain" && diffText == null) {
                        AppleSecondaryButton(
                            text = "查看 Diff",
                            onClick = onLoadDiff,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    ApplePrimaryButton(
                        text = "关闭",
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
