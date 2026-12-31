package io.github.charlietap.chasm.executor.instantiator.compat

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import io.github.charlietap.chasm.fixture.ast.module.import
import io.github.charlietap.chasm.fixture.ast.module.memoryImportDescriptor
import io.github.charlietap.chasm.fixture.ast.module.tableImportDescriptor
import io.github.charlietap.chasm.fixture.executor.instantiator.moduleDeclarations
import io.github.charlietap.chasm.fixture.type.i64AddressType
import io.github.charlietap.chasm.fixture.type.memoryType
import io.github.charlietap.chasm.fixture.type.table.canonicalTableType
import io.github.charlietap.chasm.runtime.error.InstantiationError
import kotlin.test.Test
import kotlin.test.assertEquals

class CompatibilityCheckerTest {

    @Test
    fun `a module importing a 64 bit table is unsupported`() {

        val module = moduleDeclarations(
            imports = listOf(
                import(
                    descriptor = tableImportDescriptor(
                        type = canonicalTableType(
                            addressType = i64AddressType(),
                        ),
                    ),
                ),
            ),
        )

        val actual = CompatibilityChecker(module)

        assertEquals(Err(InstantiationError.UnsupportedMemory64Module), actual)
    }

    @Test
    fun `a module importing a 64 bit memory is unsupported`() {

        val module = moduleDeclarations(
            imports = listOf(
                import(
                    descriptor = memoryImportDescriptor(
                        type = memoryType(
                            addressType = i64AddressType(),
                        ),
                    ),
                ),
            ),
        )

        val actual = CompatibilityChecker(module)

        assertEquals(Err(InstantiationError.UnsupportedMemory64Module), actual)
    }

    @Test
    fun `a module importing 32 bit tables and memories is supported`() {

        val module = moduleDeclarations(
            imports = listOf(
                import(
                    descriptor = tableImportDescriptor(),
                ),
                import(
                    descriptor = memoryImportDescriptor(),
                ),
            ),
        )

        val actual = CompatibilityChecker(module)

        assertEquals(Ok(Unit), actual)
    }
}
