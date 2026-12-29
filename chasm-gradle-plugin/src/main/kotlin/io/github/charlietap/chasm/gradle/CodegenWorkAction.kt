package io.github.charlietap.chasm.gradle

import io.github.charlietap.chasm.config.CustomSection
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.tooling.bindgen.BindingGenerator
import io.github.charlietap.chasm.tooling.bindgen.BindingOptions
import io.github.charlietap.chasm.tooling.bindgen.moduleInfo
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.logging.Logging
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.SetProperty
import org.gradle.workers.WorkAction
import org.gradle.workers.WorkParameters
import io.github.charlietap.chasm.tooling.bindgen.ExportedAllocator as BindgenExportedAllocator
import io.github.charlietap.chasm.tooling.bindgen.FunctionParameterDefinition as BindgenFunctionParameterDefinition
import io.github.charlietap.chasm.tooling.bindgen.InterfaceVisibility as BindgenInterfaceVisibility
import io.github.charlietap.chasm.tooling.bindgen.Reference as BindgenReference
import io.github.charlietap.chasm.tooling.bindgen.ReturnTypeDefinition as BindgenReturnTypeDefinition
import io.github.charlietap.chasm.tooling.bindgen.Scalar as BindgenScalar
import io.github.charlietap.chasm.tooling.bindgen.StringAllocationStrategy as BindgenStringAllocationStrategy
import io.github.charlietap.chasm.tooling.bindgen.StringEncodingStrategy as BindgenStringEncodingStrategy
import io.github.charlietap.chasm.tooling.bindgen.Type as BindgenType
import io.github.charlietap.chasm.tooling.bindgen.WasiLinking as BindgenWasiLinking
import io.github.charlietap.chasm.tooling.bindgen.WasmFunction as BindgenWasmFunction

internal interface CodegenWorkParameters : WorkParameters {
    val binary: RegularFileProperty
    val outputDirectory: DirectoryProperty
    val interfaceName: Property<String>
    val packageName: Property<String>
    val interfaceVisibility: Property<InterfaceVisibility>
    val generateTypesafeGlobalProperties: Property<Boolean>
    val generateTypesafeMemoryProperties: Property<Boolean>
    val wasi: Property<WasiLinking>
    val stacktraces: Property<Boolean>
    val allocator: Property<ExportedAllocator>
    val initializers: SetProperty<String>
    val exportFunctions: ListProperty<WasmFunction>
    val importFunctions: ListProperty<WasmFunction>
    val ignoredExports: SetProperty<String>
}

internal abstract class CodegenWorkAction : WorkAction<CodegenWorkParameters> {

    private val logger = Logging.getLogger(CodegenWorkAction::class.java)

    override fun execute() {
        val params = parameters
        val binaryFile = params.binary.get().asFile
        val info = moduleInfo(
            binaryFile.readBytes(),
            ModuleConfig(decodedCustomSections = setOf(CustomSection.Name)),
        ).expect("Failed to find module at path: ${binaryFile.absolutePath}")

        val options = BindingOptions(
            interfaceName = params.interfaceName.get(),
            packageName = params.packageName.get(),
            interfaceVisibility = BindgenInterfaceVisibility.valueOf(params.interfaceVisibility.get().name),
            generateTypesafeGlobalProperties = params.generateTypesafeGlobalProperties.get(),
            generateTypesafeMemoryProperties = params.generateTypesafeMemoryProperties.get(),
            wasi = params.wasi.get().toBindgen(),
            stacktraces = params.stacktraces.get(),
            allocator = params.allocator.orNull?.let { allocator ->
                BindgenExportedAllocator(allocator.allocationFunction, allocator.deallocationFunction)
            },
            initializers = params.initializers.get(),
            functions = params.exportFunctions.get().map { function -> function.toBindgen() },
            imports = params.importFunctions.get().map { function -> function.toBindgen() },
            ignoredExports = params.ignoredExports.get(),
        )
        val specs = BindingGenerator(PluginLogger(logger)).generate(info, options)

        val outputDirectory = params.outputDirectory.get().asFile
        outputDirectory.listFiles()?.forEach { stale ->
            check(stale.deleteRecursively()) { "Failed to delete stale generated source: ${stale.absolutePath}" }
        }
        specs.forEach { spec ->
            spec.writeTo(outputDirectory)
        }
    }
}

private fun WasiLinking.toBindgen(): BindgenWasiLinking {
    return when (this) {
        is WasiLinking.Disabled -> BindgenWasiLinking.Disabled
        is WasiLinking.Automatic -> BindgenWasiLinking.Automatic(initialize, generateExitCode)
    }
}

private fun WasmFunction.toBindgen() = BindgenWasmFunction(
    name = name,
    parameters = parameters.map { parameter ->
        BindgenFunctionParameterDefinition(
            name = parameter.name,
            type = parameter.type.toBindgen(),
            stringEncodingStrategy = parameter.stringEncodingStrategy?.toBindgen(),
            stringAllocationStrategy = parameter.stringAllocationStrategy?.let { strategy ->
                BindgenStringAllocationStrategy(strategy.freeAfterCall)
            },
        )
    },
    returnType = BindgenReturnTypeDefinition(
        type = returnType.type.toBindgen(),
        stringEncodingStrategy = returnType.stringEncodingStrategy?.toBindgen(),
    ),
    moduleName = moduleName,
)

private fun Type.toBindgen(): BindgenType = when (this) {
    is Scalar -> BindgenScalar.valueOf(name)
    Reference -> BindgenReference
    else -> UnknownType(this)
}

private class UnknownType(private val type: Type) : BindgenType {
    override fun toString(): String = type.toString()
}

private fun StringEncodingStrategy.toBindgen() = BindgenStringEncodingStrategy.valueOf(name)
