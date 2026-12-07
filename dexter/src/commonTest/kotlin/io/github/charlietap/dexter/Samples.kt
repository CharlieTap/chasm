package io.github.charlietap.dexter

internal object Samples {

    val ENTRY = ClassType("Lchasm/Entry;")
    val COMPILED_FUNCTION = ClassType("Lchasm/CompiledFunction;")
    val CONTEXT = ClassType("Lchasm/Context;")
    val STACK_OVERFLOW = ClassType("Ljava/lang/StackOverflowError;")
    val BRIDGE = ClassType("Lchasm/Bridge;")

    val OBJECT_INIT = DexConstructor(DexType.Object)
    val INVOKE = DexMethod(ENTRY, "invoke", DexType.Void, CONTEXT, DexType.Long.array(), DexType.Int)
    val BRIDGE_DEPTH = DexMethod(BRIDGE, "depth", DexType.Int, CONTEXT)
    val TARGET = DexMethod(BRIDGE, "f0", DexType.Long, CONTEXT, DexType.Int, DexType.Long, DexType.Long)
    val STACK_EXHAUSTED = DexMethod(BRIDGE, "callStackExhausted", DexType.Void)

    fun adapter(
        dexter: Dexter = Dexter(),
    ): ByteArray =
        dexter.assemble {
            val entry = addClass(ENTRY, DexType.Object, COMPILED_FUNCTION)
            entry.constructor(DexConstructor(ENTRY), ConstructorAccess.Public, registerCount = 1) {
                invokeConstructor(OBJECT_INIT, self)
                returnVoid()
            }
            entry.instanceMethod(INVOKE, MemberAccess.Public, registerCount = 4 + 7) {
                val context = parameter(0)
                val frame = parameter(1)
                val framePointer = parameter(2)
                val index = Reg(6)
                val overflow = handlerLabel()
                tryCatch(STACK_OVERFLOW, overflow) {
                    moveObject(Reg(0), context)
                    invokeStatic(BRIDGE_DEPTH, Reg(0))
                    moveResult(Reg(1))
                    for (slot in 0 until 2) {
                        binary(LiteralOp.AddInt, index, framePointer, literal = slot)
                        arrayGet(ArrayKind.Wide, Reg(2 + 2 * slot), frame, index)
                    }
                    invokeStaticRange(TARGET, Reg(0))
                    moveResult(Reg(2))
                    arrayPut(ArrayKind.Wide, Reg(2), frame, framePointer)
                }
                returnVoid()
                bindHandler(overflow)
                invokeStatic(STACK_EXHAUSTED)
                returnVoid()
            }
        }

    val HOLDER = ClassType("Lchasm/Holder;")
    val BASE = ClassType("Lchasm/Base;")
    val K = DexField(HOLDER, "K", DexType.Object.array())
    val COUNT = DexField(HOLDER, "count", DexType.Long)
    val CONSTANTS_K = DexField(ClassType("Lchasm/Constants;"), "K", DexType.Object.array())
    val BASE_INIT = DexConstructor(BASE)
    val MIX = DexMethod(HOLDER, "mix", DexType.Int, DexType.Int, DexType.Long, DexType.Double)
    val SWITCHY = DexMethod(HOLDER, "switchy", DexType.Int, DexType.Int)
    val UNICODE = DexMethod(HOLDER, "été😀", DexType.Void)

    fun hierarchy(
        dexter: Dexter = Dexter(),
    ): ByteArray =
        dexter.assemble {
            val holder = addClass(HOLDER, BASE, access = ClassAccess.Public)
            val base = addClass(BASE, DexType.Object, access = ClassAccess.PublicAbstract)
            base.constructor(BASE_INIT, ConstructorAccess.Protected, registerCount = 1) {
                invokeConstructor(OBJECT_INIT, self)
                returnVoid()
            }
            holder.addStaticField(K, MemberAccess.Public.final())
            holder.addStaticField(COUNT, MemberAccess.Private)
            holder.staticInitializer(registerCount = 1) {
                getStatic(Reg(0), CONSTANTS_K)
                putStatic(Reg(0), K)
                returnVoid()
            }
            holder.constructor(DexConstructor(HOLDER), ConstructorAccess.Public, registerCount = 1) {
                invokeConstructor(BASE_INIT, self)
                returnVoid()
            }
            holder.staticMethod(MIX, MemberAccess.Public, registerCount = 20) {
                val intValue = parameter(0)
                val longValue = parameter(1)
                val doubleValue = parameter(2)
                const(Reg(0), 7)
                const(Reg(1), 1000)
                const(Reg(2), 0x10000)
                const(Reg(3), 123456789)
                constWide(Reg(4), 1L shl 50)
                binary(BinaryOp.AddInt, Reg(0), Reg(0), intValue)
                binary(BinaryOp.MulInt, Reg(1), Reg(0), Reg(3))
                binary(LiteralOp.SubInt, Reg(1), Reg(1), literal = 300)
                binary(LiteralOp.ShlInt, Reg(1), Reg(1), literal = 3)
                binary(BinaryOp.AddLong, Reg(4), Reg(4), longValue)
                convert(Conversion.LongToInt, Reg(2), Reg(4))
                moveWide(Reg(12), doubleValue)
                convert(Conversion.DoubleToLong, Reg(6), Reg(12))
                compare(CompareOp.CmpLong, Reg(3), Reg(6), Reg(4))
                unary(UnaryOp.NegInt, Reg(3), Reg(3))
                val done = label()
                branchZero(Cond.Lt, Reg(3), done)
                branch(Cond.Ge, Reg(0), Reg(1), done)
                const(Reg(8), 4)
                newArray(Reg(9), Reg(8), DexType.Int.array())
                arrayPut(ArrayKind.Int, Reg(0), Reg(9), Reg(2))
                arrayGet(ArrayKind.Int, Reg(0), Reg(9), Reg(2))
                move(Reg(17), Reg(0))
                moveWide(Reg(10), Reg(4))
                bind(done)
                returnValue(Reg(0))
            }
            holder.instanceMethod(SWITCHY, MemberAccess.Public, registerCount = 3) {
                val value = parameter(0)
                val cases = labels(3)
                val table = labelTable(-1, 4, cases[0])
                table[1] = cases[1]
                table[3] = cases[2]
                packedSwitch(value, table)
                const(Reg(0), -1)
                returnValue(Reg(0))
                bind(cases[0])
                const(Reg(0), 10)
                returnValue(Reg(0))
                bind(cases[1])
                const(Reg(0), 20)
                returnValue(Reg(0))
                bind(cases[2])
                const(Reg(0), 30)
                returnValue(Reg(0))
            }
            holder.instanceMethod(UNICODE, MemberAccess.Private, registerCount = 1) {
                returnVoid()
            }
        }

    val BIG = ClassType("Lchasm/Big;")
    val LOOP = DexMethod(BIG, "loop", DexType.Int, DexType.Int)

    fun big(
        dexter: Dexter = Dexter(),
        filler: Int = 70_000,
    ): ByteArray =
        dexter.assemble {
            val big = addClass(BIG, DexType.Object)
            big.staticMethod(LOOP, MemberAccess.Public, registerCount = 4) {
                val limit = parameter(0)
                val top = label()
                val exit = label()
                val handler = handlerLabel()
                const(Reg(0), 0)
                bind(top)
                branch(Cond.Ge, Reg(0), limit, exit)
                tryCatch(STACK_OVERFLOW, handler) {
                    repeat(filler) { binary(BinaryOp.AddInt, Reg(1), Reg(1), Reg(0)) }
                }
                val table = labelTable(0, 2, top)
                table[1] = exit
                packedSwitch(Reg(1), table)
                binary(LiteralOp.AddInt, Reg(0), Reg(0), literal = 1)
                goto(top)
                bind(exit)
                returnValue(Reg(1))
                bindHandler(handler)
                const(Reg(1), -1)
                returnValue(Reg(1))
            }
        }
}

object ExceptionSamples {
    private val GUARDED = ClassType("Lchasm/Guarded;")
    private val ARITHMETIC = ClassType("Ljava/lang/ArithmeticException;")
    private val RUNTIME = ClassType("Ljava/lang/RuntimeException;")
    private val DIVIDE = DexMethod(GUARDED, "divide", DexType.Int, DexType.Int)
    private val CLASSIFY = DexMethod(GUARDED, "classify", DexType.Int, DexType.Int)

    fun file(
        dexter: Dexter = Dexter(),
    ): ByteArray {
        val file = dexter.beginFile()
        val guarded = file.addClass(GUARDED, DexType.Object)
        val divide = guarded.beginStaticMethod(DIVIDE, registerCount = 4)
        with(divide) {
            val outerStart = boundLabel()
            const(v(0), 10)
            val innerStart = boundLabel()
            binary(BinaryOp.DivInt, v(1), v(0), parameter(0))
            val innerEnd = boundLabel()
            binary(LiteralOp.AddInt, v(1), v(1), 1)
            val outerEnd = boundLabel()
            returnValue(v(1))
            val innerPad = handlerLabel()
            bindHandler(innerPad, v(2))
            const(v(1), -1)
            returnValue(v(1))
            val outerPad = handlerLabel()
            bindHandler(outerPad, v(2))
            const(v(1), -2)
            returnValue(v(1))
            val anyPad = handlerLabel()
            bindHandler(anyPad, v(2))
            throwValue(v(2))
            catchRange(innerStart, innerEnd, ARITHMETIC, innerPad)
            catchRange(outerStart, outerEnd, RUNTIME, outerPad)
            catchAllRange(outerStart, outerEnd, anyPad)
            finish()
        }
        val classify = guarded.beginStaticMethod(CLASSIFY, registerCount = 2)
        with(classify) {
            val small = label()
            val large = label()
            val cases = SwitchCases()
            cases.case(-1000, small)
            cases.case(1_000_000, large)
            switch(parameter(0), cases)
            const(v(0), 0)
            returnValue(v(0))
            bind(small)
            const(v(0), 1)
            returnValue(v(0))
            bind(large)
            const(v(0), 2)
            returnValue(v(0))
            finish()
        }
        return file.finish()
    }
}

internal object FragmentSamples {
    val SHAPE = ClassType("Lfrag/Shape;")
    val SQUARE = ClassType("Lfrag/Square;")
    val BASE = ClassType("Lfrag/Base;")
    val DERIVED = ClassType("Lfrag/Derived;")
    val TABLE = ClassType("Lfrag/Table;")
    val HANDLES = ClassType("Lfrag/Handles;")
    val LIBRARY = ClassType("Lfrag/Library;")

    val AREA = DexMethod(SHAPE, "area", DexType.Int)
    val SIDE = DexField(SQUARE, "side", DexType.Int)
    val EXTRA = DexField(DERIVED, "extra", DexType.Long)
    val SQUARE_AREA = DexMethod(SQUARE, "area", DexType.Int)
    val SQUARE_INIT = DexConstructor(SQUARE, DexType.Int)
    val BASE_INIT = DexConstructor(BASE)
    val LOOKUP = DexMethod(LIBRARY, "lookup", DexType.Long, DexType.Int, DexType.Long)
    val COUNTER = DexField(LIBRARY, "counter", DexType.Long)
    val VALUES = DexField(TABLE, "VALUES", DexType.Int.array())
    val NAME = DexField(TABLE, "NAME", DexType.String)
    val CLASSIFY = DexMethod(TABLE, "classify", DexType.Int, DexType.Int)
    val FIRST = DexMethod(HANDLES, "first", DexType.Object)
    val INVOKE_EXACT = DexMethod(ClassType("Ljava/lang/invoke/MethodHandle;"), "invokeExact", DexType.Object, DexType.Object.array())
    val HANDLE_LOOKUP = DexMethodHandle.invokeStatic(LOOKUP)
    val HANDLE_COUNTER = DexMethodHandle.staticGet(COUNTER)

    val DEFINITIONS: List<DexFile.() -> Unit> = listOf(
        {
            val derived = addClass(DERIVED, BASE, sourceFile = "Derived.kt")
            derived.constructor(DexConstructor(DERIVED), ConstructorAccess.Public, registerCount = 1) {
                invokeConstructor(BASE_INIT, self)
                returnVoid()
            }
            derived.addInstanceField(EXTRA)
        },
        {
            addInterface(SHAPE).addAbstractMethod(AREA)
        },
        {
            val square = addClass(SQUARE, DexType.Object, SHAPE, sourceFile = "Square.kt")
            square.addInstanceField(SIDE, MemberAccess.Private.final())
            square.constructor(SQUARE_INIT, ConstructorAccess.Public, registerCount = 2) {
                invokeConstructor(Samples.OBJECT_INIT, self)
                putField(parameter(0), self, SIDE)
                returnVoid()
            }
            square.instanceMethod(SQUARE_AREA, MemberAccess.Public, registerCount = 2) {
                line(3)
                getField(v(0), self, SIDE)
                binary(BinaryOp.MulInt, v(0), v(0), v(0))
                line(4)
                returnValue(v(0))
            }
            val dropped = square.beginStaticMethod(DexMethod(SQUARE, "dropped", DexType.Void), registerCount = 1)
            dropped.invokeStatic(DexMethod(ClassType("Lfrag/Gone;"), "never", DexType.Void))
            dropped.abort()
        },
        {
            val table = addClass(TABLE, DexType.Object)
            table.addStaticField(VALUES)
            table.addStaticField(NAME, MemberAccess.Public.final())
            table.staticInitializer(registerCount = 2) {
                constString(v(0), "table")
                putStatic(v(0), NAME)
                const(v(1), 5)
                newArray(v(0), v(1), DexType.Int.array())
                fillArrayData(v(0), intArrayOf(1, 2, 3, 4, 5))
                putStatic(v(0), VALUES)
                returnVoid()
            }
            table.staticMethod(CLASSIFY, MemberAccess.Public, registerCount = 8) {
                val value = parameter(0)
                val small = label()
                val large = label()
                val done = label()
                val arithmetic = handlerLabel()
                val any = handlerLabel()
                val start = boundLabel()
                val cases = SwitchCases()
                cases.case(-1000, small)
                cases.case(1_000_000, large)
                switch(value, cases)
                packedSwitch(value, labelTable(0, 2, small))
                newInstance(v(0), SQUARE)
                invokeConstructor(SQUARE_INIT, v(0), value)
                invokeVirtual(SQUARE_AREA, v(0))
                moveResult(v(1))
                instanceOf(v(2), v(0), SHAPE)
                checkCast(v(0), SHAPE)
                constClass(v(3), DERIVED)
                getStatic(v(4), COUNTER)
                invokeStatic(LOOKUP, v(1), v(4))
                moveResult(v(4))
                constString(v(3), "classified")
                goto(done)
                val end = boundLabel()
                bind(small)
                const(v(1), 1)
                goto(done)
                bind(large)
                const(v(1), 2)
                bind(done)
                returnValue(v(1))
                bindHandler(arithmetic, v(0))
                const(v(1), -1)
                returnValue(v(1))
                bindHandler(any, v(0))
                throwValue(v(0))
                catchRange(start, end, ClassType("Ljava/lang/ArithmeticException;"), arithmetic)
                catchAllRange(start, end, any)
            }
        },
        {
            addClass(HANDLES, DexType.Object).staticMethod(FIRST, MemberAccess.Public, registerCount = 2) {
                constMethodHandle(v(0), HANDLE_COUNTER)
                constMethodHandle(v(1), HANDLE_LOOKUP)
                constMethodType(v(1), DexMethodType(DexType.Long, DexType.Int, DexType.Long))
                invokePolymorphic(INVOKE_EXACT, DexMethodType(DexType.Object), v(0))
                moveResult(v(0))
                returnValue(v(0))
            }
        },
        {
            val base = addClass(BASE, DexType.Object, access = ClassAccess.PublicAbstract)
            base.constructor(BASE_INIT, ConstructorAccess.Protected, registerCount = 1) {
                invokeConstructor(Samples.OBJECT_INIT, self)
                returnVoid()
            }
            base.staticMethod(DexMethod(BASE, "handles", DexType.Void), MemberAccess.Public, registerCount = 1) {
                constMethodHandle(v(0), HANDLE_LOOKUP)
                constMethodHandle(v(0), DexMethodHandle.invokeStatic(CLASSIFY))
                returnVoid()
            }
        },
    )

    fun direct(
        dexter: Dexter = Dexter(),
    ): ByteArray =
        dexter.assemble {
            for (define in DEFINITIONS) define()
        }
}

enum class Sample(
    val bytes: () -> ByteArray,
) {
    ADAPTER({ Samples.adapter() }),
    HIERARCHY({ Samples.hierarchy() }),
    BIG({ Samples.big() }),
    BIG_SMALL_REACH({ Samples.big(Dexter { shortBranchReach = 3 }, filler = 20) }),
    EMPTY({ Dexter().assemble { } }),
    EXCEPTIONS({ ExceptionSamples.file() }),
}
