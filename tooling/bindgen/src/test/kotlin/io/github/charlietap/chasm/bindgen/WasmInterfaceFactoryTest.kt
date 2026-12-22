package io.github.charlietap.chasm.bindgen

import io.github.charlietap.chasm.bindgen.StringEncodingStrategy
import io.github.charlietap.chasm.bindgen.fixture.FakeLogger
import io.github.charlietap.chasm.bindgen.fixture.NeverLogger
import io.github.charlietap.chasm.bindgen.fixture.aggregateType
import io.github.charlietap.chasm.bindgen.fixture.codegenConfig
import io.github.charlietap.chasm.bindgen.fixture.doubleScalarType
import io.github.charlietap.chasm.bindgen.fixture.field
import io.github.charlietap.chasm.bindgen.fixture.floatScalarType
import io.github.charlietap.chasm.bindgen.fixture.function
import io.github.charlietap.chasm.bindgen.fixture.functionParameter
import io.github.charlietap.chasm.bindgen.fixture.functionParameterDefinition
import io.github.charlietap.chasm.bindgen.fixture.functionProxy
import io.github.charlietap.chasm.bindgen.fixture.functionReturn
import io.github.charlietap.chasm.bindgen.fixture.generatedType
import io.github.charlietap.chasm.bindgen.fixture.integerScalarType
import io.github.charlietap.chasm.bindgen.fixture.longScalarType
import io.github.charlietap.chasm.bindgen.fixture.memoryBinding
import io.github.charlietap.chasm.bindgen.fixture.returnTypeDefinition
import io.github.charlietap.chasm.bindgen.fixture.stringScalarType
import io.github.charlietap.chasm.bindgen.fixture.unitScalarType
import io.github.charlietap.chasm.bindgen.fixture.wasmFunction
import io.github.charlietap.chasm.bindgen.fixture.wasmInterface
import io.github.charlietap.chasm.fixture.chasm.embedding.exportDefinition
import io.github.charlietap.chasm.fixture.chasm.embedding.importDefinition
import io.github.charlietap.chasm.fixture.chasm.embedding.moduleInfo
import io.github.charlietap.chasm.fixture.host.memoryIndex
import io.github.charlietap.chasm.fixture.runtime.type.functionExternalType
import io.github.charlietap.chasm.fixture.runtime.type.memoryExternalType
import io.github.charlietap.chasm.fixture.type.f32ValueType
import io.github.charlietap.chasm.fixture.type.f64ValueType
import io.github.charlietap.chasm.fixture.type.functionType
import io.github.charlietap.chasm.fixture.type.i32ValueType
import io.github.charlietap.chasm.fixture.type.i64ValueType
import io.github.charlietap.chasm.fixture.type.resultType
import kotlin.test.Test
import kotlin.test.assertEquals

class WasmInterfaceFactoryTest {

    @Test
    fun `detects enabled WASI Preview 1 imports`() {
        val actual = createInterface(
            config = codegenConfig(wasi = WasiLinking.Automatic()),
            info = moduleInfo(
                imports = listOf(
                    importDefinition(
                        moduleName = "wasi_snapshot_preview1",
                        entityName = "args_get",
                        type = functionExternalType(),
                    ),
                ),
            ),
        )

        assertEquals(true, actual.linksWasiPreview1)
    }

    @Test
    fun `does not link WASI when linking is disabled`() {
        val actual = createInterface(
            info = moduleInfo(
                imports = listOf(
                    importDefinition(
                        moduleName = "wasi_snapshot_preview1",
                        entityName = "args_get",
                        type = functionExternalType(),
                    ),
                ),
            ),
        )

        assertEquals(false, actual.linksWasiPreview1)
    }

    @Test
    fun `does not link WASI when the namespace is absent`() {
        val actual = createInterface(
            config = codegenConfig(wasi = WasiLinking.Automatic()),
            info = moduleInfo(
                imports = listOf(
                    importDefinition(
                        moduleName = "env",
                        entityName = "args_get",
                        type = functionExternalType(),
                    ),
                ),
            ),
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

        val actual = WasmInterfaceFactory()(
            interfaceName = "TestService",
            packageName = "com.test",
            config = codegenConfig(generateTypesafeMemoryProperties = true),
            info = info,
            allocator = null,
            initializers = emptySet(),
            wasmFunctions = emptyList(),
            ignoredExports = emptySet(),
            logger = NeverLogger,
        )

        val expected = wasmInterface(
            interfaceName = "TestService",
            packageName = "com.test",
            memories = listOf(
                memoryBinding(
                    name = "frame_buffer",
                    source = "frame_buffer",
                    exposed = true,
                ),
            ),
        )

        assertEquals(expected, actual)
    }

    private fun createInterface(
        config: CodegenConfig = codegenConfig(),
        info: io.github.charlietap.chasm.embedding.shapes.ModuleInfo,
    ): WasmInterface = WasmInterfaceFactory()(
        interfaceName = "TestService",
        packageName = "com.test",
        config = config,
        info = info,
        allocator = null,
        initializers = emptySet(),
        wasmFunctions = emptyList(),
        ignoredExports = emptySet(),
        logger = NeverLogger,
    )

    @Test
    fun `memory names do not collide with bindings or implementation properties`() {
        val info = moduleInfo(
            exports = listOf(
                exportDefinition(name = "memory", index = memoryIndex(), type = memoryExternalType()),
                exportDefinition(name = "_memory", index = memoryIndex(), type = memoryExternalType()),
                exportDefinition(name = "store", index = memoryIndex(), type = memoryExternalType()),
            ),
        )

        val actual = WasmInterfaceFactory()(
            interfaceName = "TestService",
            packageName = "com.test",
            config = codegenConfig(generateTypesafeMemoryProperties = true),
            info = info,
            allocator = null,
            initializers = emptySet(),
            wasmFunctions = emptyList(),
            ignoredExports = emptySet(),
            logger = NeverLogger,
        )

        val expected = wasmInterface(
            interfaceName = "TestService",
            packageName = "com.test",
            memories = listOf(
                memoryBinding(
                    name = "memory",
                    source = "memory",
                    backingName = "_memory",
                ),
                memoryBinding(
                    name = "_memory_",
                    source = "_memory",
                    backingName = "__memory",
                ),
                memoryBinding(
                    name = "store_",
                    source = "store",
                    backingName = "_store",
                ),
            ),
        )

        assertEquals(expected, actual)
    }

    @Test
    fun `memory names avoid only the properties of the targeted runtime`() {

        val info = moduleInfo(
            exports = listOf(
                exportDefinition(name = "tick", type = functionExternalType()),
                exportDefinition(
                    name = "add",
                    type = functionExternalType(
                        functionType = functionType(params = resultType(listOf(i32ValueType()))),
                    ),
                ),
                exportDefinition(name = "tickCall", index = memoryIndex(), type = memoryExternalType()),
                exportDefinition(name = "functionInputBuffer", index = memoryIndex(), type = memoryExternalType()),
                exportDefinition(name = "tickPreparedFunction", index = memoryIndex(), type = memoryExternalType()),
            ),
        )

        val memoryNames = CodegenRuntime.entries.associateWith { runtime ->
            val wasmInterface = createInterface(
                config = codegenConfig(generateTypesafeMemoryProperties = true, runtime = runtime),
                info = info,
            )
            wasmInterface.memories.map { memory -> memory.name }
        }

        assertEquals(listOf("tickCall", "functionInputBuffer_", "tickPreparedFunction_"), memoryNames[CodegenRuntime.PORTABLE_VM])
        assertEquals(listOf("tickCall_", "functionInputBuffer", "tickPreparedFunction"), memoryNames[CodegenRuntime.CHASM])
    }

    @Test
    fun `creates an unexposed default memory binding for string functions`() {
        val info = moduleInfo(
            exports = listOf(
                exportDefinition(
                    name = "read_string",
                    type = functionExternalType(
                        functionType = functionType(
                            results = resultType(listOf(i32ValueType(), i32ValueType())),
                        ),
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

        val actual = WasmInterfaceFactory()(
            interfaceName = "TestService",
            packageName = "com.test",
            config = codegenConfig(),
            info = info,
            allocator = null,
            initializers = emptySet(),
            wasmFunctions = listOf(stringFunction),
            ignoredExports = emptySet(),
            logger = NeverLogger,
        )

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
                    implementation = functionProxy("read_string"),
                ),
            ),
            memories = listOf(
                memoryBinding(
                    name = "memory",
                    source = "memory",
                    exposed = false,
                ),
            ),
        )

        assertEquals(expected, actual)
    }

    @Test
    fun `can generate a new type when the return type has multiple values`() {

        val packageName = "package name"
        val interfaceName = "interface name"
        val config = codegenConfig()
        val info = moduleInfo(
            exports = listOf(
                exportDefinition(
                    name = "multiple_return",
                    type = functionExternalType(
                        functionType = functionType(
                            results = resultType(
                                listOf(
                                    i32ValueType(),
                                    i64ValueType(),
                                    f32ValueType(),
                                    f64ValueType(),
                                ),
                            ),
                        ),
                    ),
                ),
            ),
        )
        val initializers = setOf(
            "foo",
            "bar",
        )

        val factory = WasmInterfaceFactory()
        val actual = factory(
            interfaceName = interfaceName,
            packageName = packageName,
            config = config,
            info = info,
            allocator = null,
            initializers = initializers,
            wasmFunctions = emptyList(),
            ignoredExports = emptySet(),
            logger = NeverLogger,
        )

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
            interfaceName = interfaceName,
            packageName = packageName,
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
                    implementation = functionProxy(
                        name = "multiple_return",
                    ),
                ),
            ),
        )
        assertEquals(expected, actual)
    }

    @Test
    fun `excludes allocator exports from interface`() {

        val packageName = "package name"
        val interfaceName = "interface name"
        val config = codegenConfig()

        val info = moduleInfo(
            exports = listOf(
                exportDefinition(
                    name = "_malloc",
                    type = functionExternalType(
                        functionType = functionType(
                            params = resultType(listOf(i32ValueType())),
                            results = resultType(listOf(i32ValueType())),
                        ),
                    ),
                ),
                exportDefinition(
                    name = "_free",
                    type = functionExternalType(
                        functionType = functionType(
                            params = resultType(listOf(i32ValueType())),
                            results = resultType(emptyList()),
                        ),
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

        val factory = WasmInterfaceFactory()
        val actual = factory(
            interfaceName = interfaceName,
            packageName = packageName,
            config = config,
            info = info,
            allocator = allocator,
            initializers = emptySet(),
            wasmFunctions = emptyList(),
            ignoredExports = emptySet(),
            logger = NeverLogger,
        )

        val expected = wasmInterface(
            interfaceName = interfaceName,
            packageName = packageName,
            initializers = emptySet(),
            types = emptyList(),
            functions = listOf(
                function(
                    name = "regularExport",
                    implementation = functionProxy(
                        name = "regular_export",
                    ),
                ),
            ),
            allocator = allocator,
        )

        assertEquals(expected, actual)
    }

    @Test
    fun `can generate a function from a given wasm function spec`() {

        val packageName = "package name"
        val interfaceName = "interface name"
        val config = codegenConfig()
        val info = moduleInfo(
            exports = listOf(
                exportDefinition(
                    name = "foo",
                    type = functionExternalType(
                        functionType = functionType(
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
                        ),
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

        val factory = WasmInterfaceFactory()
        val actual = factory(
            interfaceName = interfaceName,
            packageName = packageName,
            config = config,
            info = info,
            allocator = null,
            initializers = emptySet(),
            wasmFunctions = listOf(function),
            ignoredExports = emptySet(),
            logger = NeverLogger,
        )

        val expected = wasmInterface(
            interfaceName = interfaceName,
            packageName = packageName,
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
                    implementation = functionProxy(
                        name = "foo",
                    ),
                ),
            ),
        )
        assertEquals(expected, actual)
    }

    @Test
    fun `can ignore an export`() {

        val packageName = "package name"
        val interfaceName = "interface name"
        val config = codegenConfig()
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

        val factory = WasmInterfaceFactory()
        val actual = factory(
            interfaceName = interfaceName,
            packageName = packageName,
            config = config,
            info = info,
            allocator = null,
            initializers = emptySet(),
            wasmFunctions = emptyList(),
            ignoredExports = setOf("ignored"),
            logger = NeverLogger,
        )

        val expected = wasmInterface(
            interfaceName = interfaceName,
            packageName = packageName,
            initializers = emptySet(),
            types = emptyList(),
            functions = listOf(
                function(
                    name = "notIgnored",
                    implementation = functionProxy(
                        name = "not_ignored",
                    ),
                ),
            ),
        )
        assertEquals(expected, actual)
    }

    @Test
    fun `logs error and excludes function when string param spec mismatches wasm signature`() {

        val packageName = "package name"
        val interfaceName = "interface name"
        val config = codegenConfig()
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

        val factory = WasmInterfaceFactory()
        val actual = factory(
            interfaceName = interfaceName,
            packageName = packageName,
            config = config,
            info = info,
            allocator = null,
            initializers = emptySet(),
            wasmFunctions = listOf(function),
            ignoredExports = emptySet(),
            logger = logger,
        )

        val expected = wasmInterface(
            interfaceName = interfaceName,
            packageName = packageName,
            initializers = emptySet(),
            types = emptyList(),
            functions = emptyList(),
        )
        assertEquals(expected, actual)

        logger.expectExactlyOneErrorLog(
            "Failed to generate function foo because Function definition defines parameters [Number(numberType=I32), Number(numberType=I32)] but actual wasm function expects []",
        )
    }
}
