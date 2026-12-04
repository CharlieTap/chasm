package io.github.charlietap.chasm.compiled.internal

import io.github.charlietap.chasm.compiled.format.ExportRow
import io.github.charlietap.chasm.compiled.format.FunctionSection
import io.github.charlietap.chasm.compiled.format.GlobalSection
import io.github.charlietap.chasm.compiled.format.HeapTypeDecoder
import io.github.charlietap.chasm.compiled.format.ImportRow
import io.github.charlietap.chasm.compiled.format.MODULE_TABLE_HEADER_BYTES
import io.github.charlietap.chasm.compiled.format.ModuleSection
import io.github.charlietap.chasm.compiled.format.ModuleTableContent
import io.github.charlietap.chasm.compiled.format.ModuleTableReader
import io.github.charlietap.chasm.compiled.format.ModuleTableWriter
import io.github.charlietap.chasm.compiled.format.NameSection
import io.github.charlietap.chasm.compiled.format.TypeSection
import io.github.charlietap.chasm.compiled.format.moduleResource
import io.github.charlietap.chasm.fixture.type.constMutability
import io.github.charlietap.chasm.fixture.type.globalType
import io.github.charlietap.chasm.fixture.type.i32AddressType
import io.github.charlietap.chasm.fixture.type.i32ValueType
import io.github.charlietap.chasm.fixture.type.limits
import io.github.charlietap.chasm.fixture.type.memoryType
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class ModuleTableOpenerTest {

    @Test
    fun `a resource with the module's key opens and carries its imports and exports`() {

        val content = ModuleTableContent(
            types = TypeSection(emptyList(), emptyList()),
            imports = listOf(ImportRow.Global("env", "offset", globalType(i32ValueType(), constMutability()))),
            exports = listOf(ExportRow.Memory("memory", 0, memoryType(i32AddressType(), limits(1u, 2u)))),
            functions = FunctionSection(null, intArrayOf()),
            tables = emptyList(),
            memories = emptyList(),
            tags = intArrayOf(),
            globals = GlobalSection(emptyList(), emptyList()),
            elements = emptyList(),
            data = emptyList(),
            tableSteps = emptyList(),
            memorySteps = emptyList(),
            programs = emptyList(),
            structLanes = longArrayOf(),
            names = NameSection(null, intArrayOf(), emptyList(), intArrayOf(), emptyList(), emptyMap()),
        )
        val resource = ModuleTableWriter().write(content, byteArrayOf(1, 2, 3))
        val resources = MemoryResources(mapOf(moduleResource("chasm/compiled/Opened") to resource.bytes))

        val opening = ModuleTableOpener(ModuleTableReader(HeapTypeDecoder())).open(resources, "chasm/compiled/Opened", resource.key)

        val opened = assertIs<TableOpening.Opened>(opening)
        assertEquals(content.imports, opened.declared.imports)
        assertEquals(content.exports, opened.declared.exports)
    }

    @Test
    fun `a missing resource is rejected by name`() {

        val opening = ModuleTableOpener(ModuleTableReader(HeapTypeDecoder())).open(MemoryResources(emptyMap()), "chasm/compiled/Missing", 0L)

        assertEquals("resource ${moduleResource("chasm/compiled/Missing")} is missing", assertIs<TableOpening.Rejected>(opening).reason)
    }

    @Test
    fun `a resource with another key is rejected as another build`() {

        val resource = ModuleTableWriter().write(
            ModuleTableContent(
                types = TypeSection(emptyList(), emptyList()),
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
                programs = emptyList(),
                structLanes = longArrayOf(),
                names = NameSection(null, intArrayOf(), emptyList(), intArrayOf(), emptyList(), emptyMap()),
            ),
            byteArrayOf(),
        )
        val resources = MemoryResources(mapOf(moduleResource("chasm/compiled/Other") to resource.bytes))

        val opening = ModuleTableOpener(ModuleTableReader(HeapTypeDecoder())).open(resources, "chasm/compiled/Other", resource.key + 1)

        assertEquals(
            "resource ${moduleResource("chasm/compiled/Other")} belongs to another build of the module",
            assertIs<TableOpening.Rejected>(opening).reason,
        )
    }

    @Test
    fun `a resource shorter than its header says is rejected`() {

        val resource = ModuleTableWriter().write(
            ModuleTableContent(
                types = TypeSection(emptyList(), emptyList()),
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
                programs = emptyList(),
                structLanes = longArrayOf(),
                names = NameSection(null, intArrayOf(), emptyList(), intArrayOf(), emptyList(), emptyMap()),
            ),
            byteArrayOf(1, 2, 3, 4),
        )
        val truncated = resource.bytes.copyOf(resource.bytes.size - 1)
        val resources = MemoryResources(mapOf(moduleResource("chasm/compiled/Short") to truncated))

        val opening = ModuleTableOpener(ModuleTableReader(HeapTypeDecoder())).open(resources, "chasm/compiled/Short", resource.key)

        assertEquals(
            "resource ${moduleResource("chasm/compiled/Short")} holds ${truncated.size} bytes but was written with ${resource.bytes.size}",
            assertIs<TableOpening.Rejected>(opening).reason,
        )
    }

    @Test
    fun `a resource with another magic is rejected as malformed`() {

        val resource = ModuleTableWriter().write(
            ModuleTableContent(
                types = TypeSection(emptyList(), emptyList()),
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
                programs = emptyList(),
                structLanes = longArrayOf(),
                names = NameSection(null, intArrayOf(), emptyList(), intArrayOf(), emptyList(), emptyMap()),
            ),
            byteArrayOf(),
        )
        resource.bytes[0] = 0
        val resources = MemoryResources(mapOf(moduleResource("chasm/compiled/Magic") to resource.bytes))

        val opening = ModuleTableOpener(ModuleTableReader(HeapTypeDecoder())).open(resources, "chasm/compiled/Magic", resource.key)

        assertEquals(
            "resource ${moduleResource("chasm/compiled/Magic")} is malformed: the resource is not a module table",
            assertIs<TableOpening.Rejected>(opening).reason,
        )
    }

    @Test
    fun `a resource whose imports section holds an unknown kind is rejected as malformed`() {

        val resource = ModuleTableWriter().write(
            ModuleTableContent(
                types = TypeSection(emptyList(), emptyList()),
                imports = listOf(ImportRow.Global("a", "b", globalType(i32ValueType(), constMutability()))),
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
                programs = emptyList(),
                structLanes = longArrayOf(),
                names = NameSection(null, intArrayOf(), emptyList(), intArrayOf(), emptyList(), emptyMap()),
            ),
            byteArrayOf(),
        )
        val section = ByteBuffer.wrap(resource.bytes).order(ByteOrder.LITTLE_ENDIAN)
            .getInt(MODULE_TABLE_HEADER_BYTES + ModuleSection.IMPORTS.ordinal * Long.SIZE_BYTES)
        resource.bytes[section + 14] = 5
        val resources = MemoryResources(mapOf(moduleResource("chasm/compiled/Imports") to resource.bytes))

        val opening = ModuleTableOpener(ModuleTableReader(HeapTypeDecoder())).open(resources, "chasm/compiled/Imports", resource.key)

        assertEquals(
            "resource ${moduleResource("chasm/compiled/Imports")} is malformed: unknown import kind 5",
            assertIs<TableOpening.Rejected>(opening).reason,
        )
    }

    @Test
    fun `a negative local name count in an export is rejected as malformed at open`() {

        val resource = ModuleTableWriter().write(
            ModuleTableContent(
                types = TypeSection(emptyList(), emptyList()),
                imports = emptyList(),
                exports = listOf(ExportRow.Function("run", 0, 0, null, null)),
                functions = FunctionSection(null, intArrayOf()),
                tables = emptyList(),
                memories = emptyList(),
                tags = intArrayOf(),
                globals = GlobalSection(emptyList(), emptyList()),
                elements = emptyList(),
                data = emptyList(),
                tableSteps = emptyList(),
                memorySteps = emptyList(),
                programs = emptyList(),
                structLanes = longArrayOf(),
                names = NameSection(null, intArrayOf(), emptyList(), intArrayOf(), emptyList(), emptyMap()),
            ),
            byteArrayOf(),
        )
        val buffer = ByteBuffer.wrap(resource.bytes).order(ByteOrder.LITTLE_ENDIAN)
        val section = buffer.getInt(MODULE_TABLE_HEADER_BYTES + ModuleSection.EXPORTS.ordinal * Long.SIZE_BYTES)
        buffer.putInt(section + 21, -2)
        val resources = MemoryResources(mapOf(moduleResource("chasm/compiled/Negative") to resource.bytes))

        val opening = ModuleTableOpener(ModuleTableReader(HeapTypeDecoder())).open(resources, "chasm/compiled/Negative", resource.key)

        assertEquals(
            "resource ${moduleResource("chasm/compiled/Negative")} is malformed: a count of -2 does not fit its section",
            assertIs<TableOpening.Rejected>(opening).reason,
        )
    }

    @Test
    fun `an oversized local name count in an export is rejected as malformed at open`() {

        val resource = ModuleTableWriter().write(
            ModuleTableContent(
                types = TypeSection(emptyList(), emptyList()),
                imports = emptyList(),
                exports = listOf(ExportRow.Function("run", 0, 0, null, listOf("x"))),
                functions = FunctionSection(null, intArrayOf()),
                tables = emptyList(),
                memories = emptyList(),
                tags = intArrayOf(),
                globals = GlobalSection(emptyList(), emptyList()),
                elements = emptyList(),
                data = emptyList(),
                tableSteps = emptyList(),
                memorySteps = emptyList(),
                programs = emptyList(),
                structLanes = longArrayOf(),
                names = NameSection(null, intArrayOf(), emptyList(), intArrayOf(), emptyList(), emptyMap()),
            ),
            byteArrayOf(),
        )
        val buffer = ByteBuffer.wrap(resource.bytes).order(ByteOrder.LITTLE_ENDIAN)
        val section = buffer.getInt(MODULE_TABLE_HEADER_BYTES + ModuleSection.EXPORTS.ordinal * Long.SIZE_BYTES)
        buffer.putInt(section + 21, 2)
        val resources = MemoryResources(mapOf(moduleResource("chasm/compiled/Oversized") to resource.bytes))

        val opening = ModuleTableOpener(ModuleTableReader(HeapTypeDecoder())).open(resources, "chasm/compiled/Oversized", resource.key)

        assertEquals(
            "resource ${moduleResource("chasm/compiled/Oversized")} is malformed: a count of 2 does not fit its section",
            assertIs<TableOpening.Rejected>(opening).reason,
        )
    }

    @Test
    fun `a negative local name count in the names section is rejected as malformed at open`() {

        val resource = ModuleTableWriter().write(
            ModuleTableContent(
                types = TypeSection(emptyList(), emptyList()),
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
                programs = emptyList(),
                structLanes = longArrayOf(),
                names = NameSection(null, intArrayOf(), emptyList(), intArrayOf(), emptyList(), mapOf(0 to listOf("x"))),
            ),
            byteArrayOf(),
        )
        val buffer = ByteBuffer.wrap(resource.bytes).order(ByteOrder.LITTLE_ENDIAN)
        val section = buffer.getInt(MODULE_TABLE_HEADER_BYTES + ModuleSection.NAMES.ordinal * Long.SIZE_BYTES)
        buffer.putInt(section + 17, -2)
        val resources = MemoryResources(mapOf(moduleResource("chasm/compiled/NegativeNames") to resource.bytes))

        val opening = ModuleTableOpener(ModuleTableReader(HeapTypeDecoder())).open(resources, "chasm/compiled/NegativeNames", resource.key)

        assertEquals(
            "resource ${moduleResource("chasm/compiled/NegativeNames")} is malformed: a count of -2 does not fit its section",
            assertIs<TableOpening.Rejected>(opening).reason,
        )
    }

    @Test
    fun `an oversized local name count in the names section is rejected as malformed at open`() {

        val resource = ModuleTableWriter().write(
            ModuleTableContent(
                types = TypeSection(emptyList(), emptyList()),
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
                programs = emptyList(),
                structLanes = longArrayOf(),
                names = NameSection(null, intArrayOf(), emptyList(), intArrayOf(), emptyList(), mapOf(0 to listOf("x"))),
            ),
            byteArrayOf(),
        )
        val buffer = ByteBuffer.wrap(resource.bytes).order(ByteOrder.LITTLE_ENDIAN)
        val section = buffer.getInt(MODULE_TABLE_HEADER_BYTES + ModuleSection.NAMES.ordinal * Long.SIZE_BYTES)
        buffer.putInt(section + 17, 2)
        val resources = MemoryResources(mapOf(moduleResource("chasm/compiled/OversizedNames") to resource.bytes))

        val opening = ModuleTableOpener(ModuleTableReader(HeapTypeDecoder())).open(resources, "chasm/compiled/OversizedNames", resource.key)

        assertEquals(
            "resource ${moduleResource("chasm/compiled/OversizedNames")} is malformed: a count of 2 does not fit its section",
            assertIs<TableOpening.Rejected>(opening).reason,
        )
    }
}
