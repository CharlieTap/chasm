package io.github.charlietap.chasm.decoder.decoder.type.aggregate

import com.github.michaelbull.result.Ok
import io.github.charlietap.chasm.decoder.decoder.Decoder
import io.github.charlietap.chasm.decoder.fixture.decoderContext
import io.github.charlietap.chasm.decoder.reader.FakeWasmBinaryReader
import io.github.charlietap.chasm.fixture.type.finalSubType
import io.github.charlietap.chasm.fixture.type.packedStorageType
import io.github.charlietap.chasm.fixture.type.recursiveType
import io.github.charlietap.chasm.fixture.type.structCompositeType
import io.github.charlietap.chasm.fixture.type.structType
import io.github.charlietap.chasm.fixture.type.table.i16TypeWord
import io.github.charlietap.chasm.fixture.type.table.i8TypeWord
import io.github.charlietap.chasm.fixture.type.table.types
import io.github.charlietap.chasm.type.FieldType
import io.github.charlietap.chasm.type.Mutability
import io.github.charlietap.chasm.type.PackedType
import io.github.charlietap.chasm.type.table.CompositeKind
import io.github.charlietap.chasm.type.table.TypeCanonicalizer
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.type.table.Types
import kotlin.test.Test
import kotlin.test.assertEquals

class StructTypeDecoderTest {

    @Test
    fun `can decode an encoded struct type`() {

        val reader = FakeWasmBinaryReader()
        val context = decoderContext(reader)

        val fieldTypes = sequenceOf(i8TypeWord(), i16TypeWord().mutable()).iterator()
        val fieldTypeDecoder: Decoder<TypeWord> = { _context ->
            assertEquals(context, _context)
            Ok(fieldTypes.next())
        }
        val vectorLengthDecoder: Decoder<Int> = { _context ->
            assertEquals(context, _context)
            Ok(2)
        }

        val canonicalizer = TypeCanonicalizer()
        val _ = canonicalizer.recursiveType(1) {
            subType(CompositeKind.Struct, final = true, superType = Types.NO_SUPER_TYPE)
            assertEquals(Ok(Unit), StructTypeDecoder(context, this, fieldTypeDecoder, vectorLengthDecoder))
            endSubType()
        }

        val structType = structType(
            fields = listOf(
                FieldType(packedStorageType(PackedType.I8), Mutability.Const),
                FieldType(packedStorageType(PackedType.I16), Mutability.Var),
            ),
        )
        val expected = types(listOf(recursiveType(listOf(finalSubType(compositeType = structCompositeType(structType))))))

        assertEquals(expected, canonicalizer.types)
    }
}
