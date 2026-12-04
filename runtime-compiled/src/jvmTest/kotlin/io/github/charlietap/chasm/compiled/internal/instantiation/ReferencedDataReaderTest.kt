package io.github.charlietap.chasm.compiled.internal.instantiation

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.get
import io.github.charlietap.chasm.compiled.format.DataRow
import io.github.charlietap.chasm.compiled.format.GlobalSection
import io.github.charlietap.chasm.compiled.internal.ByteArrayDataReader
import io.github.charlietap.chasm.compiled.internal.InstantiationPlan
import io.github.charlietap.chasm.runtime.error.InstantiationError
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class ReferencedDataReaderTest {

    @Test
    fun `every row's bytes are read from its payload offset, active and passive`() {

        val plan = InstantiationPlan(
            functionTypes = intArrayOf(),
            definedFunctionCount = 0,
            startFunction = null,
            tables = emptyList(),
            memories = emptyList(),
            tags = intArrayOf(),
            globals = GlobalSection(emptyList(), emptyList()),
            elements = emptyList(),
            data = listOf(DataRow(0, 0L, 2), DataRow(1, 2L, 3)),
            tableSteps = emptyList(),
            memorySteps = emptyList(),
            programs = emptyList(),
            elementSegments = intArrayOf(),
            dataSegments = intArrayOf(0, 1),
            payloadStart = 4L,
        )

        val data = checkNotNull(ReferencedDataReader().read(plan, ByteArrayDataReader(byteArrayOf(9, 9, 9, 9, 1, 2, 3, 4, 5))).get())

        assertEquals(2, data.size)
        assertContentEquals(byteArrayOf(1, 2), data[0])
        assertContentEquals(byteArrayOf(3, 4, 5), data[1])
    }

    @Test
    fun `a reader that fails gives data unavailable`() {

        val plan = InstantiationPlan(
            functionTypes = intArrayOf(),
            definedFunctionCount = 0,
            startFunction = null,
            tables = emptyList(),
            memories = emptyList(),
            tags = intArrayOf(),
            globals = GlobalSection(emptyList(), emptyList()),
            elements = emptyList(),
            data = listOf(DataRow(0, 0L, 2)),
            tableSteps = emptyList(),
            memorySteps = emptyList(),
            programs = emptyList(),
            elementSegments = intArrayOf(),
            dataSegments = intArrayOf(0),
            payloadStart = 0L,
        )

        val result = ReferencedDataReader().read(plan, FailingDataReader())

        assertEquals(Err(InstantiationError.DataUnavailable("the payload cannot be read")), result)
    }
}
