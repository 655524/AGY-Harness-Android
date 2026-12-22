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
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.gmh.app.core.security.WorkspacePolicyStore
import com.gmh.app.data.remote.BridgeClient
import com.gmh.app.data.remote.WorkspaceEntry
import com.gmh.app.data.remote.WorkspaceReadResponse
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
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun WorkspaceScreen(
    policyStore: WorkspacePolicyStore,
    onShowToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = LiquidGlassTheme.colors
    val statusBarTop = LocalStableStatusBarTop.current
    val workspaceBackdrop = rememberLiquidGlassBackdrop()

    val isConnected by BridgeClient.connected.collectAsState()
    val hasAllFilesAccess = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else true

    var currentPath by remember { mutableStateOf("/workspace") }
    var entries by remember { mutableStateOf<List<WorkspaceEntry>>(emptyList()) }
    var previewFile by remember { mutableStateOf<WorkspaceReadResponse?>(null) }
    var diffText by remember { mutableStateOf<String?>(null) }

    fun loadDirectory(target: String) {
        scope.launch {
            if (isConnected) {
                BridgeClient.listWorkspace(target)
                    .onSuccess {
                        currentPath = it.path
                        entries = it.entries
                    }
                    .onFailure { onShowToast(it.message ?: "读取目录失败") }
            } else if (hasAllFilesAccess) {
                policyStore.ensureDefaultWorkspaceExists()
                val dir = policyStore.defaultWorkspaceDir
                currentPath = dir.absolutePath
                entries = dir.listFiles()?.sortedBy(File::getName)?.map {
                    WorkspaceEntry(it.name, it.absolutePath, it.isDirectory, it.length(), it.lastModified())
                }.orEmpty()
            }
        }
    }

    LaunchedEffect(isConnected, hasAllFilesAccess) {
        loadDirectory(if (isConnected) "/workspace" else policyStore.defaultWorkspaceDir.absolutePath)
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(workspaceBackdrop)
                .padding(top = statusBarTop + 12.dp, start = 16.dp, end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "隔离工作区",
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
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppleSecondaryButton(
                            text = "刷新",
                            icon = Icons.Rounded.Refresh,
                            verticalPadding = 9.dp,
                            onClick = { loadDirectory(currentPath) }
                        )
                        if (currentPath != "/workspace" && currentPath.startsWith("/workspace/")) {
                            AppleSecondaryButton(
                                text = "返回上级",
                                icon = Icons.Rounded.ArrowBack,
                                verticalPadding = 9.dp,
                                onClick = { loadDirectory(File(currentPath).parent ?: "/workspace") }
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
                }
            }

            if (entries.isEmpty()) {
                AppleSectionCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "当前目录为空（默认挂载 /storage/emulated/0/GMH_Workspace -> /workspace）。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.labelSecondary,
                        modifier = Modifier.padding(16.dp)
                    )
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
                                    loadDirectory(item.path)
                                } else if (isConnected) {
                                    scope.launch {
                                        BridgeClient.readWorkspaceFile(item.path)
                                            .onSuccess { previewFile = it }
                                            .onFailure { onShowToast(it.message ?: "无法预览") }
                                    }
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
