package io.github.charlietap.chasm.decoder.integration

import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.getError
import com.github.michaelbull.result.map
import io.github.charlietap.chasm.decoder.WasmModuleDecoder
import io.github.charlietap.chasm.fixture.config.moduleConfig
import io.github.charlietap.chasm.type.table.InvalidType
import io.github.charlietap.chasm.type.table.Rejection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class InvalidTypeModuleTest {

    @Test
    fun `a type that is its own super type decodes as invalid`() {

        val module = byteArrayOf(
            0x00,
            0x61,
            0x73,
            0x6D,
            0x01,
            0x00,
            0x00,
            0x00,
            0x01,
            0x06,
            0x01,
            0x50,
            0x01,
            0x00,
            0x5F,
            0x00,
        )

        val actual = WasmModuleDecoder(moduleConfig(), module).map { decoded -> decoded.types.invalid }

        assertEquals(Ok(InvalidType(0, Rejection.SuperTypeNotEarlier)), actual)
    }

    @Test
    fun `a field that leads to a type that is its own super type decodes as invalid`() {

        val module = byteArrayOf(
            0x00,
            0x61,
            0x73,
            0x6D,
            0x01,
            0x00,
            0x00,
            0x00,
            0x01,
            0x1B,
            0x01,
            0x4E,
            0x04,
            0x50,
            0x00,
            0x5F,
            0x01,
            0x64,
            0x03,
            0x00,
            0x50,
            0x01,
            0x00,
            0x5F,
            0x01,
            0x64,
            0x02,
            0x00,
            0x50,
            0x01,
            0x02,
            0x5F,
            0x00,
            0x50,
            0x00,
            0x5F,
            0x00,
        )

        val actual = WasmModuleDecoder(moduleConfig(), module).map { decoded -> decoded.types.invalid }

        assertEquals(Ok(InvalidType(0, Rejection.SuperTypeNotEarlier)), actual)
    }

    @Test
    fun `a type index that does not exist decodes as invalid`() {

        val module = byteArrayOf(
            0x00,
            0x61,
            0x73,
            0x6D,
            0x01,
            0x00,
            0x00,
            0x00,
            0x01,
            0x08,
            0x02,
            0x5F,
            0x00,
            0x5F,
            0x01,
            0x64,
            0x02,
            0x00,
        )

        val actual = WasmModuleDecoder(moduleConfig(), module).map { decoded -> decoded.types.invalid }

        assertEquals(Ok(InvalidType(1, Rejection.UnknownType)), actual)
    }

    @Test
    fun `a recursive type of empty structs needs two bytes for each`() {

        val module = byteArrayOf(
            0x00,
            0x61,
            0x73,
            0x6D,
            0x01,
            0x00,
            0x00,
            0x00,
            0x01,
            0x09,
            0x01,
            0x4E,
            0x03,
            0x5F,
            0x00,
            0x5F,
            0x00,
            0x5F,
            0x00,
        )

        val actual = WasmModuleDecoder(moduleConfig(), module).map { decoded -> decoded.types.count }

        assertEquals(Ok(3), actual)
    }

    @Test
    fun `a recursive type with fewer sub types than it declares is malformed`() {

        val module = byteArrayOf(
            0x00,
            0x61,
            0x73,
            0x6D,
            0x01,
            0x00,
            0x00,
            0x00,
            0x01,
            0x09,
            0x01,
            0x4E,
            0xFF.toByte(),
            0xFF.toByte(),
            0xFF.toByte(),
            0xFF.toByte(),
            0x07,
            0x5F,
            0x00,
        )

        val actual = WasmModuleDecoder(moduleConfig(), module).getError()

        assertNotNull(actual)
    }
}
