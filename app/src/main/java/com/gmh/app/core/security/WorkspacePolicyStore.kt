package com.gmh.app.core.security

import android.content.Context
import android.os.Environment
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.gmh.app.core.proxy.ProxySettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.File

private val Context.gmhDataStore by preferencesDataStore(name = "gmh_settings_store")

data class AppSettings(
    val defaultWorkspacePath: String,
    val extraAuthorizedPaths: Set<String>,
    val requireSafetyConfirmation: Boolean,
    val selectedModel: String,
    val useApiKeyMode: Boolean,
    val proxySettings: ProxySettings
)

class WorkspacePolicyStore(private val context: Context) {
    private val extraPathsKey = stringSetPreferencesKey("extra_authorized_paths")
    private val safetyConfirmKey = booleanPreferencesKey("require_safety_confirmation")
    private val modelKey = stringPreferencesKey("selected_model")
    private val useApiKeyModeKey = booleanPreferencesKey("use_api_key_mode")
    private val proxyAutoKey = booleanPreferencesKey("proxy_auto_detect")
    private val proxyHttpKey = stringPreferencesKey("proxy_manual_http")
    private val proxyHttpsKey = stringPreferencesKey("proxy_manual_https")

    val defaultWorkspaceDir: File
        get() = File(Environment.getExternalStorageDirectory(), "GMH_Workspace")

    val settingsFlow: Flow<AppSettings> = context.gmhDataStore.data.map { prefs ->
        AppSettings(
            defaultWorkspacePath = defaultWorkspaceDir.absolutePath,
            extraAuthorizedPaths = prefs[extraPathsKey] ?: emptySet(),
            requireSafetyConfirmation = prefs[safetyConfirmKey] ?: true,
            selectedModel = prefs[modelKey] ?: "auto",
            useApiKeyMode = prefs[useApiKeyModeKey] ?: false,
            proxySettings = ProxySettings(
                autoDetectSystemProxy = prefs[proxyAutoKey] ?: true,
                manualHttpProxy = prefs[proxyHttpKey] ?: "",
                manualHttpsProxy = prefs[proxyHttpsKey] ?: ""
            )
        )
    }

    suspend fun currentSettings(): AppSettings = settingsFlow.first()

    fun ensureDefaultWorkspaceExists(): Boolean {
        val dir = defaultWorkspaceDir
        return if (dir.exists()) dir.isDirectory else dir.mkdirs()
    }

    suspend fun setRequireSafetyConfirmation(enabled: Boolean) {
        context.gmhDataStore.edit { it[safetyConfirmKey] = enabled }
    }

    suspend fun setSelectedModel(model: String) {
        context.gmhDataStore.edit { it[modelKey] = model }
    }

    suspend fun setUseApiKeyMode(enabled: Boolean) {
        context.gmhDataStore.edit { it[useApiKeyModeKey] = enabled }
    }

    suspend fun updateProxySettings(proxy: ProxySettings) {
        context.gmhDataStore.edit {
            it[proxyAutoKey] = proxy.autoDetectSystemProxy
            it[proxyHttpKey] = proxy.manualHttpProxy.trim()
            it[proxyHttpsKey] = proxy.manualHttpsProxy.trim()
        }
    }

    suspend fun addAuthorizedPath(absolutePath: String) {
        val normalized = File(absolutePath).canonicalPath
        context.gmhDataStore.edit { prefs ->
            prefs[extraPathsKey] = (prefs[extraPathsKey] ?: emptySet()) + normalized
        }
    }

    suspend fun removeAuthorizedPath(absolutePath: String) {
        context.gmhDataStore.edit { prefs ->
            prefs[extraPathsKey] = (prefs[extraPathsKey] ?: emptySet()) - absolutePath
        }
    }
}
