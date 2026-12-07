package io.github.charlietap.klaas

import app.cash.burst.Burst
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

private val INITIALIZER = JvmMethod(OWNER, "<clinit>", JvmType.Void)
private val ORDINARY = JvmMethod(OWNER, "ordinary", JvmType.Void)

private val CLEAN_ABSTRACT_CLASS: ByteArray by lazy {
    val klass = Klaas().beginClass(OWNER, access = ClassAccess.Abstract)
    klass.after()
    klass.finish()
}

private fun ByteArray.containsText(text: String): Boolean {

    val wanted = text.encodeToByteArray()
    for (start in 0..size - wanted.size) {
        var index = 0
        while (index < wanted.size && this[start + index] == wanted[index]) {
            index++
        }
        if (index == wanted.size) {
            return true
        }
    }

    return false
}

@Burst
class DeclarationTest {

    enum class MemberRejection(
        val define: ClassBuilder.() -> Unit,
    ) {
        STATIC_METHOD_NAMED_INIT({ beginStaticMethod(CONSTRUCTOR) }),
        STATIC_METHOD_NAMED_CLINIT({ beginStaticMethod(INITIALIZER) }),
        INSTANCE_METHOD_NAMED_INIT({ beginInstanceMethod(CONSTRUCTOR) }),
        INSTANCE_METHOD_NAMED_CLINIT({ beginInstanceMethod(INITIALIZER) }),
        ABSTRACT_METHOD_NAMED_INIT({ addAbstractMethod(CONSTRUCTOR) }),
        NATIVE_METHOD_NAMED_CLINIT({ addNativeMethod(INITIALIZER) }),
        FINAL_CONSTRUCTOR({ beginConstructor(CONSTRUCTOR, MemberAccess.Public.final()) }),
        CONSTRUCTOR_RETURNING_A_VALUE({ beginConstructor(JvmMethod(OWNER, "<init>", JvmType.Int)) }),
        CONSTRUCTOR_WITH_AN_ORDINARY_NAME({ beginConstructor(ORDINARY) }),
        PRIVATE_ABSTRACT_METHOD({ addAbstractMethod(ORDINARY, MemberAccess.Private) }),
        FINAL_ABSTRACT_METHOD({ addAbstractMethod(ORDINARY, MemberAccess.Public.final()) }),
        INSTANCE_METHOD_PAST_255_PARAMETER_SLOTS({ beginInstanceMethod(JvmMethod(OWNER, "instance", JvmType.Void, *INTS_255)) }),
        CONSTRUCTOR_PAST_255_PARAMETER_SLOTS({ beginConstructor(JvmMethod(OWNER, "<init>", JvmType.Void, *INTS_255)) }),
        ABSTRACT_METHOD_PAST_255_PARAMETER_SLOTS({ addAbstractMethod(JvmMethod(OWNER, "abstract", JvmType.Void, *INTS_255)) }),
        STATIC_METHOD_PAST_255_PARAMETER_SLOTS({ beginStaticMethod(JvmMethod(OWNER, "more", JvmType.Void, JvmType.Long, *INTS_254)) }),
        METHOD_OF_ANOTHER_CLASS({ beginStaticMethod(JvmMethod(OTHER, "elsewhere", JvmType.Void)) }),
        FIELD_OF_ANOTHER_CLASS({ addStaticField(JvmField(OTHER, "elsewhere", JvmType.Int)) }),
    }

    @Test
    fun `members that cannot be declared are refused and leave no constant behind`(
        case: MemberRejection,
    ) {

        val klass = Klaas().beginClass(OWNER, access = ClassAccess.Abstract)
        val constants = klass.constantCount

        assertFailsWith<IllegalArgumentException> { case.define(klass) }
        assertEquals(constants, klass.constantCount)

        klass.after()
        assertContentEquals(CLEAN_ABSTRACT_CLASS, klass.finish())
    }

    enum class FragmentRejection(
        val define: FragmentBuilder.() -> Unit,
    ) {
        STATIC_METHOD_NAMED_CLINIT({ beginStaticMethod(INITIALIZER) }),
        INSTANCE_METHOD_NAMED_INIT({ beginInstanceMethod(CONSTRUCTOR) }),
        PRIVATE_ABSTRACT_METHOD({ addAbstractMethod(ORDINARY, MemberAccess.Private) }),
        NATIVE_METHOD_NAMED_INIT({ addNativeMethod(CONSTRUCTOR) }),
    }

    @Test
    fun `members a fragment cannot hold are refused and the fragment still assembles cleanly`(
        case: FragmentRejection,
    ) {

        val fragment = Klaas().beginFragment()
        assertFailsWith<IllegalArgumentException> { case.define(fragment) }
        fragment.after()
        val detached = fragment.detach()

        val klass = Klaas().beginClass(OWNER)
        klass.add(detached)
        assertContentEquals(CLEAN_CLASS, klass.finish())
    }

    enum class HeaderRejection(
        val begin: Klaas.() -> Unit,
    ) {
        MORE_THAN_65535_INTERFACES({
            val interfaces = Array(65_536) { index -> ClassType("Lio/github/charlietap/klaas/I$index;") }
            beginClass(OWNER, JvmType.Object, *interfaces)
        }),
        SOURCE_FILE_PAST_65535_BYTES({ beginClass(OWNER, sourceFile = "x".repeat(70_000)) }),
    }

    @Test
    fun `a failed class header leaves the writer ready for the next class`(
        case: HeaderRejection,
    ) {

        val klaas = Klaas()
        assertFailsWith<IllegalArgumentException> { case.begin(klaas) }

        val klass = klaas.beginClass(OWNER)
        klass.after()
        assertContentEquals(CLEAN_CLASS, klass.finish())
    }

    @Test
    fun `class file versions outside 52 to 70 are refused`() {

        assertFailsWith<IllegalArgumentException> { Klaas { classFileVersion = 51 } }
        assertFailsWith<IllegalArgumentException> { Klaas { classFileVersion = 71 } }

        val klass = Klaas { classFileVersion = 52 }.beginClass(OWNER)
        klass.after()
        assertContentEquals(CLEAN_CLASS, klass.finish())
    }

    @Test
    fun `a class reports its constant count and member bytes`() {

        val klass = Klaas().beginClass(OWNER)
        val start = klass.constantCount
        assertEquals(0, klass.memberBytes)

        klass.addStaticField(JvmField(OWNER, "value", JvmType.Int))
        assertEquals(start + 2, klass.constantCount)
        assertEquals(8, klass.memberBytes)

        val code = klass.beginStaticMethod(JvmMethod(OWNER, "seven", JvmType.Int))
        code.const(7)
        code.returnValue(LocalKind.Int)
        code.finish()
        assertEquals(start + 5, klass.constantCount)
        assertEquals(8 + 29, klass.memberBytes)

        val count = klass.constantCount
        val bytes = klass.finish()
        assertEquals(count, ((bytes[8].toInt() and 0xFF) shl 8) or (bytes[9].toInt() and 0xFF))
        assertFailsWith<IllegalStateException> { klass.constantCount }
    }

    @Test
    fun `a class without line numbers has no line number table constant`() {

        val klass = Klaas().beginClass(OWNER)
        val code = klass.beginStaticMethod(JvmMethod(OWNER, "trailing", JvmType.Void))
        code.returnVoid()
        code.line(20)
        code.finish()

        assertFalse(klass.finish().containsText("LineNumberTable"))
    }

    @Test
    fun `a small writer writes the bytes a standard writer writes`() {

        val klass = Klaas { initialCapacity = KlaasCapacity.Small }.beginClass(OWNER)
        klass.after()

        assertContentEquals(CLEAN_CLASS, klass.finish())
    }

    @Test
    fun `a small writer that outgrows its first constant and code buffers writes the bytes a standard writer writes`() {

        val small = Klaas { initialCapacity = KlaasCapacity.Small }.beginClass(OWNER)
        val standard = Klaas { initialCapacity = KlaasCapacity.Standard }.beginClass(OWNER)
        for (index in 0 until 300) {
            small.returning("method$index")
            standard.returning("method$index")
        }

        assertContentEquals(standard.finish(), small.finish())
    }

    @Test
    fun `a small writer is reused for a second class`() {

        val smallWriter = Klaas { initialCapacity = KlaasCapacity.Small }
        val first = smallWriter.beginClass(OWNER)
        for (index in 0 until 300) {
            first.returning("method$index")
        }
        first.finish()

        val second = smallWriter.beginClass(OWNER)
        second.after()

        assertContentEquals(CLEAN_CLASS, second.finish())
    }
}
