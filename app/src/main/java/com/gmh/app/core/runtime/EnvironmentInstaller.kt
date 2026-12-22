package com.gmh.app.core.runtime

import android.content.Context
import android.system.Os
import com.gmh.app.core.proxy.ProxyConfigResolver
import com.gmh.app.core.security.SecureApiKeyStore
import com.gmh.app.core.security.WorkspacePolicyStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

data class InstallState(
    val isInstalling: Boolean = false,
    val isCompleted: Boolean = false,
    val progress: Float = 0f,
    val currentStep: String = "未初始化",
    val logs: List<String> = emptyList(),
    val error: String? = null
)

class EnvironmentInstaller(private val context: Context) {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private fun appendLog(line: String, progress: Float? = null, step: String? = null) {
        val current = _state.value
        _state.value = current.copy(
            progress = progress ?: current.progress,
            currentStep = step ?: current.currentStep,
            logs = (current.logs + line).takeLast(120)
        )
    }

    fun syncBridgeAssets() {
        val rootfsDir = ProotEnvironmentCheck.rootfsDir(context)
        if (!rootfsDir.exists()) return
        val bridgeTarget = File(rootfsDir, "opt/gmh-bridge")
        copyAssetDir("bridge", bridgeTarget)
        File(bridgeTarget, "bin/gmh-open-url").setExecutable(true, false)
    }

    suspend fun uninstallEnvironment() = withContext(Dispatchers.IO) {
        if (_state.value.isInstalling) return@withContext
        _state.value = InstallState(
            isInstalling = true,
            isCompleted = false,
            progress = 0.25f,
            currentStep = "正在卸载本地容器环境...",
            logs = listOf("[GMH] 停止运行服务并清理私有容器目录...")
        )
        runCatching {
            AgentRuntimeService.stop(context)
            val rootfsDir = ProotEnvironmentCheck.rootfsDir(context)
            if (rootfsDir.exists()) {
                rootfsDir.deleteRecursively()
            }
            val prootTmp = File(context.cacheDir, "proot-tmp")
            if (prootTmp.exists()) {
                prootTmp.deleteRecursively()
            }
            context.cacheDir.listFiles()
                ?.filter { it.name.endsWith(".tar.gz") }
                ?.forEach { it.delete() }
        }
        _state.value = InstallState(
            isInstalling = false,
            isCompleted = false,
            progress = 0f,
            currentStep = "已卸载本地环境（工作区文件已保留）",
            logs = listOf("[GMH] 本地 Linux 容器与下载缓存已彻底删除。"),
            error = null
        )
    }

    suspend fun installOrRepair(cleanReinstall: Boolean = false) = withContext(Dispatchers.IO) {
        if (_state.value.isInstalling) return@withContext
        _state.value = InstallState(
            isInstalling = true,
            progress = 0.02f,
            currentStep = "检查本地 proot 二进制...",
            logs = listOf("[GMH] 开始初始化本地 Linux 与 Antigravity CLI (Gemini 4) 环境")
        )

        try {
            val native = ProotEnvironmentCheck.inspect(context)
            if (!native.isNativeReady) {
                throw IllegalStateException("APK 内缺少 arm64-v8a proot 二进制，请确认构建完整。")
            }

            val rootfsDir = ProotEnvironmentCheck.rootfsDir(context)
            if (cleanReinstall && rootfsDir.exists()) {
                appendLog("[GMH] 清理旧版容器目录...", 0.05f, "清理旧环境")
                rootfsDir.deleteRecursively()
            }
            rootfsDir.mkdirs()

            // 1. Download & verify Ubuntu 24.04 Base arm64
            if (!File(rootfsDir, "bin/bash").exists()) {
                appendLog("[GMH] 解析 Ubuntu 24.04 Base (arm64) 官方校验清单...", 0.08f, "下载 Ubuntu 24.04 Base")
                val (ubuntuFile, ubuntuSha) = resolveChecksumEntry(
                    UBUNTU_SHA256_URL,
                    Regex("""^([a-f0-9]{64})\s+\*?(ubuntu-base-24\.04(?:\.\d+)?-base-arm64\.tar\.gz)$""")
                )
                val ubuntuTar = File(context.cacheDir, ubuntuFile)
                downloadAndVerify("$UBUNTU_BASE_DIR$ubuntuFile", ubuntuTar, ubuntuSha, 0.10f, 0.28f)
                appendLog("[GMH] 解压 Ubuntu 24.04 Base 到私有目录...", 0.30f, "解压 Ubuntu Rootfs")
                extractTarGz(ubuntuTar, rootfsDir)
                ubuntuTar.delete()
            } else {
                appendLog("[GMH] 检测到 Ubuntu Rootfs 已存在，跳过下载。", 0.35f)
            }

            // 2. Download & verify Node.js 22 LTS linux-arm64 (runs zero-dep Local Bridge)
            val nodeDir = File(rootfsDir, "opt/node")
            if (!File(nodeDir, "bin/node").exists()) {
                appendLog("[GMH] 解析 Node.js 22 LTS (linux-arm64) 官方校验清单...", 0.38f, "下载 Node.js 22 LTS")
                val (nodeFile, nodeSha) = resolveChecksumEntry(
                    NODE22_SHA256_URL,
                    Regex("""^([a-f0-9]{64})\s+(node-v22\.\d+\.\d+-linux-arm64\.tar\.gz)$""")
                )
                val nodeTar = File(context.cacheDir, nodeFile)
                downloadAndVerify("$NODE22_BASE_DIR$nodeFile", nodeTar, nodeSha, 0.40f, 0.58f)
                appendLog("[GMH] 解压 Node.js 22 到 /opt/node...", 0.60f, "解压 Node.js 22")
                nodeDir.mkdirs()
                extractTarGz(nodeTar, nodeDir, stripComponents = 1)
                nodeTar.delete()
            } else {
                appendLog("[GMH] 检测到 Node.js 22 已存在，跳过下载。", 0.62f)
            }

            // 3. Copy Local Bridge & Bootstrap scripts from APK assets
            appendLog("[GMH] 释放 Local Bridge 与初始化脚本...", 0.65f, "部署本地桥接服务")
            val bridgeTarget = File(rootfsDir, "opt/gmh-bridge")
            copyAssetDir("bridge", bridgeTarget)
            val scriptsTarget = File(rootfsDir, "opt/gmh-scripts")
            copyAssetDir("scripts", scriptsTarget)
            File(bridgeTarget, "bin/gmh-open-url").setExecutable(true, false)
            File(scriptsTarget, "bootstrap-rootfs.sh").setExecutable(true, false)

            // 4. Run bootstrap-rootfs.sh inside proot to install certs + official Antigravity CLI (agy)
            appendLog("[GMH] 在容器内安装证书并下载官方 Antigravity CLI (agy arm64)...", 0.72f, "安装 Antigravity CLI (agy)")
            val policyStore = WorkspacePolicyStore(context)
            policyStore.ensureDefaultWorkspaceExists()
            val settings = policyStore.currentSettings()
            val proxyResolver = ProxyConfigResolver(context)
            val apiKeyStore = SecureApiKeyStore(context)
            val builder = ProotCommandBuilder(context)

            val process = builder.buildProcessBuilder(
                settings = settings,
                containerCommand = listOf("/bin/bash", "/opt/gmh-scripts/bootstrap-rootfs.sh"),
                proxyResolver = proxyResolver,
                apiKeyStore = apiKeyStore
            ).redirectErrorStream(true).start()

            process.inputStream.bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    appendLog(line, 0.85f)
                }
            }

            val exitCode = process.waitFor()
            if (exitCode != 0) {
                throw IllegalStateException("容器初始化脚本退出异常 (exit=$exitCode)，请检查网络或代理设置后重试。")
            }

            _state.value = _state.value.copy(
                isInstalling = false,
                isCompleted = true,
                progress = 1.0f,
                currentStep = "环境初始化完成（Antigravity CLI 就绪）",
                error = null
            )
        } catch (t: Throwable) {
            appendLog("[GMH] 初始化失败: ${t.message}")
            _state.value = _state.value.copy(
                isInstalling = false,
                error = t.message ?: t.toString()
            )
        }
    }

    private fun resolveChecksumEntry(indexUrl: String, regex: Regex): Pair<String, String> {
        val req = Request.Builder().url(indexUrl).build()
        val body = httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("无法获取校验清单 ($indexUrl): HTTP ${resp.code}")
            resp.body?.string() ?: throw IllegalStateException("校验清单响应为空")
        }
        for (line in body.lineSequence()) {
            val match = regex.find(line.trim())
            if (match != null) {
                val sha = match.groupValues[1]
                val filename = match.groupValues[2]
                return filename to sha
            }
        }
        throw IllegalStateException("未在官方清单中匹配到 arm64 安装包: $indexUrl")
    }

    private fun downloadAndVerify(
        url: String,
        dest: File,
        expectedSha256: String,
        startProgress: Float,
        endProgress: Float
    ) {
        appendLog("[GMH] 下载: $url")
        val req = Request.Builder().url(url).build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("下载失败 ($url): HTTP ${resp.code}")
            val body = resp.body ?: throw IllegalStateException("响应体为空")
            val total = body.contentLength().coerceAtLeast(1L)
            val digest = MessageDigest.getInstance("SHA-256")
            var downloaded = 0L

            FileOutputStream(dest).use { out ->
                val buf = ByteArray(64 * 1024)
                val stream = body.byteStream()
                while (true) {
                    val read = stream.read(buf)
                    if (read <= 0) break
                    out.write(buf, 0, read)
                    digest.update(buf, 0, read)
                    downloaded += read
                    val ratio = (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                    _state.value = _state.value.copy(
                        progress = startProgress + (endProgress - startProgress) * ratio
                    )
                }
            }

            val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
            if (!actualSha.equals(expectedSha256, ignoreCase = true)) {
                dest.delete()
                throw IllegalStateException("SHA-256 校验失败: $dest")
            }
            appendLog("[GMH] SHA-256 校验通过: ${actualSha.take(16)}...")
        }
    }

    private fun extractTarGz(tarGzFile: File, destDir: File, stripComponents: Int = 0) {
        val destCanonical = destDir.canonicalFile
        FileInputStream(tarGzFile).use { fis ->
            BufferedInputStream(fis).use { bis ->
                GZIPInputStream(bis).use { gzis ->
                    TarArchiveInputStream(gzis).use { tis ->
                        var entry = tis.nextEntry
                        while (entry != null) {
                            val parts = entry.name.trimStart('/').split('/').filter { it.isNotEmpty() && it != "." }
                            if (parts.size > stripComponents) {
                                val relPath = parts.drop(stripComponents).joinToString("/")
                                val outFile = File(destCanonical, relPath)
                                if (!outFile.canonicalPath.startsWith(destCanonical.path)) {
                                    throw SecurityException("Tar 路径穿越拦截: ${entry.name}")
                                }
                                when {
                                    entry.isDirectory -> outFile.mkdirs()
                                    entry.isSymbolicLink -> {
                                        outFile.parentFile?.mkdirs()
                                        if (outFile.exists()) outFile.delete()
                                        try { Os.symlink(entry.linkName, outFile.absolutePath) } catch (_: Throwable) {}
                                    }
                                    entry.isLink -> {
                                        val linkParts = entry.linkName.trimStart('/').split('/').filter { it.isNotEmpty() && it != "." }
                                        val targetRel = linkParts.drop(stripComponents).joinToString("/")
                                        val targetFile = File(destCanonical, targetRel)
                                        outFile.parentFile?.mkdirs()
                                        if (outFile.exists()) outFile.delete()
                                        try { Os.link(targetFile.absolutePath, outFile.absolutePath) } catch (_: Throwable) {}
                                    }
                                    entry.isFile -> {
                                        outFile.parentFile?.mkdirs()
                                        FileOutputStream(outFile).use { out ->
                                            tis.copyTo(out)
                                        }
                                        if ((entry.mode and 0b001001001) != 0) {
                                            outFile.setExecutable(true, false)
                                        }
                                    }
                                }
                            }
                            entry = tis.nextEntry
                        }
                    }
                }
            }
        }
    }

    private fun copyAssetDir(assetPath: String, destDir: File) {
        val list = context.assets.list(assetPath).orEmpty()
        if (list.isEmpty()) {
            destDir.parentFile?.mkdirs()
            context.assets.open(assetPath).use { input ->
                FileOutputStream(destDir).use { output -> input.copyTo(output) }
            }
        } else {
            destDir.mkdirs()
            for (child in list) {
                copyAssetDir("$assetPath/$child", File(destDir, child))
            }
        }
    }

    companion object {
        private const val UBUNTU_BASE_DIR = "https://cdimage.ubuntu.com/ubuntu-base/releases/noble/release/"
        private const val UBUNTU_SHA256_URL = "${UBUNTU_BASE_DIR}SHA256SUMS"
        private const val NODE22_BASE_DIR = "https://nodejs.org/dist/latest-v22.x/"
        private const val NODE22_SHA256_URL = "${NODE22_BASE_DIR}SHASUMS256.txt"

        private val _state = MutableStateFlow(InstallState())
        val state: StateFlow<InstallState> = _state.asStateFlow()

        fun refreshInitialStatus(context: Context) {
            val marker = ProotEnvironmentCheck.bootstrapMarker(context)
            val isAntigravityReady = marker.exists() && runCatching {
                marker.readText().contains("antigravity-cli")
            }.getOrDefault(false)
            if (isAntigravityReady && !_state.value.isInstalling) {
                _state.value = _state.value.copy(
                    isCompleted = true,
                    progress = 1f,
                    currentStep = "环境已就绪（Antigravity CLI）"
                )
            } else if (!isAntigravityReady && !_state.value.isInstalling) {
                _state.value = _state.value.copy(
                    isCompleted = false,
                    progress = 0f,
                    currentStep = if (marker.exists()) "检测到旧版 gemini-cli，请点击升级到 Antigravity CLI" else "未初始化"
                )
            }
        }
    }
}
