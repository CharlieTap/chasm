@file:JvmName("CustomSectionDecoderKt")

package io.github.charlietap.chasm.decoder.decoder.section.custom

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import com.github.michaelbull.result.fold
import io.github.charlietap.chasm.ast.module.NameData
import io.github.charlietap.chasm.ast.module.Uninterpreted
import io.github.charlietap.chasm.ast.value.NameValue
import io.github.charlietap.chasm.decoder.context.ModuleDecoderContext
import io.github.charlietap.chasm.decoder.context.scope.NameScope
import io.github.charlietap.chasm.decoder.context.scope.ScopedDecoder
import io.github.charlietap.chasm.decoder.decoder.Decoder
import io.github.charlietap.chasm.decoder.decoder.ReaderDecoder
import io.github.charlietap.chasm.decoder.decoder.name.NameValueDecoder
import io.github.charlietap.chasm.decoder.error.SectionDecodeError
import io.github.charlietap.chasm.decoder.error.WasmDecodeError
import io.github.charlietap.chasm.decoder.error.WasmDecodeException
import io.github.charlietap.chasm.decoder.ext.trackBytes
import io.github.charlietap.chasm.decoder.reader.BinaryReader
import io.github.charlietap.chasm.decoder.section.CustomSection
import kotlin.jvm.JvmName
import io.github.charlietap.chasm.config.CustomSection as ConfigCustomSection

internal fun CustomSectionDecoder(
    context: ModuleDecoderContext,
): Result<CustomSection, WasmDecodeError> = CustomSectionDecoder(
    context = context,
    nameDataDecoder = ::NameDataDecoder,
    nameScope = ::NameScope,
    nameValueDecoder = ::NameValueDecoder,
)

internal inline fun CustomSectionDecoder(
    context: ModuleDecoderContext,
    crossinline nameDataDecoder: Decoder<NameData>,
    crossinline nameScope: ScopedDecoder<UInt, NameData>,
    crossinline nameValueDecoder: ReaderDecoder<NameValue>,
) = binding {

    val (nameValue, bytesConsumed) = context.reader.trackBytes {
        nameValueDecoder(context).bind()
    }
    val payloadSize = context.sectionSize.size - bytesConsumed
    val payload = context.reader.ubytes(payloadSize)
    if (payloadSize != payload.size.toUInt()) {
        Err(SectionDecodeError.SectionSizeMismatch).bind<Unit>()
    }

    val custom = when {
        nameValue.name == NAME_SECTION && ConfigCustomSection.Name in context.config.decodedCustomSections -> {
            val nameContext = ModuleDecoderContext(context.config, BinaryReader(payload.asByteArray()))
            try {
                nameScope(nameContext, payloadSize) { scopedContext ->
                    nameDataDecoder(scopedContext)
                }.fold(
                    success = { nameData -> if (nameContext.reader.exhausted()) nameData else Uninterpreted(nameValue, payload) },
                    failure = { Uninterpreted(nameValue, payload) },
                )
            } catch (_: WasmDecodeException) {
                Uninterpreted(nameValue, payload)
            }
        }
        else -> Uninterpreted(nameValue, payload)
    }

    CustomSection(custom, payload)
}

internal const val NAME_SECTION: String = "name"
