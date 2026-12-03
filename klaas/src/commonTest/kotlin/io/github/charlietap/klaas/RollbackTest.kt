package io.github.charlietap.klaas

import app.cash.burst.Burst
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

private fun filledClass(
    free: Int,
    afterwards: ClassBuilder.() -> Unit,
): ByteArray {
    val klass = Klaas().beginClass(OWNER)
    fill(klass, free)
    klass.afterwards()
    return klass.finish()
}

private fun textFragment(): ClassFragment {
    val fragment = Klaas().beginFragment()
    val code = fragment.beginStaticMethod(JvmMethod(OWNER, "large", JvmType.String))
    code.const("text")
    code.returnValue(LocalKind.Reference)
    code.finish()
    return fragment.detach()
}

private fun afterFragment(): ClassFragment {
    val fragment = Klaas().beginFragment()
    fragment.after()
    return fragment.detach()
}

@Burst
class RollbackTest {

    enum class Overflow(
        val free: Int,
        val define: ClassBuilder.() -> Unit,
        val afterwards: ClassBuilder.() -> Unit,
        val expected: ClassBuilder.() -> Unit = afterwards,
    ) {
        POOL_FULL_IN_THE_MIDDLE_OF_A_METHOD(
            3,
            {
                val code = beginStaticMethod(JvmMethod(OWNER, "failed", JvmType.Void))
                code.const("first")
                code.invokeStatic(JvmMethod(OTHER, "call", JvmType.Void))
            },
            { after() },
        ),
        FIELD_THAT_DOES_NOT_FIT(1, { addStaticField(JvmField(OWNER, "name", JvmType.String)) }, { }),
        ABSTRACT_METHOD_THAT_DOES_NOT_FIT(1, { addAbstractMethod(JvmMethod(OWNER, "gone", JvmType.Long)) }, { }),
        FRAGMENT_THAT_DOES_NOT_FIT(2, { add(textFragment()) }, { add(afterFragment()) }, { after() }),
    }

    @Test
    fun `a definition that does not fit the pool leaves the class unchanged`(
        case: Overflow,
    ) {

        val klass = Klaas().beginClass(OWNER)
        fill(klass, case.free)
        val constants = klass.constantCount

        assertFailsWith<KlaasClassFullException> { case.define(klass) }
        assertEquals(constants, klass.constantCount)

        case.afterwards(klass)
        assertContentEquals(filledClass(case.free, case.expected), klass.finish())
    }

    @Test
    fun `a method whose class fills stops accepting code`() {

        val klass = Klaas().beginClass(OWNER)
        fill(klass, free = 3)
        val code = klass.beginStaticMethod(JvmMethod(OWNER, "failed", JvmType.Void))
        code.const("first")

        assertFailsWith<KlaasClassFullException> { code.invokeStatic(JvmMethod(OTHER, "call", JvmType.Void)) }
        assertFailsWith<IllegalStateException> { code.returnVoid() }
    }

    @Test
    fun `aborting a method rolls back its code and constants`() {

        val klaas = Klaas()
        val reference = klaas.beginClass(OWNER)
        reference.after()
        val expected = reference.finish()

        val klass = klaas.beginClass(OWNER)
        val dropped = klass.beginStaticMethod(JvmMethod(OWNER, "dropped", JvmType.Int))
        dropped.const("never written")
        dropped.const(123_456_789)
        dropped.abort()
        klass.after()

        assertContentEquals(expected, klass.finish())
    }
}
