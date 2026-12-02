package io.github.charlietap.chasm.compiler.backend.dex

import com.github.michaelbull.result.getOrThrow
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.compiler.backend.module.CodeUnit
import io.github.charlietap.chasm.compiler.backend.shape.NoChunkHelpers
import io.github.charlietap.chasm.compiler.backend.shape.SilentShapeLedger
import io.github.charlietap.chasm.compiler.backend.target.UnitResult
import io.github.charlietap.chasm.compiler.frontend.ModuleCompiler
import io.github.charlietap.chasm.module.ModuleDeclarationsFactory
import io.github.charlietap.dexter.DexFragment
import io.github.charlietap.dexter.DexterOptions
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class DexUnitWriterTest {

    private val large = decodeModule(twoShapeModule(narrow = LARGE_FUNCTIONS, wide = LARGE_FUNCTIONS, steps = STEPS))

    private val small = decodeModule(twoShapeModule(narrow = SMALL_FUNCTIONS, wide = SMALL_FUNCTIONS, steps = STEPS))

    @Test
    fun `a planned file that is one unit in a module of several files is finished by its writer`() {

        val context = context(large, DexOptions(), processors = 1)
        val unit = context.plan.classes.units.first()

        val written = assertIs<UnitResult.Written<DexFragment>>(DexUnitWriter(context, ShapingFunctionLowerer(NoChunkHelpers(), SilentShapeLedger())).write(unit))

        assertTrue(context.plan.classes.files.size > 1)
        assertEquals(context.plan.classes.files[unit.file], unit.batches)
        assertEquals(1, written.outcomes.code.dexFiles.size)
        assertTrue(written.outcomes.code.fragments.isEmpty())
    }

    @Test
    fun `a whole planned file that overflows while it is built is written one batch per fragment`() {

        val ample = context(large, DexOptions(), processors = 1)
        val unit = ample.plan.classes.units.first()
        val whole = assertIs<UnitResult.Written<DexFragment>>(DexUnitWriter(ample, ShapingFunctionLowerer(NoChunkHelpers(), SilentShapeLedger())).write(unit))
        val unitMethods = headerInt(whole.outcomes.code.dexFiles.single(), METHOD_IDS_SIZE)
        val context = context(large, DexOptions(dexterLimits = { maxMethodReferences = unitMethods - 1 }), processors = 1)

        val written = assertIs<UnitResult.Written<DexFragment>>(DexUnitWriter(context, ShapingFunctionLowerer(NoChunkHelpers(), SilentShapeLedger())).write(unit))

        assertTrue(written.outcomes.code.dexFiles.isEmpty())
        assertEquals(unit.batches.count(), written.outcomes.code.fragments.size)
        assertEquals(unit.batches.sumOf { batch -> context.batches[batch].size }, written.outcomes.functions.size)
    }

    @Test
    fun `a unit cut from a planned file when workers are twice the files is one fragment`() {

        val context = context(large, DexOptions(), processors = PROCESSORS)
        val unit = context.plan.classes.units.first()

        val written = assertIs<UnitResult.Written<DexFragment>>(DexUnitWriter(context, ShapingFunctionLowerer(NoChunkHelpers(), SilentShapeLedger())).write(unit))

        assertTrue(unit.batches != context.plan.classes.files[unit.file] && unit.batches.count() > 1)
        assertTrue(written.outcomes.code.dexFiles.isEmpty())
        assertEquals(1, written.outcomes.code.fragments.size)
    }

    @Test
    fun `the only unit of a module of one file is one fragment`() {

        val context = context(small, DexOptions(), processors = 1)
        val unit = context.plan.classes.units.single()

        val written = assertIs<UnitResult.Written<DexFragment>>(DexUnitWriter(context, ShapingFunctionLowerer(NoChunkHelpers(), SilentShapeLedger())).write(unit))

        assertTrue(unit.batches.count() > 1)
        assertTrue(written.outcomes.code.dexFiles.isEmpty())
        assertEquals(1, written.outcomes.code.fragments.size)
    }

    @Test
    fun `a single batch too large for an empty file is too large`() {

        val context = context(small, DexOptions(dexterLimits = TOO_SMALL), processors = 1)
        val unit: CodeUnit = context.plan.classes.units.first()

        val tooLarge = assertIs<UnitResult.TooLarge>(DexUnitWriter(context, ShapingFunctionLowerer(NoChunkHelpers(), SilentShapeLedger())).write(unit))

        assertTrue(tooLarge.message.isNotEmpty())
    }

    @Test
    fun `the binding bits of a unit come from its own final attempt alone`() {

        val readers = decodeModule(globalReaders(GLOBAL_READERS, STEPS))
        val split = context(readers, DexOptions(), processors = PROCESSORS)
        val units = split.plan.classes.units
        val shared = DexUnitWriter(split, ShapingFunctionLowerer(NoChunkHelpers(), SilentShapeLedger()))
        val first = assertIs<UnitResult.Written<DexFragment>>(shared.write(units[0])).outcomes
        val second = assertIs<UnitResult.Written<DexFragment>>(shared.write(units[1])).outcomes
        val alone = assertIs<UnitResult.Written<DexFragment>>(DexUnitWriter(split, ShapingFunctionLowerer(NoChunkHelpers(), SilentShapeLedger())).write(units[1])).outcomes

        assertTrue(first.facts.used.ordinals().any { ordinal -> ordinal !in second.facts.used.ordinals() })
        assertContentEquals(alone.facts.used.ordinals(), second.facts.used.ordinals())

        val whole = context(readers, DexOptions(), processors = 1)
        val unit = whole.plan.classes.units.single()
        val ample = assertIs<UnitResult.Written<DexFragment>>(DexUnitWriter(whole, ShapingFunctionLowerer(NoChunkHelpers(), SilentShapeLedger())).write(unit)).outcomes

        @Suppress("UNCHECKED_CAST")
        val bytes = DexFileAssembly(DexterFactory {}).assemble(ample.code.fragments as List<DexFragment>).single()
        val tight = context(readers, DexOptions(dexterLimits = { maxMethodReferences = headerInt(bytes, METHOD_IDS_SIZE) - 1 }), processors = 1)
        val rewritten = assertIs<UnitResult.Written<DexFragment>>(DexUnitWriter(tight, ShapingFunctionLowerer(NoChunkHelpers(), SilentShapeLedger())).write(unit)).outcomes

        assertEquals(unit.batches.count(), rewritten.code.fragments.size)
        assertContentEquals(ample.facts.used.ordinals(), rewritten.facts.used.ordinals())
    }

    private fun globalReaders(
        functions: Int,
        steps: Int,
    ): ByteArray {

        val globals = ArrayList<Byte>().apply {
            addAll(leb(functions))
            repeat(functions) { addAll(listOf<Byte>(0x7f, 0x01, 0x41, 0x00, 0x0b)) }
        }
        val code = ArrayList<Byte>().apply {
            addAll(leb(functions))
            repeat(functions) { global ->
                val body = ArrayList<Byte>()
                body += 0x00
                body += 0x23
                body += leb(global)
                repeat(steps) { step -> body += listOf(0x41, (step % 64 + 1).toByte(), 0x6a) }
                body += 0x0b
                addAll(leb(body.size))
                addAll(body)
            }
        }

        return (
            listOf<Byte>(0x00, 0x61, 0x73, 0x6d, 0x01, 0x00, 0x00, 0x00) +
                moduleSection(1, listOf(0x01, 0x60, 0x00, 0x01, 0x7f)) +
                moduleSection(3, leb(functions) + List(functions) { 0x00.toByte() }) +
                moduleSection(6, globals) +
                moduleSection(10, code)
        ).toByteArray()
    }

    private fun moduleSection(
        id: Int,
        content: List<Byte>,
    ): List<Byte> {
        return listOf(id.toByte()) + leb(content.size) + content
    }

    private fun leb(value: Int): List<Byte> {

        val bytes = ArrayList<Byte>()
        var remaining = value
        do {
            var byte = remaining and LOW_SEVEN_BITS
            remaining = remaining ushr 7
            if (remaining != 0) byte = byte or CONTINUATION
            bytes += byte.toByte()
        } while (remaining != 0)

        return bytes
    }

    private fun context(
        module: Module,
        options: DexOptions,
        processors: Int,
    ): DexModuleContext {
        val code = ModuleCompiler(module).getOrThrow { failure -> IllegalStateException(failure.toString()) }
        return dexModuleContext(module, code, options, ModuleDeclarationsFactory(module), processors)
    }

    private fun headerInt(
        bytes: ByteArray,
        offset: Int,
    ): Int {
        return (bytes[offset].toInt() and BYTE) or
            ((bytes[offset + 1].toInt() and BYTE) shl 8) or
            ((bytes[offset + 2].toInt() and BYTE) shl 16) or
            ((bytes[offset + 3].toInt() and BYTE) shl 24)
    }

    private companion object {
        const val SMALL_FUNCTIONS = 20
        const val LARGE_FUNCTIONS = 150
        const val STEPS = 120
        const val PROCESSORS = 8
        const val GLOBAL_READERS = 120
        const val LOW_SEVEN_BITS = 0x7F
        const val CONTINUATION = 0x80
        const val METHOD_IDS_SIZE = 0x58
        const val BYTE = 0xFF
        val TOO_SMALL: DexterOptions.() -> Unit = {
            maxMethodReferences = 4
        }
    }
}
