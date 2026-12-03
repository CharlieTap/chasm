package io.github.charlietap.klaas

import kotlin.test.assertEquals

internal val OWNER = ClassType("Lio/github/charlietap/klaas/Generated;")
internal val OTHER = ClassType("Lio/github/charlietap/klaas/Other;")
internal val ARITHMETIC = ClassType("Ljava/lang/ArithmeticException;")
internal val SEQUENCE = ClassType("Ljava/lang/CharSequence;")
internal val CONSTRUCTOR = JvmMethod(OWNER, "<init>", JvmType.Void)
internal val OBJECT_CONSTRUCTOR = JvmMethod(JvmType.Object, "<init>", JvmType.Void)
internal val LENGTH = JvmMethod(JvmType.String, "length", JvmType.Int)
internal val REFUSED = JvmMethod(OWNER, "refused", JvmType.Int, JvmType.Int)
internal val INTS_254 = Array<ValueType>(254) { _ -> JvmType.Int }
internal val INTS_255 = Array<ValueType>(255) { _ -> JvmType.Int }

internal val CLEAN_CLASS: ByteArray by lazy {
    val klass = Klaas().beginClass(OWNER)
    klass.after()
    klass.finish()
}

internal fun ClassBuilder.after() {
    val code = beginStaticMethod(JvmMethod(OWNER, "after", JvmType.Int))
    code.const(7)
    code.returnValue(LocalKind.Int)
    code.finish()
}

internal fun FragmentBuilder.after() {
    val code = beginStaticMethod(JvmMethod(OWNER, "after", JvmType.Int))
    code.const(7)
    code.returnValue(LocalKind.Int)
    code.finish()
}

internal fun ClassBuilder.returning(name: String) {
    val code = beginStaticMethod(JvmMethod(OWNER, name, JvmType.Void))
    code.returnVoid()
    code.finish()
}

internal fun FragmentBuilder.returning(name: String) {
    val code = beginStaticMethod(JvmMethod(OWNER, name, JvmType.Void))
    code.returnVoid()
    code.finish()
}

internal fun fill(
    klass: ClassBuilder,
    free: Int,
) {

    val target = 65535 - free
    var value = 1_000_000
    var method = 0

    while (klass.constantCount < target) {
        val code = klass.beginStaticMethod(JvmMethod(OWNER, "fill${method++}", JvmType.Void))
        while (klass.constantCount < target && code.codeBytes < 60_000) {
            code.const(value++)
            code.instruction(Instruction.Pop)
        }
        code.returnVoid()
        code.finish()
    }

    assertEquals(target, klass.constantCount)
}

internal fun intTypes(count: Int): FrameTypes {
    val types = FrameTypes()
    repeat(count) { _ -> types.add(FrameType.Int) }
    return types
}

internal fun labels(
    code: CodeEmitter,
    count: Int,
): LabelTable {
    val table = LabelTable()
    repeat(count) { _ -> table.add(code.label()) }
    return table
}
