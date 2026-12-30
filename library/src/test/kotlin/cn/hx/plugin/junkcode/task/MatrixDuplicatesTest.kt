package cn.hx.plugin.junkcode.task

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MatrixDuplicatesTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun ignoresPackageAndLineEndingsButKeepsImportsAndBodies() {
        val root = temp.root
        val files = listOf("one", "two", "other").map { module ->
            root.resolve("$module/src/main/java/Item.java").apply {
                parentFile.mkdirs()
                val body = if (module == "other") "class Item { int value; }" else "class Item {}"
                val newline = if (module == "two") "\r\n" else "\n"
                writeText("package $module;$newline$body$newline")
            }
        }
        val expected = listOf("one/src/main/java/Item.java", "two/src/main/java/Item.java")
        assertEquals(listOf(expected), findDuplicates(root, files.reversed().toSet()))
    }

    @Test
    fun onlyReportsContentSharedAcrossModules() {
        val root = temp.root
        val paths = listOf("a/src/main/res/layout/list.xml", "a/src/main/res/layout-land/list.xml",
            "b/src/main/res/layout/detail.xml")
        val files = paths.map { path ->
            root.resolve(path).apply {
                parentFile.mkdirs()
                writeText("<FrameLayout />")
            }
        }
        assertEquals(0, findDuplicates(root, files.take(2).toSet()).size)
        assertEquals(listOf(paths.sorted()), findDuplicates(root, files.toSet()))
    }
}
