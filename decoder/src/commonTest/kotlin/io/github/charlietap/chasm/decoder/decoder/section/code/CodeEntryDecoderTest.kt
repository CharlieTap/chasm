package io.github.charlietap.chasm.decoder.decoder.section.code

import com.github.michaelbull.result.Ok
import io.github.charlietap.chasm.ast.instruction.Expression
import io.github.charlietap.chasm.ast.module.Index
import io.github.charlietap.chasm.ast.module.Local
import io.github.charlietap.chasm.decoder.decoder.CodeBodyDecoder
import io.github.charlietap.chasm.decoder.decoder.vector.CodeBodyVectorDecoder
import io.github.charlietap.chasm.decoder.decoder.vector.Vector
import io.github.charlietap.chasm.decoder.fixture.assertWasmDecodeError
import io.github.charlietap.chasm.decoder.fixture.decoderContext
import io.github.charlietap.chasm.decoder.fixture.ioError
import io.github.charlietap.chasm.decoder.reader.BinaryReader
import io.github.charlietap.chasm.decoder.reader.IOErrorWasmFileReader
import io.github.charlietap.chasm.fixture.type.table.i32TypeWord
import io.github.charlietap.chasm.fixture.type.table.i64TypeWord
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.fail

class CodeEntryDecoderTest {

    @Test
    fun `can decode a code entry`() {

        val size = 0u
        val localEntries = listOf(
            LocalEntry(3u, i32TypeWord()),
            LocalEntry(2u, i64TypeWord()),
        )
        val locals = listOf(
            Local(Index.LocalIndex(0u), i32TypeWord()),
            Local(Index.LocalIndex(1u), i32TypeWord()),
            Local(Index.LocalIndex(2u), i32TypeWord()),
            Local(Index.LocalIndex(3u), i64TypeWord()),
            Local(Index.LocalIndex(4u), i64TypeWord()),
        )
        val expression = Expression(emptyList())

        val expected = Ok(CodeEntry(size, locals, expression))

        val reader = BinaryReader(byteArrayOf(0))
        val context = decoderContext(reader)

        val localEntryDecoder: CodeBodyDecoder<LocalEntry> = { _ ->
            fail("Local decoder shouldn't be called directly")
        }

        val expressionDecoder: CodeBodyDecoder<Expression> = { _ ->
            Ok(expression)
        }

        val vectorDecoder: CodeBodyVectorDecoder<LocalEntry> = { _, _ ->
            Ok(Vector(localEntries))
        }

        val actual = CodeEntryDecoder(
            context = context,
            localEntryDecoder = localEntryDecoder,
            expressionDecoder = expressionDecoder,
            vectorDecoder = vectorDecoder,
        )

        assertEquals(expected, actual)
    }

    @Test
    fun `can catch io exceptions from the wasm file reader`() {
        val expected = ioError()
        val reader = IOErrorWasmFileReader(expected)
        val context = decoderContext(reader)

        assertWasmDecodeError(expected) {
            CodeEntryDecoder(context)
        }
    }
}
