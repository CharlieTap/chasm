package io.github.charlietap.chasm.decoder

import io.github.charlietap.chasm.decoder.fixture.componentDecoderContext
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.fail

class WasmComponentDecoderTest {

    @Test
    fun `an exception that is not a decode error is thrown rather than returned`() {
        assertFailsWith<IllegalStateException> {
            WasmComponentDecoder(
                context = componentDecoderContext(),
                magicNumberValidator = { throw IllegalStateException() },
                versionDecoder = { fail("Version decoder should not be called in this scenario") },
                layerValidator = { fail("Layer validator should not be called in this scenario") },
                sectionTypeDecoder = { fail("Section type decoder should not be called in this scenario") },
                sectionDecoder = { fail("Section decoder should not be called in this scenario") },
                scope = { _, _, _ -> fail("Scope should not be called in this scenario") },
            )
        }
    }
}
