package io.github.charlietap.dexter

import app.cash.burst.Burst
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

private val M = DexMethod(T, "m", DexType.Int, DexType.Int)

@Burst
class AssembleTest {

    enum class Body(
        val write: InstanceCodeEmitter.() -> Unit,
        val reach: Int = 32767,
    ) {
        PLAIN({
            const(v(0), 100_000)
            returnValue(parameter(0))
        }),
        SWITCHES({
            val cases = labels(2)
            packedSwitch(parameter(0), labelTable(0, 2, cases[0]))
            const(v(0), 0)
            returnValue(v(0))
            bind(cases[0])
            switch(parameter(0), SwitchCases().apply { case(100_000, cases[1]) })
            bind(cases[1])
            returnValue(parameter(0))
        }),
        ARRAY_DATA({
            const(v(1), 3)
            newArray(v(0), v(1), DexType.Int.array())
            fillArrayData(v(0), intArrayOf(1, 2, 3))
            returnValue(v(1))
        }),
        WIDENED_BRANCHES({
            val end = label()
            branchZero(Cond.Eq, parameter(0), end)
            goto(end)
            repeat(20) { const(v(0), it) }
            bind(end)
            returnValue(parameter(0))
        }, reach = 3),
        CATCHES({
            val handler = handlerLabel()
            tryCatch(THROWABLE, handler) {
                invokeStatic(DexMethod(OTHER, "risky", DexType.Void))
            }
            returnValue(parameter(0))
            bindHandler(handler, v(0))
            throwValue(v(0))
        }),
    }

    private fun write(
        body: Body,
        end: InstanceCodeEmitter.() -> Unit,
    ): ByteArray =
        reaching(body.reach).assemble {
            val code = addClass(T, DexType.Object).beginInstanceMethod(M, 4)
            code.apply(body.write)
            code.end()
        }

    @Test
    fun `assemble then finish writes the bytes of finish`(
        body: Body,
    ) {
        val bytes = write(body) {
            assemble()
            finish()
        }

        assertContentEquals(write(body) { finish() }, bytes)
    }

    @Test
    fun `assemble then abort writes the bytes of never beginning`(
        body: Body,
    ) {
        val bytes = write(body) {
            assemble()
            abort()
        }

        assertContentEquals(Dexter().assemble { addClass(T, DexType.Object) }, bytes)
    }

    @Test
    fun `code units after assemble are the final size`(
        body: Body,
    ) {
        var units = -1
        val bytes = write(body) {
            assemble()
            units = codeUnits
            finish()
        }

        assertEquals(DexReader(bytes).method(M.toString()).insns.size, units)
    }

    @Test
    fun `code units before assemble are never more than the final size`(
        body: Body,
    ) {
        var before = -1
        var after = -1
        write(body) {
            before = codeUnits
            assemble()
            after = codeUnits
            finish()
        }

        assertTrue(before <= after, "$before > $after")
    }

    @Test
    fun `code units count instructions and payloads as they are written`() {
        val code = Dexter().beginFile().addClass(T, DexType.Object).beginStaticMethod(DexMethod(T, "s", DexType.Void), 2)
        val sizes = mutableListOf(code.codeUnits)

        code.const(v(0), 1)
        sizes += code.codeUnits
        code.const(v(0), 100_000)
        sizes += code.codeUnits
        code.packedSwitch(v(0), code.labelTable(0, 1, code.boundLabel()))
        sizes += code.codeUnits
        code.fillArrayData(v(1), intArrayOf(1, 2, 3))
        sizes += code.codeUnits
        code.returnVoid()
        sizes += code.codeUnits
        code.assemble()
        sizes += code.codeUnits

        assertEquals(listOf(0, 1, 4, 13, 26, 27, 28), sizes)
    }

    @Test
    fun `code units need an open method`() {
        val code = Dexter().beginFile().addClass(T, DexType.Object).beginStaticMethod(DexMethod(T, "s", DexType.Void), 0)
        code.returnVoid()
        code.finish()

        assertFailsWith<IllegalStateException> { code.codeUnits }
    }

    enum class LateCall(
        val call: InstanceCodeEmitter.() -> Unit,
    ) {
        CONST({ const(v(0), 1) }),
        INVOKE({ invokeStatic(DexMethod(OTHER, "late", DexType.Void)) }),
        CONST_STRING({ constString(v(0), "late") }),
        FIELD({ getStatic(v(0), DexField(OTHER, "late", DexType.Int)) }),
        RETURN({ returnVoid() }),
        LABEL({ label() }),
        LINE({ line(1) }),
        PARAMETER({ parameter(0) }),
        SELF({ self }),
        PACKED_SWITCH({ packedSwitch(v(0), labelTable(0, 1, label())) }),
        ARRAY_DATA({ fillArrayData(v(0), intArrayOf(1)) }),
        ASSEMBLE({ assemble() }),
    }

    @Test
    fun `every call that writes code after assemble throws and changes nothing`(
        case: LateCall,
    ) {
        val bytes = write(Body.CATCHES) {
            assemble()
            assertFailsWith<IllegalStateException> { case.call(this) }
            finish()
        }

        assertContentEquals(write(Body.CATCHES) { finish() }, bytes)
    }

    @Test
    fun `an assembled method is still open to its file`() {
        val fragment = Dexter().detach { addClass(OTHER, DexType.Object) }
        val file = Dexter().beginFile()
        val builder = file.addClass(T, DexType.Object)
        val code = builder.beginInstanceMethod(M, 4)
        code.apply(Body.PLAIN.write)
        code.assemble()

        assertFailsWith<IllegalStateException> { file.finish() }
        assertFailsWith<IllegalStateException> { file.detach() }
        assertFailsWith<IllegalStateException> { file.add(fragment) }
        assertFailsWith<IllegalStateException> { file.addClass(OTHER, DexType.Object) }
        assertFailsWith<IllegalStateException> { builder.addStaticField(DexField(T, "x", DexType.Int)) }
        assertFailsWith<IllegalStateException> { builder.beginStaticMethod(DexMethod(T, "s", DexType.Void), 0) }
        code.finish()
        assertContentEquals(write(Body.PLAIN) { finish() }, file.finish())
    }

    @Test
    fun `an invalid method stays open and unassembled`() {
        val expected = write(Body.PLAIN) {
            val later = label()
            goto(later)
            bind(later)
            returnValue(parameter(0))
            finish()
        }

        val bytes = write(Body.PLAIN) {
            val later = label()
            goto(later)
            assertFailsWith<IllegalStateException> { assemble() }
            bind(later)
            returnValue(parameter(0))
            assemble()
            finish()
        }

        assertContentEquals(expected, bytes)
    }

    @Test
    fun `a method whose payload alignment passes its limit is aborted by assemble`() {
        val file = Dexter().beginFile()
        val code = file.addClass(T, DexType.Object).beginStaticMethod(DexMethod(T, "s", DexType.Void), 1, maxCodeUnits = 11)
        code.packedSwitch(v(0), code.labelTable(0, 1, code.boundLabel()))
        repeat(2) { code.returnVoid() }

        assertFailsWith<DexterMethodTooLargeException> { code.assemble() }
        assertFailsWith<IllegalStateException> { code.codeUnits }
        assertContentEquals(Dexter().assemble { addClass(T, DexType.Object) }, file.finish())
    }
}
