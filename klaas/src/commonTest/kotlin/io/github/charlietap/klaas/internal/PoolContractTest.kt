package io.github.charlietap.klaas.internal

import app.cash.burst.Burst
import io.github.charlietap.klaas.ClassType
import io.github.charlietap.klaas.JvmField
import io.github.charlietap.klaas.JvmMethod
import io.github.charlietap.klaas.JvmType
import io.github.charlietap.klaas.KlaasCapacity
import io.github.charlietap.klaas.KlaasClassFullException
import io.github.charlietap.klaas.MethodOwner
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals

@Burst
class PoolContractTest {

    private val owner = ClassType("Lexample/Owner;")
    private val other = ClassType("Lexample/Other;")

    @Test
    fun `equal symbols that are distinct objects share an entry`(
        capacity: KlaasCapacity,
    ) {

        val pool = ConstantPool(capacity)

        val method = pool.methodRef(JvmMethod(ClassType("Lexample/Owner;"), "run", JvmType.Int, JvmType.Long))
        val field = pool.fieldRef(JvmField(ClassType("Lexample/Owner;"), "state", JvmType.Long))
        val type = pool.classRef(ClassType("Lexample/Other;"))
        val array = pool.classRef(JvmType.Int.array())
        val text = pool.utf8(charArrayOf('r', 'u', 'n').concatToString())
        val count = pool.count

        assertEquals(method, pool.methodRef(JvmMethod(ClassType("Lexample/Owner;"), "run", JvmType.Int, JvmType.Long)))
        assertEquals(method, pool.methodRef(JvmMethod.of(ClassType("Lexample/Owner;"), "run", "(J)I")))
        assertEquals(field, pool.fieldRef(JvmField(ClassType("Lexample/Owner;"), "state", JvmType.Long)))
        assertEquals(type, pool.classRef(ClassType("Lexample/Other;")))
        assertEquals(array, pool.classRef(JvmType.Int.array()))
        assertEquals(text, pool.utf8("run"))
        assertEquals(count, pool.count)
    }

    @Test
    fun `interface and class method references differ`(
        capacity: KlaasCapacity,
    ) {

        val pool = ConstantPool(capacity)

        val onClass = pool.methodRef(JvmMethod.of(owner, "run", "()V"))
        val onInterface = pool.methodRef(JvmMethod.of(owner, "run", "()V", MethodOwner.Interface))
        val entries = entriesOf(pool)

        assertNotEquals(onClass, onInterface)
        assertEquals(TAG_METHOD, entries[onClass]!![0].toInt())
        assertEquals(TAG_INTERFACE_METHOD, entries[onInterface]!![0].toInt())
        assertContentEquals(entries[onClass]!!.copyOfRange(1, 5), entries[onInterface]!!.copyOfRange(1, 5))
    }

    @Test
    fun `long and double take two slots`(
        capacity: KlaasCapacity,
    ) {

        val pool = ConstantPool(capacity)
        assertEquals(1, pool.count)

        assertEquals(1, pool.long(1L shl 40))
        assertEquals(3, pool.count)
        assertEquals(3, pool.double(0x400921FB54442D18L))
        assertEquals(5, pool.count)
        assertEquals(5, pool.int(1 shl 20))
        assertEquals(6, pool.count)
        assertEquals(1, pool.long(1L shl 40))
        assertEquals(6, pool.count)
    }

    @Test
    fun `float and double are keyed by raw bits`(
        capacity: KlaasCapacity,
    ) {

        val pool = ConstantPool(capacity)

        val quiet = pool.float(0x7FC00000)
        val payload = pool.float(0x7FC00001)
        val zero = pool.float(0)
        val negativeZero = pool.float(0x80000000.toInt())
        val doubleQuiet = pool.double(0x7FF8000000000000L)
        val doublePayload = pool.double(0x7FF8000000000001L)
        val doubleZero = pool.double(0L)
        val doubleNegativeZero = pool.double(Long.MIN_VALUE)
        val count = pool.count

        assertEquals(8, setOf(quiet, payload, zero, negativeZero, doubleQuiet, doublePayload, doubleZero, doubleNegativeZero).size)
        assertEquals(payload, pool.float(0x7FC00001))
        assertEquals(doublePayload, pool.double(0x7FF8000000000001L))
        assertEquals(count, pool.count)

        val entries = entriesOf(pool)
        assertContentEquals(bytes(TAG_FLOAT, 0x7F, 0xC0, 0x00, 0x01), entries[payload])
        assertContentEquals(bytes(TAG_FLOAT, 0x80, 0x00, 0x00, 0x00), entries[negativeZero])
        assertContentEquals(bytes(TAG_DOUBLE, 0x7F, 0xF8, 0, 0, 0, 0, 0, 0x01), entries[doublePayload])
        assertContentEquals(bytes(TAG_DOUBLE, 0x80, 0, 0, 0, 0, 0, 0, 0), entries[doubleNegativeZero])
    }

    @Test
    fun `strings with nul and surrogates are modified utf8`(
        capacity: KlaasCapacity,
    ) {

        val pool = ConstantPool(capacity)

        val string = pool.string("a\u0000b😀\uD800c")
        val entries = entriesOf(pool)
        val utf8 = getU16(entries[string]!!, 1)

        assertEquals(TAG_STRING, entries[string]!![0].toInt())
        assertContentEquals(
            bytes(TAG_UTF8, 0, 14, 0x61, 0xC0, 0x80, 0x62, 0xED, 0xA0, 0xBD, 0xED, 0xB8, 0x80, 0xED, 0xA0, 0x80, 0x63),
            entries[utf8],
        )
    }

    @Test
    fun `restore undoes entries added after save`(
        capacity: KlaasCapacity,
    ) {

        val kept = JvmMethod(owner, "kept", JvmType.Void)
        val dropped = JvmMethod(other, "dropped", JvmType.Long, JvmType.Int)
        val droppedField = JvmField(other, "state", JvmType.Int)

        val pool = ConstantPool(capacity)
        val keptIndex = pool.methodRef(kept)
        pool.string("kept")
        val mark = IntArray(ConstantPool.MARK_SIZE)
        pool.save(mark)
        val count = pool.count
        val saved = bytesOf(pool)

        pool.methodRef(dropped)
        pool.fieldRef(droppedField)
        pool.long(5L)
        pool.string("dropped")
        pool.restore(mark)

        assertEquals(count, pool.count)
        assertContentEquals(saved, bytesOf(pool))
        assertEquals(keptIndex, pool.methodRef(kept))

        val reference = ConstantPool(capacity)
        reference.methodRef(kept)
        reference.string("kept")

        assertEquals(reference.int(99_999), pool.int(99_999))
        assertEquals(reference.methodRef(dropped), pool.methodRef(dropped))
        assertEquals(reference.fieldRef(droppedField), pool.fieldRef(droppedField))
        assertEquals(reference.string("dropped"), pool.string("dropped"))
        assertContentEquals(bytesOf(reference), bytesOf(pool))
    }

    @Test
    fun `restore after the table grew leaves earlier entries findable`(
        capacity: KlaasCapacity,
    ) {

        val earlier = List(300) { index -> JvmMethod(owner, "earlier$index", JvmType.Int, JvmType.Int) }
        val later = List(3000) { index -> JvmMethod(other, "later$index", JvmType.Long) }
        val added = List(10) { index -> JvmMethod(other, "added$index", JvmType.Void, other) }

        val pool = ConstantPool(capacity)
        val earlierMethods = earlier.map { method -> pool.methodRef(method) }
        val earlierStrings = List(300) { index -> pool.string("text$index") }
        val mark = IntArray(ConstantPool.MARK_SIZE)
        pool.save(mark)
        val count = pool.count

        for (method in later) {
            pool.methodRef(method)
        }
        for (index in 0 until 3000) {
            pool.int(1_000_000 + index)
        }
        pool.restore(mark)

        assertEquals(count, pool.count)
        for (index in earlier.indices) {
            assertEquals(earlierMethods[index], pool.methodRef(earlier[index]))
            assertEquals(earlierMethods[index], pool.methodRef(JvmMethod(owner, "earlier$index", JvmType.Int, JvmType.Int)))
            assertEquals(earlierStrings[index], pool.string("text$index"))
        }
        assertEquals(count, pool.count)

        val reference = ConstantPool(capacity)
        earlier.forEach { method -> reference.methodRef(method) }
        repeat(300) { index -> reference.string("text$index") }
        for (method in added) {
            assertEquals(reference.methodRef(method), pool.methodRef(method))
        }
        assertEquals(reference.methodRef(later[0]), pool.methodRef(later[0]))
        assertContentEquals(bytesOf(reference), bytesOf(pool))
    }

    @Test
    fun `the pool refuses the 65535th slot and restore recovers`(
        capacity: KlaasCapacity,
    ) {

        val pool = ConstantPool(capacity)
        pool.string("before")
        val mark = IntArray(ConstantPool.MARK_SIZE)
        pool.save(mark)

        var value = 1_000_000
        while (pool.count < 65534) {
            pool.int(value++)
        }

        assertFailsWith<KlaasClassFullException> { pool.long(7L shl 40) }
        assertEquals(65534, pool.count)
        assertEquals(65534, pool.int(value++))
        assertEquals(65535, pool.count)
        assertFailsWith<KlaasClassFullException> { pool.int(value) }
        assertFailsWith<KlaasClassFullException> { pool.methodRef(JvmMethod(owner, "late", JvmType.Void)) }
        assertEquals(65535, pool.count)

        pool.restore(mark)

        val reference = ConstantPool(capacity)
        reference.string("before")
        assertEquals(reference.methodRef(JvmMethod(owner, "late", JvmType.Void)), pool.methodRef(JvmMethod(owner, "late", JvmType.Void)))
        assertContentEquals(bytesOf(reference), bytesOf(pool))
    }

    @Test
    fun `a detached pool resolves to the indices a direct build gives`(
        capacity: KlaasCapacity,
    ) {

        val run = JvmMethod(owner, "run", JvmType.Int, JvmType.Long, other)
        val call = JvmMethod.of(other, "call", "([ILexample/Owner;)V", MethodOwner.Interface)
        val state = JvmField(owner, "state", JvmType.Long)
        val trace: List<(ConstantPool) -> Int> = listOf(
            { pool -> pool.methodRef(run) },
            { pool -> pool.string("text") },
            { pool -> pool.long(1L shl 40) },
            { pool -> pool.classRef(other) },
            { pool -> pool.int(70_000) },
            { pool -> pool.fieldRef(state) },
            { pool -> pool.utf8("run") },
            { pool -> pool.methodRef(call) },
            { pool -> pool.double(0x7FF8000000000001L) },
            { pool -> pool.string("text") },
            { pool -> pool.float(0x7FC00001) },
            { pool -> pool.methodRef(run) },
            { pool -> pool.string("run") },
            { pool -> pool.classRef(JvmType.Int.array()) },
            { pool -> pool.long(1L shl 40) },
            { pool -> pool.int(80_000) },
        )
        val split = 5

        val direct = ConstantPool(capacity)
        val directIndices = trace.map { intern -> intern(direct) }

        val target = ConstantPool(capacity)
        for (index in 0 until split) {
            assertEquals(directIndices[index], trace[index](target))
        }
        val worker = ConstantPool(capacity)
        val workerIndices = trace.drop(split).map { intern -> intern(worker) }
        val detached = worker.detach()
        val map = target.resolve(detached, IntArray(2))

        assertEquals(worker.count, detached.count)
        assertEquals(direct.count, target.count)
        assertContentEquals(bytesOf(direct), bytesOf(target))
        for (index in workerIndices.indices) {
            assertEquals(directIndices[split + index], map[workerIndices[index]])
        }
    }

    @Test
    fun `clear leaves no entry behind`(
        capacity: KlaasCapacity,
    ) {

        val method = JvmMethod(owner, "run", JvmType.Void)
        val field = JvmField(owner, "state", JvmType.Int)
        val pool = ConstantPool(capacity)

        for (size in listOf(4, 4000)) {

            pool.methodRef(method)
            pool.fieldRef(field)
            pool.long(5L)
            repeat(size) { index -> pool.string("gone$index") }
            pool.clear()

            assertEquals(1, pool.count)
            assertEquals(0, pool.byteSize)

            val reference = ConstantPool(capacity)
            assertEquals(reference.string("fresh"), pool.string("fresh"))
            assertEquals(reference.fieldRef(field), pool.fieldRef(field))
            assertEquals(reference.methodRef(method), pool.methodRef(method))
            assertEquals(reference.string("gone0"), pool.string("gone0"))
            assertContentEquals(bytesOf(reference), bytesOf(pool))
            pool.clear()
        }
    }

    private fun bytesOf(pool: ConstantPool): ByteArray {
        val bytes = ByteArray(pool.byteSize + 3)
        assertEquals(bytes.size, pool.writeTo(bytes, 3))
        return bytes.copyOfRange(3, bytes.size)
    }

    private fun entriesOf(pool: ConstantPool): Array<ByteArray?> {

        val bytes = bytesOf(pool)
        val entries = arrayOfNulls<ByteArray>(pool.count)

        var at = 0
        var index = 1
        while (index < pool.count) {
            val tag = bytes[at].toInt()
            val length = when (tag) {
                TAG_UTF8 -> 3 + getU16(bytes, at + 1)
                TAG_INT, TAG_FLOAT -> 5
                TAG_LONG, TAG_DOUBLE -> 9
                TAG_CLASS, TAG_STRING -> 3
                else -> 5
            }
            entries[index] = bytes.copyOfRange(at, at + length)
            at += length
            index += if (tag == TAG_LONG || tag == TAG_DOUBLE) 2 else 1
        }

        assertEquals(bytes.size, at)
        return entries
    }

    private fun bytes(vararg values: Int): ByteArray {
        return ByteArray(values.size) { index -> values[index].toByte() }
    }

    private companion object {
        const val TAG_UTF8 = 1
        const val TAG_INT = 3
        const val TAG_FLOAT = 4
        const val TAG_LONG = 5
        const val TAG_DOUBLE = 6
        const val TAG_CLASS = 7
        const val TAG_STRING = 8
        const val TAG_METHOD = 10
        const val TAG_INTERFACE_METHOD = 11
    }
}
