package com.gmh.app.data.remote

import kotlinx.serialization.Serializable

@Serializable
data class AuthStatus(
    val authenticated: Boolean = false,
    val mode: String = "none",
    val email: String? = null
)

@Serializable
data class UsageLine(
    val label: String = "",
    val raw: String = "",
    val remainingPercent: Float? = null
)

@Serializable
data class UsageResponse(
    val ok: Boolean = false,
    val raw: String = "",
    val lines: List<UsageLine> = emptyList(),
    val error: String? = null,
    val fetchedAtMs: Long = 0L
)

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
