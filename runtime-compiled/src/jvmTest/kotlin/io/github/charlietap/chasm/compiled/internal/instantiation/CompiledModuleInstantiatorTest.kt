package io.github.charlietap.chasm.compiled.internal.instantiation

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import io.github.charlietap.chasm.compiled.format.ConstantProgram
import io.github.charlietap.chasm.compiled.format.DataRow
import io.github.charlietap.chasm.compiled.format.FunctionSection
import io.github.charlietap.chasm.compiled.format.GlobalSection
import io.github.charlietap.chasm.compiled.format.MemoryStep
import io.github.charlietap.chasm.compiled.format.ModuleTableContent
import io.github.charlietap.chasm.compiled.format.ModuleTableReader
import io.github.charlietap.chasm.compiled.format.ModuleTableWriter
import io.github.charlietap.chasm.compiled.format.NameSection
import io.github.charlietap.chasm.compiled.format.TypeSection
import io.github.charlietap.chasm.compiled.format.ValueSource
import io.github.charlietap.chasm.compiled.format.moduleResource
import io.github.charlietap.chasm.compiled.internal.CompiledModulePayload
import io.github.charlietap.chasm.compiled.internal.EagerClasses
import io.github.charlietap.chasm.compiled.internal.FakeCompiledModule
import io.github.charlietap.chasm.compiled.internal.InstantiationPlanReader
import io.github.charlietap.chasm.compiled.internal.LoaderClassResolver
import io.github.charlietap.chasm.compiled.internal.MemoryResources
import io.github.charlietap.chasm.compiled.internal.ModuleTableOpener
import io.github.charlietap.chasm.compiled.internal.OpenedTable
import io.github.charlietap.chasm.compiled.internal.ProgramDecoder
import io.github.charlietap.chasm.compiled.internal.SharedCodeClassInitializer
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.fixture.runtime.store
import io.github.charlietap.chasm.fixture.type.i32AddressType
import io.github.charlietap.chasm.fixture.type.limits
import io.github.charlietap.chasm.fixture.type.memoryType
import io.github.charlietap.chasm.runtime.compiled.gc.ManagedStore
import io.github.charlietap.chasm.runtime.compiled.gc.fakeEngine
import io.github.charlietap.chasm.runtime.error.InstantiationError
import io.github.charlietap.chasm.type.table.ModuleTypes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class CompiledModuleInstantiatorTest {

    @Test
    fun `a plan section that is malformed surfaces as data unavailable`() {

        val resource = ModuleTableWriter().write(
            ModuleTableContent(
                types = TypeSection(ModuleTypes.Empty, emptyList()),
                imports = emptyList(),
                exports = emptyList(),
                functions = FunctionSection(null, intArrayOf()),
                tables = emptyList(),
                memories = emptyList(),
                tags = intArrayOf(),
                globals = GlobalSection(emptyList(), emptyList()),
                elements = emptyList(),
                data = emptyList(),
                tableSteps = emptyList(),
                memorySteps = emptyList(),
                programs = listOf(ConstantProgram(byteArrayOf(99), longArrayOf(0L))),
                structLanes = longArrayOf(),
                names = NameSection(null, intArrayOf(), emptyList(), intArrayOf(), emptyList(), emptyMap()),
            ),
            byteArrayOf(),
        )
        val resources = MemoryResources(mapOf(moduleResource(FakeCompiledModule.RESOURCE_ROOT) to resource.bytes))
        val opened = assertIs<ChasmResult.Success<OpenedTable>>(
            ModuleTableOpener(ModuleTableReader()).open(resources, FakeCompiledModule.RESOURCE_ROOT, resource.key),
        ).result
        val payload = CompiledModulePayload(
            compiled = FakeCompiledModule(moduleKey = resource.key),
            config = RuntimeConfig(),
            table = opened.table,
            declared = opened.declared,
            data = opened.data,
            payloadLength = opened.payloadLength,
            resourceRoot = FakeCompiledModule.RESOURCE_ROOT,
            resources = resources,
            trapSites = null,
            eagerClasses = EagerClasses(null, emptyList(), LoaderClassResolver(), SharedCodeClassInitializer()),
            plans = InstantiationPlanReader(ProgramDecoder()),
        )
        val store = store()

        val result = compiledModuleInstantiator().instantiate(RuntimeConfig(), store, ManagedStore(store).apply { engine = fakeEngine() }, payload, emptyList()) {
            Ok(Unit)
        }

        assertEquals(Err(InstantiationError.DataUnavailable("the module table is malformed: unknown program opcode 99")), result)
    }

    @Test
    fun `retained data that starts before the payload surfaces as a malformed table`() {

        val resource = ModuleTableWriter().write(
            ModuleTableContent(
                types = TypeSection(ModuleTypes.Empty, emptyList()),
                imports = emptyList(),
                exports = emptyList(),
                functions = FunctionSection(null, intArrayOf()),
                tables = emptyList(),
                memories = emptyList(),
                tags = intArrayOf(),
                globals = GlobalSection(emptyList(), emptyList()),
                elements = emptyList(),
                data = listOf(DataRow(segment = 0, payloadOffset = -1L, size = 1)),
                tableSteps = emptyList(),
                memorySteps = emptyList(),
                programs = emptyList(),
                structLanes = longArrayOf(),
                names = NameSection(null, intArrayOf(), emptyList(), intArrayOf(), emptyList(), emptyMap()),
            ),
            byteArrayOf(1, 2, 3, 4),
        )
        val resources = MemoryResources(mapOf(moduleResource(FakeCompiledModule.RESOURCE_ROOT) to resource.bytes))
        val opened = assertIs<ChasmResult.Success<OpenedTable>>(
            ModuleTableOpener(ModuleTableReader()).open(resources, FakeCompiledModule.RESOURCE_ROOT, resource.key),
        ).result
        val payload = CompiledModulePayload(
            compiled = FakeCompiledModule(moduleKey = resource.key),
            config = RuntimeConfig(),
            table = opened.table,
            declared = opened.declared,
            data = opened.data,
            payloadLength = opened.payloadLength,
            resourceRoot = FakeCompiledModule.RESOURCE_ROOT,
            resources = resources,
            trapSites = null,
            eagerClasses = EagerClasses(null, emptyList(), LoaderClassResolver(), SharedCodeClassInitializer()),
            plans = InstantiationPlanReader(ProgramDecoder()),
        )
        val store = store()

        val result = compiledModuleInstantiator().instantiate(RuntimeConfig(), store, ManagedStore(store).apply { engine = fakeEngine() }, payload, emptyList()) {
            Ok(Unit)
        }

        assertEquals(Err(InstantiationError.DataUnavailable("the module table is malformed: the retained data of segment 0 lies outside the payload")), result)
    }

    @Test
    fun `retained data larger than the payload surfaces as a malformed table`() {

        val resource = ModuleTableWriter().write(
            ModuleTableContent(
                types = TypeSection(ModuleTypes.Empty, emptyList()),
                imports = emptyList(),
                exports = emptyList(),
                functions = FunctionSection(null, intArrayOf()),
                tables = emptyList(),
                memories = emptyList(),
                tags = intArrayOf(),
                globals = GlobalSection(emptyList(), emptyList()),
                elements = emptyList(),
                data = listOf(DataRow(segment = 0, payloadOffset = 0L, size = Int.MAX_VALUE)),
                tableSteps = emptyList(),
                memorySteps = emptyList(),
                programs = emptyList(),
                structLanes = longArrayOf(),
                names = NameSection(null, intArrayOf(), emptyList(), intArrayOf(), emptyList(), emptyMap()),
            ),
            byteArrayOf(1, 2, 3, 4),
        )
        val resources = MemoryResources(mapOf(moduleResource(FakeCompiledModule.RESOURCE_ROOT) to resource.bytes))
        val opened = assertIs<ChasmResult.Success<OpenedTable>>(
            ModuleTableOpener(ModuleTableReader()).open(resources, FakeCompiledModule.RESOURCE_ROOT, resource.key),
        ).result
        val payload = CompiledModulePayload(
            compiled = FakeCompiledModule(moduleKey = resource.key),
            config = RuntimeConfig(),
            table = opened.table,
            declared = opened.declared,
            data = opened.data,
            payloadLength = opened.payloadLength,
            resourceRoot = FakeCompiledModule.RESOURCE_ROOT,
            resources = resources,
            trapSites = null,
            eagerClasses = EagerClasses(null, emptyList(), LoaderClassResolver(), SharedCodeClassInitializer()),
            plans = InstantiationPlanReader(ProgramDecoder()),
        )
        val store = store()

        val result = compiledModuleInstantiator().instantiate(RuntimeConfig(), store, ManagedStore(store).apply { engine = fakeEngine() }, payload, emptyList()) {
            Ok(Unit)
        }

        assertEquals(Err(InstantiationError.DataUnavailable("the module table is malformed: the retained data of segment 0 lies outside the payload")), result)
    }

    @Test
    fun `a memory copy that runs past the payload surfaces as a malformed table`() {

        val resource = ModuleTableWriter().write(
            ModuleTableContent(
                types = TypeSection(ModuleTypes.Empty, emptyList()),
                imports = emptyList(),
                exports = emptyList(),
                functions = FunctionSection(null, intArrayOf()),
                tables = emptyList(),
                memories = emptyList(),
                tags = intArrayOf(),
                globals = GlobalSection(emptyList(), emptyList()),
                elements = emptyList(),
                data = emptyList(),
                tableSteps = emptyList(),
                memorySteps = listOf(MemoryStep(memory = 0, offset = ValueSource.Bits(0L), payloadOffset = 2L, size = 3, firstRow = 0, rowCount = 0)),
                programs = emptyList(),
                structLanes = longArrayOf(),
                names = NameSection(null, intArrayOf(), emptyList(), intArrayOf(), emptyList(), emptyMap()),
            ),
            byteArrayOf(1, 2, 3, 4),
        )
        val resources = MemoryResources(mapOf(moduleResource(FakeCompiledModule.RESOURCE_ROOT) to resource.bytes))
        val opened = assertIs<ChasmResult.Success<OpenedTable>>(
            ModuleTableOpener(ModuleTableReader()).open(resources, FakeCompiledModule.RESOURCE_ROOT, resource.key),
        ).result
        val payload = CompiledModulePayload(
            compiled = FakeCompiledModule(moduleKey = resource.key),
            config = RuntimeConfig(),
            table = opened.table,
            declared = opened.declared,
            data = opened.data,
            payloadLength = opened.payloadLength,
            resourceRoot = FakeCompiledModule.RESOURCE_ROOT,
            resources = resources,
            trapSites = null,
            eagerClasses = EagerClasses(null, emptyList(), LoaderClassResolver(), SharedCodeClassInitializer()),
            plans = InstantiationPlanReader(ProgramDecoder()),
        )
        val store = store()

        val result = compiledModuleInstantiator().instantiate(RuntimeConfig(), store, ManagedStore(store).apply { engine = fakeEngine() }, payload, emptyList()) {
            Ok(Unit)
        }

        assertEquals(Err(InstantiationError.DataUnavailable("the module table is malformed: a copy into memory 0 lies outside the payload")), result)
    }

    @Test
    fun `a memory copy that starts before the payload surfaces as a malformed table`() {

        val resource = ModuleTableWriter().write(
            ModuleTableContent(
                types = TypeSection(ModuleTypes.Empty, emptyList()),
                imports = emptyList(),
                exports = emptyList(),
                functions = FunctionSection(null, intArrayOf()),
                tables = emptyList(),
                memories = emptyList(),
                tags = intArrayOf(),
                globals = GlobalSection(emptyList(), emptyList()),
                elements = emptyList(),
                data = emptyList(),
                tableSteps = emptyList(),
                memorySteps = listOf(MemoryStep(memory = 0, offset = ValueSource.Bits(0L), payloadOffset = -1L, size = 1, firstRow = 0, rowCount = 0)),
                programs = emptyList(),
                structLanes = longArrayOf(),
                names = NameSection(null, intArrayOf(), emptyList(), intArrayOf(), emptyList(), emptyMap()),
            ),
            byteArrayOf(1, 2, 3, 4),
        )
        val resources = MemoryResources(mapOf(moduleResource(FakeCompiledModule.RESOURCE_ROOT) to resource.bytes))
        val opened = assertIs<ChasmResult.Success<OpenedTable>>(
            ModuleTableOpener(ModuleTableReader()).open(resources, FakeCompiledModule.RESOURCE_ROOT, resource.key),
        ).result
        val payload = CompiledModulePayload(
            compiled = FakeCompiledModule(moduleKey = resource.key),
            config = RuntimeConfig(),
            table = opened.table,
            declared = opened.declared,
            data = opened.data,
            payloadLength = opened.payloadLength,
            resourceRoot = FakeCompiledModule.RESOURCE_ROOT,
            resources = resources,
            trapSites = null,
            eagerClasses = EagerClasses(null, emptyList(), LoaderClassResolver(), SharedCodeClassInitializer()),
            plans = InstantiationPlanReader(ProgramDecoder()),
        )
        val store = store()

        val result = compiledModuleInstantiator().instantiate(RuntimeConfig(), store, ManagedStore(store).apply { engine = fakeEngine() }, payload, emptyList()) {
            Ok(Unit)
        }

        assertEquals(Err(InstantiationError.DataUnavailable("the module table is malformed: a copy into memory 0 lies outside the payload")), result)
    }

    @Test
    fun `empty retained data and an empty memory copy exactly at the payload end instantiate`() {

        val resource = ModuleTableWriter().write(
            ModuleTableContent(
                types = TypeSection(ModuleTypes.Empty, emptyList()),
                imports = emptyList(),
                exports = emptyList(),
                functions = FunctionSection(null, intArrayOf()),
                tables = emptyList(),
                memories = listOf(memoryType(i32AddressType(), limits(1u))),
                tags = intArrayOf(),
                globals = GlobalSection(emptyList(), emptyList()),
                elements = emptyList(),
                data = listOf(DataRow(segment = 0, payloadOffset = 4L, size = 0)),
                tableSteps = emptyList(),
                memorySteps = listOf(MemoryStep(memory = 0, offset = ValueSource.Bits(0L), payloadOffset = 4L, size = 0, firstRow = 0, rowCount = 0)),
                programs = emptyList(),
                structLanes = longArrayOf(),
                names = NameSection(null, intArrayOf(), emptyList(), intArrayOf(), emptyList(), emptyMap()),
            ),
            byteArrayOf(1, 2, 3, 4),
        )
        val resources = MemoryResources(mapOf(moduleResource(FakeCompiledModule.RESOURCE_ROOT) to resource.bytes))
        val opened = assertIs<ChasmResult.Success<OpenedTable>>(
            ModuleTableOpener(ModuleTableReader()).open(resources, FakeCompiledModule.RESOURCE_ROOT, resource.key),
        ).result
        val payload = CompiledModulePayload(
            compiled = FakeCompiledModule(moduleKey = resource.key),
            config = RuntimeConfig(),
            table = opened.table,
            declared = opened.declared,
            data = opened.data,
            payloadLength = opened.payloadLength,
            resourceRoot = FakeCompiledModule.RESOURCE_ROOT,
            resources = resources,
            trapSites = null,
            eagerClasses = EagerClasses(null, emptyList(), LoaderClassResolver(), SharedCodeClassInitializer()),
            plans = InstantiationPlanReader(ProgramDecoder()),
        )
        val store = store()

        val result = compiledModuleInstantiator().instantiate(RuntimeConfig(), store, ManagedStore(store).apply { engine = fakeEngine() }, payload, emptyList()) {
            Ok(Unit)
        }

        assertTrue(result.isOk, result.toString())
    }
}
