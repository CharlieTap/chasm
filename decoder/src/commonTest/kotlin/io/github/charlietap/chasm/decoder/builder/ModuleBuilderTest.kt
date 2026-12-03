package io.github.charlietap.chasm.decoder.builder

import io.github.charlietap.chasm.ast.module.Version
import io.github.charlietap.chasm.fixture.ast.module.custom
import kotlin.test.Test
import kotlin.test.assertEquals

class ModuleBuilderTest {

    @Test
    fun `the prelude keeps the custom sections it was taken with`() {
        val custom = custom()
        val builder = ModuleBuilder(Version.One)
            .custom(custom)

        val prelude = builder.prelude()
        builder.custom(custom())

        assertEquals(listOf(custom), prelude.customs)
    }
}
