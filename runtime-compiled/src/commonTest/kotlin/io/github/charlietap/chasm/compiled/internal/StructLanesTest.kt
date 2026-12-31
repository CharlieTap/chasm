package io.github.charlietap.chasm.compiled.internal

import com.github.michaelbull.result.getOrThrow
import io.github.charlietap.chasm.compiled.format.ArtifactTarget
import io.github.charlietap.chasm.compiler.backend.analysis.gc.STORAGE_FAMILY
import io.github.charlietap.chasm.compiler.backend.analysis.gc.StoragePlans
import io.github.charlietap.chasm.compiler.backend.analysis.gc.StructLanes
import io.github.charlietap.chasm.compiler.backend.analysis.gc.StructSizes
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.decoder.WasmModuleDecoder
import io.github.charlietap.chasm.runtime.compiled.gc.StorageLane
import io.github.charlietap.chasm.type.table.ModuleTypes
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.validator.WasmModuleValidator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StructLanesTest {

    private val moduleTypes = moduleTypes("storage_plans")
    private val sizes = StructSizes(ArtifactTarget.ART)
    private val lanes = StructLanes(StoragePlans(moduleTypes, STORAGE_FAMILY), moduleTypes, sizes)
    private val layouts = CompiledStructLayouts(lanes.encode(), FakeCompiledModule())

    @Test
    fun `the runtime reads back the lanes packed for every struct the compiler can store`() {

        assertTrue(lanes.structs.isNotEmpty())

        lanes.structs.forEach { (index, storage) ->
            val layout = checkNotNull(layouts.layout(index, fields(index))) { "type $index has no layout" }
            val expected = storage.fields.map { field -> field.lanes.map { lane -> StorageLane(lane.index, lane.spilled) } }
            assertEquals(sizes.bytes(storage), layout.bytes, "type $index")
            assertEquals(expected, layout.fields.map { field -> field.lanes }, "type $index")
        }
    }

    @Test
    fun `a struct the compiler cannot store has no layout`() {
        assertNull(layouts.layout(VECTORS, fields(VECTORS)))
    }

    private fun fields(typeIndex: Int): List<TypeWord> {

        val types = moduleTypes.types
        val id = moduleTypes.id(typeIndex)

        return List(types.fieldCount(id)) { index -> types.field(id, index) }
    }

    private fun moduleTypes(name: String): ModuleTypes {

        val bytes = checkNotNull(javaClass.classLoader.getResourceAsStream("fixtures/$name.wasm")) { "missing fixture $name" }
            .use { stream -> stream.readBytes() }
        val config = ModuleConfig()
        val module = WasmModuleDecoder(config, bytes).getOrThrow { error -> IllegalStateException(error.toString()) }

        return WasmModuleValidator(config, module).getOrThrow { error -> IllegalStateException(error.toString()) }.types
    }

    private companion object {
        const val VECTORS = 23
    }
}
