package io.github.charlietap.chasm.compiled.format

import kotlin.test.Test
import kotlin.test.assertEquals

class ModuleTableLayoutTest {

    @Test
    fun `the sections start after the header and eight bytes for every section`() {
        assertEquals(MODULE_TABLE_HEADER_BYTES + 8L * ModuleSection.entries.size, SECTIONS_START)
    }
}
