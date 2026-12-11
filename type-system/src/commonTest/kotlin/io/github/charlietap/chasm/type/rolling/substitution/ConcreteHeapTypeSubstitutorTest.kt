package io.github.charlietap.chasm.type.rolling.substitution

import io.github.charlietap.chasm.type.ConcreteHeapType
import kotlin.test.Test
import kotlin.test.assertEquals

class ConcreteHeapTypeSubstitutorTest {

    @Test
    fun `a negative type index is left unsubstituted`() {

        val substitutor = TypeIndexToDefinedTypeSubstitutor(emptyList())

        val actual = substitutor(ConcreteHeapType.TypeIndex(-1))

        assertEquals(ConcreteHeapType.TypeIndex(-1), actual)
    }
}
