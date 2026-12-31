package io.github.charlietap.chasm.tooling.bindgen.fixture

import io.github.charlietap.chasm.embedding.shapes.ImportDefinition
import io.github.charlietap.chasm.fixture.chasm.embedding.importDefinition
import io.github.charlietap.chasm.fixture.runtime.type.functionExternalType
import io.github.charlietap.chasm.fixture.type.functionType
import io.github.charlietap.chasm.fixture.type.resultType
import io.github.charlietap.chasm.type.ValueType
import io.github.charlietap.chasm.type.ext.definedType

internal fun functionImport(
    moduleName: String = "",
    entityName: String = "",
    params: List<ValueType> = emptyList(),
    results: List<ValueType> = emptyList(),
): ImportDefinition {
    return importDefinition(
        moduleName = moduleName,
        entityName = entityName,
        type = functionExternalType(functionType(params = resultType(params), results = resultType(results)).definedType()),
    )
}
