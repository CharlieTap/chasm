package io.github.charlietap.chasm.compiled.internal.instantiation

import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.get
import io.github.charlietap.chasm.compiled.format.DataRow
import io.github.charlietap.chasm.compiled.format.GlobalSection
import io.github.charlietap.chasm.compiled.format.TypeSection
import io.github.charlietap.chasm.compiled.internal.ByteArrayDataReader
import io.github.charlietap.chasm.compiled.internal.InstantiationPlan
import io.github.charlietap.chasm.compiled.internal.ModuleInterface
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.declarations.ModuleTypeResolver
import io.github.charlietap.chasm.executor.instantiator.ConstantExpressionEvaluator
import io.github.charlietap.chasm.fixture.runtime.instance.dataAddress
import io.github.charlietap.chasm.fixture.runtime.instance.moduleInstance
import io.github.charlietap.chasm.fixture.runtime.store
import io.github.charlietap.chasm.runtime.resource.allocation.GlobalAllocator
import io.github.charlietap.chasm.runtime.resource.allocation.MemoryAllocator
import io.github.charlietap.chasm.runtime.resource.allocation.TableAllocator
import io.github.charlietap.chasm.runtime.resource.allocation.TagAllocator
import io.github.charlietap.chasm.runtime.type.RuntimeTypeMap
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

@OptIn(ExperimentalUnsignedTypes::class)
class ContentAllocatorTest {

    @Test
    fun `every data instance holds its row's bytes`() {

        val store = store()
        val instance = moduleInstance()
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
            payloadStart = 0L,
        )
        val scope = InstantiationScope(
            config = RuntimeConfig(),
            store = store,
            instance = instance,
            runtimeTypes = RuntimeTypeMap.Empty,
            declared = ModuleInterface(TypeSection(emptyList(), emptyList()), emptyList(), emptyList()),
            plan = plan,
            types = ModuleTypeResolver(emptyList(), intArrayOf()),
        )
        val allocator = ContentAllocator(
            InstantiationValueResolver(::ConstantExpressionEvaluator),
            ::TableAllocator,
            ::MemoryAllocator,
            ::TagAllocator,
            ::GlobalAllocator,
        )
        val data = checkNotNull(ReferencedDataReader().read(plan, ByteArrayDataReader(byteArrayOf(1, 2, 3, 4, 5))).get())

        val result = allocator.allocate(scope, longArrayOf(), data)

        assertEquals(Ok(Unit), result)
        assertEquals(listOf(dataAddress(0), dataAddress(1)), instance.dataAddresses)
        assertContentEquals(ubyteArrayOf(1u, 2u), store.data[0].bytes)
        assertContentEquals(ubyteArrayOf(3u, 4u, 5u), store.data[1].bytes)
    }

    @Test
    fun `two allocations from one plan give instances that do not share an array`() {

        val store = store()
        val first = moduleInstance()
        val second = moduleInstance()
        val plan = InstantiationPlan(
            functionTypes = intArrayOf(),
            definedFunctionCount = 0,
            startFunction = null,
            tables = emptyList(),
            memories = emptyList(),
            tags = intArrayOf(),
            globals = GlobalSection(emptyList(), emptyList()),
            elements = emptyList(),
            data = listOf(DataRow(0, 0L, 3)),
            tableSteps = emptyList(),
            memorySteps = emptyList(),
            programs = emptyList(),
            elementSegments = intArrayOf(),
            dataSegments = intArrayOf(0),
            payloadStart = 0L,
        )
        val allocator = ContentAllocator(
            InstantiationValueResolver(::ConstantExpressionEvaluator),
            ::TableAllocator,
            ::MemoryAllocator,
            ::TagAllocator,
            ::GlobalAllocator,
        )
        val reader = ByteArrayDataReader(byteArrayOf(7, 8, 9))
        val firstScope = InstantiationScope(
            config = RuntimeConfig(),
            store = store,
            instance = first,
            runtimeTypes = RuntimeTypeMap.Empty,
            declared = ModuleInterface(TypeSection(emptyList(), emptyList()), emptyList(), emptyList()),
            plan = plan,
            types = ModuleTypeResolver(emptyList(), intArrayOf()),
        )
        val secondScope = InstantiationScope(
            config = RuntimeConfig(),
            store = store,
            instance = second,
            runtimeTypes = RuntimeTypeMap.Empty,
            declared = ModuleInterface(TypeSection(emptyList(), emptyList()), emptyList(), emptyList()),
            plan = plan,
            types = ModuleTypeResolver(emptyList(), intArrayOf()),
        )

        allocator.allocate(firstScope, longArrayOf(), checkNotNull(ReferencedDataReader().read(plan, reader).get()))
        allocator.allocate(secondScope, longArrayOf(), checkNotNull(ReferencedDataReader().read(plan, reader).get()))
        store.data[first.dataAddresses.single().address].bytes[0] = 99u

        assertEquals(listOf(dataAddress(0)), first.dataAddresses)
        assertEquals(listOf(dataAddress(1)), second.dataAddresses)
        assertContentEquals(ubyteArrayOf(99u, 8u, 9u), store.data[0].bytes)
        assertContentEquals(ubyteArrayOf(7u, 8u, 9u), store.data[1].bytes)
    }
}
