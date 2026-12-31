package io.github.charlietap.chasm.decoder.decoder.type.heap

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import io.github.charlietap.chasm.decoder.error.TypeDecodeError
import io.github.charlietap.chasm.decoder.fixture.decoderContext
import io.github.charlietap.chasm.decoder.reader.FakeUByteReader
import io.github.charlietap.chasm.fixture.type.table.abstractTypeWord
import io.github.charlietap.chasm.type.table.TypeWord
import kotlin.test.Test
import kotlin.test.assertEquals

class AbstractHeapTypeDecoderTest {

    @Test
    fun `can decode an encoded abstract heap type`() {

        val abstractHeapTypes = mapOf(
            HEAP_TYPE_ARRAY to abstractTypeWord(TypeWord.ARRAY),
            HEAP_TYPE_STRUCT to abstractTypeWord(TypeWord.STRUCT),
            HEAP_TYPE_I31 to abstractTypeWord(TypeWord.I31),
            HEAP_TYPE_EQ to abstractTypeWord(TypeWord.EQ),
            HEAP_TYPE_ANY to abstractTypeWord(TypeWord.ANY),
            HEAP_TYPE_EXTERN to abstractTypeWord(TypeWord.EXTERN),
            HEAP_TYPE_FUNC to abstractTypeWord(TypeWord.FUNC),
            HEAP_TYPE_NONE to abstractTypeWord(TypeWord.NONE),
            HEAP_TYPE_NO_EXTERN to abstractTypeWord(TypeWord.NO_EXTERN),
            HEAP_TYPE_NO_FUNC to abstractTypeWord(TypeWord.NO_FUNC),
            HEAP_TYPE_EXCEPTION to abstractTypeWord(TypeWord.EXN),
            HEAP_TYPE_NO_EXCEPTION to abstractTypeWord(TypeWord.NO_EXN),
        )

        var byte: UByte = 0u
        val reader = FakeUByteReader { Ok(byte) }
        val context = decoderContext(reader)

        abstractHeapTypes.forEach { (abstractHeapTypeByte, expectedAbstractHeapType) ->

            byte = abstractHeapTypeByte

            val actual = AbstractHeapTypeDecoder(context)
            assertEquals(Ok(expectedAbstractHeapType), actual)
        }
    }

    @Test
    fun `throws an InvalidHeapType error when byte is unrecognised`() {

        val byte: UByte = 0x00u
        val reader = FakeUByteReader { Ok(byte) }
        val context = decoderContext(reader)

        val actual = AbstractHeapTypeDecoder(context)
        assertEquals(Err(TypeDecodeError.InvalidHeapType(byte)), actual)
    }
}
