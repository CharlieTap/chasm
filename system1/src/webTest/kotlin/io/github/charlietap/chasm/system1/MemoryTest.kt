package io.github.charlietap.chasm.system1

import io.github.charlietap.chasm.system1.fixture.callExport
import io.github.charlietap.chasm.system1.fixture.callImport
import io.github.charlietap.chasm.system1.fixture.catchesYieldGuest
import io.github.charlietap.chasm.system1.fixture.clockAndRandomGuest
import io.github.charlietap.chasm.system1.fixture.createFile
import io.github.charlietap.chasm.system1.fixture.growMemory
import io.github.charlietap.chasm.system1.fixture.growMemoryInPlace
import io.github.charlietap.chasm.system1.fixture.hidingSharedArrayBuffer
import io.github.charlietap.chasm.system1.fixture.importTraps
import io.github.charlietap.chasm.system1.fixture.instance
import io.github.charlietap.chasm.system1.fixture.instanceWithMemory
import io.github.charlietap.chasm.system1.fixture.instanceWithResizableMemory
import io.github.charlietap.chasm.system1.fixture.instanceWithSharedMemory
import io.github.charlietap.chasm.system1.fixture.instanceWithoutMemory
import io.github.charlietap.chasm.system1.fixture.memoryWord
import io.github.charlietap.chasm.system1.fixture.writeMemoryWord
import io.github.charlietap.chasm.wasi.internal.Errno
import kotlinx.coroutines.test.runTest
import kotlin.js.JsAny
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

private const val PAGE_SIZE = 65536

class MemoryTest {

    @Test
    fun `memory grown between two calls takes a write in its new page`() = runTest {

        val instance = instanceWithMemory(pages = 1)
        val imports = wasi(WasiConfig(arguments = listOf("wc"))).expect("wasi").imports { instance }

        val before = callImport(imports, "args_sizes_get", 0, PAGE_SIZE)
        growMemory(instance)
        val after = callImport(imports, "args_sizes_get", 0, PAGE_SIZE)

        assertEquals(Errno.FAULT.code, before)
        assertEquals(Errno.SUCCESS.code, after)
        assertEquals(3, memoryWord(instance, PAGE_SIZE))
    }

    @Test
    fun `memory grown in place takes a write in its new page`() = runTest {

        val instance = instanceWithResizableMemory()
        val imports = wasi(WasiConfig(arguments = listOf("wc"))).expect("wasi").imports { instance }

        val before = callImport(imports, "args_sizes_get", 0, PAGE_SIZE)
        growMemoryInPlace(instance)
        val after = callImport(imports, "args_sizes_get", 0, PAGE_SIZE)

        assertEquals(Errno.FAULT.code, before)
        assertEquals(Errno.SUCCESS.code, after)
        assertEquals(3, memoryWord(instance, PAGE_SIZE))
    }

    @Test
    fun `memory grown by a clock or a random source takes the result`() = runTest {

        lateinit var instance: JsAny
        val clock = object : WasiClock {

            override val resolution: Long
                get() {
                    growMemory(instance)
                    return 5
                }

            override fun nanoseconds(): Long {
                growMemory(instance)
                return 4
            }
        }
        val random = object : Random() {

            override fun nextBits(bitCount: Int): Int {
                growMemory(instance)
                return 9
            }

            override fun nextBytes(
                array: ByteArray,
                fromIndex: Int,
                toIndex: Int,
            ): ByteArray {
                growMemory(instance)
                array.fill(9, fromIndex, toIndex)
                return array
            }
        }
        val wasi = wasi(WasiConfig(realtime = clock, random = random)).expect("wasi")
        instance = instance(clockAndRandomGuest(), wasi)

        val result = wasi.start(instance)

        assertEquals(WasiResult.Success(3), result)
    }

    @Test
    fun `a write outside the memory answers fault`() = runTest {

        val instance = instanceWithMemory(pages = 1)
        val imports = wasi().expect("wasi").imports { instance }

        assertEquals(Errno.SUCCESS.code, callImport(imports, "random_get", PAGE_SIZE - 1, 1))
        assertEquals(Errno.FAULT.code, callImport(imports, "random_get", PAGE_SIZE - 1, 2))
        assertEquals(Errno.FAULT.code, callImport(imports, "random_get", -1, 1))
    }

    @Test
    fun `a module without a memory gets fault and may pass an empty range`() = runTest {

        val instance = instanceWithoutMemory()
        val imports = wasi().expect("wasi").imports { instance }

        assertEquals(Errno.FAULT.code, callImport(imports, "random_get", 0, 1))
        assertEquals(Errno.SUCCESS.code, callImport(imports, "random_get", 0, 0))
    }

    @Test
    fun `a memory of no pages gets fault and takes an empty range`() = runTest {

        val instance = instanceWithMemory(pages = 0)
        val imports = wasi().expect("wasi").imports { instance }

        assertEquals(Errno.FAULT.code, callImport(imports, "random_get", 0, 1))
        assertEquals(Errno.SUCCESS.code, callImport(imports, "random_get", 0, 0))
    }

    @Test
    fun `a shared memory is refused on every call`() = runTest {

        val instance = instanceWithSharedMemory()
        val imports = wasi().expect("wasi").imports { instance }

        assertTrue(importTraps(imports, "sched_yield"))
        assertTrue(importTraps(imports, "sched_yield"))
    }

    @Test
    fun `a shared memory is refused when the page hides its constructor`() = runTest {

        val instance = instanceWithSharedMemory()
        val imports = wasi().expect("wasi").imports { instance }

        hidingSharedArrayBuffer {
            assertTrue(importTraps(imports, "sched_yield"))
        }
    }

    @Test
    fun `a guest cannot catch the refusal of its memory`() = runTest {

        val wasi = wasi().expect("wasi")
        val instance = instance(catchesYieldGuest(), wasi)

        val result = wasi.start(instance)

        assertIs<WasiResult.Error<StartError>>(result)
        assertIs<StartError.Trapped>(result.error)
        assertTrue("shared guest memory" in result.error.message, result.error.message)
        assertEquals(0, callExport(instance, "continued"))
    }

    @Test
    fun `two instances share one Wasi and keep their own memory`() = runTest {

        val first = instanceWithMemory(pages = 1)
        val second = instanceWithMemory(pages = 1)
        val wasi = wasi(WasiConfig(arguments = listOf("wc"))).expect("wasi")
        val firstImports = wasi.imports { first }
        val secondImports = wasi.imports { second }

        val _ = callImport(secondImports, "args_sizes_get", 8, 12)
        val _ = callImport(firstImports, "args_sizes_get", 0, 4)

        assertEquals(listOf(1, 0), listOf(memoryWord(first, 0), memoryWord(first, 8)))
        assertEquals(listOf(0, 1), listOf(memoryWord(second, 0), memoryWord(second, 8)))
    }

    @Test
    fun `random bytes and console output work on memory that grows in place`() = runTest {

        val instance = instanceWithResizableMemory()
        val imports = wasi(WasiConfig(stdout = WasiOutput.Inherited)).expect("wasi").imports { instance }
        writeMemoryWord(instance, 0, 64)
        writeMemoryWord(instance, 4, 4)

        val filled = callImport(imports, "random_get", 128, 32)
        val written = callImport(imports, "fd_write", 1, 0, 1, 8)

        assertEquals(Errno.SUCCESS.code, filled)
        assertEquals(Errno.SUCCESS.code, written)
        assertTrue((128 until 160 step 4).any { pointer -> memoryWord(instance, pointer) != 0 })
    }

    @Test
    fun `memory grown by the clock while a file is created takes the descriptor`() = runTest {

        val instance = instanceWithMemory(pages = 1)
        val config = WasiConfig(
            preopens = listOf(PreopenDirectory("disk")),
            fileSystem = InMemoryFileSystem(),
            realtime = {
                growMemory(instance)
                4
            },
        )
        val imports = wasi(config).expect("wasi").imports { instance }
        writeMemoryWord(instance, 64, 'f'.code)

        val opened = createFile(imports, 64, 1, 128)

        assertEquals(Errno.SUCCESS.code, opened)
        assertEquals(4, memoryWord(instance, 128))
    }
}
