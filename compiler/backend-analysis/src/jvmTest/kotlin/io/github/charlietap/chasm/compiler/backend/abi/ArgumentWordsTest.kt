package io.github.charlietap.chasm.compiler.backend.abi

import io.github.charlietap.chasm.fixture.type.table.canonicalFunctionType
import io.github.charlietap.chasm.fixture.type.table.f32TypeWord
import io.github.charlietap.chasm.fixture.type.table.f64TypeWord
import io.github.charlietap.chasm.fixture.type.table.i32TypeWord
import io.github.charlietap.chasm.fixture.type.table.i64TypeWord
import io.github.charlietap.chasm.type.table.CanonicalFunctionType
import io.github.charlietap.chasm.type.table.TypeWord
import kotlin.test.Test
import kotlin.test.assertEquals

class ArgumentWordsTest {

    @Test
    fun `argument words match the static parameters after the binding, context and depth`() {
        val parameters = listOf(i32TypeWord(), i64TypeWord(), f32TypeWord(), f64TypeWord())
        val type = function(parameters)

        assertEquals(staticParameters(type, OBJECT_TYPE).drop(3).sumOf(::descriptorWords), argumentWords(type))
        assertEquals(6, argumentWords(type))
    }

    @Test
    fun `a function at the parameter limit passes each argument`() {
        val type = function(List(MAX_PARAMETERS) { i64TypeWord() })

        assertEquals(MAX_PARAMETERS * 2, argumentWords(type))
    }

    @Test
    fun `a function past the parameter limit passes one argument array`() {
        val type = function(List(MAX_PARAMETERS + 1) { i64TypeWord() })

        assertEquals(staticParameters(type, OBJECT_TYPE).drop(3).sumOf(::descriptorWords), argumentWords(type))
        assertEquals(1, argumentWords(type))
    }

    private fun function(parameters: List<TypeWord>): CanonicalFunctionType {
        return canonicalFunctionType(parameters)
    }
}
