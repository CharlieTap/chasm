package io.github.charlietap.chasm.compiler.backend.jvm

import io.github.charlietap.chasm.compiled.format.ArtifactTarget
import io.github.charlietap.chasm.compiler.backend.abi.CODE_INSTALLATION
import io.github.charlietap.chasm.compiler.backend.abi.COMPILED_MODULE
import io.github.charlietap.chasm.compiler.backend.abi.DATA_SOURCE_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.DECLARATIONS_BUILD
import io.github.charlietap.chasm.compiler.backend.abi.DECLARATIONS_BUILDER_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.INSTALL
import io.github.charlietap.chasm.compiler.backend.abi.MODULE_DECLARATIONS_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.abi.ModuleSetting
import io.github.charlietap.chasm.compiler.backend.abi.RuntimeField
import io.github.charlietap.chasm.compiler.backend.abi.internalName
import io.github.charlietap.chasm.compiler.backend.jvm.abi.BUILD_DECLARATIONS
import io.github.charlietap.chasm.compiler.backend.jvm.abi.CLASS_FILE_VERSION
import io.github.charlietap.chasm.compiler.backend.jvm.abi.INITIALIZE_CONSTANTS
import io.github.charlietap.chasm.compiler.backend.jvm.abi.INSTALLS_PER_METHOD
import io.github.charlietap.chasm.compiler.backend.jvm.abi.MAX_FANOUT
import io.github.charlietap.chasm.compiler.backend.jvm.abi.RESOURCE_ROOT
import io.github.charlietap.chasm.compiler.backend.jvm.abi.installClassDescriptor
import io.github.charlietap.chasm.compiler.backend.jvm.declarations.DECLARE
import io.github.charlietap.chasm.compiler.backend.jvm.lower.Emitter
import io.github.charlietap.chasm.compiler.backend.shape.StagedClass
import io.github.charlietap.klaas.ClassAccess
import io.github.charlietap.klaas.ClassBuilder
import io.github.charlietap.klaas.Instruction
import io.github.charlietap.klaas.JvmType
import io.github.charlietap.klaas.Klaas
import io.github.charlietap.klaas.LocalKind
import io.github.charlietap.klaas.MemberAccess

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
        val klaas = Klaas { classFileVersion = CLASS_FILE_VERSION }
        val symbols = ClassSymbols()
        val owner = internalName(moduleDescriptor)
        val binding = module.bindingType
        val klass = klaas.beginClass(
            symbols.classType(moduleDescriptor),
            JvmType.Object,
            symbols.classType(COMPILED_MODULE),
            access = ClassAccess.PublicFinal,
        )
        val compiled = RuntimeField(moduleDescriptor, COMPILED_FIELD, moduleDescriptor)
        val constructor = MethodRef(moduleDescriptor, "<init>", emptyList(), "V")
        klass.addStaticField(symbols.field(compiled), MemberAccess.Public.final())

        klass.staticInitializer(symbols) {
            new(moduleDescriptor)
            insn(Instruction.Dup)
            invokeSpecial(constructor)
            putStatic(compiled)
            returnVoid()
        }

        klass.constructor(constructor, symbols, MemberAccess.Private) {
            load(LocalKind.Reference, 0)
            initializeThis(ClassModuleContext.OBJECT_CONSTRUCTOR)
            returnVoid()
        }

        klass.instanceMethod(MethodRef(moduleDescriptor, BUILD_DECLARATIONS, listOf(DATA_SOURCE_TYPE), MODULE_DECLARATIONS_TYPE), symbols) {
            new(DECLARATIONS_BUILDER_TYPE)
            insn(Instruction.Dup)
            invokeSpecial(MethodRef(DECLARATIONS_BUILDER_TYPE, "<init>", emptyList(), "V"))
            store(LocalKind.Reference, 2)
            declarationClasses.forEach { declaring ->
                load(LocalKind.Reference, 2)
                invokeStatic(MethodRef("L$declaring;", DECLARE, listOf(DECLARATIONS_BUILDER_TYPE), "V"))
            }
            load(LocalKind.Reference, 2)
            load(LocalKind.Reference, 1)
            invokeVirtual(DECLARATIONS_BUILD)
            returnValue(LocalKind.Reference)
        }

        // The path is written here because a shrinker may rename the classes it is derived from.
        klass.instanceMethod(MethodRef(moduleDescriptor, RESOURCE_ROOT, emptyList(), STRING_TYPE), symbols) {
            string(module.entryPath)
            returnValue(LocalKind.Reference)
        }

        module.settings.constants().forEach { setting ->
            klass.constant(moduleDescriptor, symbols, setting)
        }

        structsLowerer.lower(module, moduleDescriptor, klass, symbols, structClasses, output)

        val installs = Klaas { classFileVersion = CLASS_FILE_VERSION }
        val chunks = entries.chunked(INSTALLS_PER_METHOD)
        val chunkClasses = chunks.indices.map { chunk -> installClassDescriptor(module.entryPath, chunk) }
        val chunkParameters = listOf(CODE_INSTALLATION, binding)
        chunks.forEachIndexed { chunk, chunkEntries ->
            val chunkOwner = chunkClasses[chunk]
            output.classFile(internalName(chunkOwner), installChunkClass(installs, symbols, chunkOwner, chunkEntries, binding, chunkParameters))
        }
        var installers = chunkClasses
        var groups = 0
        while (installers.size > MAX_FANOUT) {
            installers = installers.chunked(MAX_FANOUT).map { members ->
                val group = "L${module.entryPath}\$InstallGroup${groups++};"
                output.classFile(internalName(group), installGroupClass(installs, symbols, group, members, chunkParameters))
                group
            }
        }
        klass.instanceMethod(MethodRef(moduleDescriptor, INSTALL_CHUNK, listOf(CODE_INSTALLATION), "V"), symbols) {
            new(binding)
            insn(Instruction.Dup)
            load(LocalKind.Reference, 1)
            invokeSpecial(MethodRef(binding, "<init>", listOf(CODE_INSTALLATION), "V"))
            store(LocalKind.Reference, 2)
            installers.forEach { installer ->
                load(LocalKind.Reference, 1)
                load(LocalKind.Reference, 2)
                invokeStatic(MethodRef(installer, INSTALL_CHUNK, chunkParameters, "V"))
            }
            if (module.constants.needed) {
                load(LocalKind.Reference, 1)
                load(LocalKind.Reference, 2)
                invokeStatic(MethodRef(module.names.constants(), INITIALIZE_CONSTANTS, chunkParameters, "V"))
            }
            returnVoid()
        }

        val inventory = if (module.options.target == ArtifactTarget.HOTSPOT) output.classNames.toList() else emptyList()
        klass.classes(moduleDescriptor, symbols, inventory)
        klass.instanceMethod(MethodRef(moduleDescriptor, INITIALIZES_EAGERLY, emptyList(), "Z"), symbols) {
            int(0)
            returnValue(LocalKind.Int)
        }

        output.classFile(owner, klass.finish())
    }
}

private fun installChunkClass(
    klaas: Klaas,
    symbols: ClassSymbols,
    owner: String,
    entries: List<InstalledEntry>,
    binding: String,
    parameters: List<String>,
): ByteArray {

    val klass = klaas.beginClass(symbols.classType(owner), access = ClassAccess.PackageFinal)

    klass.method(MethodRef(owner, INSTALL_CHUNK, parameters, "V"), symbols, MemberAccess.Package) {

        entries.forEach { installed ->

            val identified = installed.id >= 0

            load(LocalKind.Reference, 0)
            int(installed.function)
            new(installed.entry)
            insn(Instruction.Dup)
            load(LocalKind.Reference, 1)
            if (identified) {
                int(installed.id)
            }
            invokeSpecial(MethodRef(installed.entry, "<init>", if (identified) listOf(binding, "I") else listOf(binding), "V"))
            invokeVirtual(INSTALL)
        }

        returnVoid()
    }

    return klass.finish()
}

private fun ClassBuilder.classes(
    owner: String,
    symbols: ClassSymbols,
    names: List<String>,
) {

    val parts = names.chunked(CLASSES_PER_METHOD)
    val partMethods = parts.indices.map { part -> MethodRef(owner, "$CLASSES$part", listOf(STRINGS), "V") }
    parts.forEachIndexed { part, partNames ->
        method(partMethods[part], symbols, MemberAccess.Private) {
            partNames.forEachIndexed { index, name ->
                load(LocalKind.Reference, 0)
                int(part * CLASSES_PER_METHOD + index)
                string(name)
                insn(Instruction.ArrayStoreReference)
            }
            returnVoid()
        }
    }

    instanceMethod(MethodRef(owner, CLASSES, emptyList(), STRINGS), symbols) {
        int(names.size)
        newArray(STRING_TYPE)
        partMethods.forEach { partMethod ->
            insn(Instruction.Dup)
            invokeStatic(partMethod)
        }
        returnValue(LocalKind.Reference)
    }
}

private fun ClassBuilder.constant(
    owner: String,
    symbols: ClassSymbols,
    setting: ModuleSetting,
) {
    when (setting) {
        is ModuleSetting.IntSetting -> constantMethod(owner, symbols, setting.name, "I", LocalKind.Int) { int(setting.value) }
        is ModuleSetting.LongSetting -> constantMethod(owner, symbols, setting.name, "J", LocalKind.Long) { long(setting.value) }
        is ModuleSetting.BooleanSetting -> constantMethod(owner, symbols, setting.name, "Z", LocalKind.Int) {
            int(if (setting.value) 1 else 0)
        }
    }
}

private inline fun ClassBuilder.constantMethod(
    owner: String,
    symbols: ClassSymbols,
    name: String,
    returns: String,
    kind: LocalKind,
    push: Emitter.() -> Unit,
) {
    instanceMethod(MethodRef(owner, name, emptyList(), returns), symbols) {
        push()
        returnValue(kind)
    }
}

private fun installGroupClass(
    klaas: Klaas,
    symbols: ClassSymbols,
    owner: String,
    members: List<String>,
    parameters: List<String>,
): ByteArray {
    val klass = klaas.beginClass(symbols.classType(owner), access = ClassAccess.PackageFinal)
    klass.method(MethodRef(owner, INSTALL_CHUNK, parameters, "V"), symbols, MemberAccess.Package) {
        members.forEach { member ->
            load(LocalKind.Reference, 0)
            load(LocalKind.Reference, 1)
            invokeStatic(MethodRef(member, INSTALL_CHUNK, parameters, "V"))
        }
        returnVoid()
    }
    return klass.finish()
}

private const val INSTALL_CHUNK = "install"

private const val COMPILED_FIELD = "COMPILED"

private const val CLASSES = "classes"

private const val CLASSES_PER_METHOD = 256

private const val INITIALIZES_EAGERLY = "initializesEagerly"

private const val STRING_TYPE = "Ljava/lang/String;"

private const val STRINGS = "[Ljava/lang/String;"
