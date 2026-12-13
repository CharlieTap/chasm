package io.github.charlietap.chasm.compiled

import io.github.charlietap.chasm.embedding.dsl.FunctionTypeBuilder
import io.github.charlietap.chasm.embedding.error.ExecutionError
import io.github.charlietap.chasm.embedding.function
import io.github.charlietap.chasm.embedding.instance
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes.Function
import io.github.charlietap.chasm.embedding.shapes.Import
import io.github.charlietap.chasm.embedding.shapes.Instance
import io.github.charlietap.chasm.embedding.shapes.Store
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.value.NumberValue.F64
import io.github.charlietap.chasm.embedding.value.NumberValue.I32
import io.github.charlietap.chasm.embedding.value.ReferenceValue
import io.github.charlietap.chasm.host.HostFunction
import io.github.charlietap.chasm.host.readF64
import io.github.charlietap.chasm.host.readI32
import io.github.charlietap.chasm.host.readReference
import io.github.charlietap.chasm.host.writeI32
import io.github.charlietap.chasm.host.writeReference
import io.github.charlietap.chasm.reference.StructReference
import io.github.charlietap.chasm.type.FunctionType
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame

class ReferenceLaneTest {

    private val module = dexModule("reference_lane")
    private val store = store(module)
    private var echoed: Any? = null
    private var reentry: Function? = null
    private val instance by lazy { instantiate() }

    @Test
    fun guestStructsCrossHostFunctionsByIdentity() {

        val call = function(instance, "echo_same").unboxed()

        call().expect("echo_same")

        assertEquals(1, call.readI32(0))
        assertIs<StructReference>(echoed)
    }

    @Test
    fun hostValuesSurviveCollectionsInsideTheGuest() {

        val value = Any()
        val park = function(instance, "park").unboxed()
        val parked = function(instance, "parked").unboxed()
        park.writeReference(0, value)

        park().expect("park")
        System.gc()
        parked().expect("parked")

        assertSame(value, parked.takeReference(0))
    }

    @Test
    fun numbersAndReferencesShareSlotPositions() {

        val call = function(instance, "mix").unboxed()
        call.writeI32(0, 7)
        call.writeReference(1, "value")
        call.writeF64(2, 2.5)

        call().expect("mix")

        assertEquals("7:2.5:value", call.takeReference(0))
    }

    @Test
    fun nullReferencesPassThrough() {

        val call = function(instance, "identity").unboxed()

        call().expect("identity")

        assertNull(call.takeReference(0))
    }

    @Test
    fun numericCallsTakeNoReferenceSlots() {

        val call = function(instance, "add").unboxed()
        call.writeI32(0, 40)
        call.writeI32(1, 2)

        call().expect("add")

        assertEquals(42, call.readI32(0))
    }

    @Test
    fun hostFunctionsCanCallBackIntoTheGuest() {

        reentry = function(instance, "identity")
        val call = function(instance, "reenter").unboxed()
        val value = Any()
        call.writeReference(0, value)

        call().expect("reenter")

        assertSame(value, call.takeReference(0))
    }

    @Test
    fun trapsAndExceptionsFailOnlyTheirCall() {

        val trap = function(instance, "trap").unboxed()()
        val thrown = function(instance, "throw").unboxed()()
        val add = function(instance, "add").unboxed()
        add.writeI32(0, 1)
        add.writeI32(1, 2)
        add().expect("add")

        assertIs<ExecutionError.Trapped>(assertIs<ChasmResult.Error<*>>(trap).error)
        assertIs<ExecutionError.Thrown>(assertIs<ChasmResult.Error<*>>(thrown).error)
        assertEquals(3, add.readI32(0))
    }

    @Test
    fun exportedHostFunctionsAnswerBoxedCalls() {

        val result = function(instance, "mix_import")(listOf(I32(3), ReferenceValue.Extern("value"), F64(0.5))).expect("mix_import")

        assertEquals("3:0.5:value", assertIs<ReferenceValue.Extern>(result.single()).value)
    }

    private fun instantiate(): Instance {
        return runBlocking { instance(store, module, imports(store)) }.expect("instance")
    }

    private fun imports(store: Store): List<Import> {
        return listOf(
            Import(
                "host",
                "echo",
                function(
                    store,
                    functionType {
                        params { structref() }
                        results { structref() }
                    },
                    echo,
                ),
            ),
            Import(
                "host",
                "mix",
                function(
                    store,
                    functionType {
                        params {
                            i32()
                            externref()
                            f64()
                        }
                        results { externref() }
                    },
                    mix,
                ),
            ),
            Import(
                "host",
                "add",
                function(
                    store,
                    functionType {
                        params {
                            i32()
                            i32()
                        }
                        results { i32() }
                    },
                    add,
                ),
            ),
            Import(
                "host",
                "reenter",
                function(
                    store,
                    functionType {
                        params { externref() }
                        results { externref() }
                    },
                    reenter,
                ),
            ),
        )
    }

    private val echo = HostFunction { parameters, results ->
        val reference = parameters.readReference(0)
        echoed = reference
        results.writeReference(0, reference)
    }

    private val mix = HostFunction { parameters, results ->
        val label = "${parameters.readI32(0)}:${parameters.readF64(2)}:${parameters.readReference(1)}"
        results.writeReference(0, label)
    }

    private val add = HostFunction { parameters, results ->
        results.writeI32(0, parameters.readI32(0) + parameters.readI32(1))
    }

    private val reenter = HostFunction { parameters, results ->
        val call = checkNotNull(reentry).unboxed()
        call.writeReference(0, parameters.readReference(0))
        call().expect("identity")
        results.writeReference(0, call.takeReference(0))
    }
}

private fun functionType(
    builder: FunctionTypeBuilder.() -> Unit,
): FunctionType {
    return FunctionTypeBuilder().apply(builder).build()
}
