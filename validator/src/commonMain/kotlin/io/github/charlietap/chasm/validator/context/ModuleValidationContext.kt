package io.github.charlietap.chasm.validator.context

import io.github.charlietap.chasm.ast.module.Index
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.ast.module.ModuleTagType
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.type.MemoryType
import io.github.charlietap.chasm.type.table.CanonicalTableType
import io.github.charlietap.chasm.type.table.ModuleTypes
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.validator.type.CanonicalResultType
import io.github.charlietap.chasm.validator.type.InstructionType

internal class ModuleValidationContext private constructor(
    immutableContext: ImmutableModuleValidationContext,
    val elementSegmentContext: ElementSegmentContextImpl,
    val exportContext: ExportContextImpl,
    val expressionContext: ExpressionContextImpl,
    val functionContext: FunctionContextImpl,
    val typeContext: TypeContextImpl,
) : TypeContext by typeContext,
    ElementSegmentContext by elementSegmentContext,
    ExportContext by exportContext,
    ExpressionContext by expressionContext,
    FunctionContext by functionContext,
    RefsContext {

    var immutableContext: ImmutableModuleValidationContext = immutableContext
        private set

    var config: ModuleConfig = immutableContext.config
        private set

    var module: Module = immutableContext.module
        private set

    var types: ModuleTypes = immutableContext.types
        private set

    var functions: IntArray = immutableContext.functions
        private set

    var globals: List<TypeWord> = immutableContext.globals
        private set

    var memories: List<MemoryType> = immutableContext.memories
        private set

    var tables: List<CanonicalTableType> = immutableContext.tables
        private set

    var tags: List<ModuleTagType> = immutableContext.tags
        private set

    var dataCount: UInt = immutableContext.dataCount
        private set

    var elems: List<TypeWord> = immutableContext.elems
        private set

    override var refs: Set<Index.FunctionIndex> = immutableContext.refs
        private set

    var importedGlobalCount: Int = immutableContext.importedGlobalCount
        private set

    var visibleGlobalCount: Int = immutableContext.globals.size

    private var instructionTypes = arrayOfNulls<InstructionType>(types.types.size)

    constructor(
        config: ModuleConfig,
        module: Module,
        elementSegmentContext: ElementSegmentContextImpl = ElementSegmentContextImpl(),
        exportContext: ExportContextImpl = ExportContextImpl(),
        expressionContext: ExpressionContextImpl = ExpressionContextImpl(),
        functionContext: FunctionContextImpl = FunctionContextImpl(),
        typeContext: TypeContextImpl = TypeContextImpl(),
    ) : this(
        immutableContext = ImmutableModuleValidationContext(config, module),
        elementSegmentContext = elementSegmentContext,
        exportContext = exportContext,
        expressionContext = expressionContext,
        functionContext = functionContext,
        typeContext = typeContext,
    )

    internal constructor(immutableContext: ImmutableModuleValidationContext) : this(
        immutableContext = immutableContext,
        elementSegmentContext = ElementSegmentContextImpl(),
        exportContext = ExportContextImpl(),
        expressionContext = ExpressionContextImpl(),
        functionContext = FunctionContextImpl(),
        typeContext = TypeContextImpl(),
    )

    fun reset(
        config: ModuleConfig,
        module: Module,
    ) {
        clearMutableState()
        setImmutableContext(ImmutableModuleValidationContext(config, module))
        visibleGlobalCount = globals.size
    }

    fun clearLocalState() {
        visibleGlobalCount = 0

        clearMutableState()
    }

    private fun setImmutableContext(context: ImmutableModuleValidationContext) {
        immutableContext = context
        config = context.config
        module = context.module
        types = context.types
        instructionTypes = arrayOfNulls(types.types.size)
        functions = context.functions
        globals = context.globals
        memories = context.memories
        tables = context.tables
        tags = context.tags
        dataCount = context.dataCount
        elems = context.elems
        importedGlobalCount = context.importedGlobalCount
        refs = context.refs
    }

    private fun clearMutableState() {
        elementSegmentContext.elementSegmentType = null
        exportContext.exportNames.clear()
        expressionContext.expressionResultType = null
        functionContext.locals.clear()
        functionContext.localChanges.clear()
        functionContext.labels.clear()
        functionContext.result = null
        functionContext.operands.clear()
        typeContext.limitsMaximum = ULong.MAX_VALUE
    }

    fun instructionType(id: Int): InstructionType {

        val existing = instructionTypes[id]
        if (existing != null) {
            return existing
        }

        val table = types.types
        val inputs = IntArray(table.parameterCount(id)) { index -> table.parameter(id, index).bits }
        val outputs = IntArray(table.resultCount(id)) { index -> table.result(id, index).bits }
        val instructionType = InstructionType(CanonicalResultType(inputs), CanonicalResultType(outputs))
        instructionTypes[id] = instructionType

        return instructionType
    }
}
