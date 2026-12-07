package io.github.charlietap.dexter

import app.cash.burst.Burst
import app.cash.burst.burstValues
import io.github.charlietap.dexter.FragmentSamples.DEFINITIONS
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

@Burst
class FragmentTest {

    @Test
    fun `fragments split at every class boundary write the bytes of direct definitions`(
        reach: Int = burstValues(32767, 3),
        startsDirect: Boolean,
        freshWorkers: Boolean,
    ) {
        val expected = FragmentSamples.direct(reaching(reach))
        val reused = reaching(reach)
        val worker = { if (freshWorkers) reaching(reach) else reused }
        val destination = reaching(reach)

        val failures = (0 until (1 shl (DEFINITIONS.size - 1))).filterNot { split ->
            val bytes = destination.assemble {
                for ((index, segment) in segments(split).withIndex()) {
                    if ((index % 2 == 0) == startsDirect) {
                        for (define in segment) define()
                    } else {
                        add(worker().detach { for (define in segment) define() })
                    }
                }
            }
            bytes.contentEquals(expected)
        }

        assertEquals(emptyList(), failures)
    }

    private fun segments(
        split: Int,
    ): List<List<DexFile.() -> Unit>> {
        val segments = mutableListOf(mutableListOf(DEFINITIONS[0]))
        for (index in 1 until DEFINITIONS.size) {
            if (split and (1 shl (index - 1)) != 0) segments += mutableListOf<DexFile.() -> Unit>()
            segments.last() += DEFINITIONS[index]
        }
        return segments
    }

    @Test
    fun `a file with fragments added detaches to a fragment of all its definitions`() {
        val worker = Dexter()
        val fragments = DEFINITIONS.map { define -> worker.detach(define) }
        val firstHalf = worker.detach { for (fragment in fragments.take(3)) add(fragment) }
        val secondHalf = worker.detach {
            add(fragments[3])
            DEFINITIONS[4]()
            add(fragments[5])
        }
        val nested = worker.detach {
            add(firstHalf)
            add(secondHalf)
        }

        assertContentEquals(FragmentSamples.direct(), Dexter().assemble { add(nested) })
    }

    @Test
    fun `an empty fragment adds nothing`() {
        val empty = Dexter().detach { }
        val bytes = Dexter().assemble {
            add(empty)
            DEFINITIONS.take(3).forEach { define -> define() }
            add(empty)
            DEFINITIONS.drop(3).forEach { define -> define() }
            add(empty)
        }

        assertContentEquals(FragmentSamples.direct(), bytes)
    }

    @Test
    fun `an empty fragment added to an empty file writes an empty file`() {
        val empty = Dexter().detach { }

        assertContentEquals(Dexter().assemble { }, Dexter().assemble { add(empty) })
    }

    @Test
    fun `a fragment built at a limit fits an empty file built under the same options`(
        limit: IdLimit,
    ) {
        val expected = FragmentSamples.direct()
        val count = limit.count(DexReader(expected))
        val all: DexFile.() -> Unit = { for (define in DEFINITIONS) define() }

        assertFailsWith<DexterFileFullException> { Dexter { limit.set(this, count - 1) }.detach(all) }
        val fragment = Dexter { limit.set(this, count) }.detach(all)
        assertContentEquals(expected, Dexter { limit.set(this, count) }.assemble { add(fragment) })
    }

    @Test
    fun `a builder taken before an add writes a method after it`() {
        val method = DexMethod(FRAGMENT, "later", DexType.Void)
        val later: ClassBuilder.() -> Unit = {
            staticMethod(method, MemberAccess.Public, registerCount = 0) { returnVoid() }
        }
        val fragment = Dexter().detach { for (define in DEFINITIONS) define() }
        val expected = Dexter().assemble {
            val builder = addClass(FRAGMENT, DexType.Object)
            for (define in DEFINITIONS) define()
            builder.later()
        }

        val bytes = Dexter().assemble {
            val builder = addClass(FRAGMENT, DexType.Object)
            add(fragment)
            builder.later()
        }

        assertContentEquals(expected, bytes)
    }

    @Test
    fun `one fragment can be added to several files`() {
        val fragment = Dexter().detach { for (define in DEFINITIONS) define() }
        val dexter = Dexter()

        assertContentEquals(dexter.assemble { add(fragment) }, Dexter().assemble { add(fragment) })
        assertContentEquals(FragmentSamples.direct(), dexter.assemble { add(fragment) })
    }

    @Test
    fun `a fragment's method handles keep their targets in the file`() {
        val fragment = Dexter().detach {
            addClass(FRAGMENT, DexType.Object).staticMethod(DexMethod(FRAGMENT, "handle", DexType.Void), MemberAccess.Public, 1) {
                constMethodHandle(v(0), FragmentSamples.HANDLE_LOOKUP)
                returnVoid()
            }
        }
        val reader = DexReader(
            Dexter().assemble {
                addClass(T, DexType.Object).staticMethod(DexMethod(T, "handle", DexType.Void), MemberAccess.Public, 1) {
                    constMethodHandle(v(0), FragmentSamples.HANDLE_COUNTER)
                    returnVoid()
                }
                add(fragment)
            },
        )

        assertEquals(listOf("1 Lfrag/Library;->counter:J", "4 Lfrag/Library;->lookup(IJ)J"), reader.methodHandles)
        assertEquals(hex(units(0x00FE, 1, 0x000E)), hex(reader.method("LFragment;->handle()V").insns))
    }

    @Test
    fun `instance fields arrive with their class`() {
        val fragment = Dexter().detach(DEFINITIONS[0])
        val reader = DexReader(Dexter().assemble { add(fragment) })

        val derived = reader.classes.single { it.type == "Lfrag/Derived;" }
        assertEquals(listOf("Lfrag/Derived;->extra:J"), derived.instanceFields.map { reader.fields[it.index] })
    }

    @Test
    fun `a fragment cannot be added while a method is open`() {
        val fragment = Dexter().detach(DEFINITIONS[1])
        val file = Dexter().beginFile()
        val code = file.addClass(T, DexType.Object).beginStaticMethod(DexMethod(T, "m", DexType.Void), 0)

        assertFailsWith<IllegalStateException> { file.add(fragment) }
        code.returnVoid()
        code.finish()
        assertEquals(listOf("LT;"), DexReader(file.finish()).classes.map { it.type })
    }

    @Test
    fun `a file cannot be detached while a method is open`() {
        val file = Dexter().beginFile()
        val code = file.addClass(T, DexType.Object).beginStaticMethod(DexMethod(T, "m", DexType.Void), 0)

        assertFailsWith<IllegalStateException> { file.detach() }
        code.returnVoid()
        code.finish()
        file.detach()
    }

    @Test
    fun `a detached file has ended`() {
        val dexter = Dexter()
        val file = dexter.beginFile()
        val builder = file.addClass(T, DexType.Object)
        val fragment = file.detach()

        assertFailsWith<IllegalStateException> { file.finish() }
        assertFailsWith<IllegalStateException> { file.detach() }
        assertFailsWith<IllegalStateException> { file.add(fragment) }
        assertFailsWith<IllegalStateException> { builder.addStaticField(DexField(T, "x", DexType.Int)) }
        assertContentEquals(Dexter().assemble { addClass(T, DexType.Object) }, dexter.assemble { add(fragment) })
    }

    @Test
    fun `a Dexter that only detaches can write files later`() {
        val dexter = Dexter()
        val fragment = dexter.detach { for (define in DEFINITIONS) define() }
        dexter.detach { DEFINITIONS[0]() }

        assertContentEquals(FragmentSamples.direct(), dexter.assemble { add(fragment) })
    }

    @Test
    fun `reserving room for fragments writes the bytes of adding them without it`() {

        val worker = Dexter()
        val fragments = DEFINITIONS.map { define -> worker.detach(define) }

        val bytes = Dexter().assemble {
            reserve(fragments)
            for (fragment in fragments) {
                add(fragment)
            }
        }

        assertContentEquals(FragmentSamples.direct(), bytes)
    }

    @Test
    fun `fragments that were not reserved for are still added`() {

        val worker = Dexter()
        val fragments = DEFINITIONS.map { define -> worker.detach(define) }

        val bytes = Dexter().assemble {
            reserve(fragments.take(3))
            for (fragment in fragments) {
                add(fragment)
            }
        }

        assertContentEquals(FragmentSamples.direct(), bytes)
    }

    @Test
    fun `reserving for no fragments changes nothing`() {
        val bytes = Dexter().assemble {
            DEFINITIONS.take(3).forEach { define -> define() }
            reserve(emptyList())
            DEFINITIONS.drop(3).forEach { define -> define() }
        }

        assertContentEquals(FragmentSamples.direct(), bytes)
    }

    @Test
    fun `room cannot be reserved while a method is open`() {

        val fragment = Dexter().detach(DEFINITIONS[1])
        val file = Dexter().beginFile()
        val code = file.addClass(T, DexType.Object).beginStaticMethod(DexMethod(T, "m", DexType.Void), 0)

        assertFailsWith<IllegalStateException> { file.reserve(listOf(fragment)) }
        code.returnVoid()
        code.finish()

        assertEquals(listOf("LT;"), DexReader(file.finish()).classes.map { dexClass -> dexClass.type })
    }

    @Test
    fun `room cannot be reserved in a finished file`() {

        val fragment = Dexter().detach(DEFINITIONS[1])
        val file = Dexter().beginFile()
        file.finish()

        assertFailsWith<IllegalStateException> { file.reserve(listOf(fragment)) }
    }
}
