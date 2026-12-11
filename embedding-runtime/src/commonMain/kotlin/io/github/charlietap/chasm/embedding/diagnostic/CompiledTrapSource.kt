package io.github.charlietap.chasm.embedding.diagnostic

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.declarations.ModuleNames
import io.github.charlietap.chasm.embedding.error.MemoryAccess
import io.github.charlietap.chasm.runtime.diagnostic.FailedMemoryAccess
import io.github.charlietap.chasm.runtime.diagnostic.FunctionTrapSites
import io.github.charlietap.chasm.runtime.diagnostic.SiteAccess
import io.github.charlietap.chasm.runtime.diagnostic.TrapMemoryAccess
import io.github.charlietap.chasm.runtime.diagnostic.TrapSnapshot
import io.github.charlietap.chasm.runtime.exception.InvocationException
import io.github.charlietap.chasm.runtime.instance.ModuleInstance
import io.github.charlietap.chasm.runtime.store.Store

@InternalChasmApi
class CompiledTrapSource(
    override val instance: ModuleInstance,
    private val names: () -> ModuleNames,
    private val sites: (function: Int) -> FunctionTrapSites?,
) : TrapSource {

    override fun frames(
        runtime: Store,
        snapshot: TrapSnapshot,
    ): ModuleFrames = CompiledModuleFrames(names(), sites, snapshot)
}

private class CompiledModuleFrames(
    private val names: ModuleNames,
    private val sites: (function: Int) -> FunctionTrapSites?,
    private val snapshot: TrapSnapshot,
) : ModuleFrames {

    override val moduleName: String? get() = names.moduleName

    override fun functionName(
        functionIndex: Int,
    ): String? = names.trapFunctionName(functionIndex)

    override fun site(
        address: Int,
        functionIndex: Int,
        frameIndex: Int,
    ): TrapSite? {
        if (snapshot.entryIps[frameIndex] != TrapSnapshot.COMPILED_FRAME) return null
        val sites = sites(functionIndex) ?: return null
        val position = snapshot.ips[frameIndex]
        val offset = sites.offset(position)
        if (offset < 0) return null
        return CompiledSite(offset, if (frameIndex == 0) memoryAccess(sites, position) else null)
    }

    private fun memoryAccess(
        sites: FunctionTrapSites,
        position: Int,
    ): MemoryAccess? {

        val recorded = snapshot.memoryAccess
        if (recorded != null) {
            return recordedMemoryAccess(sites, position, recorded)
        }

        val siteAccess = sites.access(position)
        if (siteAccess == SiteAccess.NONE || snapshot.failedAddress == InvocationException.NO_FAILED_ADDRESS) {
            return null
        }

        val memorySize = snapshot.memorySizes.getOrNull(siteAccess.memory) ?: return null
        val address = snapshot.failedAddress + siteAccess.addend
        val width = siteAccess.width.toLong()
        if (memorySize < 0 || address + width <= memorySize) {
            return null
        }

        val kind = if (siteAccess.isWrite) MemoryAccess.Kind.WRITE else MemoryAccess.Kind.READ

        return MemoryAccess(kind, siteAccess.memory, address, width, memorySize)
    }

    private fun recordedMemoryAccess(
        sites: FunctionTrapSites,
        position: Int,
        recorded: TrapMemoryAccess,
    ): MemoryAccess? {

        val memoryIndex = sites.memoryIndex(position, recorded.source).takeIf { index -> index >= 0 } ?: recorded.memoryIndex
        if (memoryIndex < 0 || recorded.address + recorded.width <= recorded.memorySize) {
            return null
        }

        return MemoryAccess(kindOf(recorded.kind), memoryIndex, recorded.address, recorded.width, recorded.memorySize)
    }
}

private fun kindOf(kind: FailedMemoryAccess.Kind): MemoryAccess.Kind = when (kind) {
    FailedMemoryAccess.Kind.READ -> MemoryAccess.Kind.READ
    FailedMemoryAccess.Kind.WRITE -> MemoryAccess.Kind.WRITE
    FailedMemoryAccess.Kind.COPY -> MemoryAccess.Kind.COPY
    FailedMemoryAccess.Kind.FILL -> MemoryAccess.Kind.FILL
    FailedMemoryAccess.Kind.INIT -> MemoryAccess.Kind.INIT
}

private class CompiledSite(
    override val offset: Int,
    private val access: MemoryAccess?,
) : TrapSite {
    override fun memoryAccess(): MemoryAccess? = access
}
