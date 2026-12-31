package cn.hx.plugin.junkcode.utils

import java.io.File
import java.util.Locale
import kotlin.random.Random

data class ValuesPalette(
    val colorNames: List<String> = emptyList(),
    val dimenNames: List<String> = emptyList(),
    val textSizeNames: List<String> = emptyList(),
    val textStyleNames: List<String> = emptyList(),
    val containerStyleNames: List<String> = emptyList()
)

internal object ValuesGenerator {
    private val HEX = "0123456789abcdef".toCharArray()
    private val LOWERCASE = "abcdefghijklmnopqrstuvwxyz".toCharArray()

    fun generate(
        resDir: File,
        resPrefix: String,
        random: Random,
        writer: FileSyncWriter? = null
    ): ValuesPalette {
        val prefix = resPrefix.lowercase(Locale.getDefault())
        val used = mutableSetOf<String>()

        val colorCount = random.nextInt(12, 25)
        val colorNames = ArrayList<String>(colorCount)
        val colorsXml = buildString {
            appendLine("<?xml version=\"1.0\" encoding=\"utf-8\"?>")
            appendLine("<resources>")
            repeat(colorCount) {
                val name = "${prefix}clr_${uniqueToken(random, used)}"
                colorNames.add(name)
                appendLine("    <color name=\"$name\">${randomColor(random)}</color>")
            }
            appendLine("</resources>")
        }

        val spacingCount = random.nextInt(10, 17)
        val textSizeCount = random.nextInt(6, 11)
        val dimenNames = ArrayList<String>(spacingCount)
        val textSizeNames = ArrayList<String>(textSizeCount)
        val dimensXml = buildString {
            appendLine("<?xml version=\"1.0\" encoding=\"utf-8\"?>")
            appendLine("<resources>")
            repeat(spacingCount) {
                val name = "${prefix}dim_${uniqueToken(random, used)}"
                dimenNames.add(name)
                appendLine("    <dimen name=\"$name\">${random.nextInt(2, 25)}dp</dimen>")
            }
            repeat(textSizeCount) {
                val name = "${prefix}txt_${uniqueToken(random, used)}"
                textSizeNames.add(name)
                appendLine("    <dimen name=\"$name\">${random.nextInt(11, 21)}sp</dimen>")
            }
            appendLine("</resources>")
        }

        val textStyleCount = random.nextInt(4, 9)
        val boxStyleCount = random.nextInt(3, 7)
        val textStyleNames = ArrayList<String>(textStyleCount)
        val containerStyleNames = ArrayList<String>(boxStyleCount)
        val stylesXml = buildString {
            appendLine("<?xml version=\"1.0\" encoding=\"utf-8\"?>")
            appendLine("<resources>")
            repeat(textStyleCount) {
                val name = "${prefix}TextStyle${uniqueToken(random, used).capitalizeCompat()}"
                textStyleNames.add(name)
                val clr = colorNames[random.nextInt(colorNames.size)]
                val txt = textSizeNames[random.nextInt(textSizeNames.size)]
                val pad = dimenNames[random.nextInt(dimenNames.size)]
                appendLine("    <style name=\"$name\">")
                appendLine("        <item name=\"android:textColor\">@color/$clr</item>")
                appendLine("        <item name=\"android:textSize\">@dimen/$txt</item>")
                appendLine("        <item name=\"android:padding\">@dimen/$pad</item>")
                appendLine("    </style>")
            }
            repeat(boxStyleCount) {
                val name = "${prefix}BoxStyle${uniqueToken(random, used).capitalizeCompat()}"
                containerStyleNames.add(name)
                val pad = dimenNames[random.nextInt(dimenNames.size)]
                val bg = colorNames[random.nextInt(colorNames.size)]
                appendLine("    <style name=\"$name\">")
                appendLine("        <item name=\"android:padding\">@dimen/$pad</item>")
                appendLine("        <item name=\"android:background\">@color/$bg</item>")
                appendLine("    </style>")
            }
            appendLine("</resources>")
        }

        writeXml(File(resDir, "values/${prefix}junk_colors.xml"), colorsXml, writer)
        writeXml(File(resDir, "values/${prefix}junk_dimens.xml"), dimensXml, writer)
        writeXml(File(resDir, "values/${prefix}junk_styles.xml"), stylesXml, writer)

        return ValuesPalette(
            colorNames = colorNames,
            dimenNames = dimenNames,
            textSizeNames = textSizeNames,
            textStyleNames = textStyleNames,
            containerStyleNames = containerStyleNames
        )
    }

    private fun writeXml(file: File, content: String, writer: FileSyncWriter?) {
        if (writer != null) {
            writer.writeText(file, content)
        } else {
            file.parentFile.mkdirs()
            file.writeText(content)
        }
    }

    private fun uniqueToken(random: Random, used: MutableSet<String>): String {
        while (true) {
            val len = random.nextInt(5, 9)
            val sb = StringBuilder(len)
            repeat(len) { sb.append(LOWERCASE[random.nextInt(LOWERCASE.size)]) }
            val candidate = sb.toString()
            if (used.add(candidate)) return candidate
        }
    }

    private fun randomColor(random: Random): String {
        val sb = StringBuilder(7).append('#')
        repeat(6) { sb.append(HEX[random.nextInt(HEX.size)]) }
        return sb.toString()
    }
}
