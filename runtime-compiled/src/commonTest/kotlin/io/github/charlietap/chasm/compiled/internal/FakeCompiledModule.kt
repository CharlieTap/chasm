package io.github.charlietap.chasm.compiled.internal

import io.github.charlietap.chasm.compiled.CompiledModule
import io.github.charlietap.chasm.compiled.format.COMPILED_RUNTIME_ABI
import io.github.charlietap.chasm.compiled.format.FunctionSection
import io.github.charlietap.chasm.compiled.format.GlobalSection
import io.github.charlietap.chasm.compiled.format.ModuleResourceBytes
import io.github.charlietap.chasm.compiled.format.ModuleTableContent
import io.github.charlietap.chasm.compiled.format.ModuleTableWriter
import io.github.charlietap.chasm.compiled.format.NameSection
import io.github.charlietap.chasm.compiled.format.TypeSection
import io.github.charlietap.chasm.compiled.format.UNPINNED_OFFSET
import io.github.charlietap.chasm.compiled.format.UNSET_LONG
import io.github.charlietap.chasm.compiled.format.moduleResource
import io.github.charlietap.chasm.runtime.compiled.CodeInstallation
import io.github.charlietap.chasm.type.table.ModuleTypes

internal class FakeCompiledModule(
    private val abi: Int = COMPILED_RUNTIME_ABI,
    private val target: Int = platformTarget().code,
    private val byteArrayBaseOffset: Long = UNPINNED_OFFSET,
    private val classes: () -> Array<String> = { emptyArray() },
    private val initializesEagerly: Boolean = false,
    private val fuel: Long = UNSET_LONG,
    private val stacktraces: Boolean = false,
    private val moduleKey: Long = EMPTY_MODULE.key,
    private val trapSitesStamp: Long = UNSET_LONG,
) : CompiledModule {

    override fun runtimeAbi(): Int {
        return abi
    }

    override fun target(): Int {
        return target
    }

    override fun byteArrayBaseOffset(): Long {
        return byteArrayBaseOffset
    }

    override fun interrupts(): Boolean {
        return false
    }

    override fun stacktraces(): Boolean {
        return stacktraces
    }

    override fun trapSitesStamp(): Long {
        return trapSitesStamp
    }

    override fun fuel(): Long {
        return fuel
    }

    override fun linearMemoryBytes(): Long {
        return UNSET_LONG
    }

    override fun gcHeapBytes(): Long {
        return UNSET_LONG
    }

    override fun tableBytes(): Long {
        return UNSET_LONG
    }

    override fun stackBytes(): Long {
        return UNSET_LONG
    }

    override fun trapOnGrowthFailure(): Boolean {
        return false
    }

    override fun mapsFaults(): Boolean {
        return false
    }

    override fun resourceRoot(): String {
        return RESOURCE_ROOT
    }

    override fun classes(): Array<String> {
        return classes.invoke()
    }

    override fun initializesEagerly(): Boolean {
        return initializesEagerly
    }

    override fun moduleKey(): Long {
        return moduleKey
    }

    override fun newStruct(
        type: Int,
        rtt: Any,
    ): Any {
        throw UnsupportedOperationException("a fake module allocates no structs")
    }

    override fun install(installation: CodeInstallation) {
        throw UnsupportedOperationException("a fake module installs no code")
    }

    companion object {

        const val RESOURCE_ROOT = "chasm/compiled/FakeModule"

        val EMPTY_MODULE: ModuleResourceBytes = ModuleTableWriter().write(
            ModuleTableContent(
                types = TypeSection(ModuleTypes.Empty, emptyList()),
                imports = emptyList(),
                exports = emptyList(),
                functions = FunctionSection(null, intArrayOf()),
                tables = emptyList(),
                memories = emptyList(),
                tags = intArrayOf(),
                globals = GlobalSection(emptyList(), emptyList()),
                elements = emptyList(),
                data = emptyList(),
                tableSteps = emptyList(),
                memorySteps = emptyList(),
                programs = emptyList(),
                structLanes = longArrayOf(),
                names = NameSection(null, intArrayOf(), emptyList(), intArrayOf(), emptyList(), emptyMap()),
            ),
            byteArrayOf(),
        )

        fun emptyResources(): MemoryResources {
            return MemoryResources(mapOf(moduleResource(RESOURCE_ROOT) to EMPTY_MODULE.bytes))
        }
    }
}
