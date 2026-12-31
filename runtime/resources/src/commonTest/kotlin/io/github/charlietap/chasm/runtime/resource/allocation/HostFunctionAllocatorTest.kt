package io.github.charlietap.chasm.runtime.resource.allocation

import io.github.charlietap.chasm.fixture.runtime.instance.functionAddress
import io.github.charlietap.chasm.fixture.runtime.instance.functionExternalValue
import io.github.charlietap.chasm.fixture.runtime.store
import io.github.charlietap.chasm.fixture.type.definedType
import io.github.charlietap.chasm.fixture.type.functionRecursiveType
import io.github.charlietap.chasm.runtime.host.RawHostFunction
import io.github.charlietap.chasm.runtime.instance.FunctionInstance
import io.github.charlietap.chasm.type.ext.definedType
import kotlin.test.Test
import kotlin.test.assertEquals

class HostFunctionAllocatorTest {

    @Test
    fun `can allocate a host function`() {

        val functions = mutableListOf<FunctionInstance>()
        val store = store(
            functions = functions,
        )

        val hostFunction = RawHostFunction { _, _ -> }

        val rtt = store.types.rtt(definedType(functionRecursiveType()))

        val expectedInstance = FunctionInstance.HostFunction(
            rtt = rtt,
            parameterCount = 0,
            resultCount = 0,
            function = hostFunction,
        )
        val expected = functionExternalValue(
            address = functionAddress(0),
        )

        val actual = HostFunctionAllocator(
            store = store,
            type = rtt,
            function = hostFunction,
        )

        assertEquals(expected, actual)
        assertEquals(expectedInstance, functions[0])
    }
}
