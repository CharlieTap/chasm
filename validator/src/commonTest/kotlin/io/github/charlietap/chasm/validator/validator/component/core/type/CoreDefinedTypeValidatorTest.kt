package io.github.charlietap.chasm.validator.validator.component.core.type

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import io.github.charlietap.chasm.config.ComponentConfig
import io.github.charlietap.chasm.fixture.ast.component.definedTypeCoreTypeDefinition
import io.github.charlietap.chasm.fixture.type.definedType
import io.github.charlietap.chasm.fixture.type.functionRecursiveType
import io.github.charlietap.chasm.fixture.type.table.types
import io.github.charlietap.chasm.type.component.CoreType
import io.github.charlietap.chasm.type.table.Rejection
import io.github.charlietap.chasm.type.table.Types
import io.github.charlietap.chasm.validator.context.component.ComponentValidationContext
import io.github.charlietap.chasm.validator.error.ComponentValidatorError
import io.github.charlietap.chasm.validator.error.TypeValidatorError
import kotlin.test.Test
import kotlin.test.assertEquals

class CoreDefinedTypeValidatorTest {

    @Test
    fun `adds the type to the scope`() {

        val recursiveType = functionRecursiveType()
        val context = ComponentValidationContext(ComponentConfig(), types(listOf(recursiveType)))

        val result = CoreDefinedTypeValidator(context, definedTypeCoreTypeDefinition(id = 0))

        assertEquals(Ok(Unit), result)
        assertEquals(listOf<CoreType>(CoreType.Defined(definedType(recursiveType))), context.frame.coreTypes)
    }

    @Test
    fun `reports why a type was rejected`() {

        val context = ComponentValidationContext(ComponentConfig(), types())
        val definition = definedTypeCoreTypeDefinition(id = Types.NO_TYPE, rejection = Rejection.SuperTypeTooDeep)

        val result = CoreDefinedTypeValidator(context, definition)

        val expected = TypeValidatorError.InvalidType(typeIndex = 0, reason = Rejection.SuperTypeTooDeep)
        assertEquals(Err(ComponentValidatorError.EmbeddedModule(expected)), result)
    }

    @Test
    fun `an empty recursive type is invalid`() {

        val context = ComponentValidationContext(ComponentConfig(), types())

        val result = CoreDefinedTypeValidator(context, definedTypeCoreTypeDefinition(id = Types.NO_TYPE))

        val expected = ComponentValidatorError.InvalidType("core recursive type must define at least one subtype")
        assertEquals(Err(expected), result)
    }
}
