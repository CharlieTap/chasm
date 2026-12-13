package io.github.charlietap.chasm.compiled

import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.embedding.dsl.FunctionTypeBuilder
import io.github.charlietap.chasm.embedding.error.ExecutionError
import io.github.charlietap.chasm.embedding.exports
import io.github.charlietap.chasm.embedding.function
import io.github.charlietap.chasm.embedding.instance
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes.Import
import io.github.charlietap.chasm.embedding.shapes.Instance
import io.github.charlietap.chasm.embedding.shapes.Module
import io.github.charlietap.chasm.embedding.shapes.Store
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.value.NumberValue.I32
import io.github.charlietap.chasm.host.HostFunction
import io.github.charlietap.chasm.host.readI32
import io.github.charlietap.chasm.host.writeI32
import io.github.charlietap.chasm.reference.FunctionReference
import io.github.charlietap.chasm.type.FunctionType
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

class FunctionReferenceTest {

    private val exporterModule = dexModule("function_exporter")
    private val store = store(exporterModule)
    private val exporter by lazy { instantiate(store, exporterModule, emptyList()) }
    private val importer by lazy { instantiate(store, dexModule("function_importer"), imports(store, exporter)) }

    @Test
    fun theSameFunctionIsOneObjectAcrossModules() {

        val fromExporter = reference(exporter, "double_ref")
        val fromImporter = reference(importer, "double_ref")

        assertIs<FunctionReference>(fromExporter)
        assertSame(fromExporter, fromImporter)
        assertSame(fromExporter, reference(exporter, "double_ref"))
        assertNotSame(fromExporter, reference(importer, "quad_ref"))
    }

    @Test
    fun callRefReachesCompiledImportedAndHostFunctions() {

        assertEquals(10, callRef(reference(exporter, "double_ref"), 5))
        assertEquals(15, callRef(reference(importer, "triple_ref"), 5))
        assertEquals(20, callRef(reference(importer, "quad_ref"), 5))
    }

    @Test
    fun callIndirectReachesFunctionsFromAnElementSegment() {

        function(importer, "init").unboxed()().expect("init")

        assertEquals(14, callIndirect(0, 7))
        assertEquals(21, callIndirect(1, 7))
        assertEquals(28, callIndirect(2, 7))
    }

    @Test
    fun functionReferencesAnswerTypeTests() {

        val double = reference(exporter, "double_ref")
        val triple = reference(importer, "triple_ref")

        assertEquals(1, test("is_sig", double))
        assertEquals(1, test("is_sig", triple))
        assertEquals(0, test("is_other", double))
        assertEquals(1, test("is_func", double))
    }

    @Test
    fun functionReferencesFromAnotherStoreAreRejected() {

        val otherStore = store(exporterModule)
        val otherExporter = instantiate(otherStore, exporterModule, emptyList())
        val foreignCall = function(otherExporter, "double_ref").unboxed()
        foreignCall().expect("double_ref")

        val call = function(importer, "call_ref").unboxed()
        call.writeReference(0, foreignCall.takeReference(0))

        assertFailsWith<IllegalArgumentException> { call() }
    }

    @Test
    fun functionReferencesMatchTheirDeclaredSupertype() {

        val five = reference(importer, "five_ref")

        assertEquals(1, test("is_base", five))
        assertEquals(1, test("is_derived", five))
        assertEquals(0, test("is_base", reference(importer, "quad_ref")))
    }

    @Test
    fun functionReferencesSurviveGlobalsAndTables() {

        val double = reference(exporter, "double_ref")

        pass("save", double)
        pass("hold", double)

        assertSame(double, reference(importer, "saved"))
        assertSame(double, reference(importer, "held"))
    }

    @Test
    fun functionReferencesAreRejectedAsExternReferences() {

        val call = function(importer, "extern_identity").unboxed()
        call.writeReference(0, reference(exporter, "double_ref"))

        assertFailsWith<IllegalArgumentException> { call() }
    }

    @Test
    fun trapsThroughCallRefNameTheFunction() {

        val debug = RuntimeConfig(stacktraces = true)
        val debugExporterModule = dexModule("function_exporter", debug)
        val debugStore = store(debugExporterModule)
        val debugExporter = instantiate(debugStore, debugExporterModule, emptyList())
        val debugImporter = instantiate(debugStore, dexModule("function_importer", debug), imports(debugStore, debugExporter))
        val result = function(debugImporter, "call_boom")(listOf(I32(1)))

        val error = assertIs<ChasmResult.Error<*>>(result).error
        val frames = checkNotNull(assertIs<ExecutionError.Trapped>(error).trap.stackTrace).frames
        assertTrue(frames.any { frame -> frame.functionName == "boom" }, frames.toString())
    }

    private fun reference(
        instance: Instance,
        name: String,
    ): Any? {

        val call = function(instance, name).unboxed()

        call().expect(name)

        return call.takeReference(0)
    }

    private fun pass(
        name: String,
        target: Any?,
    ) {

        val call = function(importer, name).unboxed()
        call.writeReference(0, target)

        call().expect(name)
    }

    private fun callRef(
        target: Any?,
        argument: Int,
    ): Int {

        val call = function(importer, "call_ref").unboxed()
        call.writeReference(0, target)
        call.writeI32(1, argument)

        call().expect("call_ref")

        return call.readI32(0)
    }

    private fun callIndirect(
        index: Int,
        argument: Int,
    ): Int {

        val call = function(importer, "call_indirect").unboxed()
        call.writeI32(0, index)
        call.writeI32(1, argument)

        call().expect("call_indirect")

        return call.readI32(0)
    }

    private fun test(
        name: String,
        target: Any?,
    ): Int {

        val call = function(importer, name).unboxed()
        call.writeReference(0, target)

        call().expect(name)

        return call.readI32(0)
    }

    private fun instantiate(
        store: Store,
        module: Module,
        imports: List<Import>,
    ): Instance {
        return runBlocking { instance(store, module, imports) }.expect("instance")
    }

    private fun imports(
        store: Store,
        exporter: Instance,
    ): List<Import> {

        val double = checkNotNull(exports(exporter).function("double"))
        val signature = functionType {
            params { i32() }
            results { i32() }
        }

        return listOf(
            Import("a", "double", double),
            Import("host", "triple", function(store, signature, triple)),
        )
    }

    private val triple = HostFunction { parameters, results ->
        results.writeI32(0, parameters.readI32(0) * 3)
    }
}

private fun functionType(
    builder: FunctionTypeBuilder.() -> Unit,
): FunctionType {
    return FunctionTypeBuilder().apply(builder).build()
}
