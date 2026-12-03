package io.github.charlietap.klaas

import java.lang.reflect.Modifier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class EmitterTest {

    @Test
    fun `adds two ints`() {

        val klass = Klaas().beginClass(OWNER)
        val code = klass.beginStaticMethod(JvmMethod(OWNER, "add", JvmType.Int, JvmType.Int, JvmType.Int))
        code.load(LocalKind.Int, 0)
        code.load(LocalKind.Int, 1)
        code.instruction(Instruction.AddInt)
        code.returnValue(LocalKind.Int)
        code.finish()

        assertEquals(5, call(klass.finish(), "add", 2, 3))
    }

    @Test
    fun `a one byte instruction that grows the buffer is kept`() {

        val klass = Klaas().beginClass(OWNER)
        val code = klass.beginStaticMethod(JvmMethod(OWNER, "grows", JvmType.Int))
        while (code.codeBytes < 65_520) {
            if (code.codeBytes % 2 == 0) {
                code.const(1)
            } else {
                code.instruction(Instruction.Pop)
            }
        }
        code.const(5)
        code.returnValue(LocalKind.Int)
        code.finish()

        assertEquals(5, call(klass.finish(), "grows"))
    }

    @Test
    fun `a moved range raises max stack by only its own peak`() {

        val klass = Klaas().beginClass(OWNER)
        val moved = klass.beginStaticMethod(JvmMethod(OWNER, "moved", JvmType.Void))
        repeat(17_000) { _ -> moved.const(1L) }
        val before = moved.mark()
        repeat(17_000) { _ -> moved.store(LocalKind.Long, 0) }
        val from = moved.mark()
        moved.instruction(Instruction.Nop)
        moved.move(from, moved.mark(), before)
        moved.returnVoid()
        moved.finish()

        assertEquals(1, load(klass.finish()).declaredMethods.size)
    }

    @Test
    fun `an interface call runs`() {

        val klass = Klaas().beginClass(OWNER)

        val length = klass.beginStaticMethod(JvmMethod(OWNER, "length", JvmType.Int, JvmType.String))
        length.load(LocalKind.Reference, 0)
        length.invokeInterface(JvmMethod.ofInterface(SEQUENCE, "length", JvmType.Int))
        length.returnValue(LocalKind.Int)
        length.finish()

        val charAt = klass.beginStaticMethod(JvmMethod(OWNER, "charAt", JvmType.Char, JvmType.String, JvmType.Int))
        charAt.load(LocalKind.Reference, 0)
        charAt.load(LocalKind.Int, 1)
        charAt.invokeInterface(JvmMethod.ofInterface(SEQUENCE, "charAt", JvmType.Char, JvmType.Int))
        charAt.returnValue(LocalKind.Int)
        charAt.finish()

        val bytes = klass.finish()
        assertEquals(5, call(bytes, "length", "hello"))
        assertEquals('e', call(bytes, "charAt", "hello", 1))
    }

    @Test
    fun `a static method takes 255 parameter slots and an interface call 254 argument slots`() {

        val klass = Klaas().beginClass(OWNER)

        val wide = klass.beginStaticMethod(JvmMethod(OWNER, "wide", JvmType.Void, *INTS_255))
        wide.returnVoid()
        wide.finish()

        val calls = klass.beginStaticMethod(JvmMethod(OWNER, "calls", JvmType.Void))
        calls.invokeInterface(JvmMethod.ofInterface(SEQUENCE, "wide", JvmType.Void, *INTS_254))
        assertEquals(5, calls.codeBytes)
        calls.abort()

        assertEquals(1, load(klass.finish()).declaredMethods.size)
    }

    @Test
    fun `a constructor stays usable after a second initializeThis is refused`() {

        val klass = Klaas().beginClass(OWNER)
        val code = klass.beginConstructor(CONSTRUCTOR)
        code.load(LocalKind.Reference, 0)
        code.initializeThis(OBJECT_CONSTRUCTOR)
        code.load(LocalKind.Reference, 0)
        assertFailsWith<IllegalStateException> { code.initializeThis(OBJECT_CONSTRUCTOR) }
        code.instruction(Instruction.Pop)
        code.returnVoid()
        code.finish()

        val loaded = load(klass.finish())
        assertEquals(loaded, loaded.getConstructor().newInstance().javaClass)
    }

    @Test
    fun `line numbers are written once per offset and an empty table is left out`() {

        val klass = Klaas().beginClass(OWNER)

        val lined = klass.beginStaticMethod(JvmMethod(OWNER, "lined", JvmType.Int))
        lined.line(10)
        lined.line(11)
        lined.const(1)
        lined.line(12)
        lined.const(2)
        lined.instruction(Instruction.AddInt)
        lined.line(13)
        lined.returnValue(LocalKind.Int)
        lined.line(14)
        lined.finish()

        val trailing = klass.beginStaticMethod(JvmMethod(OWNER, "trailing", JvmType.Void))
        trailing.returnVoid()
        trailing.line(20)
        trailing.finish()

        val bytes = klass.finish()
        assertEquals(listOf(Pair(0, 11), Pair(1, 12), Pair(3, 13)), lineNumbers(bytes, "lined"))
        assertEquals(emptyList(), lineNumbers(bytes, "trailing"))
        assertEquals(3, call(bytes, "lined"))
    }

    @Test
    fun `line 0 and line 65535 are written`() {

        val klass = Klaas().beginClass(OWNER)
        val code = klass.beginStaticMethod(JvmMethod(OWNER, "edges", JvmType.Int))
        code.line(0)
        code.const(1)
        code.line(65_535)
        code.returnValue(LocalKind.Int)
        code.finish()

        val bytes = klass.finish()
        assertEquals(listOf(Pair(0, 0), Pair(1, 65_535)), lineNumbers(bytes, "edges"))
        assertEquals(1, call(bytes, "edges"))
    }

    @Test
    fun `constructing another object before the super call does not initialise this`() {

        val klass = Klaas().beginClass(OWNER)
        val code = klass.beginConstructor(JvmMethod(OWNER, "<init>", JvmType.Void, JvmType.Int))
        val done = code.label()

        code.new(JvmType.Object)
        code.instruction(Instruction.Dup)
        code.invokeSpecial(OBJECT_CONSTRUCTOR)
        code.instruction(Instruction.Pop)
        code.load(LocalKind.Reference, 0)
        code.initializeThis(OBJECT_CONSTRUCTOR)
        code.load(LocalKind.Int, 1)
        code.branch(Condition.Zero, done)
        code.bind(done)
        code.frame(code.parameters)
        code.returnVoid()
        code.finish()

        val loaded = load(klass.finish())
        assertEquals(loaded, loaded.getConstructor(Int::class.java).newInstance(1).javaClass)
    }

    @Test
    fun `a static initializer runs when the class is initialised`() {

        val klass = Klaas().beginClass(OWNER)
        val value = JvmField(OWNER, "value", JvmType.Int)
        klass.addStaticField(value)

        val code = klass.beginStaticInitializer()
        code.const(42)
        code.putStatic(value)
        code.returnVoid()
        code.finish()

        assertEquals(42, load(klass.finish()).getDeclaredField("value").getInt(null))
    }

    @Test
    fun `native and abstract methods are declared without code`() {

        val klass = Klaas().beginClass(OWNER, access = ClassAccess.Abstract)
        klass.addNativeMethod(JvmMethod(OWNER, "native", JvmType.Int))
        klass.addAbstractMethod(JvmMethod(OWNER, "abstract", JvmType.Void))

        val loaded = load(klass.finish())
        assertTrue(Modifier.isAbstract(loaded.modifiers))
        assertTrue(Modifier.isNative(loaded.getDeclaredMethod("native").modifiers))
        assertTrue(Modifier.isAbstract(loaded.getDeclaredMethod("abstract").modifiers))
    }
}
