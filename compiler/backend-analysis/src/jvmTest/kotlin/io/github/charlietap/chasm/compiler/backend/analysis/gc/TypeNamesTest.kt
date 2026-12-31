package io.github.charlietap.chasm.compiler.backend.analysis.gc

import com.github.michaelbull.result.getOrThrow
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.decoder.WasmModuleDecoder
import io.github.charlietap.chasm.fixture.type.finalSubType
import io.github.charlietap.chasm.fixture.type.functionCompositeType
import io.github.charlietap.chasm.fixture.type.functionType
import io.github.charlietap.chasm.fixture.type.i32ValueType
import io.github.charlietap.chasm.fixture.type.i64ValueType
import io.github.charlietap.chasm.fixture.type.recursiveType
import io.github.charlietap.chasm.fixture.type.resultType
import io.github.charlietap.chasm.fixture.type.table.moduleTypes
import io.github.charlietap.chasm.type.ConcreteHeapType
import io.github.charlietap.chasm.type.DefinedType
import io.github.charlietap.chasm.type.RecursiveType
import io.github.charlietap.chasm.type.ReferenceType
import io.github.charlietap.chasm.type.ValueType
import io.github.charlietap.chasm.validator.WasmModuleValidator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class TypeNamesTest {

    private val types = module("rtt_keys").types

    private val names = TypeNames(types.table)

    @Test
    fun `structurally equal types in different rec group positions have different keys`() {
        assertNotEquals(names.key(types.id(FIRST)), names.key(types.id(SECOND)))
    }

    @Test
    fun `a type and its copy in another module share a key`() {

        val copyTypes = module("rtt_keys_copy").types
        val copy = TypeNames(copyTypes.table)

        assertEquals(names.key(types.id(LEAF)), copy.key(copyTypes.id(COPIED_LEAF)))
        assertEquals(names.key(types.id(FIRST)), copy.key(copyTypes.id(COPIED_FIRST)))
        assertEquals(names.key(types.id(SECOND)), copy.key(copyTypes.id(COPIED_SECOND)))
    }

    @Test
    fun `a type that refers to a different recursive type has a different key`() {

        val number = moduleTypes(listOf(holder(i32ValueType()), user(holder(i32ValueType()))))
        val wideNumber = moduleTypes(listOf(holder(i64ValueType()), user(holder(i64ValueType()))))

        assertNotEquals(TypeNames(number.table).key(number.id(1)), TypeNames(wideNumber.table).key(wideNumber.id(1)))
    }

    private fun holder(type: ValueType): RecursiveType {
        return recursiveType(listOf(finalSubType(compositeType = functionCompositeType(functionType(params = resultType(listOf(type)))))))
    }

    private fun user(holder: RecursiveType): RecursiveType {
        return holder(ValueType.Reference(ReferenceType.Ref(ConcreteHeapType.Defined(DefinedType(holder, 0)))))
    }

    private fun module(name: String): Module {

        val bytes = checkNotNull(javaClass.classLoader.getResourceAsStream("fixtures/$name.wasm")) { "missing fixture $name" }
            .use { stream -> stream.readBytes() }
        val config = ModuleConfig()
        val module = WasmModuleDecoder(config, bytes).getOrThrow { error -> IllegalStateException(error.toString()) }

        return WasmModuleValidator(config, module).getOrThrow { error -> IllegalStateException(error.toString()) }
    }

    private companion object {
        const val LEAF = 0
        const val FIRST = 1
        const val SECOND = 2
        const val COPIED_LEAF = 1
        const val COPIED_FIRST = 2
        const val COPIED_SECOND = 3
    }
}
