package io.github.charlietap.chasm.compiled.format

import io.github.charlietap.chasm.fixture.type.constMutability
import io.github.charlietap.chasm.fixture.type.functionType
import io.github.charlietap.chasm.fixture.type.globalType
import io.github.charlietap.chasm.fixture.type.i32AddressType
import io.github.charlietap.chasm.fixture.type.i32ValueType
import io.github.charlietap.chasm.fixture.type.i64ValueType
import io.github.charlietap.chasm.fixture.type.limits
import io.github.charlietap.chasm.fixture.type.memoryType
import io.github.charlietap.chasm.fixture.type.refNullReferenceType
import io.github.charlietap.chasm.fixture.type.resultType
import io.github.charlietap.chasm.fixture.type.tableType
import io.github.charlietap.chasm.fixture.type.varMutability
import io.github.charlietap.chasm.type.AbstractHeapType
import io.github.charlietap.chasm.type.CompositeType
import io.github.charlietap.chasm.type.ConcreteHeapType
import io.github.charlietap.chasm.type.DefinedType
import io.github.charlietap.chasm.type.FieldType
import io.github.charlietap.chasm.type.Mutability
import io.github.charlietap.chasm.type.PackedType
import io.github.charlietap.chasm.type.RecursiveType
import io.github.charlietap.chasm.type.StorageType
import io.github.charlietap.chasm.type.StructType
import io.github.charlietap.chasm.type.SubType
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotEquals

class ModuleTableTest {

    @Test
    fun `a table with every section reads back as it was written`() {

        val group = RecursiveType(emptyList(), RecursiveType.State.CLOSED)
        val function = DefinedType(group, 0, 0)
        val struct = DefinedType(group, 1, 1)
        group.subTypes = listOf(
            SubType.Final(emptyList(), CompositeType.Function(functionType(params = resultType(listOf(i32ValueType())), results = resultType(listOf(i64ValueType()))))),
            SubType.Open(
                listOf(ConcreteHeapType.RecursiveTypeIndex(0)),
                CompositeType.Struct(StructType(listOf(FieldType(StorageType.Packed(PackedType.I8), Mutability.Var)))),
            ),
        )
        val content = ModuleTableContent(
            types = TypeSection(listOf(function, struct), listOf(TypeGroupKey(1L, -2L))),
            imports = listOf(
                ImportRow.Function("env", "f", 0),
                ImportRow.Global("env", "g", globalType(i32ValueType(), constMutability())),
            ),
            exports = listOf(
                ExportRow.Function("run", 1, 0, "run_name", listOf("x")),
                ExportRow.Memory("memory", 0, memoryType(i32AddressType(), limits(1u, 2u))),
            ),
            functions = FunctionSection(1, intArrayOf(0)),
            tables = listOf(TableRow(tableType(i32AddressType(), refNullReferenceType(AbstractHeapType.Func), limits(4u)), ValueSource.Program(0))),
            memories = listOf(memoryType(i32AddressType(), limits(1u, 2u))),
            tags = intArrayOf(0),
            globals = GlobalSection(
                listOf(globalType(i64ValueType(), varMutability())),
                listOf(GlobalRow(0, ValueSource.Bits(-7L)), GlobalRow(0, ValueSource.Global(0))),
            ),
            elements = listOf(ElementRow(3, refNullReferenceType(AbstractHeapType.Func), listOf(ValueSource.Function(1), ValueSource.Program(0)))),
            data = listOf(DataRow(2, 4L, 2)),
            tableSteps = listOf(
                TableStep.CopyElement(0, ValueSource.Bits(0L), 0),
                TableStep.DropElement(0),
            ),
            memorySteps = listOf(MemoryStep(0, ValueSource.Bits(16L), 0L, 6, 0, 1)),
            programs = listOf(ConstantProgram(byteArrayOf(ProgramOpcode.REF_NULL.toByte()), longArrayOf(0L))),
            structLanes = longArrayOf(1L, 16L, 1L, 2L),
            names = NameSection("module", intArrayOf(1), listOf("run_name"), intArrayOf(), emptyList(), mapOf(1 to listOf("x"))),
        )

        val resource = ModuleTableWriter().write(content, byteArrayOf(1, 2, 3, 4, 5, 6))
        val reader = ModuleTableReader(HeapTypeDecoder())
        val header = reader.header(resource.bytes)
        val table = reader.table(resource.bytes.copyOf(header.tableLength))
        val types = table.types()

        assertEquals(resource.key, header.key)
        assertEquals(resource.bytes.size.toLong(), header.resourceLength)
        assertEquals(content.types.definedTypes, types.definedTypes)
        assertEquals(content.types.groupKeys, types.groupKeys)
        assertEquals(content.imports, table.imports(types.definedTypes))
        assertEquals(content.exports, table.exports(types.definedTypes))
        assertEquals(1, table.functions().startFunction)
        assertContentEquals(intArrayOf(0), table.functions().typeIndices)
        assertEquals(content.tables, table.tables(types.definedTypes))
        assertEquals(content.memories, table.memories())
        assertContentEquals(intArrayOf(0), table.tags())
        assertEquals(content.globals.types, table.globals(types.definedTypes).types)
        assertEquals(content.globals.rows, table.globals(types.definedTypes).rows)
        assertEquals(content.elements, table.elements(types.definedTypes))
        assertEquals(content.data, table.data())
        assertEquals(content.tableSteps, table.tableSteps())
        assertEquals(content.memorySteps, table.memorySteps())
        assertEquals(content.programs, table.programs())
        assertContentEquals(content.structLanes, table.structLanes())
        assertEquals("module", table.names().moduleName)
        assertEquals(mapOf(1 to listOf("x")), table.names().localNames)
        assertContentEquals(byteArrayOf(1, 2, 3, 4, 5, 6), resource.bytes.copyOfRange(header.tableLength, resource.bytes.size))
    }

    @Test
    fun `a function fill step reads back its table, offset and functions`() {

        val content = ModuleTableContent(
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
            tableSteps = listOf(TableStep.FillFunctions(2, ValueSource.Global(1), intArrayOf(3, -1, 0))),
            memorySteps = emptyList(),
            programs = emptyList(),
            structLanes = longArrayOf(),
            names = NameSection(null, intArrayOf(), emptyList(), intArrayOf(), emptyList(), emptyMap()),
        )

        val resource = ModuleTableWriter().write(content, byteArrayOf())
        val step = assertIs<TableStep.FillFunctions>(ModuleTableReader(HeapTypeDecoder()).table(resource.bytes).tableSteps().single())

        assertEquals(2, step.table)
        assertEquals(ValueSource.Global(1), step.offset)
        assertContentEquals(intArrayOf(3, -1, 0), step.functions)
    }

    @Test
    fun `a resource with another magic is rejected`() {

        assertFailsWith<MalformedModuleTableException> { ModuleTableReader(HeapTypeDecoder()).header(ByteArray(32)) }
    }

    @Test
    fun `two resources that differ only in a payload byte have different keys`() {

        val content = ModuleTableContent(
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
        )

        assertNotEquals(ModuleTableWriter().write(content, byteArrayOf(1)).key, ModuleTableWriter().write(content, byteArrayOf(2)).key)
    }

    @Test
    fun `a type group key keeps its leading zeros as text`() {

        assertEquals("000000000000000100000000000000ff", TypeGroupKey(1L, 255L).text())
    }

    @Test
    fun `a member key names its group key and its place in the group`() {

        assertEquals("000000000000000100000000000000ff_2", TypeGroupKey.memberKey(TypeGroupKey(1L, 255L).text(), 2))
    }
}
