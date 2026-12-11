package io.github.charlietap.chasm.embedding.diagnostic

import com.github.michaelbull.result.get
import io.github.charlietap.chasm.ast.instruction.Instruction
import io.github.charlietap.chasm.ast.instruction.MemoryInstruction
import io.github.charlietap.chasm.ast.module.FunctionNameSubsection
import io.github.charlietap.chasm.ast.module.ModuleNameSubsection
import io.github.charlietap.chasm.ast.module.NameData
import io.github.charlietap.chasm.ast.module.toInt
import io.github.charlietap.chasm.cir.AggregateInstruction
import io.github.charlietap.chasm.compiler.backend.chasm.diagnostic.FunctionProvenance
import io.github.charlietap.chasm.compiler.backend.chasm.diagnostic.FunctionProvenanceLinker
import io.github.charlietap.chasm.compiler.frontend.DefinedFunctionCompiler
import io.github.charlietap.chasm.compiler.frontend.diagnostic.NO_SOURCE_INDEX
import io.github.charlietap.chasm.compiler.frontend.diagnostic.TrapSourceLocator
import io.github.charlietap.chasm.config.CustomSection
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.decoder.WasmFunctionBodyOffsets
import io.github.charlietap.chasm.decoder.WasmModuleDecoder
import io.github.charlietap.chasm.embedding.error.MemoryAccess
import io.github.charlietap.chasm.embedding.shapes.DecodedModule
import io.github.charlietap.chasm.runtime.diagnostic.TrapSnapshot
import io.github.charlietap.chasm.runtime.ext.data
import io.github.charlietap.chasm.runtime.ext.isNullableReference
import io.github.charlietap.chasm.runtime.instance.ModuleInstance
import io.github.charlietap.chasm.ast.module.Module as AstModule
import io.github.charlietap.chasm.cir.Instruction as CirInstruction
import io.github.charlietap.chasm.runtime.store.Store as RuntimeStore

internal class InterpreterTrapSource private constructor(
    override val instance: ModuleInstance,
    private val binary: ByteArray,
    private val config: ModuleConfig,
    private val sourceLocator: TrapSourceLocator,
) : TrapSource {

    override fun frames(
        runtime: RuntimeStore,
        snapshot: TrapSnapshot,
    ): ModuleFrames? {
        val nameDecodingConfig = config.copy(decodedCustomSections = config.decodedCustomSections + CustomSection.Name)
        val module = WasmModuleDecoder(nameDecodingConfig, binary).get() ?: return null
        return InterpreterFrames(instance, binary, config, module, runtime, snapshot, sourceLocator)
    }

    companion object {
        operator fun invoke(
            instance: ModuleInstance,
            module: DecodedModule,
            sourceLocator: TrapSourceLocator,
        ): TrapSource? {
            val binary = module.binary ?: return null
            return InterpreterTrapSource(instance, binary, module.config, sourceLocator)
        }
    }
}

private class InterpreterFrames(
    private val instance: ModuleInstance,
    private val binary: ByteArray,
    private val config: ModuleConfig,
    private val module: AstModule,
    private val runtime: RuntimeStore,
    private val snapshot: TrapSnapshot,
    private val sourceLocator: TrapSourceLocator,
) : ModuleFrames {

    private val names = module.customs.filterIsInstance<NameData>().flatMap { data -> data.subsections }
    private val functionNames = names.filterIsInstance<FunctionNameSubsection>()
        .flatMap { subsection -> subsection.nameMap }
        .associate { association -> association.idx.toInt() to association.name.name }

    private val reconstruction by lazy { Reconstruction(module, instance, runtime) }
    private val functions = HashMap<Int, FunctionResolution?>()

    override val moduleName: String? = names.filterIsInstance<ModuleNameSubsection>().firstOrNull()?.name?.name

    override fun functionName(
        functionIndex: Int,
    ): String? = functionNames[functionIndex]

    override fun site(
        address: Int,
        functionIndex: Int,
        frameIndex: Int,
    ): TrapSite? {
        val resolution = if (functions.containsKey(address)) {
            functions[address]
        } else {
            resolve(functionIndex, frameIndex).also { functions[address] = it }
        }
        return resolution?.site(snapshot.ips[frameIndex] - snapshot.entryIps[frameIndex], this)
    }

    private fun resolve(
        functionIndex: Int,
        frameIndex: Int,
    ): FunctionResolution? {
        val definedIndex = module.functions.indexOfFirst { function -> function.idx.toInt() == functionIndex }
        if (definedIndex < 0) return null
        val provenance = reconstruction.compiler.compile(definedIndex, recordProvenance = true).get()
            ?.let { compiled ->
                reconstruction.linker.link(compiled, runtime.program, snapshot.entryIps[frameIndex], snapshot.endIps[frameIndex])
            } ?: return null
        val body = module.functions[definedIndex].body.instructions
        val offsets = WasmFunctionBodyOffsets(config, binary, definedIndex)
            ?.takeIf { offsets -> offsets.size == body.size } ?: return null
        return FunctionResolution(provenance, body, offsets, sourceLocator)
    }

    fun fusedPart(compiled: CirInstruction?): Int {

        val slots = snapshot.innermostFrameSlots

        return when (compiled) {
            is AggregateInstruction.StructGetStructGetS -> {
                if (slots[compiled.addressSlot].isNullableReference()) 0 else 1
            }
            is AggregateInstruction.RefCastStructGetS -> {
                if (compiled.typeTest.nullable && slots[compiled.referenceSlot].isNullableReference()) 1 else 0
            }
            else -> 0
        }
    }

    /** Null unless the reconstructed range is actually out of bounds. */
    fun memoryAccess(
        source: SourceSite,
    ): MemoryAccess? {
        val instruction = source.instruction as? MemoryInstruction ?: return null
        val compiled = source.compiled ?: return null
        val operands = MemoryOperands(compiled, snapshot.innermostFrameSlots) { data ->
            instance.dataAddresses.getOrNull(data.index)?.let { address -> runtime.data(address).bytes.size.toLong() }
        } ?: return null
        val base = operands.address ?: return null
        val access = when (instruction) {
            is MemoryInstruction.Load -> access(
                kind = MemoryAccess.Kind.READ,
                memoryIndex = instruction.memoryIndex.toInt(),
                address = base + operands.offset,
                width = instruction.width().toLong(),
            )
            is MemoryInstruction.Store -> access(
                kind = MemoryAccess.Kind.WRITE,
                memoryIndex = instruction.memoryIndex.toInt(),
                address = base + operands.offset,
                width = instruction.width().toLong(),
            )
            is MemoryInstruction.MemoryFill -> access(
                kind = MemoryAccess.Kind.FILL,
                memoryIndex = instruction.memoryIndex.toInt(),
                address = base,
                width = operands.length ?: return null,
            )
            is MemoryInstruction.MemoryInit -> {
                val length = operands.length ?: return null
                val segment = operands.sourceAddress ?: return null
                val segmentLength = operands.segmentLength ?: return null
                // The source range lies in a data segment, not in memory.
                if (segment + length > segmentLength) return null
                access(MemoryAccess.Kind.INIT, instruction.memoryIndex.toInt(), base, length)
            }
            is MemoryInstruction.MemoryCopy -> {
                val length = operands.length ?: return null
                val from = operands.sourceAddress ?: return null
                // The source range is checked first, so prefer it when both are out of bounds.
                access(MemoryAccess.Kind.COPY, instruction.srcIndex.toInt(), from, length)
                    ?.takeIf(::outOfBounds)
                    ?: access(MemoryAccess.Kind.COPY, instruction.dstIndex.toInt(), base, length)
            }
            else -> null
        }
        return access?.takeIf(::outOfBounds)
    }

    private fun access(
        kind: MemoryAccess.Kind,
        memoryIndex: Int,
        address: Long,
        width: Long,
    ): MemoryAccess? {
        val memorySize = snapshot.memorySizes.getOrNull(memoryIndex)?.takeIf { size -> size >= 0 } ?: return null
        return MemoryAccess(kind, memoryIndex, address, width, memorySize)
    }

    private fun outOfBounds(
        access: MemoryAccess,
    ): Boolean = access.address + access.width > access.memorySize
}

private class Reconstruction(
    ast: AstModule,
    instance: ModuleInstance,
    store: RuntimeStore,
) {
    val compiler by lazy { DefinedFunctionCompiler(ast) }
    val linker by lazy { FunctionProvenanceLinker(store, ast, instance) }
}

private class SourceSite(
    override val offset: Int,
    val instruction: Instruction,
    val compiled: CirInstruction?,
    private val frames: InterpreterFrames,
) : TrapSite {
    override fun memoryAccess(): MemoryAccess? = frames.memoryAccess(this)
}

private class FunctionResolution(
    private val provenance: FunctionProvenance,
    private val body: List<Instruction>,
    private val offsets: IntArray,
    private val sourceLocator: TrapSourceLocator,
) {

    fun site(
        compiledOffset: Int,
        frames: InterpreterFrames,
    ): SourceSite? {
        if (compiledOffset !in 0 until provenance.size) return null
        val compiled = provenance.instruction(compiledOffset)
        val chosen = sourceLocator.sourceIndex(
            body = body,
            start = provenance.sourceStart(compiledOffset),
            end = provenance.sourceEnd(compiledOffset),
            fusedPart = frames.fusedPart(compiled),
        )
        if (chosen == NO_SOURCE_INDEX) return null
        return SourceSite(
            offset = offsets[chosen],
            instruction = body[chosen],
            compiled = compiled,
            frames = frames,
        )
    }
}

private fun MemoryInstruction.Load.width(): Int = when (this) {
    is MemoryInstruction.Load.I32.I32Load -> 4
    is MemoryInstruction.Load.I32.I32Load8S, is MemoryInstruction.Load.I32.I32Load8U -> 1
    is MemoryInstruction.Load.I32.I32Load16S, is MemoryInstruction.Load.I32.I32Load16U -> 2
    is MemoryInstruction.Load.I64.I64Load -> 8
    is MemoryInstruction.Load.I64.I64Load8S, is MemoryInstruction.Load.I64.I64Load8U -> 1
    is MemoryInstruction.Load.I64.I64Load16S, is MemoryInstruction.Load.I64.I64Load16U -> 2
    is MemoryInstruction.Load.I64.I64Load32S, is MemoryInstruction.Load.I64.I64Load32U -> 4
    is MemoryInstruction.Load.F32.F32Load -> 4
    is MemoryInstruction.Load.F64.F64Load -> 8
}

private fun MemoryInstruction.Store.width(): Int = when (this) {
    is MemoryInstruction.Store.I32.I32Store -> 4
    is MemoryInstruction.Store.I32.I32Store8 -> 1
    is MemoryInstruction.Store.I32.I32Store16 -> 2
    is MemoryInstruction.Store.I64.I64Store -> 8
    is MemoryInstruction.Store.I64.I64Store8 -> 1
    is MemoryInstruction.Store.I64.I64Store16 -> 2
    is MemoryInstruction.Store.I64.I64Store32 -> 4
    is MemoryInstruction.Store.F32.F32Store -> 4
    is MemoryInstruction.Store.F64.F64Store -> 8
}
