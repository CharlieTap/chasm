package io.github.charlietap.dexter

import app.cash.burst.Burst
import kotlin.reflect.KClass
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

private class Unsupported : RuntimeException()

private val A = DexMethod(T, "a", DexType.Void)
private val B = DexMethod(T, "b", DexType.Int, DexType.Long)
private val C = DexMethod(T, "c", DexType.Void)
private val HELPER = DexMethod(ClassType("LHelper;"), "help", DexType.Long, ClassType("LNever;"))
private val FIELD = DexField(ClassType("LHelper;"), "f", ClassType("LAlsoNever;"))
private val ELSEWHERE = ClassType("LElsewhere;")

private fun DexFile.before(): ClassBuilder {
    val builder = addClass(T, DexType.Object)
    builder.staticMethod(A, MemberAccess.Public, 2) {
        const(v(0), 1)
        returnVoid()
    }
    return builder
}

private fun ClassBuilder.after() {
    staticMethod(C, MemberAccess.Public, 1) {
        val label = label()
        goto(label)
        bind(label)
        returnVoid()
    }
}

private val EXPECTED: ByteArray by lazy { Dexter().assemble { before().after() } }

private fun handles(
    owner: ClassType,
    from: Int,
    until: Int,
): DexFile.() -> Unit =
    {
        addClass(owner, DexType.Object).staticMethod(DexMethod(owner, "h", DexType.Void), MemberAccess.Public, 1) {
            for (handle in from until until) {
                val field = DexField(ClassType("LHandles;"), "f${handle / 2}", DexType.Int)
                constMethodHandle(v(0), if (handle % 2 == 0) DexMethodHandle.staticGet(field) else DexMethodHandle.staticPut(field))
            }
            returnVoid()
        }
    }

private val HANDLES_A = ClassType("LHandlesA;")
private val HANDLES_B = ClassType("LHandlesB;")
private val HANDLES_C = ClassType("LHandlesC;")

@Burst
class RollbackTest {

    enum class Failure(
        val exception: KClass<out Throwable>,
        val define: ClassBuilder.() -> Unit,
        val options: DexterOptions.() -> Unit = {},
    ) {
        THROWS_MIDWAY(Unsupported::class, {
            staticMethod(B, MemberAccess.Public, 8) {
                val top = label()
                bind(top)
                invokeStatic(HELPER, v(0))
                moveResult(v(2))
                getStatic(v(1), FIELD)
                packedSwitch(v(0), labelTable(0, 1, top))
                tryCatch(ClassType("LNeverThrown;"), handlerLabel()) {
                    const(v(0), 70000)
                    throw Unsupported()
                }
            }
        }),
        TOO_LARGE(DexterMethodTooLargeException::class, {
            staticMethod(B, MemberAccess.Public, 8) {
                getStatic(v(1), FIELD)
                repeat(3) { const(v(0), 0) }
                returnValue(v(0))
            }
        }, { maxMethodCodeUnits = 5 }),

        TYPES_FULL(DexterFileFullException::class, {
            staticMethod(B, MemberAccess.Public, 8) { returnValue(v(0)) }
        }, { maxTypes = 4 }),
        METHODS_FULL(DexterFileFullException::class, {
            staticMethod(B, MemberAccess.Public, 8) {
                invokeStatic(HELPER, v(0))
                returnValue(v(0))
            }
        }, { maxMethodReferences = 2 }),
        FIELDS_FULL(DexterFileFullException::class, {
            addStaticField(DexField(T, "x", DexType.Int))
        }, { maxFieldReferences = 0 }),
        STRINGS_FULL(DexterFileFullException::class, {
            staticMethod(B, MemberAccess.Public, 8) {
                constString(v(0), "never")
                returnValue(v(0))
            }
        }, { maxStrings = 4 }),
        DUPLICATE(IllegalArgumentException::class, {
            staticMethod(A, MemberAccess.Public, 1) { returnVoid() }
        }),
    }

    private fun assembleWith(
        failure: Failure,
    ): Pair<Throwable?, ByteArray> {
        var thrown: Throwable? = null
        val bytes = Dexter(failure.options).assemble {
            val builder = before()
            thrown = runCatching { builder.apply(failure.define) }.exceptionOrNull()
            builder.after()
        }
        return thrown to bytes
    }

    @Test
    fun `a failed definition throws`(
        case: Failure,
    ) {
        val (thrown, _) = assembleWith(case)

        assertEquals(case.exception, thrown?.let { it::class })
    }

    @Test
    fun `a failed definition leaves no trace`(
        case: Failure,
    ) {
        val (_, bytes) = assembleWith(case)

        assertContentEquals(EXPECTED, bytes)
    }

    enum class CaughtRejection(
        val call: CodeEmitter.() -> Unit,
        val options: DexterOptions.() -> Unit = {},
    ) {
        SCATTERED_INVOKE({ invokeStatic(DexMethod(ELSEWHERE, "f", DexType.Void, DexType.Int, DexType.Int), v(0), v(16)) }),
        RANGE_PAST_LAST_REGISTER({ invokeStaticRange(DexMethod(ELSEWHERE, "g", DexType.Void, DexType.Long), v(19)) }),
        STATIC_FIELD_PAIR_PAST_LAST_REGISTER({ getStatic(v(19), DexField(ELSEWHERE, "x", DexType.Long)) }),
        NEW_ARRAY_HIGH_REGISTER({ newArray(v(0), v(16), ELSEWHERE.array()) }),
        LITERAL_TOO_LARGE({ binary(LiteralOp.AddInt, v(16), v(16), 1000) }),
    }

    @Test
    fun `a caught rejection inside a body leaves no trace`(
        case: CaughtRejection,
    ) {
        val with = Dexter(case.options).assemble {
            addClass(T, DexType.Object).staticMethod(C, MemberAccess.Public, 20) {
                ignoringFailure { case.call(this) }
                returnVoid()
            }
        }
        val without = Dexter().assemble {
            addClass(T, DexType.Object).staticMethod(C, MemberAccess.Public, 20) { returnVoid() }
        }

        assertContentEquals(without, with)
    }

    enum class PoolFull(
        val call: CodeEmitter.() -> Unit,
        val options: DexterOptions.() -> Unit,
    ) {
        METHODS({ invokeStatic(DexMethod(ELSEWHERE, "h", DexType.Void)) }, { maxMethodReferences = 1 }),

        TYPES_PART_WAY({ invokeStatic(DexMethod(ELSEWHERE, "h", DexType.Void, DexType.Long), v(0)) }, { maxTypes = 4 }),
        FIELDS({ getStatic(v(0), DexField(ELSEWHERE, "x", DexType.Int)) }, { maxFieldReferences = 0 }),
    }

    @Test
    fun `a full pool aborts the method`(
        case: PoolFull,
    ) {
        val with = Dexter(case.options).assemble {
            val code = addClass(T, DexType.Object).beginStaticMethod(C, 20)
            ignoringFailure { case.call(code) }
        }
        val without = Dexter().assemble { addClass(T, DexType.Object) }

        assertContentEquals(without, with)
    }

    @Test
    fun `a full pool leaves no method open`(
        case: PoolFull,
    ) {
        val file = Dexter(case.options).beginFile()
        val code = file.addClass(T, DexType.Object).beginStaticMethod(C, 20)
        ignoringFailure { case.call(code) }

        assertFailsWith<IllegalStateException> { code.finish() }
    }

    enum class FragmentFailure(
        val exception: KClass<out Throwable>,
        val define: DexFile.() -> Unit,
        val options: DexterOptions.() -> Unit = {},
        val fill: DexFile.() -> Unit = {},
    ) {
        TYPES_FULL(DexterFileFullException::class, {
            addClass(FRAGMENT, DexType.Object)
        }, { maxTypes = 3 }),
        PROTOTYPES_FULL(DexterFileFullException::class, {
            addClass(FRAGMENT, DexType.Object).staticMethod(DexMethod(FRAGMENT, "m", DexType.Void, DexType.Int), MemberAccess.Public, 1) {
                returnVoid()
            }
        }, { maxPrototypes = 1 }),
        FIELDS_FULL(DexterFileFullException::class, {
            addClass(FRAGMENT, DexType.Object).addStaticField(DexField(FRAGMENT, "x", DexType.Int))
        }, { maxFieldReferences = 0 }),
        METHODS_FULL(DexterFileFullException::class, {
            addClass(FRAGMENT, DexType.Object).staticMethod(DexMethod(FRAGMENT, "m", DexType.Void), MemberAccess.Public, 0) {
                invokeStatic(DexMethod(ELSEWHERE, "h", DexType.Void))
                returnVoid()
            }
        }, { maxMethodReferences = 2 }),
        STRINGS_FULL(DexterFileFullException::class, {
            addClass(FRAGMENT, DexType.Object).staticMethod(DexMethod(FRAGMENT, "m", DexType.Void), MemberAccess.Public, 1) {
                constString(v(0), "never")
                returnVoid()
            }
        }, { maxStrings = 6 }),
        METHOD_HANDLES_FULL(
            DexterFileFullException::class,
            handles(HANDLES_B, 65_525, 65_540),
            fill = handles(HANDLES_A, 0, 65_530),
        ),
        DUPLICATE(IllegalArgumentException::class, {
            addClass(FRAGMENT, DexType.Object)
            addClass(T, DexType.Object)
        }),
        DUPLICATE_IN_A_FILE_FULL_OF_TYPES(IllegalArgumentException::class, {
            addClass(FRAGMENT, DexType.Object)
            addClass(T, DexType.Object)
        }, { maxTypes = 3 }),
        DUPLICATE_IN_A_FILE_FULL_OF_FIELDS(IllegalArgumentException::class, {
            addClass(T, DexType.Object).addStaticField(DexField(T, "x", DexType.Int))
        }, { maxFieldReferences = 0 }),
    }

    @Test
    fun `a failed add leaves the file as it was`(
        case: FragmentFailure,
    ) {
        val fragment = Dexter().detach(case.define)
        var thrown: Throwable? = null

        val bytes = Dexter(case.options).assemble {
            case.fill(this)
            val builder = before()
            thrown = runCatching { add(fragment) }.exceptionOrNull()
            builder.after()
        }

        assertEquals(case.exception, thrown?.let { it::class })
        val expected = Dexter().assemble {
            case.fill(this)
            before().after()
        }
        assertContentEquals(expected, bytes)
    }

    @Test
    fun `a fragment that fills the method handles exactly is added after one that failed`() {
        val filled = Dexter().detach(handles(HANDLES_A, 0, 65_530))
        val over = Dexter().detach(handles(HANDLES_B, 65_525, 65_540))
        val last = Dexter().detach(handles(HANDLES_C, 65_529, 65_536))

        val bytes = Dexter().assemble {
            add(filled)
            assertFailsWith<DexterFileFullException> { add(over) }
            add(last)
        }

        val expected = Dexter().assemble {
            handles(HANDLES_A, 0, 65_530)()
            handles(HANDLES_C, 65_529, 65_536)()
        }
        assertContentEquals(expected, bytes)
        assertEquals(65_536, DexReader(bytes).methodHandles.size)
    }

    @Test
    fun `a fragment that uses const string fails on a file already over the string limit`() {
        val fragment = Dexter().detach {
            addClass(FRAGMENT, DexType.Object).staticMethod(DexMethod(FRAGMENT, "a", DexType.Void), MemberAccess.Public, 1) {
                constString(v(0), "a")
                returnVoid()
            }
        }
        val before: DexFile.() -> Unit = {
            addClass(T, DexType.Object).staticMethod(DexMethod(T, "m", DexType.Void), MemberAccess.Public, 0) {
                invokeStatic(DexMethod(FRAGMENT, "a", DexType.Void))
                returnVoid()
            }
        }
        var thrown: Throwable? = null

        val bytes = Dexter { maxStrings = 5 }.assemble {
            before()
            thrown = runCatching { add(fragment) }.exceptionOrNull()
        }

        assertEquals(DexterFileFullException::class, thrown?.let { it::class })
        assertContentEquals(Dexter().assemble(before), bytes)
    }

    @Test
    fun `a fragment's strings count against the limit of a file that uses const string`() {
        val fragment = Dexter().detach { addClass(FRAGMENT, DexType.Object) }
        val before: DexFile.() -> Unit = {
            addClass(T, DexType.Object).staticMethod(DexMethod(T, "m", DexType.Void), MemberAccess.Public, 1) {
                constString(v(0), "x")
                returnVoid()
            }
        }
        var thrown: Throwable? = null

        val bytes = Dexter { maxStrings = 5 }.assemble {
            before()
            thrown = runCatching { add(fragment) }.exceptionOrNull()
        }

        assertEquals(DexterFileFullException::class, thrown?.let { it::class })
        assertContentEquals(Dexter().assemble(before), bytes)
    }

    @Test
    fun `65536 methods fit`() {
        val methods = List(65536) { DexMethod(T, "m$it", DexType.Void) }
        val bytes = Dexter().assemble {
            addClass(T, DexType.Object).staticMethod(methods[0], MemberAccess.Public, 0) {
                for (index in 1 until 65536) invokeStatic(methods[index])
                returnVoid()
            }
        }

        assertEquals(65536, DexReader(bytes).methodCount)
    }

    @Test
    fun `the 65537th method does not fit`() {
        val methods = List(65537) { DexMethod(T, "m$it", DexType.Void) }
        val code = Dexter().beginFile().addClass(T, DexType.Object).beginStaticMethod(methods[0], 0)
        for (index in 1 until 65536) code.invokeStatic(methods[index])

        assertFailsWith<DexterFileFullException> { code.invokeStatic(methods[65536]) }
    }

    @Test
    fun `a failure outside any method leaves the workspace usable`() {
        val dexter = Dexter()
        ignoringFailure {
            dexter.assemble {
                before()
                throw Unsupported()
            }
        }

        assertContentEquals(EXPECTED, dexter.assemble { before().after() })
    }

    @Test
    fun `a file without const string ignores the string limit`() {
        val bytes = Dexter { maxStrings = 1 }.assemble { before().after() }

        assertContentEquals(EXPECTED, bytes)
    }

    @Test
    fun `strings added after a const string count against the limit`() {
        val dexter = Dexter { maxStrings = 20 }

        assertFailsWith<DexterFileFullException> {
            emit(dexter = dexter) {
                constString(v(0), "x")
                for (index in 0 until 20) invokeStatic(DexMethod(ClassType("LOwner$index;"), "m", DexType.Void))
            }
        }
    }
}
