package com.contextdev.bloodbrowser.engine

import android.content.Context
import java.io.File

/**
 * Locates and queries the real Blood Browser worker binary (`libblood_browser.so`)
 * packaged in `jniLibs/arm64-v8a/` and extracted into `nativeLibraryDir` as executable.
 *
 * Each Blood tab spawns its own isolated OS worker process communicating over
 * length-prefixed stdin/stdout binary frames (matching blood-browser's one-page-one-process design).
 */
object NativeBlood {
    @Volatile
    var loaded: Boolean = false
        private set

    @Volatile
    var binaryPath: String? = null
        private set

    @Volatile
    var loadError: String? = null
        private set

    @Volatile
    private var cachedVersion: String? = null

    fun init(context: Context) {
        val exe = File(context.applicationInfo.nativeLibraryDir, "libblood_browser.so")
        if (exe.exists() && exe.canExecute()) {
            binaryPath = exe.absolutePath
            loaded = true
            loadError = null
        } else {
            binaryPath = null
            loaded = false
            loadError = "libblood_browser.so not found or not executable in ${context.applicationInfo.nativeLibraryDir}"
        }
    }

    fun version(): String {
        cachedVersion?.let { return it }
        val bin = binaryPath ?: return "unavailable (${loadError ?: "arm64-v8a required"})"
        return try {
            val proc = ProcessBuilder(bin, "--version").redirectErrorStream(true).start()
            val out = proc.inputStream.bufferedReader().readText().trim()
            proc.waitFor()
            val v = out.ifBlank { "blood-browser-android/0.1.0" }
            cachedVersion = v
            v
        } catch (t: Throwable) {
            "error: ${t.message}"
        }
    }
}
