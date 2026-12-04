package io.github.charlietap.chasm.compiled.internal

import io.github.charlietap.chasm.compiled.format.DataRow
import io.github.charlietap.chasm.compiled.format.ElementRow
import io.github.charlietap.chasm.compiled.format.GlobalSection
import io.github.charlietap.chasm.compiled.format.ImportRow
import io.github.charlietap.chasm.compiled.format.MalformedModuleTableException
import io.github.charlietap.chasm.compiled.format.MemoryStep
import io.github.charlietap.chasm.compiled.format.ModuleTable
import io.github.charlietap.chasm.compiled.format.TableRow
import io.github.charlietap.chasm.compiled.format.TableStep
import io.github.charlietap.chasm.declarations.ConstantExpression
import io.github.charlietap.chasm.type.MemoryType

internal class InstantiationPlan(
    val functionTypes: IntArray,
    val definedFunctionCount: Int,
    val startFunction: Int?,
    val tables: List<TableRow>,
    val memories: List<MemoryType>,
    val tags: IntArray,
    val globals: GlobalSection,
    val elements: List<ElementRow>,
    val data: List<DataRow>,
    val tableSteps: List<TableStep>,
    val memorySteps: List<MemoryStep>,
    val programs: List<ConstantExpression>,
    val elementSegments: IntArray,
    val dataSegments: IntArray,
    val payloadStart: Long,
)

internal class InstantiationPlanReader(
    private val programs: ProgramDecoder,
) {

    fun read(
        table: ModuleTable,
        declared: ModuleInterface,
        payloadLength: Long,
    ): InstantiationPlan {

        val types = declared.types.definedTypes
        val functions = table.functions()
        val importedTypes = declared.imports.mapNotNull { import -> (import as? ImportRow.Function)?.type }
        val elements = table.elements(types)
        val data = table.data()
        val memorySteps = table.memorySteps()
        data.forEach { row -> checkPayloadRange(row.payloadOffset, row.size, payloadLength, "the retained data of segment ${row.segment}") }
        memorySteps.forEach { step -> checkPayloadRange(step.payloadOffset, step.size, payloadLength, "a copy into memory ${step.memory}") }

        return InstantiationPlan(
            functionTypes = importedTypes.toIntArray() + functions.typeIndices,
            definedFunctionCount = functions.typeIndices.size,
            startFunction = functions.startFunction,
            tables = table.tables(types),
            memories = table.memories(),
            tags = table.tags(),
            globals = table.globals(types),
            elements = elements,
            data = data,
            tableSteps = table.tableSteps(),
            memorySteps = memorySteps,
            programs = table.programs().map { program -> programs.expression(program, types) },
            elementSegments = IntArray(elements.size) { ordinal -> elements[ordinal].segment },
            dataSegments = IntArray(data.size) { ordinal -> data[ordinal].segment },
            payloadStart = table.payloadStart,
        )
    }

    private fun checkPayloadRange(
        offset: Long,
        size: Int,
        payloadLength: Long,
        range: String,
    ) {
        if (offset < 0 || size < 0 || offset > payloadLength - size) {
            throw MalformedModuleTableException("$range lies outside the payload")
        }
    }
}
