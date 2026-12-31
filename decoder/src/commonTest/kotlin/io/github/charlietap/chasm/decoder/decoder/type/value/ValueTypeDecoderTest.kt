package io.github.charlietap.chasm.decoder.decoder.type.value

import com.github.michaelbull.result.Ok
import io.github.charlietap.chasm.decoder.decoder.CodeBodyDecoder
import io.github.charlietap.chasm.decoder.decoder.type.vector.VECTOR_TYPE_128
import io.github.charlietap.chasm.decoder.fixture.decoderContext
import io.github.charlietap.chasm.decoder.reader.FakeUByteReader
import io.github.charlietap.chasm.decoder.reader.FakeWasmBinaryReader
import io.github.charlietap.chasm.fixture.type.table.abstractTypeWord
import io.github.charlietap.chasm.fixture.type.table.i32TypeWord
import io.github.charlietap.chasm.fixture.type.table.v128TypeWord
import io.github.charlietap.chasm.type.table.TypeCode
import io.github.charlietap.chasm.type.table.TypeWord
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.fail

class ValueTypeDecoderTest {

    @Test
    fun `delegates number type decoding to number type decoder`() {

        var byte: UByte = 0u
        val peekReader = FakeUByteReader { Ok(byte) }
        val reader = FakeWasmBinaryReader(fakePeekReader = { peekReader })
        val context = decoderContext(reader)

        val numberTypes = NUMBER_TYPE_RANGE.map(UInt::toUByte)

        val referenceTypeDecoder: CodeBodyDecoder<TypeWord> = { _ ->
            fail("ReferenceTypeDecoder should not be called in this scenario")
        }

        val expectedNumberType = i32TypeWord()
        val expectedValueType = expectedNumberType

        numberTypes.forEach { numberTypeByte ->

            byte = numberTypeByte

            val numberTypeDecoder: CodeBodyDecoder<TypeWord> = { _context ->
                assertEquals(context, _context)

                Ok(expectedNumberType)
            }

            val actual = ValueTypeDecoder(
                context = context,
                numberTypeDecoder = numberTypeDecoder,
                referenceTypeDecoder = referenceTypeDecoder,
            )

            assertEquals(Ok(expectedValueType), actual)
        }
    }

    @Test
    fun `can decode an encoded vector type`() {

        val vectorTypeByte = VECTOR_TYPE_128

        val peekReader = FakeUByteReader { Ok(vectorTypeByte) }
        val reader = FakeWasmBinaryReader(
            fakeUByteReader = { Ok(vectorTypeByte) },
            fakePeekReader = { peekReader },
        )
        val context = decoderContext(reader)

        val numberTypeDecoder: CodeBodyDecoder<TypeWord> = { _ ->
            fail("NumberTypeDecoder should not be called in this scenario")
        }

        val referenceTypeDecoder: CodeBodyDecoder<TypeWord> = { _ ->
            fail("ReferenceTypeDecoder should not be called in this scenario")
        }

        val expectedValueType = v128TypeWord()

        val actual = ValueTypeDecoder(
            context = context,
            numberTypeDecoder = numberTypeDecoder,
            referenceTypeDecoder = referenceTypeDecoder,
        )

        assertEquals(Ok(expectedValueType), actual)
    }

    @Test
    fun `delegates reference type decoding to reference type decoder`() {

        val referenceTypes = REFERENCE_TYPE_RANGE.map(UInt::toUByte)

        val numberTypeDecoder: CodeBodyDecoder<TypeWord> = { _ ->
            fail("NumberTypeDecoder should not be called in this scenario")
        }

        val expectedReferenceType = abstractTypeWord(TypeCode.FUNC, nullable = true)
        val expectedValueType = expectedReferenceType

        var byte: UByte = 0u
        val peekReader = FakeUByteReader { Ok(byte) }
        val reader = FakeWasmBinaryReader(fakePeekReader = { peekReader })
        val context = decoderContext(reader)

        referenceTypes.forEach { referenceTypeByte ->

            byte = referenceTypeByte

            val referenceTypeDecoder: CodeBodyDecoder<TypeWord> = { _context ->
                assertEquals(context, _context)

                Ok(expectedReferenceType)
            }

            val actual = ValueTypeDecoder(
                context = context,
                numberTypeDecoder = numberTypeDecoder,
                referenceTypeDecoder = referenceTypeDecoder,
            )

            assertEquals(Ok(expectedValueType), actual)
        }
    }
}
