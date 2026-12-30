package cn.hx.plugin.junkcode.utils

import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

internal object DrawableGenerator {
    private val HEX = "0123456789abcdef".toCharArray()
    private val SIZES = intArrayOf(24, 32, 36, 40, 48, 56, 64, 72, 80, 96, 108, 120)
    private val VIEWPORTS = intArrayOf(64, 72, 96, 108, 120, 128)

    fun generateGradientResource(random: Random): String {
        return buildGradientXml(random, includeNamespace = true, viewport = 108.0, indent = "")
    }

    fun generateVectorDrawable(random: Random, gradientName: String?): String {
        val size = SIZES[random.nextInt(SIZES.size)]
        val viewport = VIEWPORTS[random.nextInt(VIEWPORTS.size)]
        val vw = viewport.toDouble()
        val pathCount = random.nextInt(2, 5)

        val sb = StringBuilder()
        sb.append("<vector xmlns:android=\"http://schemas.android.com/apk/res/android\"\n")
        if (gradientName == null) {
            sb.append("    xmlns:aapt=\"http://schemas.android.com/aapt\"\n")
        }
        sb.append("    android:width=\"${size}dp\"\n")
        sb.append("    android:height=\"${size}dp\"\n")
        sb.append("    android:viewportWidth=\"$viewport\"\n")
        sb.append("    android:viewportHeight=\"$viewport\">\n")

        val usedShapes = mutableSetOf<String>()
        for (i in 0 until pathCount) {
            var pathData = generateShapePath(random, vw)
            var guard = 0
            while (!usedShapes.add(pathData) && guard < 8) {
                pathData = generateShapePath(random, vw)
                guard++
            }
            val fillType = if (random.nextBoolean()) "nonZero" else "evenOdd"
            val strokeColor = if (random.nextBoolean()) randomRgb(random) else "#00000000"
            val strokeWidth = fmt(if (strokeColor == "#00000000") 0.0 else random.nextDouble(0.5, 3.0))

            sb.append("    <path\n")
            sb.append("        android:fillType=\"$fillType\"\n")
            sb.append("        android:pathData=\"$pathData\"\n")
            sb.append("        android:strokeWidth=\"$strokeWidth\"\n")
            sb.append("        android:strokeColor=\"$strokeColor\"")

            if (i == 0) {
                if (gradientName != null) {
                    sb.append("\n        android:fillColor=\"@color/$gradientName\" />\n")
                } else {
                    sb.append(">\n")
                    sb.append("        <aapt:attr name=\"android:fillColor\">\n")
                    sb.append(buildGradientXml(random, includeNamespace = false, viewport = vw, indent = "            "))
                    sb.append("\n        </aapt:attr>\n")
                    sb.append("    </path>\n")
                }
            } else {
                sb.append("\n        android:fillColor=\"${randomRgb(random)}\"")
                if (random.nextBoolean()) {
                    sb.append("\n        android:fillAlpha=\"${fmt(random.nextDouble(0.40, 1.00))}\"")
                }
                sb.append(" />\n")
            }
        }
        sb.append("</vector>")
        return sb.toString()
    }

    private fun buildGradientXml(
        random: Random,
        includeNamespace: Boolean,
        viewport: Double,
        indent: String
    ): String {
        val sx = fmt(random.nextDouble(0.0, viewport * 0.45))
        val sy = fmt(random.nextDouble(0.0, viewport * 0.45))
        val ex = fmt(random.nextDouble(viewport * 0.55, viewport))
        val ey = fmt(random.nextDouble(viewport * 0.55, viewport))
        val ns = if (includeNamespace) " xmlns:android=\"http://schemas.android.com/apk/res/android\"" else ""
        val stops = if (random.nextBoolean()) 2 else 3
        val sb = StringBuilder()
        sb.append("$indent<gradient$ns\n")
        sb.append("$indent    android:startX=\"$sx\"\n")
        sb.append("$indent    android:startY=\"$sy\"\n")
        sb.append("$indent    android:endX=\"$ex\"\n")
        sb.append("$indent    android:endY=\"$ey\"\n")
        sb.append("$indent    android:type=\"linear\">\n")
        sb.append("$indent    <item\n")
        sb.append("$indent        android:color=\"${randomArgb(random)}\"\n")
        sb.append("$indent        android:offset=\"0.0\" />\n")
        if (stops == 3) {
            val mid = fmt(random.nextDouble(0.25, 0.75))
            sb.append("$indent    <item\n")
            sb.append("$indent        android:color=\"${randomArgb(random)}\"\n")
            sb.append("$indent        android:offset=\"$mid\" />\n")
        }
        sb.append("$indent    <item\n")
        sb.append("$indent        android:color=\"${randomArgb(random)}\"\n")
        sb.append("$indent        android:offset=\"1.0\" />\n")
        sb.append("$indent</gradient>")
        return sb.toString()
    }

    private fun generateShapePath(random: Random, size: Double): String {
        return when (random.nextInt(8)) {
            0 -> buildPolygon(random, size)
            1 -> buildStar(random, size)
            2 -> buildRoundedRect(random, size)
            3 -> buildWaveRibbon(random, size)
            4 -> buildChevron(random, size)
            5 -> buildShieldOrDiamond(random, size)
            6 -> buildDoubleRing(random, size)
            else -> buildBezierWedge(random, size)
        }
    }

    private fun buildPolygon(random: Random, size: Double): String {
        val sides = random.nextInt(3, 10)
        val cx = random.nextDouble(size * 0.35, size * 0.65)
        val cy = random.nextDouble(size * 0.35, size * 0.65)
        val baseR = random.nextDouble(size * 0.16, size * 0.42)
        val rot = random.nextDouble(0.0, 2.0 * PI)
        val sb = StringBuilder()
        for (i in 0 until sides) {
            val angle = rot + 2.0 * PI * i / sides
            val r = baseR * random.nextDouble(0.75, 1.15)
            val x = fmt(clamp(cx + r * cos(angle), 0.0, size))
            val y = fmt(clamp(cy + r * sin(angle), 0.0, size))
            sb.append(if (i == 0) "M$x,$y" else "L$x,$y")
        }
        return sb.append('Z').toString()
    }

    private fun buildStar(random: Random, size: Double): String {
        val points = random.nextInt(4, 9)
        val cx = random.nextDouble(size * 0.38, size * 0.62)
        val cy = random.nextDouble(size * 0.38, size * 0.62)
        val outerR = random.nextDouble(size * 0.24, size * 0.44)
        val innerR = outerR * random.nextDouble(0.32, 0.62)
        val rot = random.nextDouble(0.0, 2.0 * PI)
        val sb = StringBuilder()
        for (i in 0 until points * 2) {
            val angle = rot + PI * i / points
            val r = if (i % 2 == 0) outerR else innerR
            val x = fmt(clamp(cx + r * cos(angle), 0.0, size))
            val y = fmt(clamp(cy + r * sin(angle), 0.0, size))
            sb.append(if (i == 0) "M$x,$y" else "L$x,$y")
        }
        return sb.append('Z').toString()
    }

    private fun buildRoundedRect(random: Random, size: Double): String {
        val x1 = random.nextDouble(size * 0.06, size * 0.30)
        val y1 = random.nextDouble(size * 0.06, size * 0.30)
        val w = random.nextDouble(size * 0.38, size * 0.80)
        val h = random.nextDouble(size * 0.28, size * 0.78)
        val x2 = clamp(x1 + w, x1 + 4.0, size * 0.94)
        val y2 = clamp(y1 + h, y1 + 4.0, size * 0.94)
        val r = minOf((x2 - x1) * 0.35, (y2 - y1) * 0.35, random.nextDouble(4.0, size * 0.22))
        return "M${fmt(x1 + r)},${fmt(y1)}" +
            "L${fmt(x2 - r)},${fmt(y1)}Q${fmt(x2)},${fmt(y1)} ${fmt(x2)},${fmt(y1 + r)}" +
            "L${fmt(x2)},${fmt(y2 - r)}Q${fmt(x2)},${fmt(y2)} ${fmt(x2 - r)},${fmt(y2)}" +
            "L${fmt(x1 + r)},${fmt(y2)}Q${fmt(x1)},${fmt(y2)} ${fmt(x1)},${fmt(y2 - r)}" +
            "L${fmt(x1)},${fmt(y1 + r)}Q${fmt(x1)},${fmt(y1)} ${fmt(x1 + r)},${fmt(y1)}Z"
    }

    private fun buildWaveRibbon(random: Random, size: Double): String {
        val yBase = random.nextDouble(size * 0.25, size * 0.65)
        val amp = random.nextDouble(size * 0.08, size * 0.22)
        val thick = random.nextDouble(size * 0.10, size * 0.26)
        val xMid = size * random.nextDouble(0.35, 0.65)
        val c1y = clamp(yBase - amp, 0.0, size)
        val c2y = clamp(yBase + amp, 0.0, size)
        val yEnd = clamp(yBase + random.nextDouble(-amp * 0.5, amp * 0.5), 0.0, size)
        val yEnd2 = clamp(yEnd + thick, 0.0, size)
        val b1y = clamp(c2y + thick, 0.0, size)
        val b2y = clamp(c1y + thick, 0.0, size)
        val yStart2 = clamp(yBase + thick, 0.0, size)
        return "M0,${fmt(yBase)}" +
            "C${fmt(xMid * 0.5)},${fmt(c1y)} ${fmt(xMid)},${fmt(c2y)} ${fmt(size)},${fmt(yEnd)}" +
            "L${fmt(size)},${fmt(yEnd2)}" +
            "C${fmt(xMid)},${fmt(b1y)} ${fmt(xMid * 0.5)},${fmt(b2y)} 0,${fmt(yStart2)}Z"
    }

    private fun buildChevron(random: Random, size: Double): String {
        val pad = random.nextDouble(size * 0.08, size * 0.22)
        val yTop = random.nextDouble(size * 0.12, size * 0.42)
        val yMid = random.nextDouble(size * 0.48, size * 0.78)
        val thick = random.nextDouble(size * 0.10, size * 0.22)
        val xCenter = random.nextDouble(size * 0.40, size * 0.60)
        return "M${fmt(pad)},${fmt(yTop)}" +
            "L${fmt(xCenter)},${fmt(yMid)}" +
            "L${fmt(size - pad)},${fmt(yTop)}" +
            "L${fmt(size - pad)},${fmt(clamp(yTop + thick, 0.0, size))}" +
            "L${fmt(xCenter)},${fmt(clamp(yMid + thick, 0.0, size))}" +
            "L${fmt(pad)},${fmt(clamp(yTop + thick, 0.0, size))}Z"
    }

    private fun buildShieldOrDiamond(random: Random, size: Double): String {
        val cx = random.nextDouble(size * 0.40, size * 0.60)
        val top = random.nextDouble(size * 0.06, size * 0.24)
        val bot = random.nextDouble(size * 0.76, size * 0.94)
        val halfW = random.nextDouble(size * 0.22, size * 0.42)
        val shoulder = top + (bot - top) * random.nextDouble(0.22, 0.50)
        val left = clamp(cx - halfW, 0.0, size)
        val right = clamp(cx + halfW, 0.0, size)
        return "M${fmt(cx)},${fmt(top)}" +
            "L${fmt(right)},${fmt(shoulder)}" +
            "Q${fmt(right)},${fmt((shoulder + bot) * 0.55)} ${fmt(cx)},${fmt(bot)}" +
            "Q${fmt(left)},${fmt((shoulder + bot) * 0.55)} ${fmt(left)},${fmt(shoulder)}Z"
    }

    private fun buildDoubleRing(random: Random, size: Double): String {
        val cx = random.nextDouble(size * 0.36, size * 0.64)
        val cy = random.nextDouble(size * 0.36, size * 0.64)
        val outerR = random.nextDouble(size * 0.24, size * 0.42)
        val innerR = outerR * random.nextDouble(0.42, 0.72)
        val sides = random.nextInt(5, 11)
        val rot = random.nextDouble(0.0, 2.0 * PI)
        val sb = StringBuilder()
        appendPoly(sb, cx, cy, outerR, sides, rot, size)
        appendPoly(sb, cx, cy, innerR, sides, rot, size)
        return sb.toString()
    }

    private fun appendPoly(sb: StringBuilder, cx: Double, cy: Double, r: Double, sides: Int, rot: Double, size: Double) {
        for (i in 0 until sides) {
            val angle = rot + 2.0 * PI * i / sides
            val x = fmt(clamp(cx + r * cos(angle), 0.0, size))
            val y = fmt(clamp(cy + r * sin(angle), 0.0, size))
            sb.append(if (i == 0) "M$x,$y" else "L$x,$y")
        }
        sb.append('Z')
    }

    private fun buildBezierWedge(random: Random, size: Double): String {
        val cx = random.nextDouble(size * 0.35, size * 0.65)
        val cy = random.nextDouble(size * 0.35, size * 0.65)
        val r = random.nextDouble(size * 0.22, size * 0.44)
        val a1 = random.nextDouble(0.0, 2.0 * PI)
        val span = random.nextDouble(PI * 0.35, PI * 1.15)
        val a2 = a1 + span
        val aMid = (a1 + a2) * 0.5
        val x1 = fmt(clamp(cx + r * cos(a1), 0.0, size))
        val y1 = fmt(clamp(cy + r * sin(a1), 0.0, size))
        val x2 = fmt(clamp(cx + r * cos(a2), 0.0, size))
        val y2 = fmt(clamp(cy + r * sin(a2), 0.0, size))
        val cpx = fmt(clamp(cx + r * 1.35 * cos(aMid), 0.0, size))
        val cpy = fmt(clamp(cy + r * 1.35 * sin(aMid), 0.0, size))
        return "M${fmt(cx)},${fmt(cy)}L$x1,$y1" + "Q$cpx,$cpy $x2,$y2" + "Z"
    }

    private fun randomRgb(random: Random): String {
        val sb = StringBuilder(7).append('#')
        repeat(6) { sb.append(HEX[random.nextInt(HEX.size)]) }
        return sb.toString()
    }

    private fun randomArgb(random: Random): String {
        val sb = StringBuilder(9).append('#')
        repeat(8) { sb.append(HEX[random.nextInt(HEX.size)]) }
        return sb.toString()
    }

    private fun clamp(v: Double, lo: Double, hi: Double): Double = maxOf(lo, minOf(hi, v))

    private fun fmt(v: Double): String = String.format(Locale.ROOT, "%.2f", v)
}
