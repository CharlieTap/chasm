package io.github.charlietap.chasm.compiled.format

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.type.MemoryType
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

@InternalChasmApi
class ModuleResourceBytes(
    val key: Long,
    val bytes: ByteArray,
)

@InternalChasmApi
class ModuleTableWriter {

    fun write(
        content: ModuleTableContent,
        payload: ByteArray,
    ): ModuleResourceBytes {

        val indices = DefinedTypeIndices(content.types.definedTypes)
        val sections = ModuleTableSections(TypeEncoder(HeapTypeEncoder(indices)))

        return sections.write(content, payload)
    }
}

internal class ModuleTableSections(
    private val types: TypeEncoder,
) {

    fun write(
        content: ModuleTableContent,
        payload: ByteArray,
    ): ModuleResourceBytes {

        val output = TableOutput()
        val sections = ModuleSection.entries
        val directory = MODULE_TABLE_HEADER_BYTES

        repeat(MODULE_TABLE_HEADER_BYTES + sections.size * DIRECTORY_ENTRY_BYTES) { output.byte(0) }

        sections.forEach { section ->
            val start = output.size
            section(output, section, content)
            output.setInt(directory + section.ordinal * DIRECTORY_ENTRY_BYTES, start)
            output.setInt(directory + section.ordinal * DIRECTORY_ENTRY_BYTES + Int.SIZE_BYTES, output.size - start)
        }

        val tableLength = output.size
        output.setInt(MAGIC_OFFSET, MODULE_TABLE_MAGIC)
        output.setInt(VERSION_OFFSET, MODULE_TABLE_VERSION)
        output.setInt(TABLE_LENGTH_OFFSET, tableLength)
        output.setInt(SECTION_COUNT_OFFSET, sections.size)
        output.setLong(RESOURCE_LENGTH_OFFSET, tableLength.toLong() + payload.size)
        output.append(payload)

        val bytes = output.toByteArray()
        val key = key(bytes)
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).putLong(KEY_OFFSET, key)

        return ModuleResourceBytes(key, bytes)
    }

    private fun key(bytes: ByteArray): Long {

        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)

        return ByteBuffer.wrap(digest).getLong()
    }

    private fun section(
        output: TableOutput,
        section: ModuleSection,
        content: ModuleTableContent,
    ) {
        when (section) {
            ModuleSection.TYPES -> types.write(output, content.types)
            ModuleSection.IMPORTS -> imports(output, content.imports)
            ModuleSection.EXPORTS -> exports(output, content.exports)
            ModuleSection.FUNCTIONS -> functions(output, content.functions)
            ModuleSection.TABLES -> tables(output, content.tables)
            ModuleSection.MEMORIES -> memories(output, content.memories)
            ModuleSection.TAGS -> ints(output, content.tags)
            ModuleSection.GLOBALS -> globals(output, content.globals)
            ModuleSection.ELEMENTS -> elements(output, content.elements)
            ModuleSection.DATA -> data(output, content.data)
            ModuleSection.TABLE_STEPS -> tableSteps(output, content.tableSteps)
            ModuleSection.MEMORY_STEPS -> memorySteps(output, content.memorySteps)
            ModuleSection.PROGRAMS -> programs(output, content.programs)
            ModuleSection.STRUCT_LANES -> longs(output, content.structLanes)
            ModuleSection.NAMES -> names(output, content.names)
        }
    }

    private fun imports(
        output: TableOutput,
        imports: List<ImportRow>,
    ) {

        output.int(imports.size)

        imports.forEach { import ->
            output.text(import.moduleName)
            output.text(import.entityName)
            when (import) {
                is ImportRow.Function -> {
                    output.byte(EXTERNAL_FUNCTION)
                    output.int(import.type)
                }
                is ImportRow.Table -> {
                    output.byte(EXTERNAL_TABLE)
                    types.tableType(output, import.type)
                }
                is ImportRow.Memory -> {
                    output.byte(EXTERNAL_MEMORY)
                    types.memoryType(output, import.type)
                }
                is ImportRow.Global -> {
                    output.byte(EXTERNAL_GLOBAL)
                    types.globalType(output, import.type)
                }
                is ImportRow.Tag -> {
                    output.byte(EXTERNAL_TAG)
                    output.int(import.type)
                }
            }
        }
    }

    private fun exports(
        output: TableOutput,
        exports: List<ExportRow>,
    ) {

        output.int(exports.size)

        exports.forEach { export ->
            output.text(export.name)
            when (export) {
                is ExportRow.Function -> {
                    output.byte(EXTERNAL_FUNCTION)
                    output.int(export.index)
                    output.int(export.type)
                    functionName(output, export)
                }
                is ExportRow.Table -> {
                    output.byte(EXTERNAL_TABLE)
                    output.int(export.index)
                    types.tableType(output, export.type)
                }
                is ExportRow.Memory -> {
                    output.byte(EXTERNAL_MEMORY)
                    output.int(export.index)
                    types.memoryType(output, export.type)
                }
                is ExportRow.Global -> {
                    output.byte(EXTERNAL_GLOBAL)
                    output.int(export.index)
                    types.globalType(output, export.type)
                }
                is ExportRow.Tag -> {
                    output.byte(EXTERNAL_TAG)
                    output.int(export.index)
                    output.int(export.type)
                }
            }
        }
    }

    private fun functionName(
        output: TableOutput,
        export: ExportRow.Function,
    ) {

        val name = export.functionName
        val localNames = export.localNames

        output.byte(if (name == null) 0 else 1)
        if (name != null) {
            output.text(name)
        }

        output.int(localNames?.size ?: NO_COUNT)
        localNames?.forEach { localName -> output.text(localName) }
    }

    private fun functions(
        output: TableOutput,
        functions: FunctionSection,
    ) {
        output.int(functions.startFunction ?: NO_INDEX)
        ints(output, functions.typeIndices)
    }

    private fun tables(
        output: TableOutput,
        tables: List<TableRow>,
    ) {

        output.int(tables.size)

        tables.forEach { table ->
            types.tableType(output, table.type)
            valueSource(output, table.initial)
        }
    }

    private fun memories(
        output: TableOutput,
        memories: List<MemoryType>,
    ) {
        output.int(memories.size)
        memories.forEach { memory -> types.memoryType(output, memory) }
    }

    private fun globals(
        output: TableOutput,
        globals: GlobalSection,
    ) {

        output.int(globals.types.size)
        globals.types.forEach { type -> types.globalType(output, type) }

        output.int(globals.rows.size)
        globals.rows.forEach { row ->
            output.int(row.type)
            valueSource(output, row.initial)
        }
    }

    private fun elements(
        output: TableOutput,
        elements: List<ElementRow>,
    ) {

        output.int(elements.size)

        elements.forEach { element ->
            output.int(element.segment)
            types.referenceType(output, element.type)
            output.int(element.items.size)
            element.items.forEach { item -> valueSource(output, item) }
        }
    }

    private fun data(
        output: TableOutput,
        data: List<DataRow>,
    ) {

        output.int(data.size)

        data.forEach { row ->
            output.int(row.segment)
            output.long(row.payloadOffset)
            output.int(row.size)
        }
    }

    private fun tableSteps(
        output: TableOutput,
        steps: List<TableStep>,
    ) {

        output.int(steps.size)

        steps.forEach { step ->
            when (step) {
                is TableStep.FillFunctions -> {
                    output.byte(FILL_FUNCTIONS)
                    output.int(step.table)
                    valueSource(output, step.offset)
                    ints(output, step.functions)
                }
                is TableStep.CopyElement -> {
                    output.byte(COPY_ELEMENT)
                    output.int(step.table)
                    valueSource(output, step.offset)
                    output.int(step.element)
                }
                is TableStep.DropElement -> {
                    output.byte(DROP_ELEMENT)
                    output.int(step.element)
                }
            }
        }
    }

    private fun memorySteps(
        output: TableOutput,
        steps: List<MemoryStep>,
    ) {

        output.int(steps.size)

        steps.forEach { step ->
            output.int(step.memory)
            valueSource(output, step.offset)
            output.long(step.payloadOffset)
            output.int(step.size)
            output.int(step.firstRow)
            output.int(step.rowCount)
        }
    }

    private fun programs(
        output: TableOutput,
        programs: List<ConstantProgram>,
    ) {

        output.int(programs.size)

        programs.forEach { program ->
            output.int(program.opcodes.size)
            program.opcodes.indices.forEach { index ->
                output.byte(program.opcodes[index].toInt())
                output.long(program.operands[index])
            }
        }
    }

    private fun names(
        output: TableOutput,
        names: NameSection,
    ) {

        val moduleName = names.moduleName

        output.byte(if (moduleName == null) 0 else 1)
        if (moduleName != null) {
            output.text(moduleName)
        }

        indexedNames(output, names.functionNameIndices, names.functionNames)
        indexedNames(output, names.trapNameIndices, names.trapNames)

        output.int(names.localNames.size)
        names.localNames.forEach { (function, localNames) ->
            output.int(function)
            output.int(localNames.size)
            localNames.forEach { localName -> output.text(localName) }
        }
    }

    private fun indexedNames(
        output: TableOutput,
        indices: IntArray,
        names: List<String>,
    ) {

        output.int(indices.size)

        indices.indices.forEach { position ->
            output.int(indices[position])
            output.text(names[position])
        }
    }

    private fun valueSource(
        output: TableOutput,
        source: ValueSource,
    ) {
        when (source) {
            is ValueSource.Bits -> {
                output.byte(BITS_SOURCE)
                output.long(source.bits)
            }
            is ValueSource.Function -> {
                output.byte(FUNCTION_SOURCE)
                output.long(source.index.toLong())
            }
            is ValueSource.Global -> {
                output.byte(GLOBAL_SOURCE)
                output.long(source.index.toLong())
            }
            is ValueSource.Program -> {
                output.byte(PROGRAM_SOURCE)
                output.long(source.index.toLong())
            }
        }
    }

    private fun ints(
        output: TableOutput,
        values: IntArray,
    ) {
        output.int(values.size)
        values.forEach { value -> output.int(value) }
    }

    private fun longs(
        output: TableOutput,
        values: LongArray,
    ) {
        output.int(values.size)
        values.forEach { value -> output.long(value) }
    }
}
