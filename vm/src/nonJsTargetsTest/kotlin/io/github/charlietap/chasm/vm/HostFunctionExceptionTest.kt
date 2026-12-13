package io.github.charlietap.chasm.vm

import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

class HostFunctionExceptionTest {

    @Test
    fun `an exception thrown by a host function reaches the caller`() {

        val vm = virtualMachineFactory()
        val store = vm.storeInit()
        val failure = IllegalArgumentException("the host refused")
        val fail = vm.allocateFunction(store, FunctionType(params = emptyList(), results = emptyList())) { throw failure }
            .expect("Failed to allocate function")
        val module = vm.moduleDecode("0061736d01000000010401600000020c0103656e76046661696c0000030201000707010372756e00010a0601040010000b".hexToByteArray())
            .expect("Failed to decode module")
        val instance = vm.moduleInstantiate(store, module, listOf(Import("env", "fail", fail))).expect("Failed to instantiate module")

        val actual = assertFailsWith<IllegalArgumentException> { vm.functionInvoke(store, instance, "run", emptyList()) }

        assertSame(failure, actual)
    }
}
