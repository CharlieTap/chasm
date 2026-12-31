package io.github.charlietap.chasm.tooling.bindgen

import io.github.charlietap.chasm.embedding.shapes.FunctionNameData
import io.github.charlietap.chasm.fixture.chasm.embedding.exportDefinition
import io.github.charlietap.chasm.fixture.chasm.embedding.importDefinition
import io.github.charlietap.chasm.fixture.chasm.embedding.moduleInfo
import io.github.charlietap.chasm.fixture.host.memoryIndex
import io.github.charlietap.chasm.fixture.runtime.type.functionExternalType
import io.github.charlietap.chasm.fixture.runtime.type.globalExternalType
import io.github.charlietap.chasm.fixture.runtime.type.memoryExternalType
import io.github.charlietap.chasm.fixture.type.f32ValueType
import io.github.charlietap.chasm.fixture.type.f64ValueType
import io.github.charlietap.chasm.fixture.type.functionType
import io.github.charlietap.chasm.fixture.type.globalType
import io.github.charlietap.chasm.fixture.type.i32ValueType
import io.github.charlietap.chasm.fixture.type.i64ValueType
import io.github.charlietap.chasm.fixture.type.resultType
import io.github.charlietap.chasm.tooling.bindgen.StringEncodingStrategy
import io.github.charlietap.chasm.tooling.bindgen.fixture.FakeLogger
import io.github.charlietap.chasm.tooling.bindgen.fixture.NeverLogger
import io.github.charlietap.chasm.tooling.bindgen.fixture.aggregateType
import io.github.charlietap.chasm.tooling.bindgen.fixture.bindingOptions
import io.github.charlietap.chasm.tooling.bindgen.fixture.doubleScalarType
import io.github.charlietap.chasm.tooling.bindgen.fixture.field
import io.github.charlietap.chasm.tooling.bindgen.fixture.floatScalarType
import io.github.charlietap.chasm.tooling.bindgen.fixture.function
import io.github.charlietap.chasm.tooling.bindgen.fixture.functionImport
import io.github.charlietap.chasm.tooling.bindgen.fixture.functionParameter
import io.github.charlietap.chasm.tooling.bindgen.fixture.functionParameterDefinition
import io.github.charlietap.chasm.tooling.bindgen.fixture.functionReturn
import io.github.charlietap.chasm.tooling.bindgen.fixture.generatedType
import io.github.charlietap.chasm.tooling.bindgen.fixture.integerScalarType
import io.github.charlietap.chasm.tooling.bindgen.fixture.longScalarType
import io.github.charlietap.chasm.tooling.bindgen.fixture.memoryBinding
import io.github.charlietap.chasm.tooling.bindgen.fixture.returnTypeDefinition
import io.github.charlietap.chasm.tooling.bindgen.fixture.stringScalarType
import io.github.charlietap.chasm.tooling.bindgen.fixture.unitScalarType
import io.github.charlietap.chasm.tooling.bindgen.fixture.wasmFunction
import io.github.charlietap.chasm.tooling.bindgen.fixture.wasmInterface
import io.github.charlietap.chasm.type.ext.definedType
import kotlin.test.Test
import kotlin.test.assertEquals

class WasmInterfaceFactoryTest {

    @Test
    fun `detects enabled WASI Preview 1 imports`() {
        val actual = WasmInterfaceFactory()(
            info = moduleInfo(
                imports = listOf(
                    importDefinition(
                        moduleName = "wasi_snapshot_preview1",
                        entityName = "args_get",
                        type = functionExternalType(),
                    ),
                ),
            ),
            options = bindingOptions(),
            logger = NeverLogger,
        )

        assertEquals(true, actual.linksWasiPreview1)
    }

    @Test
    fun `does not link WASI when linking is disabled`() {
        val actual = WasmInterfaceFactory()(
            info = moduleInfo(
                imports = listOf(
                    importDefinition(
                        moduleName = "wasi_snapshot_preview1",
                        entityName = "args_get",
                        type = functionExternalType(),
                    ),
                ),
            ),
            options = bindingOptions(wasi = WasiLinking.Disabled),
            logger = NeverLogger,
        )

        assertEquals(false, actual.linksWasiPreview1)
    }

    @Test
    fun `does not link WASI when the namespace is absent`() {
        val actual = WasmInterfaceFactory()(
            info = moduleInfo(
                imports = listOf(
                    importDefinition(
                        moduleName = "env",
                        entityName = "args_get",
                        type = functionExternalType(),
                    ),
                ),
            ),
            options = bindingOptions(),
            logger = NeverLogger,
        )

        assertEquals(false, actual.linksWasiPreview1)
    }

    @Test
    fun `can generate properties for exported memories`() {
        val info = moduleInfo(
            exports = listOf(
                exportDefinition(
                    name = "frame_buffer",
                    index = memoryIndex(),
                    type = memoryExternalType(),
                ),
            ),
        )

        val actual = WasmInterfaceFactory()(info, bindingOptions(generateTypesafeMemoryProperties = true), NeverLogger)

        val expected = wasmInterface(
            interfaceName = "TestService",
            packageName = "com.test",
            memories = listOf(
                memoryBinding(
                    name = "frame_buffer",
                    wasmName = "frame_buffer",
                    exposed = true,
                ),
            ),
        )

        assertEquals(expected, actual)
    }

    @Test
    fun `memories keep their own names when the implementation uses the same ones`() {

        val info = moduleInfo(
            exports = listOf(
                exportDefinition(name = "tick", type = functionExternalType()),
                exportDefinition(name = "tickCall", index = memoryIndex(), type = memoryExternalType()),
                exportDefinition(name = "allocator", index = memoryIndex(), type = memoryExternalType()),
            ),
        )

        val actual = WasmInterfaceFactory()(info, bindingOptions(generateTypesafeMemoryProperties = true), NeverLogger)

        assertEquals(listOf("tickCall", "allocator"), actual.memories.map { memory -> memory.name })
    }

    @Test
    fun `creates an unexposed default memory binding for string functions`() {
        val info = moduleInfo(
            exports = listOf(
                exportDefinition(
                    name = "read_string",
                    type = functionExternalType(
                        definedType = functionType(
                            results = resultType(listOf(i32ValueType(), i32ValueType())),
                        ).definedType(),
                    ),
                ),
                exportDefinition(
                    name = "memory",
                    index = memoryIndex(),
                    type = memoryExternalType(),
                ),
            ),
        )
        val stringFunction = wasmFunction(
            name = "read_string",
            returnType = returnTypeDefinition(
                type = stringScalarType(),
                stringEncodingStrategy = StringEncodingStrategy.POINTER_AND_LENGTH,
            ),
        )

        val actual = WasmInterfaceFactory()(info, bindingOptions(functions = listOf(stringFunction)), NeverLogger)

        val expected = wasmInterface(
            interfaceName = "TestService",
            packageName = "com.test",
            functions = listOf(
                function(
                    name = "readString",
                    returns = functionReturn(
                        type = stringScalarType(),
                        stringEncodingStrategy = StringEncodingStrategy.POINTER_AND_LENGTH,
                    ),
                    resultTypes = listOf(i32ValueType(), i32ValueType()),
                    wasmName = "read_string",
                ),
            ),
            memories = listOf(
                memoryBinding(
                    name = "_memory",
                    wasmName = "memory",
                    exposed = false,
                ),
            ),
        )

        assertEquals(expected, actual)
    }

    @Test
    fun `can generate a new type when the return type has multiple values`() {

        val info = moduleInfo(
            exports = listOf(
                exportDefinition(
                    name = "multiple_return",
                    type = functionExternalType(
                        definedType = functionType(
                            results = resultType(
                                listOf(
                                    i32ValueType(),
                                    i64ValueType(),
                                    f32ValueType(),
                                    f64ValueType(),
                                ),
                            ),
                        ).definedType(),
                    ),
                ),
            ),
        )
        val initializers = setOf(
            "foo",
            "bar",
        )

        val actual = WasmInterfaceFactory()(info, bindingOptions(initializers = initializers), NeverLogger)

        val type = generatedType(
            name = "MultipleReturnResult",
            fields = listOf(
                field(
                    name = "r0",
                    type = integerScalarType(),
                ),
                field(
                    name = "r1",
                    type = longScalarType(),
                ),
                field(
                    name = "r2",
                    type = floatScalarType(),
                ),
                field(
                    name = "r3",
                    type = doubleScalarType(),
                ),
            ),
        )

        val expected = wasmInterface(
            interfaceName = "TestService",
            packageName = "com.test",
            initializers = initializers,
            types = listOf(
                type,
            ),
            functions = listOf(
                function(
                    name = "multipleReturn",
                    returns = functionReturn(
                        aggregateType(
                            generated = type,
                        ),
                    ),
                    resultTypes = listOf(
                        i32ValueType(),
                        i64ValueType(),
                        f32ValueType(),
                        f64ValueType(),
                    ),
                    wasmName = "multiple_return",
                ),
            ),
        )
        assertEquals(expected, actual)
    }

    @Test
    fun `excludes allocator exports from interface`() {

        val info = moduleInfo(
            exports = listOf(
                exportDefinition(
                    name = "_malloc",
                    type = functionExternalType(
                        definedType = functionType(
                            params = resultType(listOf(i32ValueType())),
                            results = resultType(listOf(i32ValueType())),
                        ).definedType(),
                    ),
                ),
                exportDefinition(
                    name = "_free",
                    type = functionExternalType(
                        definedType = functionType(
                            params = resultType(listOf(i32ValueType())),
                            results = resultType(emptyList()),
                        ).definedType(),
                    ),
                ),
                exportDefinition(
                    name = "regular_export",
                    type = functionExternalType(),
                ),
            ),
        )

        val allocator = ExportedAllocator(
            allocationFunction = "_malloc",
            deallocationFunction = "_free",
        )

        val actual = WasmInterfaceFactory()(info, bindingOptions(allocator = allocator), NeverLogger)

        val expected = wasmInterface(
            interfaceName = "TestService",
            packageName = "com.test",
            initializers = emptySet(),
            types = emptyList(),
            functions = listOf(
                function(
                    name = "regularExport",
                    wasmName = "regular_export",
                ),
            ),
            allocator = allocator,
        )

        assertEquals(expected, actual)
    }

    @Test
    fun `can generate a function from a given wasm function spec`() {

        val info = moduleInfo(
            exports = listOf(
                exportDefinition(
                    name = "foo",
                    type = functionExternalType(
                        definedType = functionType(
                            params = resultType(
                                listOf(
                                    i32ValueType(),
                                    i32ValueType(),
                                ),
                            ),
                            results = resultType(
                                listOf(
                                    i32ValueType(),
                                ),
                            ),
                        ).definedType(),
                    ),
                ),
            ),
        )

        val function = wasmFunction(
            name = "foo",
            parameters = listOf(
                functionParameterDefinition(
                    name = "a",
                    type = integerScalarType(),
                ),
                functionParameterDefinition(
                    name = "b",
                    type = integerScalarType(),
                ),
            ),
            returnType = returnTypeDefinition(
                type = integerScalarType(),
            ),
        )

        val actual = WasmInterfaceFactory()(info, bindingOptions(functions = listOf(function)), NeverLogger)

        val expected = wasmInterface(
            interfaceName = "TestService",
            packageName = "com.test",
            initializers = emptySet(),
            types = emptyList(),
            functions = listOf(
                function(
                    name = "foo",
                    params = listOf(
                        functionParameter(
                            name = "a",
                            type = integerScalarType(),
                        ),
                        functionParameter(
                            name = "b",
                            type = integerScalarType(),
                        ),
                    ),
                    returns = functionReturn(
                        integerScalarType(),
                    ),
                    resultTypes = listOf(
                        i32ValueType(),
                    ),
                    wasmName = "foo",
                ),
            ),
        )
        assertEquals(expected, actual)
    }

    @Test
    fun `can ignore an export`() {

        val info = moduleInfo(
            exports = listOf(
                exportDefinition(
                    name = "not_ignored",
                    type = functionExternalType(),
                ),
                exportDefinition(
                    name = "ignored",
                    type = functionExternalType(),
                ),
            ),
        )

        val actual = WasmInterfaceFactory()(info, bindingOptions(ignoredExports = setOf("ignored")), NeverLogger)

        val expected = wasmInterface(
            interfaceName = "TestService",
            packageName = "com.test",
            initializers = emptySet(),
            types = emptyList(),
            functions = listOf(
                function(
                    name = "notIgnored",
                    wasmName = "not_ignored",
                ),
            ),
        )
        assertEquals(expected, actual)
    }

    @Test
    fun `logs error and excludes function when string param spec mismatches wasm signature`() {

        val info = moduleInfo(
            exports = listOf(
                exportDefinition(
                    name = "foo",
                ),
            ),
        )

        val function = wasmFunction(
            name = "foo",
            parameters = listOf(
                functionParameterDefinition(
                    name = "s",
                    type = stringScalarType(),
                    stringEncodingStrategy = StringEncodingStrategy.POINTER_AND_LENGTH,
                ),
            ),
            returnType = returnTypeDefinition(
                type = unitScalarType(),
            ),
        )

        val logger = FakeLogger()

        val actual = WasmInterfaceFactory()(info, bindingOptions(functions = listOf(function)), logger)

        val expected = wasmInterface(
            interfaceName = "TestService",
            packageName = "com.test",
            initializers = emptySet(),
            types = emptyList(),
            functions = emptyList(),
        )
        assertEquals(expected, actual)

        logger.expectExactlyOneErrorLog(
            "Failed to generate function foo because Function definition defines parameters [Number(numberType=I32), Number(numberType=I32)] but actual wasm function expects []",
        )
    }

    @Test
    fun `leaves out exports whose Kotlin declarations are already taken`() {
        val logger = FakeLogger()
        val unary = functionExternalType(functionType(params = resultType(listOf(i32ValueType()))).definedType())
        val actual = WasmInterfaceFactory()(
            info = moduleInfo(
                exports = listOf(
                    exportDefinition(name = "get_value", type = unary),
                    exportDefinition(name = "getValue", type = unary),
                    exportDefinition(name = "get.value", type = functionExternalType()),
                    exportDefinition(name = "high_score", type = globalExternalType(globalType(i32ValueType()))),
                    exportDefinition(name = "highScore", type = globalExternalType(globalType(i32ValueType()))),
                ),
            ),
            options = bindingOptions(generateTypesafeGlobalProperties = true),
            logger = logger,
        )

        assertEquals(listOf("get_value", "get.value"), actual.functions.map(Function::wasmName))
        assertEquals(listOf("high_score"), actual.properties.map(Property::wasmName))
        logger.expectErrorLogs(
            listOf(
                "Failed to generate function getValue because another function is already called getValue with the same parameters",
                "Failed to generate global highScore because another global is already called highScore",
            ),
        )
    }

    @Test
    fun `leaves out an export whose name has no characters Kotlin can use`() {
        val logger = FakeLogger()
        val info = moduleInfo(exports = listOf(exportDefinition(name = "_", type = functionExternalType())))
        val actual = WasmInterfaceFactory()(info, bindingOptions(), logger)

        assertEquals(emptyList(), actual.functions)
        logger.expectExactlyOneErrorLog("Failed to generate function _ because its name has no characters Kotlin can use")
    }

    @Test
    fun `numbers parameters that share a name`() {
        val type = functionType(params = resultType(listOf(i32ValueType(), i32ValueType(), i32ValueType())))
        val nameData = FunctionNameData(name = "sum", localNames = listOf("value", "value", "count", "value"))
        val info = moduleInfo(exports = listOf(exportDefinition(name = "sum", type = functionExternalType(type.definedType()), nameData = nameData)))
        val actual = WasmInterfaceFactory()(info, bindingOptions(), NeverLogger)

        assertEquals(listOf("p0", "p1", "count"), actual.functions.single().params.map(FunctionParameter::name))
    }

    @Test
    fun `leaves out imports whose Kotlin declarations are already taken`() {
        val logger = FakeLogger()
        val actual = WasmInterfaceFactory()(
            info = moduleInfo(
                imports = listOf(
                    functionImport("audio", "play"),
                    functionImport("audio", "audio_play"),
                    functionImport("video", "play"),
                    functionImport("env", "log_it"),
                    functionImport("env", "logIt"),
                ),
            ),
            options = bindingOptions(),
            logger = logger,
        )

        assertEquals(
            listOf("audioPlay", "videoPlay", "logIt"),
            actual.imports.flatMap(ImportGroup::functions).map { import -> import.function.name },
        )
        logger.expectErrorLogs(
            listOf(
                "Failed to generate import audio.audio_play because another import is already called audioPlay with the same parameters",
                "Failed to generate import env.logIt because another import is already called logIt with the same parameters",
            ),
        )
    }
}
