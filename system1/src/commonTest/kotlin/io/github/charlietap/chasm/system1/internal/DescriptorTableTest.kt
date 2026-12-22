package io.github.charlietap.chasm.system1.internal

import io.github.charlietap.chasm.system1.fixture.descriptorEntry
import io.github.charlietap.chasm.system1.fixture.descriptorTable
import io.github.charlietap.chasm.system1.fixture.fakeStream
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.Value
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class DescriptorTableTest {

    @Test
    fun `insert takes the lowest free number after a removal in the middle`() {

        val table = descriptorTable(descriptorEntry(), descriptorEntry(), descriptorEntry(), descriptorEntry())
        val _ = table.remove(1)
        val _ = table.remove(2)

        val first = table.insert(descriptorEntry())
        val second = table.insert(descriptorEntry())
        val third = table.insert(descriptorEntry())

        assertEquals(listOf(Value(1), Value(2), Value(4)), listOf(first, second, third))
    }

    @Test
    fun `insert grows past the first slots and refuses more than the limit`() {

        val table = descriptorTable(limit = 20)

        val inserted = List(21) { _ -> table.insert(descriptorEntry()) }

        assertEquals(List(20) { fd -> Value(fd) } + Errno.MFILE, inserted)
    }

    @Test
    fun `get answers null for a number that was never open`() {

        val table = descriptorTable()

        assertNull(table[-1])
        assertNull(table[0])
        assertNull(table[Int.MAX_VALUE])
    }

    @Test
    fun `move onto itself changes nothing`() {

        val stream = fakeStream()
        val table = descriptorTable(descriptorEntry(stream))

        val errno = table.move(0, 0)

        assertEquals(Errno.SUCCESS, errno)
        assertSame(stream, table[0]?.descriptor)
        assertEquals(0, stream.closeCount)
    }

    @Test
    fun `move closes its target and frees its source`() {

        val source = fakeStream()
        val target = fakeStream()
        val table = descriptorTable(descriptorEntry(source), descriptorEntry(target))

        val errno = table.move(0, 1)

        assertEquals(Errno.SUCCESS, errno)
        assertNull(table[0])
        assertSame(source, table[1]?.descriptor)
        assertEquals(listOf(0, 1), listOf(source.closeCount, target.closeCount))
    }

    @Test
    fun `move needs both numbers open`() {

        val table = descriptorTable(descriptorEntry())

        assertEquals(Errno.BADF, table.move(0, 1))
        assertEquals(Errno.BADF, table.move(1, 0))
    }

    @Test
    fun `clear closes everything once`() {

        val streams = List(20) { _ -> fakeStream() }
        val entries = streams.map { stream -> descriptorEntry(stream) }
        val table = descriptorTable(*entries.toTypedArray())

        table.clear()
        table.clear()

        assertEquals(List(20) { _ -> 1 }, streams.map { stream -> stream.closeCount })
    }
}
