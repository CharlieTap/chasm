package io.github.charlietap.chasm.integration

import kotlinx.coroutines.test.TestResult
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext

fun integrationTest(
    script: String,
    exclusions: Map<String, Set<String>> = EXCLUSIONS,
    block: suspend TestScope.() -> Unit,
): TestResult {
    return runTest {
        withContext(engineContext) {
            engines
                .filterNot { engine -> script in exclusions[engine.name()].orEmpty() }
                .forEach { engine ->
                    block(IntegrationTestScope(engine, script))
                }
        }
    }
}
