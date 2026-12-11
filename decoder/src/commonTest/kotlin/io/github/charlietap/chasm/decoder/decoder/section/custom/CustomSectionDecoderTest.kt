package io.github.charlietap.chasm.decoder.decoder.section.custom

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import io.github.charlietap.chasm.ast.module.NameData
import io.github.charlietap.chasm.ast.value.NameValue
import io.github.charlietap.chasm.config.CustomSection
import io.github.charlietap.chasm.decoder.context.scope.NameScope
import io.github.charlietap.chasm.decoder.context.scope.ScopedDecoder
import io.github.charlietap.chasm.decoder.decoder.Decoder
import io.github.charlietap.chasm.decoder.decoder.ReaderDecoder
import io.github.charlietap.chasm.decoder.error.SectionDecodeError
import io.github.charlietap.chasm.decoder.fixture.assertWasmDecodeError
import io.github.charlietap.chasm.decoder.fixture.customSection
import io.github.charlietap.chasm.decoder.fixture.decoderContext
import io.github.charlietap.chasm.decoder.fixture.ioError
import io.github.charlietap.chasm.decoder.fixture.sectionSize
import io.github.charlietap.chasm.decoder.reader.FakeWasmBinaryReader
import io.github.charlietap.chasm.decoder.reader.IOErrorWasmFileReader
import io.github.charlietap.chasm.fixture.ast.module.nameData
import io.github.charlietap.chasm.fixture.ast.module.uninterpreted
import io.github.charlietap.chasm.fixture.ast.value.nameValue
import io.github.charlietap.chasm.fixture.config.moduleConfig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.fail

class CustomSectionDecoderTest {

    @Test
    fun `can decode an encoded custom section`() {

        val sectionSize = sectionSize(14u)
        val nameValue = nameValue("custom")
        val sectionBytes = "section".encodeToByteArray().asUByteArray()
        val custom = uninterpreted(nameValue, sectionBytes)
        val expected = Ok(customSection(custom, sectionBytes))

        val reader = FakeWasmBinaryReader(
            fakeUBytesReader = { bytesRequested ->
                assertEquals(7u, bytesRequested)
                Ok(sectionBytes)
            },
            fakePositionReader = sequenceOf(0u, 7u).iterator()::next,
        )
        val context = decoderContext(
            reader = reader,
            sectionSize = sectionSize,
        )

        val nameDataDecoder: Decoder<NameData> = {
            fail("NameData decoder should not be called in this scenario")
        }
        val nameScope: ScopedDecoder<UInt, NameData> = { _, _, _ ->
            fail("NameScope should not be called in this scenario")
        }
        val nameValueDecoder: ReaderDecoder<NameValue> = {
            Ok(nameValue)
        }
        val actual = CustomSectionDecoder(context, nameDataDecoder, nameScope, nameValueDecoder)

        assertEquals(expected, actual)
    }

    @Test
    fun `can decode a namedata section when config decodes the name section`() {

        val sectionSize = sectionSize(3u)
        val nameValue = nameValue("name")
        val nameData = nameData(emptyList())
        val sectionBytes = ubyteArrayOf()
        val expected = Ok(customSection(nameData, sectionBytes))

        val reader = FakeWasmBinaryReader(
            fakeUBytesReader = { bytesRequested ->
                assertEquals(0u, bytesRequested)
                Ok(sectionBytes)
            },
            fakePositionReader = sequenceOf(0u, 3u).iterator()::next,
        )
        val config = moduleConfig(decodedCustomSections = setOf(CustomSection.Name))
        val context = decoderContext(
            reader = reader,
            config = config,
            sectionSize = sectionSize,
        )

        val nameDataDecoder: Decoder<NameData> = {
            Ok(nameData)
        }
        val nameScope: ScopedDecoder<UInt, NameData> = { scopedContext, _, decoder ->
            decoder(scopedContext)
        }
        val nameValueDecoder: ReaderDecoder<NameValue> = {
            Ok(nameValue)
        }
        val actual = CustomSectionDecoder(context, nameDataDecoder, nameScope, nameValueDecoder)

        assertEquals(expected, actual)
    }

    @Test
    fun `returns uninterpreted when the name data fails to decode`() {

        val nameValue = nameValue("name")
        val sectionBytes = ubyteArrayOf(1u, 2u, 3u, 4u)
        val context = decoderContext(
            reader = FakeWasmBinaryReader(
                fakeUBytesReader = { Ok(sectionBytes) },
                fakePositionReader = sequenceOf(0u, 3u).iterator()::next,
            ),
            config = moduleConfig(decodedCustomSections = setOf(CustomSection.Name)),
            sectionSize = sectionSize(7u),
        )

        val actual = CustomSectionDecoder(
            context = context,
            nameDataDecoder = { Err(SectionDecodeError.SectionSizeMismatch) },
            nameScope = ::NameScope,
            nameValueDecoder = { Ok(nameValue) },
        )

        assertEquals(Ok(customSection(uninterpreted(nameValue, sectionBytes), sectionBytes)), actual)
    }

    @Test
    fun `returns uninterpreted when the name data reads past the section`() {

        val nameValue = nameValue("name")
        val sectionBytes = ubyteArrayOf(1u, 2u, 3u, 4u)
        val context = decoderContext(
            reader = FakeWasmBinaryReader(
                fakeUBytesReader = { Ok(sectionBytes) },
                fakePositionReader = sequenceOf(0u, 3u).iterator()::next,
            ),
            config = moduleConfig(decodedCustomSections = setOf(CustomSection.Name)),
            sectionSize = sectionSize(7u),
        )

        val actual = CustomSectionDecoder(
            context = context,
            nameDataDecoder = { nameContext ->
                nameContext.reader.bytes(5)
                Ok(nameData(emptyList()))
            },
            nameScope = ::NameScope,
            nameValueDecoder = { Ok(nameValue) },
        )

        assertEquals(Ok(customSection(uninterpreted(nameValue, sectionBytes), sectionBytes)), actual)
    }

    @Test
    fun `returns uninterpreted when the name data leaves bytes unread`() {

        val nameValue = nameValue("name")
        val sectionBytes = ubyteArrayOf(1u, 2u, 3u, 4u)
        val context = decoderContext(
            reader = FakeWasmBinaryReader(
                fakeUBytesReader = { Ok(sectionBytes) },
                fakePositionReader = sequenceOf(0u, 3u).iterator()::next,
            ),
            config = moduleConfig(decodedCustomSections = setOf(CustomSection.Name)),
            sectionSize = sectionSize(7u),
        )

        val actual = CustomSectionDecoder(
            context = context,
            nameDataDecoder = { nameContext ->
                nameContext.reader.bytes(3)
                Ok(nameData(emptyList()))
            },
            nameScope = ::NameScope,
            nameValueDecoder = { Ok(nameValue) },
        )

        assertEquals(Ok(customSection(uninterpreted(nameValue, sectionBytes), sectionBytes)), actual)
    }

    @Test
    fun `returns uninterpreted when config does not decode the name section`() {

        val sectionSize = sectionSize(7u)
        val nameValue = nameValue("name")
        val sectionBytes = ubyteArrayOf(1u, 2u, 3u, 4u)
        val custom = uninterpreted(nameValue, sectionBytes)
        val expected = Ok(customSection(custom, sectionBytes))

        val reader = FakeWasmBinaryReader(
            fakeUBytesReader = { bytesRequested ->
                assertEquals(4u, bytesRequested)
                Ok(sectionBytes)
            },
            fakePositionReader = sequenceOf(0u, 3u).iterator()::next,
        )
        val config = moduleConfig(decodedCustomSections = emptySet())
        val context = decoderContext(
            reader = reader,
            config = config,
            sectionSize = sectionSize,
        )

        val nameDataDecoder: Decoder<NameData> = {
            fail("NameData decoder should not be called when the name section is not decoded")
        }
        val nameScope: ScopedDecoder<UInt, NameData> = { _, _, _ ->
            fail("NameScope should not be called when the name section is not decoded")
        }
        val nameValueDecoder: ReaderDecoder<NameValue> = {
            Ok(nameValue)
        }
        val actual = CustomSectionDecoder(context, nameDataDecoder, nameScope, nameValueDecoder)

        assertEquals(expected, actual)
    }

    @Test
    fun `can catch io exceptions from the wasm file reader`() {
        val expected = ioError()
        val reader = IOErrorWasmFileReader(expected)
        val context = decoderContext(reader)

        assertWasmDecodeError(expected) {
            CustomSectionDecoder(context)
        }
    }
}
