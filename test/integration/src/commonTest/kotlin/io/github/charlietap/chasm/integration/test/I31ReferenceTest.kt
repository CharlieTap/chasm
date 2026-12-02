package io.github.charlietap.chasm.integration.test

import io.github.charlietap.chasm.embedding.function
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes.Import
import io.github.charlietap.chasm.embedding.value.ExecutionValue
import io.github.charlietap.chasm.embedding.value.NumberValue
import io.github.charlietap.chasm.fixture.type.functionType
import io.github.charlietap.chasm.fixture.type.refNullReferenceType
import io.github.charlietap.chasm.fixture.type.referenceValueType
import io.github.charlietap.chasm.fixture.type.resultType
import io.github.charlietap.chasm.host.HostFunction
import io.github.charlietap.chasm.host.readReference
import io.github.charlietap.chasm.integration.TestRunner
import io.github.charlietap.chasm.integration.TestScope
import io.github.charlietap.chasm.integration.integrationTest
import io.github.charlietap.chasm.integration.runner
import io.github.charlietap.chasm.type.AbstractHeapType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class I31ReferenceTest {

    @Test
    fun `two i31 references of one value are ref eq`() = integrationTest(FIXTURE) {

        val runner = observingRunner(ArrayList())

        VALUES.forEach { value ->
            assertEquals(NumberValue.I32(1), result(runner, "same", value), "${engine.name()} $value")
        }
    }

    @Test
    fun `values at and beyond the edges of the small value range read back signed and unsigned`() = integrationTest(FIXTURE) {

        val runner = observingRunner(ArrayList())

        VALUES.forEach { value ->
            val signed = (value shl 1) shr 1
            assertEquals(NumberValue.I32(signed), result(runner, "signed", value), "${engine.name()} $value")
            assertEquals(NumberValue.I32(value and I31_MASK), result(runner, "unsigned", value), "${engine.name()} $value")
        }
    }

    @Test
    fun `one value returned from an export twice is equal each time`() = integrationTest(FIXTURE) {

        val runner = observingRunner(ArrayList())

        VALUES.forEach { value ->
            assertEquals(result(runner, "make", value), result(runner, "make", value), "${engine.name()} $value")
        }
    }

    @Test
    fun `one value passed to a host function twice is equal each time`() = integrationTest(FIXTURE) {

        val observed = ArrayList<Any?>()
        val runner = observingRunner(observed)

        VALUES.forEach { value ->
            observed.clear()
            assertIs<ChasmResult.Success<List<ExecutionValue>>>(runner.invoke("observe_twice", listOf(NumberValue.I32(value))))
            assertEquals(2, observed.size, engine.name())
            assertEquals(observed[0], observed[1], "${engine.name()} $value")
        }
    }

    private suspend fun TestScope.observingRunner(observed: MutableList<Any?>): TestRunner {
        return runner { store ->
            val type = functionType(params = resultType(listOf(referenceValueType(refNullReferenceType(AbstractHeapType.I31)))))
            val observe = HostFunction { parameters, _ -> observed += parameters.readReference(0) }
            listOf(Import("env", "observe", function(store, type, observe)))
        }
    }

    private fun result(
        runner: TestRunner,
        function: String,
        argument: Int,
    ): ExecutionValue {
        return assertIs<ChasmResult.Success<List<ExecutionValue>>>(runner.invoke(function, listOf(NumberValue.I32(argument)))).result.single()
    }

    private companion object {
        const val FIXTURE = "i31"
        const val I31_MASK = 0x7FFFFFFF
        val VALUES = listOf(-513, -512, 511, 512, 0x3FFFFFFF, 0x40000000, Int.MIN_VALUE, Int.MIN_VALUE + 1)
    }
}
