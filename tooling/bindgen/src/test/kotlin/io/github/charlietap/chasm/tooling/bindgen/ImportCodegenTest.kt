package io.github.charlietap.chasm.tooling.bindgen

import io.github.charlietap.chasm.embedding.shapes.ImportDefinition
import io.github.charlietap.chasm.fixture.chasm.embedding.importDefinition
import io.github.charlietap.chasm.fixture.chasm.embedding.moduleInfo
import io.github.charlietap.chasm.fixture.runtime.type.globalExternalType
import io.github.charlietap.chasm.fixture.runtime.type.memoryExternalType
import io.github.charlietap.chasm.fixture.runtime.type.tableExternalType
import io.github.charlietap.chasm.fixture.runtime.type.tagExternalType
import io.github.charlietap.chasm.fixture.type.externHeapType
import io.github.charlietap.chasm.fixture.type.f32ValueType
import io.github.charlietap.chasm.fixture.type.f64ValueType
import io.github.charlietap.chasm.fixture.type.i32ValueType
import io.github.charlietap.chasm.fixture.type.i64ValueType
import io.github.charlietap.chasm.fixture.type.refNonNullReferenceType
import io.github.charlietap.chasm.fixture.type.refNullReferenceType
import io.github.charlietap.chasm.fixture.type.referenceValueType
import io.github.charlietap.chasm.tooling.bindgen.fixture.FakeLogger
import io.github.charlietap.chasm.tooling.bindgen.fixture.NeverLogger
import io.github.charlietap.chasm.tooling.bindgen.fixture.bindingOptions
import io.github.charlietap.chasm.tooling.bindgen.fixture.functionImport
import io.github.charlietap.chasm.tooling.bindgen.fixture.functionParameterDefinition
import io.github.charlietap.chasm.tooling.bindgen.fixture.integerScalarType
import io.github.charlietap.chasm.tooling.bindgen.fixture.returnTypeDefinition
import io.github.charlietap.chasm.tooling.bindgen.fixture.stringScalarType
import io.github.charlietap.chasm.tooling.bindgen.fixture.unitScalarType
import io.github.charlietap.chasm.tooling.bindgen.fixture.wasmFunction
import io.github.charlietap.chasm.type.ValueType
import kotlin.test.Test

class ImportCodegenTest {

    @Test
    fun `generates the imports of one module`() = assertImports(
        options = bindingOptions(interfaceName = "SingleModuleImports"),
        imports = listOf(
            functionImport("env", "tick"),
            functionImport(
                moduleName = "env",
                entityName = "mix_values",
                params = listOf(i32ValueType(), i64ValueType(), f32ValueType(), f64ValueType()),
                results = listOf(f64ValueType()),
            ),
        ),
    )

    @Test
    fun `generates described imports`() = assertImports(
        options = bindingOptions(
            interfaceName = "DescribedImports",
            imports = listOf(
                wasmFunction(
                    name = "load_level",
                    parameters = listOf(
                        functionParameterDefinition("level", integerScalarType()),
                        functionParameterDefinition("buffer", integerScalarType()),
                    ),
                    returnType = returnTypeDefinition(integerScalarType()),
                ),
                wasmFunction(
                    name = "present",
                    parameters = listOf(functionParameterDefinition("instance", integerScalarType())),
                    returnType = returnTypeDefinition(unitScalarType()),
                ),
            ),
        ),
        imports = listOf(
            functionImport("env", "load_level", params = listOf(i32ValueType(), i32ValueType()), results = listOf(i32ValueType())),
            functionImport("env", "present", params = listOf(i32ValueType())),
        ),
    )

    @Test
    fun `generates import strings`() = assertImports(
        options = bindingOptions(
            interfaceName = "ImportStrings",
            imports = StringEncodingStrategy.entries.map { encoding ->
                wasmFunction(
                    name = "log_" + encoding.name.lowercase(),
                    parameters = listOf(
                        functionParameterDefinition("level", integerScalarType()),
                        functionParameterDefinition("message", stringScalarType(), stringEncodingStrategy = encoding),
                        functionParameterDefinition("call", stringScalarType(), stringEncodingStrategy = encoding),
                    ),
                    returnType = returnTypeDefinition(unitScalarType()),
                )
            },
        ),
        imports = StringEncodingStrategy.entries.map { encoding ->

            val strings = when (encoding) {
                StringEncodingStrategy.POINTER_AND_LENGTH -> List(4) { i32ValueType() }
                StringEncodingStrategy.NULL_TERMINATED,
                StringEncodingStrategy.LENGTH_PREFIXED,
                -> List(2) { i32ValueType() }
                StringEncodingStrategy.PACKED_POINTER_AND_LENGTH -> List(2) { i64ValueType() }
            }

            functionImport("env", "log_" + encoding.name.lowercase(), params = listOf(i32ValueType()) + strings)
        },
    )

    @Test
    fun `generates an interface for each of several import modules`() = assertImports(
        options = bindingOptions(interfaceName = "MultipleModuleImports"),
        imports = listOf(
            functionImport("audio", "play", params = listOf(i32ValueType())),
            functionImport("./game.js", "save"),
            functionImport("imports", "log"),
            functionImport("audio", "stop"),
        ),
    )

    @Test
    fun `puts the module in front of an import name several modules share`() = assertImports(
        options = bindingOptions(
            interfaceName = "ClashingImportNames",
            imports = listOf(
                wasmFunction(
                    name = "write",
                    parameters = listOf(functionParameterDefinition("frames", integerScalarType())),
                    returnType = returnTypeDefinition(unitScalarType()),
                    moduleName = "audio",
                ),
            ),
        ),
        imports = listOf(
            functionImport("audio", "write", params = listOf(i32ValueType())),
            functionImport("audio", "flush"),
            functionImport("files", "write", params = listOf(i64ValueType())),
        ),
    )

    @Test
    fun `generates an import that returns several values`() = assertImports(
        options = bindingOptions(interfaceName = "MultipleResultImport"),
        imports = listOf(
            functionImport("env", "position", params = listOf(i32ValueType()), results = listOf(f32ValueType(), i64ValueType())),
        ),
    )

    @Test
    fun `generates import references`() = assertImports(
        options = bindingOptions(
            interfaceName = "ReferenceImport",
            imports = listOf(
                wasmFunction(
                    name = "keep",
                    parameters = listOf(functionParameterDefinition("node", Reference)),
                    returnType = returnTypeDefinition(unitScalarType()),
                ),
                wasmFunction(
                    name = "swap",
                    parameters = listOf(
                        functionParameterDefinition("current", Reference),
                        functionParameterDefinition("replacement", Reference),
                    ),
                    returnType = returnTypeDefinition(Reference),
                ),
            ),
        ),
        imports = listOf(
            functionImport("env", "keep", params = listOf(referenceValueType(refNonNullReferenceType(externHeapType())))),
            functionImport(
                moduleName = "env",
                entityName = "swap",
                params = listOf(
                    referenceValueType(refNullReferenceType(externHeapType())),
                    referenceValueType(refNonNullReferenceType(externHeapType())),
                ),
                results = listOf(referenceValueType(refNullReferenceType(externHeapType()))),
            ),
        ),
    )

    @Test
    fun `leaves out imports it cannot generate`() {

        val logger = FakeLogger()

        assertImports(
            options = bindingOptions(
                interfaceName = "UnsupportedImports",
                imports = listOf(
                    wasmFunction(
                        name = "name",
                        returnType = returnTypeDefinition(stringScalarType(), StringEncodingStrategy.NULL_TERMINATED),
                    ),
                    wasmFunction(
                        name = "print",
                        parameters = listOf(
                            functionParameterDefinition(
                                name = "message",
                                type = stringScalarType(),
                                stringEncodingStrategy = StringEncodingStrategy.NULL_TERMINATED,
                                stringAllocationStrategy = StringAllocationStrategy(freeAfterCall = true),
                            ),
                        ),
                        returnType = returnTypeDefinition(unitScalarType()),
                    ),
                    wasmFunction(
                        name = "open",
                        parameters = listOf(functionParameterDefinition("path", integerScalarType())),
                        returnType = returnTypeDefinition(unitScalarType()),
                    ),
                ),
            ),
            imports = listOf(
                importDefinition("env", "memory", type = memoryExternalType()),
                importDefinition("env", "limit", type = globalExternalType()),
                importDefinition("env", "callbacks", type = tableExternalType()),
                importDefinition("env", "failure", type = tagExternalType()),
                functionImport("env", "name", results = listOf(i32ValueType())),
                functionImport("env", "print", params = listOf(i32ValueType())),
                functionImport("env", "twice", params = listOf(i32ValueType())),
                functionImport("env", "twice", params = listOf(i64ValueType())),
                functionImport("env", "repeated", params = listOf(i32ValueType())),
                functionImport("env", "repeated", params = listOf(i32ValueType())),
                functionImport("env", "open", params = listOf(i32ValueType())),
                functionImport("files", "open", params = listOf(i32ValueType())),
            ),
            logger = logger,
        )

        logger.expectErrorLogs(
            listOf(
                "Failed to match the description of import open because env and files both import a function with that name. " +
                    "Set module on the description",
                "Failed to generate import env.memory because imported memories are not supported",
                "Failed to generate import env.limit because imported globals are not supported",
                "Failed to generate import env.callbacks because imported tables are not supported",
                "Failed to generate import env.failure because imported tags are not supported",
                "Failed to generate import env.name because an import cannot return a string",
                "Failed to generate import env.print because freeAfterCall does not apply to an import, " +
                    "whose strings belong to the module",
                "Failed to generate import env.twice because the module imports it with 2 different types",
            ),
        )
    }

    @Test
    fun `leaves WASI imports to the linked WASI`() = assertImports(
        options = bindingOptions(interfaceName = "WasiImportsLinked"),
        imports = listOf(
            functionImport("wasi_snapshot_preview1", "proc_exit", params = listOf(i32ValueType())),
            functionImport("env", "tick"),
        ),
    )

    @Test
    fun `generates WASI imports when linking is disabled`() = assertImports(
        options = bindingOptions(interfaceName = "WasiImportsManual", wasi = WasiLinking.Disabled),
        imports = listOf(
            functionImport("wasi_snapshot_preview1", "proc_exit", params = listOf(i32ValueType())),
            functionImport("env", "tick"),
        ),
    )

    private fun assertImports(
        options: BindingOptions,
        imports: List<ImportDefinition>,
        logger: BindgenLogger = NeverLogger,
    ) {
        assertGenerates(
            category = "imports",
            info = moduleInfo(imports = imports),
            options = options,
            logger = logger,
        )
    }
}
