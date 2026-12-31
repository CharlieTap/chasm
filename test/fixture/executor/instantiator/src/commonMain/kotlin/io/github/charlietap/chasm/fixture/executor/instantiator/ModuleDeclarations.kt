package io.github.charlietap.chasm.fixture.executor.instantiator

import io.github.charlietap.chasm.ast.module.Export
import io.github.charlietap.chasm.ast.module.Import
import io.github.charlietap.chasm.ast.module.Index
import io.github.charlietap.chasm.ast.module.ModuleTagType
import io.github.charlietap.chasm.declarations.ConstantExpression
import io.github.charlietap.chasm.declarations.ConstantInstruction
import io.github.charlietap.chasm.declarations.DataSegmentDeclaration
import io.github.charlietap.chasm.declarations.ElementSegmentDeclaration
import io.github.charlietap.chasm.declarations.GlobalDeclaration
import io.github.charlietap.chasm.declarations.ModuleDeclarations
import io.github.charlietap.chasm.declarations.ModuleNames
import io.github.charlietap.chasm.declarations.TableDeclaration
import io.github.charlietap.chasm.type.MemoryType
import io.github.charlietap.chasm.type.table.ModuleTypes
import io.github.charlietap.chasm.type.table.TypeCode
import io.github.charlietap.chasm.type.table.TypeWord

fun moduleDeclarations(
    types: ModuleTypes = ModuleTypes.Empty,
    imports: List<Import> = emptyList(),
    functionTypeIndices: IntArray = IntArray(0),
    tables: List<TableDeclaration> = emptyList(),
    memories: List<MemoryType> = emptyList(),
    tags: List<ModuleTagType> = emptyList(),
    globals: List<GlobalDeclaration> = emptyList(),
    exports: List<Export> = emptyList(),
    startFunction: Index.FunctionIndex? = null,
    elementSegments: List<ElementSegmentDeclaration> = emptyList(),
    dataSegments: List<DataSegmentDeclaration> = emptyList(),
    names: ModuleNames = ModuleNames.NONE,
) = ModuleDeclarations(
    types = types,
    imports = imports,
    functionTypeIndices = functionTypeIndices,
    tables = tables,
    memories = memories,
    tags = tags,
    globals = globals,
    exports = exports,
    startFunction = startFunction,
    elementSegments = elementSegments,
    dataSegments = dataSegments,
    names = names,
)

fun constantExpression(
    vararg instructions: ConstantInstruction,
) = ConstantExpression(instructions.toList())

fun elementSegmentDeclaration(
    type: TypeWord = TypeWord.abstract(TypeCode.FUNC, nullable = true),
    initExpressions: List<ConstantExpression> = emptyList(),
    mode: ElementSegmentDeclaration.Mode = ElementSegmentDeclaration.Mode.Passive,
) = ElementSegmentDeclaration(type, initExpressions, mode)

fun dataSegmentDeclaration(
    bytes: ByteArray = ByteArray(0),
    mode: DataSegmentDeclaration.Mode = DataSegmentDeclaration.Mode.Passive,
) = DataSegmentDeclaration(bytes, mode)
