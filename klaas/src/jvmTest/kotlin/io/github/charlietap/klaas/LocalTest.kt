package io.github.charlietap.klaas

import app.cash.burst.Burst
import kotlin.test.Test
import kotlin.test.assertEquals

@Burst
class LocalTest {

    enum class Kind(
        val type: ValueType,
        val localKind: LocalKind,
        val value: Any,
    ) {
        INT(JvmType.Int, LocalKind.Int, 1_234_567),
        LONG(JvmType.Long, LocalKind.Long, 1L shl 40),
        FLOAT(JvmType.Float, LocalKind.Float, 1.5f),
        DOUBLE(JvmType.Double, LocalKind.Double, 2.5),
        REFERENCE(JvmType.String, LocalKind.Reference, "text"),
    }

    enum class Width(
        val local: Int,
        val bytes: Int,
    ) {
        SHORT_FORM(3, 1),
        BYTE_INDEX(200, 2),
        WIDE_INDEX(300, 4),
        LAST_WIDE_INDEX(65533, 4),
    }

    @Test
    fun `a value stored in a local loads back`(
        kind: Kind,
        width: Width,
    ) {

        val klass = Klaas().beginClass(OWNER)
        val code = klass.beginStaticMethod(JvmMethod(OWNER, "local", kind.type, kind.type))
        code.load(kind.localKind, 0)
        code.store(kind.localKind, width.local)
        code.load(kind.localKind, width.local)
        code.returnValue(kind.localKind)
        assertEquals(1 + 2 * width.bytes + 1, code.codeBytes)
        code.finish()

        assertEquals(kind.value, call(klass.finish(), "local", kind.value))
    }

    enum class Increment(
        val local: Int,
        val amount: Int,
        val codeBytes: Int,
    ) {
        BYTE_AMOUNT(1, 127, 7),
        NEGATIVE_BYTE_AMOUNT(1, -128, 7),
        SHORT_AMOUNT(1, 1000, 10),
        SHORT_MIN_AMOUNT(1, -32768, 10),
        LOCAL_PAST_A_BYTE(300, 3, 16),
        LAST_LOCAL(65534, -32768, 16),
    }

    @Test
    fun `an increment takes its shortest encoding and runs`(
        case: Increment,
    ) {

        val klass = Klaas().beginClass(OWNER)
        val code = klass.beginStaticMethod(JvmMethod(OWNER, "increment", JvmType.Int, JvmType.Int))
        code.load(LocalKind.Int, 0)
        code.store(LocalKind.Int, case.local)
        code.increment(case.local, case.amount)
        code.load(LocalKind.Int, case.local)
        code.returnValue(LocalKind.Int)
        assertEquals(case.codeBytes, code.codeBytes)
        code.finish()

        assertEquals(5 + case.amount, call(klass.finish(), "increment", 5))
    }
}
