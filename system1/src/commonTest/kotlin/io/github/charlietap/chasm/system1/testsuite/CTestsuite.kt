package io.github.charlietap.chasm.system1.testsuite

import io.github.charlietap.chasm.system1.fixture.testsuiteProgram
import kotlin.test.Test

class CTestsuite {

    @Test
    fun `clock_getres-monotonic`() = testsuiteProgram("tests/c/testsuite/wasm32-wasip1/clock_getres-monotonic")

    @Test
    fun `clock_getres-realtime`() = testsuiteProgram("tests/c/testsuite/wasm32-wasip1/clock_getres-realtime")

    @Test
    fun `clock_gettime-monotonic`() = testsuiteProgram("tests/c/testsuite/wasm32-wasip1/clock_gettime-monotonic")

    @Test
    fun `clock_gettime-realtime`() = testsuiteProgram("tests/c/testsuite/wasm32-wasip1/clock_gettime-realtime")

    @Test
    fun `fdopendir-with-access`() = testsuiteProgram("tests/c/testsuite/wasm32-wasip1/fdopendir-with-access")

    @Test
    fun `fopen-with-access`() = testsuiteProgram("tests/c/testsuite/wasm32-wasip1/fopen-with-access")

    @Test
    fun `fopen-with-no-access`() = testsuiteProgram("tests/c/testsuite/wasm32-wasip1/fopen-with-no-access")

    @Test
    fun `lseek`() = testsuiteProgram("tests/c/testsuite/wasm32-wasip1/lseek")

    @Test
    fun `pread-with-access`() = testsuiteProgram("tests/c/testsuite/wasm32-wasip1/pread-with-access")

    @Test
    fun `pwrite-with-access`() = testsuiteProgram("tests/c/testsuite/wasm32-wasip1/pwrite-with-access")

    @Test
    fun `pwrite-with-append`() = testsuiteProgram("tests/c/testsuite/wasm32-wasip1/pwrite-with-append")

    @Test
    fun `sock_shutdown-invalid_fd`() = testsuiteProgram("tests/c/testsuite/wasm32-wasip1/sock_shutdown-invalid_fd")

    @Test
    fun `sock_shutdown-not_sock`() = testsuiteProgram("tests/c/testsuite/wasm32-wasip1/sock_shutdown-not_sock")

    @Test
    fun `stat-dev-ino`() = testsuiteProgram("tests/c/testsuite/wasm32-wasip1/stat-dev-ino")
}
