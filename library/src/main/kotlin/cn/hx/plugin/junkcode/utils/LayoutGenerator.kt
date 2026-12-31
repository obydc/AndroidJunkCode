package cn.hx.plugin.junkcode.utils

import kotlin.random.Random

data class GeneratedLayout(
    val xml: String,
    val treeSignature: String,
    val viewIds: List<String>
)

internal object LayoutGenerator {

    private val ROOT_CONTAINERS = arrayOf("LinearLayout", "RelativeLayout", "FrameLayout", "ScrollView")
    private val NESTED_CONTAINERS = arrayOf(
        "LinearLayout", "FrameLayout", "RelativeLayout",
        "HorizontalScrollView", "TableLayout", "RadioGroup"
    )
    private val LEAF_VIEWS = arrayOf(
        "TextView", "Button", "ImageView", "EditText", "CheckBox", "Switch",
        "ToggleButton", "ProgressBar", "SeekBar", "RatingBar", "View", "Space",
        "Spinner", "Chronometer", "TextClock", "ImageButton"
    )
    private val COLOR_HEX = "0123456789abcdef".toCharArray()
    private val LOWERCASE = "abcdefghijklmnopqrstuvwxyz".toCharArray()
    private val SAFE_LABELS = arrayOf(
        "Item", "Status", "Title", "Detail", "Option", "Action", "Summary",
        "Section", "Header", "Footer", "Panel", "Entry", "Label", "Filter",
        "Search", "Submit", "Cancel", "Ready", "Active", "Preview", "Notice"
    )
    private val GRAVITIES = arrayOf("center", "center_vertical", "center_horizontal", "start", "end", "top")

    private class Node(
        val tag: String,
        val attrs: List<Pair<String, String>>,
        val children: MutableList<Node> = mutableListOf()
    ) {
        fun signature(sb: StringBuilder) {
            sb.append('(').append(tag)
            for (child in children) {
                child.signature(sb)
            }
            sb.append(')')
        }
    }

    private data class AttrContext(
        val random: Random,
        val usedIds: MutableSet<String>,
        val viewIds: MutableList<String>,
        val drawableNames: List<String>,
        val stringNames: List<String>,
        val valuesPalette: ValuesPalette
    )

    fun generate(
        random: Random,
        usedTreeSignatures: MutableSet<String> = mutableSetOf(),
        drawableNames: List<String> = emptyList(),
        stringNames: List<String> = emptyList(),
        valuesPalette: ValuesPalette = ValuesPalette()
    ): GeneratedLayout {
        var attempt = 0
        while (attempt < 64) {
            val minNodes = if (attempt < 24) 4 else 5
            val maxNodes = when {
                attempt < 16 -> 11
                attempt < 32 -> 14
                else -> 18
            }
            val maxDepth = when {
                attempt < 20 -> 4
                attempt < 40 -> 5
                else -> 6
            }
            val ctx = AttrContext(
                random = random,
                usedIds = mutableSetOf(),
                viewIds = mutableListOf(),
                drawableNames = drawableNames,
                stringNames = stringNames,
                valuesPalette = valuesPalette
            )
            val counter = IntArray(1)
            val targetNodes = random.nextInt(minNodes, maxNodes + 1)
            val rootTag = ROOT_CONTAINERS[random.nextInt(ROOT_CONTAINERS.size)]
            val root = buildNode(
                tag = rootTag,
                isRoot = true,
                depth = 1,
                maxDepth = maxDepth,
                targetNodes = targetNodes,
                counter = counter,
                ctx = ctx
            )
            val sig = StringBuilder().also { root.signature(it) }.toString()
            if (usedTreeSignatures.add(sig) || attempt == 63) {
                return GeneratedLayout(xml = renderXml(root), treeSignature = sig, viewIds = ctx.viewIds)
            }
            attempt++
        }
        error("Unreachable")
    }

    private fun buildNode(
        tag: String,
        isRoot: Boolean,
        depth: Int,
        maxDepth: Int,
        targetNodes: Int,
        counter: IntArray,
        ctx: AttrContext,
        forcedOrientation: String? = null
    ): Node {
        counter[0]++
        val rawAttrs = buildAttributes(tag, isRoot, ctx)
        val attrs = if (forcedOrientation == null) {
            rawAttrs
        } else {
            rawAttrs.filterNot { it.first == "android:orientation" } + ("android:orientation" to forcedOrientation)
        }
        val node = Node(tag, attrs)
        val random = ctx.random

        when (tag) {
            "ScrollView" -> {
                val childTag = arrayOf("LinearLayout", "FrameLayout", "RelativeLayout")[random.nextInt(3)]
                node.children.add(buildNode(childTag, false, depth + 1, maxDepth, targetNodes, counter, ctx))
            }

            "HorizontalScrollView" -> {
                node.children.add(
                    buildNode(
                        "LinearLayout", false, depth + 1, maxDepth, targetNodes, counter, ctx,
                        forcedOrientation = "horizontal"
                    )
                )
            }

            "TableLayout" -> {
                val rowCount = random.nextInt(1, 4)
                repeat(rowCount) {
                    if (counter[0] < targetNodes) {
                        node.children.add(buildNode("TableRow", false, depth + 1, maxDepth, targetNodes, counter, ctx))
                    }
                }
            }

            "TableRow" -> {
                val cellCount = random.nextInt(1, 4)
                repeat(cellCount) {
                    val leafTag = LEAF_VIEWS[random.nextInt(LEAF_VIEWS.size)]
                    node.children.add(Node(leafTag, buildAttributes(leafTag, false, ctx)))
                    counter[0]++
                }
            }

            "RadioGroup" -> {
                val btnCount = random.nextInt(2, 4)
                repeat(btnCount) {
                    node.children.add(Node("RadioButton", buildAttributes("RadioButton", false, ctx)))
                    counter[0]++
                }
            }

            "LinearLayout", "RelativeLayout", "FrameLayout" -> {
                val childCount = if (isRoot) {
                    random.nextInt(2, 5)
                } else if (depth < maxDepth && counter[0] < targetNodes) {
                    random.nextInt(1, 4)
                } else {
                    random.nextInt(0, 2)
                }
                repeat(childCount) {
                    if (counter[0] >= targetNodes && !(isRoot && node.children.isEmpty())) {
                        return@repeat
                    }
                    val canNest = depth + 1 < maxDepth && (targetNodes - counter[0] >= 2)
                    val childTag = if (canNest && random.nextInt(10) < 4) {
                        NESTED_CONTAINERS[random.nextInt(NESTED_CONTAINERS.size)]
                    } else {
                        LEAF_VIEWS[random.nextInt(LEAF_VIEWS.size)]
                    }
                    node.children.add(buildNode(childTag, false, depth + 1, maxDepth, targetNodes, counter, ctx))
                }
            }
        }
        return node
    }

    private fun buildAttributes(tag: String, isRoot: Boolean, ctx: AttrContext): List<Pair<String, String>> {
        val random = ctx.random
        val attrs = mutableListOf<Pair<String, String>>()
        if (isRoot) {
            attrs.add("xmlns:android" to "http://schemas.android.com/apk/res/android")
        }
        if ((isRoot || random.nextInt(10) < 6) && tag != "Space") {
            val id = randomId(random, ctx.usedIds)
            attrs.add("android:id" to "@+id/$id")
            ctx.viewIds.add(id)
        }

        val (width, height) = resolveLayoutSize(tag, isRoot, random)
        attrs.add("android:layout_width" to width)
        attrs.add("android:layout_height" to height)

        if (tag == "LinearLayout" || tag == "RadioGroup") {
            attrs.add("android:orientation" to if (random.nextBoolean()) "vertical" else "horizontal")
        }

        applySpacingAttrs(attrs, tag, isRoot, ctx)

        if (!isRoot && tag in setOf("LinearLayout", "RelativeLayout", "FrameLayout")
            && ctx.valuesPalette.containerStyleNames.isNotEmpty() && random.nextInt(10) < 4
        ) {
            val styleName = ctx.valuesPalette.containerStyleNames[random.nextInt(ctx.valuesPalette.containerStyleNames.size)]
            attrs.add("style" to "@style/$styleName")
        }

        if (tag != "Space" && random.nextInt(4) == 0) {
            attrs.add("android:background" to resolveBackgroundAttr(ctx))
        }

        when (tag) {
            "TextView", "Button", "CheckBox", "Switch", "ToggleButton", "RadioButton" -> {
                if (ctx.valuesPalette.textStyleNames.isNotEmpty() && random.nextInt(10) < 4) {
                    val styleName = ctx.valuesPalette.textStyleNames[random.nextInt(ctx.valuesPalette.textStyleNames.size)]
                    attrs.add("style" to "@style/$styleName")
                }
                if (random.nextInt(3) != 0) {
                    attrs.add("android:text" to resolveStringAttr(ctx, includeSuffix = true))
                }
                if (random.nextBoolean()) {
                    attrs.add("android:textSize" to resolveTextSizeAttr(ctx))
                }
                if (random.nextBoolean()) {
                    attrs.add("android:textColor" to resolveColorAttr(ctx))
                }
                if (tag == "TextView" && random.nextBoolean()) {
                    attrs.add("android:gravity" to GRAVITIES[random.nextInt(GRAVITIES.size)])
                }
            }

            "EditText" -> {
                attrs.add("android:hint" to resolveStringAttr(ctx, includeSuffix = false))
                attrs.add("android:inputType" to "text")
            }

            "ImageView", "ImageButton" -> {
                attrs.add("android:contentDescription" to resolveStringAttr(ctx, includeSuffix = false))
                if (ctx.drawableNames.isNotEmpty()) {
                    attrs.add("android:src" to resolveDrawableRef(ctx.drawableNames, random))
                }
            }

            "ProgressBar", "SeekBar" -> {
                val max = random.nextInt(50, 201)
                attrs.add("android:max" to max.toString())
                attrs.add("android:progress" to random.nextInt(0, max + 1).toString())
            }

            "RatingBar" -> {
                attrs.add("android:numStars" to random.nextInt(3, 7).toString())
                attrs.add("android:stepSize" to if (random.nextBoolean()) "0.5" else "1.0")
            }
        }
        return attrs
    }

    private fun resolveLayoutSize(tag: String, isRoot: Boolean, random: Random): Pair<String, String> {
        val width = when {
            isRoot -> "match_parent"
            tag == "ScrollView" || tag == "HorizontalScrollView" || tag == "TableLayout" || tag == "TableRow" -> "match_parent"
            tag == "View" && random.nextBoolean() -> "match_parent"
            random.nextInt(3) == 0 -> "match_parent"
            else -> "wrap_content"
        }
        val height = when {
            isRoot -> "match_parent"
            tag == "View" -> "${random.nextInt(1, 25)}dp"
            tag == "Space" -> "${random.nextInt(4, 28)}dp"
            else -> "wrap_content"
        }
        return width to height
    }

    private fun applySpacingAttrs(
        attrs: MutableList<Pair<String, String>>,
        tag: String,
        isRoot: Boolean,
        ctx: AttrContext
    ) {
        val random = ctx.random
        if ((isRoot || tag.endsWith("Layout")) && random.nextInt(3) == 0) {
            attrs.add("android:padding" to resolveDimenAttr(ctx, 2, 20))
        }
        if (!isRoot && tag != "Space" && tag != "TableRow" && random.nextInt(5) == 0) {
            attrs.add("android:layout_marginTop" to resolveDimenAttr(ctx, 2, 16))
        }
    }

    private fun resolveDimenAttr(ctx: AttrContext, minDp: Int, maxDpExclusive: Int): String {
        val random = ctx.random
        val dimens = ctx.valuesPalette.dimenNames
        if (dimens.isNotEmpty() && random.nextInt(10) < 7) {
            return "@dimen/${dimens[random.nextInt(dimens.size)]}"
        }
        return "${random.nextInt(minDp, maxDpExclusive)}dp"
    }

    private fun resolveTextSizeAttr(ctx: AttrContext): String {
        val random = ctx.random
        val sizes = ctx.valuesPalette.textSizeNames
        if (sizes.isNotEmpty() && random.nextInt(10) < 7) {
            return "@dimen/${sizes[random.nextInt(sizes.size)]}"
        }
        return "${random.nextInt(11, 20)}sp"
    }

    private fun resolveColorAttr(ctx: AttrContext): String {
        val random = ctx.random
        val colors = ctx.valuesPalette.colorNames
        if (colors.isNotEmpty() && random.nextInt(10) < 7) {
            return "@color/${colors[random.nextInt(colors.size)]}"
        }
        return randomColor(random)
    }

    private fun resolveStringAttr(ctx: AttrContext, includeSuffix: Boolean): String {
        val random = ctx.random
        if (ctx.stringNames.isNotEmpty() && random.nextInt(10) < 7) {
            val name = ctx.stringNames[random.nextInt(ctx.stringNames.size)]
            return "@string/$name"
        }
        val base = SAFE_LABELS[random.nextInt(SAFE_LABELS.size)]
        return if (includeSuffix) "$base ${random.nextInt(1, 99)}" else base
    }

    private fun resolveBackgroundAttr(ctx: AttrContext): String {
        val random = ctx.random
        if (ctx.drawableNames.isNotEmpty() && random.nextInt(10) < 5) {
            return resolveDrawableRef(ctx.drawableNames, random)
        }
        return resolveColorAttr(ctx)
    }

    private fun resolveDrawableRef(drawableNames: List<String>, random: Random): String {
        return "@drawable/${drawableNames[random.nextInt(drawableNames.size)]}"
    }

    private fun randomId(random: Random, usedIds: MutableSet<String>): String {
        while (true) {
            val len = random.nextInt(6, 11)
            val sb = StringBuilder(len)
            repeat(len) { sb.append(LOWERCASE[random.nextInt(LOWERCASE.size)]) }
            val candidate = sb.toString()
            if (usedIds.add(candidate)) return candidate
        }
    }

    private fun randomColor(random: Random): String {
        val sb = StringBuilder(7).append('#')
        repeat(6) { sb.append(COLOR_HEX[random.nextInt(COLOR_HEX.size)]) }
        return sb.toString()
    }

    private fun renderXml(root: Node): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
        appendNode(sb, root, 0)
        return sb.toString()
    }

    private fun appendNode(sb: StringBuilder, node: Node, indent: Int) {
        val pad = "    ".repeat(indent)
        sb.append(pad).append('<').append(node.tag)
        for ((k, v) in node.attrs) {
            sb.append('\n').append(pad).append("    ").append(k).append("=\"").append(v).append('"')
        }
        if (node.children.isEmpty()) {
            sb.append(" />\n")
        } else {
            sb.append(">\n")
            for (child in node.children) {
                appendNode(sb, child, indent + 1)
            }
            sb.append(pad).append("</").append(node.tag).append(">\n")
        }
    }
}
