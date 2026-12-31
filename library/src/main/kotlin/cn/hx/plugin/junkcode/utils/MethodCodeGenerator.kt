package cn.hx.plugin.junkcode.utils

import com.squareup.javapoet.ArrayTypeName
import com.squareup.javapoet.ClassName
import com.squareup.javapoet.FieldSpec
import com.squareup.javapoet.MethodSpec
import com.squareup.javapoet.ParameterizedTypeName
import com.squareup.javapoet.TypeName
import com.squareup.javapoet.TypeSpec
import java.util.ArrayList
import java.util.Date
import java.util.HashMap
import java.util.Locale
import javax.lang.model.element.Modifier
import kotlin.random.Random

enum class CallParamKind { INT, LONG, STRING, BOOLEAN, DOUBLE, INT_ARRAY }

data class CallableTarget(
    val packageName: String,
    val className: String,
    val methodName: String,
    val isStatic: Boolean,
    val paramKinds: List<CallParamKind>,
    val depth: Int,
    var inDegree: Int = 0
)

internal object MethodCodeGenerator {
    private const val TEMPLATE_COUNT = 16
    private val LOWERCASE = "abcdefghijklmnopqrstuvwxyz".toCharArray()
    private val ALPHANUM = "abcdefghijklmnopqrstuvwxyz0123456789".toCharArray()
    private val WORD_POOL = arrayOf(
        "alpha", "beta", "gamma", "delta", "node", "item", "page", "view",
        "data", "meta", "core", "task", "flow", "sync", "init", "load",
        "save", "mark", "flag", "hash", "code", "text", "name", "list",
        "map", "grid", "card", "slot", "step", "rate", "size", "span",
        "trim", "sort", "pack", "bind", "emit", "loop", "edge", "path",
        "zone", "tier", "mode", "kind", "info", "note", "port", "host"
    )

    val JAVA_KEYWORDS: Set<String> = setOf(
        "abstract", "assert", "boolean", "break", "byte", "case", "catch", "char",
        "class", "const", "continue", "default", "do", "double", "else", "enum",
        "extends", "final", "finally", "float", "for", "goto", "if", "implements",
        "import", "instanceof", "int", "interface", "long", "native", "new", "package",
        "private", "protected", "public", "return", "short", "static", "strictfp",
        "super", "switch", "synchronized", "this", "throw", "throws", "transient", "try",
        "void", "volatile", "while", "true", "false", "null", "var", "yield", "record",
        "sealed", "permits", "clone", "finalize", "notify", "wait"
    )

    val RESERVED_SIMPLE_CLASS_NAMES: Set<String> = setOf(
        "Object", "String", "System", "Number", "Double", "Float", "Integer", "Boolean",
        "Character", "Short", "Byte", "Long", "Math", "Thread", "Exception",
        "RuntimeException", "Throwable", "Error", "Class", "Enum", "Void", "Date",
        "List", "ArrayList", "Map", "HashMap", "Locale", "StringBuilder", "Override",
        "Bundle", "Activity", "View", "R"
    )

    enum class FieldKind { INT, LONG, BOOLEAN, STRING }
    data class FieldInfo(val name: String, val kind: FieldKind)

    private data class ParamInfo(val name: String, val kind: CallParamKind)
    internal data class GeneratedMethodMeta(
        val isPublic: Boolean,
        val isStatic: Boolean,
        val paramKinds: List<CallParamKind>,
        val depth: Int
    )

    fun randomIdentifier(
        random: Random,
        used: MutableSet<String>,
        minLen: Int = 4,
        maxLen: Int = 8
    ): String {
        while (true) {
            val len = random.nextInt(minLen, maxLen + 1)
            val sb = StringBuilder(len)
            repeat(len) {
                sb.append(LOWERCASE[random.nextInt(LOWERCASE.size)])
            }
            val candidate = sb.toString()
            if (candidate !in JAVA_KEYWORDS && used.add(candidate)) {
                return candidate
            }
        }
    }

    fun randomSafeLiteral(random: Random): String {
        return when (random.nextInt(4)) {
            0 -> WORD_POOL[random.nextInt(WORD_POOL.size)]
            1 -> "${WORD_POOL[random.nextInt(WORD_POOL.size)]}_${random.nextInt(10, 999)}"
            2 -> {
                val len = random.nextInt(4, 11)
                val sb = StringBuilder(len)
                sb.append(LOWERCASE[random.nextInt(LOWERCASE.size)])
                repeat(len - 1) { sb.append(ALPHANUM[random.nextInt(ALPHANUM.size)]) }
                sb.toString()
            }
            else -> "${WORD_POOL[random.nextInt(WORD_POOL.size)]}-${WORD_POOL[random.nextInt(WORD_POOL.size)]}"
        }
    }

    fun addClassFields(typeBuilder: TypeSpec.Builder, random: Random): List<FieldInfo> {
        val count = random.nextInt(1, 4)
        val used = mutableSetOf<String>()
        val fields = mutableListOf<FieldInfo>()
        repeat(count) {
            val name = randomIdentifier(random, used, 4, 9)
            val kind = FieldKind.values()[random.nextInt(FieldKind.values().size)]
            val spec = when (kind) {
                FieldKind.INT -> FieldSpec.builder(TypeName.INT, name, Modifier.PRIVATE)
                    .initializer("\$L", random.nextInt(-500, 1000))
                    .build()
                FieldKind.LONG -> FieldSpec.builder(TypeName.LONG, name, Modifier.PRIVATE)
                    .initializer("\$LL", random.nextInt(1, 50_000).toLong())
                    .build()
                FieldKind.BOOLEAN -> FieldSpec.builder(TypeName.BOOLEAN, name, Modifier.PRIVATE)
                    .initializer("\$L", random.nextBoolean())
                    .build()
                FieldKind.STRING -> FieldSpec.builder(ClassName.get(String::class.java), name, Modifier.PRIVATE)
                    .initializer("\$S", randomSafeLiteral(random))
                    .build()
            }
            typeBuilder.addField(spec)
            fields.add(FieldInfo(name, kind))
        }
        return fields
    }

    fun pickCallTarget(
        candidates: List<CallableTarget>,
        maxDepth: Int,
        random: Random
    ): CallableTarget? {
        val eligible = candidates.filter { it.depth <= maxDepth }
        if (eligible.isEmpty()) return null
        val zeroInDegree = eligible.filter { it.inDegree == 0 }
        val pool = if (zeroInDegree.isNotEmpty()) {
            zeroInDegree
        } else {
            val minDeg = eligible.minOf { it.inDegree }
            eligible.filter { it.inDegree == minDeg }
        }
        val chosen = pool[random.nextInt(pool.size)]
        chosen.inDegree++
        return chosen
    }

    fun emitCallStatement(
        method: MethodSpec.Builder,
        target: CallableTarget,
        random: Random
    ) {
        val targetClass = ClassName.get(target.packageName, target.className)
        val args = target.paramKinds.joinToString(", ") { kind ->
            when (kind) {
                CallParamKind.INT -> random.nextInt(-50, 200).toString()
                CallParamKind.LONG -> "${random.nextInt(1, 5000)}L"
                CallParamKind.STRING -> "\"${randomSafeLiteral(random)}\""
                CallParamKind.BOOLEAN -> random.nextBoolean().toString()
                CallParamKind.DOUBLE -> String.format(Locale.ROOT, "%.2f", random.nextDouble(-20.0, 80.0))
                CallParamKind.INT_ARRAY -> "new int[]{${List(random.nextInt(1, 4)) { random.nextInt(-20, 50) }.joinToString(", ")}}"
            }
        }
        if (target.isStatic) {
            method.addStatement("\$T.\$L($args)", targetClass, target.methodName)
        } else {
            method.addStatement("new \$T().\$L($args)", targetClass, target.methodName)
        }
    }

    fun populateMethod(
        methodBuilder: MethodSpec.Builder,
        random: Random,
        fields: List<FieldInfo>,
        ensurePublic: Boolean = false,
        callTarget: CallableTarget? = null
    ): GeneratedMethodMeta {
        val modifiers = if (ensurePublic) pickPublicModifiers(random) else pickModifiers(random)
        if (modifiers.isNotEmpty()) {
            methodBuilder.addModifiers(*modifiers)
        }
        val isPublic = Modifier.PUBLIC in modifiers
        val isStatic = Modifier.STATIC in modifiers
        val usableFields = if (isStatic) emptyList() else fields

        val used = usableFields.map { it.name }.toMutableSet()
        val params = addRandomParams(methodBuilder, random, used)
        if (callTarget != null) {
            emitCallStatement(methodBuilder, callTarget, random)
        }
        val template = random.nextInt(TEMPLATE_COUNT)

        when (template) {
            0 -> buildForAccumulate(methodBuilder, random, used, params, usableFields)
            1 -> buildBitwiseHash(methodBuilder, random, used, params, usableFields)
            2 -> buildIfElseThreshold(methodBuilder, random, used, params, usableFields)
            3 -> buildSwitchBranch(methodBuilder, random, used, params, usableFields)
            4 -> buildStringBuilderOps(methodBuilder, random, used, params, usableFields)
            5 -> buildIntArrayReduce(methodBuilder, random, used, params, usableFields)
            6 -> buildArrayListFilter(methodBuilder, random, used, params, usableFields)
            7 -> buildHashMapAggregate(methodBuilder, random, used, params, usableFields)
            8 -> buildDateOffset(methodBuilder, random, used, params, usableFields)
            9 -> buildMathCombine(methodBuilder, random, used, params, usableFields)
            10 -> buildStringTransform(methodBuilder, random, used, params, usableFields)
            11 -> buildConvergingWhile(methodBuilder, random, used, params, usableFields)
            12 -> buildPrefixChecksum(methodBuilder, random, used, params, usableFields)
            13 -> buildNestedLoopChecksum(methodBuilder, random, used, params, usableFields)
            14 -> buildCharCountLoop(methodBuilder, random, used, params, usableFields)
            else -> buildStringFormatJoin(methodBuilder, random, used, params, usableFields)
        }
        return GeneratedMethodMeta(
            isPublic = isPublic,
            isStatic = isStatic,
            paramKinds = params.map { it.kind },
            depth = if (callTarget != null) callTarget.depth + 1 else 0
        )
    }

    private fun pickPublicModifiers(random: Random): Array<Modifier> =
        if (random.nextBoolean()) arrayOf(Modifier.PUBLIC) else arrayOf(Modifier.PUBLIC, Modifier.STATIC)

    private fun pickModifiers(random: Random): Array<Modifier> {
        return when (random.nextInt(6)) {
            0 -> arrayOf(Modifier.PUBLIC)
            1 -> arrayOf(Modifier.PRIVATE)
            2 -> arrayOf(Modifier.PROTECTED)
            3 -> arrayOf(Modifier.PUBLIC, Modifier.STATIC)
            4 -> arrayOf(Modifier.PRIVATE, Modifier.STATIC)
            else -> emptyArray()
        }
    }

    private fun addRandomParams(
        methodBuilder: MethodSpec.Builder,
        random: Random,
        used: MutableSet<String>
    ): List<ParamInfo> {
        val count = random.nextInt(0, 3)
        val params = mutableListOf<ParamInfo>()
        repeat(count) {
            val name = randomIdentifier(random, used, 3, 7)
            val kind = CallParamKind.values()[random.nextInt(CallParamKind.values().size)]
            val type: TypeName = when (kind) {
                CallParamKind.INT -> TypeName.INT
                CallParamKind.LONG -> TypeName.LONG
                CallParamKind.STRING -> ClassName.get(String::class.java)
                CallParamKind.BOOLEAN -> TypeName.BOOLEAN
                CallParamKind.DOUBLE -> TypeName.DOUBLE
                CallParamKind.INT_ARRAY -> ArrayTypeName.of(TypeName.INT)
            }
            methodBuilder.addParameter(type, name)
            params.add(ParamInfo(name, kind))
        }
        return params
    }

    private fun intSeedExpr(
        params: List<ParamInfo>,
        fields: List<FieldInfo>,
        random: Random
    ): String {
        val base = random.nextInt(-200, 500)
        val choice = random.nextInt(3)
        if (choice == 0 && params.isNotEmpty()) {
            val p = params[random.nextInt(params.size)]
            return "$base + ${paramToInt(p)}"
        }
        if (choice == 1 && fields.isNotEmpty()) {
            val f = fields[random.nextInt(fields.size)]
            return "$base + ${fieldToInt(f)}"
        }
        return "$base"
    }

    private fun paramToInt(p: ParamInfo): String = when (p.kind) {
        CallParamKind.INT -> "(${p.name} & 0x3ff)"
        CallParamKind.LONG -> "(int) (${p.name} & 0x3ffL)"
        CallParamKind.STRING -> "(${p.name} != null ? ${p.name}.length() : 0)"
        CallParamKind.BOOLEAN -> "(${p.name} ? ${1} : ${0})"
        CallParamKind.DOUBLE -> "(int) Math.round(Math.max(-1000.0, Math.min(1000.0, ${p.name})))"
        CallParamKind.INT_ARRAY -> "(${p.name} != null ? ${p.name}.length : 0)"
    }

    private fun fieldToInt(f: FieldInfo): String = when (f.kind) {
        FieldKind.INT -> "(${f.name} & 0x3ff)"
        FieldKind.LONG -> "(int) (${f.name} & 0x3ffL)"
        FieldKind.BOOLEAN -> "(${f.name} ? 1 : 0)"
        FieldKind.STRING -> "(${f.name} != null ? ${f.name}.length() : 0)"
    }

    private fun maybeUpdateField(
        method: MethodSpec.Builder,
        fields: List<FieldInfo>,
        random: Random,
        intExpr: String?,
        strExpr: String?
    ) {
        if (fields.isEmpty() || random.nextInt(3) != 0) return
        val f = fields[random.nextInt(fields.size)]
        when (f.kind) {
            FieldKind.INT -> if (intExpr != null) method.addStatement("${f.name} = $intExpr")
            FieldKind.LONG -> if (intExpr != null) method.addStatement("${f.name} = (long) ($intExpr)")
            FieldKind.BOOLEAN -> if (intExpr != null) method.addStatement("${f.name} = ($intExpr) % 2 == 0")
            FieldKind.STRING -> if (strExpr != null) method.addStatement("${f.name} = $strExpr")
        }
    }

    private fun pickOp(random: Random, ops: Array<String>): String = ops[random.nextInt(ops.size)]

    // 0: for 数值累计循环
    private fun buildForAccumulate(
        method: MethodSpec.Builder,
        random: Random,
        used: MutableSet<String>,
        params: List<ParamInfo>,
        fields: List<FieldInfo>
    ) {
        val acc = randomIdentifier(random, used)
        val idx = randomIdentifier(random, used, 1, 3)
        val start = random.nextInt(0, 4)
        val end = random.nextInt(start + 3, start + 14)
        val step = random.nextInt(1, 4)
        val op = pickOp(random, arrayOf("+", "-", "^"))
        val factor = random.nextInt(1, 9)
        val bias = random.nextInt(0, 23)
        val mod = random.nextInt(2, 6)
        method.addStatement("int $acc = ${intSeedExpr(params, fields, random)}")
        method.beginControlFlow("for (int $idx = $start; $idx < $end; $idx += $step)")
        if (random.nextBoolean()) {
            method.beginControlFlow("if ($idx % $mod != 0)")
                .addStatement("$acc = $acc $op ($idx * $factor + $bias)")
                .endControlFlow()
        } else {
            method.addStatement("$acc = $acc $op ($idx * $factor - $bias)")
        }
        method.endControlFlow()
        maybeUpdateField(method, fields, random, acc, null)
        if (random.nextBoolean()) {
            method.returns(TypeName.INT).addStatement("return $acc")
        } else {
            method.addStatement("if ($acc == Integer.MIN_VALUE) { return; }")
        }
    }

    // 1: 位运算哈希混合
    private fun buildBitwiseHash(
        method: MethodSpec.Builder,
        random: Random,
        used: MutableSet<String>,
        params: List<ParamInfo>,
        fields: List<FieldInfo>
    ) {
        val valName = randomIdentifier(random, used)
        val tmpName = randomIdentifier(random, used)
        val shiftL = random.nextInt(1, 8)
        val shiftR = random.nextInt(1, 12)
        val mask1 = random.nextInt(0x100, 0x7fff)
        val mask2 = random.nextInt(0x10, 0x3fff)
        val op = pickOp(random, arrayOf("^", "|", "&"))
        method.addStatement("int $valName = ${intSeedExpr(params, fields, random)}")
        method.addStatement("int $tmpName = ($valName << $shiftL) ^ ($valName >>> $shiftR)")
        method.addStatement("$valName = ($tmpName $op 0x${mask1.toString(16)}) + ($valName & 0x${mask2.toString(16)})")
        maybeUpdateField(method, fields, random, valName, null)
        when (random.nextInt(3)) {
            0 -> method.returns(TypeName.INT).addStatement("return $valName")
            1 -> method.returns(TypeName.LONG).addStatement("return ($valName & 0xffffffffL) ^ ${random.nextInt(10, 9999)}L")
            else -> method.returns(TypeName.BOOLEAN).addStatement("return ($valName & 1) == 0")
        }
    }

    // 2: 多分支 if / else if / else 阈值分类
    private fun buildIfElseThreshold(
        method: MethodSpec.Builder,
        random: Random,
        used: MutableSet<String>,
        params: List<ParamInfo>,
        fields: List<FieldInfo>
    ) {
        val metric = randomIdentifier(random, used)
        val result = randomIdentifier(random, used)
        val t1 = random.nextInt(-50, 20)
        val t2 = t1 + random.nextInt(15, 80)
        val t3 = t2 + random.nextInt(15, 120)
        val w1 = randomSafeLiteral(random)
        val w2 = randomSafeLiteral(random)
        val w3 = randomSafeLiteral(random)
        val w4 = randomSafeLiteral(random)
        method.addStatement("int $metric = ${intSeedExpr(params, fields, random)}")
        if (random.nextBoolean()) {
            method.addStatement("\$T $result", String::class.java)
            method.beginControlFlow("if ($metric < $t1)")
                .addStatement("$result = \$S", w1)
                .nextControlFlow("else if ($metric < $t2)")
                .addStatement("$result = \$S", w2)
                .nextControlFlow("else if ($metric < $t3)")
                .addStatement("$result = \$S", w3)
                .nextControlFlow("else")
                .addStatement("$result = \$S", w4)
                .endControlFlow()
            maybeUpdateField(method, fields, random, "$result.length()", result)
            method.returns(String::class.java).addStatement("return $result")
        } else {
            val c1 = random.nextInt(1, 30)
            val c2 = random.nextInt(31, 60)
            val c3 = random.nextInt(61, 90)
            val c4 = random.nextInt(91, 120)
            method.addStatement("int $result")
            method.beginControlFlow("if ($metric < $t1)")
                .addStatement("$result = $metric + $c1")
                .nextControlFlow("else if ($metric < $t2)")
                .addStatement("$result = $metric - $c2")
                .nextControlFlow("else if ($metric < $t3)")
                .addStatement("$result = $c3")
                .nextControlFlow("else")
                .addStatement("$result = $c4")
                .endControlFlow()
            maybeUpdateField(method, fields, random, result, null)
            method.returns(TypeName.INT).addStatement("return $result")
        }
    }

    // 3: switch 状态分支（3..5 个不重复 case + default）
    private fun buildSwitchBranch(
        method: MethodSpec.Builder,
        random: Random,
        used: MutableSet<String>,
        params: List<ParamInfo>,
        fields: List<FieldInfo>
    ) {
        val key = randomIdentifier(random, used)
        val out = randomIdentifier(random, used)
        val mod = random.nextInt(5, 11)
        val caseCount = random.nextInt(3, 6)
        val caseValues = mutableSetOf<Int>()
        while (caseValues.size < caseCount) {
            caseValues.add(random.nextInt(0, mod))
        }
        method.addStatement("int $key = (${intSeedExpr(params, fields, random)}) % $mod")
        if (random.nextBoolean()) {
            method.addStatement("int $out")
            method.beginControlFlow("switch ($key)")
            for (cv in caseValues) {
                method.addCode("case $cv:\n")
                    .addStatement("  $out = ${random.nextInt(-100, 500)}")
                    .addStatement("  break")
            }
            method.addCode("default:\n")
                .addStatement("  $out = ${random.nextInt(1, 200)}")
                .addStatement("  break")
                .endControlFlow()
            maybeUpdateField(method, fields, random, out, null)
            method.returns(TypeName.INT).addStatement("return $out")
        } else {
            method.addStatement("\$T $out", String::class.java)
            method.beginControlFlow("switch ($key)")
            for (cv in caseValues) {
                method.addCode("case $cv:\n")
                    .addStatement("  $out = \$S", randomSafeLiteral(random))
                    .addStatement("  break")
            }
            method.addCode("default:\n")
                .addStatement("  $out = \$S", randomSafeLiteral(random))
                .addStatement("  break")
                .endControlFlow()
            maybeUpdateField(method, fields, random, "$out.length()", out)
            method.returns(String::class.java).addStatement("return $out")
        }
    }

    // 4: StringBuilder 拼接/翻转/安全截取
    private fun buildStringBuilderOps(
        method: MethodSpec.Builder,
        random: Random,
        used: MutableSet<String>,
        params: List<ParamInfo>,
        fields: List<FieldInfo>
    ) {
        val sbName = randomIdentifier(random, used)
        val resName = randomIdentifier(random, used)
        val part1 = randomSafeLiteral(random)
        val part2 = randomSafeLiteral(random)
        val num = random.nextInt(1, 999)
        method.addStatement("\$T $sbName = new \$T()", StringBuilder::class.java, StringBuilder::class.java)
        method.addStatement("$sbName.append(\$S).append(\"_$num\")", part1)
        val strParam = params.firstOrNull { it.kind == CallParamKind.STRING }
        if (strParam != null) {
            method.beginControlFlow("if (${strParam.name} != null)")
                .addStatement("$sbName.append('-').append(${strParam.name})")
                .endControlFlow()
        }
        method.addStatement("$sbName.append(\$S)", part2)
        if (random.nextBoolean()) {
            method.addStatement("$sbName.reverse()")
        }
        val cap = random.nextInt(6, 24)
        method.addStatement("int $resName = Math.min($sbName.length(), $cap)")
        val finalExpr = "$sbName.substring(0, $resName)"
        maybeUpdateField(method, fields, random, resName, finalExpr)
        if (random.nextBoolean()) {
            method.returns(String::class.java).addStatement("return $finalExpr")
        } else {
            method.returns(TypeName.INT).addStatement("return $sbName.length() + $resName")
        }
    }

    // 5: int[] 数组构造、填充与归约
    private fun buildIntArrayReduce(
        method: MethodSpec.Builder,
        random: Random,
        used: MutableSet<String>,
        params: List<ParamInfo>,
        fields: List<FieldInfo>
    ) {
        val arr = randomIdentifier(random, used)
        val idx = randomIdentifier(random, used, 1, 3)
        val acc = randomIdentifier(random, used)
        val len = random.nextInt(3, 9)
        val mul = random.nextInt(2, 11)
        val add = random.nextInt(-20, 40)
        method.addStatement("int[] $arr = new int[$len]")
        method.beginControlFlow("for (int $idx = 0; $idx < $arr.length; $idx++)")
            .addStatement("$arr[$idx] = $idx * $mul + $add")
            .endControlFlow()
        val arrParam = params.firstOrNull { it.kind == CallParamKind.INT_ARRAY }
        if (arrParam != null) {
            method.beginControlFlow("if (${arrParam.name} != null && ${arrParam.name}.length > 0)")
                .addStatement("$arr[0] = ${arrParam.name}[0]")
                .endControlFlow()
        }
        val mode = random.nextInt(4)
        method.addStatement("int $acc = $arr[0]")
        method.beginControlFlow("for (int $idx = 1; $idx < $arr.length; $idx++)")
        when (mode) {
            0 -> method.addStatement("$acc += $arr[$idx]")
            1 -> method.addStatement("if ($arr[$idx] > $acc) { $acc = $arr[$idx]; }")
            2 -> method.addStatement("if ($arr[$idx] < $acc) { $acc = $arr[$idx]; }")
            else -> method.addStatement("$acc ^= $arr[$idx]")
        }
        method.endControlFlow()
        maybeUpdateField(method, fields, random, acc, null)
        if (random.nextInt(3) == 0) {
            method.returns(ArrayTypeName.of(TypeName.INT))
                .addStatement("$arr[0] = $acc")
                .addStatement("return $arr")
        } else {
            method.returns(TypeName.INT).addStatement("return $acc")
        }
    }

    // 6: ArrayList<String> 填充并按长度过滤/统计
    private fun buildArrayListFilter(
        method: MethodSpec.Builder,
        random: Random,
        used: MutableSet<String>,
        params: List<ParamInfo>,
        fields: List<FieldInfo>
    ) {
        val listName = randomIdentifier(random, used)
        val itemName = randomIdentifier(random, used)
        val countName = randomIdentifier(random, used)
        val listType = ParameterizedTypeName.get(ClassName.get("java.util", "List"), ClassName.get(String::class.java))
        method.addStatement("\$T $listName = new \$T<>()", listType, ClassName.get(ArrayList::class.java))
        repeat(random.nextInt(2, 5)) {
            method.addStatement("$listName.add(\$S)", randomSafeLiteral(random))
        }
        val strParam = params.firstOrNull { it.kind == CallParamKind.STRING }
        if (strParam != null) {
            method.beginControlFlow("if (${strParam.name} != null && !${strParam.name}.isEmpty())")
                .addStatement("$listName.add(${strParam.name})")
                .endControlFlow()
        }
        val minLen = random.nextInt(3, 8)
        method.addStatement("int $countName = 0")
        method.beginControlFlow("for (\$T $itemName : $listName)", String::class.java)
            .beginControlFlow("if ($itemName.length() >= $minLen)")
            .addStatement("$countName++")
            .endControlFlow()
            .endControlFlow()
        maybeUpdateField(method, fields, random, countName, null)
        if (random.nextBoolean()) {
            method.returns(listType).addStatement("return $listName")
        } else {
            method.returns(TypeName.INT).addStatement("return $countName + $listName.size()")
        }
    }

    // 7: HashMap<String, Integer> 写入并汇总
    private fun buildHashMapAggregate(
        method: MethodSpec.Builder,
        random: Random,
        used: MutableSet<String>,
        params: List<ParamInfo>,
        fields: List<FieldInfo>
    ) {
        val mapName = randomIdentifier(random, used)
        val valName = randomIdentifier(random, used)
        val sumName = randomIdentifier(random, used)
        val mapType = ParameterizedTypeName.get(
            ClassName.get("java.util", "Map"),
            ClassName.get(String::class.java),
            TypeName.INT.box()
        )
        method.addStatement("\$T $mapName = new \$T<>()", mapType, ClassName.get(HashMap::class.java))
        val keys = mutableSetOf<String>()
        repeat(random.nextInt(2, 5)) {
            var k = randomSafeLiteral(random)
            while (!keys.add(k)) { k = randomSafeLiteral(random) }
            method.addStatement("$mapName.put(\$S, ${random.nextInt(1, 300)})", k)
        }
        val strParam = params.firstOrNull { it.kind == CallParamKind.STRING }
        if (strParam != null) {
            method.beginControlFlow("if (${strParam.name} != null)")
                .addStatement("$mapName.put(${strParam.name}, ${strParam.name}.length())")
                .endControlFlow()
        }
        method.addStatement("int $sumName = 0")
        method.beginControlFlow("for (\$T $valName : $mapName.values())", TypeName.INT.box())
            .addStatement("if ($valName != null) { $sumName += $valName; }")
            .endControlFlow()
        maybeUpdateField(method, fields, random, sumName, null)
        if (random.nextBoolean()) {
            method.returns(mapType).addStatement("return $mapName")
        } else {
            method.returns(TypeName.INT).addStatement("return $sumName")
        }
    }

    // 8: 确定性 Date 时间戳偏移计算（无系统时钟副作用、无异常）
    private fun buildDateOffset(
        method: MethodSpec.Builder,
        random: Random,
        used: MutableSet<String>,
        params: List<ParamInfo>,
        fields: List<FieldInfo>
    ) {
        val dateVar = randomIdentifier(random, used)
        val deltaVar = randomIdentifier(random, used)
        val epoch = 1_600_000_000_000L + random.nextInt(0, 100_000_000).toLong()
        val offset = random.nextInt(100, 90_000).toLong()
        val seed = intSeedExpr(params, fields, random)
        method.addStatement("long $deltaVar = ${epoch}L + ((long) ($seed) * ${offset}L)")
        method.addStatement("\$T $dateVar = new \$T($deltaVar)", Date::class.java, Date::class.java)
        maybeUpdateField(method, fields, random, "(int) ($dateVar.getTime() & 0x7fffL)", null)
        when (random.nextInt(3)) {
            0 -> method.returns(Date::class.java).addStatement("return $dateVar")
            1 -> method.returns(TypeName.LONG).addStatement("return Math.abs($dateVar.getTime() - ${epoch}L)")
            else -> {
                val cmp = random.nextInt(10, 5000).toLong()
                method.returns(TypeName.BOOLEAN).addStatement("return $dateVar.getTime() >= ${epoch - cmp}L")
            }
        }
    }

    // 9: Math 数学运算
    private fun buildMathCombine(
        method: MethodSpec.Builder,
        random: Random,
        used: MutableSet<String>,
        params: List<ParamInfo>,
        fields: List<FieldInfo>
    ) {
        val x = randomIdentifier(random, used)
        val y = randomIdentifier(random, used)
        val out = randomIdentifier(random, used)
        val scale = String.format(Locale.ROOT, "%.2f", random.nextDouble(0.25, 4.5))
        val bias = String.format(Locale.ROOT, "%.2f", random.nextDouble(-25.0, 75.0))
        method.addStatement("double $x = ${intSeedExpr(params, fields, random)} * $scale")
        method.addStatement("double $y = \$T.abs($x) + $bias", Math::class.java)
        val fn = when (random.nextInt(3)) {
            0 -> "\$T.max($x, $y)"
            1 -> "\$T.min($x, $y)"
            else -> "\$T.sqrt(\$T.abs($y) + 1.0)"
        }
        if (fn.startsWith("\$T.sqrt")) {
            method.addStatement("double $out = $fn", Math::class.java, Math::class.java)
        } else {
            method.addStatement("double $out = $fn", Math::class.java)
        }
        maybeUpdateField(method, fields, random, "(int) Math.round($out)", null)
        if (random.nextBoolean()) {
            method.returns(TypeName.DOUBLE).addStatement("return $out")
        } else {
            method.returns(TypeName.LONG).addStatement("return \$T.round($out)", Math::class.java)
        }
    }

    // 10: String 安全变换
    private fun buildStringTransform(
        method: MethodSpec.Builder,
        random: Random,
        used: MutableSet<String>,
        params: List<ParamInfo>,
        fields: List<FieldInfo>
    ) {
        val src = randomIdentifier(random, used)
        val out = randomIdentifier(random, used)
        val strParam = params.firstOrNull { it.kind == CallParamKind.STRING }
        val fallback = "  ${randomSafeLiteral(random)}  "
        if (strParam != null) {
            method.addStatement("\$T $src = ${strParam.name} != null ? ${strParam.name} : \$S", String::class.java, fallback)
        } else {
            method.addStatement("\$T $src = \$S", String::class.java, fallback)
        }
        when (random.nextInt(4)) {
            0 -> method.addStatement("\$T $out = $src.trim().toUpperCase(\$T.ROOT)", String::class.java, Locale::class.java)
            1 -> method.addStatement("\$T $out = $src.trim().toLowerCase(\$T.ROOT)", String::class.java, Locale::class.java)
            2 -> {
                val target = ('a' + random.nextInt(0, 6)).toString()
                val rep = ('k' + random.nextInt(0, 6)).toString()
                method.addStatement("\$T $out = $src.trim().replace(\$S, \$S)", String::class.java, target, rep)
            }
            else -> {
                val token = ('a' + random.nextInt(0, 10)).toString()
                method.addStatement("int $out = $src.indexOf(\$S)", token)
                maybeUpdateField(method, fields, random, out, null)
                method.returns(TypeName.INT).addStatement("return $out")
                return
            }
        }
        maybeUpdateField(method, fields, random, "$out.length()", out)
        method.returns(String::class.java).addStatement("return $out")
    }

    // 11: 收敛 while 循环（严格递减，绝不死循环）
    private fun buildConvergingWhile(
        method: MethodSpec.Builder,
        random: Random,
        used: MutableSet<String>,
        params: List<ParamInfo>,
        fields: List<FieldInfo>
    ) {
        val rem = randomIdentifier(random, used)
        val acc = randomIdentifier(random, used)
        val start = random.nextInt(5, 13)
        val step = random.nextInt(1, 4)
        val op = pickOp(random, arrayOf("+", "-", "^"))
        val mul = random.nextInt(2, 7)
        method.addStatement("int $rem = $start")
        method.addStatement("int $acc = ${intSeedExpr(params, fields, random)}")
        method.beginControlFlow("while ($rem > 0)")
            .addStatement("$acc = $acc $op ($rem * $mul)")
            .addStatement("$rem -= $step")
            .endControlFlow()
        maybeUpdateField(method, fields, random, acc, null)
        if (random.nextBoolean()) {
            method.returns(TypeName.INT).addStatement("return $acc")
        } else {
            method.returns(TypeName.BOOLEAN).addStatement("return $acc != 0")
        }
    }

    // 12: long[] 前缀和与滚动校验（纯计算，无异常、无副作用）
    private fun buildPrefixChecksum(
        method: MethodSpec.Builder,
        random: Random,
        used: MutableSet<String>,
        params: List<ParamInfo>,
        fields: List<FieldInfo>
    ) {
        val table = randomIdentifier(random, used)
        val idx = randomIdentifier(random, used, 1, 3)
        val checksum = randomIdentifier(random, used)
        val len = random.nextInt(3, 8)
        val mult = random.nextInt(2, 13)
        val salt = random.nextInt(5, 97)
        val shift = random.nextInt(1, 6)
        method.addStatement("long[] $table = new long[$len]")
        method.addStatement("$table[0] = (long) (${intSeedExpr(params, fields, random)}) + ${salt}L")
        method.beginControlFlow("for (int $idx = 1; $idx < $table.length; $idx++)")
            .addStatement("$table[$idx] = ($table[$idx - 1] * ${mult}L + ($idx + $salt)) ^ ($table[$idx - 1] >>> $shift)")
            .endControlFlow()
        method.addStatement("long $checksum = $table[$table.length - 1] & 0x7fffffffL")
        maybeUpdateField(method, fields, random, "(int) $checksum", null)
        when (random.nextInt(3)) {
            0 -> method.returns(TypeName.LONG).addStatement("return $checksum")
            1 -> method.returns(TypeName.INT).addStatement("return (int) ($checksum ^ ${random.nextInt(1, 999)})")
            else -> method.addStatement("if ($checksum < 0L) { return; }")
        }
    }

    // 13: 二维小循环校验和
    private fun buildNestedLoopChecksum(
        method: MethodSpec.Builder,
        random: Random,
        used: MutableSet<String>,
        params: List<ParamInfo>,
        fields: List<FieldInfo>
    ) {
        val sum = randomIdentifier(random, used)
        val row = randomIdentifier(random, used, 1, 3)
        val col = randomIdentifier(random, used, 1, 3)
        val rows = random.nextInt(2, 5)
        val cols = random.nextInt(2, 5)
        val mul = random.nextInt(1, 6)
        val op = pickOp(random, arrayOf("+", "^"))
        method.addStatement("int $sum = ${intSeedExpr(params, fields, random)}")
        method.beginControlFlow("for (int $row = 0; $row < $rows; $row++)")
            .beginControlFlow("for (int $col = 0; $col < $cols; $col++)")
            .addStatement("$sum = $sum $op (($row + 1) * ($col + $mul))")
            .endControlFlow()
            .endControlFlow()
        maybeUpdateField(method, fields, random, sum, null)
        method.returns(TypeName.INT).addStatement("return $sum")
    }

    // 14: 字符串字符统计循环
    private fun buildCharCountLoop(
        method: MethodSpec.Builder,
        random: Random,
        used: MutableSet<String>,
        params: List<ParamInfo>,
        fields: List<FieldInfo>
    ) {
        val text = randomIdentifier(random, used)
        val count = randomIdentifier(random, used)
        val idx = randomIdentifier(random, used, 1, 3)
        val ch = randomIdentifier(random, used, 1, 3)
        val lit = randomSafeLiteral(random) + randomSafeLiteral(random)
        val threshold = ('a' + random.nextInt(3, 18))
        method.addStatement("\$T $text = \$S", String::class.java, lit)
        method.addStatement("int $count = 0")
        method.beginControlFlow("for (int $idx = 0; $idx < $text.length(); $idx++)")
            .addStatement("char $ch = $text.charAt($idx)")
            .beginControlFlow("if ($ch >= '$threshold')")
            .addStatement("$count++")
            .endControlFlow()
            .endControlFlow()
        maybeUpdateField(method, fields, random, count, text)
        if (random.nextBoolean()) {
            method.returns(TypeName.INT).addStatement("return $count")
        } else {
            method.returns(TypeName.BOOLEAN).addStatement("return $count > 0")
        }
    }

    // 15: String.format 格式化拼接
    private fun buildStringFormatJoin(
        method: MethodSpec.Builder,
        random: Random,
        used: MutableSet<String>,
        params: List<ParamInfo>,
        fields: List<FieldInfo>
    ) {
        val tag = randomIdentifier(random, used)
        val num = randomIdentifier(random, used)
        val out = randomIdentifier(random, used)
        val sep = pickOp(random, arrayOf("-", "_", ":", "/"))
        val fmt = "%s$sep%d"
        method.addStatement("\$T $tag = \$S", String::class.java, randomSafeLiteral(random))
        method.addStatement("int $num = ${intSeedExpr(params, fields, random)}")
        method.addStatement("\$T $out = \$T.format(\$T.ROOT, \$S, $tag, $num)", String::class.java, String::class.java, Locale::class.java, fmt)
        maybeUpdateField(method, fields, random, "$out.length()", out)
        if (random.nextBoolean()) {
            method.returns(String::class.java).addStatement("return $out")
        } else {
            method.returns(TypeName.INT).addStatement("return $out.length()")
        }
    }
}
