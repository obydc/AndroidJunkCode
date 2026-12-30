package cn.hx.plugin.junkcode.utils

import cn.hx.plugin.junkcode.ext.JunkCodeConfig
import org.gradle.api.Action
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import javax.xml.parsers.DocumentBuilderFactory

class CompactDefaultsTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val javaDir get() = temp.root.resolve("java")
    private val resDir get() = temp.root.resolve("res")

    private fun config(variant: String) = JunkCodeConfig(variant).apply {
        activityCountPerPackage = 2
        otherCountPerPackage = 2
        methodCountPerClass = 20
        resPrefix = "demo_"
        drawableCount = 3
    }

    private fun generate(config: JunkCodeConfig) {
        for (pkg in listOf("example.a", "example.b")) {
            assertEquals(2, JunkUtil.generateActivity(javaDir, resDir, "example", pkg, config).size)
            JunkUtil.generateJava(javaDir, pkg, config)
        }
        JunkUtil.generateDrawableFiles(resDir, config)
    }

    private fun files(dir: String) = resDir.resolve(dir).listFiles().orEmpty().toList()

    private fun checkMethods(vararg expected: Int) {
        val sources = javaDir.walkTopDown().filter { it.extension == "java" }.toList()
        assertEquals(8, sources.size)
        val signature = Regex("""(?m)^  (?:public static )?(?:void|Date) [a-z]+\(""")
        for (group in sources.groupBy { it.parentFile to it.name.endsWith("Activity.java") }.values) {
            assertEquals(expected.sorted(), group.map { signature.findAll(it.readText()).count() }.sorted())
            if (0 in expected) {
                val base = group.single { signature.containsMatchIn(it.readText()) }
                val child = group.single { it != base }
                assertTrue("extends ${base.nameWithoutExtension} {" in child.readText())
            }
        }
    }

    @Test
    fun debugCanOptOutPerVariant() {
        generate(config("debug").apply { compactDefaults = false })
        checkMethods(20, 20)
        assertEquals(4, files("layout").size)
        assertEquals(3, files("drawable").size)
        assertTrue(files("drawable").all { "<gradient" in it.readText() })
        assertTrue(files("color").isEmpty())
    }

    @Test
    fun releaseSharesOnlyTheDefaultResourcesAcrossPackages() {
        generate(config("release"))
        checkMethods(5, 0)
        val layout = files("layout").single().nameWithoutExtension
        val activities = javaDir.walkTopDown().filter { it.name.endsWith("Activity.java") }.toList()
        assertEquals(4, activities.size)
        assertEquals(2, activities.count { "R.layout.$layout)" in it.readText() })
        val color = files("color").single()
        val xml = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        assertEquals("gradient", xml.parse(color).documentElement.tagName)
        assertEquals(3, files("drawable").size)
        for (vector in files("drawable")) {
            val path = xml.parse(vector).getElementsByTagName("path").item(0)
            assertEquals("@color/${color.nameWithoutExtension}", path.attributes.getNamedItem("android:fillColor").nodeValue)
        }
    }

    @Test
    fun callbacksKeepTheirIndicesAndResources() {
        val indices = mutableListOf<Int>()
        val config = config("release").apply {
            methodNameCreator = Action {
                indices.add(it.v1)
                it.v2.append("method").append(it.v1)
            }
            activityCreator = Action {
                it.v2.append("Page").append(it.v1)
                it.v3.append("custom_").append(it.v1)
                it.v4.append("<FrameLayout />")
            }
            drawableCreator = Action {
                it.v2.append("icon_").append(it.v1)
                it.v3.append("<shape />")
            }
        }
        JunkUtil.generateActivity(javaDir, resDir, "example", "example.a", config)
        JunkUtil.generateJava(javaDir, "example.a", config)
        JunkUtil.generateDrawableFiles(resDir, config)
        assertEquals(List(4) { (0 until 20).toList() }.flatten(), indices)
        assertEquals(setOf("custom_0.xml", "custom_1.xml"), files("layout").map(File::getName).toSet())
        assertEquals(3, files("drawable").size)
        assertTrue(files("drawable").all { it.readText() == "<shape />" })
        assertTrue(files("color").isEmpty())
    }

    @Test
    fun noExtraFilesForExcludedActivitiesOrSingleDrawable() {
        val config = config("release").apply {
            compactDefaults = true
            excludeActivityJavaFile = true
            drawableCount = 1
        }
        assertTrue(JunkUtil.generateActivity(javaDir, resDir, "example", "example.a", config).isEmpty())
        assertFalse(javaDir.exists())
        assertEquals(2, files("layout").size)
        JunkUtil.generateDrawableFiles(resDir, config)
        assertTrue("<gradient" in files("drawable").single().readText())
        assertTrue(files("color").isEmpty())
    }

    @Test
    fun methodCallbackRunsForEveryConfiguredClassAndMethod() {
        var calls = 0
        val config = config("release").apply {
            methodGenerator = Action { calls++ }
        }
        generate(config)
        assertEquals(8 * 20, calls)
        checkMethods(20, 20)
        assertEquals(4, files("layout").size)
    }

    @Test
    fun zeroCountsDoNotCreatePlaceholderClassesOrResources() {
        val config = JunkCodeConfig("release").apply { compactDefaults = true }
        assertTrue(JunkUtil.generateActivity(javaDir, resDir, "example", "example.a", config).isEmpty())
        JunkUtil.generateJava(javaDir, "example.a", config)
        JunkUtil.generateDrawableFiles(resDir, config)
        assertFalse(resDir.exists())
        assertFalse(javaDir.exists())
    }

    @Test(expected = IOException::class)
    fun writeErrorsFailGeneration() {
        resDir.resolve("layout/blocked.xml").mkdirs()
        JunkUtil.generateLayout(resDir, "blocked")
    }
}
