package io.github.charlietap.chasm.compiler.backend.analysis

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertSame

class BasicBlocksTest {

    @Test
    fun `blocks within the limit are returned as they are`() {

        val blocks = BasicBlocks(intArrayOf(0, 100), IntArray(228) { position -> if (position < 100) 0 else 1 })

        assertSame(blocks, blocks.splitLongerThan(128))
    }

    @Test
    fun `a block longer than the limit is cut every limit instructions`() {

        val split = BasicBlocks(intArrayOf(0), IntArray(300)).splitLongerThan(128)

        assertContentEquals(intArrayOf(0, 128, 256), split.leaders)
        assertEquals(0, split.blockAt[127])
        assertEquals(1, split.blockAt[128])
        assertEquals(2, split.blockAt[299])
        assertEquals(300, split.end(2))
    }

    @Test
    fun `the cut restarts at every leader`() {

        val split = BasicBlocks(intArrayOf(0, 100), IntArray(300) { position -> if (position < 100) 0 else 1 }).splitLongerThan(128)

        assertContentEquals(intArrayOf(0, 100, 228), split.leaders)
        assertEquals(0, split.blockAt[99])
        assertEquals(1, split.blockAt[227])
        assertEquals(2, split.blockAt[228])
    }

    @Test
    fun `a block of exactly the limit is not cut`() {

        val blocks = BasicBlocks(intArrayOf(0), IntArray(128))

        assertSame(blocks, blocks.splitLongerThan(128))
    }
}
