package io.github.charlietap.chasm.decoder.decoder.section.code

import com.github.michaelbull.result.Ok
import io.github.charlietap.chasm.decoder.decoder.CodeBodyDecoder
import io.github.charlietap.chasm.decoder.fixture.decoderContext
import io.github.charlietap.chasm.decoder.reader.FakeUIntReader
import io.github.charlietap.chasm.fixture.type.table.i32TypeWord
import io.github.charlietap.chasm.type.table.TypeWord
import kotlin.test.Test
import kotlin.test.assertEquals

class LocalEntryDecoderTest {

    @Test
    fun `can decode a local`() {

        val valueType = i32TypeWord()

        val count = 117u
        val expected = Ok(LocalEntry(count, valueType))

        val reader = FakeUIntReader {
            Ok(count)
        }
        val context = decoderContext(reader)

        val valueTypeDecoder: CodeBodyDecoder<TypeWord> = {
            Ok(valueType)
        }

        val actual = LocalEntryDecoder(
            context = context,
            valueTypeDecoder = valueTypeDecoder,
        )

        assertEquals(expected, actual)
    }
}
