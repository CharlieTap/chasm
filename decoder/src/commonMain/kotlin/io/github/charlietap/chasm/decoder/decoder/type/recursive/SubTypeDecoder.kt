package io.github.charlietap.chasm.decoder.decoder.type.recursive

import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.ast.module.Index
import io.github.charlietap.chasm.ast.module.toInt
import io.github.charlietap.chasm.decoder.context.ModuleDecoderContext
import io.github.charlietap.chasm.decoder.decoder.Decoder
import io.github.charlietap.chasm.decoder.decoder.section.index.TypeIndexDecoder
import io.github.charlietap.chasm.decoder.decoder.type.composite.CompositeTypeDecoder
import io.github.charlietap.chasm.decoder.decoder.vector.VectorDecoder
import io.github.charlietap.chasm.decoder.error.WasmDecodeError
import io.github.charlietap.chasm.type.table.RecursiveTypeWriter
import io.github.charlietap.chasm.type.table.Rejection
import io.github.charlietap.chasm.type.table.Types

internal fun SubTypeDecoder(
    context: ModuleDecoderContext,
    writer: RecursiveTypeWriter,
): Result<Unit, WasmDecodeError> =
    SubTypeDecoder(
        context = context,
        writer = writer,
        typeIndexDecoder = ::TypeIndexDecoder,
        vectorDecoder = ::VectorDecoder,
        compositeTypeDecoder = ::CompositeTypeDecoder,
    )

internal inline fun SubTypeDecoder(
    context: ModuleDecoderContext,
    writer: RecursiveTypeWriter,
    noinline typeIndexDecoder: Decoder<Index.TypeIndex>,
    crossinline vectorDecoder: VectorDecoder<Index.TypeIndex>,
    crossinline compositeTypeDecoder: CompositeTypeDecoder,
): Result<Unit, WasmDecodeError> = binding {
    val encoded = context.reader
        .peekUByte()

    val superType = when (encoded) {
        OPEN_SUB_TYPE, FINAL_SUB_TYPE -> {
            context.reader.ubyte() // consume byte
            val superTypes = vectorDecoder(context, typeIndexDecoder).bind().vector
            if (superTypes.size > 1) {
                writer.reject(Rejection.TooManySuperTypes)
            }
            superTypes.firstOrNull()?.let { typeIndex -> context.types.id(typeIndex.toInt()) }
        }
        else -> null
    }

    compositeTypeDecoder(context, writer, encoded != OPEN_SUB_TYPE, superType ?: Types.NO_SUPER_TYPE).bind()
}

internal const val OPEN_SUB_TYPE: UByte = 0x50u
internal const val FINAL_SUB_TYPE: UByte = 0x4Fu
