package io.github.charlietap.chasm.decoder.decoder.section.global

import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.ast.instruction.Expression
import io.github.charlietap.chasm.ast.module.Global
import io.github.charlietap.chasm.ast.module.Import
import io.github.charlietap.chasm.ast.module.Index
import io.github.charlietap.chasm.decoder.context.ModuleDecoderContext
import io.github.charlietap.chasm.decoder.decoder.Decoder
import io.github.charlietap.chasm.decoder.decoder.instruction.ExpressionDecoder
import io.github.charlietap.chasm.decoder.decoder.type.global.GlobalTypeDecoder
import io.github.charlietap.chasm.decoder.error.WasmDecodeError
import io.github.charlietap.chasm.type.table.TypeWord

internal fun GlobalDecoder(
    context: ModuleDecoderContext,
): Result<Global, WasmDecodeError> = GlobalDecoder(
    context = context,
    globalTypeDecoder = ::GlobalTypeDecoder,
    expressionDecoder = ::ExpressionDecoder,
)

internal fun GlobalDecoder(
    context: ModuleDecoderContext,
    globalTypeDecoder: Decoder<TypeWord>,
    expressionDecoder: Decoder<Expression>,
): Result<Global, WasmDecodeError> = binding {

    val type = globalTypeDecoder(context).bind()
    val expression = expressionDecoder(context).bind()

    val globalImportCount = context.imports.count { it.descriptor is Import.Descriptor.Global }
    val index = globalImportCount + context.index
    val globalIndex = Index.GlobalIndex(index.toUInt())

    Global(globalIndex, type, expression)
}
