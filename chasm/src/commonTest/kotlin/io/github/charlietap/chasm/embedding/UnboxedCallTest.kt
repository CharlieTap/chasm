package io.github.charlietap.chasm.embedding

import io.github.charlietap.chasm.embedding.fixture.INSTANCE_MODULE
import io.github.charlietap.chasm.embedding.fixture.PAIRS_MODULE
import io.github.charlietap.chasm.embedding.fixture.instantiate
import io.github.charlietap.chasm.embedding.fixture.interpreterStore
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes.Import
import io.github.charlietap.chasm.embedding.shapes.Instance
import io.github.charlietap.chasm.embedding.shapes.Store
import io.github.charlietap.chasm.fixture.type.functionType
import io.github.charlietap.chasm.fixture.type.refNullReferenceType
import io.github.charlietap.chasm.fixture.type.referenceValueType
import io.github.charlietap.chasm.fixture.type.resultType
import io.github.charlietap.chasm.host.HostFunction
import io.github.charlietap.chasm.host.writeReference
import io.github.charlietap.chasm.type.AbstractHeapType
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class UnboxedCallTest {

    @Test
    fun `a numeric function runs without reference slots`() = runTest {

        val identity = function(instantiate(interpreterStore(), INSTANCE_MODULE), "identity").unboxed()

        identity.writeI64(0, 117L)
        val result = identity()

        assertEquals(ChasmResult.Success(Unit), result)
        assertEquals(117L, identity.readI64(0))
    }

    @Test
    fun `a reference function passes host objects in and out`() = runTest {

        val swap = function(pairsInstance(interpreterStore()), "swap").unboxed()
        val first = Any()
        val second = Any()

        swap.writeReference(0, first)
        swap.writeReference(1, second)
        val result = swap()

        assertEquals(ChasmResult.Success(Unit), result)
        assertSame(second, swap.takeReference(0))
        assertSame(first, swap.takeReference(1))
    }

    private suspend fun pairsInstance(store: Store): Instance {

        val externref = referenceValueType(refNullReferenceType(AbstractHeapType.Extern))
        val type = functionType(results = resultType(listOf(externref, externref)))
        val pair = HostFunction { _, results ->
            results.writeReference(0, null)
            results.writeReference(1, null)
        }

        return instantiate(store, PAIRS_MODULE, listOf(Import("host", "pair", function(store, type, pair))))
    }
}
