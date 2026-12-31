package cn.hx.plugin.junkcode.utils

import cn.hx.plugin.junkcode.ext.JunkCodeConfig
import cn.hx.plugin.junkcode.task.GenerationReport
import org.gradle.api.Action
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import javax.imageio.ImageIO
import javax.tools.ToolProvider
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.random.Random

class ContentDiversityTest {
    @get:Rule
    val temp = TemporaryFolder()

    private fun runGeneration(
        root: File,
        namespace: String,
        config: JunkCodeConfig,
        writer: FileSyncWriter? = null
    ): GenerationResult {
        val javaDir = root.resolve("java")
        val resDir = root.resolve("res")
        val reportFile = root.resolve("report.md")
        val javaRng = Random(JunkUtil.deriveSeed(namespace, config, "java"))
        val layoutRng = Random(JunkUtil.deriveSeed(namespace, config, "layout"))
        val drawableRng = Random(JunkUtil.deriveSeed(namespace, config, "drawable"))
        val stringRng = Random(JunkUtil.deriveSeed(namespace, config, "string"))
        val valuesRng = Random(JunkUtil.deriveSeed(namespace, config, "values"))
        val report = GenerationReport(config)
        val bodies = mutableListOf<String>()
        val recorder: (com.squareup.javapoet.TypeSpec) -> Unit = { spec ->
            report.record(spec)
            spec.methodSpecs
                .filterNot { it.isConstructor || it.name == "onCreate" }
                .forEach { bodies.add(it.code.toString()) }
        }

        val drawableNames = JunkUtil.generateDrawableFiles(resDir, config, drawableRng, writer)
        val stringNames = JunkUtil.generateStringsFile(resDir, config, stringRng, writer)
        val valuesPalette = JunkUtil.generateValuesFiles(resDir, config, valuesRng, writer)
        JunkUtil.generateKeep(resDir, config, writer)

        val usedLayoutTrees = mutableSetOf<String>()
        val callableTargets = mutableListOf<CallableTarget>()
        val activities = mutableListOf<String>()
        for (i in 0 until config.packageCount) {
            val pkg = "${config.packageBase}.${JunkUtil.generateName(i, javaRng)}"
            JunkUtil.generateJava(
                javaDir = javaDir,
                packageName = pkg,
                config = config,
                onClassWritten = recorder,
                rng = javaRng,
                writer = writer,
                callableTargets = callableTargets
            )
            activities.addAll(
                JunkUtil.generateActivity(
                    javaDir = javaDir,
                    resDir = resDir,
                    namespace = namespace,
                    packageName = pkg,
                    config = config,
                    onClassWritten = recorder,
                    usedLayoutTrees = usedLayoutTrees,
                    drawableNames = drawableNames,
                    stringNames = stringNames,
                    javaRng = javaRng,
                    layoutRng = layoutRng,
                    writer = writer,
                    valuesPalette = valuesPalette,
                    callableTargets = callableTargets
                )
            )
        }
        JunkUtil.generateManifest(root.resolve("AndroidManifest.xml"), activities, writer)
        report.write(javaDir, resDir, reportFile)
        return GenerationResult(
            javaDir = javaDir,
            resDir = resDir,
            reportText = reportFile.readText(),
            methodBodies = bodies,
            layoutTrees = usedLayoutTrees,
            drawableNames = drawableNames.toSet(),
            stringNames = stringNames.toSet(),
            valuesPalette = valuesPalette,
            callableTargets = callableTargets
        )
    }

    private data class GenerationResult(
        val javaDir: File,
        val resDir: File,
        val reportText: String,
        val methodBodies: List<String>,
        val layoutTrees: Set<String>,
        val drawableNames: Set<String>,
        val stringNames: Set<String>,
        val valuesPalette: ValuesPalette,
        val callableTargets: List<CallableTarget>
    )

    private fun scaleConfig(variant: String, pkgBase: String, prefix: String, seed: Long? = null) =
        JunkCodeConfig(variant).apply {
            packageBase = pkgBase
            packageCount = 5
            activityCountPerPackage = 10
            otherCountPerPackage = 20
            methodCountPerClass = 20
            resPrefix = prefix
            drawableCount = 100
            stringCount = 100
            this.seed = seed
        }

    @Test
    fun largeScaleDiversityAndReportMetrics() {
        val cfg = scaleConfig("alphaRelease", "com.example.alpha.ui", "alpha_")
        val result = runGeneration(temp.newFolder("scale"), "com.example.alpha", cfg)

        assertEquals(3000, result.methodBodies.size)
        val uniqueBodies = result.methodBodies.toSet().size
        val methodDupRate = 100.0 * (result.methodBodies.size - uniqueBodies) / result.methodBodies.size
        assertTrue(
            "Expected method dup rate < 1.0%, got ${String.format(Locale.ROOT, "%.2f%%", methodDupRate)} ($uniqueBodies/${result.methodBodies.size})",
            methodDupRate < 1.0
        )
        assertTrue("Report missing 0.00% layout dup rate:\n${result.reportText}", "| 布局控件树 | 50 | 50 | 0.00% |" in result.reportText)
        assertTrue("Report missing 0.00% drawable dup rate:\n${result.reportText}", "| Drawable 文件 | 100 | 100 | 0.00% |" in result.reportText)

        // 无异常抛出、无 try/catch、无控制台输出副作用
        for (body in result.methodBodies) {
            assertFalse("Unexpected throw in method body: $body", "throw " in body)
            assertFalse("Unexpected try block in method body: $body", "try {" in body)
            assertFalse("Unexpected System.out in method body: $body", "System.out" in body)
            assertFalse("Unexpected System.err in method body: $body", "System.err" in body)
        }

        // 所有 Drawable 按 50/50 拆分：50 个 XML pathData 组合唯一 + 50 个合法且哈希唯一的 PNG
        val dbf = DocumentBuilderFactory.newInstance()
        val drawableFiles = result.resDir.resolve("drawable").listFiles().orEmpty()
        assertEquals(100, drawableFiles.size)
        val xmlDrawables = drawableFiles.filter { it.extension == "xml" }
        val pngDrawables = drawableFiles.filter { it.extension == "png" }
        assertEquals(50, xmlDrawables.size)
        assertEquals(50, pngDrawables.size)
        val pathCombos = xmlDrawables.map { file ->
            val paths = dbf.newDocumentBuilder().parse(file).getElementsByTagName("path")
            (0 until paths.length).joinToString("||") { idx ->
                paths.item(idx).attributes.getNamedItem("android:pathData").nodeValue
            }
        }.toSet()
        assertEquals(50, pathCombos.size)
        val digest = MessageDigest.getInstance("SHA-256")
        val pngHashes = pngDrawables.map { file ->
            val img = ImageIO.read(file)
            assertTrue("Failed to decode PNG ${file.name}", img != null && img.width in 24..64 && img.height in 24..64)
            digest.digest(file.readBytes()).toList()
        }.toSet()
        assertEquals(50, pngHashes.size)
        assertTrue(
            "Report missing XML/PNG breakdown:\n${result.reportText}",
            "XML 矢量 50 个、PNG 位图 50 个（PNG 不同内容 50 个，重复率 0.00%）" in result.reportText
        )

        // 布局确实引用了生成的 @drawable/、@string/、@color/、@dimen/、@style/，且全部引用真实存在
        val drawableRef = Regex("""@drawable/([a-zA-Z0-9_]+)""")
        val stringRef = Regex("""@string/([a-zA-Z0-9_]+)""")
        val colorRef = Regex("""@color/([a-zA-Z0-9_]+)""")
        val dimenRef = Regex("""@dimen/([a-zA-Z0-9_]+)""")
        val styleRef = Regex("""style="@style/([a-zA-Z0-9_]+)"""")
        val allColors = result.valuesPalette.colorNames.toSet()
        val allDimens = (result.valuesPalette.dimenNames + result.valuesPalette.textSizeNames).toSet()
        val allStyles = (result.valuesPalette.textStyleNames + result.valuesPalette.containerStyleNames).toSet()
        var foundDrawableRef = false
        var foundStringRef = false
        var foundColorRef = false
        var foundDimenRef = false
        var foundStyleRef = false
        for (layout in result.resDir.resolve("layout").listFiles().orEmpty()) {
            val content = layout.readText()
            for (m in drawableRef.findAll(content)) {
                foundDrawableRef = true
                assertTrue("Dangling drawable ref ${m.groupValues[1]}", m.groupValues[1] in result.drawableNames)
            }
            for (m in stringRef.findAll(content)) {
                foundStringRef = true
                assertTrue("Dangling string ref ${m.groupValues[1]}", m.groupValues[1] in result.stringNames)
            }
            for (m in colorRef.findAll(content)) {
                foundColorRef = true
                assertTrue("Dangling color ref ${m.groupValues[1]}", m.groupValues[1] in allColors)
            }
            for (m in dimenRef.findAll(content)) {
                foundDimenRef = true
                assertTrue("Dangling dimen ref ${m.groupValues[1]}", m.groupValues[1] in allDimens)
            }
            for (m in styleRef.findAll(content)) {
                foundStyleRef = true
                assertTrue("Dangling style ref ${m.groupValues[1]}", m.groupValues[1] in allStyles)
            }
        }
        assertTrue("Expected layouts to reference generated drawables", foundDrawableRef)
        assertTrue("Expected layouts to reference generated strings", foundStringRef)
        assertTrue("Expected layouts to reference generated colors", foundColorRef)
        assertTrue("Expected layouts to reference generated dimens", foundDimenRef)
        assertTrue("Expected layouts to reference generated styles", foundStyleRef)

        // DAG 调用链校验：目标最大深度 <= 1，且绝大多数普通类具有入边调用
        assertTrue("Expected callable targets to be collected", result.callableTargets.isNotEmpty())
        assertTrue(
            "Expected all callable targets depth <= 1",
            result.callableTargets.all { it.depth <= 1 }
        )
        val classesWithTarget = result.callableTargets.groupBy { "${it.packageName}.${it.className}" }
        assertEquals(100, classesWithTarget.size)
        val coveredClasses = classesWithTarget.count { (_, targets) -> targets.any { it.inDegree > 0 } }
        assertTrue(
            "Expected > 80% normal classes to have incoming calls, got $coveredClasses/${classesWithTarget.size}",
            coveredClasses > 80
        )
    }

    @Test
    fun generatedJavaCompilesWithJavac() {
        val root = temp.newFolder("compile")
        val cfg = scaleConfig("demoRelease", "com.example.demo.releaseui", "demo_")
        val result = runGeneration(root, "com.example.demo", cfg)

        // 生成极简 Android stub 与 R.java（包含全部生成的 layout 与 id 常量）
        val stubsDir = root.resolve("stubs")
        writeStub(stubsDir, "android/os/Bundle.java", "package android.os; public class Bundle {}")
        writeStub(
            stubsDir,
            "android/view/View.java",
            "package android.view; public class View { public void setTag(Object tag) {} }"
        )
        writeStub(
            stubsDir,
            "android/app/Activity.java",
            """
            package android.app;
            import android.os.Bundle;
            import android.view.View;
            public class Activity {
                protected void onCreate(Bundle savedInstanceState) {}
                public void setContentView(int layoutResID) {}
                public View findViewById(int id) { return null; }
            }
            """.trimIndent()
        )
        val layoutNames = result.resDir.resolve("layout").listFiles().orEmpty().map { it.nameWithoutExtension }.sorted()
        val idRegex = Regex("""@\+id/([a-z0-9_]+)""")
        val allIds = result.resDir.resolve("layout").listFiles().orEmpty()
            .flatMap { f -> idRegex.findAll(f.readText()).map { it.groupValues[1] }.toList() }
            .toSortedSet()
        val rSource = buildString {
            appendLine("package com.example.demo;")
            appendLine("public final class R {")
            appendLine("    public static final class layout {")
            layoutNames.forEachIndexed { idx, name -> appendLine("        public static final int $name = ${0x7f010000 + idx};") }
            appendLine("    }")
            appendLine("    public static final class id {")
            allIds.forEachIndexed { idx, name -> appendLine("        public static final int $name = ${0x7f020000 + idx};") }
            appendLine("    }")
            appendLine("}")
        }
        writeStub(stubsDir, "com/example/demo/R.java", rSource)

        val outClasses = root.resolve("classes").apply { mkdirs() }
        val sources = (result.javaDir.walkTopDown() + stubsDir.walkTopDown())
            .filter { it.isFile && it.extension == "java" }
            .map { it.absolutePath }
            .toList()
        val compiler = ToolProvider.getSystemJavaCompiler()
        val err = ByteArrayOutputStream()
        val args = listOf("-encoding", "UTF-8", "-d", outClasses.absolutePath) + sources
        val exitCode = compiler.run(null, null, err, *args.toTypedArray())
        assertEquals("javac failed:\n${err.toString("UTF-8")}", 0, exitCode)
    }

    @Test
    fun generatedXmlFollowsAndroidLayoutRules() {
        val cfg = scaleConfig("release", "com.example.xmlcheck.ui", "xml_")
        val result = runGeneration(temp.newFolder("xml"), "com.example.xmlcheck", cfg)
        val db = DocumentBuilderFactory.newInstance().newDocumentBuilder()

        for (drawable in result.resDir.resolve("drawable").listFiles().orEmpty()) {
            if (drawable.extension == "xml") {
                val doc = db.parse(drawable)
                assertEquals("vector", doc.documentElement.tagName)
            } else {
                assertEquals("png", drawable.extension)
                val img = ImageIO.read(drawable)
                assertTrue("Invalid PNG ${drawable.name}", img != null && img.width in 24..64 && img.height in 24..64)
            }
        }
        for (color in result.resDir.resolve("color").listFiles().orEmpty()) {
            val doc = db.parse(color)
            assertEquals("gradient", doc.documentElement.tagName)
        }
        for (layout in result.resDir.resolve("layout").listFiles().orEmpty()) {
            val doc = db.parse(layout)
            val seenIds = mutableSetOf<String>()
            validateElement(doc.documentElement, seenIds, layout.name)
        }
    }

    private fun validateElement(el: Element, seenIds: MutableSet<String>, layoutName: String) {
        assertTrue(
            "$layoutName <${el.tagName}> missing layout_width",
            el.hasAttribute("android:layout_width")
        )
        assertTrue(
            "$layoutName <${el.tagName}> missing layout_height",
            el.hasAttribute("android:layout_height")
        )
        if (el.hasAttribute("android:id")) {
            val id = el.getAttribute("android:id")
            assertTrue("$layoutName duplicate id $id", seenIds.add(id))
        }
        val childElements = (0 until el.childNodes.length)
            .map { el.childNodes.item(it) }
            .filterIsInstance<Element>()
        if (el.tagName == "ScrollView" || el.tagName == "HorizontalScrollView") {
            assertEquals(
                "$layoutName <${el.tagName}> must have exactly 1 direct child",
                1,
                childElements.size
            )
        }
        for (child in childElements) {
            validateElement(child, seenIds, layoutName)
        }
    }

    @Test
    fun reproduciblePerAppAndDifferentAcrossApps() {
        val cfgA1 = scaleConfig("alphaRelease", "com.example.alpha.ui", "alpha_")
        val cfgA2 = scaleConfig("alphaRelease", "com.example.alpha.ui", "alpha_")
        val resA1 = runGeneration(temp.newFolder("a1"), "com.example.alpha", cfgA1)
        val resA2 = runGeneration(temp.newFolder("a2"), "com.example.alpha", cfgA2)

        assertEquals(snapshotFiles(resA1.javaDir), snapshotFiles(resA2.javaDir))
        assertEquals(snapshotFiles(resA1.resDir), snapshotFiles(resA2.resDir))

        val cfgB = scaleConfig("betaRelease", "com.example.beta.ui", "beta_")
        val resB = runGeneration(temp.newFolder("b"), "com.example.beta", cfgB)

        val bodySetA = resA1.methodBodies.toSet()
        val bodySetB = resB.methodBodies.toSet()
        val bodyOverlap = bodySetA.intersect(bodySetB).size
        assertTrue("Expected low method overlap across apps, got $bodyOverlap", bodyOverlap < 50)
        val layoutOverlap = resA1.layoutTrees.intersect(resB.layoutTrees).size
        assertTrue(
            "Expected low layout tree overlap across apps, got $layoutOverlap",
            layoutOverlap < 5
        )
        val gradA = resA1.resDir.resolve("color").listFiles()!!.single().readText()
        val gradB = resB.resDir.resolve("color").listFiles()!!.single().readText()
        assertNotEquals("Expected distinct shared gradients across apps", gradA, gradB)

        // 同一应用修改 seed 产生不同内容
        val cfgASeed = scaleConfig("alphaRelease", "com.example.alpha.ui", "alpha_", seed = 20261230L)
        val resASeed = runGeneration(temp.newFolder("a_seed"), "com.example.alpha", cfgASeed)
        assertNotEquals(resA1.layoutTrees, resASeed.layoutTrees)
        assertNotEquals(gradA, resASeed.resDir.resolve("color").listFiles()!!.single().readText())
    }

    @Test
    fun incrementalWriterSkipsUnchangedAndPrunesStale() {
        val dir = temp.newFolder("inc")
        val keepFile = dir.resolve("sub/keep.java")
        val staleFile = dir.resolve("old/stale.java")

        val writer1 = FileSyncWriter()
        writer1.writeText(keepFile, "class Keep {}")
        writer1.writeText(staleFile, "class Stale {}")
        assertTrue(keepFile.isFile)
        assertTrue(staleFile.isFile)

        val oldTime = 1_700_000_000_000L
        assertTrue(keepFile.setLastModified(oldTime))

        val writer2 = FileSyncWriter()
        writer2.writeText(keepFile, "class Keep {}")
        writer2.pruneStaleFiles(dir)

        assertEquals("Unchanged file must not be rewritten", oldTime, keepFile.lastModified())
        assertFalse("Stale file must be deleted", staleFile.exists())
        assertFalse("Empty stale directory must be deleted", staleFile.parentFile.exists())
    }

    @Test
    fun customCallbacksTakePriorityAndAreDetected() {
        assertFalse(JunkCodeConfig("release").hasCustomCallbacks())
        assertTrue(JunkCodeConfig("release").apply { methodGenerator = Action {} }.hasCustomCallbacks())
        assertTrue(JunkCodeConfig("release").apply { typeGenerator = Action {} }.hasCustomCallbacks())
        assertTrue(JunkCodeConfig("release").apply { activityCreator = Action {} }.hasCustomCallbacks())
        assertTrue(JunkCodeConfig("release").apply { drawableCreator = Action {} }.hasCustomCallbacks())
        assertTrue(JunkCodeConfig("release").apply { stringCreator = Action {} }.hasCustomCallbacks())
        assertTrue(JunkCodeConfig("release").apply { javaGenerator = Action {} }.hasCustomCallbacks())
        assertTrue(JunkCodeConfig("release").apply { resGenerator = Action {} }.hasCustomCallbacks())
        assertTrue(JunkCodeConfig("release").apply { manifestGenerator = Action {} }.hasCustomCallbacks())

        val cfg = JunkCodeConfig("release").apply {
            packageBase = "com.example.custom"
            packageCount = 1
            activityCountPerPackage = 1
            otherCountPerPackage = 1
            methodCountPerClass = 3
            drawableCount = 2
            stringCount = 2
            stringCreator = Action { args ->
                args.v2.append("custom_str_").append(args.v1)
                args.v3.append("val_").append(args.v1)
            }
            drawableCreator = Action { args ->
                args.v2.append("custom_drw_").append(args.v1)
                args.v3.append("<shape />")
            }
        }
        val res = runGeneration(temp.newFolder("custom"), "com.example.custom", cfg)
        assertTrue(res.drawableNames.isEmpty())
        assertTrue(res.stringNames.isEmpty())
        assertEquals(setOf("custom_drw_0.xml", "custom_drw_1.xml"), res.resDir.resolve("drawable").listFiles()!!.map { it.name }.toSet())
        val stringsXml = res.resDir.resolve("values/strings.xml").readText()
        assertTrue("custom_str_0" in stringsXml && "custom_str_1" in stringsXml)
    }

    @Test
    fun variantNameIsCacheInputAndDifferentiatesSameModuleFlavors() {
        val getName = JunkCodeConfig::class.java.getMethod("getName")
        assertTrue(
            "JunkCodeConfig.name must be annotated @get:Input for Gradle Build Cache isolation",
            getName.isAnnotationPresent(org.gradle.api.tasks.Input::class.java)
        )
        assertFalse(
            "JunkCodeConfig.name must not be annotated @get:Internal",
            getName.isAnnotationPresent(org.gradle.api.tasks.Internal::class.java)
        )

        val cfgA = scaleConfig("flavorARelease", "com.example.shared.ui", "shared_").apply {
            generateObfuscationDictionary = true
        }
        val cfgB = scaleConfig("flavorBRelease", "com.example.shared.ui", "shared_").apply {
            generateObfuscationDictionary = true
        }
        assertNotEquals(
            JunkUtil.deriveSeed("com.example.shared", cfgA, "java"),
            JunkUtil.deriveSeed("com.example.shared", cfgB, "java")
        )
        assertNotEquals(
            JunkUtil.deriveSeed("com.example.shared", cfgA, "dict"),
            JunkUtil.deriveSeed("com.example.shared", cfgB, "dict")
        )

        val rootA = temp.newFolder("flavorA")
        val rootB = temp.newFolder("flavorB")
        val resA = runGeneration(rootA, "com.example.shared", cfgA)
        val resB = runGeneration(rootB, "com.example.shared", cfgB)
        assertTrue(resA.reportText.startsWith("# flavorARelease 生成结果"))
        assertTrue(resB.reportText.startsWith("# flavorBRelease 生成结果"))

        val rulesA = rootA.resolve("proguard-rules.pro")
        val rulesB = rootB.resolve("proguard-rules.pro")
        JunkUtil.generateProguard(rulesA, listOf("com.example.shared.ui"), cfgA, Random(JunkUtil.deriveSeed("com.example.shared", cfgA, "dict")))
        JunkUtil.generateProguard(rulesB, listOf("com.example.shared.ui"), cfgB, Random(JunkUtil.deriveSeed("com.example.shared", cfgB, "dict")))
        assertNotEquals(
            rulesA.resolveSibling("dict.txt").readText(),
            rulesB.resolveSibling("dict.txt").readText()
        )
    }

    @Test
    fun splitsDrawablesFiftyFiftyWithCompactValidPngs() {
        val expectations = listOf(0 to (0 to 0), 1 to (1 to 0), 2 to (1 to 1), 3 to (2 to 1), 600 to (300 to 300))
        val digest = MessageDigest.getInstance("SHA-256")
        for ((total, counts) in expectations) {
            val (expectedXml, expectedPng) = counts
            val dir = temp.newFolder("split_$total")
            val cfg = JunkCodeConfig("splitRelease").apply {
                resPrefix = "s_"
                drawableCount = total
            }
            val names = JunkUtil.generateDrawableFiles(dir, cfg, Random(JunkUtil.deriveSeed("com.example.split", cfg, "drawable")))
            assertEquals(total, names.size)
            val all = dir.resolve("drawable").listFiles().orEmpty()
            assertEquals(total, all.size)
            val xmls = all.filter { it.extension == "xml" }
            val pngs = all.filter { it.extension == "png" }
            assertEquals("total=$total xml", expectedXml, xmls.size)
            assertEquals("total=$total png", expectedPng, pngs.size)
            val colorFiles = dir.resolve("color").listFiles().orEmpty()
            assertEquals("total=$total shared gradient", if (expectedXml > 1) 1 else 0, colorFiles.size)

            if (total == 600) {
                val totalBytes = pngs.sumOf { it.length() }
                println("Generated 300 PNGs total size: $totalBytes bytes (avg ${totalBytes / 300} bytes)")
                assertTrue("Expected 300 PNGs < 512 KB, got $totalBytes bytes", totalBytes < 512 * 1024L)
                val pixelHashes = pngs.map { file ->
                    val img = ImageIO.read(file)
                    assertTrue("Invalid PNG ${file.name}", img != null && img.width in 24..64 && img.height in 24..64)
                    val pixels = img.getRGB(0, 0, img.width, img.height, null, 0, img.width)
                    digest.update(img.width.toByte())
                    digest.update(img.height.toByte())
                    for (px in pixels) {
                        digest.update((px shr 16).toByte())
                        digest.update((px shr 8).toByte())
                        digest.update(px.toByte())
                    }
                    digest.digest().toList()
                }.toSet()
                assertEquals(300, pixelHashes.size)

                // 跨应用差异化 + 同应用可复现
                val dirAgain = temp.newFolder("split_600_again")
                JunkUtil.generateDrawableFiles(dirAgain, cfg, Random(JunkUtil.deriveSeed("com.example.split", cfg, "drawable")))
                val pngMap1 = pngs.associate { it.name to it.readBytes().toList() }
                val pngMap2 = dirAgain.resolve("drawable").listFiles().orEmpty()
                    .filter { it.extension == "png" }.associate { it.name to it.readBytes().toList() }
                assertEquals(pngMap1, pngMap2)

                val cfgOther = JunkCodeConfig("splitRelease").apply {
                    resPrefix = "s_"
                    drawableCount = 600
                }
                val dirOther = temp.newFolder("split_600_other")
                JunkUtil.generateDrawableFiles(dirOther, cfgOther, Random(JunkUtil.deriveSeed("com.example.other", cfgOther, "drawable")))
                val otherHashes = dirOther.resolve("drawable").listFiles().orEmpty()
                    .filter { it.extension == "png" }
                    .map { digest.digest(it.readBytes()).toList() }
                    .toSet()
                val rawHashes = pngs.map { digest.digest(it.readBytes()).toList() }.toSet()
                assertTrue("Expected distinct PNGs across apps", rawHashes.intersect(otherHashes).isEmpty())
            }
        }
    }

    @Test
    fun valuesResourcesAndRenameSourceFileAttribute() {
        val dir = temp.newFolder("values_check")
        val cfg = scaleConfig("alphaRelease", "com.example.alpha.ui", "alpha_")
        val res = runGeneration(dir, "com.example.alpha", cfg)
        val db = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        val colorsXml = res.resDir.resolve("values/alpha_junk_colors.xml")
        val dimensXml = res.resDir.resolve("values/alpha_junk_dimens.xml")
        val stylesXml = res.resDir.resolve("values/alpha_junk_styles.xml")
        assertTrue(colorsXml.isFile && dimensXml.isFile && stylesXml.isFile)
        assertEquals("resources", db.parse(colorsXml).documentElement.tagName)
        assertEquals("resources", db.parse(dimensXml).documentElement.tagName)
        val stylesText = stylesXml.readText()
        assertEquals("resources", db.parse(stylesXml).documentElement.tagName)
        val allColors = res.valuesPalette.colorNames.toSet()
        val allDimens = (res.valuesPalette.dimenNames + res.valuesPalette.textSizeNames).toSet()
        Regex("""@color/([a-zA-Z0-9_]+)""").findAll(stylesText).forEach {
            assertTrue("Dangling color in styles: ${it.groupValues[1]}", it.groupValues[1] in allColors)
        }
        Regex("""@dimen/([a-zA-Z0-9_]+)""").findAll(stylesText).forEach {
            assertTrue("Dangling dimen in styles: ${it.groupValues[1]}", it.groupValues[1] in allDimens)
        }

        // keep.xml 包含 color/dimen/style
        val keepXml = res.resDir.resolve("raw/android_junk_code_keep.xml").readText()
        assertTrue("@color/alpha_*" in keepXml && "@dimen/alpha_*" in keepXml && "@style/alpha_*" in keepXml)

        // renameSourceFileAttribute 默认关闭，开启后按变体确定性输出不同值
        val pgOff = dir.resolve("off/proguard-rules.pro")
        JunkUtil.generateProguard(pgOff, listOf("com.example.alpha.ui"), cfg)
        assertFalse("-renamesourcefileattribute" in pgOff.readText())

        val cfgOnA = scaleConfig("alphaRelease", "com.example.alpha.ui", "alpha_").apply {
            renameSourceFileAttribute = true
        }
        val cfgOnB = scaleConfig("betaRelease", "com.example.beta.ui", "beta_").apply {
            renameSourceFileAttribute = true
        }
        val pgOnA = dir.resolve("onA/proguard-rules.pro")
        val pgOnB = dir.resolve("onB/proguard-rules.pro")
        JunkUtil.generateProguard(pgOnA, listOf("com.example.alpha.ui"), cfgOnA, Random(JunkUtil.deriveSeed("com.example.alpha", cfgOnA, "dict")))
        JunkUtil.generateProguard(pgOnB, listOf("com.example.beta.ui"), cfgOnB, Random(JunkUtil.deriveSeed("com.example.beta", cfgOnB, "dict")))
        val lineA = pgOnA.readLines().single { it.startsWith("-renamesourcefileattribute ") }
        val lineB = pgOnB.readLines().single { it.startsWith("-renamesourcefileattribute ") }
        assertNotEquals(lineA, lineB)
    }

    private fun writeStub(root: File, relativePath: String, content: String) {
        val file = root.resolve(relativePath)
        file.parentFile.mkdirs()
        file.writeText(content)
    }

    private fun snapshotFiles(dir: File): Map<String, String> =
        dir.walkTopDown()
            .filter { it.isFile }
            .sortedBy { it.relativeTo(dir).invariantSeparatorsPath }
            .associate { it.relativeTo(dir).invariantSeparatorsPath to it.readText() }
}
