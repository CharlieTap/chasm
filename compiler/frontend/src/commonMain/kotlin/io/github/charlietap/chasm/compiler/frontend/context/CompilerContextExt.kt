package io.github.charlietap.chasm.compiler.frontend.context

import io.github.charlietap.chasm.ast.module.Index
import io.github.charlietap.chasm.ast.module.toInt
import io.github.charlietap.chasm.cir.DataIndex
import io.github.charlietap.chasm.cir.ElementIndex
import io.github.charlietap.chasm.cir.FunctionIndex
import io.github.charlietap.chasm.cir.GlobalIndex
import io.github.charlietap.chasm.cir.MemoryIndex
import io.github.charlietap.chasm.cir.TableIndex
import io.github.charlietap.chasm.cir.TagIndex
import io.github.charlietap.chasm.cir.TypeIndex
import io.github.charlietap.chasm.type.table.TypeWord

internal fun CompilerContext.function(
    index: Index.FunctionIndex,
): FunctionIndex = FunctionIndex(index.toInt())

internal fun CompilerContext.isDefined(
    index: Index.FunctionIndex,
): Boolean = index.toInt() >= importedFunctionCount

internal fun CompilerContext.table(
    index: Index.TableIndex,
): TableIndex = TableIndex(index.toInt())

internal fun CompilerContext.tableType(
    index: Index.TableIndex,
): TypeWord = TypeWord(tableTypes[index.toInt()])

internal fun CompilerContext.memory(
    index: Index.MemoryIndex,
): MemoryIndex = MemoryIndex(index.toInt())

internal fun CompilerContext.tag(
    index: Index.TagIndex,
): TagIndex = TagIndex(index.toInt())

internal fun CompilerContext.tagParameterCount(
    index: Index.TagIndex,
): Int = types.parameterCount(tagTypes[index.toInt()])

internal fun CompilerContext.global(
    index: Index.GlobalIndex,
): GlobalIndex = GlobalIndex(index.toInt())

internal fun CompilerContext.globalType(
    index: Index.GlobalIndex,
): TypeWord = TypeWord(globalTypes[index.toInt()]).storage

internal fun CompilerContext.element(
    index: Index.ElementIndex,
): ElementIndex = ElementIndex(index.toInt())

internal fun CompilerContext.data(
    index: Index.DataIndex,
): DataIndex = DataIndex(index.toInt())

internal fun CompilerContext.type(
    index: Index.TypeIndex,
): TypeIndex = TypeIndex(index.toInt())

internal fun CompilerContext.typeId(
    index: Index.TypeIndex,
): Int = moduleTypes.id(index.toInt())

internal fun CompilerContext.arrayElement(
    index: Index.TypeIndex,
): TypeWord = types.field(typeId(index), 0)

internal fun CompilerContext.structField(
    typeIndex: Index.TypeIndex,
    fieldIndex: Index.FieldIndex,
): TypeWord = types.field(typeId(typeIndex), fieldIndex.toInt())
