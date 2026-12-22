package com.gmh.app.core.runtime

import android.content.Context
import android.system.Os
import com.gmh.app.core.proxy.ProxyConfigResolver
import com.gmh.app.core.security.AppSettings
import com.gmh.app.core.security.SecureApiKeyStore
import java.io.File

data class ProotMountSpec(
    val hostPath: String,
    val containerPath: String
)

class ProotCommandBuilder(private val context: Context) {

    fun prepareRuntimeLibraryLinks(): File {
        val stagingDir = File(context.filesDir, "proot-libs").apply { mkdirs() }
        val libDir = File(context.applicationInfo.nativeLibraryDir)

        createSymlinkIfNeeded(File(libDir, "libtalloc.so"), File(stagingDir, "libtalloc.so.2"))
        createSymlinkIfNeeded(File(libDir, "libandroid-shmem.so"), File(stagingDir, "libandroid-shmem.so"))
        return stagingDir
    }

    fun writeResolvConf(proxyResolver: ProxyConfigResolver) {
        val etcDir = File(ProotEnvironmentCheck.rootfsDir(context), "etc").apply { mkdirs() }
        val dnsLines = proxyResolver.resolveDnsServers().joinToString("\n") { "nameserver $it" }
        File(etcDir, "resolv.conf").writeText("$dnsLines\n")
    }

    private fun syncAntigravityProviderConfig(useApiKeyMode: Boolean) {
        val agyConfigDir = File(ProotEnvironmentCheck.rootfsDir(context), "root/.gemini/antigravity-cli").apply {
            mkdirs()
        }
        val settingsFile = File(agyConfigDir, "settings.json")
        if (useApiKeyMode) {
            // Antigravity CLI requires modelProvider="gemini" in settings.json for GEMINI_API_KEY mode
            if (!settingsFile.exists() || !settingsFile.readText().contains("\"modelProvider\"")) {
                settingsFile.writeText("{\n  \"modelProvider\": \"gemini\"\n}\n")
            }
        } else if (settingsFile.exists()) {
            val content = settingsFile.readText()
            if (content.contains("\"modelProvider\"") && content.contains("\"gemini\"")) {
                settingsFile.writeText("{}\n")
            }
        }
    }

    fun computeMounts(settings: AppSettings): List<ProotMountSpec> {
        val mounts = mutableListOf(
            ProotMountSpec(settings.defaultWorkspacePath, "/workspace")
        )
        settings.extraAuthorizedPaths.sorted().forEachIndexed { idx, path ->
            if (File(path).exists()) {
                mounts += ProotMountSpec(path, "/mnt/extra_${idx + 1}")
            }
        }
        return mounts
    }

    fun buildProcessBuilder(
        settings: AppSettings,
        containerCommand: List<String>,
        proxyResolver: ProxyConfigResolver,
        apiKeyStore: SecureApiKeyStore
    ): ProcessBuilder {
        val libDir = File(context.applicationInfo.nativeLibraryDir)
        val prootBin = File(libDir, "libproot.so")
        val loaderBin = File(libDir, "libproot_loader.so")
        val tmpDir = File(context.cacheDir, "proot-tmp").apply { mkdirs() }
        val stagingLibDir = prepareRuntimeLibraryLinks()
        val rootfs = ProotEnvironmentCheck.rootfsDir(context)

        writeResolvConf(proxyResolver)
        syncAntigravityProviderConfig(settings.useApiKeyMode)
        File(settings.defaultWorkspacePath).mkdirs()

        val cmd = mutableListOf(
            prootBin.absolutePath,
            "--kill-on-exit",
            "--link2symlink",
            "-0",
            "-r", rootfs.absolutePath,
            "-b", "/dev",
            "-b", "/proc",
            "-b", "/sys",
            "-w", "/workspace"
        )

        computeMounts(settings).forEach { mount ->
            cmd += "-b"
            cmd += "${mount.hostPath}:${mount.containerPath}"
        }

        cmd += "/usr/bin/env"
        cmd += "-i"
        // Ensure persistent XDG & Gemini directories exist inside rootfs so OAuth login survives restarts
        listOf("root/.gemini", "root/.config", "root/.local/share", "root/.local/state", "root/.cache").forEach { rel ->
            File(rootfs, rel).mkdirs()
        }

        cmd += "HOME=/root"
        cmd += "USER=root"
        cmd += "XDG_CONFIG_HOME=/root/.config"
        cmd += "XDG_DATA_HOME=/root/.local/share"
        cmd += "XDG_STATE_HOME=/root/.local/state"
        cmd += "XDG_CACHE_HOME=/root/.cache"
        cmd += "LANG=C.UTF-8"
        cmd += "TERM=xterm-256color"
        cmd += "PATH=/root/.local/bin:/opt/node/bin:/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin"
        cmd += "BROWSER=/opt/gmh-bridge/bin/gmh-open-url"
        cmd += "AGY_CLI_DISABLE_AUTO_UPDATE=true"

        proxyResolver.buildContainerEnv(settings.proxySettings).forEach { (k, v) ->
            cmd += "$k=$v"
        }

        if (settings.useApiKeyMode) {
            val apiKey = apiKeyStore.getApiKey()
            if (apiKey.isNotBlank()) {
                cmd += "GEMINI_API_KEY=$apiKey"
            }
        }

        cmd.addAll(containerCommand)

        return ProcessBuilder(cmd).apply {
            environment()["LD_LIBRARY_PATH"] = "${stagingLibDir.absolutePath}:${libDir.absolutePath}"
            environment()["PROOT_TMP_DIR"] = tmpDir.absolutePath
            environment()["PROOT_LOADER"] = loaderBin.absolutePath
            environment()["PROOT_NO_SECCOMP"] = "1"
        }
    }

    private fun createSymlinkIfNeeded(target: File, link: File) {
        if (!target.exists()) return
        try {
            if (link.exists() || link.canonicalPath != link.absolutePath) {
                link.delete()
            }
        } catch (_: Throwable) {
            link.delete()
        }
        Os.symlink(target.absolutePath, link.absolutePath)
    }
}
