package io.github.charlietap.chasm.tooling.bindgen

import io.github.charlietap.chasm.tooling.bindgen.fixture.doubleScalarType
import io.github.charlietap.chasm.tooling.bindgen.fixture.floatScalarType
import io.github.charlietap.chasm.tooling.bindgen.fixture.integerScalarType
import io.github.charlietap.chasm.tooling.bindgen.fixture.longScalarType
import io.github.charlietap.chasm.tooling.bindgen.fixture.property
import io.github.charlietap.chasm.tooling.bindgen.fixture.wasmInterface
import kotlin.test.Test

class GlobalCodegenTest {

    @Test
    fun `generates mutable global`() = assertGlobal(
        scenario = "MutableGlobal",
        properties = listOf(property("value", integerScalarType(), const = false, wasmName = "value")),
    )

    @Test
    fun `generates immutable global`() = assertGlobal(
        scenario = "ImmutableGlobal",
        properties = listOf(property("value", integerScalarType(), const = true, wasmName = "value")),
    )

    @Test
    fun `generates every numeric global type`() = assertGlobal(
        scenario = "NumericGlobals",
        properties = listOf(
            property("intValue", integerScalarType(), const = false, wasmName = "int_value"),
            property("longValue", longScalarType(), const = false, wasmName = "long_value"),
            property("floatValue", floatScalarType(), const = false, wasmName = "float_value"),
            property("doubleValue", doubleScalarType(), const = false, wasmName = "double_value"),
        ),
    )

    private fun assertGlobal(
        scenario: String,
        properties: List<Property>,
    ) {
        assertGenerates(
            category = "global",
            wasmInterface = wasmInterface(
                interfaceName = scenario,
                packageName = "com.test",
                properties = properties,
            ),
        )
    }
}
