package io.github.charlietap.chasm.compiled.internal.instantiation

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import io.github.charlietap.chasm.compiled.format.ElementRow
import io.github.charlietap.chasm.compiled.format.GlobalSection
import io.github.charlietap.chasm.compiled.format.TableStep
import io.github.charlietap.chasm.compiled.format.TypeSection
import io.github.charlietap.chasm.compiled.format.ValueSource
import io.github.charlietap.chasm.compiled.internal.InstantiationPlan
import io.github.charlietap.chasm.compiled.internal.ModuleInterface
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.declarations.ModuleTypeResolver
import io.github.charlietap.chasm.embedding.compiled.internal.FakeManagedInstantiator
import io.github.charlietap.chasm.embedding.compiled.internal.ManagedStoreEngine
import io.github.charlietap.chasm.embedding.internal.StoreRuntime
import io.github.charlietap.chasm.executor.instantiator.ConstantExpressionEvaluator
import io.github.charlietap.chasm.fixture.runtime.instance.elementAddress
import io.github.charlietap.chasm.fixture.runtime.instance.elementInstance
import io.github.charlietap.chasm.fixture.runtime.instance.functionAddress
import io.github.charlietap.chasm.fixture.runtime.instance.hostFunctionInstance
import io.github.charlietap.chasm.fixture.runtime.instance.moduleInstance
import io.github.charlietap.chasm.fixture.runtime.instance.tableAddress
import io.github.charlietap.chasm.fixture.runtime.instance.tableInstance
import io.github.charlietap.chasm.fixture.runtime.store
import io.github.charlietap.chasm.fixture.type.i32AddressType
import io.github.charlietap.chasm.fixture.type.limits
import io.github.charlietap.chasm.fixture.type.refNullReferenceType
import io.github.charlietap.chasm.fixture.type.tableType
import io.github.charlietap.chasm.runtime.compiled.gc.ManagedStore
import io.github.charlietap.chasm.runtime.encoder.RV_SHIFT_BITS
import io.github.charlietap.chasm.runtime.encoder.RV_TYPE_FUNCTION
import io.github.charlietap.chasm.runtime.encoder.RV_TYPE_NULL
import io.github.charlietap.chasm.runtime.error.InvocationError
import io.github.charlietap.chasm.runtime.type.RuntimeTypeMap
import io.github.charlietap.chasm.type.AbstractHeapType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class TableInitializerTest {

    @Test
    fun `a function fill writes managed functions and nulls`() {

        val store = store(
            functions = mutableListOf(hostFunctionInstance(), hostFunctionInstance()),
            tables = mutableListOf(
                tableInstance(
                    tableType(i32AddressType(), refNullReferenceType(AbstractHeapType.Func), limits(3u)),
                    longArrayOf(RV_TYPE_NULL, RV_TYPE_FUNCTION, RV_TYPE_FUNCTION),
                ),
            ),
        )
        val managed = ManagedStore(store)
        ManagedStoreEngine(StoreRuntime(store), managed) { instances -> FakeManagedInstantiator(instances, store.config, moduleInstance()) }
        val instance = moduleInstance(functionAddresses = mutableListOf(functionAddress(1)), tableAddresses = mutableListOf(tableAddress(0)))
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
                tableSteps = listOf(TableStep.FillFunctions(0, ValueSource.Bits(1L), intArrayOf(0, -1))),
                memorySteps = emptyList(),
                programs = emptyList(),
                elementSegments = intArrayOf(),
                dataSegments = intArrayOf(),
                payloadStart = 0L,
            ),
            types = ModuleTypeResolver(emptyList(), intArrayOf()),
        )

        val result = TableInitializer(InstantiationValueResolver(::ConstantExpressionEvaluator)).initialize(scope, managed)

        val elements = managed.referenceTable(store.tables[0]).elements
        assertEquals(Ok(Unit), result)
        assertNull(elements[0])
        assertSame(managed.functions.at(1), elements[1])
        assertNull(elements[2])
    }

    @Test
    fun `a function fill that does not fit writes nothing and fails`() {

        val store = store(
            functions = mutableListOf(hostFunctionInstance()),
            tables = mutableListOf(
                tableInstance(
                    tableType(i32AddressType(), refNullReferenceType(AbstractHeapType.Func), limits(2u)),
                    longArrayOf(RV_TYPE_NULL, RV_TYPE_NULL),
                ),
            ),
        )
        val managed = ManagedStore(store)
        ManagedStoreEngine(StoreRuntime(store), managed) { instances -> FakeManagedInstantiator(instances, store.config, moduleInstance()) }
        val instance = moduleInstance(functionAddresses = mutableListOf(functionAddress(0)), tableAddresses = mutableListOf(tableAddress(0)))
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
                tableSteps = listOf(TableStep.FillFunctions(0, ValueSource.Bits(1L), intArrayOf(0, 0))),
                memorySteps = emptyList(),
                programs = emptyList(),
                elementSegments = intArrayOf(),
                dataSegments = intArrayOf(),
                payloadStart = 0L,
            ),
            types = ModuleTypeResolver(emptyList(), intArrayOf()),
        )

        val result = TableInitializer(InstantiationValueResolver(::ConstantExpressionEvaluator)).initialize(scope, managed)

        assertEquals(Err(InvocationError.TableOperationOutOfBounds), result)
        assertTrue(managed.referenceTable(store.tables[0]).elements.all { element -> element == null })
    }

    @Test
    fun `a copy drops its segment`() {

        val store = store(
            elements = mutableListOf(
                elementInstance(refNullReferenceType(AbstractHeapType.Func), longArrayOf((1L shl RV_SHIFT_BITS) or RV_TYPE_FUNCTION)),
            ),
            functions = mutableListOf(hostFunctionInstance(), hostFunctionInstance()),
            tables = mutableListOf(
                tableInstance(
                    tableType(i32AddressType(), refNullReferenceType(AbstractHeapType.Func), limits(3u)),
                    longArrayOf(RV_TYPE_NULL, RV_TYPE_NULL, RV_TYPE_NULL),
                ),
            ),
        )
        val managed = ManagedStore(store)
        ManagedStoreEngine(StoreRuntime(store), managed) { instances -> FakeManagedInstantiator(instances, store.config, moduleInstance()) }
        val instance = moduleInstance(tableAddresses = mutableListOf(tableAddress(0)), elemAddresses = mutableListOf(elementAddress(0)))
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
                elements = listOf(ElementRow(0, refNullReferenceType(AbstractHeapType.Func), listOf(ValueSource.Function(0)))),
                data = emptyList(),
                tableSteps = listOf(TableStep.CopyElement(0, ValueSource.Bits(2L), 0)),
                memorySteps = emptyList(),
                programs = emptyList(),
                elementSegments = intArrayOf(0),
                dataSegments = intArrayOf(),
                payloadStart = 0L,
            ),
            types = ModuleTypeResolver(emptyList(), intArrayOf()),
        )

        val result = TableInitializer(InstantiationValueResolver(::ConstantExpressionEvaluator)).initialize(scope, managed)

        val elements = managed.referenceTable(store.tables[0]).elements
        assertEquals(Ok(Unit), result)
        assertNull(elements[0])
        assertNull(elements[1])
        assertSame(managed.functions.at(1), elements[2])
        assertEquals(0, store.elements[0].elements.size)
        assertEquals(0, managed.referenceSegment(store.elements[0]).elements.size)
    }

    @Test
    fun `a drop step empties its segment`() {

        val store = store(
            elements = mutableListOf(
                elementInstance(refNullReferenceType(AbstractHeapType.Func), longArrayOf(RV_TYPE_FUNCTION, RV_TYPE_FUNCTION)),
            ),
            functions = mutableListOf(hostFunctionInstance()),
        )
        val managed = ManagedStore(store)
        ManagedStoreEngine(StoreRuntime(store), managed) { instances -> FakeManagedInstantiator(instances, store.config, moduleInstance()) }
        val instance = moduleInstance(elemAddresses = mutableListOf(elementAddress(0)))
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
                elements = listOf(
                    ElementRow(0, refNullReferenceType(AbstractHeapType.Func), listOf(ValueSource.Function(0), ValueSource.Function(0))),
                ),
                data = emptyList(),
                tableSteps = listOf(TableStep.DropElement(0)),
                memorySteps = emptyList(),
                programs = emptyList(),
                elementSegments = intArrayOf(0),
                dataSegments = intArrayOf(),
                payloadStart = 0L,
            ),
            types = ModuleTypeResolver(emptyList(), intArrayOf()),
        )

        val result = TableInitializer(InstantiationValueResolver(::ConstantExpressionEvaluator)).initialize(scope, managed)

        assertEquals(Ok(Unit), result)
        assertEquals(0, store.elements[0].elements.size)
        assertEquals(0, managed.referenceSegment(store.elements[0]).elements.size)
    }

    @Test
    fun `a drop step before a failing copy has run, and one after it has not`() {

        val store = store(
            elements = mutableListOf(
                elementInstance(refNullReferenceType(AbstractHeapType.Func), longArrayOf(RV_TYPE_FUNCTION)),
                elementInstance(refNullReferenceType(AbstractHeapType.Func), longArrayOf(RV_TYPE_FUNCTION)),
                elementInstance(refNullReferenceType(AbstractHeapType.Func), longArrayOf(RV_TYPE_FUNCTION)),
            ),
            functions = mutableListOf(hostFunctionInstance()),
            tables = mutableListOf(
                tableInstance(
                    tableType(i32AddressType(), refNullReferenceType(AbstractHeapType.Func), limits(2u)),
                    longArrayOf(RV_TYPE_NULL, RV_TYPE_NULL),
                ),
            ),
        )
        val managed = ManagedStore(store)
        ManagedStoreEngine(StoreRuntime(store), managed) { instances -> FakeManagedInstantiator(instances, store.config, moduleInstance()) }
        val instance = moduleInstance(
            tableAddresses = mutableListOf(tableAddress(0)),
            elemAddresses = mutableListOf(elementAddress(0), elementAddress(1), elementAddress(2)),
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
                elements = listOf(
                    ElementRow(0, refNullReferenceType(AbstractHeapType.Func), listOf(ValueSource.Function(0))),
                    ElementRow(1, refNullReferenceType(AbstractHeapType.Func), listOf(ValueSource.Function(0))),
                    ElementRow(2, refNullReferenceType(AbstractHeapType.Func), listOf(ValueSource.Function(0))),
                ),
                data = emptyList(),
                tableSteps = listOf(
                    TableStep.DropElement(0),
                    TableStep.CopyElement(0, ValueSource.Bits(5L), 1),
                    TableStep.DropElement(2),
                ),
                memorySteps = emptyList(),
                programs = emptyList(),
                elementSegments = intArrayOf(0, 1, 2),
                dataSegments = intArrayOf(),
                payloadStart = 0L,
            ),
            types = ModuleTypeResolver(emptyList(), intArrayOf()),
        )

        val result = TableInitializer(InstantiationValueResolver(::ConstantExpressionEvaluator)).initialize(scope, managed)

        assertEquals(Err(InvocationError.TableOperationOutOfBounds), result)
        assertEquals(0, store.elements[0].elements.size)
        assertEquals(1, store.elements[1].elements.size)
        assertEquals(1, store.elements[2].elements.size)
        assertTrue(managed.referenceTable(store.tables[0]).elements.all { element -> element == null })
    }
}
