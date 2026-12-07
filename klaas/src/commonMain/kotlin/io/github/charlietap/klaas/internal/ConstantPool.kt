package io.github.charlietap.klaas.internal

import io.github.charlietap.klaas.JvmField
import io.github.charlietap.klaas.JvmMethod
import io.github.charlietap.klaas.KlaasCapacity
import io.github.charlietap.klaas.KlaasClassFullException
import io.github.charlietap.klaas.MethodOwner
import io.github.charlietap.klaas.ReferenceType

internal class ConstantPool(
    capacity: KlaasCapacity,
) {

    private var bytes = ByteArray(capacity.poolBytes)

    var byteSize = 0
        private set

    var count = 1
        private set

    private var offsets = IntArray(capacity.poolConstants)
    private var hashes = IntArray(capacity.poolConstants)
    private var slots = IntArray(capacity.poolConstants)
    private var keys = LongArray(capacity.poolConstants)
    private var strings = arrayOfNulls<String>(capacity.poolConstants)

    private var table = IntArray(capacity.poolTableSlots)
    private var mask = table.size - 1
    private var entries = 0

    private var symbols = arrayOfNulls<Any>(capacity.poolSymbolSlots)
    private var symbolIndices = IntArray(capacity.poolSymbolSlots)
    private var symbolMask = symbols.size - 1
    private var symbolLog = IntArray(capacity.poolConstants)
    private var symbolCount = 0

    fun clear() {
        if (entries * 8 > table.size) {
            table.fill(0)
        } else {
            for (index in 1 until count) {
                if (offsets[index] != SECOND_HALF) {
                    table[slots[index]] = 0
                }
            }
        }
        strings.fill(null, 0, count)
        for (logged in 0 until symbolCount) {
            symbols[symbolLog[logged]] = null
        }
        byteSize = 0
        count = 1
        entries = 0
        symbolCount = 0
    }

    fun save(mark: IntArray) {
        mark[0] = count
        mark[1] = byteSize
        mark[2] = symbolCount
        mark[3] = entries
    }

    fun restore(mark: IntArray) {

        var index = count - 1
        while (index >= mark[0]) {
            if (offsets[index] != SECOND_HALF) {
                table[slots[index]] = 0
                strings[index] = null
            }
            index--
        }

        var logged = symbolCount - 1
        while (logged >= mark[2]) {
            symbols[symbolLog[logged]] = null
            logged--
        }

        count = mark[0]
        byteSize = mark[1]
        symbolCount = mark[2]
        entries = mark[3]
    }

    fun classRef(type: ReferenceType): Int {

        val cached = findSymbol(type, type.hash)
        if (cached != 0) {
            return cached
        }

        val index = pair(TAG_CLASS, utf8(type.internalName), 0)
        putSymbol(type, type.hash, index)

        return index
    }

    fun fieldRef(field: JvmField): Int {

        val cached = findSymbol(field, field.hash)
        if (cached != 0) {
            return cached
        }

        val owner = classRef(field.owner)
        val index = pair(TAG_FIELD, owner, nameAndType(field.name, field.type.descriptor))
        putSymbol(field, field.hash, index)

        return index
    }

    fun methodRef(method: JvmMethod): Int {

        val cached = findSymbol(method, method.hash)
        if (cached != 0) {
            return cached
        }

        val tag = if (method.ownerKind == MethodOwner.Interface) TAG_INTERFACE_METHOD else TAG_METHOD
        val owner = classRef(method.owner)
        val index = pair(tag, owner, nameAndType(method.name, method.descriptor))
        putSymbol(method, method.hash, index)

        return index
    }

    fun string(value: String): Int {
        return pair(TAG_STRING, utf8(value), 0)
    }

    fun int(value: Int): Int {
        return number(TAG_INT, value.toLong(), 4, 1)
    }

    fun float(bits: Int): Int {
        return number(TAG_FLOAT, bits.toLong(), 4, 1)
    }

    fun long(value: Long): Int {
        return number(TAG_LONG, value, 8, 2)
    }

    fun double(bits: Long): Int {
        return number(TAG_DOUBLE, bits, 8, 2)
    }

    fun utf8(value: String): Int {

        val hash = value.hashCode()
        var slot = spread(hash) and mask
        while (true) {
            val index = table[slot]
            if (index == 0) {
                break
            }
            val stored = strings[index]
            if (stored === value || (stored != null && hashes[index] == hash && stored == value)) {
                return index
            }
            slot = (slot + 1) and mask
        }

        val length = value.length
        ensureCapacity(3 + length * 3)
        val start = byteSize
        val end = encode(value, start + 3)
        val encoded = end - start - 3
        require(encoded <= 65535) { "A constant of $encoded encoded bytes is longer than a class file holds" }
        bytes[start] = TAG_UTF8.toByte()
        putU16(bytes, start + 1, encoded)

        val index = add(hash, slot, UTF8_KEY, start, end, 1)
        strings[index] = value

        return index
    }

    fun memberDescriptor(member: Int): String {
        val nameAndType = keys[member].toInt()
        return checkNotNull(strings[keys[nameAndType].toInt()])
    }

    fun writeTo(
        target: ByteArray,
        at: Int,
    ): Int {
        bytes.copyInto(target, at, 0, byteSize)
        return at + byteSize
    }

    fun detach(): DetachedPool {
        return DetachedPool(
            bytes = bytes.copyOf(byteSize),
            count = count,
            offsets = offsets.copyOf(count),
            keys = keys.copyOf(count),
            strings = strings.copyOf(count),
        )
    }

    fun resolve(
        detached: DetachedPool,
        scratch: IntArray,
    ): IntArray {

        val map = if (scratch.size >= detached.count) scratch else IntArray(maxOf(detached.count, scratch.size * 2))
        val source = detached.bytes

        for (index in 1 until detached.count) {
            val offset = detached.offsets[index]
            if (offset == SECOND_HALF) {
                continue
            }
            val key = detached.keys[index]
            map[index] = when (val tag = source[offset].toInt()) {
                TAG_UTF8 -> utf8(checkNotNull(detached.strings[index]))
                TAG_INT, TAG_FLOAT -> number(tag, key, 4, 1)
                TAG_LONG, TAG_DOUBLE -> number(tag, key, 8, 2)
                TAG_CLASS, TAG_STRING -> pair(tag, map[(key ushr 32).toInt()], 0)
                else -> pair(tag, map[(key ushr 32).toInt()], map[key.toInt()])
            }
        }

        return map
    }

    private fun nameAndType(
        name: String,
        descriptor: String,
    ): Int {
        val nameIndex = utf8(name)
        return pair(TAG_NAME_AND_TYPE, nameIndex, utf8(descriptor))
    }

    private fun pair(
        tag: Int,
        first: Int,
        second: Int,
    ): Int {

        val key = (first.toLong() shl 32) or second.toLong()
        val hash = (tag * 31 + first) * 31 + second
        var slot = spread(hash) and mask
        while (true) {
            val index = table[slot]
            if (index == 0) {
                break
            }
            if (hashes[index] == hash && keys[index] == key && bytes[offsets[index]].toInt() == tag) {
                return index
            }
            slot = (slot + 1) and mask
        }

        val wide = tag >= TAG_FIELD
        val length = if (wide) 5 else 3
        ensureCapacity(length)
        val start = byteSize
        bytes[start] = tag.toByte()
        putU16(bytes, start + 1, first)
        if (wide) {
            putU16(bytes, start + 3, second)
        }

        return add(hash, slot, key, start, start + length, 1)
    }

    private fun number(
        tag: Int,
        key: Long,
        width: Int,
        slotCount: Int,
    ): Int {

        val hash = (tag * 31 + key.toInt()) * 31 + (key ushr 32).toInt()
        var slot = spread(hash) and mask
        while (true) {
            val index = table[slot]
            if (index == 0) {
                break
            }
            if (hashes[index] == hash && keys[index] == key && bytes[offsets[index]].toInt() == tag) {
                return index
            }
            slot = (slot + 1) and mask
        }

        ensureCapacity(1 + width)
        val start = byteSize
        bytes[start] = tag.toByte()
        if (width == 4) {
            putU32(bytes, start + 1, key.toInt())
        } else {
            putU32(bytes, start + 1, (key ushr 32).toInt())
            putU32(bytes, start + 5, key.toInt())
        }

        return add(hash, slot, key, start, start + 1 + width, slotCount)
    }

    private fun add(
        hash: Int,
        slot: Int,
        key: Long,
        start: Int,
        end: Int,
        slotCount: Int,
    ): Int {

        val index = count
        if (index + slotCount > MAX_COUNT) {
            throw KlaasClassFullException("More than ${MAX_COUNT - 1} constants in one class")
        }
        if (index + slotCount > offsets.size) {
            val capacity = index + slotCount
            offsets = offsets.grown(capacity)
            hashes = hashes.grown(capacity)
            slots = slots.grown(capacity)
            keys = keys.grown(capacity)
            strings = strings.copyOf(keys.size)
        }

        offsets[index] = start
        hashes[index] = hash
        keys[index] = key
        if (slotCount == 2) {
            offsets[index + 1] = SECOND_HALF
        }
        byteSize = end
        count = index + slotCount
        entries++

        if (entries * 2 > table.size) {
            rehash()
        } else {
            table[slot] = index
            slots[index] = slot
        }

        return index
    }

    private fun rehash() {
        table = IntArray(table.size * 2)
        mask = table.size - 1
        for (index in 1 until count) {
            if (offsets[index] == SECOND_HALF) {
                continue
            }
            var slot = spread(hashes[index]) and mask
            while (table[slot] != 0) {
                slot = (slot + 1) and mask
            }
            table[slot] = index
            slots[index] = slot
        }
    }

    private fun encode(
        value: String,
        start: Int,
    ): Int {
        val bytes = bytes
        val length = value.length
        var at = start
        var plain = 0
        while (plain < length) {
            val unit = value[plain].code
            if (unit == 0 || unit > 0x7F) {
                break
            }
            bytes[at++] = unit.toByte()
            plain++
        }

        for (position in plain until length) {
            val unit = value[position].code
            when {
                unit in 0x01..0x7F -> {
                    bytes[at++] = unit.toByte()
                }
                unit < 0x800 -> {
                    bytes[at++] = (0xC0 or (unit ushr 6)).toByte()
                    bytes[at++] = (0x80 or (unit and 0x3F)).toByte()
                }
                else -> {
                    bytes[at++] = (0xE0 or (unit ushr 12)).toByte()
                    bytes[at++] = (0x80 or ((unit ushr 6) and 0x3F)).toByte()
                    bytes[at++] = (0x80 or (unit and 0x3F)).toByte()
                }
            }
        }
        return at
    }

    private fun findSymbol(
        symbol: Any,
        hash: Int,
    ): Int {
        val symbols = symbols
        var slot = spread(hash) and symbolMask
        while (true) {
            val stored = symbols[slot] ?: return 0
            if (stored === symbol || stored == symbol) {
                return symbolIndices[slot]
            }
            slot = (slot + 1) and symbolMask
        }
    }

    private fun putSymbol(
        symbol: Any,
        hash: Int,
        index: Int,
    ) {

        if ((symbolCount + 1) * 2 > symbols.size) {
            growSymbols()
        }

        var slot = spread(hash) and symbolMask
        while (symbols[slot] != null) {
            slot = (slot + 1) and symbolMask
        }
        symbols[slot] = symbol
        symbolIndices[slot] = index

        if (symbolCount == symbolLog.size) {
            symbolLog = symbolLog.grown(symbolCount + 1)
        }
        symbolLog[symbolCount++] = slot
    }

    private fun growSymbols() {

        val previous = symbols
        val previousIndices = symbolIndices
        symbols = arrayOfNulls(previous.size * 2)
        symbolIndices = IntArray(previous.size * 2)
        symbolMask = symbols.size - 1

        for (logged in 0 until symbolCount) {
            val from = symbolLog[logged]
            val symbol = checkNotNull(previous[from])
            var slot = spread(symbolHash(symbol)) and symbolMask
            while (symbols[slot] != null) {
                slot = (slot + 1) and symbolMask
            }
            symbols[slot] = symbol
            symbolIndices[slot] = previousIndices[from]
            symbolLog[logged] = slot
        }
    }

    private fun symbolHash(symbol: Any): Int {
        return when (symbol) {
            is ReferenceType -> symbol.hash
            is JvmField -> symbol.hash
            is JvmMethod -> symbol.hash
            else -> symbol.hashCode()
        }
    }

    private fun ensureCapacity(extra: Int) {
        if (byteSize + extra > bytes.size) {
            bytes = bytes.grown(byteSize + extra)
        }
    }

    private fun spread(hash: Int): Int {
        val mixed = hash * -0x61c88647
        return mixed xor (mixed ushr 15)
    }

    companion object {
        const val MARK_SIZE = 4

        private const val TAG_UTF8 = 1
        private const val TAG_INT = 3
        private const val TAG_FLOAT = 4
        private const val TAG_LONG = 5
        private const val TAG_DOUBLE = 6
        private const val TAG_CLASS = 7
        private const val TAG_STRING = 8
        private const val TAG_FIELD = 9
        private const val TAG_METHOD = 10
        private const val TAG_INTERFACE_METHOD = 11
        private const val TAG_NAME_AND_TYPE = 12

        private const val MAX_COUNT = 65535
        private const val SECOND_HALF = -1
        private const val UTF8_KEY = -1L
    }
}

internal class DetachedPool(
    val bytes: ByteArray,
    val count: Int,
    val offsets: IntArray,
    val keys: LongArray,
    val strings: Array<String?>,
)
