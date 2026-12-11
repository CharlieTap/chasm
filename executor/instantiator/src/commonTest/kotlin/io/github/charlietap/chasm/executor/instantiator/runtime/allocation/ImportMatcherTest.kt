package io.github.charlietap.chasm.executor.instantiator.runtime.allocation

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import io.github.charlietap.chasm.executor.instantiator.matching.ImportDescriptorMatcher
import io.github.charlietap.chasm.executor.instantiator.matching.ImportMatcher
import io.github.charlietap.chasm.fixture.ast.module.functionImport
import io.github.charlietap.chasm.fixture.ast.value.nameValue
import io.github.charlietap.chasm.fixture.executor.instantiator.instantiationContext
import io.github.charlietap.chasm.fixture.executor.instantiator.moduleDeclarations
import io.github.charlietap.chasm.fixture.runtime.instance.externalValue
import io.github.charlietap.chasm.fixture.runtime.instance.functionAddress
import io.github.charlietap.chasm.fixture.runtime.instance.functionExternalValue
import io.github.charlietap.chasm.fixture.runtime.instance.import
import io.github.charlietap.chasm.runtime.error.InstantiationError
import kotlin.test.Test
import kotlin.test.assertEquals

class ImportMatcherTest {

    @Test
    fun `can match an import and return the external value`() {

        val functionImport = functionImport(
            moduleName = nameValue("env"),
            entityName = nameValue("function"),
        )

        val module = moduleDeclarations(
            imports = listOf(
                functionImport,
            ),
        )

        val context = instantiationContext(
            module = module,
        )

        val importExternal = externalValue()
        val imports = listOf(
            import(
                moduleName = "env",
                entityName = "function",
                externalValue = importExternal,
            ),
        )

        val importDescriptorMatcher: ImportDescriptorMatcher = { _context, _descriptor, _external ->
            assertEquals(context, _context)
            assertEquals(functionImport.descriptor, _descriptor)
            assertEquals(importExternal, _external)

            Ok(true)
        }

        val expected = listOf(importExternal)

        val actual = ImportMatcher(
            context = context,
            imports = imports,
            descriptorMatcher = importDescriptorMatcher,
        )

        assertEquals(Ok(expected), actual)
    }

    @Test
    fun `returns an error listing the missing imports`() {

        val functionImport = functionImport(
            moduleName = nameValue("env"),
            entityName = nameValue("function"),
        )

        val module = moduleDeclarations(
            imports = listOf(
                functionImport,
            ),
        )

        val context = instantiationContext(
            module = module,
        )

        val importDescriptorMatcher: ImportDescriptorMatcher = { _, _, _ ->
            Ok(true)
        }

        val expected = InstantiationError.MissingImports(
            listOf(
                functionImport,
            ),
        )

        val actual = ImportMatcher(
            context = context,
            imports = emptyList(),
            descriptorMatcher = importDescriptorMatcher,
        )

        assertEquals(Err(expected), actual)
    }

    @Test
    fun `returns the external values in the order the module requires them`() {

        val first = functionImport(moduleName = nameValue("env"), entityName = nameValue("first"))
        val second = functionImport(moduleName = nameValue("wasi"), entityName = nameValue("second"))
        val context = instantiationContext(
            module = moduleDeclarations(imports = listOf(first, second)),
        )

        val firstExternal = functionExternalValue(functionAddress(1))
        val secondExternal = functionExternalValue(functionAddress(2))
        val imports = listOf(
            import(moduleName = "wasi", entityName = "second", externalValue = secondExternal),
            import(moduleName = "env", entityName = "unused", externalValue = functionExternalValue(functionAddress(3))),
            import(moduleName = "env", entityName = "first", externalValue = firstExternal),
        )

        val importDescriptorMatcher: ImportDescriptorMatcher = { _, _, _ ->
            Ok(true)
        }

        val actual = ImportMatcher(
            context = context,
            imports = imports,
            descriptorMatcher = importDescriptorMatcher,
        )

        assertEquals(Ok(listOf(firstExternal, secondExternal)), actual)
    }

    @Test
    fun `the first provided import of a name wins when several fit`() {

        val functionImport = functionImport(moduleName = nameValue("env"), entityName = nameValue("function"))
        val context = instantiationContext(
            module = moduleDeclarations(imports = listOf(functionImport)),
        )

        val firstExternal = functionExternalValue(functionAddress(1))
        val imports = listOf(
            import(moduleName = "env", entityName = "function", externalValue = firstExternal),
            import(moduleName = "env", entityName = "function", externalValue = functionExternalValue(functionAddress(2))),
        )

        val importDescriptorMatcher: ImportDescriptorMatcher = { _, _, _ ->
            Ok(true)
        }

        val actual = ImportMatcher(
            context = context,
            imports = imports,
            descriptorMatcher = importDescriptorMatcher,
        )

        assertEquals(Ok(listOf(firstExternal)), actual)
    }

    @Test
    fun `a provided import of the wrong type is passed over for a later one of the same name`() {

        val functionImport = functionImport(moduleName = nameValue("env"), entityName = nameValue("function"))
        val context = instantiationContext(
            module = moduleDeclarations(imports = listOf(functionImport)),
        )

        val wrongType = functionExternalValue(functionAddress(1))
        val rightType = functionExternalValue(functionAddress(2))
        val imports = listOf(
            import(moduleName = "env", entityName = "function", externalValue = wrongType),
            import(moduleName = "env", entityName = "function", externalValue = rightType),
        )

        val importDescriptorMatcher: ImportDescriptorMatcher = { _, _, external ->
            Ok(external == rightType)
        }

        val actual = ImportMatcher(
            context = context,
            imports = imports,
            descriptorMatcher = importDescriptorMatcher,
        )

        assertEquals(Ok(listOf(rightType)), actual)
    }

    @Test
    fun `an import whose only provided match has the wrong type is reported missing`() {

        val functionImport = functionImport(moduleName = nameValue("env"), entityName = nameValue("function"))
        val context = instantiationContext(
            module = moduleDeclarations(imports = listOf(functionImport)),
        )

        val imports = listOf(
            import(moduleName = "env", entityName = "function", externalValue = externalValue()),
        )

        val importDescriptorMatcher: ImportDescriptorMatcher = { _, _, _ ->
            Ok(false)
        }

        val actual = ImportMatcher(
            context = context,
            imports = imports,
            descriptorMatcher = importDescriptorMatcher,
        )

        assertEquals(Err(InstantiationError.MissingImports(listOf(functionImport))), actual)
    }
}
