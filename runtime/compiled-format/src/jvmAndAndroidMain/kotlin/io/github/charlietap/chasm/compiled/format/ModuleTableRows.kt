package io.github.charlietap.chasm.compiled.format

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.type.DefinedType
import io.github.charlietap.chasm.type.GlobalType
import io.github.charlietap.chasm.type.MemoryType
import io.github.charlietap.chasm.type.ReferenceType
import io.github.charlietap.chasm.type.TableType

@InternalChasmApi
enum class ModuleSection {
    TYPES,
    IMPORTS,
    EXPORTS,
    FUNCTIONS,
    TABLES,
    MEMORIES,
    TAGS,
    GLOBALS,
    ELEMENTS,
    DATA,
    TABLE_STEPS,
    MEMORY_STEPS,
    PROGRAMS,
    STRUCT_LANES,
    NAMES,
}

@InternalChasmApi
data class TypeGroupKey(
    val high: Long,
    val low: Long,
) {

    fun text(): String {
        return high.toULong().toString(16).padStart(16, '0') + low.toULong().toString(16).padStart(16, '0')
    }

    companion object {

        fun memberKey(
            groupKey: String,
            member: Int,
        ): String {
            return "${groupKey}_$member"
        }
    }
}

@InternalChasmApi
class TypeSection(
    val definedTypes: List<DefinedType>,
    val groupKeys: List<TypeGroupKey>,
)

@InternalChasmApi
sealed interface ValueSource {

    data class Bits(
        val bits: Long,
    ) : ValueSource

    data class Function(
        val index: Int,
    ) : ValueSource

    data class Global(
        val index: Int,
    ) : ValueSource

    data class Program(
        val index: Int,
    ) : ValueSource
}

@InternalChasmApi
sealed interface ImportRow {

    val moduleName: String
    val entityName: String

    data class Function(
        override val moduleName: String,
        override val entityName: String,
        val type: Int,
    ) : ImportRow

    data class Table(
        override val moduleName: String,
        override val entityName: String,
        val type: TableType,
    ) : ImportRow

    data class Memory(
        override val moduleName: String,
        override val entityName: String,
        val type: MemoryType,
    ) : ImportRow

    data class Global(
        override val moduleName: String,
        override val entityName: String,
        val type: GlobalType,
    ) : ImportRow

    data class Tag(
        override val moduleName: String,
        override val entityName: String,
        val type: Int,
    ) : ImportRow
}

@InternalChasmApi
sealed interface ExportRow {

    val name: String
    val index: Int

    data class Function(
        override val name: String,
        override val index: Int,
        val type: Int,
        val functionName: String?,
        val localNames: List<String>?,
    ) : ExportRow

    data class Table(
        override val name: String,
        override val index: Int,
        val type: TableType,
    ) : ExportRow

    data class Memory(
        override val name: String,
        override val index: Int,
        val type: MemoryType,
    ) : ExportRow

    data class Global(
        override val name: String,
        override val index: Int,
        val type: GlobalType,
    ) : ExportRow

    data class Tag(
        override val name: String,
        override val index: Int,
        val type: Int,
    ) : ExportRow
}

@InternalChasmApi
class FunctionSection(
    val startFunction: Int?,
    val typeIndices: IntArray,
)

@InternalChasmApi
data class TableRow(
    val type: TableType,
    val initial: ValueSource,
)

@InternalChasmApi
data class GlobalRow(
    val type: Int,
    val initial: ValueSource,
)

@InternalChasmApi
class GlobalSection(
    val types: List<GlobalType>,
    val rows: List<GlobalRow>,
)

@InternalChasmApi
data class ElementRow(
    val segment: Int,
    val type: ReferenceType,
    val items: List<ValueSource>,
)

@InternalChasmApi
data class DataRow(
    val segment: Int,
    val payloadOffset: Long,
    val size: Int,
)

@InternalChasmApi
sealed interface TableStep {

    class FillFunctions(
        val table: Int,
        val offset: ValueSource,
        val functions: IntArray,
    ) : TableStep

    data class CopyElement(
        val table: Int,
        val offset: ValueSource,
        val element: Int,
    ) : TableStep

    data class DropElement(
        val element: Int,
    ) : TableStep
}

@InternalChasmApi
data class MemoryStep(
    val memory: Int,
    val offset: ValueSource,
    val payloadOffset: Long,
    val size: Int,
    val firstRow: Int,
    val rowCount: Int,
)

@InternalChasmApi
class ConstantProgram(
    val opcodes: ByteArray,
    val operands: LongArray,
) {

    override fun equals(other: Any?): Boolean {
        return other is ConstantProgram && opcodes.contentEquals(other.opcodes) && operands.contentEquals(other.operands)
    }

    override fun hashCode(): Int {
        return 31 * opcodes.contentHashCode() + operands.contentHashCode()
    }
}

@InternalChasmApi
class NameSection(
    val moduleName: String?,
    val functionNameIndices: IntArray,
    val functionNames: List<String>,
    val trapNameIndices: IntArray,
    val trapNames: List<String>,
    val localNames: Map<Int, List<String>>,
)

@InternalChasmApi
class ModuleTableContent(
    val types: TypeSection,
    val imports: List<ImportRow>,
    val exports: List<ExportRow>,
    val functions: FunctionSection,
    val tables: List<TableRow>,
    val memories: List<MemoryType>,
    val tags: IntArray,
    val globals: GlobalSection,
    val elements: List<ElementRow>,
    val data: List<DataRow>,
    val tableSteps: List<TableStep>,
    val memorySteps: List<MemoryStep>,
    val programs: List<ConstantProgram>,
    val structLanes: LongArray,
    val names: NameSection,
)

@InternalChasmApi
class ModuleTableHeader(
    val key: Long,
    val tableLength: Int,
    val resourceLength: Long,
)

@InternalChasmApi
class MalformedModuleTableException(
    val reason: String,
) : RuntimeException(reason)
