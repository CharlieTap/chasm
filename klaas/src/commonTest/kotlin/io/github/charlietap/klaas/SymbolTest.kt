package io.github.charlietap.klaas

import app.cash.burst.Burst
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@Burst
class SymbolTest {

    @Test
    fun `an interface method needs no descriptor string`() {

        val runnable = ClassType("Ljava/lang/Runnable;")
        val method = JvmMethod.ofInterface(runnable, "apply", JvmType.Long, JvmType.Int, JvmType.String.array())

        assertEquals("(I[Ljava/lang/String;)J", method.descriptor)
        assertEquals(MethodOwner.Interface, method.ownerKind)
        assertEquals(JvmMethod.of(runnable, "apply", "(I[Ljava/lang/String;)J", MethodOwner.Interface), method)
    }

    @Test
    fun `a method parsed from a descriptor counts its slots`() {

        val method = JvmMethod.of(OWNER, "mixed", "(J[[ILjava/lang/String;D)Ljava/lang/Object;")

        assertEquals(6, method.argumentSlots)
        assertEquals(1, method.returnSlots)
        assertEquals(JvmMethod(OWNER, "mixed", JvmType.Object, JvmType.Long, JvmType.Int.array().array(), JvmType.String, JvmType.Double), method)
    }

    enum class MalformedDescriptor(
        val descriptor: String,
    ) {
        UNTERMINATED_CLASS_NAME("(Lfoo)V"),
        EMPTY_CLASS_NAME("(L;)V"),
        NO_CLOSING_PARENTHESIS("(I"),
        NO_RETURN_TYPE("()"),
        UNKNOWN_TYPE("(X)V"),
        TWO_RETURN_TYPES("()VV"),
        TWO_RETURN_INTS("(I)II"),
        NO_OPENING_PARENTHESIS("I)V"),
        VOID_PARAMETER("(V)V"),
        ARRAY_WITHOUT_ELEMENT("([)V"),
        ARRAY_OF_VOID("()[V"),
        RETURN_CLASS_WITHOUT_SEMICOLON("(I)Ljava/lang/String"),
    }

    @Test
    fun `a malformed method descriptor is refused`(
        case: MalformedDescriptor,
    ) {
        assertFailsWith<IllegalArgumentException> { JvmMethod.of(OWNER, "m", case.descriptor) }
    }

    @Test
    fun `instructions and conditions expose their opcodes`() {
        assertEquals(0x00, Instruction.Nop.opcode)
        assertEquals(0x60, Instruction.AddInt.opcode)
        assertEquals(0xC3, Instruction.MonitorExit.opcode)
        assertEquals(0x99, Condition.Zero.opcode)
        assertEquals(0xC7, Condition.NotNull.opcode)
    }

    @Test
    fun `a label table keeps a label per index`() {

        val klass = Klaas().beginClass(OWNER)
        val code = klass.beginStaticMethod(JvmMethod(OWNER, "run", JvmType.Void))
        val first = code.label()
        val second = code.label()

        val table = LabelTable()
        table.resize(4)
        assertEquals(4, table.size)
        assertFalse(2 in table)
        table[2] = first
        table[0] = second
        assertTrue(2 in table)
        assertEquals(first, table[2])
        assertEquals(second, table[0])
        assertFailsWith<IllegalArgumentException> { table[1] }
        assertFailsWith<IllegalArgumentException> { table[4] = first }
        assertFalse(4 in table)

        table.resize(40)
        assertEquals(first, table[2])
        assertFalse(39 in table)
        table.add(second)
        assertEquals(41, table.size)
        assertEquals(second, table[40])
        table.resize(1)
        assertFalse(2 in table)
        table.resize(3)
        assertFalse(2 in table)
        table.clear()
        assertEquals(0, table.size)

        code.returnVoid()
        code.finish()
        klass.finish()
    }

    @Test
    fun `an int patch survives a round trip through its handle`() {

        val patch = IntPatch(17L)

        assertEquals(17L, patch.handle)
        assertEquals(patch, IntPatch(patch.handle))
    }
}
