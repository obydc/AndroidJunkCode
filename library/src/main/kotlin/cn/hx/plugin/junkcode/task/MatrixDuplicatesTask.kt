package cn.hx.plugin.junkcode.task

import org.gradle.api.DefaultTask
import org.gradle.api.Project
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import java.io.File
import java.security.MessageDigest

internal fun Project.registerMatrixReport() {
    val base = layout.projectDirectory
    val output = layout.buildDirectory.file("reports/matrix/duplicates.md")
    val modules = subprojects.map { it.projectDir }.filter { it.toPath().startsWith(projectDir.toPath()) }
    val sourceTrees = modules.map { module ->
        fileTree(module) { tree ->
            tree.include("src/*/java/**/*.java", "src/*/java/**/*.kt", "src/*/kotlin/**/*.kt", "src/*/kotlin/**/*.java")
            tree.include("src/*/res/layout*/*.xml")
            for (ext in listOf("xml", "png", "jpg", "jpeg", "webp")) {
                tree.include("src/*/res/drawable*/*.$ext", "src/*/res/mipmap*/*.$ext")
            }
            tree.exclude("src/test*/**", "src/androidTest*/**")
        }
    }
    tasks.register("matrixDuplicates", MatrixDuplicatesTask::class.java) { task ->
        task.group = "verification"
        task.description = "Report duplicate sources, layouts and images across modules."
        task.root.set(base)
        task.sources.from(sourceTrees)
        task.report.set(output)
    }
}

@DisableCachingByDefault(because = "The report contains local project paths.")
abstract class MatrixDuplicatesTask : DefaultTask() {
    @get:Internal
    abstract val root: DirectoryProperty

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.ABSOLUTE)
    abstract val sources: ConfigurableFileCollection

    @get:OutputFile
    abstract val report: RegularFileProperty

    @TaskAction
    fun scan() {
        val output = report.get().asFile
        val groups = findDuplicates(root.get().asFile, sources.files)
        output.parentFile.mkdirs()
        output.bufferedWriter().use { writer ->
            writer.appendLine("# 跨模块重复文件候选")
            writer.appendLine()
            writer.appendLine("源码仅忽略独立的包声明行和换行符。布局与图片按原始内容匹配。人工核对后再提取公共实现。")
            writer.appendLine()
            writer.appendLine("共 ${groups.size} 组，按涉及模块数从多到少排列。")
            for (paths in groups) {
                writer.appendLine()
                writer.appendLine("## ${paths.first().substringAfterLast('/')}（${paths.size} 个文件）")
                paths.forEach { writer.appendLine("- `$it`") }
            }
        }
        logger.lifecycle("Matrix duplicates: ${groups.size} groups. Report: $output")
    }
}

private val packageLine = Regex("""(?m)^[ \t]*package[ \t]+[\w.]+[ \t]*;?[ \t]*(?:\n|$)""")

// 只保留摘要和相对路径。排除单一模块内部的多套资源，避免把横竖屏或不同分辨率当成多端重复。
internal fun findDuplicates(root: File, files: Set<File>): List<List<String>> {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    val groups = mutableMapOf<Pair<String, String>, MutableList<String>>()
    for (file in files) {
        val path = file.relativeTo(root).invariantSeparatorsPath
        val source = file.extension == "kt" || file.extension == "java"
        val hash = if (source) {
            val text = file.readText().replace("\r\n", "\n")
            val body = packageLine.replaceFirst(text, "")
            if (body.isBlank()) continue
            digest.digest(body.toByteArray())
        } else {
            if (file.length() == 0L) continue
            file.inputStream().use { input ->
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
            }
            digest.digest()
        }
        val key = file.extension to java.util.Base64.getEncoder().encodeToString(hash)
        groups.getOrPut(key) { mutableListOf() }.add(path)
    }
    return groups.values.map { it.sorted() }
        .groupBy { paths -> paths.map { it.substringBefore("/src/") }.distinct().size }
        .filterKeys { it > 1 }
        .toSortedMap(reverseOrder())
        .flatMap { (_, groups) -> groups.sortedBy { it.first() } }
}
