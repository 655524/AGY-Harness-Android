package com.gmh.app.data.local

import android.content.Context
import com.gmh.app.data.remote.ChatSession
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

class SessionHistoryStore(context: Context) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val dir = File(context.applicationContext.filesDir, "gmh_sessions")
    private val file = File(dir, "sessions.json")

    @Synchronized
    fun loadAll(): List<ChatSession> {
        if (!file.exists()) return emptyList()
        return runCatching {
            val raw = file.readText(Charsets.UTF_8)
            if (raw.isBlank()) emptyList()
            else json.decodeFromString<List<ChatSession>>(raw)
                .sortedByDescending { it.updatedAtMs }
        }.getOrElse { emptyList() }
    }

    @Synchronized
    fun saveAll(sessions: List<ChatSession>) {
        runCatching {
            if (!dir.exists()) dir.mkdirs()
            val tmp = File(dir, "sessions.json.tmp")
            tmp.writeText(json.encodeToString(sessions), Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
        }
    }
}
