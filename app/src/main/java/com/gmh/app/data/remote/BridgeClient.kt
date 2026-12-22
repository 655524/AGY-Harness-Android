package com.gmh.app.data.remote

import android.content.Context
import com.gmh.app.data.local.SessionHistoryStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.TimeUnit

object BridgeClient {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }
    private val mediaTypeJson = "application/json; charset=utf-8".toMediaType()

    private val okHttp = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    @Volatile private var port: Int? = null
    @Volatile private var token: String? = null
    @Volatile private var webSocket: WebSocket? = null
    @Volatile private var shouldReconnect = false
    @Volatile private var thoughtStartedAtMs: Long = 0L
    @Volatile private var sessionStore: SessionHistoryStore? = null

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    private val _authStatus = MutableStateFlow(AuthStatus())
    val authStatus: StateFlow<AuthStatus> = _authStatus.asStateFlow()

    private val _sessions = MutableStateFlow<List<ChatSession>>(emptyList())
    val sessions: StateFlow<List<ChatSession>> = _sessions.asStateFlow()

    private val _activeSessionId = MutableStateFlow("")
    val activeSessionId: StateFlow<String> = _activeSessionId.asStateFlow()

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    private val _isGenerating = MutableStateFlow(false)
    val isGenerating: StateFlow<Boolean> = _isGenerating.asStateFlow()

    private val _usageState = MutableStateFlow<UsageResponse?>(null)
    val usageState: StateFlow<UsageResponse?> = _usageState.asStateFlow()

    private val _isLoadingUsage = MutableStateFlow(false)
    val isLoadingUsage: StateFlow<Boolean> = _isLoadingUsage.asStateFlow()

    private val _contextWindow = MutableStateFlow(ContextWindowStats())
    val contextWindow: StateFlow<ContextWindowStats> = _contextWindow.asStateFlow()

    private val _pendingPermission = MutableStateFlow<PermissionRequestEvent?>(null)
    val pendingPermission: StateFlow<PermissionRequestEvent?> = _pendingPermission.asStateFlow()

    private val _terminalOutput = MutableStateFlow("")
    val terminalOutput: StateFlow<String> = _terminalOutput.asStateFlow()

    private val _oauthOpenUrl = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val oauthOpenUrl: SharedFlow<String> = _oauthOpenUrl.asSharedFlow()

    private val _errorEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val errorEvents: SharedFlow<String> = _errorEvents.asSharedFlow()

    @Synchronized
    fun init(context: Context) {
        if (sessionStore != null) return
        val store = SessionHistoryStore(context.applicationContext)
        sessionStore = store
        val loaded = store.loadAll()
        if (loaded.isEmpty()) {
            val initial = ChatSession(id = UUID.randomUUID().toString())
            _sessions.value = listOf(initial)
            _activeSessionId.value = initial.id
            _messages.value = emptyList()
            store.saveAll(_sessions.value)
        } else {
            _sessions.value = loaded
            val latest = loaded.first()
            _activeSessionId.value = latest.id
            _messages.value = latest.messages
        }
        recomputeEstimatedContextWindow(_messages.value)
    }

    private fun recomputeEstimatedContextWindow(msgs: List<ChatMessage>) {
        val convTokens = msgs.sumOf { msg ->
            val chars = msg.text.length + msg.thought.length + msg.toolCalls.sumOf { it.title.length + it.detail.length }
            (chars / 2.6f).toInt().coerceAtLeast(1)
        }
        val instTokens = if (msgs.isNotEmpty() || _connected.value) 18_400 else 0
        _contextWindow.value = ContextWindowStats(
            instructionsTokens = instTokens,
            conversationTokens = convTokens,
            totalLimit = 512_000,
            isEstimated = true
        )
    }

    private fun ensureActiveSession(): ChatSession {
        val currentId = _activeSessionId.value
        val existing = _sessions.value.firstOrNull { it.id == currentId }
        if (existing != null) return existing
        val created = ChatSession(id = UUID.randomUUID().toString())
        _sessions.value = listOf(created) + _sessions.value
        _activeSessionId.value = created.id
        persistSessionsAsync()
        return created
    }

    private fun syncActiveSessionMessages(
        newMessages: List<ChatMessage>,
        acpSessionIdOverride: String? = null
    ) {
        val current = ensureActiveSession()
        val now = System.currentTimeMillis()
        val computedTitle = if (current.title == "新对话") {
            newMessages.firstOrNull { it.isUser }?.text
                ?.replace("\n", " ")
                ?.trim()
                ?.take(24)
                ?.ifBlank { "新对话" }
                ?: "新对话"
        } else {
            current.title
        }
        val updated = current.copy(
            acpSessionId = acpSessionIdOverride ?: current.acpSessionId,
            title = computedTitle,
            updatedAtMs = now,
            messages = newMessages
        )
        val others = _sessions.value.filterNot { it.id == current.id }
        _sessions.value = (listOf(updated) + others).sortedByDescending { it.updatedAtMs }
        persistSessionsAsync()
    }

    private fun persistSessionsAsync() {
        val snapshot = _sessions.value
        val store = sessionStore ?: return
        scope.launch {
            store.saveAll(snapshot)
        }
    }

    fun connect(bridgePort: Int, bridgeToken: String) {
        port = bridgePort
        token = bridgeToken
        shouldReconnect = true
        openWebSocket()
    }

    fun disconnect() {
        shouldReconnect = false
        webSocket?.close(1000, "Client disconnect")
        webSocket = null
        _connected.value = false
        _isGenerating.value = false
    }

    private fun openWebSocket() {
        val p = port ?: return
        val t = token ?: return
        webSocket?.cancel()

        val request = Request.Builder()
            .url("ws://127.0.0.1:$p/ws")
            .header("X-GMH-Token", t)
            .build()

        webSocket = okHttp.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                _connected.value = true
                if (_contextWindow.value.isEstimated) {
                    recomputeEstimatedContextWindow(_messages.value)
                }
                val active = _sessions.value.firstOrNull { it.id == _activeSessionId.value }
                if (active?.acpSessionId != null) {
                    sendWsJson(buildJsonObject {
                        put("type", JsonPrimitive("chat.load_session"))
                        put("sessionId", JsonPrimitive(active.acpSessionId))
                    })
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleWsEvent(text)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                _connected.value = false
                if (shouldReconnect) {
                    scope.launch {
                        delay(2000)
                        if (shouldReconnect) openWebSocket()
                    }
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                _connected.value = false
            }
        })
    }

    private fun handleWsEvent(raw: String) {
        val obj: JsonObject = try {
            json.parseToJsonElement(raw).jsonObject
        } catch (_: Throwable) {
            return
        }
        when (obj["type"]?.jsonPrimitive?.contentOrNull) {
            "oauth.status" -> {
                _authStatus.value = AuthStatus(
                    authenticated = obj["authenticated"]?.jsonPrimitive?.booleanOrNull ?: false,
                    mode = obj["mode"]?.jsonPrimitive?.contentOrNull ?: "none",
                    email = obj["email"]?.jsonPrimitive?.contentOrNull,
                    checking = obj["checking"]?.jsonPrimitive?.booleanOrNull ?: false
                )
            }
            "oauth.open_url" -> {
                val url = obj["url"]?.jsonPrimitive?.contentOrNull ?: return
                _oauthOpenUrl.tryEmit(url)
            }
            "chat.session_active" -> {
                val sid = obj["sessionId"]?.jsonPrimitive?.contentOrNull
                if (!sid.isNullOrBlank()) {
                    syncActiveSessionMessages(_messages.value, acpSessionIdOverride = sid)
                }
            }
            "chat.usage" -> {
                val total = obj["totalTokens"]?.jsonPrimitive?.intOrNull ?: 0
                val limit = obj["contextLimit"]?.jsonPrimitive?.intOrNull ?: 512_000
                val inst = obj["instructionsTokens"]?.jsonPrimitive?.intOrNull ?: 0
                if (total > 0) {
                    val effectiveInst = if (inst > 0) inst else (total * 0.45f).toInt().coerceAtMost(24_000)
                    val conv = (total - effectiveInst).coerceAtLeast(0)
                    _contextWindow.value = ContextWindowStats(
                        instructionsTokens = effectiveInst,
                        conversationTokens = conv,
                        totalLimit = limit.coerceAtLeast(32_000),
                        isEstimated = false
                    )
                }
            }
            "chat.delta" -> {
                val channel = obj["channel"]?.jsonPrimitive?.contentOrNull ?: "text"
                val chunk = obj["text"]?.jsonPrimitive?.contentOrNull ?: ""
                appendAssistantDelta(channel, chunk)
            }
            "tool.status" -> {
                val item = ToolCallItem(
                    id = obj["toolCallId"]?.jsonPrimitive?.contentOrNull ?: UUID.randomUUID().toString(),
                    title = obj["title"]?.jsonPrimitive?.contentOrNull ?: "Tool",
                    status = obj["status"]?.jsonPrimitive?.contentOrNull ?: "running",
                    detail = obj["detail"]?.jsonPrimitive?.contentOrNull ?: ""
                )
                upsertToolCall(item)
            }
            "permission.request" -> {
                _pendingPermission.value = PermissionRequestEvent(
                    requestId = obj["requestId"]?.jsonPrimitive?.contentOrNull ?: return,
                    title = obj["title"]?.jsonPrimitive?.contentOrNull ?: "高危操作确认",
                    operation = obj["operation"]?.jsonPrimitive?.contentOrNull ?: "modify",
                    targetPath = obj["targetPath"]?.jsonPrimitive?.contentOrNull ?: "",
                    command = obj["command"]?.jsonPrimitive?.contentOrNull ?: "",
                    diff = obj["diff"]?.jsonPrimitive?.contentOrNull ?: ""
                )
            }
            "chat.done" -> {
                thoughtStartedAtMs = 0L
                _isGenerating.value = false
                val sid = obj["sessionId"]?.jsonPrimitive?.contentOrNull
                syncActiveSessionMessages(_messages.value, acpSessionIdOverride = sid)
                if (_contextWindow.value.isEstimated) {
                    recomputeEstimatedContextWindow(_messages.value)
                }
            }
            "chat.session_reset" -> {
                val sid = obj["sessionId"]?.jsonPrimitive?.contentOrNull
                _isGenerating.value = false
                if (!sid.isNullOrBlank()) {
                    syncActiveSessionMessages(_messages.value, acpSessionIdOverride = sid)
                }
            }
            "chat.error" -> {
                _isGenerating.value = false
                syncActiveSessionMessages(_messages.value)
                val msg = obj["message"]?.jsonPrimitive?.contentOrNull ?: "未知错误"
                _errorEvents.tryEmit(msg)
            }
            "terminal.io" -> {
                val data = obj["data"]?.jsonPrimitive?.contentOrNull ?: ""
                _terminalOutput.value = (_terminalOutput.value + data).takeLast(32_000)
            }
        }
    }

    private fun appendAssistantDelta(channel: String, chunk: String) {
        val now = System.currentTimeMillis()
        val list = _messages.value.toMutableList()
        if (list.isEmpty() || list.last().isUser) {
            thoughtStartedAtMs = if (channel == "thought") now else 0L
            list += ChatMessage(
                id = UUID.randomUUID().toString(),
                isUser = false,
                text = if (channel == "text") chunk else "",
                thought = if (channel == "thought") chunk else "",
                thoughtDurationMs = 0L
            )
        } else {
            val last = list.removeAt(list.lastIndex)
            list += if (channel == "thought") {
                if (thoughtStartedAtMs == 0L) thoughtStartedAtMs = now
                val elapsed = (now - thoughtStartedAtMs).coerceAtLeast(0L)
                last.copy(
                    thought = last.thought + chunk,
                    thoughtDurationMs = elapsed
                )
            } else {
                val finalThoughtMs = if (thoughtStartedAtMs > 0L && last.text.isEmpty()) {
                    val elapsed = (now - thoughtStartedAtMs).coerceAtLeast(last.thoughtDurationMs)
                    thoughtStartedAtMs = 0L
                    elapsed
                } else {
                    last.thoughtDurationMs
                }
                last.copy(
                    text = last.text + chunk,
                    thoughtDurationMs = finalThoughtMs
                )
            }
        }
        _messages.value = list
    }

    private fun upsertToolCall(item: ToolCallItem) {
        val list = _messages.value.toMutableList()
        val last = if (list.isEmpty() || list.last().isUser) {
            ChatMessage(id = UUID.randomUUID().toString(), isUser = false, text = "")
        } else {
            list.removeAt(list.lastIndex)
        }
        val tools = last.toolCalls.toMutableList()
        val existingIdx = tools.indexOfFirst { it.id == item.id }
        if (existingIdx >= 0) tools[existingIdx] = item else tools += item
        list += last.copy(toolCalls = tools)
        _messages.value = list
    }

    fun sendPrompt(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        ensureActiveSession()
        val updatedMessages = _messages.value + ChatMessage(
            id = UUID.randomUUID().toString(),
            isUser = true,
            text = trimmed
        )
        _messages.value = updatedMessages
        syncActiveSessionMessages(updatedMessages)
        if (_contextWindow.value.isEstimated) {
            recomputeEstimatedContextWindow(updatedMessages)
        }
        _isGenerating.value = true
        sendWsJson(buildJsonObject {
            put("type", JsonPrimitive("chat.prompt"))
            put("text", JsonPrimitive(trimmed))
        })
    }

    fun cancelPrompt() {
        sendWsJson(buildJsonObject { put("type", JsonPrimitive("chat.cancel")) })
        _isGenerating.value = false
        syncActiveSessionMessages(_messages.value)
    }

    fun createNewSession() {
        if (_isGenerating.value) return
        val current = _sessions.value.firstOrNull { it.id == _activeSessionId.value }
        if (current != null && current.messages.isEmpty()) {
            recomputeEstimatedContextWindow(emptyList())
            if (_connected.value) {
                sendWsJson(buildJsonObject { put("type", JsonPrimitive("chat.new_session")) })
            }
            return
        }
        val created = ChatSession(id = UUID.randomUUID().toString())
        _sessions.value = listOf(created) + _sessions.value
        _activeSessionId.value = created.id
        _messages.value = emptyList()
        recomputeEstimatedContextWindow(emptyList())
        persistSessionsAsync()
        if (_connected.value) {
            sendWsJson(buildJsonObject { put("type", JsonPrimitive("chat.new_session")) })
        }
    }

    fun selectSession(sessionId: String) {
        if (_isGenerating.value) return
        val target = _sessions.value.firstOrNull { it.id == sessionId } ?: return
        _activeSessionId.value = target.id
        _messages.value = target.messages
        recomputeEstimatedContextWindow(target.messages)
        if (_connected.value) {
            if (!target.acpSessionId.isNullOrBlank()) {
                sendWsJson(buildJsonObject {
                    put("type", JsonPrimitive("chat.load_session"))
                    put("sessionId", JsonPrimitive(target.acpSessionId))
                })
            } else {
                sendWsJson(buildJsonObject { put("type", JsonPrimitive("chat.new_session")) })
            }
        }
    }

    fun deleteSession(sessionId: String) {
        if (_isGenerating.value && _activeSessionId.value == sessionId) return
        val remaining = _sessions.value.filterNot { it.id == sessionId }
        if (remaining.isEmpty()) {
            val fresh = ChatSession(id = UUID.randomUUID().toString())
            _sessions.value = listOf(fresh)
            _activeSessionId.value = fresh.id
            _messages.value = emptyList()
            recomputeEstimatedContextWindow(emptyList())
            persistSessionsAsync()
            if (_connected.value) {
                sendWsJson(buildJsonObject { put("type", JsonPrimitive("chat.new_session")) })
            }
            return
        }
        _sessions.value = remaining
        persistSessionsAsync()
        if (_activeSessionId.value == sessionId) {
            selectSession(remaining.first().id)
        }
    }

    fun resetSession() = createNewSession()

    fun respondPermission(requestId: String, allow: Boolean, always: Boolean = false) {
        _pendingPermission.value = null
        val decision = when {
            allow && always -> "allow_always"
            allow -> "allow_once"
            else -> "reject_once"
        }
        sendWsJson(buildJsonObject {
            put("type", JsonPrimitive("permission.decision"))
            put("requestId", JsonPrimitive(requestId))
            put("decision", JsonPrimitive(decision))
        })
    }

    fun sendTerminalInput(commandLine: String) {
        sendWsJson(buildJsonObject {
            put("type", JsonPrimitive("terminal.input"))
            put("data", JsonPrimitive(commandLine))
        })
    }

    fun sendTerminalInterrupt() {
        sendWsJson(buildJsonObject { put("type", JsonPrimitive("terminal.interrupt")) })
    }

    fun clearTerminalOutput() {
        _terminalOutput.value = ""
    }

    private fun sendWsJson(obj: JsonObject) {
        webSocket?.send(obj.toString())
    }

    suspend fun fetchUsage(): Result<UsageResponse> {
        _isLoadingUsage.value = true
        return try {
            runApiGet("/api/auth/usage").map { body ->
                json.decodeFromString<UsageResponse>(body).also { _usageState.value = it }
            }
        } finally {
            _isLoadingUsage.value = false
        }
    }

    suspend fun triggerOAuthLogin(): Result<Unit> = runApiPost("/api/auth/login", "{}").map { Unit }

    suspend fun logout(): Result<AuthStatus> = runApiPost("/api/auth/logout", "{}").map { body ->
        _usageState.value = null
        json.decodeFromString<AuthStatus>(body).also { _authStatus.value = it }
    }

    suspend fun relayManualCallback(callbackUrl: String): Result<String> {
        val payload = buildJsonObject { put("callbackUrl", JsonPrimitive(callbackUrl.trim())) }.toString()
        return runApiPost("/api/auth/manual-callback", payload)
    }

    suspend fun updateSafetyConfirm(enabled: Boolean): Result<String> {
        val payload = buildJsonObject { put("enabled", JsonPrimitive(enabled)) }.toString()
        return runApiPost("/api/settings/safety", payload)
    }

    suspend fun updateModel(model: String): Result<String> {
        val payload = buildJsonObject { put("model", JsonPrimitive(model)) }.toString()
        return runApiPost("/api/settings/model", payload)
    }

    suspend fun fetchWorkspaceRoots(): Result<WorkspaceRootsResponse> =
        runApiGet("/api/workspace/roots").map { json.decodeFromString(it) }

    suspend fun listWorkspace(path: String): Result<WorkspaceListResponse> {
        val encoded = URLEncoder.encode(path, "UTF-8")
        return runApiGet("/api/workspace/list?path=$encoded").map { json.decodeFromString(it) }
    }

    suspend fun readWorkspaceFile(path: String): Result<WorkspaceReadResponse> {
        val encoded = URLEncoder.encode(path, "UTF-8")
        return runApiGet("/api/workspace/read?path=$encoded").map { json.decodeFromString(it) }
    }

    suspend fun fetchWorkspaceDiff(path: String): Result<WorkspaceDiffResponse> {
        val encoded = URLEncoder.encode(path, "UTF-8")
        return runApiGet("/api/workspace/diff?path=$encoded").map { json.decodeFromString(it) }
    }

    private suspend fun runApiGet(pathAndQuery: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val p = port ?: error("Local Bridge 未启动")
            val t = token ?: error("缺少鉴权 Token")
            val req = Request.Builder()
                .url("http://127.0.0.1:$p$pathAndQuery")
                .header("Authorization", "Bearer $t")
                .get()
                .build()
            okHttp.newCall(req).execute().use { resp ->
                val body = resp.body?.string() ?: ""
                if (!resp.isSuccessful) error("HTTP ${resp.code}: $body")
                body
            }
        }
    }

    private suspend fun runApiPost(path: String, jsonBody: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val p = port ?: error("Local Bridge 未启动")
            val t = token ?: error("缺少鉴权 Token")
            val req = Request.Builder()
                .url("http://127.0.0.1:$p$path")
                .header("Authorization", "Bearer $t")
                .post(jsonBody.toRequestBody(mediaTypeJson))
                .build()
            okHttp.newCall(req).execute().use { resp ->
                val body = resp.body?.string() ?: ""
                if (!resp.isSuccessful) error("HTTP ${resp.code}: $body")
                body
            }
        }
    }
}
