package io.github.charlietap.chasm.compiled

import io.github.charlietap.chasm.embedding.engine.Engine
import io.github.charlietap.chasm.embedding.function
import io.github.charlietap.chasm.embedding.instance
import io.github.charlietap.chasm.embedding.shapes.Instance
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.value.ReferenceValue
import io.github.charlietap.chasm.reference.I31Reference
import io.github.charlietap.chasm.reference.StructReference
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotSame
import kotlin.test.assertSame

class ExternIdentityTest {

    private val module = dexModule("extern_identity")
    private val store = store(module)
    private val instance by lazy { instantiate() }

    @Test
    fun hostObjectsComeBackAsTheSameObject() {

        val text = "hello"
        val first = Label("same")
        val second = Label("same")
        val bytes = byteArrayOf(1, 2, 3)

        for (value in listOf<Any>(text, first, second, bytes)) {
            for (name in listOf("identity", "through_any")) {
                assertSame(value, roundTrip(name, value), name)
            }
        }

        assertNotSame(roundTrip("identity", first), roundTrip("identity", second))
    }

    @Test
    fun hostObjectsSurviveGlobalsAndTables() {

        val value = Label("stored")

        call("save", value)
        call("put", value)

        assertSame(value, result("saved"))
        assertSame(value, result("take"))
    }

    @Test
    fun internalisedHostObjectsMatchOnlyAny() {

        val call = function(instance, "casts").unboxed()
        call.writeReference(0, "host")

        call().expect("casts")

        assertEquals(1, call.readI32(0))
    }

    @Test
    fun hostObjectsAreRejectedWhereStructsAreExpected() {

        val call = function(instance, "takes_box").unboxed()
        call.writeReference(0, "not a struct")

        assertFailsWith<IllegalArgumentException> { call() }
    }

    @Test
    fun nullIsRejectedForNonNullableParameters() {

        val nonNullable = function(instance, "takes_box").unboxed()
        val nullable = function(instance, "takes_nullable_box").unboxed()

        nullable().expect("takes_nullable_box")

        assertFailsWith<IllegalArgumentException> { nonNullable() }
        assertEquals(1, nullable.readI32(0))
    }

    @Test
    fun hostBuiltI31ReferencesKeepThirtyOneBits() {

        val unsigned = function(instance, "i31_unsigned").unboxed()
        val same = function(instance, "same_i31").unboxed()
        unsigned.writeReference(0, I31Reference(-1))
        same.writeReference(0, I31Reference(-1))

        unsigned().expect("i31_unsigned")
        same().expect("same_i31")

        assertEquals(0x7FFFFFFF, unsigned.readI32(0))
        assertEquals(1, same.readI32(0))
    }

    @Test
    fun forgedReferenceSubclassesAreRejected() {

        for (name in listOf("takes_box", "takes_eq")) {

            val call = function(instance, name).unboxed()
            call.writeReference(0, Forged())

            assertFailsWith<IllegalArgumentException>(name) { call() }
        }
    }

    @Test
    fun equalHostObjectsStayDistinctThroughTheEmbeddingApi() {

        val first = Label("equal")
        val second = Label("equal")

        val firstBack = boxedIdentity(first)
        val secondBack = boxedIdentity(second)

        assertSame(first, firstBack)
        assertSame(second, secondBack)
    }

    @Test
    fun structsCarryEveryStorageKind() {

        val make = function(instance, "make_all").unboxed()
        val label = Label("field")
        make.writeI32(0, -3)
        make.writeI32(1, 0xFFFE)
        make.writeI32(2, 123_456)
        make.writeI64(3, Long.MIN_VALUE + 7)
        make.writeF32(4, 1.5f)
        make.writeF64(5, 2.25)
        make.writeReference(6, label)

        make().expect("make_all")
        val all = assertIs<StructReference>(make.takeReference(0))

        assertEquals(-3, readWord("read_i8", all).toInt())
        assertEquals(0xFFFE, readWord("read_i16", all).toInt())
        assertEquals(123_456, readWord("read_i32", all).toInt())
        assertEquals(Long.MIN_VALUE + 7, readWord("read_i64", all))
        assertEquals(1.5f, Float.fromBits(readWord("read_f32", all).toInt()))
        assertEquals(2.25, Double.fromBits(readWord("read_f64", all)))
        assertSame(all, readReference("read_self", all))
        assertSame(label, readReference("read_extern", all))
    }

    private fun roundTrip(
        name: String,
        value: Any,
    ): Any? {

        val call = function(instance, name).unboxed()
        call.writeReference(0, value)

        call().expect(name)

        return call.takeReference(0)
    }

    private fun call(
        name: String,
        value: Any,
    ) {

        val call = function(instance, name).unboxed()
        call.writeReference(0, value)

        call().expect(name)
    }

    private fun result(name: String): Any? {

        val call = function(instance, name).unboxed()

        call().expect(name)

        return call.takeReference(0)
    }

    private fun readWord(
        name: String,
        all: StructReference,
    ): Long {

        val call = function(instance, name).unboxed()
        call.writeReference(0, all)

        call().expect(name)

        return call.readI64(0)
    }

    private fun readReference(
        name: String,
        all: StructReference,
    ): Any? {

        val call = function(instance, name).unboxed()
        call.writeReference(0, all)

        call().expect(name)

        return call.takeReference(0)
    }

    private fun boxedIdentity(value: Any): Any {

        val result = function(instance, "identity")(listOf(ReferenceValue.Extern(value))).expect("identity")

        return assertIs<ReferenceValue.Extern>(result.single()).value
    }

    private fun instantiate(): Instance {
        return runBlocking { instance(store, module, emptyList()) }.expect("instance")
    }

    private data class Label(val text: String)

    private class Forged : StructReference() {

        override fun engine(): Engine {
            error("forged references belong to no engine")
        }

        override fun readField(index: Int): Long {
            error("forged references have no fields")
        }

        override fun readFields(
            offset: Int,
            buffer: LongArray,
            bufferOffset: Int,
            count: Int,
        ) {
            error("forged references have no fields")
        }

        override fun readFieldReference(index: Int): Any? {
            error("forged references have no fields")
        }

        override fun writeField(
            index: Int,
            value: Long,
        ) {
            error("forged references have no fields")
        }

        override fun writeFieldReference(
            index: Int,
            value: Any?,
        ) {
            error("forged references have no fields")
        }
    }
}
