package io.github.charlietap.chasm.decoder.decoder.type.composite

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.decoder.context.ModuleDecoderContext
import io.github.charlietap.chasm.decoder.decoder.TypeDecoder
import io.github.charlietap.chasm.decoder.decoder.type.aggregate.ArrayTypeDecoder
import io.github.charlietap.chasm.decoder.decoder.type.aggregate.StructTypeDecoder
import io.github.charlietap.chasm.decoder.decoder.type.function.FunctionTypeDecoder
import io.github.charlietap.chasm.decoder.error.TypeDecodeError
import io.github.charlietap.chasm.decoder.error.WasmDecodeError
import io.github.charlietap.chasm.type.table.CompositeKind
import io.github.charlietap.chasm.type.table.RecursiveTypeWriter

internal typealias CompositeTypeDecoder =
    (ModuleDecoderContext, RecursiveTypeWriter, Boolean, Int) -> Result<Unit, WasmDecodeError>

internal fun CompositeTypeDecoder(
    context: ModuleDecoderContext,
    writer: RecursiveTypeWriter,
    final: Boolean,
    superType: Int,
): Result<Unit, WasmDecodeError> =
    CompositeTypeDecoder(
        context = context,
        writer = writer,
        final = final,
        superType = superType,
        functionTypeDecoder = ::FunctionTypeDecoder,
        structTypeDecoder = ::StructTypeDecoder,
        arrayTypeDecoder = ::ArrayTypeDecoder,
    )

internal inline fun CompositeTypeDecoder(
    context: ModuleDecoderContext,
    writer: RecursiveTypeWriter,
    final: Boolean,
    superType: Int,
    crossinline functionTypeDecoder: TypeDecoder,
    crossinline structTypeDecoder: TypeDecoder,
    crossinline arrayTypeDecoder: TypeDecoder,
): Result<Unit, WasmDecodeError> = binding {
    when (val compositeTypeByte = context.reader.ubyte()) {
        ARRAY_COMPOSITE_TYPE -> {
            writer.subType(CompositeKind.Array, final, superType) {
                arrayTypeDecoder(context, this).bind()
            }
        }
        STRUCT_COMPOSITE_TYPE -> {
            writer.subType(CompositeKind.Struct, final, superType) {
                structTypeDecoder(context, this).bind()
            }
        }
        FUNCTION_COMPOSITE_TYPE -> {
            writer.subType(CompositeKind.Function, final, superType) {
                functionTypeDecoder(context, this).bind()
            }
        }
        else -> Err(TypeDecodeError.InvalidCompositeType(compositeTypeByte)).bind<Unit>()
    }
}

internal const val ARRAY_COMPOSITE_TYPE: UByte = 0x5Eu
internal const val STRUCT_COMPOSITE_TYPE: UByte = 0x5Fu
internal const val FUNCTION_COMPOSITE_TYPE: UByte = 0x60u
