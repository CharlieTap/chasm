package io.github.charlietap.chasm.compiled.format

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.type.DefinedType
import io.github.charlietap.chasm.type.MemoryType

@InternalChasmApi
class ModuleTableReader(
    private val heapTypes: HeapTypeDecoder,
) {

    fun header(bytes: ByteArray): ModuleTableHeader {

        if (bytes.size < MODULE_TABLE_HEADER_BYTES) {
            throw MalformedModuleTableException("the header is cut short")
        }

        val input = TableInput(bytes, 0, MODULE_TABLE_HEADER_BYTES)
        if (input.int() != MODULE_TABLE_MAGIC) {
            throw MalformedModuleTableException("the resource is not a module table")
        }

        val version = input.int()
        if (version != MODULE_TABLE_VERSION) {
            throw MalformedModuleTableException("the table has format $version and this runtime reads $MODULE_TABLE_VERSION")
        }

        val key = input.long()
        val tableLength = input.int().toLong() and UNSIGNED_INT
        val sectionCount = input.int()
        val resourceLength = input.long()

        if (sectionCount != ModuleSection.entries.size) {
            throw MalformedModuleTableException("the table has $sectionCount sections and this runtime reads ${ModuleSection.entries.size}")
        }
        if (tableLength < SECTIONS_START || tableLength > Int.MAX_VALUE || tableLength > resourceLength) {
            throw MalformedModuleTableException("a table of $tableLength bytes does not fit a resource of $resourceLength")
        }

        return ModuleTableHeader(key, tableLength.toInt(), resourceLength)
    }

    fun table(bytes: ByteArray): ModuleTable {

        if (bytes.size < SECTIONS_START) {
            throw MalformedModuleTableException("the table is cut short")
        }

        val table = ModuleTable(bytes, TypeDecoder(heapTypes))
        table.checkDirectory()

        return table
    }
}

@InternalChasmApi
class ModuleTable internal constructor(
    private val bytes: ByteArray,
    private val typeDecoder: TypeDecoder,
) {

    val payloadStart: Long
        get() = bytes.size.toLong()

    internal fun checkDirectory() {
        ModuleSection.entries.forEach { section -> input(section) }
    }

    fun types(): TypeSection {
        return typeDecoder.read(input(ModuleSection.TYPES))
    }

    fun imports(types: List<DefinedType>): List<ImportRow> {

        val input = input(ModuleSection.IMPORTS)

        return List(input.count(Byte.SIZE_BYTES)) {
            val moduleName = input.text()
            val entityName = input.text()
            when (val kind = input.byte()) {
                EXTERNAL_FUNCTION -> ImportRow.Function(moduleName, entityName, input.int())
                EXTERNAL_TABLE -> ImportRow.Table(moduleName, entityName, typeDecoder.tableType(input, types))
                EXTERNAL_MEMORY -> ImportRow.Memory(moduleName, entityName, typeDecoder.memoryType(input))
                EXTERNAL_GLOBAL -> ImportRow.Global(moduleName, entityName, typeDecoder.globalType(input, types))
                EXTERNAL_TAG -> ImportRow.Tag(moduleName, entityName, input.int())
                else -> throw MalformedModuleTableException("unknown import kind $kind")
            }
        }
    }

    fun exports(types: List<DefinedType>): List<ExportRow> {

        val input = input(ModuleSection.EXPORTS)

        return List(input.count(Byte.SIZE_BYTES)) {
            val name = input.text()
            val kind = input.byte()
            val index = input.int()
            when (kind) {
                EXTERNAL_FUNCTION -> functionExport(input, name, index)
                EXTERNAL_TABLE -> ExportRow.Table(name, index, typeDecoder.tableType(input, types))
                EXTERNAL_MEMORY -> ExportRow.Memory(name, index, typeDecoder.memoryType(input))
                EXTERNAL_GLOBAL -> ExportRow.Global(name, index, typeDecoder.globalType(input, types))
                EXTERNAL_TAG -> ExportRow.Tag(name, index, input.int())
                else -> throw MalformedModuleTableException("unknown export kind $kind")
            }
        }
    }

    fun functions(): FunctionSection {

        val input = input(ModuleSection.FUNCTIONS)
        val start = input.int()

        return FunctionSection(start.takeIf { index -> index != NO_INDEX }, ints(input))
    }

    fun tables(types: List<DefinedType>): List<TableRow> {

        val input = input(ModuleSection.TABLES)

        return List(input.count(Byte.SIZE_BYTES)) { TableRow(typeDecoder.tableType(input, types), valueSource(input)) }
    }

    fun memories(): List<MemoryType> {

        val input = input(ModuleSection.MEMORIES)

        return List(input.count(Byte.SIZE_BYTES)) { typeDecoder.memoryType(input) }
    }

    fun tags(): IntArray {
        return ints(input(ModuleSection.TAGS))
    }

    fun globals(types: List<DefinedType>): GlobalSection {

        val input = input(ModuleSection.GLOBALS)
        val globalTypes = List(input.count(Byte.SIZE_BYTES)) { typeDecoder.globalType(input, types) }
        val rows = List(input.count(Byte.SIZE_BYTES)) { GlobalRow(input.int(), valueSource(input)) }

        return GlobalSection(globalTypes, rows)
    }

    fun elements(types: List<DefinedType>): List<ElementRow> {

        val input = input(ModuleSection.ELEMENTS)

        return List(input.count(Byte.SIZE_BYTES)) {
            val segment = input.int()
            val type = typeDecoder.referenceType(input, types)
            ElementRow(segment, type, List(input.count(Byte.SIZE_BYTES)) { valueSource(input) })
        }
    }

    fun data(): List<DataRow> {

        val input = input(ModuleSection.DATA)

        return List(input.count(DATA_ROW_BYTES)) { DataRow(input.int(), input.long(), input.int()) }
    }

    fun tableSteps(): List<TableStep> {

        val input = input(ModuleSection.TABLE_STEPS)

        return List(input.count(Byte.SIZE_BYTES)) {
            when (val kind = input.byte()) {
                FILL_FUNCTIONS -> TableStep.FillFunctions(input.int(), valueSource(input), ints(input))
                COPY_ELEMENT -> TableStep.CopyElement(input.int(), valueSource(input), input.int())
                DROP_ELEMENT -> TableStep.DropElement(input.int())
                else -> throw MalformedModuleTableException("unknown table step $kind")
            }
        }
    }

    fun memorySteps(): List<MemoryStep> {

        val input = input(ModuleSection.MEMORY_STEPS)

        return List(input.count(MEMORY_STEP_BYTES)) {
            MemoryStep(input.int(), valueSource(input), input.long(), input.int(), input.int(), input.int())
        }
    }

    fun programs(): List<ConstantProgram> {

        val input = input(ModuleSection.PROGRAMS)

        return List(input.count(Byte.SIZE_BYTES)) {

            val length = input.count(PROGRAM_ENTRY_BYTES)
            val opcodes = ByteArray(length)
            val operands = LongArray(length)

            repeat(length) { index ->
                opcodes[index] = input.byte().toByte()
                operands[index] = input.long()
            }

            ConstantProgram(opcodes, operands)
        }
    }

    fun structLanes(): LongArray {

        val input = input(ModuleSection.STRUCT_LANES)

        return LongArray(input.count(Long.SIZE_BYTES)) { input.long() }
    }

    fun checkNames() {

        val input = input(ModuleSection.NAMES)
        if (input.flag()) {
            input.skipText()
        }

        repeat(input.count(INDEXED_NAME_BYTES)) {
            input.int()
            input.skipText()
        }
        repeat(input.count(INDEXED_NAME_BYTES)) {
            input.int()
            input.skipText()
        }
        repeat(input.count(LOCAL_NAMES_BYTES)) {
            input.int()
            repeat(input.count(Int.SIZE_BYTES)) { input.skipText() }
        }
    }

    fun names(): NameSection {

        val input = input(ModuleSection.NAMES)
        val moduleName = if (input.flag()) {
            input.text()
        } else {
            null
        }

        val functionIndices = IntArray(input.count(INDEXED_NAME_BYTES))
        val functionNames = List(functionIndices.size) { position ->
            functionIndices[position] = input.int()
            input.text()
        }

        val trapIndices = IntArray(input.count(INDEXED_NAME_BYTES))
        val trapNames = List(trapIndices.size) { position ->
            trapIndices[position] = input.int()
            input.text()
        }

        val localNames = LinkedHashMap<Int, List<String>>()
        repeat(input.count(LOCAL_NAMES_BYTES)) {
            val function = input.int()
            localNames[function] = List(input.count(Int.SIZE_BYTES)) { input.text() }
        }

        return NameSection(moduleName, functionIndices, functionNames, trapIndices, trapNames, localNames)
    }

    private fun functionExport(
        input: TableInput,
        name: String,
        index: Int,
    ): ExportRow.Function {

        val type = input.int()
        val functionName = if (input.flag()) {
            input.text()
        } else {
            null
        }
        val localNameCount = input.optionalCount(Int.SIZE_BYTES)
        val localNames = localNameCount?.let { count -> List(count) { input.text() } }

        return ExportRow.Function(name, index, type, functionName, localNames)
    }

    private fun valueSource(input: TableInput): ValueSource {

        val kind = input.byte()
        val operand = input.long()

        return when (kind) {
            BITS_SOURCE -> ValueSource.Bits(operand)
            FUNCTION_SOURCE -> ValueSource.Function(operand.toInt())
            GLOBAL_SOURCE -> ValueSource.Global(operand.toInt())
            PROGRAM_SOURCE -> ValueSource.Program(operand.toInt())
            else -> throw MalformedModuleTableException("unknown value source $kind")
        }
    }

    private fun ints(input: TableInput): IntArray {
        return IntArray(input.count(Int.SIZE_BYTES)) { input.int() }
    }

    private fun input(section: ModuleSection): TableInput {

        val entry = MODULE_TABLE_HEADER_BYTES + section.ordinal * DIRECTORY_ENTRY_BYTES
        val directory = TableInput(bytes, entry, DIRECTORY_ENTRY_BYTES)
        val offset = directory.int().toLong() and UNSIGNED_INT
        val length = directory.int().toLong() and UNSIGNED_INT

        if (offset < SECTIONS_START || offset + length > bytes.size) {
            throw MalformedModuleTableException("section ${section.name} lies outside the table")
        }

        return TableInput(bytes, offset.toInt(), length.toInt())
    }
}
