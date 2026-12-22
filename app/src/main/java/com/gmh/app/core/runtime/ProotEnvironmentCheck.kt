package com.gmh.app.core.runtime

import android.content.Context
import java.io.File

data class NativeRuntimeStatus(
    val nativeLibDir: String,
    val hasProot: Boolean,
    val hasLoader: Boolean,
    val hasTalloc: Boolean,
    val hasAndroidShmem: Boolean,
    val prootTmpDir: String,
    val isRootfsBootstrapped: Boolean
) {
    val isNativeReady: Boolean
        get() = hasProot && hasLoader && hasTalloc && hasAndroidShmem
}

object ProotEnvironmentCheck {
    fun rootfsDir(context: Context): File = File(context.filesDir, "rootfs")

    fun bootstrapMarker(context: Context): File =
        File(rootfsDir(context), "opt/gmh-bridge/.bootstrap_ok")

    fun inspect(context: Context): NativeRuntimeStatus {
        val libDir = File(context.applicationInfo.nativeLibraryDir)
        val tmpDir = File(context.cacheDir, "proot-tmp").apply { mkdirs() }
        return NativeRuntimeStatus(
            nativeLibDir = libDir.absolutePath,
            hasProot = File(libDir, "libproot.so").canExecute(),
            hasLoader = File(libDir, "libproot_loader.so").exists(),
            hasTalloc = File(libDir, "libtalloc.so").exists(),
            hasAndroidShmem = File(libDir, "libandroid-shmem.so").exists(),
            prootTmpDir = tmpDir.absolutePath,
            isRootfsBootstrapped = bootstrapMarker(context).exists()
        )
    }
}
