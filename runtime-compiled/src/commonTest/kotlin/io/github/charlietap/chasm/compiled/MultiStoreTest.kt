package io.github.charlietap.chasm.compiled

import io.github.charlietap.chasm.compiled.code.CompiledFixture
import io.github.charlietap.chasm.compiled.code.fixture
import io.github.charlietap.chasm.compiled.code.generate
import io.github.charlietap.chasm.embedding.function
import io.github.charlietap.chasm.embedding.instance
import io.github.charlietap.chasm.embedding.reference.allocateStruct
import io.github.charlietap.chasm.embedding.reference.readArrayReference
import io.github.charlietap.chasm.embedding.reference.readStructReference
import io.github.charlietap.chasm.embedding.reference.runtimeType
import io.github.charlietap.chasm.embedding.reference.structType
import io.github.charlietap.chasm.embedding.reference.writeArrayReference
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes.Instance
import io.github.charlietap.chasm.embedding.shapes.Store
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.value.NumberValue.I32
import io.github.charlietap.chasm.embedding.value.ReferenceValue
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotSame
import kotlin.test.assertSame

class MultiStoreTest {

    private val module = generate(fixture("managed_objects")).compiledModule()
    private val firstStore = store(module)
    private val secondStore = store(module)
    private val first = instance(firstStore)
    private val second = instance(secondStore)

    @Test
    fun `one compiled module runs in two live stores`() {

        val firstPoint = point(first, 1, 2)
        val secondPoint = point(second, 3, 4)

        assertNotSame(firstPoint.reference, secondPoint.reference)
        assertEquals(ChasmResult.Success(listOf(I32(1))), function(first, "x")(listOf(firstPoint)))
        assertEquals(ChasmResult.Success(listOf(I32(3))), function(second, "x")(listOf(secondPoint)))
    }

    @Test
    fun `a struct of one store is refused by another store's export`() {

        val point = point(first, 1, 2)

        assertFailsWith<IllegalArgumentException> { function(second, "x")(listOf(point)) }
    }

    @Test
    fun `structType reports each store's own type`() {

        val firstPoint = point(first, 1, 2)
        val secondPoint = point(second, 3, 4)

        assertEquals(runtimeType(first, POINT_TYPE), structType(firstPoint.reference))
        assertEquals(runtimeType(second, POINT_TYPE), structType(secondPoint.reference))
    }

    @Test
    fun `a host allocated struct of one store refuses another store's struct after both stores allocated their own`() {

        val firstPoint = point(first, 1, 2)
        val secondPoint = point(second, 3, 4)
        val firstReferences = arrayOfNulls<Any>(WIDE_FIELDS)
        val secondReferences = arrayOfNulls<Any>(WIDE_FIELDS)
        firstReferences[ANY_FIELD] = firstPoint.reference
        secondReferences[ANY_FIELD] = secondPoint.reference

        val firstWide = allocateStruct(firstStore, runtimeType(first, WIDE_TYPE), LongArray(WIDE_FIELDS), firstReferences)
        val secondWide = allocateStruct(secondStore, runtimeType(second, WIDE_TYPE), LongArray(WIDE_FIELDS), secondReferences)

        assertSame(firstPoint.reference, readStructReference(firstWide, ANY_FIELD))
        assertSame(secondPoint.reference, readStructReference(secondWide, ANY_FIELD))
        assertFailsWith<IllegalArgumentException> {
            allocateStruct(secondStore, runtimeType(second, WIDE_TYPE), LongArray(WIDE_FIELDS), firstReferences)
        }
        assertFailsWith<IllegalArgumentException> {
            allocateStruct(firstStore, runtimeType(first, WIDE_TYPE), LongArray(WIDE_FIELDS), secondReferences)
        }
    }

    @Test
    fun `a reference array of one store refuses another store's struct after both stores wrote their own`() {

        val firstArrays = CompiledFixture(fixture("host_arrays"))
        val secondArrays = CompiledFixture(fixture("host_arrays"))
        val firstPoint = assertIs<ReferenceValue.Struct>(firstArrays.call("point", I32(1)).single()).reference
        val secondPoint = assertIs<ReferenceValue.Struct>(secondArrays.call("point", I32(2)).single()).reference
        val firstPoints = assertIs<ReferenceValue.Array>(firstArrays.call("make_points", I32(2)).single()).reference
        val secondPoints = assertIs<ReferenceValue.Array>(secondArrays.call("make_points", I32(2)).single()).reference

        writeArrayReference(firstPoints, 0, firstPoint)
        writeArrayReference(secondPoints, 0, secondPoint)

        assertSame(firstPoint, readArrayReference(firstPoints, 0))
        assertSame(secondPoint, readArrayReference(secondPoints, 0))
        assertFailsWith<IllegalArgumentException> { writeArrayReference(secondPoints, 1, firstPoint) }
        assertFailsWith<IllegalArgumentException> { writeArrayReference(firstPoints, 1, secondPoint) }
    }

    private fun instance(store: Store): Instance {
        return runBlocking { instance(store, module) }.expect("instantiates")
    }

    private fun point(
        instance: Instance,
        x: Int,
        y: Int,
    ): ReferenceValue.Struct {
        return assertIs<ReferenceValue.Struct>(function(instance, "make_point")(listOf(I32(x), I32(y))).expect("make_point").single())
    }

    private companion object {
        const val POINT_TYPE = 0
        const val WIDE_TYPE = 1
        const val WIDE_FIELDS = 26
        const val ANY_FIELD = 25
    }
}
