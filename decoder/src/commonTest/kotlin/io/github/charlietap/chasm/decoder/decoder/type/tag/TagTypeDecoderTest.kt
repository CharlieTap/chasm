package io.github.charlietap.chasm.decoder.decoder.type.tag

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import io.github.charlietap.chasm.ast.module.Index
import io.github.charlietap.chasm.ast.module.ModuleTagType
import io.github.charlietap.chasm.decoder.context.ModuleTypesBuilder
import io.github.charlietap.chasm.decoder.decoder.Decoder
import io.github.charlietap.chasm.decoder.error.TypeDecodeError
import io.github.charlietap.chasm.decoder.fixture.decoderContext
import io.github.charlietap.chasm.fixture.ast.module.typeIndex
import io.github.charlietap.chasm.fixture.type.attribute
import io.github.charlietap.chasm.type.TagType
import io.github.charlietap.chasm.type.table.CompositeKind
import io.github.charlietap.chasm.type.table.TypeCanonicalizer
import io.github.charlietap.chasm.type.table.Types
import kotlin.test.Test
import kotlin.test.assertEquals

class TagTypeDecoderTest {

    @Test
    fun `can decode an encoded tag type`() {

        val index = typeIndex(0u)
        val types = ModuleTypesBuilder(TypeCanonicalizer())
        types.beginRecursiveType(1)
        val id = types.canonicalizer.recursiveType(1) {
            subType(CompositeKind.Function, final = true, superType = Types.NO_SUPER_TYPE)
            count(0)
            endSubType()
        }
        types.endRecursiveType(id)
        val context = decoderContext(types = types)

        val attribute = attribute()
        val attributeDecoder: Decoder<TagType.Attribute> = { _context ->
            assertEquals(context, _context)
            Ok(attribute)
        }

        val typeIndexDecoder: Decoder<Index.TypeIndex> = {
            Ok(index)
        }

        val expected = Ok(ModuleTagType(attribute, index))

        val actual = TagTypeDecoder(
            context,
            attributeDecoder,
            typeIndexDecoder,
        )

        assertEquals(expected, actual)
    }

    @Test
    fun `rejects a tag whose type index is not defined`() {

        val context = decoderContext()

        val attributeDecoder: Decoder<TagType.Attribute> = {
            Ok(attribute())
        }

        val typeIndexDecoder: Decoder<Index.TypeIndex> = {
            Ok(typeIndex(1u))
        }

        val expected = Err(TypeDecodeError.InvalidTagType)

        val actual = TagTypeDecoder(
            context,
            attributeDecoder,
            typeIndexDecoder,
        )

        assertEquals(expected, actual)
    }
}
