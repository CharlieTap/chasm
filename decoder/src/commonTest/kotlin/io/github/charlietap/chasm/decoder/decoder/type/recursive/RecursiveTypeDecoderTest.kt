package io.github.charlietap.chasm.decoder.decoder.type.recursive

import com.github.michaelbull.result.Ok
import io.github.charlietap.chasm.decoder.decoder.Decoder
import io.github.charlietap.chasm.decoder.decoder.TypeDecoder
import io.github.charlietap.chasm.decoder.fixture.decoderContext
import io.github.charlietap.chasm.decoder.reader.FakeUByteReader
import io.github.charlietap.chasm.decoder.reader.FakeWasmBinaryReader
import io.github.charlietap.chasm.fixture.type.openSubType
import io.github.charlietap.chasm.fixture.type.recursiveType
import io.github.charlietap.chasm.fixture.type.structCompositeType
import io.github.charlietap.chasm.fixture.type.subType
import io.github.charlietap.chasm.fixture.type.table.moduleTypes
import io.github.charlietap.chasm.type.ConcreteHeapType
import io.github.charlietap.chasm.type.table.CompositeKind
import io.github.charlietap.chasm.type.table.Types
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.fail

class RecursiveTypeDecoderTest {

    @Test
    fun `can decode an encoded recursive type with multiple subtypes`() {

        val prefixByte = MULTIPLE_SUBTYPES_RECURSIVE_TYPE

        val peekReader = FakeUByteReader {
            Ok(prefixByte)
        }
        val reader = FakeWasmBinaryReader(
            fakePeekReader = { peekReader },
            fakeUByteReader = { Ok(prefixByte) },
        )
        val context = decoderContext(reader)

        val superTypes = sequenceOf(Types.NO_SUPER_TYPE, 0).iterator()
        val subTypeDecoder: TypeDecoder = { _context, writer ->
            assertEquals(context, _context)
            writer.subType(CompositeKind.Struct, final = false, superType = superTypes.next()) {}
            Ok(Unit)
        }
        val vectorLengthDecoder: Decoder<Int> = { _context ->
            assertEquals(context, _context)
            Ok(2)
        }
        val subTypes = listOf(
            openSubType(compositeType = structCompositeType()),
            openSubType(listOf(ConcreteHeapType.RecursiveTypeIndex(0)), structCompositeType()),
        )
        val expected = moduleTypes(listOf(recursiveType(subTypes)))
        val actual = RecursiveTypeDecoder(
            context = context,
            subTypeDecoder = subTypeDecoder,
            vectorLengthDecoder = vectorLengthDecoder,
        )

        assertEquals(Ok(0), actual)
        assertEquals(expected, context.types.build())
    }

    @Test
    fun `can decode an encoded non prefixed recursive type`() {

        val peekReader = FakeUByteReader {
            Ok(0x00u)
        }
        val reader = FakeWasmBinaryReader(
            fakePeekReader = { peekReader },
        )
        val context = decoderContext(reader)

        val subTypeDecoder: TypeDecoder = { _context, writer ->
            assertEquals(context, _context)
            writer.subType(CompositeKind.Struct, final = false, superType = Types.NO_SUPER_TYPE) {}
            Ok(Unit)
        }

        val vectorLengthDecoder: Decoder<Int> = { _ ->
            fail("VectorLengthDecoder should not be called in this scenario")
        }

        val expected = moduleTypes(
            listOf(recursiveType(listOf(openSubType(compositeType = structCompositeType())))),
        )
        val actual = RecursiveTypeDecoder(
            context = context,
            subTypeDecoder = subTypeDecoder,
            vectorLengthDecoder = vectorLengthDecoder,
        )

        assertEquals(Ok(0), actual)
        assertEquals(expected, context.types.build())
    }
}
