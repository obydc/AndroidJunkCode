package cn.hx.plugin.junkcode.utils

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater
import kotlin.math.abs
import kotlin.random.Random

/**
 * 纯 JDK 实现的轻量 RGB PNG 生成器（无 java.awt/ImageIO 依赖），
 * 生成尺寸 24..64、高对比几何图案且压缩率高的标准 8 位真彩色 PNG。
 */
internal object PngGenerator {
    private val PNG_SIGNATURE = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    )
    private val SIZES = intArrayOf(24, 28, 32, 36, 40, 44, 48, 56, 64)

    fun generatePng(random: Random): ByteArray {
        val width = SIZES[random.nextInt(SIZES.size)]
        val height = SIZES[random.nextInt(SIZES.size)]
        val stride = 1 + width * 3
        val raw = ByteArray(height * stride)

        val bg1 = randomRgb(random)
        val bg2 = randomContrastingRgb(random, bg1, minChannelSpread = 32)
        val bgMode = random.nextInt(4) // 0: 纯色, 1: 水平渐变, 2: 垂直渐变, 3: 对角渐变

        for (y in 0 until height) {
            val rowOff = y * stride
            raw[rowOff] = 0 // filter type: None
            for (x in 0 until width) {
                val t = when (bgMode) {
                    0 -> 0f
                    1 -> x.toFloat() / maxOf(1, width - 1)
                    2 -> y.toFloat() / maxOf(1, height - 1)
                    else -> (x + y).toFloat() / maxOf(1, width + height - 2)
                }
                val p = rowOff + 1 + x * 3
                raw[p] = lerpByte(bg1[0], bg2[0], t)
                raw[p + 1] = lerpByte(bg1[1], bg2[1], t)
                raw[p + 2] = lerpByte(bg1[2], bg2[2], t)
            }
        }

        val shapeCount = random.nextInt(2, 5)
        repeat(shapeCount) {
            val color = randomContrastingRgb(random, bg1, minChannelSpread = 48)
            when (random.nextInt(6)) {
                0 -> drawRect(raw, stride, width, height, random, color, filled = random.nextBoolean())
                1 -> drawCircleOrRing(raw, stride, width, height, random, color, ring = random.nextBoolean())
                2 -> drawDiamond(raw, stride, width, height, random, color)
                3 -> drawTriangle(raw, stride, width, height, random, color)
                4 -> drawDiagonalStripes(raw, stride, width, height, random, color)
                else -> drawCrossOrCorner(raw, stride, width, height, random, color)
            }
        }

        val out = ByteArrayOutputStream(512)
        out.write(PNG_SIGNATURE)
        val dos = DataOutputStream(out)
        val crc = CRC32()

        val ihdr = ByteArrayOutputStream(13)
        DataOutputStream(ihdr).apply {
            writeInt(width)
            writeInt(height)
            writeByte(8) // bit depth
            writeByte(2) // color type: Truecolor RGB
            writeByte(0) // compression
            writeByte(0) // filter
            writeByte(0) // interlace
        }
        writeChunk(dos, crc, "IHDR".toByteArray(Charsets.US_ASCII), ihdr.toByteArray())
        writeChunk(dos, crc, "IDAT".toByteArray(Charsets.US_ASCII), zlibCompress(raw))
        writeChunk(dos, crc, "IEND".toByteArray(Charsets.US_ASCII), ByteArray(0))
        return out.toByteArray()
    }

    private fun setPixel(raw: ByteArray, stride: Int, width: Int, height: Int, x: Int, y: Int, color: IntArray) {
        if (x !in 0 until width || y !in 0 until height) return
        val p = y * stride + 1 + x * 3
        raw[p] = color[0].toByte()
        raw[p + 1] = color[1].toByte()
        raw[p + 2] = color[2].toByte()
    }

    private fun drawRect(
        raw: ByteArray, stride: Int, width: Int, height: Int,
        random: Random, color: IntArray, filled: Boolean
    ) {
        val x1 = random.nextInt(0, maxOf(1, width - 6))
        val y1 = random.nextInt(0, maxOf(1, height - 6))
        val x2 = random.nextInt(x1 + 4, width)
        val y2 = random.nextInt(y1 + 4, height)
        val thick = random.nextInt(1, 4)
        for (y in y1..y2) {
            for (x in x1..x2) {
                if (filled || x - x1 < thick || x2 - x < thick || y - y1 < thick || y2 - y < thick) {
                    setPixel(raw, stride, width, height, x, y, color)
                }
            }
        }
    }

    private fun drawCircleOrRing(
        raw: ByteArray, stride: Int, width: Int, height: Int,
        random: Random, color: IntArray, ring: Boolean
    ) {
        val cx = random.nextInt(width / 5, maxOf(width / 5 + 1, width * 4 / 5))
        val cy = random.nextInt(height / 5, maxOf(height / 5 + 1, height * 4 / 5))
        val maxR = maxOf(4, minOf(width, height) / 2)
        val rOuter = random.nextInt(3, maxR)
        val rInner = if (ring) maxOf(1, rOuter - random.nextInt(2, maxOf(3, rOuter / 2 + 1))) else 0
        val oSq = rOuter * rOuter
        val iSq = rInner * rInner
        for (y in (cy - rOuter)..(cy + rOuter)) {
            val dy = y - cy
            for (x in (cx - rOuter)..(cx + rOuter)) {
                val dx = x - cx
                val dSq = dx * dx + dy * dy
                if (dSq <= oSq && (!ring || dSq >= iSq)) {
                    setPixel(raw, stride, width, height, x, y, color)
                }
            }
        }
    }

    private fun drawDiamond(
        raw: ByteArray, stride: Int, width: Int, height: Int,
        random: Random, color: IntArray
    ) {
        val cx = random.nextInt(width / 4, maxOf(width / 4 + 1, width * 3 / 4))
        val cy = random.nextInt(height / 4, maxOf(height / 4 + 1, height * 3 / 4))
        val radius = random.nextInt(4, maxOf(5, minOf(width, height) / 2))
        for (y in (cy - radius)..(cy + radius)) {
            for (x in (cx - radius)..(cx + radius)) {
                if (abs(x - cx) + abs(y - cy) <= radius) {
                    setPixel(raw, stride, width, height, x, y, color)
                }
            }
        }
    }

    private fun drawTriangle(
        raw: ByteArray, stride: Int, width: Int, height: Int,
        random: Random, color: IntArray
    ) {
        val size = random.nextInt(6, maxOf(7, minOf(width, height) * 2 / 3))
        val ox = random.nextInt(0, maxOf(1, width - size))
        val oy = random.nextInt(0, maxOf(1, height - size))
        val flip = random.nextBoolean()
        for (dy in 0 until size) {
            val span = if (flip) size - dy else dy + 1
            for (dx in 0 until span) {
                setPixel(raw, stride, width, height, ox + dx, oy + dy, color)
            }
        }
    }

    private fun drawDiagonalStripes(
        raw: ByteArray, stride: Int, width: Int, height: Int,
        random: Random, color: IntArray
    ) {
        val period = random.nextInt(6, 13)
        val band = random.nextInt(1, maxOf(2, period / 2))
        val offset = random.nextInt(0, period)
        val reverse = random.nextBoolean()
        for (y in 0 until height) {
            for (x in 0 until width) {
                val k = if (reverse) x - y + height + offset else x + y + offset
                if ((k % period + period) % period < band) {
                    setPixel(raw, stride, width, height, x, y, color)
                }
            }
        }
    }

    private fun drawCrossOrCorner(
        raw: ByteArray, stride: Int, width: Int, height: Int,
        random: Random, color: IntArray
    ) {
        val cx = random.nextInt(2, maxOf(3, width - 2))
        val cy = random.nextInt(2, maxOf(3, height - 2))
        val arm = random.nextInt(4, maxOf(5, minOf(width, height) / 2))
        val thick = random.nextInt(1, 4)
        for (d in -arm..arm) {
            for (t in 0 until thick) {
                setPixel(raw, stride, width, height, cx + d, cy + t, color)
                setPixel(raw, stride, width, height, cx + t, cy + d, color)
            }
        }
    }

    private fun randomRgb(random: Random): IntArray =
        intArrayOf(random.nextInt(256), random.nextInt(256), random.nextInt(256))

    private fun randomContrastingRgb(random: Random, base: IntArray, minChannelSpread: Int): IntArray {
        repeat(16) {
            val c = randomRgb(random)
            val diff = abs(c[0] - base[0]) + abs(c[1] - base[1]) + abs(c[2] - base[2])
            if (diff >= minChannelSpread * 2) return c
        }
        return intArrayOf(255 - base[0], 255 - base[1], 255 - base[2])
    }

    private fun lerpByte(a: Int, b: Int, t: Float): Byte =
        (a + ((b - a) * t).toInt()).coerceIn(0, 255).toByte()

    private fun zlibCompress(input: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.BEST_COMPRESSION)
        deflater.setInput(input)
        deflater.finish()
        val buf = ByteArray(1024)
        val out = ByteArrayOutputStream(maxOf(128, input.size / 4))
        while (!deflater.finished()) {
            val count = deflater.deflate(buf)
            out.write(buf, 0, count)
        }
        deflater.end()
        return out.toByteArray()
    }

    private fun writeChunk(dos: DataOutputStream, crc: CRC32, type: ByteArray, data: ByteArray) {
        dos.writeInt(data.size)
        dos.write(type)
        if (data.isNotEmpty()) {
            dos.write(data)
        }
        crc.reset()
        crc.update(type)
        if (data.isNotEmpty()) {
            crc.update(data)
        }
        dos.writeInt(crc.value.toInt())
    }
}
