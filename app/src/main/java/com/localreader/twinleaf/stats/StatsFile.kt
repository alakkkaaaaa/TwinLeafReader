package com.localreader.twinleaf.stats

import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

internal class StatsFile(private val directory: File) {
    fun file(bookId: String): File = File(directory, "$bookId.json")

    private fun backupFile(bookId: String): File = File(directory, "$bookId.json.bak")

    fun listBookIds(): List<String> {
        val files = directory.listFiles() ?: return emptyList()
        return files.filter { file ->
            file.isFile &&
                file.name.endsWith(".json") &&
                !file.name.contains(".corrupt-") &&
                !file.name.contains(".unsupported-")
        }.map { it.name.removeSuffix(".json") }
    }

    fun read(bookId: String): String? {
        val target = file(bookId)
        if (!target.exists()) return null
        return target.readText(Charsets.UTF_8)
    }

    fun readBackup(bookId: String): String? {
        val backup = backupFile(bookId)
        if (!backup.exists()) return null
        return backup.readText(Charsets.UTF_8)
    }

    fun write(bookId: String, text: String) {
        if (!directory.exists() && !directory.mkdirs()) error("无法创建统计目录")
        val target = file(bookId)
        if (target.exists()) {
            Files.copy(target.toPath(), backupFile(bookId).toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        val tmp = File(directory, "$bookId.json.tmp")
        try {
            Files.write(tmp.toPath(), text.toByteArray(Charsets.UTF_8))
            try {
                Files.move(
                    tmp.toPath(),
                    target.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING,
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            } catch (_: IOException) {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } catch (error: Exception) {
            tmp.delete()
            throw error
        }
    }

    fun delete(bookId: String) {
        file(bookId).delete()
        backupFile(bookId).delete()
    }

    fun quarantine(bookId: String, suffix: String, timestamp: Long): File {
        val source = file(bookId)
        val destination = File(directory, "$bookId.$suffix-$timestamp.json")
        if (!source.exists()) return destination
        try {
            Files.move(source.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } catch (_: Exception) {
            source.copyTo(destination, overwrite = true)
            source.delete()
        }
        backupFile(bookId).delete()
        return destination
    }
}
