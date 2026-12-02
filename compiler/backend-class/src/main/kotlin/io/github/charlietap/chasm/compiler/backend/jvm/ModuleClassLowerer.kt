package io.github.charlietap.chasm.compiler.backend.jvm

import io.github.charlietap.chasm.compiled.format.ArtifactTarget
import io.github.charlietap.chasm.compiler.backend.abi.CODE_INSTALLATION
import io.github.charlietap.chasm.compiler.backend.abi.COMPILED_MODULE
import io.github.charlietap.chasm.compiler.backend.abi.DATA_SOURCE_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.DECLARATIONS_BUILD
import io.github.charlietap.chasm.compiler.backend.abi.INSTALL
import io.github.charlietap.chasm.compiler.backend.abi.MODULE_DECLARATIONS_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.ModuleSetting
import io.github.charlietap.chasm.compiler.backend.abi.internalName
import io.github.charlietap.chasm.compiler.backend.jvm.abi.BUILD_DECLARATIONS
import io.github.charlietap.chasm.compiler.backend.jvm.abi.CLASS_FILE_VERSION
import io.github.charlietap.chasm.compiler.backend.jvm.abi.INITIALIZE_CONSTANTS
import io.github.charlietap.chasm.compiler.backend.jvm.abi.INSTALLS_PER_METHOD
import io.github.charlietap.chasm.compiler.backend.jvm.abi.MAX_FANOUT
import io.github.charlietap.chasm.compiler.backend.jvm.abi.RESOURCE_ROOT
import io.github.charlietap.chasm.compiler.backend.jvm.abi.installClassDescriptor
import io.github.charlietap.chasm.compiler.backend.jvm.declarations.DECLARATIONS_BUILDER
import io.github.charlietap.chasm.compiler.backend.jvm.declarations.DECLARE
import io.github.charlietap.chasm.compiler.backend.jvm.declarations.DECLARE_DESCRIPTOR
import io.github.charlietap.chasm.compiler.backend.shape.StagedClass
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes

internal class InstalledEntry(
    val function: Int,
    val entry: String,
    val id: Int,
)

internal interface ModuleClassLowerer {

    fun lower(
        module: ClassModuleContext,
        moduleDescriptor: String,
        declarationClasses: List<String>,
        entries: List<InstalledEntry>,
        structClasses: List<StagedClass>,
        structsLowerer: ModuleStructsLowerer,
        output: ClassInventory,
    )
}

internal class ModuleClassFileLowerer : ModuleClassLowerer {

    override fun lower(
        module: ClassModuleContext,
        moduleDescriptor: String,
        declarationClasses: List<String>,
        entries: List<InstalledEntry>,
        structClasses: List<StagedClass>,
        structsLowerer: ModuleStructsLowerer,
        output: ClassInventory,
    ) {
        val writer = supportClassWriter()
        val owner = internalName(moduleDescriptor)
        val binding = module.bindingType
        writer.visit(
            CLASS_FILE_VERSION,
            Opcodes.ACC_PUBLIC or Opcodes.ACC_FINAL or Opcodes.ACC_SUPER,
            owner,
            null,
            ClassModuleContext.OBJECT,
            arrayOf(internalName(COMPILED_MODULE)),
        )
        writer.visitField(Opcodes.ACC_PUBLIC or Opcodes.ACC_STATIC or Opcodes.ACC_FINAL, COMPILED_FIELD, moduleDescriptor, null, null).visitEnd()

        writer.visitMethod(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null).apply {
            visitCode()
            visitTypeInsn(Opcodes.NEW, owner)
            visitInsn(Opcodes.DUP)
            visitMethodInsn(Opcodes.INVOKESPECIAL, owner, "<init>", "()V", false)
            visitFieldInsn(Opcodes.PUTSTATIC, owner, COMPILED_FIELD, moduleDescriptor)
            visitInsn(Opcodes.RETURN)
            visitMaxs(0, 0)
            visitEnd()
        }

        writer.visitMethod(Opcodes.ACC_PRIVATE, "<init>", "()V", null, null).apply {
            visitCode()
            visitVarInsn(Opcodes.ALOAD, 0)
            visitMethodInsn(Opcodes.INVOKESPECIAL, ClassModuleContext.OBJECT, "<init>", "()V", false)
            visitInsn(Opcodes.RETURN)
            visitMaxs(0, 0)
            visitEnd()
        }

        writer.visitMethod(Opcodes.ACC_PUBLIC, BUILD_DECLARATIONS, "($DATA_SOURCE_TYPE)$MODULE_DECLARATIONS_TYPE", null, null).apply {
            visitCode()
            visitTypeInsn(Opcodes.NEW, DECLARATIONS_BUILDER)
            visitInsn(Opcodes.DUP)
            visitMethodInsn(Opcodes.INVOKESPECIAL, DECLARATIONS_BUILDER, "<init>", "()V", false)
            visitVarInsn(Opcodes.ASTORE, 2)
            declarationClasses.forEach { declaring ->
                visitVarInsn(Opcodes.ALOAD, 2)
                visitMethodInsn(Opcodes.INVOKESTATIC, declaring, DECLARE, DECLARE_DESCRIPTOR, false)
            }
            visitVarInsn(Opcodes.ALOAD, 2)
            visitVarInsn(Opcodes.ALOAD, 1)
            visitMethodInsn(Opcodes.INVOKEVIRTUAL, DECLARATIONS_BUILDER, DECLARATIONS_BUILD.name, DECLARATIONS_BUILD.descriptor, false)
            visitInsn(Opcodes.ARETURN)
            visitMaxs(0, 0)
            visitEnd()
        }

        // The path is written here because a shrinker may rename the classes it is derived from.
        writer.visitMethod(Opcodes.ACC_PUBLIC, RESOURCE_ROOT, "()Ljava/lang/String;", null, null).apply {
            visitCode()
            visitLdcInsn(module.entryPath)
            visitInsn(Opcodes.ARETURN)
            visitMaxs(0, 0)
            visitEnd()
        }

        module.settings.constants().forEach { setting ->
            writer.constant(setting)
        }

        structsLowerer.lower(module, writer, structClasses, output)

        val chunks = entries.chunked(INSTALLS_PER_METHOD)
        val chunkClasses = chunks.indices.map { chunk -> installClassDescriptor(module.entryPath, chunk) }
        val chunkDescriptor = "($CODE_INSTALLATION$binding)V"
        chunks.forEachIndexed { chunk, chunkEntries ->
            val chunkOwner = internalName(chunkClasses[chunk])
            output.classFile(chunkOwner, installChunkClass(chunkOwner, chunkEntries, binding, chunkDescriptor))
        }
        var installers = chunkClasses.map(::internalName)
        var groups = 0
        while (installers.size > MAX_FANOUT) {
            installers = installers.chunked(MAX_FANOUT).map { members ->
                val group = "${module.entryPath}\$InstallGroup${groups++}"
                output.classFile(group, installGroupClass(group, members, chunkDescriptor))
                group
            }
        }
        writer.visitMethod(Opcodes.ACC_PUBLIC, "install", "($CODE_INSTALLATION)V", null, null).apply {
            visitCode()
            visitTypeInsn(Opcodes.NEW, internalName(binding))
            visitInsn(Opcodes.DUP)
            visitVarInsn(Opcodes.ALOAD, 1)
            visitMethodInsn(Opcodes.INVOKESPECIAL, internalName(binding), "<init>", "($CODE_INSTALLATION)V", false)
            visitVarInsn(Opcodes.ASTORE, 2)
            installers.forEach { installer ->
                visitVarInsn(Opcodes.ALOAD, 1)
                visitVarInsn(Opcodes.ALOAD, 2)
                visitMethodInsn(Opcodes.INVOKESTATIC, installer, INSTALL_CHUNK, chunkDescriptor, false)
            }
            if (module.constants.needed) {
                visitVarInsn(Opcodes.ALOAD, 1)
                visitVarInsn(Opcodes.ALOAD, 2)
                visitMethodInsn(Opcodes.INVOKESTATIC, internalName(module.names.constants()), INITIALIZE_CONSTANTS, chunkDescriptor, false)
            }
            visitInsn(Opcodes.RETURN)
            visitMaxs(0, 0)
            visitEnd()
        }

        val inventory = if (module.options.target == ArtifactTarget.HOTSPOT) output.classNames.toList() else emptyList()
        writer.classes(owner, inventory)
        writer.constantMethod(INITIALIZES_EAGERLY, "()Z", Opcodes.IRETURN) {
            visitInsn(Opcodes.ICONST_0)
        }

        writer.visitEnd()
        output.classFile(owner, writer.toByteArray())
    }
}

private fun installChunkClass(
    owner: String,
    entries: List<InstalledEntry>,
    binding: String,
    descriptor: String,
): ByteArray {

    val writer = supportClassWriter()
    writer.visit(CLASS_FILE_VERSION, Opcodes.ACC_FINAL or Opcodes.ACC_SUPER, owner, null, ClassModuleContext.OBJECT, null)

    writer.visitMethod(Opcodes.ACC_STATIC, INSTALL_CHUNK, descriptor, null, null).apply {

        visitCode()

        entries.forEach { installed ->

            val entry = internalName(installed.entry)
            val identified = installed.id >= 0

            visitVarInsn(Opcodes.ALOAD, 0)
            pushInt(installed.function)
            visitTypeInsn(Opcodes.NEW, entry)
            visitInsn(Opcodes.DUP)
            visitVarInsn(Opcodes.ALOAD, 1)
            if (identified) {
                pushInt(installed.id)
            }
            visitMethodInsn(Opcodes.INVOKESPECIAL, entry, "<init>", entryConstructor(binding, identified), false)
            visitMethodInsn(Opcodes.INVOKEVIRTUAL, internalName(INSTALL.owner), INSTALL.name, INSTALL.descriptor, false)
        }

        visitInsn(Opcodes.RETURN)
        visitMaxs(0, 0)
        visitEnd()
    }
    writer.visitEnd()

    return writer.toByteArray()
}

private fun ClassWriter.classes(
    owner: String,
    names: List<String>,
) {

    val parts = names.chunked(CLASSES_PER_METHOD)
    parts.forEachIndexed { part, partNames ->
        visitMethod(Opcodes.ACC_PRIVATE or Opcodes.ACC_STATIC, "$CLASSES$part", CLASSES_PART_DESCRIPTOR, null, null).apply {
            visitCode()
            partNames.forEachIndexed { index, name ->
                visitVarInsn(Opcodes.ALOAD, 0)
                pushInt(part * CLASSES_PER_METHOD + index)
                visitLdcInsn(name)
                visitInsn(Opcodes.AASTORE)
            }
            visitInsn(Opcodes.RETURN)
            visitMaxs(0, 0)
            visitEnd()
        }
    }

    constantMethod(CLASSES, "()$STRINGS", Opcodes.ARETURN) {
        pushInt(names.size)
        visitTypeInsn(Opcodes.ANEWARRAY, STRING)
        parts.indices.forEach { part ->
            visitInsn(Opcodes.DUP)
            visitMethodInsn(Opcodes.INVOKESTATIC, owner, "$CLASSES$part", CLASSES_PART_DESCRIPTOR, false)
        }
    }
}

private fun ClassWriter.constant(setting: ModuleSetting) {
    when (setting) {
        is ModuleSetting.IntSetting -> constantMethod(setting.name, "()I", Opcodes.IRETURN) { visitLdcInsn(setting.value) }
        is ModuleSetting.LongSetting -> constantMethod(setting.name, "()J", Opcodes.LRETURN) { visitLdcInsn(setting.value) }
        is ModuleSetting.BooleanSetting -> constantMethod(setting.name, "()Z", Opcodes.IRETURN) {
            visitInsn(if (setting.value) Opcodes.ICONST_1 else Opcodes.ICONST_0)
        }
    }
}

private inline fun ClassWriter.constantMethod(
    name: String,
    descriptor: String,
    returnOpcode: Int,
    push: MethodVisitor.() -> Unit,
) {
    visitMethod(Opcodes.ACC_PUBLIC, name, descriptor, null, null).apply {
        visitCode()
        push()
        visitInsn(returnOpcode)
        visitMaxs(0, 0)
        visitEnd()
    }
}

private fun installGroupClass(
    owner: String,
    members: List<String>,
    descriptor: String,
): ByteArray {
    val writer = supportClassWriter()
    writer.visit(CLASS_FILE_VERSION, Opcodes.ACC_FINAL or Opcodes.ACC_SUPER, owner, null, ClassModuleContext.OBJECT, null)
    writer.visitMethod(Opcodes.ACC_STATIC, INSTALL_CHUNK, descriptor, null, null).apply {
        visitCode()
        members.forEach { member ->
            visitVarInsn(Opcodes.ALOAD, 0)
            visitVarInsn(Opcodes.ALOAD, 1)
            visitMethodInsn(Opcodes.INVOKESTATIC, member, INSTALL_CHUNK, descriptor, false)
        }
        visitInsn(Opcodes.RETURN)
        visitMaxs(0, 0)
        visitEnd()
    }
    writer.visitEnd()
    return writer.toByteArray()
}

private const val INSTALL_CHUNK = "install"

private const val COMPILED_FIELD = "COMPILED"

private const val CLASSES = "classes"

private const val CLASSES_PER_METHOD = 256

private const val INITIALIZES_EAGERLY = "initializesEagerly"

private const val STRING = "java/lang/String"

private const val STRINGS = "[Ljava/lang/String;"

private const val CLASSES_PART_DESCRIPTOR = "($STRINGS)V"
