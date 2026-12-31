package io.github.charlietap.chasm.compiled.internal

import io.github.charlietap.chasm.compiled.format.ExportRow
import io.github.charlietap.chasm.compiled.format.ImportRow
import io.github.charlietap.chasm.compiled.format.TypeSection
import io.github.charlietap.chasm.embedding.shapes.FunctionNameData
import io.github.charlietap.chasm.fixture.type.constMutability
import io.github.charlietap.chasm.fixture.type.functionRecursiveType
import io.github.charlietap.chasm.fixture.type.functionType
import io.github.charlietap.chasm.fixture.type.globalType
import io.github.charlietap.chasm.fixture.type.i32AddressType
import io.github.charlietap.chasm.fixture.type.i32ValueType
import io.github.charlietap.chasm.fixture.type.i64ValueType
import io.github.charlietap.chasm.fixture.type.limits
import io.github.charlietap.chasm.fixture.type.memoryType
import io.github.charlietap.chasm.fixture.type.table.canonicalTableType
import io.github.charlietap.chasm.fixture.type.table.i32TypeWord
import io.github.charlietap.chasm.fixture.type.table.i64TypeWord
import io.github.charlietap.chasm.fixture.type.table.moduleTypes
import io.github.charlietap.chasm.fixture.type.varMutability
import io.github.charlietap.chasm.host.ModuleIndex
import io.github.charlietap.chasm.type.ExternalType
import io.github.charlietap.chasm.type.table.ModuleTypes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ModuleDefinitionsTest {

    @Test
    fun `import indices count per kind`() {

        val declared = ModuleInterface(
            types = TypeSection(moduleTypes(listOf(functionRecursiveType(functionType()))), emptyList()),
            imports = listOf(
                ImportRow.Function("env", "first_function", 0),
                ImportRow.Global("env", "first_global", i32TypeWord()),
                ImportRow.Function("env", "second_function", 0),
                ImportRow.Table("env", "table", canonicalTableType(i32AddressType(), limits = limits(1u))),
                ImportRow.Global("env", "second_global", i32TypeWord()),
                ImportRow.Memory("env", "memory", memoryType(i32AddressType(), limits(1u))),
            ),
            exports = emptyList(),
        )

        val imports = ModuleDefinitions().imports(declared)

        assertEquals(
            listOf(
                ModuleIndex.FunctionIndex(0),
                ModuleIndex.GlobalIndex(0),
                ModuleIndex.FunctionIndex(1),
                ModuleIndex.TableIndex(0),
                ModuleIndex.GlobalIndex(1),
                ModuleIndex.MemoryIndex(0),
            ),
            imports.map { import -> import.index },
        )
    }

    @Test
    fun `a function export carries its name data`() {

        val declared = ModuleInterface(
            types = TypeSection(moduleTypes(listOf(functionRecursiveType(functionType()))), emptyList()),
            imports = emptyList(),
            exports = listOf(ExportRow.Function("run", 1, 0, "run_name", listOf("x", "y"))),
        )

        val export = ModuleDefinitions().exports(declared).single()

        assertEquals(FunctionNameData("run_name", listOf("x", "y")), export.nameData)
        assertEquals(ModuleIndex.FunctionIndex(1), export.index)
    }

    @Test
    fun `a function export without names has none`() {

        val declared = ModuleInterface(
            types = TypeSection(moduleTypes(listOf(functionRecursiveType(functionType()))), emptyList()),
            imports = emptyList(),
            exports = listOf(ExportRow.Function("run", 0, 0, null, null)),
        )

        val export = ModuleDefinitions().exports(declared).single()

        assertNull(export.nameData)
    }

    @Test
    fun `an exported global carries its own type`() {

        val declared = ModuleInterface(
            types = TypeSection(ModuleTypes.Empty, emptyList()),
            imports = emptyList(),
            exports = listOf(
                ExportRow.Global("counter", 0, i64TypeWord().mutable()),
                ExportRow.Global("limit", 1, i32TypeWord()),
            ),
        )

        val exports = ModuleDefinitions().exports(declared)

        assertEquals(
            listOf(
                ExternalType.Global(globalType(i64ValueType(), varMutability())),
                ExternalType.Global(globalType(i32ValueType(), constMutability())),
            ),
            exports.map { export -> export.type },
        )
        assertEquals(listOf(ModuleIndex.GlobalIndex(0), ModuleIndex.GlobalIndex(1)), exports.map { export -> export.index })
    }
}
