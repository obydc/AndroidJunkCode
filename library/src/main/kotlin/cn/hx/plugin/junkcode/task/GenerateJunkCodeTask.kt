package cn.hx.plugin.junkcode.task

import cn.hx.plugin.junkcode.ext.JunkCodeConfig
import cn.hx.plugin.junkcode.utils.CallableTarget
import cn.hx.plugin.junkcode.utils.FileSyncWriter
import cn.hx.plugin.junkcode.utils.JunkUtil
import cn.hx.plugin.junkcode.utils.ValuesPalette
import groovy.lang.Tuple2
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Nested
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction
import java.io.File
import kotlin.random.Random

@CacheableTask
abstract class GenerateJunkCodeTask : DefaultTask() {

    @get:Nested
    abstract val config: Property<JunkCodeConfig>

    @get:Input
    abstract val namespace: Property<String>

    @get:Input
    val generatorVersion: Int = 6

    @get:OutputDirectory
    abstract val javaOutputDir: DirectoryProperty

    @get:OutputDirectory
    abstract val resOutputDir: DirectoryProperty

    @get:OutputFile
    abstract val manifestOutputFile: RegularFileProperty

    @get:OutputFile
    abstract val proguardOutputFile: RegularFileProperty

    @get:OutputFile
    abstract val reportFile: RegularFileProperty

    @get:Optional
    @get:OutputFile
    val obfuscationDictionaryFile: File?
        get() = if (config.get().generateObfuscationDictionary) {
            JunkUtil.obfuscationDictionaryFile(proguardOutputFile.get().asFile)
        } else {
            null
        }

    private val packageList = mutableListOf<String>()

    private val activityList = mutableListOf<String>()

    init {
        outputs.cacheIf("Default deterministic generation without custom callbacks") {
            !config.get().hasCustomCallbacks()
        }
        outputs.upToDateWhen {
            !config.get().hasCustomCallbacks()
        }
    }

    @TaskAction
    fun taskAction() {
        val junkCodeConfig = config.get()
        require(
            listOf(
                junkCodeConfig.packageCount,
                junkCodeConfig.activityCountPerPackage,
                junkCodeConfig.otherCountPerPackage,
                junkCodeConfig.methodCountPerClass,
                junkCodeConfig.drawableCount,
                junkCodeConfig.stringCount
            ).all { it >= 0 }
        ) {
            "生成数量不能为负值"
        }

        val ns = namespace.get()
        val javaRng = Random(JunkUtil.deriveSeed(ns, junkCodeConfig, "java"))
        val layoutRng = Random(JunkUtil.deriveSeed(ns, junkCodeConfig, "layout"))
        val drawableRng = Random(JunkUtil.deriveSeed(ns, junkCodeConfig, "drawable"))
        val stringRng = Random(JunkUtil.deriveSeed(ns, junkCodeConfig, "string"))
        val valuesRng = Random(JunkUtil.deriveSeed(ns, junkCodeConfig, "values"))
        val dictRng = Random(JunkUtil.deriveSeed(ns, junkCodeConfig, "dict"))

        val writer = FileSyncWriter()
        val report = GenerationReport(junkCodeConfig)
        packageList.clear()
        activityList.clear()

        val javaDir = javaOutputDir.get().asFile
        val resDir = resOutputDir.get().asFile
        val manifestFile = manifestOutputFile.get().asFile
        val proguardFile = proguardOutputFile.get().asFile

        if (!junkCodeConfig.generateObfuscationDictionary) {
            JunkUtil.obfuscationDictionaryFile(proguardFile).delete()
        }

        var drawableNames: List<String> = emptyList()
        var stringNames: List<String> = emptyList()
        var valuesPalette = ValuesPalette()
        val customRes = junkCodeConfig.resGenerator != null
        if (customRes) {
            resDir.deleteRecursively()
            junkCodeConfig.resGenerator?.execute(resDir)
        } else {
            drawableNames = JunkUtil.generateDrawableFiles(resDir, junkCodeConfig, drawableRng, writer)
            stringNames = JunkUtil.generateStringsFile(resDir, junkCodeConfig, stringRng, writer)
            valuesPalette = JunkUtil.generateValuesFiles(resDir, junkCodeConfig, valuesRng, writer)
            JunkUtil.generateKeep(resDir, junkCodeConfig, writer)
        }

        val customJava = junkCodeConfig.javaGenerator != null
        if (customJava) {
            javaDir.deleteRecursively()
            junkCodeConfig.javaGenerator?.execute(javaDir)
        } else {
            val usedLayoutTrees = mutableSetOf<String>()
            val callableTargets = mutableListOf<CallableTarget>()
            for (i in 0 until junkCodeConfig.packageCount) {
                val packageName = junkCodeConfig.packageCreator?.let {
                    StringBuilder().apply { it.execute(Tuple2(i, this)) }.toString()
                } ?: run {
                    junkCodeConfig.packageBase.takeIf { it.isNotEmpty() }
                        ?.let { it + "." + JunkUtil.generateName(i, javaRng) }
                        ?: JunkUtil.generateName(i, javaRng)
                }
                JunkUtil.generateJava(
                    javaDir = javaDir,
                    packageName = packageName,
                    config = junkCodeConfig,
                    onClassWritten = report::record,
                    rng = javaRng,
                    writer = writer,
                    callableTargets = callableTargets
                )
                val list = JunkUtil.generateActivity(
                    javaDir = javaDir,
                    resDir = resDir,
                    namespace = ns,
                    packageName = packageName,
                    config = junkCodeConfig,
                    onClassWritten = report::record,
                    usedLayoutTrees = usedLayoutTrees,
                    drawableNames = drawableNames,
                    stringNames = stringNames,
                    javaRng = javaRng,
                    layoutRng = layoutRng,
                    writer = writer,
                    valuesPalette = valuesPalette,
                    callableTargets = callableTargets
                )
                activityList.addAll(list)
                packageList.add(packageName)
            }
            JunkUtil.generateProguard(proguardFile, packageList, junkCodeConfig, dictRng, writer)
        }

        if (junkCodeConfig.manifestGenerator != null) {
            manifestFile.delete()
            junkCodeConfig.manifestGenerator?.execute(manifestFile)
        } else {
            JunkUtil.generateManifest(manifestFile, activityList, writer)
        }

        if (!customJava) {
            writer.pruneStaleFiles(javaDir)
        }
        if (!customRes) {
            writer.pruneStaleFiles(resDir)
        }

        report.write(javaDir, resDir, reportFile.get().asFile)
    }
}
