package io.github.charlietap.chasm.decoder.decoder.type.heap

import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import io.github.charlietap.chasm.decoder.context.ModuleTypesBuilder
import io.github.charlietap.chasm.decoder.decoder.CodeBodyDecoder
import io.github.charlietap.chasm.decoder.error.WasmDecodeError
import io.github.charlietap.chasm.decoder.fixture.decoderContext
import io.github.charlietap.chasm.decoder.reader.FakeWasmBinaryReader
import io.github.charlietap.chasm.fixture.type.table.abstractTypeWord
import io.github.charlietap.chasm.fixture.type.table.concreteTypeWord
import io.github.charlietap.chasm.type.table.TypeCode
import io.github.charlietap.chasm.type.table.TypeWord
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.fail

class HeapTypeDecoderTest {

    @Test
    fun `can decode an encoded abstract heap type`() {

        val abstractHeapTypes = ABSTRACT_HEAP_TYPE_RANGE.map(UInt::toUByte)

        val abstractHeapTypeDecoder: CodeBodyDecoder<TypeWord> = { _ ->
            Ok(abstractTypeWord(TypeCode.EXTERN))
        }

        abstractHeapTypes.forEach { abstractHeapTypeByte ->

            val fakeUByteReader: () -> Result<UByte, WasmDecodeError> = {
                Ok(abstractHeapTypeByte)
            }
            val peekReader = FakeWasmBinaryReader(
                fakeUByteReader = fakeUByteReader,
            )

            val reader = FakeWasmBinaryReader(
                fakeUByteReader = fakeUByteReader,
                fakePeekReader = { peekReader },
            )
            val context = decoderContext(reader)

            val actual = HeapTypeDecoder(context, abstractHeapTypeDecoder)
            assertEquals(Ok(abstractTypeWord(TypeCode.EXTERN)), actual)
        }
    }

    @Test
    fun `can decode an encoded concrete heap type`() {

        val concreteHeapTypes = setOf(
            129u,
        ).map(UInt::toUByte)

        val abstractHeapTypeDecoder: CodeBodyDecoder<TypeWord> = { _ ->
            fail("AbstractHeapTypeDecoder should not be called in this scenario")
        }

        concreteHeapTypes.forEach { concreteHeapTypeByte ->

            val fakeUByteReader: () -> Result<UByte, WasmDecodeError> = {
                Ok(concreteHeapTypeByte)
            }

            val expectedTypeIndex = 117u

            val peekReader = FakeWasmBinaryReader(
                fakeUByteReader = fakeUByteReader,
            )
            val reader = FakeWasmBinaryReader(
                fakeUByteReader = fakeUByteReader,
                fakeS33Reader = { Ok(expectedTypeIndex.toLong()) },
                fakePeekReader = { peekReader },
            )
            val types = ModuleTypesBuilder()
            repeat(expectedTypeIndex.toInt() + 1) { typeIndex ->
                types.declare(typeIndex * 2)
            }
            val context = decoderContext(reader, types = types)

            val expected = concreteTypeWord(expectedTypeIndex.toInt() * 2)

            val actual = HeapTypeDecoder(context, abstractHeapTypeDecoder)
            assertEquals(Ok(expected), actual)
        }
    }
}
