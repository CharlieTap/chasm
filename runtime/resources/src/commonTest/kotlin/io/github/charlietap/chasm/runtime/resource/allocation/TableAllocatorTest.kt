package io.github.charlietap.chasm.runtime.resource.allocation

import io.github.charlietap.chasm.fixture.runtime.instance.tableInstance
import io.github.charlietap.chasm.fixture.runtime.store
import io.github.charlietap.chasm.fixture.type.limits
import io.github.charlietap.chasm.fixture.type.table.canonicalTableType
import io.github.charlietap.chasm.runtime.address.Address
import io.github.charlietap.chasm.runtime.encoder.RV_NULL
import io.github.charlietap.chasm.runtime.instance.TableInstance
import kotlin.test.Test
import kotlin.test.assertEquals

class TableAllocatorTest {

    @Test
    fun `can allocate a table instance`() {

        val tables = mutableListOf<TableInstance>()
        val store = store(
            tables = tables,
        )

        val min = 3
        val limits = limits(min.toULong())
        val type = canonicalTableType(limits = limits)

        val elements = LongArray(min) {
            RV_NULL
        }

        val expected = tableInstance(
            type = type,
            elements = elements,
        )

        val address = TableAllocator(store, type, RV_NULL)

        assertEquals(Address.Table(0), address)
        assertEquals(expected, tables[0])
    }
}
