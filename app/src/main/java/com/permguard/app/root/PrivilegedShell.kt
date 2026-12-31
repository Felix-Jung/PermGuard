package com.permguard.app.root

import android.content.pm.PackageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.lang.reflect.Method
import java.util.concurrent.TimeUnit

enum class PrivilegeMode(val wire: String, val label: String) {
    AUTO("auto", "自动选择"),
    ROOT("root", "Root 模式"),
    SHIZUKU("shizuku", "Shizuku 免 Root"),
    BASIC("basic", "基础只读");

    companion object {
        fun fromWire(wire: String?): PrivilegeMode {
            val normalized = wire?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.wire == normalized } ?: AUTO
        }
    }
}

enum class ActiveBackend(val label: String) {
    ROOT("Root"),
    SHIZUKU("Shizuku"),
    NONE("基础模式")
}

data class CapabilitySnapshot(
    val backend: ActiveBackend,
    val hookActive: Boolean,
    val rootAvailable: Boolean,
    val shizukuRunning: Boolean,
    val shizukuAuthorized: Boolean
) {
    val canManageAppOps: Boolean
        get() = backend == ActiveBackend.ROOT || backend == ActiveBackend.SHIZUKU

    val canFreezeApps: Boolean
        get() = backend == ActiveBackend.ROOT || backend == ActiveBackend.SHIZUKU

    val canMuteMotionSensors: Boolean
        get() = backend == ActiveBackend.ROOT || backend == ActiveBackend.SHIZUKU

    val canReadDeviceLocation: Boolean
        get() = backend == ActiveBackend.ROOT || backend == ActiveBackend.SHIZUKU

    val canUseFirewall: Boolean
        get() = backend == ActiveBackend.ROOT

    val canUseSystemHooks: Boolean
        get() = backend == ActiveBackend.ROOT && hookActive

    val canUseFakeLocation: Boolean
        get() = backend == ActiveBackend.ROOT && hookActive

    val canSpoofAndroidId: Boolean
        get() = backend == ActiveBackend.ROOT && hookActive
}

/**
 * Unified privileged execution engine supporting Root (`su -c`), Shizuku (no-Root binder shell),
 * and graceful Basic read-only degradation.
 */
object PrivilegedShell {

    private const val ROOT_CACHE_TTL_MS = 8_000L

    @Volatile
    var preferredMode: PrivilegeMode = PrivilegeMode.AUTO

    @Volatile
    private var cachedRootAvailable: Boolean? = null

    @Volatile
    private var lastRootProbeMs: Long = 0L

    private val shizukuNewProcessMethod: Method? by lazy {
        runCatching {
            Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java
            ).apply { isAccessible = true }
        }.getOrNull()
    }

    fun isShizukuRunning(): Boolean =
        runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    fun isShizukuAuthorized(): Boolean =
        runCatching {
            isShizukuRunning() &&
                !Shizuku.isPreV11() &&
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)

    fun requestShizukuPermission(requestCode: Int = 1001) {
        runCatching {
            if (isShizukuRunning() && !Shizuku.isPreV11()) {
                Shizuku.requestPermission(requestCode)
            }
        }
    }

    fun invalidateRootCache() {
        cachedRootAvailable = null
        lastRootProbeMs = 0L
    }

    /**
     * Checks whether Root (`su`) is available.
     * Only positive (`true`) results are briefly cached for 8s; negative (`false`) results are
     * never cached so granting Root in KernelSU/Magisk/APatch takes effect immediately on resume.
     */
    suspend fun isRootAvailable(forceRefresh: Boolean = false): Boolean {
        val now = System.currentTimeMillis()
        if (!forceRefresh && cachedRootAvailable == true && now - lastRootProbeMs < ROOT_CACHE_TTL_MS) {
            return true
        }
        val res = execRootDirect("id -u", timeoutSec = 5)
        val ok = res.isSuccess && res.stdout.trim() == "0"
        if (ok) {
            cachedRootAvailable = true
            lastRootProbeMs = now
        } else {
            cachedRootAvailable = null
            lastRootProbeMs = 0L
        }
        return ok
    }

    /**
     * Explicitly invokes `su -c "id -u"` (bypassing any cache and preferredMode) with an extended
     * 25s timeout so interactive Magisk/KernelSU/APatch authorization prompts have plenty of time
     * for the user to approve.
     */
    suspend fun requestRootAccess(): Boolean {
        invalidateRootCache()
        val res = execRootDirect("id -u", timeoutSec = 25)
        val ok = res.isSuccess && res.stdout.trim() == "0"
        if (ok) {
            cachedRootAvailable = true
            lastRootProbeMs = System.currentTimeMillis()
        } else {
            invalidateRootCache()
        }
        return ok
    }

    internal fun resolveBackendFromFlags(
        mode: PrivilegeMode,
        rootAvailable: Boolean,
        shizukuAuthorized: Boolean
    ): ActiveBackend {
        return when (mode) {
            PrivilegeMode.BASIC -> ActiveBackend.NONE
            PrivilegeMode.ROOT -> if (rootAvailable) ActiveBackend.ROOT else ActiveBackend.NONE
            PrivilegeMode.SHIZUKU -> if (shizukuAuthorized) ActiveBackend.SHIZUKU else ActiveBackend.NONE
            PrivilegeMode.AUTO -> when {
                rootAvailable -> ActiveBackend.ROOT
                shizukuAuthorized -> ActiveBackend.SHIZUKU
                else -> ActiveBackend.NONE
            }
        }
    }

    suspend fun resolveActiveBackend(
        mode: PrivilegeMode = preferredMode,
        forceRefresh: Boolean = false
    ): ActiveBackend {
        return when (mode) {
            PrivilegeMode.BASIC -> ActiveBackend.NONE
            PrivilegeMode.SHIZUKU -> if (isShizukuAuthorized()) ActiveBackend.SHIZUKU else ActiveBackend.NONE
            PrivilegeMode.ROOT -> if (isRootAvailable(forceRefresh)) ActiveBackend.ROOT else ActiveBackend.NONE
            PrivilegeMode.AUTO -> {
                val rootOk = isRootAvailable(forceRefresh)
                resolveBackendFromFlags(mode, rootOk, isShizukuAuthorized())
            }
        }
    }

    suspend fun probeCapabilities(
        mode: PrivilegeMode = preferredMode,
        hookActive: Boolean = false
    ): CapabilitySnapshot {
        val rootAvail = when (mode) {
            PrivilegeMode.BASIC -> false
            PrivilegeMode.SHIZUKU -> cachedRootAvailable == true
            PrivilegeMode.AUTO, PrivilegeMode.ROOT -> isRootAvailable(forceRefresh = true)
        }
        val shizukuRunning = isShizukuRunning()
        val shizukuAuth = isShizukuAuthorized()
        val backend = resolveBackendFromFlags(mode, rootAvail, shizukuAuth)
        return CapabilitySnapshot(
            backend = backend,
            hookActive = backend == ActiveBackend.ROOT && hookActive,
            rootAvailable = rootAvail,
            shizukuRunning = shizukuRunning,
            shizukuAuthorized = shizukuAuth
        )
    }

    suspend fun exec(command: String, timeoutSec: Long = 15): ShellResult {
        return when (resolveActiveBackend(preferredMode)) {
            ActiveBackend.ROOT -> execRootDirect(command, timeoutSec)
            ActiveBackend.SHIZUKU -> execShizukuDirect(command, timeoutSec)
            ActiveBackend.NONE -> ShellResult(-1, "", "No privileged backend")
        }
    }

    suspend fun execRootOnly(command: String, timeoutSec: Long = 15): ShellResult {
        val mode = preferredMode
        if (mode == PrivilegeMode.SHIZUKU || mode == PrivilegeMode.BASIC) {
            return ShellResult(-1, "", "当前模式（${mode.label}）未启用 Root 权限")
        }
        if (!isRootAvailable()) {
            return ShellResult(-1, "", "需要 Root 权限")
        }
        return execRootDirect(command, timeoutSec)
    }

    suspend fun execRootOnlyWithStdin(
        command: String,
        stdinBytes: ByteArray,
        timeoutSec: Long = 15
    ): ShellResult {
        val mode = preferredMode
        if (mode == PrivilegeMode.SHIZUKU || mode == PrivilegeMode.BASIC) {
            return ShellResult(-1, "", "当前模式（${mode.label}）未启用 Root 权限")
        }
        if (!isRootAvailable()) {
            return ShellResult(-1, "", "需要 Root 权限")
        }
        return execRootDirectWithStdin(command, stdinBytes, timeoutSec)
    }

    private suspend fun execRootDirect(command: String, timeoutSec: Long): ShellResult =
        withContext(Dispatchers.IO) {
            try {
                val process = ProcessBuilder("su", "-c", command)
                    .redirectErrorStream(false)
                    .start()
                awaitProcess(process, timeoutSec)
            } catch (t: Throwable) {
                ShellResult(-1, "", t.message ?: "su execution failed")
            }
        }

    private suspend fun execRootDirectWithStdin(
        command: String,
        stdinBytes: ByteArray,
        timeoutSec: Long
    ): ShellResult = withContext(Dispatchers.IO) {
        try {
            val process = ProcessBuilder("su", "-c", command)
                .redirectErrorStream(false)
                .start()
            awaitProcess(process, timeoutSec, stdinBytes)
        } catch (t: Throwable) {
            ShellResult(-1, "", t.message ?: "su execution failed")
        }
    }

    private suspend fun execShizukuDirect(command: String, timeoutSec: Long): ShellResult =
        withContext(Dispatchers.IO) {
            try {
                if (!isShizukuAuthorized()) {
                    return@withContext ShellResult(-1, "", "Shizuku 未运行或未授权")
                }
                val method = shizukuNewProcessMethod
                    ?: return@withContext ShellResult(-1, "", "Shizuku newProcess unavailable")
                val process = method.invoke(null, arrayOf("sh", "-c", command), null, null) as? Process
                    ?: return@withContext ShellResult(-1, "", "Shizuku process creation failed")
                awaitProcess(process, timeoutSec)
            } catch (t: Throwable) {
                val rootCause = (t as? java.lang.reflect.InvocationTargetException)?.targetException ?: t
                ShellResult(-1, "", rootCause.message ?: rootCause.javaClass.simpleName)
            }
        }

    private suspend fun awaitProcess(
        process: Process,
        timeoutSec: Long,
        stdinBytes: ByteArray? = null
    ): ShellResult = coroutineScope {
        val stdinDeferred = if (stdinBytes != null) {
            async(Dispatchers.IO) {
                runCatching {
                    process.outputStream.use { out ->
                        out.write(stdinBytes)
                        out.flush()
                    }
                }
            }
        } else {
            null
        }
        val stdoutDeferred = async(Dispatchers.IO) {
            runCatching { process.inputStream.bufferedReader().use { it.readText() }.trim() }.getOrDefault("")
        }
        val stderrDeferred = async(Dispatchers.IO) {
            runCatching { process.errorStream.bufferedReader().use { it.readText() }.trim() }.getOrDefault("")
        }

        val finished = runCatching {
            process.waitFor(timeoutSec, TimeUnit.SECONDS)
        }.getOrDefault(false)

        if (!finished) {
            runCatching { process.destroyForcibly() }
            runCatching { process.outputStream.close() }
            runCatching { process.inputStream.close() }
            runCatching { process.errorStream.close() }
            stdinDeferred?.cancel()
            stdoutDeferred.cancel()
            stderrDeferred.cancel()
            return@coroutineScope ShellResult(-1, "", "Command timed out")
        }

        stdinDeferred?.await()
        val stdout = stdoutDeferred.await()
        val stderr = stderrDeferred.await()
        val code = runCatching { process.exitValue() }.getOrDefault(-1)
        ShellResult(code, stdout, stderr)
    }
}
