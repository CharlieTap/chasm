package io.github.charlietap.chasm.decoder.context

import io.github.charlietap.chasm.decoder.fixture.componentDecoderContext
import io.github.charlietap.chasm.decoder.reader.FakeWasmBinaryReader
import io.github.charlietap.chasm.fixture.config.componentConfig
import io.github.charlietap.chasm.type.table.TypeWord
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class ComponentDecoderContextTest {

    @Test
    fun `creates the module context with the component module config`() {
        val config = componentConfig()
        val context = componentDecoderContext(config = config)

        val actual = context.moduleContext.config

        val expected = config.moduleConfig
        assertSame(expected, actual)
    }

    @Test
    fun `delegates reader mutation to the reusable module context`() {
        val context = componentDecoderContext()
        val replacement = FakeWasmBinaryReader()

        context.reader = replacement
        val actual = context.moduleContext.reader

        val expected = replacement
        assertSame(expected, actual)
    }

    @Test
    fun `an outer core type keeps its id in the inner scope`() {
        val context = componentDecoderContext()
        context.moduleContext.types.declare(4)
        context.moduleContext.types.declare(9)

        context.beginScope()
        context.declareOuterCoreType(1u, 1)
        context.declareOuterCoreType(0u, 0)
        context.declareOuterCoreType(2u, 0)
        val actual = context.moduleContext.types.build().ids().toList()

        assertEquals(listOf(9, 9, TypeWord.UNKNOWN_ID), actual)
    }

    @Test
    fun `leaving a scope brings back the core types of the outer one`() {
        val context = componentDecoderContext()
        val types = context.moduleContext.types

        context.beginScope()
        context.endScope()

        assertSame(types, context.moduleContext.types)
    }
}
