package io.github.charlietap.chasm.compiler.backend.jvm

import io.github.charlietap.chasm.compiler.backend.abi.COMPILED_STRUCT
import io.github.charlietap.chasm.compiler.backend.abi.MODULE_NEW_STRUCT
import io.github.charlietap.chasm.compiler.backend.abi.MODULE_STRUCT_LANES
import io.github.charlietap.chasm.compiler.backend.abi.RTT_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.UNREACHABLE
import io.github.charlietap.chasm.compiler.backend.abi.internalName
import io.github.charlietap.chasm.compiler.backend.analysis.gc.StructLanes
import io.github.charlietap.chasm.compiler.backend.analysis.gc.StructStorage
import io.github.charlietap.chasm.compiler.backend.jvm.abi.CLASS_FILE_VERSION
import io.github.charlietap.chasm.compiler.backend.jvm.binding.pushLongs
import io.github.charlietap.chasm.compiler.backend.jvm.gc.allocateStruct
import io.github.charlietap.chasm.compiler.backend.shape.StagedClass
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.Label
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes

internal interface ModuleStructsLowerer {

    fun lower(
        module: ClassModuleContext,
        writer: ClassWriter,
        structClasses: List<StagedClass>,
        output: JvmOutput,
    )
}

internal class ModuleStructMethodsLowerer : ModuleStructsLowerer {

    override fun lower(
        module: ClassModuleContext,
        writer: ClassWriter,
        structClasses: List<StagedClass>,
        output: JvmOutput,
    ) {

        writer.method(MODULE_STRUCT_LANES) {
            pushLongs(module.structLanes.encode())
            visitInsn(Opcodes.ARETURN)
        }
        writer.method(MODULE_NEW_STRUCT) {
            newStruct(module, structGroups(module.structLanes).keys.sorted())
        }
        structClasses.forEach { structClass -> output.classFile(structClass.internalName, structClass.bytes) }
    }
}

internal interface StructGroupsLowerer {

    fun lower(
        context: ClassTypeContext,
        output: JvmOutput,
    ): List<String>
}

internal class StructGroupClassesLowerer : StructGroupsLowerer {

    override fun lower(
        context: ClassTypeContext,
        output: JvmOutput,
    ): List<String> {

        val structs = context.structLanes.structs

        return structGroups(context.structLanes).map { (group, types) ->
            val owner = internalName(context.names.structs(group))
            output.classFile(owner, groupClass(owner, types, structs))
            owner
        }
    }
}

internal fun structGroups(lanes: StructLanes): Map<Int, List<Int>> {
    return lanes.structs.keys.groupBy { index -> index / TYPES_PER_GROUP }
}

private fun MethodVisitor.newStruct(
    module: ClassModuleContext,
    groups: List<Int>,
) {

    if (groups.isEmpty()) {
        unreachable()
        return
    }

    val labels = groups.map { Label() }
    val missing = Label()
    visitVarInsn(Opcodes.ILOAD, 1)
    pushInt(TYPES_PER_GROUP)
    visitInsn(Opcodes.IDIV)
    visitLookupSwitchInsn(missing, groups.toIntArray(), labels.toTypedArray())

    groups.forEachIndexed { position, group ->
        val owner = internalName(module.names.structs(group))
        visitLabel(labels[position])
        visitVarInsn(Opcodes.ILOAD, 1)
        visitVarInsn(Opcodes.ALOAD, 2)
        visitTypeInsn(Opcodes.CHECKCAST, internalName(RTT_TYPE))
        visitMethodInsn(Opcodes.INVOKESTATIC, owner, MODULE_NEW_STRUCT.name, STATIC_NEW_STRUCT_DESCRIPTOR, false)
        visitInsn(Opcodes.ARETURN)
    }

    visitLabel(missing)
    unreachable()
}

private fun groupClass(
    owner: String,
    types: List<Int>,
    structs: Map<Int, StructStorage>,
): ByteArray {

    val writer = supportClassWriter()
    writer.visit(CLASS_FILE_VERSION, Opcodes.ACC_FINAL or Opcodes.ACC_SUPER, owner, null, ClassModuleContext.OBJECT, null)

    writer.visitMethod(Opcodes.ACC_STATIC, MODULE_NEW_STRUCT.name, STATIC_NEW_STRUCT_DESCRIPTOR, null, null).apply {
        visitCode()

        val first = types.first()
        val last = types.last()
        val missing = Label()
        val labels = Array(last - first + 1) { missing }
        types.forEach { type -> labels[type - first] = Label() }
        visitVarInsn(Opcodes.ILOAD, 0)
        visitTableSwitchInsn(first, last, missing, *labels)

        types.forEach { type ->
            visitLabel(labels[type - first])
            allocateStruct(structs.getValue(type)) {
                visitVarInsn(Opcodes.ALOAD, 1)
            }
            visitInsn(Opcodes.ARETURN)
        }

        visitLabel(missing)
        unreachable()
        visitMaxs(0, 0)
        visitEnd()
    }
    writer.visitEnd()

    return writer.toByteArray()
}

private fun MethodVisitor.unreachable() {
    visitMethodInsn(Opcodes.INVOKESTATIC, internalName(UNREACHABLE.owner), UNREACHABLE.name, UNREACHABLE.descriptor, false)
    visitInsn(Opcodes.POP)
    visitInsn(Opcodes.ACONST_NULL)
    visitInsn(Opcodes.ATHROW)
}

private const val TYPES_PER_GROUP = 128

private const val STATIC_NEW_STRUCT_DESCRIPTOR = "(I$RTT_TYPE)$COMPILED_STRUCT"
