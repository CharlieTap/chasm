package io.github.charlietap.chasm.compiler.backend.jvm

import io.github.charlietap.chasm.compiler.backend.abi.BYTE_ARRAY_BASE
import io.github.charlietap.chasm.compiler.backend.abi.CODE_INSTALLATION
import io.github.charlietap.chasm.compiler.backend.abi.GeneratedClassNames
import io.github.charlietap.chasm.compiler.backend.abi.INSTALLATION_INSTANCE
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.abi.Resource
import io.github.charlietap.chasm.compiler.backend.abi.UNSAFE_INSTANCE
import io.github.charlietap.chasm.compiler.backend.abi.UNSAFE_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.installationAccessor
import io.github.charlietap.chasm.compiler.backend.abi.installationIndex
import io.github.charlietap.chasm.compiler.backend.abi.internalName
import io.github.charlietap.chasm.compiler.backend.jvm.abi.CLASS_FILE_VERSION
import io.github.charlietap.chasm.compiler.backend.jvm.abi.bindingPartField
import io.github.charlietap.chasm.compiler.backend.module.BoundField
import io.github.charlietap.chasm.compiler.backend.module.UsedBindings
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes

internal interface BindingLowerer {

    fun lower(
        module: ClassModuleContext,
        used: UsedBindings,
        output: JvmOutput,
    )
}

internal class BindingClassLowerer : BindingLowerer {

    override fun lower(
        module: ClassModuleContext,
        used: UsedBindings,
        output: JvmOutput,
    ) {

        val binding = module.plan.binding
        val fieldsByPart = used.ordinals().map { ordinal -> binding.field(binding.resource(ordinal)) }.groupBy(BoundField::part)
        val parts = (fieldsByPart.keys + GeneratedClassNames.ROOT_BINDING_PART).distinct().sorted()
        val heldParts = parts.filter { part -> part != GeneratedClassNames.ROOT_BINDING_PART }

        parts.forEach { part ->
            val type = module.names.binding(part)
            val held = if (part == GeneratedClassNames.ROOT_BINDING_PART) heldParts else emptyList()
            output.classFile(internalName(type), bindingClass(module, type, fieldsByPart[part].orEmpty(), held))
        }
    }
}

private fun bindingClass(
    module: ClassModuleContext,
    type: String,
    fields: List<BoundField>,
    heldParts: List<Int>,
): ByteArray {

    val writer = supportClassWriter()
    val owner = internalName(type)
    writer.visit(CLASS_FILE_VERSION, Opcodes.ACC_PUBLIC or Opcodes.ACC_FINAL or Opcodes.ACC_SUPER, owner, null, ClassModuleContext.OBJECT, null)
    fields.forEach { field -> writer.visitField(0, field.name, field.descriptor, null, null).visitEnd() }
    heldParts.forEach { held -> writer.visitField(0, bindingPartField(held), module.names.binding(held), null, null).visitEnd() }

    val chunks = fields.chunked(module.plan.binding.limits.fieldsPerMethod)
    val chunkDescriptor = "($type$CODE_INSTALLATION)V"
    writer.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "($CODE_INSTALLATION)V", null, null).apply {
        visitCode()
        visitVarInsn(Opcodes.ALOAD, 0)
        visitMethodInsn(Opcodes.INVOKESPECIAL, ClassModuleContext.OBJECT, "<init>", "()V", false)
        heldParts.forEach { held ->
            val heldType = module.names.binding(held)
            visitVarInsn(Opcodes.ALOAD, 0)
            visitTypeInsn(Opcodes.NEW, internalName(heldType))
            visitInsn(Opcodes.DUP)
            visitVarInsn(Opcodes.ALOAD, 1)
            visitMethodInsn(Opcodes.INVOKESPECIAL, internalName(heldType), "<init>", "($CODE_INSTALLATION)V", false)
            visitFieldInsn(Opcodes.PUTFIELD, owner, bindingPartField(held), heldType)
        }
        chunks.indices.forEach { chunk ->
            visitVarInsn(Opcodes.ALOAD, 0)
            visitVarInsn(Opcodes.ALOAD, 1)
            visitMethodInsn(Opcodes.INVOKESTATIC, owner, "bind$chunk", chunkDescriptor, false)
        }
        visitInsn(Opcodes.RETURN)
        visitMaxs(0, 0)
        visitEnd()
    }
    chunks.forEachIndexed { chunk, chunkFields ->
        writer.visitMethod(Opcodes.ACC_PRIVATE or Opcodes.ACC_STATIC, "bind$chunk", chunkDescriptor, null, null).apply {
            visitCode()
            chunkFields.forEach { field ->
                visitVarInsn(Opcodes.ALOAD, 0)
                loadInstalled(module.plan.binding.resource(field.ordinal), field.descriptor, INSTALLATION_PARAMETER)
                visitFieldInsn(Opcodes.PUTFIELD, owner, field.name, field.descriptor)
            }
            visitInsn(Opcodes.RETURN)
            visitMaxs(0, 0)
            visitEnd()
        }
    }
    writer.visitEnd()

    return writer.toByteArray()
}

internal fun MethodVisitor.loadInstalled(
    resource: Resource,
    descriptor: String,
    installationLocal: Int,
) {
    when (resource) {
        Resource.Unsafe -> {
            visitMethodInsn(Opcodes.INVOKESTATIC, internalName(UNSAFE_INSTANCE.owner), UNSAFE_INSTANCE.name, UNSAFE_INSTANCE.descriptor, false)
            return visitTypeInsn(Opcodes.CHECKCAST, internalName(UNSAFE_TYPE))
        }
        Resource.ByteArrayBase -> return visitMethodInsn(
            Opcodes.INVOKESTATIC,
            internalName(BYTE_ARRAY_BASE.owner),
            BYTE_ARRAY_BASE.name,
            BYTE_ARRAY_BASE.descriptor,
            false,
        )
        else -> Unit
    }
    visitVarInsn(Opcodes.ALOAD, installationLocal)
    val accessor = when (resource) {
        Resource.Instance -> return installation(INSTALLATION_INSTANCE)
        else -> {
            val accessor = installationAccessor(resource) ?: error("$resource has no binding field")
            pushInt(installationIndex(resource))
            accessor
        }
    }
    installation(accessor)
    if (accessor.returns != descriptor) {
        visitTypeInsn(Opcodes.CHECKCAST, internalName(descriptor))
    }
}

private fun MethodVisitor.installation(
    accessor: MethodRef,
) = visitMethodInsn(Opcodes.INVOKEVIRTUAL, internalName(accessor.owner), accessor.name, accessor.descriptor, false)

private const val INSTALLATION_PARAMETER = 1
