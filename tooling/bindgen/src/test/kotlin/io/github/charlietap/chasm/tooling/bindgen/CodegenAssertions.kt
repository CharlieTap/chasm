package io.github.charlietap.chasm.tooling.bindgen

import com.goncalossilva.resources.Resource
import com.squareup.kotlinpoet.FileSpec
import io.github.charlietap.chasm.embedding.shapes.ModuleInfo
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.tooling.bindgen.fixture.NeverLogger
import kotlin.test.assertEquals

internal fun assertGenerates(
    category: String,
    wasmInterface: WasmInterface,
    visibility: InterfaceVisibility = InterfaceVisibility.PUBLIC,
    stacktraces: Boolean = false,
) {
    assertGoldens(
        category = category,
        interfaceName = wasmInterface.interfaceName,
        files = WasmInterfaceGenerator()(wasmInterface, visibility, stacktraces),
    )
}

internal fun assertGenerates(
    category: String,
    info: ModuleInfo,
    options: BindingOptions,
    logger: BindgenLogger = NeverLogger,
) {
    assertGoldens(
        category = category,
        interfaceName = options.interfaceName,
        files = BindingGenerator(logger).generate(info, options),
    )
}

internal fun moduleInfoOf(module: String): ModuleInfo {
    return moduleInfo(moduleBytes(module)).expect("$module should decode")
}

private fun moduleBytes(module: String): ByteArray {
    return checkNotNull(BindingGenerator::class.java.getResourceAsStream("/modules/$module.wasm")) { "missing module $module" }
        .use { stream -> stream.readBytes() }
}

private fun assertGoldens(
    category: String,
    interfaceName: String,
    files: List<FileSpec>,
) {
    assertEquals(listOf(interfaceName, interfaceName + "Impl"), files.map(FileSpec::name))
    assertGolden("codegen/interface/$category/$interfaceName.kt.txt", files.first().toString())
    assertGolden("codegen/implementation/$category/${interfaceName}Impl.kt.txt", files.last().toString())
}

private fun assertGolden(
    path: String,
    actual: String,
) {
    assertEquals(
        Resource(path).readText(),
        actual,
        "Generated source did not match $path",
    )
}
