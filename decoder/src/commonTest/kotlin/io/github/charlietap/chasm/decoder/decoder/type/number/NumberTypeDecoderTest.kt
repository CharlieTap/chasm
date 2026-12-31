package io.github.charlietap.chasm.decoder.decoder.type.number

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import io.github.charlietap.chasm.decoder.error.TypeDecodeError
import io.github.charlietap.chasm.decoder.fixture.decoderContext
import io.github.charlietap.chasm.decoder.reader.FakeUByteReader
import io.github.charlietap.chasm.fixture.type.table.f32TypeWord
import io.github.charlietap.chasm.fixture.type.table.f64TypeWord
import io.github.charlietap.chasm.fixture.type.table.i32TypeWord
import io.github.charlietap.chasm.fixture.type.table.i64TypeWord
import kotlin.test.Test
import kotlin.test.assertEquals

class NumberTypeDecoderTest {

    @Test
    fun `can decode an encoded number type`() {

        val numberTypeMap = mapOf(
            0x7F.toUByte() to Ok(i32TypeWord()),
            0x7E.toUByte() to Ok(i64TypeWord()),
            0x7D.toUByte() to Ok(f32TypeWord()),
            0x7C.toUByte() to Ok(f64TypeWord()),
            0x11.toUByte() to Err(TypeDecodeError.InvalidNumberType(0x11.toUByte())),
        )

        var byte: UByte = 0u
        val reader = FakeUByteReader { Ok(byte) }
        val context = decoderContext(reader)

        numberTypeMap.forEach { (input, expected) ->

            byte = input

            val actual = NumberTypeDecoder(context)
            assertEquals(expected, actual)
        }
    }
}
