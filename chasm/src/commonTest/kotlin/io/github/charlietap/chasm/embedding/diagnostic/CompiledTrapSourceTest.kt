package io.github.charlietap.chasm.embedding.diagnostic

import io.github.charlietap.chasm.declarations.ModuleNames
import io.github.charlietap.chasm.embedding.error.MemoryAccess
import io.github.charlietap.chasm.fixture.runtime.instance.moduleInstance
import io.github.charlietap.chasm.fixture.runtime.store
import io.github.charlietap.chasm.runtime.diagnostic.FunctionTrapSites
import io.github.charlietap.chasm.runtime.diagnostic.SiteAccess
import io.github.charlietap.chasm.runtime.diagnostic.TrapSnapshot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CompiledTrapSourceTest {

    @Test
    fun `a failed address and the site's access give the memory access`() {

        val sites = FunctionTrapSites(
            IntArray(0),
            intArrayOf(0x10, 0x20),
            accessSites = intArrayOf(1),
            accesses = longArrayOf(SiteAccess(memory = 0, isWrite = true, width = 4, addend = 8).packed),
        )
        val source = CompiledTrapSource(moduleInstance(), { ModuleNames(null, IntArray(0), emptyArray(), emptyMap()) }, { sites })
        val snapshot = TrapSnapshot(
            functionAddresses = intArrayOf(0),
            ips = intArrayOf(1),
            entryIps = intArrayOf(TrapSnapshot.COMPILED_FRAME),
            endIps = intArrayOf(TrapSnapshot.COMPILED_FRAME),
            omittedFrames = 0,
            omissionIndex = 1,
            complete = true,
            innermostFrameSlots = LongArray(0),
            memorySizes = longArrayOf(65_536),
            failedAddress = 65_530,
        )

        val site = source.frames(store(), snapshot).site(address = 0, functionIndex = 0, frameIndex = 0)

        assertEquals(0x20, site?.offset)
        assertEquals(MemoryAccess(MemoryAccess.Kind.WRITE, 0, 65_538, 4, 65_536), site?.memoryAccess())
    }

    @Test
    fun `a failed address without memory sizes gives no memory access`() {

        val sites = FunctionTrapSites(
            IntArray(0),
            intArrayOf(0x10),
            accessSites = intArrayOf(0),
            accesses = longArrayOf(SiteAccess(memory = 0, isWrite = false, width = 4, addend = 0).packed),
        )
        val source = CompiledTrapSource(moduleInstance(), { ModuleNames(null, IntArray(0), emptyArray(), emptyMap()) }, { sites })
        val snapshot = TrapSnapshot(
            functionAddresses = intArrayOf(0),
            ips = intArrayOf(0),
            entryIps = intArrayOf(TrapSnapshot.COMPILED_FRAME),
            endIps = intArrayOf(TrapSnapshot.COMPILED_FRAME),
            omittedFrames = 0,
            omissionIndex = 1,
            complete = true,
            innermostFrameSlots = LongArray(0),
            memorySizes = LongArray(0),
            failedAddress = 65_536,
        )

        val site = source.frames(store(), snapshot).site(address = 0, functionIndex = 0, frameIndex = 0)

        assertEquals(0x10, site?.offset)
        assertNull(site?.memoryAccess())
    }

    @Test
    fun `a failed address in bounds gives no memory access`() {

        val sites = FunctionTrapSites(
            IntArray(0),
            intArrayOf(0x10),
            accessSites = intArrayOf(0),
            accesses = longArrayOf(SiteAccess(memory = 0, isWrite = false, width = 4, addend = 0).packed),
        )
        val source = CompiledTrapSource(moduleInstance(), { ModuleNames(null, IntArray(0), emptyArray(), emptyMap()) }, { sites })
        val snapshot = TrapSnapshot(
            functionAddresses = intArrayOf(0),
            ips = intArrayOf(0),
            entryIps = intArrayOf(TrapSnapshot.COMPILED_FRAME),
            endIps = intArrayOf(TrapSnapshot.COMPILED_FRAME),
            omittedFrames = 0,
            omissionIndex = 1,
            complete = true,
            innermostFrameSlots = LongArray(0),
            memorySizes = longArrayOf(65_536),
            failedAddress = 16,
        )

        val site = source.frames(store(), snapshot).site(address = 0, functionIndex = 0, frameIndex = 0)

        assertNull(site?.memoryAccess())
    }
}
