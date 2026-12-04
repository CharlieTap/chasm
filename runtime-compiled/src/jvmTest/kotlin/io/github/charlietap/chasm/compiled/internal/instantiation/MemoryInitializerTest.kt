package io.github.charlietap.chasm.compiled.internal.instantiation

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import io.github.charlietap.chasm.compiled.format.GlobalSection
import io.github.charlietap.chasm.compiled.format.MemoryStep
import io.github.charlietap.chasm.compiled.format.TypeSection
import io.github.charlietap.chasm.compiled.format.ValueSource
import io.github.charlietap.chasm.compiled.internal.ByteArrayDataReader
import io.github.charlietap.chasm.compiled.internal.InstantiationPlan
import io.github.charlietap.chasm.compiled.internal.ModuleInterface
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.declarations.ModuleTypeResolver
import io.github.charlietap.chasm.executor.instantiator.ConstantExpressionEvaluator
import io.github.charlietap.chasm.fixture.runtime.instance.dataAddress
import io.github.charlietap.chasm.fixture.runtime.instance.dataInstance
import io.github.charlietap.chasm.fixture.runtime.instance.memoryAddress
import io.github.charlietap.chasm.fixture.runtime.instance.memoryInstance
import io.github.charlietap.chasm.fixture.runtime.instance.moduleInstance
import io.github.charlietap.chasm.fixture.runtime.store
import io.github.charlietap.chasm.fixture.type.i32AddressType
import io.github.charlietap.chasm.fixture.type.limits
import io.github.charlietap.chasm.fixture.type.memoryType
import io.github.charlietap.chasm.memory.ByteBufferLinearMemory
import io.github.charlietap.chasm.memory.init.LinearMemoryLoader
import io.github.charlietap.chasm.runtime.error.InstantiationError
import io.github.charlietap.chasm.runtime.error.InvocationError
import io.github.charlietap.chasm.runtime.instance.DataInstance
import io.github.charlietap.chasm.runtime.memory.LinearMemory
import io.github.charlietap.chasm.runtime.type.RuntimeTypeMap
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

@OptIn(ExperimentalUnsignedTypes::class)
class MemoryInitializerTest {

    @Test
    fun `a copy lands at its offset`() {

        val memory = ByteBufferLinearMemory(LinearMemory.Pages(1u))
        val store = store(
            data = mutableListOf(dataInstance(ubyteArrayOf(1u, 2u, 3u))),
            memories = mutableListOf(memoryInstance(memoryType(i32AddressType(), limits(1u)), memory)),
        )
        val instance = moduleInstance(memAddresses = mutableListOf(memoryAddress(0)), dataAddresses = mutableListOf(dataAddress(0)))
        val scope = InstantiationScope(
            config = RuntimeConfig(),
            store = store,
            instance = instance,
            runtimeTypes = RuntimeTypeMap.Empty,
            declared = ModuleInterface(TypeSection(emptyList(), emptyList()), emptyList(), emptyList()),
            plan = InstantiationPlan(
                functionTypes = intArrayOf(),
                definedFunctionCount = 0,
                startFunction = null,
                tables = emptyList(),
                memories = emptyList(),
                tags = intArrayOf(),
                globals = GlobalSection(emptyList(), emptyList()),
                elements = emptyList(),
                data = emptyList(),
                tableSteps = emptyList(),
                memorySteps = listOf(MemoryStep(0, ValueSource.Bits(4L), 1L, 3, 0, 1)),
                programs = emptyList(),
                elementSegments = intArrayOf(),
                dataSegments = intArrayOf(),
                payloadStart = 2L,
            ),
            types = ModuleTypeResolver(emptyList(), intArrayOf()),
        )

        val result = MemoryInitializer(InstantiationValueResolver(::ConstantExpressionEvaluator), ::LinearMemoryLoader)
            .initialize(scope, ByteArrayDataReader(byteArrayOf(0, 0, 0, 1, 2, 3)))

        assertEquals(Ok(Unit), result)
        assertEquals(listOf<Byte>(0, 1, 2, 3, 0), (3..7).map { pointer -> memory.readI8(pointer) })
    }

    @Test
    fun `a completed step empties the rows it lists and no others`() {

        val memory = ByteBufferLinearMemory(LinearMemory.Pages(1u))
        val store = store(
            data = mutableListOf(
                dataInstance(ubyteArrayOf(1u)),
                dataInstance(ubyteArrayOf(2u)),
                dataInstance(ubyteArrayOf(3u)),
            ),
            memories = mutableListOf(memoryInstance(memoryType(i32AddressType(), limits(1u)), memory)),
        )
        val instance = moduleInstance(
            memAddresses = mutableListOf(memoryAddress(0)),
            dataAddresses = mutableListOf(dataAddress(0), dataAddress(1), dataAddress(2)),
        )
        val scope = InstantiationScope(
            config = RuntimeConfig(),
            store = store,
            instance = instance,
            runtimeTypes = RuntimeTypeMap.Empty,
            declared = ModuleInterface(TypeSection(emptyList(), emptyList()), emptyList(), emptyList()),
            plan = InstantiationPlan(
                functionTypes = intArrayOf(),
                definedFunctionCount = 0,
                startFunction = null,
                tables = emptyList(),
                memories = emptyList(),
                tags = intArrayOf(),
                globals = GlobalSection(emptyList(), emptyList()),
                elements = emptyList(),
                data = emptyList(),
                tableSteps = emptyList(),
                memorySteps = listOf(MemoryStep(0, ValueSource.Bits(0L), 1L, 1, 1, 1)),
                programs = emptyList(),
                elementSegments = intArrayOf(),
                dataSegments = intArrayOf(),
                payloadStart = 0L,
            ),
            types = ModuleTypeResolver(emptyList(), intArrayOf()),
        )

        val result = MemoryInitializer(InstantiationValueResolver(::ConstantExpressionEvaluator), ::LinearMemoryLoader)
            .initialize(scope, ByteArrayDataReader(byteArrayOf(1, 2, 3)))

        assertEquals(Ok(Unit), result)
        assertContentEquals(ubyteArrayOf(1u), store.data[0].bytes)
        assertContentEquals(DataInstance.EMPTY, store.data[1].bytes)
        assertContentEquals(ubyteArrayOf(3u), store.data[2].bytes)
        assertEquals(2.toByte(), memory.readI8(0))
    }

    @Test
    fun `a copy past the end fails, its own rows and those of later steps keep their bytes, and those of earlier steps are empty`() {

        val memory = ByteBufferLinearMemory(LinearMemory.Pages(1u))
        val store = store(
            data = mutableListOf(
                dataInstance(ubyteArrayOf(1u)),
                dataInstance(ubyteArrayOf(2u, 2u, 2u)),
                dataInstance(ubyteArrayOf(3u)),
            ),
            memories = mutableListOf(memoryInstance(memoryType(i32AddressType(), limits(1u)), memory)),
        )
        val instance = moduleInstance(
            memAddresses = mutableListOf(memoryAddress(0)),
            dataAddresses = mutableListOf(dataAddress(0), dataAddress(1), dataAddress(2)),
        )
        val scope = InstantiationScope(
            config = RuntimeConfig(),
            store = store,
            instance = instance,
            runtimeTypes = RuntimeTypeMap.Empty,
            declared = ModuleInterface(TypeSection(emptyList(), emptyList()), emptyList(), emptyList()),
            plan = InstantiationPlan(
                functionTypes = intArrayOf(),
                definedFunctionCount = 0,
                startFunction = null,
                tables = emptyList(),
                memories = emptyList(),
                tags = intArrayOf(),
                globals = GlobalSection(emptyList(), emptyList()),
                elements = emptyList(),
                data = emptyList(),
                tableSteps = emptyList(),
                memorySteps = listOf(
                    MemoryStep(0, ValueSource.Bits(0L), 0L, 1, 0, 1),
                    MemoryStep(0, ValueSource.Bits((LinearMemory.PAGE_SIZE - 1).toLong()), 1L, 3, 1, 1),
                    MemoryStep(0, ValueSource.Bits(8L), 4L, 1, 2, 1),
                ),
                programs = emptyList(),
                elementSegments = intArrayOf(),
                dataSegments = intArrayOf(),
                payloadStart = 0L,
            ),
            types = ModuleTypeResolver(emptyList(), intArrayOf()),
        )

        val result = MemoryInitializer(InstantiationValueResolver(::ConstantExpressionEvaluator), ::LinearMemoryLoader)
            .initialize(scope, ByteArrayDataReader(byteArrayOf(1, 2, 2, 2, 3)))

        assertEquals(Err(InvocationError.MemoryOperationOutOfBounds), result)
        assertContentEquals(DataInstance.EMPTY, store.data[0].bytes)
        assertContentEquals(ubyteArrayOf(2u, 2u, 2u), store.data[1].bytes)
        assertContentEquals(ubyteArrayOf(3u), store.data[2].bytes)
        assertEquals(1.toByte(), memory.readI8(0))
        assertEquals(0.toByte(), memory.readI8(8))
    }

    @Test
    fun `a reader that fails on a step gives data unavailable and that step's rows keep their bytes`() {

        val memory = ByteBufferLinearMemory(LinearMemory.Pages(1u))
        val store = store(
            data = mutableListOf(dataInstance(ubyteArrayOf(1u, 2u))),
            memories = mutableListOf(memoryInstance(memoryType(i32AddressType(), limits(1u)), memory)),
        )
        val instance = moduleInstance(memAddresses = mutableListOf(memoryAddress(0)), dataAddresses = mutableListOf(dataAddress(0)))
        val scope = InstantiationScope(
            config = RuntimeConfig(),
            store = store,
            instance = instance,
            runtimeTypes = RuntimeTypeMap.Empty,
            declared = ModuleInterface(TypeSection(emptyList(), emptyList()), emptyList(), emptyList()),
            plan = InstantiationPlan(
                functionTypes = intArrayOf(),
                definedFunctionCount = 0,
                startFunction = null,
                tables = emptyList(),
                memories = emptyList(),
                tags = intArrayOf(),
                globals = GlobalSection(emptyList(), emptyList()),
                elements = emptyList(),
                data = emptyList(),
                tableSteps = emptyList(),
                memorySteps = listOf(MemoryStep(0, ValueSource.Bits(0L), 0L, 2, 0, 1)),
                programs = emptyList(),
                elementSegments = intArrayOf(),
                dataSegments = intArrayOf(),
                payloadStart = 0L,
            ),
            types = ModuleTypeResolver(emptyList(), intArrayOf()),
        )

        val result = MemoryInitializer(InstantiationValueResolver(::ConstantExpressionEvaluator), ::LinearMemoryLoader)
            .initialize(scope, FailingDataReader())

        assertEquals(Err(InstantiationError.DataUnavailable("the payload cannot be read")), result)
        assertContentEquals(ubyteArrayOf(1u, 2u), store.data[0].bytes)
    }
}
