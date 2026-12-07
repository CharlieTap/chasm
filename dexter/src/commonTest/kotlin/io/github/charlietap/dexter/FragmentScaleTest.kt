package io.github.charlietap.dexter

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

private const val COUNT = 300
private const val LARGE_CLASSES = 40

class FragmentScaleTest {

    private val definitions: List<DexFile.() -> Unit> = List(COUNT) { index -> { define(index) } }

    private fun scaleClass(
        index: Int,
    ): ClassType {
        return ClassType("Lscale/C$index;")
    }

    private fun isInterface(
        index: Int,
    ): Boolean {
        return index % 7 == 3
    }

    private fun DexFile.define(
        index: Int,
    ) {

        val random = Random(index * 31 + 7)
        val self = scaleClass(index)

        if (isInterface(index)) {
            val superinterfaces = if (index + 7 < COUNT && index % 2 == 0) arrayOf(scaleClass(index + 7)) else emptyArray()
            val builder = addInterface(self, *superinterfaces, sourceFile = "I${index % 9}.kt")
            repeat(1 + index % 3) { method -> builder.addAbstractMethod(DexMethod(self, "m$method", DexType.Int, DexType.Int)) }
            return
        }

        val up = index + 1 + random.nextInt(9)
        val superclass = if (up < COUNT && !isInterface(up) && index % 4 != 0) scaleClass(up) else DexType.Object
        val interfaces = (0 until random.nextInt(3))
            .map { face -> scaleClass(((index + face * 7) / 7) * 7 + 3) }
            .filter { face -> face != self }
            .distinct()
            .toTypedArray()
        val builder = addClass(self, superclass, *interfaces, sourceFile = if (index % 3 == 0) null else "C${index % 11}.kt")
        repeat(random.nextInt(4)) { field -> builder.addStaticField(DexField(self, "s$field", DexType.Int)) }
        repeat(random.nextInt(4)) { field -> builder.addInstanceField(DexField(self, "i$field", if (field % 2 == 0) DexType.Long else DexType.String)) }

        repeat(1 + random.nextInt(3)) { method ->
            builder.staticMethod(DexMethod(self, "run$method", DexType.Int, DexType.Int), MemberAccess.Public, registerCount = 8) {
                body(random, index) { }
            }
            if (random.nextInt(4) == 0) {
                val gone = ClassType("Lscale/Gone$index;")
                val dropped = builder.beginStaticMethod(DexMethod(self, "dropped$method", DexType.Void), registerCount = 2)
                dropped.constString(v(0), "dropped$index")
                dropped.invokeStatic(DexMethod(gone, "never", DexType.Void))
                dropped.constMethodHandle(v(0), DexMethodHandle.staticPut(DexField(gone, "x", DexType.Int)))
                dropped.abort()
            }
        }
    }

    private fun CodeEmitter.body(
        random: Random,
        index: Int,
        step: () -> Unit,
    ) {

        val value = parameter(0)
        val other = scaleClass(random.nextInt(COUNT + 40))
        val done = label()
        val handlers = ArrayList<() -> Unit>()

        repeat(2 + random.nextInt(12)) { instruction ->
            when (random.nextInt(14)) {
                0 -> {
                    line(1 + random.nextInt(200))
                    constString(v(0), "shared${random.nextInt(60)}")
                }
                1 -> constString(v(0), "unique$index-$instruction")
                2 -> getStatic(v(1), DexField(other, "s${random.nextInt(4)}", DexType.Int))
                3 -> {
                    invokeStatic(DexMethod(other, "run${random.nextInt(3)}", DexType.Int, DexType.Int), value)
                    moveResult(v(1))
                }
                4 -> {
                    newInstance(v(2), scaleClass(random.nextInt(COUNT)))
                    checkCast(v(2), scaleClass(random.nextInt(COUNT)))
                }
                5 -> {
                    val cases = SwitchCases()
                    val target = label()
                    repeat(1 + random.nextInt(5)) { case -> cases.case(case * (1 + random.nextInt(3) * 1000), target) }
                    switch(value, cases)
                    bind(target)
                }
                6 -> {
                    val target = label()
                    packedSwitch(value, labelTable(random.nextInt(10), 1 + random.nextInt(4), target))
                    bind(target)
                }
                7 -> {
                    const(v(1), 5)
                    newArray(v(0), v(1), DexType.Int.array())
                    fillArrayData(v(0), IntArray(random.nextInt(6)) { element -> element })
                }
                8 -> {
                    const(v(1), 3)
                    newArray(v(0), v(1), DexType.Byte.array())
                    fillArrayData(v(0), ByteArray(random.nextInt(7)) { element -> element.toByte() })
                }
                9 -> constMethodHandle(v(2), DexMethodHandle.staticGet(DexField(other, "s${random.nextInt(4)}", DexType.Int)))
                10 -> constMethodType(v(2), DexMethodType(DexType.Long, *Array(random.nextInt(3)) { DexType.Int }))
                11 -> {
                    val start = boundLabel()
                    invokeStatic(DexMethod(other, "risky", DexType.Void))
                    val end = boundLabel()
                    val typed = handlerLabel()
                    val any = handlerLabel()
                    catchRange(start, end, ClassType("Lscale/E${random.nextInt(25)};"), typed)
                    val catchesAll = random.nextBoolean()
                    if (catchesAll) catchAllRange(start, end, any)
                    handlers += {
                        bindHandler(typed, v(3))
                        const(v(1), -1)
                        returnValue(v(1))
                        if (catchesAll) {
                            bindHandler(any, v(3))
                            throwValue(v(3))
                        }
                    }
                }
                12 -> branchZero(Cond.Eq, value, done)
                else -> {
                    line(1 + random.nextInt(50))
                    const(v(1), random.nextInt(100_000))
                }
            }
            step()
        }

        bind(done)
        returnValue(value)
        step()
        for (handler in handlers) {
            handler()
            step()
        }
    }

    @Test
    fun `random splits at scale write the bytes of direct definitions`() {
        for (reach in listOf(32767, 3)) {

            val expected = reaching(reach).assemble { for (define in definitions) define() }
            val reused = reaching(reach)
            val destination = reaching(reach)

            for (seed in 0 until 12) {
                val random = Random(seed)
                val bytes = destination.assemble {
                    var at = 0
                    while (at < COUNT) {
                        val end = minOf(COUNT, at + 1 + random.nextInt(if (seed % 3 == 0) 80 else 12))
                        val segment = definitions.subList(at, end)
                        val worker = if (random.nextBoolean()) reused else reaching(reach)
                        when (random.nextInt(3)) {
                            0 -> for (define in segment) define()
                            1 -> add(worker.detach { for (define in segment) define() })
                            else -> {
                                val parts = segment.map { define -> reaching(reach).detach(define) }
                                add(worker.detach { for (part in parts) add(part) })
                            }
                        }
                        at = end
                    }
                }
                assertContentEquals(expected, bytes, "reach $reach seed $seed")
            }
        }
    }

    @Test
    fun `failed adds at scale leave the file as it was`() {

        val half = COUNT / 2
        val fragments = definitions.map { define -> Dexter().detach(define) }
        val firstHalf = DexReader(Dexter().assemble { for (define in definitions.take(half)) define() })

        for (limit in IdLimit.entries) {
            for (slack in listOf(0, 3, 40)) {
                val cap = limit.count(firstHalf) + slack
                val kept = ArrayList<Int>()
                val bytes = Dexter { limit.set(this, cap) }.assemble {
                    for (index in 0 until half) add(fragments[index])
                    for (index in half until COUNT) {
                        try {
                            add(fragments[index])
                            kept += index
                        } catch (_: DexterFileFullException) {
                        }
                    }
                }
                val expected = Dexter().assemble {
                    for (define in definitions.take(half)) define()
                    for (index in kept) definitions[index]()
                }
                assertContentEquals(expected, bytes, "$limit slack $slack")
                assertTrue(limit.count(DexReader(bytes)) <= cap)
            }
        }
    }

    @Test
    fun `the guard keeps every method that fits and code units never pass the final size`() {
        for (reach in listOf(32767, 3)) {
            for (seed in 0 until 100) {

                val (total, sizes) = attempt(reach, seed, Int.MAX_VALUE)
                assertTrue(sizes.all { size -> size <= total }, "seed $seed: $sizes > $total")
                assertEquals(sizes.sorted(), sizes)

                val (atCap, capSizes) = attempt(reach, seed, total)
                assertEquals(total, atCap, "seed $seed reach $reach rejected a method that fits")
                assertEquals(sizes, capSizes)

                val (under, _) = attempt(reach, seed, total - 1)
                assertTrue(under < 0, "seed $seed reach $reach kept a method over its cap")
            }
        }
    }

    private fun attempt(
        reach: Int,
        seed: Int,
        cap: Int,
    ): Pair<Int, List<Int>> {

        val method = DexMethod(T, "m", DexType.Int, DexType.Int)
        val file = reaching(reach).beginFile()
        val code = file.addClass(T, DexType.Object).beginStaticMethod(method, 8, maxCodeUnits = cap)
        val sizes = ArrayList<Int>()

        try {
            code.body(Random(seed * 31 + 7), seed) { sizes += code.codeUnits }
            code.assemble()
        } catch (_: DexterMethodTooLargeException) {
            file.abort()
            return -1 to sizes
        }

        val total = code.codeUnits
        code.finish()
        assertEquals(total, DexReader(file.finish()).method(method.toString()).insns.size)
        return total to sizes
    }

    private fun DexFile.large() {
        for (index in 0 until LARGE_CLASSES) {
            val type = ClassType("Lscale/Large$index;")
            val builder = addClass(type, DexType.Object, ClassType("Lscale/Face$index;"), ClassType("Lscale/Side$index;"))
            repeat(3) { field -> builder.addStaticField(DexField(type, "s$field", DexType.Int)) }
            repeat(2) { field -> builder.addInstanceField(DexField(type, "i$field", DexType.Long)) }
            builder.staticMethod(DexMethod(type, "guarded", DexType.Void), MemberAccess.Public, registerCount = 2) {
                val handlers = List(4) { handlerLabel() }
                for ((range, handler) in handlers.withIndex()) {
                    line(range + 1)
                    tryCatch(ClassType("Lscale/Failure${index}x$range;"), handler) {
                        constString(v(0), "large$index-$range")
                        invokeStatic(DexMethod(ClassType("Lscale/Callee$index;"), "call$range", DexType.Void))
                    }
                }
                returnVoid()
                for (handler in handlers) {
                    bindHandler(handler, v(1))
                    throwValue(v(1))
                }
            }
        }
        val long = ClassType("Lscale/Long;")
        addClass(long, DexType.Object).staticMethod(DexMethod(long, "long", DexType.Void), MemberAccess.Public, 1) {
            repeat(12_000) { constant -> const(v(0), 100_000 + constant) }
            returnVoid()
        }
    }

    private fun DexFile.small() {
        addClass(T, DexType.Object).staticMethod(DexMethod(T, "small", DexType.Void), MemberAccess.Public, 1) {
            constString(v(0), "small")
            returnVoid()
        }
    }

    private fun DexFile.reusing() {
        addClass(OTHER, DexType.Object).staticMethod(DexMethod(OTHER, "reuse", DexType.Void), MemberAccess.Public, 1) {
            constString(v(0), "large3-2")
            newInstance(v(0), ClassType("Lscale/Large7;"))
            invokeStatic(DexMethod(ClassType("Lscale/Callee5;"), "call1", DexType.Void))
            constString(v(0), "fresh")
            returnVoid()
        }
    }

    @Test
    fun `a fragment larger than every buffer of a fresh file is added whole`() {
        val fragment = Dexter().detach { large() }

        val bytes = Dexter().assemble {
            small()
            add(fragment)
        }

        val expected = Dexter().assemble {
            small()
            large()
        }
        assertContentEquals(expected, bytes)
    }

    @Test
    fun `room reserved in an empty file for a fragment larger than every buffer writes the bytes of adding it without reserving`() {

        val fragment = Dexter().detach { large() }

        val bytes = Dexter().assemble {
            reserve(listOf(fragment))
            add(fragment)
        }

        val expected = Dexter().assemble { add(fragment) }
        assertContentEquals(expected, bytes)
    }

    @Test
    fun `room reserved in a file that already holds code keeps that code`() {

        val fragment = Dexter().detach { large() }

        val bytes = Dexter().assemble {
            small()
            reserve(listOf(fragment))
            add(fragment)
        }

        val expected = Dexter().assemble {
            small()
            large()
        }
        assertContentEquals(expected, bytes)
    }

    @Test
    fun `a failed add that grew the symbol tables leaves them usable`() {
        val fragment = Dexter().detach { large() }
        val methods = DexReader(Dexter().assemble { large() }).methodCount

        val bytes = Dexter { maxMethodReferences = methods - 1 }.assemble {
            small()
            assertFailsWith<DexterFileFullException> { add(fragment) }
            add(Dexter().detach { reusing() })
        }

        val expected = Dexter().assemble {
            small()
            reusing()
        }
        assertContentEquals(expected, bytes)
    }
}
