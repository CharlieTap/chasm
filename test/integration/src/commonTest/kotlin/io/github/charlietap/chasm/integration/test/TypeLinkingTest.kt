package io.github.charlietap.chasm.integration.test

import com.goncalossilva.resources.Resource
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.embedding.error.ExecutionError
import io.github.charlietap.chasm.embedding.global
import io.github.charlietap.chasm.embedding.instance
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes.Import
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.value.NumberValue
import io.github.charlietap.chasm.embedding.value.ReferenceValue
import io.github.charlietap.chasm.integration.integrationTest
import io.github.charlietap.chasm.integration.join
import io.github.charlietap.chasm.integration.runner
import io.github.charlietap.chasm.type.AbstractHeapType
import io.github.charlietap.chasm.type.ExternalType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull

class TypeLinkingTest {

    @Test
    fun `a tag links as its own type`() = integrationTest(OWNER) {

        val owner = runner()
        val tag = assertNotNull(owner.exports().expect("owner exports").tag("tag"), engine.name())

        val guest = join(owner, "type_link_tag", listOf(Import("owner", "tag", tag)))

        assertIs<ChasmResult.Success<*>>(guest.instance(), engine.name())
    }

    @Test
    fun `a tag of a sub type does not link as its super type`() = integrationTest(OWNER) {

        val owner = runner()
        val tag = assertNotNull(owner.exports().expect("owner exports").tag("narrow_tag"), engine.name())

        val guest = join(owner, "type_link_tag", listOf(Import("owner", "tag", tag)))

        assertIs<ExecutionError.Unlinkable>(assertIs<ChasmResult.Error<*>>(guest.instance(), engine.name()).error, engine.name())
    }

    @Test
    fun `a host global made with an exported type links`() = integrationTest(OWNER) {

        val config = RuntimeConfig()
        val module = engine.module(Resource("integration/$OWNER.wasm").readBytes(), config)
        val owner = runner()
        val type = assertIs<ExternalType.Global>(module.exports.single { export -> export.name == "no_point" }.type, engine.name()).globalType
        val point = global(owner.store, type, ReferenceValue.Null(AbstractHeapType.None))

        val guest = join(owner, "type_link_global", listOf(Import("owner", "point", point)))

        assertEquals(ChasmResult.Success(listOf(NumberValue.I32(1))), guest.invoke("is_null"), engine.name())
    }

    @Test
    fun `an instance's global links by its exported handle`() = integrationTest(OWNER) {

        val owner = runner()
        val point = assertNotNull(owner.exports().expect("owner exports").global("no_point"), engine.name())

        val guest = join(owner, "type_link_global", listOf(Import("owner", "point", point)))

        assertEquals(ChasmResult.Success(listOf(NumberValue.I32(1))), guest.invoke("is_null"), engine.name())
    }

    @Test
    fun `a global and a table of a type at the end of a long chain link`() = integrationTest("type_link_chain_owner") {

        val owner = runner()
        val exports = owner.exports().expect("owner exports")
        val last = assertNotNull(exports.global("last"), engine.name())
        val table = assertNotNull(exports.table("table"), engine.name())

        val guest = join(owner, "type_link_chain_guest", listOf(Import("owner", "last", last), Import("owner", "table", table)))

        assertEquals(ChasmResult.Success(listOf(NumberValue.I32(1))), guest.invoke("is_null"), engine.name())
    }

    @Test
    fun `one module instantiates twice in one store`() = integrationTest("type_link_chain_owner") {

        val config = RuntimeConfig()
        val module = engine.module(Resource("integration/$script.wasm").readBytes(), config)
        val store = engine.store(module, config)

        val results = List(2) { instance(store, module, emptyList()) }

        results.forEach { result -> assertIs<ChasmResult.Success<*>>(result, engine.name()) }
    }

    private companion object {
        const val OWNER = "type_link_owner"
    }
}
