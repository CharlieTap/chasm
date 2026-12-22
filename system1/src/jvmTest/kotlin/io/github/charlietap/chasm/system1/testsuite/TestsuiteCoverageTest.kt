package io.github.charlietap.chasm.system1.testsuite

import io.github.charlietap.chasm.system1.fixture.environmentVariable
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class TestsuiteCoverageTest {

    @Test
    fun `every program of the suite has a test`() {

        val programs = File(checkNotNull(environmentVariable("WASI_TESTSUITE")), "tests")
            .walk()
            .filter { file -> file.extension == "wasm" && "testsuite" in file.path.split("/") && "wasm32-wasip3" !in file.path }
            .map { file -> file.nameWithoutExtension }
            .toSortedSet()

        val tests = listOf(RustTestsuite::class, CTestsuite::class, AssemblyScriptTestsuite::class)
            .flatMap { suite -> suite.java.declaredMethods.toList() }
            .filter { method -> method.isAnnotationPresent(Test::class.java) }
            .map { method -> method.name }
            .toSortedSet()

        assertEquals(programs, tests)
    }
}
