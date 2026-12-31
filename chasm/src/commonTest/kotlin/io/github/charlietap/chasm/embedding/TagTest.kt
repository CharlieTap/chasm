package io.github.charlietap.chasm.embedding

import io.github.charlietap.chasm.embedding.fixture.interpreterStore
import io.github.charlietap.chasm.fixture.runtime.store
import io.github.charlietap.chasm.fixture.type.finalSubType
import io.github.charlietap.chasm.fixture.type.recursiveType
import io.github.charlietap.chasm.fixture.type.structCompositeType
import io.github.charlietap.chasm.fixture.type.tagType
import io.github.charlietap.chasm.runtime.address.Address
import io.github.charlietap.chasm.type.DefinedType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class TagTest {

    @Test
    fun `can allocate a tag in the store and return a handle`() {

        val runtime = store()
        val store = interpreterStore(runtime)
        val type = tagType()

        val actual = tag(store, type)

        assertEquals(type, actual.type)
        assertEquals(runtime.types.rtt(type.type), runtime.heap.tag(Address.Tag(0)).rtt)
    }

    @Test
    fun `a tag of a struct type is refused`() {

        val struct = DefinedType(recursiveType(listOf(finalSubType(compositeType = structCompositeType()))), 0)

        val _ = assertFailsWith<IllegalArgumentException> {
            tag(interpreterStore(store()), tagType(type = struct))
        }
    }
}
