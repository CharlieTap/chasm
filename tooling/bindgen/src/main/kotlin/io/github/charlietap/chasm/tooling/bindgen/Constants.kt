package io.github.charlietap.chasm.tooling.bindgen

import com.squareup.kotlinpoet.ClassName
import com.squareup.kotlinpoet.MemberName

private const val BINDGEN_PACKAGE = "io.github.charlietap.chasm.bindgen"

internal val MEMORY_CLASS_NAME = ClassName(BINDGEN_PACKAGE, "Memory")
internal val MODULE_INSTANCE_CLASS_NAME = ClassName(BINDGEN_PACKAGE, "ModuleInstance")
internal val UNBOXED_CALL_CLASS_NAME = ClassName(BINDGEN_PACKAGE, "UnboxedCall")
internal val GLOBAL_CLASS_NAME = ClassName(BINDGEN_PACKAGE, "Global")
internal val FUNCTION_IMPORT_CLASS_NAME = ClassName(BINDGEN_PACKAGE, "FunctionImport")
internal val WASM32_ALLOCATOR_CLASS_NAME = ClassName(BINDGEN_PACKAGE, "Wasm32Allocator")
internal val INSTANTIATE_FUNCTION = MemberName(BINDGEN_PACKAGE, "instantiate")

internal val WASI_CONFIG_CLASS_NAME = ClassName("io.github.charlietap.chasm.system1", "WasiConfig")
internal val INTERNAL_CHASM_API_CLASS_NAME = ClassName("io.github.charlietap.chasm", "InternalChasmApi")

internal const val BINARY_PARAMETER_NAME = "binary"
internal const val IMPORTS_PARAMETER_NAME = "imports"
internal const val WASI_CONFIG_PARAMETER_NAME = "wasiConfig"
internal const val IMPORTS_INTERFACE_NAME = "Imports"
internal const val INSTANCE_NAME = "instance"
internal const val MODULE_INSTANCE_NAME = "moduleInstance"
internal const val EXIT_CODE_PROPERTY_NAME = "exitCode"
internal const val DEFAULT_MEMORY_EXPORT_NAME = "memory"
internal const val WASI_PREVIEW1_MODULE_NAME = "wasi_snapshot_preview1"
