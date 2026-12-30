package cn.hx.plugin.junkcode.task

import cn.hx.plugin.junkcode.ext.JunkCodeConfig
import cn.hx.plugin.junkcode.utils.JunkUtil
import com.squareup.javapoet.MethodSpec
import com.squareup.javapoet.TypeSpec
import org.gradle.api.Action
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GenerationReportTest {
    @get:Rule
    val temp = TemporaryFolder()
    private val javaDir get() = temp.root.resolve("java")
    private val resDir get() = temp.root.resolve("res")
    private val output get() = temp.root.resolve("report.md")

    @Test
    fun measuresContentSeparatelyFromCounts() {
        val config = JunkCodeConfig("release").apply {
            packageCount = 1
            activityCountPerPackage = 2
            otherCountPerPackage = 1
            methodCountPerClass = 20
            methodGenerator = Action { it.addStatement("return") }
        }
        val report = GenerationReport(config)
        JunkUtil.generateActivity(javaDir, resDir, "example", "example.ui", config, report::record)
        JunkUtil.generateJava(javaDir, "example.ui", config, report::record)
        report.write(javaDir, resDir, output)
        val text = output.readText()
        assertTrue(text.contains("| 附加方法体 | 60 | 1 | 98.33% |"))
        assertTrue(text.contains("| 布局控件树 | 2 | 1 | 50.00% |"))
        assertTrue(text.contains("| Drawable 文件 | 0 | 0 | — |"))
    }

    @Test(expected = IllegalStateException::class)
    fun rejectsAnUndersizedClass() {
        val config = JunkCodeConfig("release").apply { methodCountPerClass = 20 }
        GenerationReport(config).record(TypeSpec.classBuilder("ShortClass")
            .addMethod(MethodSpec.methodBuilder("first").build()).build())
    }

    @Test(expected = IllegalStateException::class)
    fun rejectsOverwrittenJavaFiles() {
        val config = JunkCodeConfig("release").apply {
            packageCount = 1
            otherCountPerPackage = 2
            classNameCreator = Action { it.v2.append("Duplicate") }
        }
        val report = GenerationReport(config)
        JunkUtil.generateJava(javaDir, "example", config, report::record)
        report.write(javaDir, resDir, output)
    }

    @Test
    fun distinguishesNestedAndSiblingViews() {
        val config = JunkCodeConfig("custom").apply { resGenerator = Action {} }
        val layouts = resDir.resolve("layout").apply { mkdirs() }
        layouts.resolve("a.xml").writeText("<A><B/><C/></A>")
        layouts.resolve("b.xml").writeText("<A><B><C/></B></A>")
        GenerationReport(config).write(javaDir, resDir, output)
        assertTrue(output.readText().contains("| 布局控件树 | 2 | 2 | 0.00% |"))
    }
}
