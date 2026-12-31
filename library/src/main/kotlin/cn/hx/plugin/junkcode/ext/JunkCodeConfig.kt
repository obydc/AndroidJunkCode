package cn.hx.plugin.junkcode.ext

import com.squareup.javapoet.MethodSpec
import com.squareup.javapoet.TypeSpec
import groovy.lang.Tuple2
import groovy.lang.Tuple3
import groovy.lang.Tuple4
import org.gradle.api.Action
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Optional
import java.io.File

open class JunkCodeConfig(@get:Input val name: String) {
    @get:Input
    var packageBase: String = ""

    @get:Input
    var packageCount: Int = 0

    @get:Input
    var activityCountPerPackage: Int = 0

    @get:Input
    var excludeActivityJavaFile: Boolean = false

    @get:Input
    var otherCountPerPackage: Int = 0

    @get:Input
    var methodCountPerClass: Int = 0

    @get:Input
    var resPrefix: String = "junk_"

    @get:Input
    var drawableCount: Int = 0

    @get:Input
    var stringCount: Int = 0

    /** 只控制内置 Vector 的渐变复用，不影响类、方法、布局和主资源的数量。 */
    @get:Input
    var compactDefaults: Boolean = true

    /** 是否打乱合并后 Manifest 中 application 的直接子元素顺序。 */
    @get:Input
    var shuffleApplicationManifest: Boolean = false

    /** 是否生成供类、包及成员共用的随机 R8 混淆字典。 */
    @get:Input
    var generateObfuscationDictionary: Boolean = false

    /** 是否在生成的混淆规则中写入变体专属的 -renamesourcefileattribute。 */
    @get:Input
    var renameSourceFileAttribute: Boolean = false

    /** 可选固定随机种子；为空时按包名、变体与配置自动派生，保证同变体可复现且不同应用间差异化。 */
    @get:Input
    @get:Optional
    var seed: Long? = null

    @get:Internal
    var typeGenerator: Action<TypeSpec.Builder>? = null

    @get:Internal
    var methodGenerator: Action<MethodSpec.Builder>? = null

    @get:Internal
    var packageCreator: Action<Tuple2<Int, StringBuilder>>? = null

    @get:Internal
    var activityCreator: Action<Tuple4<Int, StringBuilder, StringBuilder, StringBuilder>>? = null

    @get:Internal
    var classNameCreator: Action<Tuple2<Int, StringBuilder>>? = null

    @get:Internal
    var methodNameCreator: Action<Tuple2<Int, StringBuilder>>? = null

    @get:Internal
    var drawableCreator: Action<Tuple3<Int, StringBuilder, StringBuilder>>? = null

    @get:Internal
    var stringCreator: Action<Tuple3<Int, StringBuilder, StringBuilder>>? = null

    @get:Internal
    var keepCreator: Action<Tuple2<StringBuilder, StringBuilder>>? = null

    @get:Internal
    var proguardCreator: Action<Tuple2<List<String>, StringBuilder>>? = null

    @get:Internal
    var javaGenerator: Action<File>? = null

    @get:Internal
    var resGenerator: Action<File>? = null

    @get:Internal
    var manifestGenerator: Action<File>? = null

    internal fun hasCustomCallbacks(): Boolean =
        typeGenerator != null ||
            methodGenerator != null ||
            packageCreator != null ||
            activityCreator != null ||
            classNameCreator != null ||
            methodNameCreator != null ||
            drawableCreator != null ||
            stringCreator != null ||
            keepCreator != null ||
            proguardCreator != null ||
            javaGenerator != null ||
            resGenerator != null ||
            manifestGenerator != null

    override fun toString(): String {
        return "JunkCodeConfig(name='$name', packageBase='$packageBase', packageCount=$packageCount, activityCountPerPackage=$activityCountPerPackage, excludeActivityJavaFile=$excludeActivityJavaFile, otherCountPerPackage=$otherCountPerPackage, methodCountPerClass=$methodCountPerClass, resPrefix='$resPrefix', drawableCount=$drawableCount, stringCount=$stringCount, compactDefaults=$compactDefaults, shuffleApplicationManifest=$shuffleApplicationManifest, generateObfuscationDictionary=$generateObfuscationDictionary, renameSourceFileAttribute=$renameSourceFileAttribute, seed=$seed, typeGenerator=$typeGenerator, methodGenerator=$methodGenerator, packageCreator=$packageCreator, activityCreator=$activityCreator, classNameCreator=$classNameCreator, methodNameCreator=$methodNameCreator, drawableCreator=$drawableCreator, stringCreator=$stringCreator, keepCreator=$keepCreator, proguardCreator=$proguardCreator, javaGenerator=$javaGenerator, resGenerator=$resGenerator, manifestGenerator=$manifestGenerator)"
    }
}
