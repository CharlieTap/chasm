package io.github.charlietap.chasm.tooling.bindgen

import com.squareup.kotlinpoet.FileSpec
import io.github.charlietap.chasm.embedding.shapes.ModuleInfo

data class BindingOptions(
    val interfaceName: String,
    val packageName: String,
    val interfaceVisibility: InterfaceVisibility = InterfaceVisibility.INTERNAL,
    val generateTypesafeGlobalProperties: Boolean = false,
    val generateTypesafeMemoryProperties: Boolean = false,
    val wasi: WasiLinking = WasiLinking.Automatic(),
    val stacktraces: Boolean = false,
    val allocator: ExportedAllocator? = null,
    val initializers: Set<String> = emptySet(),
    val functions: List<WasmFunction> = emptyList(),
    val imports: List<WasmFunction> = emptyList(),
    val ignoredExports: Set<String> = emptySet(),
)

interface BindgenLogger {
    fun lifecycle(message: String)

    fun error(message: String)

    object None : BindgenLogger {
        override fun lifecycle(message: String) = Unit

        override fun error(message: String) = Unit
    }
}

/** Generates the typesafe Kotlin binding of a Wasm module. */
interface BindingGenerator {

    /** The interface of the module's exports and imports, and the implementation and factory that call them. */
    fun generate(info: ModuleInfo, options: BindingOptions): List<FileSpec>
}

fun BindingGenerator(logger: BindgenLogger = BindgenLogger.None): BindingGenerator = KotlinPoetBindingGenerator(logger)

private class KotlinPoetBindingGenerator(
    private val logger: BindgenLogger,
    private val wasmInterfaceFactory: WasmInterfaceFactory = WasmInterfaceFactory(),
    private val wasmInterfaceGenerator: WasmInterfaceGenerator = WasmInterfaceGenerator(),
) : BindingGenerator {

    override fun generate(info: ModuleInfo, options: BindingOptions): List<FileSpec> {

        val wasmInterface = wasmInterfaceFactory(info, options, logger)
        val memberNames = wasmInterface.functions.map(Function::name) + wasmInterface.properties.map(Property::name)

        require(!wasmInterface.exposesExitCode || EXIT_CODE_PROPERTY_NAME !in memberNames) {
            "The module exports $EXIT_CODE_PROPERTY_NAME, which generateExitCode also names. Leave the export out with ignoredExports."
        }

        return wasmInterfaceGenerator(wasmInterface, options.interfaceVisibility, options.stacktraces)
    }
}
