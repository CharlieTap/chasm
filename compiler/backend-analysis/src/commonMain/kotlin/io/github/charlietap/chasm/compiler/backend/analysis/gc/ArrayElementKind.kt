package io.github.charlietap.chasm.compiler.backend.analysis.gc

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.cir.ArrayElement
import io.github.charlietap.chasm.compiler.backend.abi.FILL_BYTES
import io.github.charlietap.chasm.compiler.backend.abi.FILL_CHARS
import io.github.charlietap.chasm.compiler.backend.abi.FILL_DOUBLES
import io.github.charlietap.chasm.compiler.backend.abi.FILL_FLOATS
import io.github.charlietap.chasm.compiler.backend.abi.FILL_INTS
import io.github.charlietap.chasm.compiler.backend.abi.FILL_LONGS
import io.github.charlietap.chasm.compiler.backend.abi.FILL_OBJECTS
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.abi.OBJECT_TYPE
import io.github.charlietap.chasm.type.table.TypeCode
import io.github.charlietap.chasm.type.table.TypeWord

@InternalChasmApi
enum class ArrayElementKind(
    val descriptor: String,
    val shift: Int,
    val rangeFill: MethodRef,
) {
    BYTE("B", 0, FILL_BYTES),
    CHAR("C", 1, FILL_CHARS),
    INT("I", 2, FILL_INTS),
    LONG("J", 3, FILL_LONGS),
    FLOAT("F", 2, FILL_FLOATS),
    DOUBLE("D", 3, FILL_DOUBLES),
    REFERENCE(OBJECT_TYPE, 2, FILL_OBJECTS),
    ;

    val arrayDescriptor: String = "[$descriptor"
}

@InternalChasmApi
fun arrayElementKind(type: TypeWord): ArrayElementKind {
    return when (type.storage.bits) {
        TypeCode.I8 -> ArrayElementKind.BYTE
        TypeCode.I16 -> ArrayElementKind.CHAR
        TypeCode.I32 -> ArrayElementKind.INT
        TypeCode.I64 -> ArrayElementKind.LONG
        TypeCode.F32 -> ArrayElementKind.FLOAT
        TypeCode.F64 -> ArrayElementKind.DOUBLE
        else -> ArrayElementKind.REFERENCE
    }
}

@InternalChasmApi
fun arrayElementKind(element: ArrayElement): ArrayElementKind {
    return when (element) {
        ArrayElement.I8 -> ArrayElementKind.BYTE
        ArrayElement.I16 -> ArrayElementKind.CHAR
        ArrayElement.I32 -> ArrayElementKind.INT
        ArrayElement.I64 -> ArrayElementKind.LONG
        ArrayElement.F32 -> ArrayElementKind.FLOAT
        ArrayElement.F64 -> ArrayElementKind.DOUBLE
        ArrayElement.REFERENCE -> ArrayElementKind.REFERENCE
    }
}
