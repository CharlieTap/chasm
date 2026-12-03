package io.github.charlietap.klaas

import app.cash.burst.Burst
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes
import kotlin.test.Test
import kotlin.test.assertEquals

private fun frameKinds(
    bytes: ByteArray,
    method: String,
): List<Int> {

    val kinds = ArrayList<Int>()
    ClassReader(bytes).accept(
        object : ClassVisitor(Opcodes.ASM9) {
            override fun visitMethod(
                access: Int,
                name: String?,
                descriptor: String?,
                signature: String?,
                exceptions: Array<out String>?,
            ): MethodVisitor? {
                if (name != method) {
                    return null
                }
                return object : MethodVisitor(Opcodes.ASM9) {
                    override fun visitFrame(
                        type: Int,
                        numLocal: Int,
                        local: Array<out Any>?,
                        numStack: Int,
                        stack: Array<out Any>?,
                    ) {
                        kinds.add(type)
                    }
                }
            }
        },
        0,
    )

    return kinds
}

private fun firstFrameType(
    bytes: ByteArray,
    method: String,
): Int {

    val reader = ClassReader(bytes)
    val text = CharArray(reader.maxStringLength)
    var at = reader.header + 6
    at += 2 + 2 * reader.readUnsignedShort(at)

    val fields = reader.readUnsignedShort(at)
    at += 2
    for (field in 0 until fields) {
        val attributes = reader.readUnsignedShort(at + 6)
        at += 8
        for (attribute in 0 until attributes) {
            at += 6 + reader.readInt(at + 2)
        }
    }

    val methods = reader.readUnsignedShort(at)
    at += 2
    for (candidate in 0 until methods) {
        val name = reader.readUTF8(at + 2, text)
        val attributes = reader.readUnsignedShort(at + 6)
        at += 8
        for (attribute in 0 until attributes) {
            if (name == method && reader.readUTF8(at, text) == "Code") {
                return stackMapFirstFrameType(reader, at + 6, text)
            }
            at += 6 + reader.readInt(at + 2)
        }
    }

    error("No code for $method")
}

private fun stackMapFirstFrameType(
    reader: ClassReader,
    code: Int,
    text: CharArray,
): Int {

    var at = code + 8 + reader.readInt(code + 4)
    at += 2 + 8 * reader.readUnsignedShort(at)
    val attributes = reader.readUnsignedShort(at)
    at += 2
    for (attribute in 0 until attributes) {
        if (reader.readUTF8(at, text) == "StackMapTable") {
            return reader.readByte(at + 8)
        }
        at += 6 + reader.readInt(at + 2)
    }

    error("No StackMapTable")
}

private fun CodeEmitter.pickAfter(
    gap: Int,
    locals: Locals,
) {

    val zero = label()
    repeat(gap) { _ -> instruction(Instruction.Nop) }
    load(LocalKind.Int, 0)
    branch(Condition.Zero, zero)
    const(1)
    returnValue(LocalKind.Int)
    bind(zero)
    frame(locals)
    const(2)
    returnValue(LocalKind.Int)
}

private fun CodeEmitter.divideAfter(gap: Int) {

    val start = label()
    val end = label()
    val handler = label()
    bind(start)
    repeat(gap) { _ -> instruction(Instruction.Nop) }
    const(1)
    load(LocalKind.Int, 0)
    instruction(Instruction.DivInt)
    returnValue(LocalKind.Int)
    bind(end)
    bind(handler)
    frame(parameters, frameType(ARITHMETIC))
    instruction(Instruction.Pop)
    const(-1)
    returnValue(LocalKind.Int)
    tryCatch(start, end, handler, ARITHMETIC)
}

@Burst
class FrameTest {

    enum class FrameKind(
        val kinds: List<Int>,
        val firstFrameType: Int,
        val calls: List<Pair<Int, Int>>,
        val body: CodeEmitter.() -> Unit,
    ) {
        SAME(listOf(Opcodes.F_SAME), 6, listOf(5 to 1, 0 to 2), { pickAfter(0, parameters) }),
        SAME_AFTER_A_LONG_GAP(listOf(Opcodes.F_SAME), 251, listOf(5 to 1, 0 to 2), { pickAfter(64, parameters) }),
        SAME_LOCALS_AND_ONE_STACK_ITEM(listOf(Opcodes.F_SAME1), 68, listOf(5 to 0, 0 to -1), { divideAfter(0) }),
        SAME_LOCALS_AND_ONE_STACK_ITEM_AFTER_A_LONG_GAP(listOf(Opcodes.F_SAME1), 247, listOf(5 to 0, 0 to -1), { divideAfter(64) }),
        CHOP_OF_THE_PARAMETERS(listOf(Opcodes.F_CHOP), 250, listOf(5 to 1, 0 to 2), { pickAfter(0, locals(FrameTypes())) }),
        APPEND_AND_SAME_IN_A_LOOP(listOf(Opcodes.F_APPEND, Opcodes.F_SAME), 252, listOf(100 to 5050, 0 to 0), {
            val locals = locals(intTypes(2))
            val head = label()
            val done = label()
            const(0)
            store(LocalKind.Int, 1)
            bind(head)
            frame(locals)
            load(LocalKind.Int, 0)
            branch(Condition.NotPositive, done)
            load(LocalKind.Int, 1)
            load(LocalKind.Int, 0)
            instruction(Instruction.AddInt)
            store(LocalKind.Int, 1)
            increment(0, -1)
            goto(head)
            bind(done)
            frame(locals)
            load(LocalKind.Int, 1)
            returnValue(LocalKind.Int)
        }),
        APPEND_AFTER_A_FRAME_SUPERSEDED_AT_THE_SAME_OFFSET(listOf(Opcodes.F_APPEND), 252, listOf(1 to 5, 0 to 0), {
            val locals = locals(intTypes(2))
            val done = label()
            const(0)
            store(LocalKind.Int, 1)
            load(LocalKind.Int, 0)
            branch(Condition.Zero, done)
            increment(1, 5)
            bind(done)
            frame(parameters)
            mark()
            frame(locals)
            load(LocalKind.Int, 1)
            returnValue(LocalKind.Int)
        }),
        FULL_WITH_TWO_STACK_ITEMS(listOf(Opcodes.F_FULL), 255, listOf(0 to 3, 5 to 7), {
            val join = label()
            const(1)
            const(2)
            load(LocalKind.Int, 0)
            branch(Condition.Zero, join)
            instruction(Instruction.Pop)
            instruction(Instruction.Pop)
            const(3)
            const(4)
            bind(join)
            frame(parameters, intTypes(2))
            instruction(Instruction.AddInt)
            returnValue(LocalKind.Int)
        }),
        FULL_WHEN_FOUR_LOCALS_ARE_ADDED(listOf(Opcodes.F_FULL), 255, listOf(5 to 5), {
            val done = label()
            for (local in 1..4) {
                const(0)
                store(LocalKind.Int, local)
            }
            load(LocalKind.Int, 0)
            branch(Condition.Zero, done)
            bind(done)
            frame(locals(intTypes(5)))
            load(LocalKind.Int, 0)
            returnValue(LocalKind.Int)
        }),
    }

    @Test
    fun `a frame takes the kind its locals and stack call for`(
        case: FrameKind,
    ) {

        val klass = Klaas().beginClass(OWNER)
        val code = klass.beginStaticMethod(JvmMethod(OWNER, "framed", JvmType.Int, JvmType.Int))
        case.body(code)
        code.finish()

        val bytes = klass.finish()
        assertEquals(case.kinds, frameKinds(bytes, "framed"))
        assertEquals(case.firstFrameType, firstFrameType(bytes, "framed"))
        for ((argument, result) in case.calls) {
            assertEquals(result, call(bytes, "framed", argument))
        }
    }

    @Test
    fun `a constructor with a branch after the super call verifies`() {

        val klass = Klaas().beginClass(OWNER)
        val value = JvmField(OWNER, "value", JvmType.Int)
        klass.addInstanceField(value)
        val code = klass.beginConstructor(JvmMethod(OWNER, "<init>", JvmType.Void, JvmType.Int))
        val positive = code.label()

        code.load(LocalKind.Reference, 0)
        code.initializeThis(OBJECT_CONSTRUCTOR)
        code.load(LocalKind.Int, 1)
        code.branch(Condition.Positive, positive)
        code.const(0)
        code.store(LocalKind.Int, 1)
        code.bind(positive)
        code.frame(code.parameters)
        code.load(LocalKind.Reference, 0)
        code.load(LocalKind.Int, 1)
        code.putField(value)
        code.returnVoid()
        code.finish()

        val loaded = load(klass.finish())
        val field = loaded.getDeclaredField("value")
        assertEquals(7, field.getInt(loaded.getConstructor(Int::class.java).newInstance(7)))
        assertEquals(0, field.getInt(loaded.getConstructor(Int::class.java).newInstance(-7)))
    }

    @Test
    fun `an object under construction on the stack is framed with uninitialized`() {

        val klass = Klaas().beginClass(OWNER)
        val builder = ClassType("Ljava/lang/StringBuilder;")
        val code = klass.beginStaticMethod(JvmMethod(OWNER, "make", JvmType.String, JvmType.Int))
        val allocation = code.label()
        val other = code.label()
        val join = code.label()

        code.bind(allocation)
        code.new(builder)
        code.instruction(Instruction.Dup)
        code.load(LocalKind.Int, 0)
        code.branch(Condition.Zero, other)
        code.const("one")
        code.goto(join)
        code.bind(other)
        val underConstruction = FrameTypes()
        underConstruction.add(code.uninitialized(allocation))
        underConstruction.add(code.uninitialized(allocation))
        code.frame(code.parameters, underConstruction)
        code.const("other")
        code.bind(join)
        underConstruction.add(code.frameType(JvmType.String))
        code.frame(code.parameters, underConstruction)
        code.invokeSpecial(JvmMethod(builder, "<init>", JvmType.Void, JvmType.String))
        code.invokeVirtual(JvmMethod(builder, "toString", JvmType.String))
        code.returnValue(LocalKind.Reference)
        code.finish()

        val bytes = klass.finish()
        assertEquals("one", call(bytes, "make", 1))
        assertEquals("other", call(bytes, "make", 0))
    }
}
