package io.github.charlietap.chasm.decoder.decoder.type.global

import com.github.michaelbull.result.Ok
import io.github.charlietap.chasm.decoder.decoder.Decoder
import io.github.charlietap.chasm.decoder.fixture.decoderContext
import io.github.charlietap.chasm.decoder.reader.FakeWasmBinaryReader
import io.github.charlietap.chasm.fixture.type.mutability
import io.github.charlietap.chasm.fixture.type.table.typeWord
import io.github.charlietap.chasm.fixture.type.valueType
import io.github.charlietap.chasm.type.Mutability
import io.github.charlietap.chasm.type.table.TypeWord
import kotlin.test.Test
import kotlin.test.assertEquals

class GlobalTypeDecoderTest {

    @Test
    fun `can decode an encoded global type`() {

        val reader = FakeWasmBinaryReader()
        val context = decoderContext(reader)

        val valueType = typeWord()
        val valueTypeDecoder: Decoder<TypeWord> = { _context ->
            assertEquals(context, _context)
            Ok(valueType)
        }

        val mutability = mutability()
        val mutabilityDecoder: Decoder<Mutability> = { _context ->
            assertEquals(context, _context)
            Ok(mutability)
        }

        val expected = Ok(valueType.mutable())

        val actual = GlobalTypeDecoder(
            context,
            valueTypeDecoder,
            mutabilityDecoder,
        )

        assertEquals(expected, actual)
    }
}
