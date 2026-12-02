package io.github.charlietap.chasm.compiler.backend.jvm.size

import org.objectweb.asm.Opcodes
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith

class BytecodeSizeTest {

    @Test
    fun `a method size limit beyond short branches is refused`() {
        assertFailsWith<IllegalArgumentException> { BytecodeSizeCounter(BEYOND_SHORT_BRANCHES) }
    }

    @Test
    fun `the size before a position is the bytes emitted before it`() {

        val sizes = emittedSizes(
            BytecodeSizeCounter(),
            listOf(
                { visitInsn(Opcodes.ICONST_1) },
                { visitMethodInsn(Opcodes.INVOKESTATIC, "Probe", "call", "(I)I", false) },
                { visitInsn(Opcodes.IRETURN) },
            ),
        )

        assertContentEquals(intArrayOf(0, 1, 4), sizes)
    }

    private companion object {
        const val BEYOND_SHORT_BRANCHES = 32_768
    }
}
