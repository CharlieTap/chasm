package io.github.charlietap.chasm.compiler.frontend.context

import io.github.charlietap.chasm.ast.module.Index
import io.github.charlietap.chasm.ast.module.toInt
import kotlin.test.Test
import kotlin.test.assertFailsWith

class IndexTest {

    @Test
    fun rejectsIndicesOutsideTheRuntimeRange() {
        assertFailsWith<IllegalStateException> {
            Index.TypeIndex(UInt.MAX_VALUE).toInt()
        }
    }
}
