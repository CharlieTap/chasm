package io.github.charlietap.chasm.compiler.backend.jvm.binding

import io.github.charlietap.chasm.compiler.backend.abi.LongTable
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.abi.RuntimeField
import io.github.charlietap.chasm.compiler.backend.abi.UNPACK_LONGS
import io.github.charlietap.chasm.compiler.backend.abi.packLongs
import io.github.charlietap.chasm.compiler.backend.jvm.ClassSymbols
import io.github.charlietap.chasm.compiler.backend.jvm.lower.Emitter
import io.github.charlietap.chasm.compiler.backend.jvm.method
import io.github.charlietap.chasm.compiler.backend.jvm.staticInitializer
import io.github.charlietap.klaas.ClassBuilder
import io.github.charlietap.klaas.Instruction
import io.github.charlietap.klaas.MemberAccess

internal class LongsField(
    owner: String,
    val name: String,
    val values: LongArray,
) {

    val field = RuntimeField(owner, name, LONGS_DESCRIPTOR)

    val packed: List<String>? by lazy(LazyThreadSafetyMode.NONE) { packedLongs(values) }
}

internal class FunctionConstants(
    private val prefix: String,
    private val owner: String,
) {

    private val fields = HashMap<LongTable, LongsField>()

    fun field(values: LongArray): LongsField {
        return fields.getOrPut(LongTable(values)) { LongsField(owner, "$prefix$LONGS_FIELD_INFIX${fields.size}", values) }
    }

    private companion object {
        const val LONGS_FIELD_INFIX = "\$longs"
    }
}

internal class ClassConstants(
    private val owner: String,
    private val fields: List<LongsField>,
) {

    fun declare(
        klass: ClassBuilder,
        symbols: ClassSymbols,
    ) {

        if (fields.isEmpty()) {
            return
        }

        val groups = initialiserGroups()
        val access = if (groups.size == 1) MemberAccess.Private.final() else MemberAccess.Private
        fields.forEach { field ->
            klass.addStaticField(symbols.field(field.field), access)
        }

        if (groups.size == 1) {
            klass.staticInitializer(symbols) {
                initialise(groups.single())
                returnVoid()
            }
            return
        }

        val helpers = groups.indices.map { group -> MethodRef(owner, "$LONGS_INITIALISER_PREFIX$group", emptyList(), "V") }
        groups.forEachIndexed { group, constants ->
            klass.method(helpers[group], symbols, MemberAccess.Private) {
                initialise(constants)
                returnVoid()
            }
        }
        klass.staticInitializer(symbols) {
            helpers.forEach { helper -> invokeStatic(helper) }
            returnVoid()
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

    private fun Emitter.initialise(constants: List<LongsField>) {
        constants.forEach { field ->
            pushLongs(field.values, field.packed)
            putStatic(field.field)
        }
    }

    private companion object {
        const val LONGS_INITIALISER_PREFIX = "initialiseLongs"
        const val INITIALISER_BYTES = 32_000L
        const val FIELD_BYTES = 16L
        const val ELEMENT_BYTES = 12L
    }
}

internal fun Emitter.pushLongs(
    values: LongArray,
) {
    pushLongs(values, packedLongs(values))
}

private fun packedLongs(values: LongArray): List<String>? {
    return if (values.size > INLINE_LONGS) packLongs(values) else null
}

private fun Emitter.pushLongs(
    values: LongArray,
    parts: List<String>?,
) {
    if (parts != null) {
        int(parts.size)
        newArray(STRING_TYPE)
        parts.forEachIndexed { index, part ->
            insn(Instruction.Dup)
            int(index)
            string(part)
            insn(Instruction.ArrayStoreReference)
        }
        return invokeStatic(UNPACK_LONGS)
    }
    int(values.size)
    newLongArray()
    values.forEachIndexed { index, value ->
        if (value == 0L) return@forEachIndexed
        insn(Instruction.Dup)
        int(index)
        long(value)
        insn(Instruction.ArrayStoreLong)
    }
}

private const val STRING_TYPE = "Ljava/lang/String;"

private const val INLINE_LONGS = 16

private const val LONGS_DESCRIPTOR = "[J"
