package io.github.charlietap.chasm.compiled

import io.github.charlietap.chasm.compiled.code.CompiledFixture
import io.github.charlietap.chasm.compiled.code.fixture
import io.github.charlietap.chasm.embedding.reference.allocateStruct
import io.github.charlietap.chasm.embedding.reference.readStructField
import io.github.charlietap.chasm.embedding.reference.readStructReference
import io.github.charlietap.chasm.embedding.reference.runtimeType
import io.github.charlietap.chasm.embedding.reference.writeStructField
import io.github.charlietap.chasm.embedding.value.NumberValue.F64
import io.github.charlietap.chasm.embedding.value.NumberValue.I32
import io.github.charlietap.chasm.embedding.value.NumberValue.I64
import io.github.charlietap.chasm.embedding.value.ReferenceValue
import io.github.charlietap.chasm.host.HostGcType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ManagedObjectsTest {

    private val fixture = CompiledFixture(fixture("managed_objects"))

    @Test
    fun `a struct returned by an export is the object a later call receives`() {

        val point = point(1, 2)

        fixture.call("keep", point)
        val kept = assertIs<ReferenceValue.Struct>(fixture.call("kept").single())

        assertSame(point.reference, kept.reference)
    }

    @Test
    fun `ref_eq sees one object after a host round trip`() {

        val point = point(1, 2)
        val other = point(1, 2)

        assertEquals(listOf(I32(1)), fixture.call("same", point, point))
        assertEquals(listOf(I32(0)), fixture.call("same", point, other))
    }

    @Test
    fun `a struct field written by the host is read by the guest`() {

        val point = point(1, 2)

        writeStructField(point.reference, 0, 42L)

        assertEquals(listOf(I32(42)), fixture.call("x", point))
    }

    @Test
    fun `an externref is the host's own object`() {

        val value = Any()

        val echoed = assertIs<ReferenceValue.Extern>(fixture.call("echo", ReferenceValue.Extern(value)).single())

        assertSame(value, echoed.value)
    }

    @Test
    fun `a host allocated struct with spilled and packed and wide fields is read by the guest`() {

        val fields = LongArray(WIDE_FIELDS)
        fields[LONG_FIELD] = LONG_BITS
        fields[BYTE_FIELD] = 0x1FFL
        fields[DOUBLE_FIELD] = 2.5.toRawBits()

        val type = runtimeType(fixture.instance, WIDE_TYPE)
        val wide = ReferenceValue.Struct(allocateStruct(fixture.store, type, fields, arrayOfNulls(WIDE_FIELDS)))

        assertEquals(listOf(I64(LONG_BITS)), fixture.call("wide_long", wide))
        assertEquals(listOf(I32(-1)), fixture.call("wide_byte_signed", wide))
        assertEquals(listOf(I32(0xFF)), fixture.call("wide_byte_unsigned", wide))
        assertEquals(listOf(F64(2.5)), fixture.call("wide_double", wide))
    }

    @Test
    fun `a host allocated struct masks packed fields to their width`() {

        val packed = allocateStruct(fixture.store, runtimeType(fixture.instance, 2), longArrayOf(0x1FF, 0x1FFFF, 0, 0), arrayOfNulls(4))
        val value = ReferenceValue.Struct(packed)

        assertEquals(0xFFL, readStructField(packed, 0))
        assertEquals(0xFFFFL, readStructField(packed, 1))
        assertEquals(listOf(I32(-1)), fixture.call("packed_byte_signed", value))
        assertEquals(listOf(I32(0xFF)), fixture.call("packed_byte_unsigned", value))
        assertEquals(listOf(I32(-1)), fixture.call("packed_short_signed", value))
        assertEquals(listOf(I32(0xFFFF)), fixture.call("packed_short_unsigned", value))
    }

    @Test
    fun `a host allocated struct keeps every bit of its 64 bit fields`() {

        val fields = longArrayOf(0, 0, OTHER_LONG_BITS, (-2.75).toRawBits())
        val packed = ReferenceValue.Struct(allocateStruct(fixture.store, runtimeType(fixture.instance, 2), fields, arrayOfNulls(4)))

        assertEquals(listOf(I64(OTHER_LONG_BITS)), fixture.call("packed_long", packed))
        assertEquals(listOf(F64(-2.75)), fixture.call("packed_double", packed))
    }

    @Test
    fun `a host allocated struct with spilled references is read the same by the guest and the host`() {

        val points = List(24) { index -> point(index, index).reference }
        val references = allocateStruct(fixture.store, runtimeType(fixture.instance, 3), LongArray(24), points.toTypedArray())
        val value = ReferenceValue.Struct(references)
        val spilled = references.javaClass.getField(SPILLED_REFERENCES).get(references) as Array<*>

        assertTrue(spilled.isNotEmpty())
        assertSame(points.first(), assertIs<ReferenceValue.Struct>(fixture.call("first_reference", value).single()).reference)
        assertSame(points.last(), assertIs<ReferenceValue.Struct>(fixture.call("last_reference", value).single()).reference)
        points.forEachIndexed { index, point ->
            assertSame(point, readStructReference(references, index), "field $index")
        }
    }

    @Test
    fun `a guest allocated struct with spilled and packed and wide fields is read and written by the host`() {

        val wide = assertIs<ReferenceValue.Struct>(fixture.call("make_wide", I64(LONG_BITS), I32(0x1AB), F64(1.5)).single())

        assertEquals(LONG_BITS, readStructField(wide.reference, LONG_FIELD))
        assertEquals(0xABL, readStructField(wide.reference, BYTE_FIELD))
        assertEquals(1.5.toRawBits(), readStructField(wide.reference, DOUBLE_FIELD))

        writeStructField(wide.reference, LONG_FIELD, OTHER_LONG_BITS)
        writeStructField(wide.reference, DOUBLE_FIELD, 3.25.toRawBits())

        assertEquals(listOf(I64(OTHER_LONG_BITS)), fixture.call("wide_long", wide))
        assertEquals(listOf(F64(3.25)), fixture.call("wide_double", wide))
    }

    @Test
    fun `default allocation creates spill arrays of exact length`() {

        val wide = assertIs<ReferenceValue.Struct>(fixture.call("make_default_wide").single()).reference
        val spilledInts = wide.javaClass.getField(SPILLED_INTS).get(wide) as IntArray
        val spilledReferences = wide.javaClass.getField(SPILLED_REFERENCES).get(wide) as Array<*>

        assertEquals(SPILLED_INT_LANES, spilledInts.size)
        assertEquals(1, spilledReferences.size)
        assertEquals(0L, readStructField(wide, LONG_FIELD))
    }

    @Test
    fun `a host allocation of a type the store does not hold names the type`() {

        val negative = assertFailsWith<IllegalArgumentException> { allocateStruct(fixture.store, HostGcType(-1), LongArray(2), arrayOfNulls(2)) }
        val unknown = assertFailsWith<IllegalArgumentException> { allocateStruct(fixture.store, HostGcType(1_000_000), LongArray(2), arrayOfNulls(2)) }

        assertEquals("type -1 is not a type of this store", negative.message)
        assertEquals("type 1000000 is not a type of this store", unknown.message)
    }

    private fun point(
        x: Int,
        y: Int,
    ): ReferenceValue.Struct {
        return assertIs<ReferenceValue.Struct>(fixture.call("make_point", I32(x), I32(y)).single())
    }

    private companion object {
        const val WIDE_TYPE = 1
        const val WIDE_FIELDS = 26
        const val LONG_FIELD = 22
        const val BYTE_FIELD = 23
        const val DOUBLE_FIELD = 24
        const val LONG_BITS = 0x1122_3344_5566_7788L
        const val OTHER_LONG_BITS = -0x0102_0304_0506_0708L
        const val SPILLED_INT_LANES = 4
        const val SPILLED_INTS = "spilledInts"
        const val SPILLED_REFERENCES = "spilledReferences"
    }
}
