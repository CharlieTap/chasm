package io.github.charlietap.chasm.decoder.decoder.type.aggregate

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import io.github.charlietap.chasm.decoder.decoder.Decoder
import io.github.charlietap.chasm.decoder.decoder.type.value.NUMBER_TYPE_RANGE
import io.github.charlietap.chasm.decoder.decoder.type.value.REFERENCE_TYPE_RANGE
import io.github.charlietap.chasm.decoder.decoder.type.value.VECTOR_TYPE_RANGE
import io.github.charlietap.chasm.decoder.error.TypeDecodeError
import io.github.charlietap.chasm.decoder.fixture.decoderContext
import io.github.charlietap.chasm.decoder.reader.FakeUByteReader
import io.github.charlietap.chasm.decoder.reader.FakeWasmBinaryReader
import io.github.charlietap.chasm.fixture.type.table.i8TypeWord
import io.github.charlietap.chasm.fixture.type.table.typeWord
import io.github.charlietap.chasm.type.table.TypeWord
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.fail

class StorageTypeDecoderTest {

    @Test
    fun `can decode an encoded value type`() {

        val valueTypes = NUMBER_TYPE_RANGE.asSequence() +
            VECTOR_TYPE_RANGE.asSequence() +
            REFERENCE_TYPE_RANGE.asSequence()

        val iter = valueTypes.iterator()
        val peekReader = FakeUByteReader {
            Ok(iter.next().toUByte())
        }
        val reader = FakeWasmBinaryReader(fakePeekReader = { peekReader })
        val context = decoderContext(reader)

        val packedTypeDecoder: Decoder<TypeWord> = { _ ->
            fail("PackedTypeDecoder should not be called in this scenario")
        }

        val expectedValueType = typeWord()
        val valueTypeDecoder: Decoder<TypeWord> = { _context ->
            assertEquals(context, _context)
            Ok(expectedValueType)
        }

        val expectedStorageType = expectedValueType

        val actual = StorageTypeDecoder(context, packedTypeDecoder, valueTypeDecoder)

        assertEquals(Ok(expectedStorageType), actual)
    }

    @Test
    fun `can decode an encoded packed type`() {

        val packedTypes = PACKED_TYPE_RANGE.asSequence()

        val iter = packedTypes.iterator()
        val peekReader = FakeUByteReader {
            Ok(iter.next().toUByte())
        }
        val reader = FakeWasmBinaryReader(fakePeekReader = { peekReader })
        val context = decoderContext(reader)

        val expectedPackedType = i8TypeWord()
        val packedTypeDecoder: Decoder<TypeWord> = { _context ->
            assertEquals(context, _context)
            Ok(expectedPackedType)
        }

        val valueTypeDecoder: Decoder<TypeWord> = { _ ->
            fail("ValueTypeDecoder should not be called in this scenario")
        }

        val expectedStorageType = expectedPackedType

        val actual = StorageTypeDecoder(context, packedTypeDecoder, valueTypeDecoder)

        assertEquals(Ok(expectedStorageType), actual)
    }

    @Test
    fun `throws an InvalidStorageType error when byte is unrecognised`() {

        val byte: UByte = 0x00u

        val peekReader = FakeUByteReader { Ok(byte) }
        val reader = FakeWasmBinaryReader(fakePeekReader = { peekReader })
        val context = decoderContext(reader)

        val actual = StorageTypeDecoder(context)
        assertEquals(Err(TypeDecodeError.InvalidStorageType(byte)), actual)
    }
}
