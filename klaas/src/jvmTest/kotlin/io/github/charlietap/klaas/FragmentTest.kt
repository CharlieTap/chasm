package io.github.charlietap.klaas

import java.util.concurrent.Callable
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class FragmentTest {

    @Test
    fun `fragments built on other writers assemble to the same bytes`() {

        fun first(code: CodeEmitter) {
            code.const(1_000_000)
            code.const("shared")
            code.invokeVirtual(LENGTH)
            code.instruction(Instruction.AddInt)
            code.returnValue(LocalKind.Int)
            code.finish()
        }

        fun second(code: CodeEmitter) {
            code.const("shared")
            code.invokeVirtual(LENGTH)
            code.const(2_000_000)
            code.instruction(Instruction.AddInt)
            code.returnValue(LocalKind.Int)
            code.finish()
        }

        val one = JvmMethod(OWNER, "one", JvmType.Int)
        val two = JvmMethod(OWNER, "two", JvmType.Int)

        val direct = Klaas()
        val directClass = direct.beginClass(OWNER)
        first(directClass.beginStaticMethod(one))
        second(directClass.beginStaticMethod(two))
        val expected = directClass.finish()

        val workerOne = Klaas()
        val fragmentOne = workerOne.beginFragment()
        first(fragmentOne.beginStaticMethod(one))
        val detachedOne = fragmentOne.detach()
        val workerTwo = Klaas()
        val fragmentTwo = workerTwo.beginFragment()
        second(fragmentTwo.beginStaticMethod(two))
        val detachedTwo = fragmentTwo.detach()

        val assembler = Klaas()
        val assembled = assembler.beginClass(OWNER)
        assembled.add(detachedOne)
        assembled.add(detachedTwo)
        val bytes = assembled.finish()

        assertContentEquals(expected, bytes)
        assertEquals(1_000_006, call(bytes, "one"))
        assertEquals(2_000_006, call(bytes, "two"))
    }

    @Test
    fun `fragments built on eight threads assemble to the bytes of a direct build`() {

        val methods = 200
        val threads = 8
        val perThread = methods / threads

        val direct = Klaas()
        val directClass = direct.beginClass(OWNER)
        for (index in 0 until methods) {
            emit(directClass.beginStaticMethod(method(index)), index)
        }
        val expected = directClass.finish()

        val pool = Executors.newFixedThreadPool(threads)
        val start = CyclicBarrier(threads)
        val fragments = try {
            val tasks = List(threads) { thread ->
                Callable {
                    val worker = Klaas()
                    start.await()
                    val fragment = worker.beginFragment()
                    for (index in thread * perThread until (thread + 1) * perThread) {
                        emit(fragment.beginStaticMethod(method(index)), index)
                    }
                    fragment.detach()
                }
            }
            pool.invokeAll(tasks).map { future -> future.get() }
        } finally {
            pool.shutdown()
        }

        val assembler = Klaas()
        val assembled = assembler.beginClass(OWNER)
        for (fragment in fragments) {
            assembled.add(fragment)
        }
        val bytes = assembled.finish()

        assertContentEquals(expected, bytes)
        assertEquals(199 * 1_000_003 + "text${199 % 17}".length, call(bytes, "m199", 1))
        assertEquals(-1, call(bytes, "m0", 0))
    }

    private fun method(index: Int): JvmMethod {
        return JvmMethod(OWNER, "m$index", JvmType.Int, JvmType.Int)
    }

    private fun emit(
        code: CodeEmitter,
        index: Int,
    ) {
        val negative = code.label()
        code.load(LocalKind.Int, 0)
        code.branch(Condition.Zero, negative)
        code.const(index * 1_000_003)
        code.const("text${index % 17}")
        code.invokeVirtual(LENGTH)
        code.instruction(Instruction.AddInt)
        code.returnValue(LocalKind.Int)
        code.bind(negative)
        code.frame(code.parameters)
        code.const(-1)
        code.returnValue(LocalKind.Int)
        code.finish()
    }
}
