package io.github.charlietap.chasm.compiled.format

import io.github.charlietap.chasm.fixture.type.fieldType
import io.github.charlietap.chasm.fixture.type.finalSubType
import io.github.charlietap.chasm.fixture.type.functionRecursiveType
import io.github.charlietap.chasm.fixture.type.i32AddressType
import io.github.charlietap.chasm.fixture.type.limits
import io.github.charlietap.chasm.fixture.type.memoryType
import io.github.charlietap.chasm.fixture.type.recursiveType
import io.github.charlietap.chasm.fixture.type.structCompositeType
import io.github.charlietap.chasm.fixture.type.structType
import io.github.charlietap.chasm.fixture.type.table.abstractTypeWord
import io.github.charlietap.chasm.fixture.type.table.i32TypeWord
import io.github.charlietap.chasm.fixture.type.table.moduleTypes
import io.github.charlietap.chasm.type.table.ModuleTypes
import io.github.charlietap.chasm.type.table.TypeCode
import io.github.charlietap.chasm.type.table.TypeWord
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.Test
import kotlin.test.assertFailsWith

class ModuleTableEnvelopeTest {

    @Test
    fun `a header shorter than 32 bytes is rejected`() {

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
                programs = emptyList(),
                structLanes = longArrayOf(),
                names = NameSection(null, intArrayOf(), emptyList(), intArrayOf(), emptyList(), emptyMap()),
            ),
            byteArrayOf(),
        )

        assertFailsWith<MalformedModuleTableException> { ModuleTableReader().header(resource.bytes.copyOf(31)) }
    }

    @Test
    fun `another format version is rejected`() {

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
                programs = emptyList(),
                structLanes = longArrayOf(),
                names = NameSection(null, intArrayOf(), emptyList(), intArrayOf(), emptyList(), emptyMap()),
            ),
            byteArrayOf(),
        )
        ByteBuffer.wrap(resource.bytes).order(ByteOrder.LITTLE_ENDIAN).putInt(VERSION_OFFSET, 3)

        assertFailsWith<MalformedModuleTableException> { ModuleTableReader().header(resource.bytes) }
    }

    @Test
    fun `a section count of 14 is rejected`() {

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
                programs = emptyList(),
                structLanes = longArrayOf(),
                names = NameSection(null, intArrayOf(), emptyList(), intArrayOf(), emptyList(), emptyMap()),
            ),
            byteArrayOf(),
        )
        ByteBuffer.wrap(resource.bytes).order(ByteOrder.LITTLE_ENDIAN).putInt(SECTION_COUNT_OFFSET, 14)

        assertFailsWith<MalformedModuleTableException> { ModuleTableReader().header(resource.bytes) }
    }

    @Test
    fun `a table length smaller than the header plus the directory is rejected`() {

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
                programs = emptyList(),
                structLanes = longArrayOf(),
                names = NameSection(null, intArrayOf(), emptyList(), intArrayOf(), emptyList(), emptyMap()),
            ),
            byteArrayOf(),
        )
        ByteBuffer.wrap(resource.bytes).order(ByteOrder.LITTLE_ENDIAN).putInt(TABLE_LENGTH_OFFSET, SECTIONS_START.toInt() - 1)

        assertFailsWith<MalformedModuleTableException> { ModuleTableReader().header(resource.bytes) }
    }

    @Test
    fun `a table length larger than the resource length is rejected`() {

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
                programs = emptyList(),
                structLanes = longArrayOf(),
                names = NameSection(null, intArrayOf(), emptyList(), intArrayOf(), emptyList(), emptyMap()),
            ),
            byteArrayOf(1, 2, 3),
        )
        ByteBuffer.wrap(resource.bytes).order(ByteOrder.LITTLE_ENDIAN).putInt(TABLE_LENGTH_OFFSET, resource.bytes.size + 1)

        assertFailsWith<MalformedModuleTableException> { ModuleTableReader().header(resource.bytes) }
    }

    @Test
    fun `a directory entry that ends past the table is rejected`() {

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
                programs = emptyList(),
                structLanes = longArrayOf(),
                names = NameSection(null, intArrayOf(), emptyList(), intArrayOf(), emptyList(), emptyMap()),
            ),
            byteArrayOf(),
        )
        val buffer = ByteBuffer.wrap(resource.bytes).order(ByteOrder.LITTLE_ENDIAN)
        val entry = MODULE_TABLE_HEADER_BYTES + ModuleSection.NAMES.ordinal * DIRECTORY_ENTRY_BYTES
        buffer.putInt(entry + Int.SIZE_BYTES, buffer.getInt(entry + Int.SIZE_BYTES) + 1)

        assertFailsWith<MalformedModuleTableException> { ModuleTableReader().table(resource.bytes) }
    }

    @Test
    fun `a directory entry whose offset plus length passes 2^32 is rejected`() {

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
                programs = emptyList(),
                structLanes = longArrayOf(),
                names = NameSection(null, intArrayOf(), emptyList(), intArrayOf(), emptyList(), emptyMap()),
            ),
            byteArrayOf(),
        )
        val buffer = ByteBuffer.wrap(resource.bytes).order(ByteOrder.LITTLE_ENDIAN)
        val entry = MODULE_TABLE_HEADER_BYTES + ModuleSection.TAGS.ordinal * DIRECTORY_ENTRY_BYTES
        buffer.putInt(entry + Int.SIZE_BYTES, -buffer.getInt(entry))

        assertFailsWith<MalformedModuleTableException> { ModuleTableReader().table(resource.bytes) }
    }

    @Test
    fun `a count of 0x7FFFFFFF in the tags section is rejected before anything is allocated`() {

        val resource = ModuleTableWriter().write(
            ModuleTableContent(
                types = TypeSection(ModuleTypes.Empty, emptyList()),
                imports = emptyList(),
                exports = emptyList(),
                functions = FunctionSection(null, intArrayOf()),
                tables = emptyList(),
                memories = emptyList(),
                tags = intArrayOf(0),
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
        val section = buffer.getInt(MODULE_TABLE_HEADER_BYTES + ModuleSection.TAGS.ordinal * DIRECTORY_ENTRY_BYTES)
        buffer.putInt(section, 0x7FFFFFFF)

        assertFailsWith<MalformedModuleTableException> { ModuleTableReader().table(resource.bytes).tags() }
    }

    @Test
    fun `a section that ends inside a row is rejected`() {

        val resource = ModuleTableWriter().write(
            ModuleTableContent(
                types = TypeSection(ModuleTypes.Empty, emptyList()),
                imports = listOf(ImportRow.Function("env", "f", 0)),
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
        val buffer = ByteBuffer.wrap(resource.bytes).order(ByteOrder.LITTLE_ENDIAN)
        val entry = MODULE_TABLE_HEADER_BYTES + ModuleSection.IMPORTS.ordinal * DIRECTORY_ENTRY_BYTES
        buffer.putInt(entry + Int.SIZE_BYTES, buffer.getInt(entry + Int.SIZE_BYTES) - 1)

        assertFailsWith<MalformedModuleTableException> { ModuleTableReader().table(resource.bytes).imports(ModuleTypes.Empty.table) }
    }

    @Test
    fun `an unknown table step kind is rejected`() {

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
                tableSteps = listOf(TableStep.DropElement(0)),
                memorySteps = emptyList(),
                programs = emptyList(),
                structLanes = longArrayOf(),
                names = NameSection(null, intArrayOf(), emptyList(), intArrayOf(), emptyList(), emptyMap()),
            ),
            byteArrayOf(),
        )
        val section = ByteBuffer.wrap(resource.bytes).order(ByteOrder.LITTLE_ENDIAN)
            .getInt(MODULE_TABLE_HEADER_BYTES + ModuleSection.TABLE_STEPS.ordinal * DIRECTORY_ENTRY_BYTES)
        resource.bytes[section + Int.SIZE_BYTES] = 3

        assertFailsWith<MalformedModuleTableException> { ModuleTableReader().table(resource.bytes).tableSteps() }
    }

    @Test
    fun `an unknown value source kind is rejected`() {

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
                memorySteps = listOf(MemoryStep(0, ValueSource.Bits(0L), 0L, 0, 0, 0)),
                programs = emptyList(),
                structLanes = longArrayOf(),
                names = NameSection(null, intArrayOf(), emptyList(), intArrayOf(), emptyList(), emptyMap()),
            ),
            byteArrayOf(),
        )
        val section = ByteBuffer.wrap(resource.bytes).order(ByteOrder.LITTLE_ENDIAN)
            .getInt(MODULE_TABLE_HEADER_BYTES + ModuleSection.MEMORY_STEPS.ordinal * DIRECTORY_ENTRY_BYTES)
        resource.bytes[section + 2 * Int.SIZE_BYTES] = 4

        assertFailsWith<MalformedModuleTableException> { ModuleTableReader().table(resource.bytes).memorySteps() }
    }

    @Test
    fun `an unknown import kind is rejected`() {

        val resource = ModuleTableWriter().write(
            ModuleTableContent(
                types = TypeSection(ModuleTypes.Empty, emptyList()),
                imports = listOf(ImportRow.Function("a", "b", 0)),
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
            .getInt(MODULE_TABLE_HEADER_BYTES + ModuleSection.IMPORTS.ordinal * DIRECTORY_ENTRY_BYTES)
        resource.bytes[section + 14] = 5

        assertFailsWith<MalformedModuleTableException> { ModuleTableReader().table(resource.bytes).imports(ModuleTypes.Empty.table) }
    }

    @Test
    fun `an unknown export kind is rejected`() {

        val resource = ModuleTableWriter().write(
            ModuleTableContent(
                types = TypeSection(ModuleTypes.Empty, emptyList()),
                imports = emptyList(),
                exports = listOf(ExportRow.Tag("a", 0, 0)),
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
            .getInt(MODULE_TABLE_HEADER_BYTES + ModuleSection.EXPORTS.ordinal * DIRECTORY_ENTRY_BYTES)
        resource.bytes[section + 9] = 5

        assertFailsWith<MalformedModuleTableException> { ModuleTableReader().table(resource.bytes).exports(ModuleTypes.Empty.table) }
    }

    @Test
    fun `a negative local name count in a function export is rejected`() {

        val resource = ModuleTableWriter().write(
            ModuleTableContent(
                types = TypeSection(ModuleTypes.Empty, emptyList()),
                imports = emptyList(),
                exports = listOf(ExportRow.Function("a", 0, 0, null, null)),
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
        val section = buffer.getInt(MODULE_TABLE_HEADER_BYTES + ModuleSection.EXPORTS.ordinal * DIRECTORY_ENTRY_BYTES)
        buffer.putInt(section + 19, -2)

        assertFailsWith<MalformedModuleTableException> { ModuleTableReader().table(resource.bytes).exports(ModuleTypes.Empty.table) }
    }

    @Test
    fun `a local name count in a function export that passes the end of its section is rejected`() {

        val resource = ModuleTableWriter().write(
            ModuleTableContent(
                types = TypeSection(ModuleTypes.Empty, emptyList()),
                imports = emptyList(),
                exports = listOf(ExportRow.Function("a", 0, 0, null, listOf("x"))),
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
        val section = buffer.getInt(MODULE_TABLE_HEADER_BYTES + ModuleSection.EXPORTS.ordinal * DIRECTORY_ENTRY_BYTES)
        buffer.putInt(section + 19, 2)

        assertFailsWith<MalformedModuleTableException> { ModuleTableReader().table(resource.bytes).exports(ModuleTypes.Empty.table) }
    }

    @Test
    fun `an unknown heap type kind is rejected`() {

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
                elements = listOf(ElementRow(0, abstractTypeWord(TypeCode.FUNC, nullable = true), emptyList())),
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
            .getInt(MODULE_TABLE_HEADER_BYTES + ModuleSection.ELEMENTS.ordinal * DIRECTORY_ENTRY_BYTES)
        resource.bytes[section + 8] = 4

        assertFailsWith<MalformedModuleTableException> { ModuleTableReader().table(resource.bytes).elements(ModuleTypes.Empty.table) }
    }

    @Test
    fun `an unknown value type tag is rejected`() {

        val resource = ModuleTableWriter().write(
            ModuleTableContent(
                types = TypeSection(ModuleTypes.Empty, emptyList()),
                imports = emptyList(),
                exports = emptyList(),
                functions = FunctionSection(null, intArrayOf()),
                tables = emptyList(),
                memories = emptyList(),
                tags = intArrayOf(),
                globals = GlobalSection(listOf(i32TypeWord()), emptyList()),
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
            .getInt(MODULE_TABLE_HEADER_BYTES + ModuleSection.GLOBALS.ordinal * DIRECTORY_ENTRY_BYTES)
        resource.bytes[section + Int.SIZE_BYTES] = 9

        assertFailsWith<MalformedModuleTableException> { ModuleTableReader().table(resource.bytes).globals(ModuleTypes.Empty.table) }
    }

    @Test
    fun `an unknown composite type tag is rejected`() {

        val resource = ModuleTableWriter().write(
            ModuleTableContent(
                types = TypeSection(moduleTypes(listOf(functionRecursiveType())), listOf(TypeGroupKey(0L, 0L))),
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
        val section = ByteBuffer.wrap(resource.bytes).order(ByteOrder.LITTLE_ENDIAN)
            .getInt(MODULE_TABLE_HEADER_BYTES + ModuleSection.TYPES.ordinal * DIRECTORY_ENTRY_BYTES)
        resource.bytes[section + 32] = 3

        assertFailsWith<MalformedModuleTableException> { ModuleTableReader().table(resource.bytes).types() }
    }

    @Test
    fun `a flag byte of 2 is rejected`() {

        val resource = ModuleTableWriter().write(
            ModuleTableContent(
                types = TypeSection(ModuleTypes.Empty, emptyList()),
                imports = emptyList(),
                exports = emptyList(),
                functions = FunctionSection(null, intArrayOf()),
                tables = emptyList(),
                memories = listOf(memoryType(i32AddressType(), limits(1u, 2u))),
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
            .getInt(MODULE_TABLE_HEADER_BYTES + ModuleSection.MEMORIES.ordinal * DIRECTORY_ENTRY_BYTES)
        resource.bytes[section + 13] = 2

        assertFailsWith<MalformedModuleTableException> { ModuleTableReader().table(resource.bytes).memories() }
    }

    @Test
    fun `a value type with an unused bit is rejected`() {

        val resource = ModuleTableWriter().write(
            ModuleTableContent(
                types = TypeSection(ModuleTypes.Empty, emptyList()),
                imports = emptyList(),
                exports = emptyList(),
                functions = FunctionSection(null, intArrayOf()),
                tables = emptyList(),
                memories = emptyList(),
                tags = intArrayOf(),
                globals = GlobalSection(listOf(i32TypeWord()), emptyList()),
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
            .getInt(MODULE_TABLE_HEADER_BYTES + ModuleSection.GLOBALS.ordinal * DIRECTORY_ENTRY_BYTES)
        resource.bytes[section + 7] = Byte.MIN_VALUE

        assertFailsWith<MalformedModuleTableException> { ModuleTableReader().table(resource.bytes).globals(ModuleTypes.Empty.table) }
    }

    @Test
    fun `a defined heap type that names a type of a later group is rejected`() {

        val struct = recursiveType(listOf(finalSubType(compositeType = structCompositeType(structType(listOf(fieldType()))))))
        val resource = ModuleTableWriter().write(
            ModuleTableContent(
                types = TypeSection(moduleTypes(listOf(struct, functionRecursiveType())), listOf(TypeGroupKey(0L, 0L), TypeGroupKey(0L, 1L))),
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
        val buffer = ByteBuffer.wrap(resource.bytes).order(ByteOrder.LITTLE_ENDIAN)
        val section = buffer.getInt(MODULE_TABLE_HEADER_BYTES + ModuleSection.TYPES.ordinal * DIRECTORY_ENTRY_BYTES)
        buffer.putInt(section + 52, TypeWord.concrete(1, nullable = true).bits)

        assertFailsWith<MalformedModuleTableException> { ModuleTableReader().table(resource.bytes).types() }
    }

    @Test
    fun `a names section whose module name length passes the end of the section fails its check`() {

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
                programs = emptyList(),
                structLanes = longArrayOf(),
                names = NameSection("module", intArrayOf(), emptyList(), intArrayOf(), emptyList(), emptyMap()),
            ),
            byteArrayOf(),
        )
        val buffer = ByteBuffer.wrap(resource.bytes).order(ByteOrder.LITTLE_ENDIAN)
        val section = buffer.getInt(MODULE_TABLE_HEADER_BYTES + ModuleSection.NAMES.ordinal * DIRECTORY_ENTRY_BYTES)
        buffer.putInt(section + 1, 1000)

        assertFailsWith<MalformedModuleTableException> { ModuleTableReader().table(resource.bytes).checkNames() }
    }

    @Test
    fun `a names section cut short inside a function name fails its check`() {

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
                programs = emptyList(),
                structLanes = longArrayOf(),
                names = NameSection(null, intArrayOf(0), listOf("name"), intArrayOf(), emptyList(), emptyMap()),
            ),
            byteArrayOf(),
        )
        val buffer = ByteBuffer.wrap(resource.bytes).order(ByteOrder.LITTLE_ENDIAN)
        val entry = MODULE_TABLE_HEADER_BYTES + ModuleSection.NAMES.ordinal * DIRECTORY_ENTRY_BYTES
        buffer.putInt(entry + Int.SIZE_BYTES, buffer.getInt(entry + Int.SIZE_BYTES) - 10)

        assertFailsWith<MalformedModuleTableException> { ModuleTableReader().table(resource.bytes).checkNames() }
    }
}
