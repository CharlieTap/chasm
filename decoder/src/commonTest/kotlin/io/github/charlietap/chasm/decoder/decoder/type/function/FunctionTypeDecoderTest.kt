package io.github.charlietap.chasm.decoder.decoder.type.function

import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import io.github.charlietap.chasm.decoder.decoder.Decoder
import io.github.charlietap.chasm.decoder.decoder.type.result.ResultTypeDecoder
import io.github.charlietap.chasm.decoder.error.WasmDecodeError
import io.github.charlietap.chasm.decoder.fixture.assertWasmDecodeError
import io.github.charlietap.chasm.decoder.fixture.decoderContext
import io.github.charlietap.chasm.decoder.fixture.ioError
import io.github.charlietap.chasm.decoder.reader.IOErrorWasmFileReader
import io.github.charlietap.chasm.fixture.type.functionRecursiveType
import io.github.charlietap.chasm.fixture.type.functionType
import io.github.charlietap.chasm.fixture.type.i64ValueType
import io.github.charlietap.chasm.fixture.type.resultType
import io.github.charlietap.chasm.fixture.type.table.i64TypeWord
import io.github.charlietap.chasm.fixture.type.table.types
import io.github.charlietap.chasm.type.table.CompositeKind
import io.github.charlietap.chasm.type.table.TypeCanonicalizer
import io.github.charlietap.chasm.type.table.Types
import kotlin.test.Test
import kotlin.test.assertEquals

class FunctionTypeDecoderTest {

    @Test
    fun `can decode an encoded function type`() {

        val context = decoderContext()

        val counts = sequenceOf(1, 2).iterator()
        val vectorLengthDecoder: Decoder<Int> = { _context ->
            assertEquals(context, _context)
            Ok(counts.next())
        }
        val resultTypeDecoder: ResultTypeDecoder = { _context, writer, count ->
            assertEquals(context, _context)
            repeat(count) {
                writer.put(i64TypeWord())
            }
            Ok(Unit)
        }

        val canonicalizer = TypeCanonicalizer()
        val _ = canonicalizer.recursiveType(1) {
            subType(CompositeKind.Function, final = true, superType = Types.NO_SUPER_TYPE)
            assertEquals(Ok(Unit), FunctionTypeDecoder(context, this, vectorLengthDecoder, resultTypeDecoder))
            endSubType()
        }

        val functionType = functionType(
            params = resultType(listOf(i64ValueType())),
            results = resultType(listOf(i64ValueType(), i64ValueType())),
        )
        val expected = types(listOf(functionRecursiveType(functionType)))

        assertEquals(expected, canonicalizer.types)
    }

    @Test
    fun `can catch io exceptions from the wasm file reader`() {
        val expected = ioError()
        val reader = IOErrorWasmFileReader(expected)
        val context = decoderContext(reader)

        assertWasmDecodeError(expected) {
            var actual: Result<Unit, WasmDecodeError> = Ok(Unit)
            val _ = TypeCanonicalizer().recursiveType(1) {
                actual = FunctionTypeDecoder(context, this)
            }
            actual
        }
    }
}
