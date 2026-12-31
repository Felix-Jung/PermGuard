package com.permguard.app.root

data class ShellResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String
) {
    val isSuccess: Boolean get() = exitCode == 0
}

/**
 * Backwards-compatible shell facade delegating to [PrivilegedShell] so all existing AppOps,
 * SensorService, and Location queries seamlessly work on both Root and Shizuku.
 * Use [execRootOnly] for operations that strictly require UID 0 (iptables, /data/system/permguard).
 */
object RootShell {

    suspend fun exec(command: String, timeoutSec: Long = 15): ShellResult =
        PrivilegedShell.exec(command, timeoutSec)

    suspend fun execRootOnly(command: String, timeoutSec: Long = 15): ShellResult =
        PrivilegedShell.execRootOnly(command, timeoutSec)

    suspend fun execRootOnlyWithStdin(
        command: String,
        stdinBytes: ByteArray,
        timeoutSec: Long = 15
    ): ShellResult = PrivilegedShell.execRootOnlyWithStdin(command, stdinBytes, timeoutSec)

    suspend fun isRootAvailable(): Boolean =
        PrivilegedShell.isRootAvailable()
}
