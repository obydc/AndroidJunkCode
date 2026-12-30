package cn.hx.plugin.junkcode.utils

import java.io.File
import java.nio.file.Files
import java.nio.file.Path

/**
 * 增量同步写出器：内容未变化时跳过磁盘写入以保留 mtime，避免下游 javac/aapt2 无效重编；
 * 任务结束时通过 pruneStaleFiles 仅清理已不再生成的过期文件与空目录。
 */
class FileSyncWriter {
    private val writtenFiles = mutableSetOf<Path>()
    private val createdDirs = mutableSetOf<Path>()

    fun writeText(file: File, content: String) {
        writeBytes(file, content.toByteArray(Charsets.UTF_8))
    }

    fun writeBytes(file: File, bytes: ByteArray) {
        if (file.isDirectory) {
            // 与原有写入失败行为一致：目标是目录时直接触发 IOException。
            file.writeBytes(bytes)
            return
        }
        val path = file.toPath().toAbsolutePath().normalize()
        if (file.isFile && file.length() == bytes.size.toLong()) {
            val existing = Files.readAllBytes(path)
            if (existing.contentEquals(bytes)) {
                writtenFiles.add(path)
                return
            }
        }
        val parent = path.parent
        if (parent != null && createdDirs.add(parent) && !Files.isDirectory(parent)) {
            Files.createDirectories(parent)
        }
        Files.write(path, bytes)
        writtenFiles.add(path)
    }

    fun pruneStaleFiles(rootDir: File) {
        if (!rootDir.exists()) return
        val rootPath = rootDir.toPath().toAbsolutePath().normalize()
        val dirs = mutableListOf<File>()
        rootDir.walkBottomUp().forEach { entry ->
            if (entry.isFile) {
                val p = entry.toPath().toAbsolutePath().normalize()
                if (p !in writtenFiles) {
                    entry.delete()
                }
            } else if (entry.isDirectory) {
                dirs.add(entry)
            }
        }
        for (dir in dirs) {
            if (dir.toPath().toAbsolutePath().normalize() == rootPath) continue
            if (dir.listFiles().isNullOrEmpty()) {
                dir.delete()
            }
        }
    }
}
