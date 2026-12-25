package io.github.charlietap.chasm.system1

import io.github.charlietap.chasm.embedding.instance
import io.github.charlietap.chasm.embedding.module
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.store
import io.github.charlietap.chasm.system1.fixture.exitGuest
import io.github.charlietap.chasm.system1.fixture.guestTest
import io.github.charlietap.chasm.system1.fixture.noMemoryGuest
import io.github.charlietap.chasm.system1.fixture.unknownImportsGuest
import io.github.charlietap.chasm.system1.fixture.yieldGuest
import io.github.charlietap.chasm.wasi.internal.Errno
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class ImportsTest {

    @Test
    fun `an unknown name and a known one with another type are left out`() = runTest {

        val module = module(unknownImportsGuest()).expect("module")
        val store = store()
        val wasi = wasi().expect("wasi")

        val imports = wasi.imports(store, module).map { import -> import.moduleName to import.entityName }

        assertEquals(listOf("wasi_snapshot_preview1" to "sched_yield"), imports)
    }

    @Test
    fun `a module with no memory gets a fault`() = guestTest(noMemoryGuest()) { guest ->

        val result = guest.wasi.start(guest.store, guest.instance)

        assertEquals(ChasmResult.Success(Errno.FAULT.code), result)
    }

    @Test
    fun `two modules share one Wasi`() = runTest {

        val store = store()
        val wasi = wasi().expect("wasi")
        val first = module(exitGuest()).expect("first module")
        val second = module(yieldGuest()).expect("second module")

        val instances = listOf(first, second).map { module -> instance(store, module, wasi.imports(store, module)) }

        instances.forEach { instance -> assertIs<ChasmResult.Success<*>>(instance) }
    }

    @Test
    fun `two stores share one Wasi`() = runTest {

        val wasi = wasi().expect("wasi")
        val module = module(yieldGuest()).expect("module")

        val instances = listOf(store(), store()).map { store -> instance(store, module, wasi.imports(store, module)) }

        instances.forEach { instance -> assertIs<ChasmResult.Success<*>>(instance) }
    }
}
