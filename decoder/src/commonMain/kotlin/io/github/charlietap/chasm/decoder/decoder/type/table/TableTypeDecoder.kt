package io.github.charlietap.chasm.decoder.decoder.type.table

import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.decoder.context.ModuleDecoderContext
import io.github.charlietap.chasm.decoder.decoder.Decoder
import io.github.charlietap.chasm.decoder.decoder.type.limits.LimitsDecoder
import io.github.charlietap.chasm.decoder.decoder.type.reference.ReferenceTypeDecoder
import io.github.charlietap.chasm.decoder.error.WasmDecodeError
import io.github.charlietap.chasm.type.AddressType
import io.github.charlietap.chasm.type.Limits
import io.github.charlietap.chasm.type.SharedStatus
import io.github.charlietap.chasm.type.table.CanonicalTableType
import io.github.charlietap.chasm.type.table.TypeWord

internal fun TableTypeDecoder(
    context: ModuleDecoderContext,
): Result<CanonicalTableType, WasmDecodeError> = TableTypeDecoder(
    context = context,
    referenceTypeDecoder = ::ReferenceTypeDecoder,
    limitsDecoder = ::LimitsDecoder,
)

internal inline fun TableTypeDecoder(
    context: ModuleDecoderContext,
    crossinline referenceTypeDecoder: Decoder<TypeWord>,
    crossinline limitsDecoder: Decoder<Triple<Limits, SharedStatus, AddressType>>,
): Result<CanonicalTableType, WasmDecodeError> = binding {
    val referenceType = referenceTypeDecoder(context).bind()
    val (limits, _, addressType) = limitsDecoder(context).bind()
    CanonicalTableType(addressType, referenceType, limits)
}
