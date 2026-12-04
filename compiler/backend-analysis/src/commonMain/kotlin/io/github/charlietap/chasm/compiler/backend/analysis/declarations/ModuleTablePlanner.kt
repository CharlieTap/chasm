package io.github.charlietap.chasm.compiler.backend.analysis.declarations

import io.github.charlietap.chasm.ast.module.Import
import io.github.charlietap.chasm.compiled.format.DefinedTypeIndices
import io.github.charlietap.chasm.compiled.format.FunctionSection
import io.github.charlietap.chasm.compiled.format.GlobalRow
import io.github.charlietap.chasm.compiled.format.GlobalSection
import io.github.charlietap.chasm.compiled.format.HeapTypeEncoder
import io.github.charlietap.chasm.compiled.format.ModuleTableContent
import io.github.charlietap.chasm.compiled.format.NameSection
import io.github.charlietap.chasm.compiled.format.TableRow
import io.github.charlietap.chasm.compiled.format.TypeGroupKey
import io.github.charlietap.chasm.compiled.format.TypeSection
import io.github.charlietap.chasm.compiler.backend.analysis.gc.RttKeys
import io.github.charlietap.chasm.compiler.backend.analysis.gc.StructLanes
import io.github.charlietap.chasm.declarations.ModuleDeclarations
import io.github.charlietap.chasm.type.GlobalType

internal fun moduleTablePlanner(
    declarations: ModuleDeclarations,
    keys: RttKeys,
    lanes: StructLanes,
    referenced: ReferencedSegments,
): ModuleTablePlanner {

    val importedGlobalCount = declarations.imports.count { import -> import.descriptor is Import.Descriptor.Global }
    val importedMemoryCount = declarations.imports.count { import -> import.descriptor is Import.Descriptor.Memory }
    val values = ValueSourcePlanner(
        numbers = NumberFolder(declarations.globals, importedGlobalCount),
        programs = ProgramPool(HeapTypeEncoder(DefinedTypeIndices(declarations.definedTypes))),
    )
    val payload = PayloadWriter()

    return ModuleTablePlanner(
        declarations = declarations,
        keys = keys,
        lanes = lanes,
        values = values,
        payload = payload,
        memorySteps = MemoryStepPlanner(declarations.memories, importedMemoryCount, values, payload, referenced),
        tableSteps = TableStepPlanner(values, referenced),
        rows = InterfaceRows(declarations),
    )
}

internal class ModuleTablePlanner(
    private val declarations: ModuleDeclarations,
    private val keys: RttKeys,
    private val lanes: StructLanes,
    private val values: ValueSourcePlanner,
    private val payload: PayloadWriter,
    private val memorySteps: MemoryStepPlanner,
    private val tableSteps: TableStepPlanner,
    private val rows: InterfaceRows,
) {

    fun plan(): PlannedModuleTable {

        val tables = declarations.tables.map { table -> TableRow(table.type, values.source(table.initExpression)) }
        val globals = globals()
        val tablePlan = tableSteps.plan(declarations.elementSegments)
        val memoryPlan = memorySteps.plan(declarations.dataSegments)

        val content = ModuleTableContent(
            types = types(),
            imports = rows.imports(),
            exports = rows.exports(),
            functions = FunctionSection(declarations.startFunction?.idx?.toInt(), declarations.functionTypeIndices),
            tables = tables,
            memories = declarations.memories,
            tags = IntArray(declarations.tags.size) { index -> declarations.tags[index].typeIndex },
            globals = globals,
            elements = tablePlan.rows,
            data = memoryPlan.rows,
            tableSteps = tablePlan.steps,
            memorySteps = memoryPlan.steps,
            programs = values.programs(),
            structLanes = lanes.encode(),
            names = names(),
        )

        return PlannedModuleTable(content, payload.toByteArray())
    }

    private fun types(): TypeSection {

        val groupKeys = ArrayList<TypeGroupKey>()
        var first = 0

        while (first < declarations.definedTypes.size) {
            val group = declarations.definedTypes[first].recursiveType
            groupKeys += keys.typeGroupKey(group)
            first += group.subTypes.size
        }

        return TypeSection(declarations.definedTypes, groupKeys)
    }

    private fun globals(): GlobalSection {

        val pool = LinkedHashMap<GlobalType, Int>()
        val rows = declarations.globals.map { global ->
            GlobalRow(pool.getOrPut(global.type) { pool.size }, values.source(global.initExpression))
        }

        return GlobalSection(pool.keys.toList(), rows)
    }

    private fun names(): NameSection {

        val names = declarations.names

        return NameSection(
            moduleName = names.moduleName,
            functionNameIndices = names.functionNameIndices,
            functionNames = names.functionNames.asList(),
            trapNameIndices = names.trapNameIndices,
            trapNames = names.trapNames.asList(),
            localNames = names.exportedLocalNames,
        )
    }
}

internal class PlannedModuleTable(
    val content: ModuleTableContent,
    val payload: ByteArray,
)
