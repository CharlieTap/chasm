package io.github.charlietap.klaas

import app.cash.burst.Burst
import java.lang.reflect.InvocationTargetException
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

private const val EDITED = "edited"

@Burst
class EditTest {

    enum class Edit(
        val method: JvmMethod,
        val check: (ByteArray) -> Unit,
        val body: CodeEmitter.() -> Unit,
    ) {
        DELETE_AND_MOVE_AROUND_A_SWITCH_AND_A_HANDLER(
            JvmMethod(OWNER, EDITED, JvmType.Int, JvmType.Int),
            { bytes ->
                assertEquals(17, call(bytes, EDITED, 0))
                assertEquals(-1, call(bytes, EDITED, 1))
                assertEquals(30, call(bytes, EDITED, 9))
            },
            {
                val locals = locals()
                val zero = label()
                val one = label()
                val other = label()
                val start = label()
                val end = label()
                val handler = label()
                val table = LabelTable()
                table.add(zero)
                table.add(one)

                val head = mark()
                val deadStart = codeBytes
                const(123456)
                store(LocalKind.Int, 5)
                val deadEnd = codeBytes

                bind(start)
                load(LocalKind.Int, 0)
                tableSwitch(0, other, table)
                bind(zero)
                frame(locals)
                const(10)
                load(LocalKind.Int, 1)
                instruction(Instruction.AddInt)
                returnValue(LocalKind.Int)
                bind(one)
                frame(locals)
                const(1)
                const(0)
                instruction(Instruction.DivInt)
                returnValue(LocalKind.Int)
                bind(other)
                frame(locals)
                const(30)
                returnValue(LocalKind.Int)
                bind(end)
                bind(handler)
                frame(locals, frameType(ARITHMETIC))
                instruction(Instruction.Pop)
                const(-1)
                returnValue(LocalKind.Int)
                tryCatch(start, end, handler, ARITHMETIC)

                val initialiser = mark()
                const(7)
                store(LocalKind.Int, 1)
                move(initialiser, mark(), head)
                delete(deadStart, deadEnd)
                define(locals, intTypes(2))
                assemble()
                assertEquals(0, assembledOffset(offset(initialiser)))
            },
        ),
        MOVE_TO_THE_END_OF_THE_METHOD(
            JvmMethod(OWNER, EDITED, JvmType.Int),
            { bytes -> assertEquals(9, call(bytes, EDITED)) },
            {
                val skip = label()
                val tail = label()
                goto(skip)
                val from = mark()
                bind(tail)
                frame(parameters)
                const(9)
                returnValue(LocalKind.Int)
                val to = mark()
                bind(skip)
                frame(parameters)
                goto(tail)
                move(from, to, mark())
                assemble()
                assertEquals(6, assembledOffset(offset(from)))
            },
        ),
        TRY_RANGE_ENDING_AT_THE_START_OF_MOVED_CODE(
            JvmMethod(OWNER, EDITED, JvmType.Int),
            { bytes -> assertEquals(-1, call(bytes, EDITED)) },
            {
                val start = label()
                val end = label()
                val handler = label()
                val head = mark()
                goto(start)
                bind(handler)
                frame(parameters, frameType(ARITHMETIC))
                instruction(Instruction.Pop)
                const(-1)
                returnValue(LocalKind.Int)
                bind(start)
                frame(parameters)
                const(1)
                const(0)
                instruction(Instruction.DivInt)
                returnValue(LocalKind.Int)
                bind(end)
                tryCatch(start, end, handler, ARITHMETIC)
                val from = mark()
                const(7)
                store(LocalKind.Int, 0)
                move(from, mark(), head)
                assemble()
                assertEquals(0, assembledOffset(offset(from)))
                assertEquals(codeBytes, assembledEnd(offset(from)))
            },
        ),
        TRY_RANGE_ENDING_BETWEEN_TWO_ADJACENT_MOVED_RANGES(
            JvmMethod(OWNER, EDITED, JvmType.Int, JvmType.Int),
            { bytes ->
                assertEquals(-1, call(bytes, EDITED, 0))
                assertEquals(1, call(bytes, EDITED, 1))
            },
            {
                val start = label()
                val end = label()
                val handler = label()
                val head = mark()
                const(1)
                load(LocalKind.Int, 0)
                instruction(Instruction.DivInt)
                returnValue(LocalKind.Int)
                val firstFrom = mark()
                bind(start)
                const(7)
                store(LocalKind.Int, 1)
                val firstTo = mark()
                bind(end)
                val secondFrom = mark()
                const(8)
                store(LocalKind.Int, 2)
                val secondTo = mark()
                bind(handler)
                frame(parameters, frameType(ARITHMETIC))
                instruction(Instruction.Pop)
                const(-1)
                returnValue(LocalKind.Int)
                tryCatch(start, end, handler, ARITHMETIC)
                move(firstFrom, firstTo, head)
                move(secondFrom, secondTo, head)
                assemble()
                assertEquals(0, assembledOffset(offset(firstFrom)))
            },
        ),
        LABEL_AT_THE_START_OF_MOVED_CODE(
            JvmMethod(OWNER, EDITED, JvmType.Int, JvmType.Int),
            { bytes ->
                assertEquals(5, call(bytes, EDITED, 0))
                assertEquals(0, call(bytes, EDITED, -3))
            },
            {
                val exit = label()
                val head = mark()
                load(LocalKind.Int, 0)
                branch(Condition.Zero, exit)
                const(5)
                returnValue(LocalKind.Int)
                bind(exit)
                frame(parameters)
                val from = mark()
                increment(0, 3)
                val to = mark()
                load(LocalKind.Int, 0)
                returnValue(LocalKind.Int)
                move(from, to, head)
            },
        ),
        LABEL_AT_THE_END_OF_MOVED_CODE(
            JvmMethod(OWNER, EDITED, JvmType.Int, JvmType.Int),
            { bytes ->
                assertEquals(5, call(bytes, EDITED, 0))
                assertEquals(5, call(bytes, EDITED, 1))
            },
            {
                val end = label()
                val head = mark()
                const(5)
                returnValue(LocalKind.Int)
                val from = mark()
                load(LocalKind.Int, 0)
                branch(Condition.Zero, end)
                increment(0, 3)
                bind(end)
                frame(parameters)
                val to = mark()
                frame(parameters)
                load(LocalKind.Int, 0)
                returnValue(LocalKind.Int)
                move(from, to, head)
            },
        ),
        LABEL_IN_THE_HOLE_OF_A_SECOND_MOVE(
            JvmMethod(OWNER, EDITED, JvmType.Int, JvmType.Int),
            { bytes ->
                assertEquals(0, call(bytes, EDITED, -6))
                assertEquals(4, call(bytes, EDITED, 1))
            },
            {
                val negative = label()
                val head = mark()
                load(LocalKind.Int, 0)
                branch(Condition.Negative, negative)
                load(LocalKind.Int, 0)
                returnValue(LocalKind.Int)
                val firstFrom = mark()
                increment(0, 1)
                val firstTo = mark()
                bind(negative)
                frame(parameters)
                val secondFrom = mark()
                increment(0, 2)
                val secondTo = mark()
                const(0)
                returnValue(LocalKind.Int)
                move(firstFrom, firstTo, head)
                move(secondFrom, secondTo, head)
                assemble()
                assertEquals(0, assembledOffset(offset(firstFrom)))
                assertEquals(3, assembledOffset(offset(secondFrom)))
                assertEquals(codeBytes - 2, assembledOffset(offset(secondTo)))
            },
        ),
        MOVE_TO_VALUES_ON_THE_STACK(
            JvmMethod(OWNER, EDITED, JvmType.Int),
            { bytes -> assertEquals(1, call(bytes, EDITED)) },
            {
                const(0)
                val before = mark()
                instruction(Instruction.Pop)
                load(LocalKind.Int, 0)
                returnValue(LocalKind.Int)
                val from = mark()
                const(1)
                store(LocalKind.Int, 0)
                move(from, mark(), before)
            },
        ),
        EMPTY_EXCEPTION_RANGE_IN_MOVED_CODE(
            JvmMethod(OWNER, EDITED, JvmType.Int),
            { bytes ->
                val escaped = assertFailsWith<InvocationTargetException> { call(bytes, EDITED) }
                assertIs<ArithmeticException>(escaped.cause)
            },
            {
                val empty = label()
                val handler = label()
                val head = mark()
                const(1)
                const(0)
                instruction(Instruction.DivInt)
                returnValue(LocalKind.Int)
                val from = mark()
                bind(empty)
                const(7)
                instruction(Instruction.Pop)
                val to = mark()
                bind(handler)
                frame(parameters, frameType(ARITHMETIC))
                instruction(Instruction.Pop)
                const(-1)
                returnValue(LocalKind.Int)
                tryCatch(empty, empty, handler, ARITHMETIC)
                move(from, to, head)
            },
        ),
        LINES_AT_THE_EDGES_OF_MOVED_CODE(
            JvmMethod(OWNER, EDITED, JvmType.Int, JvmType.Int),
            { bytes ->
                assertEquals(listOf(Pair(0, 10), Pair(3, 20), Pair(9, 30)), lineNumbers(bytes, EDITED))
                assertEquals(1, call(bytes, EDITED, 0))
                assertEquals(7, call(bytes, EDITED, -1))
            },
            {
                val tail = label()
                val head = mark()
                line(20)
                load(LocalKind.Int, 0)
                branch(Condition.Zero, tail)
                load(LocalKind.Int, 0)
                returnValue(LocalKind.Int)
                line(30)
                val from = mark()
                line(10)
                increment(0, 1)
                line(11)
                val to = mark()
                bind(tail)
                frame(parameters)
                const(7)
                returnValue(LocalKind.Int)
                move(from, to, head)
            },
        ),
        MOVE_AND_DELETE_OF_POOLED_CONSTANTS(
            JvmMethod(OWNER, EDITED, JvmType.Int, JvmType.Int),
            { bytes -> assertEquals(5, call(bytes, EDITED, 0)) },
            {
                val skip = label()
                val head = mark()
                load(LocalKind.Int, 0)
                branch(Condition.Zero, skip)
                const("moved")
                invokeVirtual(LENGTH)
                returnValue(LocalKind.Int)
                bind(skip)
                frame(parameters)
                const(1_000_000)
                returnValue(LocalKind.Int)

                val deletedStart = codeBytes
                const("deleted")
                instruction(Instruction.Pop)
                val deletedEnd = codeBytes

                val from = mark()
                const(2_000_000)
                store(LocalKind.Int, 0)
                move(from, mark(), head)
                delete(deletedStart, deletedEnd)
            },
        ),
        PATCHES_IN_MOVED_AND_DELETED_CODE(
            JvmMethod(OWNER, EDITED, JvmType.Int, JvmType.Int),
            { bytes -> assertEquals(40_002, call(bytes, EDITED, 0)) },
            {
                val head = mark()
                load(LocalKind.Int, 0)
                const(2)
                instruction(Instruction.AddInt)
                returnValue(LocalKind.Int)

                val deletedStart = codeBytes
                val deleted = patchableInt()
                instruction(Instruction.Pop)
                val deletedEnd = codeBytes

                val from = mark()
                val moved = patchableInt()
                store(LocalKind.Int, 0)
                move(from, mark(), head)
                delete(deletedStart, deletedEnd)

                patch(moved, 40_000)
                patch(deleted, 1)
            },
        ),
        PATCHES_KEPT_AS_HANDLES(
            JvmMethod(OWNER, EDITED, JvmType.Int),
            { bytes -> assertEquals(2_000_040, call(bytes, EDITED)) },
            {
                val handles = LongArray(2)
                handles[0] = patchableInt().handle
                handles[1] = patchableInt().handle
                instruction(Instruction.AddInt)
                returnValue(LocalKind.Int)
                patch(IntPatch(handles[0]), 40)
                patch(IntPatch(handles[1]), 2_000_000)
            },
        ),
        PATCH_TO_A_SHORT(
            JvmMethod(OWNER, EDITED, JvmType.Int),
            { bytes -> assertEquals(1007, call(bytes, EDITED)) },
            {
                const(1000)
                val patch = patchableInt()
                instruction(Instruction.AddInt)
                returnValue(LocalKind.Int)
                patch(patch, 7)
            },
        ),
        PATCH_TO_A_POOLED_INT(
            JvmMethod(OWNER, EDITED, JvmType.Int),
            { bytes -> assertEquals(3_001_000, call(bytes, EDITED)) },
            {
                const(1000)
                val patch = patchableInt()
                instruction(Instruction.AddInt)
                returnValue(LocalKind.Int)
                patch(patch, 3_000_000)
            },
        ),
    }

    @Test
    fun `an edited method runs and a fragment assembles it to the bytes of a direct build`(
        case: Edit,
    ) {

        val methods = listOf(case.method, JvmMethod.of(OWNER, "again", case.method.descriptor))

        val direct = Klaas().beginClass(OWNER)
        for (method in methods) {
            val code = direct.beginStaticMethod(method)
            case.body(code)
            code.finish()
        }
        val expected = direct.finish()

        val fragment = Klaas().beginFragment()
        for (method in methods) {
            val code = fragment.beginStaticMethod(method)
            case.body(code)
            code.finish()
        }
        val detached = fragment.detach()
        val assembled = Klaas().beginClass(OWNER)
        assembled.add(detached)
        val bytes = assembled.finish()

        assertContentEquals(expected, bytes)
        case.check(bytes)
    }

    enum class RefusedEdit(
        val message: String,
        val returns: JvmType,
        val result: Any?,
        val body: CodeEmitter.(refused: (CodeEmitter.() -> Unit) -> Unit) -> Unit,
    ) {
        MOVE_THAT_CHANGES_THE_STACK_DEPTH("Moved code must leave the stack as it found it: depth 0 before, 1 after", JvmType.Int, 1, { refused ->
            val before = mark()
            val from = mark()
            const(1)
            val to = mark()
            refused { move(from, to, before) }
            returnValue(LocalKind.Int)
        }),
        MOVE_THAT_ENDS_BEFORE_IT_STARTS("Moved code starts after it ends", JvmType.Void, null, { refused ->
            val from = mark()
            const(0)
            instruction(Instruction.Pop)
            val to = mark()
            refused { move(to, from, from) }
            returnVoid()
        }),
        MOVE_INTO_ITSELF("Code cannot move into itself: 1", JvmType.Void, null, { refused ->
            val from = mark()
            instruction(Instruction.Nop)
            val middle = mark()
            instruction(Instruction.Nop)
            val to = mark()
            refused { move(from, to, middle) }
            returnVoid()
        }),
        MOVE_AROUND_WHERE_EARLIER_CODE_WENT("Moved code contains where earlier code was moved to: 3", JvmType.Void, null, { refused ->
            val pairs = pairsAfterAMove()
            refused { move(pairs.secondFrom, pairs.secondTo, pairs.thirdMiddle) }
            returnVoid()
        }),
        MOVE_INTO_MOVED_CODE("Code cannot move into code that was moved: 1", JvmType.Void, null, { refused ->
            val pairs = pairsAfterAMove()
            refused { move(pairs.thirdFrom, pairs.thirdTo, pairs.firstMiddle) }
            returnVoid()
        }),
        MOVE_OVERLAPPING_MOVED_CODE("Moved code overlaps code that was moved: 0", JvmType.Void, null, { refused ->
            val pairs = pairsAfterAMove()
            refused { move(pairs.firstFrom, pairs.secondTo, pairs.thirdMiddle) }
            returnVoid()
        }),
        DELETE_PAST_THE_END("Deleted code ends past the method: 10", JvmType.Void, null, { refused ->
            instruction(Instruction.Nop)
            refused { delete(0, 10) }
            returnVoid()
        }),
        DELETE_REPEATED("Deleted code at offset 0 overlaps code that is already deleted", JvmType.Int, 2, { refused ->
            storesToLocalFive()
            delete(0, 3)
            refused { delete(0, 3) }
        }),
        DELETE_INSIDE_A_DELETE("Deleted code at offset 1 overlaps code that is already deleted", JvmType.Int, 2, { refused ->
            storesToLocalFive()
            delete(0, 3)
            refused { delete(1, 3) }
        }),
        DELETE_PARTLY_OVER_A_DELETE("Deleted code at offset 2 overlaps code that is already deleted", JvmType.Int, 2, { refused ->
            storesToLocalFive()
            delete(0, 3)
            refused { delete(2, 4) }
        }),
    }

    @Test
    fun `a refused edit leaves a method that carries on as if the edit was never asked for`(
        case: RefusedEdit,
    ) {

        val bytes = refusedEdit(case, attempt = true)

        assertContentEquals(refusedEdit(case, attempt = false), bytes)
        assertEquals(case.result, call(bytes, "refused"))
    }

    enum class EmptyMove(
        val body: CodeEmitter.(emptyMove: (CodeMark) -> Unit) -> Unit,
    ) {
        AT_THE_END_OF_THE_CODE({ emptyMove ->
            val head = mark()
            line(3)
            load(LocalKind.Int, 0)
            returnValue(LocalKind.Int)
            bind(label())
            frame(parameters)
            line(7)
            emptyMove(head)
        }),
        IN_THE_MIDDLE_OF_THE_CODE({ emptyMove ->
            val head = mark()
            line(3)
            load(LocalKind.Int, 0)
            line(5)
            emptyMove(head)
            returnValue(LocalKind.Int)
        }),
    }

    @Test
    fun `an empty move leaves the method as it was built without it`(
        case: EmptyMove,
    ) {

        val bytes = emptyMove(case, attempt = true)

        assertContentEquals(emptyMove(case, attempt = false), bytes)
        assertEquals(4, call(bytes, "moved", 4))
    }
}

private fun emptyMove(
    case: EditTest.EmptyMove,
    attempt: Boolean,
): ByteArray {

    val klass = Klaas().beginClass(OWNER)
    val code = klass.beginStaticMethod(JvmMethod(OWNER, "moved", JvmType.Int, JvmType.Int))
    case.body(code) { destination ->
        if (attempt) {
            val from = code.mark()
            code.move(from, code.mark(), destination)
        }
    }
    code.finish()

    return klass.finish()
}

private class MovedPairs(
    val firstFrom: CodeMark,
    val firstMiddle: CodeMark,
    val firstTo: CodeMark,
    val secondFrom: CodeMark,
    val secondMiddle: CodeMark,
    val secondTo: CodeMark,
    val thirdFrom: CodeMark,
    val thirdMiddle: CodeMark,
    val thirdTo: CodeMark,
)

private fun CodeEmitter.pairsAfterAMove(): MovedPairs {

    val marks = Array(9) { index ->
        val mark = mark()
        when (index % 3) {
            0 -> {
                const(0)
            }
            1 -> {
                instruction(Instruction.Pop)
            }
        }
        mark
    }
    val pairs = MovedPairs(marks[0], marks[1], marks[2], marks[3], marks[4], marks[5], marks[6], marks[7], marks[8])

    move(pairs.firstFrom, pairs.firstTo, pairs.secondMiddle)
    return pairs
}

private fun CodeEmitter.storesToLocalFive() {
    const(1)
    store(LocalKind.Int, 5)
    const(2)
    store(LocalKind.Int, 5)
    load(LocalKind.Int, 5)
    returnValue(LocalKind.Int)
}

private fun refusedEdit(
    case: EditTest.RefusedEdit,
    attempt: Boolean,
): ByteArray {

    val klass = Klaas().beginClass(OWNER)
    val code = klass.beginStaticMethod(JvmMethod(OWNER, "refused", case.returns))
    case.body(code) { call ->
        if (attempt) {
            val written = code.codeBytes
            val thrown = assertFailsWith<IllegalArgumentException> { code.call() }
            assertEquals(case.message, thrown.message)
            assertEquals(written, code.codeBytes)
        }
    }
    code.finish()

    return klass.finish()
}
