package io.github.charlietap.chasm.tooling.bindgen

import io.github.charlietap.chasm.fixture.type.f32ValueType
import io.github.charlietap.chasm.tooling.bindgen.fixture.aggregateType
import io.github.charlietap.chasm.tooling.bindgen.fixture.field
import io.github.charlietap.chasm.tooling.bindgen.fixture.floatScalarType
import io.github.charlietap.chasm.tooling.bindgen.fixture.function
import io.github.charlietap.chasm.tooling.bindgen.fixture.functionReturn
import io.github.charlietap.chasm.tooling.bindgen.fixture.generatedType
import io.github.charlietap.chasm.tooling.bindgen.fixture.wasmInterface
import kotlin.test.Test

class ConstructionCodegenTest {

    @Test
    fun `generates construction`() = assertGenerates(
        category = "construction",
        wasmInterface = wasmInterface(
            interfaceName = "Construction",
            packageName = PACKAGE_NAME,
        ),
    )

    @Test
    fun `generates construction with stacktraces`() = assertGenerates(
        category = "construction",
        wasmInterface = wasmInterface(
            interfaceName = "Stacktraces",
            packageName = PACKAGE_NAME,
        ),
        stacktraces = true,
    )

    @Test
    fun `generates WASI Preview 1 construction`() = assertGenerates(
        category = "construction",
        wasmInterface = wasmInterface(
            interfaceName = "WasiPreview1Construction",
            packageName = PACKAGE_NAME,
            linksWasiPreview1 = true,
        ),
    )

    @Test
    fun `generates the exit code of a WASI Preview 1 module`() = assertGenerates(
        category = "construction",
        wasmInterface = wasmInterface(
            interfaceName = "WasiExitCode",
            packageName = PACKAGE_NAME,
            linksWasiPreview1 = true,
            exposesExitCode = true,
        ),
    )

    @Test
    fun `runs a WASI Preview 1 reactor initializer before the configured initializers`() = assertGenerates(
        category = "construction",
        info = moduleInfoOf("wasi_reactor"),
        options = BindingOptions(
            interfaceName = "WasiReactor",
            packageName = PACKAGE_NAME,
            initializers = setOf("warm_up"),
        ),
    )

    @Test
    fun `leaves a WASI Preview 1 reactor initializer to the caller`() = assertGenerates(
        category = "construction",
        info = moduleInfoOf("wasi_reactor"),
        options = BindingOptions(
            interfaceName = "WasiReactorManual",
            packageName = PACKAGE_NAME,
            wasi = WasiLinking.Automatic(initialize = false),
            initializers = setOf("warm_up"),
        ),
    )

    @Test
    fun `generates initializers`() = assertGenerates(
        category = "construction",
        wasmInterface = wasmInterface(
            interfaceName = "Initializers",
            packageName = PACKAGE_NAME,
            initializers = linkedSetOf("initialize", "start"),
        ),
    )

    @Test
    fun `generates internal visibility`() = assertVisibility("InternalVisibility", InterfaceVisibility.INTERNAL)

    @Test
    fun `generates public visibility`() = assertVisibility("PublicVisibility", InterfaceVisibility.PUBLIC)

    private fun assertVisibility(
        scenario: String,
        visibility: InterfaceVisibility,
    ) {

        val position = generatedType("PositionResult", listOf(field("r0", floatScalarType()), field("r1", floatScalarType())))

        assertGenerates(
            category = "construction",
            wasmInterface = wasmInterface(
                interfaceName = scenario,
                packageName = PACKAGE_NAME,
                types = listOf(position),
                functions = listOf(
                    function(
                        name = "position",
                        returns = functionReturn(aggregateType(position)),
                        resultTypes = listOf(f32ValueType(), f32ValueType()),
                        wasmName = "position",
                    ),
                ),
            ),
            visibility = visibility,
        )
    }

    private companion object {
        const val PACKAGE_NAME = "com.test"
    }
}
