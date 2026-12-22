package com.gmh.app.data.remote

import kotlinx.serialization.Serializable

@Serializable
data class AuthStatus(
    val authenticated: Boolean = false,
    val mode: String = "none",
    val email: String? = null,
    val checking: Boolean = false
)

@Serializable
data class UsageLine(
    val label: String = "",
    val raw: String = "",
    val remainingPercent: Float? = null
)

@Serializable
data class UsageLimitItem(
    val label: String = "",
    val remainingPercent: Float? = null,
    val resetText: String = ""
)

@Serializable
data class UsageGroup(
    val name: String = "",
    val limits: List<UsageLimitItem> = emptyList()
)

@Serializable
data class UsageResponse(
    val ok: Boolean = false,
    val raw: String = "",
    val lines: List<UsageLine> = emptyList(),
    val groups: List<UsageGroup> = emptyList(),
    val error: String? = null,
    val fetchedAtMs: Long = 0L
)

data class ContextWindowStats(
    val instructionsTokens: Int = 0,
    val conversationTokens: Int = 0,
    val totalLimit: Int = 512_000,
    val isEstimated: Boolean = true
) {
    val usedTokens: Int get() = (instructionsTokens + conversationTokens).coerceAtMost(totalLimit)
    val freeTokens: Int get() = (totalLimit - usedTokens).coerceAtLeast(0)
    val usedPercent: Int get() = if (totalLimit > 0) ((usedTokens.toFloat() / totalLimit) * 100f).toInt().coerceIn(0, 100) else 0
}

@Serializable
data class WorkspaceRoot(
    val id: String,
    val label: String,
    val path: String,
    val exists: Boolean = true
)

@Serializable
data class WorkspaceRootsResponse(
    val roots: List<WorkspaceRoot> = emptyList()
)

@Serializable
data class WorkspaceEntry(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val size: Long = 0L,
    val mtimeMs: Long = 0L
)

@Serializable
data class WorkspaceListResponse(
    val path: String = "",
    val entries: List<WorkspaceEntry> = emptyList()
)

@Serializable
data class WorkspaceReadResponse(
    val path: String = "",
    val mime: String = "text/plain",
    val truncated: Boolean = false,
    val content: String? = null,
    val contentBase64: String? = null
)

@Serializable
data class WorkspaceDiffResponse(
    val path: String = "",
    val diff: String = ""
)

@Serializable
data class ToolCallItem(
    val id: String,
    val title: String,
    val status: String,
    val detail: String
)

@Serializable
data class ChatMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val thought: String = "",
    val thoughtDurationMs: Long = 0L,
    val toolCalls: List<ToolCallItem> = emptyList()
)

@Serializable
data class ChatSession(
    val id: String,
    val acpSessionId: String? = null,
    val title: String = "新对话",
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
    val messages: List<ChatMessage> = emptyList()
)

data class PermissionRequestEvent(
    val requestId: String,
    val title: String,
    val operation: String,
    val targetPath: String,
    val command: String,
    val diff: String
)
