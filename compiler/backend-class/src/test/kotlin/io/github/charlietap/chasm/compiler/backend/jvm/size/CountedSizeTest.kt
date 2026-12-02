package io.github.charlietap.chasm.compiler.backend.jvm.size

import com.github.michaelbull.result.getOrThrow
import io.github.charlietap.chasm.compiler.backend.jvm.JvmOptions
import io.github.charlietap.chasm.compiler.backend.jvm.MemoryLowering
import io.github.charlietap.chasm.compiler.backend.jvm.decodeNamedModule
import io.github.charlietap.chasm.compiler.backend.jvm.fixture
import io.github.charlietap.chasm.compiler.backend.jvm.generated
import io.github.charlietap.chasm.compiler.backend.jvm.lowerModule
import io.github.charlietap.chasm.compiler.backend.jvm.measuredMethods
import io.github.charlietap.chasm.compiler.frontend.ModuleCompiler
import kotlin.test.Test
import kotlin.test.assertTrue

class CountedSizeTest {

    @Test
    fun `the counted size is never below the serialised size on the fixtures`() {

        COUNTERS.forEach { counter ->
            FIXTURES.forEach { name ->
                val module = decodeNamedModule(fixture(name))
                val code = ModuleCompiler(module).getOrThrow { error -> IllegalStateException(error.toString()) }
                val generated = lowerModule(module, code, JvmOptions(sizeCounter = counter, memory = MemoryLowering.UNSAFE, splitInstructions = SPLIT)).generated()
                generated.classes.values.flatMap(::measuredMethods).forEach { method ->
                    val exact = counter.exact(method.node, method.codeLength)
                    assertTrue(counter.total(method.node) >= exact, "$name ${method.node.name}: counted ${counter.total(method.node)} below $exact")
                }
            }
        }
    }

    private companion object {
        const val SPLIT = 3
        val COUNTERS = listOf(BytecodeSizeCounter(), DexUnitSizeCounter())
        val FIXTURES = listOf("control", "memory", "scalar", "local_catches", "slot_kind_joins", "late_overflow")
    }
}
