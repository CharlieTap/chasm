package io.github.charlietap.chasm.gradle

import org.gradle.api.file.ProjectLayout
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.SetProperty
import javax.inject.Inject

@ChasmDsl
abstract class WasmModule
    @Inject
    constructor(
        projectLayout: ProjectLayout,
        val name: String,
    ) {
        abstract val binary: RegularFileProperty
        abstract val packageName: Property<String>
        abstract val generateTypesafeGlobalProperties: Property<Boolean>
        abstract val generateTypesafeMemoryProperties: Property<Boolean>
        abstract val wasi: Property<WasiLinking>
        abstract val stacktraces: Property<Boolean>
        abstract val interfaceVisibility: Property<InterfaceVisibility>
        abstract val allocator: Property<ExportedAllocator>
        abstract val initializers: SetProperty<String>
        abstract val ignoredExports: SetProperty<String>
        abstract val exportFunctions: ListProperty<WasmFunction>
        abstract val importFunctions: ListProperty<WasmFunction>

        init {
            binary.convention(projectLayout.projectDirectory.file(DEFAULT_MODULE_FILE_PATH))
            generateTypesafeGlobalProperties.convention(false)
            generateTypesafeMemoryProperties.convention(false)
            wasi.convention(WasiLinking.Automatic())
            stacktraces.convention(false)
            interfaceVisibility.convention(InterfaceVisibility.INTERNAL)
        }

        fun exports(configuration: ExportsBuilder.() -> Unit) {
            ExportsBuilder(exportFunctions).configuration()
        }

        fun imports(configuration: ImportsBuilder.() -> Unit) {
            ImportsBuilder(importFunctions).configuration()
        }

        private companion object {
            const val DEFAULT_MODULE_FILE_PATH = "src/main/wasm/module.wasm"
        }
    }

@ChasmDsl
class ExportsBuilder internal constructor(
    private val functions: ListProperty<WasmFunction>,
) {
    fun function(
        name: String,
        configuration: WasmFunctionBuilder.() -> Unit,
    ) {
        functions.add(WasmFunctionBuilder(name, null).apply(configuration).build())
    }
}

@ChasmDsl
class ImportsBuilder internal constructor(
    private val functions: ListProperty<WasmFunction>,
) {
    fun function(
        name: String,
        module: String? = null,
        configuration: WasmFunctionBuilder.() -> Unit,
    ) {
        functions.add(WasmFunctionBuilder(name, module).apply(configuration).build())
    }
}
