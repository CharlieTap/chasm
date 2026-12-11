package io.github.charlietap.chasm.decoder.decoder.type.tag

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import io.github.charlietap.chasm.ast.module.Index
import io.github.charlietap.chasm.decoder.decoder.Decoder
import io.github.charlietap.chasm.decoder.error.TypeDecodeError
import io.github.charlietap.chasm.decoder.fixture.decoderContext
import io.github.charlietap.chasm.fixture.ast.module.type
import io.github.charlietap.chasm.fixture.ast.module.typeIndex
import io.github.charlietap.chasm.fixture.type.attribute
import io.github.charlietap.chasm.fixture.type.definedType
import io.github.charlietap.chasm.fixture.type.functionRecursiveType
import io.github.charlietap.chasm.fixture.type.functionType
import io.github.charlietap.chasm.type.TagType
import kotlin.test.Test
import kotlin.test.assertEquals

class TagTypeDecoderTest {

    @Test
    fun `can decode an encoded tag type`() {

        val index = typeIndex(0u)
        val functionType = functionType()
        val functionRecursiveType = functionRecursiveType(
            functionType = functionType,
        )
        val definedType = definedType(functionRecursiveType)
        val context = decoderContext(
            types = mutableListOf(
                type(recursiveType = functionRecursiveType),
            ),
            definedTypes = mutableListOf(
                definedType,
            ),
        )

        val attribute = attribute()
        val attributeDecoder: Decoder<TagType.Attribute> = { _context ->
            assertEquals(context, _context)
            Ok(attribute)
        }

        val typeIndexDecoder: Decoder<Index.TypeIndex> = {
            Ok(index)
        }

        val expected = Ok(TagType(attribute, index.idx.toInt(), functionType))

        val actual = TagTypeDecoder(
            context,
            attributeDecoder,
            typeIndexDecoder,
        )

        assertEquals(expected, actual)
    }

    @Test
    fun `rejects a tag whose type index is not defined`() {

        val context = decoderContext(
            types = mutableListOf(),
            definedTypes = mutableListOf(),
        )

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
