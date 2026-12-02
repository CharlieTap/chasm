package io.github.charlietap.chasm.compiler.backend.jvm.binding

import io.github.charlietap.chasm.compiler.backend.abi.LongTable
import io.github.charlietap.chasm.compiler.backend.abi.UNPACK_LONGS
import io.github.charlietap.chasm.compiler.backend.abi.internalName
import io.github.charlietap.chasm.compiler.backend.abi.packLongs
import io.github.charlietap.chasm.compiler.backend.jvm.pushInt
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes

internal class LongsField(
    val name: String,
    val values: LongArray,
) {

    val packed: List<String>? by lazy(LazyThreadSafetyMode.NONE) { packedLongs(values) }
}

internal class FunctionConstants(
    private val prefix: String,
) {

    private val fields = HashMap<LongTable, LongsField>()

    fun field(values: LongArray): LongsField {
        return fields.getOrPut(LongTable(values)) { LongsField("$prefix$LONGS_FIELD_INFIX${fields.size}", values) }
    }

    private companion object {
        const val LONGS_FIELD_INFIX = "\$longs"
    }
}

internal class ClassConstants(
    private val owner: String,
    private val fields: List<LongsField>,
) {

    fun declare(writer: ClassVisitor) {

        if (fields.isEmpty()) {
            return
        }

        val groups = initialiserGroups()
        val access = if (groups.size == 1) Opcodes.ACC_PRIVATE or Opcodes.ACC_STATIC or Opcodes.ACC_FINAL else Opcodes.ACC_PRIVATE or Opcodes.ACC_STATIC
        fields.forEach { field ->
            writer.visitField(access, field.name, LONGS_DESCRIPTOR, null, null).visitEnd()
        }

        if (groups.size == 1) {
            writer.staticMethod(STATIC_INITIALISER, Opcodes.ACC_STATIC) { initialise(groups.single()) }
            return
        }

        val helpers = groups.indices.map { group -> "$LONGS_INITIALISER_PREFIX$group" }
        groups.forEachIndexed { group, constants ->
            writer.staticMethod(helpers[group], Opcodes.ACC_PRIVATE or Opcodes.ACC_STATIC) { initialise(constants) }
        }
        writer.staticMethod(STATIC_INITIALISER, Opcodes.ACC_STATIC) {
            helpers.forEach { helper -> visitMethodInsn(Opcodes.INVOKESTATIC, internalName(owner), helper, "()V", false) }
        }
    }

    private fun initialiserGroups(): List<List<LongsField>> {

        val groups = ArrayList<List<LongsField>>()
        var group = ArrayList<LongsField>()
        var bytes = 0L
        for (field in fields) {
            val cost = initialiserBytes(field)
            if (group.isNotEmpty() && bytes + cost > INITIALISER_BYTES) {
                groups += group
                group = ArrayList()
                bytes = 0
            }
            group += field
            bytes += cost
        }
        if (group.isNotEmpty()) groups += group

        return groups
    }

    private fun initialiserBytes(field: LongsField): Long {

        val elements = field.packed?.size ?: field.values.size

        return FIELD_BYTES + ELEMENT_BYTES * elements.toLong()
    }

    private fun MethodVisitor.initialise(constants: List<LongsField>) {
        constants.forEach { field ->
            pushLongs(field.values, field.packed)
            visitFieldInsn(Opcodes.PUTSTATIC, internalName(owner), field.name, LONGS_DESCRIPTOR)
        }
    }

    private inline fun ClassVisitor.staticMethod(
        name: String,
        access: Int,
        body: MethodVisitor.() -> Unit,
    ) {
        visitMethod(access, name, "()V", null, null).apply {
            visitCode()
            body()
            visitInsn(Opcodes.RETURN)
            visitMaxs(0, 0)
            visitEnd()
        }
    }

    private companion object {
        const val STATIC_INITIALISER = "<clinit>"
        const val LONGS_INITIALISER_PREFIX = "initialiseLongs"
        const val LONGS_DESCRIPTOR = "[J"
        const val INITIALISER_BYTES = 32_000L
        const val FIELD_BYTES = 16L
        const val ELEMENT_BYTES = 12L
    }
}

internal fun MethodVisitor.pushLongs(
    values: LongArray,
) {
    pushLongs(values, packedLongs(values))
}

private fun packedLongs(values: LongArray): List<String>? {
    return if (values.size > INLINE_LONGS) packLongs(values) else null
}

private fun MethodVisitor.pushLongs(
    values: LongArray,
    parts: List<String>?,
) {
    if (parts != null) {
        pushInt(parts.size)
        visitTypeInsn(Opcodes.ANEWARRAY, "java/lang/String")
        parts.forEachIndexed { index, part ->
            visitInsn(Opcodes.DUP)
            pushInt(index)
            visitLdcInsn(part)
            visitInsn(Opcodes.AASTORE)
        }
        return visitMethodInsn(Opcodes.INVOKESTATIC, internalName(UNPACK_LONGS.owner), UNPACK_LONGS.name, UNPACK_LONGS.descriptor, false)
    }
    pushInt(values.size)
    visitIntInsn(Opcodes.NEWARRAY, Opcodes.T_LONG)
    values.forEachIndexed { index, value ->
        if (value == 0L) return@forEachIndexed
        visitInsn(Opcodes.DUP)
        pushInt(index)
        visitLdcInsn(value)
        visitInsn(Opcodes.LASTORE)
    }
}

private const val INLINE_LONGS = 16
