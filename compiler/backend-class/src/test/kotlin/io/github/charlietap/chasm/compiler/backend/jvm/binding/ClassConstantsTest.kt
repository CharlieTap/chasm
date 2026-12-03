package io.github.charlietap.chasm.compiler.backend.jvm.binding

import io.github.charlietap.chasm.compiler.backend.jvm.ClassSymbols
import io.github.charlietap.chasm.compiler.backend.jvm.abi.CLASS_FILE_VERSION
import io.github.charlietap.klaas.Klaas
import java.lang.reflect.Modifier
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ClassConstantsTest {

    @Test
    fun `every field holds its values once the class is initialised`() {

        val fields = listOf(
            LongsField(OWNER_DESCRIPTOR, "f0\$longs0", longArrayOf(1, 0, -3)),
            LongsField(OWNER_DESCRIPTOR, "f0\$longs1", LongArray(PACKED_VALUES) { index -> index * 7L - 5 }),
            LongsField(OWNER_DESCRIPTOR, "f1\$longs0", LongArray(0)),
        )

        val loaded = load(fields)

        fields.forEach { field -> assertContentEquals(field.values, read(loaded, field.name), field.name) }
        assertTrue(loaded.declaredMethods.none { method -> method.name.startsWith(INITIALISER_PREFIX) })
        assertTrue(fields.all { field -> Modifier.isFinal(loaded.getDeclaredField(field.name).modifiers) })
    }

    @Test
    fun `a large initialiser is split into helper methods that fill every field`() {

        val fields = List(SPLIT_FIELDS) { field -> LongsField(OWNER_DESCRIPTOR, "f$field\$longs0", LongArray(INLINE_VALUES) { index -> field * 1_000L + index + 1 }) }

        val loaded = load(fields)

        assertTrue(loaded.declaredMethods.count { method -> method.name.startsWith(INITIALISER_PREFIX) } > 1)
        fields.forEach { field -> assertContentEquals(field.values, read(loaded, field.name), field.name) }
    }

    @Test
    fun `one function names equal tables by one field and different tables apart`() {

        val constants = FunctionConstants("f3", OWNER_DESCRIPTOR)

        val first = constants.field(longArrayOf(1, 2, 3))
        val again = constants.field(longArrayOf(1, 2, 3))
        val other = constants.field(longArrayOf(3, 2, 1))

        assertSame(first, again)
        assertEquals("f3\$longs0", first.name)
        assertEquals("f3\$longs1", other.name)
    }

    private fun load(fields: List<LongsField>): Class<*> {

        val symbols = ClassSymbols()
        val klass = Klaas { classFileVersion = CLASS_FILE_VERSION }.beginClass(symbols.classType(OWNER_DESCRIPTOR))
        ClassConstants(OWNER_DESCRIPTOR, fields).declare(klass, symbols)
        val bytes = klass.finish()

        val loader = object : ClassLoader(ClassConstantsTest::class.java.classLoader) {
            override fun findClass(name: String): Class<*> {
                return if (name == OWNER.replace('/', '.')) defineClass(name, bytes, 0, bytes.size) else throw ClassNotFoundException(name)
            }
        }

        return Class.forName(OWNER.replace('/', '.'), true, loader)
    }

    private fun read(
        loaded: Class<*>,
        name: String,
    ): LongArray {
        return loaded.getDeclaredField(name).apply { isAccessible = true }.get(null) as LongArray
    }

    private companion object {
        const val OWNER = "chasm/constants/Code0"
        const val OWNER_DESCRIPTOR = "L$OWNER;"
        const val INITIALISER_PREFIX = "initialiseLongs"
        const val PACKED_VALUES = 40
        const val INLINE_VALUES = 16
        const val SPLIT_FIELDS = 300
    }
}
