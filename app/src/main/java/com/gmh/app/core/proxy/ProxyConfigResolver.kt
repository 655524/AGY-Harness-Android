package com.gmh.app.core.proxy

import android.content.Context
import android.net.ConnectivityManager

data class ProxySettings(
    val autoDetectSystemProxy: Boolean = true,
    val manualHttpProxy: String = "",
    val manualHttpsProxy: String = ""
)

class ProxyConfigResolver(private val context: Context) {

    fun buildContainerEnv(settings: ProxySettings): Map<String, String> {
        val env = linkedMapOf(
            "NO_PROXY" to "127.0.0.1,localhost,::1",
            "no_proxy" to "127.0.0.1,localhost,::1"
        )

        val (httpProxy, httpsProxy) = if (!settings.autoDetectSystemProxy) {
            settings.manualHttpProxy.trim() to settings.manualHttpsProxy.trim()
        } else {
            val detected = detectSystemHttpProxy()
            detected to detected
        }

        if (httpProxy.isNotEmpty()) {
            env["HTTP_PROXY"] = httpProxy
            env["http_proxy"] = httpProxy
        }
        if (httpsProxy.isNotEmpty()) {
            env["HTTPS_PROXY"] = httpsProxy
            env["https_proxy"] = httpsProxy
        }
        return env
    }

    fun detectSystemHttpProxy(): String {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return ""
        val proxyInfo = cm.defaultProxy ?: return ""
        val host = proxyInfo.host ?: return ""
        val port = proxyInfo.port
        if (host.isBlank() || port <= 0) return ""
        return "http://$host:$port"
    }

    fun resolveDnsServers(): List<String> {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val activeNetwork = cm?.activeNetwork
        val linkProps = if (activeNetwork != null) cm.getLinkProperties(activeNetwork) else null
        val systemDns = linkProps?.dnsServers
            ?.mapNotNull { it.hostAddress }
            ?.filter { it.isNotBlank() && !it.contains('%') }
            .orEmpty()
        return if (systemDns.isNotEmpty()) systemDns else listOf("8.8.8.8", "1.1.1.1")
    }
}
