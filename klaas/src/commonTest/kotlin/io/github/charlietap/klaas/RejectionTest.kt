package io.github.charlietap.klaas

import app.cash.burst.Burst
import kotlin.reflect.KClass
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

private val VOID_REFUSED = JvmMethod(OWNER, "refused", JvmType.Void)
private const val BRANCH_ADVICE = "Klaas does not widen branches; keep the method under 32,768 code bytes or split it."
private const val DELETE_OVER_MOVE = "covers moved code or where code was moved to"

private fun assertRefusedBeforeWriting(
    exception: KClass<out Throwable>,
    refused: CodeEmitter.() -> Unit,
) {

    val klass = Klaas().beginClass(OWNER)
    val code = klass.beginStaticMethod(REFUSED)
    val written = code.codeBytes
    val constants = klass.constantCount

    assertFailsWith(exception) { code.refused() }
    assertEquals(written, code.codeBytes)
    assertEquals(constants, klass.constantCount)

    code.abort()
    klass.after()
    assertContentEquals(CLEAN_CLASS, klass.finish())
}

private fun assertRefused(
    message: String,
    begin: ClassBuilder.() -> CodeEmitter,
    setup: CodeEmitter.() -> Unit,
    refused: CodeEmitter.() -> Unit,
) {

    val klass = Klaas().beginClass(OWNER)
    val code = klass.begin()
    code.setup()
    val written = code.codeBytes

    val thrown = assertFailsWith<IllegalStateException> { code.refused() }
    assertEquals(message, thrown.message)
    assertEquals(written, code.codeBytes)

    code.abort()
    klass.after()
    assertContentEquals(CLEAN_CLASS, klass.finish())
}

private fun assertAborted(
    exception: KClass<out Throwable>,
    message: String?,
    begin: ClassBuilder.() -> CodeEmitter,
    body: CodeEmitter.() -> Unit,
): Throwable {

    val klass = Klaas().beginClass(OWNER)
    val code = klass.begin()

    val thrown = assertFailsWith(exception) { code.body() }
    if (message != null) {
        assertEquals(message, thrown.message)
    }
    val closed = assertFailsWith<IllegalStateException> { code.codeBytes }
    assertEquals("No method is open", closed.message)

    klass.after()
    assertContentEquals(CLEAN_CLASS, klass.finish())
    return thrown
}

private fun settledCodeBytes(refusal: Throwable): Int? {
    return when (refusal) {
        is KlaasMethodTooLargeException -> refusal.settledCodeBytes
        is KlaasBranchTooFarException -> refusal.settledCodeBytes
        else -> throw AssertionError("Not a size refusal: $refusal")
    }
}

private fun classWithLines(refused: Int?): ByteArray {

    val klass = Klaas().beginClass(OWNER)
    val code = klass.beginStaticMethod(REFUSED)
    code.line(0)
    code.load(LocalKind.Int, 0)
    if (refused != null) {
        val written = code.codeBytes
        val thrown = assertFailsWith<IllegalArgumentException> { code.line(refused) }
        assertEquals("Line numbers are 0..65535: $refused", thrown.message)
        assertEquals(written, code.codeBytes)
    }
    code.line(65_535)
    code.returnValue(LocalKind.Int)
    code.finish()

    return klass.finish()
}

private fun CodeEmitter.frameAheadOfItsLocals(): Locals {

    val locals = locals()
    val skip = label()

    val head = mark()
    load(LocalKind.Int, 0)
    branch(Condition.Zero, skip)
    const(1)
    returnValue(LocalKind.Int)
    bind(skip)
    frame(locals)
    const(2)
    returnValue(LocalKind.Int)
    val from = mark()
    increment(0, 1)
    move(from, mark(), head)

    return locals
}

@Burst
class RejectionTest {

    enum class LocalRejection(
        val refused: CodeEmitter.() -> Unit,
    ) {
        NEGATIVE_LOAD({ load(LocalKind.Int, -1) }),
        LOAD_PAST_THE_LAST_SLOT({ load(LocalKind.Int, 65535) }),
        LONG_LOAD_INTO_THE_LAST_SLOT({ load(LocalKind.Long, 65534) }),
        DOUBLE_STORE_INTO_THE_LAST_SLOT({ store(LocalKind.Double, 65534) }),
        STORE_AT_THE_SMALLEST_INT({ store(LocalKind.Reference, Int.MIN_VALUE) }),
        INCREMENT_OF_A_NEGATIVE_LOCAL({ increment(-1, 1) }),
        INCREMENT_PAST_THE_LAST_SLOT({ increment(65535, 1) }),
        INCREMENT_ABOVE_A_SHORT({ increment(4, 40_000) }),
        INCREMENT_BELOW_A_SHORT({ increment(4, -40_000) }),
    }

    @Test
    fun `locals past the format limits are refused before any byte is written`(
        case: LocalRejection,
    ) {
        assertRefusedBeforeWriting(IllegalArgumentException::class, case.refused)
    }

    enum class LineRejection(
        val line: Int,
    ) {
        BELOW_ZERO(-1),
        PAST_65535(65_536),
        THE_SMALLEST_INT(Int.MIN_VALUE),
    }

    @Test
    fun `line numbers outside 0 to 65535 are refused and the method carries on`(
        case: LineRejection,
    ) {
        assertContentEquals(classWithLines(null), classWithLines(case.line))
    }

    enum class SwitchRejection(
        val refused: CodeEmitter.() -> Unit,
    ) {
        TABLE_PAST_THE_LARGEST_KEY({ tableSwitch(Int.MAX_VALUE, label(), labels(this, 2)) }),
        TABLE_WITHOUT_TARGETS({ tableSwitch(0, label(), LabelTable()) }),
        TABLE_WITH_AN_EMPTY_SLOT({
            val gap = LabelTable()
            gap.resize(2)
            gap[0] = label()
            tableSwitch(0, label(), gap)
        }),
        LOOKUP_WITH_DESCENDING_KEYS({ lookupSwitch(label(), intArrayOf(5, 3), labels(this, 2)) }),
        LOOKUP_WITH_A_DUPLICATE_KEY({ lookupSwitch(label(), intArrayOf(5, 5), labels(this, 2)) }),
        LOOKUP_WITH_FEWER_KEYS_THAN_TARGETS({ lookupSwitch(label(), intArrayOf(5), labels(this, 2)) }),
        LOOKUP_WITH_AN_EMPTY_SLOT({
            val gap = LabelTable()
            gap.resize(2)
            gap[0] = label()
            lookupSwitch(label(), intArrayOf(1, 2), gap)
        }),
    }

    @Test
    fun `switches that cannot be encoded are refused before any byte is written`(
        case: SwitchRejection,
    ) {
        assertRefusedBeforeWriting(IllegalArgumentException::class, case.refused)
    }

    enum class InvocationRejection(
        val refused: CodeEmitter.() -> Unit,
    ) {
        INTERFACE_CALL_WITH_255_ARGUMENT_SLOTS({ invokeInterface(JvmMethod.ofInterface(SEQUENCE, "wide", JvmType.Void, *INTS_255)) }),
        INTERFACE_CALL_TO_A_CLASS_METHOD({ invokeInterface(LENGTH) }),
        VIRTUAL_CALL_TO_AN_INTERFACE_METHOD({ invokeVirtual(JvmMethod.ofInterface(SEQUENCE, "length", JvmType.Int)) }),
    }

    @Test
    fun `calls that cannot be encoded are refused before any byte or constant is written`(
        case: InvocationRejection,
    ) {
        assertRefusedBeforeWriting(IllegalArgumentException::class, case.refused)
    }

    enum class ConstructorRejection(
        val message: String,
        val begin: ClassBuilder.() -> CodeEmitter,
        val setup: CodeEmitter.() -> Unit,
        val refused: CodeEmitter.() -> Unit,
    ) {
        INITIALISED_TWICE(
            "this is already initialised",
            { beginConstructor(CONSTRUCTOR) },
            {
                load(LocalKind.Reference, 0)
                initializeThis(OBJECT_CONSTRUCTOR)
                load(LocalKind.Reference, 0)
            },
            { initializeThis(OBJECT_CONSTRUCTOR) },
        ),
        INITIALISED_AFTER_A_LABEL(
            "initializeThis must be in straight line code from the method start: no label may be bound and no branch taken before it",
            { beginConstructor(JvmMethod(OWNER, "<init>", JvmType.Void, JvmType.Int)) },
            {
                boundLabel()
                load(LocalKind.Reference, 0)
            },
            { initializeThis(OBJECT_CONSTRUCTOR) },
        ),
        INITIALISED_AFTER_A_BRANCH(
            "initializeThis must be in straight line code from the method start: no label may be bound and no branch taken before it",
            { beginConstructor(JvmMethod(OWNER, "<init>", JvmType.Void, JvmType.Long)) },
            {
                load(LocalKind.Reference, 0)
                goto(label())
            },
            { initializeThis(OBJECT_CONSTRUCTOR) },
        ),
        INITIALISED_IN_AN_ORDINARY_METHOD(
            "initializeThis is only legal in a constructor",
            { beginInstanceMethod(JvmMethod(OWNER, "ordinary", JvmType.Void)) },
            { load(LocalKind.Reference, 0) },
            { initializeThis(OBJECT_CONSTRUCTOR) },
        ),
        FRAMED_BEFORE_INITIALISATION(
            "A constructor's frames come after initializeThis",
            { beginConstructor(CONSTRUCTOR) },
            { },
            { frame(parameters) },
        ),
    }

    @Test
    fun `constructor steps out of order are refused before any byte is written`(
        case: ConstructorRejection,
    ) {
        assertRefused(case.message, case.begin, case.setup, case.refused)
    }

    enum class SizeRejection(
        val exception: KClass<out Throwable>,
        val message: String?,
        val maxCodeBytes: Int,
        val settledCodeBytes: Int?,
        val body: CodeEmitter.() -> Unit,
    ) {
        STACK_PAST_65535_SLOTS(
            KlaasMethodTooLargeException::class,
            "A method holds at most 65,535 stack and 65,535 local slots: it needs 66000 and 0",
            MAX_CODE_BYTES,
            33_001,
            {
                repeat(33_000) { _ -> const(1L) }
                returnVoid()
                finish()
            },
        ),
        LOCALS_PAST_65535_SLOTS(
            KlaasMethodTooLargeException::class,
            "A method holds at most 65,535 stack and 65,535 local slots: it needs 0 and 65536",
            MAX_CODE_BYTES,
            1,
            {
                val longs = FrameTypes()
                repeat(32_768) { _ -> longs.add(FrameType.Long) }
                locals(longs)
                returnVoid()
                finish()
            },
        ),
        LABELS_PAST_THE_HANDLE_LIMIT(
            KlaasMethodTooLargeException::class,
            "A method holds at most 1,048,576 labels",
            MAX_CODE_BYTES,
            null,
            { repeat(1_048_577) { _ -> label() } },
        ),
        LOCALS_PAST_THE_HANDLE_LIMIT(
            KlaasMethodTooLargeException::class,
            "A method holds at most 1,048,576 locals",
            MAX_CODE_BYTES,
            null,
            { repeat(1_048_576) { _ -> locals() } },
        ),
        CODE_PAST_ITS_OWN_LIMIT(
            KlaasMethodTooLargeException::class,
            "Method code exceeds its limit of 8 bytes",
            8,
            null,
            { repeat(9) { _ -> instruction(Instruction.Nop) } },
        ),
        CODE_MEASURED_PAST_THE_FORMAT_LIMIT(
            KlaasMethodTooLargeException::class,
            "Method code of 70001 bytes exceeds its limit of 65535",
            100_000,
            70_001,
            {
                while (codeBytes < 70_000) {
                    instruction(Instruction.Nop)
                }
                returnVoid()
                assertEquals(70_001, codeBytes)
                finish()
            },
        ),
        FORWARD_BRANCH_PAST_32767_BYTES(
            KlaasBranchTooFarException::class,
            "The branch at code offset 12 to offset 40,112 spans more than 32,767 bytes. $BRANCH_ADVICE",
            MAX_CODE_BYTES,
            40_113,
            {
                val target = label()
                repeat(12) { _ -> instruction(Instruction.Nop) }
                goto(target)
                while (codeBytes < 40_112) {
                    instruction(Instruction.Nop)
                }
                bind(target)
                returnVoid()
                assertEquals(40_113, codeBytes)
                finish()
            },
        ),
        CHAINED_FORWARD_BRANCHES_PAST_32767_BYTES(
            KlaasBranchTooFarException::class,
            null,
            100_000,
            70_004,
            {
                val shared = label()
                goto(shared)
                while (codeBytes < 70_000) {
                    instruction(Instruction.Nop)
                }
                goto(shared)
                bind(shared)
                returnVoid()
                finish()
            },
        ),
        BACKWARD_BRANCH_PAST_32767_BYTES(
            KlaasBranchTooFarException::class,
            "The branch at code offset 40,000 to offset 0 spans more than 32,767 bytes. $BRANCH_ADVICE",
            MAX_CODE_BYTES,
            40_003,
            {
                val head = boundLabel()
                while (codeBytes < 40_000) {
                    instruction(Instruction.Nop)
                }
                goto(head)
                finish()
            },
        ),
    }

    @Test
    fun `methods past the size limits are refused and aborted`(
        case: SizeRejection,
    ) {
        val refusal = assertAborted(case.exception, case.message, { beginStaticMethod(VOID_REFUSED, maxCodeBytes = case.maxCodeBytes) }, case.body)
        assertEquals(case.settledCodeBytes, settledCodeBytes(refusal))
    }

    enum class SettledRefusal(
        val exception: KClass<out Throwable>,
        val settledCodeBytes: Int,
        val body: CodeEmitter.() -> Unit,
    ) {
        PAST_THE_FORMAT_LIMIT_AFTER_A_DELETE(KlaasMethodTooLargeException::class, 70_006, {
            repeat(70_010) { _ -> instruction(Instruction.Nop) }
            returnVoid()
            delete(0, 5)
            finish()
        }),
        BRANCH_TOO_FAR_AFTER_A_DELETE(KlaasBranchTooFarException::class, 40_103, {
            val target = label()
            goto(target)
            while (codeBytes < 40_112) {
                instruction(Instruction.Nop)
            }
            bind(target)
            returnVoid()
            delete(3, 13)
            finish()
        }),
    }

    @Test
    fun `a refused method reports its code length after edits`(
        case: SettledRefusal,
    ) {
        val refusal = assertAborted(case.exception, null, { beginStaticMethod(VOID_REFUSED, maxCodeBytes = 100_000) }, case.body)
        assertEquals(case.settledCodeBytes, settledCodeBytes(refusal))
    }

    enum class HandlerRejection(
        val exception: KClass<out Throwable>,
        val message: String,
        val body: CodeEmitter.() -> Unit,
    ) {
        HANDLER_AT_THE_END_OF_THE_CODE(
            IllegalStateException::class,
            "The handler of the exception range at code offset 0 is bound at the end of the code",
            {
                val start = label()
                val end = label()
                val handler = label()
                bind(start)
                const(1)
                const(0)
                instruction(Instruction.DivInt)
                returnValue(LocalKind.Int)
                bind(end)
                bind(handler)
                tryCatch(start, end, handler, ARITHMETIC)
                finish()
            },
        ),
        MORE_THAN_65535_ENTRIES(
            KlaasMethodTooLargeException::class,
            "A method holds at most 65,535 exception table entries: it needs 65536",
            {
                val start = label()
                val end = label()
                val handler = label()
                bind(start)
                const(1)
                const(0)
                instruction(Instruction.DivInt)
                returnValue(LocalKind.Int)
                bind(end)
                bind(handler)
                frame(parameters, frameType(ARITHMETIC))
                instruction(Instruction.Pop)
                const(-1)
                returnValue(LocalKind.Int)
                repeat(65_536) { _ -> tryCatch(start, end, handler, ARITHMETIC) }
                finish()
            },
        ),
        RANGE_WITH_A_LABEL_NEVER_BOUND(
            IllegalStateException::class,
            "An exception range uses a label that was never bound",
            {
                val start = boundLabel()
                const(1)
                returnValue(LocalKind.Int)
                tryCatch(start, label(), start, ARITHMETIC)
                finish()
            },
        ),
    }

    @Test
    fun `exception tables that cannot be encoded are refused and aborted`(
        case: HandlerRejection,
    ) {
        assertAborted(case.exception, case.message, { beginStaticMethod(REFUSED) }, case.body)
    }

    enum class AssembleRejection(
        val message: String,
        val body: CodeEmitter.() -> Unit,
    ) {
        LABEL_BRANCHED_TO_BUT_NEVER_BOUND("A label is branched to but never bound", {
            goto(label())
            finish()
        }),
        UNINITIALIZED_TYPE_WITH_A_LABEL_NEVER_BOUND("The frame at code offset 0 uses uninitialized(label) with a label that was never bound", {
            frame(parameters, uninitialized(label()))
            instruction(Instruction.Pop)
            returnVoid()
            finish()
        }),
        FRAME_WITH_LOCALS_NEVER_DEFINED("The frame at code offset 9 uses locals that were never defined", {
            frameAheadOfItsLocals()
            finish()
        }),
        EMPTY_BODY("A method body cannot be empty", { finish() }),
    }

    @Test
    fun `methods whose labels or frames cannot be resolved are refused and aborted`(
        case: AssembleRejection,
    ) {
        assertAborted(IllegalStateException::class, case.message, { beginStaticMethod(REFUSED) }, case.body)
    }

    @Test
    fun `a failure inside assemble aborts the method so a retry cannot apply the edits twice`() {

        val klass = Klaas().beginClass(OWNER)
        val code = klass.beginStaticMethod(REFUSED)
        val locals = code.frameAheadOfItsLocals()

        assertFailsWith<IllegalStateException> { code.finish() }
        assertFailsWith<IllegalStateException> { code.define(locals, intTypes(1)) }
        val retried = assertFailsWith<IllegalStateException> { code.finish() }
        assertEquals("No method is accepting code", retried.message)

        klass.after()
        assertContentEquals(CLEAN_CLASS, klass.finish())
    }

    enum class EditRejection(
        val exception: KClass<out Throwable>,
        val message: String,
        val body: CodeEmitter.() -> Unit,
    ) {
        DELETE_OVER_MOVED_CODE(IllegalArgumentException::class, "Deleted code at offset 1 $DELETE_OVER_MOVE", {
            val head = mark()
            returnVoid()
            val deletedStart = codeBytes
            val from = mark()
            instruction(Instruction.Nop)
            move(from, mark(), head)
            instruction(Instruction.Nop)
            delete(deletedStart, codeBytes)
            finish()
        }),
        DELETE_OVER_WHERE_CODE_MOVES_TO(IllegalArgumentException::class, "Deleted code at offset 0 $DELETE_OVER_MOVE", {
            instruction(Instruction.Nop)
            val destination = mark()
            instruction(Instruction.Nop)
            returnVoid()
            val from = mark()
            instruction(Instruction.Nop)
            move(from, mark(), destination)
            delete(0, 2)
            finish()
        }),
        DELETE_EXACTLY_OVER_MOVED_CODE(IllegalArgumentException::class, "Deleted code at offset 1 $DELETE_OVER_MOVE", {
            val head = mark()
            returnVoid()
            val from = mark()
            instruction(Instruction.Nop)
            val to = mark()
            move(from, to, head)
            delete(offset(from), offset(to))
            finish()
        }),
        EDIT_THAT_STRETCHES_A_BRANCH_TOO_FAR(
            KlaasBranchTooFarException::class,
            "The branch at code offset 1 to offset 39,999 spans more than 32,767 bytes. $BRANCH_ADVICE",
            {
                val skip = label()
                load(LocalKind.Int, 0)
                branch(Condition.Zero, skip)
                val gap = mark()
                bind(skip)
                frame(parameters)
                returnVoid()
                val from = mark()
                while (codeBytes < 40_000) {
                    instruction(Instruction.Nop)
                }
                move(from, mark(), gap)
                finish()
            },
        ),
    }

    @Test
    fun `edits that cannot be applied are refused at assembly and aborted`(
        case: EditRejection,
    ) {
        assertAborted(case.exception, case.message, { beginStaticMethod(REFUSED) }, case.body)
    }
}
