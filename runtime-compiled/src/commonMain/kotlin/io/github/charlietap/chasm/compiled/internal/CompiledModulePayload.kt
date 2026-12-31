package io.github.charlietap.chasm.compiled.internal

import io.github.charlietap.chasm.compiled.CompiledModule
import io.github.charlietap.chasm.compiled.format.ModuleTable
import io.github.charlietap.chasm.compiled.format.TrapLines
import io.github.charlietap.chasm.compiled.format.TrapSites
import io.github.charlietap.chasm.compiled.format.readTrapLines
import io.github.charlietap.chasm.compiled.format.trapLinesResource
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.declarations.DataSource
import io.github.charlietap.chasm.declarations.ModuleNames

internal class CompiledModulePayload(
    val compiled: CompiledModule,
    val config: RuntimeConfig,
    val table: ModuleTable,
    val declared: ModuleInterface,
    val data: DataSource,
    private val payloadLength: Long,
    val resourceRoot: String,
    private val resources: ModuleResources,
    val trapSites: TrapSites?,
    val eagerClasses: EagerClasses,
    private val plans: InstantiationPlanReader,
) {

    val classPrefix = "${resourceRoot.replace('/', '.')}\$"

    val plan: InstantiationPlan by lazy { plans.read(table, declared, payloadLength) }

    val typeKeys: CompiledTypeKeys by lazy { CompiledTypeKeys(declared.types) }

    val names: ModuleNames by lazy { readNames() }

    val structLayouts: CompiledStructLayouts by lazy { CompiledStructLayouts(table.structLanes(), compiled) }

    val trapLines: TrapLines? by lazy {

        if (!config.stacktraces) {
            return@lazy null
        }

        val path = trapLinesResource(resourceRoot)
        val stream = resources.open("assets/$path") ?: resources.open(path)
        stream?.use(::readTrapLines)
    }

    private fun readNames(): ModuleNames {

        val section = table.names()

        return ModuleNames(
            moduleName = section.moduleName,
            functionNameIndices = section.functionNameIndices,
            functionNames = section.functionNames.toTypedArray(),
            exportedLocalNames = section.localNames,
            trapNameIndices = section.trapNameIndices,
            trapNames = section.trapNames.toTypedArray(),
        )
    }
}
