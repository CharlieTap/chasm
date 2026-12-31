package io.github.charlietap.chasm.decoder.decoder.type.composite

import com.github.michaelbull.result.Ok
import io.github.charlietap.chasm.decoder.decoder.TypeDecoder
import io.github.charlietap.chasm.decoder.fixture.decoderContext
import io.github.charlietap.chasm.decoder.reader.FakeUByteReader
import io.github.charlietap.chasm.type.table.CompositeKind
import io.github.charlietap.chasm.type.table.TypeCanonicalizer
import io.github.charlietap.chasm.type.table.Types
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.fail

class CompositeTypeDecoderTest {

    @Test
    fun `can decode an encoded composite array type`() {

        val reader = FakeUByteReader { Ok(ARRAY_COMPOSITE_TYPE) }
        val context = decoderContext(reader)

        val canonicalizer = TypeCanonicalizer()
        val arrayTypeDecoder: TypeDecoder = { _context, _ ->
            assertEquals(context, _context)
            Ok(Unit)
        }

        val id = canonicalizer.recursiveType(1) {
            val actual = CompositeTypeDecoder(
                context,
                this,
                false,
                Types.NO_SUPER_TYPE,
                functionTypeDecoder(),
                structTypeDecoder(),
                arrayTypeDecoder,
            )
            assertEquals(Ok(Unit), actual)
            endSubType()
        }

        assertEquals(CompositeKind.Array, canonicalizer.types.compositeKind(id))
    }

    @Test
    fun `can decode an encoded composite function type`() {

        val reader = FakeUByteReader { Ok(FUNCTION_COMPOSITE_TYPE) }
        val context = decoderContext(reader)

        val canonicalizer = TypeCanonicalizer()
        val functionTypeDecoder: TypeDecoder = { _context, _ ->
            assertEquals(context, _context)
            Ok(Unit)
        }

        val id = canonicalizer.recursiveType(1) {
            val actual = CompositeTypeDecoder(
                context,
                this,
                false,
                Types.NO_SUPER_TYPE,
                functionTypeDecoder,
                structTypeDecoder(),
                arrayTypeDecoder(),
            )
            assertEquals(Ok(Unit), actual)
            endSubType()
        }

        assertEquals(CompositeKind.Function, canonicalizer.types.compositeKind(id))
    }

    @Test
    fun `can decode an encoded composite struct type`() {

        val reader = FakeUByteReader { Ok(STRUCT_COMPOSITE_TYPE) }
        val context = decoderContext(reader)

        val canonicalizer = TypeCanonicalizer()
        val structTypeDecoder: TypeDecoder = { _context, _ ->
            assertEquals(context, _context)
            Ok(Unit)
        }

        val id = canonicalizer.recursiveType(1) {
            val actual = CompositeTypeDecoder(
                context,
                this,
                false,
                Types.NO_SUPER_TYPE,
                functionTypeDecoder(),
                structTypeDecoder,
                arrayTypeDecoder(),
            )
            assertEquals(Ok(Unit), actual)
            endSubType()
        }

        assertEquals(CompositeKind.Struct, canonicalizer.types.compositeKind(id))
    }

    companion object {
        private fun arrayTypeDecoder(): TypeDecoder = { _, _ ->
            fail("ArrayTypeDecoder should not be called in this scenario")
        }

        private fun functionTypeDecoder(): TypeDecoder = { _, _ ->
            fail("FunctionTypeDecoder should not be called in this scenario")
        }

        private fun structTypeDecoder(): TypeDecoder = { _, _ ->
            fail("StructTypeDecoder should not be called in this scenario")
        }
    }
}
