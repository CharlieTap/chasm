package io.github.charlietap.chasm.compiler.backend.jvm

import com.github.michaelbull.result.getOrThrow
import io.github.charlietap.chasm.cir.FunctionIndex
import io.github.charlietap.chasm.compiler.backend.function.FunctionWorkspace
import io.github.charlietap.chasm.compiler.backend.jvm.size.BytecodeSizeCounter
import io.github.charlietap.chasm.compiler.backend.jvm.size.SizeCounter
import io.github.charlietap.chasm.compiler.backend.shape.ShapeEvent
import io.github.charlietap.chasm.compiler.backend.shape.ShapeLedger
import io.github.charlietap.chasm.compiler.frontend.ModuleCompiler
import io.github.charlietap.chasm.module.ModuleDeclarationsFactory
import org.objectweb.asm.tree.TableSwitchInsnNode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ClassFunctionEmitterTest {

    @Test
    fun `a function within the method limit is kept whole`() {

        val ledger = RecordingLedger()

        val result = assertIs<FunctionResult.Lowered>(lower(LATE_OVERFLOW, JvmOptions(), ledger))

        assertEquals(1, result.methods.size)
        assertEquals(listOf(ShapeEvent.KeptWhole), ledger.events)
    }

    @Test
    fun `a function over the method limit is split on its measured sizes and every chunk enters by local entry number`() {

        val ledger = RecordingLedger()

        val result = assertIs<FunctionResult.Lowered>(lower(LATE_OVERFLOW, JvmOptions(sizeCounter = BytecodeSizeCounter(SMALL_METHOD)), ledger))

        val chunks = result.methods.mapNotNull { generated -> generated.chunk?.let { chunk -> generated to chunk } }
        assertTrue(chunks.size > 1)
        assertEquals(listOf(ShapeEvent.CompletedOverLimit, ShapeEvent.Split), ledger.events.take(2))
        chunks.forEach { (generated, chunk) ->
            assertEquals(chunk.start, chunk.entries.first())
            val switch = generated.node.instructions.first { instruction -> instruction is TableSwitchInsnNode } as TableSwitchInsnNode
            assertEquals(0, switch.min)
            assertEquals(chunk.entries.size, switch.labels.size)
        }
    }

    @Test
    fun `a chunk cut again after its siblings were emitted keeps every other chunk and names the new part by the next ordinal`() {

        val ledger = RecordingLedger()
        val options = JvmOptions(splitInstructions = LATE_SPLIT, overflowingChunks = setOf(LATE_OVERFLOWING_CHUNK))

        val result = assertIs<FunctionResult.Lowered>(lower(LATE_OVERFLOW, options, ledger))

        val chunks = result.methods.mapNotNull { generated -> generated.chunk?.let { chunk -> generated.node.name to chunk.start } }
        assertEquals(LATE_STARTS.indices.map { ordinal -> "f0\$c$ordinal" to LATE_STARTS[ordinal] }, chunks)
        assertEquals(1, ledger.events.count { event -> event == ShapeEvent.ChunkCutAgain })
    }

    @Test
    fun `a dispatcher over its limit rejects the function with its chunk count`() {

        val options = JvmOptions(splitInstructions = 1, sizeCounter = SmallDispatcher(BytecodeSizeCounter()))

        val result = assertIs<FunctionResult.Rejected>(lower(LATE_OVERFLOW, options, RecordingLedger()))

        assertTrue(result.reason.startsWith("function needs "), result.reason)
    }

    private fun lower(
        name: String,
        options: JvmOptions,
        ledger: ShapeLedger,
    ): FunctionResult {

        val module = decodeModule(fixture(name))
        val code = ModuleCompiler(module).getOrThrow { error -> IllegalStateException(error.toString()) }
        val lowering = classModuleContext(module, code, ModuleDeclarationsFactory(module), options)
        val function = code.functions.first()
        return ShapingFunctionLowerer(ledger = ledger).lower(lowering, lowering.functionPlanner(FunctionWorkspace()), function, lowering.functionMethod(function.index))
    }

    private class SmallDispatcher(
        private val delegate: SizeCounter,
    ) : SizeCounter by delegate {

        override val dispatcherLimit: Int = TINY_DISPATCHER
    }

    private class RecordingLedger : ShapeLedger {

        val events = ArrayList<ShapeEvent>()

        override fun record(
            function: FunctionIndex,
            event: ShapeEvent,
            size: Int,
        ) {
            events += event
        }
    }

    private companion object {
        const val LATE_OVERFLOW = "late_overflow"
        const val SMALL_METHOD = 200
        const val LATE_SPLIT = 8
        const val LATE_OVERFLOWING_CHUNK = 2
        const val TINY_DISPATCHER = 20
        val LATE_STARTS = listOf(0, 8, 16, 24, 20)
    }
}
