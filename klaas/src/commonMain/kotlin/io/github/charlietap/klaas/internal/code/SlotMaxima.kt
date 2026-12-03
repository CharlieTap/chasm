package io.github.charlietap.klaas.internal.code

import io.github.charlietap.klaas.internal.ConstantPool
import io.github.charlietap.klaas.internal.getU16
import io.github.charlietap.klaas.internal.switchPadding

internal fun localsInUse(
    uses: IntArray,
    slots: Int,
): Int {
    var top = minOf(slots, uses.size) - 1
    while (top >= 0 && uses[top] == 0) {
        top--
    }
    return top + 1
}

internal class SlotMaxima {

    var maximumStack = 0
        private set

    private var depth = 0

    fun release(
        code: ByteArray,
        start: Int,
        from: Int,
        to: Int,
        uses: IntArray,
    ) {

        var offset = from
        while (offset < to) {
            val at = start + offset
            val opcode = code[at].toInt() and 0xFF
            offset += when (opcode) {
                in 0x15..0x19 -> {
                    forget(uses, code[at + 1].toInt() and 0xFF, opcode - 0x15)
                    2
                }
                in 0x36..0x3A -> {
                    forget(uses, code[at + 1].toInt() and 0xFF, opcode - 0x36)
                    2
                }
                in 0x1A..0x2D -> {
                    forget(uses, (opcode - 0x1A) and 3, (opcode - 0x1A) shr 2)
                    1
                }
                in 0x3B..0x4E -> {
                    forget(uses, (opcode - 0x3B) and 3, (opcode - 0x3B) shr 2)
                    1
                }
                0x84 -> {
                    uses[code[at + 1].toInt() and 0xFF]--
                    3
                }
                0xC4 -> {
                    releaseWide(uses, code[at + 1].toInt() and 0xFF, getU16(code, at + 2))
                }
                else -> {
                    length(code, at, offset, opcode)
                }
            }
        }
    }

    fun measure(
        code: ByteArray,
        start: Int,
        length: Int,
        frames: FrameTable,
        pool: ConstantPool,
    ) {

        maximumStack = 0
        depth = 0
        var frame = 0
        var offset = 0

        while (offset < length) {
            while (frame < frames.count && frames.position(frame) <= offset) {
                if (frames.written(frame, length)) {
                    setDepth(frames.stackSlots(frame))
                }
                frame++
            }
            offset += instruction(code, start, offset, pool)
        }
    }

    private fun releaseWide(
        uses: IntArray,
        opcode: Int,
        local: Int,
    ): Int {
        return when (opcode) {
            0x84 -> {
                uses[local]--
                6
            }
            in 0x15..0x19 -> {
                forget(uses, local, opcode - 0x15)
                4
            }
            else -> {
                forget(uses, local, opcode - 0x36)
                4
            }
        }
    }

    private fun forget(
        uses: IntArray,
        local: Int,
        kind: Int,
    ) {
        uses[local + slotsOfKind(kind) - 1]--
    }

    private fun length(
        code: ByteArray,
        at: Int,
        offset: Int,
        opcode: Int,
    ): Int {
        return when (opcode) {
            0x10, 0xBC -> 2
            0x11, 0x13, 0x14, in 0x99..0xA7, in 0xB2..0xB8, 0xBB, 0xBD, 0xC0, 0xC1, 0xC6, 0xC7 -> 3
            0xB9 -> 5
            0xAA, 0xAB -> switchLength(code, at, offset, opcode)
            else -> 1
        }
    }

    private fun switchLength(
        code: ByteArray,
        at: Int,
        offset: Int,
        opcode: Int,
    ): Int {

        val table = at + 1 + switchPadding(offset)
        if (opcode == 0xAA) {
            val low = (getU16(code, table + 4) shl 16) or getU16(code, table + 6)
            val high = (getU16(code, table + 8) shl 16) or getU16(code, table + 10)
            return table - at + 12 + (high - low + 1) * 4
        }

        val pairs = (getU16(code, table + 4) shl 16) or getU16(code, table + 6)
        return table - at + 8 + pairs * 8
    }

    private fun instruction(
        code: ByteArray,
        start: Int,
        offset: Int,
        pool: ConstantPool,
    ): Int {

        val at = start + offset
        val opcode = code[at].toInt() and 0xFF
        when (opcode) {
            in 0x01..0x08, 0x0B, 0x0C, 0x0D, 0x10, 0x11, 0x13, 0xBB -> {
                adjust(1)
            }
            0x09, 0x0A, 0x0E, 0x0F, 0x14 -> {
                adjust(2)
            }
            in 0x15..0x19 -> {
                adjust(slotsOfKind(opcode - 0x15))
            }
            in 0x1A..0x2D -> {
                adjust(slotsOfKind((opcode - 0x1A) shr 2))
            }
            in 0x36..0x3A -> {
                adjust(-slotsOfKind(opcode - 0x36))
            }
            in 0x3B..0x4E -> {
                adjust(-slotsOfKind((opcode - 0x3B) shr 2))
            }
            in 0x99..0x9E, 0xC6, 0xC7 -> {
                adjust(-1)
            }
            in 0x9F..0xA6 -> {
                adjust(-2)
            }
            0xA7, 0xAA, 0xAB, in 0xAC..0xB1, 0xBF -> {
                depth = 0
            }
            in 0xB2..0xB5 -> {
                val slots = typeSlots(pool.memberDescriptor(getU16(code, at + 1))[0])
                adjust(
                    when (opcode) {
                        0xB2 -> slots
                        0xB3 -> -slots
                        0xB4 -> slots - 1
                        else -> -slots - 1
                    },
                )
            }
            in 0xB6..0xB9 -> {
                adjust(invocation(pool.memberDescriptor(getU16(code, at + 1)), if (opcode == 0xB8) 0 else 1))
            }
            0xC4 -> {
                val wide = code[at + 1].toInt() and 0xFF
                if (wide in 0x15..0x19) {
                    adjust(slotsOfKind(wide - 0x15))
                } else if (wide in 0x36..0x3A) {
                    adjust(-slotsOfKind(wide - 0x36))
                }
                return if (wide == 0x84) 6 else 4
            }
            else -> {
                adjust(effect(opcode))
            }
        }

        return when (opcode) {
            in 0x15..0x19, in 0x36..0x3A -> 2
            0x84 -> 3
            else -> length(code, at, offset, opcode)
        }
    }

    private fun slotsOfKind(kind: Int): Int {
        return if (kind == LONG_KIND || kind == DOUBLE_KIND) 2 else 1
    }

    private fun adjust(change: Int) {
        setDepth(depth + change)
    }

    private fun setDepth(value: Int) {
        depth = value
        if (value > maximumStack) {
            maximumStack = value
        }
    }

    private fun invocation(
        descriptor: String,
        receiver: Int,
    ): Int {

        var arguments = 0
        var index = 1
        while (descriptor[index] != ')') {
            while (descriptor[index] == '[') {
                index++
            }
            val type = descriptor[index]
            arguments += if (descriptor[index - 1] == '[') 1 else typeSlots(type)
            index = if (type == 'L') descriptor.indexOf(';', index) + 1 else index + 1
        }

        return typeSlots(descriptor[index + 1]) - arguments - receiver
    }

    private fun typeSlots(type: Char): Int {
        return when (type) {
            'V' -> 0
            'J', 'D' -> 2
            else -> 1
        }
    }

    private fun effect(opcode: Int): Int {
        return when (opcode) {
            0x00, 0x2F, 0x31, 0x5F, in 0x74..0x77, 0x84, 0x86, 0x8A, 0x8B, 0x8F, in 0x91..0x93, 0xBC, 0xBD, 0xBE, 0xC0, 0xC1 -> 0
            in 0x2E..0x35, 0x57, in 0x78..0x7D, 0x88, 0x89, 0x8E, 0x90, 0x95, 0x96, 0xC2, 0xC3 -> -1
            0x58 -> -2
            0x50, 0x52 -> -4
            in 0x4F..0x56 -> -3
            0x59, 0x5A, 0x5B, 0x85, 0x87, 0x8C, 0x8D -> 1
            0x5C, 0x5D, 0x5E -> 2
            in 0x60..0x73 -> if ((opcode - 0x60) and 1 == 0) -1 else -2
            in 0x7E..0x83 -> if ((opcode - 0x7E) and 1 == 0) -1 else -2
            0x94, 0x97, 0x98 -> -3
            else -> error("Klaas does not write opcode $opcode")
        }
    }

    private companion object {
        const val LONG_KIND = 1
        const val DOUBLE_KIND = 3
    }
}
