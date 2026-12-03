package io.github.charlietap.chasm.decoder.builder

import com.github.michaelbull.result.get
import io.github.charlietap.chasm.ast.module.Uninterpreted
import io.github.charlietap.chasm.ast.module.Version
import io.github.charlietap.chasm.fixture.ast.module.custom
import io.github.charlietap.chasm.fixture.ast.module.nameData
import io.github.charlietap.chasm.fixture.ast.module.uninterpreted
import io.github.charlietap.chasm.fixture.ast.value.nameValue
import kotlin.test.Test
import kotlin.test.assertEquals

class ModuleBuilderTest {

    @Test
    fun `the prelude keeps the custom sections it was taken with`() {
        val custom = custom()
        val builder = ModuleBuilder(Version.One)
            .custom(custom, ubyteArrayOf())

        val prelude = builder.prelude()
        builder.custom(custom(), ubyteArrayOf())

        assertEquals(listOf(custom), prelude.customs)
    }

    @Test
    fun `a name section that failed to decode discards the names of every other name section`() {
        val decodedPayload = ubyteArrayOf(1u, 2u)
        val failedPayload = ubyteArrayOf(3u, 4u)
        val otherPayload = ubyteArrayOf(5u)
        val decoded = nameData(emptyList())
        val failed = uninterpreted(nameValue("name"), failedPayload)
        val other = uninterpreted(nameValue("other"), otherPayload)

        val namesFirst = ModuleBuilder(Version.One)
            .custom(decoded, decodedPayload)
            .custom(other, otherPayload)
            .custom(failed, failedPayload)
            .build(requiresDataCount = false)
            .get()?.customs
        val failureFirst = ModuleBuilder(Version.One)
            .custom(failed, failedPayload)
            .custom(decoded, decodedPayload)
            .build(requiresDataCount = false)
            .get()?.customs

        assertEquals(listOf(uninterpreted(nameValue("name"), decodedPayload), other, failed), namesFirst)
        assertEquals(listOf(failed, uninterpreted(nameValue("name"), decodedPayload)), failureFirst)
        assertEquals(decodedPayload, (namesFirst?.first() as Uninterpreted).data)
        assertEquals(decodedPayload, (failureFirst?.last() as Uninterpreted).data)
    }

    @Test
    fun `name sections are kept when none failed to decode`() {
        val decoded = nameData(emptyList())
        val other = uninterpreted(nameValue("other"), ubyteArrayOf())

        val customs = ModuleBuilder(Version.One)
            .custom(decoded, ubyteArrayOf(1u))
            .custom(other, ubyteArrayOf())
            .build(requiresDataCount = false)
            .get()?.customs

        assertEquals(listOf(decoded, other), customs)
    }
}
