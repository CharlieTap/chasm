package io.github.charlietap.chasm.integration.test

import io.github.charlietap.chasm.embedding.shapes.Import
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.tag
import io.github.charlietap.chasm.embedding.value.NumberValue
import io.github.charlietap.chasm.integration.integrationTest
import io.github.charlietap.chasm.integration.runner
import io.github.charlietap.chasm.type.FunctionType
import io.github.charlietap.chasm.type.NumberType
import io.github.charlietap.chasm.type.ResultType
import io.github.charlietap.chasm.type.TagType
import io.github.charlietap.chasm.type.ValueType
import io.github.charlietap.chasm.type.ext.definedType
import kotlin.test.Test
import kotlin.test.assertEquals

class LocalCatchTest {

    @Test
    fun `a throw caught by tag in its own function reaches the handler with its payload`() = integrationTest(LOCAL) {

        val runner = runner()

        assertEquals(listOf(NumberValue.I32(16)), runner.invoke("by_tag", listOf(NumberValue.I32(5))).expect("by_tag"), engine.name())
        assertEquals(listOf(NumberValue.I32(25)), runner.invoke("outer_by_tag", listOf(NumberValue.I32(5))).expect("outer_by_tag"), engine.name())
    }

    @Test
    fun `a throw caught by a catch all in its own function keeps the locals around it`() = integrationTest(LOCAL) {

        val runner = runner()

        assertEquals(listOf(NumberValue.I32(15)), runner.invoke("by_catch_all", listOf(NumberValue.I32(5))).expect("by_catch_all"), engine.name())
    }

    @Test
    fun `a throw caught by a catch ref in its own function delivers the payload and the reference`() = integrationTest(LOCAL) {

        val runner = runner()

        assertEquals(listOf(NumberValue.I32(8)), runner.invoke("by_catch_ref", listOf(NumberValue.I32(5))).expect("by_catch_ref"), engine.name())
    }

    @Test
    fun `two imported tags bound to one tag are caught by the earlier handler`() = integrationTest(ALIASED) {

        val runner = runner { store ->
            val shared = tag(store, TagType(TagType.Attribute.Exception, FunctionType(ResultType(listOf(I32)), ResultType(emptyList())).definedType()))
            listOf(Import("env", "first", shared), Import("env", "second", shared))
        }

        assertEquals(listOf(NumberValue.I32(1005)), runner.invoke("aliased", listOf(NumberValue.I32(5))).expect("aliased"), engine.name())
    }

    private companion object {
        const val LOCAL = "local_catches"
        const val ALIASED = "aliased_catches"
        val I32 = ValueType.Number(NumberType.I32)
    }
}
