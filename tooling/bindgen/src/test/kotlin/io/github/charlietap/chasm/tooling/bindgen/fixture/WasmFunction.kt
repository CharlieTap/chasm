package io.github.charlietap.chasm.tooling.bindgen.fixture

import io.github.charlietap.chasm.tooling.bindgen.FunctionParameterDefinition
import io.github.charlietap.chasm.tooling.bindgen.ReturnTypeDefinition
import io.github.charlietap.chasm.tooling.bindgen.StringAllocationStrategy
import io.github.charlietap.chasm.tooling.bindgen.StringEncodingStrategy
import io.github.charlietap.chasm.tooling.bindgen.Type
import io.github.charlietap.chasm.tooling.bindgen.WasmFunction

fun functionParameterDefinition(
    name: String = "",
    type: Type = type(),
    stringEncodingStrategy: StringEncodingStrategy? = null,
    stringAllocationStrategy: StringAllocationStrategy? = null,
) = FunctionParameterDefinition(
    name = name,
    type = type,
    stringEncodingStrategy = stringEncodingStrategy,
    stringAllocationStrategy = stringAllocationStrategy,
)

fun returnTypeDefinition(
    type: Type = type(),
    stringEncodingStrategy: StringEncodingStrategy? = null,
) = ReturnTypeDefinition(
    type = type,
    stringEncodingStrategy = stringEncodingStrategy,
)

fun wasmFunction(
    name: String = "",
    parameters: List<FunctionParameterDefinition> = [],
    returnType: ReturnTypeDefinition = returnTypeDefinition(),
    moduleName: String? = null,
) = WasmFunction(
    name = name,
    parameters = parameters,
    returnType = returnType,
    moduleName = moduleName,
)
