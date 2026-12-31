package io.github.charlietap.chasm.decoder.decoder.type.aggregate

import com.github.michaelbull.result.Ok
import io.github.charlietap.chasm.decoder.decoder.Decoder
import io.github.charlietap.chasm.decoder.fixture.decoderContext
import io.github.charlietap.chasm.decoder.reader.FakeWasmBinaryReader
import io.github.charlietap.chasm.fixture.type.arrayCompositeType
import io.github.charlietap.chasm.fixture.type.fieldType
import io.github.charlietap.chasm.fixture.type.finalSubType
import io.github.charlietap.chasm.fixture.type.recursiveType
import io.github.charlietap.chasm.fixture.type.table.i8TypeWord
import io.github.charlietap.chasm.fixture.type.table.types
import io.github.charlietap.chasm.type.table.CompositeKind
import io.github.charlietap.chasm.type.table.TypeCanonicalizer
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.type.table.Types
import kotlin.test.Test
import kotlin.test.assertEquals

class ArrayTypeDecoderTest {

    @Test
    fun `can decode an encoded array type`() {

        val reader = FakeWasmBinaryReader()
        val context = decoderContext(reader)

        val fieldType = i8TypeWord().mutable()
        val fieldTypeDecoder: Decoder<TypeWord> = { _context ->
            assertEquals(context, _context)
            Ok(fieldType)
        }

        val canonicalizer = TypeCanonicalizer()
        val _ = canonicalizer.recursiveType(1) {
            subType(CompositeKind.Array, final = true, superType = Types.NO_SUPER_TYPE)
            assertEquals(Ok(Unit), ArrayTypeDecoder(context, this, fieldTypeDecoder))
            endSubType()
        }

        val expected = types(listOf(recursiveType(listOf(finalSubType(compositeType = arrayCompositeType())))))

        assertEquals(expected, canonicalizer.types)
    }
}
