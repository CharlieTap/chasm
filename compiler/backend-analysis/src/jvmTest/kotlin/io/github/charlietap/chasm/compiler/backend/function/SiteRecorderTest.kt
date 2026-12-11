package io.github.charlietap.chasm.compiler.backend.function

import io.github.charlietap.chasm.runtime.diagnostic.SiteAccess
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SiteRecorderTest {

    @Test
    fun `a scope without a site records nothing`() {

        val recorder = SiteRecorder()
        recorder.enterScope(3)
        recorder.enterScope(4)

        assertEquals(0, recorder.sites().size)
    }

    @Test
    fun `a scope records its first site only`() {

        val recorder = SiteRecorder()
        recorder.enterScope(7)

        assertEquals(1, recorder.recordSite())
        assertEquals(SiteRecorder.NO_LINE, recorder.recordSite())
        assertContentEquals(intArrayOf(7), recorder.sites().positions)
    }

    @Test
    fun `a scope awaits a site until its first site is recorded`() {

        val recorder = SiteRecorder()

        assertFalse(recorder.scopeAwaitingSite)
        recorder.enterScope(2)
        assertTrue(recorder.scopeAwaitingSite)
        recorder.recordSite()
        assertFalse(recorder.scopeAwaitingSite)
    }

    @Test
    fun `entering an earlier position again records a new site`() {

        val recorder = SiteRecorder()
        recorder.enterScope(5)
        recorder.recordSite()
        recorder.enterScope(9)
        recorder.recordSite()
        recorder.enterScope(5)

        assertEquals(3, recorder.recordSite())
        assertContentEquals(intArrayOf(5, 9, 5), recorder.sites().positions)
    }

    @Test
    fun `a scope without a source records no position`() {

        val recorder = SiteRecorder()
        recorder.enterScope(SiteRecorder.NO_POSITION)
        recorder.recordSite()

        assertContentEquals(intArrayOf(-1), recorder.sites().positions)
    }

    @Test
    fun `each site keeps its fused part`() {

        val recorder = SiteRecorder()
        recorder.enterScope(2)
        recorder.recordSite()
        recorder.enterScope(2, fusedPart = 1)
        recorder.recordSite()

        val sites = recorder.sites()

        assertContentEquals(intArrayOf(2, 2), sites.positions)
        assertContentEquals(intArrayOf(0, 1), sites.fusedParts)
    }

    @Test
    fun `an access attaches to the last site`() {

        val recorder = SiteRecorder()
        recorder.enterScope(1)
        recorder.recordSite()
        recorder.enterScope(4)
        recorder.recordSite()
        recorder.recordAccess(SiteAccess(memory = 0, isWrite = true, width = 4, addend = 8))

        val sites = recorder.sites()

        assertContentEquals(intArrayOf(1), sites.accessSites)
        assertContentEquals(longArrayOf(SiteAccess(memory = 0, isWrite = true, width = 4, addend = 8).packed), sites.accesses)
    }

    @Test
    fun `an access before its site is refused`() {

        val recorder = SiteRecorder()
        recorder.enterScope(1)

        assertFailsWith<IllegalStateException> { recorder.recordAccess(SiteAccess(memory = 0, isWrite = false, width = 1, addend = 0)) }
    }

    @Test
    fun `sites beyond the initial capacity are kept`() {

        val recorder = SiteRecorder()
        for (position in 0 until 40) {
            recorder.enterScope(position)
            recorder.recordSite()
        }

        assertContentEquals(IntArray(40) { position -> position }, recorder.sites().positions)
    }
}
