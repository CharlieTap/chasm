package io.github.charlietap.klaas

import app.cash.burst.Burst
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class StaleHandles(
    val mark: CodeMark,
    val label: Label,
    val locals: Locals,
    val patch: IntPatch,
)

private fun ClassBuilder.staleHandles(): StaleHandles {

    val code = beginStaticMethod(JvmMethod(OWNER, "stale", JvmType.Int))
    val stale = StaleHandles(code.mark(), code.label(), code.locals(), code.patchableInt())
    code.returnValue(LocalKind.Int)
    code.finish()

    return stale
}

private fun CodeEmitter.carryOn() {
    const(2)
    instruction(Instruction.AddInt)
    returnValue(LocalKind.Int)
    finish()
}

@Burst
class HandleTest {

    enum class Source(
        val stale: ClassBuilder.() -> StaleHandles,
    ) {
        ANOTHER_WRITER({ Klaas().beginClass(OWNER).staleHandles() }),
        AN_EARLIER_METHOD({ staleHandles() }),
        A_METHOD_2048_METHODS_EARLIER({
            val stale = staleHandles()
            repeat(2048) { index -> returning("filler$index") }
            stale
        }),
    }

    enum class Use(
        val handle: String,
        val refused: CodeEmitter.(StaleHandles) -> Unit,
    ) {
        OFFSET_OF_A_MARK("mark", { stale -> offset(stale.mark) }),
        MOVE_FROM_A_MARK("mark", { stale ->
            val own = mark()
            move(stale.mark, own, own)
        }),
        MOVE_BEFORE_A_MARK("mark", { stale ->
            val own = mark()
            move(own, own, stale.mark)
        }),
        BIND_A_LABEL("label", { stale -> bind(stale.label) }),
        GOTO_A_LABEL("label", { stale -> goto(stale.label) }),
        BRANCH_TO_A_LABEL("label", { stale -> branch(Condition.Zero, stale.label) }),
        SWITCH_TO_A_LABEL("label", { stale -> tableSwitch(0, stale.label, labels(this, 1)) }),
        GUARD_WITH_A_LABEL("label", { stale ->
            val own = label()
            tryCatch(own, own, stale.label, ARITHMETIC)
        }),
        UNINITIALIZED_AT_A_LABEL("label", { stale -> uninitialized(stale.label) }),
        DEFINE_LOCALS("locals", { stale -> define(stale.locals, intTypes(1)) }),
        FRAME_WITH_LOCALS("locals", { stale -> frame(stale.locals) }),
        PATCH("patch", { stale -> patch(stale.patch, 7) }),
    }

    private fun classUsingStaleHandle(
        source: Source,
        use: Use?,
    ): ByteArray {

        val klass = Klaas().beginClass(OWNER)
        val stale = source.stale(klass)
        val code = klass.beginStaticMethod(REFUSED)
        code.mark()
        code.label()
        code.locals()
        code.patchableInt()
        val written = code.codeBytes

        if (use != null) {
            val thrown = assertFailsWith<IllegalArgumentException> { use.refused(code, stale) }
            assertEquals("The ${use.handle} belongs to another method", thrown.message)
            assertEquals(written, code.codeBytes)
        }

        code.carryOn()
        return klass.finish()
    }

    @Test
    fun `a handle from another method or writer is refused and the method carries on`(
        source: Source,
        use: Use,
    ) {
        assertContentEquals(classUsingStaleHandle(source, null), classUsingStaleHandle(source, use))
    }

    enum class ForgedPatch(
        val handle: (own: IntPatch) -> Long,
    ) {
        INDEX_PAST_THE_LAST_PATCH({ own -> own.handle + 1 }),
        NEGATIVE({ _ -> -1L }),
    }

    private fun classUsingForgedPatch(
        forged: ForgedPatch?,
    ): ByteArray {

        val klass = Klaas().beginClass(OWNER)
        val code = klass.beginStaticMethod(REFUSED)
        val own = code.patchableInt()
        val written = code.codeBytes

        if (forged != null) {
            val thrown = assertFailsWith<IllegalArgumentException> { code.patch(IntPatch(forged.handle(own)), 7) }
            assertEquals("The patch belongs to another method", thrown.message)
            assertEquals(written, code.codeBytes)
        }

        code.carryOn()
        return klass.finish()
    }

    @Test
    fun `a forged patch is refused and the method carries on`(
        case: ForgedPatch,
    ) {
        assertContentEquals(classUsingForgedPatch(null), classUsingForgedPatch(case))
    }

    @Test
    fun `a stale patch cannot rewrite a constant at the same offset in the next method`() {

        fun build(attempt: Boolean): ByteArray {

            val klass = Klaas().beginClass(OWNER)

            val first = klass.beginStaticMethod(JvmMethod(OWNER, "first", JvmType.Int))
            val stale = first.patchableInt()
            first.returnValue(LocalKind.Int)
            first.patch(stale, 5)
            first.finish()

            val second = klass.beginStaticMethod(JvmMethod(OWNER, "second", JvmType.Int))
            second.const(1000)
            val own = second.patchableInt()
            second.instruction(Instruction.AddInt)
            second.returnValue(LocalKind.Int)
            if (attempt) {
                assertFailsWith<IllegalArgumentException> { second.patch(stale, 7) }
            }
            second.patch(own, 0)
            second.finish()

            return klass.finish()
        }

        assertContentEquals(build(attempt = false), build(attempt = true))
    }
}
