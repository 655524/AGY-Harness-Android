package com.gmh.app.core.runtime

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.gmh.app.MainActivity
import com.gmh.app.R
import com.gmh.app.core.proxy.ProxyConfigResolver
import com.gmh.app.core.security.SecureApiKeyStore
import com.gmh.app.core.security.SessionTokenManager
import com.gmh.app.core.security.WorkspacePolicyStore
import com.gmh.app.data.remote.BridgeClient
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import java.io.File
import java.net.ServerSocket

data class RuntimeState(
    val isRunning: Boolean = false,
    val isBridgeReady: Boolean = false,
    val statusMessage: String = "未启动",
    val bridgePort: Int? = null,
    val prootLogs: List<String> = emptyList()
)

class AgentRuntimeService : Service() {

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        appendProotLog("[GMH] 后台协程异常: ${throwable.message}")
    }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)
    private val lifecycleMutex = Mutex()
    @Volatile
    private var bridgeProcess: Process? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopBridgeProcess()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_RESTART -> {
                runCatching { startForegroundInternal("正在重启本地容器与桥接服务...") }
                serviceScope.launch {
                    lifecycleMutex.withLock {
                        stopBridgeProcess()
                    }
                    launchProotBridge()
                }
            }
            ACTION_START, null -> {
                runCatching { startForegroundInternal("正在启动本地容器与桥接服务...") }
                if (bridgeProcess == null || bridgeProcess?.isAlive != true) {
                    serviceScope.launch { launchProotBridge() }
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        stopBridgeProcess()
        serviceScope.cancel()
        super.onDestroy()
    }

    private suspend fun launchProotBridge() {
        val status = ProotEnvironmentCheck.inspect(this)
        if (!status.isNativeReady) {
            updateState(isRunning = false, isBridgeReady = false, msg = "缺少 arm64 proot 原生组件")
            return
        }
        if (!status.isRootfsBootstrapped) {
            updateState(isRunning = true, isBridgeReady = false, msg = "前台保活运行中 · 等待首次环境初始化")
            return
        }

        val port = allocateLocalPort()
        val token = SessionTokenManager.rotateToken()
        val policyStore = WorkspacePolicyStore(this)
        policyStore.ensureDefaultWorkspaceExists()
        val settings = policyStore.currentSettings()
        val proxyResolver = ProxyConfigResolver(this)
        val apiKeyStore = SecureApiKeyStore(this)
        val cmdBuilder = ProotCommandBuilder(this)
        val mounts = cmdBuilder.computeMounts(settings)

        // Always sync latest bridge JS files from APK assets (preserves .bootstrap_ok & rootfs)
        runCatching { EnvironmentInstaller(applicationContext).syncBridgeAssets() }
        val bridgeJs = File(ProotEnvironmentCheck.rootfsDir(this), "opt/gmh-bridge/src/server.mjs")
        if (!bridgeJs.exists()) {
            updateState(isRunning = false, isBridgeReady = false, msg = "桥接脚本缺失，请在设置页点击修复环境")
            return
        }

        updateState(isRunning = true, isBridgeReady = false, port = port, msg = "正在启动 Local Bridge (127.0.0.1:$port)...")

        try {
            val pb = cmdBuilder.buildProcessBuilder(
                settings = settings,
                containerCommand = listOf("/opt/node/bin/node", "/opt/gmh-bridge/src/server.mjs"),
                proxyResolver = proxyResolver,
                apiKeyStore = apiKeyStore
            )
            val proc = pb.start()
            bridgeProcess = proc

            // Pass ephemeral token via stdin first line (never in env vars or CLI args)
            val bootstrapJson = buildJsonObject {
                put("port", JsonPrimitive(port))
                put("token", JsonPrimitive(token))
                put("safetyConfirm", JsonPrimitive(settings.requireSafetyConfirmation))
                put("roots", JsonArray(mounts.map { JsonPrimitive(it.containerPath) }))
            }.toString()

            proc.outputStream.bufferedWriter().apply {
                write(bootstrapJson)
                newLine()
                flush()
            }

            serviceScope.launch {
                runCatching {
                    proc.errorStream.bufferedReader().useLines { lines ->
                        lines.forEach { appendProotLog("[stderr] $it") }
                    }
                }
            }

            serviceScope.launch {
                runCatching {
                    proc.inputStream.bufferedReader().useLines { lines ->
                        lines.forEach { line ->
                            appendProotLog(line)
                            if (line.startsWith("GMH_BRIDGE_READY")) {
                                updateState(
                                    isRunning = true,
                                    isBridgeReady = true,
                                    port = port,
                                    msg = "运行中 · 127.0.0.1:$port（已鉴权）"
                                )
                                runCatching { startForegroundInternal("GMH 运行中 · 127.0.0.1:$port") }
                                BridgeClient.connect(port, token)
                            }
                        }
                    }
                }
            }

            val exitCode = proc.waitFor()
            appendProotLog("[GMH] Local Bridge 进程退出 (exit=$exitCode)")
            BridgeClient.disconnect()
            if (bridgeProcess === proc) {
                bridgeProcess = null
                updateState(isRunning = false, isBridgeReady = false, msg = "容器已退出 (code=$exitCode)")
            }
        } catch (t: Throwable) {
            appendProotLog("[GMH] 启动异常: ${t.message}")
            updateState(isRunning = false, isBridgeReady = false, msg = "启动失败: ${t.message}")
        }
    }

    private fun stopBridgeProcess() {
        runCatching { BridgeClient.disconnect() }
        runCatching { SessionTokenManager.clear() }
        val proc = bridgeProcess
        bridgeProcess = null
        runCatching { proc?.destroy() }
        updateState(isRunning = false, isBridgeReady = false, port = null, msg = "已停止")
    }

    private fun allocateLocalPort(): Int = ServerSocket(0).use { it.localPort }

    private fun appendProotLog(line: String) {
        val current = _state.value
        _state.value = current.copy(prootLogs = (current.prootLogs + line).takeLast(200))
    }

    private fun updateState(
        isRunning: Boolean,
        isBridgeReady: Boolean,
        port: Int? = _state.value.bridgePort,
        msg: String
    ) {
        _state.value = _state.value.copy(
            isRunning = isRunning,
            isBridgeReady = isBridgeReady,
            bridgePort = port,
            statusMessage = msg
        )
    }

    private fun startForegroundInternal(contentText: String) {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            this, 0, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = Intent(this, AgentRuntimeService::class.java).apply { action = ACTION_STOP }
        val stopPendingIntent = PendingIntent.getService(
            this, 1, stopIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification: Notification = NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(contentText)
            .setOngoing(true)
            .setContentIntent(openPendingIntent)
            .addAction(0, "停止服务", stopPendingIntent)
            .build()

        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
    }

    companion object {
        const val NOTIFICATION_CHANNEL_ID = "gmh_runtime_channel"
        const val NOTIFICATION_ID = 1001
        const val ACTION_START = "com.gmh.app.action.START_RUNTIME"
        const val ACTION_RESTART = "com.gmh.app.action.RESTART_RUNTIME"
        const val ACTION_STOP = "com.gmh.app.action.STOP_RUNTIME"

        private val _state = MutableStateFlow(RuntimeState())
        val state: StateFlow<RuntimeState> = _state.asStateFlow()

        fun start(context: Context) {
            context.startForegroundService(Intent(context, AgentRuntimeService::class.java).apply { action = ACTION_START })
        }

        fun restart(context: Context) {
            context.startForegroundService(Intent(context, AgentRuntimeService::class.java).apply { action = ACTION_RESTART })
        }

        fun stop(context: Context) {
            context.startService(Intent(context, AgentRuntimeService::class.java).apply { action = ACTION_STOP })
        }
    }
}
