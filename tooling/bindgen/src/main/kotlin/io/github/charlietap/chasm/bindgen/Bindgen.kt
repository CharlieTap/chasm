package io.github.charlietap.chasm.bindgen

import com.squareup.kotlinpoet.FileSpec
import io.github.charlietap.chasm.config.MemoryLimits
import io.github.charlietap.chasm.embedding.shapes.ModuleInfo

data class BindingOptions(
    val interfaceName: String,
    val packageName: String,
    val config: CodegenConfig = CodegenConfig(),
    val interfaceVisibility: InterfaceVisibility = InterfaceVisibility.PUBLIC,
    val implementationVisibility: ImplementationVisibility = ImplementationVisibility.PRIVATE,
    val factoryVisibility: FactoryVisibility = FactoryVisibility.PUBLIC,
    val allocator: ExportedAllocator? = null,
    val initializers: Set<String> = emptySet(),
    val functions: List<WasmFunction> = emptyList(),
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

    /** The interface of the module's exports, and the implementation and factory that call them. */
    fun generate(info: ModuleInfo, options: BindingOptions): List<FileSpec>
}

fun BindingGenerator(logger: BindgenLogger = BindgenLogger.None): BindingGenerator = KotlinPoetBindingGenerator(logger)

private class KotlinPoetBindingGenerator(
    private val logger: BindgenLogger,
) : BindingGenerator {

    override fun generate(info: ModuleInfo, options: BindingOptions): List<FileSpec> {
        val config = options.config
        val tier = config.executionTier
        require(config.wasi !is WasiLinking.Automatic || config.runtime == CodegenRuntime.CHASM) {
            "WasiLinking.Automatic requires CodegenRuntime.CHASM because the WASI binding uses " +
                "Chasm's direct host-function API."
        }
        require(config.runtime == CodegenRuntime.CHASM || tier is ExecutionTier.Interpreter) {
            "ExecutionTier.Compiled requires CodegenRuntime.CHASM because it runs on " +
                "Chasm's own runtime."
        }
        require(config.runtime == CodegenRuntime.CHASM || !config.usesStoreSettings) {
            "runtimeConfig requires CodegenRuntime.CHASM because it configures Chasm's store"
        }
        val compiledSettingsOnly = config.runtimeConfig.limits.memory == MemoryLimits() && !config.runtimeConfig.stacktraces
        require(tier !is ExecutionTier.Compiled || compiledSettingsOnly) {
            "a compiled module's runtime settings are fixed when it is compiled: set them in CompileConfig.runtime. " +
                "For ExecutionTier.Compiled, runtimeConfig may only set limits.cpu and interrupts, which shape the generated store controls"
        }
        val gcStringFunctions = options.functions.filter { function ->
            function.parameters.any { parameter -> parameter.stringEncodingStrategy.storedInGcArray } ||
                function.returnType.stringEncodingStrategy.storedInGcArray
        }
        require(tier.managed || gcStringFunctions.isEmpty()) {
            "StringEncodingStrategy.GC_UTF16_ARRAY and GC_UTF8_ARRAY require ExecutionTier.Compiled, but " +
                "${gcStringFunctions.joinToString { function -> function.name }} use them."
        }
        val freedGcStringFunctions = options.functions.filter { function ->
            function.parameters.any { parameter ->
                parameter.stringEncodingStrategy.storedInGcArray && parameter.stringAllocationStrategy?.freeAfterCall == true
            }
        }
        require(freedGcStringFunctions.isEmpty()) {
            "freeAfterCall does not apply to GC_UTF16_ARRAY or GC_UTF8_ARRAY strings because the GC owns the array, but " +
                "${freedGcStringFunctions.joinToString { function -> function.name }} set it."
        }
        val source = (tier as? ExecutionTier.Compiled)?.module
        if (source is CompiledSource.Generated) {
            require(QUALIFIED_CLASS_NAME.matches(source.className)) {
                "className must name a class as Kotlin source does, such as com.example.parser.ParserModule: " +
                    "\"${source.className}\" is not one."
            }
        }
        val wasmInterface = WasmInterfaceFactory()(
            interfaceName = options.interfaceName,
            packageName = options.packageName,
            config = options.config,
            info = info,
            allocator = options.allocator,
            initializers = options.initializers,
            wasmFunctions = options.functions,
            ignoredExports = options.ignoredExports,
            logger = logger,
        )
        val controls = config.storeControls.map { control -> control.name }
        val functionNames = wasmInterface.functions.map { function -> function.name }
        val clashes = functionNames.filter { name -> name in controls }
        require(clashes.isEmpty()) {
            "The module exports ${clashes.distinct().joinToString()}, which the generated store controls also " +
                "name. Leave the export out with ignoredExports."
        }
        val memberNames = functionNames + wasmInterface.properties.map { property -> property.name }
        require(!wasmInterface.exposesExitCode || EXIT_CODE_PROPERTY_NAME !in memberNames) {
            "The module exports $EXIT_CODE_PROPERTY_NAME, which generateExitCode also names. Leave the export out with ignoredExports."
        }
        require(!wasmInterface.exposesExitCode || wasmInterface.properties.none { property -> property.name == WASI_PROPERTY_NAME }) {
            "The module exports a global named $WASI_PROPERTY_NAME, which generateExitCode also needs. " +
                "Leave the export out with ignoredExports."
        }
        return WasmInterfaceGenerator()(
            interfaceVisibility = options.interfaceVisibility,
            implementationVisibility = options.implementationVisibility,
            factoryVisibility = options.factoryVisibility,
            wasmInterface = wasmInterface,
            config = config,
        )
    }
}

private val QUALIFIED_CLASS_NAME = Regex("[A-Za-z_][A-Za-z0-9_]*(\\.[A-Za-z_][A-Za-z0-9_]*)*")
