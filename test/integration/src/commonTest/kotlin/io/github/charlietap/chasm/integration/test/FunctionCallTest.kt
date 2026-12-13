package io.github.charlietap.chasm.integration.test

import io.github.charlietap.chasm.embedding.error.TrapReason
import io.github.charlietap.chasm.embedding.exports
import io.github.charlietap.chasm.embedding.function
import io.github.charlietap.chasm.embedding.functionReference
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.value.NumberValue
import io.github.charlietap.chasm.embedding.value.ReferenceValue
import io.github.charlietap.chasm.embedding.value.VectorValue
import io.github.charlietap.chasm.integration.assertTrapped
import io.github.charlietap.chasm.integration.integrationTest
import io.github.charlietap.chasm.integration.runner
import io.github.charlietap.chasm.reference.I31Reference
import io.github.charlietap.chasm.reference.StructReference
import io.github.charlietap.chasm.type.AbstractHeapType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame

class FunctionCallTest {

    @Test
    fun `the list form passes and returns each number type with its sign`() = integrationTest(FIXTURE) {

        val instance = runner().instance().expect("instance")

        assertEquals(ChasmResult.Success(listOf(NumberValue.I32(-7))), function(instance, "identity")(listOf(NumberValue.I32(-7))), engine.name())
        assertEquals(ChasmResult.Success(listOf(NumberValue.I64(-7L))), function(instance, "widen")(listOf(NumberValue.I64(-7L))), engine.name())
        assertEquals(ChasmResult.Success(listOf(NumberValue.F32(-1.5f))), function(instance, "half")(listOf(NumberValue.F32(-3f))), engine.name())
        assertEquals(
            ChasmResult.Success(listOf(NumberValue.F64(7.0))),
            function(instance, "scale")(listOf(NumberValue.I32(2), NumberValue.F64(1.5), NumberValue.I64(4L))),
            engine.name(),
        )
    }

    @Test
    fun `the call object writes and reads each number type with its sign`() = integrationTest(FIXTURE) {

        val instance = runner().instance().expect("instance")
        val identity = function(instance, "identity").unboxed()
        val widen = function(instance, "widen").unboxed()
        val half = function(instance, "half").unboxed()
        val scale = function(instance, "scale").unboxed()

        identity.writeI32(0, -7)
        identity().expect("identity")
        widen.writeI64(0, -7L)
        widen().expect("widen")
        half.writeF32(0, -3f)
        half().expect("half")
        scale.writeI32(0, 2)
        scale.writeF64(1, 1.5)
        scale.writeI64(2, 4L)
        scale().expect("scale")

        assertEquals(-7, identity.readI32(0), engine.name())
        assertEquals(-7L, widen.readI64(0), engine.name())
        assertEquals(-1.5f, half.readF32(0), engine.name())
        assertEquals(7.0, scale.readF64(0), engine.name())
    }

    @Test
    fun `a reference of another type is refused by both calls and the call object can be used again`() = integrationTest(FIXTURE) {

        val instance = runner().instance().expect("instance")
        val pointValue = function(instance, "point_value")
        val point = assertIs<ReferenceValue.Struct>(function(instance, "point")(listOf(NumberValue.I32(3))).expect("point").single(), engine.name())
        val link = assertIs<ReferenceValue.Struct>(function(instance, "link")(listOf(NumberValue.I32(3))).expect("link").single(), engine.name())
        val call = pointValue.unboxed()

        assertFailsWith<IllegalArgumentException>(engine.name()) { pointValue(listOf(link)) }
        assertFailsWith<IllegalArgumentException>(engine.name()) { pointValue(listOf(ReferenceValue.Extern("text"))) }
        assertFailsWith<IllegalArgumentException>(engine.name()) {
            call.writeReference(0, link.reference)
            call()
        }
        assertFailsWith<IllegalArgumentException>(engine.name()) {
            call.writeReference(0, "text")
            call()
        }
        call.writeReference(0, point.reference)
        call().expect("point_value")

        assertEquals(3, call.readI32(0), engine.name())
        assertEquals(ChasmResult.Success(listOf(NumberValue.I32(3))), pointValue(listOf(point)), engine.name())
    }

    @Test
    fun `a reference result comes back as its kind of reference value`() = integrationTest(FIXTURE) {

        val instance = runner().instance().expect("instance")

        assertIs<ReferenceValue.Struct>(function(instance, "point")(listOf(NumberValue.I32(3))).expect("point").single(), engine.name())
        assertIs<ReferenceValue.Struct>(function(instance, "link")(listOf(NumberValue.I32(3))).expect("link").single(), engine.name())
        assertIs<ReferenceValue.Array>(function(instance, "links")(listOf(NumberValue.I32(3))).expect("links").single(), engine.name())
        assertIs<ReferenceValue.Function>(function(instance, "link_maker")(listOf(NumberValue.I32(3))).expect("link_maker").single(), engine.name())
    }

    @Test
    fun `a host object passes through an externref with its identity`() = integrationTest(FIXTURE) {

        val echo = function(runner().instance().expect("instance"), "echo")
        val document = Any()
        val call = echo.unboxed()

        call.writeReference(0, document)
        call().expect("echo")

        assertSame(document, call.takeReference(0), engine.name())
        assertNull(call.takeReference(0), engine.name())
        assertSame(document, assertIs<ReferenceValue.Extern>(echo(listOf(ReferenceValue.Extern(document))).expect("echo").single(), engine.name()).value, engine.name())
    }

    @Test
    fun `a null reference for a parameter that is not nullable throws from both calls`() = integrationTest(FIXTURE) {

        val require = function(runner().instance().expect("instance"), "require")

        assertFailsWith<IllegalArgumentException>(engine.name()) { require(listOf(ReferenceValue.Null(AbstractHeapType.NoExtern))) }
        assertFailsWith<IllegalArgumentException>(engine.name()) { require.unboxed()() }
    }

    @Test
    fun `the list form returns several results in order`() = integrationTest(FIXTURE) {

        val divmod = function(runner().instance().expect("instance"), "divmod")

        assertEquals(
            ChasmResult.Success(listOf(NumberValue.I32(3), NumberValue.I32(2))),
            divmod(listOf(NumberValue.I32(17), NumberValue.I32(5))),
            engine.name(),
        )
    }

    @Test
    fun `the list form with no arguments calls a function with no parameters`() = integrationTest(FIXTURE) {

        val nothing = function(runner().instance().expect("instance"), "nothing")

        assertEquals(ChasmResult.Success(emptyList()), nothing(), engine.name())
    }

    @Test
    fun `the list form refuses the wrong count and the wrong kind of value`() = integrationTest(FIXTURE) {

        val instance = runner().instance().expect("instance")

        assertFailsWith<IllegalArgumentException>(engine.name()) { function(instance, "identity")() }
        assertFailsWith<IllegalArgumentException>(engine.name()) { function(instance, "identity")(listOf(NumberValue.I32(1), NumberValue.I32(2))) }
        assertFailsWith<IllegalArgumentException>(engine.name()) { function(instance, "identity")(listOf(NumberValue.I64(7))) }
        assertFailsWith<IllegalArgumentException>(engine.name()) { function(instance, "identity")(listOf(ReferenceValue.Extern(7))) }
        assertFailsWith<IllegalArgumentException>(engine.name()) { function(instance, "echo")(listOf(NumberValue.I32(7))) }
    }

    @Test
    fun `the list form returns a null reference with the bottom of its declared type`() = integrationTest(FIXTURE) {

        val instance = runner().instance().expect("instance")

        val heapTypes = listOf(
            function(instance, "null_function")(),
            function(instance, "echo")(listOf(ReferenceValue.Null(AbstractHeapType.NoExtern))),
            function(instance, "null_exception")(),
            function(instance, "maybe_point")(listOf(NumberValue.I32(0))),
        ).map { outcome -> assertIs<ReferenceValue.Null>(outcome.expect("null result").single(), engine.name()).heapType }

        assertEquals(
            listOf(AbstractHeapType.NoFunc, AbstractHeapType.NoExtern, AbstractHeapType.NoException, AbstractHeapType.None),
            heapTypes,
            engine.name(),
        )
    }

    @Test
    fun `an externref result holding a guest reference stays an extern`() = integrationTest(FIXTURE) {

        val echo = function(runner().instance().expect("instance"), "echo")

        val results = echo(listOf(ReferenceValue.Extern(I31Reference(3)))).expect("echo")

        assertEquals(I31Reference(3), assertIs<ReferenceValue.Extern>(results.single(), engine.name()).value, engine.name())
    }

    @Test
    fun `the call object returns several results at their indices`() = integrationTest(FIXTURE) {

        val divmod = function(runner().instance().expect("instance"), "divmod").unboxed()

        divmod.writeI32(0, 17)
        divmod.writeI32(1, 5)
        divmod().expect("divmod")

        assertEquals(listOf(3, 2), listOf(divmod.readI32(0), divmod.readI32(1)), engine.name())
    }

    @Test
    fun `two call objects for one function keep their own values`() = integrationTest(FIXTURE) {

        val echo = function(runner().instance().expect("instance"), "echo")
        val first = echo.unboxed()
        val second = echo.unboxed()

        first.writeReference(0, "one")
        second.writeReference(0, "two")
        first().expect("first")
        second().expect("second")

        assertEquals("one", first.takeReference(0), engine.name())
        assertEquals("two", second.takeReference(0), engine.name())
    }

    @Test
    fun `an index outside the slots of a call throws`() = integrationTest(FIXTURE) {

        val identity = function(runner().instance().expect("instance"), "identity").unboxed()

        assertFailsWith<IndexOutOfBoundsException>(engine.name()) { identity.writeI32(1, 7) }
        assertFailsWith<IndexOutOfBoundsException>(engine.name()) { identity.readI32(-1) }
        assertFailsWith<IndexOutOfBoundsException>(engine.name()) { identity.writeReference(0, "text") }
        assertFailsWith<IndexOutOfBoundsException>(engine.name()) { identity.takeReference(0) }
    }

    @Test
    fun `a trap is returned as an error by both calls and the function can be called again`() = integrationTest(FIXTURE) {

        val instance = runner().instance().expect("instance")
        val link = function(instance, "link")
        val call = link.unboxed()

        assertTrapped(TrapReason.UNREACHABLE, link(listOf(NumberValue.I32(0))), engine.name())
        call.writeI32(0, 0)
        assertTrapped(TrapReason.UNREACHABLE, call(), engine.name())
        call.writeI32(0, 3)
        call().expect("link")

        assertIs<StructReference>(call.takeReference(0), engine.name())
        assertIs<ReferenceValue.Struct>(link(listOf(NumberValue.I32(3))).expect("link").single(), engine.name())
    }

    @Test
    fun `a function that uses v128 can be looked up but not called`() = integrationTest(FIXTURE) {

        val vector = function(runner().instance().expect("instance"), "vector")

        assertFailsWith<IllegalArgumentException>(engine.name()) { vector(listOf(VectorValue.V128(ByteArray(16)))) }
        assertFailsWith<IllegalArgumentException>(engine.name()) { vector.unboxed() }
    }

    @Test
    fun `looking up a missing function throws and the exports return null`() = integrationTest(FIXTURE) {

        val instance = runner().instance().expect("instance")

        assertFailsWith<IllegalArgumentException>(engine.name()) { function(instance, "missing") }
        assertNull(exports(instance).function("missing"), engine.name())
    }

    @Test
    fun `looking a function up by name returns the same object and by reference an equal one`() = integrationTest(FIXTURE) {

        val instance = runner().instance().expect("instance")
        val identity = function(instance, "identity")

        assertSame(identity, function(instance, "identity"), engine.name())
        assertSame(identity, exports(instance).function("identity"), engine.name())
        assertEquals(identity, function(instance, functionReference(identity)), engine.name())
    }

    @Test
    fun `a nested call keeps the values of both calls`() = integrationTest(FIXTURE) {

        val identity = function(runner().instance().expect("instance"), "identity")

        val inner = identity(listOf(NumberValue.I32(3))).expect("inner")

        assertEquals(ChasmResult.Success(listOf(NumberValue.I32(3))), identity(inner), engine.name())
    }

    private companion object {
        const val FIXTURE = "function_call"
    }
}
