package cn.hx.plugin.junkcode.task

import cn.hx.plugin.junkcode.ext.JunkCodeConfig
import com.squareup.javapoet.TypeSpec
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import javax.xml.parsers.SAXParserFactory

/** 每次生成任务单独采集。报告只保存数量，不记录源码、字符串或图片内容。 */
internal class GenerationReport(private val config: JunkCodeConfig) {
    private var classes = 0
    private var methods = 0
    private val bodies = mutableSetOf<String>()

    fun record(type: TypeSpec) {
        val extra = type.methodSpecs.filterNot { it.isConstructor || it.name == "onCreate" }
        if (config.typeGenerator == null) {
            check(extra.size == config.methodCountPerClass) {
                "生成类 ${type.name} 应有 ${config.methodCountPerClass} 个附加方法，实际 ${extra.size}"
            }
        }
        classes++
        methods += extra.size
        extra.forEach { bodies.add(it.code.toString()) }
    }

    fun write(javaDir: File, resDir: File, file: File) {
        val files = javaDir.walkTopDown().count { it.isFile && it.extension == "java" }
        val layouts = resDir.resolve("layout").listFiles().orEmpty().filter { it.extension == "xml" }
        val drawables = resDir.resolve("drawable").listFiles().orEmpty().filter { it.isFile }
        val customJava = config.javaGenerator != null
        val activities = config.packageCount * config.activityCountPerPackage
        val expected = config.packageCount * config.otherCountPerPackage +
            (if (config.excludeActivityJavaFile) 0 else activities)
        if (!customJava) {
            check(files == classes && classes == expected) {
                "Java 文件数量不符，预期 $expected，写入 $classes 次，实际 $files 个，请检查重名覆盖"
            }
            if (config.activityCreator == null && config.resGenerator == null) {
                check(layouts.size == activities) { "布局数量不符，预期 $activities，实际 ${layouts.size}" }
            }
        }
        if (config.resGenerator == null && config.drawableCreator == null) {
            check(drawables.size == config.drawableCount) { "Drawable 数量不符，预期 ${config.drawableCount}，实际 ${drawables.size}" }
        }

        val parser = SAXParserFactory.newInstance().apply {
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }.newSAXParser()
        val trees = layouts.map { layout ->
            val tree = StringBuilder()
            parser.parse(layout, object : DefaultHandler() {
                override fun startElement(uri: String, localName: String, qName: String, attributes: Attributes) {
                    tree.append('(').append(qName)
                }
                override fun endElement(uri: String, localName: String, qName: String) {
                    tree.append(')')
                }
            })
            tree.toString()
        }.toSet()
        val digest = MessageDigest.getInstance("SHA-256")
        val images = drawables.map { digest.digest(it.readBytes()).toList() }.toSet()
        val xmlCount = drawables.count { it.extension.equals("xml", ignoreCase = true) }
        val pngFiles = drawables.filter { it.extension.equals("png", ignoreCase = true) }
        val uniquePngs = pngFiles.map { digest.digest(it.readBytes()).toList() }.toSet()
        file.parentFile.mkdirs()
        file.writeText(buildString {
            appendLine("# ${config.name} 生成结果")
            appendLine()
            appendLine("Java 文件 $files 个。以下数据取自插件输出，编译和 R8 处理前统计。")
            appendLine()
            appendLine("| 项目 | 实际数量 | 不同内容数 | 重复率 |")
            appendLine("| --- | ---: | ---: | ---: |")
            if (!customJava) appendLine(row("附加方法体", methods, bodies.size))
            appendLine(row("布局控件树", layouts.size, trees.size))
            appendLine(row("Drawable 文件", drawables.size, images.size))
            appendLine()
            if (customJava) appendLine("自定义 Java 生成器未通过 JavaPoet 采集，方法不计入统计。")
            appendLine("方法按方法体文本比较，排除构造方法和 onCreate。布局按标签、层级及顺序比较，忽略属性。")
            appendLine("仅统计 layout 和 drawable 主目录。Drawable 按文件内容比较。每种内容首次出现不算重复。")
            if (pngFiles.isNotEmpty()) {
                val pngRate = String.format(Locale.ROOT, "%.2f%%", 100.0 * (pngFiles.size - uniquePngs.size) / pngFiles.size)
                appendLine("其中 Drawable 主目录含 XML 矢量 $xmlCount 个、PNG 位图 ${pngFiles.size} 个（PNG 不同内容 ${uniquePngs.size} 个，重复率 $pngRate）。")
            }
        })
    }

    private fun row(label: String, count: Int, unique: Int): String {
        val rate = if (count == 0) "—" else String.format(Locale.ROOT, "%.2f%%", 100.0 * (count - unique) / count)
        return "| $label | $count | $unique | $rate |"
    }
}
