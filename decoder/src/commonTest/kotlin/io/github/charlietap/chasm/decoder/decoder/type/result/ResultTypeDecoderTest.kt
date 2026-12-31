package io.github.charlietap.chasm.decoder.decoder.type.result

import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import io.github.charlietap.chasm.decoder.decoder.Decoder
import io.github.charlietap.chasm.decoder.error.WasmDecodeError
import io.github.charlietap.chasm.decoder.fixture.assertWasmDecodeError
import io.github.charlietap.chasm.decoder.fixture.decoderContext
import io.github.charlietap.chasm.decoder.fixture.ioError
import io.github.charlietap.chasm.decoder.reader.IOErrorWasmFileReader
import io.github.charlietap.chasm.fixture.type.functionRecursiveType
import io.github.charlietap.chasm.fixture.type.functionType
import io.github.charlietap.chasm.fixture.type.i32ValueType
import io.github.charlietap.chasm.fixture.type.i64ValueType
import io.github.charlietap.chasm.fixture.type.resultType
import io.github.charlietap.chasm.fixture.type.table.i32TypeWord
import io.github.charlietap.chasm.fixture.type.table.i64TypeWord
import io.github.charlietap.chasm.fixture.type.table.types
import io.github.charlietap.chasm.type.table.CompositeKind
import io.github.charlietap.chasm.type.table.TypeCanonicalizer
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.type.table.Types
import kotlin.test.Test
import kotlin.test.assertEquals

class ResultTypeDecoderTest {

    @Test
    fun `can decode an encoded result type`() {

        val context = decoderContext()

        val valueTypes = sequenceOf(i32TypeWord(), i64TypeWord()).iterator()
        val valueTypeDecoder: Decoder<TypeWord> = { _context ->
            assertEquals(context, _context)
            Ok(valueTypes.next())
        }

        val canonicalizer = TypeCanonicalizer()
        val _ = canonicalizer.recursiveType(1) {
            subType(CompositeKind.Function, final = true, superType = Types.NO_SUPER_TYPE) {
                parameterCount(0)
                assertEquals(Ok(Unit), ResultTypeDecoder(context, this, 2, valueTypeDecoder))
            }
        }

        val functionType = functionType(
            results = resultType(listOf(i32ValueType(), i64ValueType())),
        )
        val expected = types(listOf(functionRecursiveType(functionType)))

        assertEquals(expected, canonicalizer.types)
    }

    @Test
    fun `returns an error when io fails`() {

        val expected = ioError()
        val reader = IOErrorWasmFileReader(expected)
        val context = decoderContext(reader)

        assertWasmDecodeError(expected) {
            var actual: Result<Unit, WasmDecodeError> = Ok(Unit)
            val _ = TypeCanonicalizer().recursiveType(1) {
                actual = ResultTypeDecoder(context, this, 1)
            }
            actual
        }
    }
}
