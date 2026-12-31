package io.github.charlietap.chasm.compiler.backend.jvm.gc

import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.abi.arraysFill
import io.github.charlietap.chasm.compiler.backend.analysis.gc.ArrayElementKind
import io.github.charlietap.chasm.compiler.backend.analysis.gc.arrayElementKind
import io.github.charlietap.chasm.compiler.backend.jvm.lower.Emitter
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.klaas.Instruction
import io.github.charlietap.klaas.JvmType
import io.github.charlietap.klaas.PrimitiveType

internal enum class StorageElement(
    val kind: ArrayElementKind,
    private val primitive: PrimitiveType?,
    val load: Instruction,
    val store: Instruction,
    val narrowing: Instruction?,
) {
    BYTE(ArrayElementKind.BYTE, JvmType.Byte, Instruction.ArrayLoadByte, Instruction.ArrayStoreByte, Instruction.IntToByte),
    CHAR(ArrayElementKind.CHAR, JvmType.Char, Instruction.ArrayLoadChar, Instruction.ArrayStoreChar, Instruction.IntToChar),
    INT(ArrayElementKind.INT, JvmType.Int, Instruction.ArrayLoadInt, Instruction.ArrayStoreInt, null),
    LONG(ArrayElementKind.LONG, JvmType.Long, Instruction.ArrayLoadLong, Instruction.ArrayStoreLong, null),
    FLOAT(ArrayElementKind.FLOAT, JvmType.Float, Instruction.ArrayLoadFloat, Instruction.ArrayStoreFloat, null),
    DOUBLE(ArrayElementKind.DOUBLE, JvmType.Double, Instruction.ArrayLoadDouble, Instruction.ArrayStoreDouble, null),
    REFERENCE(ArrayElementKind.REFERENCE, null, Instruction.ArrayLoadReference, Instruction.ArrayStoreReference, null),
    ;

    val wholeFill: MethodRef = arraysFill(kind.arrayDescriptor, kind.descriptor)

    fun newArray(emit: Emitter) {

        val element = primitive
        if (element == null) {
            emit.newObjectArray()
        } else {
            emit.newArray(element)
        }
    }

    fun narrow(emit: Emitter) {

        val instruction = narrowing
        if (instruction != null) {
            emit.insn(instruction)
        }
    }
}

internal fun storageElement(type: TypeWord): StorageElement {
    return when (arrayElementKind(type)) {
        ArrayElementKind.BYTE -> StorageElement.BYTE
        ArrayElementKind.CHAR -> StorageElement.CHAR
        ArrayElementKind.INT -> StorageElement.INT
        ArrayElementKind.LONG -> StorageElement.LONG
        ArrayElementKind.FLOAT -> StorageElement.FLOAT
        ArrayElementKind.DOUBLE -> StorageElement.DOUBLE
        ArrayElementKind.REFERENCE -> StorageElement.REFERENCE
    }
}
