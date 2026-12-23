package com.kaori.shared.core.network

import kotlin.math.abs
import kotlin.math.sin

object Md5 {
    private val shifts = intArrayOf(
        7, 12, 17, 22, 7, 12, 17, 22, 7, 12, 17, 22, 7, 12, 17, 22,
        5, 9, 14, 20, 5, 9, 14, 20, 5, 9, 14, 20, 5, 9, 14, 20,
        4, 11, 16, 23, 4, 11, 16, 23, 4, 11, 16, 23, 4, 11, 16, 23,
        6, 10, 15, 21, 6, 10, 15, 21, 6, 10, 15, 21, 6, 10, 15, 21,
    )

    private val constants = IntArray(64) { index ->
        ((abs(sin(index + 1.0)) * 4294967296.0).toLong() and 0xFFFFFFFFL).toInt()
    }

    fun hash(input: String): String = hash(input.encodeToByteArray())

    fun hash(input: ByteArray): String {
        val bitLength = input.size.toLong() * 8L
        val paddingLength = ((56 - (input.size + 1) % 64) + 64) % 64
        val message = ByteArray(input.size + 1 + paddingLength + 8)
        input.copyInto(message)
        message[input.size] = 0x80.toByte()
        var length = bitLength
        repeat(8) { index ->
            message[message.size - 8 + index] = (length and 0xFFL).toByte()
            length = length ushr 8
        }

        var a0 = 0x67452301
        var b0 = 0xEFCDAB89.toInt()
        var c0 = 0x98BADCFE.toInt()
        var d0 = 0x10325476

        for (chunkStart in message.indices step 64) {
            val words = IntArray(16) { offset ->
                val i = chunkStart + offset * 4
                (message[i].toInt() and 0xFF) or
                    ((message[i + 1].toInt() and 0xFF) shl 8) or
                    ((message[i + 2].toInt() and 0xFF) shl 16) or
                    ((message[i + 3].toInt() and 0xFF) shl 24)
            }

            var a = a0
            var b = b0
            var c = c0
            var d = d0

            for (i in 0 until 64) {
                val f: Int
                val g: Int
                when {
                    i < 16 -> {
                        f = (b and c) or (b.inv() and d)
                        g = i
                    }
                    i < 32 -> {
                        f = (d and b) or (d.inv() and c)
                        g = (5 * i + 1) % 16
                    }
                    i < 48 -> {
                        f = b xor c xor d
                        g = (3 * i + 5) % 16
                    }
                    else -> {
                        f = c xor (b or d.inv())
                        g = (7 * i) % 16
                    }
                }
                val temp = d
                d = c
                c = b
                val sum = a + f + constants[i] + words[g]
                b += (sum shl shifts[i]) or (sum ushr (32 - shifts[i]))
                a = temp
            }

            a0 += a
            b0 += b
            c0 += c
            d0 += d
        }

        val digest = ByteArray(16)
        writeWord(digest, 0, a0)
        writeWord(digest, 4, b0)
        writeWord(digest, 8, c0)
        writeWord(digest, 12, d0)
        return digest.joinToString("") { byte ->
            (byte.toInt() and 0xFF).toString(16).padStart(2, '0')
        }
    }

    private fun writeWord(target: ByteArray, offset: Int, value: Int) {
        repeat(4) { index ->
            target[offset + index] = (value ushr (index * 8)).toByte()
        }
    }
}
