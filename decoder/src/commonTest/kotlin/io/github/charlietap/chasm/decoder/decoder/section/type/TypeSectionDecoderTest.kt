package io.github.charlietap.chasm.decoder.decoder.section.type

import com.github.michaelbull.result.Ok
import io.github.charlietap.chasm.decoder.decoder.Decoder
import io.github.charlietap.chasm.decoder.fixture.decoderContext
import io.github.charlietap.chasm.decoder.section.TypeSection
import io.github.charlietap.chasm.fixture.type.table.types
import io.github.charlietap.chasm.type.table.ModuleTypes
import kotlin.test.Test
import kotlin.test.assertEquals

class TypeSectionDecoderTest {

    @Test
    fun `can decode an encoded type section`() {

        val context = decoderContext()

        val firstTypeIds = sequenceOf(4, 9).iterator()
        val recursiveTypeDecoder: Decoder<Int> = { _context ->
            assertEquals(context, _context)
            val id = firstTypeIds.next()
            _context.types.declare(id)
            Ok(id)
        }
        val vectorLengthDecoder: Decoder<Int> = { _context ->
            assertEquals(context, _context)
            Ok(2)
        }

        val actual = TypeSectionDecoder(context, recursiveTypeDecoder, vectorLengthDecoder)

        val expected = Ok(
            TypeSection(ModuleTypes(types(), intArrayOf(4, 9), null)),
        )

        assertEquals(expected, actual)
    }
}
