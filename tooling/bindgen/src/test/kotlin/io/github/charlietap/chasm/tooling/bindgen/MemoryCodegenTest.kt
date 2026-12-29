package io.github.charlietap.chasm.tooling.bindgen

import io.github.charlietap.chasm.fixture.type.i32ValueType
import io.github.charlietap.chasm.tooling.bindgen.fixture.function
import io.github.charlietap.chasm.tooling.bindgen.fixture.functionReturn
import io.github.charlietap.chasm.tooling.bindgen.fixture.memoryBinding
import io.github.charlietap.chasm.tooling.bindgen.fixture.stringScalarType
import io.github.charlietap.chasm.tooling.bindgen.fixture.wasmInterface
import kotlin.test.Test

class MemoryCodegenTest {

    @Test
    fun `generates memory`() = assertMemory(
        scenario = "SingleMemory",
        memories = listOf(memoryBinding("memory", "memory")),
    )

    @Test
    fun `generates multiple memories`() = assertMemory(
        scenario = "MultipleMemories",
        memories = listOf(
            memoryBinding("memory1", "memory1"),
            memoryBinding("memory2", "memory2"),
        ),
    )

    @Test
    fun `generates unexposed string memory`() = assertMemory(
        scenario = "StringMemory",
        memories = listOf(memoryBinding("_memory", "memory", exposed = false)),
        functions = listOf(stringFunction()),
    )

    @Test
    fun `shares exposed memory with string marshalling`() = assertMemory(
        scenario = "SharedStringMemory",
        memories = listOf(memoryBinding("memory", "memory")),
        functions = listOf(stringFunction()),
    )

    @Test
    fun `generates collision safe memory names`() = assertMemory(
        scenario = "CollidingMemoryNames",
        memories = listOf(
            memoryBinding(name = "readStringCall", wasmName = "readStringCall"),
            memoryBinding(name = "memory", wasmName = "memory"),
            memoryBinding(name = "_memory", wasmName = "_memory"),
            memoryBinding(name = "allocator", wasmName = "allocator"),
        ),
        functions = listOf(stringFunction()),
    )

    private fun assertMemory(
        scenario: String,
        memories: List<MemoryBinding>,
        functions: List<Function> = emptyList(),
    ) {
        assertGenerates(
            category = "memory",
            wasmInterface = wasmInterface(
                interfaceName = scenario,
                packageName = "com.test",
                functions = functions,
                memories = memories,
            ),
        )
    }

    private fun stringFunction() = function(
        name = "readString",
        returns = functionReturn(
            type = stringScalarType(),
            stringEncodingStrategy = StringEncodingStrategy.NULL_TERMINATED,
        ),
        resultTypes = listOf(i32ValueType()),
        wasmName = "read_string",
    )
}
