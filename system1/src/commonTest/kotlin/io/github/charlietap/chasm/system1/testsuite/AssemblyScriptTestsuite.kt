package io.github.charlietap.chasm.system1.testsuite

import io.github.charlietap.chasm.system1.fixture.testsuiteProgram
import kotlin.test.Test

class AssemblyScriptTestsuite {

    @Test
    fun `args_get-multiple-arguments`() = testsuiteProgram("tests/assemblyscript/testsuite/wasm32-wasip1/args_get-multiple-arguments")

    @Test
    fun `args_sizes_get-multiple-arguments`() = testsuiteProgram("tests/assemblyscript/testsuite/wasm32-wasip1/args_sizes_get-multiple-arguments")

    @Test
    fun `args_sizes_get-no-arguments`() = testsuiteProgram("tests/assemblyscript/testsuite/wasm32-wasip1/args_sizes_get-no-arguments")

    @Test
    fun `environ_get-multiple-variables`() = testsuiteProgram("tests/assemblyscript/testsuite/wasm32-wasip1/environ_get-multiple-variables")

    @Test
    fun `environ_sizes_get-multiple-variables`() = testsuiteProgram("tests/assemblyscript/testsuite/wasm32-wasip1/environ_sizes_get-multiple-variables")

    @Test
    fun `environ_sizes_get-no-variables`() = testsuiteProgram("tests/assemblyscript/testsuite/wasm32-wasip1/environ_sizes_get-no-variables")

    @Test
    fun `fd_write-to-invalid-fd`() = testsuiteProgram("tests/assemblyscript/testsuite/wasm32-wasip1/fd_write-to-invalid-fd")

    @Test
    fun `fd_write-to-stdout`() = testsuiteProgram("tests/assemblyscript/testsuite/wasm32-wasip1/fd_write-to-stdout")

    @Test
    fun `proc_exit-failure`() = testsuiteProgram("tests/assemblyscript/testsuite/wasm32-wasip1/proc_exit-failure")

    @Test
    fun `proc_exit-success`() = testsuiteProgram("tests/assemblyscript/testsuite/wasm32-wasip1/proc_exit-success")

    @Test
    fun `random_get-non-zero-length`() = testsuiteProgram("tests/assemblyscript/testsuite/wasm32-wasip1/random_get-non-zero-length")

    @Test
    fun `random_get-zero-length`() = testsuiteProgram("tests/assemblyscript/testsuite/wasm32-wasip1/random_get-zero-length")
}
