package io.github.charlietap.chasm.compiled.script

import com.github.michaelbull.result.fold
import io.github.charlietap.chasm.ast.module.typeResolver
import io.github.charlietap.chasm.compiled.ScriptFailure
import io.github.charlietap.chasm.compiled.code.GenerationFailed
import io.github.charlietap.chasm.compiled.code.lowerClasses
import io.github.charlietap.chasm.compiled.internal.platformTarget
import io.github.charlietap.chasm.compiled.loadClassFiles
import io.github.charlietap.chasm.compiler.backend.jvm.JvmOptions
import io.github.charlietap.chasm.compiler.backend.jvm.MemoryLowering
import io.github.charlietap.chasm.compiler.frontend.ModuleCompiler
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.embedding.error.ExecutionError
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes.Module
import io.github.charlietap.chasm.runtime.execution.CompiledStack
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import io.github.charlietap.chasm.ast.module.Module as WasmModule

internal object ClassFileCompiler {

    private const val TEST_STACK_BYTES = 32L shl 20

    private const val ENTRY_PACKAGE = "chasm.compiled.script"

    private val SPLIT_INSTRUCTIONS: Int? = System.getProperty("chasm.test.aot.split")?.toInt()

    private val MEMORY: MemoryLowering = System.getProperty("chasm.test.aot.memory")?.let(MemoryLowering::valueOf) ?: JvmOptions().memory

    private val compiled = ConcurrentHashMap<CompileKey, ChasmResult<Module, ScriptFailure>>()

    private val modules = AtomicInteger()

    fun useTestStack() {
        CompiledStack.budgetSource = { CompiledStack.budgetFor(TEST_STACK_BYTES) }
    }

    fun compile(
        bytes: ByteArray,
        config: ModuleConfig,
        storeConfig: RuntimeConfig,
    ): ChasmResult<Module, ScriptFailure> {

        val options = JvmOptions(
            runtime = storeConfig,
            splitInstructions = SPLIT_INSTRUCTIONS,
            memory = MEMORY,
            target = platformTarget(),
        )

        return compiled.getOrPut(CompileKey(ByteBuffer.wrap(bytes.copyOf()), config, options)) {
            when (val validated = ScriptModules.validate(bytes, config)) {
                is ChasmResult.Error -> ChasmResult.Error(ScriptFailure.Module(validated.error))
                is ChasmResult.Success -> try {
                    lower(validated.result, options.copy(entryClass = "$ENTRY_PACKAGE.Module${modules.incrementAndGet()}"))
                } catch (failure: IllegalStateException) {
                    ChasmResult.Error(ScriptFailure.Execution(ExecutionError.Unsupported(failure.message ?: failure.toString())))
                }
            }
        }
    }

    private fun lower(
        module: WasmModule,
        options: JvmOptions,
    ): ChasmResult<Module, ScriptFailure> {

        val cir = ModuleCompiler(
            module = module,
            types = module.typeResolver(),
            recordProvenance = false,
            devirtualiseIndirectCalls = !options.stacktraces && !options.meterFuel && !options.interruptible,
        ).fold({ it }) { error -> throw IllegalStateException("cannot compile: $error") }

        val lowered = try {
            lowerClasses(module, cir, options)
        } catch (failure: GenerationFailed) {
            throw IllegalStateException("AOT: ${failure.message}")
        }
        val classFiles = lowered.classFiles.associate { file -> file.internalName.replace('/', '.') to file.bytes }
        val resources = lowered.resources.associate { resource -> resource.path to resource.bytes }

        return when (val loaded = loadClassFiles(classFiles, resources, lowered.moduleClass)) {
            is ChasmResult.Success -> loaded
            is ChasmResult.Error -> ChasmResult.Error(ScriptFailure.Module(loaded.error))
        }
    }
}

private data class CompileKey(
    val bytes: ByteBuffer,
    val config: ModuleConfig,
    val options: JvmOptions,
)
