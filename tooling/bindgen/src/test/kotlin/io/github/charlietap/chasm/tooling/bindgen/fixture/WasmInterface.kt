package io.github.charlietap.chasm.tooling.bindgen.fixture

import io.github.charlietap.chasm.tooling.bindgen.Aggregate
import io.github.charlietap.chasm.tooling.bindgen.ExportedAllocator
import io.github.charlietap.chasm.tooling.bindgen.Field
import io.github.charlietap.chasm.tooling.bindgen.Function
import io.github.charlietap.chasm.tooling.bindgen.FunctionParameter
import io.github.charlietap.chasm.tooling.bindgen.FunctionReturn
import io.github.charlietap.chasm.tooling.bindgen.GeneratedType
import io.github.charlietap.chasm.tooling.bindgen.ImportGroup
import io.github.charlietap.chasm.tooling.bindgen.MemoryBinding
import io.github.charlietap.chasm.tooling.bindgen.Property
import io.github.charlietap.chasm.tooling.bindgen.Scalar
import io.github.charlietap.chasm.tooling.bindgen.StringAllocationStrategy
import io.github.charlietap.chasm.tooling.bindgen.StringEncodingStrategy
import io.github.charlietap.chasm.tooling.bindgen.Type
import io.github.charlietap.chasm.tooling.bindgen.WasmInterface
import io.github.charlietap.chasm.type.ValueType

internal fun integerScalarType() = Scalar.Integer

internal fun longScalarType() = Scalar.Long

internal fun floatScalarType() = Scalar.Float

internal fun doubleScalarType() = Scalar.Double

internal fun stringScalarType() = Scalar.String

internal fun unitScalarType() = Scalar.Unit

internal fun scalarType(): Scalar = unitScalarType()

internal fun type(): Type = scalarType()

internal fun field(
    name: String = "",
    type: Type = type(),
) = Field(
    name = name,
    type = type,
)

internal fun generatedType(
    name: String = "",
    fields: List<Field> = [],
) = GeneratedType(
    name = name,
    fields = fields,
)

internal fun aggregateType(
    generated: GeneratedType = generatedType(),
) = Aggregate(
    generated = generated,
)

internal fun functionParameter(
    name: String = "",
    type: Type = type(),
    stringAllocationStrategy: StringAllocationStrategy? = null,
    stringEncodingStrategy: StringEncodingStrategy? = null,
) = FunctionParameter(
    name = name,
    type = type,
    stringAllocationStrategy = stringAllocationStrategy,
    stringEncodingStrategy = stringEncodingStrategy,
)

internal fun functionReturn(
    type: Type = type(),
    stringEncodingStrategy: StringEncodingStrategy? = null,
) = FunctionReturn(
    type = type,
    stringEncodingStrategy = stringEncodingStrategy,
)

internal fun function(
    name: String = "",
    params: List<FunctionParameter> = [],
    returns: FunctionReturn = functionReturn(),
    resultTypes: List<ValueType> = emptyList(),
    wasmName: String = "",
) = Function(
    name = name,
    params = params,
    returns = returns,
    resultTypes = resultTypes,
    wasmName = wasmName,
)

internal fun property(
    name: String = "",
    type: Type = type(),
    const: Boolean = false,
    wasmName: String = "",
) = Property(
    name = name,
    type = type,
    const = const,
    wasmName = wasmName,
)

internal fun memoryBinding(
    name: String = "",
    wasmName: String = "",
    exposed: Boolean = true,
) = MemoryBinding(
    name = name,
    wasmName = wasmName,
    exposed = exposed,
)

internal fun wasmInterface(
    interfaceName: String = "",
    packageName: String = "",
    initializers: Set<String> = [],
    types: List<GeneratedType> = [],
    functions: List<Function> = [],
    properties: List<Property> = [],
    memories: List<MemoryBinding> = [],
    imports: List<ImportGroup> = [],
    allocator: ExportedAllocator? = null,
    linksWasiPreview1: Boolean = false,
    exposesExitCode: Boolean = false,
) = WasmInterface(
    interfaceName = interfaceName,
    packageName = packageName,
    allocator = allocator,
    initializers = initializers,
    types = types,
    functions = functions,
    properties = properties,
    memories = memories,
    imports = imports,
    linksWasiPreview1 = linksWasiPreview1,
    exposesExitCode = exposesExitCode,
)
