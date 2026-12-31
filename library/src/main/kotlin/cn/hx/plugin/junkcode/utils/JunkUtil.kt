package cn.hx.plugin.junkcode.utils

import cn.hx.plugin.junkcode.ext.JunkCodeConfig
import com.squareup.javapoet.ClassName
import com.squareup.javapoet.JavaFile
import com.squareup.javapoet.MethodSpec
import com.squareup.javapoet.TypeSpec
import groovy.lang.Tuple2
import groovy.lang.Tuple3
import groovy.lang.Tuple4
import java.io.File
import java.nio.ByteBuffer
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Locale
import javax.lang.model.element.Modifier
import kotlin.random.Random

object JunkUtil {
    private const val OBFUSCATION_DICTIONARY_SIZE = 10_000
    private const val OBFUSCATION_DICTIONARY_FILE_NAME = "dict.txt"

    val random = Random.Default
    val lowercaseLetters = "abcdefghijklmnopqrstuvwxyz".toCharArray()
    val colorLetters = "0123456789abcdef".toCharArray()

    /**
     * 按应用身份与变体配置派生确定性种子：同配置可复现，不同应用/模块间自动差异化。
     */
    fun deriveSeed(namespace: String, config: JunkCodeConfig, salt: String = ""): Long {
        val material = buildString {
            append(namespace).append('|')
            append(config.name).append('|')
            append(config.packageBase).append('|')
            append(config.resPrefix).append('|')
            append(config.packageCount).append('|')
            append(config.activityCountPerPackage).append('|')
            append(config.excludeActivityJavaFile).append('|')
            append(config.otherCountPerPackage).append('|')
            append(config.methodCountPerClass).append('|')
            append(config.drawableCount).append('|')
            append(config.stringCount).append('|')
            append(config.compactDefaults).append('|')
            append(config.renameSourceFileAttribute).append('|')
            append(config.seed ?: "auto").append('|')
            append(salt)
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(material.toByteArray(Charsets.UTF_8))
        return ByteBuffer.wrap(digest, 0, 8).long
    }

    /**
     * 根据下标生成随机小写字母名称（末尾保留 base-26 下标编码以确保唯一性，且避开 Java 关键字）。
     */
    @JvmOverloads
    fun generateName(index: Int, rng: Random = random): String {
        val suffix = StringBuilder()
        var temp = index
        while (temp >= 0) {
            suffix.append(lowercaseLetters[temp % lowercaseLetters.size])
            temp /= lowercaseLetters.size
            if (temp == 0) {
                temp = -1
            }
        }
        while (true) {
            val sb = StringBuilder(5 + suffix.length)
            for (i in 0..4) {
                sb.append(lowercaseLetters[rng.nextInt(lowercaseLetters.size)])
            }
            sb.append(suffix)
            val candidate = sb.toString()
            if (candidate !in MethodCodeGenerator.JAVA_KEYWORDS) {
                return candidate
            }
        }
    }

    private fun generateSafeWordPhrase(rng: Random): String {
        val wordCount = rng.nextInt(1, 5)
        val sb = StringBuilder()
        for (w in 0 until wordCount) {
            if (w > 0) sb.append(' ')
            val len = rng.nextInt(4, 13)
            for (c in 0 until len) {
                sb.append(lowercaseLetters[rng.nextInt(lowercaseLetters.size)])
            }
        }
        return sb.toString()
    }

    /**
     * 生成 Activity 及其对应布局文件。
     */
    @JvmOverloads
    fun generateActivity(
        javaDir: File,
        resDir: File,
        namespace: String,
        packageName: String,
        config: JunkCodeConfig,
        onClassWritten: (TypeSpec) -> Unit = {},
        usedLayoutTrees: MutableSet<String> = mutableSetOf(),
        drawableNames: List<String> = emptyList(),
        stringNames: List<String> = emptyList(),
        javaRng: Random = random,
        layoutRng: Random = random,
        writer: FileSyncWriter? = null,
        valuesPalette: ValuesPalette = ValuesPalette(),
        callableTargets: MutableList<CallableTarget> = mutableListOf()
    ): List<String> {
        val activityList = mutableListOf<String>()
        val useDefaultCode = config.typeGenerator == null && config.methodGenerator == null
        val enableDagCalls = useDefaultCode && config.classNameCreator == null && config.methodNameCreator == null
        val rClass = ClassName.get(namespace, "R")

        for (i in 0 until config.activityCountPerPackage) {
            var className = ""
            var layoutName = ""
            var generatedLayout: GeneratedLayout? = null
            config.activityCreator?.let {
                val activityNameBuilder = StringBuilder()
                val layoutNameBuilder = StringBuilder()
                val layoutContentBuilder = StringBuilder()
                it.execute(Tuple4(i, activityNameBuilder, layoutNameBuilder, layoutContentBuilder))
                className = activityNameBuilder.toString()
                layoutName = layoutNameBuilder.toString()
                writeString(File(resDir, "layout/${layoutName}.xml"), layoutContentBuilder.toString(), writer)
            } ?: run {
                val activityPreName = generateName(i, javaRng)
                className = activityPreName.capitalizeCompat() + "Activity"
                val prefix = config.resPrefix.lowercase(Locale.getDefault())
                layoutName = "${prefix}${packageName.replace(".", "_")}_activity_${activityPreName}"
                generatedLayout = generateLayout(
                    resDir = resDir,
                    layoutName = layoutName,
                    usedTreeSignatures = usedLayoutTrees,
                    drawableNames = drawableNames,
                    stringNames = stringNames,
                    rng = layoutRng,
                    writer = writer,
                    valuesPalette = valuesPalette
                )
            }
            if (!config.excludeActivityJavaFile) {
                val typeBuilder = TypeSpec.classBuilder(className)
                typeBuilder.addModifiers(Modifier.PUBLIC)
                typeBuilder.superclass(ClassName.get("android.app", "Activity"))
                val fields = if (useDefaultCode) {
                    MethodCodeGenerator.addClassFields(typeBuilder, javaRng)
                } else {
                    emptyList()
                }
                val onCreateBuilder = MethodSpec.methodBuilder("onCreate")
                    .addAnnotation(Override::class.java)
                    .addModifiers(Modifier.PROTECTED)
                    .addParameter(ClassName.get("android.os", "Bundle"), "savedInstanceState")
                    .addStatement("super.onCreate(savedInstanceState)")
                    .addStatement("setContentView(\$T.layout.\$L)", rClass, layoutName)
                val layoutInfo = generatedLayout
                if (useDefaultCode && layoutInfo != null && layoutInfo.viewIds.isNotEmpty()) {
                    val targetId = layoutInfo.viewIds[javaRng.nextInt(layoutInfo.viewIds.size)]
                    val usedVars = fields.map { it.name }.toMutableSet().apply { add("savedInstanceState") }
                    val viewVar = MethodCodeGenerator.randomIdentifier(javaRng, usedVars, 3, 7)
                    onCreateBuilder.addStatement(
                        "\$T $viewVar = findViewById(\$T.id.\$L)",
                        ClassName.get("android.view", "View"),
                        rClass,
                        targetId
                    )
                    onCreateBuilder.beginControlFlow("if ($viewVar != null)")
                        .addStatement("$viewVar.setTag(\$S)", MethodCodeGenerator.randomSafeLiteral(javaRng))
                        .endControlFlow()
                }
                if (enableDagCalls && callableTargets.isNotEmpty()) {
                    val callCount = javaRng.nextInt(1, 3)
                    repeat(callCount) {
                        val target = MethodCodeGenerator.pickCallTarget(callableTargets, maxDepth = 1, random = javaRng)
                        if (target != null) {
                            MethodCodeGenerator.emitCallStatement(onCreateBuilder, target, javaRng)
                        }
                    }
                }
                typeBuilder.addMethod(onCreateBuilder.build())
                addMethods(
                    type = typeBuilder,
                    config = config,
                    fields = fields,
                    rng = javaRng,
                    packageName = packageName,
                    className = className,
                    callableTargets = if (enableDagCalls) callableTargets else null,
                    maxCallDepth = 1,
                    collectForDag = false
                )
                val javaFile = JavaFile.builder(packageName, typeBuilder.build()).build()
                writeJavaToFile(javaDir, javaFile, writer)
                onClassWritten(javaFile.typeSpec)
                activityList.add("$packageName.$className")
            }
        }
        return activityList
    }

    /**
     * 生成普通 Java 类文件。
     */
    @JvmOverloads
    fun generateJava(
        javaDir: File,
        packageName: String,
        config: JunkCodeConfig,
        onClassWritten: (TypeSpec) -> Unit = {},
        rng: Random = random,
        writer: FileSyncWriter? = null,
        callableTargets: MutableList<CallableTarget> = mutableListOf()
    ) {
        val useDefaultCode = config.typeGenerator == null && config.methodGenerator == null
        val enableDagCalls = useDefaultCode && config.classNameCreator == null && config.methodNameCreator == null
        for (i in 0 until config.otherCountPerPackage) {
            val className = config.classNameCreator?.let {
                StringBuilder().apply {
                    it.execute(Tuple2(i, this))
                }.toString()
            } ?: run {
                var candidate = generateName(i, rng).capitalizeCompat()
                while (candidate in MethodCodeGenerator.RESERVED_SIMPLE_CLASS_NAMES) {
                    candidate = generateName(i, rng).capitalizeCompat()
                }
                candidate
            }
            val typeBuilder = TypeSpec.classBuilder(className)
            if (config.typeGenerator == null) typeBuilder.addModifiers(Modifier.PUBLIC)
            val fields = if (useDefaultCode) {
                MethodCodeGenerator.addClassFields(typeBuilder, rng)
            } else {
                emptyList()
            }
            addMethods(
                type = typeBuilder,
                config = config,
                fields = fields,
                rng = rng,
                packageName = packageName,
                className = className,
                callableTargets = if (enableDagCalls) callableTargets else null,
                maxCallDepth = 0,
                collectForDag = enableDagCalls
            )
            val javaFile = JavaFile.builder(packageName, typeBuilder.build()).build()
            writeJavaToFile(javaDir, javaFile, writer)
            onClassWritten(javaFile.typeSpec)
        }
    }

    // 每个类独立满足配置数量，保留自定义 typeGenerator 与 methodGenerator 回调优先级。
    private fun addMethods(
        type: TypeSpec.Builder,
        config: JunkCodeConfig,
        fields: List<MethodCodeGenerator.FieldInfo>,
        rng: Random,
        packageName: String,
        className: String,
        callableTargets: MutableList<CallableTarget>?,
        maxCallDepth: Int,
        collectForDag: Boolean
    ) {
        config.typeGenerator?.let {
            it.execute(type)
            return
        }
        val newTargets = mutableListOf<CallableTarget>()
        val callBudget = if (callableTargets != null && callableTargets.any { it.depth <= maxCallDepth }) {
            minOf(config.methodCountPerClass, rng.nextInt(1, 3))
        } else {
            0
        }
        var callsEmitted = 0
        for (index in 0 until config.methodCountPerClass) {
            val name = config.methodNameCreator?.let { creator ->
                StringBuilder().apply { creator.execute(Tuple2(index, this)) }.toString()
            } ?: generateName(index, rng)
            val method = MethodSpec.methodBuilder(name)
            val customGen = config.methodGenerator
            if (customGen != null) {
                customGen.execute(method)
            } else {
                val needPublic = collectForDag && newTargets.isEmpty() && index == 0
                val callTarget = if (callableTargets != null && callsEmitted < callBudget) {
                    callsEmitted++
                    MethodCodeGenerator.pickCallTarget(callableTargets, maxCallDepth, rng)
                } else {
                    null
                }
                val meta = MethodCodeGenerator.populateMethod(
                    methodBuilder = method,
                    random = rng,
                    fields = fields,
                    ensurePublic = needPublic,
                    callTarget = callTarget
                )
                if (collectForDag && meta.isPublic && meta.depth <= 1 && newTargets.size < 2) {
                    newTargets.add(
                        CallableTarget(
                            packageName = packageName,
                            className = className,
                            methodName = name,
                            isStatic = meta.isStatic,
                            paramKinds = meta.paramKinds,
                            depth = meta.depth
                        )
                    )
                }
            }
            type.addMethod(method.build())
        }
        if (callableTargets != null && newTargets.isNotEmpty()) {
            callableTargets.addAll(newTargets)
        }
    }

    /**
     * 生成结构化布局文件。
     */
    @JvmOverloads
    fun generateLayout(
        resDir: File,
        layoutName: String,
        usedTreeSignatures: MutableSet<String> = mutableSetOf(),
        drawableNames: List<String> = emptyList(),
        stringNames: List<String> = emptyList(),
        rng: Random = random,
        writer: FileSyncWriter? = null,
        valuesPalette: ValuesPalette = ValuesPalette()
    ): GeneratedLayout {
        val layoutFile = File(resDir, "layout/${layoutName}.xml")
        val generated = LayoutGenerator.generate(
            random = rng,
            usedTreeSignatures = usedTreeSignatures,
            drawableNames = drawableNames,
            stringNames = stringNames,
            valuesPalette = valuesPalette
        )
        writeString(layoutFile, generated.xml, writer)
        return generated
    }

    /**
     * 生成 values 颜色、尺寸和样式资源文件（仅当配置了 Activity 时产出）。
     */
    @JvmOverloads
    fun generateValuesFiles(
        resDir: File,
        config: JunkCodeConfig,
        rng: Random = random,
        writer: FileSyncWriter? = null
    ): ValuesPalette {
        if (config.packageCount * config.activityCountPerPackage <= 0) {
            return ValuesPalette()
        }
        return ValuesGenerator.generate(resDir, config.resPrefix, rng, writer)
    }

    /**
     * 生成 drawable 文件，并返回默认路径生成的资源名列表（自定义回调时返回空列表）。
     */
    @JvmOverloads
    fun generateDrawableFiles(
        resDir: File,
        config: JunkCodeConfig,
        rng: Random = random,
        writer: FileSyncWriter? = null
    ): List<String> {
        config.drawableCreator?.let {
            val fileNameBuilder = StringBuilder()
            val contentBuilder = StringBuilder()
            for (i in 0 until config.drawableCount) {
                fileNameBuilder.setLength(0)
                contentBuilder.setLength(0)
                it.execute(Tuple3(i, fileNameBuilder, contentBuilder))
                val drawableName = fileNameBuilder.toString()
                val drawableFile = File(resDir, "drawable/${drawableName}.xml")
                writeString(drawableFile, contentBuilder.toString(), writer)
            }
            return emptyList()
        }

        val prefix = config.resPrefix.lowercase(Locale.getDefault())
        val pngCount = config.drawableCount / 2
        val vectorCount = config.drawableCount - pngCount
        val gradientName = if (config.compactDefaults && vectorCount > 1) {
            val name = "${prefix}android_junk_code_gradient"
            writeString(File(resDir, "color/$name.xml"), DrawableGenerator.generateGradientResource(rng), writer)
            name
        } else {
            null
        }
        val names = ArrayList<String>(config.drawableCount)
        for (i in 0 until config.drawableCount) {
            val drawableName = "${prefix}${generateName(i, rng)}"
            if (i % 2 == 0) {
                val drawableFile = File(resDir, "drawable/${drawableName}.xml")
                val drawableStr = DrawableGenerator.generateVectorDrawable(rng, gradientName)
                writeString(drawableFile, drawableStr, writer)
            } else {
                val pngFile = File(resDir, "drawable/${drawableName}.png")
                val pngBytes = PngGenerator.generatePng(rng)
                writeBytes(pngFile, pngBytes, writer)
            }
            names.add(drawableName)
        }
        return names
    }

    /**
     * 生成 strings.xml，并返回默认路径生成的资源名列表（自定义回调时返回空列表）。
     */
    @JvmOverloads
    fun generateStringsFile(
        resDir: File,
        config: JunkCodeConfig,
        rng: Random = random,
        writer: FileSyncWriter? = null
    ): List<String> {
        val stringFile = File(resDir, "values/strings.xml")
        val contentBuilder = StringBuilder()
        val keyBuilder = StringBuilder()
        val valueBuilder = StringBuilder()
        val generatedNames = mutableListOf<String>()
        val prefix = config.resPrefix.lowercase(Locale.getDefault())
        contentBuilder.append("<resources>\n")
        for (i in 0 until config.stringCount) {
            config.stringCreator?.let {
                keyBuilder.setLength(0)
                valueBuilder.setLength(0)
                it.execute(Tuple3(i, keyBuilder, valueBuilder))
                contentBuilder.append("<string name=\"${keyBuilder}\">${valueBuilder}</string>\n")
            } ?: run {
                val key = "${prefix}${generateName(i, rng)}"
                val value = generateSafeWordPhrase(rng)
                contentBuilder.append("<string name=\"${key}\">${value}</string>\n")
                generatedNames.add(key)
            }
        }
        contentBuilder.append("</resources>\n")
        writeString(stringFile, contentBuilder.toString(), writer)
        return generatedNames
    }

    /**
     * 生成 keep.xml。
     */
    @JvmOverloads
    fun generateKeep(
        resDir: File,
        config: JunkCodeConfig,
        writer: FileSyncWriter? = null
    ) {
        config.keepCreator?.let {
            val fileNameBuilder = StringBuilder()
            val contentBuilder = StringBuilder()
            it.execute(Tuple2(fileNameBuilder, contentBuilder))
            val keepName = fileNameBuilder.toString()
            val keepFile = File(resDir, "raw/${keepName}.xml")
            writeString(keepFile, contentBuilder.toString(), writer)
        } ?: run {
            if (config.resPrefix.isEmpty()) {
                return
            }
            val keepName = "android_junk_code_keep"
            val keepFile = File(resDir, "raw/${keepName}.xml")
            val keepContent = "<resources xmlns:tools=\"http://schemas.android.com/tools\"\n" +
                "    tools:keep=\"@layout/${config.resPrefix}*, @drawable/${config.resPrefix}*, @string/${config.resPrefix}*, @color/${config.resPrefix}*, @dimen/${config.resPrefix}*, @style/${config.resPrefix}*\" />\n"
            writeString(keepFile, keepContent, writer)
        }
    }

    /**
     * 生成 AndroidManifest.xml。
     */
    @JvmOverloads
    fun generateManifest(
        manifestFile: File,
        activityList: List<String>,
        writer: FileSyncWriter? = null
    ) {
        val sb = StringBuilder()
        sb.append("<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\">\n")
        sb.append("    <application>\n")
        for (i in activityList.indices) {
            sb.append("        <activity android:name=\"${activityList[i]}\"/>\n")
        }
        sb.append("    </application>\n")
        sb.append("</manifest>")
        writeString(manifestFile, sb.toString(), writer)
    }

    /**
     * 生成 proguard-rules.pro，并按配置在同目录生成 R8 混淆字典。
     */
    @JvmOverloads
    fun generateProguard(
        proguardFile: File,
        packageList: List<String>,
        config: JunkCodeConfig,
        rng: Random = random,
        writer: FileSyncWriter? = null
    ) {
        val includeDictionary = config.generateObfuscationDictionary
        Files.createDirectories(proguardFile.absoluteFile.parentFile.toPath())
        if (includeDictionary) {
            generateObfuscationDictionary(obfuscationDictionaryFile(proguardFile), rng, writer)
        }

        val rules = StringBuilder()
        config.proguardCreator?.execute(Tuple2(packageList, rules)) ?: run {
            for (packageName in packageList) {
                rules.append("-keep class $packageName.**{*;}\n")
            }
        }
        val content = buildString {
            if (includeDictionary) {
                appendLine("-obfuscationdictionary $OBFUSCATION_DICTIONARY_FILE_NAME")
                appendLine("-classobfuscationdictionary $OBFUSCATION_DICTIONARY_FILE_NAME")
                appendLine("-packageobfuscationdictionary $OBFUSCATION_DICTIONARY_FILE_NAME")
            }
            if (config.renameSourceFileAttribute) {
                appendLine("-renamesourcefileattribute ${generateName(0, rng).capitalizeCompat()}")
            }
            append(rules)
        }
        writeString(proguardFile, content, writer)
    }

    internal fun obfuscationDictionaryFile(proguardFile: File): File =
        proguardFile.absoluteFile.resolveSibling(OBFUSCATION_DICTIONARY_FILE_NAME)

    private fun generateObfuscationDictionary(file: File, rng: Random, writer: FileSyncWriter?) {
        val sb = StringBuilder(OBFUSCATION_DICTIONARY_SIZE * 10)
        repeat(OBFUSCATION_DICTIONARY_SIZE) { index ->
            sb.append(generateName(index, rng)).append('\n')
        }
        writeString(file, sb.toString(), writer)
    }

    /**
     * java 写入文件。
     */
    private fun writeJavaToFile(javaDir: File, javaFile: JavaFile, writer: FileSyncWriter?) {
        var outputDirectory = javaDir.toPath()
        if (javaFile.packageName.isNotEmpty()) {
            for (packageComponent in javaFile.packageName.split(".")) {
                outputDirectory = outputDirectory.resolve(packageComponent)
            }
        }
        val outputPath = outputDirectory.resolve(javaFile.typeSpec.name + ".java")
        writeString(outputPath.toFile(), javaFile.toString(), writer)
    }

    private fun writeBytes(file: File, data: ByteArray, writer: FileSyncWriter?) {
        if (writer != null) {
            writer.writeBytes(file, data)
        } else {
            if (!file.parentFile.isDirectory) {
                Files.createDirectories(file.parentFile.toPath())
            }
            file.writeBytes(data)
        }
    }

    private fun writeString(file: File, data: String, writer: FileSyncWriter?) {
        if (writer != null) {
            writer.writeText(file, data)
        } else {
            writeStringToFile(file, data)
        }
    }

    /**
     * 字符串写入文件。
     */
    private fun writeStringToFile(file: File, data: String) {
        if (!file.parentFile.isDirectory) {
            Files.createDirectories(file.parentFile.toPath())
        }
        // 写入失败时终止任务，避免后续打包使用不完整的生成结果。
        file.writeText(data)
    }
}
