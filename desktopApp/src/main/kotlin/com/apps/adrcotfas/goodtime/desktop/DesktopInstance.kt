// SPDX-License-Identifier: GPL-3.0-or-later
package com.apps.adrcotfas.goodtime.desktop

import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.WinReg
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.file.FileAlreadyExistsException
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.nio.file.StandardWatchEventKinds.ENTRY_CREATE
import java.nio.file.StandardWatchEventKinds.ENTRY_MODIFY
import java.nio.file.WatchService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

private const val launchSignal = "show-window.signal"

internal class DesktopInstance private constructor(
    private val channel: FileChannel,
    private val lock: FileLock,
    private val watcher: WatchService,
) : AutoCloseable {
    suspend fun watchForLaunches(restore: () -> Unit) {
        while (true) {
            val key = runInterruptible(Dispatchers.IO) { watcher.take() }
            val launch = key.pollEvents().any { it.context() == Path.of(launchSignal) }
            if (!key.reset()) return
            if (launch) restore()
        }
    }

    override fun close() {
        watcher.close()
        lock.close()
        channel.close()
    }

    companion object {
        fun open(directory: Path): DesktopInstance? {
            Files.createDirectories(directory)
            val watcher = FileSystems.getDefault().newWatchService()
            try {
                directory.register(watcher, ENTRY_CREATE, ENTRY_MODIFY)
                val channel = FileChannel.open(
                    directory.resolve("application.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                )
                try {
                    val lock = channel.tryLock()
                    if (lock != null) return DesktopInstance(channel, lock, watcher)
                    Files.writeString(directory.resolve(launchSignal), java.time.Instant.now().toString())
                } catch (error: Exception) {
                    channel.close()
                    throw error
                }
                channel.close()
                watcher.close()
                return null
            } catch (error: Exception) {
                watcher.close()
                throw error
            }
        }
    }
}

internal fun installDesktopShortcut(folders: List<String>) {
    require(folders.size == 2)
    val start = Path.of(folders[0]).resolve("Goodtime-L (gtl).lnk")
    val desktop = Path.of(folders[1]).resolve("Goodtime-L.lnk")
    try {
        Files.copy(start, desktop)
        Advapi32Util.registrySetStringValue(
            WinReg.HKEY_CURRENT_USER, "Software\\Goodtime-L\\Installer", "DesktopShortcut", "1",
        )
    } catch (_: FileAlreadyExistsException) {
        // Retain a shortcut the user already has on the desktop.
    }
}
