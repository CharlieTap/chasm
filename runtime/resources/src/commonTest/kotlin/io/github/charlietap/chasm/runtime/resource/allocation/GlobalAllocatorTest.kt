package io.github.charlietap.chasm.runtime.resource.allocation

import io.github.charlietap.chasm.fixture.runtime.instance.globalInstance
import io.github.charlietap.chasm.fixture.runtime.store
import io.github.charlietap.chasm.fixture.runtime.value.executionValue
import io.github.charlietap.chasm.fixture.type.table.typeWord
import io.github.charlietap.chasm.runtime.address.Address
import io.github.charlietap.chasm.runtime.ext.toLongFromBoxed
import io.github.charlietap.chasm.runtime.instance.GlobalInstance
import kotlin.test.Test
import kotlin.test.assertEquals

class GlobalAllocatorTest {

    @Test
    fun `can allocate a global instance`() {

        val globals = mutableListOf<GlobalInstance>()
        val store = store(
            globals = globals,
        )

        val type = typeWord()
        val value = executionValue().toLongFromBoxed()

        val expected = globalInstance(
            type = type,
            value = value,
        )

        val address = GlobalAllocator(store, type, value)

        assertEquals(Address.Global(0), address)
        assertEquals(expected, globals[0])
    }
}
