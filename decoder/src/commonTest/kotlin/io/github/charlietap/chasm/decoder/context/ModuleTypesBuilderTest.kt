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
        val actual = mutableListOf<Int>()
        builder.declare(5)

        val _ = builder.recursiveType(2) {
            repeat(4) { typeIndex -> actual += builder.id(typeIndex) }
            reject(Rejection.UnknownType)
        }

        assertEquals(listOf(5, 0, 1, TypeWord.UNKNOWN_ID), actual)
    }

    @Test
    fun `equal recursive types share ids`() {

        val builder = ModuleTypesBuilder()
        repeat(2) {
            val _ = builder.recursiveType(2) {
                repeat(2) {
                    subType(CompositeKind.Struct, final = false, superType = Types.NO_SUPER_TYPE) {}
                }
            }
        }

        assertEquals(listOf(0, 1, 0, 1), builder.build().ids().toList())
    }

    @Test
    fun `reports the first recursive type that was rejected`() {

        val builder = ModuleTypesBuilder()
        listOf(Rejection.TooManySuperTypes, Rejection.UnknownType).forEach { rejection ->
            val _ = builder.recursiveType(2) {
                reject(rejection)
            }
        }

        assertEquals(InvalidType(0, Rejection.TooManySuperTypes), builder.build().invalid)
    }

    @Test
    fun `the types of a rejected recursive type are unknown`() {

        val builder = ModuleTypesBuilder()
        val _ = builder.recursiveType(2) {
            reject(Rejection.UnknownType)
        }

        assertEquals(List(2) { TypeWord.UNKNOWN_ID }, builder.build().ids().toList())
    }
}
