package io.github.charlietap.chasm.integration

import com.goncalossilva.resources.Resource
import io.github.charlietap.chasm.embedding.error.ModuleError
import io.github.charlietap.chasm.embedding.instance
import io.github.charlietap.chasm.embedding.module
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.store
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertIs

class InvalidTypesTest {

    @Test
    fun `a type that extends itself makes the module invalid`() {
        runTest {

            val result = module(Resource("integration/type_extends_itself.wasm").readBytes())

            assertIs<ModuleError.Invalid>(assertIs<ChasmResult.Error<ModuleError>>(result).error)
        }
    }

    @Test
    fun `an unvalidated module with a type that extends itself does not instantiate`() {
        runTest {

            val module = module(Resource("integration/type_extends_itself.wasm").readBytes(), validate = false).expect("the module decodes")

            val result = instance(store(), module, emptyList())

            assertIs<ChasmResult.Error<*>>(result)
        }
    }

    @Test
    fun `an import of a type that does not exist makes the module invalid`() {
        runTest {

            val result = module(Resource("integration/unknown_type_import.wasm").readBytes())

            assertIs<ModuleError.Invalid>(assertIs<ChasmResult.Error<ModuleError>>(result).error)
        }
    }

    @Test
    fun `a global of a type that does not exist makes the module invalid`() {
        runTest {

            val result = module(Resource("integration/unknown_type_global.wasm").readBytes())

            assertIs<ModuleError.Invalid>(assertIs<ChasmResult.Error<ModuleError>>(result).error)
        }
    }

    @Test
    fun `a table of a type that does not exist makes the module invalid`() {
        runTest {

            val result = module(Resource("integration/unknown_type_table.wasm").readBytes())

            assertIs<ModuleError.Invalid>(assertIs<ChasmResult.Error<ModuleError>>(result).error)
        }
    }

    @Test
    fun `reading a global of a type that does not exist makes the module invalid`() {
        runTest {

            val result = module(Resource("integration/unknown_type_global_read.wasm").readBytes())

            assertIs<ModuleError.Invalid>(assertIs<ChasmResult.Error<ModuleError>>(result).error)
        }
    }
}
