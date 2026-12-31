package io.github.charlietap.chasm.decoder.decoder.type.table

import com.github.michaelbull.result.Ok
import io.github.charlietap.chasm.decoder.decoder.Decoder
import io.github.charlietap.chasm.decoder.fixture.assertWasmDecodeError
import io.github.charlietap.chasm.decoder.fixture.decoderContext
import io.github.charlietap.chasm.decoder.fixture.ioError
import io.github.charlietap.chasm.decoder.reader.FakeUByteReader
import io.github.charlietap.chasm.decoder.reader.IOErrorWasmFileReader
import io.github.charlietap.chasm.fixture.type.addressType
import io.github.charlietap.chasm.fixture.type.limits
import io.github.charlietap.chasm.fixture.type.sharedStatus
import io.github.charlietap.chasm.fixture.type.table.abstractTypeWord
import io.github.charlietap.chasm.fixture.type.table.canonicalTableType
import io.github.charlietap.chasm.type.AddressType
import io.github.charlietap.chasm.type.Limits
import io.github.charlietap.chasm.type.SharedStatus
import io.github.charlietap.chasm.type.table.TypeCode
import io.github.charlietap.chasm.type.table.TypeWord
import kotlin.test.Test
import kotlin.test.assertEquals

class TableTypeDecoderTest {

    @Test
    fun `can decode an encoded table type`() {

        val expectedByte: UByte = 0x70u
        val reader = FakeUByteReader {
            Ok(expectedByte)
        }
        val context = decoderContext(reader)

        val refType = abstractTypeWord(TypeCode.FUNC, nullable = true)
        val referenceTypeDecoder: Decoder<TypeWord> = { _context ->
            assertEquals(context, _context)
            Ok(refType)
        }

        val limits = limits(117u, 121u)
        val status = sharedStatus()
        val addressType = addressType()
        val limitsDecoder: Decoder<Triple<Limits, SharedStatus, AddressType>> = {
            Ok(Triple(limits, status, addressType))
        }

        val expected = Ok(canonicalTableType(addressType, refType, limits))

        val actual = TableTypeDecoder(
            context,
            referenceTypeDecoder,
            limitsDecoder,
        )

        assertEquals(expected, actual)
    }

    @Test
    fun `returns an error when io fails`() {

        val expected = ioError()
        val reader = IOErrorWasmFileReader(expected)
        val context = decoderContext(reader)

        assertWasmDecodeError(expected) {
            TableTypeDecoder(context)
        }
    }
}
