package io.github.charlietap.chasm.decoder.context

import io.github.charlietap.chasm.type.table.CompositeKind
import io.github.charlietap.chasm.type.table.InvalidType
import io.github.charlietap.chasm.type.table.Rejection
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.type.table.Types
import kotlin.test.Test
import kotlin.test.assertEquals

class ModuleTypesBuilderTest {

    @Test
    fun `a type index inside the recursive type being read is the id it will get`() {

        val builder = ModuleTypesBuilder()
        builder.declare(5)
        builder.beginRecursiveType(2)

        val actual = List(4) { typeIndex -> builder.id(typeIndex) }

        assertEquals(listOf(5, 0, 1, TypeWord.UNKNOWN_ID), actual)
    }

    @Test
    fun `equal recursive types share ids`() {

        val builder = ModuleTypesBuilder()
        repeat(2) {
            builder.beginRecursiveType(2)
            val id = builder.canonicalizer.recursiveType(2) {
                repeat(2) {
                    subType(CompositeKind.Struct, final = false, superType = Types.NO_SUPER_TYPE)
                    endSubType()
                }
            }
            builder.endRecursiveType(id)
        }

        assertEquals(listOf(0, 1, 0, 1), builder.build().ids().toList())
    }

    @Test
    fun `reports the first recursive type that was rejected`() {

        val builder = ModuleTypesBuilder()
        listOf(Rejection.TooManySuperTypes, Rejection.UnknownType).forEach { rejection ->
            builder.beginRecursiveType(2)
            val id = builder.canonicalizer.recursiveType(2) {
                reject(rejection)
            }
            builder.endRecursiveType(id)
        }
        val actual = builder.build()

        assertEquals(InvalidType(0, Rejection.TooManySuperTypes), actual.invalid)
        assertEquals(List(4) { TypeWord.UNKNOWN_ID }, actual.ids().toList())
    }
}
