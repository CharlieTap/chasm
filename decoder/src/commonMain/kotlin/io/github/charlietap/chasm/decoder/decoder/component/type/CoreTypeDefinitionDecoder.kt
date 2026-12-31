package io.github.charlietap.chasm.decoder.decoder.component.type

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.ast.component.CoreTypeDefinition
import io.github.charlietap.chasm.decoder.context.ComponentDecoderContext
import io.github.charlietap.chasm.decoder.decoder.ComponentDecoder
import io.github.charlietap.chasm.decoder.decoder.Decoder
import io.github.charlietap.chasm.decoder.decoder.type.recursive.RecursiveTypeDecoder
import io.github.charlietap.chasm.decoder.error.ComponentTypeDecodeError
import io.github.charlietap.chasm.decoder.error.WasmDecodeError
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.type.table.Types

internal fun CoreTypeDefinitionDecoder(
    context: ComponentDecoderContext,
): Result<CoreTypeDefinition, WasmDecodeError> = CoreTypeDefinitionDecoder(
    context = context,
    recursiveTypeDecoder = ::RecursiveTypeDecoder,
    moduleTypeDecoder = ::CoreModuleTypeDecoder,
)

internal inline fun CoreTypeDefinitionDecoder(
    context: ComponentDecoderContext,
    crossinline recursiveTypeDecoder: Decoder<Int>,
    crossinline moduleTypeDecoder: ComponentDecoder<CoreTypeDefinition.ModuleType>,
): Result<CoreTypeDefinition, WasmDecodeError> = binding {
    when (context.reader.peekUByte()) {
        CORE_MODULE_TYPE -> {
            val moduleType = moduleTypeDecoder(context).bind()
            context.moduleContext.types.declare(TypeWord.UNKNOWN_ID)
            moduleType
        }
        PREFIXED_OPEN_SUBTYPE -> {
            context.reader.ubyte()
            val subtype = context.reader.peekUByte()
            if (subtype != OPEN_SUBTYPE) {
                Err(ComponentTypeDecodeError.InvalidCoreType(subtype)).bind<Unit>()
            }
            definedType(context, recursiveTypeDecoder(context.moduleContext).bind())
        }
        else -> definedType(context, recursiveTypeDecoder(context.moduleContext).bind())
    }
}

private fun definedType(
    context: ComponentDecoderContext,
    id: Int,
): CoreTypeDefinition.DefinedType {

    val rejection = context.moduleContext.types.canonicalizer.rejection

    return when {
        rejection != null -> CoreTypeDefinition.DefinedType.Rejected(rejection)
        id == Types.NO_TYPE -> CoreTypeDefinition.DefinedType.Empty
        else -> CoreTypeDefinition.DefinedType.Canonical(id)
    }
}

private const val PREFIXED_OPEN_SUBTYPE: UByte = 0x00u
private const val OPEN_SUBTYPE: UByte = 0x50u
private const val CORE_MODULE_TYPE: UByte = 0x50u
