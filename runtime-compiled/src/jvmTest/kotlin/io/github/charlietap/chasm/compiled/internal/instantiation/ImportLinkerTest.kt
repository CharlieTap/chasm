package io.github.charlietap.chasm.compiled.internal.instantiation

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.getError
import io.github.charlietap.chasm.ast.value.NameValue
import io.github.charlietap.chasm.compiled.format.GlobalSection
import io.github.charlietap.chasm.compiled.format.ImportRow
import io.github.charlietap.chasm.compiled.format.TypeSection
import io.github.charlietap.chasm.compiled.internal.InstantiationPlan
import io.github.charlietap.chasm.compiled.internal.ModuleInterface
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.declarations.ModuleTypeResolver
import io.github.charlietap.chasm.fixture.runtime.instance.globalAddress
import io.github.charlietap.chasm.fixture.runtime.instance.globalExternalValue
import io.github.charlietap.chasm.fixture.runtime.instance.globalInstance
import io.github.charlietap.chasm.fixture.runtime.instance.import
import io.github.charlietap.chasm.fixture.runtime.instance.memoryAddress
import io.github.charlietap.chasm.fixture.runtime.instance.memoryExternalValue
import io.github.charlietap.chasm.fixture.runtime.instance.memoryInstance
import io.github.charlietap.chasm.fixture.runtime.instance.moduleInstance
import io.github.charlietap.chasm.fixture.runtime.instance.tableAddress
import io.github.charlietap.chasm.fixture.runtime.instance.tableExternalValue
import io.github.charlietap.chasm.fixture.runtime.instance.tableInstance
import io.github.charlietap.chasm.fixture.runtime.store
import io.github.charlietap.chasm.fixture.type.constMutability
import io.github.charlietap.chasm.fixture.type.globalType
import io.github.charlietap.chasm.fixture.type.i32AddressType
import io.github.charlietap.chasm.fixture.type.i32ValueType
import io.github.charlietap.chasm.fixture.type.i64ValueType
import io.github.charlietap.chasm.fixture.type.limits
import io.github.charlietap.chasm.fixture.type.memoryType
import io.github.charlietap.chasm.fixture.type.tableType
import io.github.charlietap.chasm.runtime.error.InstantiationError
import io.github.charlietap.chasm.runtime.type.RuntimeTypeMap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import io.github.charlietap.chasm.ast.module.Import as ModuleImport

class ImportLinkerTest {

    @Test
    fun `the first provided import that matches wins when two share a name`() {

        val store = store(
            globals = mutableListOf(
                globalInstance(globalType(i64ValueType(), constMutability())),
                globalInstance(globalType(i32ValueType(), constMutability())),
                globalInstance(globalType(i32ValueType(), constMutability())),
            ),
        )
        val instance = moduleInstance()
        val scope = InstantiationScope(
            config = RuntimeConfig(),
            store = store,
            instance = instance,
            runtimeTypes = RuntimeTypeMap.Empty,
            declared = ModuleInterface(
                TypeSection(emptyList(), emptyList()),
                listOf(ImportRow.Global("env", "offset", globalType(i32ValueType(), constMutability()))),
                emptyList(),
            ),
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
                memorySteps = emptyList(),
                programs = emptyList(),
                elementSegments = intArrayOf(),
                dataSegments = intArrayOf(),
                payloadStart = 0L,
            ),
            types = ModuleTypeResolver(emptyList(), intArrayOf()),
        )
        val imports = listOf(
            import("env", "offset", globalExternalValue(globalAddress(0))),
            import("env", "offset", globalExternalValue(globalAddress(1))),
            import("env", "offset", globalExternalValue(globalAddress(2))),
        )

        val result = ImportLinker().link(scope, imports)

        assertEquals(Ok(Unit), result)
        assertEquals(listOf(globalAddress(1)), instance.globalAddresses)
    }

    @Test
    fun `a provided import of the wrong kind does not match`() {

        val store = store(memories = mutableListOf(memoryInstance(memoryType(i32AddressType(), limits(1u)))))
        val instance = moduleInstance()
        val scope = InstantiationScope(
            config = RuntimeConfig(),
            store = store,
            instance = instance,
            runtimeTypes = RuntimeTypeMap.Empty,
            declared = ModuleInterface(
                TypeSection(emptyList(), emptyList()),
                listOf(ImportRow.Global("env", "offset", globalType(i32ValueType(), constMutability()))),
                emptyList(),
            ),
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
                memorySteps = emptyList(),
                programs = emptyList(),
                elementSegments = intArrayOf(),
                dataSegments = intArrayOf(),
                payloadStart = 0L,
            ),
            types = ModuleTypeResolver(emptyList(), intArrayOf()),
        )

        val result = ImportLinker().link(scope, listOf(import("env", "offset", memoryExternalValue(memoryAddress(0)))))

        val expected = ModuleImport(
            NameValue("env"),
            NameValue("offset"),
            ModuleImport.Descriptor.Global(globalType(i32ValueType(), constMutability())),
        )
        assertEquals(Err(InstantiationError.MissingImports(listOf(expected))), result)
        assertTrue(instance.globalAddresses.isEmpty())
        assertTrue(instance.memAddresses.isEmpty())
    }

    @Test
    fun `a provided table whose maximum is within the required maximum links`() {

        val store = store(tables = mutableListOf(tableInstance(tableType(i32AddressType(), limits = limits(1u, 4u)))))
        val instance = moduleInstance()
        val scope = InstantiationScope(
            config = RuntimeConfig(),
            store = store,
            instance = instance,
            runtimeTypes = RuntimeTypeMap.Empty,
            declared = ModuleInterface(
                TypeSection(emptyList(), emptyList()),
                listOf(ImportRow.Table("env", "table", tableType(i32AddressType(), limits = limits(1u, 8u)))),
                emptyList(),
            ),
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
                memorySteps = emptyList(),
                programs = emptyList(),
                elementSegments = intArrayOf(),
                dataSegments = intArrayOf(),
                payloadStart = 0L,
            ),
            types = ModuleTypeResolver(emptyList(), intArrayOf()),
        )

        val result = ImportLinker().link(scope, listOf(import("env", "table", tableExternalValue(tableAddress(0)))))

        assertEquals(Ok(Unit), result)
        assertEquals(listOf(tableAddress(0)), instance.tableAddresses)
    }

    @Test
    fun `a provided table with a larger maximum or none does not link against a bounded one`() {

        val store = store(
            tables = mutableListOf(
                tableInstance(tableType(i32AddressType(), limits = limits(1u, 9u))),
                tableInstance(tableType(i32AddressType(), limits = limits(1u))),
            ),
        )
        val instance = moduleInstance()
        val scope = InstantiationScope(
            config = RuntimeConfig(),
            store = store,
            instance = instance,
            runtimeTypes = RuntimeTypeMap.Empty,
            declared = ModuleInterface(
                TypeSection(emptyList(), emptyList()),
                listOf(ImportRow.Table("env", "table", tableType(i32AddressType(), limits = limits(1u, 8u)))),
                emptyList(),
            ),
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
                memorySteps = emptyList(),
                programs = emptyList(),
                elementSegments = intArrayOf(),
                dataSegments = intArrayOf(),
                payloadStart = 0L,
            ),
            types = ModuleTypeResolver(emptyList(), intArrayOf()),
        )

        val larger = ImportLinker().link(scope, listOf(import("env", "table", tableExternalValue(tableAddress(0)))))
        val unbounded = ImportLinker().link(scope, listOf(import("env", "table", tableExternalValue(tableAddress(1)))))

        assertTrue(larger.isErr)
        assertTrue(unbounded.isErr)
        assertIs<InstantiationError.MissingImports>(larger.getError())
        assertIs<InstantiationError.MissingImports>(unbounded.getError())
        assertTrue(instance.tableAddresses.isEmpty())
    }

    @Test
    fun `every missing import is reported, in module order`() {

        val store = store(globals = mutableListOf(globalInstance(globalType(i32ValueType(), constMutability()))))
        val instance = moduleInstance()
        val scope = InstantiationScope(
            config = RuntimeConfig(),
            store = store,
            instance = instance,
            runtimeTypes = RuntimeTypeMap.Empty,
            declared = ModuleInterface(
                TypeSection(emptyList(), emptyList()),
                listOf(
                    ImportRow.Memory("env", "memory", memoryType(i32AddressType(), limits(1u))),
                    ImportRow.Global("env", "offset", globalType(i32ValueType(), constMutability())),
                    ImportRow.Table("env", "table", tableType(i32AddressType(), limits = limits(1u))),
                    ImportRow.Global("env", "limit", globalType(i32ValueType(), constMutability())),
                ),
                emptyList(),
            ),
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
                memorySteps = emptyList(),
                programs = emptyList(),
                elementSegments = intArrayOf(),
                dataSegments = intArrayOf(),
                payloadStart = 0L,
            ),
            types = ModuleTypeResolver(emptyList(), intArrayOf()),
        )

        val result = ImportLinker().link(scope, listOf(import("env", "offset", globalExternalValue(globalAddress(0)))))

        val expected = listOf(
            ModuleImport(NameValue("env"), NameValue("memory"), ModuleImport.Descriptor.Memory(memoryType(i32AddressType(), limits(1u)))),
            ModuleImport(NameValue("env"), NameValue("table"), ModuleImport.Descriptor.Table(tableType(i32AddressType(), limits = limits(1u)))),
            ModuleImport(NameValue("env"), NameValue("limit"), ModuleImport.Descriptor.Global(globalType(i32ValueType(), constMutability()))),
        )
        assertEquals(Err(InstantiationError.MissingImports(expected)), result)
        assertTrue(instance.globalAddresses.isEmpty())
    }
}
