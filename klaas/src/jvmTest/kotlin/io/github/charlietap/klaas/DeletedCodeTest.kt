package io.github.charlietap.klaas

import app.cash.burst.Burst
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes
import kotlin.test.Test
import kotlin.test.assertEquals

private val SURVIVES = JvmMethod(OWNER, "survives", JvmType.Int, JvmType.Int)
private val BUILDER = ClassType("Ljava/lang/StringBuilder;")
private val MATH = ClassType("Ljava/lang/Math;")
private val ARRAYS = ClassType("Ljava/util/Arrays;")
private val BOXED_LONG = ClassType("Ljava/lang/Long;")
private val WIDE_FIELD = JvmField(OWNER, "wide", JvmType.Long)
private val WIDE_STATIC = JvmField(OWNER, "wideStatic", JvmType.Long)

private fun maxStackAndLocals(bytes: ByteArray): Pair<Int, Int> {

    var maxima = Pair(-1, -1)
    ClassReader(bytes).accept(
        object : ClassVisitor(Opcodes.ASM9) {
            override fun visitMethod(
                access: Int,
                name: String?,
                descriptor: String?,
                signature: String?,
                exceptions: Array<out String>?,
            ): MethodVisitor? {
                if (name != SURVIVES.name) {
                    return null
                }
                return object : MethodVisitor(Opcodes.ASM9) {
                    override fun visitMaxs(
                        maxStack: Int,
                        maxLocals: Int,
                    ) {
                        maxima = Pair(maxStack, maxLocals)
                    }
                }
            }
        },
        0,
    )

    return maxima
}

private fun classWithDeletedCode(
    deleted: (CodeEmitter.() -> Unit)?,
    surviving: CodeEmitter.() -> Unit,
): ByteArray {
    return classWithDeletedCode({ }, deleted, surviving)
}

private fun classWithDeletedCode(
    before: CodeEmitter.() -> Unit,
    deleted: (CodeEmitter.() -> Unit)?,
    surviving: CodeEmitter.() -> Unit,
): ByteArray {

    val klass = Klaas().beginClass(OWNER)
    val code = klass.beginStaticMethod(SURVIVES)
    code.before()
    if (deleted != null) {
        val from = code.codeBytes
        code.deleted()
        code.delete(from, code.codeBytes)
    }
    code.surviving()
    code.finish()

    return klass.finish()
}

private fun CodeEmitter.returnThroughLocalThree() {
    load(LocalKind.Int, 0)
    store(LocalKind.Int, 3)
    load(LocalKind.Int, 3)
    returnValue(LocalKind.Int)
}

@Burst
class DeletedCodeTest {

    enum class DeletedPeak(
        val deleted: CodeEmitter.() -> Unit,
    ) {
        LONG_LOCAL_ABOVE_THE_OTHERS({
            const(0L)
            store(LocalKind.Long, 14)
        }),
        INT_LOCAL_ABOVE_THE_OTHERS({
            const(1)
            store(LocalKind.Int, 9)
        }),
        LOAD_OF_A_HIGH_LOCAL({
            load(LocalKind.Double, 20)
            instruction(Instruction.Pop2)
        }),
        INCREMENT_OF_A_HIGH_LOCAL({ increment(12, 1) }),
        WIDE_INT_LOCAL({
            const(1)
            store(LocalKind.Int, 300)
        }),
        WIDE_LONG_LOCAL({
            const(0L)
            store(LocalKind.Long, 65_533)
        }),
        WIDE_INCREMENT({ increment(400, 1000) }),
        WIDE_CONSTANT({
            const(1L shl 40)
            instruction(Instruction.Pop2)
        }),
        WIDE_CONSTANT_STORED_TO_A_HIGH_LOCAL({
            const(1L shl 40)
            store(LocalKind.Long, 14)
        }),
        SMALL_CONSTANTS_ABOVE_THE_STACK_PEAK({
            const(1)
            const(2)
            const(3)
            instruction(Instruction.Pop)
            instruction(Instruction.Pop)
            instruction(Instruction.Pop)
        }),
        DUPLICATED_LONG({
            const(0L)
            instruction(Instruction.Dup2)
            instruction(Instruction.Pop2)
            instruction(Instruction.Pop2)
        }),
        PEAK_BETWEEN_MARKS({
            mark()
            const(1.0)
            const(2.0)
            instruction(Instruction.Pop2)
            instruction(Instruction.Pop2)
            mark()
        }),
    }

    @Test
    fun `deleted code holding the highest local or the stack peak no longer counts towards the maxes`(
        case: DeletedPeak,
    ) {

        val expected = classWithDeletedCode(null) { returnThroughLocalThree() }
        val actual = classWithDeletedCode(case.deleted) { returnThroughLocalThree() }

        assertEquals(Pair(1, 4), maxStackAndLocals(expected))
        assertEquals(maxStackAndLocals(expected), maxStackAndLocals(actual))
        assertEquals(7, call(actual, "survives", 7))
    }

    enum class UnwrittenFrame(
        val surviving: CodeEmitter.() -> Unit,
    ) {
        SUPERSEDED_BY_A_FRAME_AT_THE_SAME_OFFSET({
            returnThroughLocalThree()
            frame(parameters, intTypes(3))
            frame(parameters)
            const(5)
            returnValue(LocalKind.Int)
        }),
        AT_THE_END_OF_THE_CODE({
            returnThroughLocalThree()
            frame(parameters, intTypes(3))
        }),
    }

    @Test
    fun `frames that are never written do not raise max_stack when the deleted peak is measured again`(
        case: UnwrittenFrame,
    ) {

        val actual = classWithDeletedCode({
            const(1)
            const(2)
            const(3)
            const(4)
            repeat(4) { _ -> instruction(Instruction.Pop) }
        }, case.surviving)

        assertEquals(Pair(1, 4), maxStackAndLocals(actual))
        assertEquals(7, call(actual, "survives", 7))
    }

    enum class KeptPeak(
        val before: CodeEmitter.() -> Unit,
        val deleted: CodeEmitter.() -> Unit,
        val surviving: CodeEmitter.() -> Unit,
        val maxima: Pair<Int, Int>,
    ) {
        STACK_PEAK_REACHED_AGAIN_AFTER_IT(
            { },
            {
                const(1)
                const(2)
                instruction(Instruction.Pop)
                instruction(Instruction.Pop)
            },
            {
                const(1)
                const(2)
                instruction(Instruction.AddInt)
                returnValue(LocalKind.Int)
            },
            Pair(2, 1),
        ),
        STACK_PEAK_REACHED_BEFORE_IT(
            {
                const(1)
                const(2)
                instruction(Instruction.AddInt)
                store(LocalKind.Int, 1)
            },
            {
                const(3)
                const(4)
                instruction(Instruction.Pop)
                instruction(Instruction.Pop)
            },
            {
                load(LocalKind.Int, 1)
                returnValue(LocalKind.Int)
            },
            Pair(2, 2),
        ),
        HIGHEST_LOCAL_ALSO_STORED_BEFORE_IT(
            {
                const(1)
                store(LocalKind.Int, 9)
            },
            {
                const(2)
                store(LocalKind.Int, 9)
            },
            {
                load(LocalKind.Int, 9)
                returnValue(LocalKind.Int)
            },
            Pair(1, 10),
        ),
        LONG_LOCAL_UNDER_A_SURVIVING_INT(
            { },
            {
                const(0L)
                store(LocalKind.Long, 14)
            },
            {
                const(1)
                store(LocalKind.Int, 15)
                load(LocalKind.Int, 15)
                returnValue(LocalKind.Int)
            },
            Pair(1, 16),
        ),
    }

    @Test
    fun `a highest local or stack peak that surviving code also reaches is kept`(
        case: KeptPeak,
    ) {

        val expected = classWithDeletedCode(case.before, null, case.surviving)
        val actual = classWithDeletedCode(case.before, case.deleted, case.surviving)

        assertEquals(case.maxima, maxStackAndLocals(expected))
        assertEquals(case.maxima, maxStackAndLocals(actual))
        load(actual)
    }

    enum class SurvivingCode(
        val surviving: CodeEmitter.() -> Unit,
    ) {
        INVOCATIONS({
            const("hello")
            invokeVirtual(LENGTH)
            load(LocalKind.Int, 0)
            const(2L)
            const(3L)
            invokeStatic(JvmMethod(MATH, "max", JvmType.Long, JvmType.Long, JvmType.Long))
            instruction(Instruction.LongToInt)
            instruction(Instruction.AddInt)
            instruction(Instruction.AddInt)
            new(BUILDER)
            instruction(Instruction.Dup)
            invokeSpecial(JvmMethod(BUILDER, "<init>", JvmType.Void))
            invokeInterface(JvmMethod.ofInterface(SEQUENCE, "length", JvmType.Int))
            instruction(Instruction.AddInt)
            const(4)
            newArray(JvmType.Long)
            instruction(Instruction.Dup)
            const(5L)
            invokeStatic(JvmMethod(ARRAYS, "fill", JvmType.Void, JvmType.Long.array(), JvmType.Long))
            instruction(Instruction.ArrayLength)
            instruction(Instruction.AddInt)
            const(2)
            newArray(JvmType.Char)
            invokeStatic(JvmMethod(JvmType.String, "valueOf", JvmType.String, JvmType.Char.array()))
            invokeVirtual(LENGTH)
            instruction(Instruction.AddInt)
            returnValue(LocalKind.Int)
        }),
        FIELDS({
            getStatic(JvmField(BOXED_LONG, "MAX_VALUE", JvmType.Long))
            instruction(Instruction.PushNull)
            const(1L)
            putField(WIDE_FIELD)
            instruction(Instruction.PushNull)
            getField(WIDE_FIELD)
            instruction(Instruction.CompareLong)
            const(9L)
            putStatic(WIDE_STATIC)
            returnValue(LocalKind.Int)
        }),
        SWITCHES({
            val done = label()
            val tableTargets = labels(this, 2)
            val lookupTargets = labels(this, 2)
            load(LocalKind.Int, 0)
            tableSwitch(0, done, tableTargets)
            bind(tableTargets[0])
            frame(parameters)
            const(10)
            returnValue(LocalKind.Int)
            bind(tableTargets[1])
            frame(parameters)
            load(LocalKind.Int, 0)
            lookupSwitch(done, intArrayOf(-5, 1000), lookupTargets)
            bind(lookupTargets[0])
            frame(parameters)
            const(20)
            returnValue(LocalKind.Int)
            bind(lookupTargets[1])
            frame(parameters)
            const(30)
            returnValue(LocalKind.Int)
            bind(done)
            frame(parameters)
            const(1L)
            const(2L)
            instruction(Instruction.AddLong)
            instruction(Instruction.LongToInt)
            returnValue(LocalKind.Int)
        }),
        BRANCHES_AND_FRAMES({
            val join = label()
            val skip = label()
            val present = label()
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
            load(LocalKind.Int, 0)
            branch(Condition.IntLess, skip)
            const(5)
            returnValue(LocalKind.Int)
            bind(skip)
            frame(parameters)
            instruction(Instruction.PushNull)
            branch(Condition.NotNull, present)
            const(6)
            returnValue(LocalKind.Int)
            bind(present)
            frame(parameters)
            const(7)
            returnValue(LocalKind.Int)
        }),
        WIDE_LOCALS({
            load(LocalKind.Int, 0)
            instruction(Instruction.IntToLong)
            store(LocalKind.Long, 300)
            const(2.5)
            store(LocalKind.Double, 302)
            load(LocalKind.Int, 0)
            store(LocalKind.Int, 310)
            increment(310, 1)
            increment(0, 1000)
            load(LocalKind.Long, 300)
            instruction(Instruction.LongToInt)
            load(LocalKind.Int, 310)
            instruction(Instruction.AddInt)
            load(LocalKind.Double, 302)
            instruction(Instruction.DoubleToInt)
            instruction(Instruction.AddInt)
            returnValue(LocalKind.Int)
        }),
        ARRAYS_AND_CONVERSIONS({
            const(3)
            newArray(JvmType.Long)
            store(LocalKind.Reference, 1)
            load(LocalKind.Reference, 1)
            const(0)
            const(7L)
            instruction(Instruction.ArrayStoreLong)
            load(LocalKind.Reference, 1)
            const(0)
            instruction(Instruction.ArrayLoadLong)
            instruction(Instruction.Dup2)
            instruction(Instruction.CompareLong)
            instruction(Instruction.IntToDouble)
            instruction(Instruction.DoubleToFloat)
            instruction(Instruction.FloatToLong)
            instruction(Instruction.LongToDouble)
            instruction(Instruction.DoubleToLong)
            instruction(Instruction.LongToFloat)
            instruction(Instruction.FloatToDouble)
            instruction(Instruction.DoubleToInt)
            load(LocalKind.Int, 0)
            instruction(Instruction.Swap)
            instruction(Instruction.SubInt)
            instruction(Instruction.Dup)
            instruction(Instruction.DupX1)
            instruction(Instruction.Pop)
            instruction(Instruction.Pop)
            const(1.5f)
            instruction(Instruction.FloatToInt)
            instruction(Instruction.AddInt)
            load(LocalKind.Reference, 1)
            instruction(Instruction.ArrayLength)
            instruction(Instruction.AddInt)
            returnValue(LocalKind.Int)
        }),
        CONSTANTS({
            const(100)
            const(1000)
            instruction(Instruction.AddInt)
            const(100_000)
            instruction(Instruction.AddInt)
            const(1.25f)
            instruction(Instruction.FloatToInt)
            instruction(Instruction.AddInt)
            const("text")
            invokeVirtual(LENGTH)
            instruction(Instruction.AddInt)
            const(OWNER)
            instruction(Instruction.Pop)
            const(2.75)
            instruction(Instruction.DoubleToInt)
            instruction(Instruction.AddInt)
            val patched = patchableInt()
            instruction(Instruction.AddInt)
            patch(patched, 70_000)
            const(1L shl 40)
            instruction(Instruction.LongToInt)
            instruction(Instruction.AddInt)
            returnValue(LocalKind.Int)
        }),
        CODE_MOVED_ONTO_VALUES_ON_THE_STACK({
            const(1)
            const(2)
            val before = mark()
            instruction(Instruction.AddInt)
            returnValue(LocalKind.Int)
            val from = mark()
            const(5L)
            instruction(Instruction.Pop2)
            move(from, mark(), before)
        }),
    }

    @Test
    fun `the maxes of code that survives a delete are counted as the emitter counts them`(
        case: SurvivingCode,
    ) {

        val expected = classWithDeletedCode(null, case.surviving)
        val actual = classWithDeletedCode({ instruction(Instruction.Nop) }, case.surviving)

        assertEquals(maxStackAndLocals(expected), maxStackAndLocals(actual))
        load(actual)
    }
}
