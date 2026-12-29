package io.github.charlietap.chasm.tooling.bindgen.fixture

import io.github.charlietap.chasm.tooling.bindgen.BindingOptions
import io.github.charlietap.chasm.tooling.bindgen.ExportedAllocator
import io.github.charlietap.chasm.tooling.bindgen.InterfaceVisibility
import io.github.charlietap.chasm.tooling.bindgen.WasiLinking
import io.github.charlietap.chasm.tooling.bindgen.WasmFunction

internal fun bindingOptions(
    interfaceName: String = "TestService",
    packageName: String = "com.test",
    interfaceVisibility: InterfaceVisibility = InterfaceVisibility.INTERNAL,
    generateTypesafeGlobalProperties: Boolean = false,
    generateTypesafeMemoryProperties: Boolean = false,
    wasi: WasiLinking = WasiLinking.Automatic(),
    stacktraces: Boolean = false,
    allocator: ExportedAllocator? = null,
    initializers: Set<String> = emptySet(),
    functions: List<WasmFunction> = emptyList(),
    imports: List<WasmFunction> = emptyList(),
    ignoredExports: Set<String> = emptySet(),
) = BindingOptions(
    interfaceName = interfaceName,
    packageName = packageName,
    interfaceVisibility = interfaceVisibility,
    generateTypesafeGlobalProperties = generateTypesafeGlobalProperties,
    generateTypesafeMemoryProperties = generateTypesafeMemoryProperties,
    wasi = wasi,
    stacktraces = stacktraces,
    allocator = allocator,
    initializers = initializers,
    functions = functions,
    imports = imports,
    ignoredExports = ignoredExports,
)
